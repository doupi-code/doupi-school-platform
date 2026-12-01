package com.doupi.edu.mapper;

import java.util.List;
import com.doupi.edu.domain.EduClass;

/**
 * 班级档案 Mapper 数据访问接口（映射数据库表 {@code edu_class}）。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务管理模块）</p>
 * <p><b>所属分层：</b>Mapper（数据访问层 / DAO 接口）</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 定义学校行政教学班级主数据的持久化操作契约，具体 SQL 由 {@code mapper/edu/EduClassMapper.xml} 实现，
 * 负责班级档案的按主键查询、有效列表动态检索（过滤 {@code del_flag = '0'}）、新增（自增主键回填）、
 * 动态修改以及基于 {@code del_flag = '2'} 的单条/批量逻辑删除。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>MyBatis 持久化框架：通过接口代理绑定 {@code EduClassMapper.xml} 中的动态 SQL，配合 {@code EduClassResult} 完成列与实体属性映射。</li>
 *   <li>领域实体 {@link EduClass}：承载班级主键、所属年级、班级名称、在校人数、班主任 ID/姓名及逻辑删除标记 {@code delFlag} 等核心主数据字段。</li>
 *   <li>JDK 集合 {@link List}：承载班级列表查询结果集。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 作为全校教学班级的基础主数据访问入口，不仅服务于管理后台的班级档案维护、同年级班级重名校验与 Excel 导出，
 * 还跨业务支撑校园大屏的班级/学生规模统计、文印登记服务的班级名称与年级自动回填以及 OCR 意图解析的班级档案库加载。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduClassServiceImpl}：注入本接口并调用全部 6 个方法完成班级 CRUD 与 {@code checkGradeClassNameUnique} 唯一性校验；向上对接 {@code EduClassController}（{@code /edu/class/**}）与 {@code DoupiScreenController}（{@code /screen/data}、{@code /screen/stream}）。</li>
 *       <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}：可选注入（{@code @Autowired(required = false)}），在 {@code doInsertEduPrintRecord} 与 {@code updateEduPrintRecord} 中调用 {@link #selectEduClassByClassId(Long)} 自动回填文印单的班级名称与所属年级。</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl}：可选注入（{@code @Autowired(required = false)}），在私有方法 {@code getClasses()} 中调用 {@link #selectEduClassList(EduClass)} 加载有效班级列表。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML 映射：{@code doupi-edu/src/main/resources/mapper/edu/EduClassMapper.xml}（namespace 为 {@code com.doupi.edu.mapper.EduClassMapper}）。</li>
 *       <li>持久化实体：{@link com.doupi.edu.domain.EduClass}。</li>
 *       <li>数据库表：MySQL 表 {@code edu_class}（查询默认过滤 {@code del_flag = '0'}，删除采用置 {@code del_flag = '2'} 软删除以保护历史外键引用完整性）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public interface EduClassMapper 
{
    /**
     * 根据班级主键 ID 查询单个班级档案详情。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 {@code selectEduClassVo} 查询 {@code edu_class} 全字段。</li>
     *   <li>按 {@code where class_id = #{classId}} 精确检索并由 {@code EduClassResult} 映射为 {@link EduClass} 返回。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；接口层权限由 {@code EduClassController#getInfo} 校验，文印业务调用在对应 Service 事务或方法内执行。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>注意：</b>XML 查询仅按 {@code class_id} 主键过滤，未额外限制 {@code del_flag = '0'}，以便历史文印单等关联场景仍可查回已软删班级名称快照；若记录不存在或 {@code classId} 为 {@code null}，返回 {@code null}。</li>
     *   <li>数据库访问异常抛出 {@code DataAccessException} 由全局异常处理器统一处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/class/{classId}}（{@code EduClassController#getInfo}）→ {@code EduClassServiceImpl#selectEduClassByClassId} → 本方法。</li>
     *       <li>文印登记新增/修改流程（如 {@code EduPrintRecordController} → {@code EduPrintRecordServiceImpl#doInsertEduPrintRecord} / {@code updateEduPrintRecord}）→ 本方法（按 {@code classId} 补全 {@code className} 与 {@code grade}）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 XML 语句 {@code selectEduClassByClassId}、SQL 片段 {@code selectEduClassVo} 与 {@code EduClassResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回 {@link EduClass} 给管理端编辑回显或文印记录冗余字段回填逻辑。</li>
     * </ul>
     *
     * @param classId 班级档案主键 ID（对应 {@code edu_class.class_id}）
     * @return 匹配的 {@link EduClass} 实体对象；记录不存在或入参为 {@code null} 时返回 {@code null}
     */
    public EduClass selectEduClassByClassId(Long classId);

    /**
     * 按动态条件查询有效班级档案列表（自动排除已逻辑删除记录）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>展开 {@code selectEduClassVo} 查询列，并在 {@code <where>} 中固定追加 {@code del_flag = '0'} 过滤有效班级。</li>
     *   <li>按需追加动态条件：{@code grade} 与 {@code studentNum} 精确等值匹配，{@code className} 与 {@code headTeacher} 前后模糊匹配。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；分页拦截由 {@code EduClassController#list} 的 {@code startPage()} 控制。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若传入空对象 {@code new EduClass()} 或全空属性，将返回全校所有有效班级列表；若入参为 {@code null}，MyBatis 动态条件 {@code <if test="grade != null">} 会报错，调用方需传入非空 {@link EduClass} 实例。</li>
     *   <li><b>兼容提示：</b>{@code EduClassServiceImpl#checkGradeClassNameUnique} 复用本方法做重名检查时，由于 {@code class_name} 在 XML 中使用 {@code LIKE concat('%', ...)} 模糊匹配，若某班级名称是另一名称的子串，Service 层需注意精确判定或依赖外层过滤语义。</li>
     *   <li>无匹配数据时返回空集合 {@code List}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/class/list}（{@code EduClassController#list}）与 {@code POST /edu/class/export}（{@code EduClassController#export}）→ {@code EduClassServiceImpl#selectEduClassList} → 本方法。</li>
     *       <li>{@code POST /edu/class} / {@code PUT /edu/class} → {@code EduClassServiceImpl#insertEduClass} / {@code updateEduClass} → {@code checkGradeClassNameUnique} → 本方法。</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}）→ {@code EduClassServiceImpl#selectEduClassList} → 本方法。</li>
     *       <li>{@code EduOcrServiceImpl#getClasses}（内部班级档案加载辅助方法）→ 本方法。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 XML 语句 {@code selectEduClassList}、{@code selectEduClassVo} 与 {@code EduClassResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_class}（固定 {@code del_flag = '0'}）。</li>
     *   <li>返回流向：返回 {@code List<EduClass>} 给管理端表格/下拉框/导出、大屏年级人数聚合及重名校验逻辑。</li>
     * </ul>
     *
     * @param eduClass 班级档案查询过滤条件对象（不可为 {@code null}），支持 {@code grade}、{@code className}、{@code studentNum}、{@code headTeacher} 条件筛选
     * @return 有效 {@link EduClass} 集合；无匹配数据时返回空列表
     */
    public List<EduClass> selectEduClassList(EduClass eduClass);

    /**
     * 新增班级档案记录并回填数据库自增主键。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 动态 {@code <trim>} 拼接非空字段（其中 {@code grade}、{@code className}、{@code headTeacher} 额外要求非空串）。</li>
     *   <li>执行 {@code INSERT INTO edu_class}，并通过 {@code useGeneratedKeys="true"}、{@code keyProperty="classId"} 自动回填主键。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；上游 {@code EduClassServiceImpl#insertEduClass} 在写入前先调用 {@code checkGradeClassNameUnique} 校验同年级重名，并默认设置 {@code delFlag="0"} 与 {@code createTime}。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>因为先查后插且 Service 未加锁，极端并发同年级同名写入需依赖数据库唯一索引或业务重名提示防护；若违反非空/唯一约束将抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/class}（{@code EduClassController#add}）→ {@code EduClassServiceImpl#insertEduClass} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code insertEduClass}，回填 {@code eduClass.classId}。</li>
     *   <li>下游交互：向 MySQL 表 {@code edu_class} 插入新记录。</li>
     *   <li>返回流向：返回影响行数至 Service → Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param eduClass 待新增的班级档案实体（不可为 {@code null}）
     * @return 数据库受影响行数（插入成功返回 {@code 1}）
     */
    public int insertEduClass(EduClass eduClass);

    /**
     * 根据主键 ID 动态更新班级档案信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 中 {@code <trim prefix="SET">} 动态更新非空属性（{@code grade} 与 {@code className} 仅在非空串时参与更新）。</li>
     *   <li>按 {@code where class_id = #{classId}} 执行更新。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；上游 {@code EduClassServiceImpl#updateEduClass} 先做同年级重名检查（排除自身 {@code classId}）并刷新 {@code updateTime}。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code classId} 为 {@code null} 或记录不存在，返回受影响行数 {@code 0}；{@code headTeacher} 传入空串 {@code ""} 时会清空数据库中的班主任姓名列，而传入 {@code null} 则保持原值不变。</li>
     *   <li>未启用乐观锁版本控制，并发编辑按最后提交生效。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/class}（{@code EduClassController#edit}）→ {@code EduClassServiceImpl#updateEduClass} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code updateEduClass}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code edu_class} 指定主键记录。</li>
     *   <li>返回流向：返回影响行数至 Service → Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param eduClass 待更新的班级档案实体（必须含有效 {@code classId}，不可为 {@code null}）
     * @return 数据库受影响行数（命中更新返回 {@code 1}，未匹配返回 {@code 0}）
     */
    public int updateEduClass(EduClass eduClass);

    /**
     * 根据班级主键 ID 逻辑删除单条班级档案（将 {@code del_flag} 置为 {@code '2'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>执行 {@code update edu_class set del_flag = '2' where class_id = #{classId}} 软删除语句，保留历史记录供关联单据回溯。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>采用软删除而非物理删除，防止文印记录、领料流水、出库单等关联的 {@code class_id} 悬空。</li>
     *   <li>若 {@code classId} 为 {@code null} 或不存在，影响行数为 {@code 0}；重复逻辑删除仍会匹配原行并返回 {@code 1}（幂等）。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduClassServiceImpl#deleteEduClassByClassId}（Service 层单条逻辑删除方法，当前 Controller 层统一暴露批量删除端点）→ 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteEduClassByClassId}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code edu_class} 的 {@code del_flag} 字段为 {@code '2'}。</li>
     *   <li>返回流向：返回更新行数至 {@code EduClassServiceImpl}。</li>
     * </ul>
     *
     * @param classId 待逻辑删除的班级档案主键 ID
     * @return 数据库受影响行数（命中返回 {@code 1}，不存在返回 {@code 0}）
     */
    public int deleteEduClassByClassId(Long classId);

    /**
     * 根据班级主键 ID 数组批量逻辑删除班级档案（将 {@code del_flag} 批量置为 {@code '2'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 中 {@code <foreach collection="array">} 拼接 {@code IN (...)} 条件，将目标班级的 {@code del_flag} 统一更新为 {@code '2'}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；接口鉴权与操作日志由 {@code EduClassController#remove} 负责。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界：</b>XML 中未对空数组做判空防护，若传入 {@code null} 或空数组将引发 SQL 语法异常，须由上层路径绑定保证至少传入 1 个班级 ID。</li>
     *   <li>逻辑删除后，{@link #selectEduClassList(EduClass)} 自动屏蔽已删班级，而 {@link #selectEduClassByClassId(Long)} 仍可读取历史快照。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/class/{classIds}}（{@code EduClassController#remove}）→ {@code EduClassServiceImpl#deleteEduClassByClassIds} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteEduClassByClassIds}。</li>
     *   <li>下游交互：批量更新 MySQL 表 {@code edu_class} 的 {@code del_flag = '2'}。</li>
     *   <li>返回流向：返回实际受影响行数至 Service → Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param classIds 待逻辑删除的班级主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 数据库受影响行数（成功软删除的班级条数）
     */
    public int deleteEduClassByClassIds(Long[] classIds);
}
