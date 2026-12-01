package com.doupi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

/**
 * 豆皮校园办公平台 Spring Boot 后端服务主启动类
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（Web 服务聚合启动入口模块）</p>
 * <p><b>所属分层：</b>启动入口 / 应用引导层（Spring Boot 主配置与启动入口类）</p>
 * <p><b>核心职责与功能定位：</b>
 * 作为整个后端单体多模块聚合服务的统一启动引导类，负责启动 Spring Boot 应用上下文、
 * 触发以 {@code com.doupi} 为根包的全局组件扫描，并拉起内嵌 Tomcat Web 容器及全部业务模块。</p>
 *
 * <p><b>核心依赖组件与第三方库：</b></p>
 * <ul>
 *   <li>Spring Boot（{@link SpringApplication}、{@link SpringBootApplication}）：提供自动装配、容器生命周期管理与内嵌 Servlet 容器支持。</li>
 *   <li>Spring Boot JDBC 自动配置排除（{@link DataSourceAutoConfiguration}）：关闭默认单数据源自动装配，交由自定义动态多数据源接管。</li>
 *   <li>聚合业务与基础设施模块（见 {@code doupi-admin/pom.xml}）：{@code doupi-framework}（核心框架与安全/Druid/Redis）、
 *       {@code doupi-quartz}（定时任务）、{@code doupi-generator}（代码生成）、{@code doupi-edu}（教务）、
 *       {@code doupi-stock}（库存）、{@code doupi-recruit}（招生与小程序服务）、{@code doupi-cms}（官网 CMS 门户），
 *       以及可选的 Nacos 配置中心客户端（{@code spring-cloud-starter-alibaba-nacos-config}）和 SpringDoc OpenAPI。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b>
 * 适用于本地 IDE 调试运行、测试/生产环境以可执行 JAR 包（{@code java -jar doupi-admin.jar}）独立部署运行，
 * 同时也作为 {@link DoupiServletInitializer} 在外部 Servlet 容器（WAR 部署模式）中的主配置源。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ol>
 *       <li>JVM 启动入口（本地 IDE 或生产服务器通过 {@code java -jar doupi-admin.jar} 直接触发 {@link #main(String[])}）。</li>
 *       <li>{@link DoupiServletInitializer#configure(org.springframework.boot.builder.SpringApplicationBuilder)}
 *           （外部 Servlet 容器 WAR 部署场景下，将 {@code DoupiApplication.class} 注册为 Spring 应用主配置源）。</li>
 *     </ol>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ol>
 *       <li>{@link SpringApplication#run(Class, String...)}：执行环境准备、配置加载（本地 {@code application.yml} / {@code application-druid.yml} 及可选 Nacos 配置中心）、Bean 扫描与自动装配。</li>
 *       <li>{@code com.doupi.framework.config.ApplicationConfig}：通过包扫描加载，开启 AspectJ 代理暴露及 {@code com.doupi.**.mapper} 全量 MyBatis Mapper 扫描。</li>
 *       <li>{@code com.doupi.framework.config.DruidConfig}：接管数据源装配，基于 {@code spring.datasource.druid.master} / {@code slave} 创建主从数据源与 {@code DynamicDataSource}。</li>
 *       <li>内嵌 Tomcat、Redis（Lettuce 连接池）、Spring Security、Quartz 调度器及各业务模块 Controller/Service/Mapper 组件。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
// 显式排除 Spring Boot 默认单数据源自动装配：项目由 doupi-framework 中的 DruidConfig 自定义构建主从动态数据源（DynamicDataSource），
// 若不排除 DataSourceAutoConfiguration，启动时会尝试按默认 spring.datasource.* 装配数据源，导致配置缺失报错或与自定义 @Primary 动态数据源冲突。
@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class })
public class DoupiApplication
{
    /**
     * 后端服务 JVM 主启动入口方法
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b>
     * 不涉及数据库事务（无 {@code @Transactional}）；不涉及接口权限校验（无 {@code @PreAuthorize} / {@code @Anonymous}）；
     * 不涉及 Bean Validation 参数校验（无 {@code @Validated} / {@code @Valid}）。</p>
     *
     * <p><b>核心执行步骤：</b></p>
     * <ol>
     *   <li>（可选预留）按需通过系统属性控制 Spring Boot DevTools 热重启开关，当前默认遵循 {@code application.yml} 中的配置。</li>
     *   <li>调用 {@link SpringApplication#run(Class, String...)}，以 {@link DoupiApplication} 为主配置源引导启动 Spring Boot 容器、
     *       加载配置与所有子模块 Bean、初始化数据源/Redis/安全过滤器链并监听 HTTP 端口（默认 8080）。</li>
     *   <li>容器完全就绪后，向标准输出打印 ASCII 艺术字横幅，在控制台与启动日志中给出直观的“启动成功”视觉标记。</li>
     * </ol>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>入参边界：</b>{@code args} 通常由 JVM 传入（无命令行参数时为空数组 {@code new String[0]}），可直接透传覆盖 Spring 配置
     *       （如 {@code --server.port=8081}、{@code --spring.profiles.active=prod}）；若被手动传入 {@code null}，
     *       {@link SpringApplication#run(Class, String...)} 内部断言校验会直接抛出 {@link IllegalArgumentException}。</li>
     *   <li><b>启动异常：</b>若端口被占用、MySQL/Redis 不可达、Nacos 强制拉取失败、Bean 创建或依赖注入失败，
     *       {@code SpringApplication.run} 会抛出未检查的 {@link RuntimeException}（或其子类）并由 Spring Boot 异常诊断器输出原因后终止进程，
     *       不会继续执行后续的启动成功横幅打印。</li>
     *   <li><b>并发说明：</b>仅在 JVM 启动阶段由主线程单次执行，无业务并发竞争。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>JVM 进程启动入口（IDE 运行或 {@code java -jar doupi-admin.jar} 命令行执行）。</li>
     *   <li><b>内部依赖：</b>{@link SpringApplication#run(Class, String...)}、{@link System#out}。</li>
     *   <li><b>下游交互：</b>读取 {@code application.yml} / {@code application-druid.yml} 及可选的 Nacos 远端配置；
     *       触发 {@code com.doupi} 根包扫描并初始化 {@code DruidConfig}（MySQL 8.4 连接池）、Redis（Lettuce）、
     *       Quartz 定时任务调度表检查、Spring Security 过滤器链及内嵌 Tomcat 容器。</li>
     *   <li><b>返回流向：</b>方法无返回值（{@code void}）；{@code SpringApplication.run} 返回的 {@code ConfigurableApplicationContext}
     *       未在此显式持有，由内嵌 Tomcat 非守护线程维持 JVM 常驻运行直至进程收到停机信号。</li>
     * </ul>
     *
     * @param args JVM 命令行启动参数数组，支持 Spring Boot 标准覆写参数（如 {@code --key=value}），不可为 {@code null}
     */
    public static void main(String[] args)
    {
        // 保留快捷禁用开关：pom.xml 引入了 spring-boot-devtools 且 application.yml 默认开启热部署，
        // 当本地联调遇到 RestartClassLoader 引起的类强转异常或无需热重启时，可取消此行注释以强制关闭 DevTools 自动重启。
        // System.setProperty("spring.devtools.restart.enabled", "false");
        // 启动 Spring Boot 应用上下文与内嵌 Web 容器，所有自动装配、Bean 初始化与端口绑定在此同步完成；若失败将直接抛异常中断启动。
        SpringApplication.run(DoupiApplication.class, args);
        // 仅在 SpringApplication.run 正常返回（应用已就绪可对外提供服务）后打印启动成功横幅，便于开发与运维从日志中快速确认服务就绪节点。
        System.out.println("(♥◠‿◠)ﾉﾞ  豆皮系统启动成功   ლ(´ڡ`ლ)ﾞ  \n" +
                " .-------.       ____     __        \n" +
                " |  _ _   \\      \\   \\   /  /    \n" +
                " | ( ' )  |       \\  _. /  '       \n" +
                " |(_ o _) /        _( )_ .'         \n" +
                " | (_,_).' __  ___(_ o _)'          \n" +
                " |  |\\ \\  |  ||   |(_,_)'         \n" +
                " |  | \\ `'   /|   `-'  /           \n" +
                " |  |  \\    /  \\      /           \n" +
                " ''-'   `'-'    `-..-'              ");
    }
}
