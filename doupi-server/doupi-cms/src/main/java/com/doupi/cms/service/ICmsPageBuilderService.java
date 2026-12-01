package com.doupi.cms.service;

import java.util.List;
import java.util.Map;
import com.doupi.cms.domain.*;

/**
 * 官网全站可视化页面搭建 (Page Builder) 服务接口
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（校园官网与门户内容管理模块）<br>
 * <b>所属分层：</b>{@code Service}（业务逻辑接口层）<br>
 * <b>默认实现：</b>{@link com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 面向校园官网可视化拖拽建站（Page Builder）场景，定义四大核心业务能力契约：
 * <ol>
 *   <li><b>全局布局管理（Global）：</b>管理全站公共页眉（{@code header}）、页脚（{@code footer}）、SEO 与悬浮组件（{@code floating}）等 JSON 配置，并维护对应的 Redis 缓存一致性；</li>
 *   <li><b>页面元数据管理（Page）：</b>提供官网页面的条件列表查询、详情加载（含下属全量区块）、按路由 {@code slug} 检索、新增、编辑与级联删除，以及公开版本发布态同步；</li>
 *   <li><b>动态区块管理（Section）：</b>支持按页面加载可见或全量（含隐藏）区块、单区块增删改及画布全量批量覆盖保存，并在每次内容变更时自动失效页面公开版本号与渲染缓存；</li>
 *   <li><b>聚合渲染与缓存控制（Render &amp; Cache）：</b>提供基于 Redis 缓存的页面聚合渲染数据包读取与精确/别名缓存驱逐能力。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>领域模型：{@link CmsGlobal}、{@link CmsPage}、{@link CmsSection}（来自 {@code com.doupi.cms.domain.*}）。</li>
 *   <li>实现层依赖：MyBatis 持久层（{@code CmsGlobalMapper}、{@code CmsPageMapper}、{@code CmsSectionMapper}、{@code PublicCmsMapper}）、
 *   Redis 缓存封装（{@code RedisCache}）、Spring 声明式事务（{@code @Transactional}）及 {@code SecurityUtils}（获取当前操作人 ID）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 主要服务管理后台「官网页面搭建」与「全局导航与页脚」配置功能，实现“草稿编排 → 区块修订号对齐 → 正式发布上线 → 缓存精准驱逐”的闭环；
 * 对外匿名门户的页面渲染目前已收口至 {@link PublicCmsService}（强制执行发布快照与白名单清洗），本接口的 {@link #renderPage(String)} 作为历史带缓存聚合渲染契约保留。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.cms.controller.CmsPageBuilderController}（路由前缀 {@code /cms/builder}，调用全局布局、页面 CRUD、区块查询/批量保存、页面发布与缓存驱逐接口）。</li>
 *       <li>{@code com.doupi.cms.controller.CmsPublicController}（路由前缀 {@code /api/public/v1/cms}，保留注入引用用于历史兼容，当前公开渲染已委托给 {@code PublicCmsService}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游实现与依赖：</b>
 *     <ul>
 *       <li>实现类：{@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}。</li>
 *       <li>持久层 Mapper：{@code CmsGlobalMapper}、{@code CmsPageMapper}、{@code CmsSectionMapper}、{@code PublicCmsMapper}。</li>
 *       <li>持久化表与缓存：MySQL 表 {@code doupi_cms_global}、{@code doupi_cms_page}、{@code doupi_cms_section}；
 *       Redis 键 {@code cms:global:{category}}（TTL 30 分钟）、{@code cms:page:render:{pageSlug}}（TTL 15 分钟）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
public interface ICmsPageBuilderService
{
    // ================= 全局布局管理 (Header / Footer / SEO) =================

    /**
     * 按布局类别查询官网全局配置（优先命中 Redis 缓存）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>使用缓存键 {@code cms:global:{category}} 优先从 Redis 读取已缓存的 {@link CmsGlobal} 对象；</li>
     *   <li>若缓存命中则直接返回；</li>
     *   <li>若缓存未命中则回源查询数据库 {@code doupi_cms_global}，查得非空记录后回写 Redis（有效期 30 分钟）再返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（接口及实现类均无 {@code @Transactional}，纯只读操作）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#getGlobal} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code category} 对应记录在缓存与数据库中均不存在时返回 {@code null}，且不会缓存空值。</li>
     *   <li>若 Redis 或数据库连接异常，将向上抛出运行时数据访问异常（如 {@code DataAccessException}）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/global/{category}}（{@code CmsPageBuilderController#getGlobal}）；以及 {@code CmsPageBuilderServiceImpl#renderPage} 内部查询 {@code "header"}/{@code "footer"}。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#getGlobal} → {@code RedisCache#getCacheObject}/{@code setCacheObject}。</li>
     *   <li>下游交互：{@code GET /cms/builder/global/{category}} → {@code ICmsPageBuilderService#getGlobal} → {@code CmsGlobalMapper#selectGlobalByCategory} → 数据表 {@code doupi_cms_global} 与 Redis {@code cms:global:{category}}。</li>
     *   <li>返回流向：返回 {@link CmsGlobal} 给控制器封装为 {@code AjaxResult} 供管理后台表单回显，或供 {@link #renderPage(String)} 装配全局页眉页脚。</li>
     * </ul></p>
     *
     * @param category 全局布局分类标识（如 {@code "header"}、{@code "footer"}、{@code "seo"}、{@code "floating"}），建议非空
     * @return 匹配的 {@link CmsGlobal} 全局配置实体（含 JSON 格式 {@code configContent}）；不存在时返回 {@code null}
     */
    CmsGlobal getGlobal(String category);

    /**
     * 查询数据库中的全量官网全局布局配置列表
     *
     * <p><b>核心业务逻辑：</b>
     * 直接穿透查询 MySQL {@code doupi_cms_global} 表中的所有全局配置记录，不走单分类 Redis 缓存。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解（需由调用方按管理端权限规则控制访问）。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>表内无任何全局配置时返回空列表 {@code []}（非 {@code null}）。</li>
     *   <li>数据库访问故障时抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前仓库控制器层尚无直接调用方（作为服务层全量查询扩展契约保留）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#getAllGlobals}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#getAllGlobals} → {@code CmsGlobalMapper#selectAllGlobals} → 数据表 {@code doupi_cms_global}。</li>
     *   <li>返回流向：返回 {@code List<CmsGlobal>} 供上层批量展示或配置同步场景使用。</li>
     * </ul></p>
     *
     * @return 全部全局布局配置实体列表，无数据时返回空列表
     */
    List<CmsGlobal> getAllGlobals();

    /**
     * 保存（新增或更新）官网全局布局配置并联动驱逐全站渲染缓存
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@code CmsGlobalMapper#upsertGlobal} 按唯一键 {@code category} 执行 {@code INSERT ... ON DUPLICATE KEY UPDATE} 幂等落库；</li>
     *   <li>当数据库受影响行数大于 0 时，主动删除对应分类的全局缓存键 {@code cms:global:{category}}；</li>
     *   <li>因所有页面聚合渲染缓存均内嵌全局 Header/Footer，进一步扫描并批量删除全部 {@code cms:page:render:*} 缓存键，确保全站布局即时生效。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式声明式事务（实现类未标注 {@code @Transactional}，依赖单条 Upsert SQL 原子性）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#saveGlobal} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log} 审计日志。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>MySQL {@code ON DUPLICATE KEY UPDATE} 在新增时返回 1、更新发生值变更时返回 2、值完全未变时可能返回 0（返回 0 时跳过缓存清理）。</li>
     *   <li>若 {@code global} 为 {@code null} 或缺失必填列 {@code category}，数据库层将抛出空指针或完整性约束异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/global}（{@code CmsPageBuilderController#saveGlobal}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#saveGlobal} → {@code RedisCache#deleteObject}/{@code keys}。</li>
     *   <li>下游交互：{@code PUT /cms/builder/global} → {@code ICmsPageBuilderService#saveGlobal} → {@code CmsGlobalMapper#upsertGlobal} → 数据表 {@code doupi_cms_global}，并清理 Redis {@code cms:global:{category}} 与 {@code cms:page:render:*}。</li>
     *   <li>返回流向：受影响行数返回至 {@code CmsPageBuilderController#saveGlobal}，由 {@code toAjax(int)} 转为成功/失败 {@code AjaxResult}。</li>
     * </ul></p>
     *
     * @param global 全局布局配置实体，须包含唯一类别 {@code category} 及 JSON 字符串 {@code configContent}（可选 {@code remark}）
     * @return 数据库受影响行数（大于 0 表示写入成功）
     */
    int saveGlobal(CmsGlobal global);

    // ================= 页面管理 (Page) =================

    /**
     * 按过滤条件查询官网页面定义列表
     *
     * <p><b>核心业务逻辑：</b>
     * 将包含筛选条件的 {@link CmsPage} 对象透传给持久层，按页面名称（模糊）、路由 {@code pageSlug}（精确）、状态 {@code status}（精确）动态过滤，
     * 按 {@code page_id ASC} 升序返回页面元数据（不含下属区块集合，避免列表查询 N+1 开销）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#listPages} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；支持与上游 PageHelper {@code startPage()} 配合自动物理分页。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code page} 内筛选字段全为 {@code null} 时返回全量页面；无匹配结果时返回空列表 {@code []}。</li>
     *   <li>数据库查询失败时向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages}（{@code CmsPageBuilderController#listPages}，调用前执行 {@code startPage()}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#selectPageList}。</li>
     *   <li>下游交互：{@code GET /cms/builder/pages} → {@code ICmsPageBuilderService#selectPageList} → {@code CmsPageMapper#selectPageList} → 数据表 {@code doupi_cms_page}。</li>
     *   <li>返回流向：返回 {@code List<CmsPage>} 至控制器，经 {@code BaseController#getDataTable} 包装为 {@code TableDataInfo} 分页响应。</li>
     * </ul></p>
     *
     * @param page 页面查询过滤条件（支持 {@code pageName}、{@code pageSlug}、{@code status}）
     * @return 符合条件的官网页面元数据列表，无匹配时返回空列表
     */
    List<CmsPage> selectPageList(CmsPage page);

    /**
     * 按页面主键 ID 查询页面完整详情（自动装配全部动态区块）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>根据 {@code pageId} 从 {@code doupi_cms_page} 查询页面基础元数据与 SEO 配置；</li>
     *   <li>若页面存在，继续查询 {@code doupi_cms_section} 中该页面的全部区块（包含隐藏区块，按 {@code sort_order ASC, section_id ASC} 排序），并装配到 {@code page.sections} 字段。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#getPageDetail} 标注 {@code cms:config:list}、{@code publishPage} 标注 {@code cms:config:edit}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code pageId} 为 {@code null} 或数据库中不存在该页面时，直接返回 {@code null}，不执行区块查询。</li>
     *   <li>页面存在但尚未配置区块时，{@code page.getSections()} 为空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController#getPageDetail}）、
     *   {@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}，发布前存在性校验）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#selectPageById}。</li>
     *   <li>下游交互：{@code GET /cms/builder/pages/{pageId}} → {@code ICmsPageBuilderService#selectPageById} →
     *   {@code CmsPageMapper#selectPageById}（{@code doupi_cms_page}） + {@code CmsSectionMapper#selectAllSectionsByPageId}（{@code doupi_cms_section}）。</li>
     *   <li>返回流向：返回包含全量区块的 {@link CmsPage} 给管理后台页面编辑器画布，或供发布接口校验并读取 {@code pageSlug}。</li>
     * </ul></p>
     *
     * @param pageId 官网页面主键 ID
     * @return 包含 {@code sections} 列表的 {@link CmsPage} 完整对象；页面不存在时返回 {@code null}
     */
    CmsPage selectPageById(Long pageId);

    /**
     * 按路由 Slug 精确查询单个官网页面元数据
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code pageSlug} 精确检索 {@code doupi_cms_page} 单条页面记录（不级联加载区块列表，不经过 Redis 缓存）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code pageSlug} 为 {@code null} 或未命中记录时返回 {@code null}。</li>
     *   <li>要求数据库对 {@code page_slug} 保持唯一性约束，否则 MyBatis 单行查询将抛出 {@code TooManyResultsException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前控制器层无直接调用（作为按路径查页面的服务契约保留，供路由唯一性校验或扩展服务调用）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#selectPageBySlug}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#selectPageBySlug} → {@code CmsPageMapper#selectPageBySlug} → 数据表 {@code doupi_cms_page}。</li>
     *   <li>返回流向：返回单条 {@link CmsPage} 元数据给上层调用方。</li>
     * </ul></p>
     *
     * @param pageSlug 页面访问路径标识（如 {@code "/"}、{@code "/about"}）
     * @return 匹配的 {@link CmsPage} 页面元数据；不存在时返回 {@code null}
     */
    CmsPage selectPageBySlug(String pageSlug);

    /**
     * 新增官网页面定义，并在初始状态为已发布时同步写入公开快照元数据
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内调用 {@code CmsPageMapper#insertPage} 写入页面元数据并回填自增主键 {@code pageId}；</li>
     *   <li>若入参 {@code "0".equals(page.getStatus())}（即创建时直接设为已发布态），在同一事务内调用 {@code PublicCmsMapper#publishPage}，
     *   将当前登录用户 ID（{@code SecurityUtils.getUserId()}）、当前 UTC 时间及 {@code published_revision} 同步落库。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#insertPage} 标注 {@code @Transactional}，保证主记录插入与发布元数据更新的原子性。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#addPage} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code status = "0"} 时依赖当前线程具备有效 Spring Security 登录上下文（用于读取 {@code userId}），未认证环境下会抛出认证异常并回滚事务。</li>
     *   <li>若 {@code pageSlug} 违反数据库唯一键约束，将抛出 {@code DuplicateKeyException} 并回滚事务。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/builder/pages}（{@code CmsPageBuilderController#addPage}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#insertPage} → {@code SecurityUtils#getUserId}（仅 {@code status="0"} 时）。</li>
     *   <li>下游交互：{@code POST /cms/builder/pages} → {@code ICmsPageBuilderService#insertPage} →
     *   {@code CmsPageMapper#insertPage} + {@code PublicCmsMapper#publishPage}（条件触发） → 数据表 {@code doupi_cms_page}。</li>
     *   <li>返回流向：受影响行数返回至 {@code CmsPageBuilderController#addPage}，经 {@code toAjax(int)} 响应给管理后台。</li>
     * </ul></p>
     *
     * @param page 待新增的页面实体（含 {@code pageSlug}、{@code pageName}、SEO 字段及 {@code status}：0=已发布，1=草稿）
     * @return 数据库插入受影响行数（通常为 1）
     */
    int insertPage(CmsPage page);

    /**
     * 修改官网页面元数据与发布状态，维护修订版本号对齐及渲染缓存一致性
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内先调用 {@code PublicCmsMapper#invalidatePage} 递增页面 {@code revision}/{@code version} 并清空 {@code published_revision}/{@code published_at}，防止修改过程中对外暴露版本错位内容；</li>
     *   <li>调用 {@code CmsPageMapper#updatePage} 动态更新非空的页面属性（名称、Slug、SEO、状态等）；</li>
     *   <li>若更新命中且目标状态为 {@code "0"}（已发布），依次调用 {@code PublicCmsMapper#alignSections} 将所有下属区块的 {@code revision} 对齐至页面最新修订号，
     *   再调用 {@code PublicCmsMapper#publishPage} 写入发布版本号、UTC 发布时间与当前操作人 ID；</li>
     *   <li>若更新命中且入参携带非空 {@code pageSlug}，主动驱逐该路径对应的 Redis 渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#updatePage} 标注 {@code @Transactional}，确保失效、更新、区块版本对齐与重新发布原子执行。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#editPage}/{@code publishPage} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，要求 {@code page.pageId} 有效。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当目标状态切为草稿（{@code status != "0"}）时，因步骤 1 已清空发布标记，页面会立即从公开接口下线。</li>
     *   <li>当 {@code pageId} 不存在时，{@code updatePage} 返回 0，跳过对齐、发布与缓存清理。</li>
     *   <li>当更新为发布态且无登录上下文时，{@code SecurityUtils.getUserId()} 抛异常并触发整个事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/pages}（{@code CmsPageBuilderController#editPage}）、
     *   {@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#updatePage} → {@code SecurityUtils#getUserId}、{@code CmsPageBuilderServiceImpl#evictPageCache}。</li>
     *   <li>下游交互：{@code PUT /cms/builder/pages}（或发布接口） → {@code ICmsPageBuilderService#updatePage} →
     *   {@code PublicCmsMapper#invalidatePage} + {@code CmsPageMapper#updatePage} + {@code PublicCmsMapper#alignSections}/{@code publishPage} →
     *   数据表 {@code doupi_cms_page}、{@code doupi_cms_section}，并驱逐 Redis {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：受影响行数返回给控制器，用于反馈修改结果或继续执行发布兜底清缓存。</li>
     * </ul></p>
     *
     * @param page 待修改的页面实体，必须包含有效 {@code pageId}，其余字段按非空选择性更新
     * @return 数据库更新受影响行数（大于 0 表示修改成功，0 表示记录不存在）
     */
    int updatePage(CmsPage page);

    /**
     * 级联删除指定官网页面及其下属全部动态区块，并清理对应渲染缓存
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内先按 {@code pageId} 查询页面元数据；若存在则提取 {@code pageSlug} 主动驱逐 Redis 渲染缓存；</li>
     *   <li>物理删除 {@code doupi_cms_section} 中属于该 {@code pageId} 的全部区块记录，避免产生孤儿区块；</li>
     *   <li>物理删除 {@code doupi_cms_page} 中的页面主记录并返回影响行数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#deletePageById} 标注 {@code @Transactional}，确保区块与页面主记录同删同滚。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#removePage} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code pageId} 对应页面不存在，跳过缓存清理，删除语句静默影响 0 行并返回 {@code 0}。</li>
     *   <li>数据库删除异常将触发事务回滚，保证页面与区块不会部分删除。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController#removePage}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#deletePageById} → {@code CmsPageBuilderServiceImpl#evictPageCache}。</li>
     *   <li>下游交互：{@code DELETE /cms/builder/pages/{pageId}} → {@code ICmsPageBuilderService#deletePageById} →
     *   {@code CmsPageMapper#selectPageById} + {@code CmsSectionMapper#deleteSectionsByPageId} + {@code CmsPageMapper#deletePageById} →
     *   数据表 {@code doupi_cms_page}、{@code doupi_cms_section} 及 Redis {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：删除受影响行数返回至 {@code CmsPageBuilderController#removePage}，经 {@code toAjax(int)} 响应前端。</li>
     * </ul></p>
     *
     * @param pageId 待删除的官网页面主键 ID
     * @return 主表删除受影响行数（1 表示删除成功，0 表示记录不存在）
     */
    int deletePageById(Long pageId);

    // ================= 动态区块管理 (Section) =================

    /**
     * 按页面主键 ID 查询有序动态区块列表（可控制是否包含隐藏区块）
     *
     * <p><b>核心业务逻辑：</b>
     * 根据 {@code includeHidden} 布尔开关分支查询：
     * <ul>
     *   <li>{@code includeHidden == true}：调用 {@code CmsSectionMapper#selectAllSectionsByPageId} 返回含隐藏区块在内的全部区块（后台编排画布使用）；</li>
     *   <li>{@code includeHidden == false}：调用 {@code CmsSectionMapper#selectSectionsByPageId} 仅返回 {@code is_visible = 1} 的可见区块（前台渲染使用）。</li>
     * </ul></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#getPageSections} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>页面不存在或尚无符合条件的区块时返回空列表 {@code []}，不抛出异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController#getPageSections}，固定传入 {@code includeHidden=true}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#selectSectionsByPageId}。</li>
     *   <li>下游交互：{@code GET /cms/builder/pages/{pageId}/sections} → {@code ICmsPageBuilderService#selectSectionsByPageId} →
     *   {@code CmsSectionMapper#selectAllSectionsByPageId} / {@code selectSectionsByPageId} → 数据表 {@code doupi_cms_section}。</li>
     *   <li>返回流向：返回有序 {@code List<CmsSection>} 给控制器，供管理后台拖拽编排画布加载区块列表。</li>
     * </ul></p>
     *
     * @param pageId        所属页面主键 ID
     * @param includeHidden 是否包含隐藏区块（{@code true}=返回全部区块，{@code false}=仅返回可见区块）
     * @return 按排序权重升序排列的 {@link CmsSection} 列表；无数据时返回空列表
     */
    List<CmsSection> selectSectionsByPageId(Long pageId, boolean includeHidden);

    /**
     * 按区块主键 ID 查询单个动态区块详情
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code sectionId} 直接从 {@code doupi_cms_section} 查询单条区块配置数据（含 {@code sectionType}、{@code isVisible}、{@code sortOrder}、{@code contentData}）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code sectionId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前控制器层无直接调用（作为单区块精细化管理预留服务方法）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#selectSectionById}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#selectSectionById} → {@code CmsSectionMapper#selectSectionById} → 数据表 {@code doupi_cms_section}。</li>
     *   <li>返回流向：返回单条 {@link CmsSection} 给上层调用方。</li>
     * </ul></p>
     *
     * @param sectionId 区块主键 ID
     * @return 匹配的 {@link CmsSection} 实体；不存在时返回 {@code null}
     */
    CmsSection selectSectionById(Long sectionId);

    /**
     * 新增单个动态区块，并失效所属页面的公开快照与渲染缓存
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内调用 {@code PublicCmsMapper#invalidatePage} 递增所属页面修订号并撤下已发布标记，防止公开端读到页面与区块不一致的快照；</li>
     *   <li>向 {@code doupi_cms_section} 插入新区块记录；</li>
     *   <li>按 {@code section.getPageId()} 反查 {@code pageSlug} 并驱逐对应 Redis 聚合渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#insertSection} 标注 {@code @Transactional}。</li>
     *   <li>权限：接口无权限注解。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，要求 {@code section.pageId} 非空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code section} 为 {@code null} 或 {@code section.getPageId()} 为 {@code null}，在调用 {@code invalidatePage(long)} 自动拆箱时会抛出 {@code NullPointerException}。</li>
     *   <li>新增区块后页面进入待重新发布态，需调用发布流程重新对齐区块修订号后公开端方可生效。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前后台页面编排器统一使用 {@link #batchSaveSections(Long, List)}，本方法作为单区块新增契约保留。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#insertSection} → {@code CmsPageBuilderServiceImpl#evictPageCacheByPageId}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#insertSection} → {@code PublicCmsMapper#invalidatePage}（{@code doupi_cms_page}） +
     *   {@code CmsSectionMapper#insertSection}（{@code doupi_cms_section}） + Redis 缓存驱逐。</li>
     *   <li>返回流向：返回插入受影响行数给调用方。</li>
     * </ul></p>
     *
     * @param section 待新增的区块实体，必须指定所属 {@code pageId} 及区块类型/内容配置
     * @return 数据库插入受影响行数
     */
    int insertSection(CmsSection section);

    /**
     * 修改单个动态区块内容与属性（禁止跨页面移动），并失效所属页面发布态与缓存
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内先根据 {@code section.getSectionId()} 查询当前库中区块记录，若不存在则直接返回 {@code 0}；</li>
     *   <li>校验归属一致性：若入参携带了 {@code pageId} 且与库中现有 {@code current.getPageId()} 不一致，立即抛出 422 {@code ServiceException("区块不能跨页面移动", 422)} 阻断越权或错页篡改；</li>
     *   <li>强制回写 {@code section.setPageId(current.getPageId())}，调用 {@code PublicCmsMapper#invalidatePage} 失效页面公开快照；</li>
     *   <li>执行 {@code CmsSectionMapper#updateSection} 更新非空字段，最后按 {@code pageId} 驱逐页面渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#updateSection} 标注 {@code @Transactional}。</li>
     *   <li>权限：接口无权限注解。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；实现类内置跨页移动业务校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>目标 {@code sectionId} 不存在时安全返回 {@code 0}；</li>
     *   <li>尝试修改区块所属 {@code pageId} 时抛出 {@code com.doupi.common.exception.ServiceException}（错误码 422）并回滚事务。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前后台页面编排器统一使用 {@link #batchSaveSections(Long, List)}，本方法作为单区块修改契约保留。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#updateSection} → {@code CmsPageBuilderServiceImpl#evictPageCacheByPageId}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#updateSection} → {@code CmsSectionMapper#selectSectionById}/{@code updateSection}（{@code doupi_cms_section}） +
     *   {@code PublicCmsMapper#invalidatePage}（{@code doupi_cms_page}） + Redis 缓存驱逐。</li>
     *   <li>返回流向：返回更新受影响行数给调用方。</li>
     * </ul></p>
     *
     * @param section 待更新的区块实体，必须包含有效 {@code sectionId}（如传入 {@code pageId} 须与原归属页面一致）
     * @return 数据库更新受影响行数（区块不存在时返回 {@code 0}）
     * @throws com.doupi.common.exception.ServiceException 当尝试将区块跨页面移动时抛出（HTTP 422）
     */
    int updateSection(CmsSection section);

    /**
     * 按主键 ID 物理删除单个动态区块，并失效所属页面发布态与缓存
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内先查询待删区块记录以获取所属 {@code pageId}；</li>
     *   <li>若记录存在，先调用 {@code PublicCmsMapper#invalidatePage} 撤下页面公开快照，再删除区块记录，最后按 {@code pageId} 驱逐页面渲染缓存；</li>
     *   <li>若记录不存在，直接返回 {@code 0}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#deleteSectionById} 标注 {@code @Transactional}。</li>
     *   <li>权限：接口无权限注解。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code sectionId} 为 {@code null} 或记录不存在时安全返回 {@code 0}，不触发任何写操作或缓存驱逐。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：当前后台页面编排器统一使用 {@link #batchSaveSections(Long, List)}，本方法作为单区块删除契约保留。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#deleteSectionById} → {@code CmsPageBuilderServiceImpl#evictPageCacheByPageId}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#deleteSectionById} → {@code CmsSectionMapper#selectSectionById}/{@code deleteSectionById}（{@code doupi_cms_section}） +
     *   {@code PublicCmsMapper#invalidatePage}（{@code doupi_cms_page}） + Redis 缓存驱逐。</li>
     *   <li>返回流向：返回删除受影响行数给调用方。</li>
     * </ul></p>
     *
     * @param sectionId 待删除的区块主键 ID
     * @return 数据库删除受影响行数（记录不存在时返回 {@code 0}）
     */
    int deleteSectionById(Long sectionId);

    /**
     * 批量覆盖保存指定页面的全部动态区块及排版顺序
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若 {@code pageId == null} 直接短路返回；</li>
     *   <li>在事务内调用 {@code PublicCmsMapper#invalidatePage} 递增页面修订号并清除公开快照标记；</li>
     *   <li>执行全量替换：先清空该 {@code pageId} 下原有全部区块，再按入参列表顺序依次强制覆写每个区块的 {@code pageId} 与从 {@code 1} 递增的 {@code sortOrder} 并逐条落库；</li>
     *   <li>根据 {@code pageId} 反查页面路由并驱逐 Redis 聚合渲染缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPageBuilderServiceImpl#batchSaveSections} 标注 {@code @Transactional}，保障“删旧插新”全量覆盖的原子性，任一区块插入失败自动回滚不丢原排版。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#savePageSections} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；服务端强制覆写所有区块的 {@code pageId} 防止跨页越权写入。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code pageId} 为 {@code null} 时静默返回，不执行任何数据库操作；</li>
     *   <li>{@code sections} 为 {@code null} 或空集合时，会清空该页面原有所有区块并失效发布态与缓存；</li>
     *   <li>保存后页面处于未发布快照状态，需管理员触发发布接口（{@code POST /cms/builder/publish/{pageId}}）完成区块版本对齐后对外生效。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController#savePageSections}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#batchSaveSections} → {@code CmsPageBuilderServiceImpl#evictPageCacheByPageId}。</li>
     *   <li>下游交互：{@code PUT /cms/builder/pages/{pageId}/sections} → {@code ICmsPageBuilderService#batchSaveSections} →
     *   {@code PublicCmsMapper#invalidatePage}（{@code doupi_cms_page}） + {@code CmsSectionMapper#deleteSectionsByPageId}/{@code insertSection}（{@code doupi_cms_section}） +
     *   {@code CmsPageMapper#selectPageById} → 驱逐 Redis {@code cms:page:render:{pageSlug}}。</li>
     *   <li>返回流向：无返回值（{@code void}），正常返回后由控制器向前端输出保存成功提示。</li>
     * </ul></p>
     *
     * @param pageId   所属官网页面主键 ID（作为全部区块的权威归属标识）
     * @param sections 按画布从上到下顺序排列的最新区块列表，允许为空列表以清空页面区块
     */
    void batchSaveSections(Long pageId, List<CmsSection> sections);

    // ================= 对外渲染聚合接口 (带 Redis 极速缓存) =================

    /**
     * 按路由 Slug 聚合渲染官网页面数据（含 Redis 15 分钟极速缓存）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>规范化 {@code pageSlug}：空/空白、{@code "/index"}、{@code "/index.html"} 统一归一化为根路径 {@code "/"}，缺少前导斜杠时自动补齐 {@code "/"}；</li>
     *   <li>优先读取 Redis 缓存键 {@code cms:page:render:{pageSlug}}，命中则直接返回；</li>
     *   <li>缓存未命中时回源查询 {@code doupi_cms_page}；若页面不存在则返回 {@code null}（不缓存空对象）；</li>
     *   <li>查得页面后继续加载该页面的可见区块列表（{@code selectSectionsByPageId}）以及全局 {@code header}/{@code footer} 配置，
     *   组装为包含 {@code page}、{@code sections}、{@code header}、{@code footer} 四个键的 Map，写入 Redis（TTL 15 分钟）后返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解（历史公开渲染聚合方法；注意当前对外匿名接口已改用执行发布态与白名单清洗的 {@link PublicCmsService#legacyPage(String)}）。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>页面不存在时返回 {@code null}；</li>
     *   <li>页面无可见区块时 {@code sections} 兜底为空列表 {@code []}；全局页眉或页脚未配置时对应键值为 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：历史对外聚合渲染接口契约（{@code CmsPublicController} 保留了本服务注入引用，但公开路由已切换至 {@code PublicCmsService}）。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#renderPage} → {@code RedisCache#getCacheObject}/{@code setCacheObject}、{@code CmsPageBuilderServiceImpl#getGlobal}。</li>
     *   <li>下游交互：{@code ICmsPageBuilderService#renderPage} → {@code CmsPageMapper#selectPageBySlug}（{@code doupi_cms_page}） +
     *   {@code CmsSectionMapper#selectSectionsByPageId}（{@code doupi_cms_section}） + {@code CmsGlobalMapper#selectGlobalByCategory}（{@code doupi_cms_global}） + Redis 缓存。</li>
     *   <li>返回流向：返回包含 {@code page}、{@code sections}、{@code header}、{@code footer} 的聚合渲染 Map，供前端渲染器装配整页。</li>
     * </ul></p>
     *
     * @param pageSlug 页面路由标识（如 {@code "/"}、{@code "home"}、{@code "/about"}、{@code "/index.html"}）
     * @return 聚合渲染数据 Map（键：{@code page}、{@code sections}、{@code header}、{@code footer}）；目标页面不存在时返回 {@code null}
     */
    Map<String, Object> renderPage(String pageSlug);

    /**
     * 精确驱逐指定路由页面的 Redis 聚合渲染缓存（含首页别名联动清理）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若 {@code pageSlug == null} 安全短路返回；</li>
     *   <li>若不以 {@code "/"} 开头则自动补齐前导斜杠，随后删除 Redis 键 {@code cms:page:render:{pageSlug}}；</li>
     *   <li>若规范化后的路径属于首页别名集合（{@code "/"}、{@code "/index"}、{@code "/index.html"}），联动删除三者对应的全部缓存键，杜绝首页别名残留脏缓存。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及数据库事务（纯 Redis 删除操作，无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPageBuilderController#publishPage} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，内部对 {@code null} 做防御性判空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>入参为 {@code null} 时静默返回，不抛出空指针异常；</li>
     *   <li>目标缓存键在 Redis 中不存在时删除操作幂等无副作用；Redis 不可用时抛出底层连接异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}）；
     *   以及 {@code CmsPageBuilderServiceImpl} 内部 {@code updatePage}、{@code deletePageById}、{@code evictPageCacheByPageId}。</li>
     *   <li>内部依赖：{@code CmsPageBuilderServiceImpl#evictPageCache} → {@code RedisCache#deleteObject}。</li>
     *   <li>下游交互：删除 Redis 缓存键 {@code cms:page:render:{pageSlug}}（首页额外联动删除 {@code /}、{@code /index}、{@code /index.html}）。</li>
     *   <li>返回流向：无返回值（{@code void}），驱动后续读请求回源 MySQL 加载最新页面内容。</li>
     * </ul></p>
     *
     * @param pageSlug 待清理缓存的页面路由标识（可带或不带前导斜杠；为 {@code null} 时忽略）
     */
    void evictPageCache(String pageSlug);
}
