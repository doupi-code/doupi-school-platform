package com.doupi.recruit.service;

import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.MiniIdentityMapper.Identity;
import com.doupi.recruit.mapper.VisitorAppointmentMapper;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 微信小程序访客实名访校预约核心业务服务。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 业务服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 负责新版小程序端（{@code /api/v1}）访客访校预约的全生命周期管理，围绕“微信外部身份实名隔离 + 招生邀请码归属 + 并发名额锁 + 幂等命令账本”构建闭环，核心职责包括：
 * <ol>
 *   <li><b>实名访校预约创建（{@link #create}）：</b>校验家长与学生信息、大陆/国际手机号、预约日期窗口、招生老师邀请码有效性、校区发布锁与时段余量行锁，生成唯一预约单号与到校核销码（免审场景）并同步落库审计与访客通知；</li>
 *   <li><b>本人预约查询（{@link #mine}、{@link #detail}）：</b>严格以当前微信外部身份主键 {@code visitor_identity_id} 隔离数据，杜绝按自增主键遍历越权；</li>
 *   <li><b>双因子凭证查单（{@link #query}）：</b>同时核验本人微信身份、预约单号及 {@code querySecret}（恒定时间 SHA-256 摘要比对），防止单号泄露导致信息暴露；</li>
 *   <li><b>乐观锁预约取消（{@link #cancel}）：</b>基于 {@code querySecret}、{@code expectedVersion} 与幂等键安全取消处于 {@code PENDING}/{@code APPROVED} 状态的预约，立即作废到校核销码并释放名额；</li>
 *   <li><b>确定性载荷哈希工具（{@link #hash}）：</b>基于键有序序列化与 SHA-256 为模块内多个写接口提供一致的请求载荷摘要计算。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniSessionService}：实时核验并提取当前已登录微信外部身份 {@link Identity}；</li>
 *   <li>{@link VisitorAppointmentMapper}：执行校区悲观锁、活跃时段名额当前读、预约写入、本人归属查询、CAS 取消、操作审计与访客通知持久化；</li>
 *   <li>{@link MiniIdentityMapper}：读写 {@code channel_idempotency} 通道幂等命令账本；</li>
 *   <li>{@link MiniPublicService}：读取并严格解析学校预约开放天数、审核开关与时段配额规则（{@link AppointmentRules}）；</li>
 *   <li>{@link RecruitInvitationMapper}：共享锁定并核验招生老师二维码邀请密钥（{@code inviteKey}）在指定校区下的实时有效性；</li>
 *   <li>FastJSON2（{@link JSON}）、JDK {@link MessageDigest}（SHA-256 恒定时间摘要校验）、Spring {@link Transactional}。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 取代旧版匿名及手机号直查预约路径，作为微信小程序家长/访客预约、我的预约、预约详情、安全查单与取消预约的核心事务服务，
 * 保障弱网重试不重复扣减名额、取消后旧核销码绝不因重放而复活，以及前端 BIGINT 主键与敏感手机号的安全脱敏输出。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniPublicController}（{@code POST /api/v1/public/appointments} → {@link #create}、{@code GET /api/v1/visitor/appointments} → {@link #mine}、{@code GET /api/v1/visitor/appointments/{id}} → {@link #detail}、{@code POST /api/v1/public/appointments/query} → {@link #query}、{@code POST /api/v1/public/appointments/{id}/cancel} → {@link #cancel}）；</li>
 *       <li>{@code RecruitInvitationService#rotate(String, String)}（调用静态方法 {@link #hash(Map)} 计算校区轮换请求载荷摘要）；</li>
 *       <li>单元测试：{@code com.doupi.recruit.service.VisitorAppointmentServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniSessionService#externalIdentity()} → {@link MiniIdentityMapper#selectIdentity}（表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}）；</li>
 *       <li>{@link MiniIdentityMapper#upsertCommand}/{@link MiniIdentityMapper#lockCommand}/{@link MiniIdentityMapper#finishCommand}（表 {@code channel_idempotency}）；</li>
 *       <li>{@link RecruitInvitationMapper#active}（表 {@code recruit_invitation} 及权限联查表）；</li>
 *       <li>{@link MiniPublicService#rules()} → {@code MiniPublicMapper#config}（表 {@code doupi_recruit_config}）；</li>
 *       <li>{@link VisitorAppointmentMapper}（表 {@code doupi_recruit_campus}、{@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}，左联 {@code sys_user}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class VisitorAppointmentService {
    /**
     * 预约写命令统一执行结果值对象（不可变 {@code record}，不直接映射数据库表）。
     *
     * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
     * <b>所属分层：</b>{@code Service}（内部结果 DTO Record）</p>
     *
     * @param status   建议输出的 HTTP 状态码（新建预约为 {@code 201}，取消预约为 {@code 200}）
     * @param replayed 幂等重放标记（{@code true} 表示命中已有 {@code Idempotency-Key} 历史记录并返回最新刷新视图，{@code false} 表示首次执行写入）
     * @param data     经 {@link #view(Map)} 投影与脱敏后的预约详情 {@link Map}（含字符串化的 {@code appointmentId}/{@code campusId}、脱敏手机号 {@code parentPhoneMasked} 及按状态控制的 {@code checkInCode}）
     */
    public record Result(int status,boolean replayed,Map<String,Object> data) {}
    /** 微信小程序与后台实时会话服务，用于提取当前已认证的外部微信身份 */
    private final MiniSessionService sessions;
    /** 访客实名预约、名额行锁、审计与通知持久层 Mapper */
    private final VisitorAppointmentMapper mapper;
    /** 通道幂等命令账本 Mapper，用于占坑、锁定与固化写命令结果 */
    private final MiniIdentityMapper commands;
    /** 小程序公开内容与预约规则解析服务 */
    private final MiniPublicService publicSite;
    /** 招生老师邀请码核验 Mapper */
    private final com.doupi.recruit.mapper.RecruitInvitationMapper invitations;
    /**
     * 构造访客预约服务实例。
     *
     * <p><b>核心业务逻辑：</b>注入会话、预约持久化、幂等命令账本、公开规则及招生邀请码五个协作依赖。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限与 Bean Validation 注解（Spring 构造器注入）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring 容器初始化 {@link VisitorAppointmentService} Bean 或 {@code VisitorAppointmentServiceTest} 手动实例化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：保存五个只读依赖引用。</li>
     *   <li>返回流向：注入至 {@code MiniPublicController} 使用。</li>
     * </ul></p>
     *
     * @param sessions    实时会话服务
     * @param mapper      访客预约 Mapper
     * @param commands    通道幂等命令 Mapper
     * @param publicSite  公开规则服务
     * @param invitations 招生邀请码 Mapper
     */
    public VisitorAppointmentService(MiniSessionService sessions,VisitorAppointmentMapper mapper,
            MiniIdentityMapper commands,MiniPublicService publicSite,com.doupi.recruit.mapper.RecruitInvitationMapper invitations) {
        this.sessions=sessions;this.mapper=mapper;this.commands=commands;this.publicSite=publicSite;this.invitations=invitations;
    }
    /**
     * 提取并强制校验当前请求必须具备有效的微信外部身份。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 调用 {@link MiniSessionService#externalIdentity()} 实时核验外部身份及绑定一致性；若返回 {@code null}，立即抛出 HTTP 401 异常阻止匿名或失效会话访问。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：私有身份守卫方法，确保访客预约接口仅允许携带有效微信外部身份会话调用。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录、纯后台非微信账号或已撤销/改密失效的微信员工会话均视为无外部身份，统一抛出 HTTP 401 {@link ServiceException}（{@code "请使用本人微信登录"}）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create}、{@link #mine}、{@link #detail}、{@link #query}、{@link #cancel}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniSessionService#externalIdentity()} → {@link MiniIdentityMapper#selectIdentity} → 查询表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}。</li>
     *   <li>返回流向：返回通过实时核验的 {@link Identity} 给上层业务方法获取 {@code identity_id} 与 {@code openid}（{@code subjectId}）。</li>
     * </ul></p>
     *
     * @return 当前有效的微信外部身份投影 {@link Identity}
     * @throws ServiceException 当外部身份缺失或已失效时抛出状态码 {@code 401} 的业务异常
     */
    private Identity actor() {
        Identity actor=sessions.externalIdentity();
        if(actor==null) throw problem(401,"请使用本人微信登录"); return actor;
    }
    /**
     * 提交一条实名绑定微信身份的访校预约（含招生邀请码归属、并发名额锁与幂等保护）。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link #actor()} 校验当前微信外部身份；</li>
     *   <li>校验并提取必填文本字段 {@code parentName}、{@code studentName}、{@code studentGrade}（1~64 字符）与 {@code parentPhone}（11~16 位，匹配 {@code \+?[0-9]{11,15}}）；</li>
     *   <li>校验 {@code campusId}（1~32）、{@code timeSlot}（1~64）、{@code visitDate}（精确 10 位并成功解析为 {@link LocalDate}）、{@code querySecret}（43~128 位 URL 安全字符）与可选 {@code remark}（空转为 {@code ""}，否则 0~500 字符）；</li>
     *   <li>进入 {@link #command} 幂等控制块（作用域 {@code IDENTITY:{id}}，动作 {@code APPOINTMENT_CREATE}，成功状态码 {@code 201}），先校验并锁定幂等记录防止同键篡改载荷或重复入库；</li>
     *   <li>首次执行闭包内：校验 32 位小写十六进制 {@code inviteKey} 并调用 {@link RecruitInvitationMapper#active} 加共享锁核验邀请码与校区/老师权限有效性，记录 {@code invitation_id} 与 {@code inviter_user_id}；</li>
     *   <li>读取 {@link MiniPublicService#rules()}，以东八区（{@code Asia/Shanghai}）当前日期为基准校验 {@code visitDate} 落在 {@code [today, today + openDaysAhead]} 内，且所选时段配额大于 0；</li>
     *   <li>先调用 {@link VisitorAppointmentMapper#lockCampus} 悲观锁校区行，再调用 {@link VisitorAppointmentMapper#activeIds} 当前读锁定同时段活跃预约并检查是否已满；</li>
     *   <li>依据 {@code needAudit} 决定初始状态为 {@code PENDING} 或 {@code APPROVED}（免审时生成 32 位无连字符核销码 {@code check_in_code}），生成 {@code A} 前缀 29 位预约单号与 {@code querySecret} SHA-256 摘要后写入预约主表、审计表与通知表；</li>
     *   <li>固化幂等收据 {@code {"appointmentId":"..."}} 并加锁回查 {@link #view} 脱敏视图返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@link Transactional}，确保幂等锁、邀请码共享锁、校区锁、名额当前读、预约写入、审计、通知及幂等收据在单一事务内原子提交或回滚。</li>
     *   <li>权限校验：方法内通过 {@link #actor()} 强制校验已登录微信外部身份（401），无需后台员工权限。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；方法内逐项手工严格校验所有字段格式、日期合法性、{@code querySecret}、{@code inviteKey} 与 {@code Idempotency-Key}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未登录返回 401；字段缺失/超长/手机号或日期格式非法/邀请码无效过期/超出开放日期或时段未开放/缺幂等键均抛出 422；</li>
     *   <li>同 {@code Idempotency-Key} 搭配不同请求体返回 409；时段名额已满返回 409；校区未发布或不存在返回 404；预约规则缺失返回 503；</li>
     *   <li>幂等重放时跳过重复插库与规则/名额校验，仅回查当前最新预约状态（如已取消则不再返回 {@code checkInCode}）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）；单元测试 {@code VisitorAppointmentServiceTest}。</li>
     *   <li>内部依赖：{@link #actor()}、{@link #text}、{@link #proof}、{@link #command}、{@link #digest}、{@link #hash}、{@link #problem}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}/{@code finishCommand} → 表 {@code channel_idempotency}；</li>
     *       <li>{@link RecruitInvitationMapper#active} → 表 {@code recruit_invitation} 及权限关联表；</li>
     *       <li>{@link MiniPublicService#rules()} → {@code MiniPublicMapper#config} → 表 {@code doupi_recruit_config}；</li>
     *       <li>{@link VisitorAppointmentMapper#lockCampus}/{@code activeIds}/{@code insert}/{@code audit}/{@code notifyVisitor}/{@code owned} → 表 {@code doupi_recruit_campus}、{@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}、{@code sys_user}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@link Result}（状态 {@code 201}、{@code replayed} 与脱敏视图），由 {@code MiniPublicController#create} 包装为 {@code ApiV1Response} 输出给小程序前端。</li>
     * </ul></p>
     *
     * @param body 预约表单载荷，必含 {@code parentName}、{@code studentName}、{@code studentGrade}、{@code parentPhone}、{@code campusId}、{@code timeSlot}、{@code visitDate}、{@code querySecret}、{@code inviteKey}，可选 {@code remark}
     * @param key  请求头 {@code Idempotency-Key}（8~64 位 {@code [A-Za-z0-9_-]} 字符），用于保证弱网重试不重复创建预约
     * @return 封装 HTTP {@code 201} 状态、幂等重放标记及脱敏后预约详情的 {@link Result}
     */
    @Transactional
    public Result create(Map<String,Object> body,String key) {
        Identity actor=actor();
        Map<String,Object> values=new LinkedHashMap<>();
        for(String field:List.of("parentName","studentName","studentGrade")) values.put(field,text(body,field,1,64));
        String phone=text(body,"parentPhone",11,16);
        if(!phone.matches("\\+?[0-9]{11,15}")) throw problem(422,"联系电话格式无效");
        String campus=text(body,"campusId",1,32),slot=text(body,"timeSlot",1,64),date=text(body,"visitDate",10,10);
        LocalDate visit;
        try { visit=LocalDate.parse(date); } catch(RuntimeException ex) { throw problem(422,"预约日期无效"); }
        String secret=proof(body),remark=body.get("remark")==null?"":text(body,"remark",0,500);
        values.putAll(Map.of("parentPhone",phone,"campusId",campus,"timeSlot",slot,"visitDate",date,"remark",remark));
        return command(actor.id(),"APPOINTMENT_CREATE",key,body,201,()->{
            // 先校验邀请码归属并加共享锁，避免无有效老师邀请来源的请求直接占锁或绕过招生归因
            String inviteKey=text(body,"inviteKey",32,32);
            if(!inviteKey.matches("[a-f0-9]{32}")) throw problem(422,"请重新扫描招生老师的有效二维码");
            Map<String,Object> invitation=invitations.active(inviteKey,campus);
            if(invitation==null||invitation.isEmpty()) throw problem(422,"招生二维码无效、已过期或不适用于该校区，请联系老师重新获取");
            values.put("invitation_id",invitation.get("invitation_id"));
            values.put("inviter_user_id",invitation.get("staff_user_id"));
            AppointmentRules rules=publicSite.rules();
            // 业务日历按学校所在东八区日期判断可约窗口，避免 UTC 跨零点导致当天或最后一天边界偏移
            LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
            if(visit.isBefore(today)||visit.isAfter(today.plusDays(rules.openDaysAhead()))) throw problem(422,"日期不在开放预约范围");
            int quota=rules.quota(slot); if(quota==0) throw problem(422,"该时段未开放预约");
            // 必须先对校区行加排他锁再执行 activeIds 当前读，防止 Repeatable Read 下空时段并发穿刺超卖
            Map<String,Object> c=mapper.lockCampus(campus); if(c==null) throw problem(404,"校区未开放预约");
            if(mapper.activeIds(campus,date,slot).size()>=quota) throw problem(409,"该时段预约已满，请选择其他时段");
            String status=rules.needAudit()?"PENDING":"APPROVED";
            // 单号截断至 29 位（'A'+28位十六进制）匹配表字段长度；仅无需审核直接通过时才提前发放核销码
            values.putAll(Map.of("appointment_no","A"+UUID.randomUUID().toString().replace("-","").substring(0,28),
                    "identity",actor.id(),"proof_hash",digest(secret),"openid",actor.subjectId(),"status",status,
                    "campus_name",c.get("campus_name"),"key",key,"actor","IDENTITY:"+actor.id(),"payload_hash",hash(body)));
            values.put("check_in_code",status.equals("APPROVED")?UUID.randomUUID().toString().replace("-",""):null);
            mapper.insert(values); long id=((Number)values.get("appointment_id")).longValue();
            mapper.audit(id,actor.id(),"CREATE",null,status,"本人提交访校预约");
            mapper.notifyVisitor(id,actor.id(),"预约已登记",rules.needAudit()?"请在本人预约查看确认结果，待确认不代表已安排接待。":"请在本人预约查看到校安排。");
            return id;
        });
    }
    /**
     * 查询当前微信外部身份名下的本人访校预约列表（最多最近 100 条）。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 提取当前微信外部身份主键，调用 {@link VisitorAppointmentMapper#mine(long)} 按主键倒序查询本人预约，并逐条通过 {@link #view(Map)} 转为脱敏驼峰视图，包装为 {@code {"items": [...]}} 返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：通过 {@link #actor()} 强制校验微信登录态，Mapper SQL 以 {@code visitor_identity_id = #{identity}} 严格隔离行数据。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录抛出 401 {@link ServiceException}；名下暂无预约时返回 {@code items: []}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#mine()}（{@code GET /api/v1/visitor/appointments}）；单元测试 {@code VisitorAppointmentServiceTest}。</li>
     *   <li>内部依赖：{@link #actor()}、{@link #view(Map)}。</li>
     *   <li>下游交互：{@link VisitorAppointmentMapper#mine(long)} → {@code VisitorAppointmentMapper.xml#mine} → 只读查询表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回包含 {@code items} 列表的 {@link Map} 至控制器组装 {@code ApiV1Response}。</li>
     * </ul></p>
     *
     * @return 含键 {@code items} 的不可变 {@link Map}，值为脱敏后的本人预约列表
     */
    public Map<String,Object> mine() {
        long identity=actor().id(); return Map.of("items",mapper.mine(identity).stream().map(this::view).toList());
    }
    /**
     * 按预约主键 ID 查询当前微信外部身份名下的单条预约详情。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 校验当前微信外部身份后，无锁调用 {@link VisitorAppointmentMapper#owned(long, long, boolean)} 同时匹配 {@code appointment_id} 与 {@code visitor_identity_id}，
     * 经 {@link #required(Map)} 判空后由 {@link #view(Map)} 投影返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（{@code lock = false} 只读查询）。</li>
     *   <li>权限校验：强制校验 {@link #actor()} 且在 SQL 层绑定 {@code visitor_identity_id} 归属，防止 ID 遍历越权。</li>
     *   <li>参数校验：无 Bean Validation；{@code id} 由控制器路径变量解析为 {@code long}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录抛出 401；记录不存在或归属其他微信身份时，{@link #required} 统一抛出 HTTP 404（避免泄露他人记录是否存在）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#detail(long)}（{@code GET /api/v1/visitor/appointments/{id}}）；单元测试 {@code VisitorAppointmentServiceTest}。</li>
     *   <li>内部依赖：{@link #actor()}、{@link #required(Map)}、{@link #view(Map)}。</li>
     *   <li>下游交互：{@link VisitorAppointmentMapper#owned(long, long, boolean)} → {@code VisitorAppointmentMapper.xml#owned} → 查询表 {@code doupi_recruit_appointment} 左联 {@code sys_user}。</li>
     *   <li>返回流向：返回脱敏后的单条预约详情 {@link Map} 至控制器输出。</li>
     * </ul></p>
     *
     * @param id 预约主键 {@code appointment_id}
     * @return 脱敏并字符串化标识后的本人预约详情 {@link Map}
     * @throws ServiceException 未登录抛出 {@code 401}；记录不存在或非本人预约抛出 {@code 404}
     */
    public Map<String,Object> detail(long id) { return view(required(mapper.owned(id,actor().id(),false))); }
    /**
     * 凭本人微信身份、预约单号与查单密钥（{@code querySecret}）核验查询单条预约详情。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>校验当前微信外部身份；</li>
     *   <li>校验 {@code appointmentNo}（1~32 字符）与 {@code querySecret}（43~128 位安全字符）格式；</li>
     *   <li>按单号与本人身份调用 {@link VisitorAppointmentMapper#byNumber(String, long)} 查询记录，不存在则抛 404；</li>
     *   <li>调用 {@link #verifyProof(Map, Map)} 执行恒定时间摘要比对，通过后返回 {@link #view(Map)} 脱敏详情。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：在本人微信身份归属基础上叠加 {@code querySecret} 双重凭证校验。</li>
     *   <li>参数校验：手工校验 {@code appointmentNo} 与 {@code querySecret} 长度及字符集。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录抛出 401；参数格式不合规抛出 422；单号不存在、非本人归属或密钥不匹配统一抛出 404。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#query(Map)}（{@code POST /api/v1/public/appointments/query}）。</li>
     *   <li>内部依赖：{@link #actor()}、{@link #text}、{@link #proof}、{@link #required}、{@link #verifyProof}、{@link #view}。</li>
     *   <li>下游交互：{@link VisitorAppointmentMapper#byNumber(String, long)} → 查询表 {@code doupi_recruit_appointment} 左联 {@code sys_user}。</li>
     *   <li>返回流向：返回脱敏预约详情 {@link Map} 给控制器包装响应。</li>
     * </ul></p>
     *
     * @param body 查单请求体，须包含 {@code appointmentNo} 与 {@code querySecret}
     * @return 校验通过的预约详情 {@link Map}
     * @throws ServiceException 参数无效抛 {@code 422}；身份缺失抛 {@code 401}；查无此单或凭证不匹配抛 {@code 404}
     */
    public Map<String,Object> query(Map<String,Object> body) {
        long identity=actor().id(); String no=text(body,"appointmentNo",1,32); proof(body);
        Map<String,Object> row=required(mapper.byNumber(no,identity)); verifyProof(row,body); return view(row);
    }
    /**
     * 凭本人身份、查单密钥与乐观锁版本号幂等取消本人预约。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>校验当前微信身份、{@code querySecret}、{@code appointmentNo}（1~32）、{@code reason}（1~500）及非负整数 {@code expectedVersion}；</li>
     *   <li>构造包含 {@code appointmentId} 的规范化载荷 {@code TreeMap}，交由 {@link #command} 执行动作 {@code APPOINTMENT_CANCEL} 幂等加锁；</li>
     *   <li>首次执行闭包内：调用 {@link VisitorAppointmentMapper#owned} 加 {@code FOR UPDATE} 行锁获取预约，调用 {@link #verifyProof} 校验查单凭证；</li>
     *   <li>校验当前状态必须为 {@code PENDING} 或 {@code APPROVED}（已取消、已驳回或已核销均拒绝），随后校验数据库版本等于 {@code expectedVersion} 并执行 CAS 更新 {@link VisitorAppointmentMapper#cancel}（置 {@code CANCELLED} 且清空 {@code check_in_code}）；</li>
     *   <li>写入 {@code CANCEL} 审计流水与“原到校凭证已失效”访客通知，并刷新返回最新视图。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@link Transactional}，保障幂等命令占位锁、预约行锁、CAS 取消、审计记录、通知投递与幂等收据原子提交。</li>
     *   <li>权限校验：强制校验微信外部身份（401）、行归属 {@code visitor_identity_id} 与 {@code querySecret} 密钥摘要。</li>
     *   <li>参数校验：方法内手工校验请求体各字段、版本号类型及 {@code Idempotency-Key}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>将路径参数 {@code id} 合入幂等载荷 {@code payload}，防止同一 {@code Idempotency-Key} 跨不同预约 ID 误重放；</li>
     *   <li>记录不存在、非本人所有或 {@code querySecret} 不匹配返回 404；状态不可取消、版本号过期或 CAS 影响行数不为 1 返回 409。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#cancel}（{@code POST /api/v1/public/appointments/{id}/cancel}）。</li>
     *   <li>内部依赖：{@link #actor()}、{@link #proof}、{@link #text}、{@link #version}、{@link #command}、{@link #required}、{@link #verifyProof}、{@link #problem}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}/{@code finishCommand} → 表 {@code channel_idempotency}；</li>
     *       <li>{@link VisitorAppointmentMapper#owned}/{@code cancel}/{@code audit}/{@code notifyVisitor} → 表 {@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}、{@code sys_user}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@link Result}（状态 {@code 200}、{@code replayed} 与已更新为 {@code CANCELLED} 的最新视图）。</li>
     * </ul></p>
     *
     * @param id   待取消预约的主键 {@code appointment_id}
     * @param body 取消请求体，须包含 {@code appointmentNo}、{@code querySecret}、{@code reason}、{@code expectedVersion}
     * @param key  请求头 {@code Idempotency-Key}（8~64 位安全字符）
     * @return 封装 HTTP {@code 200}、幂等重放标记及取消后最新预约视图的 {@link Result}
     */
    @Transactional
    public Result cancel(long id,Map<String,Object> body,String key) {
        long identity=actor().id(); proof(body); text(body,"appointmentNo",1,32);
        String reason=text(body,"reason",1,500); long version=version(body.get("expectedVersion"));
        // 将路径中的 appointmentId 并入幂等签名载荷，避免同一 Idempotency-Key 被用于取消另一条预约时误判为合法重放
        Map<String,Object> payload=new TreeMap<>(body); payload.put("appointmentId",Long.toString(id));
        return command(identity,"APPOINTMENT_CANCEL",key,payload,200,()->{
            Map<String,Object> row=required(mapper.owned(id,identity,true)); verifyProof(row,body);
            String status=String.valueOf(row.get("status"));
            if(!List.of("PENDING","APPROVED").contains(status)) throw problem(409,"预约状态已变更，请刷新后查看");
            if(((Number)row.get("version")).longValue()!=version || mapper.cancel(id,identity,version,reason)!=1)
                throw problem(409,"预约已变更，请刷新后重试");
            mapper.audit(id,identity,"CANCEL",status,"CANCELLED",reason);
            mapper.notifyVisitor(id,identity,"预约已取消","原到校凭证已失效。"); return id;
        });
    }
    /**
     * 访客写命令通用通道幂等执行框架（占坑 → 锁定 → 冲突校验 → 首次写入或状态刷新重放）。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>校验 {@code key} 必须非空且匹配 {@code [A-Za-z0-9_-]{8,64}}；</li>
     *   <li>构造 {@code "IDENTITY:" + identity} 作用域并计算归一化请求载荷的 SHA-256 摘要 {@code hash}；</li>
     *   <li>调用 {@link MiniIdentityMapper#upsertCommand} 无冲突占坑，再调用 {@link MiniIdentityMapper#lockCommand} 加排他锁读取命令记录；</li>
     *   <li>比对库中 {@code cmd.hash()} 与本次 {@code hash}，不一致说明同键复用了不同请求内容，抛出 409；</li>
     *   <li>若 {@code cmd.result() != null} 则判定为重放（解析已有 {@code appointmentId}），否则执行 {@code write.get()} 落地业务并调用 {@link MiniIdentityMapper#finishCommand} 仅保存最小收据 {@code {"appointmentId":"..."}}；</li>
     *   <li>无论是否重放，最后统一调用 {@link VisitorAppointmentMapper#owned(long, long, boolean)}（{@code lock = true}）实时读取当前预约行并投影返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：依赖外层 {@link #create} / {@link #cancel} 的 {@code @Transactional} 事务持有行锁与回滚边界。</li>
     *   <li>权限校验：幂等作用域按 {@code IDENTITY:{identity}} 隔离，防止跨用户读取或碰撞他人幂等结果。</li>
     *   <li>参数校验：显式正则校验 {@code key} 格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code cmd == null} 时抛出 HTTP 503，防止幂等底座异常时放行非幂等写库；</li>
     *   <li>并发同键重试时，后到事务在 {@code lockCommand} 阻塞等待首个事务提交后直接读取 {@code result} 进入重放分支；</li>
     *   <li>只缓存稳定的 {@code appointmentId} 而不缓存易过期的 {@code checkInCode}，保证预约被取消后重放原创建请求仍只展示已作废状态。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create(Map, String)}、{@link #cancel(long, Map, String)}。</li>
     *   <li>内部依赖：{@link #hash(Map)}、{@link #view(Map)}、{@link #required(Map)}、{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}/{@code finishCommand}（表 {@code channel_idempotency}）、{@link VisitorAppointmentMapper#owned}（表 {@code doupi_recruit_appointment}）。</li>
     *   <li>返回流向：返回封装完整视图与 {@code replayed} 标志的 {@link Result} 给 {@link #create}/{@link #cancel}。</li>
     * </ul></p>
     *
     * @param identity 当前微信外部身份主键 {@code identity_id}
     * @param action   业务动作编码（{@code "APPOINTMENT_CREATE"} 或 {@code "APPOINTMENT_CANCEL"}）
     * @param key      客户端提交的 {@code Idempotency-Key}
     * @param payload  用于生成确定性摘要的请求载荷 {@link Map}
     * @param status   建议 HTTP 状态码（201 或 200）
     * @param write    首次执行实际写库逻辑并返回 {@code appointment_id} 的回调闭包
     * @return 执行或幂等重放后的 {@link Result}
     */
    private Result command(long identity,String action,String key,Map<String,Object> payload,int status,Supplier<Long> write) {
        if(key==null || !key.matches("[A-Za-z0-9_-]{8,64}")) throw problem(422,"缺少有效的原请求幂等键");
        String scope="IDENTITY:"+identity,hash=hash(payload);
        commands.upsertCommand(scope,action,key,hash);
        var cmd=commands.lockCommand(scope,action,key);
        if(cmd==null) throw problem(503,"预约服务暂不可用");
        if(!hash.equals(cmd.hash())) throw problem(409,"该请求键已用于其他内容，请先核对原请求结果");
        boolean replay=cmd.result()!=null;
        long id=replay?Long.parseLong(JSON.parseObject(cmd.result()).getString("appointmentId")):write.get();
        // Store only the stable receipt, never an effective check-in credential or query proof.
        // Replays refresh current state so cancellation cannot resurrect an old credential.
        // 仅持久化稳定单据主键，绝不在幂等表快照 checkInCode，防止预约取消后重放创建请求复活旧核销码
        if(!replay) commands.finishCommand(cmd.id(),status,JSON.toJSONString(Map.of("appointmentId",Long.toString(id))));
        return new Result(status,replay,view(required(mapper.owned(id,identity,true))));
    }
    /**
     * 校验查单单号与 {@code querySecret} 密钥摘要是否与数据库记录一致。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 提取并校验 {@code querySecret} 格式，对比记录中的 {@code appointment_no} 与请求 {@code appointmentNo}，
     * 检查 {@code public_access_token_hash} 非空，并使用 {@link MessageDigest#isEqual(byte[], byte[])} 对 SHA-256 十六进制摘要执行恒定时间比对。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；内部安全核验方法；由 {@link #proof(Map)} 校验 {@code querySecret} 格式。</p>
     * <p><b>边界与异常处理：</b>
     * 使用 {@code MessageDigest.isEqual} 防止基于响应耗时的侧信道计时攻击；单号不匹配、摘要缺失或比对失败均统一抛出 HTTP 404（{@code "预约不存在或凭证无效"}）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #query(Map)}、{@link #cancel(long, Map, String)}。</li>
     *   <li>内部依赖：{@link #proof(Map)}、{@link #digest(String)}、{@link #problem(int, String)}。</li>
     *   <li>下游交互：无数据库访问（纯内存凭证核验）。</li>
     *   <li>返回流向：校验通过正常返回；不通过抛出 404 {@link ServiceException} 中断流程。</li>
     * </ul></p>
     *
     * @param row  数据库查询出的预约行记录（需包含 {@code appointment_no} 与 {@code public_access_token_hash}）
     * @param body 客户端请求体（需包含 {@code appointmentNo} 与 {@code querySecret}）
     * @throws ServiceException 当单号不匹配、存储哈希为空或密钥摘要比对失败时抛出 {@code 404}
     */
    private static void verifyProof(Map<String,Object> row,Map<String,Object> body) {
        String secret=proof(body);
        // 采用恒定时间字节比较，避免普通 String.equals 短路泄漏哈希比对时序特征
        if(!Objects.equals(row.get("appointment_no"),body.get("appointmentNo")) || row.get("public_access_token_hash")==null
                || !MessageDigest.isEqual(digest(secret).getBytes(StandardCharsets.US_ASCII),row.get("public_access_token_hash").toString().getBytes(StandardCharsets.US_ASCII)))
            throw problem(404,"预约不存在或凭证无效");
    }
    /**
     * 校验查询返回的预约行非空，为空时统一抛出 404 资源不存在异常。
     *
     * <p><b>核心业务逻辑步骤：</b>若 {@code row} 为 {@code null} 或空 {@link Map}，抛出 HTTP 404 {@link ServiceException}；否则原样返回 {@code row}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有判空兜底辅助方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #detail}、{@link #query}、{@link #cancel}、{@link #command}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回非空原始预约行 {@link Map} 给后续校验或 {@link #view} 投影。</li>
     * </ul></p>
     *
     * @param row Mapper 查询返回的预约记录（可为 {@code null}）
     * @return 非空的原始预约行 {@link Map}
     * @throws ServiceException 当记录为空时抛出状态码 {@code 404} 的业务异常
     */
    private static Map<String,Object> required(Map<String,Object> row) { if(row==null||row.isEmpty()) throw problem(404,"预约不存在或凭证无效"); return row; }
    /**
     * 将数据库蛇形字段预约记录安全投影并脱敏为面向前端的驼峰视图。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>按白名单字段表映射 12 个展示字段，并将 {@code appointment_id} 与 {@code campus_id} 转为字符串以防前端 JavaScript 丢失 BIGINT 精度；</li>
     *   <li>对 {@code parent_phone} 执行掩码脱敏（长度大于 7 位保留前 3 后 4 位，中间替换为 {@code "****"}，否则统一脱敏为 {@code "***"}）；</li>
     *   <li>仅当预约状态为 {@code "APPROVED"} 时输出 {@code checkInCode}，其余状态（如 {@code PENDING}/{@code CANCELLED}/{@code VERIFIED}/{@code REJECTED}）一律置为 {@code null}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；包级可见纯内存投影方法（供同包测试或内部调用，不包含 {@code public_access_token_hash}、{@code openid} 等敏感列）。</p>
     * <p><b>边界与异常处理：</b>当列表查询（如 {@link #mine}）未查某些详情字段时，{@code row.get(...)} 为 {@code null} 并保留键输出；{@code parent_phone} 缺失时安全脱敏为 {@code "***"}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #mine()}、{@link #detail(long)}、{@link #query(Map)}、{@link #command}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库交互。</li>
     *   <li>返回流向：返回有序 {@link LinkedHashMap} 视图给控制器最终序列化为 JSON 响应体。</li>
     * </ul></p>
     *
     * @param row 原始数据库预约行 {@link Map}（不可为 {@code null}）
     * @return 仅包含前端安全展示字段的驼峰 {@link LinkedHashMap}
     */
    Map<String,Object> view(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>();
        String[][] fields={{"appointment_id","appointmentId"},{"appointment_no","appointmentNo"},{"status","status"},
            {"student_name","studentName"},{"student_grade","studentGrade"},{"campus_id","campusId"},{"campus_name","campusName"},
            {"visit_date","visitDate"},{"time_slot","timeSlot"},{"version","version"},{"assigned_teacher_name","assignedTeacherName"},{"verified_at","verifiedAt"}};
        // 统一将 BIGINT 标识转换为字符串，避免前端 JSON 解析大整数溢出；同时通过白名单剔除凭证哈希与 openid 等敏感字段
        for(String[] f:fields) out.put(f[1],f[0].equals("appointment_id")||f[0].equals("campus_id")?Objects.toString(row.get(f[0]),null):row.get(f[0]));
        String phone=Objects.toString(row.get("parent_phone"),"");
        out.put("parentPhoneMasked",phone.length()>7?phone.substring(0,3)+"****"+phone.substring(phone.length()-4):"***");
        // 仅已确认（APPROVED）状态暴露到校核销码，待确认、已取消或已核销状态均返回 null
        out.put("checkInCode","APPROVED".equals(row.get("status"))?row.get("check_in_code"):null);
        return out;
    }
    /**
     * 对请求载荷 {@link Map} 按键字典序归一化后计算 SHA-256 十六进制摘要。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 使用 {@link TreeMap} 对顶层键值按自然序排序，通过 {@link JSON#toJSONString(Object)} 序列化为确定性 JSON 字符串，再委托 {@link #digest(String)} 计算 64 位小写十六进制摘要。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；公有静态无状态工具方法。</p>
     * <p><b>边界与异常处理：</b>因使用 {@link TreeMap}，入参 {@code body} 不得为 {@code null} 且顶层键不得为 {@code null}，否则将抛出 {@link NullPointerException}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create}、{@link #command}；{@link RecruitInvitationService#rotate(String, String)}；单元测试 {@code VisitorAppointmentServiceTest}。</li>
     *   <li>内部依赖：{@link #digest(String)}、{@link JSON#toJSONString(Object)}。</li>
     *   <li>下游交互：无数据库访问。</li>
     *   <li>返回流向：返回 64 位 SHA-256 十六进制摘要字符串，存入 {@code channel_idempotency.payload_hash} 或 {@code doupi_recruit_appointment.payload_hash} 用于防篡改比对。</li>
     * </ul></p>
     *
     * @param body 待计算摘要的请求参数 {@link Map}（非空且不含 {@code null} 键）
     * @return 64 位小写十六进制 SHA-256 摘要字符串
     */
    public static String hash(Map<String,Object> body) { return digest(JSON.toJSONString(new TreeMap<>(body))); }
    /**
     * 计算给定 UTF-8 字符串的 SHA-256 十六进制摘要。
     *
     * <p><b>核心业务逻辑步骤：</b>获取 {@code SHA-256} 摘要实例对 UTF-8 字节数组计算哈希并格式化为小写十六进制串。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有加密摘要辅助方法。</p>
     * <p><b>边界与异常处理：</b>标准 JVM 必定内置 {@code SHA-256} 算法；若运行环境极端缺失则包装为 {@link IllegalStateException} 抛出。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create}、{@link #verifyProof}、{@link #hash}。</li>
     *   <li>内部依赖：{@link MessageDigest#getInstance(String)}、{@link HexFormat#formatHex(byte[])}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回 64 位小写十六进制字符串用于存库与摘要比对。</li>
     * </ul></p>
     *
     * @param value 待摘要的原始字符串
     * @return SHA-256 小写十六进制摘要（64 字符）
     */
    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    /**
     * 提取并严格校验查单/取消凭证 {@code querySecret} 格式。
     *
     * <p><b>核心业务逻辑步骤：</b>先调用 {@link #text} 校验长度在 43~128 之间（满足 256-bit Base64URL 密钥最小熵长度），再正则校验仅包含 {@code [A-Za-z0-9_-]}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有凭证格式校验方法。</p>
     * <p><b>边界与异常处理：</b>缺失、过短（小于 43 位）、过长（大于 128 位）或含非法字符时抛出 HTTP 422 {@link ServiceException}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create}、{@link #query}、{@link #cancel}、{@link #verifyProof}。</li>
     *   <li>内部依赖：{@link #text(Map, String, int, int)}、{@link #problem(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回去除首尾空白后的合法 {@code querySecret} 原文供哈希入库或比对。</li>
     * </ul></p>
     *
     * @param body 请求体 {@link Map}
     * @return 校验通过的 {@code querySecret} 字符串
     * @throws ServiceException 格式无效时抛出 {@code 422}
     */
    private static String proof(Map<String,Object> body) { String proof=text(body,"querySecret",43,128); if(!proof.matches("[A-Za-z0-9_-]{43,128}")) throw problem(422,"查询凭证格式无效"); return proof; }
    /**
     * 解析并校验乐观锁版本号 {@code expectedVersion} 必须为非负精确整数。
     *
     * <p><b>核心业务逻辑步骤：</b>确认入参为 {@link Number}，使用 {@link java.math.BigDecimal#longValueExact()} 转换（拦截小数与溢出）并要求大于等于 {@code 0}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有版本号校验方法。</p>
     * <p><b>边界与异常处理：</b>缺失或非数字抛 422 {@code "缺少预约版本"}；含小数、溢出或负数抛 422 {@code "预约版本无效"}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #cancel(long, Map, String)}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回非负 {@code long} 版本号用于与数据库行 {@code version} 进行 CAS 匹配。</li>
     * </ul></p>
     *
     * @param value 请求体中的 {@code expectedVersion} 原始对象
     * @return 合法的非负长整型版本号
     * @throws ServiceException 缺失或非合法非负整数时抛出 {@code 422}
     */
    private static long version(Object value) {
        if(!(value instanceof Number)) throw problem(422,"缺少预约版本");
        // 使用 longValueExact 拒绝浮点小数版本号（如 1.5），防止隐式截断引起误判
        try { long n=new java.math.BigDecimal(value.toString()).longValueExact(); if(n<0) throw new ArithmeticException(); return n; }
        catch(ArithmeticException e) { throw problem(422,"预约版本无效"); }
    }
    /**
     * 从请求体中提取字符串字段、去除首尾空白并校验长度闭区间 {@code [min, max]}。
     *
     * <p><b>核心业务逻辑步骤：</b>校验值必须为 {@link String}，经 {@code trim()} 后长度须满足 {@code min <= len <= max}，否则抛 HTTP 422。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有通用文本校验方法。</p>
     * <p><b>边界与异常处理：</b>字段缺失、非字符串（如数字/布尔/对象）、全空白或长度越界均抛出 HTTP 422。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create}、{@link #query}、{@link #cancel}、{@link #proof}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回裁剪首尾空白后的合法字符串。</li>
     * </ul></p>
     *
     * @param body 请求体 {@link Map}
     * @param key  待校验的字段键名
     * @param min  最小允许长度（含）
     * @param max  最大允许长度（含）
     * @return 去除首尾空白后的合规字符串
     * @throws ServiceException 字段缺失、类型不符或长度越界时抛出 {@code 422}
     */
    private static String text(Map<String,Object> body,String key,int min,int max) {
        Object value=body.get(key); if(!(value instanceof String s)||s.trim().length()<min||s.trim().length()>max) throw problem(422,"请检查预约信息："+key); return s.trim();
    }
    /**
     * 构造携带精确 HTTP 状态码与语义提示信息的平台业务异常。
     *
     * <p><b>核心业务逻辑步骤：</b>实例化并返回 {@code new ServiceException(msg, code)}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有异常工厂方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类所有参数校验、鉴权、并发锁冲突与业务拒绝分支。</li>
     *   <li>内部依赖：{@link ServiceException}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：抛出后触发当前 {@code @Transactional} 回滚，并由 {@code MiniPublicController#problem(ServiceException)} 转为标准 {@code ApiV1Response}。</li>
     * </ul></p>
     *
     * @param code HTTP 状态码（如 {@code 401}、{@code 404}、{@code 409}、{@code 422}、{@code 503}）
     * @param msg  面向用户的中文业务错误提示
     * @return 构造好的 {@link ServiceException} 实例
     */
    private static ServiceException problem(int code,String msg) { return new ServiceException(msg,code); }
}
