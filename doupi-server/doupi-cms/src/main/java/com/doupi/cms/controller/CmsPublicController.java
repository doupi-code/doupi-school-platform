package com.doupi.cms.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.cms.domain.*;
import com.doupi.cms.service.ICmsPortalService;
import com.doupi.cms.service.ICmsPageBuilderService;

/**
 * 官网公共门户数据控制器（免登录游客访问接口，兼容旧版 AjaxResult 响应契约）
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（校园官网与门户内容管理模块）<br>
 * <b>所属分层：</b>{@code Controller}（Spring MVC REST 表现层）<br>
 * <b>路由前缀：</b>{@code /api/public/v1/cms}<br>
 * <b>安全放行：</b>由 {@code SecurityConfig.filterChain} 通过 {@code /api/public/**} 统一配置 {@code permitAll()} 匿名放行，
 * 无需 JWT 登录态，面向未登录游客、家长与外部访客提供只读展示数据。</p>
 *
 * <p><b>核心职责与业务定位：</b>
 * 为校园官方展示网站（{@code doupi-web-client-react}）及管理后台页脚备案组件提供公开门户数据，
 * 覆盖全局布局（Header/Footer）、页面聚合渲染（Page + Sections + Global）、站点基础配置、公文资讯列表与详情、
 * 名师天团、校园设施、轮播横幅以及常见问答（FAQ）。其中核心公开内容（全局布局、页面渲染、站点配置、资讯）
 * 已收口至 {@link com.doupi.cms.service.PublicCmsService}，强制执行已发布状态校验、字段白名单投影及 XSS/媒体链接清洗；
 * 名师、设施、轮播图、FAQ 由 {@link ICmsPortalService} 提供启用态（{@code status="0"}）列表查询。</p>
 *
 * <p><b>核心依赖组件：</b>
 * <ul>
 *   <li>{@link BaseController} / {@link AjaxResult}：框架控制器基类与传统统一响应体（{@code {code, msg, data}}）。</li>
 *   <li>{@link com.doupi.cms.service.PublicCmsService}：公开内容投影与安全清洗服务。</li>
 *   <li>{@link ICmsPortalService}（实现类 {@code CmsPortalServiceImpl}）：门户名师、设施、轮播图、FAQ 数据查询服务。</li>
 *   <li>{@link ICmsPageBuilderService}：历史保留的页面搭建服务注入字段（当前页面渲染已切换至 {@code PublicCmsService}）。</li>
 *   <li>{@code GlobalExceptionHandler}：未在类内声明局部异常处理器，异常统一交由全局异常处理器转换为 {@link AjaxResult}。</li>
 * </ul></p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>官网前端 API 客户端 {@code doupi-web-client-react/src/cms/client.ts}（{@code axios baseURL="/api/public/v1"}）：
 *       调用 {@code /cms/global/{category}}、{@code /cms/page-render}、{@code /cms/site}、{@code /cms/articles}、
 *       {@code /cms/articles/{articleId}}、{@code /cms/teachers}、{@code /cms/facilities}、{@code /cms/faqs}。</li>
 *       <li>管理后台备案组件 {@code doupi-web-admin-react/src/components/SiteFilings.tsx}
 *       （及测试 {@code doupi-web-admin-react/tests/site-filings.browser.cjs}）：调用 {@code /api/public/v1/cms/global/footer}。</li>
 *       <li>外部匿名 HTTP 客户端 / 门户各端：按需调用 {@code /api/public/v1/cms/banners} 获取启用态轮播图。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>{@link com.doupi.cms.service.PublicCmsService} → {@code PublicCmsMapper} →
 *       {@code doupi_cms_global}、{@code doupi_cms_config}、{@code doupi_cms_article}、{@code doupi_cms_page}、{@code doupi_cms_section}。</li>
 *       <li>{@link ICmsPortalService}（{@code CmsPortalServiceImpl}）→ {@code CmsTeacherMapper} / {@code CmsFacilityMapper} /
 *       {@code CmsBannerMapper} / {@code CmsFaqMapper} →
 *       {@code doupi_cms_teacher}、{@code doupi_cms_facility}、{@code doupi_cms_banner}、{@code doupi_cms_faq}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/api/public/v1/cms")
public class CmsPublicController extends BaseController
{
    /** 公开内容投影与安全清洗服务（负责全局布局、聚合页面、站点配置、已发布资讯的只读查询与白名单清洗） */
    @Autowired
    private com.doupi.cms.service.PublicCmsService publicContent;

    /** 官网门户常规内容服务（负责名师、设施、轮播图、FAQ 启用态列表查询） */
    @Autowired
    private ICmsPortalService portalService;

    /** 历史保留的页面搭建服务注入引用（当前公开渲染接口已迁移至 {@link #publicContent}，保留字段以维持兼容） */
    @Autowired
    private ICmsPageBuilderService pageBuilderService;

    /**
     * 获取全局公共布局配置（页眉 Header / 页脚 Footer）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收路径参数 {@code category} 并直接透传给 {@link com.doupi.cms.service.PublicCmsService#global(String)}。</li>
     *   <li>服务层校验 {@code category} 仅允许 {@code header} 或 {@code footer}，查询数据库 JSON 配置后按字段白名单
     *   （{@code GLOBAL_KEYS}）递归清洗文本与安全外链（仅放行站内相对路径及工信部/公安备案域名）。</li>
     *   <li>通过 {@link BaseController#success(Object)} 封装为 {@link AjaxResult} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，单次只读查询）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 通过 {@code /api/public/**} 匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由下游 {@code PublicCmsService.global} 执行白名单校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code category} 不在 {@code ["header", "footer"]} 范围内，下游抛出 {@code ServiceException("公开配置不存在", 404)}，
     *   由 {@code GlobalExceptionHandler.handleServiceException} 捕获并转为错误 {@link AjaxResult}。</li>
     *   <li>若数据库中对应记录不存在或内容为空白字符串，返回空 Map（{@code {}}），保证前端降级渲染不崩溃。</li>
     *   <li>若存储的 JSON 损坏或嵌套深度超过 8 层，下游抛出 {@code ServiceException("公开布局暂不可用", 503)}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getGlobalLayout}、
     *   {@code doupi-web-admin-react/src/components/SiteFilings.tsx}（请求 {@code footer} 备案信息）。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link com.doupi.cms.service.PublicCmsService#global(String)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/global/{category}} → {@code PublicCmsService.global} →
     *   {@code PublicCmsMapper.global} → 数据表 {@code doupi_cms_global}。</li>
     *   <li>返回流向：{@link AjaxResult} 序列化为 JSON 返回前端，{@code data} 驱动官网页眉导航、页脚版权及管理后台备案号展示。</li>
     * </ul></p>
     *
     * @param category 全局配置分类路径变量，仅允许 {@code "header"}（页眉导航）或 {@code "footer"}（页脚与备案）
     * @return {@link AjaxResult}，成功时 {@code code=200}，{@code data} 为清洗后的布局配置对象（Map/List）或空 Map
     */
    @GetMapping("/global/{category}")
    public AjaxResult getGlobalLayout(@PathVariable String category)
    {
        // 委托 PublicCmsService 执行分类白名单校验与 JSON 字段/链接安全清洗，禁止直接透出原始库表文本
        return success(publicContent.global(category));
    }

    /**
     * 核心全站聚合渲染接口（按路由 slug 获取页面 SEO 元信息、已排序可见区块及全局 Header/Footer）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收查询参数 {@code slug}（缺省时默认为首页路径 {@code "/"}）。</li>
     *   <li>调用 {@link com.doupi.cms.service.PublicCmsService#legacyPage(String)}，在只读事务内先校验并查询已发布页面与匹配版本的可见区块，
     *   再将其映射为旧版前端兼容的字段结构（如 {@code pageSlug}、{@code sectionType}、{@code contentData}），并同时聚合 {@code header} 与 {@code footer}。</li>
     *   <li>通过 {@link BaseController#success(Object)} 返回聚合渲染数据包。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：控制器无注解，下游 {@code PublicCmsService.legacyPage} 标注 {@code @Transactional(readOnly = true)}，确保页面、区块与全局配置在只读事务内一致读取。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 通过 {@code /api/public/**} 匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由下游正则 {@code /?[a-z0-9/-]{0,100}} 严格约束 {@code slug}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code slug} 为 {@code "home"} 或 {@code "index"} 时自动归一化为 {@code "/"}；不带前导斜杠时自动补齐 {@code "/"}。</li>
     *   <li>{@code slug} 格式非法、页面未启用（{@code status != '0'}）、未到定时发布时间或 {@code published_revision != revision} 时，
     *   下游抛出 {@code ServiceException("页面不存在", 404)}，由 {@code GlobalExceptionHandler} 捕获返回错误 {@link AjaxResult}。</li>
     *   <li>单个区块类型不在白名单 {@code TYPES} 内时自动跳过；区块 JSON 解析失败或嵌套深度超限时抛出 503 {@code ServiceException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getPageRender}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link com.doupi.cms.service.PublicCmsService#legacyPage(String)}
     *   （内部组合调用 {@code page(slug)}、{@code global("header")}、{@code global("footer")}）。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/page-render} → {@code PublicCmsService.legacyPage} →
     *   {@code PublicCmsMapper.page} / {@code PublicCmsMapper.sections} / {@code PublicCmsMapper.global} →
     *   数据表 {@code doupi_cms_page}、{@code doupi_cms_section}、{@code doupi_cms_global}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 包含 {@code page}、{@code sections}、{@code header}、{@code footer}，
     *   供官网 React 页面搭建渲染引擎一次性完成首屏与 SEO 装配。</li>
     * </ul></p>
     *
     * @param slug 页面路由标识（如 {@code "/"}、{@code "/about"}、{@code "admissions"}），缺省值为 {@code "/"}
     * @return {@link AjaxResult}，成功时 {@code data} 为包含 {@code page}、{@code sections}、{@code header}、{@code footer} 的聚合 Map
     */
    @GetMapping("/page-render")
    public AjaxResult getPageRender(@RequestParam(value = "slug", defaultValue = "/") String slug)
    {
        // 使用 legacyPage 适配器保留旧官网前端依赖的字段命名（pageSlug/sectionType/contentData 及同包 header/footer）
        return success(publicContent.legacyPage(slug));
    }

    /**
     * 获取官网站点公开基础配置参数
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>调用 {@link com.doupi.cms.service.PublicCmsService#site()} 查询公开白名单内的站点参数（如站点中英文名、标语、地址、热线、办公时间、ICP、隐私协议等）。</li>
     *   <li>从返回的 {@code {"config": {...}}} 包装结构中提取 {@code "config"} 节点，以兼容旧版官网前端期望的扁平键值对结构。</li>
     *   <li>封装为 {@link AjaxResult} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>仅返回 {@code PublicCmsService.SITE_KEYS} 白名单内的键且经纯文本转义清洗，防止内部后台配置项泄露。</li>
     *   <li>若配置表无匹配数据，{@code config} 为空 Map（{@code {}}），不会出现空指针。</li>
     *   <li>若底层数据库异常，抛出至 {@code GlobalExceptionHandler} 统一返回错误 {@link AjaxResult}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getSiteConfig}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link com.doupi.cms.service.PublicCmsService#site()}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/site} → {@code PublicCmsService.site} →
     *   {@code PublicCmsMapper.config} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为配置键值 Map，经官网前端 {@code normalizeSiteConfig} 标准化后渲染全站基础信息。</li>
     * </ul></p>
     *
     * @return {@link AjaxResult}，成功时 {@code data} 为白名单公开站点配置 {@code Map<String, Object>}
     */
    @GetMapping("/site")
    public AjaxResult getSite()
    {
        // PublicCmsService.site() 为适配 /api/v1/public/site 返回了 {"config": {...}} 外壳，此处解包以兼容旧官网前端契约
        return success(publicContent.site().get("config"));
    }

    /**
     * 获取已发布的公开公文与校园资讯列表（旧版兼容入口）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>将 URL 查询参数绑定至 {@link CmsArticle} 对象，读取 {@code article.getKind()}；若未传入（{@code null}）则默认使用 {@code "updates"}。</li>
     *   <li>调用 {@link com.doupi.cms.service.PublicCmsService#articles(String, long, int)}，固定传入游标 {@code after=0}、每页上限 {@code limit=50}，
     *   仅查询 {@code status='0'} 且已到发布时间（{@code published_at <= UTC_TIMESTAMP(3)}）的资讯。</li>
     *   <li>从返回分页对象 {@code {"items": [...], "nextAfterId": ...}} 中解包 {@code "items"} 列表封装为 {@link AjaxResult} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由下游服务校验 {@code kind} 合法性。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>仅允许 {@code kind} 为 {@code "updates"}（高招资讯）或 {@code "notices"}（校园公告）；若传入空串或其他非法值，
     *   下游抛出 {@code ServiceException("资讯查询参数无效", 422)}，由 {@code GlobalExceptionHandler} 捕获返回错误 {@link AjaxResult}。</li>
     *   <li>入参保留 {@link CmsArticle} 类型用于兼容旧请求参数绑定，但实际公开查询仅消费 {@code kind} 字段，忽略外部可能传入的 {@code status} 等敏感条件，防止草稿越权读取。</li>
     *   <li>无匹配数据时 {@code items} 为空列表 {@code []}；{@code articleId} 在视图层转为字符串避免前端大整数精度丢失。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getArticles}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link com.doupi.cms.service.PublicCmsService#articles(String, long, int)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/articles} → {@code PublicCmsService.articles} →
     *   {@code PublicCmsMapper.articles} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为已发布资讯视图列表（不含富文本正文），供官网资讯/公告列表页展示。</li>
     * </ul></p>
     *
     * @param article 查询条件绑定对象，主要使用 {@code kind}（{@code "updates"} 或 {@code "notices"}，缺省默认为 {@code "updates"}）
     * @return {@link AjaxResult}，成功时 {@code data} 为最多 50 条已发布资讯的摘要列表（按 {@code article_id DESC} 排序）
     */
    @GetMapping("/articles")
    public AjaxResult getArticles(CmsArticle article)
    {
        // 兼容旧接口：kind 缺省默认高招资讯("updates")，固定拉取前 50 条（PublicCmsService 单页硬上限为 50），并解包 items 数组
        return success(publicContent.articles(article.getKind()==null?"updates":article.getKind(),0,50).get("items"));
    }

    /**
     * 获取单篇已发布公文/资讯详情
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>从 URL 路径提取文章主键 {@code articleId}。</li>
     *   <li>调用 {@link com.doupi.cms.service.PublicCmsService#article(long)} 查询已发布且到达发布时间的文章完整信息（含经安全清洗的正文 {@code content} 与封面 {@code coverUrl}）。</li>
     *   <li>封装为 {@link AjaxResult} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，路径参数类型由 Spring MVC 自动转换为 {@link Long}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若文章不存在、处于草稿态（{@code status != '0'}）或处于定时未发布状态，下游抛出 {@code ServiceException("资讯不存在", 404)}，
     *   由 {@code GlobalExceptionHandler.handleServiceException} 返回错误 {@link AjaxResult}。</li>
     *   <li>若路径变量 {@code articleId} 非合法数字，Spring 抛出 {@code MethodArgumentTypeMismatchException}，由 {@code GlobalExceptionHandler} 拦截处理。</li>
     *   <li>返回对象中 {@code publishedAt} 为 UTC ISO-8601 时间，{@code publishedDate} 已转换为 {@code Asia/Shanghai} 日期字符串。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getArticleDetail}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link com.doupi.cms.service.PublicCmsService#article(long)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/articles/{articleId}} → {@code PublicCmsService.article} →
     *   {@code PublicCmsMapper.article} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为单篇资讯详情 Map，供官网资讯详情页渲染标题、摘要、封面与正文段落。</li>
     * </ul></p>
     *
     * @param articleId 资讯主键 ID（必填路径参数，正整数）
     * @return {@link AjaxResult}，成功时 {@code data} 为单篇已发布资讯详情 Map（包含 {@code articleId}、{@code title}、{@code content} 等）
     */
    @GetMapping("/articles/{articleId}")
    public AjaxResult getArticle(@PathVariable Long articleId)
    {
        // 通过 PublicCmsService 查询，自动过滤草稿与未到发布时间的记录并对正文和封面 URL 做安全清洗
        return success(publicContent.article(articleId));
    }

    /**
     * 获取公开展示的名师天团列表
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收查询条件绑定对象 {@link CmsTeacher}（支持按 {@code name} 模糊匹配、{@code subject}、{@code category}、{@code groupName} 筛选）。</li>
     *   <li>强制覆写 {@code teacher.setStatus("0")}，确保仅返回“显示”状态的公开教师信息。</li>
     *   <li>调用 {@link ICmsPortalService#selectTeacherList(CmsTeacher)} 按 {@code sort_order ASC, teacher_id ASC} 查询并封装为 {@link AjaxResult}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有查询筛选字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>即使调用方在 Query String 中伪造 {@code status=1}（隐藏态），也会被强制覆盖为 {@code "0"}，防止未公开师资数据泄露。</li>
     *   <li>无匹配数据时返回空列表 {@code []}；数据库访问异常交由 {@code GlobalExceptionHandler} 统一处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getTeachers}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link ICmsPortalService#selectTeacherList(CmsTeacher)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/teachers} → {@code CmsPortalServiceImpl.selectTeacherList} →
     *   {@code CmsTeacherMapper.selectTeacherList} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为 {@code List<CmsTeacher>}，经前端 {@code normalizeTeacher} 转换后展示师资风采卡片。</li>
     * </ul></p>
     *
     * @param teacher 名师筛选参数对象（可选字段：{@code name}、{@code subject}、{@code category}、{@code groupName}；{@code status} 会被服务端强制覆写为 {@code "0"}）
     * @return {@link AjaxResult}，成功时 {@code data} 为启用态 {@code List<CmsTeacher>}
     */
    @GetMapping("/teachers")
    public AjaxResult getTeachers(CmsTeacher teacher)
    {
        // 强制锁定状态为 "0"（显示），防止游客通过查询参数绕过公开可见性控制读取隐藏教师
        teacher.setStatus("0");
        return success(portalService.selectTeacherList(teacher));
    }

    /**
     * 获取公开展示的校园建筑设施列表
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收查询条件绑定对象 {@link CmsFacility}（支持按 {@code name} 模糊匹配、{@code zone} 功能分区精确筛选）。</li>
     *   <li>强制覆写 {@code facility.setStatus("0")}，限定仅查询启用态校园设施。</li>
     *   <li>调用 {@link ICmsPortalService#selectFacilityList(CmsFacility)} 按 {@code sort_order ASC, facility_id ASC} 查询并返回 {@link AjaxResult}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有查询筛选字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无论客户端是否传入 {@code status}，服务端均强制覆写为 {@code "0"}，阻断未启用或下线设施泄露。</li>
     *   <li>无匹配数据时返回空列表 {@code []}；数据库访问异常交由 {@code GlobalExceptionHandler} 统一处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getFacilities}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link ICmsPortalService#selectFacilityList(CmsFacility)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/facilities} → {@code CmsPortalServiceImpl.selectFacilityList} →
     *   {@code CmsFacilityMapper.selectFacilityList} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为 {@code List<CmsFacility>}，供官网校园环境导览模块按功能区渲染设施详情。</li>
     * </ul></p>
     *
     * @param facility 校园设施筛选参数对象（可选字段：{@code name}、{@code zone}；{@code status} 会被服务端强制覆写为 {@code "0"}）
     * @return {@link AjaxResult}，成功时 {@code data} 为启用态 {@code List<CmsFacility>}
     */
    @GetMapping("/facilities")
    public AjaxResult getFacilities(CmsFacility facility)
    {
        // 强制锁定状态为 "0"（启用），忽略客户端可能传入的停用状态筛选，避免未上线设施暴露
        facility.setStatus("0");
        return success(portalService.selectFacilityList(facility));
    }

    /**
     * 获取公开展示的官网轮播横幅列表
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收查询条件绑定对象 {@link CmsBanner}（支持按 {@code title} 模糊匹配、{@code platform} 展示端筛选；Mapper SQL 会在匹配指定端时自动包含 {@code platform='all'}）。</li>
     *   <li>强制覆写 {@code banner.setStatus("0")}，限定仅返回“启用”态轮播图。</li>
     *   <li>调用 {@link ICmsPortalService#selectBannerList(CmsBanner)} 按 {@code sort_order ASC, banner_id DESC} 查询并封装为 {@link AjaxResult}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有查询筛选字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>强制覆盖 {@code status="0"}，防止停用海报（{@code status="1"}）被匿名访问。</li>
     *   <li>{@code platform} 支持 {@code all}/{@code pc}/{@code mobile}；传入为空时返回全端启用轮播图。</li>
     *   <li>无匹配数据时返回空列表 {@code []}；底层异常交由 {@code GlobalExceptionHandler} 处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：面向官网前端/移动端游客的公开轮播图拉取入口（由外部页面按需调用）。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link ICmsPortalService#selectBannerList(CmsBanner)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/banners} → {@code CmsPortalServiceImpl.selectBannerList} →
     *   {@code CmsBannerMapper.selectBannerList} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为 {@code List<CmsBanner>}，供门户首页轮播组件按顺序渲染海报及跳转链接。</li>
     * </ul></p>
     *
     * @param banner 轮播图筛选参数对象（可选字段：{@code title}、{@code platform}；{@code status} 会被服务端强制覆写为 {@code "0"}）
     * @return {@link AjaxResult}，成功时 {@code data} 为启用态 {@code List<CmsBanner>}
     */
    @GetMapping("/banners")
    public AjaxResult getBanners(CmsBanner banner)
    {
        // 强制锁定状态为 "0"（启用），禁止游客拉取已停用的历史宣传横幅
        banner.setStatus("0");
        return success(portalService.selectBannerList(banner));
    }

    /**
     * 获取公开展示的常见问答（FAQ）列表
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收查询条件绑定对象 {@link CmsFaq}（支持按 {@code question} 模糊匹配、{@code category} 分类精确筛选）。</li>
     *   <li>强制覆写 {@code faq.setStatus("0")}，限定仅返回公开启用态的问答条目。</li>
     *   <li>调用 {@link ICmsPortalService#selectFaqList(CmsFaq)} 按 {@code sort_order ASC, faq_id DESC} 查询并封装为 {@link AjaxResult}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有查询筛选字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>强制覆盖 {@code status="0"}，避免未发布或已下线的内部草稿问答被匿名查询。</li>
     *   <li>无匹配数据时返回空列表 {@code []}；数据库访问异常交由 {@code GlobalExceptionHandler} 统一处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-web-client-react/src/cms/client.ts#getFaqs}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@link ICmsPortalService#selectFaqList(CmsFaq)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/faqs} → {@code CmsPortalServiceImpl.selectFaqList} →
     *   {@code CmsFaqMapper.selectFaqList} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：{@link AjaxResult} 的 {@code data} 为 {@code List<CmsFaq>}，经官网前端映射为 {@code {c, q, a}} 结构渲染招生答疑面板。</li>
     * </ul></p>
     *
     * @param faq 常见问答筛选参数对象（可选字段：{@code question}、{@code category}；{@code status} 会被服务端强制覆写为 {@code "0"}）
     * @return {@link AjaxResult}，成功时 {@code data} 为启用态 {@code List<CmsFaq>}
     */
    @GetMapping("/faqs")
    public AjaxResult getFaqs(CmsFaq faq)
    {
        // 强制锁定状态为 "0"（启用），确保未公开或已下架的问答条目不对外暴露
        faq.setStatus("0");
        return success(portalService.selectFaqList(faq));
    }
}
