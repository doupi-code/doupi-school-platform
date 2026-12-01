package com.doupi.recruit.mapper;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitTeacherBinding;

/**
 * 教师招生绑定 Mapper 数据访问接口（绑定 XML：{@code DoupiRecruitTeacherBindingMapper.xml}）
 * <p>
 * 所属分层：Mapper（持久层 / MyBatis 数据访问映射接口）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>负责教师与招生主管归属绑定关系表 {@code doupi_recruit_teacher_binding} 的持久化操作映射，包括按绑定主键或教师 ID 查询、多条件列表查询、新增绑定申请、审批状态更新及解除绑定删除。</li>
 *     <li>支撑管理后台的绑定台账管理与审批流转，以及微信小程序教师端绑定提交与当前归属状态查询。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>MyBatis 映射引擎：绑定命名空间 {@code com.doupi.recruit.mapper.DoupiRecruitTeacherBindingMapper} 的 XML 语句与 {@code DoupiRecruitTeacherBindingResult} 结果集。</li>
 *     <li>{@link DoupiRecruitTeacherBinding}：教师招生绑定实体对象，承载教师信息、招生主管信息、审核状态（{@code PENDING}/{@code APPROVED}/{@code REJECTED}）及审批意见/时间。</li>
 *     <li>PageHelper 分页插件（隐式拦截协作）：当后台列表控制器开启 {@code startPage()} 时，自动为 {@code selectDoupiRecruitTeacherBindingList} 注入分页与总条数统计。</li>
 *     <li>{@link List}：JDK 集合类型，承载按创建时间倒序排列的绑定记录列表。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>管理后台「教师绑定管理」页面（兼容 {@code /recruit/binding} 与 {@code /recruit/teacherBinding} 双路由）的列表分页、详情查看、新增/修改、审核及删除。</li>
 *     <li>微信小程序端 {@code BindingHandler} 提交绑定申请（{@code binding.submitBindRequest}）及查询绑定状态（{@code binding.getMyBindRequestStatus}/{@code binding.status}）。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>直接调用方：{@code DoupiRecruitTeacherBindingServiceImpl}（{@code IDoupiRecruitTeacherBindingService} 实现类）。</li>
 *             <li>间接上游入口：
 *                 <ul>
 *                     <li>{@code DoupiRecruitBindingController}（{@code GET /list}、{@code GET /{bindingId}}、{@code POST}、{@code PUT}、{@code DELETE /{bindingId}}、{@code POST /audit}，前缀 {@code /recruit/binding} 或 {@code /recruit/teacherBinding}）。</li>
 *                     <li>{@code BindingHandler}（微信动作 {@code binding.submitBindRequest}、{@code binding.getMyBindRequestStatus}、{@code binding.status}）。</li>
 *                 </ul>
 *             </li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据表：
 *         <ul>
 *             <li>XML 映射文件：{@code resources/mapper/recruit/DoupiRecruitTeacherBindingMapper.xml}。</li>
 *             <li>底层数据库表：{@code doupi_recruit_teacher_binding}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface DoupiRecruitTeacherBindingMapper 
{
    /**
     * 根据绑定记录主键 ID 查询详情
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过预编译参数 {@code #{bindingId}} 精确匹配 {@code doupi_recruit_teacher_binding.binding_id}；</li>
     *     <li>引用 {@code selectDoupiRecruitTeacherBindingVo} 查询绑定全字段并映射为 {@link DoupiRecruitTeacherBinding}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitBindingController#getInfo} 与 {@code #audit} 均具备相应权限校验注解。<br>
     * 边界与异常处理：若 {@code bindingId} 为 {@code null} 或对应行不存在则返回 {@code null}（其中 {@code auditBinding} 在查得 {@code null} 时直接返回 {@code 0} 中断后续更新）。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBindingController#getInfo}（{@code GET /recruit/binding/{bindingId}}）→ {@code DoupiRecruitTeacherBindingServiceImpl#selectDoupiRecruitTeacherBindingById(Long)}；以及 {@code DoupiRecruitBindingController#audit}（{@code POST /recruit/binding/audit}）→ {@code DoupiRecruitTeacherBindingServiceImpl#auditBinding}。</li>
     *     <li>内部依赖：{@code DoupiRecruitTeacherBindingMapper.xml#selectDoupiRecruitTeacherBindingById}（引用 {@code selectDoupiRecruitTeacherBindingVo} 与 {@code DoupiRecruitTeacherBindingResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_teacher_binding}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitTeacherBinding} 至服务层，供详情接口返回前端或供审核方法回填状态后更新。</li>
     * </ul>
     *
     * @param bindingId 绑定记录主键 ID，对应表字段 {@code doupi_recruit_teacher_binding.binding_id}
     * @return 匹配的 {@link DoupiRecruitTeacherBinding} 实体对象；不存在时返回 {@code null}
     */
    public DoupiRecruitTeacherBinding selectDoupiRecruitTeacherBindingById(Long bindingId);

    /**
     * 根据教师 ID 查询最新一条招生绑定记录
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>按 {@code teacher_id = #{teacherId}} 过滤该教师名下的历史与当前绑定记录；</li>
     *     <li>按 {@code create_time DESC} 倒序排列并通过 {@code limit 1} 仅取最新提交的一条记录，避免历史多条绑定申请触发单行结果异常。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code teacherId} 为 {@code null}、空串或该教师尚未发起任何绑定申请，则返回 {@code null}，上游 {@code BindingHandler} 据此判定 {@code isBound = false}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}（{@code binding.getMyBindRequestStatus} / {@code binding.status}）→ {@code DoupiRecruitTeacherBindingServiceImpl#selectDoupiRecruitTeacherBindingByTeacherId(String)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitTeacherBindingMapper.xml#selectDoupiRecruitTeacherBindingByTeacherId}（引用 {@code selectDoupiRecruitTeacherBindingVo} 与 {@code DoupiRecruitTeacherBindingResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_teacher_binding}。</li>
     *     <li>返回流向：返回最新一条 {@link DoupiRecruitTeacherBinding} 至 {@code BindingHandler}，用于组装 {@code binding} 与 {@code isBound} 状态响应给小程序教师端。</li>
     * </ul>
     *
     * @param teacherId 教师用户标识，对应表字段 {@code doupi_recruit_teacher_binding.teacher_id}
     * @return 该教师最新的一条 {@link DoupiRecruitTeacherBinding} 记录；从未绑定时返回 {@code null}
     */
    // XML 中通过 order by create_time desc limit 1 保证同一教师存在多次历史申请时仅取最新一条，避免 TooManyResultsException
    public DoupiRecruitTeacherBinding selectDoupiRecruitTeacherBindingByTeacherId(String teacherId);

    /**
     * 按条件查询教师招生绑定列表（按创建时间倒序）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>动态拼接查询条件：支持教师姓名、教师手机号、招生主管姓名模糊匹配（{@code LIKE concat('%', ...)}），以及审核状态、招生主管 ID 精确匹配；</li>
     *     <li>按 {@code create_time DESC} 创建时间倒序返回结果（当控制器执行 {@code startPage()} 时由 PageHelper 自动分页）。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 权限由 {@code DoupiRecruitBindingController#list} 校验 {@code recruit:binding:list} 或 {@code recruit:binding:query}。<br>
     * 边界与异常处理：当 {@code binding} 筛选字段全部为空时返回全部绑定记录；若 {@code binding} 为 {@code null} 将导致 MyBatis 解析属性抛出异常；无匹配数据时返回空 {@link List}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBindingController#list}（{@code GET /recruit/binding/list}、{@code GET /recruit/teacherBinding/list}）→ {@code DoupiRecruitTeacherBindingServiceImpl#selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitTeacherBindingMapper.xml#selectDoupiRecruitTeacherBindingList}（引用 {@code selectDoupiRecruitTeacherBindingVo} 与 {@code DoupiRecruitTeacherBindingResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_teacher_binding}。</li>
     *     <li>返回流向：返回 {@code List<DoupiRecruitTeacherBinding>} 至服务层与控制器，由 {@code getDataTable} 组装分页响应 {@code TableDataInfo}。</li>
     * </ul>
     *
     * @param binding 教师绑定过滤条件实体（不宜为 {@code null}），支持 {@code teacherName}、{@code teacherPhone}、{@code directorName}、{@code status}、{@code directorId}
     * @return 按创建时间倒序排列的 {@link DoupiRecruitTeacherBinding} 列表；无匹配记录时返回空集合
     */
    public List<DoupiRecruitTeacherBinding> selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding binding);

    /**
     * 新增教师招生绑定记录
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>动态校验 {@code teacherId}、{@code teacherName}、{@code teacherPhone}、{@code directorId}、{@code directorName}（非空串）及 {@code status}、{@code auditRemark}、{@code auditTime}（非 {@code null}），构造 {@code INSERT} 语句；</li>
     *     <li>强制将 {@code create_time} 写入数据库当前时间 {@code sysdate()}；</li>
     *     <li>通过 {@code useGeneratedKeys="true" keyProperty="bindingId"} 将自增主键回填至 {@code binding.bindingId}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若缺失数据库非空列将抛出 {@code DataIntegrityViolationException}；入参 {@code binding} 为 {@code null} 将抛出参数绑定异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBindingController#add}（{@code POST /recruit/binding}、{@code POST /recruit/teacherBinding}）与 {@code BindingHandler#handle}（{@code binding.submitBindRequest}）→ {@code DoupiRecruitTeacherBindingServiceImpl#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitTeacherBindingMapper.xml#insertDoupiRecruitTeacherBinding}。</li>
     *     <li>下游交互：向数据库表 {@code doupi_recruit_teacher_binding} 插入一条绑定记录。</li>
     *     <li>返回流向：返回插入受影响行数 {@code int} 至服务层，供后台返回 {@code AjaxResult} 或供小程序返回提交成功标志。</li>
     * </ul>
     *
     * @param binding 待新增的教师绑定实体对象（不可为 {@code null}），需包含教师及招生主管基础信息
     * @return 数据库受影响行数（{@code 1} 表示新增成功）
     */
    public int insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding binding);

    /**
     * 按主键更新教师绑定审核状态与审批信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>在 {@code SET} 子句中仅对 {@code status}（非空串）、{@code auditRemark}（非 {@code null}）、{@code auditTime}（非 {@code null}）三个审核相关列进行动态更新；</li>
     *     <li>以 {@code where binding_id = #{bindingId}} 定位待更新的绑定记录。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitBindingController#edit} 与 {@code #audit} 分别校验编辑或审核权限。<br>
     * 边界与异常处理：XML 中仅允许更新 {@code status}/{@code audit_remark}/{@code audit_time}（不修改 {@code teacher_id}/{@code director_id} 等基础信息），若入参仅含基础字段而不含此三字段，会生成空 {@code SET} 子句从而触发 {@code BadSqlGrammarException}；若 {@code bindingId} 不存在则返回 {@code 0}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBindingController#edit}（{@code PUT /recruit/binding}）→ {@code DoupiRecruitTeacherBindingServiceImpl#updateDoupiRecruitTeacherBinding}；以及 {@code DoupiRecruitBindingController#audit}（{@code POST /recruit/binding/audit}）→ {@code DoupiRecruitTeacherBindingServiceImpl#auditBinding}。</li>
     *     <li>内部依赖：{@code DoupiRecruitTeacherBindingMapper.xml#updateDoupiRecruitTeacherBinding}。</li>
     *     <li>下游交互：更新数据库表 {@code doupi_recruit_teacher_binding} 指定主键行的审批状态与意见。</li>
     *     <li>返回流向：返回更新受影响行数 {@code int} 至服务层与控制器，封装为 {@code AjaxResult} 返回。</li>
     * </ul>
     *
     * @param binding 待更新的教师绑定实体（不可为 {@code null}），必须携带 {@code bindingId} 且至少包含 {@code status}、{@code auditRemark}、{@code auditTime} 之一
     * @return 数据库受影响行数（{@code 1} 表示更新成功，{@code 0} 表示记录不存在）
     */
    // 注意：对应的 XML 更新语句仅映射 status、audit_remark、audit_time 三个审批状态字段，不覆盖教师与主管绑定主体字段
    public int updateDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding binding);

    /**
     * 根据主键 ID 物理删除教师招生绑定记录
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>执行 {@code delete from doupi_recruit_teacher_binding where binding_id = #{bindingId}} 解除/删除绑定关系。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 权限由 {@code DoupiRecruitBindingController#remove} 校验 {@code recruit:binding:remove} 或 {@code recruit:binding:edit}。<br>
     * 边界与异常处理：若 {@code bindingId} 为 {@code null} 或库中无匹配主键，影响行数为 {@code 0}，上层 {@code toAjax(0)} 将向前端返回删除失败提示。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBindingController#remove}（{@code DELETE /recruit/binding/{bindingId}}、{@code DELETE /recruit/teacherBinding/{bindingId}}）→ {@code DoupiRecruitTeacherBindingServiceImpl#deleteDoupiRecruitTeacherBindingById(Long)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitTeacherBindingMapper.xml#deleteDoupiRecruitTeacherBindingById}。</li>
     *     <li>下游交互：从数据库表 {@code doupi_recruit_teacher_binding} 物理删除指定行。</li>
     *     <li>返回流向：返回删除受影响行数 {@code int} 至服务层与控制器封装响应。</li>
     * </ul>
     *
     * @param bindingId 待删除绑定记录的主键 ID，对应表字段 {@code doupi_recruit_teacher_binding.binding_id}
     * @return 数据库受影响行数（{@code 1} 表示删除成功，{@code 0} 表示记录不存在）
     */
    public int deleteDoupiRecruitTeacherBindingById(Long bindingId);
}
