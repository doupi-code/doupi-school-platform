package com.doupi.cms.mapper;

import java.util.List;
import com.doupi.cms.domain.CmsArticle;

/**
 * 官网公文与资讯 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（官网门户内容管理模块）
 * <p><b>所属分层：</b>Mapper（MyBatis 数据访问层）
 * <p><b>核心职责：</b>负责官网公文、校园公告与高招资讯表（{@code doupi_cms_article}）的持久化增删改查操作，
 * 将业务实体 {@link CmsArticle} 与底层数据库记录进行双向映射。
 * <p><b>核心依赖：</b>
 * <ul>
 *     <li>数据实体：{@link CmsArticle}（承载文章标题、类型、栏目、富文本正文、发布状态与排序等字段）</li>
 *     <li>SQL 映射文件：{@code src/main/resources/mapper/cms/CmsArticleMapper.xml}（通过 MyBatis 动态代理绑定各方法对应 SQL）</li>
 *     <li>基础框架：MyBatis Mapper 扫描机制（运行期自动生成代理 Bean 注入 Spring 容器）</li>
 * </ul>
 * <p><b>业务定位与适用场景：</b>支撑校园官网后台的资讯与公告采编全生命周期管理（列表检索、详情回显、新增发布、编辑修订与批量物理删除）；
 * 其中新增与编辑写库完成后，上游服务会在同一事务内触发公开内容发布表同步，以驱动官网门户对外展示。
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（直接注入并调用本接口除 {@code deleteArticleById} 外的全部方法）</li>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}（通过 {@code ICmsPortalService} 间接触发 {@code /cms/article/**} 管理后台接口）</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>MyBatis XML 映射：{@code mapper/cms/CmsArticleMapper.xml}（namespace 为 {@code com.doupi.cms.mapper.CmsArticleMapper}）</li>
 *             <li>数据库表：{@code doupi_cms_article}（MySQL 业务主表）</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsArticleMapper 
{
    /**
     * 按主键 ID 精确查询单条公文与资讯详情
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>复用 XML 中公共片段 {@code selectArticleVo}，查询 {@code doupi_cms_article} 表的全量业务列（含富文本 {@code content}）。</li>
     *     <li>按主键 {@code article_id = #{articleId}} 精确过滤并返回单行映射后的 {@link CmsArticle} 对象。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本 Mapper 方法自身无 {@code @Transactional}、权限及参数校验注解；
     * 上游后台接口 {@code CmsPortalController.getArticle} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:article:list')")} 进行鉴权。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code articleId} 为 {@code null} 或数据库中无对应记录时，返回 {@code null}，不抛出业务异常。</li>
     *     <li>数据库连接故障或 SQL 执行异常时，由 MyBatis/Spring 抛出 {@code DataAccessException} 体系异常并向上传播。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /cms/article/{articleId}}（{@code CmsPortalController#getArticle}）
     *         → {@code CmsPortalServiceImpl#selectArticleById(Long)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsArticleMapper.xml#selectArticleById}、SQL 片段 {@code selectArticleVo} 及结果集 {@code CmsArticleResult}</li>
     *     <li>下游交互：执行 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_article}</li>
     *     <li>返回流向：返回 {@link CmsArticle} 至 {@code CmsPortalServiceImpl}，最终封装为 {@code AjaxResult} 响应给后台文章编辑页</li>
     * </ul>
     *
     * @param articleId 资讯主键 ID，对应表列 {@code article_id}，非空正整数时匹配具体记录
     * @return 匹配到的 {@link CmsArticle} 实体对象；未查询到记录时返回 {@code null}
     */
    // 单条详情查询：供管理后台编辑表单回显完整字段（包含富文本正文）
    public CmsArticle selectArticleById(Long articleId);

    /**
     * 按多维条件动态查询公文与资讯列表
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>以 {@code selectArticleVo} 作为查询列基准，动态拼接 {@code <where>} 过滤条件：
     *         {@code title} 与 {@code author} 均采用 {@code LIKE concat('%', ... , '%')} 双向模糊匹配；
     *         {@code kind}（updates/notices）、{@code category}、{@code status}（0-正常/1-草稿）采用等值精确匹配。</li>
     *     <li>固定按 {@code sort_order desc, article_id desc} 排序，确保高权重置顶文章及最新录入文章优先展示。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及校验注解；上游 {@code CmsPortalController.listArticle}
     * 受 {@code @PreAuthorize("@ss.hasPermi('cms:article:list')")} 权限保护。
     * 注意：若上游显式调用了 PageHelper 的 {@code startPage()}，本查询会自动被分页拦截器改写为分页查询。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当入参 {@code article} 各筛选字段均为空或空字符串时，不附加过滤条件并返回全量列表；若 {@code article} 为 {@code null}，MyBatis OGNL 取属性可能抛出 {@code BindingException}/{@code PersistenceException}，需由调用方保证非空实体对象。</li>
     *     <li>无匹配记录时返回空集合（非 {@code null}）；SQL 或连接异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /cms/article/list}（{@code CmsPortalController#listArticle}）
     *         → {@code CmsPortalServiceImpl#selectArticleList(CmsArticle)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsArticleMapper.xml#selectArticleList}、{@code selectArticleVo} 与 {@code CmsArticleResult}</li>
     *     <li>下游交互：执行动态 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_article}</li>
     *     <li>返回流向：返回 {@code List<CmsArticle>} 至 {@code CmsPortalServiceImpl}，最终由 {@code CmsPortalController#getDataTable} 包装为 {@code TableDataInfo} 返回前端表格</li>
     * </ul>
     *
     * @param article 查询条件封装对象，可选筛选字段包括 {@code title}（模糊）、{@code kind}（精确）、{@code category}（精确）、{@code status}（精确）、{@code author}（模糊）
     * @return 符合条件且按 {@code sort_order DESC, article_id DESC} 排序的资讯集合；无数据时返回空列表
     */
    // 多条件动态检索：借助实体字段承载可选过滤参数，便于后台列表筛选与分页扩展
    public List<CmsArticle> selectArticleList(CmsArticle article);

    /**
     * 新增一条公文与资讯记录并回填自增主键
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>向 {@code doupi_cms_article} 插入文章全量业务字段，并自动将 {@code create_time} 设为数据库当前时间 {@code sysdate()}。</li>
     *     <li>对可选字段执行数据库侧 {@code coalesce} 兜底赋值：
     *         {@code publishedDate} 为空时默认当日 {@code YYYY-MM-DD}；
     *         {@code author} 为空时默认 {@code '汉外华襄校办'}；
     *         {@code status} 为空时默认 {@code '0'}（正常发布）；
     *         {@code sortOrder} 为空时默认 {@code 0}。</li>
     *     <li>XML 配置了 {@code useGeneratedKeys="true" keyProperty="articleId"}，插入成功后自动将数据库生成的主键回写至入参 {@code article.articleId}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游 {@code CmsPortalServiceImpl.insertArticle} 声明了 {@code @Transactional}
     * 以保证主表落库与公开内容发布同步的原子性，{@code CmsPortalController.addArticle} 声明了
     * {@code @PreAuthorize("@ss.hasPermi('cms:article:add')")} 与 {@code @Log} 操作审计注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>因为下游紧接着依赖回填的 {@code article.getArticleId()} 执行发布操作，故调用方必须传入非空 {@link CmsArticle} 实例。</li>
     *     <li>若违反数据库非空约束、字段长度限制或连接异常，将抛出 {@code DataIntegrityViolationException} 等 {@code DataAccessException} 并触发上游事务回滚。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /cms/article}（{@code CmsPortalController#addArticle}）
     *         → {@code CmsPortalServiceImpl#insertArticle(CmsArticle)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsArticleMapper.xml#insertArticle}（启用 JDBC 自增主键回填）</li>
     *     <li>下游交互：执行 {@code INSERT} 写入 MySQL 表 {@code doupi_cms_article}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl#insertArticle}（同时回填后的 {@code articleId} 被传入 {@code PublicCmsMapper#publishArticle} 同步发布快照），最终经 {@code toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param article 待新增的资讯实体对象（包含标题、类型、栏目、摘要、正文、封面图、发布日期、作者、状态、排序权重等）；执行成功后其 {@code articleId} 将被回填
     * @return 数据库受影响行数（正常插入成功返回 {@code 1}）
     */
    // 插入并回填自增主键：上游 Service 事务中需立即读取回填后的 articleId 以同步公开文章发布表
    public int insertArticle(CmsArticle article);

    /**
     * 按主键动态更新公文与资讯记录
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>通过 XML 中 {@code <set>} 动态拼接待更新列：
     *         {@code title}、{@code kind} 仅在非 {@code null} 且非空字符串时更新；
     *         {@code category}、{@code summary}、{@code content}、{@code coverUrl}、{@code publishedDate}、{@code author}、{@code status}、{@code sortOrder} 仅在非 {@code null} 时更新（支持传入空字符串清空部分字段）。</li>
     *     <li>无论业务字段是否变化，均强制将 {@code update_time} 刷新为数据库当前时间 {@code sysdate()}。</li>
     *     <li>按 {@code where article_id = #{articleId}} 定位目标行执行更新。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游 {@code CmsPortalServiceImpl.updateArticle} 声明了 {@code @Transactional}，
     * {@code CmsPortalController.editArticle} 声明了 {@code @PreAuthorize("@ss.hasPermi('cms:article:edit')")} 与 {@code @Log} 注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code article.articleId} 为 {@code null} 或对应记录不存在时，更新不会命中任何行，返回 {@code 0}（上游 Service 仅在返回值 {@code > 0} 时触发公开内容重新发布）。</li>
     *     <li>并发编辑同一篇文章时采用后写覆盖策略（表 SQL 未附带乐观锁版本号校验）；字段超长或约束冲突时抛出 {@code DataAccessException} 并回滚上游事务。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /cms/article}（{@code CmsPortalController#editArticle}）
     *         → {@code CmsPortalServiceImpl#updateArticle(CmsArticle)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsArticleMapper.xml#updateArticle}</li>
     *     <li>下游交互：执行动态 {@code UPDATE} 更新 MySQL 表 {@code doupi_cms_article}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl#updateArticle}，若 {@code rows > 0} 则继续调用 {@code PublicCmsMapper#publishArticle} 刷新发布版本，最终经 {@code toAjax} 返回 {@code AjaxResult}</li>
     * </ul>
     *
     * @param article 待更新的资讯实体对象，必须携带有效 {@code articleId}，其余非空属性按需覆盖更新
     * @return 数据库受影响行数（命中并更新返回 {@code 1}，主键不存在返回 {@code 0}）
     */
    // 选择性字段更新：支持局部编辑，避免前端未传字段误将数据库既有值覆盖为 null
    public int updateArticle(CmsArticle article);

    /**
     * 按主键 ID 物理删除单条公文与资讯记录
     *
     * <p><b>核心逻辑：</b>直接执行 {@code delete from doupi_cms_article where article_id = #{articleId}}，从数据库物理移除单条记录。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务、权限及参数校验注解；若后续接入业务写链路，需由调用方负责权限鉴权与事务边界控制。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code articleId} 为 {@code null} 或记录不存在时，返回 {@code 0}。</li>
     *     <li>本操作为不可逆物理删除；若存在外键约束或数据库连接故障，则抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：当前项目代码中暂无直接调用方（管理后台统一通过批量删除 {@link #deleteArticleByIds(Long[])} 执行删除，本方法作为标准单条删除能力预留）</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsArticleMapper.xml#deleteArticleById}</li>
     *     <li>下游交互：执行 {@code DELETE} 物理删除 MySQL 表 {@code doupi_cms_article} 指定行</li>
     *     <li>返回流向：返回受影响行数（{@code 0} 或 {@code 1}）给未来调用方用于判断删除是否生效</li>
     * </ul>
     *
     * @param articleId 待删除的资讯主键 ID，对应表列 {@code article_id}
     * @return 数据库受影响行数（删除成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    // 预留单条物理删除入口：与批量删除成对提供，保持模块内 Mapper 标准 CRUD 契约一致
    public int deleteArticleById(Long articleId);

    /**
     * 按主键 ID 数组批量物理删除公文与资讯记录
     *
     * <p><b>核心逻辑：</b>通过 XML 中 {@code <foreach collection="array">} 拼接 {@code IN (...)} 条件，
     * 一次性物理删除 {@code doupi_cms_article} 表中所有匹配的资讯行。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及权限注解；上游 {@code CmsPortalController.removeArticle}
     * 声明了 {@code @PreAuthorize("@ss.hasPermi('cms:article:remove')")} 与 {@code @Log} 审计注解，
     * {@code CmsPortalServiceImpl.deleteArticleByIds} 在调用前负责空数组防御判断。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li><b>重要防御要求：</b>由于 XML 直接拼接 {@code where article_id in (...)} 且未在 SQL 内判空，
     *         若直接传入 {@code null} 或空数组 {@code Long[0]} 将生成非法 SQL {@code in ()} 并抛出 {@code BadSqlGrammarException}；
     *         上游 {@code CmsPortalServiceImpl#deleteArticleByIds} 已前置拦截空数组并直接返回 {@code 0}。</li>
     *     <li>数组中包含不存在的 ID 时仅删除存在的记录，返回实际删除行数；数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code DELETE /cms/article/{articleIds}}（{@code CmsPortalController#removeArticle}）
     *         → {@code CmsPortalServiceImpl#deleteArticleByIds(Long[])} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsArticleMapper.xml#deleteArticleByIds}（{@code foreach} 遍历 {@code array}）</li>
     *     <li>下游交互：执行批量 {@code DELETE} 物理删除 MySQL 表 {@code doupi_cms_article} 匹配行</li>
     *     <li>返回流向：实际删除行数返回至 {@code CmsPortalServiceImpl}，最终经 {@code CmsPortalController#toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param articleIds 待删除的资讯主键 ID 数组，必须为非空且至少包含 1 个有效元素
     * @return 数据库实际删除的记录总数
     */
    // 使用 Long[] 而非集合以直接对接 Controller @PathVariable Long[] 路径参数，减少中间转换
    public int deleteArticleByIds(Long[] articleIds);
}
