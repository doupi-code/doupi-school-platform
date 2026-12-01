package com.doupi.recruit.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.handler.WxActionHandler;
import com.doupi.recruit.handler.WxActionHandlerRegistry;
import com.doupi.recruit.service.MiniSessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 微信小程序 / Web 客户端统一动作分发网关控制器
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Controller}（Spring MVC REST 网关控制器层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 统一承接基于 {@code action + payload} RPC 协议的网关请求，提供新旧两套端点（旧版 {@code /api/wx/dispatcher} 与新版 {@code /api/v1/wx/dispatcher}），
 * 在网关层集中落实路由校验、下线/停用动作拦截、外部微信会话隔离、角色权限控制、个人手机号防篡改注入以及异常状态码映射，
 * 最终将清洗后的载荷分发给 {@link WxActionHandlerRegistry} 中对应的 {@link WxActionHandler} 执行。</p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link WxActionHandlerRegistry} / {@link WxActionHandler}：按 {@code action} 名称路由至具体业务处理器实现（如 {@code ConfigHandler}、{@code CampusHandler}、{@code UserProfileHandler} 等）。</li>
 *   <li>{@link MiniSessionService}：解析当前 Spring Security 上下文中的员工会话（{@code current()}）、登录主体（{@code principal()}）及外部微信身份（{@code externalIdentity()}）。</li>
 *   <li>{@link ApiV1Response}：新版 {@code /api/v1} 接口统一响应信封（{@code code/msg/traceId/replayed/data}）。</li>
 *   <li>Spring Web MVC（{@code ResponseEntity}、{@code CacheControl}、{@code @ExceptionHandler}）、Spring DAO（{@code DataAccessException}）与 SLF4J 日志组件。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 兼顾 Web 客户端（{@code doupi-web-client-react/src/api/dispatcher.ts}）及历史小程序动作协议的平滑过渡：
 * <ul>
 *   <li>对外保留公开查询动作（如校区概览、基础配置、时段配置）与仍受后台员工身份保护的管理/统计动作；</li>
 *   <li>将旧版匿名/手机号预约及查单动作统一拦截为 {@code 410 Gone}，将旧版未接通新身份验证的认证/绑定动作统一拦截为 {@code 503}；</li>
 *   <li>禁止前端通过 {@code _*} 或 {@code openid} 字段伪造身份与内部上下文。</li>
 * </ul></p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>Web 前端网关封装：{@code doupi-web-client-react/src/api/dispatcher.ts}（{@code POST /api/wx/dispatcher}）。</li>
 *       <li>单元测试：{@code LegacyBookingBoundaryTest}、{@code MiniGatewayBoundaryTest}（直接调用 {@link #dispatch(Map)} 与 {@link #dispatchV1(Map)}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link WxActionHandlerRegistry#getHandler(String)} → 具体 {@link WxActionHandler#handle(Map, LoginUser)} 实现（如 {@code ConfigHandler}、{@code CampusHandler}、{@code AppointmentMetaHandler}、{@code UserProfileHandler}、{@code MessageHandler}、{@code AppointmentAdminListHandler}、{@code TeacherStatsHandler}、{@code TeacherVerifyHandler} 等，进一步访问 {@code PublicCmsService}、{@code MiniPublicService}、{@code IDoupiRecruitAppointmentService} 及对应 Mapper/数据表）。</li>
 *       <li>{@link MiniSessionService} → {@code ISysUserService}、{@code SysPermissionService}、{@code MiniIdentityMapper}（读取 {@code sys_user}、{@code sys_external_identity}、{@code auth_binding_request} 等表）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@RestController
public class DoupiWxDispatcherController
{
    /** 网关异常与诊断日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(DoupiWxDispatcherController.class);
    /**
     * 显式允许免登录公开访问的 Action 白名单集合。
     * 注意：只有同时满足“位于本集合内”且“对应 Handler 的 {@code isAuthRequired() == false}”时，请求才可跳过登录鉴权；
     * 其中 {@code appointment.create} 因历史原因仍在集合内，但会在前置 {@link #RETIRED_BOOKING_ACTIONS} 检查中被直接拦截返回 410。
     */
    private static final Set<String> PUBLIC_ACTIONS = Set.of(
            "campus.summary", "campus.detail", "about.summary", "config.summary",
            "config.listBanner", "config.getTimeSlots", "config.getCampusList",
            "config.getBasicConfig", "appointment.meta", "appointment.create");
    /**
     * 已停用并等待新版微信实名认证接入的旧版认证与绑定 Action 集合（命中后统一返回 503，避免旧弱校验登录/绑卡逻辑被调用）。
     */
    private static final Set<String> DISABLED_ACTIONS = Set.of(
            "auth.login", "auth.loginByPhone", "auth.phoneLogin", "auth.sendSmsCode", "auth.getPhoneNumber",
            "binding.submitBindRequest", "binding.getMyBindRequestStatus", "binding.status");
    /**
     * 涉及本人个人信息的 Action 集合：在分发至 Handler 前由网关强制从已登录员工主体覆盖注入已核验手机号，
     * 防止调用方在请求体中伪造 {@code phone}/{@code parentPhone} 越权读取他人记录。
     */
    private static final Set<String> PERSONAL_ACTIONS = Set.of(
            "appointment.list", "appointment.queryByPhone", "user.getProfile", "profile.home",
            "message.list", "message.count");
    /**
     * 已永久下线的旧版预约相关 Action 集合：优先于处理器注册表查询直接返回 410 Gone，
     * 确保旧版无本人微信身份约束的预约写/查/删 Handler 绝不会被触发。
     */
    private static final Set<String> RETIRED_BOOKING_ACTIONS = Set.of(
            "appointment.create", "appointment.list", "appointment.queryByPhone", "appointment.detail", "appointment.cancel");

    /** Action 处理器注册中心（按动作名索引 Spring 容器中的所有 WxActionHandler Bean） */
    private final WxActionHandlerRegistry registry;
    /** 小程序与员工会话解析服务（负责提取登录主体、刷新员工权限及校验外部微信身份状态） */
    private final MiniSessionService sessions;

    /**
     * 构造器注入网关动作注册表与会话解析服务
     *
     * <p><b>核心业务逻辑：</b>初始化不可变的 {@link #registry} 与 {@link #sessions} 依赖引用。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（Spring 构造器注入）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring 容器启动装配 Controller Bean；单测 {@code LegacyBookingBoundaryTest}、{@code MiniGatewayBoundaryTest} 直接构造测试实例。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库或外部调用。</li>
     *   <li>返回流向：生成就绪的网关控制器实例。</li>
     * </ul></p>
     *
     * @param registry Action 处理器注册表实例
     * @param sessions 会话解析与权限加载服务实例
     */
    public DoupiWxDispatcherController(WxActionHandlerRegistry registry, MiniSessionService sessions)
    {
        this.registry = registry;
        this.sessions = sessions;
    }

    /**
     * 旧版微信小程序/Web RPC 分发网关入口（兼容响应格式）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>生成随机 {@code traceId} 并委托 {@link #execute(Map, String)} 执行完整的安全检查与动作分发；</li>
     *   <li>将内部 {@link Result} 转换为旧版调用方约定的 JSON 结构：{@code ok}（布尔）、{@code errCode}（成功为 {@code 0}，失败为对应状态码）、{@code errMsg}、{@code requestId}；</li>
     *   <li>仅当 {@code status == 200} 时写入 {@code data} 字段，HTTP 响应状态恒为 200 以兼容旧客户端拦截器。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：网关层不开启事务，由具体下游 Handler/Service 自行管理。</li>
     *   <li>权限校验：未标注类/方法级 Spring Security 注解，权限与登录态由 {@link #execute(Map, String)} 按 Action 粒度动态校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}；请求体须为合法 JSON 对象，否则由 {@link #invalidBody()} 捕获返回 400。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code request.get("requestId")} 允许缺失（此时响应中 {@code requestId=null}）；</li>
     *   <li>所有业务异常、参数异常及系统异常均在 {@link #execute(Map, String)} 内收口为 {@link Result}，本方法统一输出结构化旧版响应。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 客户端 {@code dispatcher.ts#dispatch()} 发起 {@code POST /api/wx/dispatcher}；单测 {@code MiniGatewayBoundaryTest}。</li>
     *   <li>内部依赖：{@link #execute(Map, String)}。</li>
     *   <li>下游交互：{@code POST /api/wx/dispatcher} → {@link #execute(Map, String)} → {@link WxActionHandlerRegistry#getHandler(String)} → 对应 {@link WxActionHandler#handle(Map, LoginUser)} → 下游 Service/Mapper。</li>
     *   <li>返回流向：返回 {@code {ok, errCode, errMsg, requestId, data?}} Map 给旧版客户端解析。</li>
     * </ul></p>
     *
     * @param request 网关请求体，约定包含 {@code action}（动作名）、可选 {@code payload}（业务参数对象）及可选 {@code requestId}（客户端请求流水号）
     * @return 兼容旧版客户端协议的扁平响应 {@link Map}（成功含 {@code data}，失败 {@code ok=false} 且 {@code errCode != 0}）
     */
    @PostMapping("/api/wx/dispatcher")
    public Map<String, Object> dispatch(@RequestBody Map<String, Object> request)
    {
        Result result = execute(request, UUID.randomUUID().toString());
        Map<String, Object> response = new HashMap<>();
        response.put("ok", result.status == 200);
        // 旧版协议约定成功 errCode 固定为 0，非 200 时透传内部语义状态码
        response.put("errCode", result.status == 200 ? 0 : result.status);
        response.put("errMsg", result.message);
        response.put("requestId", request.get("requestId"));
        // 仅在业务成功时输出 data，避免错误响应携带空或残留数据节点
        if (result.status == 200)
        {
            response.put("data", result.data);
        }
        return response;
    }

    /**
     * 新版 v1 微信小程序分发网关入口（遵循统一 {@code ApiV1Response} 信封与 HTTP 状态码语义）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>生成全链路追踪标识 {@code traceId}；</li>
     *   <li>调用 {@link #execute(Map, String)} 执行校验、鉴权与动作处理；</li>
     *   <li>封装 {@link ApiV1Response}（成功时 {@code code=0}，失败时 {@code code=result.status}，{@code replayed=false}）并通过 {@link #reply(ApiV1Response, int)} 以对应 HTTP 状态码和 {@code no-store} 缓存策略返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：网关层不开启事务，由下游 Handler/Service 按需控制。</li>
     *   <li>权限校验：由 {@link #execute(Map, String)} 按 Action 路由进行登录态与角色校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}；依赖 JSON 反序列化与 {@link #execute(Map, String)} 内部结构校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>非法的 JSON 请求体由 {@link #invalidBody()} 返回 HTTP 400 {@link ApiV1Response}；</li>
     *   <li>HTTP 状态码与业务 {@code code} 在错误场景下保持一致（如 400/401/403/404/409/410/422/500/503）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：新版 {@code /api/v1} 网关调用方发起 {@code POST /api/v1/wx/dispatcher}；单测 {@code LegacyBookingBoundaryTest}、{@code MiniGatewayBoundaryTest}。</li>
     *   <li>内部依赖：{@link #execute(Map, String)}、{@link #reply(ApiV1Response, int)}、{@link ApiV1Response}。</li>
     *   <li>下游交互：{@code POST /api/v1/wx/dispatcher} → {@link #execute(Map, String)} → {@link WxActionHandlerRegistry#getHandler(String)} → 对应 {@link WxActionHandler#handle(Map, LoginUser)} → 下游 Service/Mapper。</li>
     *   <li>返回流向：返回带精确 HTTP 状态码与 {@code Cache-Control: no-store} 的 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;。</li>
     * </ul></p>
     *
     * @param request 网关请求体，包含 {@code action} 与可选 {@code payload}
     * @return 包含 {@link ApiV1Response} 标准响应信封及对应 HTTP 状态码的响应实体
     */
    @PostMapping("/api/v1/wx/dispatcher")
    public ResponseEntity<ApiV1Response> dispatchV1(@RequestBody Map<String, Object> request)
    {
        String traceId = UUID.randomUUID().toString();
        Result result = execute(request, traceId);
        return reply(new ApiV1Response(result.status == 200 ? 0 : result.status, result.message,
                traceId, false, result.data), result.status);
    }

    /**
     * 统一捕获请求体不可读异常（非法 JSON 或空 Body）
     *
     * <p><b>核心业务逻辑：</b>当客户端提交空请求体或语法错误的 JSON 时，构造 HTTP 400 的标准 {@link ApiV1Response} 响应。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（控制器局部 {@code @ExceptionHandler}）。</p>
     *
     * <p><b>边界与异常处理：</b>拦截 Spring MVC 参数反序列化阶段抛出的 {@link HttpMessageNotReadableException}，避免泄露框架堆栈或返回不一致的默认错误页。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 异常解析器在 {@link #dispatch(Map)} 或 {@link #dispatchV1(Map)} 参数绑定失败时回调。</li>
     *   <li>内部依赖：{@link ApiV1Response#of(int, String, Object)}、{@link #reply(ApiV1Response, int)}。</li>
     *   <li>下游交互：无数据库或外部调用。</li>
     *   <li>返回流向：直接作为 HTTP 400 JSON 响应返回给调用方。</li>
     * </ul></p>
     *
     * @return HTTP 400 且提示“请求正文不是有效的JSON对象”的 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiV1Response> invalidBody()
    {
        return reply(ApiV1Response.of(400, "请求正文不是有效的JSON对象", null), 400);
    }

    /**
     * 网关核心调度引擎：执行 Action 合法性验证、下线拦截、载荷清洗、会话鉴权、个人字段注入与异常收口
     *
     * <p><b>核心业务逻辑（按执行顺序）：</b>
     * <ol>
     *   <li><b>Action 格式校验：</b>验证 {@code request.get("action")} 必须为满足 {@code [a-zA-Z0-9.]{1,80}} 的字符串，否则返回 400；</li>
     *   <li><b>下线/停用动作前置拦截：</b>若命中 {@link #RETIRED_BOOKING_ACTIONS} 直接返回 410（不触碰注册表）；若命中 {@link #DISABLED_ACTIONS} 直接返回 503；</li>
     *   <li><b>处理器寻址：</b>从 {@link WxActionHandlerRegistry#getHandler(String)} 获取处理器，未注册返回 404；</li>
     *   <li><b>Payload 校验与清洗：</b>确认 {@code payload} 为 {@code null} 或 {@link Map}（否则 400），并剔除所有以下划线 {@code _} 开头的内部键与大小写不敏感的 {@code openid} 键，随后由服务端写入 {@code _current_action}；</li>
     *   <li><b>登录态与身份边界校验：</b>当 Action 不在 {@link #PUBLIC_ACTIONS} 或 {@code handler.isAuthRequired()} 为 {@code true} 时：
     *     <ul>
     *       <li>若当前登录主体携带 {@code externalIdentityId}（即小程序外部微信会话），按 {@code userId==0}（访客）校验 {@code sessions.externalIdentity()} 或校验 {@code sessions.current()}：会话失效返回 401，会话有效也拒绝访问旧版网关功能返回 403；</li>
     *       <li>否则通过 {@link MiniSessionService#current()} 获取有效在职员工 {@link LoginUser}，为空返回 401；</li>
     *       <li>调用 {@link #hasAccess(String, List, Set)} 校验角色与敏感 Action 权限，未通过返回 403；</li>
     *     </ul>
     *   </li>
     *   <li><b>个人动作防伪造注入：</b>若命中 {@link #PERSONAL_ACTIONS}，强制读取已登录员工核验手机号（为空/空白返回 403），并覆盖写入 {@code payload} 的 {@code phone} 与 {@code parentPhone}；</li>
     *   <li><b>业务执行与异常映射：</b>调用 {@code handler.handle(payload, actor)}，并将 {@link ServiceException}、{@link IllegalArgumentException}、{@link DataAccessException} 及兜底 {@link Exception} 映射为统一 {@link Result}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不开启事务。</li>
     *   <li>权限校验：内部显式执行匿名白名单判断、外部微信身份隔离、员工会话校验与 {@link #hasAccess} 角色校验。</li>
     *   <li>参数校验：手动正则校验 {@code action} 命名并强校验 {@code payload} 必须为 JSON Object（{@link Map}）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若请求 JSON 为字面量 {@code null} 导致 {@code request == null}，{@code request.get("action")} 会触发 {@code NullPointerException}（在现有端到端/单测调用中均传入 Map 对象）；</li>
     *   <li>{@link ServiceException} 仅透传白名单状态码 {@code {400, 401, 403, 404, 409, 422, 503}}，其余业务异常码收敛为 400；</li>
     *   <li>数据库异常（{@link DataAccessException}）记录 {@code action} 与 {@code traceId} 后对外返回通用 503，防止暴露 SQL 细节；未知异常记录日志并返回 500。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #dispatch(Map)}（{@code POST /api/wx/dispatcher}）与 {@link #dispatchV1(Map)}（{@code POST /api/v1/wx/dispatcher}）。</li>
     *   <li>内部依赖：{@link WxActionHandlerRegistry#getHandler(String)}、{@link MiniSessionService#principal()}、{@link MiniSessionService#externalIdentity()}、{@link MiniSessionService#current()}、{@link #hasAccess(String, List, Set)}。</li>
     *   <li>下游交互：分发至 {@link WxActionHandler#handle(Map, LoginUser)} → 各业务 Handler/Service → Mapper/数据表（具体表依 Action 而定）。</li>
     *   <li>返回流向：返回内部不可变记录 {@link Result} 给外层端点方法组装旧版 Map 或新版 {@link ApiV1Response}。</li>
     * </ul></p>
     *
     * @param request 网关请求 Map（含 {@code action} 与可选 {@code payload}）
     * @param traceId 本次网关请求生成的全链路追踪 ID（用于异常日志关联）
     * @return 包含 HTTP 语义状态码、提示信息与业务数据的 {@link Result}
     */
    private Result execute(Map<String, Object> request, String traceId)
    {
        // 严格限制 action 仅允许字母、数字与点号，防止路径穿越、正则注入或超长恶意字符串
        if (!(request.get("action") instanceof String action) || !action.matches("[a-zA-Z0-9.]{1,80}"))
        {
            return Result.error(400, "Action 无效");
        }
        // 已下线预约动作必须先于 registry 查找拦截，确保旧版预约 Handler 彻底不可达
        if (RETIRED_BOOKING_ACTIONS.contains(action))
        {
            return Result.error(410, "预约入口已升级，请更新小程序并使用本人预约");
        }
        // 已停用认证/绑定动作直接返回 503，避免旧弱校验入口被绕过调用
        if (DISABLED_ACTIONS.contains(action))
        {
            return Result.error(503, "此操作等待微信身份验证服务接入");
        }
        WxActionHandler handler = registry.getHandler(action);
        if (handler == null)
        {
            return Result.error(404, "未知的网关操作");
        }
        Object rawPayload = request.get("payload");
        if (rawPayload != null && !(rawPayload instanceof Map<?, ?>))
        {
            return Result.error(400, "Payload 必须是对象");
        }
        Map<String, Object> payload = new HashMap<>();
        if (rawPayload instanceof Map<?, ?> fields)
        {
            // 剥离客户端伪造的 _ 开头内部保留字段（如 _userId/_current_action）和 openid，防止越权冒充身份
            fields.forEach((key, value) -> {
                if (key instanceof String name && !name.startsWith("_") && !"openid".equalsIgnoreCase(name))
                {
                    payload.put(name, value);
                }
            });
        }
        // 由网关在清洗后重新写入可信的当前动作标识，供多动作复用型 Handler（如 ConfigHandler/MessageHandler）分支分发
        payload.put("_current_action", action);
        try
        {
            LoginUser actor = null;
            // 双重门禁：只有动作在 PUBLIC_ACTIONS 白名单内且 Handler 自身声明无需认证时才放行匿名访问
            if (!PUBLIC_ACTIONS.contains(action) || handler.isAuthRequired())
            {
                LoginUser principal = sessions.principal();
                // 若请求携带的是微信外部身份凭证（externalIdentityId != null），需单独验证会话有效性并阻断其访问未完成数据范围改造的旧网关动作
                if (principal != null && principal.getExternalIdentityId() != null)
                {
                    boolean valid = Long.valueOf(0).equals(principal.getUserId())
                            ? sessions.externalIdentity() != null : sessions.current() != null;
                    return valid ? Result.error(403, "此旧版功能等待身份和数据范围接入")
                            : Result.error(401, "登录会话已失效");
                }
                actor = sessions.current();
                if (actor == null)
                {
                    return Result.error(401, "请先登录后再进行此操作");
                }
                if (!hasAccess(action, handler.getRequiredRoles(), actor.getPermissions()))
                {
                    return Result.error(403, "无权限执行此操作");
                }
            }
            if (PERSONAL_ACTIONS.contains(action))
            {
                // 个人维度动作强制从已认证员工账号提取手机号并覆盖载荷，杜绝通过 payload 传参查询他人数据
                String phone = actor.getUser().getPhonenumber();
                if (phone == null || phone.isBlank())
                {
                    return Result.error(403, "账号缺少已核验手机号");
                }
                payload.put("phone", phone);
                payload.put("parentPhone", phone);
            }
            return new Result(200, "ok", handler.handle(payload, actor));
        }
        catch (ServiceException exception)
        {
            Integer code = exception.getCode();
            // 仅透传明确的 REST 语义状态码白名单，其余自定义业务码统一归一为 400
            int status = code != null && Set.of(400, 401, 403, 404, 409, 422, 503).contains(code) ? code : 400;
            return Result.error(status, exception.getMessage());
        }
        catch (IllegalArgumentException exception)
        {
            return Result.error(400, "请求参数无效");
        }
        catch (DataAccessException exception)
        {
            log.error("小程序网关依赖服务不可用 action={} traceId={}", action, traceId);
            return Result.error(503, "服务暂不可用，请稍后重试");
        }
        catch (Exception exception)
        {
            log.error("小程序网关处理失败 action={} traceId={}", action, traceId);
            return Result.error(500, "服务处理异常");
        }
    }

    /**
     * 校验当前已登录用户是否具备执行目标网关 Action 的权限
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若用户权限集合包含超级管理员通配权限 {@code "*:*:*"}，直接放行；</li>
     *   <li>对高敏感管理员动作（{@code appointment.adminCancel}、{@code admin.dashboardStats}）强制要求拥有 {@code "wx:admin"} 权限标识；</li>
     *   <li>对教师/管理共用查看动作（{@code campus.adminDetail}、{@code appointment.adminDetail}）要求拥有 {@code "wx:admin"} 或 {@code "wx:teacher"}；</li>
     *   <li>其余受保护动作按 Handler 声明的 {@code roles} 列表匹配 {@code "wx:" + role}（{@code roles} 为空表示任意已登录在职员工均可访问）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无注解；内部权限判定核心方法。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>依赖 {@link MiniSessionService#current()} 返回的 {@link LoginUser} 已填充非空 {@code permissions} 集合；若 {@code permissions} 为 {@code null} 会抛出 {@code NullPointerException}；</li>
     *   <li>{@code roles} 为 {@code null} 或空列表时默认视为不限制特定微信角色（普通已认证员工即可访问）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #execute(Map, String)} 在认证通过后调用。</li>
     *   <li>内部依赖：无其他子方法依赖（基于集合匹配）。</li>
     *   <li>下游交互：无数据库访问（权限集合已在 {@link MiniSessionService#current()} 阶段完成加载与转换）。</li>
     *   <li>返回流向：返回布尔判定结果给 {@link #execute(Map, String)}，为 {@code false} 时触发 HTTP 403 拦截。</li>
     * </ul></p>
     *
     * @param action      已通过格式校验的网关动作名
     * @param roles       目标 {@link WxActionHandler#getRequiredRoles()} 声明的角色名列表（不带 {@code wx:} 前缀）
     * @param permissions 当前登录员工拥有的权限标识集合（包含菜单权限及 {@code MiniSessionService} 派生的 {@code wx:admin}/{@code wx:teacher}）
     * @return {@code true} 表示允许访问；{@code false} 表示权限不足
     */
    private boolean hasAccess(String action, List<String> roles, Set<String> permissions)
    {
        // 超级管理员全通配权限直接放行
        if (permissions.contains("*:*:*"))
        {
            return true;
        }
        // 高危管理写操作与全校看板统计硬编码锁定 wx:admin，避免因 Handler 配置疏漏导致越权
        if ("appointment.adminCancel".equals(action) || "admin.dashboardStats".equals(action))
        {
            return permissions.contains("wx:admin");
        }
        // 管理端详情接口至少需要管理员或教师身份
        if ("campus.adminDetail".equals(action) || "appointment.adminDetail".equals(action))
        {
            return permissions.contains("wx:admin") || permissions.contains("wx:teacher");
        }
        return roles == null || roles.isEmpty()
                || roles.stream().anyMatch(role -> permissions.contains("wx:" + role));
    }

    /**
     * 构造带精确 HTTP 状态码与禁缓存响应头的 v1 标准响应实体
     *
     * <p><b>核心业务逻辑：</b>设置 HTTP 响应状态码及 {@code Cache-Control: no-store}，防止敏感网关响应被代理或客户端本地缓存。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #dispatchV1(Map)}、{@link #invalidBody()}。</li>
     *   <li>内部依赖：{@link ResponseEntity#status(int)}、{@link CacheControl#noStore()}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：作为最终 HTTP 响应返回给 Spring MVC 序列化输出。</li>
     * </ul></p>
     *
     * @param response 标准 {@link ApiV1Response} 响应信封
     * @param status   HTTP 状态码
     * @return 包装完毕的 {@link ResponseEntity}&lt;{@link ApiV1Response}&gt;
     */
    private ResponseEntity<ApiV1Response> reply(ApiV1Response response, int status)
    {
        // 网关响应包含会话态与实时业务结果，强制 no-store 禁止中间代理与浏览器缓存
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(response);
    }

    /**
     * 网关内部执行结果不可变载体记录
     *
     * <p><b>字段说明：</b>
     * <ul>
     *   <li>{@code status}：HTTP 语义状态码（成功固定为 {@code 200}，异常时为 4xx/5xx）。</li>
     *   <li>{@code message}：业务或错误提示信息（成功为 {@code "ok"}）。</li>
     *   <li>{@code data}：业务处理器返回的响应数据（失败场景固定为 {@code null}）。</li>
     * </ul></p>
     *
     * @param status  内部执行状态码
     * @param message 响应提示消息
     * @param data    业务响应载荷
     */
    private record Result(int status, String message, Object data)
    {
        /**
         * 快速构造无业务数据载荷的失败结果
         *
         * <p><b>【调用链路】</b>
         * <ul>
         *   <li>上游调用方：本类 {@link DoupiWxDispatcherController#execute(Map, String)} 各校验与异常分支。</li>
         *   <li>内部依赖：调用主构造器 {@link Result#Result(int, String, Object)} 并将 {@code data} 置为 {@code null}。</li>
         *   <li>下游交互：无。</li>
         *   <li>返回流向：返回失败 {@link Result} 给外层分发方法转换为最终 HTTP 响应。</li>
         * </ul></p>
         *
         * @param status  错误状态码
         * @param message 错误说明文案
         * @return {@code data} 为 {@code null} 的 {@link Result} 实例
         */
        private static Result error(int status, String message)
        {
            return new Result(status, message, null);
        }
    }
}
