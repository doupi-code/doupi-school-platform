package com.doupi.recruit.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import com.alibaba.fastjson2.JSON;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.framework.web.service.TokenService;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.MiniIdentityMapper.Binding;
import com.doupi.recruit.mapper.MiniIdentityMapper.Identity;
import com.doupi.system.service.ISysUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 微信小程序身份认证、会话签发及教职工实名绑定全流程服务。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与统一认证会话模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 核心业务服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 承担微信小程序端用户身份建档与管理后台教职工绑定审核全生命周期业务逻辑，核心职责包括：
 * <ol>
 *   <li>微信凭证登录与手机号核验登录（{@link #login(String)}、{@link #loginWithPhone(String, String)}），配合 {@link MiniPhoneSmsService} 共享 {@link #authenticateWechat(String)} 与 {@link #issueSession(String, String)} 底座能力；</li>
 *   <li>区分“访客态（{@code VISITOR}，{@code userId=0}）”与“已核实教职工态（{@code STAFF}）”签发平台令牌，仅记录身份与版本边界而不缓存长期权限或密码；</li>
 *   <li>访客提交教职工实名绑定申请（{@link #apply(String, String, String)}），校验账号存在性与启用状态并写入待审核队列；</li>
 *   <li>管理后台审核员按部门数据范围游标分页查看审核/生效队列（{@link #queue(Long)}）、执行审批通过或驳回（{@link #review(long, Long, String, String, String)}）及撤销已生效绑定（{@link #revoke(long, Long, String)}）；</li>
 *   <li>通过 {@link #execute(String, String, String, List, int, Supplier)} 为所有状态变更命令提供基于 SHA-256 载荷摘要与数据库行锁的幂等控制。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link WechatIdentityClient}：调用微信官方 {@code jscode2session} 与 {@code getuserphonenumber} 接口换取 {@code openId} 与大陆手机号；</li>
 *   <li>{@link MiniIdentityMapper}：读写外部身份表 {@code sys_external_identity}、绑定申请表 {@code auth_binding_request}、幂等命令表 {@code channel_idempotency} 及锁定校验 {@code sys_user}；</li>
 *   <li>{@link MiniSessionService}：提取当前认证主体、核验外部身份实时一致性、判定员工账号激活状态及计算授权部门范围；</li>
 *   <li>{@link TokenService}：基于 {@link LoginUser} 生成并写入 Redis 会话令牌；</li>
 *   <li>{@link ISysUserService}：按员工 ID 或账号名查询系统用户信息；</li>
 *   <li>Fastjson2（{@link JSON}）、JDK {@link MessageDigest}（SHA-256）与 Spring {@link Transactional} 事务管理。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为校园办公平台小程序端身份认证及“访客绑定教职工”安全工作流的核心引擎，严格遵循“先微信实名建档、后后台第三方跨人审核、撤销即时失效、不可仅凭手机号赋权”的安全准则。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniWechatController}：调用 {@link #login(String)}（{@code POST /api/v1/auth/wechat}）、{@link #loginWithPhone(String, String)}（{@code POST /api/v1/auth/wechat/phone}）、{@link #apply(String, String, String)}（{@code POST /api/v1/auth/employee-bindings}）、{@link #queue(Long)}（{@code GET /api/v1/staff/employee-bindings}）、{@link #review(long, Long, String, String, String)}（{@code POST /api/v1/staff/employee-bindings/{id}/review}）、{@link #revoke(long, Long, String)}（{@code POST /api/v1/staff/employee-bindings/{id}/revoke}）；</li>
 *       <li>{@code MiniPhoneSmsService}：调用包级方法 {@link #authenticateWechat(String)}（短信发送与登录前换取 {@code openId}）与 {@link #issueSession(String, String)}（短信核销通过后签发平台会话）；</li>
 *       <li>单元测试：{@code MiniWechatServiceTest}、{@code MiniPhoneSmsServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link WechatIdentityClient}（微信开放平台 HTTPS API）；</li>
 *       <li>{@link MiniIdentityMapper} → {@code MiniIdentityMapper.xml}（MySQL 表 {@code sys_external_identity}、{@code auth_binding_request}、{@code channel_idempotency}、{@code sys_user}）；</li>
 *       <li>{@link MiniSessionService}（Spring Security 上下文与部门数据范围查询）；</li>
 *       <li>{@link ISysUserService}（表 {@code sys_user}）与 {@link TokenService}（Redis 会话令牌缓存）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class MiniWechatService
{
    /** 管理后台审核/撤销教职工微信绑定关系所需的功能权限标识 */
    private static final String APPROVE = "identity:binding:approve";
    /** 微信身份与手机号官方 API 客户端 */
    private final WechatIdentityClient wechat;
    /** 外部身份、绑定申请与通道幂等数据访问 Mapper */
    private final MiniIdentityMapper mapper;
    /** 实时会话解析与部门数据范围计算服务 */
    private final MiniSessionService sessions;
    /** JWT/Redis 登录令牌签发服务 */
    private final TokenService tokens;
    /** 系统员工用户查询服务 */
    private final ISysUserService users;

    /**
     * 构造微信小程序身份与绑定业务服务实例。
     *
     * <p><b>核心业务逻辑：</b>通过 Spring 构造器注入微信客户端、身份 Mapper、会话服务、令牌服务及系统用户服务。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无 Bean Validation 注解。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器装配或单元测试 {@code MiniWechatServiceTest} / {@code MiniPhoneSmsServiceTest} 直接构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：保存 5 个核心协作组件的不可变引用。</li>
     *   <li>返回流向：注入 {@code MiniWechatController} 与 {@code MiniPhoneSmsService}。</li>
     * </ul></p>
     *
     * @param wechat   微信身份换取客户端，不可为 {@code null}
     * @param mapper   外部身份与幂等 Mapper，不可为 {@code null}
     * @param sessions 实时会话解析服务，不可为 {@code null}
     * @param tokens   登录令牌签发服务，不可为 {@code null}
     * @param users    系统用户查询服务，不可为 {@code null}
     */
    public MiniWechatService(WechatIdentityClient wechat, MiniIdentityMapper mapper, MiniSessionService sessions,
            TokenService tokens, ISysUserService users)
    {
        this.wechat = wechat;
        this.mapper = mapper;
        this.sessions = sessions;
        this.tokens = tokens;
        this.users = users;
    }

    /**
     * 微信小程序登录（仅使用 {@code wx.login} 临时凭证换取平台会话令牌）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #authenticateWechat(String)} 校验 {@code code} 长度并向微信换取 {@code openId}；</li>
     *   <li>调用 {@link #issueSession(String, String)} 建档/查询外部身份并签发 {@code STAFF} 或 {@code VISITOR} 会话（{@code verifiedPhone} 为 {@code null}）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（内部仅含单语句幂等建档与只读查询）。</li>
     *   <li>权限校验：无注解（公开登录入口，由上游 Controller 按 IP 限流）。</li>
     *   <li>参数校验：通过 {@link #text(String, int, int, String)} 校验 {@code code} 去空白后长度在 1~128 字符。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code code} 为空或超长抛出 400；微信凭证失效抛出 401；微信限频抛出 429；微信/数据库不可用抛出 503。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#login}（{@code POST /api/v1/auth/wechat}）；{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #authenticateWechat(String)}、{@link #issueSession(String, String)}。</li>
     *   <li>下游交互：微信 {@code jscode2session} 接口 → {@code MiniIdentityMapper#upsertIdentity}/{@code findIdentity}（表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}）→ {@code ISysUserService#selectUserById} → {@code TokenService#createToken}（Redis）。</li>
     *   <li>返回流向：返回包含 {@code token}、{@code kind}、{@code userId}、{@code identityId} 的结果 Map 给控制器。</li>
     * </ul></p>
     *
     * @param code 微信小程序 {@code wx.login} 返回的临时登录凭证（1~128 字符）
     * @return 登录会话结果 Map（含 {@code token}、{@code kind}、{@code userId}、{@code identityId}）
     * @throws ServiceException 参数非法（400）、凭证失效（401）、微信限频（429）或服务不可用（503）
     */
    public Map<String, Object> login(String code)
    {
        return issueSession(authenticateWechat(code), null);
    }

    /**
     * 微信小程序登录并同步换取微信授权的中国大陆手机号。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>通过 {@link #text(String, int, int, String)} 校验并去除 {@code phoneCode} 首尾空白；</li>
     *   <li>调用 {@link #authenticateWechat(String)} 换取微信 {@code openId}；</li>
     *   <li>调用 {@link WechatIdentityClient#exchangePhone(String)} 换取带官方 {@code appId} 水印校验的 11 位中国大陆手机号；</li>
     *   <li>调用 {@link #issueSession(String, String)} 签发携带 {@code verifiedPhone} 的平台会话令牌。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无 {@code @Transactional}。</li>
     *   <li>权限校验：无注解（公开登录入口，由上游 Controller 按 IP 限流）。</li>
     *   <li>参数校验：校验 {@code code} 与 {@code phoneCode} 均为 1~128 字符；{@code WechatIdentityClient} 额外校验国家码 {@code 86} 与大陆号段。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 任一凭证失效抛出 401；非中国大陆手机号抛出 400；微信服务端返回异常抛出 503。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#loginWithPhone}（{@code POST /api/v1/auth/wechat/phone}）；{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #text(String, int, int, String)}、{@link #authenticateWechat(String)}、{@link #issueSession(String, String)}。</li>
     *   <li>下游交互：微信 {@code jscode2session}、{@code stable_token} 与 {@code getuserphonenumber} 接口 → {@code MiniIdentityMapper}（{@code sys_external_identity}）→ {@code ISysUserService}（{@code sys_user}）→ {@code TokenService}（Redis）。</li>
     *   <li>返回流向：返回包含 {@code token}、{@code kind}、{@code userId}、{@code identityId} 的会话 Map 给控制器。</li>
     * </ul></p>
     *
     * @param code      微信小程序 {@code wx.login} 返回的临时登录凭证（1~128 字符）
     * @param phoneCode 微信手机号快速验证组件返回的动态授权凭证（1~128 字符）
     * @return 登录会话结果 Map（含 {@code token}、{@code kind}、{@code userId}、{@code identityId}）
     * @throws ServiceException 参数或非大陆手机号（400）、凭证失效（401）、微信限频（429）或服务不可用（503）
     */
    public Map<String, Object> loginWithPhone(String code, String phoneCode)
    {
        String proof = text(phoneCode, 1, 128, "微信手机号凭证");
        return issueSession(authenticateWechat(code), wechat.exchangePhone(proof));
    }

    /**
     * 校验微信临时登录凭证并换取当前小程序下的用户 {@code openId}（包级共享能力）。
     *
     * <p><b>核心业务逻辑：</b>先通过 {@link #text(String, int, int, String)} 对 {@code code} 执行 trim 及 1~128 字符校验，再调用 {@link WechatIdentityClient#exchange(String)} 请求微信接口解析 {@code openId}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；手动校验 {@code code} 非空及长度上限 128。</p>
     * <p><b>边界与异常处理：</b>{@code code} 空白或超长抛出 400；微信凭证过期（40029/40163）抛出 401；微信频控（45011）抛出 429；网络或配置缺失抛出 503。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #login(String)}、{@link #loginWithPhone(String, String)}、{@code MiniPhoneSmsService#sendCode(String, String)}、{@code MiniPhoneSmsService#login(String, String, String)}。</li>
     *   <li>内部依赖：{@link #text(String, int, int, String)}。</li>
     *   <li>下游交互：{@link WechatIdentityClient#exchange(String)}（HTTPS GET 微信 {@code jscode2session} 接口）。</li>
     *   <li>返回流向：返回非空微信 {@code openId} 字符串供会话签发或短信键隔离使用。</li>
     * </ul></p>
     *
     * @param code 微信小程序临时登录凭证
     * @return 微信用户唯一标识 {@code openId}
     */
    String authenticateWechat(String code)
    {
        return wechat.exchange(text(code, 1, 128, "微信登录凭证"));
    }

    /**
     * 根据微信 {@code openId} 建档/识别外部身份并签发平台 {@link LoginUser} 会话令牌（包级共享能力）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>从 {@link WechatIdentityClient#appId()} 获取当前小程序 {@code appId}，调用 {@link MiniIdentityMapper#upsertIdentity(String, String)} 幂等建档（首次登录默认建为 {@code VISITOR}）；</li>
     *   <li>调用 {@link MiniIdentityMapper#findIdentity(String, String)} 查回外部身份及关联的生效 {@code bindingId}、员工 {@code authVersion}，若记录缺失或 {@code appId}/{@code openId} 不一致则抛出 503；</li>
     *   <li>仅当外部身份状态为 {@code VERIFIED} 且 {@code staffId}、{@code bindingId}、{@code authVersion} 均非空时，查询 {@link ISysUserService#selectUserById(Long)} 并通过 {@link MiniSessionService#isActive(SysUser)} 校验员工激活状态；</li>
     *   <li>若员工活跃则签发 {@code STAFF} 会话（写入员工 {@code userId}、{@code deptId} 及绑定版本元数据），否则一律降级签发 {@code VISITOR} 会话（{@code userId=0}、{@code deptId=0}、用户名 {@code "wechat-visitor"}）；</li>
     *   <li>构造仅含身份与边界元数据的 {@link LoginUser}（权限集传空集合 {@code Set.of()}，由每次请求经 {@code MiniSessionService#current()} 实时回表推导）并调用 {@link TokenService#createToken(LoginUser)} 返回令牌。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无 {@code @Transactional}；依赖 {@code upsertIdentity} 单句幂等性。</li>
     *   <li>权限校验：仅当数据库绑定关系为 {@code VERIFIED} 且目标员工未停用未删除时签发 {@code STAFF} 令牌，否则严格降级为 {@code VISITOR}；令牌本身不缓存任何角色权限。</li>
     *   <li>参数校验：假定 {@code openId} 已由 {@link #authenticateWechat(String)} 成功换取；{@code verifiedPhone} 可为 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code upsertIdentity} 后 {@code findIdentity} 仍为 {@code null} 或主标识不匹配，拒绝签发并抛出 503 {@link ServiceException}；</li>
     *   <li>若员工绑定存在但账号已在后台停用或软删除，{@code verified} 为 {@code false}，自动按 {@code VISITOR} 签发防止失效员工继续持员工态登录；</li>
     *   <li>返回字段 {@code userId} 与 {@code identityId} 统一转为十进制字符串，遵守 BIGINT 转字符串规范。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #login(String)}、{@link #loginWithPhone(String, String)}、{@code MiniPhoneSmsService#login(String, String, String)}、{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}、{@link MiniSessionService#isActive(SysUser)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link MiniIdentityMapper#upsertIdentity(String, String)} / {@link MiniIdentityMapper#findIdentity(String, String)} → 表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}；</li>
     *       <li>{@link ISysUserService#selectUserById(Long)} → 表 {@code sys_user}；</li>
     *       <li>{@link TokenService#createToken(LoginUser)} → Redis 登录会话缓存。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回包含 {@code token}、{@code kind}、{@code userId}、{@code identityId} 的不可变 Map 给登录接口。</li>
     * </ul></p>
     *
     * @param openId        微信用户在当前小程序下的唯一 {@code openId}
     * @param verifiedPhone 经微信手机号授权或短信验证码核验通过的大陆手机号；仅普通微信登录时为 {@code null}
     * @return 不可变登录结果 Map，包含 {@code token}（会话令牌）、{@code kind}（{@code "STAFF"} 或 {@code "VISITOR"}）、{@code userId}（字符串）、{@code identityId}（字符串）
     */
    Map<String, Object> issueSession(String openId, String verifiedPhone)
    {
        String appId = wechat.appId();
        mapper.upsertIdentity(appId, openId);
        Identity identity = mapper.findIdentity(appId, openId);
        if (identity == null || !appId.equals(identity.appId()) || !openId.equals(identity.subjectId()))
        {
            throw problem(503, "微信身份暂不可用");
        }
        // 只有外部身份为 VERIFIED 且关联绑定单号与员工认证版本均完整时，才尝试加载员工档案
        SysUser staff = "VERIFIED".equals(identity.status()) && identity.staffId() != null
                && identity.bindingId() != null && identity.authVersion() != null
                ? users.selectUserById(identity.staffId()) : null;
        boolean verified = MiniSessionService.isActive(staff);
        long userId = verified ? staff.getUserId() : 0L;
        Long deptId = verified ? staff.getDeptId() : Long.valueOf(0);
        // The session stores the issued role boundary, never a cached grant or school password.
        // 令牌快照仅保留身份标识与绑定/认证版本号边界，具体权限在每次请求时通过 MiniSessionService 实时查库推导
        SysUser snapshot = new SysUser(userId);
        snapshot.setUserName(verified ? staff.getUserName() : "wechat-visitor");
        LoginUser login = new LoginUser(userId, deptId, snapshot, Set.of());
        login.setExternalIdentityId(identity.id());
        login.setExternalBindingId(verified ? identity.bindingId() : null);
        login.setExternalAuthVersion(verified ? identity.authVersion() : null);
        login.setVerifiedPhone(verifiedPhone);
        return Map.of("token", tokens.createToken(login), "kind", verified ? "STAFF" : "VISITOR",
                "userId", Long.toString(userId), "identityId", Long.toString(identity.id()));
    }

    /**
     * 微信小程序访客提交教职工实名绑定申请（支持幂等重放）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>从 {@link MiniSessionService#principal()} 与 {@link MiniSessionService#externalIdentity()} 获取当前已认证的微信访客会话与实时外部身份；</li>
     *   <li>若未携带微信外部身份（含纯后台账号登录）或会话已失效，按场景抛出 401 或 403；</li>
     *   <li>若当前令牌已绑定员工（{@code userId != 0}），抛出 409 禁止重复申请；</li>
     *   <li>清洗并校验 {@code username}（1~30 字符）与 {@code reason}（5~300 字符）；</li>
     *   <li>委托 {@link #execute} 以 {@code "IDENTITY:" + actor.id()} 与 {@code "BINDING_APPLY"} 写入幂等占位并加行锁；</li>
     *   <li>进入原子业务闭包：加锁复查外部身份状态必须为 {@code VISITOR} 或 {@code REVOKED}，查询目标学校账号 {@code users.selectUserByUserName(account)} 并校验激活状态；</li>
     *   <li>插入 {@code PENDING} 绑定申请单、将外部身份置为 {@code PENDING}，回查待审记录并返回（HTTP 201）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保证幂等锁、外部身份行锁、申请单插入与状态流转原子提交。</li>
     *   <li>权限校验：仅允许已登录且当前处于 {@code userId == 0} 访客态的微信外部身份发起申请；禁止纯后台账号或已绑定员工令牌调用。</li>
     *   <li>参数校验：校验 {@code username}（1~30 字符）、{@code reason}（5~300 字符）及请求头 {@code key} 幂等键格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未登录或微信外部身份已失效抛出 401；非微信登录主体（{@code login != null && login.getExternalIdentityId() == null}）抛出 403；</li>
     *   <li>已绑定员工或已有 {@code PENDING}/{@code VERIFIED} 申请、或同幂等键不同参数重放均抛出 409；</li>
     *   <li>目标学校账号不存在、已停用或已软删除抛出 404。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#apply}（{@code POST /api/v1/auth/employee-bindings}）；{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #text(String, int, int, String)}、{@link #execute(String, String, String, List, int, Supplier)}、{@link #bindingResult(Binding, String, long, boolean)}、{@link #problem(int, String)}、{@link MiniSessionService#isActive(SysUser)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link MiniSessionService#principal()} / {@link MiniSessionService#externalIdentity()}；</li>
     *       <li>{@link ISysUserService#selectUserByUserName(String)} → 表 {@code sys_user}；</li>
     *       <li>{@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}/{@code selectIdentity}/{@code insertBinding}/{@code updateIdentity}/{@code selectPendingBinding}/{@code finishCommand} → 表 {@code channel_idempotency}、{@code sys_external_identity}、{@code auth_binding_request}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@link CommandResult}（{@code status=201}）给控制器，响应访客当前申请单 ID 与 {@code PENDING} 状态。</li>
     * </ul></p>
     *
     * @param username 待绑定的学校后台登录账号（1~30 字符）
     * @param reason   申请人提交的实名核实说明（5~300 字符）
     * @param key      请求头 {@code Idempotency-Key}（8~64 位合法字符）
     * @return 绑定申请提交命令结果 {@link CommandResult}
     * @throws ServiceException 未登录（401）、非微信身份（403）、目标账号不可用（404）、状态冲突或幂等冲突（409）、参数无效（400）
     */
    @Transactional
    public CommandResult apply(String username, String reason, String key)
    {
        LoginUser login = sessions.principal();
        Identity actor = sessions.externalIdentity();
        if (login == null || actor == null)
        {
            // 已登录但无 externalIdentityId 说明是纯后台账号直接调访客接口，返回 403；其余未登录或外部身份失效返回 401
            throw problem(login == null || login.getExternalIdentityId() != null ? 401 : 403, "请先使用微信登录");
        }
        if (!Long.valueOf(0).equals(login.getUserId()))
        {
            throw problem(409, "当前微信身份已绑定员工");
        }
        String account = text(username, 1, 30, "学校账号");
        String evidence = text(reason, 5, 300, "核实说明");
        return execute("IDENTITY:" + actor.id(), "BINDING_APPLY", key, List.of(account, evidence), 201, () -> {
            // 加行锁后复核状态，防止并发重复提交多条 PENDING 申请
            Identity identity = mapper.selectIdentity(actor.id(), true);
            if (identity == null || !Set.of("VISITOR", "REVOKED").contains(identity.status()))
            {
                throw problem(409, "当前微信身份已有待核实或已通过的申请");
            }
            SysUser target = users.selectUserByUserName(account);
            if (!MiniSessionService.isActive(target))
            {
                throw problem(404, "未找到可绑定的学校账号");
            }
            mapper.insertBinding(identity.id(), target.getUserId(), evidence);
            mapper.updateIdentity(identity.id(), null, "PENDING", null);
            Binding binding = mapper.selectPendingBinding(identity.id());
            return bindingResult(binding, "PENDING", binding.version(), false);
        });
    }

    /**
     * 管理后台按部门权限范围游标分页查询员工微信绑定审核与生效队列。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #reviewer()} 验证调用方为管理后台登录员工且拥有审核权限，并解析其部门数据范围；</li>
     *   <li>计算降序游标 {@code cursor}（{@code before == null} 时取 {@link Long#MAX_VALUE}），若 {@code cursor <= 0} 抛出 400；</li>
     *   <li>调用 {@link MiniIdentityMapper#selectQueue(boolean, Set, long)} 拉取至多 100 条待核实（{@code PENDING}）及当前生效（{@code VERIFIED}）绑定记录；</li>
     *   <li>将记录投影为前端展示视图（{@code bindingRequestId} 转为字符串，追加 {@code self} 标识是否为审核员本人账号），满 100 条时取第 100 条 ID 作为 {@code nextBefore}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读游标分页查询）。</li>
     *   <li>权限校验：通过 {@link #reviewer()} 校验后台登录态（拒绝小程序微信身份令牌）及 {@code identity:binding:approve} 权限，并按部门范围过滤。</li>
     *   <li>参数校验：校验 {@code before} 为正数（允许为 {@code null}）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code before <= 0} 抛出 400；微信端会话或无权限账号抛出 401/403；</li>
     *   <li>非管理员且授权部门为空时 Mapper 兜底返回空列表 {@code []}；{@code nickname} 为空时转为空字符串避免 {@code Map.of} 空指针。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#queue(Long)}（{@code GET /api/v1/staff/employee-bindings}）；{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #reviewer()}、{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniSessionService#principal}/{@code current}/{@code scopeDeptIds} → {@link MiniIdentityMapper#selectQueue}（表 {@code auth_binding_request}、{@code sys_user}、{@code sys_external_identity}）。</li>
     *   <li>返回流向：返回包含 {@code items} 与 {@code nextBefore} 的 Map 给控制器响应后台列表页。</li>
     * </ul></p>
     *
     * @param before 可选分页游标（上一页最后一条记录的 {@code bindingRequestId}），传 {@code null} 查询最新一页
     * @return 分页结果 Map（含 {@code items} 列表与 {@code nextBefore} 游标字符串）
     * @throws ServiceException 分页游标非法（400）、未登录后台（401）、无审核权限或小程序会话越权调用（403）
     */
    public Map<String, Object> queue(Long before)
    {
        Reviewer actor = reviewer();
        long cursor = before == null ? Long.MAX_VALUE : before;
        if (cursor <= 0)
        {
            throw problem(400, "分页标识无效");
        }
        List<Binding> bindings = mapper.selectQueue(actor.all(), actor.departments(), cursor);
        List<Map<String, Object>> rows = bindings.stream().map(binding -> Map.<String, Object>of(
                "bindingRequestId", Long.toString(binding.id()),
                "username", binding.username(), "nickname", Objects.toString(binding.nickname(), ""),
                "status", binding.status(), "reason", binding.reason(), "version", binding.version(),
                // 标记该申请的目标员工是否为当前审核员本人，便于前端禁用自审按钮
                "self", actor.userId() == binding.staffId())).toList();
        // 查询 SQL LIMIT 100，刚好满页说明可能存在下一页，以最后一条主键作为下页游标
        String nextBefore = bindings.size() == 100 ? Long.toString(bindings.get(99).id()) : "";
        return Map.of("items", rows, "nextBefore", nextBefore);
    }

    /**
     * 管理后台审核教职工微信绑定申请（通过或驳回，支持乐观锁与幂等重放）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #reviewer()} 验证后台审核员身份、权限及部门范围；</li>
     *   <li>校验 {@code decision}（仅允许 {@code "APPROVE"} 或 {@code "REJECT"}）、{@code remark}（1~300 字符）及 {@code expectedVersion}（非负）；</li>
     *   <li>无锁调用 {@link #scopedBinding(long, Reviewer, boolean)} 进行存在性、非本人申请及部门范围前置校验；</li>
     *   <li>调用 {@link #execute} 以 {@code "STAFF:" + actor.userId()} 与 {@code "BINDING_APPROVE"} 进入幂等临界区；</li>
     *   <li>在闭包内分别悲观锁定外部身份与绑定申请行，核对两者状态均为 {@code PENDING} 且乐观锁 {@code version == locked.version}；</li>
     *   <li>若结论为 {@code APPROVE}，额外悲观锁定并校验目标员工 {@code sys_user} 仍处于激活状态（{@link MiniIdentityMapper#lockActiveStaff(long)}）；</li>
     *   <li>更新绑定申请状态（{@code VERIFIED}/{@code REJECTED}）并递增版本，同步更新外部身份绑定关系（通过绑定 {@code staffId} 并置 {@code VERIFIED}，驳回重置为 {@code VISITOR}），返回 {@code version + 1} 与 {@code loginAgainRequired=approved}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保障幂等命令表、外部身份行锁、绑定申请行锁及员工状态锁定在同一事务内提交。</li>
     *   <li>权限校验：校验后台登录态、{@code identity:binding:approve} 权限、部门数据范围，且严格禁止审核本人账号的绑定申请（403）。</li>
     *   <li>参数校验：校验 {@code id > 0}、{@code decision} 枚举、{@code remark} 长度（1~300）、{@code expectedVersion >= 0} 及 {@code Idempotency-Key} 格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>注意锁定顺序：闭包内先 {@code selectIdentity(..., true)} 再 {@code selectBinding(..., true)}，统一加锁序防止死锁；</li>
     *   <li>并发审批导致状态非 {@code PENDING}、版本号不匹配或目标员工恰好被停用时均抛出 409；</li>
     *   <li>通过审批后返回 {@code loginAgainRequired=true}，提示已持旧访客令牌的微信端重新登录以换取 {@code STAFF} 会话。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#review}（{@code POST /api/v1/staff/employee-bindings/{id}/review}）；{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #reviewer()}、{@link #text(String, int, int, String)}、{@link #requireVersion(Long)}、{@link #scopedBinding(long, Reviewer, boolean)}、{@link #execute}、{@link #bindingResult}、{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}/{@code selectBinding}/{@code selectIdentity}/{@code lockActiveStaff}/{@code reviewBinding}/{@code updateIdentity}/{@code finishCommand}（表 {@code channel_idempotency}、{@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}）。</li>
     *   <li>返回流向：返回 {@link CommandResult}（{@code status=200}）给控制器响应前端。</li>
     * </ul></p>
     *
     * @param id              绑定申请主键 {@code binding_request_id}
     * @param expectedVersion 前端持有的申请单乐观锁版本号
     * @param decision        审核结论（{@code "APPROVE"} 或 {@code "REJECT"}）
     * @param remark          审核备注说明（1~300 字符）
     * @param key             请求头 {@code Idempotency-Key}（8~64 位合法字符）
     * @return 审核命令执行结果 {@link CommandResult}
     * @throws ServiceException 参数非法（400）、未登录（401）、越权或自审（403）、申请不存在（404）、状态/版本/员工停用/幂等冲突（409）
     */
    @Transactional
    public CommandResult review(long id, Long expectedVersion, String decision, String remark, String key)
    {
        Reviewer actor = reviewer();
        String verdict = text(decision, 6, 7, "核实结论");
        if (!Set.of("APPROVE", "REJECT").contains(verdict))
        {
            throw problem(400, "核实结论无效");
        }
        String evidence = text(remark, 1, 300, "核实备注");
        long version = requireVersion(expectedVersion);
        Binding target = scopedBinding(id, actor, false);
        return execute("STAFF:" + actor.userId(), "BINDING_APPROVE", key, List.of(id, version, verdict, evidence),
                200, () -> {
                    // 固定先锁外部身份、再锁绑定申请行，避免与 apply/revoke 产生交叉加锁死锁
                    Identity identity = mapper.selectIdentity(target.identityId(), true);
                    Binding locked = scopedBinding(id, actor, true);
                    if (identity == null || !"PENDING".equals(identity.status())
                            || !"PENDING".equals(locked.status()) || version != locked.version())
                    {
                        throw problem(409, "申请状态已变化，请刷新");
                    }
                    boolean approved = "APPROVE".equals(verdict);
                    // 审批通过前加锁复核目标员工仍启用且未删除，防止并发停用后仍被绑定
                    if (approved && mapper.lockActiveStaff(locked.staffId()) == null)
                    {
                        throw problem(409, "目标学校账号已停用");
                    }
                    String status = approved ? "VERIFIED" : "REJECTED";
                    mapper.reviewBinding(locked.id(), actor.userId(), status, evidence);
                    mapper.updateIdentity(identity.id(), approved ? locked.staffId() : null,
                            approved ? "VERIFIED" : "VISITOR", actor.userId());
                    return bindingResult(locked, status, version + 1, approved);
                });
    }

    /**
     * 管理后台撤销已生效的教职工微信绑定关系（支持乐观锁与幂等重放）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #reviewer()} 验证后台审核员身份、权限及部门范围；</li>
     *   <li>校验 {@code expectedVersion}（非负），并无锁调用 {@link #scopedBinding(long, Reviewer, boolean)} 进行存在性、非本人及部门范围预检；</li>
     *   <li>调用 {@link #execute} 以 {@code "STAFF:" + actor.userId()} 与 {@code "BINDING_REVOKE"} 进入幂等临界区；</li>
     *   <li>在闭包内依次悲观锁定外部身份与绑定申请行，同时调用 {@link MiniIdentityMapper#lockCurrentBinding(long, long)} 确认该申请确实是当前生效的 {@code VERIFIED} 绑定且版本一致；</li>
     *   <li>保留原 {@code auth_binding_request} 审核历史记录不变，将 {@code sys_external_identity} 的 {@code user_id} 置空且状态更新为 {@code REVOKED}，返回 {@code loginAgainRequired=true}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保幂等命令、行锁验证与解绑操作原子提交。</li>
     *   <li>权限校验：校验后台登录态、{@code identity:binding:approve} 权限、部门数据范围，且禁止撤销本人绑定（403）。</li>
     *   <li>参数校验：校验 {@code id > 0}、{@code expectedVersion >= 0} 与 {@code Idempotency-Key} 格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若该绑定记录并非当前有效绑定（例如历史记录或已被他人撤销）、状态非 {@code VERIFIED} 或版本号过期，抛出 409；</li>
     *   <li>撤销后 {@code sys_external_identity.link_status} 变为 {@code REVOKED}，已签发的微信 {@code STAFF} 令牌在下一次请求经 {@code MiniSessionService#externalIdentity()} 核验时即刻失效，但该微信号后续可重新发起 {@link #apply}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#revoke}（{@code POST /api/v1/staff/employee-bindings/{id}/revoke}）；{@code MiniWechatServiceTest}。</li>
     *   <li>内部依赖：{@link #reviewer()}、{@link #requireVersion(Long)}、{@link #scopedBinding(long, Reviewer, boolean)}、{@link #execute}、{@link #bindingResult}、{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}/{@code selectBinding}/{@code selectIdentity}/{@code lockCurrentBinding}/{@code updateIdentity}/{@code finishCommand}（表 {@code channel_idempotency}、{@code sys_external_identity}、{@code auth_binding_request}）。</li>
     *   <li>返回流向：返回 {@link CommandResult}（{@code status=200}）给控制器响应前端。</li>
     * </ul></p>
     *
     * @param id              待撤销的绑定申请主键 {@code binding_request_id}
     * @param expectedVersion 前端持有的绑定记录乐观锁版本号
     * @param key             请求头 {@code Idempotency-Key}（8~64 位合法字符）
     * @return 撤销命令执行结果 {@link CommandResult}
     * @throws ServiceException 参数非法（400）、未登录（401）、越权或撤销本人（403）、记录不存在（404）、状态/版本/幂等冲突（409）
     */
    @Transactional
    public CommandResult revoke(long id, Long expectedVersion, String key)
    {
        Reviewer actor = reviewer();
        long version = requireVersion(expectedVersion);
        Binding target = scopedBinding(id, actor, false);
        return execute("STAFF:" + actor.userId(), "BINDING_REVOKE", key, List.of(id, version), 200, () -> {
            Identity identity = mapper.selectIdentity(target.identityId(), true);
            Binding locked = scopedBinding(id, actor, true);
            if (identity == null || !"VERIFIED".equals(identity.status())
                    || !Long.valueOf(id).equals(mapper.lockCurrentBinding(identity.id(), locked.staffId()))
                    || version != locked.version())
            {
                throw problem(409, "绑定状态已变化，请刷新");
            }
            // Keep approval history; the revocation command records the operator and affected binding.
            // 保留 auth_binding_request 原审批流水不覆盖，仅解除 sys_external_identity 绑定关系并置为 REVOKED
            mapper.updateIdentity(identity.id(), null, "REVOKED", null);
            return bindingResult(locked, "REVOKED", version, true);
        });
    }

    /**
     * 解析并校验当前管理后台审核人员身份、审核权限及可管辖部门范围。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>通过 {@link MiniSessionService#principal()} 检查当前是否携带 {@code externalIdentityId}：若为微信小程序会话，即使已绑定员工也禁止在小程序侧执行绑定审核/撤销，依会话有效性返回 403 或 401；</li>
     *   <li>调用 {@link MiniSessionService#current()} 实时核验后台员工登录态，缺失则返回 401；</li>
     *   <li>校验是否超级管理员（{@code isAdmin()}）或拥有 {@code identity:binding:approve} 权限，无权限返回 403；</li>
     *   <li>构建包含员工 {@code userId}、全部门标记 {@code all} 及权限限定部门集合的 {@link Reviewer} 对象。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；强制隔离小程序端与学校管理后台审核边界，非管理员按 {@code identity:binding:approve} 权限计算部门数据范围。</p>
     * <p><b>边界与异常处理：</b>微信登录凭证即使绑定了管理员账号也只能用于小程序自身业务，访问审核接口将被明确拒绝（403）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #queue(Long)}、{@link #review(long, Long, String, String, String)}、{@link #revoke(long, Long, String)}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniSessionService#principal()}、{@link MiniSessionService#externalIdentity()}、{@link MiniSessionService#current()}、{@link MiniSessionService#scopeDeptIds(SysUser, String)}。</li>
     *   <li>返回流向：返回 {@link Reviewer} 上下文记录给审核队列、审批和撤销方法使用。</li>
     * </ul></p>
     *
     * @return 已验证后台审核权限与部门范围的 {@link Reviewer}
     */
    private Reviewer reviewer()
    {
        LoginUser login = sessions.principal();
        if (login != null && login.getExternalIdentityId() != null)
        {
            // 绑定核实与撤销必须由学校管理后台会话操作，禁止小程序微信会话自审或越端审核
            boolean valid = Long.valueOf(0).equals(login.getUserId())
                    ? sessions.externalIdentity() != null : sessions.current() != null;
            throw problem(valid ? 403 : 401, "请使用学校管理后台账号核实");
        }
        LoginUser staff = sessions.current();
        if (login == null || staff == null)
        {
            throw problem(401, "请先登录学校管理后台");
        }
        boolean all = staff.getUser().isAdmin();
        if (!all && !staff.getPermissions().contains(APPROVE))
        {
            throw problem(403, "无员工绑定核实权限");
        }
        return new Reviewer(staff.getUserId(), all, all ? Set.of() : sessions.scopeDeptIds(staff.getUser(), APPROVE));
    }

    /**
     * 按主键查询绑定申请并校验其处于当前审核人的部门范围且非本人申请。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验 {@code id > 0}，否则抛出 400；</li>
     *   <li>调用 {@link MiniIdentityMapper#selectBinding(long, boolean)} 查询（或加 {@code FOR UPDATE} 行锁读取）绑定申请及目标员工部门，未找到抛出 404；</li>
     *   <li>校验两条安全红线：禁止核实/撤销本人账号（{@code actor.userId() == binding.staffId()}），且非管理员时目标员工部门必须落入审核员授权部门集合，违者抛出 403。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>{@code lock=false} 用于进入幂等区间前的数据范围预检，{@code lock=true} 用于 {@code @Transactional} 事务内悲观锁定复核。</p>
     * <p><b>边界与异常处理：</b>目标员工无所属部门（{@code binding.deptId() == null}）时，仅超级管理员可操作，普通审核员返回 403。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #review(long, Long, String, String, String)}、{@link #revoke(long, Long, String)}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#selectBinding(long, boolean)} → 联表查询/锁定 {@code auth_binding_request} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回通过归属及部门范围校验的 {@link Binding} 记录。</li>
     * </ul></p>
     *
     * @param id    绑定申请主键 {@code binding_request_id}
     * @param actor 已鉴权的审核人员上下文
     * @param lock  是否附加数据库 {@code FOR UPDATE} 排他行锁
     * @return 符合权限范围的 {@link Binding} 记录
     */
    private Binding scopedBinding(long id, Reviewer actor, boolean lock)
    {
        if (id <= 0)
        {
            throw problem(400, "申请编号无效");
        }
        Binding binding = mapper.selectBinding(id, lock);
        if (binding == null)
        {
            throw problem(404, "未找到绑定申请");
        }
        // 即使超级管理员也不允许本人审批或撤销自己的微信绑定申请，防止自批提权
        if (actor.userId() == binding.staffId() || (!actor.all()
                && (binding.deptId() == null || !actor.departments().contains(binding.deptId().toString()))))
        {
            throw problem(403, "不能核实本人或授权部门范围外的申请");
        }
        return binding;
    }

    /**
     * 基于数据库幂等账本执行可重试写命令，保障并发安全与响应重放一致。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验客户端请求头 {@code key} 符合 {@code [A-Za-z0-9_.:-]{8,64}} 格式，非法抛出 400；</li>
     *   <li>将归一化业务入参列表 {@code body} 序列化为 JSON 并计算 SHA-256 十六进制摘要 {@code hash}；</li>
     *   <li>调用 {@link MiniIdentityMapper#upsertCommand} 占位，再调用 {@link MiniIdentityMapper#lockCommand} 加行锁获取命令记录；</li>
     *   <li>比对库中已有 {@code command.hash()} 与本次 {@code hash}，不一致说明幂等键被复用在不同参数请求上，抛出 409；</li>
     *   <li>若 {@code command.result() != null} 说明先前已成功提交，直接反序列化缓存结果并以 {@code replayed=true} 返回；</li>
     *   <li>否则执行业务闭包 {@code operation.get()}，将结果序列化回写 {@link MiniIdentityMapper#finishCommand} 并以 {@code replayed=false} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>需在外部 {@code @Transactional} 事务内调用，以确保业务写操作与 {@code finishCommand} 同提交、同回滚。</p>
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code operation.get()} 抛出业务异常，整个事务（含 {@code upsertCommand}）回滚，后续客户端修正参数后仍可安全重试；</li>
     *   <li>JDK 必定内置 {@code SHA-256}，若缺失抛出 {@link IllegalStateException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #apply}、{@link #review}、{@link #revoke}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#upsertCommand}、{@link MiniIdentityMapper#lockCommand}、{@link MiniIdentityMapper#finishCommand} → 读写表 {@code channel_idempotency}。</li>
     *   <li>返回流向：返回封装状态码、是否重放与载荷数据的 {@link CommandResult}。</li>
     * </ul></p>
     *
     * @param scope     幂等作用域键（如 {@code "IDENTITY:7"}、{@code "STAFF:42"}）
     * @param action    业务动作编码（{@code "BINDING_APPLY"} / {@code "BINDING_APPROVE"} / {@code "BINDING_REVOKE"}）
     * @param key       客户端传入的 {@code Idempotency-Key}
     * @param body      用于计算请求指纹的参数列表
     * @param status    命令首次执行成功时的 HTTP 状态码（200 或 201）
     * @param operation 实际业务写操作闭包，返回结果数据 Map
     * @return 含状态码、重放标志与结果 Map 的 {@link CommandResult}
     */
    private CommandResult execute(String scope, String action, String key, List<?> body, int status,
            Supplier<Map<String, Object>> operation)
    {
        if (key == null || !key.matches("[A-Za-z0-9_.:-]{8,64}"))
        {
            throw problem(400, "幂等键格式无效");
        }
        String hash;
        try
        {
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(JSON.toJSONString(body).getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
        mapper.upsertCommand(scope, action, key, hash);
        var command = mapper.lockCommand(scope, action, key);
        if (!hash.equals(command.hash()))
        {
            throw problem(409, "幂等键已用于不同请求");
        }
        if (command.result() != null)
        {
            return new CommandResult(status, true, JSON.parseObject(command.result()));
        }
        Map<String, Object> result = operation.get();
        mapper.finishCommand(command.id(), status, JSON.toJSONString(result));
        return new CommandResult(status, false, result);
    }

    /**
     * 构造员工绑定写操作统一响应体载荷 Map。
     *
     * <p><b>核心业务逻辑：</b>将 {@code bindingRequestId} 转为字符串（遵守 BIGINT 转字符串约定），并封装最新状态、版本号及是否需要重新登录标记。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态纯内存响应装配辅助方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #apply}、{@link #review}、{@link #revoke}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回不可变结果 Map 供 {@link #execute} 序列化存库并返回控制器。</li>
     * </ul></p>
     *
     * @param binding 目标绑定申请记录
     * @param status  操作后的业务状态（{@code PENDING}/{@code VERIFIED}/{@code REJECTED}/{@code REVOKED}）
     * @param version 操作后的最新乐观锁版本号
     * @param relogin 是否提示微信端用户重新登录以刷新会话身份（审批通过或撤销时为 {@code true}）
     * @return 包含 {@code bindingRequestId}、{@code status}、{@code version}、{@code loginAgainRequired} 的不可变 Map
     */
    private static Map<String, Object> bindingResult(Binding binding, String status, long version, boolean relogin)
    {
        return Map.of("bindingRequestId", Long.toString(binding.id()), "status", status,
                "version", version, "loginAgainRequired", relogin);
    }

    /**
     * 清洗字符串入参并校验其长度处于允许区间 {@code [min, max]}。
     *
     * <p><b>核心业务逻辑：</b>将 {@code null} 转为空串并对非空字符串执行 {@code trim()}，长度越界时抛出带字段标签的 400 {@link ServiceException}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态文本参数校验工具方法。</p>
     * <p><b>边界与异常处理：</b>纯空白字符串经 {@code trim()} 后长度为 0，当 {@code min >= 1} 时会被拦截返回 400。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #loginWithPhone}、{@link #authenticateWechat}、{@link #apply}、{@link #review}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回去除首尾空白后的合法字符串。</li>
     * </ul></p>
     *
     * @param raw   原始输入字符串
     * @param min   允许的最小字符数（含）
     * @param max   允许的最大字符数（含）
     * @param label 错误提示中的字段中文名称
     * @return 清洗后的合法字符串
     */
    private static String text(String raw, int min, int max, String label)
    {
        String value = raw == null ? "" : raw.trim();
        if (value.length() < min || value.length() > max)
        {
            throw problem(400, label + "长度无效");
        }
        return value;
    }

    /**
     * 校验乐观锁版本号入参非空且为非负整数。
     *
     * <p><b>核心业务逻辑：</b>若 {@code version == null || version < 0} 抛出 400，否则拆箱返回原始 {@code long}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态版本校验工具方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #review}、{@link #revoke}。</li>
     *   <li>内部依赖：{@link #problem(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回校验通过的乐观锁版本号 {@code long}。</li>
     * </ul></p>
     *
     * @param version 前端传入的期望版本号
     * @return 非负原始版本号
     */
    private static long requireVersion(Long version)
    {
        if (version == null || version < 0)
        {
            throw problem(400, "申请版本无效");
        }
        return version;
    }

    /**
     * 构造带 HTTP 状态码的业务异常实例。
     *
     * <p><b>核心业务逻辑：</b>实例化并返回 {@code new ServiceException(message, status)}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态异常工厂方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类各业务与校验方法。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：交由 {@code MiniWechatController#serviceError} 转换为统一错误响应。</li>
     * </ul></p>
     *
     * @param status  HTTP 状态码（如 400、401、403、404、409、503）
     * @param message 面向调用方的中文错误描述
     * @return 业务异常 {@link ServiceException}
     */
    private static ServiceException problem(int status, String message)
    {
        return new ServiceException(message, status);
    }

    /**
     * 内部审核员身份与数据权限范围快照（Record）。
     *
     * @param userId      审核员员工主键 {@code user_id}
     * @param all         是否拥有全部门审核权限（超级管理员为 {@code true}）
     * @param departments 有权审核的部门 ID 字符串集合（{@code all=true} 时为空集合）
     */
    private record Reviewer(long userId, boolean all, Set<String> departments)
    {
    }

    /**
     * 写命令幂等执行结果封装（DTO/Record）。
     *
     * @param status   HTTP 响应状态码（新建申请为 201，审核/撤销为 200）
     * @param replayed 是否命中 {@code channel_idempotency} 幂等重放（{@code true} 表示复用历史已提交结果）
     * @param data     返回给前端的业务结果载荷 Map（含 {@code bindingRequestId}、{@code status}、{@code version}、{@code loginAgainRequired}）
     */
    public record CommandResult(int status, boolean replayed, Map<String, Object> data)
    {
    }
}
