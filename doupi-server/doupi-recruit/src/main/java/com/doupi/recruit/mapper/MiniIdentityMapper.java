package com.doupi.recruit.mapper;

import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Param;

/**
 * 微信小程序外部身份、教职工绑定审核及通道幂等命令 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Mapper}（MyBatis 数据访问层接口，对应 XML 映射文件 {@code mapper/recruit/MiniIdentityMapper.xml}；内嵌三个只读领域投影 {@code record}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 作为小程序微信身份体系与全模块可重试写命令幂等基础设施的统一数据访问接口，承担三大类职责：
 * <ol>
 *   <li><b>微信外部身份持久化与实时核验：</b>在登录时无冲突建档（{@link #upsertIdentity}）、按渠道主体查询（{@link #findIdentity}）、按主键查询或悲观锁定（{@link #selectIdentity}）及更新绑定归属与认证状态（{@link #updateIdentity}）；</li>
 *   <li><b>教职工微信绑定申请与审核流水线：</b>提交绑定申请（{@link #insertBinding}）、按游标与部门范围查询审核队列（{@link #selectQueue}）、锁定申请/当前生效绑定/活跃员工账号（{@link #selectBinding}、{@link #lockCurrentBinding}、{@link #lockActiveStaff}）及写入审核结论与乐观锁版本号递增（{@link #reviewBinding}）；</li>
 *   <li><b>通道幂等命令账本：</b>为微信绑定、招生邀请码轮换及访客预约创建/取消提供基于 {@code (scope_key, action_code, idempotency_key)} 的唯一占位（{@link #upsertCommand}）、行锁校验（{@link #lockCommand}）及结果回写（{@link #finishCommand}）。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>MyBatis 3（{@link Param} 参数绑定、{@code MiniIdentityMapper.xml} 构造器 {@code <resultMap>} 与动态 SQL）；</li>
 *   <li>MySQL 8.4（表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}、{@code channel_idempotency}，行锁 {@code FOR UPDATE}、{@code ON DUPLICATE KEY UPDATE} 及 {@code UTC_TIMESTAMP(3)}）；</li>
 *   <li>Java 17 {@code record} 不可变值类型（{@link Identity}、{@link Binding}、{@link Command}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 支撑校园办公平台“微信访客态（{@code VISITOR}）与核实教职工态（{@code STAFF}）严格隔离”的安全架构：
 * 禁止仅凭手机号授予员工权限，所有教职工绑定必须经过管理后台具备 {@code identity:binding:approve} 权限且在部门范围内的第三方人员核实；
 * 每次会话校验均实时联查外部身份与 {@code sys_user.auth_version}，确保撤销绑定或账号停用立即失效。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniWechatService}（登录建档、申请绑定、审核队列、审批通过/驳回、撤销绑定及通用命令幂等执行）← {@code MiniWechatController}（{@code POST /api/v1/auth/wechat}、{@code POST /api/v1/auth/wechat/phone}、{@code POST /api/v1/auth/sms/login}、{@code POST /api/v1/auth/employee-bindings}、{@code GET /api/v1/staff/employee-bindings}、{@code POST /api/v1/staff/employee-bindings/{id}/review}、{@code POST /api/v1/staff/employee-bindings/{id}/revoke}）；</li>
 *       <li>{@code MiniSessionService}（{@code externalIdentity()} 与 {@code latestBinding(long)}）← {@code MiniSessionController}（{@code GET /api/v1/auth/me}）、{@code MiniPublicController}、{@code VisitorAppointmentService}、{@code DoupiWxDispatcherController}；</li>
 *       <li>{@code RecruitInvitationService#rotate}（复用 {@code upsertCommand}/{@code lockCommand}/{@code lockActiveStaff}/{@code finishCommand}）← {@code MiniPublicController}（{@code POST /api/v1/staff/appointment-invitation}）；</li>
 *       <li>{@code VisitorAppointmentService#command}（复用 {@code upsertCommand}/{@code lockCommand}/{@code finishCommand}）← {@code MiniPublicController}（{@code POST /api/v1/public/appointments}、{@code POST /api/v1/public/appointments/{id}/cancel}）；</li>
 *       <li>测试类：{@code MyBatisPlusCompatibilityTest}、{@code MiniSessionControllerTest}、{@code MiniWechatServiceTest}、{@code VisitorAppointmentServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>{@code MiniIdentityMapper.xml} 中的同名 SQL 语句、{@code <sql id="identityColumns">} / {@code <sql id="bindingColumns">} 及 {@code Identity}/{@code Binding}/{@code Command} {@code <resultMap>}，读写 MySQL 表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}、{@code channel_idempotency}。</li>
 * </ul></p>
 */
public interface MiniIdentityMapper
{
    /**
     * 幂等插入微信小程序外部身份记录（若已存在则保持原记录不变）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code INSERT INTO sys_external_identity(provider,app_id,subject_id,link_status,created_at) VALUES ('WECHAT',#{appId},#{openId},'VISITOR',UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE identity_id=identity_id}，
     * 首次登录时以 {@code VISITOR} 访客身份建档；若同一 {@code (provider, app_id, subject_id)} 已存在，则通过无副作用的 {@code identity_id=identity_id} 避免唯一键冲突并保留既有绑定状态。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code MiniWechatService#issueSession} 中于单语句自动提交事务下执行，随后紧跟 {@link #findIdentity} 读取最新档案。</li>
     *   <li>权限校验：Mapper 层无注解；{@code appId} 来自服务端配置，{@code openId} 来自服务端调用微信官方接口换取的结果。</li>
     *   <li>参数校验：Mapper 层无注解；上层确保 {@code code} 非空且有效换取 {@code openId}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>并发同一微信号首次登录时，{@code ON DUPLICATE KEY UPDATE} 保证只有一条外部身份记录落库且均不抛主键/唯一键冲突异常；</li>
     *   <li>注意：MyBatis/MySQL 下，{@code identity_id=identity_id} 不会覆盖已有的 {@code user_id} 与 {@code link_status}（如已为 {@code VERIFIED} 或 {@code REVOKED}）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController}（{@code POST /api/v1/auth/wechat}、{@code POST /api/v1/auth/wechat/phone}、{@code POST /api/v1/auth/sms/login}）→ {@code MiniWechatService#login}/{@code loginWithPhone} 与 {@code MiniPhoneSmsService#login} → {@code MiniWechatService#issueSession(String, String)} → 本方法（及 {@code MyBatisPlusCompatibilityTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <insert id="upsertIdentity">}。</li>
     *   <li>下游交互：写入（或无副作用命中唯一索引）数据库表 {@code sys_external_identity}。</li>
     *   <li>返回流向：无返回值（{@code void}）；上层紧接着调用 {@link #findIdentity(String, String)} 读取持久化后的 {@link Identity}。</li>
     * </ul></p>
     *
     * @param appId  微信小程序服务端配置的 AppID
     * @param openId 通过微信 {@code jscode2session} 换取的用户唯一 {@code openId}（写入 {@code subject_id} 列）
     */
    // 利用 ON DUPLICATE KEY UPDATE 无副作用更新主键实现“存在即跳过、不存在则建 VISITOR 档案”的并发安全建档
    void upsertIdentity(@Param("appId") String appId, @Param("openId") String openId);

    /**
     * 按微信 AppID 与 OpenID 查询外部身份及关联生效绑定/员工认证版本
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 复用 {@code identityColumns} 片段从 {@code sys_external_identity} 检索 {@code provider='WECHAT'} 且 {@code app_id=#{appId} AND subject_id=#{openId}} 的记录，
     * 并通过标量子查询附带提取：
     * <ul>
     *   <li>{@code binding_id}：该身份与当前 {@code user_id} 在 {@code auth_binding_request} 中状态为 {@code VERIFIED} 的最大申请 ID；</li>
     *   <li>{@code auth_version}：目标 {@code sys_user} 处于正常未删除（{@code status='0' AND del_flag='0'}）时的实时认证版本号。</li>
     * </ul></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解；查询仅限定 {@code provider='WECHAT'}，避免混入其他渠道外部身份。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未找到记录时返回 {@code null}，上层 {@code issueSession} 将拒绝签发令牌并抛出 HTTP 503 {@code ServiceException("微信身份暂不可用")}；</li>
     *   <li>当员工已被停用/删除或绑定已被撤销时，{@code auth_version} 或 {@code binding_id} 为 {@code null}，上层自动降级为访客态 {@code VISITOR}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController} 登录接口 → {@code MiniWechatService#issueSession(String, String)} → 本方法（及 {@code MyBatisPlusCompatibilityTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="findIdentity" resultMap="Identity">} 及 {@code <sql id="identityColumns">}。</li>
     *   <li>下游交互：只读查询 {@code sys_external_identity}，子查询关联 {@code auth_binding_request} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回 {@link Identity} 记录给 {@code issueSession} 构造 {@code LoginUser} 并生成会话令牌。</li>
     * </ul></p>
     *
     * @param appId  微信小程序 AppID
     * @param openId 微信用户 OpenID
     * @return 匹配的 {@link Identity} 投影对象；未找到时返回 {@code null}
     */
    Identity findIdentity(@Param("appId") String appId, @Param("openId") String openId);

    /**
     * 按外部身份主键查询（并按需悲观锁定）外部身份详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 复用 {@code identityColumns} 查询 {@code provider='WECHAT' AND i.identity_id=#{id}} 的身份记录（含实时 {@code binding_id} 与 {@code auth_version}），
     * 若 {@code lock == true} 则附加 {@code FOR UPDATE} 行级排他锁。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；{@code lock=false} 用于只读实时鉴权，{@code lock=true} 需处于 {@code MiniWechatService} 的 {@code @Transactional} 写事务内。</li>
     *   <li>权限校验：Mapper 层无注解；用于 {@code MiniSessionService#externalIdentity()} 核验会话中的 {@code externalBindingId} 与 {@code externalAuthVersion} 是否与库内实时一致。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code id} 不存在或渠道非 {@code WECHAT} 则返回 {@code null}；</li>
     *   <li>当管理员后台修改了员工密码/停用账号导致 {@code auth_version} 递增，或撤销了绑定导致 {@code link_status} 变更时，{@code MiniSessionService#externalIdentity()} 比对不匹配立即返回 {@code null} 强制旧令牌失效。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniSessionService#externalIdentity()}（{@code lock=false}）← {@code MiniSessionController#me}（{@code GET /api/v1/auth/me}）、{@code MiniSessionService#current()}、{@code MiniPublicController}、{@code MiniWechatService}、{@code VisitorAppointmentService}、{@code DoupiWxDispatcherController}；</li>
     *       <li>{@code MiniWechatService#apply}/{@code review}/{@code revoke}（{@code lock=true}）← {@code MiniWechatController}（{@code POST /api/v1/auth/employee-bindings}、{@code POST /api/v1/staff/employee-bindings/{id}/review}、{@code POST /api/v1/staff/employee-bindings/{id}/revoke}）；</li>
     *       <li>测试类：{@code MyBatisPlusCompatibilityTest}、{@code MiniSessionControllerTest}、{@code MiniWechatServiceTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="selectIdentity" resultMap="Identity">} 及 {@code <sql id="identityColumns">}。</li>
     *   <li>下游交互：读取（或加行锁读取）{@code sys_external_identity}，子查询 {@code auth_binding_request} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回 {@link Identity} 供会话校验（拦截失效会话）或写操作前置状态检查。</li>
     * </ul></p>
     *
     * @param id   外部身份主键 {@code identity_id}
     * @param lock 是否加 {@code FOR UPDATE} 排他行锁
     * @return {@link Identity} 投影对象；不存在或非 {@code WECHAT} 渠道时返回 {@code null}
     */
    Identity selectIdentity(@Param("id") long id, @Param("lock") boolean lock);

    /**
     * 按绑定申请主键查询（并按需悲观锁定）绑定申请记录及目标员工信息
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 复用 {@code bindingColumns} 联表查询 {@code auth_binding_request b JOIN sys_user u ON u.user_id=b.staff_user_id}，
     * 筛选 {@code b.binding_request_id = #{id}}，当 {@code lock == true} 时附加 {@code FOR UPDATE} 行锁。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code MiniWechatService#review}/{@code revoke} 的 {@code @Transactional} 事务内先以 {@code lock=false} 执行权限范围预检，进入幂等临界区后再以 {@code lock=true} 锁定复核。</li>
     *   <li>权限校验：Mapper 层无注解；返回的 {@code staffId} 与 {@code deptId} 供 {@code MiniWechatService#scopedBinding} 判定“禁止审核本人”及“是否在授权部门范围内”。</li>
     *   <li>参数校验：Mapper 层无注解；上层先校验 {@code id > 0}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>申请不存在（或对应 {@code sys_user} 物理缺失）时返回 {@code null}，上层抛出 HTTP 404 {@code ServiceException("未找到绑定申请")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#review}/{@code revoke}（{@code POST /api/v1/staff/employee-bindings/{id}/review}、{@code .../revoke}）→ {@code MiniWechatService#review}/{@code revoke} → {@code MiniWechatService#scopedBinding} → 本方法（及 {@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="selectBinding" resultMap="Binding">} 及 {@code <sql id="bindingColumns">}。</li>
     *   <li>下游交互：联表读取（或锁定）{@code auth_binding_request} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回 {@link Binding} 供审核/撤销逻辑比对状态、部门权限及乐观锁版本号 {@code version}。</li>
     * </ul></p>
     *
     * @param id   绑定申请主键 {@code binding_request_id}
     * @param lock 是否加 {@code FOR UPDATE} 排他行锁
     * @return {@link Binding} 投影对象；未找到时返回 {@code null}
     */
    Binding selectBinding(@Param("id") long id, @Param("lock") boolean lock);

    /**
     * 查询指定外部身份当前处于待审核状态的绑定申请记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 复用 {@code bindingColumns} 从 {@code auth_binding_request b JOIN sys_user u} 中按 {@code b.pending_identity_id = #{identityId}} 精确查询待核实申请
     * （利用数据库表上的 {@code pending_identity_id} 唯一性设计确保同一外部身份最多只有一条待审记录）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code MiniWechatService#apply} 事务内紧随 {@link #insertBinding} 调用，回查刚刚落库的待审单号与初始版本号。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若无待核实申请返回 {@code null}；在 {@code apply} 刚执行完 {@code insertBinding} 后正常必然命中。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#apply}（{@code POST /api/v1/auth/employee-bindings}）→ {@code MiniWechatService#apply(String, String, String)} → 本方法（及 {@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="selectPendingBinding" resultMap="Binding">} 及 {@code <sql id="bindingColumns">}。</li>
     *   <li>下游交互：联表查询 {@code auth_binding_request} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回新生成的 {@link Binding} 记录，用于构造提交响应及序列化存入 {@code channel_idempotency}。</li>
     * </ul></p>
     *
     * @param identityId 微信外部身份主键 {@code identity_id}
     * @return 当前待审核的 {@link Binding} 记录；不存在时返回 {@code null}
     */
    Binding selectPendingBinding(@Param("identityId") long identityId);

    /**
     * 查询指定外部身份最近一次提交的绑定申请记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 复用 {@code bindingColumns} 查询 {@code b.identity_id = #{identityId}} 的记录，
     * 按 {@code b.created_at DESC, b.binding_request_id DESC LIMIT 1} 返回最新一条绑定申请（无论其状态为 {@code PENDING}、{@code VERIFIED} 或 {@code REJECTED}）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解；仅在 {@code MiniSessionController#me} 中针对已认证访客身份回显其本人最近一次绑定申请进度。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>从未提交过员工绑定申请的纯访客返回 {@code null}，上层控制器不会返回 {@code bindingRequestId} 与 {@code lastBindingStatus} 字段。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniSessionController#me()}（{@code GET /api/v1/auth/me}）→ {@code MiniSessionService#latestBinding(long)} → 本方法（及 {@code MiniSessionControllerTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="selectLatestBinding" resultMap="Binding">} 及 {@code <sql id="bindingColumns">}。</li>
     *   <li>下游交互：只读联表查询 {@code auth_binding_request} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回最新 {@link Binding} 记录给 {@code MiniSessionController#me()}，向前端回传 {@code bindingRequestId} 与 {@code lastBindingStatus}（如审核通过后提示重登）。</li>
     * </ul></p>
     *
     * @param identityId 微信外部身份主键 {@code identity_id}
     * @return 最近一次 {@link Binding} 记录；从未申请过绑定时返回 {@code null}
     */
    Binding selectLatestBinding(@Param("identityId") long identityId);

    /**
     * 悲观锁定并获取当前生效的绑定申请主键（用于校验待撤销记录是否为当前有效绑定）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT binding_request_id FROM auth_binding_request WHERE identity_id=#{identityId} AND staff_user_id=#{staffId} AND status='VERIFIED' ORDER BY binding_request_id DESC LIMIT 1 FOR UPDATE}，
     * 锁定该外部身份与该员工之间最新一条已核实记录并返回其主键。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；位于 {@code MiniWechatService#revoke} 的 {@code @Transactional} 事务内执行。</li>
     *   <li>权限校验：Mapper 层无注解；配合上层判断传入的撤销目标 {@code id} 必须等于当前生效绑定主键，防止误操作历史已失效记录。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无匹配的 {@code VERIFIED} 记录时返回 {@code null}；若返回值与撤销目标 {@code id} 不相等，上层抛出 HTTP 409 {@code ServiceException("绑定状态已变化，请刷新")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#revoke}（{@code POST /api/v1/staff/employee-bindings/{id}/revoke}）→ {@code MiniWechatService#revoke} → 本方法（及 {@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="lockCurrentBinding" resultType="long">}。</li>
     *   <li>下游交互：加行锁读取数据库表 {@code auth_binding_request}。</li>
     *   <li>返回流向：返回当前有效绑定的 {@code binding_request_id}，与待撤销请求 ID 进行一致性校验。</li>
     * </ul></p>
     *
     * @param identityId 外部身份主键 {@code identity_id}
     * @param staffId    绑定的员工主键 {@code staff_user_id}
     * @return 最新 {@code VERIFIED} 绑定记录主键；不存在时返回 {@code null}
     */
    Long lockCurrentBinding(@Param("identityId") long identityId, @Param("staffId") long staffId);

    /**
     * 悲观锁定并校验目标学校员工账号仍处于正常启用且未删除状态
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT user_id FROM sys_user WHERE user_id=#{id} AND status='0' AND del_flag='0' FOR UPDATE}，
     * 在审核通过绑定或轮换招生邀请码时对 {@code sys_user} 行加排他锁，防止审批/签发并发期间管理员恰好停用或删除该员工账号。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；依赖 {@code MiniWechatService#review} 与 {@code RecruitInvitationService#rotate} 的 {@code @Transactional} 事务持有行锁。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>员工不存在、已停用（{@code status != '0'}）或已逻辑删除（{@code del_flag != '0'}）时返回 {@code null}；</li>
     *   <li>在绑定审核通过分支中返回 {@code null} 抛出 HTTP 409（目标学校账号已停用），在邀请码轮换中返回 {@code null} 抛出 HTTP 401（员工账号已失效）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniWechatController#review}（{@code POST /api/v1/staff/employee-bindings/{id}/review}）→ {@code MiniWechatService#review} → 本方法；</li>
     *       <li>{@code MiniPublicController#invitation}（{@code POST /api/v1/staff/appointment-invitation}）→ {@code RecruitInvitationService#rotate} → 本方法；</li>
     *       <li>单元测试：{@code MiniWechatServiceTest}、{@code MyBatisPlusCompatibilityTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="lockActiveStaff" resultType="long">}。</li>
     *   <li>下游交互：加行锁读取数据库表 {@code sys_user}。</li>
     *   <li>返回流向：返回非空 {@code user_id} 表示员工仍有效，为 {@code null} 则中断写操作并回滚。</li>
     * </ul></p>
     *
     * @param id 待校验并锁定的员工账号主键 {@code user_id}
     * @return 活跃且未删除的员工 {@code user_id}；不可用时返回 {@code null}
     */
    Long lockActiveStaff(@Param("id") long id);

    /**
     * 按游标与部门权限范围分页查询员工绑定审核/生效队列（每次最多 100 条）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>联表 {@code auth_binding_request b}、{@code sys_user u} 与 {@code sys_external_identity i}（{@code provider='WECHAT'}），以 {@code b.binding_request_id < #{before}} 实现降序游标分页；</li>
     *   <li>仅筛选两类当前有效队列记录：
     *     <ul>
     *       <li>待核实申请：{@code b.status='PENDING' AND i.link_status='PENDING'}；</li>
     *       <li>当前生效绑定：{@code b.status='VERIFIED' AND i.link_status='VERIFIED' AND i.user_id=b.staff_user_id} 且该记录为同一对 {@code (identity_id, staff_user_id)} 最新一条 {@code VERIFIED} 记录（供后台查看并支持执行撤销操作）；</li>
     *     </ul>
     *   </li>
     *   <li>数据范围过滤：若 {@code all == false}，仅允许 {@code u.dept_id IN (#{departments})}；当 {@code departments} 为空时拼接 {@code AND 1=0} 返回空集；</li>
     *   <li>按 {@code b.binding_request_id DESC LIMIT 100} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读游标分页查询）。</li>
     *   <li>权限校验：Mapper 层无注解；上层 {@code MiniWechatService#queue} 通过 {@code reviewer()} 验证后台审核权限 {@code identity:binding:approve} 并注入 {@code all} 与授权部门集合。</li>
     *   <li>参数校验：Mapper 层无注解；上层校验 {@code before} 为正数（缺省取 {@code Long.MAX_VALUE}）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>非管理员且 {@code departments} 为空时，XML 通过 {@code AND 1=0} 安全兜底返回空列表 {@code []}；</li>
     *   <li>上层依据返回集合大小是否等于 100 决定是否生成下一页游标 {@code nextBefore}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#queue(Long)}（{@code GET /api/v1/staff/employee-bindings}）→ {@code MiniWechatService#queue(Long)} → 本方法（及 {@code MyBatisPlusCompatibilityTest}、{@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="selectQueue" resultMap="Binding">} 及 {@code <sql id="bindingColumns">}。</li>
     *   <li>下游交互：只读联表查询 {@code auth_binding_request}、{@code sys_user}、{@code sys_external_identity}。</li>
     *   <li>返回流向：返回 {@code List<Binding>}，由 {@code MiniWechatService#queue} 转换为脱敏审核条目及 {@code self}（是否本人申请）标记后返回给管理后台。</li>
     * </ul></p>
     *
     * @param all         是否拥有全部门视角（管理员 {@code isAdmin()} 时为 {@code true}）
     * @param departments 审核人有权限审核的部门 ID 字符串集合（当 {@code all=false} 时生效）
     * @param before      降序游标上限（返回 {@code binding_request_id < before} 的记录，首页传 {@code Long.MAX_VALUE}）
     * @return 符合队列条件与部门范围的 {@link Binding} 列表（最多 100 条，按主键倒序）
     */
    // 使用 Keyset 游标分页（binding_request_id < before）替代深分页 OFFSET，并由 XML 对空部门集合走 AND 1=0 兜底
    List<Binding> selectQueue(@Param("all") boolean all, @Param("departments") Set<String> departments,
            @Param("before") long before);

    /**
     * 新增一条状态为 {@code PENDING} 的员工绑定申请记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 向 {@code auth_binding_request} 插入 {@code identity_id}、{@code staff_user_id}、固定初始状态 {@code 'PENDING'}、核实说明 {@code reason} 及 {@code UTC_TIMESTAMP(3)}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code MiniWechatService#apply} 的 {@code @Transactional} 事务内与 {@link #updateIdentity} 同事务提交。</li>
     *   <li>权限校验：Mapper 层无注解；上层已锁定微信身份并确认其处于 {@code VISITOR}/{@code REVOKED} 状态且目标员工账号活跃。</li>
     *   <li>参数校验：Mapper 层无注解；上层已校验 {@code reason} 长度为 5~300 字符。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若底层表存在待核实唯一约束冲突或写入异常，抛出 {@code DataAccessException} 回滚事务。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#apply}（{@code POST /api/v1/auth/employee-bindings}）→ {@code MiniWechatService#apply} → 本方法（及 {@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <insert id="insertBinding">}。</li>
     *   <li>下游交互：插入数据库表 {@code auth_binding_request}。</li>
     *   <li>返回流向：无返回值（{@code void}）；上层随后调用 {@link #updateIdentity} 推进身份状态并用 {@link #selectPendingBinding} 回查申请单详情。</li>
     * </ul></p>
     *
     * @param identityId 申请绑定的微信外部身份主键 {@code identity_id}
     * @param staffId    待绑定的目标学校员工账号主键 {@code staff_user_id}
     * @param reason     申请人填写的核实说明（5~300 字符）
     */
    void insertBinding(@Param("identityId") long identityId, @Param("staffId") long staffId,
            @Param("reason") String reason);

    /**
     * 更新微信外部身份绑定的员工归属、链接状态及核实审计信息
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 更新 {@code sys_external_identity} 中指定 {@code identity_id = #{id}} 的 {@code user_id}（使用 {@code jdbcType=BIGINT} 允许显式置 {@code NULL} 解绑）与 {@code link_status}；
     * 当 {@code reviewer != null}（后台审核通过或驳回场景）时，同步写入 {@code verified_by = #{reviewer}} 与 {@code verified_at = UTC_TIMESTAMP(3)}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；分别运行于 {@code apply}、{@code review}、{@code revoke} 的 {@code @Transactional} 事务内。</li>
     *   <li>权限校验：Mapper 层无注解；仅在相应流程锁定 {@code identity} 并校验业务规则后调用。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>各场景状态映射：提交申请置 {@code (null, "PENDING", null)}；审核通过置 {@code (staffId, "VERIFIED", reviewer)}；审核驳回置 {@code (null, "VISITOR", reviewer)}；撤销绑定置 {@code (null, "REVOKED", null)}；</li>
     *   <li>显式标注 {@code jdbcType=BIGINT} 确保解绑或待审传 {@code userId = null} 时 MyBatis 不会触发类型推导异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#apply}/{@code review}/{@code revoke} → {@code MiniWechatService#apply}/{@code review}/{@code revoke} → 本方法（及 {@code MyBatisPlusCompatibilityTest}、{@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <update id="updateIdentity">}。</li>
     *   <li>下游交互：更新数据库表 {@code sys_external_identity}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id       外部身份主键 {@code identity_id}
     * @param userId   关联的员工 {@code user_id}（绑定生效时传员工 ID；待审、驳回或撤销解绑时传 {@code null}）
     * @param status   目标链接状态（{@code "VISITOR"}、{@code "PENDING"}、{@code "VERIFIED"}、{@code "REVOKED"}）
     * @param reviewer 审核操作员工 {@code user_id}（审核操作传入审核员 ID；访客提交申请或撤销场景传 {@code null} 以保留原审核人记录）
     */
    void updateIdentity(@Param("id") long id, @Param("userId") Long userId,
            @Param("status") String status, @Param("reviewer") Long reviewer);

    /**
     * 更新员工绑定申请记录的审核结论、审核人、备注并递增乐观锁版本号
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code UPDATE auth_binding_request SET status=#{status}, reviewed_by=#{reviewer}, review_remark=#{remark}, reviewed_at=UTC_TIMESTAMP(3), version=version+1 WHERE binding_request_id=#{id}}，
     * 落地本次审批结论（{@code VERIFIED} 或 {@code REJECTED}）并推进版本号。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code MiniWechatService#review} 事务内紧随 {@link #selectBinding(long, boolean)} 锁定及版本校验后执行，并与 {@link #updateIdentity} 原子提交。</li>
     *   <li>权限校验：Mapper 层无注解；上层确保审核员非申请人本人且拥有 {@code identity:binding:approve} 与对应部门权限。</li>
     *   <li>参数校验：Mapper 层无注解；上层校验 {@code remark} 长度 1~300 且 {@code status} 仅限 {@code VERIFIED}/{@code REJECTED}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>因外层已对申请记录和外部身份加 {@code FOR UPDATE} 锁并校验 {@code version == locked.version}，此处按主键更新并递增 {@code version}；数据库异常将抛出 {@code DataAccessException} 触发回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatController#review}（{@code POST /api/v1/staff/employee-bindings/{id}/review}）→ {@code MiniWechatService#review} → 本方法（及 {@code MiniWechatServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <update id="reviewBinding">}。</li>
     *   <li>下游交互：更新数据库表 {@code auth_binding_request}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id       绑定申请主键 {@code binding_request_id}
     * @param reviewer 审核人员工主键 {@code reviewed_by}
     * @param status   审核结果状态（{@code "VERIFIED"} 表示通过，{@code "REJECTED"} 表示驳回）
     * @param remark   审核备注意见（1~300 字符）
     */
    void reviewBinding(@Param("id") long id, @Param("reviewer") long reviewer,
            @Param("status") String status, @Param("remark") String remark);

    /**
     * 在通用通道幂等表中无冲突插入幂等命令占位记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code INSERT INTO channel_idempotency(scope_key,action_code,idempotency_key,payload_hash,created_at) VALUES (#{scope},#{action},#{key},#{hash},UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE command_id=command_id}，
     * 首次请求插入占位行及载荷 SHA-256 摘要；重复请求命中 {@code (scope_key, action_code, idempotency_key)} 唯一索引时保持原有 {@code payload_hash} 与 {@code result_json} 不被覆盖。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；与后续 {@link #lockCommand}、业务写操作及 {@link #finishCommand} 运行于同一 {@code @Transactional} 事务内。</li>
     *   <li>权限校验：Mapper 层无注解；{@code scope} 按调用主体隔离（{@code "IDENTITY:" + id} 或 {@code "STAFF:" + userId}），防止跨用户幂等键碰撞或窃取。</li>
     *   <li>参数校验：Mapper 层无注解；各上层服务在调用前均先校验 {@code Idempotency-Key} 格式及计算确定性载荷哈希。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>高并发同一幂等键同时到达时，两个事务均不会因唯一键约束报错，后续由 {@link #lockCommand} 借助行锁串行化执行。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniWechatService#execute}（{@code apply}/{@code review}/{@code revoke}）← {@code MiniWechatController}；</li>
     *       <li>{@code RecruitInvitationService#rotate} ← {@code MiniPublicController}（{@code POST /api/v1/staff/appointment-invitation}）；</li>
     *       <li>{@code VisitorAppointmentService#command}（{@code create}/{@code cancel}）← {@code MiniPublicController}（{@code POST /api/v1/public/appointments}、{@code POST /api/v1/public/appointments/{id}/cancel}）；</li>
     *       <li>测试类：{@code MyBatisPlusCompatibilityTest}、{@code MiniWechatServiceTest}、{@code VisitorAppointmentServiceTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <insert id="upsertCommand">}。</li>
     *   <li>下游交互：写入（或无副作用命中唯一键）数据库表 {@code channel_idempotency}。</li>
     *   <li>返回流向：无返回值（{@code void}）；紧接着调用 {@link #lockCommand} 获取加锁后的命令记录。</li>
     * </ul></p>
     *
     * @param scope  幂等作用域键（如 {@code "IDENTITY:7"}、{@code "STAFF:42"}）
     * @param action 业务动作编码（如 {@code "BINDING_APPLY"}、{@code "BINDING_APPROVE"}、{@code "BINDING_REVOKE"}、{@code "APPOINTMENT_INVITATION"}、{@code "APPOINTMENT_CREATE"}、{@code "APPOINTMENT_CANCEL"}）
     * @param key    客户端传入的请求头 {@code Idempotency-Key}
     * @param hash   归一化请求载荷的 SHA-256 十六进制摘要（64 位小写）
     */
    // 先占位再 FOR UPDATE 锁定，可把同一幂等键的并发重放请求安全串行化并防止覆盖原始 payload_hash
    void upsertCommand(@Param("scope") String scope, @Param("action") String action,
            @Param("key") String key, @Param("hash") String hash);

    /**
     * 悲观锁定并读取通道幂等命令记录以判定重放或载荷冲突
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT command_id,payload_hash,result_json FROM channel_idempotency WHERE scope_key=#{scope} AND action_code=#{action} AND idempotency_key=#{key} FOR UPDATE}，
     * 对幂等行加排他锁，使并发同键请求等待首个事务提交后读取其已固化的 {@code result_json}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；依赖上层 {@code @Transactional} 事务持有 {@code FOR UPDATE} 锁直至业务处理与 {@link #finishCommand} 完成。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>正常在 {@link #upsertCommand} 之后必定非空；若异常返回 {@code null}，上层服务（如 {@code VisitorAppointmentService#command}）抛出 HTTP 503；</li>
     *   <li>若记录中的 {@code hash} 与本次计算载荷摘要不一致，上层统一抛出 HTTP 409 冲突异常；</li>
     *   <li>若 {@code result != null}，说明先前已成功提交，上层直接走幂等重放分支并标记 {@code replayed=true}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：同 {@link #upsertCommand}（{@code MiniWechatService#execute}、{@code RecruitInvitationService#rotate}、{@code VisitorAppointmentService#command} 及相关测试类）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <select id="lockCommand" resultMap="Command">}。</li>
     *   <li>下游交互：加行锁读取数据库表 {@code channel_idempotency}。</li>
     *   <li>返回流向：返回 {@link Command} 投影对象，供上层对比 {@code payload_hash} 与 {@code result_json}。</li>
     * </ul></p>
     *
     * @param scope  幂等作用域键
     * @param action 业务动作编码
     * @param key    请求幂等键 {@code Idempotency-Key}
     * @return 锁定后的 {@link Command} 投影对象；未找到时返回 {@code null}
     */
    Command lockCommand(@Param("scope") String scope, @Param("action") String action, @Param("key") String key);

    /**
     * 回写幂等命令的 HTTP 状态码与序列化结果收据
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code UPDATE channel_idempotency SET http_status=#{status}, result_json=#{result} WHERE command_id=#{id}}，
     * 将首次执行的响应收据持久化，供后续网络超时重试时直接重放。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在业务写操作同一 {@code @Transactional} 事务末尾调用，若业务回滚则幂等结果与占位同步回滚，不会留下脏收据。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>在预约与邀请码场景中，仅保存最小稳定收据（如 {@code {"appointmentId":"..."}} 或 {@code {"invitationId":"..."}}），不直接缓存易过期的核销码，重放时再回查最新库状态；</li>
     *   <li>更新失败抛出 {@code DataAccessException} 触发整个命令事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：同 {@link #upsertCommand}（{@code MiniWechatService#execute}、{@code RecruitInvitationService#rotate}、{@code VisitorAppointmentService#command} 及相关测试类）。</li>
     *   <li>内部依赖：关联 {@code MiniIdentityMapper.xml} 中 {@code <update id="finishCommand">}。</li>
     *   <li>下游交互：更新数据库表 {@code channel_idempotency}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id     幂等命令主键 {@code command_id}
     * @param status 本次命令对应的业务/HTTP 状态码（如 {@code 200}、{@code 201}）
     * @param result 序列化后的 JSON 收据或响应数据字符串（写入 {@code result_json}）
     */
    void finishCommand(@Param("id") long id, @Param("status") int status, @Param("result") String result);

    /**
     * 微信外部身份实时投影领域记录（Java 17 {@code record}）
     *
     * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
     * <b>所属分层：</b>{@code Entity/Domain/DTO/VO}（Mapper 内嵌只读领域投影 {@code record}，对应 {@code MiniIdentityMapper.xml} 中 {@code <resultMap id="Identity">} 构造器映射）</p>
     *
     * <p><b>业务含义与适用场景：</b>
     * 封装 {@code sys_external_identity} 主表及关联生效绑定 ID 与员工实时认证版本，供登录签发、实时会话核验及绑定状态机使用。</p>
     *
     * <p><b>【调用总览】</b>
     * <ul>
     *   <li><b>上游调用方：</b>{@link MiniIdentityMapper#findIdentity}、{@link MiniIdentityMapper#selectIdentity}，以及消费方 {@code MiniWechatService}、{@code MiniSessionService}、{@code MiniSessionController}、{@code VisitorAppointmentService} 和相关单元测试。</li>
     *   <li><b>下游依赖：</b>映射 {@code sys_external_identity}、{@code auth_binding_request} 与 {@code sys_user} 查询列。</li>
     * </ul></p>
     *
     * @param id          外部身份主键，对应列 {@code sys_external_identity.identity_id}
     * @param staffId     已绑定员工用户主键（未绑定或已驳回/撤销时为 {@code null}），对应列 {@code sys_external_identity.user_id}
     * @param status      外部身份绑定链接状态，对应列 {@code sys_external_identity.link_status}；字典枚举值：{@code "VISITOR"}（访客态）、{@code "PENDING"}（绑定待核实）、{@code "VERIFIED"}（已核实绑定员工）、{@code "REVOKED"}（已撤销绑定）
     * @param bindingId   当前与 {@code staffId} 匹配的生效绑定申请主键（子查询取 {@code auth_binding_request} 中 {@code status='VERIFIED'} 的最大 {@code binding_request_id}；无有效绑定时为 {@code null}）
     * @param appId       微信应用 AppID，对应列 {@code sys_external_identity.app_id}
     * @param subjectId   外部平台主体标识（微信小程序 OpenID），对应列 {@code sys_external_identity.subject_id}
     * @param authVersion 所绑定活跃员工的实时认证版本号（子查询取 {@code sys_user.auth_version}，要求 {@code status='0' AND del_flag='0'}；未绑定或员工已停用/删除时为 {@code null}）
     */
    record Identity(long id, Long staffId, String status, Long bindingId, String appId, String subjectId, Long authVersion)
    {
    }

    /**
     * 教职工微信绑定申请视图领域记录（Java 17 {@code record}）
     *
     * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
     * <b>所属分层：</b>{@code Entity/Domain/DTO/VO}（Mapper 内嵌只读领域投影 {@code record}，对应 {@code MiniIdentityMapper.xml} 中 {@code <resultMap id="Binding">} 构造器映射）</p>
     *
     * <p><b>业务含义与适用场景：</b>
     * 封装 {@code auth_binding_request} 申请单与联表 {@code sys_user} 的员工账号、昵称和部门信息，供提交回执、后台审核队列、权限范围判定及乐观锁审核/撤销使用。</p>
     *
     * <p><b>【调用总览】</b>
     * <ul>
     *   <li><b>上游调用方：</b>{@link MiniIdentityMapper#selectBinding}、{@link MiniIdentityMapper#selectPendingBinding}、{@link MiniIdentityMapper#selectLatestBinding}、{@link MiniIdentityMapper#selectQueue}，以及消费方 {@code MiniWechatService}、{@code MiniSessionService}、{@code MiniSessionController} 和相关单元测试。</li>
     *   <li><b>下游依赖：</b>映射 {@code auth_binding_request} 与 {@code sys_user} 联表列。</li>
     * </ul></p>
     *
     * @param id         绑定申请记录主键，对应列 {@code auth_binding_request.binding_request_id}
     * @param identityId 申请关联的微信外部身份主键，对应列 {@code auth_binding_request.identity_id}
     * @param staffId    申请绑定的目标员工用户主键，对应列 {@code auth_binding_request.staff_user_id}
     * @param deptId     目标员工所属部门主键（用于审核员部门数据范围过滤，可能为 {@code null}），对应列 {@code sys_user.dept_id}
     * @param username   目标员工登录账号，对应列 {@code sys_user.user_name}
     * @param nickname   目标员工姓名/昵称，对应列 {@code sys_user.nick_name}
     * @param status     绑定申请审批状态，对应列 {@code auth_binding_request.status}；字典枚举值：{@code "PENDING"}（待核实）、{@code "VERIFIED"}（已核实通过）、{@code "REJECTED"}（已驳回）
     * @param reason     申请人提交的核实说明文本，对应列 {@code auth_binding_request.reason}
     * @param version    乐观锁版本号（每次审核状态更新递增 1），对应列 {@code auth_binding_request.version}
     */
    record Binding(long id, long identityId, long staffId, Long deptId, String username,
                   String nickname, String status, String reason, long version)
    {
    }

    /**
     * 通道幂等命令账本投影领域记录（Java 17 {@code record}）
     *
     * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
     * <b>所属分层：</b>{@code Entity/Domain/DTO/VO}（Mapper 内嵌只读领域投影 {@code record}，对应 {@code MiniIdentityMapper.xml} 中 {@code <resultMap id="Command">} 构造器映射）</p>
     *
     * <p><b>业务含义与适用场景：</b>
     * 封装 {@code channel_idempotency} 中已加行锁的命令记录，用于校验同一 {@code Idempotency-Key} 的请求载荷一致性并决定是首次执行还是重放已有结果。</p>
     *
     * <p><b>【调用总览】</b>
     * <ul>
     *   <li><b>上游调用方：</b>{@link MiniIdentityMapper#lockCommand}，以及消费方 {@code MiniWechatService#execute}、{@code RecruitInvitationService#rotate}、{@code VisitorAppointmentService#command} 和相关单元测试。</li>
     *   <li><b>下游依赖：</b>映射 {@code channel_idempotency} 表查询列。</li>
     * </ul></p>
     *
     * @param id     幂等命令记录主键，对应列 {@code channel_idempotency.command_id}
     * @param hash   首次请求写入的归一化载荷 SHA-256 十六进制摘要（用于防同键不同参数重放），对应列 {@code channel_idempotency.payload_hash}
     * @param result 已完成命令固化的 JSON 收据或响应体（首次占位尚未完成时为 {@code null}），对应列 {@code channel_idempotency.result_json}
     */
    record Command(long id, String hash, String result)
    {
    }
}
