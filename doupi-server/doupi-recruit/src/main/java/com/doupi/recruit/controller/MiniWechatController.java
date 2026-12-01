package com.doupi.recruit.controller;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.service.MiniPhoneSmsService;
import com.doupi.recruit.service.MiniWechatService;
import com.doupi.recruit.service.MiniWechatService.CommandResult;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 微信小程序认证、短信登录及教职工身份绑定审核控制器。
 * <p>
 * 所属分层：Controller 层（隶属 {@code doupi-recruit} 模块）。
 * <p>
 * 核心职责与功能定位：
 * 统一暴露 {@code /api/v1} 前缀下的微信身份认证与员工绑定业务接口，涵盖：
 * <ul>
 *     <li>微信小程序静默/常规凭证登录（{@code POST /auth/wechat}）；</li>
 *     <li>微信小程序登录并同步换取微信授权手机号（{@code POST /auth/wechat/phone}）；</li>
 *     <li>微信会话关联的短信验证码发送与登录（{@code POST /auth/sms/code}、{@code POST /auth/sms/login}）；</li>
 *     <li>访客提交教职工绑定申请（{@code POST /auth/employee-bindings}）；</li>
 *     <li>管理后台审核人员查询待审/已绑定队列、审批（通过/驳回）及撤销绑定（{@code GET /staff/employee-bindings}、
 *     {@code POST /staff/employee-bindings/{id}/review}、{@code POST /staff/employee-bindings/{id}/revoke}）。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 作为校园办公平台小程序端身份入口与管理后台教职工绑定工作流的唯一 HTTP 网关层，
 * 负责基于 Redis Lua 脚本的接口级防刷限流（结合可信反向代理真实 IP 识别）、幂等请求头透传、
 * 以及 {@code /api/v1} 统一响应与脱敏异常转换。
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *     <li>{@link MiniWechatService}：处理微信凭证换取、外部身份入库、会话签发、员工绑定申请/队列/审核/撤销及数据库幂等控制；</li>
 *     <li>{@link MiniPhoneSmsService}：处理短信验证码发送频控、腾讯云短信下发与 Redis 验证码核销；</li>
 *     <li>{@link RedisTemplate} 与 {@link RedisScript}：执行滑动/固定窗口 60 秒限流脚本；</li>
 *     <li>{@link ApiV1Response} / {@link ServiceException}：统一响应封装与业务异常载体；</li>
 *     <li>Spring Web / Jakarta Servlet / SLF4J：路由映射、请求来源 IP 解析、统一异常拦截与脱敏日志输出。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：微信小程序端认证与绑定页面、管理后台员工绑定核实页面；单元测试类 {@code com.doupi.recruit.controller.MiniWechatControllerTest}。</li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>{@link MiniWechatService} → {@code WechatIdentityClient}（微信官方 API）、{@code MiniSessionService}、{@code TokenService}（Redis）、{@code ISysUserService}、{@code MiniIdentityMapper}（数据库表 {@code sys_external_identity}、{@code auth_binding_request}、{@code channel_idempotency}、{@code sys_user}）；</li>
 *             <li>{@link MiniPhoneSmsService} → {@code TencentLoginSmsSender}（腾讯云 SMS SDK）、{@code StringRedisTemplate}（Redis 验证码与发送频控键）、{@link MiniWechatService}；</li>
 *             <li>{@link RedisTemplate} + {@code limitScript}（Redis 限流脚本计数）。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class MiniWechatController
{
    /**
     * 控制器日志记录器，用于记录依赖异常与未预期运行时异常的 traceId 及异常类型（不打印敏感凭据）。
     */
    private static final Logger log = LoggerFactory.getLogger(MiniWechatController.class);

    /**
     * 微信登录、身份签发及员工绑定申请/审批/撤销核心业务服务。
     */
    private final MiniWechatService service;

    /**
     * 微信关联手机号短信验证码发送与核销登录服务。
     */
    private final MiniPhoneSmsService sms;

    /**
     * Redis 客户端模板，用于执行接口限流 Lua 脚本。
     */
    private final RedisTemplate<Object, Object> redis;

    /**
     * 预注入的 Redis 限流 Lua 脚本，返回当前窗口内累计请求次数。
     */
    private final RedisScript<Long> limitScript;

    /**
     * 可信反向代理服务器 IP 集合（不可变），仅当直连对端 IP 命中该集合时才采信 {@code X-Real-IP} 请求头。
     */
    private final Set<String> trustedProxies;

    /**
     * 构造微信身份与绑定控制器实例。
     * <p>
     * 解析配置项 {@code plan.wechat.trusted-proxies} 中以逗号分隔的可信代理地址列表，
     * 去除首尾空白与空项后保存为不可变集合，防止客户端直接直连后端伪造 {@code X-Real-IP} 绕过限流。
     *
     * @param service 微信身份与绑定业务服务
     * @param sms 手机短信验证码登录服务
     * @param redis Redis 操作模板，用于执行限流脚本
     * @param limitScript Redis 限流脚本
     * @param trustedProxies 逗号分隔的可信代理 IP 配置字符串，默认为空字符串
     */
    public MiniWechatController(MiniWechatService service, MiniPhoneSmsService sms, RedisTemplate<Object, Object> redis,
            RedisScript<Long> limitScript, @Value("${plan.wechat.trusted-proxies:}") String trustedProxies)
    {
        this.service = service;
        this.sms = sms;
        this.redis = redis;
        this.limitScript = limitScript;
        // 将配置中的可信代理列表清洗并固化为不可变 Set，避免每次请求重复 split 和空串误匹配
        this.trustedProxies = Arrays.stream(trustedProxies.split(",")).map(String::trim)
                .filter(value -> !value.isEmpty()).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 微信小程序登录接口（仅凭微信临时登录凭证 {@code code} 换取平台会话）。
     * <p>
     * 事务说明：无 {@code @Transactional}；底层调用 {@link MiniWechatService#login(String)} 完成身份 upsert 与查询。
     * 权限校验：无 {@code @PreAuthorize}/{@code @Anonymous} 注解（公开登录入口，由安全配置放行）；前置按来源 IP 执行 60 秒 120 次限流。
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解；{@code code} 长度（1..128）及非空校验由 {@code MiniWechatService} 执行。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>通过 {@link #loginSource(HttpServletRequest)} 提取真实客户端来源 IP；</li>
     *     <li>调用 {@link #throttle(String, int)} 对 {@code mini:wechat:login:{ip}} 执行每 60 秒最多 120 次请求限流；</li>
     *     <li>调用 {@code service.login(body.code())} 交换微信 {@code openId} 并签发平台会话；</li>
     *     <li>通过 {@link #reply(int, String, boolean, Object)} 返回 HTTP 200 响应。</li>
     * </ol>
     * <p>
     * 异常与边界处理：
     * <ul>
     *     <li>请求体缺失或 JSON 格式非法由 {@link #badRequest()} 返回 400；</li>
     *     <li>限流触发抛出 429 {@link ServiceException}，微信凭证无效或服务异常抛出相应 {@link ServiceException}；</li>
     *     <li>Redis 或数据库故障抛出 {@link DataAccessException} 由 {@link #unavailable(DataAccessException)} 返回 503。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：微信小程序端请求 {@code POST /api/v1/auth/wechat}。</li>
     *     <li>内部依赖：调用 {@link #loginSource(HttpServletRequest)}、{@link #throttle(String, int)}、{@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：{@link #throttle} 执行 Redis 限流脚本；{@link MiniWechatService#login(String)} → {@code WechatIdentityClient#exchange(String)}（微信 {@code jscode2session} 接口）→ {@code MiniIdentityMapper#upsertIdentity}/{@code findIdentity}（表 {@code sys_external_identity}）→ {@code ISysUserService#selectUserById}（表 {@code sys_user}）→ {@code TokenService#createToken}（Redis 会话缓存）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 包含 {@code token}、{@code kind}（{@code STAFF}/{@code VISITOR}）、{@code userId}、{@code identityId}。</li>
     * </ul>
     *
     * @param body 登录请求体，包含微信 {@code wx.login} 获取的临时凭证 {@code code}
     * @param request 当前 HTTP 请求对象，用于解析限流来源 IP
     * @return 封装登录令牌与身份摘要的统一响应实体
     */
    @PostMapping("/auth/wechat")
    public ResponseEntity<ApiV1Response> login(@RequestBody LoginBody body, HttpServletRequest request)
    {
        // 按来源 IP 对登录接口实施 60 秒 120 次频控，防止恶意刷取 jscode2session
        throttle("mini:wechat:login:" + loginSource(request), 120);
        return reply(200, "ok", false, service.login(body.code()));
    }

    /**
     * 微信小程序登录并核验手机号接口。
     * <p>
     * 事务说明：无 {@code @Transactional}；委托 {@link MiniWechatService#loginWithPhone(String, String)} 执行。
     * 权限校验：公开登录入口；执行与 {@link #login} 共享的来源 IP 限流键（60 秒 120 次）。
     * 参数校验：无 {@code @Validated}/{@code @Valid}；由 {@code MiniWechatService} 校验 {@code code} 与 {@code phoneCode}（长度 1..128）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>提取请求来源 IP 并执行 {@code mini:wechat:login:{ip}} 限流检查；</li>
     *     <li>调用 {@code service.loginWithPhone(body.code(), body.phoneCode())} 分别向微信换取 {@code openId} 与中国大陆手机号；</li>
     *     <li>生成绑定了外部身份及 {@code verifiedPhone} 的平台令牌并返回 HTTP 200。</li>
     * </ol>
     * <p>
     * 异常与边界处理：
     * 非法 JSON 请求体返回 400；手机号授权码过期/无效由 {@code WechatIdentityClient} 抛出 401 {@link ServiceException}；非中国大陆手机号返回 400。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：微信小程序端授权手机号登录请求 {@code POST /api/v1/auth/wechat/phone}。</li>
     *     <li>内部依赖：调用 {@link #loginSource(HttpServletRequest)}、{@link #throttle(String, int)}、{@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：Redis 限流脚本；{@link MiniWechatService#loginWithPhone(String, String)} → {@code WechatIdentityClient#exchange}/{@code exchangePhone}（微信 {@code jscode2session}、{@code stable_token} 与手机号解析接口）→ {@code MiniIdentityMapper}（{@code sys_external_identity}）→ {@code ISysUserService}（{@code sys_user}）→ {@code TokenService}（Redis）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 含 {@code token}、{@code kind}、{@code userId}、{@code identityId}。</li>
     * </ul>
     *
     * @param body 请求体，包含微信登录 {@code code} 与手机号授权凭证 {@code phoneCode}
     * @param request 当前 HTTP 请求对象，用于解析限流来源 IP
     * @return 封装登录令牌与身份摘要的统一响应实体
     */
    @PostMapping("/auth/wechat/phone")
    public ResponseEntity<ApiV1Response> loginWithPhone(@RequestBody PhoneLoginBody body, HttpServletRequest request)
    {
        throttle("mini:wechat:login:" + loginSource(request), 120);
        return reply(200, "ok", false, service.loginWithPhone(body.code(), body.phoneCode()));
    }

    /**
     * 发送微信登录关联的手机短信验证码接口。
     * <p>
     * 事务说明：无 {@code @Transactional}。
     * 权限校验：公开认证前置接口；Controller 层按 IP 限流（60 秒 20 次），Service 层按 {@code openId} 和 {@code phone} 额外实施 60 秒冷却占位。
     * 参数校验：无 {@code @Validated}/{@code @Valid}；手机号正则（{@code 1[3-9][0-9]{9}}）与 {@code wechatCode} 长度由 {@link MiniPhoneSmsService#sendCode(String, String)} 校验。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>按来源 IP 执行每 60 秒最多 20 次的短信发送接口防刷限流；</li>
     *     <li>调用 {@code sms.sendCode(body.phone(), body.wechatCode())} 校验短信配置、换取微信 {@code openId}、占位防重发锁并调用腾讯云 SMS 下发 6 位验证码（有效期 5 分钟）；</li>
     *     <li>返回重试倒计时秒数 {@code resendAfter}。</li>
     * </ol>
     * <p>
     * 异常与边界处理：
     * 短信通道未配置返回 503；手机号格式错误返回 400；同一 IP/微信/手机号冷却期内重复请求返回 429；Redis 不可用返回 503。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：微信小程序短信验证码登录页面请求 {@code POST /api/v1/auth/sms/code}。</li>
     *     <li>内部依赖：调用 {@link #loginSource(HttpServletRequest)}、{@link #throttle(String, int)}、{@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：Redis 限流脚本；{@link MiniPhoneSmsService#sendCode(String, String)} → {@link MiniWechatService#authenticateWechat(String)}（微信 {@code jscode2session}）→ {@code TencentLoginSmsSender#send}（腾讯云短信 API）→ Redis 写入发送频控键及验证码键（{@code mini:sms:code:...}）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 为 {@code {"resendAfter": 60}}。</li>
     * </ul>
     *
     * @param body 请求体，包含接收验证码的 11 位大陆手机号 {@code phone} 与微信临时凭证 {@code wechatCode}
     * @param request 当前 HTTP 请求对象，用于解析限流来源 IP
     * @return 封装短信重发等待秒数的统一响应实体
     */
    @PostMapping("/auth/sms/code")
    public ResponseEntity<ApiV1Response> sendSmsCode(@RequestBody SmsSendBody body, HttpServletRequest request)
    {
        // 短信接口成本高且易受轰炸攻击，因此按来源 IP 收紧为每 60 秒最多 20 次
        throttle("mini:sms:send:ip:" + loginSource(request), 20);
        return reply(200, "ok", false, sms.sendCode(body.phone(), body.wechatCode()));
    }

    /**
     * 使用手机短信验证码配合微信凭证完成平台登录接口。
     * <p>
     * 事务说明：无 {@code @Transactional}。
     * 权限校验：公开认证接口；按来源 IP 执行 60 秒 120 次限流（与微信登录共用 {@code mini:wechat:login:} 桶）。
     * 参数校验：无 {@code @Validated}/{@code @Valid}；由 {@link MiniPhoneSmsService#login(String, String, String)} 校验手机号格式与 6 位数字验证码格式。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>按来源 IP 执行 {@code mini:wechat:login:{ip}} 限流检查；</li>
     *     <li>调用 {@code sms.login(body.phone(), body.code(), body.wechatCode())} 换取 {@code openId} 并通过 Redis Lua 脚本原子校验验证码（最多容错 5 次，成功或耗尽即删除）；</li>
     *     <li>验证通过后委托 {@code MiniWechatService#issueSession} 签发带已核验手机号的会话令牌；</li>
     *     <li>通过 {@link #reply} 返回 HTTP 200。</li>
     * </ol>
     * <p>
     * 异常与边界处理：
     * 验证码非 6 位数字返回 400；验证码错误或已过期返回 401；Redis 不可用返回 503。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：微信小程序短信登录页面提交请求 {@code POST /api/v1/auth/sms/login}。</li>
     *     <li>内部依赖：调用 {@link #loginSource(HttpServletRequest)}、{@link #throttle(String, int)}、{@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：Redis 限流脚本；{@link MiniPhoneSmsService#login(String, String, String)} → {@link MiniWechatService#authenticateWechat}（微信接口）→ Redis 原子核销 Lua 脚本（{@code mini:sms:code:...}）→ {@link MiniWechatService#issueSession}（表 {@code sys_external_identity}、{@code sys_user} 及 Redis 会话令牌）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 包含 {@code token}、{@code kind}、{@code userId}、{@code identityId}。</li>
     * </ul>
     *
     * @param body 短信登录请求体，包含手机号 {@code phone}、6 位验证码 {@code code} 及微信 {@code wechatCode}
     * @param request 当前 HTTP 请求对象，用于解析限流来源 IP
     * @return 封装登录令牌与身份摘要的统一响应实体
     */
    @PostMapping("/auth/sms/login")
    public ResponseEntity<ApiV1Response> loginWithSms(@RequestBody SmsLoginBody body, HttpServletRequest request)
    {
        throttle("mini:wechat:login:" + loginSource(request), 120);
        return reply(200, "ok", false, sms.login(body.phone(), body.code(), body.wechatCode()));
    }

    /**
     * 微信小程序访客提交教职工身份绑定申请接口（支持幂等重放）。
     * <p>
     * 事务说明：由下游 {@link MiniWechatService#apply(String, String, String)} 开启 {@code @Transactional} 数据库事务。
     * 权限校验：无 {@code @PreAuthorize}；{@code MiniWechatService#apply} 强制校验调用者必须为已通过微信登录且尚未绑定员工（{@code userId == 0}）的访客主体。
     * 参数校验：无 {@code @Validated}/{@code @Valid}；{@code username}（1..30）、{@code reason}（5..300）及必填请求头 {@code Idempotency-Key}（8..64 位合法字符）在 Service 层校验。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>若当前认证主体 {@code actor} 具备 {@code externalIdentityId}，先按外部身份 ID 执行每 60 秒最多 20 次提交限流；</li>
     *     <li>调用 {@code service.apply(body.username(), body.reason(), key)} 校验访客状态、锁定外部身份行、核查目标活跃员工账号、插入待审绑定单并将外部身份状态置为 {@code PENDING}；</li>
     *     <li>通过 {@link #success(CommandResult)} 输出命令结果（新建成功通常返回 HTTP 201，幂等重放返回原结果并标记 {@code replayed=true}）。</li>
     * </ol>
     * <p>
     * 异常与边界处理：
     * <ul>
     *     <li>{@code actor} 为 {@code null} 或无 {@code externalIdentityId} 时跳过 Controller 层限流，由 {@code service.apply} 抛出 401/403；</li>
     *     <li>同一 {@code Idempotency-Key} 携带不同请求参数时由 Service 抛出 409 冲突；目标账号不存在/停用返回 404；已有待核实或已绑定记录返回 409。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：微信小程序访客端员工绑定申请页请求 {@code POST /api/v1/auth/employee-bindings}。</li>
     *     <li>内部依赖：调用 {@link #throttle(String, int)}、{@link #success(CommandResult)}（进而调用 {@link #reply}）。</li>
     *     <li>下游交互：Redis 限流脚本；{@link MiniWechatService#apply(String, String, String)} → {@code MiniSessionService#principal}/{@code externalIdentity} → {@code ISysUserService#selectUserByUserName} → {@code MiniIdentityMapper}（操作表 {@code channel_idempotency}、{@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}（HTTP 201），{@code replayed} 标识是否命中幂等缓存，{@code data} 包含 {@code bindingRequestId}、{@code status}、{@code version}、{@code loginAgainRequired}。</li>
     * </ul>
     *
     * @param body 绑定申请请求体，包含待绑定的学校账号 {@code username} 与申请说明 {@code reason}
     * @param actor Spring Security 注入的当前登录主体，用于提取外部身份 ID 进行限流
     * @param key 请求头 {@code Idempotency-Key}，用于保障写操作幂等性（虽然 {@code required = false} 以免缺失时触发框架默认 400，但 Service 层会强制校验格式）
     * @return 封装绑定申请结果及幂等重放标志的统一响应实体
     */
    @PostMapping("/auth/employee-bindings")
    public ResponseEntity<ApiV1Response> apply(@RequestBody ApplyBody body, @AuthenticationPrincipal LoginUser actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String key)
    {
        // 仅在存在外部身份 ID 时按 identityId 维度限流；未登录或非微信会话交给 Service 层返回准确的 401/403
        if (actor != null && actor.getExternalIdentityId() != null)
        {
            throttle("mini:wechat:binding:" + actor.getExternalIdentityId(), 20);
        }
        return success(service.apply(body.username(), body.reason(), key));
    }

    /**
     * 管理后台分页查询员工绑定审核队列（包含待核实 {@code PENDING} 与当前生效 {@code VERIFIED} 记录）。
     * <p>
     * 事务说明：无 {@code @Transactional} 注解，纯只读游标分页查询。
     * 权限校验：无 {@code @PreAuthorize}；由 {@link MiniWechatService#queue(Long)} 内部通过 {@code reviewer()} 校验调用者必须是后台登录员工（拒绝小程序身份直接审核）且具备管理员身份或 {@code identity:binding:approve} 权限，并按其部门数据范围过滤结果。
     * 参数校验：无 {@code @Validated}/{@code @Valid}；{@code before} 为可选游标参数，若传入非正数（{@code <= 0}）由 Service 抛出 400 {@link ServiceException}，类型不匹配由 {@link #badRequest()} 返回 400。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>调用 {@code service.queue(before)} 获取当前审核人数据权限范围内的最多 100 条绑定记录；</li>
     *     <li>计算下一页游标 {@code nextBefore}（满 100 条时取最后一条 ID 字符串，否则为空串）；</li>
     *     <li>返回 HTTP 200 及列表数据。</li>
     * </ol>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：学校管理后台员工绑定审核列表页请求 {@code GET /api/v1/staff/employee-bindings}。</li>
     *     <li>内部依赖：调用 {@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：{@link MiniWechatService#queue(Long)} → {@code MiniSessionService#principal}/{@code current}/{@code scopeDeptIds} → {@code MiniIdentityMapper#selectQueue}（联表查询 {@code auth_binding_request}、{@code sys_user}、{@code sys_external_identity}）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 包含 {@code items} 列表与 {@code nextBefore} 分页游标。</li>
     * </ul>
     *
     * @param before 可选游标参数（上一页末尾的 {@code bindingRequestId}），传 {@code null} 时从最新记录开始查询
     * @return 封装审核队列列表及下一页游标的统一响应实体
     */
    @GetMapping("/staff/employee-bindings")
    public ResponseEntity<ApiV1Response> queue(@RequestParam(required = false) Long before)
    {
        return reply(200, "ok", false, service.queue(before));
    }

    /**
     * 管理后台审核员工绑定申请接口（通过或驳回，支持乐观锁版本校验与幂等重放）。
     * <p>
     * 事务说明：由 {@link MiniWechatService#review(long, Long, String, String, String)} 开启 {@code @Transactional} 事务。
     * 权限校验：由 {@code MiniWechatService#review} 校后台操作员登录态、{@code identity:binding:approve} 权限、部门数据范围，并禁止核实本人申请（{@code actor.userId() == binding.staffId()} 时拒绝 403）。
     * 参数校验：路径参数 {@code id} 类型不匹配由 {@link #badRequest()} 处理；{@code expectedVersion}、{@code decision}（{@code APPROVE}/{@code REJECT}）、{@code remark}（1..300）及 {@code Idempotency-Key} 由 Service 校验。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>透传路径编号 {@code id}、请求体版本/结论/备注及幂等键至 {@code service.review}；</li>
     *     <li>Service 层在幂等锁与行锁保护下校验状态与版本一致，若通过则同时核验目标员工仍为活跃状态，随后更新 {@code auth_binding_request} 与 {@code sys_external_identity}；</li>
     *     <li>调用 {@link #success(CommandResult)} 返回最新状态、递增后版本号及 {@code replayed} 标志。</li>
     * </ol>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：学校管理后台绑定核实页提交请求 {@code POST /api/v1/staff/employee-bindings/{id}/review}。</li>
     *     <li>内部依赖：调用 {@link #success(CommandResult)} → {@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：{@link MiniWechatService#review} → {@code MiniSessionService} → {@code MiniIdentityMapper}（加锁并更新 {@code channel_idempotency}、{@code sys_external_identity}、{@code auth_binding_request}，锁定校验 {@code sys_user}）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}（HTTP 200），{@code data} 含 {@code bindingRequestId}、{@code status}（{@code VERIFIED}/{@code REJECTED}）、{@code version}、{@code loginAgainRequired}。</li>
     * </ul>
     *
     * @param id 路径变量，绑定申请记录主键 {@code binding_request_id}
     * @param body 审核请求体，包含乐观锁版本号 {@code expectedVersion}、审核结论 {@code decision} 与备注 {@code remark}
     * @param key 请求头 {@code Idempotency-Key}，用于保障审核命令幂等执行
     * @return 封装审核结果及幂等重放标志的统一响应实体
     */
    @PostMapping("/staff/employee-bindings/{id}/review")
    public ResponseEntity<ApiV1Response> review(@PathVariable long id, @RequestBody ReviewBody body,
            @RequestHeader(value = "Idempotency-Key", required = false) String key)
    {
        return success(service.review(id, body.expectedVersion(), body.decision(), body.remark(), key));
    }

    /**
     * 管理后台撤销已生效的员工微信绑定关系接口（支持乐观锁版本校验与幂等重放）。
     * <p>
     * 事务说明：由 {@link MiniWechatService#revoke(long, Long, String)} 开启 {@code @Transactional} 事务。
     * 权限校验：由 {@code MiniWechatService#revoke} 校验后台审核员身份、{@code identity:binding:approve} 权限、部门数据范围且禁止操作本人绑定记录。
     * 参数校验：路径参数 {@code id}、请求体 {@code expectedVersion}（非负）及 {@code Idempotency-Key} 由框架或 Service 校验。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>调用 {@code service.revoke(id, body.expectedVersion(), key)} 锁定外部身份与当前生效绑定记录，校验状态为 {@code VERIFIED} 且版本号匹配；</li>
     *     <li>保留原审核通过历史记录不变，将 {@code sys_external_identity} 解绑并置为 {@code REVOKED}；</li>
     *     <li>通过 {@link #success(CommandResult)} 返回撤销结果。</li>
     * </ol>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：学校管理后台已绑定列表页请求 {@code POST /api/v1/staff/employee-bindings/{id}/revoke}。</li>
     *     <li>内部依赖：调用 {@link #success(CommandResult)} → {@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：{@link MiniWechatService#revoke} → {@code MiniSessionService} → {@code MiniIdentityMapper}（操作表 {@code channel_idempotency}、{@code sys_external_identity}、{@code auth_binding_request}）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}（HTTP 200），{@code data} 含 {@code bindingRequestId}、{@code status="REVOKED"}、{@code version}、{@code loginAgainRequired=true}。</li>
     * </ul>
     *
     * @param id 路径变量，要撤销的绑定申请记录主键 {@code binding_request_id}
     * @param body 撤销请求体，包含乐观锁版本号 {@code expectedVersion}
     * @param key 请求头 {@code Idempotency-Key}，用于保障撤销命令幂等执行
     * @return 封装撤销结果及幂等重放标志的统一响应实体
     */
    @PostMapping("/staff/employee-bindings/{id}/revoke")
    public ResponseEntity<ApiV1Response> revoke(@PathVariable long id, @RequestBody RevokeBody body,
            @RequestHeader(value = "Idempotency-Key", required = false) String key)
    {
        return success(service.revoke(id, body.expectedVersion(), key));
    }

    /**
     * 业务异常统一处理器。
     * <p>
     * 捕获本控制器内限流及下游 Service 层抛出的 {@link ServiceException}，
     * 将异常携带的状态码（缺省默认 400）与提示文案转换为标准 {@code /api/v1} 错误响应。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 异常处理机制（当任意接口方法或 {@link #throttle} 抛出 {@link ServiceException} 时触发）。</li>
     *     <li>内部依赖：调用 {@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：无外部资源访问。</li>
     *     <li>返回流向：返回对应 HTTP 状态码（如 400、401、403、404、409、429、503）及业务错误信息的 {@link ResponseEntity}。</li>
     * </ul>
     *
     * @param exception 捕获到的业务异常对象
     * @return 封装错误码与异常消息的统一响应实体
     */
    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<ApiV1Response> serviceError(ServiceException exception)
    {
        // 若 ServiceException 未显式指定状态码，则兜底按 400 客户端请求错误处理
        int status = exception.getCode() == null ? 400 : exception.getCode();
        return reply(status, exception.getMessage(), false, null);
    }

    /**
     * 请求参数反序列化或类型绑定失败异常处理器。
     * <p>
     * 捕获请求体 JSON 缺失/语法错误（{@link HttpMessageNotReadableException}）以及路径/查询参数类型不匹配
     * （{@link MethodArgumentTypeMismatchException}），屏蔽底层框架细节并返回统一的 400 错误提示。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与消息转换器异常解析流程。</li>
     *     <li>内部依赖：调用 {@link #reply(int, String, boolean, Object)}。</li>
     *     <li>下游交互：无外部资源访问。</li>
     *     <li>返回流向：返回 HTTP 400（{@code code=400, msg="请求参数无效", data=null}）。</li>
     * </ul>
     *
     * @return HTTP 400 参数无效统一响应实体
     */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiV1Response> badRequest()
    {
        return reply(400, "请求参数无效", false, null);
    }

    /**
     * 数据访问层（MySQL / Redis）异常兜底处理器。
     * <p>
     * 先构造含随机 {@code traceId} 的 503 响应对象，再记录仅含 {@code traceId} 与异常简单类名的错误日志，
     * 确保既方便运维关联排查，又不会向客户端或日志泄露 SQL、表结构或凭据信息。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 异常解析器（当限流 Redis 调用或 Mapper 数据库操作抛出 {@link DataAccessException} 时触发）。</li>
     *     <li>内部依赖：调用 {@link ApiV1Response#of(int, String, Object)} 与 {@link Logger#error(String, Object, Object)}。</li>
     *     <li>下游交互：写入应用错误日志。</li>
     *     <li>返回流向：返回 HTTP 503（{@code code=503, msg="身份服务暂不可用", data=null}，禁用缓存）。</li>
     * </ul>
     *
     * @param exception 捕获到的数据访问异常
     * @return HTTP 503 服务暂不可用统一响应实体
     */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiV1Response> unavailable(DataAccessException exception)
    {
        ApiV1Response response = ApiV1Response.of(503, "身份服务暂不可用", null);
        // 仅记录 traceId 与异常类名，避免将敏感数据库或 Redis 异常堆栈直接暴露给调用方
        log.error("微信身份服务依赖异常 traceId={} type={}", response.traceId(), exception.getClass().getSimpleName());
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(response);
    }

    /**
     * 未捕获运行时异常最终兜底处理器。
     * <p>
     * 捕获未被 {@link ServiceException}、参数绑定异常或 {@link DataAccessException} 拦截的其他 {@link RuntimeException}，
     * 生成追踪号并脱敏记录错误日志后返回 HTTP 500。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 异常解析器（当控制器及下游服务抛出未预期的 {@link RuntimeException} 时触发）。</li>
     *     <li>内部依赖：调用 {@link ApiV1Response#of(int, String, Object)} 与 {@link Logger#error(String, Object, Object)}。</li>
     *     <li>下游交互：写入应用错误日志。</li>
     *     <li>返回流向：返回 HTTP 500（{@code code=500, msg="身份服务处理失败", data=null}，禁用缓存）。</li>
     * </ul>
     *
     * @param exception 捕获到的未预期运行时异常
     * @return HTTP 500 内部处理失败统一响应实体
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiV1Response> unexpected(RuntimeException exception)
    {
        ApiV1Response response = ApiV1Response.of(500, "身份服务处理失败", null);
        log.error("微信身份服务执行异常 traceId={} type={}", response.traceId(), exception.getClass().getSimpleName());
        return ResponseEntity.status(500).cacheControl(CacheControl.noStore()).body(response);
    }

    /**
     * 基于 Redis Lua 脚本执行固定 60 秒窗口限流检查。
     * <p>
     * 业务规则与边界处理：
     * <ul>
     *     <li>调用 {@code redis.execute(limitScript, List.of(key), count, 60)} 原子递增并获取当前 60 秒窗口内的计数；</li>
     *     <li>若脚本返回 {@code null}（Redis 异常或脚本未返回结果），采取故障安全策略（Fail-Closed）抛出 503 {@link ServiceException}，防止存储异常期间被刷接口；</li>
     *     <li>若计数严格大于 {@code count}，抛出 429 {@link ServiceException}（「请求过于频繁，请稍后重试」）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类方法 {@link #login}、{@link #loginWithPhone}、{@link #sendSmsCode}、{@link #loginWithSms}、{@link #apply}。</li>
     *     <li>内部依赖：依赖成员变量 {@link #redis} 与 {@link #limitScript}。</li>
     *     <li>下游交互：向 Redis 执行限流 Lua 脚本并读写 {@code key} 对应的计数键。</li>
     *     <li>返回流向：无返回值；超限或异常时通过抛出 {@link ServiceException} 中断请求并流向 {@link #serviceError(ServiceException)}。</li>
     * </ul>
     *
     * @param key Redis 限流键（包含业务场景与来源 IP 或外部身份 ID）
     * @param count 60 秒窗口内允许的最大请求次数阈值
     * @throws ServiceException 当 Redis 脚本返回空时抛出 503，当请求超出 {@code count} 时抛出 429
     */
    private void throttle(String key, int count)
    {
        Long result = redis.execute(limitScript, List.of(key), count, 60);
        // 脚本返回 null 时拒绝放行而非降级放通，防止认证与短信接口在缓存故障期遭受暴力请求
        if (result == null)
        {
            throw new ServiceException("身份服务暂不可用", 503);
        }
        if (result > count)
        {
            throw new ServiceException("请求过于频繁，请稍后重试", 429);
        }
    }

    /**
     * 解析当前请求的真实客户端来源 IP，用于限流键拼接（包级可见以便单元测试直接验证）。
     * <p>
     * 安全边界与逻辑步骤：
     * <ol>
     *     <li>获取 TCP 直连对端地址 {@code peer = request.getRemoteAddr()}；</li>
     *     <li>仅当 {@code peer} 位于配置的 {@link #trustedProxies} 集合内时，才读取请求头 {@code X-Real-IP}；</li>
     *     <li>对 {@code X-Real-IP} 校验是否符合 IPv4 点分十进制格式或 IPv6 字符集及长度（2..45），防止注入逗号拼接值、非法字符或超长头污染 Redis 键；</li>
     *     <li>若代理不可信或 {@code X-Real-IP} 缺失/格式不合法，则回退使用 {@code peer}。</li>
     * </ol>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类 {@link #login}、{@link #loginWithPhone}、{@link #sendSmsCode}、{@link #loginWithSms}；单元测试 {@code MiniWechatControllerTest#loginRateLimitTrustsOnlyExplicitProxyPeers}。</li>
     *     <li>内部依赖：读取不可变集合 {@link #trustedProxies}。</li>
     *     <li>下游交互：读取 {@link HttpServletRequest#getRemoteAddr()} 与 {@link HttpServletRequest#getHeader(String)}。</li>
     *     <li>返回流向：返回可信的客户端 IP 字符串，拼接后作为 {@link #throttle(String, int)} 的 Redis key 后缀。</li>
     * </ul>
     *
     * @param request 当前 HTTP 请求对象
     * @return 经可信代理校验与格式校验后的客户端 IP 地址字符串
     */
    String loginSource(HttpServletRequest request)
    {
        String peer = request.getRemoteAddr();
        // 仅信任显式配置的反代节点传入的 X-Real-IP，防止直连攻击者伪造请求头绕过限流
        String forwarded = trustedProxies.contains(peer) ? request.getHeader("X-Real-IP") : null;
        // 校验 IPv4 或 IPv6 基础格式，拒绝含逗号、空格或异常字符的头值进入限流 key
        if (forwarded != null && (forwarded.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")
                || (forwarded.contains(":") && forwarded.matches("[0-9a-fA-F:.]{2,45}"))))
        {
            return forwarded;
        }
        return peer;
    }

    /**
     * 将 Service 层幂等写命令结果 {@link CommandResult} 转换为统一 HTTP 响应。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类写命令接口 {@link #apply}、{@link #review}、{@link #revoke}。</li>
     *     <li>内部依赖：调用 {@link #reply(int, String, boolean, Object)}，透传 {@code result.status()}、{@code result.replayed()} 与 {@code result.data()}。</li>
     *     <li>下游交互：无。</li>
     *     <li>返回流向：直接作为写命令 Controller 接口的返回值输出。</li>
     * </ul>
     *
     * @param result Service 层返回的命令执行结果记录
     * @return 封装状态码、幂等重放标志与业务数据的 {@link ResponseEntity}
     */
    private ResponseEntity<ApiV1Response> success(CommandResult result)
    {
        return reply(result.status(), "ok", result.replayed(), result.data());
    }

    /**
     * 构建统一格式的 {@code /api/v1} HTTP 响应实体并强制禁用缓存。
     * <p>
     * 业务规则：当 HTTP 状态码小于 300（如 200、201）时，响应体业务码 {@code code} 统一设为 {@code 0}；
     * 否则直接使用 {@code status} 作为业务错误码，并生成随机 UUID 作为 {@code traceId}，设置 {@code Cache-Control: no-store}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类各查询/登录接口方法、{@link #success(CommandResult)}、{@link #serviceError(ServiceException)}、{@link #badRequest()}。</li>
     *     <li>内部依赖：构造 {@link ApiV1Response}。</li>
     *     <li>下游交互：无。</li>
     *     <li>返回流向：作为 HTTP 响应返回给调用方。</li>
     * </ul>
     *
     * @param status HTTP 状态码（2xx 成功或 4xx/5xx 错误）
     * @param message 响应描述信息
     * @param replayed 是否为幂等键重放响应（仅写命令重放时为 {@code true}）
     * @param data 业务响应数据载荷，异常场景为 {@code null}
     * @return 携带 {@code Cache-Control: no-store} 响应头的 {@link ResponseEntity}
     */
    private ResponseEntity<ApiV1Response> reply(int status, String message, boolean replayed, Object data)
    {
        // 所有 2xx 成功状态（包括创建的 201）在响应体中均归口为业务成功码 0
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ApiV1Response(status < 300 ? 0 : status, message, UUID.randomUUID().toString(), replayed, data));
    }

    /**
     * 微信小程序登录请求体 DTO（不直接映射数据库表，仅用于承接 {@code POST /api/v1/auth/wechat} 入参）。
     *
     * @param code 微信小程序 {@code wx.login()} 返回的临时登录凭证（由 Service 校验长度 1..128）
     */
    public record LoginBody(String code) {}

    /**
     * 微信小程序手机号授权登录请求体 DTO（仅用于承接 {@code POST /api/v1/auth/wechat/phone} 入参）。
     *
     * @param code 微信小程序 {@code wx.login()} 返回的临时登录凭证（用于换取 {@code openId}）
     * @param phoneCode 微信手机号快速验证组件返回的一次性动态令牌 {@code code}（用于换取中国大陆手机号）
     */
    public record PhoneLoginBody(String code, String phoneCode) {}

    /**
     * 微信关联短信验证码发送请求体 DTO（仅用于承接 {@code POST /api/v1/auth/sms/code} 入参）。
     *
     * @param phone 目标接收短信的 11 位中国大陆手机号（格式 {@code 1[3-9][0-9]{9}}）
     * @param wechatCode 微信小程序 {@code wx.login()} 返回的临时登录凭证，用于绑定验证码所属微信身份
     */
    public record SmsSendBody(String phone, String wechatCode) {}

    /**
     * 微信关联短信验证码登录请求体 DTO（仅用于承接 {@code POST /api/v1/auth/sms/login} 入参）。
     *
     * @param phone 登录使用的 11 位中国大陆手机号
     * @param code 6 位数字短信验证码
     * @param wechatCode 微信小程序 {@code wx.login()} 返回的临时登录凭证，需与发码时的微信身份一致
     */
    public record SmsLoginBody(String phone, String code, String wechatCode) {}

    /**
     * 教职工身份绑定申请请求体 DTO（业务数据落库至 {@code auth_binding_request} 及关联 {@code sys_user}）。
     *
     * @param username 待绑定的学校后台教职工登录账号（对应表 {@code sys_user.user_name}，长度 1..30）
     * @param reason 访客提交的身份核实说明或工号部门佐证信息（对应表 {@code auth_binding_request.reason}，长度 5..300）
     */
    public record ApplyBody(String username, String reason) {}

    /**
     * 教职工绑定申请审核请求体 DTO（业务数据更新至 {@code auth_binding_request} 与 {@code sys_external_identity}）。
     *
     * @param expectedVersion 乐观锁期望版本号（对应表 {@code auth_binding_request.version}，必须为非负整数）
     * @param decision 审核结论字典值：仅允许 {@code "APPROVE"}（核实通过）或 {@code "REJECT"}（核实驳回）
     * @param remark 审核备注说明（对应表 {@code auth_binding_request.review_remark}，长度 1..300）
     */
    public record ReviewBody(Long expectedVersion, String decision, String remark) {}

    /**
     * 撤销已生效教职工微信绑定请求体 DTO（业务操作解除 {@code sys_external_identity} 的员工绑定并保留 {@code auth_binding_request} 历史）。
     *
     * @param expectedVersion 乐观锁期望版本号（对应表 {@code auth_binding_request.version}，必须为非负整数）
     */
    public record RevokeBody(Long expectedVersion) {}
}
