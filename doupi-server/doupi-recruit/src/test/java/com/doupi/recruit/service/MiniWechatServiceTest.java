package com.doupi.recruit.service;

import java.util.Set;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.framework.web.service.TokenService;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.MiniIdentityMapper.Binding;
import com.doupi.recruit.mapper.MiniIdentityMapper.Command;
import com.doupi.recruit.mapper.MiniIdentityMapper.Identity;
import com.doupi.system.service.ISysUserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 微信小程序身份认证、教职工实名绑定审核与幂等控制单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与微信认证模块）<br>
 * <b>所属分层：</b>单元测试（{@code Service} 层 {@link MiniWechatService} 的核心安全与事务边界测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 使用 Mockito 隔离微信开放平台接口、持久层 Mapper、会话上下文服务、令牌服务与系统用户服务，
 * 全面验证 {@link MiniWechatService} 的安全不变量与状态机正确性，涵盖：
 * <ol>
 *   <li>外部微信凭证或手机号凭证换取失败时（503/401）绝不落库身份、绝不签发会话令牌；</li>
 *   <li>微信核验手机号仅作为联系资料写入会话 {@code verifiedPhone}，绝不凭手机号直接授予教职工权限；</li>
 *   <li>{@code PENDING} 申请中状态仍按 {@code VISITOR} 签发令牌，审核通过后的 {@code VERIFIED} 身份须通过重新登录换发带绑定快照的 {@code STAFF} 令牌，且令牌内不缓存权限集合；</li>
 *   <li>防范数据库大小写不敏感排序规则（collation）碰撞，严格区分大小写精确比对 {@code openId}；</li>
 *   <li>员工绑定审核禁止自审（self-approval）与跨部门越权审批；</li>
 *   <li>撤销旧绑定时校验当前生效绑定编号，防止并发下误伤新替换的生效绑定；</li>
 *   <li>绑定申请命令遵循幂等重放（相同 {@code Idempotency-Key} 与请求体返回原结果）与参数冲突拒绝（409）。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5（{@link Test}、{@code Assertions}）与 Mockito（{@code mock}、{@link ArgumentCaptor}、{@code verify}、{@code verifyNoInteractions}）；</li>
 *   <li>{@link MiniWechatService}：被测微信认证与绑定业务服务；</li>
 *   <li>Mock 依赖：{@link WechatIdentityClient}、{@link MiniIdentityMapper}、{@link MiniSessionService}、{@link TokenService}、{@link ISysUserService}；</li>
 *   <li>领域模型与异常：{@link SysUser}、{@link LoginUser}、{@link Identity}、{@link Binding}、{@link Command}、{@link ServiceException}。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 守护校园办公平台“访客与教职工身份强隔离、禁止自审/越权审批、数据库 collation 碰撞防护、命令幂等重放”等核心认证授权契约。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器；对应生产控制器入口为 {@code MiniWechatController}（{@code POST /api/v1/auth/wechat}、{@code POST /api/v1/auth/wechat/phone}、{@code POST /api/v1/auth/employee-bindings}、{@code POST /api/v1/staff/employee-bindings/{id}/review}、{@code POST /api/v1/staff/employee-bindings/{id}/revoke}）。</li>
 *   <li><b>下游依赖：</b>调用被测 {@link MiniWechatService} 的 {@code login}、{@code loginWithPhone}、{@code apply}、{@code review}、{@code revoke} 方法；所有外部调用均由 Mockito 替身拦截（生产中对应微信官方接口、Redis 会话缓存及 MySQL 表 {@code sys_external_identity}、{@code auth_binding_request}、{@code channel_idempotency}、{@code sys_user}）。</li>
 * </ul></p>
 */
class MiniWechatServiceTest
{
    /** 模拟的微信开放平台接口客户端（jscode2session / getuserphonenumber） */
    private final WechatIdentityClient wechat = mock(WechatIdentityClient.class);
    /** 模拟的微信外部身份、绑定申请与幂等账本 Mapper */
    private final MiniIdentityMapper mapper = mock(MiniIdentityMapper.class);
    /** 模拟的当前请求会话与部门数据范围解析服务 */
    private final MiniSessionService sessions = mock(MiniSessionService.class);
    /** 模拟的 JWT / Redis 令牌签发服务 */
    private final TokenService tokens = mock(TokenService.class);
    /** 模拟的系统员工用户服务 */
    private final ISysUserService users = mock(ISysUserService.class);
    /** 注入全部 Mock 依赖的被测微信业务服务实例 */
    private final MiniWechatService service = new MiniWechatService(wechat, mapper, sessions, tokens, users);

    /**
     * 验证微信临时登录凭证换取失败时不会创建外部身份或签发会话令牌。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩 {@code wechat.exchange("code")} 抛出状态码 503 的 {@link ServiceException}；</li>
     *   <li>调用 {@link MiniWechatService#login(String)}，断言抛出相同 503 {@link ServiceException}；</li>
     *   <li>调用 {@code verifyNoInteractions(mapper, tokens)} 确认既未落库身份也未生成令牌。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证上游微信网关不可用或凭证校验异常时快速失败，不产生孤立的外部身份记录。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/auth/wechat} → {@code MiniWechatController#login} → {@link MiniWechatService#login(String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#login(String)} → {@code authenticateWechat(String)}。</li>
     *   <li><b>下游交互：</b>调用 Mock {@link WechatIdentityClient#exchange(String)}，验证与 {@link MiniIdentityMapper}、{@link TokenService} 零交互。</li>
     *   <li><b>返回流向：</b>503 {@link ServiceException} 被 {@code assertThrows} 捕获核验。</li>
     * </ul></p>
     */
    @Test
    void failedWechatExchangeCannotCreateIdentityOrSession()
    {
        when(wechat.exchange("code")).thenThrow(new ServiceException("unavailable", 503));
        assertEquals(503, assertThrows(ServiceException.class, () -> service.login("code")).getCode());
        verifyNoInteractions(mapper, tokens);
    }

    /**
     * 验证微信手机号凭证换取失败时（即便微信登录凭证成功）也不会创建身份或签发会话。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩 {@code wechat.exchange("wechat-code")} 成功返回 {@code "verified-openid"}，但 {@code wechat.exchangePhone("expired-phone-code")} 抛出 401 {@link ServiceException}；</li>
     *   <li>调用 {@link MiniWechatService#loginWithPhone(String, String)}，断言抛出 401 {@link ServiceException}；</li>
     *   <li>验证 {@code mapper} 与 {@code tokens} 均无任何交互。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证在 Java 参数求值顺序上，若手机号凭证已过期导致 {@code exchangePhone} 失败，整个登录动作中止且不会降级签发无手机号会话。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/auth/wechat/phone} → {@code MiniWechatController#loginWithPhone} → {@link MiniWechatService#loginWithPhone(String, String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#loginWithPhone(String, String)} → {@code authenticateWechat(String)}。</li>
     *   <li><b>下游交互：</b>调用 Mock {@link WechatIdentityClient#exchange} 与 {@link WechatIdentityClient#exchangePhone}，验证未触达 {@link MiniIdentityMapper} 与 {@link TokenService}。</li>
     *   <li><b>返回流向：</b>401 {@link ServiceException} 被 {@code assertThrows} 捕获核验。</li>
     * </ul></p>
     */
    @Test
    void failedPhoneProofCannotCreateIdentityOrSession()
    {
        when(wechat.exchange("wechat-code")).thenReturn("verified-openid");
        when(wechat.exchangePhone("expired-phone-code")).thenThrow(new ServiceException("expired", 401));

        assertEquals(401, assertThrows(ServiceException.class,
                () -> service.loginWithPhone("wechat-code", "expired-phone-code")).getCode());
        verifyNoInteractions(mapper, tokens);
    }

    /**
     * 验证微信核验手机号仅作为联系资料保存，绝不会直接授予教职工身份或权限。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩微信 {@code appId}、{@code openId} 与核验手机号 {@code "13800000000"}，并打桩 {@code mapper.findIdentity} 返回 {@code VISITOR} 状态档案；</li>
     *   <li>调用 {@link MiniWechatService#loginWithPhone(String, String)}，断言返回结果的 {@code kind} 为 {@code "VISITOR"}；</li>
     *   <li>使用 {@link ArgumentCaptor} 捕获传入 {@link TokenService#createToken(LoginUser)} 的 {@link LoginUser}，断言 {@code verifiedPhone} 已记录且 {@code externalBindingId} 为 {@code null}；</li>
     *   <li>验证整个过程与 {@link ISysUserService} 零交互（严禁按手机号反查员工表自动授信）。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证外部访客即便绑定了核验手机号，也必须经过管理后台实名审批才可升级为员工，杜绝手机号撞库或变更带来的越权风险。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/auth/wechat/phone} → {@code MiniWechatController#loginWithPhone} → {@link MiniWechatService#loginWithPhone(String, String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#issueSession(String, String)}。</li>
     *   <li><b>下游交互：</b>调用 Mock {@link WechatIdentityClient}、Mock {@link MiniIdentityMapper#upsertIdentity}/{@code findIdentity}（生产表 {@code sys_external_identity}）、Mock {@link TokenService#createToken}；断言未查询 {@link ISysUserService}（表 {@code sys_user}）。</li>
     *   <li><b>返回流向：</b>断言返回的会话 Map 为 {@code VISITOR} 态及捕获的 {@link LoginUser} 字段。</li>
     * </ul></p>
     */
    @Test
    void verifiedPhoneRemainsContactDataAndCannotGrantStaffPermissions()
    {
        when(wechat.appId()).thenReturn("test-app");
        when(wechat.exchange("wechat-code")).thenReturn("verified-openid");
        when(wechat.exchangePhone("phone-code")).thenReturn("13800000000");
        when(mapper.findIdentity("test-app", "verified-openid"))
                .thenReturn(new Identity(11, null, "VISITOR", null, "test-app", "verified-openid", null));
        when(tokens.createToken(any())).thenReturn("server-token");

        assertEquals("VISITOR", service.loginWithPhone("wechat-code", "phone-code").get("kind"));
        var issued = ArgumentCaptor.forClass(LoginUser.class);
        verify(tokens).createToken(issued.capture());
        assertEquals("13800000000", issued.getValue().getVerifiedPhone());
        // 未核实员工绑定时外部绑定编号必须为 null，且严禁查询 sys_user 按手机号匹配员工
        assertNull(issued.getValue().getExternalBindingId());
        verifyNoInteractions(users);
    }

    /**
     * 验证申请中的 {@code PENDING} 身份仍按访客签发会话，且核实通过后的 {@code VERIFIED} 身份需经重新登录换发员工会话。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩 {@code mapper.findIdentity} 连续两次调用分别返回 {@code PENDING} 身份与 {@code VERIFIED} 身份（关联 {@code staffId=42L}、{@code bindingId=17L}、{@code authVersion=2L}）；</li>
     *   <li>打桩 {@code users.selectUserById(42L)} 返回有效在职员工（{@code status="0"}、{@code delFlag="0"}）；</li>
     *   <li>连续两次调用 {@link MiniWechatService#login(String)}：首次返回 {@code kind="VISITOR"}，二次重新登录后返回 {@code kind="STAFF"}；</li>
     *   <li>捕获两次 {@link LoginUser} 参数，验证首次 {@code userId=0L} 且 {@code externalBindingId=null}，二次携带 {@code externalBindingId=17L}、{@code externalAuthVersion=2L}，且 {@code permissions} 保持为空集合（不在令牌内静态缓存权限）。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证在审批完成前旧状态 {@code PENDING} 不提前放权，且签发的员工令牌不固化权限快照，确保后续撤销绑定或权限变更可实时生效。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/auth/wechat} → {@code MiniWechatController#login} → {@link MiniWechatService#login(String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#issueSession(String, String)}、{@code MiniSessionService.isActive(SysUser)}。</li>
     *   <li><b>下游交互：</b>Mock {@link WechatIdentityClient}、{@link MiniIdentityMapper#findIdentity}（表 {@code sys_external_identity}）、{@link ISysUserService#selectUserById}（表 {@code sys_user}）、{@link TokenService#createToken}。</li>
     *   <li><b>返回流向：</b>两次登录响应 Map 分别断言 {@code VISITOR}/{@code STAFF}，并核验捕获的 {@link LoginUser} 属性。</li>
     * </ul></p>
     */
    @Test
    void pendingIdentityIsIssuedAsVisitorAndVerifiedIdentityRequiresFreshLogin()
    {
        when(wechat.appId()).thenReturn("test-app");
        when(wechat.exchange("code")).thenReturn("verified-openid");
        // 模拟同一微信用户从 PENDING 审批前到审批通过 VERIFIED 后重新登录的两次状态演变
        when(mapper.findIdentity("test-app", "verified-openid"))
                .thenReturn(new Identity(11, null, "PENDING", null, "test-app", "verified-openid", null),
                        new Identity(11, 42L, "VERIFIED", 17L, "test-app", "verified-openid", 2L));
        SysUser staff = new SysUser(42L);
        staff.setStatus("0");
        staff.setDelFlag("0");
        when(users.selectUserById(42L)).thenReturn(staff);
        when(tokens.createToken(org.mockito.ArgumentMatchers.any())).thenReturn("server-token");

        assertEquals("VISITOR", service.login("code").get("kind"));
        assertEquals("STAFF", service.login("code").get("kind"));
        var issued = ArgumentCaptor.forClass(LoginUser.class);
        verify(tokens, org.mockito.Mockito.times(2)).createToken(issued.capture());
        assertEquals(0L, issued.getAllValues().get(0).getUserId());
        assertNull(issued.getAllValues().get(0).getExternalBindingId());
        assertEquals(17L, issued.getValue().getExternalBindingId());
        assertEquals(2L, issued.getValue().getExternalAuthVersion());
        // 令牌快照不缓存静态权限集合，真实权限在每次请求时经 MiniSessionService.current() 实时加载
        assertTrue(issued.getValue().getPermissions().isEmpty());
    }

    /**
     * 验证数据库字符集排序规则（collation）大小写碰撞时不会误以他人身份登录。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩微信接口返回混合大小写 {@code "ExactOpenId"}；</li>
     *   <li>模拟数据库在不区分大小写的排序规则下返回了全小写的 {@code "exactopenid"} 外部身份记录（已绑定 {@code staffId=42L}）；</li>
     *   <li>调用 {@link MiniWechatService#login(String)}，断言服务层精确比对失败并抛出 503 {@link ServiceException}，且未查询用户表也未签发令牌。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>防范 MySQL 默认 {@code _ci} 排序规则将仅大小写不同的 {@code openId} 视作同一行记录从而导致账号串号或越权接管。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/auth/wechat} → {@code MiniWechatController#login} → {@link MiniWechatService#login(String)}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#issueSession(String, String)} 中的 Java 精确字符串比对。</li>
     *   <li><b>下游交互：</b>Mock {@link WechatIdentityClient} 与 {@link MiniIdentityMapper#findIdentity}（表 {@code sys_external_identity}），验证未触达 {@link ISysUserService} 与 {@link TokenService}。</li>
     *   <li><b>返回流向：</b>503 {@link ServiceException} 被 {@code assertThrows} 捕获校验。</li>
     * </ul></p>
     */
    @Test
    void collationCollisionCannotSignInAsTheOtherIdentity()
    {
        when(wechat.appId()).thenReturn("test-app");
        when(wechat.exchange("code")).thenReturn("ExactOpenId");
        // 模拟 MySQL 大小写不敏感 collation 命中另一条仅大小写不同的已绑定记录
        when(mapper.findIdentity("test-app", "ExactOpenId"))
                .thenReturn(new Identity(11, 42L, "VERIFIED", 17L, "test-app", "exactopenid", 0L));
        assertEquals(503, assertThrows(ServiceException.class, () -> service.login("code")).getCode());
        verifyNoInteractions(users, tokens);
    }

    /**
     * 验证审核人员即便拥有审批权限，也不能审批本人发起的绑定或跨出授权部门范围的绑定申请。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>构造拥有 {@code identity:binding:approve} 权限、所属部门为 {@code 5L} 且仅被授权部门 {@code {"5"}} 的审核员 {@code operator(42L)}；</li>
     *   <li>打桩 {@code mapper.selectBinding(9, false)} 两次依次返回：① 申请人同为 {@code 42L} 的自审申请；② 虽为他人 {@code 43L} 但部门为 {@code 6L} 的跨部门申请；</li>
     *   <li>分别调用 {@link MiniWechatService#review(long, Long, String, String, String)}，断言两次均抛出 HTTP 403 {@link ServiceException}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解（被测 {@code review} 方法标注了 {@code @Transactional}）。</p>
     * <p><b>异常与边界处理：</b>验证双重门禁：先核验“不能审批本人（{@code actor.userId() == binding.staffId()}）”，再核验“不能跨出授权部门集合”，均严格返回 403 拒绝。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/staff/employee-bindings/{id}/review} → {@code MiniWechatController#review} → {@link MiniWechatService#review}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#review} → {@code reviewer()}、{@code scopedBinding(long, Reviewer, boolean)}。</li>
     *   <li><b>下游交互：</b>Mock {@link MiniSessionService#current}/{@code principal}/{@code scopeDeptIds} 与 {@link MiniIdentityMapper#selectBinding}（生产表 {@code auth_binding_request} 关联 {@code sys_user}）。</li>
     *   <li><b>返回流向：</b>两次 403 {@link ServiceException} 被 {@code assertThrows} 捕获核验。</li>
     * </ul></p>
     */
    @Test
    void reviewRejectsSelfAndOutOfScopeEvenWithTheApprovalPermission()
    {
        SysUser operator = new SysUser(42L);
        when(sessions.current()).thenReturn(new LoginUser(42L, 5L, operator, Set.of("identity:binding:approve")));
        when(sessions.principal()).thenReturn(new LoginUser(42L, 5L, operator, Set.of()));
        when(sessions.scopeDeptIds(operator, "identity:binding:approve")).thenReturn(Set.of("5"));
        // 第1条：staffId=42 为本人申请（拦截自审）；第2条：deptId=6 超出授权部门 {"5"}（拦截越权跨部门审批）
        when(mapper.selectBinding(9, false))
                .thenReturn(new Binding(9, 11, 42, 5L, "staff", "Staff", "PENDING", "reason", 0),
                            new Binding(9, 11, 43, 6L, "staff", "Staff", "PENDING", "reason", 0));

        assertEquals(403, assertThrows(ServiceException.class,
                () -> service.review(9, 0L, "APPROVE", "ok", "review-key")).getCode());
        assertEquals(403, assertThrows(ServiceException.class,
                () -> service.review(9, 0L, "APPROVE", "ok", "review-key")).getCode());
    }

    /**
     * 验证撤销历史绑定编号时，即使旧快照仍匹配，也不会误撤销后来已生效的新绑定记录。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>模拟管理员 {@code operator(1L)} 执行撤销旧绑定 {@code id=17} 的操作，读取与加锁阶段均返回旧绑定快照（{@code VERIFIED}、{@code version=1}）；</li>
     *   <li>打桩 {@code mapper.lockCurrentBinding(11, 42)} 返回 {@code 18L}（模拟在并发下已有新绑定 {@code 18} 成为当前生效绑定）；</li>
     *   <li>打桩幂等账本 {@code lockCommand}，通过 {@link ArgumentCaptor} 捕获 {@code upsertCommand} 传入的真实摘要哈希以通过前置幂等校验并进入业务闭包；</li>
     *   <li>调用 {@link MiniWechatService#revoke(long, Long, String)}，断言因目标绑定已非当前生效绑定而抛出 409 {@link ServiceException}，且从未调用 {@code mapper.updateIdentity}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解（被测 {@code revoke} 方法标注了 {@code @Transactional}）。</p>
     * <p><b>异常与边界处理：</b>验证在存在并发替换绑定的竞态窗口下，基于 {@code lockCurrentBinding} 二次核对当前生效绑定 ID，杜绝误注销新绑定。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/staff/employee-bindings/{id}/revoke} → {@code MiniWechatController#revoke} → {@link MiniWechatService#revoke}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#revoke} → {@code reviewer()}、{@code scopedBinding}、{@code execute}。</li>
     *   <li><b>下游交互：</b>Mock {@link MiniSessionService} 与 {@link MiniIdentityMapper}（生产表 {@code auth_binding_request}、{@code sys_external_identity}、{@code channel_idempotency}）。</li>
     *   <li><b>返回流向：</b>409 {@link ServiceException} 被 {@code assertThrows} 捕获核验，确认未写入身份状态变更。</li>
     * </ul></p>
     */
    @Test
    void revokeDoesNotAffectReplacementBindingEvenWithAnOlderReadSnapshot()
    {
        SysUser operator = new SysUser(1L);
        var staff = new LoginUser(1L, 5L, operator, Set.of("*:*:*"));
        when(sessions.principal()).thenReturn(staff);
        when(sessions.current()).thenReturn(staff);
        var old = new Binding(17, 11, 42, 5L, "staff", "Staff", "VERIFIED", "reason", 1);
        when(mapper.selectBinding(17, false)).thenReturn(old);
        when(mapper.selectBinding(17, true)).thenReturn(old);
        when(mapper.selectIdentity(11, true))
                .thenReturn(new Identity(11, 42L, "VERIFIED", 17L, "app", "subject", 0L));
        // 关键并发场景：当前生效绑定已更新为 18L，不再是旧快照指向的 17L
        when(mapper.lockCurrentBinding(11, 42)).thenReturn(18L);
        when(mapper.lockCommand("STAFF:1", "BINDING_REVOKE", "revoke-key"))
                .thenAnswer(invocation -> {
                    // 回放前先捕获真实算出的请求体 SHA-256 哈希，使幂等校验放行到业务执行闭包
                    var hash = ArgumentCaptor.forClass(String.class);
                    verify(mapper).upsertCommand(eq("STAFF:1"), eq("BINDING_REVOKE"), eq("revoke-key"), hash.capture());
                    return new Command(1, hash.getValue(), null);
                });

        assertEquals(409, assertThrows(ServiceException.class,
                () -> service.revoke(17, 1L, "revoke-key")).getCode());
        verify(mapper, never()).updateIdentity(anyLong(), any(), anyString(), any());
    }

    /**
     * 验证相同幂等键与请求体重复提交绑定申请时重放已保存结果，而相同幂等键篡改参数时抛出 409 冲突。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩当前会话为未绑定员工的访客态（{@code userId=0L}、外部身份 {@code id=11}）；</li>
     *   <li>打桩 {@code mapper.lockCommand("IDENTITY:11", "BINDING_APPLY", "binding-key")}：第 1 次返回哈希一致且已有序列化结果 JSON 的记录；第 2 次返回不匹配的 {@code "different-hash"}；</li>
     *   <li>第 1 次调用 {@link MiniWechatService#apply(String, String, String)}，断言 {@code result.replayed()} 为 {@code true} 且原样返回 {@code bindingRequestId="19"}；</li>
     *   <li>第 2 次使用相同 {@code "binding-key"} 但变更 {@code username} 为 {@code "staff-other"} 调用 {@code apply}，断言抛出 409 {@link ServiceException}；</li>
     *   <li>确认重放与冲突拦截期间均未再次查询 {@link ISysUserService}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解（被测 {@code apply} 方法标注了 {@code @Transactional}）。</p>
     * <p><b>异常与边界处理：</b>验证网络超时客户端重试场景下的幂等重放能力，以及同一 {@code Idempotency-Key} 被复用于不同请求参数时的强一致性防冲突拦截（409）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/v1/auth/employee-bindings} → {@code MiniWechatController#apply} → {@link MiniWechatService#apply}。</li>
     *   <li><b>内部依赖：</b>{@link MiniWechatService#apply} → {@code execute}（SHA-256 摘要校验与结果反序列化）。</li>
     *   <li><b>下游交互：</b>Mock {@link MiniSessionService} 与 {@link MiniIdentityMapper}（生产表 {@code channel_idempotency}），断言未触达 {@link ISysUserService}。</li>
     *   <li><b>返回流向：</b>首次返回 {@code CommandResult(replayed=true)} 并校验负载，二次捕获 409 {@link ServiceException}。</li>
     * </ul></p>
     */
    @Test
    void repeatedApplicationReturnsSavedResultAndChangedInputConflicts()
    {
        when(sessions.principal()).thenReturn(new LoginUser(0L, 0L, new SysUser(0L), Set.of()));
        when(sessions.externalIdentity()).thenReturn(new Identity(11, null, "PENDING", null, "test-app", "openid", null));
        when(mapper.lockCommand("IDENTITY:11", "BINDING_APPLY", "binding-key"))
                .thenAnswer(invocation -> {
                    // 首次返回同哈希 + 已保存结果 JSON 触发重放；第二次返回不同哈希模拟请求体被修改
                    var hash = ArgumentCaptor.forClass(String.class);
                    verify(mapper).upsertCommand(eq("IDENTITY:11"), eq("BINDING_APPLY"), eq("binding-key"), hash.capture());
                    return new Command(1, hash.getValue(), "{\"bindingRequestId\":\"19\",\"status\":\"PENDING\",\"version\":0}");
                })
                .thenReturn(new Command(1, "different-hash", null));

        var result = service.apply("staff", "School check", "binding-key");
        assertTrue(result.replayed());
        assertEquals("19", result.data().get("bindingRequestId"));
        assertEquals(409, assertThrows(ServiceException.class,
                () -> service.apply("staff-other", "School check", "binding-key")).getCode());
        verifyNoInteractions(users);
    }
}
