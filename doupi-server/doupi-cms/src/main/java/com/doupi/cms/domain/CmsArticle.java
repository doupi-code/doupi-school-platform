package com.doupi.cms.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网公文与资讯实体类，对应数据库表 {@code doupi_cms_article}。
 *
 * <p><b>所属分层</b>：Entity/Domain/DTO/VO（持久化领域实体类）</p>
 * <p><b>所属模块</b>：{@code doupi-cms} 官网内容管理独立模块</p>
 * <p><b>核心职责与功能定位</b>：
 * 承载校园官网高招资讯（{@code updates}）与校园公告（{@code notices}）的结构化内容模型，
 * 涵盖文章标题、类型、栏目分类、摘要、富文本正文、封面图、发布日期、署名作者、发布状态及排序权重等核心属性；
 * 同时复用于管理后台 CRUD 表单入参/出参、列表条件筛选对象以及 Excel 导入导出模型。
 * </p>
 * <p><b>核心依赖组件</b>：
 * <ul>
 *     <li>{@link BaseEntity}：继承 {@code Serializable} 序列化能力与 {@code createBy}、{@code createTime}、
 *     {@code updateBy}、{@code updateTime}、{@code remark}、{@code params} 等公共审计与查询扩展字段（本表映射 {@code create_time}/{@code update_time}）；</li>
 *     <li>{@link Excel}：通过注解声明 Excel 导出列标题及字典值转换表达式（{@code readConverterExp}）；</li>
 *     <li>MyBatis {@code CmsArticleMapper.xml}：通过 {@code CmsArticleResult} 结果集完成表列与实体属性的双向映射；</li>
 *     <li>Spring MVC / Jackson：负责 HTTP JSON 请求反序列化、Query 参数绑定与响应序列化。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与适用场景</b>：
 * 适用于管理后台“官网CMS → 公文资讯”菜单的文章起草、编辑、发布、删除、多条件筛选与表格导出，
 * 并作为公开门户列表查询接口的入参载体。注：表内版本与真实发布时间字段（{@code revision}、{@code version}、
 * {@code published_at}、{@code published_by}）由 {@code PublicCmsMapper.publishArticle} 在写操作事务内维护，未直接映射为本类属性。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方</b>：
 *         <ul>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}：管理后台接口
 *                 {@code GET /cms/article/list}、{@code GET /cms/article/{articleId}}、{@code POST /cms/article}、
 *                 {@code PUT /cms/article}、{@code DELETE /cms/article/{articleIds}}；</li>
 *             <li>{@code com.doupi.cms.controller.CmsPublicController}：公共门户免登录接口
 *                 {@code GET /api/public/v1/cms/articles}（绑定请求参数并读取 {@code kind} 字段）；</li>
 *             <li>{@code com.doupi.cms.service.ICmsPortalService} 及实现类 {@code com.doupi.cms.service.impl.CmsPortalServiceImpl}；</li>
 *             <li>{@code com.doupi.cms.mapper.CmsArticleMapper}。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与持久化映射</b>：
 *         <ul>
 *             <li>{@code doupi-cms/src/main/resources/mapper/cms/CmsArticleMapper.xml}（{@code resultMap="CmsArticleResult"}）；</li>
 *             <li>MySQL 数据表 {@code doupi_cms_article}（主键 {@code article_id}，索引 {@code idx_kind}、{@code idx_status}、{@code idx_article_public}）；</li>
 *             <li>协同访问：{@code PublicCmsMapper.xml} 对同表 {@code doupi_cms_article} 执行公开查询与 {@code publishArticle} 发布版本更新。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class CmsArticle extends BaseEntity
{
    // 显式固定序列化版本号，防止实体结构微调后导致跨节点或缓存反序列化不兼容
    private static final long serialVersionUID = 1L;

    /**
     * 资讯主键 ID。
     * <p>对应数据库列：{@code doupi_cms_article.article_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。</p>
     * <p>说明：新增记录时无需前端传入，MyBatis 通过 {@code useGeneratedKeys="true" keyProperty="articleId"}
     * 自动回填自增主键，供后续 {@code PublicCmsMapper.publishArticle} 同步更新发布版本与时间。</p>
     */
    private Long articleId;

    /**
     * 文章标题。
     * <p>对应数据库列：{@code doupi_cms_article.title}（{@code VARCHAR(255) NOT NULL}）。</p>
     * <p>Excel 导出：列名为「文章标题」。列表查询支持模糊匹配（{@code title like concat('%', #{title}, '%')}）；
     * 更新时仅当非 {@code null} 且非空字符串时写入。</p>
     */
    @Excel(name = "文章标题")
    private String title;

    /**
     * 资讯类型编码。
     * <p>对应数据库列：{@code doupi_cms_article.kind}（{@code VARCHAR(32) NOT NULL DEFAULT 'updates'}，索引 {@code idx_kind}）。</p>
     * <p>字典/枚举取值：
     * <ul>
     *     <li>{@code updates}：高招资讯（公开接口未指定类型时的默认查询值）；</li>
     *     <li>{@code notices}：校园公告。</li>
     * </ul>
     * </p>
     * <p>Excel 导出：列名为「类型」，按 {@code updates=高招资讯,notices=校园公告} 转换展示。</p>
     */
    @Excel(name = "类型", readConverterExp = "updates=高招资讯,notices=校园公告")
    private String kind;

    /**
     * 栏目分类名称。
     * <p>对应数据库列：{@code doupi_cms_article.category}（{@code VARCHAR(64) NOT NULL DEFAULT '校园动态'}）。</p>
     * <p>常见取值示例：招生动态、教学教研、学生活动、重要通知、考务通知等。列表查询时按精确相等过滤。</p>
     * <p>Excel 导出：列名为「栏目分类」。</p>
     */
    @Excel(name = "栏目分类")
    private String category;

    /**
     * 文章摘要提炼。
     * <p>对应数据库列：{@code doupi_cms_article.summary}（{@code VARCHAR(500) DEFAULT ''}）。</p>
     * <p>说明：用于官网资讯列表卡片摘要展示及 SEO 简介预览，避免列表页直接加载大体积富文本正文。</p>
     */
    private String summary;

    /**
     * 富文本正文内容。
     * <p>对应数据库列：{@code doupi_cms_article.content}（{@code LONGTEXT}）。</p>
     * <p>说明：存储文章完整正文（可包含富文本 HTML 片段），对外公开展示前由 {@code PublicCmsService} 经过安全清洗处理。</p>
     */
    private String content;

    /**
     * 封面图片 URL。
     * <p>对应数据库列：{@code doupi_cms_article.cover_url}（{@code VARCHAR(512) DEFAULT ''}）。</p>
     * <p>说明：存储文章封面图的相对路径或完整访问地址，为空时前端可展示默认占位图。</p>
     */
    private String coverUrl;

    /**
     * 展示发布日期字符串（格式：{@code YYYY-MM-DD}）。
     * <p>对应数据库列：{@code doupi_cms_article.published_date}（{@code VARCHAR(20) DEFAULT ''}）。</p>
     * <p>约束与兜底：新增时若为 {@code null}，{@code CmsArticleMapper.xml} 通过 {@code coalesce(#{publishedDate}, date_format(sysdate(), '%Y-%m-%d'))}
     * 自动填充当天日期；发布时由 {@code PublicCmsMapper.publishArticle} 按东八区（{@code +08:00}）转为 UTC 参与 {@code published_at} 计算。</p>
     * <p>Excel 导出：列名为「发布日期」。</p>
     */
    @Excel(name = "发布日期")
    private String publishedDate;

    /**
     * 发布作者或落款署名部门。
     * <p>对应数据库列：{@code doupi_cms_article.author}（{@code VARCHAR(64) DEFAULT '汉外华襄校办'}）。</p>
     * <p>兜底与查询：新增时若为 {@code null}，SQL 通过 {@code coalesce} 自动兜底为「汉外华襄校办」；
     * 列表查询支持模糊匹配（{@code author like concat('%', #{author}, '%')}）。</p>
     * <p>Excel 导出：列名为「作者」。</p>
     */
    @Excel(name = "作者")
    private String author;

    /**
     * 文章发布状态标识。
     * <p>对应数据库列：{@code doupi_cms_article.status}（{@code CHAR(1) DEFAULT '0'}，索引 {@code idx_status}）。</p>
     * <p>字典/枚举取值：
     * <ul>
     *     <li>{@code "0"}：正常发布（对外公开可见需同时满足 {@code published_at <= UTC_TIMESTAMP(3)}）；</li>
     *     <li>{@code "1"}：草稿箱（仅管理后台可见，保存时 {@code published_at} 会被置空）。</li>
     * </ul>
     * </p>
     * <p>兜底与导出：新增为空时 SQL 默认设为 {@code '0'}；Excel 导出列名为「状态」，按 {@code 0=正常,1=草稿} 转换。</p>
     */
    @Excel(name = "状态", readConverterExp = "0=正常,1=草稿")
    private String status;

    /**
     * 排序权重数值。
     * <p>对应数据库列：{@code doupi_cms_article.sort_order}（{@code INT DEFAULT 0}）。</p>
     * <p>排序规则：后台列表按 {@code sort_order desc, article_id desc} 倒序排列，数值越大展示越靠前；
     * 新增为空时 SQL 通过 {@code coalesce(#{sortOrder}, 0)} 兜底为 {@code 0}。</p>
     */
    private Integer sortOrder;

    /**
     * 获取资讯主键 ID。
     *
     * <p><b>业务逻辑</b>：直接返回当前实体持有的 {@code articleId} 主键值。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解（纯实体属性访问器）。</p>
     * <p><b>入参</b>：无。</p>
     * <p><b>异常与边界</b>：不抛出异常；实体新建尚未入库或未显式赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：{@code CmsPortalServiceImpl.insertArticle}、{@code CmsPortalServiceImpl.updateArticle}
     *         （获取主键并传给 {@code PublicCmsMapper.publishArticle}）、Jackson 响应序列化器、MyBatis 更新参数取值；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：作为 {@code CmsArticleMapper.updateArticle} 的 {@code where article_id = #{articleId}}
     *         及 {@code PublicCmsMapper.publishArticle} 的定位键，操作 {@code doupi_cms_article} 表；</li>
     *     <li><b>返回流向</b>：返回给服务层发布流程、Mapper 参数绑定或前端 JSON 响应体。</li>
     * </ul>
     *
     * @return 资讯主键 ID，未入库或未赋值时可能为 {@code null}
     */
    public Long getArticleId() { return articleId; }

    /**
     * 设置资讯主键 ID。
     *
     * <p><b>业务逻辑</b>：将传入的主键值写入当前实体的 {@code articleId} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；允许传入 {@code null}（新增场景下由 MyBatis 插入后回填）。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求体反序列化（{@code PUT /cms/article}）、MyBatis 结果集封装
     *         （{@code CmsArticleMapper.selectArticleList}/{@code selectArticleById}）及自增主键回填（{@code insertArticle}）；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：无直接数据库交互，赋值后服务于后续更新或发布操作 {@code doupi_cms_article}；</li>
     *     <li><b>返回流向</b>：无返回值，状态保存在当前实例中。</li>
     * </ul>
     *
     * @param articleId 资讯主键 ID，对应 {@code doupi_cms_article.article_id}，正整数，可为 {@code null}
     */
    public void setArticleId(Long articleId) { this.articleId = articleId; }

    /**
     * 获取文章标题。
     *
     * <p><b>业务逻辑</b>：返回当前实体的 {@code title} 标题文本。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis SQL 参数解析（{@code selectArticleList}/{@code insertArticle}/{@code updateArticle}）、
     *         Jackson JSON 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.title} 列；</li>
     *     <li><b>返回流向</b>：流向管理后台列表/详情响应、SQL 模糊查询条件或导出单元格。</li>
     * </ul>
     *
     * @return 文章标题字符串，未设置时为 {@code null}
     */
    public String getTitle() { return title; }

    /**
     * 设置文章标题。
     *
     * <p><b>业务逻辑</b>：将传入的文章标题赋值到 {@code title} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；传入 {@code null} 或空串时，查询会忽略标题过滤，更新语句会跳过该列。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 参数绑定（{@code GET /cms/article/list}、{@code POST /cms/article}、{@code PUT /cms/article}）
     *         及 MyBatis 结果集映射；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.title}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param title 文章标题，数据库非空且最大长度 255 字符，筛选或局部更新场景可为 {@code null}
     */
    public void setTitle(String title) { this.title = title; }

    /**
     * 获取资讯类型编码。
     *
     * <p><b>业务逻辑</b>：返回当前实体的 {@code kind} 字段值，用于区分高招资讯与校园公告。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；公开接口 {@code CmsPublicController.getArticles} 在本方法返回 {@code null} 时自动兜底为 {@code "updates"}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：{@code CmsPublicController.getArticles}（{@code GET /api/public/v1/cms/articles}）、
     *         MyBatis SQL 参数解析、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：作为 {@code doupi_cms_article.kind} 过滤条件或持久化列值；</li>
     *     <li><b>返回流向</b>：传递至 {@code PublicCmsService.articles}、Mapper SQL 或管理端响应 JSON。</li>
     * </ul>
     *
     * @return 资讯类型编码（{@code updates} 或 {@code notices}），未赋值时为 {@code null}
     */
    public String getKind() { return kind; }

    /**
     * 设置资讯类型编码。
     *
     * <p><b>业务逻辑</b>：写入文章所属类型标识。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；若传入非法枚举值，公开查询接口 {@code PublicCmsService.articles} 会抛出 422 业务异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求参数/JSON 绑定（{@code CmsPortalController}、{@code CmsPublicController}）及 MyBatis 结果映射；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.kind}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param kind 资讯类型编码，约定取值为 {@code updates}（高招资讯）或 {@code notices}（校园公告）
     */
    public void setKind(String kind) { this.kind = kind; }

    /**
     * 获取栏目分类名称。
     *
     * <p><b>业务逻辑</b>：返回文章归属的栏目分类标签。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 动态 SQL 参数取值、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.category} 列；</li>
     *     <li><b>返回流向</b>：用于后台表格展示、导出文件或 SQL 精确筛选。</li>
     * </ul>
     *
     * @return 栏目分类名称，未赋值时为 {@code null}
     */
    public String getCategory() { return category; }

    /**
     * 设置栏目分类名称。
     *
     * <p><b>业务逻辑</b>：将栏目分类名称写入 {@code category} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时为 {@code null} 则跳过该列更新，传入空字符串会覆盖为空串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 参数绑定（{@code CmsPortalController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.category}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param category 栏目分类名称，数据库最大长度 64 字符（默认「校园动态」）
     */
    public void setCategory(String category) { this.category = category; }

    /**
     * 获取文章摘要提炼文本。
     *
     * <p><b>业务逻辑</b>：返回用于列表预览的文章摘要内容。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未填写时可能返回 {@code null} 或空字符串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 新增/更新参数绑定与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.summary} 列；</li>
     *     <li><b>返回流向</b>：输出至管理后台编辑表单与列表接口响应。</li>
     * </ul>
     *
     * @return 文章摘要字符串，可为 {@code null}
     */
    public String getSummary() { return summary; }

    /**
     * 设置文章摘要提炼文本。
     *
     * <p><b>业务逻辑</b>：保存文章摘要内容至 {@code summary} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；允许为 {@code null}，更新操作中 {@code null} 不修改原值。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求体反序列化（{@code POST/PUT /cms/article}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.summary}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param summary 摘要内容，数据库最大长度 500 字符，可为 {@code null}
     */
    public void setSummary(String summary) { this.summary = summary; }

    /**
     * 获取富文本正文内容。
     *
     * <p><b>业务逻辑</b>：返回文章的完整富文本正文字符串。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；草稿或仅做列表条件查询时可能返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertArticle}/{@code updateArticle} 参数解析与 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.content}（{@code LONGTEXT}）；</li>
     *     <li><b>返回流向</b>：流向管理后台文章详情页富文本编辑器或持久化落库。</li>
     * </ul>
     *
     * @return 富文本正文字符串，未设置时为 {@code null}
     */
    public String getContent() { return content; }

    /**
     * 设置富文本正文内容。
     *
     * <p><b>业务逻辑</b>：将文章正文写入 {@code content} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入 {@code null} 会保留数据库原有正文不变。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC JSON 反序列化（{@code POST/PUT /cms/article}）及 MyBatis 查询结果封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.content}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param content 富文本正文内容，对应数据库 {@code LONGTEXT} 列，可为 {@code null}
     */
    public void setContent(String content) { this.content = content; }

    /**
     * 获取封面图片 URL。
     *
     * <p><b>业务逻辑</b>：返回文章封面图片访问地址。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未配置封面时返回 {@code null} 或空串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 写入参数绑定与 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.cover_url}；</li>
     *     <li><b>返回流向</b>：返回给管理端列表/编辑页展示或写入数据库。</li>
     * </ul>
     *
     * @return 封面图片 URL，未设置时为 {@code null}
     */
    public String getCoverUrl() { return coverUrl; }

    /**
     * 设置封面图片 URL。
     *
     * <p><b>业务逻辑</b>：将封面图片路径写入 {@code coverUrl} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时为 {@code null} 则跳过该列更新。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code CmsPortalController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.cover_url}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param coverUrl 封面图片 URL，数据库最大长度 512 字符，可为 {@code null}
     */
    public void setCoverUrl(String coverUrl) { this.coverUrl = coverUrl; }

    /**
     * 获取文章发布日期字符串。
     *
     * <p><b>业务逻辑</b>：返回格式为 {@code YYYY-MM-DD} 的展示发布日期。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增未填写为 {@code null} 时，数据库插入语句自动填充当前日期。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertArticle}/{@code updateArticle} 参数读取、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.published_date}，并影响 {@code PublicCmsMapper.publishArticle} 的 {@code published_at} 计算；</li>
     *     <li><b>返回流向</b>：输出至管理后台表格/表单、导出文件或持久化 SQL。</li>
     * </ul>
     *
     * @return 发布日期字符串（{@code YYYY-MM-DD}），未设置时为 {@code null}
     */
    public String getPublishedDate() { return publishedDate; }

    /**
     * 设置文章发布日期字符串。
     *
     * <p><b>业务逻辑</b>：将发布日期字符串赋值给 {@code publishedDate} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；若传入非法日期格式，{@code PublicCmsMapper.publishArticle} 中 {@code STR_TO_DATE} 返回 {@code NULL} 并自动回退至 {@code UTC_TIMESTAMP(3)}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/article}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.published_date}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param publishedDate 发布日期字符串，约定格式为 {@code YYYY-MM-DD}，最大长度 20 字符，可为 {@code null}
     */
    public void setPublishedDate(String publishedDate) { this.publishedDate = publishedDate; }

    /**
     * 获取发布作者/署名。
     *
     * <p><b>业务逻辑</b>：返回文章的发布作者或发布部门署名。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增未赋值返回 {@code null} 时，SQL 插入兜底为「汉外华襄校办」。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 动态 SQL 参数读取（模糊搜索与写入）、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.author}；</li>
     *     <li><b>返回流向</b>：流向管理端列表展示、查询条件或导出数据。</li>
     * </ul>
     *
     * @return 发布作者/署名字符串，未设置时为 {@code null}
     */
    public String getAuthor() { return author; }

    /**
     * 设置发布作者/署名。
     *
     * <p><b>业务逻辑</b>：将作者或部门署名写入 {@code author} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；为 {@code null} 时新增走 SQL 默认署名，更新跳过该列。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 参数绑定（{@code CmsPortalController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.author}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param author 发布作者或部门名称，数据库最大长度 64 字符，可为 {@code null}
     */
    public void setAuthor(String author) { this.author = author; }

    /**
     * 获取文章发布状态。
     *
     * <p><b>业务逻辑</b>：返回当前文章的状态编码（正常发布或草稿箱）。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为空时 SQL 自动兜底为 {@code "0"}（正常发布）。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 列表筛选/新增/更新参数取值、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.status}，直接决定 {@code PublicCmsMapper.publishArticle} 是否生成 {@code published_at}；</li>
     *     <li><b>返回流向</b>：输出至管理端状态标签渲染、导出表格或 SQL 条件。</li>
     * </ul>
     *
     * @return 状态编码（{@code "0"}=正常发布，{@code "1"}=草稿箱），未赋值时为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置文章发布状态。
     *
     * <p><b>业务逻辑</b>：更新实体中的发布状态编码。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；传入 {@code null} 时查询忽略状态筛选、更新保持原状态不变。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 参数绑定（{@code CmsPortalController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.status}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param status 状态编码，约定取值 {@code "0"}（正常发布）或 {@code "1"}（草稿箱），可为 {@code null}
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取排序权重数值。
     *
     * <p><b>业务逻辑</b>：返回用于控制文章展示先后顺序的整数权重值。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增未指定为 {@code null} 时，SQL 兜底为 {@code 0}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertArticle}/{@code updateArticle} 参数读取及 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_article.sort_order}（列表查询按降序排列）；</li>
     *     <li><b>返回流向</b>：返回给管理后台编辑表单、列表响应或持久化 SQL。</li>
     * </ul>
     *
     * @return 排序权重整数值（数值越大越靠前），未设置时为 {@code null}
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置排序权重数值。
     *
     * <p><b>业务逻辑</b>：将排序权重写入 {@code sortOrder} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；传入 {@code null} 时新增默认为 {@code 0}，更新跳过该列。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/article}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_article.sort_order}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param sortOrder 排序权重整数，数据库默认值为 {@code 0}，可为 {@code null}
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
