package com.doupi.recruit.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.doupi.common.exception.ServiceException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

/**
 * 微信小程序关联手机号短信验证码发送与登录服务。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与微信认证模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 业务服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 为微信小程序端提供基于短信验证码的手机号核验登录能力，作为微信原生手机号一键授权之外的备选/兜底登录通路，核心职责包括：
 * <ol>
 *   <li>结合微信临时登录凭证 {@code wechatCode} 识别当前微信 {@code openId}，避免脱离微信会话单独刷短信；</li>
 *   <li>通过 Redis {@code SETNX} 对微信 {@code openId} 与目标手机号实施 60 秒防重发冷却占位；</li>
 *   <li>生成高随机性 6 位数字验证码并委托腾讯云短信通道下发，随后写入带重试次数前缀的 Redis 键值；</li>
 *   <li>通过 Redis Lua 脚本原子校验验证码并限制单验证码最大错误尝试次数（最多 5 次），核销成功后签发平台会话令牌。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniWechatService}：负责将微信 {@code wechatCode} 换取为 {@code openId}，以及在核销通过后签发 {@code VISITOR}/{@code STAFF} 平台会话；</li>
 *   <li>{@link TencentLoginSmsSender}：封装腾讯云 SMS SDK（{@code sms.tencentcloudapi.com}）完成配置检查与短信模板下发；</li>
 *   <li>{@link StringRedisTemplate} 与 {@link RedisScript}：基于 Redis 存储冷却锁、验证码及原子核销 Lua 脚本；</li>
 *   <li>{@link SecureRandom}：密码学安全随机数生成器，防止验证码可预测；</li>
 *   <li>{@link ServiceException}：业务与限流异常封装（400 参数非法、401 验证失败、429 频控、503 依赖不可用）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 适用于用户在微信小程序端输入大陆手机号接收短信验证码并关联当前微信身份登录校园平台；
 * 登录成功后 {@code verifiedPhone} 会写入服务端 {@code LoginUser} 会话，供后续展示与个人身份关联使用（注意：手机号本身不直接授予教职工权限，员工权限仍须经过实名绑定审批）。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniWechatController#sendSmsCode}（{@code POST /api/v1/auth/sms/code}）→ 调用 {@link #sendCode(String, String)}；</li>
 *       <li>{@code MiniWechatController#loginWithSms}（{@code POST /api/v1/auth/sms/login}）→ 调用 {@link #login(String, String, String)}；</li>
 *       <li>单元测试：{@code com.doupi.recruit.service.MiniPhoneSmsServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniWechatService#authenticateWechat(String)} → {@code WechatIdentityClient#exchange(String)}（微信 {@code jscode2session} 接口）；</li>
 *       <li>{@link TencentLoginSmsSender#requireConfigured()} / {@link TencentLoginSmsSender#send(String, String, int)}（腾讯云 SMS 接口）；</li>
 *       <li>{@link StringRedisTemplate}（Redis 键 {@code mini:sms:send:wechat:{openId}}、{@code mini:sms:send:phone:{phone}}、{@code mini:sms:code:{openId}:{phone}}）；</li>
 *       <li>{@link MiniWechatService#issueSession(String, String)} → {@code MiniIdentityMapper}（{@code sys_external_identity}）、{@code ISysUserService}（{@code sys_user}）、{@code TokenService}（Redis 会话缓存）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class MiniPhoneSmsService
{
    /** 短信验证码有效时长（单位：分钟），同时作为短信模板过期提示参数与 Redis TTL */
    private static final int EXPIRE_MINUTES = 5;
    /** 同一微信或同一手机号再次请求发送验证码的最小间隔（60 秒冷却期） */
    private static final Duration RESEND_DELAY = Duration.ofSeconds(60);
    /** 密码学安全随机数生成器，避免使用普通 Random 导致 6 位验证码序列被预测 */
    private static final SecureRandom RANDOM = new SecureRandom();
    /**
     * 验证码原子核销 Lua 脚本。
     * <p>Redis 中存储的值格式为 {@code "<剩余尝试次数(1位)><6位验证码>"}（例如初始值 {@code "5123456"}）：
     * <ul>
     *   <li>键不存在时返回 {@code 0}；</li>
     *   <li>第 2 位起与输入验证码一致时立即 {@code DEL} 删除键（防止重放）并返回 {@code 1}；</li>
     *   <li>不一致时将首位剩余次数减 1：若 {@code <= 0} 则直接删除作废，否则使用 {@code KEEPTTL} 原过期时间回写剩余次数并返回 {@code 0}。</li>
     * </ul></p>
     */
    private static final RedisScript<Long> VERIFY = RedisScript.of("""
            local value = redis.call('GET', KEYS[1])
            if not value then return 0 end
            if string.sub(value, 2) == ARGV[1] then
                redis.call('DEL', KEYS[1])
                return 1
            end
            local remaining = tonumber(string.sub(value, 1, 1)) - 1
            if remaining <= 0 then
                redis.call('DEL', KEYS[1])
            else
                redis.call('SET', KEYS[1], tostring(remaining) .. string.sub(value, 2), 'KEEPTTL')
            end
            return 0
            """, Long.class);
    /** 微信登录认证与会话签发服务 */
    private final MiniWechatService wechat;
    /** 腾讯云登录短信发送组件 */
    private final TencentLoginSmsSender sender;
    /** Redis 字符串操作模板，用于存储发送冷却锁与验证码 */
    private final StringRedisTemplate redis;

    /**
     * 构造手机短信验证码登录服务实例。
     *
     * <p><b>核心业务逻辑：</b>通过 Spring 构造器注入微信认证服务、腾讯云短信发送器与 Redis 字符串模板。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无 Bean Validation 注解。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器实例化 Bean 或单元测试 {@code MiniPhoneSmsServiceTest} 直接构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持有 {@link MiniWechatService}、{@link TencentLoginSmsSender}、{@link StringRedisTemplate} 引用。</li>
     *   <li>返回流向：将构建好的服务实例注入 {@code MiniWechatController}。</li>
     * </ul></p>
     *
     * @param wechat 微信认证与会话签发服务，不可为 {@code null}
     * @param sender 腾讯云登录短信发送器，不可为 {@code null}
     * @param redis  Redis 字符串模板，不可为 {@code null}
     */
    public MiniPhoneSmsService(MiniWechatService wechat, TencentLoginSmsSender sender, StringRedisTemplate redis)
    {
        this.wechat = wechat;
        this.sender = sender;
        this.redis = redis;
    }

    /**
     * 发送微信登录关联的 6 位手机短信验证码。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验 {@code phone} 符合中国大陆 11 位手机号格式（{@code 1[3-9][0-9]{9}}）；</li>
     *   <li>前置检查腾讯云短信客户端是否已配置就绪（未配置则直接快速失败返回 503，避免白白消耗微信 {@code code} 与限流配额）；</li>
     *   <li>调用 {@link MiniWechatService#authenticateWechat(String)} 将 {@code wechatCode} 换取为微信 {@code openId}；</li>
     *   <li>分别以 {@code mini:sms:send:wechat:{openId}} 与 {@code mini:sms:send:phone:{phone}} 在 Redis 抢占 60 秒防重发冷却锁；</li>
     *   <li>使用 {@link SecureRandom} 生成 6 位前导零补齐的数字验证码，调用腾讯云短信接口下发；</li>
     *   <li>短信下发成功后将 {@code "5" + code} 写入 Redis（绑定 {@code openId + phone}，TTL 5 分钟），允许最多 5 次核验尝试；</li>
     *   <li>返回重发冷却秒数 {@code resendAfter}（60 秒）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及数据库事务（无 {@code @Transactional}）。</li>
     *   <li>权限校验：无注解（公开认证前置接口，依靠微信临时凭证 {@code wechatCode} 绑定会话与上游 IP 限流防护）。</li>
     *   <li>参数校验：无 Bean Validation；方法内调用 {@link #requirePhone(String)} 校验手机号，{@code wechatCode} 长度（1..128）由 {@code MiniWechatService} 校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>手机号为空或格式不符：抛出 400 {@link ServiceException}；</li>
     *   <li>短信通道未配置、腾讯云 SDK 异常或 Redis 返回 {@code null}：抛出 503 {@link ServiceException}；</li>
     *   <li>微信 {@code wechatCode} 无效或为空：由 {@code authenticateWechat} 抛出 400/401 {@link ServiceException}；</li>
     *   <li>60 秒冷却期内重复请求（同一微信或同一手机号）：抛出 429 {@link ServiceException}；</li>
     *   <li>Redis 写入在短信发送成功之后执行，确保发送失败时不会留下无效可验证凭据。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#sendSmsCode}（{@code POST /api/v1/auth/sms/code}）；单元测试 {@code MiniPhoneSmsServiceTest}。</li>
     *   <li>内部依赖：{@link #requirePhone(String)}、{@link #reserve(String)}、{@link #codeKey(String, String)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link MiniWechatService#authenticateWechat(String)} → {@code WechatIdentityClient#exchange(String)}（微信 {@code jscode2session}）；</li>
     *       <li>{@link TencentLoginSmsSender#requireConfigured()} / {@link TencentLoginSmsSender#send(String, String, int)}（腾讯云 SMS API）；</li>
     *       <li>{@link StringRedisTemplate#opsForValue()}（写入 {@code mini:sms:send:wechat:*}、{@code mini:sms:send:phone:*}、{@code mini:sms:code:*}）。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code {"resendAfter": 60L}} 给控制器封装为 {@code ApiV1Response} 下发至小程序前端用于倒计时。</li>
     * </ul></p>
     *
     * @param phone      接收短信验证码的中国大陆 11 位手机号（匹配 {@code 1[3-9][0-9]{9}}）
     * @param wechatCode 微信小程序 {@code wx.login} 返回的临时登录凭证（1..128 个字符）
     * @return 不可变结果 Map，包含 {@code resendAfter}（重发等待秒数，当前固定为 {@code 60L}）
     * @throws ServiceException 手机号格式错误（400）、微信凭证无效（401）、触发 60 秒冷却（429）或短信/Redis 服务不可用（503）
     */
    public Map<String, Object> sendCode(String phone, String wechatCode)
    {
        requirePhone(phone);
        // 先确认短信通道已配置，避免先占用微信 code 或写入冷却锁后才发现无法发信
        sender.requireConfigured();
        String openId = wechat.authenticateWechat(wechatCode);
        // 按微信 openId 与目标手机号双维度占位 60 秒冷却期，同时防范单微信轮询轰炸和多微信集中轰炸同一手机号
        reserve("mini:sms:send:wechat:" + openId);
        reserve("mini:sms:send:phone:" + phone);
        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        sender.send(phone, code, EXPIRE_MINUTES);
        // 前缀 '5' 表示单次验证码最多允许试错 5 次，配合 VERIFY Lua 脚本原子递减并保持原始 TTL
        redis.opsForValue().set(codeKey(openId, phone), "5" + code, Duration.ofMinutes(EXPIRE_MINUTES));
        return Map.of("resendAfter", RESEND_DELAY.toSeconds());
    }

    /**
     * 使用手机短信验证码配合微信凭证完成核销并签发登录会话。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验 {@code phone} 符合大陆手机号规则，并校验 {@code code} 必须为 6 位纯数字；</li>
     *   <li>调用 {@link MiniWechatService#authenticateWechat(String)} 解析微信 {@code openId}，确保短信核销与发起发送时的微信身份一致；</li>
     *   <li>执行 {@link #VERIFY} Lua 脚本原子核销 {@code mini:sms:code:{openId}:{phone}}：校验通过立即删除，失败扣减剩余试错次数并在归零时作废；</li>
     *   <li>核销结果为 {@code 1} 后，委托 {@link MiniWechatService#issueSession(String, String)} 创建/查询外部身份并签发平台登录令牌（附带 {@code verifiedPhone}）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}；内部 {@code issueSession} 通过单条 upsert 与只读查询完成身份初始化。</li>
     *   <li>权限校验：无注解（公开登录入口，由上游控制层按 IP 限流）。</li>
     *   <li>参数校验：无 Bean Validation；手动校验手机号正则、6 位数字验证码正则及微信 {@code wechatCode} 非空长度。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code phone} 非法或 {@code code} 为 {@code null}/非 6 位数字：抛出 400 {@link ServiceException}；</li>
     *   <li>Redis 执行 Lua 脚本返回 {@code null}：抛出 503 {@link ServiceException}（服务暂不可用）；</li>
     *   <li>验证码不存在、已过期、不匹配或超过 5 次错误已自动作废（返回值非 1）：抛出 401 {@link ServiceException}；</li>
     *   <li>并发重放同一验证码：Lua 单线程原子执行保证至多一次请求返回 {@code 1}，其余立即失败返回 401。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#loginWithSms}（{@code POST /api/v1/auth/sms/login}）；单元测试 {@code MiniPhoneSmsServiceTest}。</li>
     *   <li>内部依赖：{@link #requirePhone(String)}、{@link #codeKey(String, String)}、{@link #VERIFY} Lua 脚本。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link MiniWechatService#authenticateWechat(String)} → {@code WechatIdentityClient#exchange(String)}（微信 {@code jscode2session}）；</li>
     *       <li>{@link StringRedisTemplate#execute(RedisScript, List, Object...)}（核销 Redis 键 {@code mini:sms:code:*}）；</li>
     *       <li>{@link MiniWechatService#issueSession(String, String)} → {@code MiniIdentityMapper}（操作表 {@code sys_external_identity}）→ {@code ISysUserService}（表 {@code sys_user}）→ {@code TokenService}（Redis 会话令牌）。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回包含 {@code token}、{@code kind}（{@code STAFF}/{@code VISITOR}）、{@code userId}、{@code identityId} 的会话 Map 给控制器响应前端。</li>
     * </ul></p>
     *
     * @param phone      接收过验证码的 11 位中国大陆手机号
     * @param code       用户输入的 6 位纯数字短信验证码
     * @param wechatCode 微信小程序 {@code wx.login} 返回的临时登录凭证
     * @return 登录会话结果 Map，包含 {@code token}、{@code kind}、{@code userId}、{@code identityId}
     * @throws ServiceException 参数格式错误（400）、验证码错误/过期/微信凭证无效（401）或 Redis/微信身份服务不可用（503）
     */
    public Map<String, Object> login(String phone, String code, String wechatCode)
    {
        requirePhone(phone);
        if (code == null || !code.matches("[0-9]{6}"))
        {
            throw new ServiceException("请输入6位验证码", 400);
        }
        String openId = wechat.authenticateWechat(wechatCode);
        Long verified = redis.execute(VERIFY, List.of(codeKey(openId, phone)), code);
        if (verified == null)
        {
            throw new ServiceException("验证码服务暂不可用", 503);
        }
        if (verified != 1)
        {
            throw new ServiceException("验证码错误或已过期", 401);
        }
        // 将核验通过的手机号写入服务端会话，避免前端通过其他接口伪造手机号
        return wechat.issueSession(openId, phone);
    }

    /**
     * 抢占 Redis 短信发送冷却锁（60 秒窗口内禁止重复发送）。
     *
     * <p><b>核心业务逻辑：</b>调用 {@code setIfAbsent(key, "1", RESEND_DELAY)} 原子写入冷却占位键。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；无 Bean Validation。</p>
     * <p><b>边界与异常处理：</b>
     * Redis 异常或处于事务管线返回 {@code null} 时抛出 503 {@link ServiceException}；若键已存在（{@code false}）说明仍在 60 秒冷却期内，抛出 429 {@link ServiceException}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #sendCode(String, String)}。</li>
     *   <li>内部依赖：常量 {@link #RESEND_DELAY}。</li>
     *   <li>下游交互：{@link StringRedisTemplate#opsForValue()} 执行 Redis {@code SET ... NX EX 60}。</li>
     *   <li>返回流向：正常占位无返回值；冲突或异常时直接中断发送流程。</li>
     * </ul></p>
     *
     * @param key Redis 冷却锁完整键名（如 {@code mini:sms:send:wechat:{openId}} 或 {@code mini:sms:send:phone:{phone}}）
     */
    private void reserve(String key)
    {
        Boolean reserved = redis.opsForValue().setIfAbsent(key, "1", RESEND_DELAY);
        if (reserved == null)
        {
            throw new ServiceException("验证码服务暂不可用", 503);
        }
        if (!reserved)
        {
            throw new ServiceException("验证码请求过于频繁，请稍后重试", 429);
        }
    }

    /**
     * 校验中国大陆 11 位手机号码格式。
     *
     * <p><b>核心业务逻辑：</b>校验入参非空且匹配正则 {@code 1[3-9][0-9]{9}}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；静态参数校验工具方法。</p>
     * <p><b>边界与异常处理：</b>入参为 {@code null}、含空白或非 11 位号段时抛出 400 {@link ServiceException}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #sendCode(String, String)}、{@link #login(String, String, String)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：校验通过正常返回，不通过直接抛出 {@link ServiceException}。</li>
     * </ul></p>
     *
     * @param phone 待校验的手机号字符串
     */
    private static void requirePhone(String phone)
    {
        if (phone == null || !phone.matches("1[3-9][0-9]{9}"))
        {
            throw new ServiceException("请输入正确的手机号", 400);
        }
    }

    /**
     * 构造绑定微信 {@code openId} 与手机号 {@code phone} 的 Redis 验证码存储键。
     *
     * <p><b>核心业务逻辑：</b>拼接前缀 {@code "mini:sms:code:"}、{@code openId}、冒号与 {@code phone}，将验证码作用域隔离到具体微信用户与具体手机号组合。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；无校验注解。</p>
     * <p><b>边界与异常处理：</b>纯字符串拼接，依赖调用方保证 {@code openId} 与 {@code phone} 已通过前置校验且非空。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #sendCode(String, String)}、{@link #login(String, String, String)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：生成键名供 Redis {@code SET} 与 Lua 脚本 {@code GET}/{@code DEL} 使用。</li>
     *   <li>返回流向：返回格式为 {@code mini:sms:code:<openId>:<phone>} 的键名字符串。</li>
     * </ul></p>
     *
     * @param openId 微信用户唯一标识
     * @param phone  11 位中国大陆手机号
     * @return Redis 验证码键名
     */
    private static String codeKey(String openId, String phone)
    {
        return "mini:sms:code:" + openId + ':' + phone;
    }
}
