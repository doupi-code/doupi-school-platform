package com.doupi;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;

/**
 * 外部 Servlet 容器（WAR 部署模式）启动引导类
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（Web 服务聚合启动入口模块）</p>
 * <p><b>所属分层：</b>启动入口 / Servlet 容器适配层（外置 Web 容器初始化引导器）</p>
 * <p><b>核心职责与功能定位：</b>
 * 继承 {@link SpringBootServletInitializer}，在应用打包为 WAR 并部署到外部 Servlet 容器（如独立安装的 Tomcat、Jetty 等）时，
 * 替代传统的 {@code WEB-INF/web.xml} 配置，通过 Servlet 3.0+ / Jakarta Servlet SPI 机制自动拉起 Spring Boot 应用上下文
 * 并注册 {@code DispatcherServlet} 与安全/业务过滤器链。</p>
 *
 * <p><b>核心依赖组件与第三方库：</b></p>
 * <ul>
 *   <li>Spring Boot Web（{@link SpringBootServletInitializer}、{@link SpringApplicationBuilder}）：
 *       实现 {@code WebApplicationInitializer} 接口，桥接外部 Servlet 容器生命周期与 Spring Boot 应用上下文构建流程。</li>
 *   <li>{@link DoupiApplication}：提供 {@code @SpringBootApplication} 主配置类与全局组件扫描入口。</li>
 *   <li>构建插件支持：配合 {@code doupi-admin/pom.xml} 中已声明的 {@code maven-war-plugin}
 *       （配置了 {@code <failOnMissingWebXml>false</failOnMissingWebXml>}）实现无 {@code web.xml} 的 WAR 打包。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b>
 * 当前仓库默认打包方式为可执行 JAR（{@code <packaging>jar</packaging>}，由 {@link DoupiApplication#main(String[])} 启动内嵌 Tomcat），
 * 在 JAR 运行模式下本类不会被触发；当需要切换为 WAR 包部署至独立外部 Web 容器时，本类负责无缝衔接 Spring Boot 启动流程。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>外部 Servlet 容器（通过 Jakarta Servlet SPI 发现 {@code SpringServletContainerInitializer} →
 *       调用父类 {@link SpringBootServletInitializer#onStartup(jakarta.servlet.ServletContext)} →
 *       在 {@code createRootApplicationContext} 阶段自动回调本类 {@link #configure(SpringApplicationBuilder)}）。</li>
 *   <li><b>下游依赖关系：</b>绑定主启动配置类 {@link DoupiApplication} 到 {@link SpringApplicationBuilder}，
 *       进而由父类驱动 Spring IoC 容器初始化、{@code com.doupi} 全局包扫描、{@code DruidConfig} 动态多数据源装配及全部业务模块加载。</li>
 * </ul>
 *
 * @author doupi
 */
public class DoupiServletInitializer extends SpringBootServletInitializer
{
    /**
     * 配置外部 Servlet 容器场景下的 Spring Boot 应用构建器
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b>
     * 不涉及数据库事务（无 {@code @Transactional}）；不涉及接口权限校验（无 {@code @PreAuthorize} / {@code @Anonymous}）；
     * 不涉及 Bean Validation 参数校验（无 {@code @Validated} / {@code @Valid}）。</p>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收父类 {@link SpringBootServletInitializer#createRootApplicationContext(jakarta.servlet.ServletContext)} 构造的
     *       {@link SpringApplicationBuilder} 实例。</li>
     *   <li>调用 {@link SpringApplicationBuilder#sources(Class[])} 将 {@link DoupiApplication} 注册为 Spring Boot 主配置源，
     *       从而复用其 {@code @SpringBootApplication(exclude = { DataSourceAutoConfiguration.class })} 注解配置。</li>
     *   <li>返回配置完成的构建器实例，交由父类执行后续容器启动与 {@code WebApplicationContext} 绑定。</li>
     * </ol>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>入参边界：</b>{@code application} 由父类 {@code createSpringApplicationBuilder()} 创建并保证非空；
     *       若被外部代码误传 {@code null}，调用 {@code application.sources(...)} 将直接抛出 {@link NullPointerException}。</li>
     *   <li><b>异常场景：</b>本方法本身仅登记配置源，不直接执行容器启动；若后续由父类执行 {@code run} 时发生配置缺失、
     *       数据源连接异常或 Bean 初始化失败，父类将抛出 {@link RuntimeException}，导致外部 Web 容器中止该 WAR 应用部署。</li>
     *   <li><b>并发说明：</b>由外部 Servlet 容器在应用部署/启动阶段单线程回调一次，不存在并发竞争。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>外部 Servlet 容器启动流程 → {@code SpringServletContainerInitializer#onStartup} →
     *       {@link SpringBootServletInitializer#onStartup(jakarta.servlet.ServletContext)} →
     *       {@code SpringBootServletInitializer#createRootApplicationContext} → 本方法。</li>
     *   <li><b>内部依赖：</b>{@link SpringApplicationBuilder#sources(Class[])}、主配置类 {@link DoupiApplication}。</li>
     *   <li><b>下游交互：</b>将 {@link DoupiApplication} 注入构建流程后，由父类触发整个后端服务的配置加载（本地配置与可选 Nacos）、
     *       {@code DruidConfig} 多数据源初始化、Redis/Quartz/Spring Security 初始化，并挂载到外部容器的 {@code ServletContext}
     *       （此路径不会启动内嵌 Tomcat）。</li>
     *   <li><b>返回流向：</b>返回绑定了 {@link DoupiApplication} 配置源的 {@link SpringApplicationBuilder} 给父类
     *       {@code createRootApplicationContext}，父类据此启动并返回根 {@code WebApplicationContext}。</li>
     * </ul>
     *
     * @param application 父类创建的 Spring Boot 应用构建器实例，由框架保证非空
     * @return 已注册 {@link DoupiApplication} 为主配置源的 {@link SpringApplicationBuilder} 实例
     */
    @Override
    protected SpringApplicationBuilder configure(SpringApplicationBuilder application)
    {
        // 将主启动类 DoupiApplication 注册为配置源，使外置 Servlet 容器部署与内嵌 JAR 启动共享完全一致的组件扫描范围与 DataSourceAutoConfiguration 排除策略。
        return application.sources(DoupiApplication.class);
    }
}
