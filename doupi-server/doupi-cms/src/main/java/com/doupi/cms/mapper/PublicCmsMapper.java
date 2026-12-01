package com.doupi.cms.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;
/**
 * 官网公开内容投影与发布态快照管理 Mapper 接口
 * <p>
 * 所属模块：{@code doupi-cms}（官网内容管理模块）<br>
 * 所属分层：{@code Mapper}（MyBatis 持久层接口）<br>
 * 核心职责：
 * <ol>
 *     <li>面向免登录公开门户（Web 官网、旧版兼容门户、招生小程序配置网关）提供严格白名单投影与已发布态过滤的只读查询，涵盖站点配置、页头/页脚全局布局、已发布资讯列表/详情、已发布页面元数据及对应修订版区块；</li>
 *     <li>面向管理后台写链路提供内容发布与版本一致性维护语句，包括文章发布时间戳与修订号推进、页面编辑期失效摘除、页面区块修订号对齐及页面正式发布快照切换。</li>
 * </ol>
 * 整体功能定位：将“公开可读视图（只读已发布、版本一致、白名单字段）”与“后台草稿编辑态”在数据库访问层彻底隔离，避免未发布草稿、定时未来发布内容或内部敏感字段泄漏至匿名公开接口。
 * </p>
 * <p>
 * 依赖核心组件与框架：
 * <ul>
 *     <li>MyBatis 框架与参数绑定注解 {@link org.apache.ibatis.annotations.Param}</li>
 *     <li>MyBatis XML 映射文件：{@code doupi-cms/src/main/resources/mapper/cms/PublicCmsMapper.xml}</li>
 *     <li>MySQL UTC 时间函数（{@code UTC_TIMESTAMP(3)}、{@code CONVERT_TZ}、{@code DATE_FORMAT}）保障跨时区发布生效一致性</li>
 * </ul>
 * 业务定位与适用场景：适用于所有匿名公开访问的学校站点基础信息、新闻公告、可视化搭建页面渲染接口，以及后台保存/发布文章与可视化页面时的发布态同步事务。
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>公开读服务：{@code com.doupi.cms.service.PublicCmsService}（调用 {@code config}、{@code global}、{@code articles}、{@code article}、{@code page}、{@code sections}），进而服务以下公开入口：
 *                 <ul>
 *                     <li>{@code com.doupi.cms.controller.PublicCmsV1Controller}（{@code /api/v1/public/site}、{@code /articles}、{@code /articles/{id}}、{@code /pages/{slug}}、{@code /pages}）</li>
 *                     <li>{@code com.doupi.cms.controller.CmsPublicController}（{@code /api/public/v1/cms/global/{category}}、{@code /page-render}、{@code /site}、{@code /articles}、{@code /articles/{articleId}}）</li>
 *                     <li>{@code com.doupi.recruit.controller.DoupiSchoolPublicController}（{@code /api/public/v1/site}、{@code /articles}、{@code /articles/{kind}/{id}}）</li>
 *                     <li>{@code com.doupi.recruit.handler.impl.ConfigHandler}（微信小程序公开动作 {@code config.getBasicConfig}、{@code config.summary}、{@code about.summary}）</li>
 *                 </ul>
 *             </li>
 *             <li>后台文章发布写服务：{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（{@code insertArticle}、{@code updateArticle} 调用 {@code publishArticle}，上游为 {@code CmsPortalController} 的 {@code POST/PUT /cms/article}）</li>
 *             <li>后台页面搭建发布写服务：{@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（{@code insertPage}、{@code updatePage}、{@code insertSection}、{@code updateSection}、{@code deleteSectionById}、{@code batchSaveSections} 调用 {@code invalidatePage}、{@code alignSections}、{@code publishPage}，上游为 {@code CmsPageBuilderController} 的 {@code /cms/builder/pages}、{@code /pages/{pageId}/sections}、{@code /publish/{pageId}}）</li>
 *             <li>单元测试：{@code com.doupi.web.PublicCmsServiceTest}（通过 Mockito 对本接口进行行为打桩）</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>MyBatis XML 映射：{@code PublicCmsMapper.xml}（namespace 为 {@code com.doupi.cms.mapper.PublicCmsMapper}）</li>
 *             <li>MySQL 数据表：{@code doupi_cms_config}、{@code doupi_cms_global}、{@code doupi_cms_article}、{@code doupi_cms_page}、{@code doupi_cms_section}</li>
 *         </ul>
 *     </li>
 * </ul>
 * </p>
 */
public interface PublicCmsMapper {
    /**
     * 查询允许对外公开的官网站点基础配置键值对列表
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="config"} 的查询语句；</li>
     *     <li>在 SQL 层通过固定 {@code IN (...)} 白名单仅筛选 11 个公开站点配置键（{@code site_name}、{@code site_name_en}、{@code slogan}、{@code subtitle}、{@code address}、{@code hotlines}、{@code office_hours}、{@code icp}、{@code privacy_policy}、{@code privacy_version}、{@code user_agreement}）；</li>
     *     <li>仅投影返回 {@code config_key} 与 {@code config_value} 两列，阻断任何内部或敏感配置键从数据库层流出。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}，纯只读查询；</li>
     *     <li>权限校验：Mapper 层无权限注解，服务于免登录公开接口与匿名小程序动作；</li>
     *     <li>参数校验：无入参，不涉及参数校验注解。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>若表中缺少部分配置键或表为空，返回实际存在的子集或空 {@link List}（非 {@code null}）；</li>
     *     <li>上游 {@code PublicCmsService#site()} 会再次按 {@code SITE_KEYS} 白名单过滤并调用 {@code PublicContent.text(...)} 清洗文本，形成 SQL + 应用双层安全防线。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code GET /api/v1/public/site}（{@code PublicCmsV1Controller#site}） → {@code PublicCmsService#site} → {@code PublicCmsMapper#config}</li>
     *             <li>{@code GET /api/public/v1/cms/site}（{@code CmsPublicController#getSite}） → {@code PublicCmsService#site} → {@code PublicCmsMapper#config}</li>
     *             <li>{@code GET /api/public/v1/site}（{@code DoupiSchoolPublicController#getSite}） → {@code PublicCmsService#site} → {@code PublicCmsMapper#config}</li>
     *             <li>小程序动作 {@code config.getBasicConfig}/{@code config.summary}/{@code about.summary}（{@code ConfigHandler#handle}） → {@code PublicCmsService#site} → {@code PublicCmsMapper#config}</li>
     *             <li>单元测试：{@code PublicCmsServiceTest#configAndMediaAreExplicitPublicProjections}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#config}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_config}</li>
     *     <li>返回流向：返回键值对行列表至 {@code PublicCmsService#site}，经文本清洗后组装为 {@code {"config": {...}}} 返回给各公开前端与小程序端</li>
     * </ul>
     * </p>
     *
     * @return 公开站点配置记录列表，每个 {@link Map} 元素包含键 {@code "config_key"} 与 {@code "config_value"}；无数据时返回空列表
     * @throws org.springframework.dao.DataAccessException 当数据库访问异常时抛出；新版接口 {@code PublicCmsV1Controller} 会统一捕获并转为 HTTP 503 响应
     */
    List<Map<String,Object>> config();
    /**
     * 按布局分类查询公开全局布局配置 JSON 原文（仅限页头与页脚）
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="global"} 的查询语句；</li>
     *     <li>在 SQL 条件中同时限定 {@code category = #{category}} 与 {@code category IN ('header', 'footer')} 并加 {@code LIMIT 1}，从数据库层阻断查询除页头/页脚外的其他全局配置分类；</li>
     *     <li>直接返回 {@code config_content} 字符串列。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}；经由 {@code PublicCmsService#legacyPage} 调用时会加入上游 {@code @Transactional(readOnly=true)} 只读事务；</li>
     *     <li>权限校验：Mapper 层无权限注解，供免登录公开布局与页面渲染接口调用；</li>
     *     <li>参数校验：Mapper 层无校验注解；上游 {@code PublicCmsService#global} 会先校验 {@code category} 必须属于 {@code {"header", "footer"}}，否则抛出 HTTP 404 {@code ServiceException}。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当 {@code category} 非 {@code "header"}/{@code "footer"}、为 {@code null} 或数据库未初始化对应记录时，返回 {@code null}；</li>
     *     <li>若数据库存储的 JSON 字符串损坏，Mapper 仍原样返回字符串，由上游 {@code PublicCmsService#global} 解析捕获并转为 HTTP 503 业务异常。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code GET /api/public/v1/cms/global/{category}}（{@code CmsPublicController#getGlobalLayout}） → {@code PublicCmsService#global} → {@code PublicCmsMapper#global}</li>
     *             <li>{@code GET /api/public/v1/cms/page-render}（{@code CmsPublicController#getPageRender}） → {@code PublicCmsService#legacyPage} → {@code PublicCmsService#global}（分别查 {@code "header"} 与 {@code "footer"}） → {@code PublicCmsMapper#global}</li>
     *             <li>单元测试：{@code PublicCmsServiceTest#legacyPagePreservesRendererContractWithoutInternalFields}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#global}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_global}（列 {@code config_content}）</li>
     *     <li>返回流向：返回 JSON 文本至 {@code PublicCmsService#global}，经 Fastjson2 解析及 {@code cleanGlobal} 白名单字段/链接递归清洗后返回给官网渲染层</li>
     * </ul>
     * </p>
     *
     * @param category 全局布局分类标识（MyBatis 参数名 {@code category}），仅允许取值 {@code "header"} 或 {@code "footer"}
     * @return 对应分类的 {@code config_content} JSON 字符串；未命中或分类不在白名单内时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库查询失败时由框架抛出
     */
    String global(@Param("category") String category);
    /**
     * 基于主键游标分页查询已发布的公开资讯/公告摘要列表
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="articles"} 的查询语句；</li>
     *     <li>复用 {@code articleFields} 字段片段，仅查询列表展示所需字段（{@code article_id}、{@code title}、{@code kind}、{@code category}、{@code summary}、{@code cover_url}、{@code revision} 及格式化为 UTC ISO-8601 字符串的 {@code published_at}），刻意不查正文大字段 {@code content} 以降低 IO 开销；</li>
     *     <li>复用 {@code publishedArticle} 过滤条件，仅返回 {@code status='0' AND published_at IS NOT NULL AND published_at <= UTC_TIMESTAMP(3)} 的已生效公开文章（自动隐藏草稿、下架及未来定时发布文章）；</li>
     *     <li>按栏目 {@code kind=#{kind}} 及主键游标 {@code (#{after}=0 OR article_id < #{after})} 过滤，以 {@code ORDER BY article_id DESC LIMIT #{limit}} 输出稳定倒序结果，避免深分页偏移性能退化与插入导致的翻页重复。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}，纯只读查询；</li>
     *     <li>权限校验：Mapper 层无权限注解，服务于免登录公开资讯列表接口；</li>
     *     <li>参数校验：Mapper 层无校验注解；上游 {@code PublicCmsService#articles} 严格校验 {@code kind ∈ {"updates","notices"}}、{@code after >= 0}、{@code 1 <= limit <= 50}，非法时抛出 HTTP 422 {@code ServiceException}。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>{@code after == 0} 表示请求第一页（不施加 {@code article_id < after} 游标上界）；</li>
     *     <li>上游 Service 调用时会传入 {@code limit + 1} 作为本方法的 {@code limit} 参数，通过比较返回行数是否大于原 {@code limit} 来精准判定是否存在下一页并生成 {@code nextAfterId} 游标；</li>
     *     <li>当无已发布资讯或已到达最后一页末尾时，返回空 {@link List}（非 {@code null}）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code GET /api/v1/public/articles}（{@code PublicCmsV1Controller#articles}） → {@code PublicCmsService#articles} → {@code PublicCmsMapper#articles}</li>
     *             <li>{@code GET /api/public/v1/cms/articles}（{@code CmsPublicController#getArticles}） → {@code PublicCmsService#articles} → {@code PublicCmsMapper#articles}</li>
     *             <li>{@code GET /api/public/v1/articles}（{@code DoupiSchoolPublicController#getArticles}） → {@code PublicCmsService#articles} → {@code PublicCmsMapper#articles}</li>
     *             <li>单元测试：{@code PublicCmsServiceTest#cursorOnlyAppearsWhenAnotherPageExists}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#articles}、SQL 片段 {@code articleFields}、SQL 片段 {@code publishedArticle}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_article}</li>
     *     <li>返回流向：返回摘要行列表至 {@code PublicCmsService#articles}，经 {@code articleView} 投影（主键转字符串、UTC 时间转 {@code Asia/Shanghai} 日期、封面链接安全清洗）并封装为 {@code {items, nextAfterId}} 返回前端</li>
     * </ul>
     * </p>
     *
     * @param kind  资讯分类标识（MyBatis 参数名 {@code kind}），上游限定为 {@code "updates"}（校园动态）或 {@code "notices"}（通知公告）
     * @param after 游标锚点文章 ID（MyBatis 参数名 {@code after}）；传 {@code 0} 表示首页查询，传正整数表示查询 {@code article_id < after} 的更早记录
     * @param limit 本次查询最大返回条数（MyBatis 参数名 {@code limit}），正整数；上游通常传入期望页大小 {@code + 1} 以探测下一页
     * @return 按 {@code article_id DESC} 排序的公开资讯摘要行列表，每行 {@link Map} 包含 {@code article_id}、{@code title}、{@code kind}、{@code category}、{@code summary}、{@code cover_url}、{@code revision}、{@code published_at}；无数据时返回空列表
     * @throws org.springframework.dao.DataAccessException 当数据库查询异常或 {@code limit} 非法（如负数）触发 SQL 错误时由框架抛出
     */
    List<Map<String,Object>> articles(@Param("kind") String kind,@Param("after") long after,@Param("limit") int limit);
    /**
     * 按主键 ID 查询单篇已生效的公开资讯/公告完整详情（含正文）
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="article"} 的查询语句；</li>
     *     <li>在 {@code articleFields} 摘要列基础上追加 {@code content} 正文字段；</li>
     *     <li>叠加 {@code publishedArticle} 发布态门槛（{@code status='0' AND published_at IS NOT NULL AND published_at <= UTC_TIMESTAMP(3)}），确保匿名用户无法通过猜测自增 ID 读取草稿、下架或尚未到达发布时间的文章。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}，纯只读查询；</li>
     *     <li>权限校验：Mapper 层无权限注解，服务于免登录公开资讯详情接口；</li>
     *     <li>参数校验：Mapper 层无校验注解；新版接口 {@code PublicCmsV1Controller} 在路径参数类型错误时会捕获 {@code MethodArgumentTypeMismatchException} 返回 HTTP 400。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>记录不存在、处于草稿/停用态、或 {@code published_at} 晚于当前 UTC 时间三种情况在本方法均统一返回 {@code null}，由上游 {@code PublicCmsService#article} 统一抛出 HTTP 404“资讯不存在”，防止侧信道枚举内部草稿 ID；</li>
     *     <li>返回的正文 {@code content} 与封面 {@code cover_url} 为库中原始值，须经上游 {@code PublicCmsService#articleView} 执行 XSS 文本清洗与公开媒体路径校验后才允许输出。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code GET /api/v1/public/articles/{id}}（{@code PublicCmsV1Controller#article}） → {@code PublicCmsService#article} → {@code PublicCmsMapper#article}</li>
     *             <li>{@code GET /api/public/v1/cms/articles/{articleId}}（{@code CmsPublicController#getArticle}） → {@code PublicCmsService#article} → {@code PublicCmsMapper#article}</li>
     *             <li>{@code GET /api/public/v1/articles/{kind}/{id}}（{@code DoupiSchoolPublicController#getArticleDetail}） → {@code PublicCmsService#article} → {@code PublicCmsMapper#article}</li>
     *             <li>单元测试：{@code PublicCmsServiceTest#configAndMediaAreExplicitPublicProjections}、{@code PublicCmsServiceTest#missingDraftAndFuturePublicationHaveSameNotFound}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#article}、SQL 片段 {@code articleFields}、SQL 片段 {@code publishedArticle}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_article}</li>
     *     <li>返回流向：返回单行 {@link Map} 至 {@code PublicCmsService#article}，经存在性校验与 {@code articleView} 安全投影后返回前端文章详情页</li>
     * </ul>
     * </p>
     *
     * @param id 文章主键 ID（MyBatis 参数名 {@code id}，对应列 {@code article_id}）
     * @return 单篇已发布资讯的完整字段 {@link Map}（含 {@code article_id}、{@code title}、{@code kind}、{@code category}、{@code summary}、{@code cover_url}、{@code revision}、{@code published_at}、{@code content}）；不存在或未发布生效时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库查询发生异常时由框架抛出
     */
    Map<String,Object> article(@Param("id") long id);
    /**
     * 根据页面路由标识（slug）查询已发布且版本一致的公开页面元数据
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="page"} 的查询语句；</li>
     *     <li>按 {@code page_slug=#{slug}} 匹配页面，并同时强制满足四项发布快照门禁条件：
     *         <ul>
     *             <li>{@code status='0'}（页面处于启用/发布状态）；</li>
     *             <li>{@code published_at IS NOT NULL AND published_at <= UTC_TIMESTAMP(3)}（已发布且到达生效时间）；</li>
     *             <li>{@code published_revision = revision}（当前主修订号与已发布修订号一致，排除后台已调用 {@link #invalidatePage(long)} 进入编辑中但尚未重新发布的页面）；</li>
     *         </ul>
     *     </li>
     *     <li>投影返回 {@code page_id}、{@code page_slug}、{@code page_name}、{@code seo_title}、{@code seo_description}、{@code published_revision} 及格式化为 UTC ISO-8601 的 {@code published_at}。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}，实际运行于上游 {@code PublicCmsService#page}（及 {@code legacyPage}）开启的 {@code @Transactional(readOnly=true)} 只读事务中，保障页面元数据与后续 {@link #sections(long, int)} 读取同一一致性快照；</li>
     *     <li>权限校验：Mapper 层无权限注解，服务于免登录公开页面渲染接口；</li>
     *     <li>参数校验：Mapper 层无校验注解；上游 {@code PublicCmsService#page} 已先按正则 {@code /?[a-z0-9/-]{0,100}} 校验并把 {@code "home"}/{@code "index"} 规范化为 {@code "/"}、补齐前导斜杠。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>页面不存在、处于草稿态、或正处于编辑未重新发布阶段时均返回 {@code null}，上游统一抛 HTTP 404“页面不存在”；</li>
     *     <li>依赖 {@code doupi_cms_page.page_slug} 唯一性假设；若存在重复匹配会由 MyBatis 抛出 {@code TooManyResultsException}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code GET /api/v1/public/pages/{slug}}（{@code PublicCmsV1Controller#page}） → {@code PublicCmsService#page} → {@code PublicCmsMapper#page}</li>
     *             <li>{@code GET /api/v1/public/pages?slug=...}（{@code PublicCmsV1Controller#pageBySlug}） → {@code PublicCmsService#page} → {@code PublicCmsMapper#page}</li>
     *             <li>{@code GET /api/public/v1/cms/page-render}（{@code CmsPublicController#getPageRender}） → {@code PublicCmsService#legacyPage} → {@code PublicCmsService#page} → {@code PublicCmsMapper#page}</li>
     *             <li>单元测试：{@code PublicCmsServiceTest#missingDraftAndFuturePublicationHaveSameNotFound}、{@code PublicCmsServiceTest#legacyPagePreservesRendererContractWithoutInternalFields}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#page}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_page}</li>
     *     <li>返回流向：返回页面元数据 {@link Map} 至 {@code PublicCmsService#page}，用于提取 {@code page_id} 与 {@code published_revision} 继续调用 {@link #sections(long, int)}，并构成公开页面响应头部字段</li>
     * </ul>
     * </p>
     *
     * @param slug 规范化后的页面路由标识（MyBatis 参数名 {@code slug}，对应列 {@code page_slug}，如 {@code "/"}、{@code "/about/introduction"}）
     * @return 已发布页面元数据 {@link Map}（含 {@code page_id}、{@code page_slug}、{@code page_name}、{@code seo_title}、{@code seo_description}、{@code published_revision}、{@code published_at}）；不存在或未发布生效时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库查询异常或唯一性异常（如 {@code TooManyResultsException} 包装）发生时由框架抛出
     */
    Map<String,Object> page(@Param("slug") String slug);
    /**
     * 按页面 ID 与已发布修订号查询可见的公开页面区块列表
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="sections"} 的查询语句；</li>
     *     <li>按 {@code page_id=#{id} AND revision=#{revision} AND is_visible=1} 精确匹配与已发布页面快照版本号对齐的可见区块，自动屏蔽隐藏区块与未发布的草稿版本区块；</li>
     *     <li>按 {@code ORDER BY sort_order, section_id} 升序返回 {@code section_id}、{@code section_type}、{@code section_name}、{@code content_data}，保证相同排序值下区块渲染顺序确定。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：无独立 {@code @Transactional}，随上游 {@code PublicCmsService#page}（{@code @Transactional(readOnly=true)}）在同一只读事务中执行，配合 {@code revision} 版本号实现页面与区块的快照一致性读取；</li>
     *     <li>权限校验：Mapper 层无权限注解，服务于免登录公开页面渲染接口；</li>
     *     <li>参数校验：Mapper 层无校验注解，入参 {@code id} 与 {@code revision} 均由刚查出的 {@link #page(String)} 结果提取。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当页面尚无可见区块或区块修订号未与页面对齐时，返回空 {@link List}（非 {@code null}）；</li>
     *     <li>上游 {@code PublicCmsService#page} 会过滤掉不在白名单集合 {@code TYPES} 中的区块类型，并对每个区块的 {@code content_data} JSON 做递归白名单/媒体/链接清洗；若 {@code content_data} 为空或非法 JSON 将由上游转为 HTTP 503 异常。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code GET /api/v1/public/pages/{slug}} / {@code GET /api/v1/public/pages?slug=...}（{@code PublicCmsV1Controller#page}/{@code pageBySlug}） → {@code PublicCmsService#page} → {@code PublicCmsMapper#sections}</li>
     *             <li>{@code GET /api/public/v1/cms/page-render}（{@code CmsPublicController#getPageRender}） → {@code PublicCmsService#legacyPage} → {@code PublicCmsService#page} → {@code PublicCmsMapper#sections}</li>
     *             <li>单元测试：{@code PublicCmsServiceTest#legacyPagePreservesRendererContractWithoutInternalFields}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#sections}</li>
     *     <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_section}</li>
     *     <li>返回流向：返回有序区块行列表至 {@code PublicCmsService#page}，清洗后挂载到响应字段 {@code sections}（在 {@code legacyPage} 中进一步映射为兼容旧版渲染器契约的字段名）</li>
     * </ul>
     * </p>
     *
     * @param id       页面主键 ID（MyBatis 参数名 {@code id}，对应列 {@code page_id}）
     * @param revision 已发布的页面修订版本号（MyBatis 参数名 {@code revision}，通常取自 {@link #page(String)} 返回的 {@code published_revision}）
     * @return 有序可见区块列表，每行 {@link Map} 包含 {@code section_id}、{@code section_type}、{@code section_name}、{@code content_data}；无匹配区块时返回空列表
     * @throws org.springframework.dao.DataAccessException 当数据库查询异常时由框架抛出
     */
    List<Map<String,Object>> sections(@Param("id") long id,@Param("revision") int revision);
    /**
     * 同步刷新文章的发布版本、发布人及 UTC 生效发布时间
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="publishArticle"} 的更新语句；</li>
     *     <li>原子递增文章的 {@code revision = revision + 1} 与 {@code version = version + 1}，并记录当前操作人 {@code published_by = #{user}}；</li>
     *     <li>依据文章当前库内 {@code status} 字段计算 {@code published_at}：
     *         <ul>
     *             <li>当 {@code status='0'}（发布态）时：尝试将业务展示日期 {@code published_date}（格式 {@code YYYY-MM-DD}，按东八区 {@code +08:00} 解析）转换为 UTC 时间 {@code +00:00}，并与当前服务器 {@code UTC_TIMESTAMP(3)} 取 {@code GREATEST(...)}；若 {@code published_date} 为空或不可解析，则兜底取 {@code UTC_TIMESTAMP(3)}。此设计既支持立即发布，也支持设定未来日期的定时延迟公开；</li>
     *             <li>当 {@code status!='0'}（草稿/下架态）时：将 {@code published_at} 置为 {@code NULL}，使其立即从公开查询中不可见。</li>
     *         </ul>
     *     </li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法不单独标注 {@code @Transactional}，运行于上游 {@code CmsPortalServiceImpl#insertArticle} 与 {@code updateArticle} 的 {@code @Transactional} 事务内，与主表新增/修改保持同一事务原子性；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPortalController#addArticle}（{@code cms:article:add}）与 {@code editArticle}（{@code cms:article:edit}）校验并记录 {@code @Log} 审计日志；</li>
     *     <li>参数校验：Mapper 层无校验注解，操作人 {@code user} 由上游经 {@code SecurityUtils.getUserId()} 从服务端会话提取。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>若目标 {@code article_id} 不存在，本 {@code void} 更新静默影响 0 行而不抛异常；</li>
     *     <li>注意使用 {@code NULLIF(published_date, '')} 规避空字符串传给 {@code STR_TO_DATE} 产生警告或错误，并依赖 MySQL 时区转换 {@code CONVERT_TZ(..., '+08:00', '+00:00')} 确保数据库保存统一 UTC 时间；</li>
     *     <li>在并发更新场景下，{@code revision+1}/{@code version+1} 为数据库原子自增。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code POST /cms/article}（{@code CmsPortalController#addArticle}） → {@code CmsPortalServiceImpl#insertArticle}（{@code @Transactional}） → {@code PublicCmsMapper#publishArticle}</li>
     *             <li>{@code PUT /cms/article}（{@code CmsPortalController#editArticle}） → {@code CmsPortalServiceImpl#updateArticle}（{@code @Transactional}，仅在主更新 {@code rows > 0} 时调用） → {@code PublicCmsMapper#publishArticle}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#publishArticle}</li>
     *     <li>下游交互：更新 MySQL 表 {@code doupi_cms_article} 的 {@code revision}、{@code version}、{@code published_by}、{@code published_at} 列</li>
     *     <li>返回流向：无返回值（{@code void}）；事务提交后直接决定该文章是否出现在公开接口 {@link #articles(String, long, int)} 与 {@link #article(long)} 的结果中</li>
     * </ul>
     * </p>
     *
     * @param id   目标文章主键 ID（MyBatis 参数名 {@code id}，对应列 {@code article_id}）
     * @param user 执行发布/变更操作的后台用户 ID（MyBatis 参数名 {@code user}，写入 {@code published_by} 列）
     * @throws org.springframework.dao.DataAccessException 当数据库更新异常（如锁等待超时或连接中断）时抛出并触发上游事务回滚
     */
    void publishArticle(@Param("id") long id,@Param("user") long user);
    /**
     * 推进页面修订号并清除当前已发布标记（使页面退回未发布编辑态）
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="invalidatePage"} 的更新语句；</li>
     *     <li>将目标页面 {@code revision = revision + 1}、{@code version = version + 1}，同时将 {@code published_revision} 与 {@code published_at} 均置为 {@code NULL}；</li>
     *     <li>用于在后台修改页面元数据或增删改页面区块前，立即撤销当前公开快照有效性，防止公开接口读取到页面与区块版本错位或半成品内容。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法不单独标注 {@code @Transactional}，由上游 {@code CmsPageBuilderServiceImpl} 各写方法（均标注 {@code @Transactional}）纳入同一事务执行；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPageBuilderController} 对应写接口通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验；</li>
     *     <li>参数校验：Mapper 层无校验注解。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>若 {@code page_id} 不存在，SQL 静默影响 0 行不报错；</li>
     *     <li>当后台仅保存区块草稿（如 {@code batchSaveSections}）而不调用发布接口时，页面会保持 {@code published_revision = NULL} 的待发布态，直到管理员显式执行发布流程（{@link #alignSections(long)} + {@link #publishPage(long, long)}）；</li>
     *     <li>在 {@code updatePage} 且状态为 {@code "0"} 的发布流程中，会先调用本方法推进 {@code revision}，随后依次对齐区块并重新发布。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code PUT /cms/builder/pages}（{@code CmsPageBuilderController#editPage}） → {@code CmsPageBuilderServiceImpl#updatePage}（{@code @Transactional}） → {@code PublicCmsMapper#invalidatePage}</li>
     *             <li>{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}） → {@code CmsPageBuilderServiceImpl#updatePage}（{@code @Transactional}） → {@code PublicCmsMapper#invalidatePage}</li>
     *             <li>{@code PUT /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController#savePageSections}） → {@code CmsPageBuilderServiceImpl#batchSaveSections}（{@code @Transactional}） → {@code PublicCmsMapper#invalidatePage}</li>
     *             <li>服务层单区块变更方法：{@code CmsPageBuilderServiceImpl#insertSection}、{@code updateSection}、{@code deleteSectionById}（均标注 {@code @Transactional}） → {@code PublicCmsMapper#invalidatePage}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#invalidatePage}</li>
     *     <li>下游交互：更新 MySQL 表 {@code doupi_cms_page} 的 {@code revision}、{@code version}、{@code published_revision}、{@code published_at} 列</li>
     *     <li>返回流向：无返回值（{@code void}）；直接使公开查询 {@link #page(String)} 在重新发布前无法命中该页面，配合上游 Redis 缓存驱逐确保一致性</li>
     * </ul>
     * </p>
     *
     * @param id 待失效发布态的页面主键 ID（MyBatis 参数名 {@code id}，对应列 {@code page_id}）
     * @throws org.springframework.dao.DataAccessException 当数据库更新失败或行锁冲突超时时抛出并回滚上游事务
     */
    void invalidatePage(@Param("id") long id);
    /**
     * 将启用态页面正式发布上线（锁定当前修订号为已发布快照并写入 UTC 发布时间）
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="publishPage"} 的更新语句；</li>
     *     <li>在 {@code WHERE page_id=#{id} AND status='0'} 守卫条件下，将 {@code published_revision} 同步为当前最新 {@code revision}，记录当前 UTC 时间 {@code published_at = UTC_TIMESTAMP(3)} 及发布人 {@code published_by = #{user}}；</li>
     *     <li>配合此前已执行的 {@link #alignSections(long)}，使页面及其全部区块在同一修订号下对外原子生效。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法不单独标注 {@code @Transactional}，运行于上游 {@code CmsPageBuilderServiceImpl#insertPage} 与 {@code updatePage} 的 {@code @Transactional} 事务内；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPageBuilderController#addPage}、{@code editPage}、{@code publishPage} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验；</li>
     *     <li>参数校验：Mapper 层无校验注解；操作人 {@code user} 由上游经 {@code SecurityUtils.getUserId()} 从服务端登录态获取。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>SQL 层自带 {@code status='0'} 守卫：即使误调用本方法发布草稿/禁用态页面，也不会误将非 {@code '0'} 状态的页面公开；</li>
     *     <li>当页面不存在或 {@code status != '0'} 时，语句静默更新 0 行而不抛异常；</li>
     *     <li>若更新页面时未先调用 {@link #alignSections(long)}，会导致页面 {@code published_revision} 高于区块 {@code revision} 而使公开查询查不到区块，因此 {@code updatePage} 中严格保证先对齐再发布。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code POST /cms/builder/pages}（{@code CmsPageBuilderController#addPage}） → {@code CmsPageBuilderServiceImpl#insertPage}（{@code @Transactional}，当 {@code "0".equals(page.getStatus())} 时触发） → {@code PublicCmsMapper#publishPage}</li>
     *             <li>{@code PUT /cms/builder/pages}（{@code CmsPageBuilderController#editPage}） → {@code CmsPageBuilderServiceImpl#updatePage}（{@code @Transactional}，当 {@code row > 0 && "0".equals(page.getStatus())} 时触发） → {@code PublicCmsMapper#publishPage}</li>
     *             <li>{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}，强制置 {@code status="0"}） → {@code CmsPageBuilderServiceImpl#updatePage}（{@code @Transactional}） → {@code PublicCmsMapper#publishPage}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#publishPage}</li>
     *     <li>下游交互：更新 MySQL 表 {@code doupi_cms_page} 的 {@code published_revision}、{@code published_at}、{@code published_by} 列</li>
     *     <li>返回流向：无返回值（{@code void}）；事务提交后页面立即满足 {@link #page(String)} 的发布条件并对所有公开门户可见</li>
     * </ul>
     * </p>
     *
     * @param id   待发布的页面主键 ID（MyBatis 参数名 {@code id}，对应列 {@code page_id}）
     * @param user 执行发布的后台管理员用户 ID（MyBatis 参数名 {@code user}，写入 {@code published_by} 列）
     * @throws org.springframework.dao.DataAccessException 当数据库更新失败或锁超时发生时抛出并触发上游事务回滚
     */
    void publishPage(@Param("id") long id,@Param("user") long user);
    /**
     * 将页面下所有区块的修订版本号对齐至页面当前最新修订号
     * <p>
     * 核心执行步骤：
     * <ol>
     *     <li>执行 {@code PublicCmsMapper.xml} 中 {@code id="alignSections"} 的联表更新语句；</li>
     *     <li>通过 {@code doupi_cms_section s JOIN doupi_cms_page p ON p.page_id = s.page_id} 关联目标页面 {@code p.page_id = #{id}}；</li>
     *     <li>将所属全部区块的 {@code s.revision} 批量同步为页面当前 {@code p.revision}，并递增各区块乐观版本号 {@code s.version = s.version + 1}。</li>
     * </ol>
     * 事务与校验说明：
     * <ul>
     *     <li>事务控制：本方法不单独标注 {@code @Transactional}，须与 {@link #invalidatePage(long)}、主表更新及 {@link #publishPage(long, long)} 共同运行在上游 {@code CmsPageBuilderServiceImpl#updatePage} 的同一个 {@code @Transactional} 事务中，保证页面与区块版本切换的原子性；</li>
     *     <li>权限校验：Mapper 层无权限注解，由上游 {@code CmsPageBuilderController#editPage} 与 {@code publishPage} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验；</li>
     *     <li>参数校验：Mapper 层无校验注解。</li>
     * </ul>
     * 边界情况说明：
     * <ul>
     *     <li>当页面尚无任何区块记录或 {@code page_id} 不存在时，{@code JOIN} 匹配 0 行，语句安全返回不报错；</li>
     *     <li>本对齐操作会同时更新可见与隐藏区块的 {@code revision}（公开查询 {@link #sections(long, int)} 会再按 {@code is_visible=1} 过滤），避免后续切换区块可见性时出现版本断层；</li>
     *     <li>在并发编辑同一页面场景下，关联更新会对命中的页面与区块行加行锁，由数据库事务隔离保障一致性。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code PUT /cms/builder/pages}（{@code CmsPageBuilderController#editPage}） → {@code CmsPageBuilderServiceImpl#updatePage}（{@code @Transactional}，当 {@code row > 0 && "0".equals(page.getStatus())} 时在 {@code publishPage} 前执行） → {@code PublicCmsMapper#alignSections}</li>
     *             <li>{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController#publishPage}） → {@code CmsPageBuilderServiceImpl#updatePage}（{@code @Transactional}） → {@code PublicCmsMapper#alignSections}</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：{@code PublicCmsMapper.xml#alignSections}</li>
     *     <li>下游交互：关联读取 MySQL 表 {@code doupi_cms_page} 并批量更新 {@code doupi_cms_section} 的 {@code revision}、{@code version} 列</li>
     *     <li>返回流向：无返回值（{@code void}）；为紧随其后的 {@link #publishPage(long, long)} 做好区块版本准备，确保发布后公开查询 {@link #sections(long, int)} 能完整命中最新区块快照</li>
     * </ul>
     * </p>
     *
     * @param id 需要对齐区块修订号的页面主键 ID（MyBatis 参数名 {@code id}，对应 {@code doupi_cms_page.page_id}）
     * @throws org.springframework.dao.DataAccessException 当数据库联表更新异常或发生死锁/锁超时时抛出并触发上游事务回滚
     */
    void alignSections(@Param("id") long id);
}
