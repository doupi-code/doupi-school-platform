package com.doupi.web.controller.monitor;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.framework.web.domain.Server;

/**
 * 服务器监控控制器
 * <p>
 * 所属模块与分层：位于 {@code doupi-admin} 模块的 {@code Controller} 层（表现层），隶属系统监控（Monitor）子域。
 * </p>
 * <p>
 * 核心职责与功能定位：
 * 对外提供当前后端应用所在宿主机及 JVM 进程实时运行状态的采集查询接口，集中汇总 CPU 使用率、物理内存、JVM 内存与运行参数、操作系统及主机信息、磁盘挂载分区使用率等五大类监控指标。
 * </p>
 * <p>
 * 核心依赖：
 * - 监控采集领域模型：{@link Server}（位于 {@code doupi-framework}，内部基于第三方硬件信息库 OSHI {@code oshi.SystemInfo} 与 JDK {@link Runtime}/{@link System} 采集主机与虚拟机指标）；
 * - Spring Security：{@link PreAuthorize} 配合权限表达式 {@code @ss.hasPermi('monitor:server:list')} 进行接口鉴权；
 * - 统一响应封装：{@link AjaxResult}（位于 {@code doupi-common}）。
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 服务于校园办公平台管理后台的“系统监控 -> 服务监控”页面，供系统运维与管理员实时巡检后端节点的 CPU、内存、JVM 及磁盘容量，辅助定位性能瓶颈与磁盘告警。
 * </p>
 * <p>
 * 【调用总览】
 * - 上游调用方：
 *   1. 管理后台前端 API 封装：{@code doupi-web-admin-react/src/api/monitor/server.ts#getServerInfo()}；
 *   2. 管理后台前端页面：{@code doupi-web-admin-react/src/pages/monitor/server/index.tsx}（服务监控页）；
 *   3. 框架入口：Spring MVC {@code DispatcherServlet} 路由分发，并经由 Spring Security 过滤器链与 {@code @PreAuthorize} 方法安全切面拦截鉴权。
 * - 下游依赖关系：
 *   1. 依赖 {@link Server#copyTo()} 触发 OSHI 硬件抽象层（CPU、物理内存、文件系统）与 JVM/OS 系统属性采集；
 *   2. 本控制器无 Service/Mapper 层，不操作 MySQL 数据库表，也不访问 Redis。
 * </p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/monitor/server")
public class ServerController
{
    /**
     * 采集并返回当前后端服务器的实时硬件、操作系统、JVM 与磁盘监控快照（对应接口：{@code GET /monitor/server}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 每次请求创建全新的 {@link Server} 实例，避免多线程并发采集时共享成员变量导致指标串写；
     * 2. 调用 {@link Server#copyTo()} 依次采集 CPU 负载（内部采样等待 1000ms 以计算时间片差值）、物理内存使用量、主机名/IP/操作系统信息、JVM 堆内存与运行环境、以及各挂载磁盘分区空间占用；
     * 3. 通过 {@link AjaxResult#success(Object)} 将填充完毕的 {@link Server} 对象序列化返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:server:list')")} 保护，需具备服务监控查看权限；
     * - 参数校验：无入参，不涉及 {@code @Validated}/{@code @Valid} 校验。
     * </p>
     * <p>
     * 边界、性能与异常场景说明：
     * - 由于 {@link Server#copyTo()} 内部采集 CPU 负载时执行 {@code Util.sleep(1000)} 采样 1 秒时间片差值，本接口天然存在约 1 秒以上的响应耗时，不宜被前端高频轮询；
     * - 每次调用新建局部 {@link Server} 对象，并发请求彼此隔离无共享状态竞争；
     * - 当底层获取本机网络地址失败（{@code UnknownHostException}）或 OSHI 读取宿主硬件信息异常时，方法将抛出 {@link Exception}，由全局异常处理器捕获并返回统一错误响应。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/server/index.tsx} -> {@code api/monitor/server.ts#getServerInfo()} -> {@code GET /monitor/server}；
     * - 内部依赖：{@link Server#Server()}、{@link Server#copyTo()}、{@link AjaxResult#success(Object)}；
     * - 下游交互：经由 {@link Server#copyTo()} 调用 OSHI {@code SystemInfo} 读取宿主机 CPU/内存/磁盘系统指标，并调用 JDK {@code Runtime}/{@code System.getProperties()} 与 {@code IpUtils} 读取 JVM 及主机信息（不涉及 Service/Mapper/数据库表）；
     * - 返回流向：返回 {@link AjaxResult}，前端解析 {@code data} 中的 {@code cpu}、{@code mem}、{@code jvm}、{@code sys}、{@code sysFiles} 五个节点渲染服务监控卡片与磁盘状态表。
     * </p>
     *
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}，{@code data} 为 {@link Server} 实例（含 {@code cpu}、{@code mem}、{@code jvm}、{@code sys}、{@code sysFiles} 字段）；
     *         鉴权失败或采集异常时由全局异常处理器返回对应错误响应
     * @throws Exception 当 {@link Server#copyTo()} 内部发生主机解析异常（如 {@code UnknownHostException}）或底层系统信息采集异常时向上抛出
     */
    @PreAuthorize("@ss.hasPermi('monitor:server:list')")
    @GetMapping()
    public AjaxResult getInfo() throws Exception
    {
        // 每次请求独立实例化 Server 对象，既保证采集的是实时快照，又避免多线程并发请求共享状态导致数据错乱
        Server server = new Server();
        // 触发 OSHI 与 JVM 指标采集（含约 1 秒的 CPU 采样间隔），将实时指标填充至 server 各子对象中
        server.copyTo();
        return AjaxResult.success(server);
    }
}
