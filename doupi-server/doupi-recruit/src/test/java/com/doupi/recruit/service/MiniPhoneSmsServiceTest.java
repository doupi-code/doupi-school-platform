package com.doupi.recruit.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import com.doupi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 微信小程序关联手机号短信验证码服务单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与微信认证模块）<br>
 * <b>所属分层：</b>单元测试（{@code Service} 层 {@link MiniPhoneSmsService} 的核心逻辑与边界测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 验证 {@link MiniPhoneSmsService} 在发送短信验证码与核销登录过程中的两个关键安全不变量：
 * <ol>
 *   <li>当第三方短信通道（腾讯云 SMS）下发失败时，绝不能向 Redis 写入可用的验证码凭据；</li>
 *   <li>短信核销必须与发起发送时的微信 {@code openId} 绑定作用域，且同一验证码经 Lua 脚本一次性核销成功后即刻失效、不可重放，未能成功核销时绝不签发登录会话。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5（{@link Test}、{@code Assertions}）与 Mockito（Mock 替身与调用次数校验 {@code verify(..., never())}）；</li>
 *   <li>{@link MiniPhoneSmsService}：被测短信验证码发送与登录服务；</li>
 *   <li>{@link MiniWechatService}、{@link TencentLoginSmsSender}、{@link StringRedisTemplate}（均以 Mock 形式隔离外部微信 API、腾讯云 SMS 与 Redis 实例）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 在无真实外部短信供应商及无 Redis 环境下，对小程序短信登录链路的状态原子性与会话隔离边界进行快速回归验证。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器；生产环境对应 {@code MiniWechatController#sendSmsCode}（{@code POST /api/v1/auth/sms/code}）与 {@code MiniWechatController#loginWithSms}（{@code POST /api/v1/auth/sms/login}）。</li>
 *   <li><b>下游依赖：</b>调用被测 {@link MiniPhoneSmsService#sendCode(String, String)} 与 {@link MiniPhoneSmsService#login(String, String, String)}，内部依赖 Mock 化的 {@link MiniWechatService}、{@link TencentLoginSmsSender} 与 {@link StringRedisTemplate}（生产对应微信 {@code jscode2session}、腾讯云 SMS 与 Redis 键 {@code mini:sms:send:*} / {@code mini:sms:code:*}）。</li>
 * </ul></p>
 */
class MiniPhoneSmsServiceTest
{
    /** 测试用合规中国大陆 11 位测试手机号（脱敏占位号码） */
    private static final String PHONE = "13800000000";
    /** 模拟的微信认证与会话签发服务 */
    private final MiniWechatService wechat = mock(MiniWechatService.class);
    /** 模拟的腾讯云登录短信发送器 */
    private final TencentLoginSmsSender sender = mock(TencentLoginSmsSender.class);
    /** 模拟的 Redis 字符串模板 */
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    /** 注入全部 Mock 依赖的被测短信登录服务实例 */
    private final MiniPhoneSmsService sms = new MiniPhoneSmsService(wechat, sender, redis);

    /**
     * 验证短信供应商发送失败时不会向 Redis 写入可用的验证码凭据。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>模拟 Redis {@link ValueOperations#setIfAbsent} 成功抢占 60 秒发送冷却锁，并打桩 {@code wechat.authenticateWechat("wx-code")} 返回 {@code "openid"}；</li>
     *   <li>打桩 {@code sender.send} 抛出 HTTP 503 {@link ServiceException}（模拟腾讯云短信接口调用失败）；</li>
     *   <li>调用 {@link MiniPhoneSmsService#sendCode(String, String)}，断言向上透传 503 {@link ServiceException}；</li>
     *   <li>通过 {@code verify(values, never()).set(...)} 断言验证码从未被写入 Redis。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证外部短信发送异常发生后不会产生“用户未收到短信但 Redis 已存在有效验证码”的不一致状态；注意冷却占位锁已在发信前写入以防失败重试风暴。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试运行器；生产对应 {@code POST /api/v1/auth/sms/code} → {@code MiniWechatController#sendSmsCode} → {@link MiniPhoneSmsService#sendCode(String, String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniPhoneSmsService#sendCode(String, String)}。</li>
     *   <li><b>下游交互：</b>交互 Mock {@link MiniWechatService#authenticateWechat}、Mock {@link TencentLoginSmsSender#send} 与 Mock {@link ValueOperations#setIfAbsent}（验证未调用 {@code ValueOperations#set}）。</li>
     *   <li><b>返回流向：</b>503 {@link ServiceException} 被 {@code assertThrows} 捕获并核验状态码。</li>
     * </ul></p>
     */
    @Test
    void providerFailureDoesNotSaveAUsableCode()
    {
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        // 两次 reserve(...) 调用（wechat openid 维度与 phone 维度）均命中同一 setIfAbsent 桩并返回 true 放行
        when(values.setIfAbsent(anyString(), eq("1"), eq(Duration.ofSeconds(60)))).thenReturn(true);
        when(wechat.authenticateWechat("wx-code")).thenReturn("openid");
        doThrow(new ServiceException("send failed", 503)).when(sender).send(eq(PHONE), anyString(), anyInt());

        assertEquals(503, assertThrows(ServiceException.class, () -> sms.sendCode(PHONE, "wx-code")).getCode());
        // 关键不变量：第三方发信失败后，绝对不允许执行写验证码的 set 操作
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    /**
     * 验证同一手机号必须匹配其微信 openId 作用域下的有效验证码才可登录，且验证码不可重放。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩 {@code wechat.authenticateWechat("wx-code")} 返回 {@code "openid"}，并打桩 {@code redis.execute} 对键 {@code "mini:sms:code:openid:" + PHONE} 连续三次调用依次返回 {@code 0L}（未发送/未匹配）、{@code 1L}（核销成功）、{@code 0L}（核销后已删除）；</li>
     *   <li>打桩 {@code wechat.issueSession("openid", PHONE)} 返回 {@code {"kind": "VISITOR"}}；</li>
     *   <li>连续执行三次 {@link MiniPhoneSmsService#login(String, String, String)}：第 1 次抛出 401、第 2 次成功返回 {@code "VISITOR"} 会话、第 3 次重放再次抛出 401；</li>
     *   <li>通过 {@code verify(wechat).issueSession("openid", PHONE)} 确认整个过程中仅在第 2 次核销通过时签发过一次会话。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证 Lua 脚本返回 {@code 0L}（键缺失、跨微信会话的验证码或已核销作废）时均拒绝签发令牌并抛出 401 {@link ServiceException}，防止验证码跨会话窃用或并发重放。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试运行器；生产对应 {@code POST /api/v1/auth/sms/login} → {@code MiniWechatController#loginWithSms} → {@link MiniPhoneSmsService#login(String, String, String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniPhoneSmsService#login(String, String, String)}。</li>
     *   <li><b>下游交互：</b>交互 Mock {@link MiniWechatService#authenticateWechat}、Mock {@link StringRedisTemplate#execute}（精确匹配包含 {@code openid} 与 {@code PHONE} 的复合键）以及 Mock {@link MiniWechatService#issueSession}（生产对应表 {@code sys_external_identity}、{@code sys_user} 与 Redis 会话令牌）。</li>
     *   <li><b>返回流向：</b>第 2 次调用返回的会话 Map 断言 {@code kind == "VISITOR"}，第 1、3 次抛出 401 异常由 {@code assertThrows} 校验。</li>
     * </ul></p>
     */
    @Test
    void samePhoneCannotIssueASessionWithoutItsWechatScopedCode()
    {
        when(wechat.authenticateWechat("wx-code")).thenReturn("openid");
        // 按顺序模拟：首次无对应 openId 作用域验证码(0L) -> 有效核销(1L) -> 再次重放已删除(0L)
        when(redis.execute(any(), eq(List.of("mini:sms:code:openid:" + PHONE)), eq("012345"))).thenReturn(0L, 1L, 0L);
        when(wechat.issueSession("openid", PHONE)).thenReturn(Map.of("kind", "VISITOR"));

        assertEquals(401, assertThrows(ServiceException.class, () -> sms.login(PHONE, "012345", "wx-code")).getCode());
        assertEquals("VISITOR", sms.login(PHONE, "012345", "wx-code").get("kind"));
        assertEquals(401, assertThrows(ServiceException.class, () -> sms.login(PHONE, "012345", "wx-code")).getCode());
        // Mockito 默认 times(1)：保证失败与重放两次均未触发会话签发
        verify(wechat).issueSession("openid", PHONE);
    }
}
