package com.doupi.web.core.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.doupi.common.config.DoupiConfig;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * OpenAPI 3 / Swagger 接口文档配置类（Layer: Config）。
 * <p>
 * 所属模块：doupi-admin（后台管理与核心 Web 入口模块）。
 * 核心职责：向 Spring 容器注册全局 {@link OpenAPI} 与 {@link SecurityScheme} Bean，
 * 统一定义校园办公平台在线接口文档的基础元信息（标题、描述、联系人、版本号）以及基于请求头的全局认证方案，
 * 使开发、测试及前端联调人员可通过 Swagger UI 直观浏览接口并在调试请求时自动携带认证凭证。
 * </p>
 * <p>
 * 依赖核心组件与第三方库：
 * <ul>
 *     <li>Spring Framework（{@code @Configuration}、{@code @Bean}、{@code @Autowired}）：负责配置类扫描、Bean 实例化及依赖注入；</li>
 *     <li>Springdoc OpenAPI（{@code io.swagger.v3.oas.models.*}）：负责构建 OpenAPI 3.0 规范模型，配合 {@code application.yml} 中的 {@code springdoc} 配置对外暴露 {@code /v3/api-docs} 与 {@code /swagger-ui.html}；</li>
 *     <li>{@link com.doupi.common.config.DoupiConfig}：读取 {@code doupi.*} 配置属性（项目名称与版本号）并动态填充至文档摘要中。</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 本配置类属于系统基础设施层（Config），仅用于开发及联调阶段生成和展示 RESTful API 文档（不涉及业务数据库读写与业务事务），
 * 适用于配合 {@code springdoc.swagger-ui.enabled} 开关在研发/测试环境提供在线接口联调能力。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li>上游调用方：Spring Boot 启动阶段由 Spring IoC 容器自动加载本 {@code @Configuration} 类并触发 {@code @Bean} 方法创建单例 Bean；
 *     Springdoc OpenAPI 自动装配机制会消费容器中的 {@link OpenAPI} 与 {@link SecurityScheme} Bean 以生成接口文档 JSON；
 *     根据代码调用索引，项目内暂无其他 Java 类直接显式引用 {@code SwaggerConfig}。</li>
 *     <li>下游依赖：注入 {@link com.doupi.common.config.DoupiConfig} 读取项目名称与版本；
 *     调用本类内部方法 {@link #securityScheme()} 与 {@link #getApiInfo()} 组装 OpenAPI 模型；
 *     底层依赖 {@code io.swagger.v3.oas.models} 包下的 {@link OpenAPI}、{@link Components}、{@link SecurityRequirement}、{@link SecurityScheme}、{@link Info}、{@link Contact} 完成数据结构构建。</li>
 * </ul>
 *
 * @author doupi
 */
@Configuration
public class SwaggerConfig
{
    /**
     * 系统基础配置对象。
     * 通过 Spring 字段注入获取全局配置（前缀 {@code doupi}），用于动态读取项目名称与版本号，避免文档信息硬编码版本失真。
     * 注意：字段名保留首字母大写的既有命名风格以维持原代码兼容性，实际指向 {@link com.doupi.common.config.DoupiConfig} 单例 Bean。
     */
    @Autowired
    private DoupiConfig DoupiConfig;
    
    /**
     * 创建并注册自定义的全局 {@link OpenAPI} 配置 Bean。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>实例化 {@link OpenAPI} 根文档对象，并通过 {@link Components} 注册名为 {@code "apikey"} 的安全认证方案（调用 {@link #securityScheme()}）；</li>
     *     <li>通过 {@link OpenAPI#addSecurityItem(SecurityRequirement)} 将 {@code "apikey"} 绑定为全局默认安全需求，使文档中的所有受保护接口默认支持在 Swagger UI 中携带鉴权请求头；</li>
     *     <li>调用 {@link #getApiInfo()} 注入接口文档标题、描述、联系人及版本号等摘要信息并返回最终的 {@link OpenAPI} 实例。</li>
     * </ol>
     * </p>
     * <p>
     * 事务与校验说明：本方法无 {@code @Transactional} 事务注解、无 {@code @PreAuthorize}/{@code @Anonymous} 权限注解、无 {@code @Validated}/{@code @Valid} 参数校验注解。
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>入参：无入参；</li>
     *     <li>返回值：非空的 {@link OpenAPI} 单例对象，包含 {@code components.securitySchemes["apikey"]}、全局 {@code security} 列表与 {@code info} 元信息；</li>
     *     <li>异常与并发：仅在 Spring 容器启动初始化阶段执行一次，无并发竞争；若 {@link #DoupiConfig} 未能正确注入（如脱离 Spring 容器直接调用），将在内部调用 {@link #getApiInfo()} 时抛出 {@link NullPointerException}。</li>
     * </ul>
     * </p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：Spring IoC 容器在初始化配置类 {@code SwaggerConfig} 时调用本 {@code @Bean} 工厂方法；生成后的 Bean 由 Springdoc OpenAPI 自动配置读取并对外服务（如 {@code /v3/api-docs}、{@code /swagger-ui.html}）。</li>
     *     <li>内部依赖：依次调用本类 {@link #securityScheme()} 与 {@link #getApiInfo()} 方法，并组合 {@link OpenAPI}、{@link Components}、{@link SecurityRequirement}。</li>
     *     <li>下游交互：不操作任何数据库表，不发起外部网络或第三方 API 调用；仅间接通过 {@link #getApiInfo()} 读取 {@link DoupiConfig} 内存配置属性。</li>
     *     <li>返回流向：返回的 {@link OpenAPI} 对象注册为 Spring 容器单例 Bean，由 Springdoc 核心文档构建器持有并在接口文档请求时序列化输出给前端 Swagger UI。</li>
     * </ul>
     *
     * @return 自定义配置完成后的 {@link OpenAPI} 全局文档对象
     */
    @Bean
    public OpenAPI customOpenApi()
    {
        return new OpenAPI().components(new Components()
            // 在 OpenAPI Components 中注册标识为 "apikey" 的安全方案，key 需与下方 addList("apikey") 严格保持一致才能正确关联全局鉴权按钮
            .addSecuritySchemes("apikey", securityScheme()))
            // 挂载全局安全校验需求，避免需要在每个 Controller 接口上重复声明 @SecurityRequirement
            .addSecurityItem(new SecurityRequirement().addList("apikey"))
            // 绑定文档摘要信息（标题、描述、联系人、版本号）
            .info(getApiInfo());
    }
    
    /**
     * 创建并注册全局接口鉴权使用的 {@link SecurityScheme} Bean。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>构建 {@link SecurityScheme} 实例并将认证类型设为 {@link SecurityScheme.Type#APIKEY}；</li>
     *     <li>将参数名称设为 {@code "Authorization"}，位置设为 {@link SecurityScheme.In#HEADER}（即通过 HTTP 请求头传递令牌）；</li>
     *     <li>设置认证方案名称为 {@code "Bearer"}，提示调试者在 Swagger UI 的 Authorize 弹窗中按系统令牌规范填写请求头凭证。</li>
     * </ol>
     * </p>
     * <p>
     * 事务与校验说明：本方法无 {@code @Transactional} 事务注解、无 {@code @PreAuthorize}/{@code @Anonymous} 权限注解、无 {@code @Validated}/{@code @Valid} 参数校验注解。
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>入参：无入参；</li>
     *     <li>返回值：配置完成的 {@link SecurityScheme} 实例（type=APIKEY, name="Authorization", in=HEADER, scheme="Bearer"）；</li>
     *     <li>异常与并发：纯内存对象构造，不依赖外部状态，正常情况下不会抛出业务或运行时异常；作为 Spring 单例 Bean 使用，不存在并发修改问题。</li>
     * </ul>
     * </p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：Spring IoC 容器因 {@code @Bean} 注解注册该 Bean；同时被本类 {@link #customOpenApi()} 内部显式调用以添加到 {@link Components} 中（在 {@code @Configuration} 代理模式下返回容器管理的同一实例）。</li>
     *     <li>内部依赖：直接实例化并链式配置 {@link io.swagger.v3.oas.models.security.SecurityScheme}。</li>
     *     <li>下游交互：不操作任何数据库表，不调用任何外部接口或第三方服务。</li>
     *     <li>返回流向：返回给 Spring 容器及 {@link #customOpenApi()}，最终写入 OpenAPI 文档的 {@code components.securitySchemes} 节点并渲染为 Swagger UI 右上角的 Authorize 认证配置弹窗。</li>
     * </ul>
     *
     * @return 基于 HTTP {@code Authorization} 请求头的 {@link SecurityScheme} 安全方案对象
     */
    @Bean
    public SecurityScheme securityScheme()
    {
        return new SecurityScheme()
            // 采用 APIKEY 类型配合 HEADER 位置，使调试者可在 Authorize 弹窗直接输入完整 Authorization 头值（含 Bearer 前缀）而无需受限于单一 HTTP Bearer 解析
            .type(SecurityScheme.Type.APIKEY)
            // 指定令牌透传的 HTTP 请求头字段名，需与后端 Spring Security 令牌过滤器读取的请求头保持一致
            .name("Authorization")
            // 限定凭证仅从 HTTP Header 中读取，避免令牌出现在 URL Query 中造成日志泄露风险
            .in(SecurityScheme.In.HEADER)
            // 标注认证协议前缀标识为 Bearer，用于在文档中明示令牌格式规范
            .scheme("Bearer");
    }
    
    /**
     * 构建 OpenAPI 接口文档的基础摘要信息（{@link Info}）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *     <li>实例化 {@link Info} 对象并设置文档标题与系统业务描述；</li>
     *     <li>构造 {@link Contact} 联系人对象，从注入的 {@link #DoupiConfig} 中获取项目名称作为联系人名称；</li>
     *     <li>从 {@link #DoupiConfig} 中读取系统版本号并拼接前缀 {@code "版本号:"}，返回完整的文档摘要 {@link Info} 对象。</li>
     * </ol>
     * </p>
     * <p>
     * 事务与校验说明：本方法无 {@code @Transactional} 事务注解、无 {@code @PreAuthorize}/{@code @Anonymous} 权限注解、无 {@code @Validated}/{@code @Valid} 参数校验注解（非 {@code @Bean} 方法，仅作为辅助构建方法）。
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>入参：无入参；</li>
     *     <li>返回值：非空的 {@link Info} 对象，包含 {@code title}、{@code description}、{@code contact} 与 {@code version} 字段；</li>
     *     <li>空值与异常边界：若 {@link #DoupiConfig} 为 {@code null}（例如在非 Spring 环境下手动 {@code new SwaggerConfig()} 后调用本方法），调用 {@code DoupiConfig.getName()} 时会抛出 {@link NullPointerException}；若配置文件未配置 {@code doupi.version} 导致 {@code getVersion()} 返回 {@code null}，字符串拼接会生成 {@code "版本号:null"}；若 {@code getName()} 返回 {@code null}，则 {@link Contact#getName()} 为 {@code null}。</li>
     * </ul>
     * </p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：仅由本类 {@link #customOpenApi()} 在构建 {@link OpenAPI} Bean 时内部调用。</li>
     *     <li>内部依赖：调用 {@link DoupiConfig#getName()} 与 {@link DoupiConfig#getVersion()} 读取配置属性，并构造 {@link Info} 与 {@link Contact} 模型对象。</li>
     *     <li>下游交互：不操作任何数据库表，不调用外部接口或第三方服务；仅读取由 Spring Boot {@code @ConfigurationProperties(prefix = "doupi")} 绑定的本地配置 Bean {@link DoupiConfig}。</li>
     *     <li>返回流向：返回给 {@link #customOpenApi()} 挂载到 {@link OpenAPI#info(Info)}，最终体现在 OpenAPI 文档 JSON 的顶层 {@code info} 节点及 Swagger UI 页面头部展示区。</li>
     * </ul>
     *
     * @return 包含标题、描述、联系人及版本号的 {@link Info} 摘要对象
     */
    public Info getApiInfo()
    {
        return new Info()
            // 设置接口文档主标题，用于 Swagger UI 顶部展示与多服务文档区分
            .title("标题：豆皮管理系统_接口文档")
            // 设置接口文档描述信息（保留框架既有模板占位描述以确保兼容性）
            .description("描述：用于管理集团旗下公司的人员信息,具体包括XXX,XXX模块...")
            // 动态绑定配置文件 doupi.name 作为文档联系人名称，保持与当前应用标识一致
            .contact(new Contact().name(DoupiConfig.getName()))
            // 拼接配置文件 doupi.version 展示版本号，便于联调时确认后端接口文档对应的构建版本
            .version("版本号:" + DoupiConfig.getVersion());
    }
}
