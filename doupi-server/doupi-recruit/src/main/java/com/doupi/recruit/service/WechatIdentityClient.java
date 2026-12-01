package com.doupi.recruit.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import com.doupi.common.exception.ServiceException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 微信小程序开放平台身份与手机号换取客户端组件。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与统一微信认证模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Component} 外部 HTTP 接口客户端服务组件）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 作为后端与微信官方开放平台（{@code https://api.weixin.qq.com}）交互的唯一可信通道，负责在服务端安全保管 {@code appId}/{@code secret} 并完成以下能力：
 * <ol>
 *   <li><b>微信登录凭证交换（{@link #exchange(String)}）：</b>通过 {@code sns/jscode2session} 将小程序前端 {@code wx.login()} 临时 {@code code} 换取唯一 {@code openId}（严禁向前端或会话透出 {@code session_key}）；</li>
 *   <li><b>微信稳定接口凭证维护（{@link #accessToken(AccessToken)}）：</b>基于 {@code cgi-bin/stable_token} 获取与内存缓存小程序全局 {@code access_token}，支持线程安全刷新与失效强刷重试；</li>
 *   <li><b>微信授权手机号换取（{@link #exchangePhone(String)}）：</b>通过 {@code wxa/business/getuserphonenumber} 换取用户手机号，并在检测到 {@code access_token} 失效错误码时自动强制刷新令牌重放一次；</li>
 *   <li><b>响应水印与格式强校验（{@link #readOpenId}、{@link #readPhone}）：</b>校验微信 {@code errcode}、{@code watermark.appid} 归属及中国大陆 11 位手机号规则，防止跨小程序伪造数据或异常响应穿透。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JDK 17 {@link HttpClient}：执行同步 HTTPS GET/POST 调用（连接超时 4 秒、单次请求超时 7 秒）；</li>
 *   <li>FastJSON2（{@link JSON}、{@link JSONObject}）：解析微信接口 JSON 响应并序列化 POST 请求体；</li>
 *   <li>Spring {@link Value} 配置注入：读取 {@code plan.wechat.app-id} 与 {@code plan.wechat.secret}；</li>
 *   <li>{@link ServiceException}：将微信错误码、配置缺失与网络异常映射为语义化的 400/401/429/503 HTTP 状态码。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 服务于小程序微信登录（{@code POST /api/v1/auth/wechat}）、微信手机号一键登录（{@code POST /api/v1/auth/wechat/phone}）
 * 以及短信验证码登录前置微信识别（{@code POST /api/v1/auth/sms/code}、{@code /api/v1/auth/sms/login}），
 * 保障 {@code AppSecret} 永不出库或外泄，且所有外部用户标识均来自微信服务端权威返回。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniWechatService}（{@code authenticateWechat(String)} → {@link #exchange(String)}、{@code loginWithPhone(String, String)} → {@link #exchangePhone(String)}、{@code issueSession(String, String)} → {@link #appId()}）← {@code MiniWechatController} 与 {@code MiniPhoneSmsService}；</li>
 *       <li>单元测试：{@code com.doupi.recruit.service.MiniWechatServiceTest}、{@code com.doupi.recruit.service.WechatIdentityClientTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>无直接数据库表读写；</li>
 *       <li>外部 HTTPS 接口：微信官方 {@code GET https://api.weixin.qq.com/sns/jscode2session}、{@code POST https://api.weixin.qq.com/cgi-bin/stable_token}、{@code POST https://api.weixin.qq.com/wxa/business/getuserphonenumber}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Component
public class WechatIdentityClient
{
    /** JDK 标准 HTTP 客户端（连接超时 4 秒，避免微信网络抖动长期阻塞线程） */
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    /** 微信小程序 AppID（来自服务端环境配置 {@code plan.wechat.app-id}，已去除首尾空白） */
    private final String appId;
    /** 微信小程序 AppSecret（来自服务端环境配置 {@code plan.wechat.secret}，已去除首尾空白，严禁外泄） */
    private final String secret;
    /** 内存缓存的微信全局接口调用凭证 {@code access_token}（由 {@code synchronized} 方法维护并发可见性与原子刷新） */
    private AccessToken cachedAccessToken;

    /**
     * 构造微信开放平台身份客户端并清洗注入的 AppID 与 AppSecret。
     *
     * <p><b>核心业务逻辑步骤：</b>对配置属性 {@code plan.wechat.app-id} 与 {@code plan.wechat.secret} 执行 {@code trim()} 后保存；
     * 允许缺省为空串以保证测试或未启用微信登录的环境可正常启动容器，实际调用接口时再由 {@link #requireConfigured()} 阻断。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限与 Bean Validation 注解（延迟至调用期检查非空）。</p>
     * <p><b>边界与异常处理：</b>配置缺失时不在此抛出异常，确保应用启动不受非核心环境配置阻塞。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring 容器自动装配或 {@code WechatIdentityClientTest} / {@code MiniWechatServiceTest} 直接构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：读取配置占位符 {@code plan.wechat.app-id}、{@code plan.wechat.secret}。</li>
     *   <li>返回流向：构建客户端实例注入 {@code MiniWechatService}。</li>
     * </ul></p>
     *
     * @param appId  微信小程序 AppID（缺省 {@code ""}）
     * @param secret 微信小程序 AppSecret（缺省 {@code ""}）
     */
    public WechatIdentityClient(@Value("${plan.wechat.app-id:}") String appId,
            @Value("${plan.wechat.secret:}") String secret)
    {
        this.appId = appId.trim();
        this.secret = secret.trim();
    }

    /**
     * 获取当前客户端配置的微信小程序 AppID。
     *
     * <p><b>核心业务逻辑步骤：</b>直接返回经构造方法清洗后的 {@link #appId}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限与参数校验注解。</p>
     * <p><b>边界与异常处理：</b>未配置时返回空字符串 {@code ""}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatService#issueSession(String, String)}（用于关联 {@code sys_external_identity.app_id}）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回小程序 AppID 给 {@code MiniWechatService} 执行身份 upsert 与查询。</li>
     * </ul></p>
     *
     * @return 当前配置的微信小程序 {@code appId}
     */
    public String appId()
    {
        return appId;
    }

    /**
     * 使用微信小程序临时登录凭证 {@code code} 向微信官方换取用户唯一 {@code openId}。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link #requireConfigured()} 检查 {@code appId} 与 {@code secret} 已配置；</li>
     *   <li>对 {@code appId}、{@code secret}、{@code code} 执行 URL 编码并拼接 {@code jscode2session} 查询地址；</li>
     *   <li>通过 {@link #send(HttpRequest)} 发起 7 秒超时 GET 请求；</li>
     *   <li>委托 {@link #readOpenId(int, String)} 校验状态码、微信错误码并提取安全长度的 {@code openId}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及数据库事务（纯外部 HTTP 调用）。</li>
     *   <li>权限校验：公开登录前驱流程，由调用方控制器（{@code MiniWechatController}）执行来源 IP 限流。</li>
     *   <li>参数校验：由上游 {@code MiniWechatService#authenticateWechat(String)} 校验 {@code code} 长度为 1..128 字符。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 配置缺失抛出 503；{@code code} 无效/过期（40029/40163）抛出 401；微信限频（45011）抛出 429；网络异常、超时或响应畸形抛出 503。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniWechatController#login}/{@code #loginWithPhone} → {@code MiniWechatService#authenticateWechat(String)} → 本方法；</li>
     *       <li>{@code MiniWechatController#sendSmsCode}/{@code #loginWithSms} → {@code MiniPhoneSmsService#sendCode}/{@code #login} → {@code MiniWechatService#authenticateWechat(String)} → 本方法；</li>
     *       <li>单元测试：{@code WechatIdentityClientTest#missingConfigurationFailsBeforeAnyExchange}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link #requireConfigured()}、{@link #encode(String)}、{@link #send(HttpRequest)}、{@link #readOpenId(int, String)}。</li>
     *   <li>下游交互：外部 HTTP GET {@code https://api.weixin.qq.com/sns/jscode2session}。</li>
     *   <li>返回流向：返回微信用户 {@code openId} 给 {@code MiniWechatService}（签发会话）或 {@code MiniPhoneSmsService}（绑定短信频控与核销键）。</li>
     * </ul></p>
     *
     * @param code 小程序端 {@code wx.login()} 获取的临时登录凭证（1~128 字符）
     * @return 微信官方返回的当前用户 {@code openId}（非空白且长度 {@code <= 128}）
     * @throws ServiceException 配置缺失或微信异常抛 {@code 503}；凭证过期无效抛 {@code 401}；请求过频抛 {@code 429}
     */
    public String exchange(String code)
    {
        requireConfigured();
        URI uri = URI.create("https://api.weixin.qq.com/sns/jscode2session?appid=" + encode(appId)
                + "&secret=" + encode(secret) + "&js_code=" + encode(code) + "&grant_type=authorization_code");
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(7)).GET().build();
        HttpResponse<String> response = send(request);
        return readOpenId(response.statusCode(), response.body());
    }

    /**
     * 使用微信小程序手机号授权 {@code code} 换取已验证的中国大陆手机号。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link #accessToken(AccessToken)}（传 {@code null}）获取当前可用或新申请的 {@code access_token}；</li>
     *   <li>调用 {@link #phoneResponse(String, String)} 请求微信 {@code getuserphonenumber} 接口；</li>
     *   <li>若微信返回 {@code errcode} 为 {@code 40001}（AppSecret/凭证无效）、{@code 40014}（不合法 {@code access_token}）或 {@code 42001}（{@code access_token} 超时），则传入被拒令牌调用 {@link #accessToken(AccessToken)} 触发强制刷新并重试一次；</li>
     *   <li>调用 {@link #readPhone(JSONObject, String)} 校验错误码、水印 {@code appid} 与大陆手机号格式后返回纯净手机号。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（外部 HTTP 接口调用）。</li>
     *   <li>权限校验：公开手机号授权登录前置调用，由控制器层执行来源 IP 限流。</li>
     *   <li>参数校验：由上游 {@code MiniWechatService#loginWithPhone} 校验 {@code code} 长度 1..128。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当后端本地缓存的 {@code access_token} 被其他实例刷新顶替或提前失效时，自动强制刷新并仅重试 1 次，避免死循环；</li>
     *   <li>手机号授权 {@code code} 失效返回 401，非大陆手机号返回 400，配置缺失或接口异常返回 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#loginWithPhone}（{@code POST /api/v1/auth/wechat/phone}）→ {@code MiniWechatService#loginWithPhone(String, String)} → 本方法。</li>
     *   <li>内部依赖：{@link #accessToken(AccessToken)}、{@link #phoneResponse(String, String)}、{@link #readPhone(JSONObject, String)}。</li>
     *   <li>下游交互：外部 HTTP POST {@code https://api.weixin.qq.com/cgi-bin/stable_token} 与 {@code https://api.weixin.qq.com/wxa/business/getuserphonenumber}。</li>
     *   <li>返回流向：返回 11 位中国大陆手机号给 {@code MiniWechatService#issueSession} 写入 {@code LoginUser#setVerifiedPhone(String)}。</li>
     * </ul></p>
     *
     * @param code 微信小程序手机号快捷验证组件返回的动态令牌 {@code phoneCode}
     * @return 校验通过的 11 位中国大陆手机号（不含 {@code +86} 前缀）
     * @throws ServiceException 授权失效抛 {@code 401}；非大陆手机号抛 {@code 400}；微信配置缺失或服务不可用抛 {@code 503}
     */
    public String exchangePhone(String code)
    {
        AccessToken token = accessToken(null);
        JSONObject response = phoneResponse(code, token.value());
        int error = response.getIntValue("errcode");
        // 40001/40014/42001 均代表服务端持有的 access_token 失效或被外部提前刷新，传入 rejected 触发强制刷新并仅重试一次
        if (error == 40001 || error == 40014 || error == 42001)
        {
            response = phoneResponse(code, accessToken(token).value());
        }
        return readPhone(response, appId);
    }

    /**
     * 解析并严格校验微信 {@code getuserphonenumber} 接口返回的手机号载荷（包级可见以便单元测试验证）。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>检查 {@code errcode} 必须为 {@link Number}：{@code 40029}/{@code 40163} 抛 401（授权失效），非 {@code 0} 抛 503；</li>
     *   <li>提取 {@code phone_info} 及其内部 {@code watermark} 对象，校验 {@code watermark.appid} 必须严格等于当前配置的 {@code appId}；</li>
     *   <li>提取 {@code countryCode} 与 {@code purePhoneNumber}，强制要求国家码为 {@code "86"} 且符合大陆 11 位手机号正则 {@code 1[3-9]\d{9}}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；包级静态响应校验方法。</p>
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code errcode} 缺失或非数字时抛 503；</li>
     *   <li>{@code phone_info} 或 {@code watermark} 缺失、或水印 {@code appid} 与本站不一致时（防范跨应用密文/响应替换），抛 503；</li>
     *   <li>非 {@code +86} 号码或格式不匹配抛出 HTTP 400 {@link ServiceException}（{@code "当前仅支持中国大陆手机号"}）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchangePhone(String)}；单元测试 {@code WechatIdentityClientTest#acceptsOnlyPhoneNumberFromConfiguredWechatApp}。</li>
     *   <li>内部依赖：{@link #unavailable()}。</li>
     *   <li>下游交互：无（纯内存 JSON 校验）。</li>
     *   <li>返回流向：返回校验通过的 11 位大陆手机号给 {@link #exchangePhone(String)}。</li>
     * </ul></p>
     *
     * @param response 微信手机号接口返回的 {@link JSONObject}（非 {@code null}）
     * @param appId    当前服务端期待的微信小程序 {@code appId}，用于核对水印归属
     * @return 验证通过的 11 位大陆手机号字符串
     * @throws ServiceException 授权码失效抛 {@code 401}；非大陆手机号抛 {@code 400}；结构异常、水印不符或微信报错抛 {@code 503}
     */
    static String readPhone(JSONObject response, String appId)
    {
        Object error = response.get("errcode");
        if (!(error instanceof Number number))
        {
            throw unavailable();
        }
        if (number.longValue() == 40029 || number.longValue() == 40163)
        {
            throw new ServiceException("手机号授权已失效，请重新授权", 401);
        }
        if (number.longValue() != 0)
        {
            throw unavailable();
        }
        JSONObject info = response.getJSONObject("phone_info");
        JSONObject watermark = info == null ? null : info.getJSONObject("watermark");
        // 核验微信返回的水印 appid 与当前服务端配置一致，防止来自其他小程序的手机号数据被混用
        if (watermark == null || !appId.equals(watermark.getString("appid")))
        {
            throw unavailable();
        }
        String phone = info.getString("purePhoneNumber");
        if (!"86".equals(info.getString("countryCode")) || phone == null || !phone.matches("1[3-9]\\d{9}"))
        {
            throw new ServiceException("当前仅支持中国大陆手机号", 400);
        }
        return phone;
    }

    /**
     * 线程安全地获取或刷新微信小程序全局稳定版接口调用凭证 {@code access_token}。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>先校验微信 {@code appId}/{@code secret} 配置完整；</li>
     *   <li>在 {@code synchronized} 锁内检查：若本地缓存非空、且不等于本次被微信拒绝的 {@code rejected} 实例、且尚未到达安全过期时间，则直接复用缓存（避免并发穿透同时请求微信刷新）；</li>
     *   <li>否则向 {@code https://api.weixin.qq.com/cgi-bin/stable_token} 发送 POST 请求（当 {@code rejected != null} 时传 {@code force_refresh=true} 强制换新）；</li>
     *   <li>校验返回的 {@code access_token} 非空白且 {@code expires_in > 120}，按 {@code now + (ttl - 120s)} 计算安全失效时间并更新内存缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；使用 {@code synchronized} 方法级互斥锁保证多线程并发刷新串行化。</p>
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>将本地缓存有效期提前 120 秒过期，避免临界秒请求因网络延迟命中刚过期令牌；</li>
     *   <li>若微信返回的 {@code access_token} 为空或 {@code expires_in <= 120}（异常短 TTL），视为服务不可用抛出 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchangePhone(String)}。</li>
     *   <li>内部依赖：{@link #requireConfigured()}、{@link #post(String, Map)}、{@link #unavailable()}。</li>
     *   <li>下游交互：外部 HTTP POST {@code https://api.weixin.qq.com/cgi-bin/stable_token}。</li>
     *   <li>返回流向：返回有效的 {@link AccessToken} 供 {@link #phoneResponse(String, String)} 调用微信业务接口。</li>
     * </ul></p>
     *
     * @param rejected 若为 {@code null} 表示常规获取/复用；若非 {@code null} 表示该缓存实例刚被微信判定失效，需对比引用后强制刷新
     * @return 当前有效的 {@link AccessToken} 实例
     * @throws ServiceException 未配置微信密钥或微信返回异常凭证时抛出 {@code 503}
     */
    private synchronized AccessToken accessToken(AccessToken rejected)
    {
        requireConfigured();
        // 双重检查缓存引用 != rejected 且未过安全窗口：并发线程若发现已有其他线程刚刷新过新令牌可直接复用
        if (cachedAccessToken != null && cachedAccessToken != rejected && cachedAccessToken.expiresAt().isAfter(Instant.now()))
        {
            return cachedAccessToken;
        }
        JSONObject response = post("https://api.weixin.qq.com/cgi-bin/stable_token", Map.of("grant_type", "client_credential",
                "appid", appId, "secret", secret, "force_refresh", rejected != null));
        String token = response.getString("access_token");
        int ttl = response.getIntValue("expires_in");
        // 要求剩余有效期至少大于 120 秒安全缓冲窗口，防止极短 TTL 导致后续缓存计算瞬间过期或无效请求
        if (token == null || token.isBlank() || ttl <= 120)
        {
            throw unavailable();
        }
        // 提前 120 秒判定本地缓存过期，规避临近到期时的网络传输时间差失败
        cachedAccessToken = new AccessToken(token, Instant.now().plusSeconds(ttl - 120));
        return cachedAccessToken;
    }

    /**
     * 调用微信 {@code getuserphonenumber} 接口获取授权手机号原始响应。
     *
     * <p><b>核心业务逻辑步骤：</b>将 {@code access_token} 进行 URL 编码拼接到查询参数，并把 {@code code} 作为 JSON 请求体发起 POST 请求。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有微信接口封装方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchangePhone(String)}。</li>
     *   <li>内部依赖：{@link #post(String, Map)}、{@link #encode(String)}。</li>
     *   <li>下游交互：外部 HTTP POST {@code https://api.weixin.qq.com/wxa/business/getuserphonenumber}。</li>
     *   <li>返回流向：返回解析后的 {@link JSONObject} 给 {@link #exchangePhone(String)} 检查错误码与解析手机号。</li>
     * </ul></p>
     *
     * @param code  小程序端手机号授权临时凭证
     * @param token 有效的微信全局 {@code access_token}
     * @return 微信接口返回的 {@link JSONObject}
     */
    private JSONObject phoneResponse(String code, String token)
    {
        return post("https://api.weixin.qq.com/wxa/business/getuserphonenumber?access_token=" + encode(token), Map.of("code", code));
    }

    /**
     * 向指定微信接口地址发送 JSON POST 请求并解析响应体为 {@link JSONObject}。
     *
     * <p><b>核心业务逻辑步骤：</b>构建带 7 秒超时与 {@code Content-Type: application/json} 请求头的 POST 请求，发送后校验 HTTP 200 并解析 JSON。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有 HTTP POST 通用辅助方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #accessToken(AccessToken)}、{@link #phoneResponse(String, String)}。</li>
     *   <li>内部依赖：{@link #send(HttpRequest)}、{@link #readResponse(int, String)}、{@link JSON#toJSONString(Object)}。</li>
     *   <li>下游交互：经 {@link #http} 发起外部 HTTPS POST 请求。</li>
     *   <li>返回流向：返回非空 {@link JSONObject} 给调用方法。</li>
     * </ul></p>
     *
     * @param url  完整目标接口 URL
     * @param body 请求体键值对 Map（序列化为 JSON 字符串发送）
     * @return 解析成功的非空 {@link JSONObject}
     */
    private JSONObject post(String url, Map<String, ?> body)
    {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(7))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(body))).build();
        HttpResponse<String> response = send(request);
        return readResponse(response.statusCode(), response.body());
    }

    /**
     * 校验微信小程序 {@code appId} 与 {@code secret} 配置均非空白。
     *
     * <p><b>核心业务逻辑步骤：</b>检查 {@link #appId} 或 {@link #secret} 任一为空白时立即抛出 HTTP 503 {@link ServiceException}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有前置配置守卫方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchange(String)}、{@link #accessToken(AccessToken)}。</li>
     *   <li>内部依赖：{@link ServiceException}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：配置齐全则正常返回；缺失则抛出 503 阻止发起无效外呼请求。</li>
     * </ul></p>
     *
     * @throws ServiceException 未配置微信 AppID 或 AppSecret 时抛出状态码 {@code 503} 的业务异常
     */
    private void requireConfigured()
    {
        if (appId.isBlank() || secret.isBlank())
        {
            throw new ServiceException("微信登录尚未配置", 503);
        }
    }

    /**
     * 执行同步 HTTP 请求并将传输层中断或 IO 异常收敛为 503 服务不可用异常。
     *
     * <p><b>核心业务逻辑步骤：</b>调用 {@link HttpClient#send}；捕获 {@link InterruptedException} 时先恢复当前线程中断标志再抛 503；捕获 {@link IOException}（含超时、连接失败等）直接抛 503。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有传输层异常封装方法。</p>
     * <p><b>边界与异常处理：</b>严格遵守并发规范恢复 {@code Thread.currentThread().interrupt()}，避免吞掉线程中断信号。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchange(String)}、{@link #post(String, Map)}。</li>
     *   <li>内部依赖：{@link #http}、{@link #unavailable()}。</li>
     *   <li>下游交互：经标准库 {@link HttpClient} 向 {@code api.weixin.qq.com} 发起网络通信。</li>
     *   <li>返回流向：返回 {@link HttpResponse} 字符串响应给上层解析状态码与响应体。</li>
     * </ul></p>
     *
     * @param request 已构建的 {@link HttpRequest} 对象
     * @return 微信服务器返回的 {@link HttpResponse}&lt;{@link String}&gt;
     * @throws ServiceException 请求被中断或发生网络/超时 IO 异常时抛出 {@code 503}
     */
    private HttpResponse<String> send(HttpRequest request)
    {
        try
        {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        }
        catch (InterruptedException e)
        {
            // 恢复当前线程中断状态后再转为受控 503 异常，避免吞掉上层或容器发出的中断信号
            Thread.currentThread().interrupt();
            throw unavailable();
        }
        catch (IOException e)
        {
            throw unavailable();
        }
    }

    /**
     * 校验 HTTP 响应状态码为 200 并将响应体反序列化为非空 {@link JSONObject}。
     *
     * <p><b>核心业务逻辑步骤：</b>非 200 状态码立即抛 503；尝试 {@link JSON#parseObject(String)}，若语法非法（{@link JSONException}）或结果为 {@code null} 则抛 503。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有静态响应解析辅助方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #post(String, Map)}、{@link #readOpenId(int, String)}。</li>
     *   <li>内部依赖：{@link #unavailable()}、{@link JSON#parseObject(String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回非空 {@link JSONObject} 供业务错误码与字段提取。</li>
     * </ul></p>
     *
     * @param status HTTP 响应状态码
     * @param body   HTTP 响应体文本
     * @return 解析得到的非空 {@link JSONObject}
     * @throws ServiceException HTTP 非 200、JSON 畸形或解析结果为空时抛出 {@code 503}
     */
    private static JSONObject readResponse(int status, String body)
    {
        if (status != 200)
        {
            throw unavailable();
        }
        JSONObject response;
        try
        {
            response = JSON.parseObject(body);
        }
        catch (JSONException e)
        {
            throw unavailable();
        }
        if (response == null)
        {
            throw unavailable();
        }
        return response;
    }

    /**
     * 解析并校验微信 {@code jscode2session} 响应中的 {@code openId}（包级可见以便单元测试验证）。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>通过 {@link #readResponse(int, String)} 验证 HTTP 200 与合法 JSON 结构；</li>
     *   <li>若存在 {@code errcode} 且不等于数字 {@code 0}：将 {@code 40029}/{@code 40163}（code 无效或已使用）映射为 401，{@code 45011}（API 调用太频繁）映射为 429，其余非数字或未知错误码统一映射为 503；</li>
     *   <li>校验 {@code openid} 必须为非空白 {@link String} 且长度不超过 128 字符后返回，自动忽略响应中的 {@code session_key}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；包级静态安全解析方法。</p>
     * <p><b>边界与异常处理：</b>
     * 即使响应中同时夹带 {@code openid} 与非零 {@code errcode}，仍优先拒绝并返回对应错误；{@code openid} 为数字（如 {@code 123}）、空白或超长均按异常响应拒绝（503）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchange(String)}；单元测试 {@code WechatIdentityClientTest#acceptsOnlyTheIdentityReturnedByWechat}。</li>
     *   <li>内部依赖：{@link #readResponse(int, String)}、{@link #unavailable()}。</li>
     *   <li>下游交互：无（纯内存 JSON 提取与校验）。</li>
     *   <li>返回流向：返回通过校验的微信 {@code openId} 给 {@link #exchange(String)}。</li>
     * </ul></p>
     *
     * @param status HTTP 状态码
     * @param body   微信 {@code jscode2session} 响应体 JSON 字符串
     * @return 验证有效的微信 {@code openId}
     * @throws ServiceException 登录凭证无效/过期抛 {@code 401}；微信侧限流抛 {@code 429}；其他通信、格式或未知错误抛 {@code 503}
     */
    static String readOpenId(int status, String body)
    {
        JSONObject response = readResponse(status, body);
        Object error = response.get("errcode");
        // 微信正常返回 jscode2session 时可能省略 errcode 或置为 0；只要存在非 0 错误码即立即拒绝，防止错读混入的字段
        if (error != null && (!(error instanceof Number number) || number.longValue() != 0))
        {
            if (error instanceof Number number)
            {
                long value = number.longValue();
                if (value == 40029 || value == 40163)
                {
                    throw new ServiceException("微信登录凭证已失效，请重新登录", 401);
                }
                if (value == 45011)
                {
                    throw new ServiceException("微信登录请求过于频繁，请稍后重试", 429);
                }
            }
            throw unavailable();
        }
        // 仅提取并校验 openid 字符串（长度 <= 128），刻意丢弃 session_key 防止密钥泄漏
        if (response.get("openid") instanceof String openId && !openId.isBlank() && openId.length() <= 128)
        {
            return openId;
        }
        throw unavailable();
    }

    /**
     * 构造统一的“微信登录服务暂不可用” HTTP 503 业务异常。
     *
     * <p><b>核心业务逻辑步骤：</b>返回 {@code new ServiceException("微信登录服务暂不可用", 503)}，屏蔽微信底层网络及未知错误码细节。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有异常工厂方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #readPhone}、{@link #accessToken}、{@link #send}、{@link #readResponse}、{@link #readOpenId}。</li>
     *   <li>内部依赖：{@link ServiceException}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：抛出至 {@code MiniWechatController#serviceError(ServiceException)} 映射为 HTTP 503 响应。</li>
     * </ul></p>
     *
     * @return HTTP 状态码为 {@code 503} 的 {@link ServiceException}
     */
    private static ServiceException unavailable()
    {
        return new ServiceException("微信登录服务暂不可用", 503);
    }

    /**
     * 对 URL 查询参数值执行 UTF-8 百分号编码，防止特殊字符破坏微信请求地址。
     *
     * <p><b>核心业务逻辑步骤：</b>委托 {@link URLEncoder#encode(String, java.nio.charset.Charset)} 以 {@code UTF-8} 编码输入字符串。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；私有静态编码辅助方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #exchange(String)}、{@link #phoneResponse(String, String)}。</li>
     *   <li>内部依赖：{@link URLEncoder#encode}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回安全 URL 编码串拼接至微信 API 查询字符串。</li>
     * </ul></p>
     *
     * @param value 待编码的查询参数原文
     * @return UTF-8 URL 编码后的字符串
     */
    private static String encode(String value)
    {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * 微信小程序全局 {@code access_token} 内存缓存条目（私有不可变 {@code record}，不映射数据库表）。
     *
     * <p><b>所属模块：</b>{@code doupi-recruit}（招生与统一微信认证模块）<br>
     * <b>所属分层：</b>{@code Service}（私有内部缓存值对象）</p>
     *
     * @param value     微信 {@code cgi-bin/stable_token} 返回的接口调用凭证字符串
     * @param expiresAt 本地缓存提前到期时间戳（按微信返回 {@code expires_in} 减去 120 秒安全缓冲计算，UTC {@link Instant}）
     */
    private record AccessToken(String value, Instant expiresAt) {}
}
