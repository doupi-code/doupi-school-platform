package com.doupi.web.controller.system;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.model.RegisterBody;
import com.doupi.common.utils.StringUtils;
import com.doupi.framework.web.service.SysRegisterService;
import com.doupi.system.service.ISysConfigService;

/**
 * 用户注册验证控制器
 *
 * <p>所属分层：Controller（Web 控制层）</p>
 * <p>所属模块：doupi-admin（系统管理 Web 接口模块）</p>
 * <p>核心职责：提供公开的用户自助注册入口，在校验系统全局注册功能开关开启后，委托注册服务完成验证码核验、账号与密码合法性校验、账号唯一性检查、密码加密入库及异步注册审计日志记录。</p>
 * <p>核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：提供统一的成功/失败响应封装（{@code success} / {@code error}）；</li>
 *   <li>{@link ISysConfigService}：系统参数配置服务（默认实现为 {@code SysConfigServiceImpl}），用于读取注册开关参数 {@code sys.account.registerUser}；</li>
 *   <li>{@link SysRegisterService}：核心注册校验与落库组件，协调验证码校验（{@code RedisCache}）、用户查重与注册（{@code ISysUserService}）及异步日志记录（{@code AsyncManager}）。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：对应 {@code SecurityConfig} 中配置的公开白名单路由 {@code /register}，用于系统允许自助注册场景下的新账号注册流程；若后台参数关闭注册开关则直接拒绝注册请求。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：未登录客户端（Web 管理端注册页或外部 HTTP 客户端）直接发起 {@code POST /register} 请求，在 {@code SecurityConfig} 中配置为 {@code permitAll()} 放行（本类未被其他后端 Java 类直接引用）。</li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@link ISysConfigService}（{@code SysConfigServiceImpl}） -&gt; {@code RedisCache} / {@code SysConfigMapper}（查询数据表 {@code sys_config} 中的开关配置）；</li>
 *       <li>{@link SysRegisterService} -&gt; {@code ISysConfigService}（查询验证码开关 {@code sys.account.captchaEnabled}）、{@code RedisCache}（读取并销毁验证码）、{@code ISysUserService} / {@code SysUserMapper}（查重及写入数据表 {@code sys_user}）、{@code AsyncManager} / {@code AsyncFactory}（异步写入注册日志）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
public class SysRegisterController extends BaseController
{
    /**
     * 系统注册服务组件，负责验证码校验、用户名密码长度及唯一性检查、密码加密与用户入库
     */
    @Autowired
    private SysRegisterService registerService;

    /**
     * 系统参数配置服务接口，用于查询系统是否开启自助注册（配置键 {@code sys.account.registerUser}）
     */
    @Autowired
    private ISysConfigService configService;

    /**
     * 处理用户自助注册请求
     *
     * <p>核心业务逻辑：
     * 1. 调用 {@code configService.selectConfigByKey("sys.account.registerUser")} 查询系统参数，判断字符串是否严格等于 {@code "true"}；若未开启注册功能则直接返回错误响应；
     * 2. 调用 {@code registerService.register(user)} 执行完整注册流程（含验证码开关检查、Redis 验证码核验并删除、用户名/密码非空与长度校验、用户名查重、BCrypt 加密、插入用户记录及异步记录注册日志）；
     * 3. 根据 {@code registerService.register(user)} 返回的错误信息字符串判断是否为空：为空表示注册成功，返回 {@link BaseController#success()}；非空则返回 {@link BaseController#error(String)} 携带具体失败原因。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（Controller 及 {@code SysRegisterService.register} 均未标注 {@code @Transactional}）；</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，且在 {@code SecurityConfig} 中配置 {@code /register} 为 {@code permitAll()} 公开接口，通过系统参数 {@code sys.account.registerUser} 控制总开关；</li>
     *   <li>参数校验：未标注 {@code @Validated}，由 {@link SysRegisterService#register(RegisterBody)} 内部逐项手工校验长度、非空与验证码。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 当配置项 {@code sys.account.registerUser} 不存在（返回空串）或值不为 {@code "true"} 时，一律视为关闭注册功能并返回错误提示；
     * - 若开启验证码且 Redis 中验证码已过期或不存在，{@code registerService.validateCaptcha} 会抛出 {@code CaptchaExpireException}；验证码不匹配时抛出 {@code CaptchaException}（需注意若 {@code user.getCode()} 为 {@code null} 时 {@code code.equalsIgnoreCase(captcha)} 可能抛出 {@code NullPointerException}），均由全局异常处理器捕获；
     * - 并发注册相同用户名时，应用层查重无锁，最终注册成功与否取决于数据库唯一约束或写入结果。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code POST /register}（前端注册页面提交注册表单，属于免登录公开端点）。</li>
     *   <li>内部依赖：调用 {@link StringUtils#isEmpty(String)} 判断错误消息，调用 {@link BaseController#success()} / {@link BaseController#error(String)} 构造响应。</li>
     *   <li>下游交互：{@code POST /register} -&gt; {@code SysRegisterController.register} -&gt; {@code ISysConfigService.selectConfigByKey}（{@code RedisCache} / {@code SysConfigMapper.selectConfig} -&gt; {@code sys_config}）与 {@code SysRegisterService.register} -&gt; {@code ISysConfigService.selectCaptchaEnabled} / {@code RedisCache} / {@code ISysUserService.checkUserNameUnique &amp; registerUser}（{@code SysUserMapper.checkUserNameUnique &amp; insertUser} -&gt; {@code sys_user}）及 {@code AsyncManager} 异步日志。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code code=200} 表示注册成功，{@code code=500} 表示未开启注册或校验/保存失败），供前端注册页提示并引导跳转登录。</li>
     * </ul>
     *
     * @param user 用户注册请求体对象（JSON 格式），包含 {@code username}（2~20字符）、{@code password}（5~20字符）、{@code code}（图形验证码）及 {@code uuid}（验证码缓存标识）
     * @return {@link AjaxResult} 注册结果响应对象，成功返回 {@code code=200}，失败返回包含具体错误说明的 {@link AjaxResult}
     */
    @PostMapping("/register")
    public AjaxResult register(@RequestBody RegisterBody user)
    {
        // 先校验系统级注册总开关，采用 "true".equals(...) 写法防止配置缺失返回 null 时触发空指针异常
        if (!("true".equals(configService.selectConfigByKey("sys.account.registerUser"))))
        {
            return error("当前系统没有开启注册功能！");
        }
        String msg = registerService.register(user);
        // registerService.register 返回空串代表无错误信息即注册成功，非空则为具体失败原因
        return StringUtils.isEmpty(msg) ? success() : error(msg);
    }
}
