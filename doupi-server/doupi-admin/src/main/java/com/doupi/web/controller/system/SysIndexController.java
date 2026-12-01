package com.doupi.web.controller.system;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.config.DoupiConfig;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.system.service.ISysUserService;

/**
 * 系统首页与锁屏解锁控制器
 * <p>
 * 所属分层：Controller（控制器层，位于 {@code doupi-admin} 模块）
 * <p>
 * 核心职责与业务定位：
 * 1. 提供系统根路径 {@code /} 的欢迎与版本提示入口，用于确认后端服务存活及提示通过前端入口访问；
 * 2. 提供管理后台锁屏后的密码二次校验解锁接口 {@code /unlockscreen}，保障管理员或教职工离开工位锁屏后恢复会话的安全性。
 * <p>
 * 依赖组件与工具：
 * <ul>
 *     <li>{@link DoupiConfig}：读取系统名称与当前版本号配置；</li>
 *     <li>{@link ISysUserService}：按用户名查询数据库中的用户信息及加密密码哈希；</li>
 *     <li>{@link SecurityUtils}：从 Spring Security 上下文获取当前登录用户名，并基于 BCrypt 校验输入密码与存储密码是否匹配；</li>
 *     <li>{@link StringUtils}、{@link AjaxResult}：字符串判空/格式化与统一响应封装。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：浏览器直接访问服务根路径 {@code GET /}（由 {@code SecurityConfig} 配置允许匿名 GET 访问）；管理后台前端锁屏弹窗提交 {@code POST /unlockscreen}（需已通过 JWT 认证）。</li>
 *     <li>下游依赖：{@code DoupiConfig}（读取应用元信息）、{@code SecurityUtils}（获取登录态与密码比对）、{@code ISysUserService#selectUserByUserName} → {@code SysUserMapper#selectUserByUserName} → 数据库表 {@code sys_user}（关联查询 {@code sys_dept}、{@code sys_user_role}、{@code sys_role}）。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
public class SysIndexController
{
    /** 系统基础配置（用于获取平台名称与版本号，字段名沿用框架原有命名） */
    @Autowired
    private DoupiConfig DoupiConfig;

    /** 系统用户业务接口（用于解锁屏幕时实时查询用户最新加密口令） */
    @Autowired
    private ISysUserService userService;

    /**
     * 访问系统根路径首页提示语
     * <p>
     * 业务流程：读取 {@link DoupiConfig} 中的系统名称与版本号，拼接为纯文本提示语返回，提示访问者通过前端地址进入系统。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：不涉及数据库写操作，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解；{@code SecurityConfig} 对 {@code GET /} 放行匿名访问，其它 HTTP 方法需已认证；</li>
     *     <li>参数校验：无入参，不涉及 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常：若配置项未显式设置，{@link DoupiConfig} 返回默认值或 {@code null}，由 {@link StringUtils#format} 安全格式化输出，不主动抛出业务异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：外部 HTTP 客户端或探活请求访问 {@code /}；</li>
     *     <li>内部依赖：调用 {@link DoupiConfig#getName()}、{@link DoupiConfig#getVersion()} 与 {@link StringUtils#format(String, Object...)}；</li>
     *     <li>下游交互：无 Service/Mapper 调用，不访问数据库或缓存；</li>
     *     <li>返回流向：直接将 {@link String} 响应体写回 HTTP 调用方，用于健康检查或人工访问提示。</li>
     * </ul>
     *
     * @return 包含系统名称与当前版本号的欢迎提示字符串
     */
    @RequestMapping("/")
    public String index()
    {
        // 从配置文件读取平台名称和版本并格式化提示，避免直接暴露后端接口结构
        return StringUtils.format("欢迎使用{}后台管理框架，当前版本：v{}，请通过前端地址访问。", DoupiConfig.getName(), DoupiConfig.getVersion());
    }

    /**
     * 管理后台锁屏解锁校验
     * <p>
     * 核心业务逻辑步骤：
     * 1. 从请求体 JSON Map 中提取 {@code password} 明文口令，若为空串或 {@code null} 则直接拒绝；
     * 2. 通过 {@link SecurityUtils#getUsername()} 从当前安全上下文获取已登录用户名（服务端推导身份，不信任前端传参）；
     * 3. 调用 {@link ISysUserService#selectUserByUserName(String)} 查询数据库最新用户记录；
     * 4. 若用户记录不存在（如账号被删除或会话失效），返回超时重登提示；
     * 5. 使用 {@link SecurityUtils#matchesPassword(String, String)} 将输入明文与数据库加密密码比对，通过则返回成功，否则返回密码错误。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：仅执行只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受 {@code SecurityConfig} 默认 {@code anyRequest().authenticated()} 保护，必须携带有效 JWT 令牌；</li>
     *     <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，通过手工 {@link StringUtils#isEmpty(String)} 校验密码非空。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * - 请求体缺失 {@code "password"} 键或值为空字符串时，返回 {@link AjaxResult#error(String)}（"密码不能为空"）；
     * - 若请求体本身缺失或非合法 JSON，由 Spring MVC {@code HttpMessageNotReadableException} 全局异常处理拦截；
     * - 若当前安全上下文无登录态（理论上已被过滤器拦截），{@link SecurityUtils#getUsername()} 将抛出 {@code ServiceException}；
     * - 并发场景下每次均回库校验最新密码哈希，可即时感知密码已被其他端修改的情况。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：管理后台前端锁屏组件发起 {@code POST /unlockscreen} 请求；</li>
     *     <li>内部依赖：调用 {@link StringUtils#isEmpty(String)}、{@link SecurityUtils#getUsername()}、{@link SecurityUtils#matchesPassword(String, String)}；</li>
     *     <li>下游交互：Controller {@code POST /unlockscreen} → {@code ISysUserService#selectUserByUserName} → {@code SysUserMapper#selectUserByUserName} → 数据库表 {@code sys_user}（左连接 {@code sys_dept}、{@code sys_user_role}、{@code sys_role}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult}（code=200 表示解锁成功，code=500 表示校验失败或需重登），前端据此关闭锁屏遮罩或跳转登录页。</li>
     * </ul>
     *
     * @param body 请求体键值对，约定包含必填键 {@code "password"}（用户当前登录密码明文，不可为空）
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code msg} 为 "解锁成功"，失败时 {@code msg} 返回具体校验失败原因
     */
    @PostMapping("/unlockscreen")
    public AjaxResult unlockScreen(@RequestBody Map<String, String> body)
    {
        String password = body.get("password");
        // 避免空密码进入 BCrypt 校验流程，提前拦截无效请求
        if (StringUtils.isEmpty(password))
        {
            return AjaxResult.error("密码不能为空");
        }
        // 身份必须从当前登录态上下文推导，防止越权校验他人密码
        String username = SecurityUtils.getUsername();
        // 实时查库而非仅信任会话缓存，确保账号删除或改密后锁屏校验立即生效
        SysUser user = userService.selectUserByUserName(username);
        if (user == null)
        {
            return AjaxResult.error("服务器超时，请重新登录");
        }
        // 使用与登录一致的 BCrypt 哈希比对方法验证明文口令
        if (!SecurityUtils.matchesPassword(password, user.getPassword()))
        {
            return AjaxResult.error("密码错误，请重新输入");
        }

        return AjaxResult.success("解锁成功");
    }
}
