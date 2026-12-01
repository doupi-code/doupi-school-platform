package com.doupi.cms.service;

import java.util.List;
import java.util.Map;
import com.doupi.cms.domain.*;

/**
 * 官网CMS独立业务层接口
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（校园官网与门户内容管理模块）<br>
 * <b>所属分层：</b>{@code Service}（业务逻辑接口层）<br>
 * <b>默认实现：</b>{@link com.doupi.cms.service.impl.CmsPortalServiceImpl}</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 定义校园官网六大核心运营内容资源的标准持久化业务契约，统一承接后台管理端全量 CRUD 操作及公开门户端部分只读查询：
 * <ol>
 *   <li><b>门户基础配置（Site Config）：</b>站点参数键值对的整表读取与事务化批量 Upsert；</li>
 *   <li><b>公文与资讯库（Article）：</b>高招动态与校园公告的增删改查，新增/修改时自动推进公开修订版本与 UTC 生效发布时间；</li>
 *   <li><b>名师天团库（Teacher）：</b>校级领导与学科骨干教师档案的增删改查；</li>
 *   <li><b>校园设施库（Facility）：</b>教学、运动、生活、生态场馆实景信息的增删改查；</li>
 *   <li><b>轮播横幅库（Banner）：</b>全端/PC/移动端宣传海报横幅的增删改查；</li>
 *   <li><b>常见问答库（FAQ）：</b>报名、费用、课程等招生答疑条目的增删改查。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>领域实体：{@link CmsArticle}、{@link CmsTeacher}、{@link CmsFacility}、{@link CmsBanner}、{@link CmsFaq}（以及实现类使用的 {@link CmsConfig}）。</li>
 *   <li>实现层依赖：MyBatis 持久层（{@code CmsConfigMapper}、{@code CmsArticleMapper}、{@code CmsTeacherMapper}、{@code CmsFacilityMapper}、{@code CmsBannerMapper}、{@code CmsFaqMapper}、{@code PublicCmsMapper}）、
 *   Spring 声明式事务（{@code @Transactional}）及 {@code SecurityUtils}（发布文章时获取后台操作人 ID）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 为 React 管理后台「官网内容管理」六大子菜单提供 100% 真实 MySQL 落库能力，同时为官网旧版免登录公开门户控制器（{@code CmsPublicController}）
 * 提供名师、设施、轮播图与 FAQ 的启用态（{@code status="0"}）列表查询支撑。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.cms.controller.CmsPortalController}（路由前缀 {@code /cms}，调用本接口全部 27 个方法，对应后台门户配置、公文资讯、名师、设施、轮播与 FAQ 管理）。</li>
 *       <li>{@code com.doupi.cms.controller.CmsPublicController}（路由前缀 {@code /api/public/v1/cms}，调用 {@link #selectTeacherList}、{@link #selectFacilityList}、{@link #selectBannerList}、{@link #selectFaqList} 并强制锁定 {@code status="0"}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游实现与依赖：</b>
 *     <ul>
 *       <li>实现类：{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}。</li>
 *       <li>持久层 Mapper：{@code CmsConfigMapper}、{@code CmsArticleMapper}、{@code PublicCmsMapper}、{@code CmsTeacherMapper}、{@code CmsFacilityMapper}、{@code CmsBannerMapper}、{@code CmsFaqMapper}。</li>
 *       <li>持久化表：MySQL 表 {@code doupi_cms_config}、{@code doupi_cms_article}、{@code doupi_cms_teacher}、{@code doupi_cms_facility}、{@code doupi_cms_banner}、{@code doupi_cms_faq}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
public interface ICmsPortalService
{
    // 门户配置

    /**
     * 读取官网门户全量基础参数配置映射表
     *
     * <p><b>核心业务逻辑：</b>
     * 查询 {@code doupi_cms_config} 全表记录，遍历封装为以 {@code configKey} 为键、{@code configValue} 为值的扁平 {@link Map} 返回，
     * 供后台站点参数表单一次性回显（注意：此方法返回后台全量配置，不执行公开白名单过滤）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#getConfig} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")}。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>配置表为空或底层返回 {@code null} 时返回空 {@code HashMap}（{@code {}}），不会返回 {@code null}。</li>
     *   <li>数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/config}（{@code CmsPortalController#getConfig}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#getSiteConfig}。</li>
     *   <li>下游交互：{@code GET /cms/config} → {@code ICmsPortalService#getSiteConfig} → {@code CmsConfigMapper#selectAllConfigs} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：返回配置键值 Map 至控制器封装为 {@code AjaxResult}，驱动管理后台门户参数表单回显。</li>
     * </ul></p>
     *
     * @return 门户配置键值对映射（{@code configKey -> configValue}），无记录时返回空 Map
     */
    Map<String, Object> getSiteConfig();

    /**
     * 事务化批量保存或更新官网门户基础参数配置
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>若入参 {@code config} 为 {@code null} 或空 Map，直接短路返回；</li>
     *   <li>在事务内遍历所有键值对，将 {@code value} 转为字符串（{@code null} 兜底为空字符串 {@code ""}）；</li>
     *   <li>逐项调用 {@code CmsConfigMapper#upsertConfig(key, strVal, key)} 执行 {@code INSERT ... ON DUPLICATE KEY UPDATE} 幂等落库。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPortalServiceImpl#updateSiteConfig} 标注 {@code @Transactional}，确保多配置项同时成功或整体回滚。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#updateConfig} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>空入参直接返回不抛异常；{@code null} 值会被转为空串 {@code ""} 避免字面量 {@code "null"} 落库。</li>
     *   <li>任一配置项写入失败时抛出 {@code DataAccessException} 并回滚整批更新。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/config}（{@code CmsPortalController#updateConfig}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#updateSiteConfig}。</li>
     *   <li>下游交互：{@code PUT /cms/config} → {@code ICmsPortalService#updateSiteConfig} → {@code CmsConfigMapper#upsertConfig} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：无返回值（{@code void}），正常结束后由控制器向前端返回“官网门户参数已成功同步并发布！”。</li>
     * </ul></p>
     *
     * @param config 待批量写入的门户配置键值对集合（键为 {@code config_key}，值为对应配置值）
     */
    void updateSiteConfig(Map<String, Object> config);

    // 公文与资讯

    /**
     * 按过滤条件查询官网公文与资讯列表
     *
     * <p><b>核心业务逻辑：</b>
     * 按标题（模糊）、资讯类型（{@code updates}/{@code notices}）、栏目分类、发布状态与作者（模糊）检索 {@code doupi_cms_article}，
     * 按 {@code sort_order DESC, article_id DESC} 排序返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#listArticle} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:article:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>过滤条件全空时返回全量资讯；无匹配数据时返回空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/article/list}（{@code CmsPortalController#listArticle}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectArticleList}。</li>
     *   <li>下游交互：{@code GET /cms/article/list} → {@code ICmsPortalService#selectArticleList} → {@code CmsArticleMapper#selectArticleList} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回 {@code List<CmsArticle>} 至控制器组装为 {@code TableDataInfo} 渲染后台资讯表格。</li>
     * </ul></p>
     *
     * @param article 查询过滤条件对象（支持 {@code title}、{@code kind}、{@code category}、{@code status}、{@code author}）
     * @return 符合条件的公文/资讯列表，无匹配时返回空列表
     */
    List<CmsArticle> selectArticleList(CmsArticle article);

    /**
     * 根据主键 ID 查询单篇公文或资讯完整详情
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code articleId} 精确查询 {@code doupi_cms_article} 单条完整记录（含富文本正文 {@code content}）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#getArticle} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:article:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code articleId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/article/{articleId}}（{@code CmsPortalController#getArticle}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectArticleById}。</li>
     *   <li>下游交互：{@code GET /cms/article/{articleId}} → {@code ICmsPortalService#selectArticleById} → {@code CmsArticleMapper#selectArticleById} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回 {@link CmsArticle} 至控制器封装为 {@code AjaxResult} 供编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param articleId 资讯主键 ID
     * @return 匹配的 {@link CmsArticle} 实体；不存在时返回 {@code null}
     */
    CmsArticle selectArticleById(Long articleId);

    /**
     * 新增官网公文或资讯并同步计算公开修订号与 UTC 发布时间
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内插入 {@code doupi_cms_article} 记录并回填自增主键 {@code articleId}；</li>
     *   <li>紧接着调用 {@code PublicCmsMapper#publishArticle(articleId, SecurityUtils.getUserId())}：
     *   原子递增 {@code revision}/{@code version}、写入发布人 {@code published_by}，并在 {@code status='0'} 时基于业务日期与当前 UTC 时间计算 {@code published_at}（草稿态则置为 {@code NULL}）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPortalServiceImpl#insertArticle} 标注 {@code @Transactional}，确保文章落库与发布元数据同步同成同败。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#addArticle} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:article:add')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>强依赖当前认证上下文读取操作人 ID（{@code SecurityUtils.getUserId()}）；若缺失认证态将抛出异常并回滚插入。</li>
     *   <li>违反数据库非空或长度约束时抛出 {@code DataAccessException} 并回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/article}（{@code CmsPortalController#addArticle}，先注入服务端 {@code createBy}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#insertArticle} → {@code SecurityUtils#getUserId}。</li>
     *   <li>下游交互：{@code POST /cms/article} → {@code ICmsPortalService#insertArticle} → {@code CmsArticleMapper#insertArticle} + {@code PublicCmsMapper#publishArticle} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：受影响行数返回至控制器，由 {@code toAjax(int)} 转为成功/失败响应。</li>
     * </ul></p>
     *
     * @param article 待新增的公文/资讯实体（含标题、类型、摘要、正文、封面、发布日期、状态等）
     * @return 数据库插入受影响行数
     */
    int insertArticle(CmsArticle article);

    /**
     * 修改官网公文或资讯并同步刷新公开修订号与发布状态
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>在事务内按主键 {@code articleId} 选择性更新非空字段；</li>
     *   <li>当更新受影响行数大于 0 时，调用 {@code PublicCmsMapper#publishArticle(articleId, SecurityUtils.getUserId())}
     *   推进版本号并按最新 {@code status} 重算 {@code published_at}（改为草稿时清空 {@code published_at} 立即从公开端下架）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：实现类 {@code CmsPortalServiceImpl#updateArticle} 标注 {@code @Transactional}。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#editArticle} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:article:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，要求 {@code article.articleId} 有效。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若目标 {@code articleId} 不存在，主更新返回 {@code 0}，跳过 {@code publishArticle} 并返回 {@code 0}。</li>
     *   <li>更新命中时强依赖登录态获取 {@code userId}，否则抛出异常并回滚事务。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/article}（{@code CmsPortalController#editArticle}，先注入服务端 {@code updateBy}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#updateArticle} → {@code SecurityUtils#getUserId}。</li>
     *   <li>下游交互：{@code PUT /cms/article} → {@code ICmsPortalService#updateArticle} → {@code CmsArticleMapper#updateArticle} + {@code PublicCmsMapper#publishArticle} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：受影响行数返回至控制器，由 {@code toAjax(int)} 转为成功/失败响应。</li>
     * </ul></p>
     *
     * @param article 待修改的公文/资讯实体，必须携带有效 {@code articleId}
     * @return 数据库更新受影响行数（0 表示记录不存在）
     */
    int updateArticle(CmsArticle article);

    /**
     * 按主键 ID 数组批量物理删除官网公文或资讯
     *
     * <p><b>核心业务逻辑：</b>
     * 先对入参 ID 数组执行空判防御（{@code ids == null || ids.length == 0} 直接返回 {@code 0}），
     * 非空时执行批量 {@code DELETE ... WHERE article_id IN (...)}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条批量 DELETE SQL，无 {@code @Transactional}）。</li>
     *   <li>权限：接口无权限注解；上游 {@code CmsPortalController#removeArticle} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:article:remove')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，实现类内置空数组短路保护。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code ids} 为 {@code null} 或长度为 0 时安全返回 {@code 0}，避免拼接非法空 {@code IN ()} 子句。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/article/{articleIds}}（{@code CmsPortalController#removeArticle}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#deleteArticleByIds}。</li>
     *   <li>下游交互：{@code DELETE /cms/article/{articleIds}} → {@code ICmsPortalService#deleteArticleByIds} → {@code CmsArticleMapper#deleteArticleByIds} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：删除受影响行数返回至控制器，经 {@code toAjax(int)} 响应前端。</li>
     * </ul></p>
     *
     * @param ids 待删除的资讯主键 ID 数组
     * @return 实际删除的记录条数（空数组或无匹配记录时返回 {@code 0}）
     */
    int deleteArticleByIds(Long[] ids);

    // 名师天团

    /**
     * 按过滤条件查询官网名师天团列表
     *
     * <p><b>核心业务逻辑：</b>
     * 按姓名（模糊）、学科、类别（{@code principal}/{@code special}/{@code backbone}）、群组（{@code management}/{@code faculty}）及状态查询 {@code doupi_cms_teacher}，
     * 按 {@code sort_order ASC, teacher_id ASC} 排序返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：管理端入口 {@code CmsPortalController#listTeacher} 需 {@code cms:teacher:list}；公开端入口 {@code CmsPublicController#getTeachers} 匿名放行但强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空列表 {@code []}；本服务层不自动强制过滤 {@code status}，由公开端控制器显式锁定。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/teacher/list}（{@code CmsPortalController#listTeacher}）、{@code GET /api/public/v1/cms/teachers}（{@code CmsPublicController#getTeachers}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectTeacherList}。</li>
     *   <li>下游交互：上述控制器 → {@code ICmsPortalService#selectTeacherList} → {@code CmsTeacherMapper#selectTeacherList} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：返回 {@code List<CmsTeacher>} 供管理后台表格或对外官网师资风采页展示。</li>
     * </ul></p>
     *
     * @param teacher 名师查询过滤条件（支持 {@code name}、{@code subject}、{@code category}、{@code groupName}、{@code status}）
     * @return 有序名师档案列表，无匹配时返回空列表
     */
    List<CmsTeacher> selectTeacherList(CmsTeacher teacher);

    /**
     * 根据主键 ID 查询单个名师档案详情
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code teacherId} 精确查询 {@code doupi_cms_teacher} 完整档案信息。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：上游 {@code CmsPortalController#getTeacher} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code teacherId} 不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/teacher/{teacherId}}（{@code CmsPortalController#getTeacher}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectTeacherById}。</li>
     *   <li>下游交互：{@code GET /cms/teacher/{teacherId}} → {@code ICmsPortalService#selectTeacherById} → {@code CmsTeacherMapper#selectTeacherById} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：返回 {@link CmsTeacher} 给后台编辑表单回显。</li>
     * </ul></p>
     *
     * @param teacherId 名师主键 ID
     * @return 匹配的 {@link CmsTeacher} 实体；不存在时返回 {@code null}
     */
    CmsTeacher selectTeacherById(Long teacherId);

    /**
     * 新增官网名师档案记录
     *
     * <p><b>核心业务逻辑：</b>
     * 将名师信息插入 {@code doupi_cms_teacher} 表并回填自增主键；缺省属性（如 {@code slug}、{@code category}、{@code groupName}、{@code status}、{@code sortOrder}）由 Mapper SQL COALESCE 补齐默认值。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 INSERT，无 {@code @Transactional}）。</li>
     *   <li>权限：上游 {@code CmsPortalController#addTeacher} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:add')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若显式传入的 {@code slug} 冲突或违反列约束，抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/teacher}（{@code CmsPortalController#addTeacher}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#insertTeacher}。</li>
     *   <li>下游交互：{@code POST /cms/teacher} → {@code ICmsPortalService#insertTeacher} → {@code CmsTeacherMapper#insertTeacher} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：插入受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param teacher 待新增的名师实体对象
     * @return 数据库插入受影响行数
     */
    int insertTeacher(CmsTeacher teacher);

    /**
     * 修改官网名师档案记录
     *
     * <p><b>核心业务逻辑：</b>
     * 按主键 {@code teacherId} 动态更新请求中非空的名师字段，同时刷新数据库 {@code update_time}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 UPDATE，无 {@code @Transactional}）。</li>
     *   <li>权限：上游 {@code CmsPortalController#editTeacher} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code teacherId} 不存在时返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/teacher}（{@code CmsPortalController#editTeacher}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#updateTeacher}。</li>
     *   <li>下游交互：{@code PUT /cms/teacher} → {@code ICmsPortalService#updateTeacher} → {@code CmsTeacherMapper#updateTeacher} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：更新受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param teacher 待修改的名师实体，必须携带有效 {@code teacherId}
     * @return 数据库更新受影响行数
     */
    int updateTeacher(CmsTeacher teacher);

    /**
     * 按主键 ID 数组批量物理删除官网名师档案
     *
     * <p><b>核心业务逻辑：</b>
     * 对 {@code ids} 执行空数组短路保护后批量删除 {@code doupi_cms_teacher} 对应记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条批量 DELETE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#removeTeacher} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:remove')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，实现类内置空数组判空保护。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code ids} 为 {@code null} 或空数组时安全返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/teacher/{teacherIds}}（{@code CmsPortalController#removeTeacher}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#deleteTeacherByIds}。</li>
     *   <li>下游交互：{@code DELETE /cms/teacher/{teacherIds}} → {@code ICmsPortalService#deleteTeacherByIds} → {@code CmsTeacherMapper#deleteTeacherByIds} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：删除受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param ids 待删除的名师主键 ID 数组
     * @return 实际删除记录条数（空数组或无匹配时返回 {@code 0}）
     */
    int deleteTeacherByIds(Long[] ids);

    // 校园设施

    /**
     * 按过滤条件查询官网校园设施列表
     *
     * <p><b>核心业务逻辑：</b>
     * 按设施名称（模糊）、功能分区 {@code zone} 与状态查询 {@code doupi_cms_facility}，按 {@code sort_order ASC, facility_id ASC} 排序返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：管理端入口 {@code CmsPortalController#listFacility} 需 {@code cms:facility:list}；公开端入口 {@code CmsPublicController#getFacilities} 匿名放行但强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/facility/list}（{@code CmsPortalController#listFacility}）、{@code GET /api/public/v1/cms/facilities}（{@code CmsPublicController#getFacilities}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectFacilityList}。</li>
     *   <li>下游交互：上述控制器 → {@code ICmsPortalService#selectFacilityList} → {@code CmsFacilityMapper#selectFacilityList} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：返回 {@code List<CmsFacility>} 供后台表格或对外官网校园环境导览页渲染。</li>
     * </ul></p>
     *
     * @param facility 校园设施查询过滤条件（支持 {@code name}、{@code zone}、{@code status}）
     * @return 有序校园设施列表，无匹配时返回空列表
     */
    List<CmsFacility> selectFacilityList(CmsFacility facility);

    /**
     * 根据主键 ID 查询单个校园设施详情
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code facilityId} 精确读取 {@code doupi_cms_facility} 单条场馆设施详情。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：上游 {@code CmsPortalController#getFacility} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:facility:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>记录不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/facility/{facilityId}}（{@code CmsPortalController#getFacility}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectFacilityById}。</li>
     *   <li>下游交互：{@code GET /cms/facility/{facilityId}} → {@code ICmsPortalService#selectFacilityById} → {@code CmsFacilityMapper#selectFacilityById} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：返回 {@link CmsFacility} 给后台编辑表单回显。</li>
     * </ul></p>
     *
     * @param facilityId 校园设施主键 ID
     * @return 匹配的 {@link CmsFacility} 实体；不存在时返回 {@code null}
     */
    CmsFacility selectFacilityById(Long facilityId);

    /**
     * 新增官网校园设施记录
     *
     * <p><b>核心业务逻辑：</b>
     * 向 {@code doupi_cms_facility} 插入新设施并回填自增主键；未传入的编码、标签、分区、状态与排序由 Mapper SQL COALESCE 补齐默认值。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 INSERT）。</li>
     *   <li>权限：上游 {@code CmsPortalController#addFacility} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:facility:add')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>违反数据库约束时抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/facility}（{@code CmsPortalController#addFacility}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#insertFacility}。</li>
     *   <li>下游交互：{@code POST /cms/facility} → {@code ICmsPortalService#insertFacility} → {@code CmsFacilityMapper#insertFacility} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：插入受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param facility 待新增的校园设施实体
     * @return 数据库插入受影响行数
     */
    int insertFacility(CmsFacility facility);

    /**
     * 修改官网校园设施记录
     *
     * <p><b>核心业务逻辑：</b>
     * 按主键 {@code facilityId} 选择性更新非空设施属性并刷新 {@code update_time}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 UPDATE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#editFacility} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:facility:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code facilityId} 不存在时返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/facility}（{@code CmsPortalController#editFacility}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#updateFacility}。</li>
     *   <li>下游交互：{@code PUT /cms/facility} → {@code ICmsPortalService#updateFacility} → {@code CmsFacilityMapper#updateFacility} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：更新受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param facility 待修改的校园设施实体，必须携带有效 {@code facilityId}
     * @return 数据库更新受影响行数
     */
    int updateFacility(CmsFacility facility);

    /**
     * 按主键 ID 数组批量物理删除官网校园设施记录
     *
     * <p><b>核心业务逻辑：</b>
     * 校验 {@code ids} 非空后批量删除 {@code doupi_cms_facility} 对应记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条批量 DELETE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#removeFacility} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:facility:remove')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，实现类内置空数组判空保护。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code ids} 为 {@code null} 或长度为 0 时安全返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/facility/{facilityIds}}（{@code CmsPortalController#removeFacility}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#deleteFacilityByIds}。</li>
     *   <li>下游交互：{@code DELETE /cms/facility/{facilityIds}} → {@code ICmsPortalService#deleteFacilityByIds} → {@code CmsFacilityMapper#deleteFacilityByIds} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：删除受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param ids 待删除的设施主键 ID 数组
     * @return 实际删除记录条数（空数组或无匹配时返回 {@code 0}）
     */
    int deleteFacilityByIds(Long[] ids);

    // 轮播横幅

    /**
     * 按过滤条件查询官网轮播横幅列表
     *
     * <p><b>核心业务逻辑：</b>
     * 按标题（模糊）、展示端（指定 {@code platform} 时自动兼容 {@code 'all'} 全端通用横幅）及启用状态查询 {@code doupi_cms_banner}，
     * 按 {@code sort_order ASC, banner_id DESC} 排序返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：管理端入口 {@code CmsPortalController#listBanner} 需 {@code cms:banner:list}；公开端入口 {@code CmsPublicController#getBanners} 匿名放行但强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/banner/list}（{@code CmsPortalController#listBanner}）、{@code GET /api/public/v1/cms/banners}（{@code CmsPublicController#getBanners}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectBannerList}。</li>
     *   <li>下游交互：上述控制器 → {@code ICmsPortalService#selectBannerList} → {@code CmsBannerMapper#selectBannerList} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：返回 {@code List<CmsBanner>} 供后台表格或门户首页轮播组件展示。</li>
     * </ul></p>
     *
     * @param banner 轮播横幅查询过滤条件（支持 {@code title}、{@code platform}、{@code status}）
     * @return 有序轮播横幅列表，无匹配时返回空列表
     */
    List<CmsBanner> selectBannerList(CmsBanner banner);

    /**
     * 根据主键 ID 查询单个轮播横幅详情
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code bannerId} 精确读取 {@code doupi_cms_banner} 单条横幅记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：上游 {@code CmsPortalController#getBanner} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:banner:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>记录不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/banner/{bannerId}}（{@code CmsPortalController#getBanner}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectBannerById}。</li>
     *   <li>下游交互：{@code GET /cms/banner/{bannerId}} → {@code ICmsPortalService#selectBannerById} → {@code CmsBannerMapper#selectBannerById} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：返回 {@link CmsBanner} 给后台轮播编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param bannerId 轮播横幅主键 ID
     * @return 匹配的 {@link CmsBanner} 实体；不存在时返回 {@code null}
     */
    CmsBanner selectBannerById(Long bannerId);

    /**
     * 新增官网轮播横幅记录
     *
     * <p><b>核心业务逻辑：</b>
     * 将轮播图记录插入 {@code doupi_cms_banner} 并回填自增主键；未显式传入的 {@code platform}、{@code status}、{@code sortOrder} 由 Mapper SQL 补齐默认值。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 INSERT）。</li>
     *   <li>权限：上游 {@code CmsPortalController#addBanner} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:banner:add')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>违反数据库约束时抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/banner}（{@code CmsPortalController#addBanner}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#insertBanner}。</li>
     *   <li>下游交互：{@code POST /cms/banner} → {@code ICmsPortalService#insertBanner} → {@code CmsBannerMapper#insertBanner} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：插入受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param banner 待新增的轮播横幅实体
     * @return 数据库插入受影响行数
     */
    int insertBanner(CmsBanner banner);

    /**
     * 修改官网轮播横幅记录
     *
     * <p><b>核心业务逻辑：</b>
     * 按主键 {@code bannerId} 选择性更新非空横幅属性并刷新 {@code update_time}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 UPDATE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#editBanner} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:banner:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code bannerId} 不存在时返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/banner}（{@code CmsPortalController#editBanner}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#updateBanner}。</li>
     *   <li>下游交互：{@code PUT /cms/banner} → {@code ICmsPortalService#updateBanner} → {@code CmsBannerMapper#updateBanner} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：更新受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param banner 待修改的轮播横幅实体，必须携带有效 {@code bannerId}
     * @return 数据库更新受影响行数
     */
    int updateBanner(CmsBanner banner);

    /**
     * 按主键 ID 数组批量物理删除官网轮播横幅记录
     *
     * <p><b>核心业务逻辑：</b>
     * 对 {@code ids} 执行空数组短路保护后批量删除 {@code doupi_cms_banner} 对应记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条批量 DELETE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#removeBanner} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:banner:remove')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，实现类内置空数组判空保护。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code ids} 为 {@code null} 或空数组时安全返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/banner/{bannerIds}}（{@code CmsPortalController#removeBanner}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#deleteBannerByIds}。</li>
     *   <li>下游交互：{@code DELETE /cms/banner/{bannerIds}} → {@code ICmsPortalService#deleteBannerByIds} → {@code CmsBannerMapper#deleteBannerByIds} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：删除受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param ids 待删除的轮播横幅主键 ID 数组
     * @return 实际删除记录条数（空数组或无匹配时返回 {@code 0}）
     */
    int deleteBannerByIds(Long[] ids);

    // 常见问答

    /**
     * 按过滤条件查询官网常见问答（FAQ）列表
     *
     * <p><b>核心业务逻辑：</b>
     * 按咨询问题关键字（模糊）、问答分类 {@code category} 与展示状态查询 {@code doupi_cms_faq}，
     * 按 {@code sort_order ASC, faq_id DESC} 排序返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：管理端入口 {@code CmsPortalController#listFaq} 需 {@code cms:faq:list}；公开端入口 {@code CmsPublicController#getFaqs} 匿名放行但强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/faq/list}（{@code CmsPortalController#listFaq}）、{@code GET /api/public/v1/cms/faqs}（{@code CmsPublicController#getFaqs}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectFaqList}。</li>
     *   <li>下游交互：上述控制器 → {@code ICmsPortalService#selectFaqList} → {@code CmsFaqMapper#selectFaqList} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回 {@code List<CmsFaq>} 供后台表格或官网招生答疑面板渲染。</li>
     * </ul></p>
     *
     * @param faq 常见问答查询过滤条件（支持 {@code question}、{@code category}、{@code status}）
     * @return 有序常见问答列表，无匹配时返回空列表
     */
    List<CmsFaq> selectFaqList(CmsFaq faq);

    /**
     * 根据主键 ID 查询单条常见问答详情
     *
     * <p><b>核心业务逻辑：</b>
     * 按 {@code faqId} 精确读取 {@code doupi_cms_faq} 单条问答记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}）。</li>
     *   <li>权限：上游 {@code CmsPortalController#getFaq} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:faq:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>记录不存在时返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /cms/faq/{faqId}}（{@code CmsPortalController#getFaq}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#selectFaqById}。</li>
     *   <li>下游交互：{@code GET /cms/faq/{faqId}} → {@code ICmsPortalService#selectFaqById} → {@code CmsFaqMapper#selectFaqById} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回 {@link CmsFaq} 给后台 FAQ 编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param faqId 常见问答主键 ID
     * @return 匹配的 {@link CmsFaq} 实体；不存在时返回 {@code null}
     */
    CmsFaq selectFaqById(Long faqId);

    /**
     * 新增官网常见问答记录
     *
     * <p><b>核心业务逻辑：</b>
     * 向 {@code doupi_cms_faq} 插入问答记录并回填自增主键；缺省分类、状态与排序由 Mapper SQL COALESCE 补齐默认值。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 INSERT）。</li>
     *   <li>权限：上游 {@code CmsPortalController#addFaq} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:faq:add')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>违反数据库约束时抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /cms/faq}（{@code CmsPortalController#addFaq}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#insertFaq}。</li>
     *   <li>下游交互：{@code POST /cms/faq} → {@code ICmsPortalService#insertFaq} → {@code CmsFaqMapper#insertFaq} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：插入受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param faq 待新增的常见问答实体
     * @return 数据库插入受影响行数
     */
    int insertFaq(CmsFaq faq);

    /**
     * 修改官网常见问答记录
     *
     * <p><b>核心业务逻辑：</b>
     * 按主键 {@code faqId} 选择性更新非空的问答分类、问题、答复、状态与排序字段，并刷新 {@code update_time}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条 UPDATE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#editFaq} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:faq:edit')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code faqId} 不存在时返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /cms/faq}（{@code CmsPortalController#editFaq}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#updateFaq}。</li>
     *   <li>下游交互：{@code PUT /cms/faq} → {@code ICmsPortalService#updateFaq} → {@code CmsFaqMapper#updateFaq} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：更新受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param faq 待修改的常见问答实体，必须携带有效 {@code faqId}
     * @return 数据库更新受影响行数
     */
    int updateFaq(CmsFaq faq);

    /**
     * 按主键 ID 数组批量物理删除官网常见问答记录
     *
     * <p><b>核心业务逻辑：</b>
     * 对 {@code ids} 执行空数组短路保护后批量删除 {@code doupi_cms_faq} 对应记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及显式事务（单条批量 DELETE）。</li>
     *   <li>权限：上游 {@code CmsPortalController#removeFaq} 标注 {@code @PreAuthorize("@ss.hasPermi('cms:faq:remove')")} 与 {@code @Log}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，实现类内置空数组判空保护。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code ids} 为 {@code null} 或空数组时安全返回 {@code 0}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/faq/{faqIds}}（{@code CmsPortalController#removeFaq}）。</li>
     *   <li>内部依赖：{@code CmsPortalServiceImpl#deleteFaqByIds}。</li>
     *   <li>下游交互：{@code DELETE /cms/faq/{faqIds}} → {@code ICmsPortalService#deleteFaqByIds} → {@code CmsFaqMapper#deleteFaqByIds} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：删除受影响行数返回至控制器，由 {@code toAjax(int)} 封装响应。</li>
     * </ul></p>
     *
     * @param ids 待删除的常见问答主键 ID 数组
     * @return 实际删除记录条数（空数组或无匹配时返回 {@code 0}）
     */
    int deleteFaqByIds(Long[] ids);
}
