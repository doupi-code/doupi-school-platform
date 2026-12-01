package com.doupi.cms.domain;

import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网全局布局与公共组件配置实体类（映射数据库表 {@code doupi_cms_global}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（持久化领域实体）<br>
 * 所属模块：{@code doupi-cms}（官网门户与 Page Builder 页面搭建模块）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *   <li>以“类别唯一（{@code uk_category}）+ 结构化 JSON 配置”的模型，统一存储官网全站复用的公共布局片段，包括顶部导航栏（{@code header}）、底部页脚与备案信息（{@code footer}）、全局 SEO（{@code seo}）以及悬浮入口（{@code floating}）。</li>
 *   <li>在可视化页面搭建（Page Builder）体系中作为全局共享配置载体，支持后台按类别读取与 Upsert 保存，并配合 Redis 缓存加速全站渲染。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖：
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@code Serializable} 序列化支持（供 {@code RedisCache} 缓存读写）以及 {@code createTime}、{@code updateTime} 等审计字段。</li>
 *   <li>说明：本类显式重新声明了 {@code remark} 字段及对应的 getter/setter，用于直接映射 {@code doupi_cms_global.remark} 列（覆盖父类 {@link BaseEntity#getRemark()} / {@link BaseEntity#setRemark(String)} 行为）。</li>
 * </ul>
 * </p>
 * <p>
 * 适用场景：
 * <ul>
 *   <li>管理后台配置官网全站导航菜单、品牌标识、咨询热线、版权及 ICP/公安备案号。</li>
 *   <li>{@code CmsPageBuilderServiceImpl.renderPage} 聚合渲染官网页面时，从 Redis（{@code cms:global:{category}}）或 MySQL 读取 {@code header}/{@code footer} 配置并拼装输出。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code com.doupi.cms.controller.CmsPageBuilderController}（{@code GET /cms/builder/global/{category}}、{@code PUT /cms/builder/global}）</li>
 *       <li>业务层接口与实现：{@code com.doupi.cms.service.ICmsPageBuilderService} / {@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（{@code getGlobal}、{@code getAllGlobals}、{@code saveGlobal}、{@code renderPage}）</li>
 *       <li>持久层接口：{@code com.doupi.cms.mapper.CmsGlobalMapper}</li>
 *       <li>同表只读联动说明：公开门户接口 {@code CmsPublicController.getGlobalLayout}（{@code GET /api/public/v1/cms/global/{category}}）经 {@code PublicCmsService.global} → {@code PublicCmsMapper.global} 直接读取同表 {@code doupi_cms_global.config_content} 并做白名单清洗，不直接依赖本实体类。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>父类依赖：{@code com.doupi.common.core.domain.BaseEntity}</li>
 *       <li>缓存交互：由 {@code CmsPageBuilderServiceImpl} 写入/读取 Redis 键 {@code cms:global:{category}}（TTL 30 分钟），更新时同步失效该键及 {@code cms:page:render:*}</li>
 *       <li>数据库映射：{@code CmsGlobalMapper.xml}（{@code resultMap="CmsGlobalResult"}） → MySQL 表 {@code doupi_cms_global}（支持 {@code ON DUPLICATE KEY UPDATE} 幂等 Upsert）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 */
public class CmsGlobal extends BaseEntity
{
    /** 序列化版本号，确保写入 Redis（cms:global:{category}）后的对象可稳定反序列化 */
    private static final long serialVersionUID = 1L;

    /**
     * 全局配置主键 ID
     * <p>
     * 对应数据库字段：{@code doupi_cms_global.id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。<br>
     * 执行 {@code CmsGlobalMapper.upsertGlobal} 插入新类别时由 MyBatis {@code useGeneratedKeys="true" keyProperty="id"} 回填自增主键。
     * </p>
     */
    private Long id;

    /**
     * 全局布局配置类别编码
     * <p>
     * 对应数据库字段：{@code doupi_cms_global.category}（{@code VARCHAR(50) NOT NULL}，唯一索引 {@code uk_category}）。<br>
     * 约定枚举值：
     * <ul>
     *   <li>{@code "header"}：官网顶部导航栏、品牌标识与快捷操作按钮配置</li>
     *   <li>{@code "footer"}：官网底部页脚、招生热线、地址、版权及 ICP/公安备案配置</li>
     *   <li>{@code "seo"}：全站默认 SEO 元信息配置</li>
     *   <li>{@code "floating"}：页面悬浮咨询/工具组件配置</li>
     * </ul>
     * 注意：公开免登录接口 {@code PublicCmsService.global} 出于安全边界仅白名单放行 {@code "header"} 与 {@code "footer"}；该字段同时参与 Redis 缓存键 {@code cms:global:{category}} 拼接。
     * </p>
     */
    private String category;

    /**
     * 具体布局配置的结构化 JSON 字符串
     * <p>
     * 对应数据库字段：{@code doupi_cms_global.config_content}（{@code JSON NOT NULL}）。<br>
     * 数据结构随 {@code category} 变化：如 {@code header} 包含 {@code brand}、{@code nav}、{@code quickActions}；{@code footer} 包含 {@code cta}、{@code brand}、{@code copyright}、{@code icp}、{@code icpUrl}、{@code policeBeian}、{@code policeBeianUrl} 等字段。
     * 入库时必须为合法 JSON 字符串，否则 MySQL {@code JSON} 列会拒绝写入。
     * </p>
     */
    private String configContent;

    /**
     * 配置项说明备注
     * <p>
     * 对应数据库字段：{@code doupi_cms_global.remark}（{@code VARCHAR(255) DEFAULT ''}）。<br>
     * 用于在后台记录该全局配置类别的用途说明（例如“官网顶部导航栏与全站菜单配置”）。
     * 注意：此处在子类中显式定义了同名字段，与父类 {@link BaseEntity} 的 {@code remark} 隔离，MyBatis 与 Jackson 均通过本类覆盖后的 getter/setter 读写本字段。
     * </p>
     */
    // 显式重声明 remark 以独立承载 doupi_cms_global.remark 列映射，避免仅依赖父类通用字段产生歧义
    private String remark;

    /**
     * 获取全局配置主键 ID。
     * <p>
     * 业务逻辑：直接返回当前实体的 {@code id} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务（无 {@code @Transactional}）、不涉及权限校验（无 {@code @PreAuthorize}/{@code @Anonymous}）、不涉及参数校验（无 {@code @Validated}/{@code @Valid}）。<br>
     * 异常与边界：不抛出异常；在按 {@code category} 首次提交 Upsert 落库前可能返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（{@code GET /cms/builder/global/{category}}）与 Redis 缓存序列化（{@code CmsPageBuilderServiceImpl.getGlobal}）。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code id}）。</li>
     *   <li>下游交互：无直接数据库写操作，仅反映 {@code doupi_cms_global.id} 查询或回填结果。</li>
     *   <li>返回流向：返回至管理后台前端或缓存序列化流。</li>
     * </ul>
     * </p>
     *
     * @return 主键 ID（对应 {@code doupi_cms_global.id}），未落库时为 {@code null}
     */
    public Long getId()
    {
        return id;
    }

    /**
     * 设置全局配置主键 ID。
     * <p>
     * 业务逻辑：将入参 {@code id} 赋值给当前实体的 {@code id} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null}（因 {@code upsertGlobal} 依赖 {@code category} 唯一键判定新增或更新，不强制依赖 {@code id}）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code CmsGlobalResult} 映射、{@code CmsGlobalMapper.upsertGlobal} 自增主键回填、Jackson 反序列化及 Redis 缓存反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code id}）。</li>
     *   <li>下游交互：更新实体内存状态，不直接触发 SQL。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param id 主键 ID（对应 {@code doupi_cms_global.id}），可为 {@code null}
     */
    public void setId(Long id)
    {
        this.id = id;
    }

    /**
     * 获取全局布局配置类别编码。
     * <p>
     * 业务逻辑：直接返回当前实体的 {@code category} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；若在保存流程中为 {@code null}，会导致 {@code doupi_cms_global.category} 非空约束异常且缓存键拼接为 {@code "cms:global:null"}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.saveGlobal}（拼接 Redis 缓存键 {@code cms:global:{category}} 执行精确驱逐）、MyBatis {@code CmsGlobalMapper.upsertGlobal} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code category}）。</li>
     *   <li>下游交互：在 {@code upsertGlobal} 中作为唯一键 {@code uk_category} 触发插入或冲突更新表 {@code doupi_cms_global}，并在 Redis 中定位待删除缓存键。</li>
     *   <li>返回流向：传递至 {@code CmsPageBuilderServiceImpl}、MyBatis SQL 参数以及前端 JSON 响应。</li>
     * </ul>
     * </p>
     *
     * @return 布局类别编码（{@code header}/{@code footer}/{@code seo}/{@code floating}），未赋值时为 {@code null}
     */
    public String getCategory()
    {
        return category;
    }

    /**
     * 设置全局布局配置类别编码。
     * <p>
     * 业务逻辑：将入参 {@code category} 赋值给当前实体的 {@code category} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；落库时不可为 {@code null} 且长度不超过 50 字符，须使用约定的全局类别值以匹配前后端渲染逻辑。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/global}）、MyBatis 结果集映射（{@code selectGlobalByCategory}/{@code selectAllGlobals}）及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code category}）。</li>
     *   <li>下游交互：随实体传入 {@code CmsPageBuilderServiceImpl.saveGlobal} → {@code CmsGlobalMapper.upsertGlobal} → {@code doupi_cms_global.category}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param category 布局类别编码，推荐取值：{@code header}、{@code footer}、{@code seo}、{@code floating}
     */
    public void setCategory(String category)
    {
        this.category = category;
    }

    /**
     * 获取具体布局配置的结构化 JSON 字符串。
     * <p>
     * 业务逻辑：直接返回当前实体的 {@code configContent} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}，在 {@code CmsPageBuilderServiceImpl.renderPage} 中对 {@code header}/{@code footer} 调用本方法前会先做判空保护。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.renderPage}（读取 {@code headerGlobal.getConfigContent()} 和 {@code footerGlobal.getConfigContent()} 组装渲染 Map）、MyBatis {@code upsertGlobal} 参数绑定、Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code configContent}）。</li>
     *   <li>下游交互：写入 {@code doupi_cms_global.config_content}（JSON 列），并在页面聚合渲染时写入 Redis 缓存 {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：流向官网前端页面渲染数据结构（{@code header}/{@code footer}）及管理后台 JSON 编辑器。</li>
     * </ul>
     * </p>
     *
     * @return 结构化 JSON 配置字符串（对应 {@code doupi_cms_global.config_content}），未赋值时为 {@code null}
     */
    public String getConfigContent()
    {
        return configContent;
    }

    /**
     * 设置具体布局配置的结构化 JSON 字符串。
     * <p>
     * 业务逻辑：将入参 {@code configContent} 赋值给当前实体的 {@code configContent} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；因数据库列类型为 {@code JSON NOT NULL}，若传入非法 JSON 格式或 {@code null}，将在 MySQL 执行 {@code upsertGlobal} 时触发数据库语法/约束异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/global}）、MyBatis 结果集映射（{@code CmsGlobalResult}）及 Redis 缓存反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code configContent}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl.saveGlobal} → {@code CmsGlobalMapper.upsertGlobal} → {@code doupi_cms_global.config_content}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param configContent 合法的 JSON 对象字符串，用于描述对应类别的全局布局配置，落库时非空
     */
    public void setConfigContent(String configContent)
    {
        this.configContent = configContent;
    }

    /**
     * 获取配置项说明备注（覆盖 {@link BaseEntity#getRemark()}）。
     * <p>
     * 业务逻辑：直接返回本类声明的 {@code remark} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未设置时返回 {@code null}（数据库中默认空串 {@code ''}）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code CmsGlobalMapper.upsertGlobal} 参数绑定、Jackson 序列化及 Redis 缓存序列化。</li>
     *   <li>内部依赖：无（直接读取本类成员变量 {@code remark}）。</li>
     *   <li>下游交互：映射至数据库列 {@code doupi_cms_global.remark}。</li>
     *   <li>返回流向：返回至 SQL 写入参数或管理后台展示界面。</li>
     * </ul>
     * </p>
     *
     * @return 说明备注文本（对应 {@code doupi_cms_global.remark}），未赋值时为 {@code null}
     */
    public String getRemark()
    {
        return remark;
    }

    /**
     * 设置配置项说明备注（覆盖 {@link BaseEntity#setRemark(String)}）。
     * <p>
     * 业务逻辑：将入参 {@code remark} 赋值给本类声明的 {@code remark} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null} 或空串，长度受数据库列 {@code VARCHAR(255)} 限制。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/global}）、MyBatis {@code CmsGlobalResult} 结果映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入本类成员变量 {@code remark}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl.saveGlobal} → {@code CmsGlobalMapper.upsertGlobal} → {@code doupi_cms_global.remark}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param remark 配置说明备注文本，最大长度 255 字符，可为 {@code null}
     */
    public void setRemark(String remark)
    {
        this.remark = remark;
    }
}
