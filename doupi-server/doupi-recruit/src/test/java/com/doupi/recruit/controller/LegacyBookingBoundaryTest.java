package com.doupi.recruit.controller;
import org.junit.jupiter.api.Test;
import java.util.*;
import com.doupi.recruit.handler.*;
import com.doupi.recruit.service.MiniSessionService;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
/**
 * 微信小程序旧版预约动作下线边界单元测试。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code 单元测试}（针对 {@code Controller} 层 {@link DoupiWxDispatcherController} 的边界回归测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 验证微信网关控制器 {@link DoupiWxDispatcherController} 在 {@code /api/v1/wx/dispatcher} 入口处，
 * 对已永久下线的旧版预约动作（{@code appointment.create}、{@code appointment.queryByPhone}、{@code appointment.list}、
 * {@code appointment.detail}、{@code appointment.cancel}）实施绝对前置拦截：
 * 不仅强制返回 HTTP {@code 410 Gone}，而且确保底层 {@link WxActionHandlerRegistry} 与历史预约处理器零交互，
 * 防止绕过新版实名/本人身份校验的旧预约通道被误触发。</p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link DoupiWxDispatcherController}：被测网关控制器（直接验证 {@code dispatchV1} 调度逻辑）；</li>
 *   <li>{@link WxActionHandlerRegistry}：通过 Mockito Mock 验证网关在拦截下线动作时未发起处理器寻址；</li>
 *   <li>{@link MiniSessionService}：通过 Mockito Mock 占位注入，验证下线拦截优先于会话鉴权执行；</li>
 *   <li>JUnit 5（{@link Test}、{@link org.junit.jupiter.api.Assertions}）与 Mockito（{@link org.mockito.Mockito}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 属于招生预约从旧版匿名/手机号直查向新版本人微信身份体系迁移期间的安全边界守护测试，
 * 在本地单元测试与 CI 门禁阶段运行，保障历史动作下线策略不被回归破坏。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器在执行 {@code doupi-recruit} 模块单元测试时自动触发（无生产代码引用本测试类）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>直接实例化并调用 {@link DoupiWxDispatcherController#dispatchV1(Map)}（对应生产接口 {@code POST /api/v1/wx/dispatcher}）；</li>
 *       <li>Mock 替身 {@link WxActionHandlerRegistry} 与 {@link MiniSessionService}（隔离 Spring 容器与数据库/Redis 依赖）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class LegacyBookingBoundaryTest {
    /**
     * 验证已下线的 5 类旧版预约 Action 在 {@code dispatchV1} 中均返回 410 且不会触碰处理器注册表。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>遍历全部 5 个已下线旧版预约动作标识：{@code appointment.create}、{@code appointment.queryByPhone}、
     *       {@code appointment.list}、{@code appointment.detail}、{@code appointment.cancel}；</li>
     *   <li>为每个动作独立构造 Mock {@link WxActionHandlerRegistry} 与 Mock {@link MiniSessionService}，并装配 {@link DoupiWxDispatcherController}；</li>
     *   <li>构造空载荷请求 {@code {"action": action, "payload": {}}} 调用 {@link DoupiWxDispatcherController#dispatchV1(Map)}；</li>
     *   <li>断言 HTTP 状态码恒为 {@code 410}（Gone），且通过 {@code verifyNoInteractions(registry)} 断言注册表未发生任何方法调用。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * 测试方法本身不涉及 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 被测端点 {@code DoupiWxDispatcherController#dispatchV1} 在网关层不开启事务，亦无需前置认证即可在 {@code execute()} 最前段完成 410 下线拦截。</p>
     *
     * <p><b>入参 / 返回值 / 异常与边界说明：</b>
     * <ul>
     *   <li>入参：无入参；</li>
     *   <li>返回值：{@code void}（通过 JUnit 断言与 Mockito 交互校验表达测试结论）；</li>
     *   <li>异常与边界：即便 {@code appointment.create} 历史原因仍存在于控制器 {@code PUBLIC_ACTIONS} 集合中，且载荷为空对象、会话服务未打桩，
     *       也必须在进入处理器查找与鉴权之前被 {@code RETIRED_BOOKING_ACTIONS} 拦截；任何断言或交互校验失败均抛出 {@link AssertionError}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎执行本 {@code @Test} 用例。</li>
     *   <li>内部依赖：JDK {@link List#of}、{@link Map#of}、Mockito {@code mock}/{@code verifyNoInteractions}、JUnit {@code assertEquals}。</li>
     *   <li>下游交互：调用 {@link DoupiWxDispatcherController#dispatchV1(Map)}（对应 {@code POST /api/v1/wx/dispatcher}）→ 内部私有 {@code execute(Map, String)}
     *       命中 {@code RETIRED_BOOKING_ACTIONS} 后直接短路返回 410，不调用 {@link WxActionHandlerRegistry#getHandler(String)}、不调用 {@link MiniSessionService}，无 Service/Mapper/数据库表访问。</li>
     *   <li>返回流向：{@code dispatchV1} 返回的 {@code ResponseEntity<ApiV1Response>} 提取 HTTP 状态码并由 {@code assertEquals(410, ...)} 消费校验。</li>
     * </ul></p>
     */
    @Test void retiredBookingActionsCannotInvokeLegacyHandlers() {
        // 逐一覆盖新建、按手机号查询、列表、详情、取消 5 个旧版预约动作，确保无遗漏
        for(String action:List.of("appointment.create","appointment.queryByPhone","appointment.list","appointment.detail","appointment.cancel")) {
            // 每轮循环新建 Mock 注册表，保证 verifyNoInteractions 能精准隔离单次动作的路由交互
            WxActionHandlerRegistry registry=mock(WxActionHandlerRegistry.class);
            var controller=new DoupiWxDispatcherController(registry,mock(MiniSessionService.class));
            // 410 (Gone) 表示旧预约入口已永久下线；同时要求必须在 registry.getHandler 之前拦截，杜绝旧 Handler 被执行
            assertEquals(410,controller.dispatchV1(Map.of("action",action,"payload",Map.of())).getStatusCode().value());
            verifyNoInteractions(registry);
        }
    }
}