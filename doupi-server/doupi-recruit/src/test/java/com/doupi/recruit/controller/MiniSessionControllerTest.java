package com.doupi.recruit.controller;

import java.util.List;
import java.util.Map;
import java.util.Set;
import com.doupi.common.core.domain.entity.SysRole;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.framework.web.service.SysPermissionService;
import com.doupi.framework.web.service.TokenService;
import com.doupi.recruit.service.MiniSessionService;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.system.mapper.SysDeptMapper;
import com.doupi.system.service.ISysUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 统一登录会话查询与注销控制器单元测试。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与统一认证会话模块）<br>
 * <b>所属分层：</b>{@code 单元测试}（针对 {@code Controller} 层 {@link MiniSessionController} 及协作者 {@link MiniSessionService} 的集成单元测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 重点检验统一会话接口 {@code GET /api/v1/auth/me} 与 {@code POST /api/v1/auth/logout} 的实时安全性与状态一致性，涵盖：
 * <ol>
 *   <li><b>实时权限与账号状态核验：</b>{@code /me} 不采信令牌中缓存的旧角色权限，而是回表实时计算菜单权限、{@code wx:teacher}/{@code wx:admin} 角色标识与部门数据范围，账号停用立即返回 401；</li>
 *   <li><b>访客不自动提权与员工绑定即时失效：</b>审批通过变为 {@code VERIFIED} 后旧访客令牌（{@code userId=0}）仍保持 {@code VISITOR} 零权限态；已绑定教职工令牌在账号停用、{@code authVersion} 升级、绑定被 {@code REVOKED} 或 {@code bindingId} 更换后立即失效返回 401；</li>
 *   <li><b>单会话精确注销与存储异常暴露：</b>{@code /logout} 仅撤销当前令牌对应的单次会话，并在 Redis 删除失败抛出 {@link DataAccessResourceFailureException} 时保留当前安全上下文不静默吞异常，同时验证 {@code unavailable()} 兜底返回 503。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniSessionController}：被测 REST 控制器（直接测试 {@code me()}、{@code logout(LoginUser)}、{@code unavailable()}）；</li>
 *   <li>{@link MiniSessionService}：在前两个用例中采用真实实例配合 Mock Mapper/Service，联合验证会话实时解析逻辑；第三个用例采用 Mock 实例；</li>
 *   <li>{@link TokenService}、{@link ISysUserService}、{@link SysPermissionService}、{@link SysDeptMapper}、{@link MiniIdentityMapper}：通过 Mockito Mock 隔离外部 MySQL 与 Redis 访问；</li>
 *   <li>Spring Security {@link SecurityContextHolder}、Spring DAO {@link DataAccessResourceFailureException}、JUnit 5 与 Mockito。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为校园办公平台小程序端（访客/教职工双态）与后台会话管理的安全基线回归测试，
 * 验证“后台停用账号/改权/改密/撤销绑定后无需等待令牌自然过期即可实时阻断旧会话”的核心安全承诺。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器执行 {@code doupi-recruit} 单元测试（无生产代码引用本测试类）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniSessionController#me()}（{@code GET /api/v1/auth/me}）、{@link MiniSessionController#logout(LoginUser)}（{@code POST /api/v1/auth/logout}）、{@link MiniSessionController#unavailable()}；</li>
 *       <li>真实 {@link MiniSessionService} → Mock {@link ISysUserService}、{@link SysPermissionService}、{@link SysDeptMapper}、{@link MiniIdentityMapper}（模拟 {@code sys_user}、{@code sys_role}、{@code sys_menu}、{@code sys_dept}、{@code sys_external_identity} 读取行为）；</li>
 *       <li>Mock {@link TokenService#delLoginUser(String)}（模拟 Redis 单会话删除及存储异常）与 {@link SecurityContextHolder}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class MiniSessionControllerTest
{
    /**
     * 每个测试用例执行完毕后清理当前线程的 Spring Security 安全上下文。
     *
     * <p><b>核心业务逻辑：</b>调用 {@link SecurityContextHolder#clearContext()} 清除测试期间写入的认证主体。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>JUnit 5 {@code @AfterEach} 生命周期清理钩子，不涉及事务、权限或参数校验。</p>
     * <p><b>入参 / 返回值 / 边界说明：</b>无入参、无返回值（{@code void}）；防止测试线程复用时将上一个用例的 {@link LoginUser} 认证态污染到后续测试用例。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 引擎在每个 {@code @Test} 方法结束（无论成功或异常）后自动回调。</li>
     *   <li>内部依赖：{@link SecurityContextHolder#clearContext()}。</li>
     *   <li>下游交互：清理线程局部变量（ThreadLocal）中的 {@code SecurityContext}，无数据库或 Redis 交互。</li>
     *   <li>返回流向：无返回值。</li>
     * </ul></p>
     */
    @AfterEach
    void clearSecurityContext()
    {
        SecurityContextHolder.clearContext();
    }

    /**
     * 验证 {@code /me} 接口严格采信实时数据库账号状态、实时角色权限及部门数据范围，而非令牌缓存快照。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>向 {@link SecurityContextHolder} 注入携带旧缓存权限 {@code "wx:admin"}、旧 {@code deptId=3} 的 {@link LoginUser}（{@code userId=42}）；</li>
     *   <li>通过 Mock {@link ISysUserService#selectUserById(Long)} 返回最新在职员工（{@code deptId=5}、{@code status="0"}、{@code delFlag="0"}、激活角色 {@code roleKey="teacher"} 且 {@code dataScope="3"} 本部门范围），
     *       并通过 Mock {@link SysPermissionService#getMenuPermission} 返回 {@code "recruit:appointment:list"}；</li>
     *   <li>组装真实 {@link MiniSessionService} 与 {@link MiniSessionController}，首次调用 {@code controller.me()}：
     *     <ul>
     *       <li>断言返回 HTTP 200；</li>
     *       <li>断言 {@code userId="42"}、{@code deptId="5"}（均为 BIGINT 字符串格式，且取最新部门 5 而非缓存 3）；</li>
     *       <li>断言 {@code permissions} 为 {@code {"recruit:appointment:list", "wx:teacher"}}（旧缓存 {@code wx:admin} 已被淘汰，实时派生 {@code wx:teacher}）；</li>
     *       <li>断言 {@code scopeDeptIds} 为 {@code {"5"}}（对应 {@code dataScope="3"} 本部门数据范围）；</li>
     *     </ul>
     *   </li>
     *   <li>将同一员工实体的 {@code status} 改为 {@code "1"}（停用）后再次调用 {@code controller.me()}，断言立即返回 HTTP {@code 401}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 测试方法本身无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 验证生产端点 {@code GET /api/v1/auth/me} 在无事务只读查询下通过 {@link MiniSessionService#current()} 完成账号与权限实时刷新。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}；</li>
     *   <li>异常与边界：覆盖“令牌快照滞后于数据库角色/部门变更”及“账号在令牌有效期内被管理员停用”两类关键状态边界；断言失败抛出 {@link AssertionError}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：真实 {@link MiniSessionService}（{@code current()}、{@code principal()}、{@code scopeDeptIds(SysUser)}）、Mockito Mock、JUnit {@code assertEquals}。</li>
     *   <li>下游交互：调用 {@link MiniSessionController#me()}（{@code GET /api/v1/auth/me}）→ {@link MiniSessionService#current()} →
     *       Mock {@link ISysUserService#selectUserById(Long)}（对应 {@code sys_user}/{@code sys_role} 表）与 Mock {@link SysPermissionService#getMenuPermission(SysUser)}（对应 {@code sys_menu} 表）。</li>
     *   <li>返回流向：校验 {@code ResponseEntity<ApiV1Response>} 的 HTTP 状态码及 {@code data} Map 中的 {@code userId}、{@code deptId}、{@code permissions}、{@code scopeDeptIds}。</li>
     * </ul></p>
     */
    @Test
    void meUsesLiveAccountStatusPermissionsAndDepartmentScope()
    {
        // 故意在令牌主体中放入过时的 deptId=3 与 wx:admin 权限，验证后续必须以数据库实时查询结果为准
        var cached = new LoginUser(42L, 3L, new SysUser(42L), Set.of("wx:admin"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(cached, null, List.of()));

        var users = mock(ISysUserService.class);
        var permissions = mock(SysPermissionService.class);
        var live = new SysUser(42L);
        live.setDeptId(5L);
        // "0" 表示账号正常、未删除
        live.setStatus("0");
        live.setDelFlag("0");
        var teacher = new SysRole();
        teacher.setRoleKey("teacher");
        teacher.setStatus("0");
        // dataScope="3" 代表仅限本部门数据权限
        teacher.setDataScope("3");
        live.setRoles(List.of(teacher));
        when(users.selectUserById(42L)).thenReturn(live);
        when(permissions.getMenuPermission(live)).thenReturn(Set.of("recruit:appointment:list"));

        var service = new MiniSessionService(users, permissions, mock(SysDeptMapper.class), mock(MiniIdentityMapper.class));
        var controller = new MiniSessionController(service, mock(TokenService.class));
        var response = controller.me();
        assertEquals(200, response.getStatusCode().value());
        var data = (Map<?, ?>) response.getBody().data();
        // BIGINT 主键按约定序列化为字符串；deptId 与 permissions 均来自实时 live 用户而非缓存快照
        assertEquals("42", data.get("userId"));
        assertEquals("5", data.get("deptId"));
        assertEquals(Set.of("recruit:appointment:list", "wx:teacher"), data.get("permissions"));
        assertEquals(Set.of("5"), data.get("scopeDeptIds"));
        // 模拟后台停用账号（status="1"）：存量有效令牌在下一次 /me 请求时即刻失效
        live.setStatus("1");
        assertEquals(401, controller.me().getStatusCode().value());
    }

    /**
     * 验证已审批通过的访客旧令牌不会自动提权为教职工，且已绑定教职工令牌在绑定撤销或版本变化后即刻失效。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li><b>阶段一（访客令牌防越权自动提权）：</b>
     *     <ul>
     *       <li>构造 {@code userId=0}、{@code externalIdentityId=12} 的访客 {@link LoginUser} 并写入安全上下文；</li>
     *       <li>Mock {@link MiniIdentityMapper#selectIdentity(long, boolean)} 返回最新库中已通过审批的记录（{@code staffId=42}、{@code status="VERIFIED"}、{@code bindingId=17}、{@code authVersion=1}）；</li>
     *       <li>调用 {@code controller.me()} 与 {@code sessionService.current()}，断言仍保持 {@code kind="VISITOR"}、{@code bindingStatus="VERIFIED"}、{@code permissions={}} 且 {@code current()} 返回 {@code null}（必须重新登录才能换取 STAFF 令牌）；</li>
     *     </ul>
     *   </li>
     *   <li><b>阶段二（教职工微信会话多维度即时吊销校验）：</b>
     *     <ul>
     *       <li>切换为正常签发的微信员工令牌（{@code userId=42}、{@code externalIdentityId=12}、{@code externalBindingId=17}、{@code externalAuthVersion=1}），且库中员工正常、外部身份匹配，首次 {@code controller.me()} 返回 {@code 200}；</li>
     *       <li>员工账号 {@code status} 变为 {@code "1"}（停用）→ {@code controller.me()} 返回 {@code 401}；</li>
     *       <li>恢复员工正常态，但库中 {@code authVersion} 升为 {@code 3}（如改密或管理员强制下线）→ 与令牌 {@code 1} 不匹配，返回 {@code 401}；</li>
     *       <li>库中绑定状态变为 {@code "REVOKED"}（{@code staffId=null, bindingId=null, authVersion=null}）→ 返回 {@code 401}；</li>
     *       <li>库中恢复 {@code "VERIFIED"} 但 {@code bindingId} 变更为新绑定单 {@code 18}（解绑后重新绑定）→ 旧绑定 {@code 17} 令牌返回 {@code 401}。</li>
     *     </ul>
     *   </li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 测试方法本身无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 验证 {@link MiniSessionService#externalIdentity()} 与 {@link MiniSessionController#me()} 在无锁只读查询下对 {@code VERIFIED}/{@code staffId}/{@code bindingId}/{@code authVersion} 的四重一致性校验。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}；</li>
     *   <li>异常与边界：全面覆盖外部身份状态机转换（访客待审→已通过不自动升权、账号停用、{@code authVersion} 递增、{@code REVOKED} 撤销、{@code bindingId} 重绑）引起的旧会话失效边界。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：真实 {@link MiniSessionService}（{@code current()}、{@code principal()}、{@code externalIdentity()}、{@code latestBinding(long)}、{@code scopeDeptIds(SysUser)}）、Mockito Mock、JUnit assertions。</li>
     *   <li>下游交互：调用 {@link MiniSessionController#me()}（{@code GET /api/v1/auth/me}）与 {@link MiniSessionService#current()} →
     *       Mock {@link MiniIdentityMapper#selectIdentity(long, boolean)}（对应 {@code sys_external_identity}/{@code auth_binding_request} 表）、Mock {@link ISysUserService#selectUserById(Long)}（对应 {@code sys_user} 表）及 Mock {@link SysPermissionService#getMenuPermission(SysUser)}。</li>
     *   <li>返回流向：校验响应 {@code data} 字段与 HTTP 状态码（200/401）及 {@code sessionService.current()} 返回 {@code null}。</li>
     * </ul></p>
     */
    @Test
    void approvedVisitorDoesNotUpgradeAndRevokedStaffCannotReuseOldBinding()
    {
        var users = mock(ISysUserService.class);
        var permissions = mock(SysPermissionService.class);
        var identities = mock(MiniIdentityMapper.class);
        var departmentMapper = mock(SysDeptMapper.class);
        var sessionService = new MiniSessionService(users, permissions, departmentMapper, identities);
        var controller = new MiniSessionController(sessionService, mock(TokenService.class));
        // 构造 userId=0 的访客令牌，即使库中绑定申请已审批为 VERIFIED(staffId=42)，旧令牌也不得直接升级为教职工权限
        var visitor = new LoginUser(0L, 0L, new SysUser(0L), Set.of());
        visitor.setExternalIdentityId(12L);
        when(identities.selectIdentity(12, false))
                .thenReturn(new MiniIdentityMapper.Identity(12, 42L, "VERIFIED", 17L, "app", "subject", 1L));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(visitor, null, List.of()));
        var data = (Map<?, ?>) controller.me().getBody().data();
        assertEquals("VISITOR", data.get("kind"));
        // bindingStatus 回显 VERIFIED 供前端提示“绑定已通过，请重新登录切换员工态”，但权限保持为空且 current() 为 null
        assertEquals("VERIFIED", data.get("bindingStatus"));
        assertEquals(Set.of(), data.get("permissions"));
        assertNull(sessionService.current());

        // 切换为已绑定员工重新登录后签发的 STAFF 令牌，记录签发时刻的 bindingId=17 与 authVersion=1
        var issued = new LoginUser(42L, 5L, new SysUser(42L), Set.of());
        issued.setExternalIdentityId(12L);
        issued.setExternalBindingId(17L);
        issued.setExternalAuthVersion(1L);
        var active = new SysUser(42L);
        active.setStatus("0");
        active.setDelFlag("0");
        when(users.selectUserById(42L)).thenReturn(active);
        when(permissions.getMenuPermission(active)).thenReturn(Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(issued, null, List.of()));
        // 基准场景：员工在职且绑定关系、版本号完全匹配，/me 返回 200
        assertEquals(200, controller.me().getStatusCode().value());
        // 边界 1：员工账号停用 -> 立即 401
        active.setStatus("1");
        assertEquals(401, controller.me().getStatusCode().value());
        active.setStatus("0");
        // 边界 2：账号 authVersion 升级（如修改密码或强制踢下线）-> 版本不一致返回 401
        when(identities.selectIdentity(12, false))
                .thenReturn(new MiniIdentityMapper.Identity(12, 42L, "VERIFIED", 17L, "app", "subject", 3L));
        assertEquals(401, controller.me().getStatusCode().value());
        // 边界 3：绑定关系被管理员撤销为 REVOKED -> 返回 401
        when(identities.selectIdentity(12, false))
                .thenReturn(new MiniIdentityMapper.Identity(12, null, "REVOKED", null, "app", "subject", null));
        assertEquals(401, controller.me().getStatusCode().value());
        // 边界 4：撤销后重绑产生新的 bindingId=18 -> 持有旧 bindingId=17 的历史令牌不得复活，仍返回 401
        when(identities.selectIdentity(12, false))
                .thenReturn(new MiniIdentityMapper.Identity(12, 42L, "VERIFIED", 18L, "app", "subject", 1L));
        assertEquals(401, controller.me().getStatusCode().value());
    }

    /**
     * 验证注销接口仅撤销当前会话令牌，且在底层存储异常时不误清安全上下文并能映射为 503。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>构造携带 {@code token="current-session"} 的 {@link LoginUser} 并写入 {@link SecurityContextHolder}；</li>
     *   <li>对 Mock {@link TokenService#delLoginUser("current-session")} 打桩为“第 1 次调用抛出 {@link DataAccessResourceFailureException}，第 2 次调用正常完成”；</li>
     *   <li>首次直接调用 {@link MiniSessionController#logout(LoginUser)}：
     *     <ul>
     *       <li>断言抛出 {@link DataAccessResourceFailureException}（交由 Spring MVC {@code @ExceptionHandler} 处理，Controller 自身不吞异常）；</li>
     *       <li>断言 {@link SecurityContextHolder} 中的认证主体未被清空（失败回滚语义，避免误认为已注销）；</li>
     *     </ul>
     *   </li>
     *   <li>直接调用控制器异常处理器 {@link MiniSessionController#unavailable()}，断言返回 HTTP {@code 503}；</li>
     *   <li>再次调用 {@link MiniSessionController#logout(LoginUser)} 成功路径：
     *     <ul>
     *       <li>断言响应数据为 {@code {"revoked": true}}；</li>
     *       <li>通过 {@code verify(tokens, times(2)).delLoginUser("current-session")} 确认仅按当前 {@code token} 撤销会话；</li>
     *       <li>断言 {@link SecurityContextHolder} 认证上下文已被清空为 {@code null}。</li>
     *     </ul>
     *   </li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 测试方法本身无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 验证生产端点 {@code POST /api/v1/auth/logout} 及其 {@code @ExceptionHandler(DataAccessException.class)} 兜底方法 {@code unavailable()} 的行为。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}；</li>
     *   <li>异常与边界：直接调用方法时 {@link DataAccessResourceFailureException} 会向外抛出（Spring Web 容器运行时会转发至 {@link MiniSessionController#unavailable()} 返回 503）；通过连续两次调用验证“异常不误删上下文 + 恢复后可重试注销成功”。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：Mockito {@code mock}/{@code doThrow}/{@code verify}、JUnit {@code assertThrows}/{@code assertEquals}/{@code assertNull}。</li>
     *   <li>下游交互：调用 {@link MiniSessionController#logout(LoginUser)}（{@code POST /api/v1/auth/logout}）与 {@link MiniSessionController#unavailable()} →
     *       Mock {@link TokenService#delLoginUser(String)}（对应生产中删除 Redis 单会话缓存键，无数据库表操作）及 {@link SecurityContextHolder#clearContext()}。</li>
     *   <li>返回流向：校验首次调用抛出异常与认证残留、{@code unavailable()} 返回 503、二次调用返回 {@code {"revoked": true}} 且清空线程上下文。</li>
     * </ul></p>
     */
    @Test
    void logoutOnlyRevokesTheCurrentSessionAndReportsStorageFailure()
    {
        var tokens = mock(TokenService.class);
        var controller = new MiniSessionController(mock(MiniSessionService.class), tokens);
        var current = new LoginUser(42L, 5L, new SysUser(42L), Set.of());
        current.setToken("current-session");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(current, null, List.of()));
        // 模拟首次注销时 Redis 不可用抛出 DataAccessResourceFailureException，第二次重试恢复正常
        doThrow(new DataAccessResourceFailureException("unavailable")).doNothing().when(tokens)
                .delLoginUser("current-session");

        // 存储失败时异常必须向外抛出以便 MVC 转为 503，且在删缓存成功前不得提前清除 SecurityContext
        assertThrows(DataAccessResourceFailureException.class, () -> controller.logout(current));
        assertEquals(current, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        // 验证控制器级 @ExceptionHandler(DataAccessException.class) 响应为 503 服务暂不可用
        assertEquals(503, controller.unavailable().getStatusCode().value());
        // 恢复后重试注销：仅删除当前 token "current-session" 并清空 SecurityContext
        assertEquals(Map.of("revoked", true), controller.logout(current).getBody().data());
        verify(tokens, org.mockito.Mockito.times(2)).delLoginUser("current-session");
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}