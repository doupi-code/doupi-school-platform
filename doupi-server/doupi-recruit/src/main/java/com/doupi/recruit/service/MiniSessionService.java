package com.doupi.recruit.service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import com.doupi.common.core.domain.entity.SysDept;
import com.doupi.common.core.domain.entity.SysRole;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.MiniIdentityMapper.Identity;
import com.doupi.recruit.mapper.MiniIdentityMapper.Binding;
import com.doupi.framework.web.service.SysPermissionService;
import com.doupi.system.mapper.SysDeptMapper;
import com.doupi.system.service.ISysUserService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 微信小程序与后台统一实时会话解析及部门数据范围计算服务。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与统一认证会话模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 核心认证底座服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 摒弃“仅信任 Redis 令牌中登录瞬间快照权限”的弱校验方式，每次业务请求均基于 Spring Security 上下文中的主体标识实时回表核验账号激活状态、
 * 外部微信身份绑定一致性与角色权限集合，具体提供：
 * <ol>
 *   <li>实时有效教职工会话构建（{@link #current()}），包括动态追加微信端角色专属权限 {@code wx:admin} / {@code wx:teacher}；</li>
 *   <li>当前安全上下文原始 {@link LoginUser} 主体提取（{@link #principal()}）；</li>
 *   <li>外部微信身份实时核验（{@link #externalIdentity()}），对已绑定教职工强制比对 {@code VERIFIED} 状态、{@code staffId}、{@code bindingId} 与 {@code authVersion}；</li>
 *   <li>外部身份最近绑定申请查询（{@link #latestBinding(long)}）与账号激活状态判定（{@link #isActive(SysUser)}）；</li>
 *   <li>基于角色 {@code dataScope}（全部/自定义/本部门/本部门及子部门）的部门 ID 范围计算（{@link #scopeDeptIds(SysUser)}、{@link #scopeDeptIds(SysUser, String)}）。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link ISysUserService}：查询实时系统用户信息及关联角色权限；</li>
 *   <li>{@link SysPermissionService}：计算用户当前有效的菜单权限字符集合；</li>
 *   <li>{@link SysDeptMapper}：查询全部门、角色自定义授权部门及本部门下属子部门树；</li>
 *   <li>{@link MiniIdentityMapper}：查询 {@code sys_external_identity} 与 {@code auth_binding_request} 中的微信身份与绑定状态；</li>
 *   <li>Spring Security {@link SecurityContextHolder}：获取当前线程已认证的 {@link Authentication} 与 {@link LoginUser} 主体。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为 {@code doupi-recruit} 模块及小程序端所有鉴权、数据隔离与会话核验的统一基础服务，
 * 保障账号停用、角色变更、绑定撤销或修改密码升级 {@code authVersion} 后，存量令牌在下次请求时即刻失效或权限实时收紧。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniSessionController}（{@code GET /api/v1/auth/me}）：调用 {@link #current()}、{@link #principal()}、{@link #externalIdentity()}、{@link #latestBinding(long)}、{@link #scopeDeptIds(SysUser)}；</li>
 *       <li>{@code DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher}、{@code /api/v1/wx/dispatcher}）：调用 {@link #current()}、{@link #principal()}、{@link #externalIdentity()}；</li>
 *       <li>{@code MiniWechatService}：调用 {@link #isActive(SysUser)}、{@link #principal()}、{@link #externalIdentity()}、{@link #scopeDeptIds(SysUser, String)}；</li>
 *       <li>{@code RecruitLegacyWriteService}：调用 {@link #current()}、{@link #scopeDeptIds(SysUser, String)}；</li>
 *       <li>{@code VisitorAppointmentService}：调用 {@link #externalIdentity()}；</li>
 *       <li>单元测试：{@code LegacyBookingBoundaryTest}、{@code MiniGatewayBoundaryTest}、{@code MiniSessionControllerTest}、{@code MiniWechatServiceTest}、{@code RecruitLegacyWriteServiceTest}、{@code VisitorAppointmentServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link SecurityContextHolder}（读取当前线程认证主体）；</li>
 *       <li>{@link ISysUserService} → {@code SysUserMapper}（表 {@code sys_user}、{@code sys_role}）；</li>
 *       <li>{@link SysPermissionService} → {@code ISysMenuService}（表 {@code sys_menu}、{@code sys_role_menu}）；</li>
 *       <li>{@link SysDeptMapper}（表 {@code sys_dept}、{@code sys_role_dept}）；</li>
 *       <li>{@link MiniIdentityMapper}（表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class MiniSessionService
{
    /** 系统用户服务，用于实时查询员工账号信息及其最新角色权限列表 */
    private final ISysUserService users;
    /** 菜单权限计算服务，用于汇总用户所属激活角色的权限标识集合 */
    private final SysPermissionService permissions;
    /** 部门数据访问 Mapper，用于按数据权限策略展开可访问的部门 ID 集合 */
    private final SysDeptMapper departments;
    /** 小程序外部身份与绑定申请 Mapper */
    private final MiniIdentityMapper identities;

    /**
     * 构造小程序统一会话解析服务实例。
     *
     * <p><b>核心业务逻辑：</b>通过构造器注入用户、权限、部门与外部身份 4 个核心依赖组件。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无 Bean Validation 注解。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器或 {@code doupi-recruit} 相关单元测试直接构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：保存对下游 Service/Mapper 的不可变引用。</li>
     *   <li>返回流向：实例化后注入 {@code MiniSessionController}、{@code DoupiWxDispatcherController}、{@code MiniWechatService} 等组件。</li>
     * </ul></p>
     *
     * @param users       系统用户服务，不可为 {@code null}
     * @param permissions 菜单权限计算服务，不可为 {@code null}
     * @param departments 部门 Mapper，不可为 {@code null}
     * @param identities  外部身份与绑定 Mapper，不可为 {@code null}
     */
    public MiniSessionService(ISysUserService users, SysPermissionService permissions, SysDeptMapper departments,
            MiniIdentityMapper identities)
    {
        this.users = users;
        this.permissions = permissions;
        this.departments = departments;
        this.identities = identities;
    }

    /**
     * 解析并校验当前请求对应的实时有效教职工 {@link LoginUser} 会话。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link #principal()} 从 Spring Security 上下文获取令牌缓存主体；</li>
     *   <li>若主体为空、{@code userId == null} 或 {@code userId <= 0}（包含 {@code userId == 0} 的小程序访客态），直接返回 {@code null}；</li>
     *   <li>若主体关联了 {@code externalIdentityId}（经微信登录的员工），调用 {@link #externalIdentity()} 核验外部绑定与 {@code authVersion} 是否依然有效，失效则返回 {@code null}；</li>
     *   <li>调用 {@link ISysUserService#selectUserById(Long)} 实时读取数据库最新员工记录并校验 {@link #isActive(SysUser)}；</li>
     *   <li>调用 {@link SysPermissionService#getMenuPermission(SysUser)} 计算最新菜单权限集合，并遍历状态正常的激活角色，为 {@code admin} 与 {@code teacher} 额外注入 {@code wx:admin} / {@code wx:teacher} 微信网关权限标识；</li>
     *   <li>基于最新 {@link SysUser} 与实时权限集合构建并返回全新的 {@link LoginUser} 对象。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：本方法即身份与权限实时核验核心实现，调用方依据返回值是否为 {@code null} 判定是否具备有效员工会话。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未登录、小程序访客（{@code userId == 0}）、账号已停用/删除、或微信绑定已被撤销/版本变更时均返回 {@code null}；</li>
     *   <li>底层数据库不可用时向外抛出 {@link org.springframework.dao.DataAccessException}（由控制器统一转 503）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniSessionController#me}（{@code GET /api/v1/auth/me}）、{@code DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher}、{@code /api/v1/wx/dispatcher}）、{@code RecruitLegacyWriteService#staff}。</li>
     *   <li>内部依赖：{@link #principal()}、{@link #externalIdentity()}、{@link #isActive(SysUser)}、{@link #activeRoles(SysUser)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link ISysUserService#selectUserById(Long)} → {@code SysUserMapper} → 表 {@code sys_user}、{@code sys_role}；</li>
     *       <li>{@link SysPermissionService#getMenuPermission(SysUser)} → {@code ISysMenuService} → 表 {@code sys_menu}、{@code sys_role_menu}；</li>
     *       <li>若含外部身份：经 {@link #externalIdentity()} 查询 {@code sys_external_identity}、{@code auth_binding_request}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回包含实时权限的 {@link LoginUser} 给控制器或业务服务用于鉴权与业务审计（无有效员工身份时返回 {@code null}）。</li>
     * </ul></p>
     *
     * @return 实时有效的教职工 {@link LoginUser}；若未登录、为访客会话、账号失效或绑定失效则返回 {@code null}
     */
    public LoginUser current()
    {
        LoginUser cached = principal();
        // 访客令牌（userId==0）或已解绑/改密的微信员工令牌在此直接拦截，防止把访客或失效绑定误判为有效教职工
        if (cached == null || cached.getUserId() == null || cached.getUserId() <= 0
                || (cached.getExternalIdentityId() != null && externalIdentity() == null))
        {
            return null;
        }
        SysUser user = users.selectUserById(cached.getUserId());
        if (!isActive(user))
        {
            return null;
        }
        // 不直接使用令牌缓存中的权限集，而是按最新数据库角色实时重建权限，保证后台改权立即生效
        Set<String> currentPermissions = new HashSet<>(permissions.getMenuPermission(user));
        for (SysRole role : activeRoles(user))
        {
            // 微信端网关接口额外约定 wx:admin 与 wx:teacher 权限字符，仅对启用状态的角色生效
            if ("admin".equals(role.getRoleKey()) || "teacher".equals(role.getRoleKey()))
            {
                currentPermissions.add("wx:" + role.getRoleKey());
            }
        }
        return new LoginUser(user.getUserId(), user.getDeptId(), user, currentPermissions);
    }

    /**
     * 从 Spring Security 上下文中提取当前线程已认证的 {@link LoginUser} 原始主体。
     *
     * <p><b>核心业务逻辑：</b>
     * 读取 {@link SecurityContextHolder#getContext()} 中的 {@link Authentication}，当认证对象非空、已通过认证且主体类型为 {@link LoginUser} 时返回该实例，否则返回 {@code null}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：仅提取上下文主体，不做数据库激活状态或绑定版本校验（需实时校验请调用 {@link #current()} 或 {@link #externalIdentity()}）。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 匿名请求、未通过过滤器认证或主体非 {@link LoginUser}（如 {@code "anonymousUser"} 字符串）时安全返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #current()}、{@link #externalIdentity()}、{@code MiniSessionController#me}、{@code DoupiWxDispatcherController}、{@code MiniWechatService#apply}、{@code MiniWechatService#reviewer}。</li>
     *   <li>内部依赖：{@link SecurityContextHolder#getContext()}。</li>
     *   <li>下游交互：无数据库访问（纯内存线程上下文读取）。</li>
     *   <li>返回流向：返回令牌解析出的 {@link LoginUser} 供上层读取 {@code userId}、{@code externalIdentityId}、{@code verifiedPhone} 等会话元数据。</li>
     * </ul></p>
     *
     * @return 当前线程已认证的 {@link LoginUser}，未认证或类型不匹配时返回 {@code null}
     */
    public LoginUser principal()
    {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof LoginUser login ? login : null;
    }

    /**
     * 实时核验并返回当前会话关联的微信外部身份记录 {@link Identity}。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>通过 {@link #principal()} 获取当前登录主体，若为空或未携带 {@code externalIdentityId}（如纯后台账号密码登录）则返回 {@code null}；</li>
     *   <li>调用 {@link MiniIdentityMapper#selectIdentity(long, boolean)} 无锁实时查询外部身份及关联的生效 {@code bindingId}、员工 {@code authVersion}；</li>
     *   <li>若身份不存在或主体 {@code userId == null} 返回 {@code null}；</li>
     *   <li>若主体 {@code userId == 0}（小程序访客会话），直接返回该 {@link Identity}（访客在 {@code VISITOR}/{@code PENDING}/{@code REVOKED}/{@code VERIFIED} 状态下均保留其访客身份边界，不会自动提权）；</li>
     *   <li>若主体 {@code userId != 0}（已绑定教职工的微信会话），严格校验当前库中状态仍为 {@code "VERIFIED"}、绑定的 {@code staffId} 与会话 {@code userId} 一致、且 {@code bindingId} 与 {@code authVersion} 均与签发令牌时完全一致，任一不匹配则返回 {@code null}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（显式传 {@code lock = false}，不加行锁）。</li>
     *   <li>权限校验：用于区分“有效外部微信访客/员工会话”与“已撤销/失效会话”。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 当教职工在后台被撤销绑定（{@code link_status='REVOKED'} 或 {@code user_id=NULL}）、改绑其他账号、或账号被停用/删除/修改密码导致 {@code auth_version} 变化时，均返回 {@code null} 迫使旧员工令牌立即失效。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #current()}、{@code MiniSessionController#me}、{@code DoupiWxDispatcherController}、{@code MiniWechatService#apply}、{@code VisitorAppointmentService#actor}。</li>
     *   <li>内部依赖：{@link #principal()}。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#selectIdentity(long, boolean)} → {@code MiniIdentityMapper.xml#selectIdentity} → 查询表 {@code sys_external_identity}、{@code auth_binding_request}、{@code sys_user}。</li>
     *   <li>返回流向：返回实时 {@link Identity} 记录（或 {@code null}）用于访客预约鉴权、员工绑定状态展示及会话有效性判决。</li>
     * </ul></p>
     *
     * @return 校验通过的外部身份 {@link Identity}；非外部身份会话、记录缺失或员工绑定校验不通过时返回 {@code null}
     */
    public Identity externalIdentity()
    {
        LoginUser cached = principal();
        if (cached == null || cached.getExternalIdentityId() == null)
        {
            return null;
        }
        Identity identity = identities.selectIdentity(cached.getExternalIdentityId(), false);
        if (identity == null || cached.getUserId() == null)
        {
            return null;
        }
        // userId == 0 代表访客态签发的令牌：即便后台后来审批通过成为 VERIFIED，旧令牌也只保持访客权限不自动提权，必须重新登录换取 STAFF 令牌
        if (cached.getUserId() == 0)
        {
            return identity;
        }
        // 微信员工令牌必须同时匹配最新 VERIFIED 状态、绑定员工 ID、绑定单 ID 与账号认证版本号，任一撤销或变更即刻失效
        return "VERIFIED".equals(identity.status()) && Objects.equals(cached.getUserId(), identity.staffId())
                && cached.getExternalBindingId() != null && cached.getExternalBindingId().equals(identity.bindingId())
                && cached.getExternalAuthVersion() != null && cached.getExternalAuthVersion().equals(identity.authVersion())
                ? identity : null;
    }

    /**
     * 查询指定外部身份最近一次提交的教职工绑定申请记录。
     *
     * <p><b>核心业务逻辑：</b>直接委托 {@link MiniIdentityMapper#selectLatestBinding(long)} 按创建时间与主键倒序取最新一条绑定单。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：无注解（由上游调用方确保传入当前登录主体自身的 {@code identityId}）。</li>
     *   <li>参数校验：无注解；{@code identityId} 为有效正整数主键。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>该外部身份从未提交过绑定申请时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniSessionController#me}（{@code GET /api/v1/auth/me} 访客态回显 {@code bindingRequestId} 与 {@code lastBindingStatus}）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link MiniIdentityMapper#selectLatestBinding(long)} → {@code MiniIdentityMapper.xml#selectLatestBinding} → 查询表 {@code auth_binding_request} 关联 {@code sys_user}。</li>
     *   <li>返回流向：返回最新 {@link Binding} 记录（或 {@code null}）给 {@code MiniSessionController} 组装响应。</li>
     * </ul></p>
     *
     * @param identityId 外部身份主键 {@code identity_id}
     * @return 最近一条绑定申请记录 {@link Binding}，无记录时返回 {@code null}
     */
    public Binding latestBinding(long identityId)
    {
        return identities.selectLatestBinding(identityId);
    }

    /**
     * 判断系统用户账号当前是否处于可登录的正常激活状态。
     *
     * <p><b>核心业务逻辑：</b>核查用户对象非空、账号状态为正常（{@code status == "0"}）且未软删除（{@code delFlag == "0"}）。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；纯内存属性判定静态工具方法。</p>
     * <p><b>边界与异常处理：</b>入参 {@code user} 为 {@code null} 或状态字段为 {@code null} 时安全返回 {@code false}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #current()}、{@code MiniWechatService#issueSession}、{@code MiniWechatService#apply}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库交互。</li>
     *   <li>返回流向：返回布尔判定结果控制是否允许登录、会话延续或作为绑定目标账号。</li>
     * </ul></p>
     *
     * @param user 待检查的 {@link SysUser} 实体（可为 {@code null}）
     * @return {@code true} 表示账号有效可用；{@code false} 表示不存在、已停用或已删除
     */
    public static boolean isActive(SysUser user)
    {
        return user != null && "0".equals(user.getStatus()) && "0".equals(user.getDelFlag());
    }

    /**
     * 计算指定用户在所有激活角色下拥有的数据权限部门 ID 集合（不区分具体功能权限）。
     *
     * <p><b>核心业务逻辑：</b>提取 {@link #activeRoles(SysUser)} 后委托 {@link #scopeDeptIds(SysUser, List)} 展开部门 ID 并按字典序返回。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；无 Bean Validation（调用方须保证 {@code user} 非 {@code null}）。</p>
     * <p><b>边界与异常处理：</b>用户无激活角色或角色数据范围均为“仅本人（5）”时返回空集合。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniSessionController#me}（{@code GET /api/v1/auth/me} 返回 {@code scopeDeptIds}）。</li>
     *   <li>内部依赖：{@link #activeRoles(SysUser)}、{@link #scopeDeptIds(SysUser, List)}。</li>
     *   <li>下游交互：经内部方法调用 {@link SysDeptMapper} 查询表 {@code sys_dept}、{@code sys_role_dept}。</li>
     *   <li>返回流向：返回 {@link TreeSet} 部门 ID 字符串集合至会话详情响应。</li>
     * </ul></p>
     *
     * @param user 当前有效系统用户（不可为 {@code null}）
     * @return 有序部门 ID 字符串集合（如 {@code ["100", "101"]}）
     */
    public Set<String> scopeDeptIds(SysUser user)
    {
        return scopeDeptIds(user, activeRoles(user));
    }

    /**
     * 按指定功能权限字符过滤用户激活角色后，计算该权限对应的数据范围部门 ID 集合。
     *
     * <p><b>核心业务逻辑：</b>
     * 从 {@link #activeRoles(SysUser)} 中筛选出 {@code role.getPermissions()} 包含目标 {@code permission} 的角色子集，
     * 再交由 {@link #scopeDeptIds(SysUser, List)} 计算部门范围，防止用户因拥有其他业务的宽权限角色而在当前敏感业务中越权跨校区操作。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；无 Bean Validation（{@code user} 不可为 {@code null}）。</p>
     * <p><b>边界与异常处理：</b>
     * 若角色未加载权限集合（{@code role.getPermissions() == null}）或没有任何激活角色包含 {@code permission}，非超级管理员将得到空部门集合（超级管理员 {@code user.isAdmin()} 在底层仍拥有全校部门范围）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniWechatService#reviewer}（按 {@code identity:binding:approve} 计算绑定审核队列数据范围）、{@code RecruitLegacyWriteService#scope}/{@code readScope}（按 {@code recruit:*} 权限计算招生预约/邀请码校区范围）。</li>
     *   <li>内部依赖：{@link #activeRoles(SysUser)}、{@link #scopeDeptIds(SysUser, List)}。</li>
     *   <li>下游交互：经内部方法调用 {@link SysDeptMapper} 查询表 {@code sys_dept}、{@code sys_role_dept}。</li>
     *   <li>返回流向：返回该业务权限允许操作的部门/校区 ID 集合用于 SQL {@code IN} 过滤或单行越权校验。</li>
     * </ul></p>
     *
     * @param user       当前有效系统用户（不可为 {@code null}）
     * @param permission 目标业务权限标识（如 {@code "identity:binding:approve"}、{@code "recruit:appointment:edit"}）
     * @return 该权限允许访问的有序部门 ID 字符串集合
     */
    public Set<String> scopeDeptIds(SysUser user, String permission)
    {
        // 仅采纳同时持有目标功能权限的角色数据范围，隔离不同岗位角色之间的部门授权边界
        return scopeDeptIds(user, activeRoles(user).stream()
                .filter(role -> role.getPermissions() != null && role.getPermissions().contains(permission)).toList());
    }

    /**
     * 根据指定角色列表的 {@code dataScope} 策略汇总用户可访问的部门 ID 集合。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若用户为超级管理员（{@code user.isAdmin()}）或任一角色数据范围为 {@code "1"}（全部数据权限），查询全量部门并立即返回；</li>
     *   <li>否则遍历角色列表叠加部门集合：
     *     <ul>
     *       <li>{@code "2"}（自定义数据权限）：查询该角色在 {@code sys_role_dept} 中分配的部门 ID；</li>
     *       <li>{@code "3"}（本部门数据权限）：加入用户所属 {@code deptId}；</li>
     *       <li>{@code "4"}（本部门及以下数据权限）：加入用户所属 {@code deptId} 并递归加入其所有子部门 ID；</li>
     *       <li>其他值（如 {@code "5"} 仅本人数据权限）：不产生部门级授权范围。</li>
     *     </ul>
     *   </li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；内部私有策略展开方法。</p>
     * <p><b>边界与异常处理：</b>
     * 使用 {@link TreeSet} 自动去重并稳定排序；当非全校范围用户的 {@code deptId == null} 时跳过 {@code "3"}/{@code "4"} 避免空指针。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #scopeDeptIds(SysUser)}、{@link #scopeDeptIds(SysUser, String)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link SysDeptMapper#selectDeptList(SysDept)}、{@link SysDeptMapper#selectDeptListByRoleId(Long, boolean)}、{@link SysDeptMapper#selectChildrenDeptById(Long)} → 查询表 {@code sys_dept}、{@code sys_role_dept}。</li>
     *   <li>返回流向：返回以字符串形式存储的部门 ID 有序集合（符合 BIGINT 转字符串规范）。</li>
     * </ul></p>
     *
     * @param user  当前系统用户
     * @param roles 待参与数据范围计算的激活角色列表
     * @return 去重且按字典序排列的部门 ID 字符串集合
     */
    private Set<String> scopeDeptIds(SysUser user, List<SysRole> roles)
    {
        Set<String> result = new TreeSet<>();
        if (user.isAdmin() || roles.stream().anyMatch(role -> "1".equals(role.getDataScope())))
        {
            departments.selectDeptList(new SysDept()).forEach(dept -> result.add(dept.getDeptId().toString()));
            return result;
        }
        Long deptId = user.getDeptId();
        for (SysRole role : roles)
        {
            String scope = role.getDataScope();
            // dataScope 字典：1=全部, 2=自定义, 3=本部门, 4=本部门及以下, 5=仅本人(不授予部门范围)
            if ("2".equals(scope))
            {
                departments.selectDeptListByRoleId(role.getRoleId(), false).forEach(id -> result.add(id.toString()));
            }
            else if (deptId != null && ("3".equals(scope) || "4".equals(scope)))
            {
                result.add(deptId.toString());
                if ("4".equals(scope))
                {
                    departments.selectChildrenDeptById(deptId).forEach(dept -> result.add(dept.getDeptId().toString()));
                }
            }
        }
        return result;
    }

    /**
     * 过滤出用户名下状态为正常启用的角色列表。
     *
     * <p><b>核心业务逻辑：</b>仅保留 {@code "0".equals(role.getStatus())} 的激活角色，排除已停用角色对微信权限或数据范围的影响。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无权限注解；内部私有过滤辅助方法。</p>
     * <p><b>边界与异常处理：</b>当 {@code user.getRoles()} 为 {@code null} 时返回不可变空列表 {@code List.of()}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #current()}、{@link #scopeDeptIds(SysUser)}、{@link #scopeDeptIds(SysUser, String)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库交互（纯内存集合过滤）。</li>
     *   <li>返回流向：返回激活状态 {@link SysRole} 列表供权限注入与部门范围计算使用。</li>
     * </ul></p>
     *
     * @param user 当前系统用户（不可为 {@code null}）
     * @return 状态为 {@code "0"}（正常）的角色列表
     */
    private List<SysRole> activeRoles(SysUser user)
    {
        return user.getRoles() == null ? List.of() : user.getRoles().stream()
                .filter(role -> "0".equals(role.getStatus())).toList();
    }
}
