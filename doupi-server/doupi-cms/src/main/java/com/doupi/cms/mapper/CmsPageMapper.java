package com.doupi.cms.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.doupi.cms.domain.CmsPage;

/**
 * 官网页面定义数据访问接口。
 *
 * <p>所属模块：{@code doupi-cms}（校园官网可视化搭建与内容管理模块）
 * <p>所属分层：Mapper（数据访问层接口，由 MyBatis 动态代理生成实现，映射文件位于
 * {@code mapper/cms/CmsPageMapper.xml}）
 * <p>核心职责：封装官网页面定义主表 {@code doupi_cms_page} 的主键查询、路由 Slug 查询、多条件列表查询、
 * 新增、选择性更新及物理删除操作。
 * <p>依赖组件与第三方库：
 * <ul>
 *   <li>MyBatis 3（通过 {@link Param} 绑定具名参数，并在 {@code CmsPageMapper.xml} 中映射 {@code CmsPageResult}）</li>
 *   <li>PageHelper（在管理后台列表入口由控制器调用 {@code startPage()} 自动拦截 {@link #selectPageList(CmsPage)} 进行分页）</li>
 *   <li>实体模型：{@link CmsPage}（承载页面路由 {@code pageSlug}、中文名称 {@code pageName}、SEO 元信息及发布状态 {@code status}）</li>
 *   <li>底层存储：MySQL 业务表 {@code doupi_cms_page}（InnoDB 引擎，自增主键 {@code page_id}，路由唯一索引 {@code uk_slug(page_slug)}，公开查询联合索引 {@code idx_page_public(status, page_slug)}）</li>
 * </ul>
 * <p>业务定位与适用场景：支撑校园官网“可视化页面搭建器（Page Builder）”对各前台路由页面（如首页 {@code /}、
 * 校区介绍 {@code /about/campuses} 等）的元信息管理、SEO 配置、草稿/发布状态切换以及页面级缓存失效定位；
 * 页面下的动态区块明细由同模块 {@code CmsSectionMapper} 独立存储并在服务层按需装配。
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（注入为 {@code pageMapper}，在页面管理、区块变更后反查路由清理缓存、页面聚合渲染等流程中调用）</li>
 *       <li>间接控制层入口：{@code com.doupi.cms.controller.CmsPageBuilderController}（后台页面搭建接口 {@code GET/POST/PUT /cms/builder/pages}、{@code GET/DELETE /cms/builder/pages/{pageId}}、{@code PUT /cms/builder/pages/{pageId}/sections} 与 {@code POST /cms/builder/publish/{pageId}}）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>MyBatis Mapper XML：{@code doupi-cms/src/main/resources/mapper/cms/CmsPageMapper.xml}</li>
 *       <li>数据库表：{@code doupi_cms_page}</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsPageMapper
{
    /**
     * 根据页面主键 ID 查询单个页面主表定义信息。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsPageMapper.xml#selectPageById}，复用 {@code selectPageVo} 列清单；</li>
     *   <li>按主键 {@code where page_id = #{pageId}} 查询 {@code doupi_cms_page} 表；</li>
     *   <li>通过 {@code CmsPageResult} 映射返回页面基础与 SEO 字段（注意：不联表加载 {@code sections} 子区块列表，由上游 Service 按需补充查询）。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；当被 {@code deletePageById}、{@code insertSection}、{@code updateSection}、
     * {@code deleteSectionById}、{@code batchSaveSections} 内部调用时，随上游 Service 方法加入现有 {@code @Transactional} 事务；
     * 后台接口权限由 {@code CmsPageBuilderController} 的 {@code @PreAuthorize} 校验。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code pageId} 为 {@code null} 或记录不存在时返回 {@code null}；</li>
     *   <li>数据库访问异常时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code GET /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController.getPageDetail}） → {@code CmsPageBuilderServiceImpl.selectPageById} → {@code CmsPageMapper.selectPageById}；
     *     <br>2）{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController.publishPage}） → {@code CmsPageBuilderServiceImpl.selectPageById} → {@code CmsPageMapper.selectPageById}；
     *     <br>3）{@code DELETE /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController.removePage}） → {@code CmsPageBuilderServiceImpl.deletePageById}（删除前取 {@code pageSlug} 清缓存） → {@code CmsPageMapper.selectPageById}；
     *     <br>4）{@code PUT /cms/builder/pages/{pageId}/sections} 等区块写操作 → {@code CmsPageBuilderServiceImpl.evictPageCacheByPageId}（私有辅助方法，反查 {@code pageSlug} 清理页面缓存） → {@code CmsPageMapper.selectPageById}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsPageMapper.xml#selectPageById}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_page}</li>
     *   <li>返回流向：返回 {@link CmsPage} 给 {@code CmsPageBuilderServiceImpl}，用于装配全量区块详情、发布状态前置校验或提取 {@code pageSlug} 驱逐 Redis 缓存</li>
     * </ul>
     *
     * @param pageId 页面主键 ID（对应列 {@code page_id}，通过 {@code @Param("pageId")} 绑定）
     * @return 匹配的 {@link CmsPage} 主表实体（不含 {@code sections}）；不存在时返回 {@code null}
     */
    CmsPage selectPageById(@Param("pageId") Long pageId);

    /**
     * 根据页面访问路由（Slug）精确查询页面定义信息。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsPageMapper.xml#selectPageBySlug}，复用 {@code selectPageVo} 列清单；</li>
     *   <li>依托唯一索引 {@code uk_slug} 按 {@code where page_slug = #{pageSlug} limit 1} 精确检索页面；</li>
     *   <li>通过 {@code CmsPageResult} 映射返回 {@link CmsPage} 实体（不含子区块列表）。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.selectPageBySlug} 与
     * {@code renderPage} 均为只读查询，未标注事务。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>{@code pageSlug} 为精确等值匹配，需与库中规范化路由保持一致（如上游 {@code renderPage} 会将空串、{@code /index}、{@code /index.html} 统一规范为 {@code /} 并补齐前导斜杠）；</li>
     *   <li>当 {@code pageSlug} 为 {@code null} 或无匹配页面时返回 {@code null}；</li>
     *   <li>数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code CmsPageBuilderServiceImpl.selectPageBySlug} → {@code CmsPageMapper.selectPageBySlug}；
     *     <br>2）{@code CmsPageBuilderServiceImpl.renderPage}（Redis 缓存 {@code cms:page:render:{pageSlug}} 未命中时回源查页面元信息） → {@code CmsPageMapper.selectPageBySlug}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsPageMapper.xml#selectPageBySlug}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_page}</li>
     *   <li>返回流向：返回 {@link CmsPage} 给 {@code CmsPageBuilderServiceImpl}，在 {@code renderPage} 中与可见区块及全局 Header/Footer 聚合为渲染 Map 并缓存 15 分钟</li>
     * </ul>
     *
     * @param pageSlug 页面访问路由标识（对应列 {@code page_slug}，如 {@code /} 或 {@code /about/campuses}；通过 {@code @Param("pageSlug")} 绑定）
     * @return 匹配的 {@link CmsPage} 实体；路由不存在时返回 {@code null}
     */
    CmsPage selectPageBySlug(@Param("pageSlug") String pageSlug);

    /**
     * 按动态条件查询官网页面定义列表。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsPageMapper.xml#selectPageList}，通过 {@code <where>} 动态拼装筛选条件；</li>
     *   <li>若 {@code pageName} 非空串，则模糊匹配 {@code page_name like concat('%', #{pageName}, '%')}；</li>
     *   <li>若 {@code pageSlug} 非空串，则精确匹配 {@code page_slug = #{pageSlug}}；</li>
     *   <li>若 {@code status} 非空串，则精确匹配 {@code status = #{status}}（{@code '0'} 已发布、{@code '1'} 草稿）；</li>
     *   <li>结果按 {@code page_id asc} 升序排列，支持由 PageHelper 在上游自动注入分页查询与总数统计。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；后台列表接口由 {@code CmsPageBuilderController.listPages}
     * 通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验权限，并在调用前执行 {@code startPage()}。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当入参 {@code page} 为 {@code null} 或过滤字段均为空时，返回按 {@code page_id} 升序的全量（或当前分页内）页面列表；</li>
     *   <li>无匹配数据时返回空集合（非 {@code null}）；</li>
     *   <li>数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /cms/builder/pages}（{@code CmsPageBuilderController.listPages}，启用 {@code startPage()} 分页） → {@code CmsPageBuilderServiceImpl.selectPageList} → {@code CmsPageMapper.selectPageList}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsPageMapper.xml#selectPageList}（受线程本地 PageHelper 分页插件拦截）</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_page}</li>
     *   <li>返回流向：返回 {@code List<CmsPage>} 给 {@code CmsPageBuilderServiceImpl.selectPageList}，由 {@code CmsPageBuilderController.listPages} 封装为 {@code TableDataInfo} 分页表格数据返回管理后台</li>
     * </ul>
     *
     * @param page 页面筛选条件实体（可为 {@code null}；有效过滤字段为 {@code pageName}、{@code pageSlug}、{@code status}）
     * @return 按 {@code page_id ASC} 排序的 {@link CmsPage} 列表；无匹配记录时返回空列表
     */
    List<CmsPage> selectPageList(CmsPage page);

    /**
     * 新增官网页面定义记录并回填自增主键。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsPageMapper.xml#insertPage}，向 {@code doupi_cms_page} 写入 {@code page_slug}、{@code page_name}、
     *       {@code seo_title}、{@code seo_keywords}、{@code seo_description}、{@code status} 及 {@code create_time = sysdate()}；</li>
     *   <li>配置 {@code useGeneratedKeys="true" keyProperty="pageId"}，插入成功后自动回填数据库生成的 {@code pageId}，
     *       以便上游在同一事务内紧接着执行公开态发布逻辑。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.insertPage} 标注了
     * {@code @Transactional}（若 {@code status="0"} 则同事务调用 {@code PublicCmsMapper.publishPage}），
     * 权限由 {@code CmsPageBuilderController.addPage} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>{@code page_slug} 存在表级唯一索引 {@code uk_slug}，重复创建相同路由会抛出 {@code DuplicateKeyException}；</li>
     *   <li>{@code page_slug} 与 {@code page_name} 为 {@code NOT NULL} 字段，传入 {@code null} 或超长会触发 {@code DataIntegrityViolationException}；</li>
     *   <li>注意 XML 未对 {@code status} 使用 {@code coalesce}，若传入 {@code null} 会直接写入 {@code NULL} 而非触发列默认值 {@code '0'}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /cms/builder/pages}（{@code CmsPageBuilderController.addPage}） → {@code CmsPageBuilderServiceImpl.insertPage}（{@code @Transactional}） → {@code CmsPageMapper.insertPage}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsPageMapper.xml#insertPage}</li>
     *   <li>下游交互：向 MySQL 表 {@code doupi_cms_page} 执行 {@code INSERT} 写入</li>
     *   <li>返回流向：返回受影响行数并回填 {@code page.pageId} 给 {@code CmsPageBuilderServiceImpl.insertPage}（用于条件触发 {@code publishPage}），最终由 {@code CmsPageBuilderController.addPage} 经 {@code toAjax(rows)} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param page 待新增的页面定义实体（{@code pageSlug} 必填且全表唯一，{@code pageName} 必填；插入成功后 {@code pageId} 会自动回填）
     * @return 数据库受影响的行数（正常插入成功返回 {@code 1}）
     */
    int insertPage(CmsPage page);

    /**
     * 根据页面主键 ID 选择性更新页面定义、SEO 元信息及发布状态。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsPageMapper.xml#updatePage}，使用 {@code <set>} 动态拼装更新子句；</li>
     *   <li>{@code pageSlug}、{@code pageName}、{@code status} 在非 {@code null} 且非空串时更新；
     *       {@code seoTitle}、{@code seoKeywords}、{@code seoDescription} 在非 {@code null} 时更新（支持传入空串清空 SEO 配置）；</li>
     *   <li>始终刷新 {@code update_time = sysdate()}，按 {@code where page_id = #{pageId}} 定位目标页面。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.updatePage} 标注了
     * {@code @Transactional}（依次完成失效旧公开态、更新页面、已发布状态下对齐区块修订与发布、驱逐页面 Redis 缓存），
     * 权限由 {@code CmsPageBuilderController.editPage} 与 {@code publishPage} 的
     * {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code page.pageId} 为 {@code null} 或对应页面不存在时，更新 0 行并返回 {@code 0}；</li>
     *   <li>若修改后的 {@code pageSlug} 与其他页面冲突，触发唯一索引异常 {@code DuplicateKeyException}；</li>
     *   <li>当前 SQL 未包含 {@code version} 乐观锁条件，并发编辑采用后写覆盖策略。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code PUT /cms/builder/pages}（{@code CmsPageBuilderController.editPage}） → {@code CmsPageBuilderServiceImpl.updatePage}（{@code @Transactional}） → {@code CmsPageMapper.updatePage}；
     *     <br>2）{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController.publishPage}，将 {@code status} 设为 {@code "0"}） → {@code CmsPageBuilderServiceImpl.updatePage}（{@code @Transactional}） → {@code CmsPageMapper.updatePage}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsPageMapper.xml#updatePage}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_page} 执行 {@code UPDATE} 操作</li>
     *   <li>返回流向：返回受影响行数给 {@code CmsPageBuilderServiceImpl.updatePage}（用于决定是否触发区块修订对齐、公开态发布及 Redis 缓存驱逐），最终由控制器返回 {@code AjaxResult}</li>
     * </ul>
     *
     * @param page 待更新的页面实体（{@code pageId} 必填；其余非空字段按动态 SQL 规则覆盖更新）
     * @return 数据库受影响的行数（命中目标行返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    int updatePage(CmsPage page);

    /**
     * 根据页面主键 ID 物理删除页面定义主记录。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsPageMapper.xml#deletePageById}；</li>
     *   <li>在 {@code doupi_cms_page} 表中按 {@code where page_id = #{pageId}} 执行单条物理删除。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.deletePageById} 标注了
     * {@code @Transactional}（在同一事务内先清理 Redis 缓存并调用 {@code CmsSectionMapper.deleteSectionsByPageId} 删除关联区块，
     * 再调用本方法删除页面主记录），权限由 {@code CmsPageBuilderController.removePage} 的
     * {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>数据库表未设外键级联删除，单独调用本方法会导致 {@code doupi_cms_section} 遗留孤儿区块，必须由上游 Service 在事务中先删子区块；</li>
     *   <li>当 {@code pageId} 为 {@code null} 或记录不存在时，删除 0 行并返回 {@code 0}；</li>
     *   <li>数据库异常时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController.removePage}） → {@code CmsPageBuilderServiceImpl.deletePageById}（{@code @Transactional}，先清缓存与子区块） → {@code CmsPageMapper.deletePageById}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsPageMapper.xml#deletePageById}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_page} 执行单条 {@code DELETE} 物理删除</li>
     *   <li>返回流向：返回受影响行数给 {@code CmsPageBuilderServiceImpl.deletePageById}，最终由 {@code CmsPageBuilderController.removePage} 经 {@code toAjax(rows)} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param pageId 待删除的页面主键 ID（对应列 {@code page_id}，通过 {@code @Param("pageId")} 绑定）
     * @return 数据库受影响的行数（成功删除返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    int deletePageById(@Param("pageId") Long pageId);
}
