package com.doupi.cms.service.impl;

import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.core.redis.RedisCache;
import com.doupi.cms.domain.*;
import com.doupi.cms.mapper.*;
import com.doupi.cms.service.ICmsPageBuilderService;

/**
 * 官网全站可视化页面搭建 (Page Builder) 服务实现类（MySQL 落库 + 公开快照版本控制 + Redis 多级缓存加速）
 *
 * <p><b>所属分层：</b>{@code ServiceImpl}（业务逻辑实现层）<br>
 * <b>所属模块：</b>{@code doupi-cms}（校园官网内容管理与页面搭建模块）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * <ol>
 *   <li><b>全局布局配置管理：</b>按布局类别（{@code header}/{@code footer}/{@code seo}/{@code floating}）读写全站共享 JSON 配置，
 *       读取优先命中 Redis（TTL 30 分钟），保存执行 MySQL Upsert 后同步驱逐全局配置缓存及全站页面渲染缓存。</li>
 *   <li><b>页面元数据与发布生命周期管理：</b>提供官网页面的列表查询、聚合详情加载（附带全量区块）、按路由 Slug 查询、新建、更新及级联删除；
 *       并在写操作事务内联动 {@code PublicCmsMapper} 维护页面修订号（{@code revision}/{@code version}）与公开快照元数据（{@code published_revision}/{@code published_at}/{@code published_by}），
 *       确保未发布或编辑中的半成品页面不会向公开门户泄露。</li>
 *   <li><b>动态区块编排管理：</b>支持按页面查询全部区块或仅可见区块、单区块增删改（含防跨页面移动校验）以及可视化画布的整页批量覆盖保存（先删后插并重排 {@code sortOrder}），
 *       任意区块变更均先使页面公开快照失效并精准清理对应页面渲染缓存。</li>
 *   <li><b>页面聚合渲染与缓存驱逐：</b>提供按路由 Slug 归一化后聚合页面元数据、可见区块与全局页眉/页脚的渲染缓存能力（TTL 15 分钟），
 *       并提供按 Slug（兼容首页 {@code /}、{@code /index}、{@code /index.html} 别名）及按 {@code pageId} 精确失效缓存的机制。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>Spring Framework（{@code @Service}、{@code @Autowired}、{@code @Transactional}）：服务 Bean 托管、依赖注入与声明式数据库事务控制。</li>
 *   <li>{@link RedisCache}：统一 Redis 缓存访问组件，承载全局配置缓存（{@code cms:global:*}）与页面渲染缓存（{@code cms:page:render:*}）的读写与失效。</li>
 *   <li>{@link CmsGlobalMapper} / {@link CmsPageMapper} / {@link CmsSectionMapper}：MyBatis 持久化 Mapper，分别操作 {@code doupi_cms_global}、{@code doupi_cms_page}、{@code doupi_cms_section} 三张核心业务表。</li>
 *   <li>{@link com.doupi.cms.mapper.PublicCmsMapper}：公开快照版本流转专用 Mapper，负责页面快照失效（{@code invalidatePage}）、区块版本号对齐（{@code alignSections}）与页面发布打标（{@code publishPage}）。</li>
 *   <li>{@code com.doupi.common.utils.SecurityUtils}：获取当前 Spring Security 登录用户 ID，作为发布审计人（{@code published_by}）。</li>
 *   <li>{@code com.doupi.common.exception.ServiceException}：业务规则校验失败时抛出结构化异常（如跨页面移动区块抛出 422）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为校园官网后台「全站页面搭建」与「全局导航与页脚」的核心服务实现，承载行政及宣传人员通过管理后台拖拽编排落地页、
 * 修改 SEO 元信息、保存草稿及一键发布上线的全链路业务；同时保留多级缓存渲染方法 {@link #renderPage(String)} 以兼容旧版聚合渲染调用（当前对外匿名门户接口已收口至 {@code PublicCmsService} 进行白名单投影与安全清洗）。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.cms.controller.CmsPageBuilderController}（路由前缀 {@code /cms/builder}，管理后台主调用方）：
 *           调用 {@code getGlobal}、{@code saveGlobal}、{@code selectPageList}、{@code selectPageById}、{@code insertPage}、{@code updatePage}、{@code deletePageById}、{@code selectSectionsByPageId}、{@code batchSaveSections}、{@code evictPageCache}。</li>
 *       <li>{@code com.doupi.cms.controller.CmsPublicController}（路由前缀 {@code /api/public/v1/cms}）：
 *           通过 {@code @Autowired} 保留注入了 {@link ICmsPageBuilderService} 引用（历史兼容字段，当前公开方法已切换至 {@code PublicCmsService}）。</li>
 *       <li>其余公开方法（{@code getAllGlobals}、{@code selectPageBySlug}、{@code selectSectionById}、{@code insertSection}、{@code updateSection}、{@code deleteSectionById}、{@code renderPage}）作为 {@link ICmsPageBuilderService} 接口完整能力保留，供内部扩展或兼容路径调用。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>持久层 Mapper：{@link CmsGlobalMapper} → {@code doupi_cms_global}；{@link CmsPageMapper} → {@code doupi_cms_page}；{@link CmsSectionMapper} → {@code doupi_cms_section}；{@link com.doupi.cms.mapper.PublicCmsMapper} → {@code doupi_cms_page}、{@code doupi_cms_section}。</li>
 *       <li>缓存层：{@link RedisCache} → Redis 键前缀 {@code cms:global:}（TTL 30 分钟）与 {@code cms:page:render:}（TTL 15 分钟）。</li>
 *       <li>安全上下文：{@code SecurityUtils.getUserId()}（发布时获取当前操作人主键）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 * 
 * @author doupi
 */
@Service
public class CmsPageBuilderServiceImpl implements ICmsPageBuilderService
{
    /** Redis 全局布局配置缓存键前缀，完整键格式为 {@code cms:global:{category}}（TTL 30 分钟） */
    private static final String CACHE_GLOBAL_PREFIX = "cms:global:";
    /** Redis 页面聚合渲染缓存键前缀，完整键格式为 {@code cms:page:render:{pageSlug}}（TTL 15 分钟） */
    private static final String CACHE_RENDER_PREFIX = "cms:page:render:";

    /** 公开门户快照与版本流转 Mapper，用于在页面及区块写事务中原子执行失效、版本对齐与发布打标 */
    @Autowired
    private com.doupi.cms.mapper.PublicCmsMapper publications;

    /** 官网全局布局配置 Mapper，负责 {@code doupi_cms_global} 表的按类查询、全量查询与幂等 Upsert */
    @Autowired
    private CmsGlobalMapper globalMapper;

    /** 官网页面定义 Mapper，负责 {@code doupi_cms_page} 表的增删改查 */
    @Autowired
    private CmsPageMapper pageMapper;

    /** 官网页面动态区块 Mapper，负责 {@code doupi_cms_section} 表的按页/按主键查询、增删改及按页清空 */
    @Autowired
    private CmsSectionMapper sectionMapper;

    /** 平台统一 Redis 缓存组件，用于缓存全局配置与页面渲染数据包并在写操作时主动驱逐 */
    @Autowired
    private RedisCache redisCache;

    // ================= 全局布局管理 =================

    /**
     * 按类别获取官网全局布局配置（Cache-Aside 旁路缓存模式）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>拼接 Redis 缓存键 {@code cms:global:{category}} 并尝试优先从缓存读取 {@link CmsGlobal}。</li>
     *   <li>若缓存命中则直接返回，避免穿透至 MySQL。</li>
     *   <li>若缓存未命中，回源调用 {@link CmsGlobalMapper#selectGlobalByCategory(String)} 查询数据库；若查询结果非空，回填至 Redis 并设置 30 分钟过期时间后返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读操作）。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#getGlobal} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验；内部 {@link #renderPage(String)} 也会直接调用。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code category} 对应数据库无记录时返回 {@code null}，且不向 Redis 写入空值占位（避免误缓存尚未初始化的合法配置项，但高频查询不存在的类别会直达数据库）。</li>
     *   <li>若 Redis 服务异常或数据库连接异常，会向上抛出对应运行时异常（如 {@code DataAccessException} / {@code RedisConnectionFailureException}），交由全局异常处理器处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/global/{category}}（{@code CmsPageBuilderController#getGlobal}）；以及本类内部 {@link #renderPage(String)}（传入 {@code "header"} 与 {@code "footer"}）。</li>
     *   <li>内部依赖：{@link RedisCache#getCacheObject(String)}、{@link CmsGlobalMapper#selectGlobalByCategory(String)}、{@link RedisCache#setCacheObject(String, Object, Integer, TimeUnit)}。</li>
     *   <li>下游交互：读写 Redis 键 {@code cms:global:{category}}；回源查询 MySQL 表 {@code doupi_cms_global}。</li>
     *   <li>返回流向：返回至 {@code CmsPageBuilderController#getGlobal} 封装为 {@code AjaxResult} 供后台表单回显，或被 {@link #renderPage(String)} 提取 {@code configContent} 拼装页面渲染结果。</li>
     * </ul></p>
     *
     * @param category 全局布局类别编码（如 {@code "header"}、{@code "footer"}、{@code "seo"}、{@code "floating"}），对应表 {@code doupi_cms_global.category} 唯一键
     * @return 命中的 {@link CmsGlobal} 配置实体；若缓存与数据库均无该类别记录则返回 {@code null}
     */
    @Override
    public CmsGlobal getGlobal(String category)
    {
        // 构造分类维度的全局配置缓存键，优先走 Redis 降低读库压力
        String cacheKey = CACHE_GLOBAL_PREFIX + category;
        CmsGlobal cached = redisCache.getCacheObject(cacheKey);
        if (cached != null)
        {
            return cached;
        }

        // 缓存未命中时回源 MySQL，仅在查到有效配置时回填 30 分钟缓存（写操作会主动精确失效）
        CmsGlobal global = globalMapper.selectGlobalByCategory(category);
        if (global != null)
        {
            redisCache.setCacheObject(cacheKey, global, 30, TimeUnit.MINUTES);
        }
        return global;
    }

    /**
     * 查询全部官网全局布局配置列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 直接委托 {@link CmsGlobalMapper#selectAllGlobals()} 查询 {@code doupi_cms_global} 表中的全部全局配置记录（如 header、footer、seo、floating 等），不经过 Redis 缓存。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读查询）。</li>
     *   <li>权限校验：本方法无权限注解，需由上层调用方控制访问权限。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当表中无任何记录时，MyBatis 返回空列表（{@code []}），不会返回 {@code null}。</li>
     *   <li>底层数据库访问异常将按运行时异常向上抛出。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库中暂无控制器直接调用，作为 {@link ICmsPageBuilderService#getAllGlobals()} 完整服务契约保留供后续后台总览或运维扩展调用。</li>
     *   <li>内部依赖：{@link CmsGlobalMapper#selectAllGlobals()}。</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_cms_global} 全量行。</li>
     *   <li>返回流向：返回 {@code List<CmsGlobal>} 供调用方遍历展示全站全局配置项。</li>
     * </ul></p>
     *
     * @return 全站所有 {@link CmsGlobal} 配置实体集合；无记录时返回空集合
     */
    @Override
    public List<CmsGlobal> getAllGlobals()
    {
        return globalMapper.selectAllGlobals();
    }

    /**
     * 保存（新增或覆盖更新）官网全局布局配置并联动驱逐相关 Redis 缓存
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsGlobalMapper#upsertGlobal(CmsGlobal)}，利用 MySQL {@code INSERT ... ON DUPLICATE KEY UPDATE} 按唯一键 {@code category} 幂等落库，并更新 {@code update_time}。</li>
     *   <li>当数据库受影响行数 {@code row > 0} 时，先删除对应类别的全局配置缓存键 {@code cms:global:{category}}。</li>
     *   <li>再扫描并批量删除全部 {@code cms:page:render:*} 页面渲染缓存键，防止已缓存页面继续展示旧版全局页眉或页脚。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 MySQL Upsert 语句具备语句级原子性；Redis 清理在落库成功后执行）。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#saveGlobal} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，依赖数据库列约束（{@code category} 非空、{@code config_content} 须为合法 JSON）。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>注意 MySQL {@code ON DUPLICATE KEY UPDATE} 语义：新插入返回 1，发生实际字段变更更新返回 2，新旧值完全一致未变动时可能返回 0（此时不触发缓存驱逐）。</li>
     *   <li>当不存在任何页面渲染缓存（{@code keys} 为 {@code null} 或空集合）时安全跳过批量删除，避免向 Redis 发送空集合删键命令。</li>
     *   <li>若 {@code global.getConfigContent()} 非合法 JSON 字符串，MySQL JSON 列会抛出 {@code DataIntegrityViolationException} 并向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/global}（{@code CmsPageBuilderController#saveGlobal}）。</li>
     *   <li>内部依赖：{@link CmsGlobalMapper#upsertGlobal(CmsGlobal)}、{@link RedisCache#deleteObject(String)}、{@link RedisCache#keys(String)}、{@link RedisCache#deleteObject(Collection)}。</li>
     *   <li>下游交互：写入 MySQL 表 {@code doupi_cms_global}；删除 Redis 键 {@code cms:global:{category}} 及匹配 {@code cms:page:render:*} 的全部页面渲染缓存键。</li>
     *   <li>返回流向：受影响行数返回至 {@code CmsPageBuilderController#saveGlobal}，经 {@code BaseController.toAjax(int)} 转为成功/失败 {@code AjaxResult}。</li>
     * </ul></p>
     *
     * @param global 待保存的全局布局配置实体，必须包含非空 {@code category}（唯一键）与合法 JSON 格式的 {@code configContent}，可选 {@code remark}
     * @return 数据库受影响行数（MySQL Upsert：插入通常为 1、字段变更更新通常为 2、未变化为 0）
     */
    @Override
    public int saveGlobal(CmsGlobal global)
    {
        int row = globalMapper.upsertGlobal(global);
        if (row > 0)
        {
            // 主动驱逐全局缓存
            redisCache.deleteObject(CACHE_GLOBAL_PREFIX + global.getCategory());
            // 清理所有页面渲染缓存 (因为包含全局Header/Footer)
            Collection<String> keys = redisCache.keys(CACHE_RENDER_PREFIX + "*");
            if (keys != null && !keys.isEmpty())
            {
                redisCache.deleteObject(keys);
            }
        }
        return row;
    }

    // ================= 页面管理 =================

    /**
     * 按条件查询官网页面定义列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 委托 {@link CmsPageMapper#selectPageList(CmsPage)}，支持按 {@code pageName}（前后模糊匹配）、{@code pageSlug}（精确匹配）与 {@code status}（精确匹配）动态过滤，
     * 结果按 {@code page_id ASC} 排序；当上游 Controller 先行调用 {@code PageHelper.startPage()} 时，本次查询会被 PageHelper 拦截自动物理分页。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读查询）。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#listPages} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤字段均允许为 {@code null} 或空字符串。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>过滤条件全为空时返回全部页面（受上游分页参数限制）；无匹配记录时返回空集合 {@code []}。</li>
     *   <li>列表查询出于性能考量不级联加载各页面的 {@code sections} 子列表。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages}（{@code CmsPageBuilderController#listPages}）。</li>
     *   <li>内部依赖：{@link CmsPageMapper#selectPageList(CmsPage)}。</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_cms_page}。</li>
     *   <li>返回流向：返回 {@code List<CmsPage>}（分页场景下为 PageHelper 的 {@code Page} 实例）至 {@code CmsPageBuilderController#listPages}，组装为 {@code TableDataInfo} 输出至管理后台页面列表。</li>
     * </ul></p>
     *
     * @param page 页面查询条件实体，可选字段：{@code pageName}（模糊）、{@code pageSlug}（精确）、{@code status}（{@code "0"}=已发布，{@code "1"}=草稿）
     * @return 符合条件的 {@link CmsPage} 列表（不含下属 {@code sections}）
     */
    @Override
    public List<CmsPage> selectPageList(CmsPage page)
    {
        return pageMapper.selectPageList(page);
    }

    /**
     * 按主键查询官网页面详情并聚合加载其下属全部动态区块（含隐藏区块）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsPageMapper#selectPageById(Long)} 查询页面基础元数据与 SEO 信息。</li>
     *   <li>若页面存在（非 {@code null}），再调用 {@link CmsSectionMapper#selectAllSectionsByPageId(Long)} 按 {@code sort_order ASC, section_id ASC} 查询该页面下包含隐藏态在内的全部区块，挂载至 {@code page.sections} 属性。</li>
     *   <li>返回组装完成的聚合 {@link CmsPage} 对象。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（两次独立只读查询）。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#getPageDetail}（{@code cms:config:list}）与 {@code publishPage}（{@code cms:config:edit}）分别鉴权。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code pageId} 为 {@code null} 或数据库查无该页面时，直接返回 {@code null}，不会触发多余的区块查询。</li>
     *   <li>当页面存在但尚未编排任何区块时，{@code page.sections} 为空集合 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController#getPageDetail}）；{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}）。</li>
     *   <li>内部依赖：{@link CmsPageMapper#selectPageById(Long)}、{@link CmsSectionMapper#selectAllSectionsByPageId(Long)}。</li>
     *   <li>下游交互：依次查询 MySQL 表 {@code doupi_cms_page} 与 {@code doupi_cms_section}。</li>
     *   <li>返回流向：在详情接口中封装为 {@code AjaxResult} 供页面搭建器回显元数据与区块画布；在发布接口中用于存在性校验并置 {@code status="0"} 后透传给 {@link #updatePage(CmsPage)}。</li>
     * </ul></p>
     *
     * @param pageId 官网页面主键 ID
     * @return 包含全量 {@code sections} 列表的 {@link CmsPage} 聚合实体；页面不存在时返回 {@code null}
     */
    @Override
    public CmsPage selectPageById(Long pageId)
    {
        CmsPage page = pageMapper.selectPageById(pageId);
        if (page != null)
        {
            // 管理后台详情回显需包含隐藏区块（is_visible=0），因此调用 selectAllSectionsByPageId 而非仅可见查询
            page.setSections(sectionMapper.selectAllSectionsByPageId(pageId));
        }
        return page;
    }

    /**
     * 按路由标识（Slug）查询单个官网页面基础元数据
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 直接委托 {@link CmsPageMapper#selectPageBySlug(String)} 按唯一索引列 {@code page_slug} 查询单条页面记录（不含区块集合，不做路径归一化与缓存）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读查询）。</li>
     *   <li>权限校验：本方法无权限注解，需由上层调用方控制访问边界。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code pageSlug} 为 {@code null} 或无匹配记录时返回 {@code null}。</li>
     *   <li>注意本方法按原始入参精确匹配，不会自动补齐前导 {@code "/"}，调用方需传入规范化的 Slug（如 {@code "/"}、{@code "/about"}）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库中暂无控制器直接调用，作为 {@link ICmsPageBuilderService#selectPageBySlug(String)} 服务契约保留。</li>
     *   <li>内部依赖：{@link CmsPageMapper#selectPageBySlug(String)}。</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_cms_page}（命中唯一索引 {@code uk_slug}）。</li>
     *   <li>返回流向：返回 {@link CmsPage} 供调用方检查路由冲突或读取页面元信息。</li>
     * </ul></p>
     *
     * @param pageSlug 页面访问路由标识（如 {@code "/"}、{@code "/about/campuses"}）
     * @return 匹配的 {@link CmsPage} 实体；不存在时返回 {@code null}
     */
    @Override
    public CmsPage selectPageBySlug(String pageSlug)
    {
        return pageMapper.selectPageBySlug(pageSlug);
    }

    /**
     * 新增官网页面定义，并在初始状态为“已发布”时同步写入公开快照发布元数据
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsPageMapper#insertPage(CmsPage)} 将页面路由、名称、SEO 信息及状态写入 {@code doupi_cms_page}，并通过 MyBatis {@code useGeneratedKeys} 回填自增主键 {@code page.pageId}。</li>
     *   <li>检查 {@code "0".equals(page.getStatus())}：若新建页面直接处于已发布态，则在同一事务内调用 {@link com.doupi.cms.mapper.PublicCmsMapper#publishPage(long, long)}，
     *       将 {@code published_revision} 同步为当前 {@code revision}，并写入 UTC 发布时间（{@code UTC_TIMESTAMP(3)}）与当前登录用户 ID（{@code published_by}），使公开门户接口立即可查。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保证页面主记录插入与公开快照发布打标同成功同回滚。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#addPage} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}；数据库 {@code page_slug} 唯一约束冲突将抛出 {@code DuplicateKeyException}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>若初始状态为草稿（如 {@code "1"} 或 {@code null}），仅落库不调用 {@code publishPage}，页面保持未发布状态（{@code published_revision} 为 {@code NULL}）。</li>
     *   <li>若 {@code status="0"} 时当前线程缺少有效的登录安全上下文，{@code SecurityUtils.getUserId()} 会抛出 {@code ServiceException}，触发事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/builder/pages}（{@code CmsPageBuilderController#addPage}）。</li>
     *   <li>内部依赖：{@link CmsPageMapper#insertPage(CmsPage)}、{@link com.doupi.cms.mapper.PublicCmsMapper#publishPage(long, long)}、{@code SecurityUtils.getUserId()}。</li>
     *   <li>下游交互：写入并按需更新 MySQL 表 {@code doupi_cms_page}。</li>
     *   <li>返回流向：返回插入受影响行数至 {@code CmsPageBuilderController#addPage}，经 {@code toAjax(int)} 转为标准 {@code AjaxResult}。</li>
     * </ul></p>
     *
     * @param page 待新增的页面实体，核心字段包括 {@code pageSlug}（唯一）、{@code pageName}、SEO 字段及 {@code status}（{@code "0"}=已发布，{@code "1"}=草稿）
     * @return 数据库插入受影响行数（成功通常为 1）
     */
    @Override
    @Transactional
    public int insertPage(CmsPage page)
    {
        int rows=pageMapper.insertPage(page);
        // 若创建时即设为已发布（status="0"），必须在同一事务内补齐 published_revision/published_at/published_by，否则公开门户快照查询会过滤掉该页面
        if("0".equals(page.getStatus())) publications.publishPage(page.getPageId(),com.doupi.common.utils.SecurityUtils.getUserId());
        return rows;
    }

    /**
     * 更新官网页面元数据与发布状态，同步维护公开快照版本一致性并失效页面渲染缓存
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>先调用 {@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)} 原子递增页面 {@code revision}/{@code version} 并置空 {@code published_revision}/{@code published_at}，
     *       确保更新过程中以及切换为草稿态时，公开接口无法读到旧快照或半成品数据。</li>
     *   <li>调用 {@link CmsPageMapper#updatePage(CmsPage)} 选择性更新页面非空字段（Slug、名称、SEO 信息、状态及 {@code update_time}）。</li>
     *   <li>若更新命中记录（{@code row > 0}）且目标状态为已发布（{@code "0".equals(page.getStatus())}），先调用 {@link com.doupi.cms.mapper.PublicCmsMapper#alignSections(long)} 将该页面所有区块的 {@code revision} 统一对齐至页面最新 {@code revision}（并递增区块 {@code version}），
     *       再调用 {@link com.doupi.cms.mapper.PublicCmsMapper#publishPage(long, long)} 写入发布版本、UTC 发布时间与当前发布人 ID。</li>
     *   <li>若更新成功且入参携带了 {@code pageSlug}，调用 {@link #evictPageCache(String)} 驱逐该路由（及首页别名）对应的 Redis 渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保「失效旧快照 → 更新页面 → 对齐区块版本 → 打发布标」四步数据库操作原子提交或回滚。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#editPage} 与 {@code publishPage} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，要求 {@code page.pageId} 非空（否则调用 {@code invalidatePage(long)} 自动拆箱会抛出 {@code NullPointerException}）。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>若将已发布页面修改为草稿（{@code status="1"}），由于第 1 步已执行 {@code invalidatePage} 且第 3 步不会重新发布，页面会立即从公开门户下线。</li>
     *   <li>若调用方仅修改元数据且未传入 {@code pageSlug}（为 {@code null}），不会触发缓存清理；发布入口 {@code CmsPageBuilderController#publishPage} 会先反查完整页面并在返回前再次显式调用 {@link #evictPageCache(String)} 兜底。</li>
     *   <li>若修改后的 {@code pageSlug} 与其他页面冲突，数据库抛出 {@code DuplicateKeyException} 并回滚整个事务。</li>
     *   <li>若 {@code status="0"} 时缺少登录上下文，{@code SecurityUtils.getUserId()} 抛出 {@code ServiceException} 触发事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/pages}（{@code CmsPageBuilderController#editPage}）；{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}）。</li>
     *   <li>内部依赖：{@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)}、{@link CmsPageMapper#updatePage(CmsPage)}、{@link com.doupi.cms.mapper.PublicCmsMapper#alignSections(long)}、{@link com.doupi.cms.mapper.PublicCmsMapper#publishPage(long, long)}、{@code SecurityUtils.getUserId()}、{@link #evictPageCache(String)}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code doupi_cms_page} 与 {@code doupi_cms_section}；删除 Redis 键 {@code cms:page:render:{pageSlug}}（及首页别名键）。</li>
     *   <li>返回流向：返回受影响行数至 {@code CmsPageBuilderController#editPage} 转为 {@code AjaxResult}，或在 {@code publishPage} 中驱动发布上线流程。</li>
     * </ul></p>
     *
     * @param page 待更新的页面实体，必须包含非空 {@code pageId}，其余字段按非空动态更新；当 {@code status="0"} 时触发整页快照对齐与发布
     * @return {@code doupi_cms_page} 主表更新受影响行数（未命中记录返回 0）
     */
    @Override
    @Transactional
    public int updatePage(CmsPage page)
    {
        // 先递增 revision 并清空公开快照标记，防止页面从发布切草稿或更新中途暴露不一致的旧快照
        publications.invalidatePage(page.getPageId());
        int row = pageMapper.updatePage(page);
        // 仅当主表更新成功且目标态为已发布时，先将所有区块 revision 对齐到页面新 revision，再原子对外标记发布
        if(row>0 && "0".equals(page.getStatus())) {
            publications.alignSections(page.getPageId());
            publications.publishPage(page.getPageId(),com.doupi.common.utils.SecurityUtils.getUserId());
        }
        // 页面落库后按路由 Slug 精确驱逐 Redis 渲染缓存，避免缓存与数据库脱节
        if (row > 0 && page.getPageSlug() != null)
        {
            evictPageCache(page.getPageSlug());
        }
        return row;
    }

    /**
     * 级联删除指定官网页面及其下属全部动态区块，并失效对应渲染缓存
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>先按 {@code pageId} 查询页面元数据，若存在则提前按其 {@code pageSlug} 调用 {@link #evictPageCache(String)} 驱逐 Redis 渲染缓存（避免删除主表后再无从获知路由 Slug）。</li>
     *   <li>调用 {@link CmsSectionMapper#deleteSectionsByPageId(Long)} 物理删除该页面关联的全部区块记录（满足子表外键约束并避免孤儿区块残留）。</li>
     *   <li>调用 {@link CmsPageMapper#deletePageById(Long)} 物理删除页面主记录并返回删除行数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保障区块表与页面主表级联删除的原子性。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#removePage} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>若 {@code pageId} 不存在，{@code page} 为 {@code null} 时安全跳过缓存清理，后续两步删除均影响 0 行并返回 {@code 0}。</li>
     *   <li>若区块或页面删除过程中发生数据库异常，事务回滚；此前已驱逐的 Redis 缓存会在下次读请求时自动回源重建，不影响最终一致性。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController#removePage}）。</li>
     *   <li>内部依赖：{@link CmsPageMapper#selectPageById(Long)}、{@link #evictPageCache(String)}、{@link CmsSectionMapper#deleteSectionsByPageId(Long)}、{@link CmsPageMapper#deletePageById(Long)}。</li>
     *   <li>下游交互：查询并删除 MySQL 表 {@code doupi_cms_page}，级联删除 {@code doupi_cms_section}；删除 Redis 键 {@code cms:page:render:{pageSlug}}（及首页别名键）。</li>
     *   <li>返回流向：返回页面主表删除行数至 {@code CmsPageBuilderController#removePage}，经 {@code toAjax(int)} 转为标准 {@code AjaxResult}。</li>
     * </ul></p>
     *
     * @param pageId 待删除的官网页面主键 ID
     * @return {@code doupi_cms_page} 删除受影响行数（页面不存在时返回 0）
     */
    @Override
    @Transactional
    public int deletePageById(Long pageId)
    {
        // 必须在物理删除前反查 pageSlug，否则删除后无法定位需要驱逐的 Redis 渲染缓存键
        CmsPage page = pageMapper.selectPageById(pageId);
        if (page != null)
        {
            evictPageCache(page.getPageSlug());
        }
        // 先删子表区块再删主表页面，避免触发外键约束异常或遗留孤儿区块数据
        sectionMapper.deleteSectionsByPageId(pageId);
        return pageMapper.deletePageById(pageId);
    }

    // ================= 动态区块管理 =================

    /**
     * 按所属页面 ID 查询动态区块列表（可控制是否包含已隐藏区块）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 根据 {@code includeHidden} 开关路由至不同查询语句，结果均按 {@code sort_order ASC, section_id ASC} 升序排列：
     * <ul>
     *   <li>{@code includeHidden == true}：调用 {@link CmsSectionMapper#selectAllSectionsByPageId(Long)} 返回全部区块（含 {@code is_visible = 0} 的隐藏区块），供后台搭建器完整编辑。</li>
     *   <li>{@code includeHidden == false}：调用 {@link CmsSectionMapper#selectSectionsByPageId(Long)} 仅返回可见区块（{@code is_visible = 1}），供前台展示或预览。</li>
     * </ul></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读查询）。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#getPageSections} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当页面无区块或 {@code pageId} 不存在时返回空集合 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController#getPageSections}，固定传 {@code includeHidden=true}）。</li>
     *   <li>内部依赖：{@link CmsSectionMapper#selectAllSectionsByPageId(Long)}、{@link CmsSectionMapper#selectSectionsByPageId(Long)}。</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_cms_section}（命中索引 {@code idx_page_order(page_id, sort_order)}）。</li>
     *   <li>返回流向：返回有序 {@code List<CmsSection>} 至 {@code CmsPageBuilderController#getPageSections}，供后台页面搭建画布渲染区块列表。</li>
     * </ul></p>
     *
     * @param pageId        所属官网页面主键 ID
     * @param includeHidden 是否包含隐藏区块（{@code true}=返回全部区块含 {@code isVisible=0}，{@code false}=仅返回 {@code isVisible=1} 可见区块）
     * @return 按 {@code sort_order ASC, section_id ASC} 排序的 {@link CmsSection} 列表
     */
    @Override
    public List<CmsSection> selectSectionsByPageId(Long pageId, boolean includeHidden)
    {
        // 区分后台全量编排（含隐藏区块）与前台可见渲染两种查询口径
        if (includeHidden)
        {
            return sectionMapper.selectAllSectionsByPageId(pageId);
        }
        return sectionMapper.selectSectionsByPageId(pageId);
    }

    /**
     * 按主键查询单个动态区块详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 直接委托 {@link CmsSectionMapper#selectSectionById(Long)} 查询单条区块完整配置（含 {@code contentData} JSON 与排序/显隐属性）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读查询）。</li>
     *   <li>权限校验：本方法无权限注解，需由上层调用方控制权限。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code sectionId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库中暂无控制器直接调用，作为 {@link ICmsPageBuilderService#selectSectionById(Long)} 服务契约保留。</li>
     *   <li>内部依赖：{@link CmsSectionMapper#selectSectionById(Long)}。</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_cms_section} 主键记录。</li>
     *   <li>返回流向：返回 {@link CmsSection} 实体供单区块编辑或核验使用。</li>
     * </ul></p>
     *
     * @param sectionId 动态区块主键 ID
     * @return 匹配的 {@link CmsSection} 实体；不存在时返回 {@code null}
     */
    @Override
    public CmsSection selectSectionById(Long sectionId)
    {
        return sectionMapper.selectSectionById(sectionId);
    }

    /**
     * 新增单个动态区块，并同步使所属页面公开快照失效与驱逐渲染缓存
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)} 使所属页面的公开快照失效（递增 {@code revision}/{@code version} 并清空发布标记），确保新增未发布区块不破坏公开版本一致性。</li>
     *   <li>调用 {@link CmsSectionMapper#insertSection(CmsSection)} 插入区块记录并回填自增主键 {@code section.sectionId}。</li>
     *   <li>调用 {@link #evictPageCacheByPageId(Long)} 根据 {@code pageId} 反查页面路由并清理对应 Redis 渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保页面快照失效与区块落库在同一事务内原子执行。</li>
     *   <li>权限校验：本方法无权限注解，需由上层调用方执行管理端写权限校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}；要求 {@code section.pageId} 非空（否则自动拆箱触发 {@code NullPointerException}），且 {@code contentData} 须符合表 JSON 列约束。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>若 {@code section.pageId} 对应的主页面不存在，MySQL 外键约束会抛出 {@code DataIntegrityViolationException} 并回滚事务。</li>
     *   <li>新增后所属页面处于待重新发布状态，需显式触发发布流程（如 {@link #updatePage(CmsPage)} 置 {@code status="0"}）对齐区块 {@code revision} 后方可在公开门户生效。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库中暂无控制器直接调用（后台统一走整页批量覆盖接口 {@code batchSaveSections}），作为 {@link ICmsPageBuilderService#insertSection(CmsSection)} 服务契约保留。</li>
     *   <li>内部依赖：{@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)}、{@link CmsSectionMapper#insertSection(CmsSection)}、{@link #evictPageCacheByPageId(Long)}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code doupi_cms_page}，插入 {@code doupi_cms_section}，查询 {@code doupi_cms_page} 并删除 Redis 键 {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：返回插入受影响行数供调用方判断写库结果。</li>
     * </ul></p>
     *
     * @param section 待新增的动态区块实体，必填 {@code pageId}、{@code sectionType}、{@code sectionName} 及合法 JSON 格式的 {@code contentData}
     * @return 数据库插入受影响行数（成功通常为 1）
     */
    @Override
    @Transactional
    public int insertSection(CmsSection section)
    {
        // 先使所属页面公开快照失效，避免公开端在未重新发布并对齐 revision 前出现版本错位
        publications.invalidatePage(section.getPageId());
        int row = sectionMapper.insertSection(section);
        evictPageCacheByPageId(section.getPageId());
        return row;
    }

    /**
     * 修改单个动态区块内容与属性（严格禁止跨页面移动区块）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>按 {@code section.getSectionId()} 从数据库加载当前区块实体 {@code current}；若不存在直接短路返回 {@code 0}。</li>
     *   <li>校验归属完整性：若请求体携带了 {@code pageId} 且与数据库原归属 {@code current.getPageId()} 不一致，立即抛出状态码 {@code 422} 的 {@code ServiceException("区块不能跨页面移动", 422)}，防止越权篡改区块归属。</li>
     *   <li>强制将 {@code section.pageId} 回填为权威的 {@code current.getPageId()}，调用 {@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)} 使所属页面公开快照失效。</li>
     *   <li>调用 {@link CmsSectionMapper#updateSection(CmsSection)} 选择性更新非空属性，并调用 {@link #evictPageCacheByPageId(Long)} 清理对应页面渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保快照失效与区块更新的原子性；抛出 {@code ServiceException}（{@code RuntimeException} 子类）时自动回滚。</li>
     *   <li>权限校验：本方法无权限注解，需由上层调用方执行管理端写权限校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，方法内显式执行区块存在性校验与防跨页移动校验。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code section.getSectionId()} 查无对应区块时，安全返回 {@code 0}，不执行快照失效与缓存清理。</li>
     *   <li>当调用方试图更改区块所属 {@code pageId} 时，抛出 {@code ServiceException("区块不能跨页面移动", 422)}，交由全局异常处理器返回 422 业务错误。</li>
     *   <li>当请求未传 {@code pageId}（为 {@code null}）时，自动补齐 {@code current.getPageId()} 保证后续缓存驱逐准确命中原页面。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库中暂无控制器直接调用，作为 {@link ICmsPageBuilderService#updateSection(CmsSection)} 服务契约保留。</li>
     *   <li>内部依赖：{@link CmsSectionMapper#selectSectionById(Long)}、{@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)}、{@link CmsSectionMapper#updateSection(CmsSection)}、{@link #evictPageCacheByPageId(Long)}。</li>
     *   <li>下游交互：查询并更新 MySQL 表 {@code doupi_cms_section}，更新并查询 {@code doupi_cms_page}，删除 Redis 键 {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：返回更新受影响行数（区块不存在时返回 0），或抛出 422 {@code ServiceException} 中断上层请求。</li>
     * </ul></p>
     *
     * @param section 待更新的动态区块实体，必须包含有效 {@code sectionId}，不得修改所属 {@code pageId}
     * @return 更新受影响行数；区块不存在时返回 {@code 0}
     * @throws com.doupi.common.exception.ServiceException 当入参 {@code pageId} 非空且与数据库原所属页面 ID 不一致时抛出（错误码 422）
     */
    @Override
    @Transactional
    public int updateSection(CmsSection section)
    {
        // 先查出数据库权威记录，既用于存在性判断，也作为防跨页面篡改的基准归属
        CmsSection current=sectionMapper.selectSectionById(section.getSectionId());
        if(current==null) return 0;
        // 明确禁止通过单区块更新将区块挂接到其他页面，防止跨页越权或破坏原页面快照失效边界
        if(section.getPageId()!=null && !section.getPageId().equals(current.getPageId())) throw new com.doupi.common.exception.ServiceException("区块不能跨页面移动",422);
        // 统一收口为数据库原始 pageId，确保即便入参未携带 pageId 也能精准失效对应页面缓存
        section.setPageId(current.getPageId());
        publications.invalidatePage(current.getPageId());
        int row = sectionMapper.updateSection(section);
        evictPageCacheByPageId(section.getPageId());
        return row;
    }

    /**
     * 按主键删除单个动态区块，并联动失效所属页面公开快照与渲染缓存
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>先按 {@code sectionId} 查询区块元数据，确认存在并获取其所属 {@code pageId}。</li>
     *   <li>若区块存在，依次执行：调用 {@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)} 使所属页面公开快照失效 → 调用 {@link CmsSectionMapper#deleteSectionById(Long)} 删除区块 → 调用 {@link #evictPageCacheByPageId(Long)} 清理对应页面渲染缓存，返回删除行数。</li>
     *   <li>若区块不存在，直接返回 {@code 0}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保障页面快照失效与区块物理删除的原子性。</li>
     *   <li>权限校验：本方法无权限注解，需由上层调用方执行管理端写权限校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code sectionId} 为 {@code null} 或对应记录不存在时，安全短路返回 {@code 0}，避免误触发快照失效或空指针异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库中暂无控制器直接调用，作为 {@link ICmsPageBuilderService#deleteSectionById(Long)} 服务契约保留。</li>
     *   <li>内部依赖：{@link CmsSectionMapper#selectSectionById(Long)}、{@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)}、{@link CmsSectionMapper#deleteSectionById(Long)}、{@link #evictPageCacheByPageId(Long)}。</li>
     *   <li>下游交互：查询并删除 MySQL 表 {@code doupi_cms_section}，更新并查询 {@code doupi_cms_page}，删除 Redis 键 {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：返回删除受影响行数（不存在时返回 0）至上层调用方。</li>
     * </ul></p>
     *
     * @param sectionId 待删除的动态区块主键 ID
     * @return 删除受影响行数（区块不存在时返回 {@code 0}）
     */
    @Override
    @Transactional
    public int deleteSectionById(Long sectionId)
    {
        // 先查出区块所属 pageId，以便在删除的同时准确失效对应页面快照与渲染缓存
        CmsSection section = sectionMapper.selectSectionById(sectionId);
        if (section != null)
        {
            publications.invalidatePage(section.getPageId());
            int row = sectionMapper.deleteSectionById(sectionId);
            evictPageCacheByPageId(section.getPageId());
            return row;
        }
        return 0;
    }

    /**
     * 批量覆盖保存指定页面的全部动态区块排版与配置（先清空再按序重建）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>空值防护：若 {@code pageId == null} 直接返回，避免误操作。</li>
     *   <li>调用 {@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)} 递增页面修订号并撤下公开快照标记，防止整页编排保存期间公开端读取到新旧混杂的区块。</li>
     *   <li>调用 {@link CmsSectionMapper#deleteSectionsByPageId(Long)} 清空该页面原有的全部区块记录。</li>
     *   <li>若 {@code sections} 非空，按列表下标顺序从 {@code order = 1} 起依次递增重写每个区块的 {@code sortOrder}，并强制覆写 {@code pageId} 为当前路径参数 {@code pageId}，逐条调用 {@link CmsSectionMapper#insertSection(CmsSection)} 落库。</li>
     *   <li>调用 {@link #evictPageCacheByPageId(Long)} 驱逐该页面对应的 Redis 渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保「快照失效 → 清空旧区块 → 逐条插入新区块」在同一数据库事务内执行；任一条插入失败（如 JSON 非法或字段超长）将整体回滚，不会导致页面原有区块丢失。</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code CmsPageBuilderController#savePageSections} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，方法内对 {@code pageId} 与 {@code sections} 执行空值保护。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code pageId == null} 时直接短路返回，不执行任何数据库或缓存操作。</li>
     *   <li>当 {@code sections} 为 {@code null} 或空列表时，表示运营人员清空了画布上的所有区块，会删除旧区块并清理缓存。</li>
     *   <li>强制覆写每个元素的 {@code pageId} 可防止恶意或异常请求体把区块写入其他页面；采用先删后插策略会导致新落库区块获得全新自增 {@code sectionId}。</li>
     *   <li>本方法执行后页面公开快照已被失效，需由运营人员点击“发布”（{@code POST /cms/builder/publish/{pageId}}）重新对齐区块 {@code revision} 方可对外生效。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController#savePageSections}）。</li>
     *   <li>内部依赖：{@link com.doupi.cms.mapper.PublicCmsMapper#invalidatePage(long)}、{@link CmsSectionMapper#deleteSectionsByPageId(Long)}、{@link CmsSectionMapper#insertSection(CmsSection)}、{@link #evictPageCacheByPageId(Long)}。</li>
     *   <li>下游交互：更新并查询 MySQL 表 {@code doupi_cms_page}，清空并重建 {@code doupi_cms_section}，删除 Redis 键 {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：无返回值（{@code void}），正常返回后由 {@code CmsPageBuilderController#savePageSections} 封装成功提示文案响应管理后台页面搭建器。</li>
     * </ul></p>
     *
     * @param pageId   目标官网页面主键 ID，作为所有区块的权威归属页面标识
     * @param sections 按前端可视化画布自上而下顺序排列的区块配置列表（允许为空列表或 {@code null}，表示清空页面区块）
     */
    @Override
    @Transactional
    public void batchSaveSections(Long pageId, List<CmsSection> sections)
    {
        if (pageId == null) return;
        // 整页区块覆盖写入前先失效公开快照，要求后续通过发布动作统一对齐所有新区块的 revision
        publications.invalidatePage(pageId);
        // 先删除原页面所有区块，再按最新排版序列批量插入
        sectionMapper.deleteSectionsByPageId(pageId);
        if (sections != null)
        {
            // 忽略前端可能残留的旧 sortOrder，严格以数组顺序从 1 递增重新编号
            int order = 1;
            for (CmsSection sec : sections)
            {
                // 强制以方法入参 pageId 覆写区块归属，防止请求体夹带其他 pageId 造成跨页污染
                sec.setPageId(pageId);
                sec.setSortOrder(order++);
                sectionMapper.insertSection(sec);
            }
        }
        evictPageCacheByPageId(pageId);
    }

    // ================= 聚合渲染与多级缓存 =================

    /**
     * 按路由 Slug 聚合渲染完整官网页面数据包（页面元信息 + 可见区块 + 全局 Header/Footer，带 Redis 缓存）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>路由归一化：空白入参归一化为首页 {@code "/"}；缺少前导斜杠时自动补齐 {@code "/"}；将 {@code "/index"} 与 {@code "/index.html"} 统一归并至 {@code "/"}，防止同一首页在 Redis 中产生多份冗余缓存。</li>
     *   <li>一级页面缓存查询：以 {@code cms:page:render:{pageSlug}} 查询 Redis，命中则直接返回聚合 Map。</li>
     *   <li>回源组装：未命中时按归一化 {@code pageSlug} 查询 {@code doupi_cms_page}；若页面不存在则返回 {@code null}。若存在，则依次加载：
     *       <ul>
     *         <li>{@code sections}：通过 {@link CmsSectionMapper#selectSectionsByPageId(Long)} 查询该页所有可见区块（{@code is_visible = 1}，按 {@code sort_order ASC, section_id ASC} 排序）。</li>
     *         <li>{@code header} / {@code footer}：通过 {@link #getGlobal(String)} 走二级全局配置缓存（{@code cms:global:header} / {@code cms:global:footer}）读取并提取 {@code configContent} JSON 字符串。</li>
     *       </ul>
     *   </li>
     *   <li>将组装后的 {@code renderData}（包含 {@code page}、{@code sections}、{@code header}、{@code footer} 四个键）写入 Redis（TTL 15 分钟）并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（未标注 {@code @Transactional}，纯只读聚合与缓存回填）。</li>
     *   <li>权限校验：本方法无权限注解；注意当前公开免登录门户接口已切换至 {@code PublicCmsService.legacyPage}/{@code PublicCmsService.page}（执行已发布版本快照过滤与白名单安全清洗），本方法作为 {@link ICmsPageBuilderService} 原生渲染能力保留，调用前须由上层确认访问边界与状态过滤需求。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，方法内对 {@code null}、空串、前导斜杠及首页别名执行归一化处理。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当归一化后的 {@code pageSlug} 在 {@code doupi_cms_page} 中无对应记录时返回 {@code null}，不缓存空结果。</li>
     *   <li>当页面无可见区块时，{@code sections} 兜底为 {@link Collections#emptyList()} 避免调用方空指针；当全局 {@code header} 或 {@code footer} 尚未配置时对应键值为 {@code null}。</li>
     *   <li>并发缓存击穿场景下多个线程可能同时回源并覆写同一缓存键，结果幂等且无数据破坏风险。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前对外门户 {@code CmsPublicController#getPageRender} 已迁移至 {@code PublicCmsService#legacyPage}，本方法作为 {@link ICmsPageBuilderService#renderPage(String)} 接口实现保留供内部预览或兼容调用。</li>
     *   <li>内部依赖：{@link RedisCache#getCacheObject(String)}、{@link CmsPageMapper#selectPageBySlug(String)}、{@link CmsSectionMapper#selectSectionsByPageId(Long)}、{@link #getGlobal(String)}、{@link RedisCache#setCacheObject(String, Object, Integer, TimeUnit)}。</li>
     *   <li>下游交互：读写 Redis 键 {@code cms:page:render:{pageSlug}} 及 {@code cms:global:header}/{@code cms:global:footer}；回源查询 MySQL 表 {@code doupi_cms_page}、{@code doupi_cms_section}、{@code doupi_cms_global}。</li>
     *   <li>返回流向：返回包含 {@code page}（{@link CmsPage}）、{@code sections}（{@code List<CmsSection>}）、{@code header}（JSON 字符串或 {@code null}）、{@code footer}（JSON 字符串或 {@code null}）的 Map 供渲染层装配整页。</li>
     * </ul></p>
     *
     * @param pageSlug 目标页面访问路径（支持 {@code null}、空串、无前导斜杠路径及 {@code /index}、{@code /index.html} 等首页别名）
     * @return 聚合渲染数据包 {@code Map<String, Object>}（键固定为 {@code page}、{@code sections}、{@code header}、{@code footer}）；目标页面不存在时返回 {@code null}
     */
    @Override
    public Map<String, Object> renderPage(String pageSlug)
    {
        // 对空路径、缺省前导斜杠及首页常见别名统一归一化，确保同一逻辑页面命中同一份数据库记录与 Redis 缓存键
        if (pageSlug == null || pageSlug.trim().isEmpty())
        {
            pageSlug = "/";
        }
        if (!pageSlug.startsWith("/"))
        {
            pageSlug = "/" + pageSlug;
        }
        if ("/index".equals(pageSlug) || "/index.html".equals(pageSlug))
        {
            pageSlug = "/";
        }

        // 先查一级页面渲染缓存，命中时直接返回完整聚合结果，跳过多次数据库与二级缓存访问
        String cacheKey = CACHE_RENDER_PREFIX + pageSlug;
        Map<String, Object> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null)
        {
            return cached;
        }

        CmsPage page = pageMapper.selectPageBySlug(pageSlug);
        if (page == null)
        {
            return null;
        }

        // 仅加载可见区块（is_visible=1），并复用二级全局缓存（cms:global:header/footer）装配全站公共头尾
        List<CmsSection> sections = sectionMapper.selectSectionsByPageId(page.getPageId());
        CmsGlobal headerGlobal = getGlobal("header");
        CmsGlobal footerGlobal = getGlobal("footer");

        Map<String, Object> renderData = new HashMap<>();
        renderData.put("page", page);
        renderData.put("sections", sections != null ? sections : Collections.emptyList());
        renderData.put("header", headerGlobal != null ? headerGlobal.getConfigContent() : null);
        renderData.put("footer", footerGlobal != null ? footerGlobal.getConfigContent() : null);

        // 缓存 15 分钟 (后台修改发布时会主动精确失效，安全可靠)
        redisCache.setCacheObject(cacheKey, renderData, 15, TimeUnit.MINUTES);

        return renderData;
    }

    /**
     * 按页面路由 Slug 精确驱逐 Redis 页面聚合渲染缓存（自动联动清理首页别名键）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>若 {@code pageSlug == null} 则直接短路返回。</li>
     *   <li>规范化前导斜杠（缺失时补齐 {@code "/"}），删除对应缓存键 {@code cms:page:render:{pageSlug}}。</li>
     *   <li>若目标属于首页路径集合（{@code "/"}、{@code "/index"}、{@code "/index.html"}），额外联动删除三个首页别名键，防止任一历史缓存键残留脏数据。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及数据库事务（未标注 {@code @Transactional}，仅操作 Redis）。</li>
     *   <li>权限校验：本方法无权限注解，由上游管理接口（如 {@code CmsPageBuilderController#publishPage} 的 {@code cms:config:edit}）及本类写方法间接触发。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，方法内对 {@code null} 执行空值保护。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>当 {@code pageSlug} 为 {@code null} 时静默返回，不抛出 {@code NullPointerException}。</li>
     *   <li>当目标键在 Redis 中本就不存在时，{@code redisCache.deleteObject} 幂等执行不会报错。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage} 显式兜底调用）；以及本类内部 {@link #updatePage(CmsPage)}、{@link #deletePageById(Long)}、{@link #evictPageCacheByPageId(Long)}。</li>
     *   <li>内部依赖：{@link RedisCache#deleteObject(String)}。</li>
     *   <li>下游交互：删除 Redis 键 {@code cms:page:render:{pageSlug}}；首页场景额外删除 {@code cms:page:render:/}、{@code cms:page:render:/index}、{@code cms:page:render:/index.html}。</li>
     *   <li>返回流向：无返回值（{@code void}），驱动后续读取请求重新回源加载最新页面数据。</li>
     * </ul></p>
     *
     * @param pageSlug 待清理缓存的页面路由 Slug（可为 {@code null}，无前导斜杠时会自动补齐 {@code "/"}）
     */
    @Override
    public void evictPageCache(String pageSlug)
    {
        if (pageSlug == null) return;
        // 与 renderPage 保持一致的前导斜杠规范化，避免因传参格式差异（如 "about" vs "/about"）漏删缓存
        if (!pageSlug.startsWith("/")) pageSlug = "/" + pageSlug;
        redisCache.deleteObject(CACHE_RENDER_PREFIX + pageSlug);
        // 首页存在 "/"、"/index"、"/index.html" 三种历史访问别名，任一别名触发失效时一并清除防脏读
        if ("/".equals(pageSlug) || "/index".equals(pageSlug) || "/index.html".equals(pageSlug))
        {
            redisCache.deleteObject(CACHE_RENDER_PREFIX + "/");
            redisCache.deleteObject(CACHE_RENDER_PREFIX + "/index");
            redisCache.deleteObject(CACHE_RENDER_PREFIX + "/index.html");
        }
    }

    /**
     * 按页面主键 ID 反查路由 Slug 并驱逐对应 Redis 页面渲染缓存（内部辅助方法）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>若 {@code pageId == null} 直接返回。</li>
     *   <li>通过 {@link CmsPageMapper#selectPageById(Long)} 查询所属页面记录。</li>
     *   <li>若页面存在且 {@code pageSlug} 非空，委托 {@link #evictPageCache(String)} 执行按 Slug 精准缓存驱逐（含首页别名联动清理）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：私有方法未单独标注 {@code @Transactional}，随调用方（{@code insertSection}、{@code updateSection}、{@code deleteSectionById}、{@code batchSaveSections}）的事务上下文执行。</li>
     *   <li>权限校验：私有内部辅助方法，无权限注解。</li>
     *   <li>参数校验：方法内对 {@code pageId}、查询结果 {@code page} 及 {@code page.getPageSlug()} 均执行安全空值判断。</li>
     * </ul></p>
     *
     * <p><b>异常与边界处理：</b>
     * <ul>
     *   <li>若 {@code pageId} 为 {@code null}、对应页面已不存在或 {@code pageSlug} 为 {@code null}，均安全跳过缓存删除，不抛出异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类内部区块写方法 {@link #insertSection(CmsSection)}、{@link #updateSection(CmsSection)}、{@link #deleteSectionById(Long)}、{@link #batchSaveSections(Long, List)}（主上游为 {@code PUT /cms/builder/pages/{pageId}/sections}）。</li>
     *   <li>内部依赖：{@link CmsPageMapper#selectPageById(Long)}、{@link #evictPageCache(String)}。</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_cms_page} 获取 {@code page_slug}；删除 Redis 键 {@code cms:page:render:{pageSlug}}（及首页别名键）。</li>
     *   <li>返回流向：无返回值（{@code void}），保障区块变更后对应页面渲染缓存及时失效。</li>
     * </ul></p>
     *
     * @param pageId 所属官网页面主键 ID（允许为 {@code null}，为空时直接忽略）
     */
    private void evictPageCacheByPageId(Long pageId)
    {
        if (pageId == null) return;
        // 区块变更只持有 pageId，需反查主表得到 pageSlug 后才能定位并删除 Redis 页面渲染缓存
        CmsPage page = pageMapper.selectPageById(pageId);
        if (page != null && page.getPageSlug() != null)
        {
            evictPageCache(page.getPageSlug());
        }
    }
}
