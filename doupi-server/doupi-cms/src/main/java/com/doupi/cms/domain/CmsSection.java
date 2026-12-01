package com.doupi.cms.domain;

import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网页面动态区块实体类（映射数据库表 {@code doupi_cms_section}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（持久化领域实体）<br>
 * 所属模块：{@code doupi-cms}（官网门户与 Page Builder 页面搭建模块）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *   <li>表示可视化页面搭建（Page Builder）体系中归属于某个 {@link CmsPage} 的单个可编排内容区块，支持拖拽排序、显隐切换以及多类型差异化 JSON 内容配置。</li>
 *   <li>通过 {@code pageId} 与 {@code doupi_cms_page} 建立多对一归属关系，使官网各路由页面无需改代码即可动态组合首屏巨幕、成效战报、师资展示、校园实景、常见问答等模块。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖：
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@code Serializable} 序列化支持（便于随渲染结果存入 Redis）以及 {@code createTime}、{@code updateTime} 审计字段（由 {@code CmsSectionMapper.xml} 映射）。</li>
 *   <li>表结构补充说明：数据库表 {@code doupi_cms_section} 另含公开修订版本列 {@code revision} 与并发版本列 {@code version}（联合索引 {@code idx_section_revision(page_id, revision, sort_order)}），由 {@code PublicCmsMapper.alignSections} 在页面发布时统一对齐，未在本实体中直接映射为属性。</li>
 * </ul>
 * </p>
 * <p>
 * 适用场景：
 * <ul>
 *   <li>管理后台页面搭建器加载页面全部区块（含隐藏项）、新增/编辑/删除单个区块以及整页拖拽排版后批量覆盖保存（{@code batchSaveSections}）。</li>
 *   <li>页面渲染服务加载已开启可见开关（{@code isVisible = 1}）的有序区块列表并输出至官网前端组件渲染器。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>聚合引用实体：{@code com.doupi.cms.domain.CmsPage}（通过 {@code List<CmsSection> sections} 持有）</li>
 *       <li>管理后台控制器：{@code com.doupi.cms.controller.CmsPageBuilderController}（{@code GET /cms/builder/pages/{pageId}/sections}、{@code PUT /cms/builder/pages/{pageId}/sections}、{@code GET /cms/builder/pages/{pageId}}）</li>
 *       <li>业务层接口与实现：{@code com.doupi.cms.service.ICmsPageBuilderService} / {@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（{@code selectSectionsByPageId}、{@code selectSectionById}、{@code insertSection}、{@code updateSection}、{@code deleteSectionById}、{@code batchSaveSections}、{@code selectPageById}、{@code renderPage}）</li>
 *       <li>持久层接口：{@code com.doupi.cms.mapper.CmsSectionMapper}</li>
 *       <li>公开门户联动说明：{@code PublicCmsService.page} / {@code legacyPage} 经 {@code PublicCmsMapper.sections} 按已发布 {@code revision} 直接查询同表 {@code doupi_cms_section} 并执行字段白名单清洗。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>父类依赖：{@code com.doupi.common.core.domain.BaseEntity}</li>
 *       <li>缓存交互：随 {@code renderPage} 聚合结果缓存于 Redis {@code cms:page:render:{pageSlug}}（TTL 15 分钟），任意区块增删改或批量保存时均通过所属 {@code pageId} 精确失效对应页面缓存并使公开快照失效</li>
 *       <li>数据库映射：{@code CmsSectionMapper.xml}（{@code resultMap="CmsSectionResult"}） → MySQL 表 {@code doupi_cms_section}（外键关联 {@code doupi_cms_page.page_id}）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 */
public class CmsSection extends BaseEntity
{
    /** 序列化版本号，保障区块实体列表随渲染结果写入 Redis 缓存后的反序列化稳定性 */
    private static final long serialVersionUID = 1L;

    /**
     * 区块主键 ID
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.section_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。<br>
     * 新增落库时由 MyBatis {@code useGeneratedKeys="true" keyProperty="sectionId"} 自动回填；注意执行 {@code batchSaveSections} 会先删后插，原有 {@code sectionId} 会重新生成。
     * </p>
     */
    private Long sectionId;

    /**
     * 所属页面 ID
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.page_id}（{@code BIGINT NOT NULL}，索引 {@code idx_page_order(page_id, sort_order)}，外键关联 {@code doupi_cms_page.page_id}）。<br>
     * 安全约束：在 {@code CmsPageBuilderServiceImpl.updateSection} 中会强校验归属关系，禁止将区块跨页面移动（否则抛出 422 {@code ServiceException}）；在 {@code batchSaveSections} 中会统一覆盖为接口路径指定的 {@code pageId}。
     * </p>
     */
    private Long pageId;

    /**
     * 区块组件类型编码
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.section_type}（{@code VARCHAR(50) NOT NULL}）。<br>
     * 约定枚举值（与公开渲染白名单 {@code PublicCmsService.TYPES} 保持一致）：
     * <ul>
     *   <li>{@code "hero"}：首屏品牌巨幕</li>
     *   <li>{@code "results"}：核心办学成效战报看板</li>
     *   <li>{@code "intro"}：中心概况/办学介绍</li>
     *   <li>{@code "reasons"}：核心优势/选择理由</li>
     *   <li>{@code "stories"}：学子成长案例故事</li>
     *   <li>{@code "faculty"}：名师团队展示</li>
     *   <li>{@code "campus"}：校园环境与实景</li>
     *   <li>{@code "news"}：新闻资讯动态</li>
     *   <li>{@code "rich_text"}：自由富文本内容块</li>
     *   <li>{@code "faq"}：常见问答模块</li>
     * </ul>
     * 前端渲染器依据该字段决定使用哪个可视化组件解析 {@code contentData}。
     * </p>
     */
    private String sectionType;

    /**
     * 区块别名 / 后台展示名称
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.section_name}（{@code VARCHAR(100) NOT NULL}）。<br>
     * 用于管理后台区块大纲列表识别与区分同类型多个区块（例如“首屏品牌巨幕”、“核心办学成效战报看板”）。
     * </p>
     */
    private String sectionName;

    /**
     * 区块展示排序权重
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.sort_order}（{@code INT DEFAULT 0}，联合索引 {@code idx_page_order(page_id, sort_order)}）。<br>
     * 排序规则：数值越小展示越靠前；查询统一按 {@code sort_order asc, section_id asc} 排序；在 {@code CmsPageBuilderServiceImpl.batchSaveSections} 批量保存时会忽略旧值并按提交数组顺序从 {@code 1} 起依次递增重写。
     * </p>
     */
    private Integer sortOrder;

    /**
     * 区块是否对外可见开关
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.is_visible}（{@code TINYINT(1) DEFAULT 1}）。<br>
     * 字典值说明：{@code 1} = 可见（对外展示），{@code 0} = 隐藏（仅后台保留配置，前台渲染不输出）。<br>
     * {@code CmsSectionMapper.selectSectionsByPageId} 仅返回 {@code is_visible = 1} 的区块，{@code selectAllSectionsByPageId} 返回全部区块供后台编辑。
     * </p>
     */
    private Integer isVisible;

    /**
     * 区块专属详细配置 JSON 字符串
     * <p>
     * 对应数据库字段：{@code doupi_cms_section.content_data}（{@code JSON NOT NULL}）。<br>
     * 按 {@code sectionType} 承载对应组件的完整业务数据（如 {@code hero} 包含 {@code kicker}、{@code slogan}、{@code subtitle}、{@code noteYear}、{@code noteText}、{@code ctaText} 等键）。<br>
     * 落库须为合法 JSON 字符串；在 {@code CmsSectionMapper.xml#updateSection} 中仅当非 {@code null} 且非空串时才会更新该列。
     * </p>
     */
    private String contentData;

    /**
     * 获取区块主键 ID。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code sectionId} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务（无 {@code @Transactional}）、不涉及权限校验（无 {@code @PreAuthorize}/{@code @Anonymous}）、不涉及参数校验（无 {@code @Validated}/{@code @Valid}）。<br>
     * 异常与边界：不抛出异常；新增尚未落库前返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.updateSection}（按主键回查现存区块做归属校验）、MyBatis {@code updateSection} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code sectionId}）。</li>
     *   <li>下游交互：作为查询/更新条件作用于数据库表 {@code doupi_cms_section.section_id}。</li>
     *   <li>返回流向：返回至业务校验逻辑、SQL 绑定参数及前后端交互 JSON。</li>
     * </ul>
     * </p>
     *
     * @return 区块主键 ID（对应 {@code doupi_cms_section.section_id}），未落库时为 {@code null}
     */
    public Long getSectionId()
    {
        return sectionId;
    }

    /**
     * 设置区块主键 ID。
     * <p>
     * 业务逻辑：将入参 {@code sectionId} 赋值给当前实体的 {@code sectionId} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增或 {@code batchSaveSections} 重建时可为 {@code null}（入库后由数据库自增回填）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化、MyBatis {@code CmsSectionResult} 映射、{@code CmsSectionMapper.insertSection} 自增主键回填及 Redis 缓存反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code sectionId}）。</li>
     *   <li>下游交互：供后续单条更新操作定位 {@code doupi_cms_section} 记录。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param sectionId 区块主键 ID，新增时可为 {@code null}
     */
    public void setSectionId(Long sectionId)
    {
        this.sectionId = sectionId;
    }

    /**
     * 获取所属页面 ID。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code pageId} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；在 {@code updateSection} 中若返回非空且与库中所属页面不一致，将触发 422 业务异常阻止越权或误跨页移动。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.insertSection}/{@code updateSection}/{@code deleteSectionById}（失效对应页面公开快照与 Redis 渲染缓存）、MyBatis {@code insertSection} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code pageId}）。</li>
     *   <li>下游交互：传入 {@code PublicCmsMapper.invalidatePage}、{@code CmsPageBuilderServiceImpl.evictPageCacheByPageId} 及 {@code doupi_cms_section.page_id} 写入。</li>
     *   <li>返回流向：流向页面缓存失效链路、公开快照失效逻辑及前端区块归属展示。</li>
     * </ul>
     * </p>
     *
     * @return 所属页面主键 ID（对应 {@code doupi_cms_section.page_id}），未赋值时为 {@code null}
     */
    public Long getPageId()
    {
        return pageId;
    }

    /**
     * 设置所属页面 ID。
     * <p>
     * 业务逻辑：将入参 {@code pageId} 赋值给当前实体的 {@code pageId} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；落库时不可为 {@code null} 且须为 {@code doupi_cms_page} 中真实存在的 {@code page_id}（受外键约束 {@code fk_ref_115} 保护）。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.batchSaveSections}（强制绑定路径参数 {@code pageId}）、{@code updateSection}（回填现存归属 {@code pageId}）、Jackson 反序列化及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code pageId}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsSectionMapper.insertSection} → {@code doupi_cms_section.page_id}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param pageId 所属页面主键 ID，落库时必填且须关联已存在的 {@code doupi_cms_page.page_id}
     */
    public void setPageId(Long pageId)
    {
        this.pageId = pageId;
    }

    /**
     * 获取区块组件类型编码。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code sectionType} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertSection}/{@code updateSection} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code sectionType}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_section.section_type}。</li>
     *   <li>返回流向：流向官网前端与管理后台可视化搭建器的组件类型分发路由。</li>
     * </ul>
     * </p>
     *
     * @return 区块类型编码（如 {@code hero}/{@code results}/{@code intro}/{@code reasons}/{@code stories}/{@code faculty}/{@code campus}/{@code news}/{@code rich_text}/{@code faq}），未赋值时为 {@code null}
     */
    public String getSectionType()
    {
        return sectionType;
    }

    /**
     * 设置区块组件类型编码。
     * <p>
     * 业务逻辑：将入参 {@code sectionType} 赋值给当前实体的 {@code sectionType} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增落库时数据库列 {@code NOT NULL} 且最长 50 字符，若不在公开白名单 {@code PublicCmsService.TYPES} 内，对外公开渲染时将被自动忽略。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/pages/{pageId}/sections}）、MyBatis {@code CmsSectionResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code sectionType}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsSectionMapper} → {@code doupi_cms_section.section_type}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param sectionType 区块组件类型编码，落库时非空，最大长度 50 字符
     */
    public void setSectionType(String sectionType)
    {
        this.sectionType = sectionType;
    }

    /**
     * 获取区块别名 / 后台展示名称。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code sectionName} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未设置时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertSection}/{@code updateSection} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code sectionName}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_section.section_name}。</li>
     *   <li>返回流向：流向管理后台区块编排面板与页面渲染数据结构。</li>
     * </ul>
     * </p>
     *
     * @return 区块别名（对应 {@code doupi_cms_section.section_name}），未赋值时为 {@code null}
     */
    public String getSectionName()
    {
        return sectionName;
    }

    /**
     * 设置区块别名 / 后台展示名称。
     * <p>
     * 业务逻辑：将入参 {@code sectionName} 赋值给当前实体的 {@code sectionName} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；新增落库时数据库列为 {@code NOT NULL} 且最长 100 字符，修改时若为 {@code null} 或空串则跳过更新。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/pages/{pageId}/sections}）、MyBatis {@code CmsSectionResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code sectionName}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsSectionMapper} → {@code doupi_cms_section.section_name}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param sectionName 区块别名，落库时非空，最大长度 100 字符
     */
    public void setSectionName(String sectionName)
    {
        this.sectionName = sectionName;
    }

    /**
     * 获取区块展示排序权重。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code sortOrder} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertSection}/{@code updateSection} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code sortOrder}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_section.sort_order}，决定页面内区块渲染先后顺序。</li>
     *   <li>返回流向：返回至 SQL 参数及前端区块排序展示。</li>
     * </ul>
     * </p>
     *
     * @return 排序权重整数（越小越靠前，对应 {@code doupi_cms_section.sort_order}），未赋值时为 {@code null}
     */
    public Integer getSortOrder()
    {
        return sortOrder;
    }

    /**
     * 设置区块展示排序权重。
     * <p>
     * 业务逻辑：将入参 {@code sortOrder} 赋值给当前实体的 {@code sortOrder} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；在 {@code batchSaveSections} 批量保存流程中会由服务端按列表顺序从 {@code 1} 起依次覆盖赋值，确保排序连续无冲突。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.batchSaveSections}（{@code PUT /cms/builder/pages/{pageId}/sections} 循环调用 {@code sec.setSortOrder(order++)}）、Jackson 反序列化及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code sortOrder}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsSectionMapper.insertSection}/{@code updateSection} → {@code doupi_cms_section.sort_order}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param sortOrder 排序权重整数（数值越小越靠前），单条更新时传 {@code null} 表示保持原排序不变
     */
    public void setSortOrder(Integer sortOrder)
    {
        this.sortOrder = sortOrder;
    }

    /**
     * 获取区块可见状态开关。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code isVisible} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertSection}/{@code updateSection} 参数绑定及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code isVisible}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_section.is_visible}，影响前台 {@code selectSectionsByPageId}（过滤 {@code is_visible = 1}）查询结果。</li>
     *   <li>返回流向：流向 SQL 写入参数及后台区块显隐开关回显。</li>
     * </ul>
     * </p>
     *
     * @return 可见状态编码：{@code 1}=可见，{@code 0}=隐藏；未赋值时为 {@code null}
     */
    public Integer getIsVisible()
    {
        return isVisible;
    }

    /**
     * 设置区块可见状态开关。
     * <p>
     * 业务逻辑：将入参 {@code isVisible} 赋值给当前实体的 {@code isVisible} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；表字段为 {@code TINYINT(1) DEFAULT 1}，仅约定使用 {@code 1}（可见）或 {@code 0}（隐藏），更新时传入 {@code null} 则保持原值不变。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/pages/{pageId}/sections}）、MyBatis {@code CmsSectionResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code isVisible}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsSectionMapper} → {@code doupi_cms_section.is_visible}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param isVisible 可见状态编码，合法取值：{@code 1}（可见）、{@code 0}（隐藏），可为 {@code null}
     */
    public void setIsVisible(Integer isVisible)
    {
        this.isVisible = isVisible;
    }

    /**
     * 获取区块专属详细配置 JSON 字符串。
     * <p>
     * 业务逻辑：直接返回当前实体持有的 {@code contentData} 字段值。<br>
     * 事务/权限/校验：纯 POJO 读取方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；未赋值时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code insertSection}/{@code updateSection} 参数绑定及 Jackson 序列化（后台区块详情与渲染聚合响应）。</li>
     *   <li>内部依赖：无（直接读取成员变量 {@code contentData}）。</li>
     *   <li>下游交互：持久化至数据库列 {@code doupi_cms_section.content_data}（JSON 类型）。</li>
     *   <li>返回流向：流向官网前端各类型区块渲染组件及管理后台表单配置面板。</li>
     * </ul>
     * </p>
     *
     * @return 区块配置 JSON 字符串（对应 {@code doupi_cms_section.content_data}），未赋值时为 {@code null}
     */
    public String getContentData()
    {
        return contentData;
    }

    /**
     * 设置区块专属详细配置 JSON 字符串。
     * <p>
     * 业务逻辑：将入参 {@code contentData} 赋值给当前实体的 {@code contentData} 字段。<br>
     * 事务/权限/校验：纯 POJO 赋值方法，不涉及事务、权限校验及参数校验注解。<br>
     * 异常与边界：不抛出异常；数据库列类型为 {@code JSON NOT NULL}，新增或更新时若传入非合法 JSON 字符串将在数据库持久化阶段报错；单条更新时传入 {@code null} 或空串会被动态 SQL 忽略。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化（{@code PUT /cms/builder/pages/{pageId}/sections}）、MyBatis {@code CmsSectionResult} 映射及 Redis 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员变量 {@code contentData}）。</li>
     *   <li>下游交互：随实体流向 {@code CmsPageBuilderServiceImpl} → {@code CmsSectionMapper} → {@code doupi_cms_section.content_data}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul>
     * </p>
     *
     * @param contentData 合法的 JSON 格式配置字符串，结构与 {@code sectionType} 对应，新增落库时非空
     */
    public void setContentData(String contentData)
    {
        this.contentData = contentData;
    }
}
