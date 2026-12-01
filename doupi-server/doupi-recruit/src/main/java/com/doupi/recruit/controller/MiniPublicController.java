package com.doupi.recruit.controller;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.service.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 微信小程序新版（{@code /api/v1}）招生门户、预约及招生邀请码控制器
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Controller}（Spring MVC REST 控制器层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 作为微信小程序端升级后的主业务 API 控制器（统一前缀 {@code /api/v1}），全面替代旧版匿名/手机号预约接口，提供：
 * <ol>
 *   <li>公开校区名录、校区详情与预约开放规则查询（{@code /public/campuses*}、{@code /public/appointment-rules}）；</li>
 *   <li>学校招生员工专属邀请码（二维码密钥）查看与轮换（{@code /staff/appointment-invitation}）；</li>
 *   <li>绑定本人微信外部身份（{@code sys_external_identity}）的访校预约提交、本人预约列表/详情查看、凭证核验查单与乐观锁取消（{@code /public/appointments*}、{@code /visitor/appointments*}）；</li>
 *   <li>基于 Redis Lua 脚本的滑动/固定窗口频控限流、{@code Idempotency-Key} 幂等结果回放标记以及全局受控异常映射（400/401/403/404/409/422/429/503）。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniPublicService}：公开校区、横幅与预约规则投影清洗服务。</li>
 *   <li>{@link VisitorAppointmentService}：访客预约创建、本人查询、凭证查单、取消与幂等命令事务服务。</li>
 *   <li>{@link RecruitInvitationService}：招生老师邀请码查询与轮换事务服务。</li>
 *   <li>{@link MiniSessionService}：当前登录员工会话（{@code current()}）与微信外部身份（{@code externalIdentity()}）解析服务。</li>
 *   <li>Spring Data Redis（{@link RedisTemplate} + {@link RedisScript} {@code limitScript}）：执行原子限流计数。</li>
 *   <li>{@link ApiV1Response}：统一 {@code {code, msg, traceId, replayed, data}} 响应信封。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 专为微信小程序（{@code doupi-miniApp}）设计，保障“一人一微信身份”预约归属权隔离、高并发名额锁校验及弱网重试幂等性；
 * 所有响应均附加 {@code Cache-Control: no-store} 防止凭证与预约状态被中间节点缓存。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>微信小程序前端（{@code doupi-miniApp/utils/booking.js}、{@code pages/index/index.js}、
 *   {@code pages/campus-detail/campus-detail.js}、{@code pages/appointment/appointment.js}、
 *   {@code pages/appointment-list/appointment-list.js}、{@code pages/appointment-detail/appointment-detail.js}、
 *   {@code pages/admin/teacher-qrcode/teacher-qrcode.js}）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniPublicService} → {@code MiniPublicMapper} → {@code doupi_recruit_campus}、{@code doupi_recruit_config}；</li>
 *       <li>{@link RecruitInvitationService} → {@code RecruitInvitationMapper} / {@code RecruitLegacyWriteService} / {@code MiniIdentityMapper} → {@code recruit_invitation}、{@code channel_idempotency}、{@code sys_user}、{@code recruit_campus_scope}；</li>
 *       <li>{@link VisitorAppointmentService} → {@code VisitorAppointmentMapper} / {@code RecruitInvitationMapper} / {@code MiniIdentityMapper} → {@code doupi_recruit_appointment}、{@code doupi_recruit_campus}、{@code recruit_invitation}、{@code recruit_appointment_action}、{@code recruit_notification}、{@code channel_idempotency}；</li>
 *       <li>{@link RedisTemplate} + {@code limitScript} → Redis 限流键 {@code mini:booking:*}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@RestController
@RequestMapping("/api/v1")
public class MiniPublicController {
    /** 公开校区与预约规则查询服务 */
    private final MiniPublicService publicSite;
    /** 访客实名微信预约核心写/查服务 */
    private final VisitorAppointmentService appointments;
    /** 招生老师邀请码查询与轮换服务 */
    private final RecruitInvitationService invitations;
    /** 当前会话员工与外部微信身份解析服务 */
    private final MiniSessionService sessions;
    /** Redis 模板客户端（用于执行频控限流 Lua 脚本） */
    private final RedisTemplate<Object,Object> redis;
    /** Redis 原子计数限流 Lua 脚本 Bean（定义于 RedisConfig#limitScript） */
    private final RedisScript<Long> limitScript;
    /**
     * 构造器注入小程序公开门户、预约、邀请码、会话服务及 Redis 限流组件
     *
     * <p><b>核心业务逻辑：</b>将六个核心依赖保存为只读成员变量。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（Spring 构造器注入）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring 容器初始化 {@link MiniPublicController} Bean 时自动注入。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库或 Redis 操作。</li>
     *   <li>返回流向：构建控制器实例供 Spring MVC 路由分发。</li>
     * </ul></p>
     *
     * @param publicSite   公开校区与规则服务
     * @param appointments 访客预约服务
     * @param sessions     会话与身份服务
     * @param redis        RedisTemplate 实例
     * @param limitScript  限流 Lua 脚本实例
     * @param invitations  招生邀请码服务
     */
    public MiniPublicController(MiniPublicService publicSite,VisitorAppointmentService appointments,
            MiniSessionService sessions,RedisTemplate<Object,Object> redis,RedisScript<Long> limitScript,RecruitInvitationService invitations) {
        this.publicSite=publicSite;this.appointments=appointments;this.sessions=sessions;this.redis=redis;this.limitScript=limitScript;this.invitations=invitations;
    }
    /**
     * 获取已对外发布的校区列表
     *
     * <p><b>核心业务逻辑：</b>
     * 调用 {@link MiniPublicService#campuses()} 查询 {@code published = 1} 的校区记录，并对 {@code campus_id} 转字符串、
     * 对 {@code cover_image} 与 {@code summary}/{@code intro} 执行安全清洗后封装为 {@code {"items": [...]}} 返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：匿名可访问的公开端点（未限制登录态）。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>无已发布校区时返回 {@code items: []}；数据库异常由 {@link #unavailable()} 返回 503。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序首页/预约页发起 {@code GET /api/v1/public/campuses}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/campuses} → {@link MiniPublicService#campuses()} → {@code MiniPublicMapper#campuses()} → 数据表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data.items} 为已发布校区列表）。</li>
     * </ul></p>
     *
     * @return HTTP 200 {@link ApiV1Response}（包含 {@code items} 校区数组）
     */
    @GetMapping("/public/campuses") public ResponseEntity<ApiV1Response> campuses() { return reply(200,false,publicSite.campuses()); }
    /**
     * 按校区 ID 获取单个已发布校区的详情
     *
     * <p><b>核心业务逻辑：</b>
     * 委托 {@link MiniPublicService#campus(String)} 校验 {@code id} 格式（{@code [A-Za-z0-9_-]{1,32}}）并查询 {@code published = 1} 的校区详情及清洗文本。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：匿名可访问的公开端点。</li>
     *   <li>参数校验：由 {@link MiniPublicService#campus(String)} 校验路径参数 {@code id} 格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>{@code id} 格式非法、校区不存在或未发布时，服务层统一抛出 404 {@link ServiceException}，经 {@link #problem(ServiceException)} 返回 HTTP 404。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序校区详情页（{@code campus-detail.js}）发起 {@code GET /api/v1/public/campuses/{id}}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/campuses/{id}} → {@link MiniPublicService#campus(String)} → {@code MiniPublicMapper#campus(String)} → 数据表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data} 为单个校区详情对象）。</li>
     * </ul></p>
     *
     * @param id 校区编码标识（1~32 位字母、数字、下划线或短横线）
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为清洗后的校区详情 Map）
     */
    @GetMapping("/public/campuses/{id}") public ResponseEntity<ApiV1Response> campus(@PathVariable String id) { return reply(200,false,publicSite.campus(id)); }
    /**
     * 获取当前生效的访校预约规则（开放天数、是否需审核、各时段最大名额）
     *
     * <p><b>核心业务逻辑：</b>
     * 调用 {@link MiniPublicService#rules()} 从 {@code doupi_recruit_config} 读取 {@code basic_config} 与 {@code time_slots} 并严格解析，
     * 再调用 {@code AppointmentRules#publicView()} 返回公开规则视图。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：匿名可访问的公开端点。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>若预约规则配置缺失或 JSON 格式非法，{@code AppointmentRules.parse} 禁止伪造默认名额，直接抛出 503 {@link ServiceException}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序预约填报页（{@code appointment.js}）发起 {@code GET /api/v1/public/appointment-rules}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}、{@code AppointmentRules#publicView()}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/appointment-rules} → {@link MiniPublicService#rules()} → {@code MiniPublicMapper#config(String)} → 数据表 {@code doupi_recruit_config}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data} 包含 {@code openDaysAhead}、{@code needAudit}、{@code timeSlots}）。</li>
     * </ul></p>
     *
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为预约规则公开视图）
     */
    @GetMapping("/public/appointment-rules") public ResponseEntity<ApiV1Response> rules() { return reply(200,false,publicSite.rules().publicView()); }
    /**
     * 查询当前登录招生员工名下正在生效的专属预约邀请码
     *
     * <p><b>核心业务逻辑：</b>
     * 委托 {@link RecruitInvitationService#current()} 校验员工登录态及 {@code recruit:appointment:invite} 权限，
     * 查询当前员工未过期且状态为 {@code ACTIVE} 的最新邀请记录并格式化返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：无 Controller 注解，由 {@link RecruitInvitationService#current()} 调用 {@code RecruitLegacyWriteService#staff("recruit:appointment:invite")} 完成 401/403 校验。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录员工返回 401；无 {@code recruit:appointment:invite} 权限返回 403；尚无有效邀请码时返回空 Map {@code {}}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序招生老师二维码页（{@code teacher-qrcode.js}）发起 {@code GET /api/v1/staff/appointment-invitation}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/staff/appointment-invitation} → {@link RecruitInvitationService#current()} → {@code RecruitLegacyWriteService#staff} / {@code RecruitInvitationMapper#current} → 数据表 {@code recruit_invitation}、{@code sys_user}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data} 含 {@code invitationId}、{@code campusId}、{@code inviteKey}、{@code status}、{@code expiresAt}）。</li>
     * </ul></p>
     *
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为当前有效邀请码视图或空对象）
     */
    @GetMapping("/staff/appointment-invitation") public ResponseEntity<ApiV1Response> invitation() { return reply(200,false,invitations.current()); }
    /**
     * 为当前招生员工签发或轮换指定校区的预约邀请码（支持 {@code Idempotency-Key} 幂等重放）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>通过 {@link MiniSessionService#current()} 验证当前请求必须来自有效在职员工账号（为空直接抛出 401）；</li>
     *   <li>以 {@code "STAFF:" + userId} 为维度调用 {@link #limit(String)} 执行每分钟 60 次 Redis 限流保护；</li>
     *   <li>提取 {@code body.get("campusId")} 与请求头 {@code Idempotency-Key} 委托 {@link RecruitInvitationService#rotate(String, String)} 在事务内校验权限与校区数据范围、作废旧邀请码并生成新 30 天有效期邀请码；</li>
     *   <li>保留服务层返回的 {@code replayed} 标志输出 HTTP 200 {@link ApiV1Response}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Controller 无事务注解，下游 {@link RecruitInvitationService#rotate(String, String)} 标注了 {@code @Transactional}。</li>
     *   <li>权限校验：方法内先校验 {@code sessions.current()}（401），下游再校验 {@code recruit:appointment:invite} 菜单权限及对应校区部门数据范围（403）。</li>
     *   <li>参数校验：下游校验 {@code campusId}（{@code [A-Za-z0-9_-]{1,32}}）与 {@code Idempotency-Key}（{@code [A-Za-z0-9_-]{8,64}}），不合规返回 422。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code body} 若为字面量 {@code null} 将在 {@code body.get("campusId")} 触发 NPE；正常 JSON 对象中缺省 {@code campusId} 时转为 {@code ""} 并由下游抛 422；</li>
     *   <li>同一 {@code Idempotency-Key} 搭配不同 {@code campusId} 重试抛出 409；相同参数重试则返回 {@code replayed=true} 与原签发结果；</li>
     *   <li>限流超限抛出 429；Redis 或数据库不可用抛出 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序招生老师二维码页（{@code teacher-qrcode.js}）发起 {@code POST /api/v1/staff/appointment-invitation}。</li>
     *   <li>内部依赖：{@link MiniSessionService#current()}、{@link #limit(String)}、{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code POST /api/v1/staff/appointment-invitation} → {@link RecruitInvitationService#rotate(String, String)} → {@code MiniIdentityMapper} / {@code RecruitLegacyWriteService} / {@code MiniPublicService} / {@code RecruitInvitationMapper} → 数据表 {@code channel_idempotency}、{@code doupi_recruit_campus}、{@code recruit_campus_scope}、{@code sys_user}、{@code recruit_invitation}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（含 {@code replayed} 与新签发或重放的邀请码对象）。</li>
     * </ul></p>
     *
     * @param body 请求体 JSON 对象，须包含目标校区 {@code campusId}
     * @param key  HTTP 请求头 {@code Idempotency-Key}（必填语义，用于幂等去重与安全重放）
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为最新有效邀请码详情，{@code replayed} 标明是否为幂等重放）
     */
    @PostMapping("/staff/appointment-invitation") public ResponseEntity<ApiV1Response> invitation(@RequestBody Map<String,Object> body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        // 必须先以员工会话校验并按员工 ID 限流，防止未认证流量探测或刷爆邀请码写库
        var actor=sessions.current();if(actor==null) throw new ServiceException("请使用有效学校员工账号",401);
        limit("STAFF:"+actor.getUserId()); var result=invitations.rotate(Objects.toString(body.get("campusId"),""),key);
        return reply(200,result.replayed(),result.data());
    }
    /**
     * 提交访校预约（绑定本人微信外部身份 + 招生邀请码 + 幂等保护）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #limit()} 校验已登录微信外部身份并执行按身份 ID 的 Redis 限流（60 次/60 秒）；</li>
     *   <li>调用 {@link VisitorAppointmentService#create(Map, String)} 在数据库事务内完成表单与 {@code querySecret} 校验、{@code inviteKey} 校验、
     *   开放天数与时段名额校验（对校区行加锁防超卖）、生成 {@code appointmentNo}/{@code checkInCode}、落库预约与审计/通知记录，并写入幂等收据；</li>
     *   <li>通过 {@link #result(VisitorAppointmentService.Result)} 返回 HTTP 201（或幂等重放结果）及预约详情视图。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Controller 无注解，下游 {@link VisitorAppointmentService#create(Map, String)} 标注 {@code @Transactional}。</li>
     *   <li>权限校验：通过 {@link #limit()} 与服务层共同校验有效微信外部身份（{@code sessions.externalIdentity()}，无则 401），无需后台员工权限。</li>
     *   <li>参数校验：由 {@link VisitorAppointmentService#create(Map, String)} 手动校验所有字段长度、手机号正则、日期、{@code querySecret}、{@code inviteKey} 与 {@code Idempotency-Key}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未微信登录返回 401；限流超限返回 429；字段/邀请码/日期非法或缺幂等键返回 422；校区不存在返回 404；时段名额已满或同键不同载荷返回 409；Redis/DB 故障返回 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序 {@code booking.js#createOnce()} 发起 {@code POST /api/v1/public/appointments}。</li>
     *   <li>内部依赖：{@link #limit()}、{@link #result(VisitorAppointmentService.Result)}。</li>
     *   <li>下游交互：{@code POST /api/v1/public/appointments} → {@link VisitorAppointmentService#create(Map, String)} → {@code MiniIdentityMapper} / {@code RecruitInvitationMapper} / {@code MiniPublicService} / {@code VisitorAppointmentMapper} → 数据表 {@code channel_idempotency}、{@code recruit_invitation}、{@code doupi_recruit_config}、{@code doupi_recruit_campus}、{@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}。</li>
     *   <li>返回流向：返回 HTTP 201 {@link ApiV1Response}（{@code data} 为脱敏手机号后的预约视图，含 {@code appointmentId}、{@code appointmentNo}、{@code checkInCode} 等）。</li>
     * </ul></p>
     *
     * @param body 预约表单载荷（含 {@code parentName}、{@code studentName}、{@code studentGrade}、{@code parentPhone}、{@code campusId}、{@code timeSlot}、{@code visitDate}、{@code inviteKey}、{@code querySecret}、可选 {@code remark}）
     * @param key  HTTP 请求头 {@code Idempotency-Key}（8~64 位安全字符，用于幂等创建）
     * @return HTTP 201 {@link ApiV1Response}（首次创建 {@code replayed=false}，幂等重试 {@code replayed=true}）
     */
    @PostMapping("/public/appointments") public ResponseEntity<ApiV1Response> create(@RequestBody Map<String,Object> body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        limit(); return result(appointments.create(body,key));
    }
    /**
     * 查询当前微信外部身份名下的本人预约列表
     *
     * <p><b>核心业务逻辑：</b>
     * 委托 {@link VisitorAppointmentService#mine()} 读取当前 {@code externalIdentity()} 名下最近 100 条预约记录并转为脱敏视图返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：服务层通过 {@code sessions.externalIdentity()} 强制校验微信登录态并按 {@code visitor_identity_id} 隔离数据行。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录微信身份返回 401；最多返回最近 100 条（按主键倒序）；无预约时返回 {@code items: []}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序“我的预约”页（{@code appointment-list.js}）发起 {@code GET /api/v1/visitor/appointments}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/visitor/appointments} → {@link VisitorAppointmentService#mine()} → {@code VisitorAppointmentMapper#mine(long)} → 数据表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data.items} 为本人预约列表）。</li>
     * </ul></p>
     *
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 包含 {@code items} 预约列表）
     */
    @GetMapping("/visitor/appointments") public ResponseEntity<ApiV1Response> mine() { return reply(200,false,appointments.mine()); }
    /**
     * 按预约主键 ID 查询当前微信外部身份名下的单条预约详情
     *
     * <p><b>核心业务逻辑：</b>
     * 委托 {@link VisitorAppointmentService#detail(long)} 校验本人身份归属（{@code appointment_id} 且 {@code visitor_identity_id} 匹配），
     * 并返回包含脱敏手机号与到校核销码（仅 {@code APPROVED} 状态可见）的预约详情。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：服务层按 {@code sessions.externalIdentity().id()} 强制校验行归属，杜绝 ID 遍历越权。</li>
     *   <li>参数校验：路径参数 {@code id} 由 Spring MVC 解析为 {@code long}，非数字时触发 {@link #invalid()} 返回 400。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>未登录返回 401；预约不存在或不属于当前微信身份时统一抛出 404（防越权探测）；{@code id} 格式非数字返回 400。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序预约详情页（{@code appointment-detail.js}）发起 {@code GET /api/v1/visitor/appointments/{id}}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/visitor/appointments/{id}} → {@link VisitorAppointmentService#detail(long)} → {@code VisitorAppointmentMapper#owned} → 数据表 {@code doupi_recruit_appointment}（左联 {@code sys_user} 获取接待教师姓名）。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data} 为单条预约详情）。</li>
     * </ul></p>
     *
     * @param id 预约主键 ID
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为本人预约详情视图）
     */
    @GetMapping("/visitor/appointments/{id}") public ResponseEntity<ApiV1Response> detail(@PathVariable long id) { return reply(200,false,appointments.detail(id)); }
    /**
     * 凭本人微信身份 + 预约单号 + 查询密钥（{@code querySecret}）安全查单
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #limit()} 验证本人微信登录态并实施 Redis 频控（防止恶意穷举单号/密钥）；</li>
     *   <li>调用 {@link VisitorAppointmentService#query(Map)} 校验 {@code appointmentNo} 与 {@code querySecret} 格式，
     *   按单号与本人 {@code identity} 查库，并使用恒定时间摘要比对（{@code MessageDigest.isEqual}）验证密钥哈希，通过后返回脱敏详情。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：要求本人微信外部身份登录（401），同时强制双因子归属+密钥凭证校验。</li>
     *   <li>参数校验：由服务层校验 {@code appointmentNo}（1~32 字符）和 {@code querySecret}（43~128 位安全字符）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>限流超限返回 429；参数格式无效返回 422；单号不存在、归属不符或密钥错误统一返回 404。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：小程序查单流程发起 {@code POST /api/v1/public/appointments/query}。</li>
     *   <li>内部依赖：{@link #limit()}、{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：{@code POST /api/v1/public/appointments/query} → {@link VisitorAppointmentService#query(Map)} → {@code VisitorAppointmentMapper#byNumber} → 数据表 {@code doupi_recruit_appointment}（左联 {@code sys_user}）。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（{@code data} 为预约详情）。</li>
     * </ul></p>
     *
     * @param body 查单请求体，须包含 {@code appointmentNo} 与 {@code querySecret}
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为核验通过的预约详情）
     */
    @PostMapping("/public/appointments/query") public ResponseEntity<ApiV1Response> query(@RequestBody Map<String,Object> body) { limit(); return reply(200,false,appointments.query(body)); }
    /**
     * 取消本人名下指定预约（需查单密钥、乐观锁版本及 {@code Idempotency-Key} 幂等控制）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #limit()} 校验本人微信身份并执行频控限流；</li>
     *   <li>委托 {@link VisitorAppointmentService#cancel(long, Map, String)} 在事务中校验 {@code querySecret}、{@code appointmentNo}、{@code reason}、{@code expectedVersion} 与幂等键，
     *   锁定预约行后检查状态（仅允许 {@code PENDING}/{@code APPROVED}）与版本号，执行 CAS 更新置为 {@code CANCELLED} 并清空核销码，同时记录审计与通知；</li>
     *   <li>通过 {@link #result(VisitorAppointmentService.Result)} 返回 HTTP 200 及最新预约状态（幂等重放时刷新读取当前状态，防止旧核销码复活）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Controller 无注解，下游 {@link VisitorAppointmentService#cancel(long, Map, String)} 标注 {@code @Transactional}。</li>
     *   <li>权限校验：要求本人微信外部身份登录（401）且同时验证行归属与 {@code querySecret}。</li>
     *   <li>参数校验：路径参数 {@code id} 由 Spring MVC 强类型解析，请求体与幂等键由服务层逐项校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未登录返回 401；限流超限返回 429；缺少/非法参数返回 422；记录不存在或密钥错误返回 404；状态不可取消、版本号冲突或幂等键载荷冲突返回 409。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：微信小程序 {@code booking.js#cancel()} 发起 {@code POST /api/v1/public/appointments/{id}/cancel}。</li>
     *   <li>内部依赖：{@link #limit()}、{@link #result(VisitorAppointmentService.Result)}。</li>
     *   <li>下游交互：{@code POST /api/v1/public/appointments/{id}/cancel} → {@link VisitorAppointmentService#cancel(long, Map, String)} → {@code MiniIdentityMapper} / {@code VisitorAppointmentMapper} → 数据表 {@code channel_idempotency}、{@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}。</li>
     *   <li>返回流向：返回 HTTP 200 {@link ApiV1Response}（含 {@code replayed} 与已更新为 {@code CANCELLED} 的预约详情）。</li>
     * </ul></p>
     *
     * @param id   待取消预约的主键 ID
     * @param body 取消请求体（含 {@code appointmentNo}、{@code querySecret}、{@code reason}、{@code expectedVersion}）
     * @param key  HTTP 请求头 {@code Idempotency-Key}（8~64 位安全字符，用于幂等取消）
     * @return HTTP 200 {@link ApiV1Response}（{@code data} 为取消后的最新预约视图）
     */
    @PostMapping("/public/appointments/{id}/cancel") public ResponseEntity<ApiV1Response> cancel(@PathVariable long id,@RequestBody Map<String,Object> body,@RequestHeader(value="Idempotency-Key",required=false) String key) { limit(); return result(appointments.cancel(id,body,key)); }
    /**
     * 校验访客微信外部身份并按身份 ID 触发限流检查
     *
     * <p><b>核心业务逻辑：</b>
     * 从 {@link MiniSessionService#externalIdentity()} 读取当前微信身份，为空时抛出 HTTP 401 {@link ServiceException}，
     * 否则拼接 {@code "IDENTITY:" + identity.id()} 调用 {@link #limit(String)} 执行频控。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无注解；私有认证+限流前置守卫方法。</p>
     *
     * <p><b>边界与异常处理：</b>未登录或外部身份失效抛出 401；限流异常透传 429 或 503。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create(Map, String)}、{@link #query(Map)}、{@link #cancel(long, Map, String)}。</li>
     *   <li>内部依赖：{@link MiniSessionService#externalIdentity()}、{@link #limit(String)}。</li>
     *   <li>下游交互：间接查询 {@code sys_external_identity}（经 {@code MiniIdentityMapper}）及访问 Redis 限流键。</li>
     *   <li>返回流向：校验通过正常返回；失败直接抛出 {@link ServiceException} 中断后续业务。</li>
     * </ul></p>
     */
    private void limit() {
        var identity=sessions.externalIdentity(); if(identity==null) throw new ServiceException("请先登录",401);
        limit("IDENTITY:"+identity.id());
    }
    /**
     * 基于 Redis Lua 脚本执行单主体固定时间窗频控（每 60 秒最多 60 次）
     *
     * <p><b>核心业务逻辑：</b>
     * 使用键 {@code "mini:booking:" + actor} 执行注入的 {@link #limitScript}（阈值 {@code 60}，窗口 {@code 60} 秒），
     * 当脚本返回空值时视为限流基础设施不可用（fail-closed 拒绝服务，返回 503），超过 60 次则返回 429。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无注解；私有基础设施频控方法。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code count == null}（如 Redis 返回异常空值）时采用“故障关闭”策略抛 503，防止缓存失效期间放任恶意刷单；</li>
     *   <li>Redis 连接/命令异常会抛出 {@code DataAccessException}，由 {@link #unavailable()} 统一转为 503；</li>
     *   <li>{@code count > 60} 时抛出 HTTP 429 {@link ServiceException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #limit()} 与 {@link #invitation(Map, String)}。</li>
     *   <li>内部依赖：{@link RedisTemplate#execute(RedisScript, List, Object...)}、{@link #limitScript}。</li>
     *   <li>下游交互：Redis 键 {@code mini:booking:IDENTITY:{id}} 或 {@code mini:booking:STAFF:{userId}}。</li>
     *   <li>返回流向：未超限则正常返回；超限或异常则抛出 {@link ServiceException}。</li>
     * </ul></p>
     *
     * @param actor 限流主体标识（如 {@code IDENTITY:123} 或 {@code STAFF:45}）
     */
    private void limit(String actor) {
        // 固定参数 60 次 / 60 秒窗口；使用 Lua 脚本保证计数自增与首次设置过期时间的原子性
        Long count=redis.execute(limitScript,List.of("mini:booking:"+actor),60,60);
        // Fail-closed：若 Redis 未返回有效计数则宁可暂拒服务（503），防止限流失灵引发刷单与名额冲击
        if(count==null) throw new ServiceException("预约服务暂不可用",503);
        if(count>60) throw new ServiceException("操作频繁，请稍后重试",429);
    }
    /**
     * 捕获本控制器内抛出的业务异常 {@link ServiceException} 并映射为标准 v1 HTTP 错误响应
     *
     * <p><b>核心业务逻辑：</b>提取异常携带的 HTTP 状态码（缺省回落为 {@code 422}），构建 {@link ApiV1Response} 并附加 {@code Cache-Control: no-store} 返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（控制器局部 {@code @ExceptionHandler}）。</p>
     *
     * <p><b>边界与异常处理：</b>当 {@code ServiceException.getCode()} 为 {@code null} 时兜底为 {@code 422}（Unprocessable Entity）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 在本控制器任一端点或拦截逻辑抛出 {@link ServiceException} 时自动触发。</li>
     *   <li>内部依赖：{@link ApiV1Response#of(int, String, Object)}、{@link CacheControl#noStore()}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：输出对应 4xx/5xx HTTP 状态码及标准 JSON 错误信封给客户端。</li>
     * </ul></p>
     *
     * @param e 业务服务层或控制器抛出的语义化异常
     * @return 带精确 HTTP 状态码与禁缓存头的 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;
     */
    @ExceptionHandler(ServiceException.class) public ResponseEntity<ApiV1Response> problem(ServiceException e) {
        int status=e.getCode()==null?422:e.getCode(); return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ApiV1Response.of(status,e.getMessage(),null));
    }
    /**
     * 捕获请求体 JSON 解析失败与路径/参数类型不匹配异常
     *
     * <p><b>核心业务逻辑：</b>将 {@link HttpMessageNotReadableException} 与 {@link MethodArgumentTypeMismatchException} 统一转换为 HTTP 400 的标准 {@link ApiV1Response}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（控制器局部 {@code @ExceptionHandler}）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/反序列化失败时自动触发（如 {@code detail}/{@code cancel} 路径 {@code id} 非长整型，或 POST 请求体非合法 JSON）。</li>
     *   <li>内部依赖：本类 {@link #problem(ServiceException)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回 HTTP 400 错误响应给客户端。</li>
     * </ul></p>
     *
     * @return HTTP 400 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;
     */
    @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class}) public ResponseEntity<ApiV1Response> invalid() { return problem(new ServiceException("请求参数无效",400)); }
    /**
     * 捕获数据库或 Redis 访问异常并提示客户端保留原请求安全重试
     *
     * <p><b>核心业务逻辑：</b>拦截 {@link DataAccessException}，屏蔽底层 SQL/Redis 报错细节，统一转换为 HTTP 503 并提示保留原请求（含原 {@code Idempotency-Key}）稍后重试。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（控制器局部 {@code @ExceptionHandler}）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 在 MySQL 或 Redis 发生 {@link DataAccessException} 时自动触发。</li>
     *   <li>内部依赖：本类 {@link #problem(ServiceException)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回 HTTP 503 错误响应给客户端，引导幂等重试流程。</li>
     * </ul></p>
     *
     * @return HTTP 503 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;
     */
    @ExceptionHandler(DataAccessException.class) public ResponseEntity<ApiV1Response> unavailable() { return problem(new ServiceException("预约服务暂不可用，请保留原请求稍后重试",503)); }
    /**
     * 将 {@link VisitorAppointmentService.Result} 解包并转换为标准 HTTP 响应实体
     *
     * <p><b>核心业务逻辑：</b>提取服务结果中的语义 HTTP 状态码、{@code replayed} 幂等重放标记及视图数据，委托 {@link #reply(int, boolean, Object)} 构造响应。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #create(Map, String)}、{@link #cancel(long, Map, String)}。</li>
     *   <li>内部依赖：{@link #reply(int, boolean, Object)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：直接作为控制器方法返回值输出给 Spring MVC。</li>
     * </ul></p>
     *
     * @param r 预约写操作服务结果对象
     * @return 包装后的 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;
     */
    private ResponseEntity<ApiV1Response> result(VisitorAppointmentService.Result r) { return reply(r.status(),r.replayed(),r.data()); }
    /**
     * 构造统一的 {@code /api/v1} 成功响应信封（含 {@code traceId}、{@code replayed} 与 {@code no-store} 缓存控制）
     *
     * <p><b>核心业务逻辑：</b>生成随机 {@code traceId}，组装 {@code ApiV1Response(0, "ok", traceId, replayed, data)}，并设置指定 HTTP 状态码与 {@code Cache-Control: no-store}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类所有正常业务端点方法及 {@link #result(VisitorAppointmentService.Result)}。</li>
     *   <li>内部依赖：{@link ApiV1Response}、{@link ResponseEntity#status(int)}、{@link CacheControl#noStore()}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：作为最终 HTTP 响应返回给调用客户端。</li>
     * </ul></p>
     *
     * @param status   HTTP 状态码（通常为 {@code 200} 或 {@code 201}）
     * @param replayed 是否为幂等重放响应（{@code true} 表示命中原 {@code Idempotency-Key} 历史结果）
     * @param data     业务响应数据载荷
     * @return 包含 {@link ApiV1Response} 与 {@code Cache-Control: no-store} 的响应实体
     */
    private ResponseEntity<ApiV1Response> reply(int status,boolean replayed,Object data) { return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new ApiV1Response(0,"ok",UUID.randomUUID().toString(),replayed,data)); }
}
