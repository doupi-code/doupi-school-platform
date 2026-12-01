package com.doupi.recruit.handler;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import com.doupi.common.core.domain.model.LoginUser;

/**
 * 微信小程序 / Web 统一分发网关 Action 处理器策略接口。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（网关处理器策略接口，位于 Controller 网关分发层与具体业务处理逻辑之间）</p>
 * <p>核心职责与功能定位：定义统一网关路由指令（Action）的契约规范，包括指令名称声明、多别名支持、
 * 鉴权与角色前置约束声明，以及业务载荷执行入口，使网关控制器能够以策略模式统一调度各业务分支。</p>
 * <p>依赖组件：依赖 {@link com.doupi.common.core.domain.model.LoginUser} 承载服务端会话鉴权后的当前登录主体信息，
 * 以及 JDK {@link java.util.Collections}、{@link java.util.List}、{@link java.util.Map} 完成轻量元数据与通用载荷传递。</p>
 * <p>业务定位与适用场景：适用于招生小程序旧版统一网关（{@code /api/wx/dispatcher}）与新版规范化网关
 * （{@code /api/v1/wx/dispatcher}）的指令分发体系；所有小程序网关 Action 处理器均应直接实现本接口或继承
 * {@link AbstractWxActionHandler} 并注册为 Spring Bean。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController}（在 {@code dispatch} / {@code dispatchV1} / {@code execute}
 *     中通过注册表获取实例，读取 {@link #isAuthRequired()}、{@link #getRequiredRoles()} 并执行 {@link #handle(Map, LoginUser)}）、
 *     {@link WxActionHandlerRegistry}（Spring 启动装配时收集全部实现类并调用 {@link #getActions()} 建立 Action 路由索引）。</li>
 *   <li>下游实现与依赖：
 *     {@link AbstractWxActionHandler}（抽象基类，提供 Map 载荷安全取值工具）及
 *     {@code com.doupi.recruit.handler.impl} 包下各业务处理器实现类（由各实现类进一步调用对应 Service、Mapper 访问数据库表）；
 *     依赖 {@link LoginUser} 表达当前认证用户身份与权限集合。</li>
 * </ul>
 *
 * @author doupi
 */
public interface WxActionHandler
{
    /**
     * 获取该处理器支持的主 Action 路由标识。
     *
     * <p>事务与校验说明：纯元数据声明方法，不涉及数据库事务（无 {@code @Transactional}）、
     * 权限校验（无 {@code @PreAuthorize}）或参数校验注解（无 {@code @Validated}）。</p>
     * <p>边界与异常说明：默认返回 {@code null}，表示该处理器未单独指定单一主 Action（通常转为直接重写 {@link #getActions()}
     * 返回多个 Action）；不抛出受检异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：本接口默认方法 {@link #getActions()}；部分单指令处理器子类亦可通过重写本方法向注册表暴露指令名。</li>
     *   <li>内部依赖：无内部子方法或外部工具依赖。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回主 Action 字符串供 {@link #getActions()} 封装为不可变单元素列表，最终写入 {@link WxActionHandlerRegistry} 路由表。</li>
     * </ul>
     *
     * @return 主 Action 名称（如 {@code "appointment.meta"}），未指定时返回 {@code null}
     */
    default String getAction()
    {
        // 默认返回 null，兼容仅通过重写 getActions() 声明多别名/多分支指令的处理器实现
        return null;
    }

    /**
     * 获取该处理器支持的所有 Action 路由标识列表。
     *
     * <p>核心逻辑：优先读取 {@link #getAction()} 声明的主 Action；若非空则返回不可变单元素列表，
     * 否则返回空列表。支持多别名或同域多分支（如 {@code campus.summary}、{@code campus.detail}）的处理器应重写本方法。</p>
     * <p>事务与校验说明：纯元数据声明方法，不涉及事务、权限注解及参数校验注解。</p>
     * <p>边界与异常说明：当 {@link #getAction()} 返回 {@code null} 时返回 {@link Collections#emptyList()} 而非 {@code null}，
     * 避免注册表遍历时出现空指针异常；不抛出受检异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link WxActionHandlerRegistry#registerHandlers(List)}（Spring 启动自动注册或测试手工注册时调用）。</li>
     *   <li>内部依赖：调用本接口 {@link #getAction()} 与 {@link Collections#singletonList(Object)} / {@link Collections#emptyList()}。</li>
     *   <li>下游交互：无数据表及第三方服务交互。</li>
     *   <li>返回流向：返回的 Action 列表在 {@link WxActionHandlerRegistry} 中逐项 {@code trim()} 后作为 Key 注册进路由映射表 {@code handlerMap}。</li>
     * </ul>
     *
     * @return 非 {@code null} 的 Action 标识集合，可能为空列表
     */
    default List<String> getActions()
    {
        String a = getAction();
        // 统一返回非 null 的只读集合，防止上游注册表遍历时发生 NullPointerException
        return a != null ? Collections.singletonList(a) : Collections.emptyList();
    }

    /**
     * 执行具体网关 Action 的业务逻辑。
     *
     * <p>核心逻辑：接收网关控制器清洗与补充上下文后的请求载荷，结合当前已认证会话主体执行对应业务查询或状态变更，
     * 并返回可序列化为 JSON 的响应对象。</p>
     * <p>事务与校验说明：接口层本身不声明 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 前置会话认证与角色校验由 {@link com.doupi.recruit.controller.DoupiWxDispatcherController} 统一在调用本方法前完成，
     * 具体业务参数校验、行级数据范围控制及数据库事务由各实现类及其下游 Service 层负责。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>当请求属于网关显式放行的公开接口（{@code PUBLIC_ACTIONS} 且 {@code isAuthRequired() == false}）时，{@code loginUser} 为 {@code null}，实现类须做好判空处理；</li>
     *   <li>{@code payload} 由网关控制器构建并注入 {@code _current_action}（及个人接口的 {@code phone}/{@code parentPhone}），已过滤客户端伪造的 {@code _*} 前缀字段与 {@code openid}；</li>
     *   <li>业务规则失败通常抛出 {@code ServiceException}，参数非法抛出 {@code IllegalArgumentException}，数据访问异常抛出 {@code DataAccessException}，均由上游控制器统一捕获并映射为对应 HTTP/业务状态码。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （分别服务 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 入口）。</li>
     *   <li>内部依赖：由 {@code com.doupi.recruit.handler.impl} 下各具体实现类提供实现，常借助 {@link AbstractWxActionHandler} 安全取值并委托对应 Service。</li>
     *   <li>下游交互：由各业务实现类及下游 Service / Mapper 决定具体操作的 MySQL 业务表或缓存。</li>
     *   <li>返回流向：返回值作为 {@code DoupiWxDispatcherController.Result.data} 返回给网关控制器，最终封装为旧版 {@code {ok, errCode, errMsg, requestId, data}} 或新版 {@code ApiV1Response} 响应给小程序/前端调用方。</li>
     * </ul>
     *
     * @param payload 请求业务参数载荷（非 {@code null} 的键值对 Map，已由网关剥离不安全前缀键并注入 {@code _current_action}）
     * @param loginUser 当前服务端会话解析出的登录用户主体；仅公开 Action 免登录访问时可能为 {@code null}
     * @return 业务执行结果对象（通常为 {@code Map}、列表、DTO 或基础类型，由网关封装至响应 {@code data} 字段）
     * @throws Exception 业务异常（如 {@code ServiceException}）、参数校验异常或底层系统/数据访问异常
     */
    Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception;

    /**
     * 声明该处理器是否需要登录认证鉴权。
     *
     * <p>核心逻辑：默认采用安全兜底策略返回 {@code true}（强制要求已登录会话）；仅公开查询类处理器会显式重写返回 {@code false}。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解；该返回值作为 {@link com.doupi.recruit.controller.DoupiWxDispatcherController}
     * 判断是否放行未登录请求的依据之一（注意：即使本方法返回 {@code false}，若 Action 不在网关白名单 {@code PUBLIC_ACTIONS} 中，
     * 网关依然会强制要求认证，形成双层白名单防御）。</p>
     * <p>边界与异常说明：无入参，不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（在路由分发后、执行 {@code handle} 前进行安全闸门判定）。</li>
     *   <li>内部依赖：无内部调用。</li>
     *   <li>下游交互：无数据表或外部服务交互。</li>
     *   <li>返回流向：布尔值决定控制器是否触发 {@code MiniSessionService} 会话校验及 401/403 拦截。</li>
     * </ul>
     *
     * @return {@code true} 表示必须经过登录会话认证；{@code false} 表示允许作为公开操作访问（仍受网关 {@code PUBLIC_ACTIONS} 白名单约束）
     */
    default boolean isAuthRequired()
    {
        // 默认开启认证要求（安全优先原则，防止新增处理器遗漏鉴权导致越权暴露）
        return true;
    }

    /**
     * 获取允许访问该处理器的角色标识列表。
     *
     * <p>核心逻辑：默认返回空列表，表示不限制特定网关扩展角色（只要通过登录认证即可进入，具体细粒度权限可由具体 Action 规则或 Service 校验）；
     * 若重写并返回非空列表，网关会校验当前登录用户权限集合中是否包含 {@code "wx:" + role}。</p>
     * <p>事务与校验说明：无事务及注解声明；实际角色比对在 {@link com.doupi.recruit.controller.DoupiWxDispatcherController} 的
     * {@code hasAccess} 方法中执行。</p>
     * <p>边界与异常说明：默认返回 {@link Collections#emptyList()}（非 {@code null}），网关已兼容 {@code null} 或空集合场景；不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（提取后传入私有方法 {@code hasAccess}）。</li>
     *   <li>内部依赖：调用 {@link Collections#emptyList()}。</li>
     *   <li>下游交互：无数据表或外部服务交互。</li>
     *   <li>返回流向：角色名称列表与 {@link LoginUser#getPermissions()} 比对，不满足时网关直接返回 HTTP/业务状态码 {@code 403}。</li>
     * </ul>
     *
     * @return 角色短名列表（不含 {@code "wx:"} 前缀，如 {@code "admin"}、{@code "teacher"}），空列表表示不限角色
     */
    default List<String> getRequiredRoles()
    {
        // 返回不可变空列表而非 null，代表默认对已认证用户放开角色列表约束
        return Collections.emptyList();
    }
}
