package com.doupi.cms.mapper;

import java.util.List;
import com.doupi.cms.domain.CmsFacility;

/**
 * 官网校园设施 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（官网门户内容管理模块）
 * <p><b>所属分层：</b>Mapper（MyBatis 数据访问层）
 * <p><b>核心职责：</b>负责官网校园环境与硬件场馆设施表（{@code doupi_cms_facility}）的持久化增删改查操作，
 * 实现业务实体 {@link CmsFacility} 与数据库表记录的双向映射。
 * <p><b>核心依赖：</b>
 * <ul>
 *     <li>数据实体：{@link CmsFacility}（承载设施编号、场馆名称、标签、所属分区、占地面积、详细介绍、实景图 URL、显隐状态与排序等字段）</li>
 *     <li>SQL 映射文件：{@code src/main/resources/mapper/cms/CmsFacilityMapper.xml}（封装动态条件过滤、默认值生成及批量删除 SQL）</li>
 *     <li>基础框架：MyBatis Mapper 代理扫描机制</li>
 * </ul>
 * <p><b>业务定位与适用场景：</b>同时支撑校园官网管理后台对校园建筑/场馆图文介绍的维护，
 * 以及官网公共门户“校园环境/硬件设施”展示页的分区筛选与有序展示。
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（直接注入并调用本接口除 {@code deleteFacilityById} 外的全部方法）</li>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}（管理后台 {@code /cms/facility/**} 全量 CRUD 接口）</li>
 *             <li>{@code com.doupi.cms.controller.CmsPublicController}（公共门户 {@code GET /api/public/v1/cms/facilities} 仅调用 {@link #selectFacilityList(CmsFacility)}）</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>MyBatis XML 映射：{@code mapper/cms/CmsFacilityMapper.xml}（namespace 为 {@code com.doupi.cms.mapper.CmsFacilityMapper}）</li>
 *             <li>数据库表：{@code doupi_cms_facility}（MySQL 校园设施主表）</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsFacilityMapper 
{
    /**
     * 按主键 ID 精确查询单个校园设施详情
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>复用 XML 公共查询片段 {@code selectFacilityVo}，读取 {@code doupi_cms_facility} 表全部业务字段。</li>
     *     <li>通过 {@code where facility_id = #{facilityId}} 精确检索单条设施记录并映射为 {@link CmsFacility}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及校验注解；上游 {@code CmsPortalController.getFacility}
     * 通过 {@code @PreAuthorize("@ss.hasPermi('cms:facility:list')")} 执行后台权限控制。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code facilityId} 为 {@code null} 或目标记录不存在时返回 {@code null}。</li>
     *     <li>数据库访问异常时由 MyBatis/Spring 封装为 {@code DataAccessException} 向上传播。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /cms/facility/{facilityId}}（{@code CmsPortalController#getFacility}）
     *         → {@code CmsPortalServiceImpl#selectFacilityById(Long)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsFacilityMapper.xml#selectFacilityById}、{@code selectFacilityVo} 与 {@code CmsFacilityResult}</li>
     *     <li>下游交互：执行 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_facility}</li>
     *     <li>返回流向：返回 {@link CmsFacility} 至 {@code CmsPortalServiceImpl}，最终封装为 {@code AjaxResult} 供后台设施编辑页回显</li>
     * </ul>
     *
     * @param facilityId 校园设施主键 ID，对应表列 {@code facility_id}
     * @return 匹配的 {@link CmsFacility} 实体对象；不存在时返回 {@code null}
     */
    // 单条详情查询：供管理后台设施编辑弹窗回显完整图文介绍与属性
    public CmsFacility selectFacilityById(Long facilityId);

    /**
     * 按名称、所属分区与显隐状态动态查询校园设施列表
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>复用 {@code selectFacilityVo} 动态拼接 {@code <where>} 过滤条件：
     *         {@code name} 采用 {@code LIKE concat('%', #{name}, '%')} 模糊匹配；
     *         {@code zone}（教学/运动/生活/生态）与 {@code status}（{@code 0}-正常、{@code 1}-隐藏）均采用等值精确匹配。</li>
     *     <li>结果集固定按 {@code sort_order asc, facility_id asc} 升序排列，确保场馆卡片按预设导览顺序稳定展示。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游存在两类访问入口：
     * 后台 {@code CmsPortalController.listFacility} 校验 {@code cms:facility:list} 权限；
     * 官网公开接口 {@code CmsPublicController.getFacilities} 免登录开放，并在调用前强制设置 {@code facility.setStatus("0")}，确保仅返回对外可见的正常设施。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>入参 {@code facility} 必须为非空实体实例（内部筛选字段均允许为 {@code null} 或空串，缺省时不做过滤）；若传入 {@code null} 将引发 OGNL 解析异常。</li>
     *     <li>无匹配记录时返回空集合（非 {@code null}）；底层 SQL 或连接故障时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <br>1) 后台管理：{@code GET /cms/facility/list}（{@code CmsPortalController#listFacility}）→ {@code CmsPortalServiceImpl#selectFacilityList(CmsFacility)} → 本方法
     *         <br>2) 官网公开：{@code GET /api/public/v1/cms/facilities}（{@code CmsPublicController#getFacilities}）→ {@code CmsPortalServiceImpl#selectFacilityList(CmsFacility)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsFacilityMapper.xml#selectFacilityList}、{@code selectFacilityVo} 与 {@code CmsFacilityResult}</li>
     *     <li>下游交互：执行动态 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_facility}</li>
     *     <li>返回流向：后台链路经 {@code getDataTable} 包装为 {@code TableDataInfo}；公开门户链路经 {@code AjaxResult} 返回官网校园设施画廊组件渲染</li>
     * </ul>
     *
     * @param facility 查询条件封装对象，可选筛选字段包括 {@code name}（模糊）、{@code zone}（精确）、{@code status}（精确）
     * @return 按 {@code sort_order ASC, facility_id ASC} 排序的校园设施列表；无数据时返回空集合
     */
    // 同时支撑后台运营管理与官网公开展示：公开入口通过前置强制 status=0 实现与隐藏设施的隔离
    public List<CmsFacility> selectFacilityList(CmsFacility facility);

    /**
     * 新增一条校园设施记录并回填自增主键
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>向 {@code doupi_cms_facility} 插入设施编号、名称、标签、分区、面积、详情、实景图、状态与排序等字段，{@code create_time} 写入 {@code sysdate()}。</li>
     *     <li>对缺省字段通过数据库 {@code coalesce} 自动补全默认值：
     *         {@code facilityCode} 为空时自动生成 {@code concat('f-', uuid_short())} 唯一编码；
     *         {@code tag} 默认 {@code '核心设施'}；
     *         {@code zone} 默认 {@code '教学'}；
     *         {@code status} 默认 {@code '0'}（正常展示）；
     *         {@code sortOrder} 默认 {@code 0}。</li>
     *     <li>XML 配置 {@code useGeneratedKeys="true" keyProperty="facilityId"}，插入后自动回填自增主键至 {@code facility.facilityId}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及校验注解；上游 {@code CmsPortalController.addFacility}
     * 声明了 {@code @PreAuthorize("@ss.hasPermi('cms:facility:add')")} 与 {@code @Log} 审计日志注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>入参 {@code facility} 不可为 {@code null}；若自定义传入的 {@code facilityCode} 与现有唯一约束冲突或字段超长，将抛出 {@code DataIntegrityViolationException} 等 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /cms/facility}（{@code CmsPortalController#addFacility}）
     *         → {@code CmsPortalServiceImpl#insertFacility(CmsFacility)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsFacilityMapper.xml#insertFacility}（启用自增主键回填与 {@code uuid_short()} 编码兜底）</li>
     *     <li>下游交互：执行 {@code INSERT} 写入 MySQL 表 {@code doupi_cms_facility}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl}，最终经 {@code CmsPortalController#toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param facility 待新增的校园设施实体；执行成功后自增主键将回填至 {@code facilityId}
     * @return 数据库受影响行数（新增成功返回 {@code 1}）
     */
    // 插入时在 SQL 层对编码、标签、分区与状态提供默认值，兼容后台简化录入表单
    public int insertFacility(CmsFacility facility);

    /**
     * 按主键动态更新校园设施记录
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>通过 XML 中 {@code <set>} 动态拼接更新字段：
     *         {@code facilityCode}、{@code name} 仅在非 {@code null} 且非空串时更新（保护核心标识不被误清空）；
     *         {@code tag}、{@code zone}、{@code area}、{@code detail}、{@code imageUrl}、{@code status}、{@code sortOrder} 在非 {@code null} 时更新。</li>
     *     <li>强制将 {@code update_time} 刷新为 {@code sysdate()}，并按 {@code where facility_id = #{facilityId}} 定位更新目标行。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游 {@code CmsPortalController.editFacility}
     * 标注了 {@code @PreAuthorize("@ss.hasPermi('cms:facility:edit')")} 与 {@code @Log} 注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code facility.facilityId} 为 {@code null} 或对应记录不存在时返回 {@code 0}；并发更新遵循最后提交覆盖策略。</li>
     *     <li>若更新 {@code facilityCode} 违反唯一约束或字段超长，将向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /cms/facility}（{@code CmsPortalController#editFacility}）
     *         → {@code CmsPortalServiceImpl#updateFacility(CmsFacility)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsFacilityMapper.xml#updateFacility}</li>
     *     <li>下游交互：执行动态 {@code UPDATE} 更新 MySQL 表 {@code doupi_cms_facility}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl}，最终经 {@code toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param facility 待更新的校园设施实体，必须携带有效 {@code facilityId}，其余非空属性按需覆盖
     * @return 数据库受影响行数（命中更新返回 {@code 1}，主键不存在返回 {@code 0}）
     */
    // 选择性字段更新：支持单独修改显隐状态、调整排序或更新实景图，避免覆盖未提交字段
    public int updateFacility(CmsFacility facility);

    /**
     * 按主键 ID 物理删除单条校园设施记录
     *
     * <p><b>核心逻辑：</b>直接执行 {@code delete from doupi_cms_facility where facility_id = #{facilityId}}，从数据库物理移除单条设施记录。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及权限注解；若未来独立接入接口，需由上游补齐权限校验与操作日志审计。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code facilityId} 为 {@code null} 或目标记录不存在时返回 {@code 0}；数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：当前项目代码中暂无直接调用方（管理后台统一通过批量删除 {@link #deleteFacilityByIds(Long[])} 执行删除，本方法作为标准单条删除能力预留）</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsFacilityMapper.xml#deleteFacilityById}</li>
     *     <li>下游交互：执行 {@code DELETE} 物理删除 MySQL 表 {@code doupi_cms_facility} 指定行</li>
     *     <li>返回流向：返回受影响行数（{@code 0} 或 {@code 1}）给未来调用方</li>
     * </ul>
     *
     * @param facilityId 待删除的校园设施主键 ID，对应表列 {@code facility_id}
     * @return 数据库受影响行数（删除成功返回 {@code 1}，未命中返回 {@code 0}）
     */
    // 预留单条物理删除入口：与批量删除方法成对声明，保持模块内 Mapper 接口规范统一
    public int deleteFacilityById(Long facilityId);

    /**
     * 按主键 ID 数组批量物理删除校园设施记录
     *
     * <p><b>核心逻辑：</b>通过 XML 中 {@code <foreach collection="array">} 拼接 {@code IN (...)} 主键列表，
     * 一次性物理删除 {@code doupi_cms_facility} 表中所有匹配的设施记录。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及权限注解；上游 {@code CmsPortalController.removeFacility}
     * 标注了 {@code @PreAuthorize("@ss.hasPermi('cms:facility:remove')")} 与 {@code @Log} 审计注解，
     * {@code CmsPortalServiceImpl.deleteFacilityByIds} 负责调用前空数组防护。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li><b>重要防御要求：</b>XML 未对空数组做判空包裹，直接传入 {@code null} 或长度为 0 的数组将生成非法 SQL {@code in ()} 并抛出 {@code BadSqlGrammarException}；
     *         上游 {@code CmsPortalServiceImpl#deleteFacilityByIds} 已前置拦截并短路返回 {@code 0}。</li>
     *     <li>数组中存在无效 ID 时仅删除存在的记录并返回实际删除总数；数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code DELETE /cms/facility/{facilityIds}}（{@code CmsPortalController#removeFacility}）
     *         → {@code CmsPortalServiceImpl#deleteFacilityByIds(Long[])} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsFacilityMapper.xml#deleteFacilityByIds}</li>
     *     <li>下游交互：执行批量 {@code DELETE} 物理删除 MySQL 表 {@code doupi_cms_facility} 匹配行</li>
     *     <li>返回流向：实际删除行数返回至 {@code CmsPortalServiceImpl}，最终经 {@code toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param facilityIds 待删除的校园设施主键 ID 数组，必须为非空且至少包含 1 个有效元素
     * @return 数据库实际删除的记录总数
     */
    // 采用 Long[] 数组入参以直接承接 Controller 路径数组参数，并与 XML collection="array" 绑定保持一致
    public int deleteFacilityByIds(Long[] facilityIds);
}
