package com.doupi.cms.controller;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.cms.domain.*;
import com.doupi.cms.service.ICmsPageBuilderService;

/**
 * 官网全站可视化页面搭建 (Page Builder) 后台管理控制器
 * <p>
 * 所属分层：Controller（Web 接入层 / REST 接口控制器）
 * 所属模块：doupi-cms（校园官网内容管理模块）
 * 路由前缀：/cms/builder
 * <p>
 * 核心职责与功能定位：
 * 1. 全局布局配置管理：提供官网公共头部（header）、页脚（footer）、SEO 及悬浮组件（floating）等全局 JSON 配置的读取与保存（Upsert），并在更新后驱动缓存失效。
 * 2. 页面元数据管理：提供官网页面的分页查询、详情（含全量区块）查看、新建、编辑与级联删除能力。
 * 3. 动态区块编排与发布：提供页面内可视化区块的全量拉取（含隐藏区块）、按最新顺序批量覆盖保存，以及一键发布上线并刷新公开渲染缓存的能力。
 * <p>
 * 核心依赖组件与第三方库：
 * - Spring Web MVC（@RestController、@RequestMapping、@GetMapping/@PostMapping/@PutMapping/@DeleteMapping）：处理 RESTful HTTP 请求与 JSON 序列化。
 * - Spring Security（@PreAuthorize）：基于权限标识（cms:config:list / cms:config:edit）执行细粒度方法级鉴权。
 * - PageHelper（通过父类 BaseController.startPage() / getDataTable() 间接调用）：实现页面列表的线程绑定式物理分页。
 * - 公共基础组件：BaseController（统一响应封装与分页辅助）、AjaxResult / TableDataInfo（标准返回体）、@Log（AOP 操作日志审计切面）。
 * - 业务服务层：ICmsPageBuilderService（封装数据库读写、公开版本状态流转及 Redis 多级缓存维护）。
 * <p>
 * 业务定位与适用场景：
 * 面向学校行政及宣传管理人员，在 React 管理后台的「全站页面搭建」与「全局导航与页脚」功能中调用，
 * 用于零代码拖拽编排官网落地页并控制页面从草稿态发布至对外门户展示。
 * <p>
 * 【调用总览】
 * - 上游调用方：
 *   1. 管理后台前端 API 封装：doupi-web-admin-react/src/api/cms/builder.ts（对应页面 pages/cms/builder/index.tsx、pages/cms/global/index.tsx）
 * - 下游依赖：
 *   1. 业务服务层：ICmsPageBuilderService -> CmsPageBuilderServiceImpl
 *   2. 数据访问层：CmsGlobalMapper、CmsPageMapper、CmsSectionMapper、PublicCmsMapper
 *   3. 持久化表与缓存：MySQL 表 doupi_cms_global、doupi_cms_page、doupi_cms_section；Redis 缓存键 cms:global:*、cms:page:render:*
 *
 * @author doupi
 */
@RestController
@RequestMapping("/cms/builder")
public class CmsPageBuilderController extends BaseController
{
    /** 官网页面搭建业务服务，负责全局布局、页面、区块持久化及公开渲染缓存维护 */
    @Autowired
    private ICmsPageBuilderService builderService;

    // ================= 1. 全局布局管理 (Header / Footer / SEO) =================

    /**
     * 按布局类别查询官网全局配置
     * <p>
     * 核心业务逻辑：
     * 根据路径中的布局分类标识调用服务层查询对应全局配置，优先命中 Redis 缓存（30 分钟 TTL），
     * 未命中时回源查询 MySQL 并回填缓存，最终封装为统一 AjaxResult 返回。
     * <p>
     * 事务说明：无事务（只读查询，Controller 及下游 Service 均未开启 @Transactional）。
     * 权限校验：需具备 {@code cms:config:list} 权限（@PreAuthorize("@ss.hasPermi('cms:config:list')")）。
     * 参数校验：未标注 @Validated/@Valid，依赖 Spring MVC @PathVariable 绑定必填路径段。
     * <p>
     * 边界与异常处理：
     * - 当指定 category 在缓存与数据库中均无记录时，{@code data} 字段为 {@code null}，接口仍返回成功状态码（200）。
     * - 未授权访问由 Spring Security 抛出 AccessDeniedException，经全局异常处理器转换为 403 响应。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#getGlobalConfig -> GET /cms/builder/global/{category}
     * - 内部依赖：BaseController.success(Object) -> ICmsPageBuilderService.getGlobal(String)
     * - 下游交互：GET /cms/builder/global/{category} -> CmsPageBuilderServiceImpl.getGlobal -> RedisCache(cms:global:{category}) / CmsGlobalMapper.selectGlobalByCategory -> doupi_cms_global
     * - 返回流向：AjaxResult(data=CmsGlobal) 返回至管理后台全局布局配置页（pages/cms/global/index.tsx）用于表单回显
     *
     * @param category 布局类别标识，如 {@code header}、{@code footer}、{@code seo}、{@code floating}，非空路径变量
     * @return AjaxResult 统一响应对象，成功时 {@code data} 为 {@link CmsGlobal} 实体（不存在时为 {@code null}）
     */
    @GetMapping("/global/{category}")
    @PreAuthorize("@ss.hasPermi('cms:config:list')")
    public AjaxResult getGlobal(@PathVariable String category)
    {
        // 直接透传类别标识给服务层（含 Redis 优先读与回源逻辑），并包装为标准成功响应
        return success(builderService.getGlobal(category));
    }

    /**
     * 保存（新增或更新）官网全局布局配置
     * <p>
     * 核心业务逻辑：
     * 接收前端提交的全局配置 JSON 实体，通过数据库 {@code ON DUPLICATE KEY UPDATE} 执行幂等写入；
     * 落库成功后由服务层主动删除对应分类的全局缓存，并批量清理所有页面聚合渲染缓存（因页面渲染结果内嵌全局 Header/Footer），
     * 确保全站官网即时生效最新布局。
     * <p>
     * 事务说明：无显式事务（单条 SQL Upsert，Controller 及下游 Service 未标注 @Transactional）。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网全局布局配置", businessType = BusinessType.UPDATE)，由日志 AOP 切面异步落库操作审计。
     * 参数校验：未标注 @Validated/@Valid，由请求体反序列化校验 JSON 结构合法性。
     * <p>
     * 边界与异常处理：
     * - 若请求体缺失或 JSON 非法，Spring MVC 抛出 HttpMessageNotReadableException 并由全局异常处理器拦截。
     * - 若数据库影响行数 <= 0，{@link BaseController#toAjax(int)} 返回失败 AjaxResult（code=500）。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#saveGlobalConfig -> PUT /cms/builder/global
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPageBuilderService.saveGlobal(CmsGlobal)
     * - 下游交互：PUT /cms/builder/global -> CmsPageBuilderServiceImpl.saveGlobal -> CmsGlobalMapper.upsertGlobal -> doupi_cms_global；并驱逐 Redis 键 cms:global:{category} 与 cms:page:render:*
     * - 返回流向：AjaxResult 操作结果返回至管理后台全局配置页，用于触发保存成功提示与状态刷新
     *
     * @param global 全局布局配置请求体，核心字段包含 {@code category}（布局类别，唯一键）、{@code configContent}（JSON 配置字符串）、{@code remark}（说明备注）
     * @return AjaxResult 统一响应对象，影响行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网全局布局配置", businessType = BusinessType.UPDATE)
    @PutMapping("/global")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult saveGlobal(@RequestBody CmsGlobal global)
    {
        // 根据数据库 Upsert 受影响行数转换为标准成功/失败响应
        return toAjax(builderService.saveGlobal(global));
    }

    // ================= 2. 页面管理 (Page) =================

    /**
     * 分页查询官网页面定义列表
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}/{@code pageSize}/{@code orderByColumn} 并绑定 PageHelper 线程上下文。
     * 2. 按页面名称（模糊）、路由 Slug（精确）、发布状态（精确）等条件查询页面列表（按 {@code page_id ASC} 排序）。
     * 3. 通过 {@link BaseController#getDataTable(List)} 提取分页总数与当前页记录集并组装 {@link TableDataInfo}。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:config:list} 权限（@PreAuthorize("@ss.hasPermi('cms:config:list')")）。
     * 参数校验：未标注 @Validated/@Valid，查询条件字段均可为空。
     * <p>
     * 边界与异常处理：
     * - 查询条件全为空时返回全量页面的分页切片；无匹配记录时返回空列表与 {@code total = 0}。
     * - 排序参数由父类 {@code SqlUtil.escapeOrderBySql} 进行 SQL 注入防护，非法排序表达式将抛出 UtilException。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#getPages -> GET /cms/builder/pages
     * - 内部依赖：BaseController.startPage()、ICmsPageBuilderService.selectPageList(CmsPage)、BaseController.getDataTable(List)
     * - 下游交互：GET /cms/builder/pages -> CmsPageBuilderServiceImpl.selectPageList -> CmsPageMapper.selectPageList -> doupi_cms_page
     * - 返回流向：TableDataInfo(code=200, rows=List&lt;CmsPage&gt;, total=总条数) 返回至管理后台页面搭建主界面渲染左侧/表格页面列表
     *
     * @param page 查询过滤条件对象（Query 参数绑定），支持 {@code pageName}（模糊匹配）、{@code pageSlug}（精确匹配）、{@code status}（0=已发布，1=草稿）
     * @return TableDataInfo 标准分页响应体，包含 {@code rows}（当前页页面列表）与 {@code total}（总记录数）
     */
    @GetMapping("/pages")
    @PreAuthorize("@ss.hasPermi('cms:config:list')")
    public TableDataInfo listPages(CmsPage page)
    {
        // 必须在紧邻的首次 MyBatis 查询前开启 PageHelper 分页拦截，确保仅对页面列表 SQL 生效
        startPage();
        List<CmsPage> list = builderService.selectPageList(page);
        return getDataTable(list);
    }

    /**
     * 获取指定官网页面的完整详情（含页面内全部动态区块）
     * <p>
     * 核心业务逻辑：
     * 按主键查询页面基础元数据与 SEO 信息；若页面存在，服务层会自动加载该页面下包含隐藏区块在内的所有 {@link CmsSection}，
     * 挂载至 {@code page.sections} 属性后返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:config:list} 权限（@PreAuthorize("@ss.hasPermi('cms:config:list')")）。
     * 参数校验：未标注 @Validated/@Valid，路径参数非合法长整型时由 Spring MVC 抛出 MethodArgumentTypeMismatchException。
     * <p>
     * 边界与异常处理：
     * - 当 {@code pageId} 对应的页面不存在时，服务层返回 {@code null}，本接口返回 {@code AjaxResult.success(null)}。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#getPageDetail -> GET /cms/builder/pages/{pageId}
     * - 内部依赖：BaseController.success(Object) -> ICmsPageBuilderService.selectPageById(Long)
     * - 下游交互：GET /cms/builder/pages/{pageId} -> CmsPageBuilderServiceImpl.selectPageById -> CmsPageMapper.selectPageById(doupi_cms_page) + CmsSectionMapper.selectAllSectionsByPageId(doupi_cms_section)
     * - 返回流向：AjaxResult(data=CmsPage 含 sections) 返回至管理后台页面编辑器，用于加载页面配置与区块画布
     *
     * @param pageId 官网页面主键 ID，必填正整数路径变量
     * @return AjaxResult 统一响应对象，成功时 {@code data} 为包含 {@code sections} 列表的 {@link CmsPage} 对象（不存在时为 {@code null}）
     */
    @GetMapping("/pages/{pageId}")
    @PreAuthorize("@ss.hasPermi('cms:config:list')")
    public AjaxResult getPageDetail(@PathVariable Long pageId)
    {
        return success(builderService.selectPageById(pageId));
    }

    /**
     * 新增官网页面定义
     * <p>
     * 核心业务逻辑：
     * 将新页面元数据及 SEO 配置插入数据库并回填自增主键 {@code pageId}；
     * 若提交的页面初始状态为 {@code "0"}（已发布），下游服务在同一事务内立即调用 {@code PublicCmsMapper.publishPage}
     * 写入发布版本号（{@code published_revision}）、发布时间（UTC）及当前操作人 ID，使公开接口立即可见。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPageBuilderServiceImpl.insertPage} 标注了 @Transactional 保障页面落库与发布元数据同步的原子性。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网页面创建", businessType = BusinessType.INSERT)。
     * 参数校验：未标注 @Validated/@Valid，数据库唯一键（如 {@code page_slug}）冲突将抛出 DuplicateKeyException 由全局异常处理。
     * <p>
     * 边界与异常处理：
     * - 若状态为 {@code "0"}，服务层通过 {@code SecurityUtils.getUserId()} 获取当前登录人 ID，依赖有效认证上下文。
     * - 影响行数 <= 0 时返回失败响应。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#savePage（无 pageId 时发 POST） -> POST /cms/builder/pages
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPageBuilderService.insertPage(CmsPage)
     * - 下游交互：POST /cms/builder/pages -> CmsPageBuilderServiceImpl.insertPage -> CmsPageMapper.insertPage + PublicCmsMapper.publishPage（status="0" 时） -> doupi_cms_page
     * - 返回流向：AjaxResult 操作结果返回至管理后台新建页面弹窗，驱动列表刷新
     *
     * @param page 页面创建请求体，包含 {@code pageSlug}（访问路径，如 {@code /about}）、{@code pageName}、{@code seoTitle}、{@code seoKeywords}、{@code seoDescription}、{@code status}（0=已发布，1=草稿）
     * @return AjaxResult 统一响应对象，插入成功返回 code=200，否则返回失败
     */
    @Log(title = "官网页面创建", businessType = BusinessType.INSERT)
    @PostMapping("/pages")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult addPage(@RequestBody CmsPage page)
    {
        return toAjax(builderService.insertPage(page));
    }

    /**
     * 修改官网页面元数据及发布状态
     * <p>
     * 核心业务逻辑：
     * 1. 下游服务在事务内先调用 {@code PublicCmsMapper.invalidatePage} 递增页面 {@code revision}/{@code version} 并清空已发布标记，避免修改期间对外暴露半成品状态。
     * 2. 动态更新非空字段（路由、名称、SEO 信息、状态等）。
     * 3. 若更新成功且目标状态为 {@code "0"}（已发布），同步对齐其下属所有区块的 {@code revision} 并重新标记发布版本、发布时间与发布人。
     * 4. 若请求中携带 {@code pageSlug}，主动失效对应路径的 Redis 聚合渲染缓存。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPageBuilderServiceImpl.updatePage} 标注了 @Transactional。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网页面修改", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，要求请求体携带有效 {@code pageId}。
     * <p>
     * 边界与异常处理：
     * - 若 {@code pageId} 不存在或未命中行，数据库影响行数为 0，返回失败 AjaxResult。
     * - 若修改为草稿态（{@code status != "0"}），由于先执行了 {@code invalidatePage}，页面将从公开门户下线。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#savePage（含 pageId 时发 PUT） -> PUT /cms/builder/pages
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPageBuilderService.updatePage(CmsPage)
     * - 下游交互：PUT /cms/builder/pages -> CmsPageBuilderServiceImpl.updatePage -> PublicCmsMapper.invalidatePage + CmsPageMapper.updatePage + PublicCmsMapper.alignSections/publishPage（status="0" 时） -> doupi_cms_page、doupi_cms_section；并驱逐 Redis 键 cms:page:render:{pageSlug}
     * - 返回流向：AjaxResult 操作结果返回至管理后台页面编辑表单
     *
     * @param page 页面修改请求体，必须包含 {@code pageId}，其余字段按非空选择性更新
     * @return AjaxResult 统一响应对象，更新行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网页面修改", businessType = BusinessType.UPDATE)
    @PutMapping("/pages")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult editPage(@RequestBody CmsPage page)
    {
        return toAjax(builderService.updatePage(page));
    }

    /**
     * 级联删除指定官网页面及其下属全部区块
     * <p>
     * 核心业务逻辑：
     * 下游服务在事务内先查询页面信息，若存在则按 {@code pageSlug} 失效 Redis 聚合渲染缓存，
     * 再物理删除该页面关联的全部 {@code doupi_cms_section} 区块记录，最后删除 {@code doupi_cms_page} 主记录。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPageBuilderServiceImpl.deletePageById} 标注了 @Transactional 保障页面与区块同步删除。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网页面删除", businessType = BusinessType.DELETE)。
     * 参数校验：未标注 @Validated/@Valid，路径参数需为有效 Long 型主键。
     * <p>
     * 边界与异常处理：
     * - 若 {@code pageId} 对应记录不存在，跳过缓存清理且删除影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#deletePage -> DELETE /cms/builder/pages/{pageId}
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPageBuilderService.deletePageById(Long)
     * - 下游交互：DELETE /cms/builder/pages/{pageId} -> CmsPageBuilderServiceImpl.deletePageById -> CmsPageMapper.selectPageById + CmsSectionMapper.deleteSectionsByPageId + CmsPageMapper.deletePageById -> doupi_cms_page、doupi_cms_section；并驱逐 Redis 键 cms:page:render:{pageSlug}
     * - 返回流向：AjaxResult 操作结果返回至管理后台页面列表，用于更新表格与提示结果
     *
     * @param pageId 待删除的页面主键 ID
     * @return AjaxResult 统一响应对象，删除行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网页面删除", businessType = BusinessType.DELETE)
    @DeleteMapping("/pages/{pageId}")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult removePage(@PathVariable Long pageId)
    {
        return toAjax(builderService.deletePageById(pageId));
    }

    // ================= 3. 动态区块批量保存与发布 (Sections) =================

    /**
     * 查询指定页面下的全部动态区块（包含已隐藏区块）
     * <p>
     * 核心业务逻辑：
     * 传入 {@code includeHidden = true} 调用服务层查询该页面的完整区块列表，按 {@code sort_order ASC, section_id ASC} 排序，
     * 供后台可视化编排器展示所有已配置区块（包括暂时隐藏但保留配置数据的区块）。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:config:list} 权限（@PreAuthorize("@ss.hasPermi('cms:config:list')")）。
     * 参数校验：未标注 @Validated/@Valid，依赖路径参数绑定。
     * <p>
     * 边界与异常处理：
     * - 若页面尚无区块或 {@code pageId} 不存在，返回空集合 {@code []}，接口仍返回成功。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#getPageSections -> GET /cms/builder/pages/{pageId}/sections
     * - 内部依赖：BaseController.success(Object) -> ICmsPageBuilderService.selectSectionsByPageId(Long, boolean)
     * - 下游交互：GET /cms/builder/pages/{pageId}/sections -> CmsPageBuilderServiceImpl.selectSectionsByPageId(pageId, true) -> CmsSectionMapper.selectAllSectionsByPageId -> doupi_cms_section
     * - 返回流向：AjaxResult(data=List&lt;CmsSection&gt;) 返回至管理后台页面搭建器画布，渲染可拖拽区块列表
     *
     * @param pageId 所属官网页面主键 ID
     * @return AjaxResult 统一响应对象，成功时 {@code data} 为按排序权重升序排列的 {@link CmsSection} 列表
     */
    @GetMapping("/pages/{pageId}/sections")
    @PreAuthorize("@ss.hasPermi('cms:config:list')")
    public AjaxResult getPageSections(@PathVariable Long pageId)
    {
        // 后台编排场景必须包含隐藏区块（includeHidden=true），防止运营人员隐藏区块后无法再次找回和编辑
        return success(builderService.selectSectionsByPageId(pageId, true));
    }

    /**
     * 批量覆盖保存指定页面的动态区块排版与内容
     * <p>
     * 核心业务逻辑：
     * 下游服务在同一事务内执行「先失效公开版本 -> 清空原页面区块 -> 按数组顺序重排 {@code sortOrder}（从 1 递增）并逐条插入 -> 驱逐页面渲染缓存」：
     * 1. 调用 {@code PublicCmsMapper.invalidatePage} 使页面进入待重新发布状态（防止公开端读到版本不一致的区块）。
     * 2. 删除该 {@code pageId} 下原有全部区块，并以请求体顺序重写所有区块的 {@code pageId} 与 {@code sortOrder} 后落库。
     * 3. 根据 {@code pageId} 反查 {@code pageSlug} 并清理 Redis 渲染缓存。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPageBuilderServiceImpl.batchSaveSections} 标注了 @Transactional，保证全量删插的原子性（失败自动回滚不丢原区块）。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网页面区块排版与保存", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，请求体为 JSON 数组。
     * <p>
     * 边界与异常处理：
     * - 当 {@code sections} 为空数组或 {@code null} 时，会清空该页面原有全部区块并驱逐缓存，接口仍返回成功提示。
     * - 每个区块的 {@code pageId} 均在服务层强制覆写为路径参数 {@code pageId}，防止请求体篡改跨页写入。
     * - 注意：本接口保存区块后会通过 {@code invalidatePage} 撤销公开版本号，需配合发布接口（{@link #publishPage(Long)}）重新对齐区块版本并发布上线。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#savePageSections -> PUT /cms/builder/pages/{pageId}/sections
     * - 内部依赖：ICmsPageBuilderService.batchSaveSections(Long, List) -> BaseController.success(String)
     * - 下游交互：PUT /cms/builder/pages/{pageId}/sections -> CmsPageBuilderServiceImpl.batchSaveSections -> PublicCmsMapper.invalidatePage(doupi_cms_page) + CmsSectionMapper.deleteSectionsByPageId/insertSection(doupi_cms_section) + CmsPageMapper.selectPageById -> 驱逐 Redis 键 cms:page:render:{pageSlug}
     * - 返回流向：AjaxResult(msg="页面区块排版与内容已成功保存并同步到全网！") 返回至管理后台页面搭建器提示保存完成
     *
     * @param pageId   所属页面主键 ID，作为全部区块的权威归属页面标识
     * @param sections 按前端画布展示顺序排列的区块配置列表（含 {@code sectionType}、{@code sectionName}、{@code isVisible}、{@code contentData}）
     * @return AjaxResult 统一响应对象，保存成功时携带成功提示文案
     */
    @Log(title = "官网页面区块排版与保存", businessType = BusinessType.UPDATE)
    @PutMapping("/pages/{pageId}/sections")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult savePageSections(@PathVariable Long pageId, @RequestBody List<CmsSection> sections)
    {
        builderService.batchSaveSections(pageId, sections);
        return success("页面区块排版与内容已成功保存并同步到全网！");
    }

    /**
     * 一键发布指定官网页面上线并刷新全网渲染缓存
     * <p>
     * 核心业务逻辑：
     * 1. 根据 {@code pageId} 查询页面是否存在，不存在时直接拦截并返回错误提示，避免空指针或无效写库。
     * 2. 将页面状态设为 {@code "0"}（已发布）并调用 {@code builderService.updatePage(page)}，在服务层事务内完成：
     *    递增版本号 -> 更新页面状态 -> 对齐下属全部区块的 {@code revision} -> 写入 {@code published_revision}/{@code published_at}/{@code published_by}。
     * 3. 再次显式调用 {@code builderService.evictPageCache(page.getPageSlug())} 兜底清理该页面及首页别名（{@code /}、{@code /index}、{@code /index.html}）对应的 Redis 渲染缓存。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional；内部 {@code builderService.updatePage(page)} 在独立事务（@Transactional）内提交数据库状态与版本对齐，随后执行缓存驱逐。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网页面发布", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，方法内对查询结果执行显式空值校验。
     * <p>
     * 边界与异常处理：
     * - 若 {@code pageId} 查无对应页面，返回 {@code AjaxResult.error("页面不存在")}（code=500）。
     * - 若 {@code page.getPageSlug()} 为 {@code null}，{@code evictPageCache} 内部安全短路返回，不会抛出空指针异常。
     * - 并发发布同一页面时，数据库原子自增 {@code revision} 并对齐区块版本，最终以最后提交的版本及缓存失效为准。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/builder.ts#publishPage -> POST /cms/builder/publish/{pageId}
     * - 内部依赖：ICmsPageBuilderService.selectPageById(Long) -> ICmsPageBuilderService.updatePage(CmsPage) -> ICmsPageBuilderService.evictPageCache(String) -> BaseController.success(String)/error(String)
     * - 下游交互：POST /cms/builder/publish/{pageId} -> CmsPageBuilderServiceImpl.selectPageById/updatePage/evictPageCache -> CmsPageMapper(doupi_cms_page) + CmsSectionMapper(doupi_cms_section) + PublicCmsMapper(invalidatePage/alignSections/publishPage) -> Redis 驱逐 cms:page:render:{pageSlug}
     * - 返回流向：AjaxResult(msg="页面已成功发布上线！" 或 错误消息) 返回至管理后台页面搭建器，更新页面发布状态标识
     *
     * @param pageId 待发布的官网页面主键 ID
     * @return AjaxResult 统一响应对象，页面不存在时返回错误消息，发布成功时返回成功提示文案
     */
    @Log(title = "官网页面发布", businessType = BusinessType.UPDATE)
    @PostMapping("/publish/{pageId}")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult publishPage(@PathVariable Long pageId)
    {
        // 先校验目标页面是否存在，避免对无效 ID 执行状态更新与发布流程
        CmsPage page = builderService.selectPageById(pageId);
        if (page == null)
        {
            return error("页面不存在");
        }
        page.setStatus("0"); // 标记为已发布（字典值：0=已发布，1=草稿）
        // 更新状态并触发服务层对齐区块 revision 及写入公开版本元数据
        builderService.updatePage(page);
        // 显式兜底驱逐页面渲染缓存（含首页 /、/index、/index.html 别名键），保证发布后公开端立即可见最新内容
        builderService.evictPageCache(page.getPageSlug());
        return success("页面已成功发布上线！");
    }
}
