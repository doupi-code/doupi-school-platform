package com.doupi.cms.service;
import com.alibaba.fastjson2.JSON;
import com.doupi.cms.mapper.PublicCmsMapper;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.PublicContent;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * 官网公开内容投影与安全清洗业务服务
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（校园官网与门户内容管理模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 业务逻辑层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 作为全平台匿名公开 CMS 内容的统一只读出口，将“后台草稿/内部配置”与“对外公开视图”彻底隔离，
 * 在服务层强制落实四项安全与一致性防线：
 * <ol>
 *   <li><b>已发布快照门禁：</b>通过 {@link PublicCmsMapper} 仅查询 {@code status='0'}、已到达 UTC 发布时间且页面与区块 {@code revision} 对齐的记录；不存在、草稿态与定时未发布统一返回 404，防止侧信道枚举；</li>
 *   <li><b>严格字段白名单投影：</b>对站点配置（{@link #SITE_KEYS}）、全局布局（{@link #GLOBAL_KEYS}）、区块类型（{@link #TYPES}）与区块 JSON 键（{@link #CONTENT_KEYS}）实施递归白名单裁剪，阻断任何内部字段或私有数据泄露；</li>
 *   <li><b>内容与链接安全清洗：</b>文本经 {@link PublicContent#text(Object)} 剥离 {@code <script>}/{@code <style>} 及 HTML 标签；媒体 URL 经 {@link PublicContent#media(Object)} 锁定仅放行学校公开目录 {@code https://doupi.cloud/public-assets/...}；链接经 {@link #publicLink(Object)} 仅放行站内相对路径及官方 ICP/公安备案地址；</li>
 *   <li><b>协议兼容与精度安全：</b>对外 {@code articleId}/{@code sectionId} 一律序列化为字符串防止前端 BIGINT 精度丢失，UTC 时间按 {@code Asia/Shanghai} 衍生展示日期，并提供 {@link #legacyPage(String)} 适配旧版官网渲染契约。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link PublicCmsMapper}：MyBatis 持久层接口，执行公开白名单 SQL 投影与发布态过滤。</li>
 *   <li>{@link PublicContent}：公共安全清洗工具（纯文本去标签 + 公开媒体路径白名单校验）。</li>
 *   <li>{@code com.alibaba.fastjson2.JSON}：解析库中存储的全局布局与动态区块 JSON 字符串。</li>
 *   <li>{@link ServiceException}：统一携带语义化 HTTP 状态码（404/422/503）的业务异常。</li>
 *   <li>Spring Framework（{@code @Service}、{@code @Transactional(readOnly = true)}）与 JDK {@code java.time}（UTC → {@code Asia/Shanghai} 时区转换）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 统一服务于新版 {@code /api/v1/public/*} 接口（微信小程序、Web、App）、旧版官网公开接口 {@code /api/public/v1/cms/*}、
 * 招生门户公开网关 {@code /api/public/v1/*} 以及小程序免登录配置动作处理器。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.cms.controller.PublicCmsV1Controller}（{@code GET /api/v1/public/site}、{@code /articles}、{@code /articles/{id}}、{@code /pages/{slug}}、{@code /pages}）。</li>
 *       <li>{@code com.doupi.cms.controller.CmsPublicController}（{@code GET /api/public/v1/cms/global/{category}}、{@code /page-render}、{@code /site}、{@code /articles}、{@code /articles/{articleId}}）。</li>
 *       <li>{@code com.doupi.recruit.controller.DoupiSchoolPublicController}（{@code GET /api/public/v1/site}、{@code /articles}、{@code /articles/{kind}/{id}}）。</li>
 *       <li>{@code com.doupi.recruit.handler.impl.ConfigHandler}（微信小程序匿名动作 {@code config.getBasicConfig}、{@code config.summary}、{@code about.summary}）。</li>
 *       <li>单元测试：{@code com.doupi.web.PublicCmsServiceTest}、{@code com.doupi.recruit.service.LegacyPublicProjectionTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>持久层：{@link PublicCmsMapper} → {@code PublicCmsMapper.xml} → MySQL 表 {@code doupi_cms_config}、{@code doupi_cms_global}、{@code doupi_cms_article}、{@code doupi_cms_page}、{@code doupi_cms_section}。</li>
 *       <li>安全清洗工具：{@link PublicContent#text(Object)}、{@link PublicContent#media(Object)}。</li>
 *       <li>JSON 解析：{@code com.alibaba.fastjson2.JSON#parse(String)}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class PublicCmsService {
    /** 允许对外公开的站点基础配置键白名单（与 SQL 层形成双层纵深防御，阻断内部配置或敏感凭据泄露） */
    private static final Set<String> SITE_KEYS=Set.of("site_name","site_name_en","slogan","subtitle","address","hotlines","office_hours","icp","privacy_policy","privacy_version","user_agreement");
    /** 允许在公开页面渲染的动态区块类型白名单（非白名单内的实验性或内部区块会被自动忽略） */
    private static final Set<String> TYPES=Set.of("hero","results","intro","reasons","stories","faculty","campus","news","rich_text","faq");
    /** 动态区块 JSON 内容允许保留的字段名白名单（递归裁剪未知字段及后台内部备注/敏感字段） */
    private static final Set<String> CONTENT_KEYS=Set.of("title","subtitle","text","content","description","summary","name","label","value","question","answer","caption","items","cards","paragraphs","image","imageUrl","coverUrl","url",
            "slogan","kicker","ctaText","noteYear","noteText","desc","n","t","d","from","to","quote","school","tag","statCampus","html","id");
    /** 全局布局（Header / Footer）JSON 允许保留的字段名白名单（覆盖品牌、导航树、行动按钮及备案链接） */
    private static final Set<String> GLOBAL_KEYS=Set.of("brand","nav","cta","name","nameEn","mark","title","desc","slug","path","children","address","admissionsLine","hotlines","icp","icpUrl","policeBeian","policeBeianUrl","copyright","buttonText","kicker","slogan");
    /** 公开内容只读持久化 Mapper（构造器不可变注入） */
    private final PublicCmsMapper mapper;
    /**
     * 构造器注入公开 CMS 内容持久层 Mapper
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（Spring 单构造器自动注入）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring 容器初始化 {@link PublicCmsService} Bean 时调用；单元测试 {@code PublicCmsServiceTest} 直接传入 Mockito Mock 构造。</li>
     *   <li>内部依赖：赋值只读成员 {@link #mapper}。</li>
     *   <li>下游交互：无数据库或外部调用。</li>
     *   <li>返回流向：完成服务实例初始化并供各公开控制器与处理器注入使用。</li>
     * </ul></p>
     *
     * @param mapper 公开内容投影 Mapper 实例（不可为 {@code null}）
     */
    public PublicCmsService(PublicCmsMapper mapper) { this.mapper=mapper; }
    /**
     * 查询允许对外公开的官网站点基础配置（双层白名单过滤 + 纯文本安全清洗）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link PublicCmsMapper#config()} 读取 SQL 白名单筛选后的配置行列表；</li>
     *   <li>在 Java 层二次校验 {@code config_key} 必须属于 {@link #SITE_KEYS}，并对 {@code config_value} 执行 {@link PublicContent#text(Object)} 去除 HTML/脚本标签；</li>
     *   <li>保持查询顺序封装进 {@code {"config": LinkedHashMap}} 结构返回，便于 {@code /api/v1/public/site} 未来扩展同级元字段。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，单次只读查询）。</li>
     *   <li>权限：无权限注解，服务于所有免登录公开站点配置入口。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>即使数据库层或单元测试 mock 返回了非白名单敏感键（如内部密码项），应用层 {@link #SITE_KEYS} 仍会将其彻底过滤；</li>
     *   <li>配置表为空时返回 {@code {"config": {}}}，无空指针风险；底层数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /api/v1/public/site}（{@code PublicCmsV1Controller#site}）、{@code GET /api/public/v1/cms/site}（{@code CmsPublicController#getSite}）、
     *   {@code GET /api/public/v1/site}（{@code DoupiSchoolPublicController#getSite}）、小程序动作 {@code ConfigHandler#handle}、单元测试 {@code PublicCmsServiceTest}。</li>
     *   <li>内部依赖：{@link PublicContent#text(Object)}、白名单集合 {@link #SITE_KEYS}。</li>
     *   <li>下游交互：各公开入口 → {@code PublicCmsService#site} → {@code PublicCmsMapper#config} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：返回 {@code {"config": Map}} 给新版 v1 接口原样输出，或由旧版控制器/小程序处理器解包 {@code "config"} 节点使用。</li>
     * </ul></p>
     *
     * @return 包含单一键 {@code "config"} 的不可变外层 Map，其值为经过白名单过滤与纯文本清洗的站点配置键值映射
     */
    public Map<String,Object> site() {
        // 使用 LinkedHashMap 维持数据库返回顺序，避免响应键顺序漂移
        Map<String,Object> config=new LinkedHashMap<>();
        // 应用层再次按 SITE_KEYS 白名单兜底过滤并对值执行纯文本清洗，避免即使 SQL 变更或测试桩注入敏感键时外泄
        for(var row:mapper.config()) if(SITE_KEYS.contains(row.get("config_key"))) config.put(row.get("config_key").toString(),PublicContent.text(row.get("config_value")));
        return Map.of("config",config);
    }
    /**
     * 游标分页查询已发布的公开资讯/校园公告摘要列表
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>严格校验参数：{@code kind} 仅允许 {@code "updates"} 或 {@code "notices"}，{@code after >= 0}，{@code 1 <= limit <= 50}，不满足则抛出 HTTP 422 {@link ServiceException}；</li>
     *   <li>采用 {@code limit + 1} 探针技巧向 {@link PublicCmsMapper#articles(String, long, int)} 多查 1 条记录，借此判断是否存在下一页（避免额外的 {@code COUNT(*)} 扫描）；</li>
     *   <li>截取前 {@code limit} 条经 {@link #articleView(Map)} 投影为公开安全视图；</li>
     *   <li>若存在更多数据，则取本页最后一条的 {@code articleId}（字符串）作为 {@code nextAfterId}，否则置为 {@code null}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无权限注解，服务于免登录公开资讯列表入口。</li>
     *   <li>参数校验：方法体显式校验 {@code kind}/{@code after}/{@code limit} 范围，非法时抛出 422 {@link ServiceException}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code kind} 为 {@code null} 时 {@code Set.of(...).contains(null)} 会抛出 {@code NullPointerException}（注意：上游控制器均对缺省 {@code kind} 提供了默认值 {@code "updates"}）；</li>
     *   <li>单页上限硬限制为 {@code 50}，防止匿名请求恶意拉取大批量记录导致数据库与带宽压力；</li>
     *   <li>列表结果不包含正文大字段 {@code content}；无匹配数据时返回 {@code items=[]} 且 {@code nextAfterId=null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /api/v1/public/articles}（{@code PublicCmsV1Controller#articles}）、{@code GET /api/public/v1/cms/articles}（{@code CmsPublicController#getArticles}）、
     *   {@code GET /api/public/v1/articles}（{@code DoupiSchoolPublicController#getArticles}）、单元测试 {@code PublicCmsServiceTest#cursorOnlyAppearsWhenAnotherPageExists}。</li>
     *   <li>内部依赖：{@link #articleView(Map)}。</li>
     *   <li>下游交互：各公开入口 → {@code PublicCmsService#articles} → {@code PublicCmsMapper#articles} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回 {@code {"items": List, "nextAfterId": String|null}} 给新版 v1 接口支持上拉游标翻页，或由旧版接口解包 {@code items} 返回。</li>
     * </ul></p>
     *
     * @param kind  资讯栏目分类，仅允许 {@code "updates"}（高招/校园动态）或 {@code "notices"}（通知公告）
     * @param after 主键游标锚点（{@code 0} 表示从最新开始查询，正整数表示查询 {@code article_id < after} 的更早记录），须 {@code >= 0}
     * @param limit 单页条数限制，取值范围 {@code [1, 50]}
     * @return 包含 {@code items}（公开资讯摘要列表）与 {@code nextAfterId}（下一页游标字符串，末页为 {@code null}）的 {@link Map}
     * @throws ServiceException 当 {@code kind}、{@code after} 或 {@code limit} 超出允许范围时抛出（状态码 422）
     */
    public Map<String,Object> articles(String kind,long after,int limit) {
        // 严格限制栏目枚举与单页最大 50 条，防止非法参数或恶意大页拉取拖垮公开读库
        if(!Set.of("updates","notices").contains(kind)||after<0||limit<1||limit>50) throw new ServiceException("资讯查询参数无效",422);
        // 多查 1 条（limit + 1）作为“是否有下一页”探针，避免额外 COUNT 查询且兼容游标翻页
        var rows=mapper.articles(kind,after,limit+1); boolean more=rows.size()>limit;
        var items=rows.stream().limit(limit).map(this::articleView).toList();
        Map<String,Object> out=new LinkedHashMap<>(); out.put("items",items);
        // 仅当确实存在下一页时才输出末尾游标 ID，末页返回 null 通知前端停止加载更多
        out.put("nextAfterId",more?items.get(items.size()-1).get("articleId"):null); return out;
    }
    /**
     * 按主键 ID 查询单篇已生效的公开资讯详情（含安全清洗后的正文）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link PublicCmsMapper#article(long)} 查询满足已发布且到达生效时间的单篇文章；</li>
     *   <li>若查询结果为 {@code null} 或空 Map，统一抛出 HTTP 404 {@link ServiceException}（不区分不存在、草稿或未来定时发布）；</li>
     *   <li>通过 {@link #articleView(Map)} 构造安全公开视图返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：无权限注解，服务于免登录公开资讯详情入口。</li>
     *   <li>参数校验：由上游控制器保证路径变量为合法长整型。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>记录不存在、草稿态或未来定时发布均统一抛出 {@code ServiceException("资讯不存在", 404)}，防止匿名访客通过响应差异枚举未发布草稿 ID。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /api/v1/public/articles/{id}}（{@code PublicCmsV1Controller#article}）、{@code GET /api/public/v1/cms/articles/{articleId}}（{@code CmsPublicController#getArticle}）、
     *   {@code GET /api/public/v1/articles/{kind}/{id}}（{@code DoupiSchoolPublicController#getArticleDetail}）、单元测试 {@code PublicCmsServiceTest}。</li>
     *   <li>内部依赖：{@link #articleView(Map)}。</li>
     *   <li>下游交互：各公开入口 → {@code PublicCmsService#article} → {@code PublicCmsMapper#article} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回单篇资讯详情视图 Map 给前端详情页展示标题、日期、封面与清洗后正文。</li>
     * </ul></p>
     *
     * @param id 资讯主键 ID
     * @return 单篇已发布资讯的安全视图 Map（含 {@code articleId}、{@code title}、{@code kind}、{@code category}、{@code summary}、{@code revision}、{@code publishedAt}、{@code publishedDate}、{@code coverUrl}、{@code content}）
     * @throws ServiceException 当文章不存在、未发布或未到生效时间时抛出（状态码 404）
     */
    public Map<String,Object> article(long id) { var row=mapper.article(id); if(row==null||row.isEmpty()) throw new ServiceException("资讯不存在",404); return articleView(row); }
    /**
     * 将数据库文章行记录投影为公开安全的 JSON 视图结构
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>仅按白名单复制 {@code title}、{@code kind}、{@code category}、{@code summary}、{@code revision} 五个基础字段；</li>
     *   <li>将 {@code article_id} 转为字符串 {@code articleId}（遵循 BIGINT 转字符串规范，防 JS 精度丢失）；</li>
     *   <li>透出 UTC 时间戳 {@code publishedAt}，并在非空时按 {@code Asia/Shanghai} 时区衍生展示日期 {@code publishedDate}（{@code YYYY-MM-DD}）；</li>
     *   <li>使用 {@link PublicContent#media(Object)} 校验并规范化封面地址 {@code coverUrl}（非法或私有路径清洗为空串）；</li>
     *   <li>若输入行包含 {@code content} 键（仅详情查询含此列），经 {@link PublicContent#text(Object)} 剥离脚本/HTML 标签后输出。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（类内私有视图转换辅助方法）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若 {@code published_at} 为 {@code null}，跳过 {@code publishedDate} 计算不抛空指针；若其格式非合法 ISO-8601 UTC 字符串，{@code Instant.parse} 会抛出 {@code DateTimeParseException}；</li>
     *   <li>摘要列表场景下 {@code row} 不含 {@code content} 键，本方法自动省略 {@code content} 字段。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #articles(String, long, int)}、{@link #article(long)}。</li>
     *   <li>内部依赖：{@link PublicContent#media(Object)}、{@link PublicContent#text(Object)}、{@code java.time.Instant#parse}。</li>
     *   <li>下游交互：无直接数据库操作（纯内存字段投影与安全清洗）。</li>
     *   <li>返回流向：作为单条资讯对象组装至列表或详情响应返回给调用端。</li>
     * </ul></p>
     *
     * @param row 数据库查询返回的原始文章字段行 Map
     * @return 经字段白名单裁剪、ID 字符串化、时区转换及安全清洗后的公开资讯视图 Map
     */
    private Map<String,Object> articleView(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>();
        // 显式白名单拷贝基础展示字段，屏蔽库中可能存在的内部审计或操作人列
        for(String key:List.of("title","kind","category","summary","revision")) out.put(key,row.get(key));
        // BIGINT 主键转字符串，避免前端 JSON 解析超过 JS 安全整数上限发生精度截断
        out.put("articleId",String.valueOf(row.get("article_id"))); out.put("publishedAt",row.get("published_at"));
        // 库内统一存储 UTC 时间，展示日期统一转换为 Asia/Shanghai 本地日期
        if(row.get("published_at")!=null) out.put("publishedDate",java.time.Instant.parse(row.get("published_at").toString()).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString());
        // 封面图必须通过公开资产白名单校验（仅放行 /public-assets/），私有上传路径将被清洗为空串
        out.put("coverUrl",PublicContent.media(row.get("cover_url")));
        // 列表查询 SQL 未查 content 列，仅详情查询包含时执行纯文本 XSS 清洗并输出
        if(row.containsKey("content")) out.put("content",PublicContent.text(row.get("content")));
        return out;
    }
    /**
     * 按旧版官网页面渲染器契约返回已发布页面、可见区块及全局 Header/Footer 聚合数据
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在只读事务内调用 {@link #page(String)} 获取经过发布快照校验与白名单清洗的标准页面数据；</li>
     *   <li>将标准字段（{@code slug}/{@code name}）重映射为旧官网前端期望的 {@code pageSlug}/{@code pageName}/{@code seoTitle}/{@code seoDescription}；</li>
     *   <li>遍历区块列表，将每个区块转换为包含 {@code sectionId}、{@code sectionType}、{@code sectionName}、{@code isVisible=1} 以及双键 {@code contentData}/{@code content} 的兼容结构；</li>
     *   <li>在同一只读事务内调用 {@link #global(String)} 拉取并清洗 {@code header} 与 {@code footer}，统一打包为 {@code {page, sections, header, footer}} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional(readOnly = true)}，确保页面主记录、匹配修订版区块及全局 Header/Footer 在同一只读事务快照下读取。</li>
     *   <li>权限：无权限注解，服务于旧版匿名公开页面渲染接口。</li>
     *   <li>参数校验：由内部调用的 {@link #page(String)} 执行 {@code slug} 正则校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>页面不存在/未发布抛出 404 {@link ServiceException}；区块或全局布局 JSON 损坏/超深抛出 503 {@link ServiceException}；</li>
     *   <li>因下游 {@code Map.of(...)} 不接受 {@code null} 值，{@code section} 的 {@code sectionId}/{@code type}/{@code name}/{@code content} 均已在 {@link #page(String)} 中保证非空。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /api/public/v1/cms/page-render}（{@code CmsPublicController#getPageRender}）、单元测试 {@code PublicCmsServiceTest#legacyPagePreservesRendererContractWithoutInternalFields}。</li>
     *   <li>内部依赖：{@link #page(String)}、{@link #global(String)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/page-render} → {@code PublicCmsService#legacyPage} →
     *   {@code PublicCmsMapper#page} / {@code sections} / {@code global} → 数据表 {@code doupi_cms_page}、{@code doupi_cms_section}、{@code doupi_cms_global}。</li>
     *   <li>返回流向：返回聚合数据包给 {@code CmsPublicController} 封装为 {@code AjaxResult}，供旧版官网 React 页面渲染引擎一次性首屏渲染。</li>
     * </ul></p>
     *
     * @param slug 页面路由标识（如 {@code "/"}、{@code "home"}、{@code "/about/introduction"}）
     * @return 兼容旧版前端渲染契约的聚合 Map（含 {@code page}、{@code sections}、{@code header}、{@code footer}）
     * @throws ServiceException 页面不存在或未发布时抛出 404，内容或布局 JSON 异常时抛出 503
     */
    @Transactional(readOnly=true)
    public Map<String,Object> legacyPage(String slug) {
        Map<String,Object> value=page(slug);
        Map<String,Object> page=new LinkedHashMap<>();
        // 还原旧版前端依赖的 pageSlug / pageName 字段名，避免修改存量官网渲染组件
        page.put("pageSlug",value.get("slug")); page.put("pageName",value.get("name"));
        page.put("seoTitle",value.get("seoTitle"));page.put("seoDescription",value.get("seoDescription"));
        List<Map<String,Object>> sections=new ArrayList<>();
        for(Object item:(List<?>)value.get("sections")) {
            Map<?,?> s=(Map<?,?>)item;
            // page() 已过滤仅保留可见区块故固定 isVisible=1；同时保留 contentData 与 content 两套键名兼容新旧组件读取习惯
            sections.add(Map.of("sectionId",s.get("sectionId"),"sectionType",s.get("type"),"sectionName",s.get("name"),"isVisible",1,"contentData",s.get("content"),"content",s.get("content")));
        }
        return Map.of("page",page,"sections",sections,"header",global("header"),"footer",global("footer"));
    }
    /**
     * 查询并安全清洗官网全局布局配置（仅开放 {@code header} 与 {@code footer}）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验 {@code category} 必须为 {@code "header"} 或 {@code "footer"}，拒绝其他内部全局分类并抛 404；</li>
     *   <li>调用 {@link PublicCmsMapper#global(String)} 读取原始 JSON 字符串，若为 {@code null} 或空白则降级返回空 Map {@code {}}；</li>
     *   <li>使用 Fastjson2 解析 JSON 并委托 {@link #cleanGlobal(Object, int)} 执行最大深度 8 层的白名单字段与安全链接递归清洗；</li>
     *   <li>解析或深度校验发生任意运行时异常时，统一转换为 HTTP 503 {@link ServiceException}，不向公网暴露内部错误栈。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：方法自身无 {@code @Transactional}；经由 {@link #legacyPage(String)} 调用时加入上游只读事务。</li>
     *   <li>权限：无权限注解，服务于免登录公开布局与页脚备案查询入口。</li>
     *   <li>参数校验：方法内对 {@code category} 执行白名单校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code category} 不在 {@code ["header", "footer"]} 时抛出 404 {@link ServiceException}（注意：传入 {@code null} 会因 {@code Set.of().contains(null)} 抛出 {@code NullPointerException}，上游路径变量确保非空）；</li>
     *   <li>配置未初始化或空白时返回空 Map {@code {}} 以保证前端降级渲染；</li>
     *   <li>JSON 语法损坏或嵌套深度超过 8 层时捕获 {@code RuntimeException} 并抛出 503 {@code ServiceException("公开布局暂不可用", 503)}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /api/public/v1/cms/global/{category}}（{@code CmsPublicController#getGlobalLayout}）、本类 {@link #legacyPage(String)}。</li>
     *   <li>内部依赖：{@code JSON#parse(String)}、{@link #cleanGlobal(Object, int)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/cms/global/{category}} → {@code PublicCmsService#global} → {@code PublicCmsMapper#global} → 数据表 {@code doupi_cms_global}。</li>
     *   <li>返回流向：返回清洗后的布局结构（Map/List）给官网页眉导航、页脚版权及管理后台备案号组件渲染。</li>
     * </ul></p>
     *
     * @param category 全局布局分类，仅允许 {@code "header"} 或 {@code "footer"}
     * @return 经过白名单字段与链接清洗后的布局对象（配置缺失时返回空 Map {@code {}}）
     * @throws ServiceException 分类不在白名单时抛出 404；JSON 损坏或嵌套超限时抛出 503
     */
    public Object global(String category) {
        // 公开接口严格收口仅允许读取页眉与页脚，禁止匿名读取 seo/floating 等非公开配置分类
        if(!Set.of("header","footer").contains(category)) throw new ServiceException("公开配置不存在",404);
        String json=mapper.global(category); if(json==null||json.isBlank()) return Map.of();
        try { return cleanGlobal(JSON.parse(json),0); } catch(RuntimeException e) { throw new ServiceException("公开布局暂不可用",503); }
    }
    /**
     * 递归清洗全局布局 JSON 树（白名单键裁剪 + 安全链接校验 + 深度与列表上限防护）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>检查递归深度 {@code depth > 8} 时抛出 {@link IllegalArgumentException}，防止恶意深层嵌套导致栈溢出；</li>
     *   <li>若节点为 {@link Map}：仅保留键在 {@link #GLOBAL_KEYS} 中的项；对链接类键（{@code path}、{@code slug}、{@code icpUrl}、{@code policeBeianUrl}）调用 {@link #publicLink(Object)}，其余键递归清洗；</li>
     *   <li>若节点为 {@link List}：最多截断保留前 100 个元素并逐项递归清洗；</li>
     *   <li>其余标量值统一经 {@link PublicContent#text(Object)} 转为纯文本并去除 HTML/脚本标签。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（类内私有递归安全清洗方法）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>嵌套超过 8 层抛 {@link IllegalArgumentException}，由上层 {@link #global(String)} 统一捕获并转为 HTTP 503；</li>
     *   <li>列表硬截断至 100 条以防超大配置拖慢序列化与前端渲染。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #global(String)} 及其自身递归调用。</li>
     *   <li>内部依赖：{@link #GLOBAL_KEYS}、{@link #publicLink(Object)}、{@link PublicContent#text(Object)}。</li>
     *   <li>下游交互：无数据库或外部交互（纯内存树遍历）。</li>
     *   <li>返回流向：返回清洗后的安全对象给 {@link #global(String)} 输出。</li>
     * </ul></p>
     *
     * @param value 当前待清洗的 JSON 节点对象（Map / List / 标量 / null）
     * @param depth 当前递归深度（从 {@code 0} 起算，最大允许 {@code 8}）
     * @return 清洗后的安全对象（Map、List 或纯文本字符串）
     * @throws IllegalArgumentException 当 JSON 嵌套深度超过 8 层时抛出
     */
    private Object cleanGlobal(Object value,int depth) {
        // 限制最大递归深度为 8，防御异常或恶意深层嵌套 JSON 引发 StackOverflowError
        if(depth>8) throw new IllegalArgumentException();
        if(value instanceof Map<?,?> map) {
            Map<String,Object> out=new LinkedHashMap<>();
            // 仅保留 GLOBAL_KEYS 白名单字段；导航/备案链接走严格 URL 白名单校验，其余子节点继续递归清洗
            map.forEach((k,v)-> { if(GLOBAL_KEYS.contains(k)) out.put(k.toString(),Set.of("path","slug","icpUrl","policeBeianUrl").contains(k)?publicLink(v):cleanGlobal(v,depth+1)); });return out;
        }
        // 单层数组上限 100 项，防止异常膨胀的导航配置放大响应体积
        if(value instanceof List<?> list) return list.stream().limit(100).map(v->cleanGlobal(v,depth+1)).toList();
        return PublicContent.text(value);
    }
    /**
     * 校验并过滤公开页面与全局布局中允许的跳转链接（防开放重定向与伪协议注入）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>将入参转为字符串（{@code null} 转为空串 {@code ""}）；</li>
     *   <li>若匹配站内安全相对路径正则 {@code /?[a-zA-Z0-9/_-]{0,150}} 且不以双斜杠 {@code "//"} 开头（阻断协议相对外链跳转），原样放行；</li>
     *   <li>若为工信部 ICP 备案官网（{@code https://beian.miit.gov.cn/}）或全国互联网安全管理服务平台备案查询链接，原样放行；</li>
     *   <li>其余任意外部域名、{@code javascript:} 伪协议或含非法字符的链接均清洗为空字符串 {@code ""}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（类内私有静态安全校验工具方法）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>对 {@code null} 及任意非字符串对象安全兼容，绝不抛出异常；不合规链接统一降级返回 {@code ""}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #cleanGlobal(Object, int)}（处理 {@code path}/{@code slug}/{@code icpUrl}/{@code policeBeianUrl}）、{@link #clean(Object, int)}（处理 {@code to}）。</li>
     *   <li>内部依赖：{@code java.util.Objects#toString(Object, String)}、正则校验。</li>
     *   <li>下游交互：无数据库或外部交互。</li>
     *   <li>返回流向：作为清洗后的安全链接字符串写入全局布局或区块内容响应。</li>
     * </ul></p>
     *
     * @param value 待校验的原始链接值
     * @return 合规的站内路径或官方备案外链；不合规时返回空字符串 {@code ""}
     */
    private static String publicLink(Object value) {
        String s=Objects.toString(value,"");
        // 允许站内相对路径，但必须显式拒绝 "//" 开头以防止协议相对 URL（如 //evil.com）绕过形成开放重定向
        if(s.matches("/?[a-zA-Z0-9/_-]{0,150}") && !s.startsWith("//")) return s;
        // 仅额外放行工信部与公安部官方备案核验外链，阻断任意第三方钓鱼外链与 javascript: 伪协议
        if(s.equals("https://beian.miit.gov.cn/") || s.matches("https://beian\\.mps\\.gov\\.cn/(?:#/query/webSearch\\?code=[0-9]{1,30})?")) return s;
        return "";
    }
    /**
     * 按路由 Slug 查询已发布动态页面元数据及其匹配修订版的有序可见区块（{@code /api/v1} 标准结构）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验 {@code slug} 非空且匹配正则 {@code /?[a-z0-9/-]{0,100}}，非法时直接抛 HTTP 404；</li>
     *   <li>归一化路径：{@code "home"} 与 {@code "index"} 映射为根路径 {@code "/"}，缺少前导斜杠时自动补齐 {@code "/"}；</li>
     *   <li>在只读事务内调用 {@link PublicCmsMapper#page(String)} 查询已发布且 {@code published_revision = revision} 的页面元数据，未命中则抛 HTTP 404；</li>
     *   <li>依据查得的 {@code page_id} 与 {@code published_revision} 调用 {@link PublicCmsMapper#sections(long, int)} 读取同一修订版下的有序可见区块；</li>
     *   <li>逐个过滤不在 {@link #TYPES} 白名单内的区块类型，解析 {@code content_data} JSON 并经 {@link #clean(Object, int)} 递归清洗，将 {@code sectionId} 转为字符串后装入 {@code sections} 列表返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional(readOnly = true)}，保证页面元数据与对应修订版区块在同一只读事务快照下读取，避免并发发布期间出现脏拼装。</li>
     *   <li>权限：无权限注解，服务于所有匿名公开页面读取入口。</li>
     *   <li>参数校验：方法内对 {@code slug} 执行正则白名单校验（阻断路径遍历与非法字符）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code slug} 格式非法、页面不存在、处于草稿态、定时未生效或正在编辑未重新发布时，均统一抛出 404 {@code ServiceException("页面不存在", 404)}；</li>
     *   <li>未知区块类型静默跳过而不中断整页渲染；</li>
     *   <li>若某个区块的 {@code content_data} 为 {@code null}、非合法 JSON 或嵌套超 8 层，捕获 {@code RuntimeException} 并抛出 503 {@code ServiceException("公开页面内容暂不可用", 503)}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /api/v1/public/pages/{slug}}（{@code PublicCmsV1Controller#page}）、{@code GET /api/v1/public/pages?slug=...}（{@code PublicCmsV1Controller#pageBySlug}）、
     *   本类 {@link #legacyPage(String)}、单元测试 {@code PublicCmsServiceTest}。</li>
     *   <li>内部依赖：{@link #TYPES}、{@code JSON#parse(String)}、{@link #clean(Object, int)}。</li>
     *   <li>下游交互：各公开页面接口 → {@code PublicCmsService#page} → {@code PublicCmsMapper#page}（{@code doupi_cms_page}） +
     *   {@code PublicCmsMapper#sections}（{@code doupi_cms_section}）。</li>
     *   <li>返回流向：返回标准页面结构 Map（{@code slug}、{@code name}、{@code seoTitle}、{@code seoDescription}、{@code revision}、{@code publishedAt}、{@code sections}）给 v1 接口或 {@link #legacyPage(String)}。</li>
     * </ul></p>
     *
     * @param slug 页面路由标识（支持 {@code "/"}、{@code "home"}、{@code "index"}、{@code "about"} 或多级路径 {@code "/about/introduction"}，须满足 {@code /?[a-z0-9/-]{0,100}}）
     * @return 包含页面元数据与清洗后有序可见区块列表的 {@link Map}
     * @throws ServiceException 当 {@code slug} 非法或页面未发布/不存在时抛出 404；当区块 JSON 损坏或超深时抛出 503
     */
    @Transactional(readOnly=true)
    public Map<String,Object> page(String slug) {
        // 严格限定 slug 仅允许小写字母、数字、斜杠与连字符且长度不超过 100，阻断路径遍历与非法探测
        if(slug==null||!slug.matches("/?[a-z0-9/-]{0,100}")) throw new ServiceException("页面不存在",404);
        // 统一归一化首页别名并补齐前导斜杠，确保与数据库中 page_slug 规范格式一致
        String path=slug.equals("home")||slug.equals("index")?"/":slug.startsWith("/")?slug:"/"+slug;
        var row=mapper.page(path); if(row==null||row.isEmpty()) throw new ServiceException("页面不存在",404);
        Map<String,Object> out=new LinkedHashMap<>(); out.put("slug",row.get("page_slug"));out.put("name",row.get("page_name"));
        out.put("seoTitle",row.get("seo_title"));out.put("seoDescription",row.get("seo_description"));out.put("revision",row.get("published_revision"));out.put("publishedAt",row.get("published_at"));
        List<Map<String,Object>> sections=new ArrayList<>();
        // 按已发布版本号 published_revision 精确拉取同快照可见区块，防止读取到后台尚未发布的草稿区块
        for(var section:mapper.sections(((Number)row.get("page_id")).longValue(),((Number)row.get("published_revision")).intValue())) {
            // 仅渲染白名单区块类型，跳过未开放或已下线的内部组件类型
            if(!TYPES.contains(section.get("section_type"))) continue;
            // sectionId 转字符串防精度丢失；区块 JSON 损坏、为空或嵌套超限时统一降级为 503 避免泄露内部堆栈
            try { sections.add(Map.of("sectionId",String.valueOf(section.get("section_id")),"type",section.get("section_type"),
                    "name",Objects.toString(section.get("section_name"),""),"content",clean(JSON.parse(section.get("content_data").toString()),0))); }
            catch(RuntimeException e) { throw new ServiceException("公开页面内容暂不可用",503); }
        }
        out.put("sections",sections);return out;
    }
    /**
     * 递归清洗动态区块 {@code content_data} JSON 树（字段白名单 + 媒体/链接校验 + 保留数值与布尔原类型）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若递归深度 {@code depth > 8} 抛出 {@link IllegalArgumentException} 防止栈溢出；</li>
     *   <li>若节点为 {@link Map}：仅保留键在 {@link #CONTENT_KEYS} 白名单内的字段；其中媒体字段（{@code image}、{@code imageUrl}、{@code coverUrl}、{@code url}）
     *   走 {@link PublicContent#media(Object)}，跳转链接字段 {@code to} 走 {@link #publicLink(Object)}，其余字段递归清洗；</li>
     *   <li>若节点为 {@link List}：最多截断保留前 200 项并逐项递归清洗；</li>
     *   <li>若节点为 {@link Number} 或 {@link Boolean}：原样保留强类型（供前端数字统计与布尔开关直接使用）；</li>
     *   <li>其余类型统一经 {@link PublicContent#text(Object)} 转为无标签纯文本。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无（类内私有递归安全清洗方法）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>嵌套超过 8 层抛出 {@link IllegalArgumentException}，由 {@link #page(String)} 统一捕获并转为 HTTP 503；</li>
     *   <li>列表项硬截断至 200 条以防单个区块数据过大导致内存或网络开销失控。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #page(String)} 及其自身递归调用。</li>
     *   <li>内部依赖：{@link #CONTENT_KEYS}、{@link PublicContent#media(Object)}、{@link #publicLink(Object)}、{@link PublicContent#text(Object)}。</li>
     *   <li>下游交互：无数据库或外部交互（纯内存树遍历）。</li>
     *   <li>返回流向：返回清洗后的安全 JSON 对象树挂载到区块的 {@code content} 字段。</li>
     * </ul></p>
     *
     * @param value 当前待清洗的区块 JSON 节点对象
     * @param depth 当前递归深度（从 {@code 0} 起算，最大允许 {@code 8}）
     * @return 清洗后的安全对象（Map、List、Number、Boolean 或纯文本字符串）
     * @throws IllegalArgumentException 当 JSON 嵌套深度超过 8 层时抛出
     */
    private Object clean(Object value,int depth) {
        // 限制最大递归深度为 8，阻断畸形深层嵌套 JSON 消耗调用栈
        if(depth>8) throw new IllegalArgumentException();
        if(value instanceof Map<?,?> map) {
            Map<String,Object> out=new LinkedHashMap<>();
            // 仅保留 CONTENT_KEYS 白名单字段；媒体地址强制校验公开资产目录，跳转目标 "to" 校验公开链接，其余递归清洗
            map.forEach((k,v)-> { if(CONTENT_KEYS.contains(k)) out.put(k.toString(),Set.of("image","imageUrl","coverUrl","url").contains(k)?PublicContent.media(v):"to".equals(k)?publicLink(v):clean(v,depth+1)); }); return out;
        }
        // 单层列表元素上限 200 项，避免单区块数据膨胀拖慢公开接口响应
        if(value instanceof List<?> list) return list.stream().limit(200).map(v->clean(v,depth+1)).toList();
        // 数值与布尔值不存在 XSS 风险且前端渲染依赖其原类型，直接透传
        if(value instanceof Number||value instanceof Boolean) return value;
        return PublicContent.text(value);
    }
}
