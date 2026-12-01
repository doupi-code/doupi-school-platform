package com.doupi.recruit.service;

import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link WechatIdentityClient} 微信开放平台响应解析与配置校验单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与统一微信认证模块）<br>
 * <b>所属分层：</b>{@code 单元测试}（针对 {@code Service} 层 {@link WechatIdentityClient} 的纯离线单元验证）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 在不发起真实外网 HTTPS 请求、不依赖 Spring 容器的前提下，重点验证微信客户端的安全防线：
 * <ol>
 *   <li><b>{@code jscode2session} 身份响应解析（{@link #acceptsOnlyTheIdentityReturnedByWechat()}）：</b>仅当无非零错误码且 {@code openid} 为合法字符串时才予采信，同时覆盖 {@code 40029}（401）、{@code 45011}（429）、{@code 40013}（503）、非字符串 {@code openid} 与非 JSON 畸形报文；</li>
 *   <li><b>缺失配置前置熔断（{@link #missingConfigurationFailsBeforeAnyExchange()}）：</b>当 {@code appId} 或 {@code secret} 为空时，调用 {@link WechatIdentityClient#exchange(String)} 直接抛出 503，不触发外部网络请求；</li>
 *   <li><b>{@code getuserphonenumber} 水印归属与错误码校验（{@link #acceptsOnlyPhoneNumberFromConfiguredWechatApp()}）：</b>验证仅采信 {@code watermark.appid} 与本端配置一致的手机号响应，跨应用水印返回 503、授权失效码返回 401。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5（{@link Test}、{@link org.junit.jupiter.api.Assertions#assertEquals}、{@link org.junit.jupiter.api.Assertions#assertThrows}）；</li>
 *   <li>FastJSON2（{@link JSON#parseObject(String)}）：构造微信手机号接口 JSON 响应测试样本；</li>
 *   <li>{@link ServiceException}：校验异常映射出的精确 HTTP 状态码。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 保障微信登录与手机号快捷授权客户端在面对微信接口报错、响应篡改或环境配置未就绪时的安全降级与错误码语义一致性。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器（无生产代码直接引用本测试类）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>被测目标：{@link WechatIdentityClient#readOpenId(int, String)}、{@link WechatIdentityClient#exchange(String)}、{@link WechatIdentityClient#readPhone(com.alibaba.fastjson2.JSONObject, String)}；</li>
 *       <li>数据工具：{@link JSON#parseObject(String)}、{@link ServiceException}（不涉及数据库表与真实外部 HTTP 调用）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class WechatIdentityClientTest
{
    /**
     * 验证仅当微信返回无误且 {@code openid} 为合法字符串时才提取身份，其余错误码与异常格式均被拒绝。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>正常 JSON（含 {@code openid} 与 {@code session_key}）：断言返回 {@code "official-openid"}（且客户端不向外暴露 {@code session_key}）；</li>
     *   <li>同时夹带 {@code errcode: 40029} 与 {@code openid}：断言优先拒绝并抛出 HTTP {@code 401}；</li>
     *   <li>{@code errcode: 45011}（微信限频）：断言抛出 HTTP {@code 429}；</li>
     *   <li>{@code errcode: 40013}（无效 AppID 等配置/平台错误）：断言收敛为 HTTP {@code 503}；</li>
     *   <li>{@code openid} 为整型 {@code 123} 或响应体为非 JSON 字符串 {@code "not-json"}：断言均抛出 HTTP {@code 503}。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>重点验证“错误码与 {@code openid} 并存”及“类型伪造（数值型 openid）/畸形报文”边界均不可穿透。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link org.junit.jupiter.api.Assertions#assertEquals}、{@link org.junit.jupiter.api.Assertions#assertThrows}。</li>
     *   <li>下游交互：调用包级静态方法 {@link WechatIdentityClient#readOpenId(int, String)}（纯内存解析，无网络与数据库交互）。</li>
     *   <li>返回流向：无返回值；所有断言通过即证明 {@code jscode2session} 响应安全解析策略正确。</li>
     * </ul></p>
     */
    @Test
    void acceptsOnlyTheIdentityReturnedByWechat()
    {
        // 正常报文中的 session_key 仅供微信加解密语义占位，服务端严禁透出
        assertEquals("official-openid", WechatIdentityClient.readOpenId(200,
                "{\"openid\":\"official-openid\",\"session_key\":\"never-export\"}"));
        // 即使响应里混入 openid 字段，只要存在非 0 errcode=40029（code 无效）也必须拒绝并映射为 401
        assertEquals(401, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readOpenId(200, "{\"errcode\":40029,\"openid\":\"ignore\"}")).getCode());
        // 45011 表示微信接口调用频率受限，映射为 429 便于上层识别限流
        assertEquals(429, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readOpenId(200, "{\"errcode\":45011}")).getCode());
        // 40013（不合法 AppID）等服务端或配置级错误统一收敛为 503
        assertEquals(503, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readOpenId(200, "{\"errcode\":40013}")).getCode());
        // openid 非字符串类型或响应体非合法 JSON 时按服务异常 503 拦截
        assertEquals(503, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readOpenId(200, "{\"openid\":123}")).getCode());
        assertEquals(503, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readOpenId(200, "not-json")).getCode());
    }

    /**
     * 验证未配置微信小程序 {@code appId}/{@code secret} 时在发起网络请求前即返回 503。
     *
     * <p><b>核心业务逻辑步骤：</b>以空字符串 {@code ""} 构造 {@link WechatIdentityClient}，调用 {@link WechatIdentityClient#exchange(String)} 并断言直接抛出 HTTP {@code 503} {@link ServiceException}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>确保未注入环境变量的本地或降级环境不会向微信发送无效请求，而是快速失败。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link org.junit.jupiter.api.Assertions#assertEquals}、{@link org.junit.jupiter.api.Assertions#assertThrows}。</li>
     *   <li>下游交互：调用 {@link WechatIdentityClient#exchange(String)} → 在 {@code requireConfigured()} 处直接拦截（未发生外部 HTTP 调用）。</li>
     *   <li>返回流向：无返回值；断言抛出状态码 {@code 503}。</li>
     * </ul></p>
     */
    @Test
    void missingConfigurationFailsBeforeAnyExchange()
    {
        var client = new WechatIdentityClient("", "");
        assertEquals(503, assertThrows(ServiceException.class, () -> client.exchange("test-code")).getCode());
    }

    /**
     * 验证仅采信水印 {@code appid} 与本站配置一致的中国大陆手机号响应。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>构造 {@code errcode=0}、{@code countryCode="86"}、{@code purePhoneNumber="13800000000"} 且 {@code watermark.appid="school-app"} 的测试 JSON；</li>
     *   <li>传入期望 {@code "school-app"} 调用 {@link WechatIdentityClient#readPhone(com.alibaba.fastjson2.JSONObject, String)}，断言提取出 {@code "13800000000"}；</li>
     *   <li>传入不匹配的期望 {@code "different-app"}，断言抛出 HTTP {@code 503}（防范跨小程序响应替换）；</li>
     *   <li>构造 {@code errcode=40029} 响应，断言抛出 HTTP {@code 401}（手机号授权凭证失效）。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>覆盖水印 {@code appid} 跨应用不匹配与授权 {@code code} 失效两条核心异常路径。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link JSON#parseObject(String)}、{@link org.junit.jupiter.api.Assertions#assertEquals}、{@link org.junit.jupiter.api.Assertions#assertThrows}。</li>
     *   <li>下游交互：调用包级静态方法 {@link WechatIdentityClient#readPhone(com.alibaba.fastjson2.JSONObject, String)}（纯内存 JSON 校验）。</li>
     *   <li>返回流向：无返回值；所有断言通过即证明水印归属与授权错误码映射正确。</li>
     * </ul></p>
     */
    @Test
    void acceptsOnlyPhoneNumberFromConfiguredWechatApp()
    {
        var response = JSON.parseObject("""
                {"errcode":0,"phone_info":{"purePhoneNumber":"13800000000","countryCode":"86",
                 "watermark":{"appid":"school-app"}}}
                """);
        assertEquals("13800000000", WechatIdentityClient.readPhone(response, "school-app"));
        // 水印 appid 与本系统配置不一致时必须拒绝（503），防止混用其他小程序获取的手机号响应
        assertEquals(503, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readPhone(response, "different-app")).getCode());
        // 40029 表示手机号授权 code 无效或已过期，映射为 401 提示前端重新授权
        assertEquals(401, assertThrows(ServiceException.class,
                () -> WechatIdentityClient.readPhone(JSON.parseObject("{\"errcode\":40029}"), "school-app")).getCode());
    }
}
