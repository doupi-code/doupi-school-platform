package com.doupi.recruit.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.doupi.recruit.domain.DoupiRecruitAppointment;

/**
 * 访校预约 Mapper 数据访问接口（绑定 XML：{@code DoupiRecruitAppointmentMapper.xml}）
 * <p>
 * 所属分层：Mapper（持久层 / MyBatis 数据访问映射接口）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>负责招生访校预约主表 {@code doupi_recruit_appointment} 的持久化映射与统计聚合查询，涵盖按主键/预约单号/核销码单条查询、多条件列表查询、状态/年级/日期维度统计聚合，以及传统 CRUD 写操作映射定义。</li>
 *     <li>在列表检索与统计聚合查询中复用 XML 公共片段 {@code staffScope}，配合上层传入的员工权限范围参数及 {@code recruit_campus_scope} 校区权限映射表，实现行级数据隔离过滤。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>MyBatis 映射引擎与 {@link Param} 注解：将接口方法与 {@code DoupiRecruitAppointmentMapper.xml} 中的 SQL 语句及 {@code DoupiRecruitAppointmentResult} 结果集绑定，其中 {@code @Param("params")} 显式对齐共享权限片段的 OGNL 取值路径。</li>
 *     <li>{@link DoupiRecruitAppointment}：访校预约实体对象，承载查询过滤条件、列表/详情返回值及新增/更新字段；其继承的 {@code params} 容器用于透传 {@code allCampuses}、{@code staffUser}、{@code scopeDepartments} 行权限上下文。</li>
 *     <li>PageHelper 分页插件（隐式拦截协作）：当上层控制器开启 {@code startPage()} 时，自动拦截 {@code selectDoupiRecruitAppointmentList} 生成分页与总条数统计 SQL。</li>
 *     <li>{@link List}、{@link Map}：JDK 集合类型，分别承载多行预约记录及 {@code countBy*} 聚合查询的键值对结果。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>管理后台「访校预约管理」列表分页、Excel 全量台账导出与预约详情回显。</li>
 *     <li>管理后台「招生数据看板」与校园运营大屏实时监控的预约流水与多维统计汇总。</li>
 *     <li>微信小程序端教职工工作台（管理员预约列表、预约详情查看、现场到校核销前置查询、待办消息与个人中心统计）。</li>
 *     <li>注意：旧通用增删改写方法（{@code insert*}、{@code update*}、{@code delete*}）已在 {@code DoupiRecruitAppointmentServiceImpl} 中受控停用或切换至 {@code RecruitLegacyWriteService} 状态机，本接口保留其定义以维持与既有 XML 映射的兼容性。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>直接调用方：{@code DoupiRecruitAppointmentServiceImpl}（{@code IDoupiRecruitAppointmentService} 实现类）。</li>
 *             <li>间接上游入口：
 *                 <ul>
 *                     <li>{@code DoupiRecruitAppointmentController}（{@code GET /recruit/appointment/list}、{@code POST /recruit/appointment/export}、{@code GET /recruit/appointment/{appointmentId}}）。</li>
 *                     <li>{@code DoupiRecruitDashboardController}（{@code GET /recruit/dashboard/stats}）。</li>
 *                     <li>{@code DoupiScreenController}（{@code GET /screen/data}、{@code GET /screen/stream}）。</li>
 *                     <li>微信业务处理器：{@code AppointmentAdminListHandler}、{@code AppointmentListHandler}、{@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}、{@code TeacherStatsHandler}、{@code MessageHandler}、{@code UserProfileHandler}。</li>
 *                 </ul>
 *             </li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据表：
 *         <ul>
 *             <li>XML 映射文件：{@code resources/mapper/recruit/DoupiRecruitAppointmentMapper.xml}。</li>
 *             <li>底层数据库表：{@code doupi_recruit_appointment}（主表）、{@code recruit_campus_scope}（员工部门关联校区权限子查询表）。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface DoupiRecruitAppointmentMapper 
{
    /**
     * 根据预约主键 ID 查询访校预约详情
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过 MyBatis 预编译参数 {@code #{appointmentId}} 精确匹配 {@code doupi_recruit_appointment.appointment_id}；</li>
     *     <li>引用 {@code selectDoupiRecruitAppointmentVo} 投影全部基础业务及审计列，并由 {@code DoupiRecruitAppointmentResult} 映射为 {@link DoupiRecruitAppointment} 实例。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentById} 已标注 {@code @Transactional} 并预先调用 {@code RecruitLegacyWriteService#requireRead} 完成记录行锁校验与校区数据权限判定。<br>
     * 边界与异常处理：若 {@code appointmentId} 为 {@code null} 或库中无对应主键记录，则 SQL 返回空结果集，方法返回 {@code null}；数据库连接或 SQL 执行异常将抛出 {@code PersistenceException}（经 Spring 包装为 {@code DataAccessException}）。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitAppointmentController#getInfo}（{@code GET /recruit/appointment/{appointmentId}}）、{@code AppointmentDetailHandler#handle} → {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentById(Long)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#selectDoupiRecruitAppointmentById}（复用 {@code selectDoupiRecruitAppointmentVo} 片段与 {@code DoupiRecruitAppointmentResult} 映射）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_appointment}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitAppointment} 单条实体至 {@code DoupiRecruitAppointmentServiceImpl}，最终经 Controller 封装为 {@code AjaxResult} 或经 Handler 返回给小程序端。</li>
     * </ul>
     *
     * @param appointmentId 访校预约主键 ID，对应表字段 {@code doupi_recruit_appointment.appointment_id}（建议非空正整数）
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体对象；未查询到匹配记录时返回 {@code null}
     */
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentById(Long appointmentId);

    /**
     * 根据预约业务单号精确查询访校预约详情
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过预编译参数 {@code #{appointmentNo}} 精确匹配 {@code doupi_recruit_appointment.appointment_no}；</li>
     *     <li>投影全量预约字段并封装为 {@link DoupiRecruitAppointment} 返回。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentByNo} 在 {@code @Transactional} 下先校验证工权限 {@code recruit:appointment:query}，并在查得非空记录后再次调用 {@code requireRead} 校验校区归属。<br>
     * 边界与异常处理：若 {@code appointmentNo} 为 {@code null}、空串或无匹配记录，则返回 {@code null}；若底层表未加唯一约束且存在重复单号，MyBatis 单行查询将抛出 {@code TooManyResultsException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentDetailHandler#handle} → {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentByNo(String)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#selectDoupiRecruitAppointmentByNo}（复用 {@code selectDoupiRecruitAppointmentVo} 与 {@code DoupiRecruitAppointmentResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_appointment}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitAppointment} 至 {@code DoupiRecruitAppointmentServiceImpl} 校验权限后，交付 {@code AppointmentDetailHandler} 渲染详情。</li>
     * </ul>
     *
     * @param appointmentNo 预约业务单号，对应表字段 {@code doupi_recruit_appointment.appointment_no}
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体对象；不存在时返回 {@code null}
     */
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByNo(String appointmentNo);

    /**
     * 根据到校核销码精确查询访校预约详情
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过预编译参数 {@code #{checkInCode}} 精确匹配 {@code doupi_recruit_appointment.check_in_code}；</li>
     *     <li>返回对应的完整预约记录供核销前预览或核销后状态回查。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentByCheckInCode} 在 {@code @Transactional} 下预先校验 {@code recruit:verify:edit} 权限并在查得结果后执行行级读取权限校验。<br>
     * 边界与异常处理：若 {@code checkInCode} 为 {@code null} 或未命中记录返回 {@code null}；若历史数据存在重复核销码则单行查询会抛出 {@code TooManyResultsException}（注：正式核销流转由 {@code RecruitLegacyWriteMapper#idsByCode} 负责判重）。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code TeacherVerifyHandler#handle}（核销前查询与核销后回查）→ {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentByCheckInCode(String)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#selectDoupiRecruitAppointmentByCheckInCode}（复用 {@code selectDoupiRecruitAppointmentVo} 与 {@code DoupiRecruitAppointmentResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_appointment}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitAppointment} 至 {@code DoupiRecruitAppointmentServiceImpl}，最终传递至 {@code TeacherVerifyHandler} 组装核销结果视图。</li>
     * </ul>
     *
     * @param checkInCode 到校核销凭证码，对应表字段 {@code doupi_recruit_appointment.check_in_code}
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体对象；无匹配记录时返回 {@code null}
     */
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByCheckInCode(String checkInCode);

    /**
     * 按条件及员工校区数据范围查询访校预约列表
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>强制嵌入 {@code <include refid="staffScope"/>} 行级权限片段：当 {@code params.allCampuses == true} 时放行全校区（{@code AND 1=1}）；否则仅允许查看 {@code assigned_teacher_user_id = #{params.staffUser}} 或 {@code campus_id} 属于员工部门关联表 {@code recruit_campus_scope} 的记录；</li>
     *     <li>按入参非空字段动态拼接过滤条件：支持预约单号、家长姓名、家长电话、学生姓名模糊匹配（{@code LIKE concat('%', ...)}），以及状态、年级、校区 ID、访校日期、核销码、教师 ID、OpenID 精确匹配；</li>
     *     <li>按 {@code create_time DESC} 创建时间倒序返回结果（若上层调用了 {@code startPage()}，PageHelper 将自动改写为分页及总数查询）。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 数据范围参数由上游 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList} 通过 {@code RecruitLegacyWriteService#readScope} 注入到 {@code appointment.params} 中，并负责暂存/恢复 PageHelper 分页上下文以防范围子查询污染分页。<br>
     * 边界与异常处理：若 {@code appointment} 为 {@code null}，XML 中访问 {@code params.allCampuses} 将抛出 MyBatis OGNL 空指针/属性访问异常；当 {@code params.scopeDepartments} 为空集合时，自动跳过部门子查询分支仅按 {@code assigned_teacher_user_id} 过滤；无匹配数据时返回空集合 {@code []}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitAppointmentController#list}（{@code GET /recruit/appointment/list}）、{@code DoupiRecruitAppointmentController#export}（{@code POST /recruit/appointment/export}）、{@code DoupiScreenController}（{@code GET /screen/data}、{@code GET /screen/stream}）、{@code AppointmentAdminListHandler}、{@code AppointmentListHandler}、{@code MessageHandler}、{@code UserProfileHandler} → {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#selectDoupiRecruitAppointmentList}（引用 {@code selectDoupiRecruitAppointmentVo} 与 {@code staffScope}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_appointment}，并在非全校区权限下关联子查询 {@code recruit_campus_scope}。</li>
     *     <li>返回流向：返回 {@code List<DoupiRecruitAppointment>} 至服务层，供上层组装 {@code TableDataInfo} 分页表、导出 Excel 文件流或构建大屏与小程序列表响应。</li>
     * </ul>
     *
     * @param appointment 查询条件载体（不可为 {@code null}），除业务筛选属性外，其 {@code params} 映射中需由服务端预先填充 {@code allCampuses}、{@code staffUser}、{@code scopeDepartments}
     * @return 符合筛选与权限范围条件的预约实体列表（按创建时间倒序）；无数据时返回空 {@link List}
     */
    public List<DoupiRecruitAppointment> selectDoupiRecruitAppointmentList(DoupiRecruitAppointment appointment);

    /**
     * 新增访校预约记录（保留映射定义，旧后台/旧入口已停用）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>根据 {@code appointment} 中非空（部分文本列要求非空字符串）的属性动态拼接 {@code INSERT INTO doupi_recruit_appointment} 字段与占位符；</li>
     *     <li>自动将 {@code create_time} 设为数据库当前时间 {@code sysdate()}；</li>
     *     <li>开启 {@code useGeneratedKeys="true" keyProperty="appointmentId"}，插入成功后由 MyBatis 将自增主键回填到入参对象中。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当前业务策略下，{@code DoupiRecruitAppointmentServiceImpl#insertDoupiRecruitAppointment} 已直接拦截并抛出 409 {@code ServiceException}，不再触发本方法执行；若未来启用或被直接调用，传入 {@code null} 或缺失表必填列（如 {@code appointment_no} 等）将触发 {@code PersistenceException}/{@code DataIntegrityViolationException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前无活跃上游调用方（{@code DoupiRecruitAppointmentController#add} 与 {@code AppointmentCreateHandler#handle} 虽调用 {@code DoupiRecruitAppointmentServiceImpl#insertDoupiRecruitAppointment}，但服务层直接抛出 409 停用异常，未下穿至此方法；新预约创建已迁移至 {@code VisitorAppointmentService}）。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#insertDoupiRecruitAppointment}。</li>
     *     <li>下游交互：定义针对数据库表 {@code doupi_recruit_appointment} 的插入映射。</li>
     *     <li>返回流向：预期返回受影响行数 {@code int} 并回填 {@code appointment.appointmentId}。</li>
     * </ul>
     *
     * @param appointment 待新增的访校预约实体对象，不可为 {@code null}
     * @return 数据库受影响行数（通常为 {@code 1} 表示插入成功）
     */
    public int insertDoupiRecruitAppointment(DoupiRecruitAppointment appointment);

    /**
     * 按主键选择性更新访校预约记录（保留映射定义，服务层已由受控状态机接管）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>按入参实体中非空字段动态生成 {@code SET} 子句（覆盖状态、家长/学生信息、校区、访校日期时段、核销码、教师归属、核销信息、备注及更新人）；</li>
     *     <li>强制写入 {@code update_time = sysdate()}，并以 {@code where appointment_id = #{appointmentId}} 定位待更新行。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当前 {@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment} 已改为委托 {@code RecruitLegacyWriteService#update}（使用乐观锁/悲观锁与状态机接口 {@code RecruitLegacyWriteMapper#transition}）执行，以防止绕过状态校验篡改核心预约字段；若直接调用本方法且 {@code appointmentId} 为 {@code null} 或不存在，则更新影响行数为 {@code 0}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前无活跃上游调用方（原 {@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment} 已切换至 {@code RecruitLegacyWriteService#update}，本方法仅保留 XML 映射兼容性）。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#updateDoupiRecruitAppointment}。</li>
     *     <li>下游交互：定义针对数据库表 {@code doupi_recruit_appointment} 的更新映射。</li>
     *     <li>返回流向：预期返回数据库更新影响行数 {@code int}。</li>
     * </ul>
     *
     * @param appointment 待更新的访校预约实体对象，必须携带主键 {@code appointmentId}
     * @return 数据库受影响行数（{@code 1} 表示更新成功，{@code 0} 表示未命中主键）
     */
    public int updateDoupiRecruitAppointment(DoupiRecruitAppointment appointment);

    /**
     * 根据主键 ID 物理删除单条访校预约（保留映射定义，服务层已停用）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>执行 {@code delete from doupi_recruit_appointment where appointment_id = #{appointmentId}}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：为保证预约流水与审计链完整性，{@code DoupiRecruitAppointmentServiceImpl#deleteDoupiRecruitAppointmentById} 已停用物理删除并直接抛出 409 异常；若直接调用本方法且主键不存在，返回 {@code 0}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前无活跃上游调用方（{@code DoupiRecruitAppointmentServiceImpl#deleteDoupiRecruitAppointmentById} 已拦截抛出 409 异常）。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#deleteDoupiRecruitAppointmentById}。</li>
     *     <li>下游交互：定义针对数据库表 {@code doupi_recruit_appointment} 的单条删除映射。</li>
     *     <li>返回流向：预期返回受影响行数 {@code int}。</li>
     * </ul>
     *
     * @param appointmentId 访校预约主键 ID
     * @return 数据库受影响行数（未命中记录返回 {@code 0}）
     */
    public int deleteDoupiRecruitAppointmentById(Long appointmentId);

    /**
     * 根据主键数组批量物理删除访校预约（保留映射定义，服务层已停用）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过 MyBatis {@code <foreach collection="array">} 将主键数组展开为 {@code IN (...)} 条件执行批量删除。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：{@code DoupiRecruitAppointmentServiceImpl#deleteDoupiRecruitAppointmentByIds} 已拦截抛出 409 异常，不再下穿至此方法；若被直接调用且传入 {@code null} 或空数组 {@code new Long[0]}，将生成非法的 {@code IN ()} SQL 并抛出 {@code BadSqlGrammarException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前无活跃上游调用方（{@code DoupiRecruitAppointmentController#remove} 调用 {@code DoupiRecruitAppointmentServiceImpl#deleteDoupiRecruitAppointmentByIds} 后已在服务层被 409 异常拦截）。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#deleteDoupiRecruitAppointmentByIds}。</li>
     *     <li>下游交互：定义针对数据库表 {@code doupi_recruit_appointment} 的批量删除映射。</li>
     *     <li>返回流向：预期返回被删除的总行数 {@code int}。</li>
     * </ul>
     *
     * @param appointmentIds 待删除的访校预约主键数组，若直接调用则不可为 {@code null} 或空数组
     * @return 数据库受影响行数
     */
    public int deleteDoupiRecruitAppointmentByIds(Long[] appointmentIds);

    /**
     * 按预约状态维度分组统计预约数量（受员工数据权限范围约束）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>在 {@code doupi_recruit_appointment} 上叠加 {@code <include refid="staffScope"/>} 数据范围过滤条件；</li>
     *     <li>按 {@code status} 分组聚合 {@code count(1) as total}，输出每个状态及其对应预约数量。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 入参 {@code scope} 由上游 {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats} 调用 {@code RecruitLegacyWriteService#readScope("recruit:dashboard:view")} 生成。<br>
     * 边界与异常处理：若 {@code scope} 为 {@code null} 或缺少 {@code allCampuses}/{@code staffUser} 键，XML 解析 {@code params.allCampuses} 可能触发 OGNL 异常或导致范围条件失效；权限范围内无记录时返回空集合 {@code []}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitDashboardController#getStats}（{@code GET /recruit/dashboard/stats}）、{@code DoupiScreenController}（{@code GET /screen/data}、{@code GET /screen/stream}）、{@code TeacherStatsHandler#handle} → {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats()}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#countByStatus}（复用 {@code staffScope} 权限片段）。</li>
     *     <li>下游交互：聚合查询数据库表 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}。</li>
     *     <li>返回流向：返回 {@code List<Map<String, Object>>} 至 {@code getDashboardStats()}，用于累加计算 {@code totalCount}、{@code verifiedCount}、{@code pendingCount} 并作为 {@code statusStats} 返回前端看板。</li>
     * </ul>
     *
     * @param scope 员工数据权限范围参数 Map（不可为 {@code null}），需包含 {@code allCampuses}（Boolean）、{@code staffUser}（Long）及 {@code scopeDepartments}（部门 ID 集合）
     * @return 分组统计结果列表，每条 {@link Map} 包含键 {@code "status"}（String，状态编码）与 {@code "total"}（Number，对应数量）
     */
    // 显式指定 @Param("params")，使 Map 根键名与 DoupiRecruitAppointment.params 对齐，从而直接复用 XML 中的 <sql id="staffScope"> 片段
    public List<Map<String, Object>> countByStatus(@Param("params") Map<String,Object> scope);

    /**
     * 按学生意向年级维度分组统计预约数量（受员工数据权限范围约束）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>在 {@code doupi_recruit_appointment} 上叠加 {@code <include refid="staffScope"/>} 行级权限条件；</li>
     *     <li>按 {@code student_grade} 分组聚合 {@code count(1) as total}，列名为 {@code grade} 与 {@code total}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 数据权限由上游 {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats} 统一校验并构造 {@code scope}。<br>
     * 边界与异常处理：若库中存在 {@code student_grade} 为 {@code NULL} 的历史记录，MySQL 会将其单独聚合成 {@code grade=null} 的一项；若 {@code scope} 为 {@code null} 将导致 {@code params} 解析异常；无数据时返回空列表 {@code []}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitDashboardController#getStats}（{@code GET /recruit/dashboard/stats}）、{@code DoupiScreenController}（{@code GET /screen/data}、{@code GET /screen/stream}）、{@code TeacherStatsHandler#handle} → {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats()}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#countByGrade}（复用 {@code staffScope} 权限片段）。</li>
     *     <li>下游交互：聚合查询数据库表 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}。</li>
     *     <li>返回流向：返回 {@code List<Map<String, Object>>} 至 {@code getDashboardStats()}，作为 {@code gradeStats} 字段响应给看板及大屏年级分布图表。</li>
     * </ul>
     *
     * @param scope 员工数据权限范围参数 Map（不可为 {@code null}），结构与 {@link #countByStatus(Map)} 一致
     * @return 年级分布统计列表，每条 {@link Map} 包含键 {@code "grade"}（String，学生年级）与 {@code "total"}（Number，对应数量）
     */
    // 与 countByStatus 同理，@Param("params") 保证 XML 共享片段 staffScope 无需区分实体属性与 Map 参数
    public List<Map<String, Object>> countByGrade(@Param("params") Map<String,Object> scope);

    /**
     * 按访校日期维度分组统计预约趋势（支持起止日期过滤与员工数据权限范围约束）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>应用 {@code <include refid="staffScope"/>} 过滤当前员工权限范围内的预约记录；</li>
     *     <li>当 {@code startDate} 或 {@code endDate} 非空时，分别追加 {@code visit_date >= #{startDate}} 与 {@code visit_date <= #{endDate}} 闭区间条件；</li>
     *     <li>按 {@code visit_date} 分组聚合 {@code count(1) as total} 并按 {@code visit_date ASC} 升序返回趋势序列。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 权限范围参数由上游 {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats} 注入（当前看板调用固定传入 {@code startDate=null, endDate=null} 统计全周期）。<br>
     * 边界与异常处理：若 {@code startDate} 或 {@code endDate} 为 {@code null} 或空串，XML 动态条件自动跳过对应边界，退化为不限起止日期统计；若 {@code startDate > endDate} 则返回空集合 {@code []}；若 {@code scope} 为 {@code null} 将引发参数解析异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitDashboardController#getStats}（{@code GET /recruit/dashboard/stats}）、{@code DoupiScreenController}（{@code GET /screen/data}、{@code GET /screen/stream}）、{@code TeacherStatsHandler#handle} → {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats()}。</li>
     *     <li>内部依赖：{@code DoupiRecruitAppointmentMapper.xml#countByVisitDate}（复用 {@code staffScope} 权限片段）。</li>
     *     <li>下游交互：聚合查询数据库表 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}。</li>
     *     <li>返回流向：返回按日期升序的 {@code List<Map<String, Object>>} 至 {@code getDashboardStats()}，作为 {@code dateStats} 字段提供给看板与大屏趋势折线图。</li>
     * </ul>
     *
     * @param startDate 起始访校日期字符串（格式通常为 {@code yyyy-MM-dd}），为 {@code null} 或空串时不限制起始日期
     * @param endDate   结束访校日期字符串（格式通常为 {@code yyyy-MM-dd}），为 {@code null} 或空串时不限制结束日期
     * @param scope     员工数据权限范围参数 Map（不可为 {@code null}），需包含 {@code allCampuses}、{@code staffUser}、{@code scopeDepartments}
     * @return 按访校日期升序排列的统计列表，每条 {@link Map} 包含键 {@code "visitDate"}（String/Date，访校日期）与 {@code "total"}（Number，当日预约总数）
     */
    // 保留 startDate/endDate 区间过滤能力以支撑按时段统计，同时通过 @Param("params") 复用 staffScope 行权限片段
    public List<Map<String, Object>> countByVisitDate(@Param("startDate") String startDate, @Param("endDate") String endDate, @Param("params") Map<String,Object> scope);
}
