package com.doupi.recruit.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.framework.web.service.TokenService;
import com.doupi.recruit.service.MiniSessionService;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统一登录会话查询与注销控制器。
 * <p>
 * 所属分层：Controller 层（隶属 {@code doupi-recruit} 模块）。
 * <p>
 * 核心职责与功能定位：
 * 对外提供 {@code /api/v1/auth} 命名空间下的当前登录会话信息查询（{@code GET /me}）
 * 与当前令牌注销（{@code POST /logout}）能力，统一承接小程序端（访客态 {@code VISITOR} /
 * 已绑定教职工态 {@code STAFF}）以及管理后台教职工态的身份上下文回显与退出登录请求。
 * <p>
 * 业务定位与适用场景：
 * 在用户端或前端启动初始化、重新进入小程序页面、完成员工绑定审批后重登校验，以及主动退出登录时调用。
 * 会话鉴权严格依赖服务端实时数据库状态与绑定版本号校验，防止已停用教职工、已撤销绑定或已升级版本的旧会话继续生效。
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *     <li>{@link MiniSessionService}：负责从 Spring Security 上下文、数据库实时用户表及外部身份映射表中解析并校验最新会话态与部门数据范围；</li>
 *     <li>{@link TokenService}：负责删除 Redis 中存储的当前登录令牌缓存，完成单会话注销；</li>
 *     <li>{@link ApiV1Response}：项目 {@code /api/v1} 统一响应体封装；</li>
 *     <li>Spring Web / Spring Security / Spring DAO：提供 REST 路由映射、安全上下文读写、无缓存响应头控制及数据访问异常捕获。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：微信小程序端与管理后台前端的 HTTP 会话检查/注销请求；单元测试类 {@code com.doupi.recruit.controller.MiniSessionControllerTest}。</li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>{@link MiniSessionService} → {@code ISysUserService}、{@code SysPermissionService}、{@code SysDeptMapper}、{@code MiniIdentityMapper}（读取 {@code sys_user}、{@code sys_dept}、{@code sys_external_identity}、{@code auth_binding_request} 等表）；</li>
 *             <li>{@link TokenService}（操作 Redis 登录令牌缓存）；</li>
 *             <li>{@link org.springframework.security.core.context.SecurityContextHolder}（清理当前请求线程的认证上下文）。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/auth")
public class MiniSessionController
{
    /**
     * 小程序及后台统一会话解析服务，用于实时核验用户状态、外部身份绑定关系、菜单权限与数据权限部门范围。
     */
    private final MiniSessionService sessions;

    /**
     * 令牌管理服务，用于注销时从 Redis 删除当前登录会话的令牌记录。
     */
    private final TokenService tokens;

    /**
     * 构造会话控制器实例，通过构造器注入会话服务与令牌服务。
     *
     * @param sessions 统一会话解析服务，不可为 {@code null}
     * @param tokens 令牌缓存管理服务，不可为 {@code null}
     */
    public MiniSessionController(MiniSessionService sessions, TokenService tokens)
    {
        this.sessions = sessions;
        this.tokens = tokens;
    }

    /**
     * 查询当前请求对应的实时登录会话详情。
     * <p>
     * 事务说明：无 {@code @Transactional} 注解，本接口仅执行只读会话与身份状态核验。
     * 权限校验：无类/方法级 {@code @PreAuthorize} 或 {@code @Anonymous} 注解；依靠方法内部调用
     * {@link MiniSessionService#current()}、{@link MiniSessionService#principal()} 与
     * {@link MiniSessionService#externalIdentity()} 对认证主体、账号激活状态及外部身份绑定版本进行实时校验。
     * 参数校验：无 {@code @Validated}/{@code @Valid} 入参校验（无请求参数）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>调用 {@code sessions.current()} 查询实时有效员工会话（若为访客或已停用/已吊销则返回 {@code null}）；</li>
     *     <li>调用 {@code sessions.principal()} 获取当前认证上下文中的 {@link LoginUser} 原始主体；</li>
     *     <li>当主体存在且携带 {@code externalIdentityId}（微信等外部身份会话）时，调用 {@code sessions.externalIdentity()} 校验外部身份记录及 {@code bindingId}/{@code authVersion}；</li>
     *     <li>若存在有效外部身份且主体的 {@code userId == 0}，则判定当前会话为小程序访客态（{@code visitor = true}）；</li>
     *     <li>边界判定：若非访客且无有效员工会话，或主体携带了外部身份 ID 但核验未通过（如已被撤销绑定或 authVersion 变更），直接返回 HTTP 401（code=401，「登录会话已失效」）；</li>
     *     <li>使用 {@link LinkedHashMap} 组装返回数据，所有 BIGINT 主键 ID（{@code userId}、{@code identityId}、{@code deptId}、{@code bindingRequestId}）统一转为字符串输出；</li>
     *     <li>按访客态与教职工态分别填充权限集合、可访问部门 ID 集合、外部绑定状态、已验证手机号、最近一次绑定申请摘要（仅访客态）或教职工昵称（仅教职工态）；</li>
     *     <li>通过 {@link #reply(int, String, Object)} 返回 HTTP 200 及 {@code Cache-Control: no-store} 响应头。</li>
     * </ol>
     * <p>
     * 边界情况处理：
     * <ul>
     *     <li>访客通过审核变为 {@code VERIFIED} 后，旧的 {@code userId=0} 会话仍保持访客权限（不自动提权），仅在 {@code bindingStatus} 中反映最新状态，前端据此提示重新登录；</li>
     *     <li>当 {@code current.getDeptId()} 为 {@code null} 时，{@code deptId} 兜底输出 {@code "0"}，避免空指针；</li>
     *     <li>当底层数据库或 Redis 不可用抛出 {@link DataAccessException} 时，由 {@link #unavailable()} 统一捕获并返回 HTTP 503。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：客户端请求 {@code GET /api/v1/auth/me}；单元测试 {@code MiniSessionControllerTest#meUsesLiveAccountStatusPermissionsAndDepartmentScope} 与 {@code MiniSessionControllerTest#approvedVisitorDoesNotUpgradeAndRevokedStaffCannotReuseOldBinding}。</li>
     *     <li>内部依赖：调用本类私有方法 {@link #reply(int, String, Object)}；依赖 {@link MiniSessionService#current()}、{@link MiniSessionService#principal()}、{@link MiniSessionService#externalIdentity()}、{@link MiniSessionService#scopeDeptIds(com.doupi.common.core.domain.entity.SysUser)}、{@link MiniSessionService#latestBinding(long)}。</li>
     *     <li>下游交互：经由 {@link MiniSessionService} 调用 {@code ISysUserService}、{@code SysPermissionService}、{@code SysDeptMapper}、{@code MiniIdentityMapper}，查询数据库表 {@code sys_user}、{@code sys_role}、{@code sys_dept}、{@code sys_external_identity}、{@code auth_binding_request} 及安全上下文 {@code SecurityContextHolder}。</li>
     *     <li>返回流向：封装为 {@code ResponseEntity<ApiV1Response>} 返回给调用方。正常返回 {@code code=0, msg="ok"}，{@code data} 包含 {@code userId}、{@code identityId}、{@code deptId}、{@code kind}（{@code "VISITOR"} 或 {@code "STAFF"}）、{@code permissions}、{@code scopeDeptIds}、{@code bindingStatus} 及可选的 {@code phone}、{@code bindingRequestId}、{@code lastBindingStatus}、{@code nickname}；失效返回 HTTP 401（{@code code=401, data=null}）。</li>
     * </ul>
     *
     * @return 封装统一响应体 {@link ApiV1Response} 的 HTTP 响应实体（200 返回实时会话字段，401 返回会话失效提示）
     */
    @GetMapping("/me")
    public ResponseEntity<ApiV1Response> me()
    {
        // 查询当前登录员工的实时数据库账号与角色权限状态（访客或已失效账号返回 null）
        LoginUser current = sessions.current();
        // 提取当前 SecurityContext 中缓存的认证主体
        LoginUser principal = sessions.principal();
        // 仅当会话关联了外部身份（如微信小程序登录态）时，实时查询外部身份表并校验绑定版本一致性
        var identity = principal != null && principal.getExternalIdentityId() != null ? sessions.externalIdentity() : null;
        // 只有存在有效外部身份且登录主体 userId 为 0 时，才识别为合法的小程序访客会话
        boolean visitor = identity != null && Long.valueOf(0).equals(principal.getUserId());
        // 若既非有效访客也无有效员工会话，或外部身份已失效/被撤销/认证版本不匹配，则拒绝服务并要求重新登录
        if ((current == null && !visitor) || (principal != null && principal.getExternalIdentityId() != null && identity == null))
        {
            return reply(401, "登录会话已失效", null);
        }
        // 使用 LinkedHashMap 保持响应 JSON 字段顺序稳定，所有 BIGINT 标识按规范转为字符串
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", visitor ? "0" : current.getUserId().toString());
        data.put("identityId", identity == null ? "0" : Long.toString(identity.id()));
        data.put("deptId", visitor || current.getDeptId() == null ? "0" : current.getDeptId().toString());
        data.put("kind", visitor ? "VISITOR" : "STAFF");
        // 使用 TreeSet 对权限字符串排序输出；访客态不授予任何内部菜单权限
        data.put("permissions", visitor ? Set.of() : new TreeSet<>(current.getPermissions()));
        data.put("scopeDeptIds", visitor ? Set.of() : sessions.scopeDeptIds(current.getUser()));
        data.put("bindingStatus", identity == null ? null : identity.status());
        // 若外部身份登录过程中已核验过手机号，则回显给前端（避免访客重复授权）
        if (identity != null && principal.getVerifiedPhone() != null)
        {
            data.put("phone", principal.getVerifiedPhone());
        }
        // 访客态附加最近一次员工绑定申请状态，方便前端展示「审核中 / 已通过待重登 / 已驳回」提示
        if (visitor)
        {
            var binding = sessions.latestBinding(identity.id());
            if (binding != null)
            {
                data.put("bindingRequestId", Long.toString(binding.id()));
                data.put("lastBindingStatus", binding.status());
            }
        }
        // 仅教职工态输出账号昵称，避免访客态访问 null 的 current 对象
        if (!visitor)
        {
            data.put("nickname", current.getUser().getNickName());
        }
        return reply(200, "ok", data);
    }

    /**
     * 注销当前登录会话（仅撤销当前请求所使用的令牌，不影响同账号下的其他设备会话）。
     * <p>
     * 事务说明：无 {@code @Transactional} 注解，仅操作 Redis 令牌缓存与当前线程安全上下文。
     * 权限校验：无 {@code @PreAuthorize}/{@code @Anonymous} 注解；通过 {@code @AuthenticationPrincipal} 获取当前认证主体并校验其令牌有效性，未携带有效令牌时返回 HTTP 401。
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解；显式检查 {@code current}、{@code current.getToken()} 是否为空或空白串。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>校验注入的 {@code current} 登录主体及其 {@code token} 字符串是否为空或全空白；</li>
     *     <li>若缺失有效令牌，直接返回 HTTP 401（code=401，「登录会话已失效」）；</li>
     *     <li>调用 {@code tokens.delLoginUser(current.getToken())} 从 Redis 中移除当前会话缓存；</li>
     *     <li>调用 {@code SecurityContextHolder.clearContext()} 清空当前线程的 Spring Security 认证上下文；</li>
     *     <li>返回 HTTP 200 及 {@code {"revoked": true}}。</li>
     * </ol>
     * <p>
     * 异常与边界处理：
     * <ul>
     *     <li>未认证请求或伪造空 token 主体时不会执行删除操作，安全返回 401；</li>
     *     <li>若删除 Redis 会话时存储层不可用并抛出 {@link DataAccessException}，由 {@link #unavailable()} 捕获并返回 HTTP 503。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：客户端请求 {@code POST /api/v1/auth/logout}；单元测试 {@code MiniSessionControllerTest#logoutOnlyRevokesTheCurrentSessionAndReportsStorageFailure}。</li>
     *     <li>内部依赖：调用 {@link #reply(int, String, Object)}、{@link TokenService#delLoginUser(String)}、{@link SecurityContextHolder#clearContext()}。</li>
     *     <li>下游交互：通过 {@link TokenService} 删除 Redis 中的登录会话缓存键（无数据库表写操作）。</li>
     *     <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，成功时 {@code code=0, data={"revoked": true}}，未登录返回 401。</li>
     * </ul>
     *
     * @param current Spring Security 通过 {@code @AuthenticationPrincipal} 注入的当前登录用户主体，未认证时可能为 {@code null}
     * @return 封装注销结果的 HTTP 响应实体（200 成功或 401 会话已失效）
     */
    @PostMapping("/logout")
    public ResponseEntity<ApiV1Response> logout(@AuthenticationPrincipal LoginUser current)
    {
        // 必须确保当前主体携带非空会话 token，防止匿名或无 token 认证上下文误触发注销流程
        if (current == null || current.getToken() == null || current.getToken().isBlank())
        {
            return reply(401, "登录会话已失效", null);
        }
        // 仅按当前 token 删除 Redis 中的单次会话，不跨终端注销该用户的其他有效登录
        tokens.delLoginUser(current.getToken());
        SecurityContextHolder.clearContext();
        return reply(200, "ok", Map.of("revoked", true));
    }

    /**
     * 控制器级数据访问异常兜底处理器。
     * <p>
     * 捕获范围：本控制器内 {@link #me()} 与 {@link #logout(LoginUser)} 在访问 MySQL 或 Redis 时抛出的所有 {@link DataAccessException}。
     * 事务/权限/参数校验：不涉及。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 异常解析器（当 {@link #me()} 或 {@link #logout(LoginUser)} 发生 {@link DataAccessException} 时自动触发）；单元测试 {@code MiniSessionControllerTest}。</li>
     *     <li>内部依赖：调用 {@link #reply(int, String, Object)}。</li>
     *     <li>下游交互：无外部资源访问。</li>
     *     <li>返回流向：返回 HTTP 503 响应体（{@code code=503, msg="登录会话服务暂不可用", data=null}，带 {@code Cache-Control: no-store}）。</li>
     * </ul>
     *
     * @return HTTP 503 服务暂不可用统一响应实体
     */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiV1Response> unavailable()
    {
        return reply(503, "登录会话服务暂不可用", null);
    }

    /**
     * 构建统一格式的 {@code /api/v1} HTTP 响应实体并强制禁用缓存。
     * <p>
     * 业务规则说明：
     * HTTP 状态码为 200 时，业务响应码 {@code code} 按规范统一映射为 {@code 0}；
     * 其他 HTTP 状态码（如 401、503）则直接透传为响应体 {@code code} 字段，
     * 同时强制设置 {@code Cache-Control: no-store} 避免代理或客户端缓存敏感认证状态。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类内部 {@link #me()}、{@link #logout(LoginUser)}、{@link #unavailable()}。</li>
     *     <li>内部依赖：调用 {@link ApiV1Response#of(int, String, Object)} 生成带随机 {@code traceId} 且 {@code replayed=false} 的响应体。</li>
     *     <li>下游交互：无外部服务或数据表交互。</li>
     *     <li>返回流向：作为各 Controller 接口方法或异常处理器的最终返回值输出至 Spring MVC。</li>
     * </ul>
     *
     * @param status HTTP 状态码（如 200、401、503）
     * @param message 面向调用方的提示信息
     * @param data 业务数据载荷，失败场景通常为 {@code null}
     * @return 携带 {@code Cache-Control: no-store} 响应头的 {@link ResponseEntity}
     */
    private ResponseEntity<ApiV1Response> reply(int status, String message, Object data)
    {
        // HTTP 200 对应统一响应规范中的业务成功码 0，非 200 状态码沿用 HTTP 状态码作为业务码
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(ApiV1Response.of(status == 200 ? 0 : status, message, data));
    }
}
