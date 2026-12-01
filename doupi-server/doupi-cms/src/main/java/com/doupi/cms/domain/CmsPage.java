package com.doupi.cms.domain;

import java.util.List;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网页面定义实体类（映射数据库表 {@code doupi_cms_page}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（持久化领域实体 / 页面搭建聚合模型）<br>
 * 所属模块：{@code doupi-cms}（官网门户与 Page Builder 页面搭建模块）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *   <li>定义校园官网中每一个独立可访问路由页面的基础元数据，包括访问路由（{@code pageSlug}）、页面名称、SEO 三要素（标题/关键字/描述）以及发布状态。</li>
 *   <li>作为页面搭建（Page Builder）的聚合根载体，通过非持久化属性 {@code sections} 关联承载该页面下的有序动态区块列表（{@link CmsSection}）。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖：
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@code Serializable} 序列化支持及 {@code createTime}、{@code updateTime} 审计时间字段（由 {@code CmsPageMapper.xml} 映射到 {@code create_time}、{@code update_time}）。</li>
 *   <li>{@link CmsSection} 与 {@link List}：承载页面一对多动态区块集合，供后台页面详情回显使用。</li>
 *   <li>表结构补充说明：数据库表 {@code doupi_cms_page} 另含公开快照发布控制列（{@code revision}、{@code version}、{@code published_revision}、{@code published_at}、{@code published_by}），由 {@code PublicCmsMapper} 在新增/修改/发布事务中通过专用 SQL 维护，不在本实体中直接暴露。</li>
 * </ul>
 * </p>
 * <p>
 * 适用场景：
 * <ul>
 *   <li>管理后台维护官网各路由页面（如首页 {@code /}、校园实景 {@code /about/campuses}、常见问题 {@code /admissions/faq} 等）的增删改查与发布上线。</li>
 *   <li>页面渲染聚合服务 {@code CmsPageBuilderServiceImpl.renderPage} 按路由加载页面元数据并缓存至 Redis（{@code cms:page:render:{pageSlug}}）。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code com.doupi.cms.controller.CmsPageBuilderController}（{@code GET /cms/builder/pages}、{@code GET /cms/builder/pages/{pageId}}、{@code POST /cms/builder/pages}、{@code PUT /cms/builder/pages}、{@code DELETE /cms/builder/pages/{pageId}}、{@code POST /cms/builder/publish/{pageId}}）</li>
 *       <li>业务层接口与实现：{@code com.doupi.cms.service.ICmsPageBuilderService} / {@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（{@code selectPageList}、{@code selectPageById}、{@code selectPageBySlug}、{@code insertPage}、{@code updatePage}、{@code deletePageById}、{@code renderPage}、{@code evictPageCacheByPageId}）</li>
 *       <li>持久层接口：{@code com.doupi.cms.mapper.CmsPageMapper}</li>
 *       <li>公开门户联动说明：{@code PublicCmsV1Controller}（{@code /api/v1/public/pages}）与 {@code CmsPublicController}（{@code /api/public/v1/cms/page-render}）经 {@code PublicCmsService.page} → {@code PublicCmsMapper.page} 读取同表已发布快照，不直接返回本实体。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>父类依赖：{@code com.doupi.common.core.domain.BaseEntity}</li>
 *       <li>子实体聚合：{@code com.doupi.cms.domain.CmsSection}（一对多关联）</li>
 *       <li>缓存交互：随渲染结果写入 Redis 键 {@code cms:page:render:{pageSlug}}（TTL 15 分钟），页面修改/删除/发布时按 {@code pageSlug} 精确驱逐</li>
 *       <li>数据库映射：{@code CmsPageMapper.xml}（{@code resultMap="CmsPageResult"}） → MySQL 表 {@code doupi_cms_page}</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 */
public class CmsPage extends BaseEntity
{
    /** 序列化版本号，保障本实体随渲染结果写入 Redis 缓存后的反序列化兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 页面主键 ID
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.page_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。<br>
     * 新增落库时通过 MyBatis {@code useGeneratedKeys="true" keyProperty="pageId"} 自动回填；同时被 {@code doupi_cms_section.page_id} 外键引用。
     * </p>
     */
    private Long pageId;

    /**
     * 页面访问路由标识（Slug）
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.page_slug}（{@code VARCHAR(100) NOT NULL}，唯一索引 {@code uk_slug}，复合索引 {@code idx_page_public(status, page_slug)}）。<br>
     * 示例值：{@code "/"}、{@code "/about/campuses"}、{@code "/admissions/faq"}。<br>
     * 该字段是官网路由寻址的唯一依据，同时用于构造和失效 Redis 渲染缓存键 {@code cms:page:render:{pageSlug}}（首页会兼容处理 {@code "/"}、{@code "/index"}、{@code "/index.html"}）。
     * </p>
     */
    private String pageSlug;

    /**
     * 页面中文名称
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.page_name}（{@code VARCHAR(100) NOT NULL}）。<br>
     * 用于管理后台页面列表展示与检索（{@code selectPageList} 支持前后模糊查询 {@code LIKE}），例如“官网首页”、“校园实景”、“名师天团”。
     * </p>
     */
    private String pageName;

    /**
     * 页面 SEO 标题（HTML {@code <title>}）
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.seo_title}（{@code VARCHAR(200) DEFAULT NULL}）。<br>
     * 用于搜索引擎抓取与浏览器标签页标题展示，允许为空（更新时仅非 {@code null} 才覆写）。
     * </p>
     */
    private String seoTitle;

    /**
     * 页面 SEO 关键字（HTML {@code <meta name="keywords">}）
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.seo_keywords}（{@code VARCHAR(200) DEFAULT NULL}）。<br>
     * 通常以英文逗号分隔多个核心招生与教学关键词，允许为空。
     * </p>
     */
    private String seoKeywords;

    /**
     * 页面 SEO 摘要描述（HTML {@code <meta name="description">}）
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.seo_description}（{@code VARCHAR(500) DEFAULT NULL}）。<br>
     * 用于搜索引擎结果页摘要展示及分享卡片简介，允许为空。
     * </p>
     */
    private String seoDescription;

    /**
     * 页面发布状态
     * <p>
     * 对应数据库字段：{@code doupi_cms_page.status}（{@code CHAR(1) DEFAULT '0'}）。<br>
     * 字典值说明：{@code "0"} = 已发布（对外可见），{@code "1"} = 草稿（仅后台编辑不可公开访问）。<br>
     * 关键联动：当 {@code status} 为 {@code "0"} 时，{@code CmsPageBuilderServiceImpl.insertPage}、{@code updatePage} 及 {@code CmsPageBuilderController.publishPage} 会联动调用 {@code PublicCmsMapper.alignSections} 与 {@code publishPage} 推进公开修订版本号并记录发布人/发布时间。
     * </p>
     */
    private String status;

    /**
     * 页面内包含的动态区块列表（非数据库直接映射字段）
     * <p>
     * 聚合关系：一对多关联 {@code doupi_cms_section} 表记录（按 {@code sort_order asc, section_id asc} 排序）。<br>
     * 装配时机：仅在 {@code CmsPageBuilderServiceImpl.selectPageById} 查询页面详情时，通过 {@code sectionMapper.selectAllSectionsByPageId(pageId)} 填充（含隐藏区块，供后台可视化编辑器使用）；在 {@code selectPageList} 与 {@code selectPageBySlug} 返回结果中默认为 {@code null}。
     * </p>
     */
    // 非持久化聚合字段：不在 doupi_cms_page 表中存在，由 Service 层按需装配页面下的全部动态区块
    private List<CmsSection> sections;

    /**
     * 获取页面主键 ID。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code pageId} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务（无 {@code @Transactional}）、不涉及权限校验（无 {@code @PreAuthorize}/{@code @Anonymous}）、不涉及参数校验（无 {@code @Validated}/{@code @Valid}）。<br>
     * 异常与边界：不抛出异常；新增尚未落库前返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.insertPage}（发布公开快照）、{@code updatePage}（失效旧快照并对齐区块）、{@code renderPage}（按 {@code pageId} 查询可见区块）、MyBatis {@code updatePage} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code pageId}）。</li>
     *   <li>下游交互：传递给 {@code PublicCmsMapper.publishPage}/{@code invalidatePage}/{@code alignSections} 与 {@code CmsSectionMapper.selectSectionsByPageId}，操作 {@code doupi_cms_page} 与 {@code doupi_cms_section}。</li>
     *   <li>返回流向：返回至业务层后续数据库操作或管理后台前端 JSON 响应。</li>
     * </ul>
     * </p>
     *
     * @return 页面主键 ID（对应 {@code doupi_cms_page.page_id}），未落库时为 {@code null}
     */
    public Long getPageId()
    {
        return pageId;
    }

    /**
     * 设置页面主键 ID。
     * <p>
     * 业务逻辑：将入参 {@code pageId} 赋值给当前实体的 {@code pageId} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增时应为 {@code null}（由数据库自增回填），修改时必须传入有效主键否则更新影响 0 行。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/pages}）、MyBatis {@code CmsPageResult} 映射、{@code CmsPageMapper.insertPage} 自增主键回填及 Redis 缓存反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code pageId}）。</li>
     *   <li>下游交互：供后续 {@code updatePage}/{@code publishPage} 等操作定位 {@code doupi_cms_page} 行记录。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param pageId 页面主键 ID，新增时可为 {@code null}，编辑时须为已存在的记录 ID
     */
    public void setPageId(Long pageId)
    {
        this.pageId = pageId;
    }

    /**
     * 获取页面访问路由标识（Slug）。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code pageSlug} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}，调用方（如 {@code evictPageCache}）在缓存失效前会做非空判断。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderController.publishPage}、{@code CmsPageBuilderServiceImpl.updatePage}/{@code deletePageById}/{@code evictPageCacheByPageId}（驱逐 Redis 渲染缓存）、MyBatis {@code selectPageList}/{@code insertPage}/{@code updatePage} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code pageSlug}）。</li>
     *   <li>下游交互：参与 {@code doupi_cms_page.page_slug} 唯一键读写及 Redis 缓存键 {@code cms:page:render:{pageSlug}} 删除。</li>
     *   <li>返回流向：流向缓存清理逻辑、SQL 绑定参数及前端路由展示。</li>
     * </ul>
     * </p>
     *
     * @return 页面访问路由路径（如 {@code "/"} 或 {@code "/about/campuses"}），未赋值时为 {@code null}
     */
    public String getPageSlug()
    {
        return pageSlug;
    }

    /**
     * 设置页面访问路由标识（Slug）。
     * <p>
     * 业务逻辑：将入参 {@code pageSlug} 赋值给当前实体的 {@code pageSlug} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；落库时非空且受唯一索引 {@code uk_slug} 与最大长度 100 字符约束，重复路由将导致数据库唯一键冲突。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 列表查询绑定（{@code GET /cms/builder/pages}）、Jackson 反序列化（{@code POST/PUT /cms/builder/pages}）、MyBatis 结果映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code pageSlug}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsPageMapper} → {@code doupi_cms_page.page_slug}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param pageSlug 页面访问路由标识（建议以 {@code "/"} 开头，全站唯一，最长 100 字符）
     */
    public void setPageSlug(String pageSlug)
    {
        this.pageSlug = pageSlug;
    }

    /**
     * 获取页面中文名称。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code pageName} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未设置时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code selectPageList}（模糊检索条件）、{@code insertPage}/{@code updatePage} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code pageName}）。</li>
     *   <li>下游交互：映射至数据库列 {@code doupi_cms_page.page_name}。</li>
     *   <li>返回流向：返回至 SQL 绑定器、管理后台页面管理表格及渲染响应体。</li>
     * </ul>
     * </p>
     *
     * @return 页面中文名称（对应 {@code doupi_cms_page.page_name}），未赋值时为 {@code null}
     */
    public String getPageName()
    {
        return pageName;
    }

    /**
     * 设置页面中文名称。
     * <p>
     * 业务逻辑：将入参 {@code pageName} 赋值给当前实体的 {@code pageName} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增落库时数据库列为 {@code NOT NULL} 且最长 100 字符，编辑时传入空串或 {@code null} 会被动态 SQL 跳过。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 查询绑定、Jackson 反序列化（{@code POST/PUT /cms/builder/pages}）、MyBatis 结果映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code pageName}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsPageMapper} → {@code doupi_cms_page.page_name}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param pageName 页面中文名称，落库时非空，最大长度 100 字符；查询时作为模糊搜索关键词
     */
    public void setPageName(String pageName)
    {
        this.pageName = pageName;
    }

    /**
     * 获取页面 SEO 标题。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code seoTitle} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未配置时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertPage}/{@code updatePage} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code seoTitle}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_page.seo_title}。</li>
     *   <li>返回流向：流向后台页面配置表单及官网页面头部 {@code <title>} 渲染。</li>
     * </ul>
     * </p>
     *
     * @return SEO 标题文本（对应 {@code doupi_cms_page.seo_title}），未设置时为 {@code null}
     */
    public String getSeoTitle()
    {
        return seoTitle;
    }

    /**
     * 设置页面 SEO 标题。
     * <p>
     * 业务逻辑：将入参 {@code seoTitle} 赋值给当前实体的 {@code seoTitle} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null} 或空串（{@code updatePage} 仅在非 {@code null} 时更新），长度不超过 200 字符。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code POST/PUT /cms/builder/pages}）、MyBatis {@code CmsPageResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code seoTitle}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsPageMapper} → {@code doupi_cms_page.seo_title}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param seoTitle SEO 标题文案，最长 200 字符，可为 {@code null}
     */
    public void setSeoTitle(String seoTitle)
    {
        this.seoTitle = seoTitle;
    }

    /**
     * 获取页面 SEO 关键字。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code seoKeywords} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未配置时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertPage}/{@code updatePage} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code seoKeywords}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_page.seo_keywords}。</li>
     *   <li>返回流向：流向管理后台表单回显及页面 SEO 元标签渲染。</li>
     * </ul>
     * </p>
     *
     * @return SEO 关键字字符串（对应 {@code doupi_cms_page.seo_keywords}），未设置时为 {@code null}
     */
    public String getSeoKeywords()
    {
        return seoKeywords;
    }

    /**
     * 设置页面 SEO 关键字。
     * <p>
     * 业务逻辑：将入参 {@code seoKeywords} 赋值给当前实体的 {@code seoKeywords} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null} 或空串，长度受表字段 {@code VARCHAR(200)} 限制。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code POST/PUT /cms/builder/pages}）、MyBatis {@code CmsPageResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code seoKeywords}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsPageMapper} → {@code doupi_cms_page.seo_keywords}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param seoKeywords SEO 关键字（逗号分隔），最长 200 字符，可为 {@code null}
     */
    public void setSeoKeywords(String seoKeywords)
    {
        this.seoKeywords = seoKeywords;
    }

    /**
     * 获取页面 SEO 摘要描述。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code seoDescription} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未配置时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertPage}/{@code updatePage} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code seoDescription}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_page.seo_description}。</li>
     *   <li>返回流向：流向管理后台表单回显及官网 SEO 元标签渲染。</li>
     * </ul>
     * </p>
     *
     * @return SEO 描述文本（对应 {@code doupi_cms_page.seo_description}），未设置时为 {@code null}
     */
    public String getSeoDescription()
    {
        return seoDescription;
    }

    /**
     * 设置页面 SEO 摘要描述。
     * <p>
     * 业务逻辑：将入参 {@code seoDescription} 赋值给当前实体的 {@code seoDescription} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null} 或空串，长度受表字段 {@code VARCHAR(500)} 限制。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code POST/PUT /cms/builder/pages}）、MyBatis {@code CmsPageResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code seoDescription}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsPageMapper} → {@code doupi_cms_page.seo_description}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param seoDescription SEO 摘要描述文本，最长 500 字符，可为 {@code null}
     */
    public void setSeoDescription(String seoDescription)
    {
        this.seoDescription = seoDescription;
    }

    /**
     * 获取页面发布状态。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code status} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；在 {@code CmsPageBuilderServiceImpl.insertPage} 与 {@code updatePage} 中采用 {@code "0".equals(page.getStatus())} 判等，具备空值安全保护。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.insertPage}/{@code updatePage}（判断是否触发公开快照发布）、MyBatis {@code selectPageList}/{@code insertPage}/{@code updatePage} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code status}）。</li>
     *   <li>下游交互：决定是否执行 {@code PublicCmsMapper.alignSections} 与 {@code PublicCmsMapper.publishPage}，并持久化至 {@code doupi_cms_page.status}。</li>
     *   <li>返回流向：流向发布分支控制逻辑、SQL 绑定参数及管理后台状态展示。</li>
     * </ul>
     * </p>
     *
     * @return 发布状态编码：{@code "0"}=已发布，{@code "1"}=草稿；未赋值时为 {@code null}
     */
    public String getStatus()
    {
        return status;
    }

    /**
     * 设置页面发布状态。
     * <p>
     * 业务逻辑：将入参 {@code status} 赋值给当前实体的 {@code status} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；表字段为 {@code CHAR(1)}，合法枚举值为 {@code "0"}（已发布）与 {@code "1"}（草稿）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderController.publishPage}（{@code POST /cms/builder/publish/{pageId}} 中显式调用 {@code page.setStatus("0")} 标记发布）、Spring MVC 参数绑定、Jackson 反序列化及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code status}）。</li>
     *   <li>下游交互：随实体进入 {@code CmsPageBuilderServiceImpl.insertPage}/{@code updatePage} → {@code CmsPageMapper} &amp; {@code PublicCmsMapper} → {@code doupi_cms_page.status}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param status 发布状态编码，合法取值：{@code "0"}（已发布）、{@code "1"}（草稿），列表查询时可为 {@code null}
     */
    public void setStatus(String status)
    {
        this.status = status;
    }

    /**
     * 获取页面内包含的动态区块列表。
     * <p>
     * 业务逻辑：直接返回当前实体聚合持有的 {@code sections} 集合引用。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；仅在详情查询装配后非空，列表查询等未装配场景下返回 {@code null}，调用方需注意判空。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（{@code GET /cms/builder/pages/{pageId}} 返回页面详情及其全部区块）。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code sections}）。</li>
     *   <li>下游交互：无直接 SQL 写入（该字段不参与 {@code CmsPageMapper.xml} 的增改语句）。</li>
     *   <li>返回流向：序列化至管理后台 Page Builder 页面编辑器的区块画布数据源。</li>
     * </ul>
     * </p>
     *
     * @return 页面下属动态区块 {@link CmsSection} 列表；未装配时为 {@code null}，页面尚无区块时可为空集合
     */
    public List<CmsSection> getSections()
    {
        return sections;
    }

    /**
     * 设置页面内包含的动态区块列表。
     * <p>
     * 业务逻辑：将入参 {@code sections} 集合引用赋值给当前实体的 {@code sections} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；允许传入 {@code null} 或空集合，不会对外部传入列表执行深拷贝。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.selectPageById}（查询 {@code sectionMapper.selectAllSectionsByPageId(pageId)} 后调用本方法装配页面详情）、Jackson 反序列化及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code sections}）。</li>
     *   <li>下游交互：仅用于内存聚合视图组装，区块持久化另由 {@code CmsSectionMapper} 独立维护（对应 {@code PUT /cms/builder/pages/{pageId}/sections}）。</li>
     *   <li>返回流向：无返回值（{@code void}），结果随 {@code CmsPage} 返回至 {@code CmsPageBuilderController.getPageDetail}。</li>
     * </ul>
     * </p>
     *
     * @param sections 页面所属的 {@link CmsSection} 列表（通常已按 {@code sortOrder} 升序排列），可为 {@code null}
     */
    public void setSections(List<CmsSection> sections)
    {
        this.sections = sections;
    }
}
