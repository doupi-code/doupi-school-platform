package com.doupi.web.controller.system;

import java.util.Date;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.constant.Constants;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysMenu;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginBody;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.core.text.Convert;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.framework.web.service.SysLoginService;
import com.doupi.framework.web.service.SysPermissionService;
import com.doupi.framework.web.service.TokenService;
import com.doupi.system.service.ISysConfigService;
import com.doupi.system.service.ISysMenuService;

/**
 * 后台系统登录认证与用户初始化控制器
 * <p>
 * 所属分层：Controller（控制器层，位于 {@code doupi-admin} 模块）
 * <p>
 * 核心职责与业务定位：
 * 1. 处理管理后台账号密码登录认证（{@code POST /login}），完成验证码校验、前置检查、Spring Security 认证与 JWT 令牌签发；
 * 2. 提供登录后当前用户信息、角色集合、菜单权限集合及密码合规状态查询（{@code GET /getInfo}）；
 * 3. 提供当前登录用户动态前端路由菜单树查询（{@code GET /getRouters}），支撑管理后台侧边栏与动态路由渲染。
 * <p>
 * 依赖组件与工具：
 * <ul>
 *     <li>{@link SysLoginService}：执行登录验证码核验、黑名单/长度前置校验、Spring Security 认证与异步登录日志记录；</li>
 *     <li>{@link SysPermissionService}：计算用户的角色标识集合与菜单权限标识集合；</li>
 *     <li>{@link TokenService}：权限变更时刷新 Redis 中的 {@link LoginUser} 会话缓存；</li>
 *     <li>{@link ISysMenuService}：查询用户可见菜单树并构建前端路由 {@code RouterVo} 结构；</li>
 *     <li>{@link ISysConfigService}：读取系统参数（初始密码修改提醒开关、密码有效期天数）；</li>
 *     <li>{@link SecurityUtils}、{@link DateUtils}、{@link Convert}、{@link StringUtils}。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：管理后台前端登录页调用 {@code POST /login}（在 {@code SecurityConfig} 中配置为 {@code permitAll}）；前端登录成功进入主框架时依次调用 {@code GET /getInfo} 与 {@code GET /getRouters}（需携带有效 JWT）。</li>
 *     <li>下游依赖：
 *         {@code SysLoginService#login}（依赖 {@code RedisCache}、{@code AuthenticationManager}、{@code ISysConfigService}、{@code ISysUserService}、{@code TokenService}、{@code AsyncManager}）→ {@code sys_user}/{@code sys_config}/{@code sys_logininfor}；
 *         {@code SysPermissionService} → {@code ISysRoleService}/{@code ISysMenuService} → {@code sys_role}/{@code sys_user_role}/{@code sys_menu}/{@code sys_role_menu}；
 *         {@code ISysMenuService#selectMenuTreeByUserId} / {@code buildMenus} → {@code SysMenuMapper} → {@code sys_menu}/{@code sys_role_menu}/{@code sys_user_role}/{@code sys_role}/{@code sys_user}；
 *         {@code ISysConfigService#selectConfigByKey} → Redis 缓存 / {@code SysConfigMapper} → {@code sys_config}。
 *     </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
public class SysLoginController
{
    /** 登录认证服务（负责验证码校验、账密认证及令牌生成） */
    @Autowired
    private SysLoginService loginService;

    /** 系统菜单业务服务（负责菜单树查询与前端路由构建） */
    @Autowired
    private ISysMenuService menuService;

    /** 权限计算服务（负责解析用户角色权限与菜单操作权限集合） */
    @Autowired
    private SysPermissionService permissionService;

    /** 令牌与会话管理服务（负责刷新 Redis 中的 LoginUser 会话权限） */
    @Autowired
    private TokenService tokenService;

    /** 系统参数配置服务（用于查询初始改密提醒与密码过期天数配置） */
    @Autowired
    private ISysConfigService configService;

    /**
     * 后台账号密码登录接口
     * <p>
     * 核心业务逻辑步骤：
     * 1. 构造默认成功的 {@link AjaxResult} 响应容器；
     * 2. 调用 {@link SysLoginService#login(String, String, String, String)} 依次执行验证码校验、登录前置校验（空值/长度/IP黑名单）、Spring Security 认证与异步记录登录日志；
     * 3. 认证通过后由 {@link TokenService#createToken(LoginUser)} 生成 JWT 令牌并写入 Redis 会话，将令牌放入响应键 {@link Constants#TOKEN}（即 {@code "token"}）中返回。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 层无 {@code @Transactional}；内部登录信息更新与日志记录由 {@code SysLoginService} 及异步任务完成；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，{@code SecurityConfig} 已对 {@code /login} 配置 {@code permitAll()} 允许未登录访问；</li>
     *     <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由 {@link SysLoginService#loginPreCheck} 执行用户名密码判空及长度校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * - 验证码过期或错误：底层抛出 {@code CaptchaExpireException} / {@code CaptchaException}；
     * - 用户名/密码空或格式不符、密码不匹配、IP 在黑名单内：抛出 {@code UserNotExistsException} / {@code UserPasswordNotMatchException} / {@code BlackListException} / {@code ServiceException}；
     * - 上述异常均由全局异常处理器 {@code GlobalExceptionHandler} 捕获并转换为统一错误响应返回前端。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：管理后台登录页提交表单调用 {@code POST /login}；</li>
     *     <li>内部依赖：调用 {@link AjaxResult#success()}、{@link LoginBody} 各 getter；</li>
     *     <li>下游交互：Controller {@code POST /login} → {@code SysLoginService#login}（{@code validateCaptcha} 读删 Redis 验证码并查 {@code sys_config} → {@code loginPreCheck} 查 {@code sys_config} 黑名单 → {@code AuthenticationManager#authenticate} 触发 {@code UserDetailsServiceImpl#loadUserByUsername} 查 {@code sys_user}/{@code sys_dept}/{@code sys_role} → {@code recordLoginInfo} 更新 {@code sys_user} 登录IP/时间 → {@code AsyncFactory#recordLogininfor} 写 {@code sys_logininfor} → {@code TokenService#createToken} 写 Redis 会话）；</li>
     *     <li>返回流向：返回包含 {@code token} 字段的 {@link AjaxResult} 给前端，前端持久化令牌并在后续请求头携带。</li>
     * </ul>
     *
     * @param loginBody 登录请求体 {@link LoginBody}，包含 {@code username}（用户名）、{@code password}（密码明文）、{@code code}（图形验证码，开启验证码时必填）、{@code uuid}（验证码缓存唯一标识）
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code data}/{@code token} 键携带签发的 JWT 字符串
     */
    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginBody loginBody)
    {
        AjaxResult ajax = AjaxResult.success();
        // 委托 SysLoginService 完成验证码、黑名单、账密认证并签发 JWT 令牌
        String token = loginService.login(loginBody.getUsername(), loginBody.getPassword(), loginBody.getCode(),
                loginBody.getUuid());
        ajax.put(Constants.TOKEN, token);
        return ajax;
    }

    /**
     * 获取当前登录用户信息、角色权限与密码状态
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@link SecurityUtils#getLoginUser()} 获取当前请求对应的 {@link LoginUser} 及关联 {@link SysUser}；
     * 2. 调用 {@link SysPermissionService#getRolePermission(SysUser)} 与 {@link SysPermissionService#getMenuPermission(SysUser)} 实时计算角色键集合与菜单权限标识集合；
     * 3. 对比最新权限集合与会话缓存中的 {@code loginUser.getPermissions()}，若不一致则同步更新并调用 {@link TokenService#refreshToken(LoginUser)} 刷新 Redis 会话（确保角色/菜单变更后无需重登即可生效）；
     * 4. 封装 {@code user}、{@code roles}、{@code permissions}，并结合系统参数计算 {@code isDefaultModifyPwd}（是否需要修改初始密码）与 {@code isPasswordExpired}（密码是否已过期）。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询及 Redis 会话刷新，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受 {@code SecurityConfig} 默认认证拦截保护，必须已登录；</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * - 未登录或令牌失效时被安全过滤器拦截或由 {@link SecurityUtils#getLoginUser()} 抛出 {@code ServiceException}；
     * - {@code user.getPwdUpdateDate()} 为 {@code null} 时，若系统开启了初始改密提醒或密码有效期限制，对应状态标识均会返回 {@code true}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端路由守卫/用户状态初始化调用 {@code GET /getInfo}；</li>
     *     <li>内部依赖：调用 {@link SecurityUtils#getLoginUser()}、{@link #initPasswordIsModify(Date)}、{@link #passwordIsExpiration(Date)}；</li>
     *     <li>下游交互：Controller {@code GET /getInfo} → {@code SysPermissionService#getRolePermission}（{@code ISysRoleService#selectRolePermissionByUserId} → {@code SysRoleMapper} → {@code sys_role}/{@code sys_user_role}）与 {@code getMenuPermission}（{@code ISysMenuService#selectMenuPermsByRoleId}/{@code selectMenuPermsByUserId} → {@code SysMenuMapper} → {@code sys_menu}/{@code sys_role_menu}/{@code sys_user_role}/{@code sys_role}）→ {@code TokenService#refreshToken}（更新 Redis）→ {@code ISysConfigService#selectConfigByKey}（查 Redis/{@code sys_config}）；</li>
     *     <li>返回流向：返回包含 {@code user}、{@code roles}、{@code permissions}、{@code isDefaultModifyPwd}、{@code isPasswordExpired} 的 {@link AjaxResult}，供前端存储用户状态与权限控制指令。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，携带用户基本信息、角色集合、权限集合及密码合规提示标识
     */
    @GetMapping("getInfo")
    public AjaxResult getInfo()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        SysUser user = loginUser.getUser();
        // 实时计算当前用户的角色键集合（超级管理员返回 admin）
        Set<String> roles = permissionService.getRolePermission(user);
        // 实时计算当前用户的菜单权限标识集合（超级管理员返回 *:*:*）
        Set<String> permissions = permissionService.getMenuPermission(user);
        // 当后台调整了角色或菜单权限时，将最新权限写回 Redis 会话以保证实时鉴权一致
        if (!loginUser.getPermissions().equals(permissions))
        {
            loginUser.setPermissions(permissions);
            tokenService.refreshToken(loginUser);
        }
        AjaxResult ajax = AjaxResult.success();
        ajax.put("user", user);
        ajax.put("roles", roles);
        ajax.put("permissions", permissions);
        ajax.put("isDefaultModifyPwd", initPasswordIsModify(user.getPwdUpdateDate()));
        ajax.put("isPasswordExpired", passwordIsExpiration(user.getPwdUpdateDate()));
        return ajax;
    }

    /**
     * 获取当前登录用户的动态路由菜单树
     * <p>
     * 核心业务逻辑步骤：
     * 1. 从安全上下文获取当前用户 ID（{@link SecurityUtils#getUserId()}）；
     * 2. 调用 {@link ISysMenuService#selectMenuTreeByUserId(Long)} 查询当前用户有权限的目录（M）和菜单（C）并组装父子层级树；
     * 3. 调用 {@link ISysMenuService#buildMenus(List)} 将菜单树转换为前端路由所需的 {@code RouterVo} 列表并封装返回。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，需登录认证后访问；底层根据 {@code userId} 自动区分超管全量菜单与普通用户角色授权菜单；</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * - 未分配任何菜单权限的普通用户返回空集合（不影响前端登录，仅侧边栏无菜单）；
     * - 若获取 {@code userId} 失败则抛出 {@code ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端动态路由加载流程调用 {@code GET /getRouters}；</li>
     *     <li>内部依赖：调用 {@link SecurityUtils#getUserId()}；</li>
     *     <li>下游交互：Controller {@code GET /getRouters} → {@code ISysMenuService#selectMenuTreeByUserId} → {@code SysMenuMapper#selectMenuTreeAll}/{@code selectMenuTreeByUserId} → 数据库表 {@code sys_menu}（及 {@code sys_role_menu}、{@code sys_user_role}、{@code sys_role}、{@code sys_user}）→ {@code ISysMenuService#buildMenus}；</li>
     *     <li>返回流向：返回封装了 {@code List<RouterVo>} 的 {@link AjaxResult}，前端据此动态注册路由与渲染导航栏。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 字段为构建好的前端路由树列表
     */
    @GetMapping("getRouters")
    public AjaxResult getRouters()
    {
        Long userId = SecurityUtils.getUserId();
        // 根据用户ID（超管查全量、普通用户按启用角色查）获取树形菜单集合
        List<SysMenu> menus = menuService.selectMenuTreeByUserId(userId);
        // 转换为符合前端 Vue Router 规范的路由对象树
        return AjaxResult.success(menuService.buildMenus(menus));
    }
    
    /**
     * 检查是否需要提醒用户修改初始密码
     * <p>
     * 核心业务逻辑：读取系统参数 {@code sys.account.initPasswordModify}（转换为整数，1 表示开启提醒），
     * 当配置开启且用户最近一次改密时间 {@code pwdUpdateDate} 为 {@code null} 时返回 {@code true}。
     * <p>
     * 事务/权限/参数校验说明：辅助计算方法，不涉及事务、权限注解与 Bean 参数校验。
     * <p>
     * 边界处理：配置键缺失或非数字时 {@link Convert#toInt(Object)} 返回 {@code null}，安全返回 {@code false} 不触发提醒。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类 {@link #getInfo()} 方法内部调用（亦为 {@code public} 方法可供同包或外部组件调用）；</li>
     *     <li>内部依赖：调用 {@link Convert#toInt(Object)}；</li>
     *     <li>下游交互：{@code ISysConfigService#selectConfigByKey("sys.account.initPasswordModify")} → Redis 缓存 / {@code SysConfigMapper#selectConfig} → {@code sys_config}；</li>
     *     <li>返回流向：返回布尔值写入 {@link #getInfo()} 的响应字段 {@code isDefaultModifyPwd}。</li>
     * </ul>
     *
     * @param pwdUpdateDate 用户最近一次密码更新时间，可为 {@code null}（表示从未修改过初始密码）
     * @return {@code true} 表示需要弹窗提醒修改初始密码，{@code false} 表示不需要提醒
     */
    // 检查初始密码是否提醒修改
    public boolean initPasswordIsModify(Date pwdUpdateDate)
    {
        Integer initPasswordModify = Convert.toInt(configService.selectConfigByKey("sys.account.initPasswordModify"));
        // 约定参数值为 1 表示开启初始密码修改提醒，且仅在从未改密（pwdUpdateDate == null）时触发
        return initPasswordModify != null && initPasswordModify == 1 && pwdUpdateDate == null;
    }

    /**
     * 检查当前用户密码是否已超过系统配置的有效期
     * <p>
     * 核心业务逻辑：
     * 1. 读取系统参数 {@code sys.account.passwordValidateDays}（密码有效天数）；
     * 2. 当有效天数配置为大于 0 的整数时启用过期检查；若 {@code pwdUpdateDate} 为空则直接判定为已过期（{@code true}）；
     * 3. 否则计算当前服务器时间与 {@code pwdUpdateDate} 相隔的天数，超过阈值则返回 {@code true}。
     * <p>
     * 事务/权限/参数校验说明：辅助计算方法，不涉及事务、权限注解与 Bean 参数校验。
     * <p>
     * 边界处理：
     * - 未配置或配置值 {@code <= 0} 时视为关闭密码过期策略，直接返回 {@code false}；
     * - 从未修改过密码（{@code pwdUpdateDate == null}）在开启过期策略时按过期处理，强制前端引导改密。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类 {@link #getInfo()} 方法内部调用；</li>
     *     <li>内部依赖：调用 {@link Convert#toInt(Object)}、{@link StringUtils#isNull(Object)}、{@link DateUtils#getNowDate()}、{@link DateUtils#differentDaysByMillisecond(Date, Date)}；</li>
     *     <li>下游交互：{@code ISysConfigService#selectConfigByKey("sys.account.passwordValidateDays")} → Redis 缓存 / {@code SysConfigMapper#selectConfig} → {@code sys_config}；</li>
     *     <li>返回流向：返回布尔值写入 {@link #getInfo()} 的响应字段 {@code isPasswordExpired}。</li>
     * </ul>
     *
     * @param pwdUpdateDate 用户最近一次密码更新时间，可为 {@code null}
     * @return {@code true} 表示密码已过期需更换，{@code false} 表示在有效期内或未开启过期限制
     */
    // 检查密码是否过期
    public boolean passwordIsExpiration(Date pwdUpdateDate)
    {
        Integer passwordValidateDays = Convert.toInt(configService.selectConfigByKey("sys.account.passwordValidateDays"));
        // 仅当配置了正数有效天数时才执行过期检查，0 或未配置表示密码永不过期
        if (passwordValidateDays != null && passwordValidateDays > 0)
        {
            if (StringUtils.isNull(pwdUpdateDate))
            {
                // 如果从未修改过初始密码，直接提醒过期
                return true;
            }
            Date nowDate = DateUtils.getNowDate();
            return DateUtils.differentDaysByMillisecond(nowDate, pwdUpdateDate) > passwordValidateDays;
        }
        return false;
    }
}
