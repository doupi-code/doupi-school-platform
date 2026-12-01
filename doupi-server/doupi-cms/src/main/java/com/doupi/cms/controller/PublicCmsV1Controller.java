package com.doupi.cms.controller;
import com.doupi.cms.service.PublicCmsService;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.exception.ServiceException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
/**
 * 新版公开 CMS 内容接口控制器（遵循 {@code /api/v1} 统一协议规范的免登录只读入口）
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（校园官网与门户内容管理模块）<br>
 * <b>所属分层：</b>{@code Controller}（Spring MVC REST 表现层）<br>
 * <b>路由前缀：</b>{@code /api/v1/public}<br>
 * <b>安全放行：</b>由 {@code SecurityConfig.filterChain} 显式按 {@code HttpMethod.GET} 白名单放行
 * {@code /api/v1/public/site}、{@code /api/v1/public/articles}、{@code /api/v1/public/articles/*}、
 * {@code /api/v1/public/pages}、{@code /api/v1/public/pages/*}，仅开放只读查询，无需登录态。</p>
 *
 * <p><b>核心职责与业务定位：</b>
 * 作为平台新一代标准 {@code /api/v1} 公开内容出口，面向微信小程序（{@code doupi-miniApp}）、Web 门户及后续 App 端，
 * 提供站点基础配置、基于主键游标分页的已发布资讯列表、单篇资讯详情及按 {@code slug} 获取的已发布动态页面数据。
 * 相比旧版 {@link CmsPublicController}，本控制器严格返回 {@link ApiV1Response}（{@code {code, msg, traceId, replayed, data}}），
 * 强制附加 {@code Cache-Control: no-store} 响应头，并在类内提供局部异常处理器确保错误场景下 HTTP 状态码与 {@code ApiV1Response} 契约一致。</p>
 *
 * <p><b>核心依赖组件：</b>
 * <ul>
 *   <li>{@link PublicCmsService}：唯一业务服务依赖，负责公开态数据查询、发布状态/定时发布/版本校验、字段白名单投影及文本/媒体安全清洗。</li>
 *   <li>{@link ApiV1Response}：平台 {@code /api/v1} 统一响应封装（含随机 {@code traceId}）。</li>
 *   <li>{@link ServiceException} / {@link DataAccessException} / {@link MethodArgumentTypeMismatchException}：控制器内局部拦截并映射为标准 HTTP 错误码。</li>
 *   <li>Spring MVC {@link ResponseEntity} / {@link CacheControl}：精确控制 HTTP 状态码与缓存策略。</li>
 * </ul></p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>微信小程序首页 {@code doupi-miniApp/pages/index/index.js}（经 {@code doupi-miniApp/utils/http.js}，
 *       {@code API_BASE_URL = "https://doupi.cloud/api/v1"}）：调用 {@code GET /api/v1/public/site} 与 {@code GET /api/v1/public/articles}（含游标翻页）。</li>
 *       <li>微信小程序预约页 {@code doupi-miniApp/pages/appointment/appointment.js}：调用 {@code GET /api/v1/public/site}。</li>
 *       <li>微信小程序资讯详情页 {@code doupi-miniApp/pages/article-detail/article-detail.js}：调用 {@code GET /api/v1/public/articles/{id}}。</li>
 *       <li>各公开端动态页面渲染方：调用 {@code GET /api/v1/public/pages/{slug}} 或 {@code GET /api/v1/public/pages?slug=...}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>{@link PublicCmsService} → {@code PublicCmsMapper} → MySQL 表
 *       {@code doupi_cms_config}、{@code doupi_cms_article}、{@code doupi_cms_page}、{@code doupi_cms_section}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@RestController
@RequestMapping("/api/v1/public")
public class PublicCmsV1Controller {
    /** 公开 CMS 内容业务服务（通过构造器强制不可变注入，执行所有公开内容的发布态过滤与安全清洗） */
    private final PublicCmsService service;

    /**
     * 构造器注入公开 CMS 业务服务
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（Spring 单构造器自动装配）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器在应用启动阶段初始化 {@link PublicCmsV1Controller} Bean 时调用；单元测试可直接传入 mock 对象构造。</li>
     *   <li>内部依赖：赋值只读成员 {@link #service}。</li>
     *   <li>下游交互：无直接数据库或外部接口调用。</li>
     *   <li>返回流向：构造完成控制器实例并注册至 Spring MVC 请求映射表。</li>
     * </ul></p>
     *
     * @param service 公开 CMS 内容服务实例（不可为 {@code null}）
     */
    public PublicCmsV1Controller(PublicCmsService service) { this.service=service; }

    /**
     * 获取站点公开基础配置（{@code /api/v1} 标准结构）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>调用 {@link PublicCmsService#site()} 查询公开白名单键（{@code SITE_KEYS}）内的站点配置并执行纯文本清洗。</li>
     *   <li>调用 {@link #ok(Object)} 封装为 HTTP 200、{@code Cache-Control: no-store} 的 {@link ApiV1Response}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 对 {@code GET /api/v1/public/site} 匿名放行。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>配置表无匹配白名单记录时返回 {@code data={"config": {}}}。</li>
     *   <li>数据库故障抛出 {@link DataAccessException} 时，由本类 {@link #unavailable()} 统一降级为 HTTP 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-miniApp/pages/index/index.js}、{@code doupi-miniApp/pages/appointment/appointment.js}。</li>
     *   <li>内部依赖：{@link PublicCmsService#site()}、{@link #ok(Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/site} → {@code PublicCmsService.site} →
     *   {@code PublicCmsMapper.config} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data.config} 供小程序展示学校名称、地址、热线、办公时间与隐私政策。</li>
     * </ul></p>
     *
     * @return HTTP 200 响应实体，{@code body.data} 为 {@code {"config": Map<String, Object>}}
     */
    @GetMapping("/site") public ResponseEntity<ApiV1Response> site() { return ok(service.site()); }

    /**
     * 游标分页查询已发布的公开资讯/校园公告列表
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收查询参数 {@code kind}（默认 {@code "updates"}）、游标 {@code afterId}（默认 {@code 0} 表示从最新开始）、条数 {@code limit}（默认 {@code 20}）。</li>
     *   <li>委托 {@link PublicCmsService#articles(String, long, int)} 执行参数合法性检查，并采用 {@code limit + 1} 探针查询判断是否存在下一页，
     *   仅返回状态正常且已到 UTC 发布时间的资讯摘要列表及下一页游标 {@code nextAfterId}。</li>
     *   <li>调用 {@link #ok(Object)} 包装为标准 {@link ApiV1Response}（禁用缓存）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 对 {@code GET /api/v1/public/articles} 匿名放行。</li>
     *   <li>参数校验：无 {@code @Validated}；类型错误由 {@link #invalid()} 返回 HTTP 400，取值范围由 {@code PublicCmsService.articles} 校验并返回 HTTP 422。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code kind} 仅允许 {@code "updates"} 或 {@code "notices"}；{@code afterId < 0} 或 {@code limit < 1} 或 {@code limit > 50} 时，
     *   下游抛出 {@code ServiceException("资讯查询参数无效", 422)}，由本类 {@link #problem(ServiceException)} 映射为 HTTP 422。</li>
     *   <li>{@code afterId} 或 {@code limit} 传入非数字时，由本类 {@link #invalid()} 映射为 HTTP 400。</li>
     *   <li>无更多数据时 {@code nextAfterId} 为 {@code null}；列表项中的 {@code articleId} 已序列化为字符串以防前端精度丢失。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-miniApp/pages/index/index.js}（首屏传 {@code limit=10}，上拉触底携带 {@code afterId} 续页）。</li>
     *   <li>内部依赖：{@link PublicCmsService#articles(String, long, int)}、{@link #ok(Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/articles} → {@code PublicCmsService.articles} →
     *   {@code PublicCmsMapper.articles} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data.items} 追加到小程序列表，{@code data.nextAfterId} 作为下一次翻页游标。</li>
     * </ul></p>
     *
     * @param kind    资讯类型，允许 {@code "updates"}（高招资讯）或 {@code "notices"}（校园公告），默认 {@code "updates"}
     * @param afterId 游标主键 ID（查询 {@code article_id < afterId} 的更早记录），{@code 0} 表示首页从最新开始，须 {@code >= 0}
     * @param limit   单页返回条数，取值范围 {@code 1..50}，默认 {@code 20}
     * @return HTTP 200 响应实体，{@code body.data} 包含 {@code items}（资讯列表）与 {@code nextAfterId}（下一页游标，末页为 {@code null}）
     */
    // 默认 kind="updates"、afterId=0（首屏最新）、limit=20（兼顾移动端首屏体积与后端 50 条硬上限）
    @GetMapping("/articles") public ResponseEntity<ApiV1Response> articles(@RequestParam(defaultValue="updates") String kind,@RequestParam(defaultValue="0") long afterId,@RequestParam(defaultValue="20") int limit) { return ok(service.articles(kind,afterId,limit)); }

    /**
     * 获取单篇已发布公开资讯详情
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>从路径变量解析文章主键 {@code id}（原始类型 {@code long}）。</li>
     *   <li>调用 {@link PublicCmsService#article(long)} 仅查询已发布且生效的记录，并返回含正文 {@code content} 与安全封面 {@code coverUrl} 的视图对象。</li>
     *   <li>调用 {@link #ok(Object)} 返回 HTTP 200 与 {@link ApiV1Response}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 对 {@code GET /api/v1/public/articles/*} 匿名放行。</li>
     *   <li>参数校验：路径参数非长整型时触发 {@link MethodArgumentTypeMismatchException}，由 {@link #invalid()} 返回 HTTP 400。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>记录不存在、草稿状态或未到发布时间时，下游抛出 {@code ServiceException("资讯不存在", 404)}，由 {@link #problem(ServiceException)} 返回 HTTP 404。</li>
     *   <li>数据库访问异常时由 {@link #unavailable()} 返回 HTTP 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code doupi-miniApp/pages/article-detail/article-detail.js}。</li>
     *   <li>内部依赖：{@link PublicCmsService#article(long)}、{@link #ok(Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/articles/{id}} → {@code PublicCmsService.article} →
     *   {@code PublicCmsMapper.article} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 供小程序资讯详情页渲染标题、发布日期、封面与正文内容。</li>
     * </ul></p>
     *
     * @param id 资讯主键 ID（必填路径变量，长整型）
     * @return HTTP 200 响应实体，{@code body.data} 为单篇已发布资讯详情 Map
     */
    @GetMapping("/articles/{id}") public ResponseEntity<ApiV1Response> article(@PathVariable long id) { return ok(service.article(id)); }

    /**
     * 按路径变量 {@code slug} 获取已发布动态页面数据（适用于单段路由别名）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收单段路径变量 {@code slug}（如 {@code home}、{@code index}、{@code about}）。</li>
     *   <li>调用 {@link PublicCmsService#page(String)} 在只读事务内校验 {@code slug}、归一化路径，读取已发布页面元信息与对应发布版本的可见区块，
     *   并对每个区块的 JSON 内容执行字段白名单与媒体/链接安全清洗。</li>
     *   <li>调用 {@link #ok(Object)} 返回 HTTP 200 与 {@link ApiV1Response}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：控制器无注解，下游 {@code PublicCmsService.page} 标注 {@code @Transactional(readOnly = true)}，确保页面主记录与区块版本读取一致。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 对 {@code GET /api/v1/public/pages/*} 匿名放行。</li>
     *   <li>参数校验：由下游正则 {@code /?[a-z0-9/-]{0,100}} 校验 {@code slug} 格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>由于路径变量不匹配包含斜杠的多级路径，若页面 {@code slug} 含多段斜杠（如 {@code /campus/intro}）应改用 {@link #pageBySlug(String)}。</li>
     *   <li>{@code slug} 非法、页面不存在、未发布或已失效（{@code published_revision != revision}）时抛出 404 {@code ServiceException}，由 {@link #problem(ServiceException)} 返回 HTTP 404。</li>
     *   <li>区块 JSON 解析异常或嵌套深度超过 8 层时抛出 503 {@code ServiceException}，返回 HTTP 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：各公开端（小程序/Web/App）通过 RESTful 路径拉取单段 slug 页面配置。</li>
     *   <li>内部依赖：{@link PublicCmsService#page(String)}、{@link #ok(Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/pages/{slug}} → {@code PublicCmsService.page} →
     *   {@code PublicCmsMapper.page} / {@code PublicCmsMapper.sections} → 数据表 {@code doupi_cms_page}、{@code doupi_cms_section}。</li>
     *   <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 包含 {@code slug}、{@code name}、{@code seoTitle}、{@code seoDescription}、{@code revision}、{@code publishedAt}、{@code sections}。</li>
     * </ul></p>
     *
     * @param slug 单段页面别名（如 {@code "home"}、{@code "index"}、{@code "about"}）
     * @return HTTP 200 响应实体，{@code body.data} 为已发布页面元数据及已排序可见区块列表
     */
    @GetMapping("/pages/{slug}") public ResponseEntity<ApiV1Response> page(@PathVariable String slug) { return ok(service.page(slug)); }

    /**
     * 按查询参数 {@code slug} 获取已发布动态页面数据（支持根路径 {@code "/"} 与多级路径 slug）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>接收必填查询参数 {@code slug}，避免 URL 路径变量无法直接携带斜杠（{@code /}）的路由匹配限制。</li>
     *   <li>复用 {@link PublicCmsService#page(String)} 查询已发布页面与匹配版本区块并完成安全清洗。</li>
     *   <li>调用 {@link #ok(Object)} 返回 HTTP 200 与 {@link ApiV1Response}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：控制器无注解，下游 {@code PublicCmsService.page} 标注 {@code @Transactional(readOnly = true)}。</li>
     *   <li>权限：无 {@code @PreAuthorize}，由 {@code SecurityConfig} 对 {@code GET /api/v1/public/pages} 匿名放行。</li>
     *   <li>参数校验：{@code @RequestParam String slug} 默认必填，缺省时 Spring 抛出 {@code MissingServletRequestParameterException}；格式校验由下游服务完成。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>支持传入 {@code "/"}、{@code "/about"} 或多级路径如 {@code "/admissions/guide"}；{@code "home"}/{@code "index"} 会自动映射为 {@code "/"}。</li>
     *   <li>非法 {@code slug} 或未发布页面抛出 404 {@code ServiceException}，由 {@link #problem(ServiceException)} 转为 HTTP 404；区块内容异常转为 HTTP 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：需要传递根路径 {@code "/"} 或带斜杠多级路由的公开页面消费者。</li>
     *   <li>内部依赖：{@link PublicCmsService#page(String)}、{@link #ok(Object)}。</li>
     *   <li>下游交互：{@code GET /api/v1/public/pages?slug=...} → {@code PublicCmsService.page} →
     *   {@code PublicCmsMapper.page} / {@code PublicCmsMapper.sections} → 数据表 {@code doupi_cms_page}、{@code doupi_cms_section}。</li>
     *   <li>返回流向：返回 {@code ResponseEntity<ApiV1Response>}，{@code data} 驱动客户端动态页面区块渲染与 SEO 信息注入。</li>
     * </ul></p>
     *
     * @param slug 页面路由路径（必填查询参数，须符合 {@code /?[a-z0-9/-]{0,100}}）
     * @return HTTP 200 响应实体，{@code body.data} 为已发布页面元数据及已排序可见区块列表
     */
    // 与 /pages/{slug} 并存：因为 Spring MVC 路径变量不支持包含 "/" 的根路径或多级 slug，故提供 Query 参数入口
    @GetMapping("/pages") public ResponseEntity<ApiV1Response> pageBySlug(@RequestParam String slug) { return ok(service.page(slug)); }

    /**
     * 局部业务异常处理器：将 {@link ServiceException} 转换为 {@code /api/v1} 标准错误响应与对应 HTTP 状态码
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>读取 {@code e.getCode()} 作为 HTTP 状态码及业务错误码；当异常未显式指定 code（为 {@code null}）时默认兜底为 {@code 422}（不可处理实体）。</li>
     *   <li>设置 {@code Cache-Control: no-store} 防止错误响应被中间层或客户端缓存。</li>
     *   <li>构造 {@code ApiV1Response.of(status, e.getMessage(), null)} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务、无权限校验、无参数校验（Spring MVC 控制器级 {@code @ExceptionHandler}，优先级高于 {@code GlobalExceptionHandler}）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>保证即便 {@code e.getCode()} 为空也不会抛出拆箱空指针，而是稳定降级为 HTTP 422。</li>
     *   <li>同时作为 {@link #unavailable()} 与 {@link #invalid()} 的统一错误响应构造入口。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 异常分发机制（拦截本控制器内 {@link #site()}、{@link #articles}、{@link #article}、{@link #page}、{@link #pageBySlug} 抛出的 {@link ServiceException}）及本类 {@link #unavailable()}、{@link #invalid()}。</li>
     *   <li>内部依赖：{@link ApiV1Response#of(int, String, Object)}、{@link CacheControl#noStore()}。</li>
     *   <li>下游交互：无数据库或外部服务交互。</li>
     *   <li>返回流向：直接作为 HTTP 错误响应体输出给调用方（小程序 {@code utils/http.js} 会据此构造带 {@code status/errCode/traceId} 的错误对象）。</li>
     * </ul></p>
     *
     * @param e 业务层或本控制器抛出的 {@link ServiceException}（常见 code：400/404/422/503）
     * @return 对应 HTTP 状态码的 {@code ResponseEntity<ApiV1Response>}（{@code data} 为 {@code null}）
     */
    // e.getCode() 为空时兜底 HTTP 422；强制 no-store 避免 404/503 等瞬态或业务错误被代理缓存
    @ExceptionHandler(ServiceException.class) public ResponseEntity<ApiV1Response> problem(ServiceException e) { int status=e.getCode()==null?422:e.getCode(); return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ApiV1Response.of(status,e.getMessage(),null)); }

    /**
     * 局部数据访问异常处理器：将数据库/持久化层 {@link DataAccessException} 脱敏降级为 HTTP 503
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>拦截本控制器调用链路中抛出的所有 Spring {@link DataAccessException}（如数据库连接超时、SQL 语法或表异常）。</li>
     *   <li>屏蔽底层数据库错误信息，构造固定提示 {@code "公开内容暂不可用"} 与状态码 {@code 503} 的 {@link ServiceException} 委托给 {@link #problem(ServiceException)}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务、无权限校验、无参数校验（控制器级 {@code @ExceptionHandler}）。</p>
     *
     * <p><b>边界与异常处理：</b>面向匿名公网入口，绝不向外部暴露表名、SQL 语句或堆栈信息，统一以 503 Service Unavailable 告知调用方可重试。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 异常分发机制（当下游 {@code PublicCmsMapper} 抛出 {@link DataAccessException} 时触发）。</li>
     *   <li>内部依赖：{@link #problem(ServiceException)}。</li>
     *   <li>下游交互：无数据库或外部服务交互。</li>
     *   <li>返回流向：输出 HTTP 503 与 {@code ApiV1Response(code=503, msg="公开内容暂不可用", data=null)} 给客户端。</li>
     * </ul></p>
     *
     * @return HTTP 503 响应实体，统一脱敏提示“公开内容暂不可用”
     */
    // 公开接口禁止泄露数据库细节，所有 DataAccessException 统一脱敏为 503 服务暂不可用
    @ExceptionHandler(DataAccessException.class) public ResponseEntity<ApiV1Response> unavailable() { return problem(new ServiceException("公开内容暂不可用",503)); }

    /**
     * 局部参数类型错误处理器：将 {@link MethodArgumentTypeMismatchException} 转换为 HTTP 400
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>拦截路径变量或查询参数类型转换失败异常（例如 {@code /articles/abc}、{@code afterId=foo}、{@code limit=bar}）。</li>
     *   <li>构造固定提示 {@code "查询参数无效"} 与状态码 {@code 400} 的 {@link ServiceException}，委托给 {@link #problem(ServiceException)} 输出标准 {@link ApiV1Response}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务、无权限校验、无参数校验（控制器级 {@code @ExceptionHandler}）。</p>
     *
     * <p><b>边界与异常处理：</b>避免直接回显外部恶意输入的原始参数值或 Java 内部类名，统一返回简洁的 HTTP 400 提示。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定阶段（本控制器各端点发生类型不匹配时触发）。</li>
     *   <li>内部依赖：{@link #problem(ServiceException)}。</li>
     *   <li>下游交互：无数据库或外部服务交互。</li>
     *   <li>返回流向：输出 HTTP 400 与 {@code ApiV1Response(code=400, msg="查询参数无效", data=null)} 给客户端。</li>
     * </ul></p>
     *
     * @return HTTP 400 响应实体，统一提示“查询参数无效”
     */
    // 避免回显 Java 内部类型名或未经清洗的外部入参，统一降级为 HTTP 400 参数无效
    @ExceptionHandler(MethodArgumentTypeMismatchException.class) public ResponseEntity<ApiV1Response> invalid() { return problem(new ServiceException("查询参数无效",400)); }

    /**
     * 构造标准成功的 {@code /api/v1} HTTP 200 响应（强制禁用缓存）
     *
     * <p><b>核心业务步骤：</b>
     * <ol>
     *   <li>使用 {@link ResponseEntity#ok()} 设置 HTTP 200 状态码。</li>
     *   <li>附加 {@code Cache-Control: no-store} 响应头，防止浏览器、CDN 或客户端缓存刚撤回/更新的公开公告与页面。</li>
     *   <li>通过 {@link ApiV1Response#of(int, String, Object)} 封装 {@code code=0}、{@code msg="ok"}、随机 {@code traceId}、{@code replayed=false} 及业务 {@code data}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务、无权限校验、无参数校验（类内私有响应装配辅助方法）。</p>
     *
     * <p><b>边界与异常处理：</b>{@code data} 允许为任意可 JSON 序列化的对象（包括 Map、List 或 {@code null}）；无显式异常抛出。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #site()}、{@link #articles(String, long, int)}、{@link #article(long)}、{@link #page(String)}、{@link #pageBySlug(String)}。</li>
     *   <li>内部依赖：{@link ResponseEntity#ok()}、{@link CacheControl#noStore()}、{@link ApiV1Response#of(int, String, Object)}。</li>
     *   <li>下游交互：无数据库或外部服务交互。</li>
     *   <li>返回流向：作为各公开 GET 接口的统一返回值，经 Jackson 序列化后输出给调用端。</li>
     * </ul></p>
     *
     * @param data 业务数据载荷（如站点配置 Map、分页结果 Map、资讯详情 Map 或页面渲染 Map）
     * @return HTTP 200 且带 {@code Cache-Control: no-store} 头的 {@code ResponseEntity<ApiV1Response>}
     */
    // 统一 code=0 表示 /api/v1 成功，强制 no-store 确保公告/页面撤回或发布后各端立即获取最新数据
    private ResponseEntity<ApiV1Response> ok(Object data) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiV1Response.of(0,"ok",data)); }
}
