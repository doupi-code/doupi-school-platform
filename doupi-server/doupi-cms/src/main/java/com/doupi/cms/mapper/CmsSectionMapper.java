package com.doupi.cms.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.doupi.cms.domain.CmsSection;

/**
 * 官网页面动态区块数据访问接口。
 *
 * <p>所属模块：{@code doupi-cms}（校园官网可视化搭建与内容管理模块）
 * <p>所属分层：Mapper（数据访问层接口，由 MyBatis 动态代理生成实现，映射文件位于
 * {@code mapper/cms/CmsSectionMapper.xml}）
 * <p>核心职责：封装官网页面动态区块表 {@code doupi_cms_section} 的按页面查询（区分仅可见区块与后台全量区块）、
 * 单条主键查询、新增、选择性更新、单条物理删除及按页面批量物理删除操作。
 * <p>依赖组件与第三方库：
 * <ul>
 *   <li>MyBatis 3（通过 {@link Param} 绑定具名参数，并在 {@code CmsSectionMapper.xml} 中映射 {@code CmsSectionResult}）</li>
 *   <li>实体模型：{@link CmsSection}（承载所属页面 {@code pageId}、区块类型 {@code sectionType}、别名 {@code sectionName}、排序 {@code sortOrder}、可见性 {@code isVisible} 及结构化 JSON 内容 {@code contentData}）</li>
 *   <li>底层存储：MySQL 业务表 {@code doupi_cms_section}（InnoDB 引擎，自增主键 {@code section_id}，联合索引 {@code idx_page_order(page_id, sort_order)} 与 {@code idx_section_revision(page_id, revision, sort_order)}，{@code content_data} 为 {@code JSON NOT NULL} 列）</li>
 * </ul>
 * <p>业务定位与适用场景：作为官网“可视化页面搭建器（Page Builder）”的内容积木存储层，管理每个官网页面内由
 * {@code hero}、{@code results}、{@code intro}、{@code reasons}、{@code stories}、{@code faculty}、
 * {@code campus}、{@code news}、{@code rich_text}、{@code faq} 等类型区块组成的有序排版数据，
 * 同时支撑后台拖拽编排全量覆盖保存、单区块维护以及页面级联删除。
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.cms.service.impl.CmsPageBuilderServiceImpl}（注入为 {@code sectionMapper}，在页面详情加载、页面删除级联清理、动态区块增删改查、整页区块批量保存以及页面聚合渲染流程中调用）</li>
 *       <li>间接控制层入口：{@code com.doupi.cms.controller.CmsPageBuilderController}（后台接口 {@code GET/DELETE /cms/builder/pages/{pageId}}、{@code GET/PUT /cms/builder/pages/{pageId}/sections} 与 {@code POST /cms/builder/publish/{pageId}}）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>MyBatis Mapper XML：{@code doupi-cms/src/main/resources/mapper/cms/CmsSectionMapper.xml}</li>
 *       <li>数据库表：{@code doupi_cms_section}</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsSectionMapper
{
    /**
     * 根据页面 ID 查询该页面下所有可见的动态区块列表（按展示顺序升序排列）。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#selectSectionsByPageId}，复用 {@code selectSectionVo} 列清单；</li>
     *   <li>利用索引 {@code idx_page_order} 按 {@code where page_id = #{pageId} and is_visible = 1} 过滤出已启用的可见区块；</li>
     *   <li>按 {@code order by sort_order asc, section_id asc} 保证相同排序权重下的确定性顺序。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.selectSectionsByPageId(pageId, false)}
     * 与 {@code renderPage} 均为只读查询，未声明事务。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>自动排除 {@code is_visible = 0}（隐藏）的区块，专用于前台渲染或仅需可见区块的场景；</li>
     *   <li>当 {@code pageId} 为 {@code null} 或该页面无任何可见区块时，返回空列表（非 {@code null}）；</li>
     *   <li>数据库访问异常时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code CmsPageBuilderServiceImpl.selectSectionsByPageId(pageId, false)} → {@code CmsSectionMapper.selectSectionsByPageId}；
     *     <br>2）{@code CmsPageBuilderServiceImpl.renderPage}（页面聚合渲染回源组装可见区块） → {@code CmsSectionMapper.selectSectionsByPageId}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#selectSectionsByPageId}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_section}</li>
     *   <li>返回流向：返回有序可见 {@code List<CmsSection>} 给 {@code CmsPageBuilderServiceImpl}，用于构造页面渲染数据并写入 Redis 缓存</li>
     * </ul>
     *
     * @param pageId 所属页面主键 ID（对应列 {@code page_id}，通过 {@code @Param("pageId")} 绑定）
     * @return 该页面所有 {@code is_visible = 1} 的 {@link CmsSection} 列表（按 {@code sort_order ASC, section_id ASC} 排序）；无匹配数据时返回空列表
     */
    List<CmsSection> selectSectionsByPageId(@Param("pageId") Long pageId);

    /**
     * 根据页面 ID 查询该页面下全部动态区块列表（包含隐藏区块，供管理后台可视化编辑使用）。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#selectAllSectionsByPageId}，复用 {@code selectSectionVo} 列清单；</li>
     *   <li>按 {@code where page_id = #{pageId}} 查询该页面下全部区块（不过滤 {@code is_visible} 状态）；</li>
     *   <li>按 {@code order by sort_order asc, section_id asc} 返回完整排版序列，便于后台可视化画布展示及切换隐藏/显示。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；后台接口权限由 {@code CmsPageBuilderController.getPageDetail}、
     * {@code getPageSections}（{@code cms:config:list}）及 {@code publishPage}（{@code cms:config:edit}）上的
     * {@code @PreAuthorize} 控制。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>返回结果同时包含 {@code is_visible = 1} 与 {@code is_visible = 0} 的区块，不可直接未经筛选对外公开暴露；</li>
     *   <li>当 {@code pageId} 为 {@code null} 或页面尚未配置任何区块时，返回空列表（非 {@code null}）；</li>
     *   <li>数据库异常时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code GET /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController.getPageDetail}） → {@code CmsPageBuilderServiceImpl.selectPageById} → {@code CmsSectionMapper.selectAllSectionsByPageId}；
     *     <br>2）{@code POST /cms/builder/publish/{pageId}}（{@code CmsPageBuilderController.publishPage}） → {@code CmsPageBuilderServiceImpl.selectPageById} → {@code CmsSectionMapper.selectAllSectionsByPageId}；
     *     <br>3）{@code GET /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController.getPageSections}） → {@code CmsPageBuilderServiceImpl.selectSectionsByPageId(pageId, true)} → {@code CmsSectionMapper.selectAllSectionsByPageId}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#selectAllSectionsByPageId}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_section}</li>
     *   <li>返回流向：返回全量 {@code List<CmsSection>} 给 {@code CmsPageBuilderServiceImpl}，或填充至 {@code CmsPage.sections}，最终经控制器封装为 {@code AjaxResult} 供管理后台页面编辑器加载</li>
     * </ul>
     *
     * @param pageId 所属页面主键 ID（对应列 {@code page_id}，通过 {@code @Param("pageId")} 绑定）
     * @return 该页面全部 {@link CmsSection} 列表（含隐藏区块，按 {@code sort_order ASC, section_id ASC} 排序）；无记录时返回空列表
     */
    List<CmsSection> selectAllSectionsByPageId(@Param("pageId") Long pageId);

    /**
     * 根据区块主键 ID 查询单条动态区块记录。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#selectSectionById}，复用 {@code selectSectionVo} 列清单；</li>
     *   <li>按主键 {@code where section_id = #{sectionId}} 精确检索 {@code doupi_cms_section} 表；</li>
     *   <li>通过 {@code CmsSectionResult} 映射为 {@link CmsSection} 实体返回。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；当在 {@code updateSection} 与 {@code deleteSectionById} 内部调用时，
     * 加入上游 Service 方法的 {@code @Transactional} 事务上下文。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code sectionId} 为 {@code null} 或记录不存在时返回 {@code null}；</li>
     *   <li>在上游 {@code updateSection} 中用于校验目标区块是否存在及禁止跨页面迁移（若修改了 {@code pageId} 会抛出 422 {@code ServiceException}）；</li>
     *   <li>在上游 {@code deleteSectionById} 中用于删除前定位所属 {@code pageId}，以完成发布态失效与缓存驱逐。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code CmsPageBuilderServiceImpl.selectSectionById} → {@code CmsSectionMapper.selectSectionById}；
     *     <br>2）{@code CmsPageBuilderServiceImpl.updateSection}（{@code @Transactional}，更新前归属与存在性校验） → {@code CmsSectionMapper.selectSectionById}；
     *     <br>3）{@code CmsPageBuilderServiceImpl.deleteSectionById}（{@code @Transactional}，删除前获取 {@code pageId}） → {@code CmsSectionMapper.selectSectionById}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#selectSectionById}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code doupi_cms_section}</li>
     *   <li>返回流向：返回 {@link CmsSection} 给 {@code CmsPageBuilderServiceImpl}，供单条读取返回或作为更新/删除前的归属校验与缓存清理依据</li>
     * </ul>
     *
     * @param sectionId 区块主键 ID（对应列 {@code section_id}，通过 {@code @Param("sectionId")} 绑定）
     * @return 匹配的 {@link CmsSection} 实体；记录不存在时返回 {@code null}
     */
    CmsSection selectSectionById(@Param("sectionId") Long sectionId);

    /**
     * 插入一条新的页面动态区块记录并回填自增主键。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#insertSection}，向 {@code doupi_cms_section} 写入
     *       {@code page_id}、{@code section_type}、{@code section_name}、{@code sort_order}、{@code is_visible}、
     *       {@code content_data} 及 {@code create_time = sysdate()}；</li>
     *   <li>配置 {@code useGeneratedKeys="true" keyProperty="sectionId"}，插入后将数据库生成的自增主键回填至入参 {@code section.sectionId}。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.insertSection} 与
     * {@code batchSaveSections} 均标注了 {@code @Transactional}（保证失效发布态、清理/写入区块在单事务内原子提交），
     * 批量保存入口权限由 {@code CmsPageBuilderController.savePageSections} 的
     * {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>字段约束：{@code page_id}、{@code section_type}、{@code section_name}、{@code content_data} 在表中均为 {@code NOT NULL}，
     *       且 {@code content_data} 为 MySQL {@code JSON} 列；传入 {@code null} 或非法 JSON 字符串将抛出 {@code DataIntegrityViolationException} / {@code UncategorizedSQLException}；</li>
     *   <li>批量保存场景下由 {@code batchSaveSections} 统一重写 {@code pageId} 并从 {@code 1} 起递增分配 {@code sortOrder} 后循环调用本方法。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code PUT /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController.savePageSections}） → {@code CmsPageBuilderServiceImpl.batchSaveSections}（{@code @Transactional}，先清空旧区块再循环插入） → {@code CmsSectionMapper.insertSection}；
     *     <br>2）{@code CmsPageBuilderServiceImpl.insertSection}（{@code @Transactional}，先失效页面发布态，插入后清理缓存） → {@code CmsSectionMapper.insertSection}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#insertSection}</li>
     *   <li>下游交互：向 MySQL 表 {@code doupi_cms_section} 执行 {@code INSERT} 写入</li>
     *   <li>返回流向：返回受影响行数并回填 {@code section.sectionId} 给 {@code CmsPageBuilderServiceImpl}，随后由服务层触发页面 Redis 缓存驱逐，批量入口经控制器返回成功提示 {@code AjaxResult}</li>
     * </ul>
     *
     * @param section 待新增的动态区块实体（{@code pageId}、{@code sectionType}、{@code sectionName} 与合法 JSON 格式的 {@code contentData} 必填；成功后 {@code sectionId} 会被回填）
     * @return 数据库受影响的行数（正常插入成功返回 {@code 1}）
     */
    int insertSection(CmsSection section);

    /**
     * 根据区块主键 ID 选择性更新单个动态区块的属性与内容 JSON。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#updateSection}，使用 {@code <set>} 动态拼装待修改字段；</li>
     *   <li>{@code sectionType}、{@code sectionName}、{@code contentData} 在非 {@code null} 且非空串时更新，
     *       {@code sortOrder}、{@code isVisible} 在非 {@code null} 时更新；</li>
     *   <li>始终刷新 {@code update_time = sysdate()}，并按 {@code where section_id = #{sectionId}} 定位记录；</li>
     *   <li>SQL 刻意不更新 {@code page_id}，与服务层“禁止区块跨页面移动”的业务不变量保持一致。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.updateSection} 标注了
     * {@code @Transactional}（前置校验存在性与归属页面，先失效发布态、再更新区块并驱逐页面缓存）。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>当 {@code section.sectionId} 为 {@code null} 或记录不存在时返回 {@code 0}；</li>
     *   <li>当 {@code contentData} 非空但不是合法 JSON 字符串时，MySQL 校验失败并抛出 {@code DataIntegrityViolationException} / {@code UncategorizedSQLException}；</li>
     *   <li>当前 SQL 未携带 {@code version} 乐观锁条件，并发修改采用后写覆盖策略。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.updateSection}（{@code @Transactional}） → {@code CmsSectionMapper.updateSection}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#updateSection}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_section} 执行 {@code UPDATE} 操作</li>
     *   <li>返回流向：返回受影响行数给 {@code CmsPageBuilderServiceImpl.updateSection}，随后驱逐对应页面的 Redis 渲染缓存并向上层返回更新行数</li>
     * </ul>
     *
     * @param section 待更新的动态区块实体（{@code sectionId} 必填；其余非空字段按动态 SQL 规则覆盖更新，{@code pageId} 不会被修改）
     * @return 数据库受影响的行数（命中目标行返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    int updateSection(CmsSection section);

    /**
     * 根据区块主键 ID 物理删除单个动态区块。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#deleteSectionById}；</li>
     *   <li>在 {@code doupi_cms_section} 表中按 {@code where section_id = #{sectionId}} 执行单条物理删除。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；上游 {@code CmsPageBuilderServiceImpl.deleteSectionById} 标注了
     * {@code @Transactional}（删除前先查归属页面并失效页面发布态，删除后驱逐页面缓存）。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>物理删除不可逆；当 {@code sectionId} 为 {@code null} 或对应区块不存在时，删除 0 行并返回 {@code 0}；</li>
     *   <li>数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code CmsPageBuilderServiceImpl.deleteSectionById}（{@code @Transactional}） → {@code CmsSectionMapper.deleteSectionById}</li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#deleteSectionById}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_section} 执行单条 {@code DELETE} 物理删除</li>
     *   <li>返回流向：返回实际删除行数给 {@code CmsPageBuilderServiceImpl.deleteSectionById}，随后驱逐页面缓存并返回结果</li>
     * </ul>
     *
     * @param sectionId 待删除的区块主键 ID（对应列 {@code section_id}，通过 {@code @Param("sectionId")} 绑定）
     * @return 数据库受影响的行数（成功删除返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    int deleteSectionById(@Param("sectionId") Long sectionId);

    /**
     * 根据页面 ID 批量物理删除指定页面下的全部动态区块。
     *
     * <p>核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code CmsSectionMapper.xml#deleteSectionsByPageId}；</li>
     *   <li>利用索引 {@code idx_page_order} 按 {@code where page_id = #{pageId}} 一次性物理清空该页面下所有区块（含可见与隐藏区块）。</li>
     * </ol>
     * <p>事务 / 权限 / 校验标注：Mapper 接口层无 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous}
     * 或 {@code @Validated}/{@code @Valid} 注解；两个上游调用方法 {@code CmsPageBuilderServiceImpl.deletePageById}
     * 与 {@code batchSaveSections} 均标注了 {@code @Transactional}，权限由 {@code CmsPageBuilderController.removePage}
     * 与 {@code savePageSections} 的 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验并记录 {@code @Log} 审计日志。
     * <p>边界与异常场景处理：
     * <ul>
     *   <li>在页面整页排版覆盖保存（{@code batchSaveSections}）中，本方法必须在数据库事务内与后续 {@link #insertSection(CmsSection)} 组合执行，
     *       确保一旦任意新区块插入失败可整体回滚，避免页面区块被清空丢失；</li>
     *   <li>当 {@code pageId} 为 {@code null} 或该页面下原本无任何区块时，删除 0 行并返回 {@code 0}；</li>
     *   <li>数据库异常时抛出 {@code DataAccessException} 并触发上游事务回滚。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <br>1）{@code DELETE /cms/builder/pages/{pageId}}（{@code CmsPageBuilderController.removePage}） → {@code CmsPageBuilderServiceImpl.deletePageById}（{@code @Transactional}，删除页面前级联清空区块） → {@code CmsSectionMapper.deleteSectionsByPageId}；
     *     <br>2）{@code PUT /cms/builder/pages/{pageId}/sections}（{@code CmsPageBuilderController.savePageSections}） → {@code CmsPageBuilderServiceImpl.batchSaveSections}（{@code @Transactional}，全量覆盖排版前先清空原区块） → {@code CmsSectionMapper.deleteSectionsByPageId}
     *   </li>
     *   <li>内部依赖：直接委托 MyBatis {@code CmsSectionMapper.xml#deleteSectionsByPageId}</li>
     *   <li>下游交互：对 MySQL 表 {@code doupi_cms_section} 执行按 {@code page_id} 的批量 {@code DELETE} 物理删除</li>
     *   <li>返回流向：返回本次清空的区块总行数给 {@code CmsPageBuilderServiceImpl}（上游忽略具体计数，继续执行删主表或重建区块及清缓存流程）</li>
     * </ul>
     *
     * @param pageId 目标页面主键 ID（对应列 {@code page_id}，通过 {@code @Param("pageId")} 绑定）
     * @return 数据库实际删除的区块行数（该页面无区块时返回 {@code 0}）
     */
    int deleteSectionsByPageId(@Param("pageId") Long pageId);
}
