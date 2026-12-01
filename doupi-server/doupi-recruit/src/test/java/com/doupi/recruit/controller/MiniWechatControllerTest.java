package com.doupi.recruit.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 微信小程序认证控制器可信代理与限流源 IP 解析单元测试。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code 单元测试}（针对 {@code Controller} 层 {@link MiniWechatController} 限流来源识别逻辑的测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 验证 {@link MiniWechatController#loginSource(HttpServletRequest)} 在提取微信登录及短信发送限流键所需的客户端 IP 时，
 * 严格遵循“仅信任显式配置的可信反向代理对端地址 + 严格校验 {@code X-Real-IP} 合法 IP 格式”的安全边界，
 * 防止未经过可信 Nginx/网关直连的客户端通过伪造 {@code X-Real-IP} 请求头绕过 Redis 频控限制或污染限流键。</p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniWechatController}：被测控制器，使用包级可见方法 {@code loginSource(HttpServletRequest)} 与构造器中的 {@code trustedProxies} 配置解析逻辑；</li>
 *   <li>{@link HttpServletRequest}：通过 Mockito Mock 模拟直连对端地址（{@code getRemoteAddr()}）与代理转发头（{@code getHeader("X-Real-IP")}）；</li>
 *   <li>JUnit 5（{@link Test}、{@link org.junit.jupiter.api.Assertions#assertEquals}）与 Mockito。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 保障生产环境中 Nginx HTTPS 反代（如本机回环 {@code 127.0.0.1} / {@code ::1}）透传真实访客 IP 时限流精准生效，
 * 同时在外部直连探测或恶意携带非法 {@code X-Real-IP} 头时安全回退至 TCP 对端 IP。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试引擎运行 {@code doupi-recruit} 单元测试（无生产代码依赖本测试类）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniWechatController#MiniWechatController}（构造注入可信代理白名单 {@code "127.0.0.1,::1"}）；</li>
 *       <li>{@link MiniWechatController#loginSource(HttpServletRequest)}（生产路径下服务于 {@code POST /api/v1/auth/wechat}、{@code POST /api/v1/auth/wechat/phone}、{@code POST /api/v1/auth/sms/code}、{@code POST /api/v1/auth/sms/login} 的 Redis 限流键计算）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class MiniWechatControllerTest
{
    /**
     * 验证登录/短信限流源 IP 解析仅采信显式配置的可信代理所传递的合法 {@code X-Real-IP}。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>构造 {@link MiniWechatController}（其余服务与 Redis 依赖传 {@code null}，仅配置 {@code trustedProxies = "127.0.0.1,::1"}）；</li>
     *   <li>Mock {@link HttpServletRequest} 依次返回三组 {@code getRemoteAddr()} 与两组 {@code X-Real-IP}：
     *     <ul>
     *       <li>场景 1（非可信对端）：{@code remoteAddr = "192.0.2.4"}，即便 {@code X-Real-IP = "198.51.100.10"}（合法公网 IP 格式），因对端不在可信代理集合内，必须忽略请求头并返回 {@code "192.0.2.4"}；</li>
     *       <li>场景 2（可信代理 + 合法头）：{@code remoteAddr = "127.0.0.1"}，{@code X-Real-IP = "198.51.100.10"}，命中可信代理且通过 IPv4 正则校验，采信并返回 {@code "198.51.100.10"}；</li>
     *       <li>场景 3（可信代理 + 非法头）：{@code remoteAddr = "127.0.0.1"}，{@code X-Real-IP = "invalid, value"}，因含逗号/非 IP 字符未通过正则校验，安全回退为代理地址 {@code "127.0.0.1"}。</li>
     *     </ul>
     *   </li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 本测试方法不涉及 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 被测方法 {@link MiniWechatController#loginSource(HttpServletRequest)} 为包级可见纯内存辅助方法，通过正则校验 {@code X-Real-IP} 格式。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}；</li>
     *   <li>异常与边界：Mockito 对 {@code getHeader("X-Real-IP")} 顺序打桩 2 次（第 1 次因未命中 {@code trustedProxies} 甚至不会读取请求头，第 2、3 次调用依次消费 {@code "198.51.100.10"} 与 {@code "invalid, value"}）；若断言失败抛出 {@link AssertionError}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：Mockito {@code mock}/{@code when}、JUnit {@code assertEquals}。</li>
     *   <li>下游交互：调用 {@link MiniWechatController#loginSource(HttpServletRequest)} → 读取构造器解析后的 {@code trustedProxies} 不可变集合及 Mock {@code HttpServletRequest}（不触发 {@code MiniWechatService}、{@code MiniPhoneSmsService}、Redis 或数据库表访问）。</li>
     *   <li>返回流向：每次调用返回的来源 IP 字符串直接传入 {@code assertEquals} 核验限流键来源的安全性。</li>
     * </ul></p>
     */
    @Test
    void loginRateLimitTrustsOnlyExplicitProxyPeers()
    {
        var request = mock(HttpServletRequest.class);
        // 其余业务依赖传 null 仅聚焦测试可信反代白名单解析（127.0.0.1 与 IPv6 回环 ::1）
        var controller = new MiniWechatController(null, null, null, null, "127.0.0.1,::1");
        // 按调用顺序依次模拟：非可信直连 IP -> 可信本地反代(有效头) -> 可信本地反代(畸形头)
        when(request.getRemoteAddr()).thenReturn("192.0.2.4", "127.0.0.1", "127.0.0.1");
        // 注意：首次调用 remoteAddr=192.0.2.4 不在白名单内，loginSource 不会调用 getHeader，因此以下两个桩值对应第 2、3 次调用
        when(request.getHeader("X-Real-IP")).thenReturn("198.51.100.10", "invalid, value");
        // 非可信对端禁止采信 X-Real-IP，防止客户端伪造请求头绕过限流
        assertEquals("192.0.2.4", controller.loginSource(request));
        // 仅当对端属于 trustedProxies 且 X-Real-IP 符合 IPv4/IPv6 格式时才采信转发 IP
        assertEquals("198.51.100.10", controller.loginSource(request));
        // 畸形 X-Real-IP（包含逗号、非地址字符）必须拒绝并回退至对端地址，避免污染 Redis 限流 key
        assertEquals("127.0.0.1", controller.loginSource(request));
    }
}