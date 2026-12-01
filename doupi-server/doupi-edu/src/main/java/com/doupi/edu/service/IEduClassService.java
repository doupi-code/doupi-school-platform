package com.doupi.edu.service;

import java.util.List;
import com.doupi.edu.domain.EduClass;

/**
 * 班级档案业务服务接口。
 *
 * <p><b>所属分层：</b>Service 接口层（业务契约层），隶属于 {@code doupi-edu} 教务业务模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 定义校园「班级基础档案」主数据的标准管理契约，涵盖按主键查询详情、多条件检索有效班级列表、
 * 新增班级与修改班级（内置同年级下班级名称唯一性校验）、以及单条/批量逻辑删除能力。</p>
 *
 * <p><b>依赖的核心组件 / 模型 / 下游实现：</b></p>
 * <ul>
 *   <li>领域实体：{@link EduClass}（映射 {@code edu_class} 表，包含年级、班级名称、学生人数、班主任 ID 与姓名、删除标记等）。</li>
 *   <li>默认实现类：{@code com.doupi.edu.service.impl.EduClassServiceImpl}（依赖 {@code EduClassMapper} 与 {@code DateUtils}）。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 作为全校教务与行政办公的基础主数据服务，不仅服务于「班级档案管理」后台 CRUD 及 Excel 导出，
 * 还同时支撑校园运营数据大屏对全校班级规模、年级分布与在校生人数的统计汇总，以及领料、文印、教师、出库、用户等模块的班级下拉选单加载。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduClassController}：暴露 {@code /edu/class} 路由组下管理后台分页查询、导出、详情、新增、修改与批量逻辑删除接口。</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}：在 {@code buildScreenDataMap()} 中调用 {@code selectEduClassList}，支撑 {@code /screen/data} 与 {@code /screen/stream} SSE 实时大屏的班级及师生比指标聚合。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>实现类：{@code com.doupi.edu.service.impl.EduClassServiceImpl}。</li>
 *       <li>持久层：{@code com.doupi.edu.mapper.EduClassMapper} 及 XML 映射 {@code EduClassMapper.xml}。</li>
 *       <li>数据表：MySQL 表 {@code edu_class}（列表过滤 {@code del_flag = '0'}，删除将 {@code del_flag} 更新为 {@code '2'}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public interface IEduClassService 
{
    /**
     * 根据班级主键 ID 查询单个班级档案详情。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收班级主键 {@code classId}。</li>
     *   <li>委托持久层按 {@code class_id} 精确检索班级记录并返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读查询，实现类无 {@code @Transactional}）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduClassController#getInfo} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:class:query')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>注意底层 {@code EduClassMapper.xml#selectEduClassByClassId} 仅按主键匹配，未附加 {@code del_flag = '0'} 过滤，若传入已软删主键仍可查出历史记录。</li>
     *   <li>{@code classId} 为 {@code null} 或记录不存在时返回 {@code null}；数据库异常由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/class/{classId}} → {@code EduClassController#getInfo}。</li>
     *   <li>内部依赖：实现类 {@code EduClassServiceImpl#selectEduClassByClassId}。</li>
     *   <li>下游交互：{@code EduClassMapper#selectEduClassByClassId} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回 {@link EduClass} 至 Controller 包装为 {@code AjaxResult}，供管理后台编辑表单回显。</li>
     * </ul>
     *
     * @param classId 班级档案主键 ID
     * @return 对应的 {@link EduClass} 实体对象；查无记录时返回 {@code null}
     */
    public EduClass selectEduClassByClassId(Long classId);

    /**
     * 按动态条件查询有效班级档案列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>固定过滤未逻辑删除的记录（{@code del_flag = '0'}）。</li>
     *   <li>按 {@code grade}（年级精确）、{@code className}（班级名称模糊）、{@code studentNum}（人数精确）及 {@code headTeacher}（班主任模糊）动态组合条件查询。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：后台 {@code /edu/class/list} 校验 {@code edu:class:list}、{@code /export} 校验 {@code edu:class:export}；大屏 {@code /screen/data} 与 {@code /screen/stream} 公开聚合；实现类内部重名校验亦会直接调用本方法。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有条件属性均可空；受上游 {@code startPage()} 影响可自动分页。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>无匹配数据时返回空集合而非 {@code null}；{@code eduClass} 为空对象时返回全部有效班级。</li>
     *   <li>注意 {@code className} 在 SQL 中使用 {@code LIKE concat('%', #{className}, '%')} 模糊查询，实现类做同年级重名校验时会二次遍历比对。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/class/list}、{@code POST /edu/class/export}（{@code EduClassController}），{@code GET /screen/data}、{@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}），以及 {@code EduClassServiceImpl#checkGradeClassNameUnique}。</li>
     *   <li>内部依赖：实现类 {@code EduClassServiceImpl#selectEduClassList}。</li>
     *   <li>下游交互：{@code EduClassMapper#selectEduClassList} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回 {@code List<EduClass>} 至各调用方，用于分页表格、跨模块下拉选单、Excel 导出、重名校验及大屏师资班级规模聚合。</li>
     * </ul>
     *
     * @param eduClass 查询过滤条件实体，各条件字段均可选
     * @return 有效（未软删）的 {@link EduClass} 集合，无数据时返回空列表
     */
    public List<EduClass> selectEduClassList(EduClass eduClass);

    /**
     * 新增班级档案（含同年级班级名称唯一性校验）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@code checkGradeClassNameUnique} 校验同一 {@code grade} 下是否已存在冲突的 {@code className}。</li>
     *   <li>初始化逻辑删除标记 {@code delFlag = "0"} 与创建时间 {@code createTime}。</li>
     *   <li>插入数据库并由 MyBatis 回填自增主键 {@code classId}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类未标注 {@code @Transactional}（先查询校验后单表插入）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduClassController#add} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:class:add')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，重名规则在实现类内校验。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：当同年级下存在相同或包含匹配且主键不同的有效班级时抛出（提示「【年级】下已存在班级名称【名称】！」）。</li>
     *   <li>若 {@code grade} 或 {@code className} 为 {@code null}，重名校验会直接跳过；极端并发下无数据库锁控制。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/class} → {@code EduClassController#add}。</li>
     *   <li>内部依赖：实现类 {@code EduClassServiceImpl#insertEduClass} → {@code checkGradeClassNameUnique}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code EduClassMapper#selectEduClassList} &amp; {@code EduClassMapper#insertEduClass} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回插入受影响行数至 Controller 经 {@code toAjax} 包装后响应前端。</li>
     * </ul>
     *
     * @param eduClass 待新增的班级档案实体，需包含 {@code grade}、{@code className} 等业务属性
     * @return 数据库插入影响行数（成功通常为 {@code 1}）
     */
    // 实现层会先执行同年级班级名称唯一性检查，冲突时抛出 ServiceException
    public int insertEduClass(EduClass eduClass);

    /**
     * 修改班级档案信息（含同年级班级名称唯一性校验）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@code checkGradeClassNameUnique} 校验修改后的 {@code (grade, className)} 是否与同年级其他有效班级（排除自身 {@code classId}）冲突。</li>
     *   <li>刷新 {@code updateTime} 为当前系统时间，按主键动态更新非空字段。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类未标注 {@code @Transactional}。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduClassController#edit} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:class:edit')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，必须携带有效 {@code classId}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：与同年级其他班级名称冲突时阻断更新。</li>
     *   <li>{@code classId} 为 {@code null} 或记录不存在时返回 {@code 0}；无乐观锁版本控制，并发更新采用后写覆盖语义。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/class} → {@code EduClassController#edit}。</li>
     *   <li>内部依赖：实现类 {@code EduClassServiceImpl#updateEduClass} → {@code checkGradeClassNameUnique}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code EduClassMapper#selectEduClassList} &amp; {@code EduClassMapper#updateEduClass} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回更新影响行数至 Controller 经 {@code toAjax} 返回前端刷新数据。</li>
     * </ul>
     *
     * @param eduClass 待更新的班级档案实体，必须包含主键 {@code classId}
     * @return 数据库更新影响行数（成功为 {@code 1}，未匹配为 {@code 0}）
     */
    public int updateEduClass(EduClass eduClass);

    /**
     * 批量逻辑删除班级档案。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收待删除的班级主键 ID 数组 {@code classIds}。</li>
     *   <li>委托 Mapper 执行批量软删除 {@code UPDATE edu_class SET del_flag = '2' WHERE class_id IN (...)}，保留历史关联外键快照。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，单条批量 {@code UPDATE} 原子执行。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduClassController#remove} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:class:remove')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>采用软删除（{@code del_flag = '2'}）避免领料流水、出库单或文印记录关联的历史班级 ID 悬空。</li>
     *   <li>空数组将导致动态 {@code IN ()} SQL 异常；主键不存在时返回 {@code 0}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/class/{classIds}} → {@code EduClassController#remove}。</li>
     *   <li>内部依赖：实现类 {@code EduClassServiceImpl#deleteEduClassByClassIds}。</li>
     *   <li>下游交互：{@code EduClassMapper#deleteEduClassByClassIds} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回更新行数至 Controller 经 {@code toAjax} 返回前端。</li>
     * </ul>
     *
     * @param classIds 需要逻辑删除的班级档案主键数组，非空且至少包含一个合法 ID
     * @return 受影响的数据库记录行数
     */
    // 软删除将 del_flag 置为 '2'，保留历史业务单据中的 class_id 关联可追溯性
    public int deleteEduClassByClassIds(Long[] classIds);

    /**
     * 逻辑删除单条班级档案信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收班级主键 {@code classId}。</li>
     *   <li>委托 Mapper 将目标记录的 {@code del_flag} 更新为 {@code '2'}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，单条 {@code UPDATE} 原子执行。</li>
     *   <li>权限校验：接口层无注解（当前 Controller 对外统一走批量逻辑删除入口，本方法作为标准单条契约保留）。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>{@code classId} 为 {@code null} 或记录不存在时返回 {@code 0}；不检查该班级是否仍被在用业务单据引用。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：当前暂无活跃 Controller 端点直接调用（{@code EduClassController} 使用 {@link #deleteEduClassByClassIds}），保留供内部调用。</li>
     *   <li>内部依赖：实现类 {@code EduClassServiceImpl#deleteEduClassByClassId}。</li>
     *   <li>下游交互：{@code EduClassMapper#deleteEduClassByClassId} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回更新受影响行数供调用方判断删除结果。</li>
     * </ul>
     *
     * @param classId 班级档案主键 ID
     * @return 受影响行数（命中为 {@code 1}，未命中为 {@code 0}）
     */
    public int deleteEduClassByClassId(Long classId);
}
