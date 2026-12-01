package com.doupi.web;
import com.doupi.cms.mapper.PublicCmsMapper;
import com.doupi.cms.service.PublicCmsService;
import com.doupi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/**
 * 官网公开内容投影服务（{@link PublicCmsService}）安全隔离与契约回归单元测试
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（测试源集 {@code src/test/java}，跨模块验证 {@code doupi-cms} 公开投影业务服务）<br>
 * <b>所属分层：</b>{@code 单元测试}（基于 JUnit 5 + Mockito 纯内存打桩测试，不依赖数据库与 Spring 容器）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 针对免登录公开 CMS 读取链路中的四项核心安全边界与兼容契约进行快速回归校验：
 * <ol>
 *   <li><b>显式公开投影与 XSS/路径清洗：</b>验证站点配置键白名单过滤、{@code articleId} BIGINT 字符串化、正文 {@code <script>} 与 HTML 标签剥离以及私有 {@code /profile/} 附件路径拦截；</li>
 *   <li><b>防枚举统一 404 语义：</b>验证不存在、未发布草稿或未来定时发布场景在 {@code article}/{@code page} 接口中均统一返回 HTTP 404 {@link ServiceException}；</li>
 *   <li><b>游标翻页探针精确性：</b>验证 {@code limit + 1} 探针策略仅在确实存在下一页时才输出 {@code nextAfterId}，末页输出 {@code null}；</li>
 *   <li><b>旧版渲染器契约兼容与字段裁剪：</b>验证 {@link PublicCmsService#legacyPage(String)} 保留旧版官网组件所需字段（{@code page}、{@code sectionType} 等），同时彻底剔除区块 JSON 中未入白名单的内部敏感字段。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>被测业务服务：{@link PublicCmsService}（位于 {@code doupi-cms} 模块）；</li>
 *   <li>持久层桩对象：{@link PublicCmsMapper}（通过 Mockito {@code mock(...)} 模拟数据库返回值）；</li>
 *   <li>业务异常：{@link ServiceException}（断言统一错误码 {@code 404}）；</li>
 *   <li>测试框架：JUnit 5（{@link Test}、{@code Assertions}）与 Mockito（{@code mock}、{@code when}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 适用于修改 {@link PublicCmsService} 白名单集合、{@code PublicContent} 安全清洗规则、游标分页逻辑或旧版页面渲染适配结构时执行秒级本地校验，防止安全防线回退或破坏官网渲染契约。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / IDE JUnit 5 测试运行器自动调度执行本类中的 4 个 {@code @Test} 方法；无任何生产代码引用本类。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>直接实例化被测对象：{@link PublicCmsService}（内部间接依赖 {@code PublicContent} 静态清洗工具与 Fastjson2）；</li>
 *       <li>Mock 接口：{@link PublicCmsMapper}（隔离真实 MySQL 表 {@code doupi_cms_config}、{@code doupi_cms_article}、{@code doupi_cms_page}、{@code doupi_cms_section}、{@code doupi_cms_global}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class PublicCmsServiceTest {
    /**
     * 验证站点配置与文章详情严格执行公开白名单投影、ID 字符串化及内容/封面安全清洗
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>构造 {@link PublicCmsMapper} Mock，令 {@code config()} 同时返回白名单键 {@code site_name} 与非白名单敏感键 {@code internal_password}（值为 {@code "hidden"}），调用 {@link PublicCmsService#site()} 并断言结果不包含 {@code "hidden"}；</li>
     *   <li>令 {@code article(1)} 返回包含长整型 {@code article_id=1L}、含恶意 {@code <script>} 标签的 {@code content} 及私有上传目录 {@code cover_url="/profile/private.docx"} 的数据行；</li>
     *   <li>调用 {@link PublicCmsService#article(long)}，断言 {@code articleId} 转为字符串 {@code "1"}、正文仅剩纯文本 {@code "正文"}、非公开目录封面被清洗为空串 {@code ""}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，纯内存 Mock 测试）；</li>
     *   <li>权限：无权限校验注解（测试匿名公开接口投影防线）；</li>
     *   <li>参数校验：无方法入参，不涉及参数校验注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>特意使用 {@code new HashMap<>(Map.of(...))} 包裹单篇文章夹具，模拟 MyBatis 可变结果 Map 场景；</li>
     *   <li>验证即使 SQL 层意外返回敏感配置键或私有 {@code /profile/} 附件路径，服务层白名单仍能完成二次兜底清洗，不会抛出异常也不会透传敏感数据。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：Mockito 构造 {@link PublicCmsMapper} 桩对象并注入 {@link PublicCmsService}。</li>
     *   <li>下游交互：单元测试 → {@link PublicCmsService#site()} / {@link PublicCmsService#article(long)} → {@link PublicCmsMapper#config()} / {@link PublicCmsMapper#article(long)}（Mock）与 {@code PublicContent} 清洗工具。</li>
     *   <li>返回流向：方法返回 {@code void}；断言直接校验投影后的 {@link Map} 内容。</li>
     * </ul></p>
     */
    @Test void configAndMediaAreExplicitPublicProjections() {
        var mapper=mock(PublicCmsMapper.class);
        // 故意混入非 SITE_KEYS 白名单键 internal_password，验证服务层在 SQL 之外的二次过滤兜底防线
        when(mapper.config()).thenReturn(List.of(Map.of("config_key","site_name","config_value","学校"),Map.of("config_key","internal_password","config_value","hidden")));
        var service=new PublicCmsService(mapper);
        assertFalse(service.site().toString().contains("hidden"));
        // 混合注入脚本标签与私有上传目录 /profile/ 路径，验证纯文本清洗与仅放行 /public-assets/ 公开媒体目录规则
        when(mapper.article(1)).thenReturn(new HashMap<>(Map.of("article_id",1L,"title","公开内容","content","<script>hidden()</script><p>正文</p>","cover_url","/profile/private.docx")));
        var row=service.article(1);
        assertEquals("1",row.get("articleId")); assertEquals("正文",row.get("content")); assertEquals("",row.get("coverUrl"));
    }
    /**
     * 验证文章与页面在缺失、未发布或未到生效时间场景下对外统一返回 404 状态码
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>使用未打桩的默认 {@link PublicCmsMapper} Mock 构造 {@link PublicCmsService}（其 {@code article(8)} 返回空 Map、{@code page("missing")} 返回空 Map）；</li>
     *   <li>分别调用 {@link PublicCmsService#article(long)} 与 {@link PublicCmsService#page(String)}；</li>
     *   <li>使用 {@code assertThrows} 捕获 {@link ServiceException}，断言两者错误码均为 {@code 404}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）；</li>
     *   <li>权限：无权限校验注解；</li>
     *   <li>参数校验：无方法入参（内部测试合法参数在 Mapper 未命中时的统一 404 异常行为）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>在真实运行中，不存在、草稿态与定时未发布均会在 SQL 过滤后返回空结果；本测试验证服务层对空结果一律抛出 HTTP 404 {@link ServiceException}，避免向匿名访问者暴露状态差异。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：Mockito 默认行为桩 {@link PublicCmsMapper}。</li>
     *   <li>下游交互：单元测试 → {@link PublicCmsService#article(long)} / {@link PublicCmsService#page(String)} → {@link PublicCmsMapper#article(long)} / {@link PublicCmsMapper#page(String)}（Mock 返回空）。</li>
     *   <li>返回流向：方法返回 {@code void}；断言校验抛出的 {@link ServiceException#getCode()} 等于 {@code 404}。</li>
     * </ul></p>
     */
    @Test void missingDraftAndFuturePublicationHaveSameNotFound() {
        var service=new PublicCmsService(mock(PublicCmsMapper.class));
        // Mockito 默认对 Map 返回类型返回空 Map，等价模拟记录不存在、草稿或未来定时发布被 SQL 门禁过滤后的结果
        assertEquals(404,assertThrows(ServiceException.class,()->service.article(8)).getCode());
        assertEquals(404,assertThrows(ServiceException.class,()->service.page("missing")).getCode());
    }
    /**
     * 验证资讯列表游标 {@code nextAfterId} 仅在确实存在下一页数据时生成
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>以 {@code limit=2} 调用 {@link PublicCmsService#articles(String, long, int)}，其内部会自动向 Mapper 请求 {@code limit + 1 = 3} 条探针数据；</li>
     *   <li>第一阶段桩返回 3 条记录（ID 分别为 {@code 9, 8, 7}），验证结果集截取前 2 条后以第 2 条主键 {@code "8"} 作为 {@code nextAfterId}；</li>
     *   <li>第二阶段桩仅返回 1 条记录（ID 为 {@code 9}，少于等于 {@code limit}），验证 {@code nextAfterId} 精确置为 {@code null}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）；</li>
     *   <li>权限：无权限校验注解；</li>
     *   <li>参数校验：无方法入参（测试传入合法栏目 {@code "updates"}、{@code after=0}、{@code limit=2}）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>重点验证 {@code limit + 1}（即传入 Mapper 的 {@code 3}）探针边界，防止出现正好满页时多返回无效游标导致前端死循环请求空末页。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：Mockito 打桩 {@link PublicCmsMapper#articles(String, long, int)}。</li>
     *   <li>下游交互：单元测试 → {@link PublicCmsService#articles(String, long, int)} → {@link PublicCmsMapper#articles(String, long, int)}（Mock）。</li>
     *   <li>返回流向：方法返回 {@code void}；断言直接校验分页结果 Map 中的 {@code nextAfterId} 字段。</li>
     * </ul></p>
     */
    @Test void cursorOnlyAppearsWhenAnotherPageExists() {
        var mapper=mock(PublicCmsMapper.class); var service=new PublicCmsService(mapper);
        // 服务层会按 limit+1（即 2+1=3）探针查询；返回 3 条说明存在下一页，因此游标取本页第 2 条的 ID "8"
        when(mapper.articles("updates",0,3)).thenReturn(List.of(Map.of("article_id",9L),Map.of("article_id",8L),Map.of("article_id",7L)));
        assertEquals("8",service.articles("updates",0,2).get("nextAfterId"));
        when(mapper.articles("updates",0,3)).thenReturn(List.of(Map.of("article_id",9L)));
        assertNull(service.articles("updates",0,2).get("nextAfterId"));
    }
    /**
     * 验证旧版页面渲染接口 {@code legacyPage} 在保持兼容契约的同时剔除区块内未授权内部字段
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>为 {@link PublicCmsMapper#page(String)} 打桩返回 {@code /about/introduction} 已发布页面元数据（{@code page_id=1L}、{@code published_revision=2}）；</li>
     *   <li>为 {@link PublicCmsMapper#sections(long, int)} 打桩返回 1 个 {@code hero} 区块，其 {@code content_data} JSON 同时包含白名单键 {@code slogan} 与未授权内部键 {@code internalPhone}（值为 {@code "hidden"}）；</li>
     *   <li>调用 {@link PublicCmsService#legacyPage(String)}，断言返回结构保留 {@code page}、{@code sectionType=hero} 与公开文本 {@code 学校标语}，且 {@code internalPhone} 对应值 {@code "hidden"} 已被完全裁剪。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：单元测试直接调用带 {@code @Transactional(readOnly = true)} 的 {@link PublicCmsService#legacyPage(String)}（无 Spring 代理介入，仅验证方法体投影与清洗逻辑）；</li>
     *   <li>权限：无权限校验注解；</li>
     *   <li>参数校验：无方法入参（方法内部测试路径 {@code "/about/introduction"} 合法分支）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>测试中 {@link PublicCmsMapper#global(String)} 未显式打桩，默认返回 {@code null}，正好同时覆盖 {@code header}/{@code footer} 尚未配置时降级为空 Map {@code {}} 而不抛异常的边界行为。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试运行器。</li>
     *   <li>内部依赖：Mockito 打桩 {@link PublicCmsMapper#page(String)} 与 {@link PublicCmsMapper#sections(long, int)}。</li>
     *   <li>下游交互：单元测试 → {@link PublicCmsService#legacyPage(String)} → {@link PublicCmsService#page(String)} / {@link PublicCmsService#global(String)} → {@link PublicCmsMapper}（Mock）。</li>
     *   <li>返回流向：方法返回 {@code void}；断言直接校验旧版渲染契约聚合 Map 的键存在性、白名单内容与敏感信息剔除效果。</li>
     * </ul></p>
     */
    @Test void legacyPagePreservesRendererContractWithoutInternalFields() {
        var mapper=mock(PublicCmsMapper.class); var service=new PublicCmsService(mapper);
        when(mapper.page("/about/introduction")).thenReturn(Map.of("page_id",1L,"page_slug","/about/introduction","page_name","学校介绍","published_revision",2));
        // 故意在区块 JSON 中混入不在 CONTENT_KEYS 白名单中的 internalPhone，验证递归裁剪效果
        when(mapper.sections(1L,2)).thenReturn(List.of(Map.of("section_id",3L,"section_type","hero","section_name","介绍",
                "content_data","{\"slogan\":\"学校标语\",\"internalPhone\":\"hidden\"}")));
        var result=service.legacyPage("/about/introduction");
        assertTrue(result.containsKey("page"));
        assertTrue(result.toString().contains("sectionType=hero"));
        assertTrue(result.toString().contains("学校标语"));
        assertFalse(result.toString().contains("hidden"));
    }
}
