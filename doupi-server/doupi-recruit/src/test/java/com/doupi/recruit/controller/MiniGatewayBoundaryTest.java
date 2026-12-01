package com.doupi.recruit.controller;

import java.util.List;
import java.util.Map;
import java.util.Set;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.handler.WxActionHandlerRegistry;
import com.doupi.recruit.service.MiniSessionService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 微信小程序统一分发网关鉴权边界与 v1 响应信封单元测试。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code 单元测试}（针对 {@code Controller} 层 {@link DoupiWxDispatcherController} 安全与协议边界的测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 围绕微信网关的两大核心安全边界开展验证：
 * <ol>
 *   <li><b>匿名白名单边界（{@code dispatch}）：</b>即使某个处理器声明 {@code isAuthRequired() == false}，
 *       网关仍强制以控制器静态集合 {@code PUBLIC_ACTIONS} / {@code DISABLED_ACTIONS} 实施双重门禁，
 *       确保未登录请求仅能触达明确公开的 Action，管理动作返回 401 且不能靠请求体中的 {@code _userId}/{@code role} 越权，
 *       已停用旧认证动作统一拦截为 503；</li>
 *   <li><b>v1 下线动作与员工越权边界（{@code dispatchV1}）：</b>验证下线预约查询返回标准 410 {@link com.doupi.common.core.domain.ApiV1Response} 信封
 *       （含非空 {@code traceId}、{@code replayed=false}、{@code data=null}，且无视载荷中的伪造参数），
 *       同时验证仅有 {@code wx:teacher} 权限的教师调用管理员动作（{@code appointment.adminCancel}）被拒绝为 403。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link DoupiWxDispatcherController}：被测网关控制器（测试 {@code dispatch} 与 {@code dispatchV1}）；</li>
 *   <li>{@link WxActionHandlerRegistry} 与 {@link AbstractWxActionHandler}：真实构造路由注册中心并挂载匿名桩处理器；</li>
 *   <li>{@link MiniSessionService}：通过 Mockito Mock 控制当前登录教职工主体与权限集合；</li>
 *   <li>{@link SysUser}、{@link LoginUser}：模拟已登录教师账号与微信角色权限；</li>
 *   <li>JUnit 5（{@link Test}、{@link org.junit.jupiter.api.Assertions}）与 Mockito。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 防护旧版小程序/Web RPC 网关免受“处理器误设为免鉴权导致管理接口裸奔”、“前端伪造 {@code _userId}/{@code openid} 提权”及
 * “普通教职工越权执行管理员操作”等高风险安全漏洞。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器执行 {@code doupi-recruit} 单元测试（无生产代码调用本测试类）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link WxActionHandlerRegistry#registerHandlers(List)}（注册内存匿名测试处理器）；</li>
 *       <li>{@link DoupiWxDispatcherController#dispatch(Map)}（对应 {@code POST /api/wx/dispatcher}）与 {@link DoupiWxDispatcherController#dispatchV1(Map)}（对应 {@code POST /api/v1/wx/dispatcher}）；</li>
 *       <li>Mock {@link MiniSessionService#current()}（模拟无登录态或 {@code wx:teacher} 教师会话）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class MiniGatewayBoundaryTest
{
    /**
     * 验证未登录状态下仅显式位于 {@code PUBLIC_ACTIONS} 的动作可到达处理器，管理与停用动作均被网关门禁拦截。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>构建真实 {@link WxActionHandlerRegistry} 并注册一个刻意将 {@code isAuthRequired()} 设为 {@code false} 的匿名 {@link AbstractWxActionHandler}，
     *       故意同时认领公开动作（{@code campus.summary}）、敏感管理动作（{@code campus.adminDetail}、{@code appointment.adminCancel}）与已停用登录动作（{@code auth.login}）；</li>
     *   <li>注入返回 {@code null} 会话的 Mock {@link MiniSessionService}，组装 {@link DoupiWxDispatcherController}；</li>
     *   <li>调用 {@link DoupiWxDispatcherController#dispatch(Map)} 依次验证：
     *     <ul>
     *       <li>{@code campus.summary}：命中 {@code PUBLIC_ACTIONS} 且处理器免鉴权，成功执行并返回 {@code data="handled"}；</li>
     *       <li>{@code campus.adminDetail}：不在 {@code PUBLIC_ACTIONS}，即便处理器声称免鉴权仍被网关拦截返回 {@code errCode=401}；</li>
     *       <li>{@code appointment.adminCancel}（携带伪造 {@code role=admin, _userId=1}）：网关剔除保留字段并强制鉴权，未登录返回 {@code errCode=401}；</li>
     *       <li>{@code auth.login}（携带手机号与未核验验证码）：命中 {@code DISABLED_ACTIONS}，在鉴权前即短路返回 {@code errCode=503}。</li>
     *     </ul>
     *   </li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 测试方法本身不涉及 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 验证生产方法 {@code DoupiWxDispatcherController#dispatch} 内部 {@code execute()} 的双重门禁（{@code !PUBLIC_ACTIONS.contains(action) || handler.isAuthRequired()}）与 {@code DISABLED_ACTIONS} 拦截机制。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}；</li>
     *   <li>异常与边界：模拟“开发者误将管理/登录 Action 的 Handler 配成免认证”的最坏情况，证明网关静态白名单兜底有效；若任一断言失败抛出 {@link AssertionError}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：{@link WxActionHandlerRegistry#registerHandlers(List)}、匿名 {@link AbstractWxActionHandler}、Mockito {@code mock}、JUnit {@code assertEquals}。</li>
     *   <li>下游交互：调用 {@link DoupiWxDispatcherController#dispatch(Map)}（{@code POST /api/wx/dispatcher}）→ {@code execute(Map, String)} →
     *       {@link WxActionHandlerRegistry#getHandler(String)} → 仅 {@code campus.summary} 实际触达测试 Handler 的 {@code handle()}，其余均在网关层拦截（Mock {@code MiniSessionService#current()} 返回 {@code null}，无真实数据库/Redis 交互）。</li>
     *   <li>返回流向：旧版扁平响应 Map 中的 {@code data} 与 {@code errCode} 传入 {@code assertEquals} 完成断言。</li>
     * </ul></p>
     */
    @Test
    void onlyExplicitPublicActionsReachHandlersWithoutAnAuthenticatedActor()
    {
        WxActionHandlerRegistry registry = new WxActionHandlerRegistry();
        // 故意构造一个声明“免认证”的混合处理器，用以测试即使 Handler 配置宽松，网关白名单仍能守住安全底线
        registry.registerHandlers(List.of(new AbstractWxActionHandler()
        {
            @Override
            public List<String> getActions()
            {
                return List.of("campus.summary", "campus.adminDetail", "appointment.adminCancel", "auth.login");
            }

            @Override
            public boolean isAuthRequired()
            {
                // 刻意返回 false，验证网关不会仅凭 Handler 自身声明就放行非 PUBLIC_ACTIONS 动作
                return false;
            }

            @Override
            public Object handle(Map<String, Object> payload, LoginUser actor)
            {
                return "handled";
            }
        }));
        DoupiWxDispatcherController controller = new DoupiWxDispatcherController(registry, mock(MiniSessionService.class));
        // 1. 显式白名单公开动作允许匿名放行并执行 Handler
        assertEquals("handled", controller.dispatch(Map.of("action", "campus.summary")).get("data"));
        // 2. 非白名单管理动作即使 Handler 声明免鉴权，网关仍强制要求登录并返回 401
        assertEquals(401, controller.dispatch(Map.of("action", "campus.adminDetail")).get("errCode"));
        // 3. 载荷中伪造 role=admin 与 _userId=1 无法绕过网关鉴权，仍返回 401
        assertEquals(401, controller.dispatch(Map.of("action", "appointment.adminCancel",
                "payload", Map.of("role", "admin", "_userId", "1"))).get("errCode"));
        // 4. 已停用的旧版登录动作命中 DISABLED_ACTIONS，直接返回 503 等待微信实名验证服务接入
        assertEquals(503, controller.dispatch(Map.of("action", "auth.login",
                "payload", Map.of("phone", "13800000000", "code", "unverified"))).get("errCode"));
    }

    /**
     * 验证 v1 网关对下线按手机号查单动作返回标准 410 {@code ApiV1Response} 信封，并拦截普通教师越权执行管理员取消动作。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>向 {@link WxActionHandlerRegistry} 注册包含 {@code appointment.queryByPhone} 与 {@code appointment.adminCancel} 的测试处理器；</li>
     *   <li>构造 {@code userId=42}、{@code deptId=5}、仅持有 {@code "wx:teacher"} 权限的教师 {@link LoginUser}，通过 Mock {@link MiniSessionService#current()} 注入；</li>
     *   <li>携带伪造字段（{@code phone}、{@code parentPhone}、{@code openid}、{@code _userId}）调用 {@link DoupiWxDispatcherController#dispatchV1(Map)} 请求 {@code appointment.queryByPhone}；</li>
     *   <li>断言响应 HTTP 状态码为 {@code 410}，响应体 {@link com.doupi.common.core.domain.ApiV1Response} 非空且满足 {@code code=410}、{@code traceId != null}、{@code replayed=false}、{@code data=null}；</li>
     *   <li>随后以同一名教师身份调用 {@code appointment.adminCancel}，断言网关因缺少 {@code wx:admin} 权限而拒绝并返回 HTTP {@code 403}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 测试方法本身不涉及 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 验证生产方法 {@code DoupiWxDispatcherController#dispatchV1} 的 {@code RETIRED_BOOKING_ACTIONS} 拦截、{@code ApiV1Response} 信封组装及 {@code hasAccess} 对 {@code appointment.adminCancel} 的硬编码 {@code wx:admin} 校验。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}；</li>
     *   <li>异常与边界：即使处理器已在注册表中注册且请求携带已认证教师身份与伪造身份参数，{@code appointment.queryByPhone} 仍以 410 终止；教师角色（非管理员）执行高危管理员动作必须稳定返回 403。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：{@link WxActionHandlerRegistry#registerHandlers(List)}、匿名 {@link AbstractWxActionHandler}、Mockito {@code mock}/{@code when}、JUnit assertions。</li>
     *   <li>下游交互：调用 {@link DoupiWxDispatcherController#dispatchV1(Map)}（{@code POST /api/v1/wx/dispatcher}）→ {@code execute(Map, String)} →
     *       首次请求在 {@code RETIRED_BOOKING_ACTIONS} 短路返回 410；二次请求调用 Mock {@link MiniSessionService#current()} 并经 {@code hasAccess} 校验失败返回 403（均未实际执行 {@code handler.handle}，无真实数据库/Redis 交互）。</li>
     *   <li>返回流向：解析 {@code ResponseEntity<ApiV1Response>} 的状态码与信封字段（{@code code}、{@code traceId}、{@code replayed}、{@code data}）并断言校验。</li>
     * </ul></p>
     */
    @Test
    void v1RetiredPhoneLookupReturnsTheStandardGoneEnvelope()
    {
        WxActionHandlerRegistry registry = new WxActionHandlerRegistry();
        // 即使注册表中仍存在对应处理器，网关也必须在分发前对下线动作与越权动作做好隔离
        registry.registerHandlers(List.of(new AbstractWxActionHandler()
        {
            @Override
            public List<String> getActions()
            {
                return List.of("appointment.queryByPhone", "appointment.adminCancel");
            }

            @Override
            public Object handle(Map<String, Object> payload, LoginUser actor)
            {
                return payload;
            }
        }));
        SysUser staff = new SysUser(42L);
        staff.setPhonenumber("13800000042");
        MiniSessionService sessions = mock(MiniSessionService.class);
        // 模拟仅拥有教师角色（wx:teacher）而不含 wx:admin 权限的已登录教职工
        when(sessions.current()).thenReturn(new LoginUser(42L, 5L, staff, Set.of("wx:teacher")));
        DoupiWxDispatcherController controller = new DoupiWxDispatcherController(registry, sessions);
        // 携带伪造的他人手机号、openid 与 _userId 请求已下线的按手机号查询动作
        var reply = controller.dispatchV1(Map.of("action", "appointment.queryByPhone", "payload",
                Map.of("phone", "13800000001", "parentPhone", "13800000001", "openid", "forged", "_userId", 1)));
        // 校验 HTTP 状态码与新版 ApiV1Response 标准信封各字段
        assertEquals(410, reply.getStatusCode().value());
        var envelope = reply.getBody();
        assertNotNull(envelope);
        assertEquals(410, envelope.code());
        assertNotNull(envelope.traceId());
        assertFalse(envelope.replayed());
        org.junit.jupiter.api.Assertions.assertNull(envelope.data());
        // 验证高危管理员动作 appointment.adminCancel 硬性要求 wx:admin，普通教师调用返回 403
        assertEquals(403, controller.dispatchV1(Map.of("action", "appointment.adminCancel")).getStatusCode().value());
    }
}