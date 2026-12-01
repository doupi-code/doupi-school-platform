package com.doupi.recruit.service;
import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.mapper.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * 招生员工专属预约邀请码（二维码密钥）查询与轮换服务。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 业务服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 管理学校招生工作人员用于访客扫码预约的专属邀请密钥（{@code recruit_invitation}），提供：
 * <ol>
 *   <li>查询当前登录招生员工正在生效且未过期的专属邀请码（{@link #current()}）；</li>
 *   <li>在幂等键与数据库行锁保护下，校验校区有效性、部门数据范围与员工在职状态，作废旧邀请码并生成新的 30 天有效期邀请码（{@link #rotate(String, String)}）。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link RecruitLegacyWriteService}：复用实时员工会话鉴权（{@code staff}）及校区-部门数据范围校验（{@code scope}）；</li>
 *   <li>{@link RecruitInvitationMapper}：操作 {@code recruit_invitation} 表执行查询、锁定、作废与新增；</li>
 *   <li>{@link MiniIdentityMapper}：复用 {@code channel_idempotency} 幂等命令表及 {@code sys_user} 活跃员工行锁检查；</li>
 *   <li>{@link MiniPublicService}：校验目标校区 {@code campus} 是否存在且处于对外发布状态；</li>
 *   <li>{@link VisitorAppointmentService#hash(Map)}：计算归一化请求载荷的 SHA-256 摘要用于幂等冲突检测；</li>
 *   <li>Fastjson2（{@link JSON}）与 Spring {@link Transactional} 事务管理。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 配合微信小程序招生老师工作台“我的招生二维码”功能，确保只有具备 {@code recruit:appointment:invite} 权限且在授权校区范围内的在职员工才能生成并轮换专属邀请码，且同一时刻每名员工仅有一条生效邀请码。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniPublicController#invitation()}（{@code GET /api/v1/staff/appointment-invitation}）→ 调用 {@link #current()}；</li>
 *       <li>{@code MiniPublicController#invitation(Map, String)}（{@code POST /api/v1/staff/appointment-invitation}）→ 调用 {@link #rotate(String, String)}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link RecruitLegacyWriteService} → {@code MiniSessionService}、{@code RecruitLegacyWriteMapper}（{@code recruit_campus_scope}）；</li>
 *       <li>{@link MiniPublicService} → {@code MiniPublicMapper}（{@code doupi_recruit_campus}）；</li>
 *       <li>{@link MiniIdentityMapper}（{@code channel_idempotency}、{@code sys_user}）；</li>
 *       <li>{@link RecruitInvitationMapper}（{@code recruit_invitation}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class RecruitInvitationService {
    /**
     * 邀请码轮换命令执行结果封装（DTO/Record）。
     *
     * @param replayed 是否命中 {@code channel_idempotency} 幂等重放（{@code true} 表示复用历史结果，{@code false} 表示本次新建）
     * @param data     映射后的邀请码视图字段 Map（含 {@code invitationId}、{@code campusId}、{@code inviteKey}、{@code status}、{@code expiresAt}）
     */
    public record Result(boolean replayed,Map<String,Object> data) {}
    /** 邀请码查询与轮换所需的菜单功能权限标识 */
    private static final String PERMISSION="recruit:appointment:invite";
    /** 员工会话与校区数据范围鉴权服务 */
    private final RecruitLegacyWriteService staff;
    /** 招生邀请码数据访问 Mapper */
    private final RecruitInvitationMapper mapper;
    /** 通道幂等命令与活跃员工锁定 Mapper */
    private final MiniIdentityMapper commands;
    /** 公开校区存在性与发布状态校验服务 */
    private final MiniPublicService campuses;
    /**
     * 构造招生邀请码业务服务实例。
     *
     * <p><b>核心业务逻辑：</b>注入员工鉴权服务、邀请码 Mapper、通道幂等 Mapper 与公开校区服务。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无 Bean Validation 注解。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器实例化 Bean 时自动注入。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：保存 4 个依赖组件的不可变引用。</li>
     *   <li>返回流向：注入 {@code MiniPublicController}。</li>
     * </ul></p>
     *
     * @param staff    员工鉴权与范围校验服务，不可为 {@code null}
     * @param mapper   邀请码 Mapper，不可为 {@code null}
     * @param commands 通道幂等与员工锁定 Mapper，不可为 {@code null}
     * @param campuses 公开校区校验服务，不可为 {@code null}
     */
    public RecruitInvitationService(RecruitLegacyWriteService staff,RecruitInvitationMapper mapper,MiniIdentityMapper commands,MiniPublicService campuses) {this.staff=staff;this.mapper=mapper;this.commands=commands;this.campuses=campuses;}
    /**
     * 查询当前登录招生员工正在生效且未过期的专属邀请码。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link RecruitLegacyWriteService#staff(String)} 校验当前请求具备有效员工登录态及 {@code recruit:appointment:invite} 权限；</li>
     *   <li>依据服务端解析出的 {@code actor.getUserId()} 调用 {@link RecruitInvitationMapper#current(long)} 查询最新一条 {@code ACTIVE} 且未过期的邀请码；</li>
     *   <li>若不存在返回不可变空 Map {@code Map.of()}，否则通过 {@link #view(Map)} 转换为前端驼峰字段视图。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（纯只读查询）。</li>
     *   <li>权限校验：内部调用 {@code staff.staff("recruit:appointment:invite")} 实时校验员工身份与权限（401/403）。</li>
     *   <li>参数校验：无入参，员工标识完全由服务端会话推导。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>员工未生成过邀请码、已作废或已过期时返回空 Map {@code {}}；</li>
     *   <li>未登录或会话失效抛出 401 {@link ServiceException}；缺少邀请权限抛出 403 {@link ServiceException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#invitation()}（{@code GET /api/v1/staff/appointment-invitation}）。</li>
     *   <li>内部依赖：{@link #view(Map)}。</li>
     *   <li>下游交互：{@link RecruitLegacyWriteService#staff(String)}（{@code MiniSessionService#current}）→ {@link RecruitInvitationMapper#current(long)}（表 {@code recruit_invitation}）。</li>
     *   <li>返回流向：返回驼峰字段视图 Map（或空 Map）给控制器封装为 {@code ApiV1Response}。</li>
     * </ul></p>
     *
     * @return 当前生效的邀请码信息 Map；无有效邀请码时返回空 Map
     */
    public Map<String,Object> current() { var actor=staff.staff(PERMISSION); var row=mapper.current(actor.getUserId());return row==null?Map.of():view(row); }
    /**
     * 幂等轮换（作废旧码并签发新码）招生员工指定校区的专属预约邀请码。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link RecruitLegacyWriteService#staff(String)} 验证员工身份及 {@code recruit:appointment:invite} 权限；</li>
     *   <li>校验 {@code campus} 匹配 {@code [A-Za-z0-9_-]{1,32}} 且幂等键 {@code key} 匹配 {@code [A-Za-z0-9_-]{8,64}}，非法则抛出 422；</li>
     *   <li>以 {@code "STAFF:" + userId} 为作用域、{@code "APPOINTMENT_INVITATION"} 为动作码，计算 {@code {"campusId": campus}} 的 SHA-256 摘要，执行 {@code upsertCommand} + {@code lockCommand} 获取幂等行锁；</li>
     *   <li>若既有幂等记录的 {@code hash} 不一致，抛出 409（「该请求键已用于其他校区」）；若 {@code result != null}，说明先前已成功提交，回查 {@code mapper.owned(invitationId, userId)} 并以 {@code replayed=true} 重放返回；</li>
     *   <li>首次执行时，依次校验目标校区已发布（{@link MiniPublicService#campus(String)}）、当前员工对该校区拥有数据范围授权（{@link RecruitLegacyWriteService#scope}）且员工账号处于活跃状态（{@link MiniIdentityMapper#lockActiveStaff(long)}）；</li>
     *   <li>调用 {@link RecruitInvitationMapper#revoke(long)} 作废该员工名下旧 {@code ACTIVE} 邀请码，随后生成 32 位无连字符 UUID 作为新 {@code inviteKey} 插入 {@code recruit_invitation}（30 天有效期）并回填主键；</li>
     *   <li>将 {@code {"invitationId": ...}} 最小收据写入 {@code channel_idempotency}，最后回查 {@code mapper.owned} 构造 {@link Result}（{@code replayed=false}）返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保幂等占位、员工行锁、旧码作废、新码插入与幂等结果回写处于同一数据库事务，任一步骤失败全部回滚。</li>
     *   <li>权限校验：校验 {@code recruit:appointment:invite} 功能权限与 {@code recruit_campus_scope} 校区部门数据范围，并加锁复核 {@code sys_user} 活跃状态。</li>
     *   <li>参数校验：手工正则校验 {@code campus}（1~32 位）与 {@code key}（8~64 位），并由 {@code MiniPublicService#campus} 校验校区存在且已发布。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>参数格式不合法抛出 422；同 {@code Idempotency-Key} 更换校区重放抛出 409；无该校区权限抛出 403；校区未发布抛出 404；员工账号在并发期间停用抛出 401；</li>
     *   <li>使用 {@code new HashMap<>(...)} 传入 {@code mapper.insert(row)}，确保 MyBatis {@code useGeneratedKeys} 能成功写入 {@code invitation_id}；</li>
     *   <li>注意：此处幂等键正则为 {@code [A-Za-z0-9_-]{8,64}}，比绑定/预约接口的字符集更收紧（不含 {@code .} 和 {@code :}）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#invitation(Map, String)}（{@code POST /api/v1/staff/appointment-invitation}）。</li>
     *   <li>内部依赖：{@link VisitorAppointmentService#hash(Map)}、{@link #view(Map)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link RecruitLegacyWriteService#staff} / {@link RecruitLegacyWriteService#scope} → {@code MiniSessionService}、{@code RecruitLegacyWriteMapper#campusAllowed}（表 {@code recruit_campus_scope}）；</li>
     *       <li>{@link MiniIdentityMapper#upsertCommand} / {@link MiniIdentityMapper#lockCommand} / {@link MiniIdentityMapper#lockActiveStaff} / {@link MiniIdentityMapper#finishCommand} → 表 {@code channel_idempotency}、{@code sys_user}；</li>
     *       <li>{@link MiniPublicService#campus(String)} → 表 {@code doupi_recruit_campus}；</li>
     *       <li>{@link RecruitInvitationMapper#revoke} / {@link RecruitInvitationMapper#insert} / {@link RecruitInvitationMapper#owned} → 表 {@code recruit_invitation}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@link Result}（含 {@code replayed} 与新/重放的邀请码视图）给控制器，响应前端展示最新二维码。</li>
     * </ul></p>
     *
     * @param campus 目标校区编码（匹配 {@code [A-Za-z0-9_-]{1,32}}）
     * @param key    请求头 {@code Idempotency-Key}（匹配 {@code [A-Za-z0-9_-]{8,64}}）
     * @return 封装 {@code replayed} 标志与最新邀请码视图的 {@link Result}
     * @throws ServiceException 未登录或账号失效（401）、无权限或无校区范围（403）、校区不存在（404）、幂等键冲突（409）、参数无效（422）
     */
    @Transactional
    public Result rotate(String campus,String key) {
        var actor=staff.staff(PERMISSION);
        if(campus==null||!campus.matches("[A-Za-z0-9_-]{1,32}")||key==null||!key.matches("[A-Za-z0-9_-]{8,64}")) throw new ServiceException("校区或原请求键无效",422);
        String scope="STAFF:"+actor.getUserId(), action="APPOINTMENT_INVITATION",hash=VisitorAppointmentService.hash(Map.of("campusId",campus));
        commands.upsertCommand(scope,action,key,hash);var command=commands.lockCommand(scope,action,key);
        if(!hash.equals(command.hash())) throw new ServiceException("该请求键已用于其他校区",409);
        // 幂等重放时仅从收据读取 invitationId 再回查本人所属记录，确保返回实时状态与所属权隔离
        if(command.result()!=null) return new Result(true,view(mapper.owned(Long.parseLong(JSON.parseObject(command.result()).getString("invitationId")),actor.getUserId())));
        campuses.campus(campus);staff.scope(actor,PERMISSION,Map.of("campus_id",campus));
        if(commands.lockActiveStaff(actor.getUserId())==null) throw new ServiceException("员工账号已失效",401);
        // 先作废当前员工全部旧 ACTIVE 邀请码再插入新码，保证任意时刻至多存在一条有效邀请码
        mapper.revoke(actor.getUserId());
        // 必须传入可变 HashMap，供 MyBatis useGeneratedKeys 回填自增主键 invitation_id
        Map<String,Object> row=new HashMap<>(Map.of("user",actor.getUserId(),"campus",campus,"key",UUID.randomUUID().toString().replace("-","")));
        mapper.insert(row);long id=((Number)row.get("invitation_id")).longValue();
        commands.finishCommand(command.id(),200,JSON.toJSONString(Map.of("invitationId",Long.toString(id))));
        return new Result(false,view(mapper.owned(id,actor.getUserId())));
    }
    /**
     * 将数据库返回的邀请码下划线字段行映射为接口层驼峰结构视图。
     *
     * <p><b>核心业务逻辑：</b>将 {@code invitation_id} 转为字符串（符合 BIGINT 转字符串规范），并映射 {@code campusId}、{@code inviteKey}、{@code status}、{@code expiresAt}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；内部私有视图投影方法。</p>
     * <p><b>边界与异常处理：</b>当入参 {@code row} 为 {@code null} 或空 Map 时安全返回不可变空 Map {@code Map.of()}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #current()}、{@link #rotate(String, String)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库交互（纯内存 Map 字段投影）。</li>
     *   <li>返回流向：返回脱敏后的驼峰字段 Map 给 {@code current()} 或封装入 {@link Result} 返回控制器。</li>
     * </ul></p>
     *
     * @param row {@link RecruitInvitationMapper} 查询返回的下划线键名行 Map（可为 {@code null}）
     * @return 驼峰字段视图 Map；入参为空时返回空 Map
     */
    private Map<String,Object> view(Map<String,Object> row) {
        if(row==null||row.isEmpty()) return Map.of();
        return Map.of("invitationId",row.get("invitation_id").toString(),"campusId",row.get("campus_id"),"inviteKey",row.get("invite_key"),"status",row.get("status"),"expiresAt",row.get("expires_at"));
    }
}
