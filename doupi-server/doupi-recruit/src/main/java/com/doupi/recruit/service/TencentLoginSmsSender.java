package com.doupi.recruit.service;

import com.doupi.common.exception.ServiceException;
import com.tencentcloudapi.common.Credential;
import com.tencentcloudapi.common.exception.TencentCloudSDKException;
import com.tencentcloudapi.common.profile.ClientProfile;
import com.tencentcloudapi.common.profile.HttpProfile;
import com.tencentcloudapi.sms.v20210111.SmsClient;
import com.tencentcloudapi.sms.v20210111.models.SendSmsRequest;
import com.tencentcloudapi.sms.v20210111.models.SendStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 腾讯云短信登录验证码发送客户端组件。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与微信认证模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Component} 第三方短信通道适配器）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 封装腾讯云 SMS v20210111 官方 SDK 的客户端初始化、配置完备性检查及登录验证码短信下发逻辑：
 * <ol>
 *   <li>从 Spring 配置属性（{@code plan.sms.*}）注入密钥、应用 ID、短信签名、登录模板 ID 及地域，并在任意必填项缺失时降级为未就绪状态（{@code client = null}）而不阻塞应用整体启动；</li>
 *   <li>提供前置配置可用性断言（{@link #requireConfigured()}），便于业务层在消耗微信登录凭证或写入限流占位前快速失败；</li>
 *   <li>按腾讯云规范拼接 {@code +86} 国际区号及模板参数（验证码、有效分钟数），调用 {@code SendSms} 接口并校验回执状态码为 {@code "Ok"}。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>腾讯云 SMS SDK（{@link SmsClient}、{@link SendSmsRequest}、{@link SendStatus}、{@link Credential}、{@link HttpProfile}、{@link ClientProfile}、{@link TencentCloudSDKException}）；</li>
 *   <li>{@link ServiceException}：统一将配置缺失、发送回执失败与 SDK 网络异常收敛为 HTTP 503 业务异常，避免向前端暴露腾讯云内部错误细节或凭据；</li>
 *   <li>Spring {@link Component} 与 {@link Value} 配置注入。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 专为微信小程序端手机短信验证码登录通路（{@link MiniPhoneSmsService}）提供底层的短信下发通道，仅负责固定双参数登录验证码模板发送。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@link MiniPhoneSmsService#sendCode(String, String)}（← {@code MiniWechatController#sendSmsCode} {@code POST /api/v1/auth/sms/code}）调用 {@link #requireConfigured()} 与 {@link #send(String, String, int)}；</li>
 *       <li>单元测试：{@code com.doupi.recruit.service.MiniPhoneSmsServiceTest}（Mock 或构造本组件）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>外部服务：腾讯云短信网关 {@code https://sms.tencentcloudapi.com}（{@code SmsClient#SendSms}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Component
class TencentLoginSmsSender
{
    /** 腾讯云短信 SDK 客户端实例；任意必填配置缺失时为 {@code null} */
    private final SmsClient client;
    /** 腾讯云短信应用 SDK AppID（{@code plan.sms.sdk-app-id}） */
    private final String appId;
    /** 已审核通过的短信签名内容（{@code plan.sms.sign-name}） */
    private final String signName;
    /** 短信登录验证码模板 ID（{@code plan.sms.login-template-id}，须支持 [验证码, 有效分钟数] 两个模板变量） */
    private final String templateId;

    /**
     * 构造腾讯云短信发送客户端并按配置初始化超时与认证凭据。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>对注入的 {@code appId}、{@code signName}、{@code templateId} 执行 {@code trim()} 去除首尾空白；</li>
     *   <li>若 {@code secretId}、{@code secretKey}、{@code appId}、{@code signName}、{@code templateId} 中任一项为空白，则将 {@link #client} 置为 {@code null} 并直接返回（保证未配置短信的本地/测试环境仍可正常启动服务）；</li>
     *   <li>否则初始化 {@link HttpProfile}（绑定固定域名 {@code sms.tencentcloudapi.com}，连接 4 秒 / 读取 7 秒 / 写入 4 秒超时）与 {@link ClientProfile}，创建 {@link SmsClient} 实例。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无 Bean Validation 注解，使用空串默认值兜底配置缺失。</p>
     * <p><b>边界与异常处理：</b>配置项允许缺省为空串；超时时间写死为 4s/7s/4s，避免短信网关抖动长时间阻塞请求线程。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring 容器初始化 {@code TencentLoginSmsSender} Bean 时注入环境变量/配置文件参数；{@code MiniPhoneSmsServiceTest} 直接构造测试实例。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：本地构建腾讯云 {@link Credential}、{@link HttpProfile}、{@link ClientProfile} 与 {@link SmsClient}（构造阶段不发起网络请求）。</li>
     *   <li>返回流向：将实例注入 {@link MiniPhoneSmsService}。</li>
     * </ul></p>
     *
     * @param secretId   腾讯云 API SecretId（默认空串）
     * @param secretKey  腾讯云 API SecretKey（默认空串）
     * @param appId      腾讯云短信 SdkAppId（默认空串）
     * @param signName   短信签名名称（默认空串）
     * @param templateId 登录验证码模板 ID（默认空串）
     * @param region     腾讯云服务地域，默认 {@code ap-guangzhou}
     */
    TencentLoginSmsSender(@Value("${plan.sms.secret-id:}") String secretId, @Value("${plan.sms.secret-key:}") String secretKey,
            @Value("${plan.sms.sdk-app-id:}") String appId, @Value("${plan.sms.sign-name:}") String signName,
            @Value("${plan.sms.login-template-id:}") String templateId, @Value("${plan.sms.region:ap-guangzhou}") String region)
    {
        this.appId = appId.trim();
        this.signName = signName.trim();
        this.templateId = templateId.trim();
        // 缺少任一必填短信配置时不抛启动异常，而是置 client=null 在实际发信时按 503 快速拒绝
        if (secretId.isBlank() || secretKey.isBlank() || this.appId.isBlank() || this.signName.isBlank() || this.templateId.isBlank())
        {
            client = null;
            return;
        }
        HttpProfile http = new HttpProfile();
        http.setEndpoint("sms.tencentcloudapi.com");
        // 控制连接与读写超时，防止第三方短信网络波动拖垮接口线程池
        http.setConnTimeout(4);
        http.setReadTimeout(7);
        http.setWriteTimeout(4);
        ClientProfile profile = new ClientProfile();
        profile.setHttpProfile(http);
        client = new SmsClient(new Credential(secretId.trim(), secretKey.trim()), region.trim(), profile);
    }

    /**
     * 校验腾讯云短信发送通道是否已完成配置并可用。
     *
     * <p><b>核心业务逻辑：</b>检查 {@link #client} 是否为 {@code null}，若未初始化则抛出 HTTP 503 {@link ServiceException}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无入参。</p>
     * <p><b>边界与异常处理：</b>当任意 {@code plan.sms.*} 必填参数未配置时，抛出 503 {@code ServiceException("验证码短信尚未配置")}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link MiniPhoneSmsService#sendCode(String, String)}（前置快速失败检查）、本类 {@link #send(String, String, int)}。</li>
     *   <li>内部依赖：读取成员变量 {@link #client}。</li>
     *   <li>下游交互：无外部网络或数据库调用。</li>
     *   <li>返回流向：配置就绪时正常返回；未配置时抛异常阻断发信流程。</li>
     * </ul></p>
     *
     * @throws ServiceException 当短信客户端未配置（{@code client == null}）时抛出 HTTP 503 异常
     */
    void requireConfigured()
    {
        if (client == null)
        {
            throw new ServiceException("验证码短信尚未配置", 503);
        }
    }

    /**
     * 向指定中国大陆手机号发送登录验证码短信。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #requireConfigured()} 确保 {@link #client} 已就绪；</li>
     *   <li>构造 {@link SendSmsRequest}：将 11 位大陆手机号拼接 {@code "+86"} 前缀，填充 {@code appId}、{@code signName}、{@code templateId}，并按模板约定顺序传入验证码 {@code code} 与有效期 {@code expireMinutes}；</li>
     *   <li>调用 {@link SmsClient#SendSms(SendSmsRequest)} 发起 HTTPS 请求，检查返回的 {@link SendStatus} 数组长度严格为 1 且首个状态码为 {@code "Ok"}；</li>
     *   <li>若回执异常或捕获 {@link TencentCloudSDKException}，统一收敛为脱敏的 503 {@link ServiceException}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及数据库事务。</li>
     *   <li>权限校验：包级方法，由 {@link MiniPhoneSmsService#sendCode} 在校验微信凭证与冷却锁后调用。</li>
     *   <li>参数校验：依赖上层确保 {@code phone} 为 11 位中国大陆手机号、{@code code} 为 6 位数字。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>客户端未配置：由 {@link #requireConfigured()} 抛出 503；</li>
     *   <li>腾讯云返回空回执、数组长度不为 1 或状态码非 {@code "Ok"}（如停机、频控、模板不匹配）：抛出 503 {@code ServiceException("验证码短信发送失败，请稍后重试")}；</li>
     *   <li>网络超时、签名错误或 SDK 异常：捕获 {@link TencentCloudSDKException} 后抛出 503 {@code ServiceException("验证码短信暂不可用，请稍后重试")}，屏蔽敏感配置与底层错误栈。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link MiniPhoneSmsService#sendCode(String, String)}（← {@code MiniWechatController#sendSmsCode} {@code POST /api/v1/auth/sms/code}）；{@code MiniPhoneSmsServiceTest}。</li>
     *   <li>内部依赖：{@link #requireConfigured()}。</li>
     *   <li>下游交互：调用腾讯云 {@link SmsClient#SendSms(SendSmsRequest)} 请求 {@code sms.tencentcloudapi.com} 下发短信。</li>
     *   <li>返回流向：发送成功无返回值（上层随后将验证码写入 Redis）；失败则抛出 503 中断流程，不写入 Redis 验证码。</li>
     * </ul></p>
     *
     * @param phone         11 位中国大陆手机号（不含 {@code +86} 前缀）
     * @param code          6 位数字短信验证码
     * @param expireMinutes 验证码有效分钟数（传入短信模板第二个参数）
     * @throws ServiceException 未配置、回执非 {@code Ok} 或腾讯云 SDK 调用失败时均抛出 HTTP 503 异常
     */
    void send(String phone, String code, int expireMinutes)
    {
        requireConfigured();
        SendSmsRequest request = new SendSmsRequest();
        // 上层已限定为中国大陆 11 位号段，统一补齐 E.164 国家码 +86
        request.setPhoneNumberSet(new String[] { "+86" + phone });
        request.setSmsSdkAppId(appId);
        request.setSignName(signName);
        request.setTemplateId(templateId);
        request.setTemplateParamSet(new String[] { code, Integer.toString(expireMinutes) });
        try
        {
            SendStatus[] statuses = client.SendSms(request).getSendStatusSet();
            // 单次仅向 1 个号码发信，必须严格校验回执长度为 1 且业务状态为 Ok
            if (statuses == null || statuses.length != 1 || !"Ok".equals(statuses[0].getCode()))
            {
                throw new ServiceException("验证码短信发送失败，请稍后重试", 503);
            }
        }
        catch (TencentCloudSDKException e)
        {
            // 屏蔽腾讯云 SDK 内部异常文案与凭据上下文，统一向客户端返回脱敏 503
            throw new ServiceException("验证码短信暂不可用，请稍后重试", 503);
        }
    }
}
