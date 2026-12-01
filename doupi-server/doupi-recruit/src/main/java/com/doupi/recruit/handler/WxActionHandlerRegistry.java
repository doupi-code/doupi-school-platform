package com.doupi.recruit.handler;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 微信网关 Action 处理器注册中心（路由注册表）。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（Spring 托管网关路由注册中心）</p>
 * <p>核心职责与功能定位：在 Spring 容器初始化阶段自动收集全部 {@link WxActionHandler} Bean，
 * 按各处理器声明的 Action 路由标识建立内存级路由索引表（{@code action -> handler}），
 * 并在请求分发阶段为网关控制器提供 O(1) 复杂度的处理器查询与存在性判断能力。</p>
 * <p>依赖组件：依赖 Spring Framework {@link Component} 与 {@link Autowired} 完成自动装配，
 * 依赖 SLF4J {@link Logger}/{@link LoggerFactory} 记录启动期路由注册日志，
 * 以及 JDK {@link HashMap} 存储指令与处理器的映射关系。</p>
 * <p>业务定位与适用场景：作为 {@link com.doupi.recruit.controller.DoupiWxDispatcherController} 的路由底座，
 * 实现“新增业务处理器 Bean 即自动接入网关分发”，解耦网关入口控制器与具体业务处理器实现。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     Spring IoC 容器（启动时自动调用 {@link #registerHandlers(List)} 注入全部处理器 Bean）、
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController}（在 {@code execute} 中调用 {@link #getHandler(String)} 路由目标处理器）、
 *     单元测试 {@code com.doupi.recruit.controller.MiniGatewayBoundaryTest}（手工实例化并调用 {@link #registerHandlers(List)} 构建测试路由）
 *     与 {@code com.doupi.recruit.controller.LegacyBookingBoundaryTest}（Mock 注册表对象）。</li>
 *   <li>下游依赖：
 *     {@link WxActionHandler} 接口及其所有注册入 Spring 容器的具体实现类（调用 {@link WxActionHandler#getActions()} 采集路由键）。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class WxActionHandlerRegistry
{
    /** 注册表运行日志记录器，用于在应用启动阶段输出每个 Action 与处理器的绑定明细。 */
    private static final Logger log = LoggerFactory.getLogger(WxActionHandlerRegistry.class);

    /**
     * Action 路由名称到处理器实例的映射表。
     * <p>仅在 Spring 启动注入阶段写入，运行期只读查询，因此采用 {@link HashMap} 兼顾查询性能与低内存开销。</p>
     */
    private final Map<String, WxActionHandler> handlerMap = new HashMap<>();

    /**
     * 批量注册网关 Action 处理器列表（由 Spring 容器自动注入调用）。
     *
     * <p>核心逻辑：遍历注入的 {@link WxActionHandler} 集合，读取每个处理器通过 {@link WxActionHandler#getActions()}
     * 声明的全部 Action 名称；对非 {@code null} 的 Action 执行首尾空格裁剪后写入 {@link #handlerMap}，并打印 INFO 级别注册日志。</p>
     * <p>事务与校验说明：标注 {@code @Autowired(required = false)}（当模块中暂未定义任何 {@link WxActionHandler} Bean 时仍允许应用正常启动）；
     * 不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code handlers} 为 {@code null}、某个处理器 {@code getActions()} 为 {@code null} 或元素为 {@code null} 时自动跳过，不抛出空指针异常；</li>
     *   <li>若不同处理器声明了相同的裁剪后 Action 名称，后遍历到的处理器会覆盖先注册的映射关系；</li>
     *   <li>仅建议在应用启动初始化或单测组装阶段调用，避免运行期并发写 {@code HashMap}。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：Spring 容器启动自动依赖注入；单元测试 {@code MiniGatewayBoundaryTest} 手动传入匿名测试处理器列表。</li>
     *   <li>内部依赖：调用 {@link WxActionHandler#getActions()} 获取支持指令集，调用 {@link String#trim()} 规范化键名并写入 {@link #handlerMap}。</li>
     *   <li>下游交互：无数据库表及外部服务交互，仅记录 SLF4J 日志。</li>
     *   <li>返回流向：无返回值；注册结果持久化于当前单例 Bean 的 {@link #handlerMap} 中，供网关请求分发阶段查询。</li>
     * </ul>
     *
     * @param handlers 容器中装配的所有 {@link WxActionHandler} 实现列表（允许为 {@code null} 或空列表）
     */
    @Autowired(required = false)
    public void registerHandlers(List<WxActionHandler> handlers)
    {
        if (handlers != null)
        {
            for (WxActionHandler handler : handlers)
            {
                List<String> actions = handler.getActions();
                if (actions != null)
                {
                    for (String action : actions)
                    {
                        if (action != null)
                        {
                            // 统一 trim 消除处理器声明常量时可能误带的首尾空白，与查询侧保持对称
                            handlerMap.put(action.trim(), handler);
                            log.info("[WX-GATEWAY] 成功注册 Action 处理器: {} -> {}", action, handler.getClass().getSimpleName());
                        }
                    }
                }
            }
        }
    }

    /**
     * 根据 Action 路由名称查找已注册的处理器实例。
     *
     * <p>核心逻辑：先对入参做非空判断，再将其首尾去空白后从 {@link #handlerMap} 中检索并返回对应处理器。</p>
     * <p>事务与校验说明：纯内存只读查询方法，不涉及事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：入参 {@code action} 为 {@code null} 或在映射表中未匹配到处理器时均安全返回 {@code null}，不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （服务于 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 接口请求路由阶段）。</li>
     *   <li>内部依赖：调用 {@link String#trim()} 与 {@link Map#get(Object)}。</li>
     *   <li>下游交互：无数据库或外部服务交互。</li>
     *   <li>返回流向：返回命中的 {@link WxActionHandler} 给网关控制器执行鉴权检查与 {@code handle()} 调用；返回 {@code null} 时控制器直接向客户端返回 404「未知的网关操作」。</li>
     * </ul>
     *
     * @param action 请求体中的网关指令标识（允许为 {@code null}）
     * @return 匹配的 {@link WxActionHandler} 实例；未找到或入参为 {@code null} 时返回 {@code null}
     */
    public WxActionHandler getHandler(String action)
    {
        if (action == null)
        {
            return null;
        }
        // 与注册阶段的 trim() 逻辑对称，保证即使调用方未清洗空白也能稳定命中或安全返回 null
        return handlerMap.get(action.trim());
    }

    /**
     * 判断指定 Action 是否已存在已注册的处理器。
     *
     * <p>核心逻辑：校验入参非 {@code null} 后，使用去除首尾空白的键名检查 {@link #handlerMap} 是否包含对应映射。</p>
     * <p>事务与校验说明：纯内存只读判断方法，不涉及事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：入参为 {@code null} 时短路返回 {@code false}，不抛出空指针异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：供网关控制器、健康检查或测试代码按需校验指定 Action 路由是否可用。</li>
     *   <li>内部依赖：调用 {@link String#trim()} 与 {@link Map#containsKey(Object)}。</li>
     *   <li>下游交互：无数据库或外部服务交互。</li>
     *   <li>返回流向：返回布尔结果供调用方决定路由可用性分支。</li>
     * </ul>
     *
     * @param action 待检测的网关指令标识（允许为 {@code null}）
     * @return {@code true} 表示该 Action 已注册有效处理器；{@code false} 表示未注册或入参为 {@code null}
     */
    public boolean hasHandler(String action)
    {
        return action != null && handlerMap.containsKey(action.trim());
    }
}
