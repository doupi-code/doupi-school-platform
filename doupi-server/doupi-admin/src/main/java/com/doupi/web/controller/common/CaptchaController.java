package com.doupi.web.controller.common;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.Resource;
import javax.imageio.ImageIO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.FastByteArrayOutputStream;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import com.google.code.kaptcha.Producer;
import com.doupi.common.config.DoupiConfig;
import com.doupi.common.constant.CacheConstants;
import com.doupi.common.constant.Constants;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.redis.RedisCache;
import com.doupi.common.utils.sign.Base64;
import com.doupi.common.utils.uuid.IdUtils;
import com.doupi.system.service.ISysConfigService;

/**
 * 图形验证码生成控制器
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（Web 接口入口层）</p>
 * <p><b>所属分层：</b>Controller（HTTP 接口控制层）</p>
 * <p><b>核心职责与功能定位：</b>
 * 负责向登录页、注册页等匿名认证入口提供图形验证码生成能力。根据系统参数配置动态判断是否启用验证码；
 * 启用时结合 Kaptcha 引擎生成数学运算型（{@code math}）或字符型（{@code char}）验证码图片，
 * 将标准答案写入 Redis 并设置有效期，同时将图片编码为 Base64 字符串连同唯一凭证 {@code uuid} 返回给前端渲染。
 * </p>
 * <p><b>核心依赖组件 / 第三方库：</b>
 * <ul>
 *   <li>Google Kaptcha（{@link Producer}）：由 {@code com.doupi.framework.config.CaptchaConfig} 装配的
 *       {@code captchaProducer}（4位字符）与 {@code captchaProducerMath}（四则运算表达式，基于 {@code KaptchaTextCreator}）；</li>
 *   <li>系统参数服务（{@link ISysConfigService}）：读取系统开关 {@code sys.account.captchaEnabled}；</li>
 *   <li>Redis 缓存工具（{@link RedisCache}）：暂存验证码答案及 TTL 过期控制；</li>
 *   <li>全局配置（{@link DoupiConfig}）：读取验证码类型配置 {@code doupi.captchaType}；</li>
 *   <li>JDK 图像编码（{@link ImageIO}）与自定义 {@link Base64}、{@link IdUtils}、Spring {@link FastByteArrayOutputStream}。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与适用场景：</b>
 * 位于校园办公平台管理后台与 App 账号密码登录/注册前的人机校验前置环节，用于抵御脚本撞库与暴力破解攻击。
 * 该接口已在 {@code com.doupi.framework.config.SecurityConfig} 中显式配置为 {@code permitAll()} 允许匿名访问。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>管理后台前端：{@code doupi-web-admin-react/src/api/login.ts#getCaptchaImage()}（{@code GET /captchaImage}）；</li>
 *       <li>移动端 App：{@code doupi-app/api/login.js#getCaptchaImage()}、{@code doupi-app/api/login.uts#getCaptchaImage()}（{@code GET /captchaImage}）；</li>
 *       <li>Spring Security 路由放行：{@code com.doupi.framework.config.SecurityConfig#filterChain} 放行 {@code /captchaImage}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>{@link ISysConfigService#selectCaptchaEnabled()} → {@code SysConfigServiceImpl} → 先查 Redis（{@code sys_config:sys.account.captchaEnabled}），未命中则查 {@code SysConfigMapper#selectConfig}（数据库表 {@code sys_config}）；</li>
 *       <li>{@link Producer#createText()} / {@link Producer#createImage(String)} → Kaptcha 引擎（{@code captchaProducer} / {@code captchaProducerMath}）；</li>
 *       <li>{@link RedisCache#setCacheObject(String, Object, Integer, TimeUnit)} → 写入 Redis Key {@code captcha_codes:{uuid}}（默认 2 分钟过期）；</li>
 *       <li>后续校验消费方：{@code SysLoginService#validateCaptcha} 与 {@code SysRegisterService#validateCaptcha} 读取并消费同一 Redis Key。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
public class CaptchaController
{
    /**
     * 字符型图形验证码生成器（对应 CaptchaConfig 中装配的 4 位随机字符 Bean）
     */
    @Resource(name = "captchaProducer")
    private Producer captchaProducer;

    /**
     * 数学运算型图形验证码生成器（对应 CaptchaConfig 中装配的算式 Bean，使用 KaptchaTextCreator 输出 "算式=?@答案" 格式文本）
     */
    @Resource(name = "captchaProducerMath")
    private Producer captchaProducerMath;

    /**
     * Redis 缓存操作组件，用于存储本次生成的验证码标准答案及过期时间
     */
    @Autowired
    private RedisCache redisCache;
    
    /**
     * 系统参数配置服务，用于动态查询系统是否开启登录/注册图形验证码开关
     */
    @Autowired
    private ISysConfigService configService;
    /**
     * 生成图形验证码接口
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>不涉及数据库写事务（无 {@code @Transactional}）；仅做配置只读查询与 Redis 缓存写入；</li>
     *   <li><b>权限校验：</b>无 {@code @PreAuthorize} 或 {@code @Anonymous} 注解；由 {@code SecurityConfig#filterChain} 对 {@code /captchaImage} 配置 {@code permitAll()} 允许未登录用户匿名访问；</li>
     *   <li><b>参数校验：</b>无业务入参校验（无 {@code @Validated}/{@code @Valid}）。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>构造初始成功响应 {@link AjaxResult}，调用 {@link ISysConfigService#selectCaptchaEnabled()} 查询验证码总开关并写入返回字段 {@code captchaEnabled}；</li>
     *   <li>若开关为关闭（{@code false}），直接短路返回，跳过 Kaptcha 渲染与 Redis 写入，减少无谓开销；</li>
     *   <li>生成无连字符的随机 {@code uuid}，拼接前缀 {@code captcha_codes:} 作为 Redis 缓存键 {@code verifyKey}；</li>
     *   <li>读取全局配置 {@link DoupiConfig#getCaptchaType()} 区分生成策略：
     *     <ul>
     *       <li>{@code math} 模式：由 {@code captchaProducerMath} 生成形如 {@code "3+5=?@8"} 的文本，以最后一个 {@code "@"} 拆分出展示算式 {@code capStr} 与校验答案 {@code code}，并将算式渲染为 {@link BufferedImage}；</li>
     *       <li>{@code char} 模式：由 {@code captchaProducer} 生成 4 位随机字符，展示文本与校验答案一致，直接渲染为图片；</li>
     *     </ul>
     *   </li>
     *   <li>将正确答案 {@code code} 写入 Redis（Key 为 {@code captcha_codes:{uuid}}，TTL 为 {@link Constants#CAPTCHA_EXPIRATION} 即 2 分钟）；</li>
     *   <li>通过 {@link ImageIO#write} 将 {@link BufferedImage} 以 JPG 格式写入内存流 {@link FastByteArrayOutputStream}，再进行 Base64 编码；</li>
     *   <li>向响应体追加 {@code uuid} 与 {@code img}（纯 Base64 字符串，不含 {@code data:image/jpg;base64,} 前缀）并返回。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>图片写出异常：</b>局部捕获 {@link ImageIO#write} 抛出的 {@link IOException}，转为 {@link AjaxResult#error(String)} 返回而不中断响应链（方法签名上的 {@code throws IOException} 为历史兼容保留）；</li>
     *   <li><b>配置缺失或未知类型边界：</b>若 {@code sys.account.captchaEnabled} 未配置，底层默认返回 {@code true}；若 {@code doupi.captchaType} 既非 {@code math} 也非 {@code char}，会导致 {@code code} 与 {@code image} 为 {@code null}，在 {@code ImageIO.write(null, ...)} 时触发 {@link IllegalArgumentException}（由全局异常处理器兜底）；</li>
     *   <li><b>并发与重放边界：</b>每次请求均生成独立 {@code uuid} 隔离多用户及同用户多次刷新，互不覆盖；答案一次性消费逻辑由下游登录/注册校验阶段执行删除保证。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>前端登录/注册页加载或点击刷新验证码 → {@code doupi-web-admin-react/src/api/login.ts#getCaptchaImage()} / {@code doupi-app/api/login.js(uts)#getCaptchaImage()} → {@code GET /captchaImage}；</li>
     *   <li><b>内部依赖：</b>{@link IdUtils#simpleUUID()}、{@link DoupiConfig#getCaptchaType()}、{@code captchaProducerMath} / {@code captchaProducer}（Kaptcha {@link Producer}）、{@link ImageIO#write}、{@link Base64#encode(byte[])}；</li>
     *   <li><b>下游交互：</b>
     *     <ul>
     *       <li>{@code CaptchaController#getCode} → {@code ISysConfigService#selectCaptchaEnabled} → {@code SysConfigServiceImpl#selectConfigByKey("sys.account.captchaEnabled")} → 先读 Redis（{@code sys_config:sys.account.captchaEnabled}），缓存未命中时调用 {@code SysConfigMapper#selectConfig} 查询 MySQL 表 {@code sys_config} 并回填缓存；</li>
     *       <li>{@code CaptchaController#getCode} → {@code RedisCache#setCacheObject} → 写入 Redis 键 {@code captcha_codes:{uuid}}（有效期 2 分钟）；</li>
     *     </ul>
     *   </li>
     *   <li><b>返回流向：</b>返回的 {@link AjaxResult}（JSON）由前端接收：根据 {@code captchaEnabled} 决定是否展示验证码输入框；前端缓存 {@code uuid} 并将 {@code img} 拼接为 Data URI 渲染图片，用户提交登录（{@code POST /login}）或注册（{@code POST /register}）时随用户输入一同回传给 {@code SysLoginService} / {@code SysRegisterService} 核验。</li>
     * </ul>
     *
     * @param response HTTP 响应对象（Spring MVC 自动注入，当前实现通过 JSON 返回 Base64 图片而非直接向 ServletOutputStream 输出二进制流，保留该参数以兼容既有接口签名）
     * @return {@link AjaxResult} 统一响应对象：
     *         <ul>
     *           <li>验证码关闭时：{@code {code: 200, msg: "操作成功", captchaEnabled: false}}；</li>
     *           <li>验证码开启且生成成功时：{@code {code: 200, msg: "操作成功", captchaEnabled: true, uuid: "32位无横杠UUID", img: "JPG图片Base64编码串"}}；</li>
     *           <li>图片编码写出失败时：{@code {code: 500, msg: "<IOException错误信息>"}}。</li>
     *         </ul>
     * @throws IOException 方法声明保留的受检异常（实际 {@code ImageIO.write} 产生的 {@link IOException} 已在方法内部捕获并转换为错误响应）
     */
    @GetMapping("/captchaImage")
    public AjaxResult getCode(HttpServletResponse response) throws IOException
    {
        AjaxResult ajax = AjaxResult.success();
        // 先读取系统参数表/缓存中的全局验证码开关，便于运维在不改代码的情况下热切换校验策略
        boolean captchaEnabled = configService.selectCaptchaEnabled();
        ajax.put("captchaEnabled", captchaEnabled);
        if (!captchaEnabled)
        {
            // 关闭验证码时直接短路返回，避免无效生成图片及占用 Redis 内存
            return ajax;
        }

        // 保存验证码信息
        // 每次请求生成唯一 uuid 作为本次验证码会话凭证，防止多用户并发刷新时答案互相覆盖
        String uuid = IdUtils.simpleUUID();
        String verifyKey = CacheConstants.CAPTCHA_CODE_KEY + uuid;

        String capStr = null, code = null;
        BufferedImage image = null;

        // 生成验证码
        // 根据配置文件中的 doupi.captchaType（math/char）选择对应的 Kaptcha 生成器
        String captchaType = DoupiConfig.getCaptchaType();
        if ("math".equals(captchaType))
        {
            // KaptchaTextCreator 约定返回格式为 "<算式>=?@<计算结果>"，使用 lastIndexOf("@") 分离展示文本与真实答案
            String capText = captchaProducerMath.createText();
            capStr = capText.substring(0, capText.lastIndexOf("@"));
            code = capText.substring(capText.lastIndexOf("@") + 1);
            image = captchaProducerMath.createImage(capStr);
        }
        else if ("char".equals(captchaType))
        {
            // 字符模式下展示内容即为校验答案本身
            capStr = code = captchaProducer.createText();
            image = captchaProducer.createImage(capStr);
        }

        // 将正确答案写入 Redis 并设定固定 2 分钟 TTL，超时自动失效以降低被暴力穷举风险
        redisCache.setCacheObject(verifyKey, code, Constants.CAPTCHA_EXPIRATION, TimeUnit.MINUTES);
        // 转换流信息写出
        // 使用 Spring FastByteArrayOutputStream 替代标准 ByteArrayOutputStream，减少字节数组扩容拷贝与同步锁开销
        FastByteArrayOutputStream os = new FastByteArrayOutputStream();
        try
        {
            ImageIO.write(image, "jpg", os);
        }
        catch (IOException e)
        {
            // 将底层图像编码异常降级为标准错误 JSON 返回，避免前端解析非 JSON 异常页失败
            return AjaxResult.error(e.getMessage());
        }

        // 前端需保存 uuid 并在提交登录/注册表单时回传，img 由前端拼装 "data:image/gif;base64," 或 "data:image/jpeg;base64," 渲染
        ajax.put("uuid", uuid);
        ajax.put("img", Base64.encode(os.toByteArray()));
        return ajax;
    }
}
