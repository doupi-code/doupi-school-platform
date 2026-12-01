package com.doupi.recruit.service;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitTeacherBinding;

/**
 * 教师招生绑定服务接口（后端分层：Service）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约管理模块）。<br>
 * 核心职责：定义校内招生教师与招生主管之间绑定关系的查询、申请新增、更新、主管审批及解除绑定（删除）业务契约。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link DoupiRecruitTeacherBinding}：教师招生绑定领域实体（映射数据表 {@code doupi_recruit_teacher_binding}）；</li>
 *   <li>实现类 {@code DoupiRecruitTeacherBindingServiceImpl}（内部依赖 {@code DoupiRecruitTeacherBindingMapper} 与 {@code DateUtils}）。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「教师绑定管理」页面的绑定关系维护与审批流，以及微信网关 {@code BindingHandler}
 * 处理器在历史绑定流程中的提交绑定申请与个人绑定状态查询。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code DoupiRecruitBindingController}（同时挂载 {@code /recruit/binding} 与 {@code /recruit/teacherBinding} 双路由前缀）；</li>
 *       <li>微信/Web 网关处理器：{@code BindingHandler}（处理 {@code binding.submitBindRequest}、{@code binding.getMyBindRequestStatus}、{@code binding.status}）。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖（由唯一实现类 {@code DoupiRecruitTeacherBindingServiceImpl} 承载）：
 *       {@code DoupiRecruitTeacherBindingMapper} → 数据表 {@code doupi_recruit_teacher_binding}。</li>
 * </ul>
 *
 * @author doupi
 */
public interface IDoupiRecruitTeacherBindingService 
{
    /**
     * 根据绑定记录主键 ID 查询教师招生绑定详情
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * 直接委托 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingById(Long)} 按主键查询单条记录。
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:query,recruit:binding:list')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：当 {@code bindingId} 为 {@code null} 或对应记录不存在时返回 {@code null}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/binding/{bindingId}} 或 {@code GET /recruit/teacherBinding/{bindingId}}（{@code DoupiRecruitBindingController#getInfo}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingById(Long)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitTeacherBinding} 或 {@code null} 至控制器，封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param bindingId 绑定记录主键 ID（对应 {@code doupi_recruit_teacher_binding.binding_id}）
     * @return 匹配的 {@link DoupiRecruitTeacherBinding} 实体；记录不存在时返回 {@code null}
     */
    public DoupiRecruitTeacherBinding selectDoupiRecruitTeacherBindingById(Long bindingId);

    /**
     * 根据教师工号/账号 ID 查询其绑定关系记录
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * 直接委托 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingByTeacherId(String)} 按 {@code teacher_id} 查询绑定记录。
     * 事务与校验说明：无 {@code @Transactional}；网关 {@code BindingHandler} 中 {@code isAuthRequired()} 为 {@code false}，无注解级权限/参数校验。<br>
     * 异常与边界处理：若该教师尚未发起过绑定或 {@code teacherId} 为 {@code null}，返回 {@code null}，由上游据此判断 {@code isBound = false}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code BindingHandler#handle}（动作 {@code binding.getMyBindRequestStatus} / {@code binding.status}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingByTeacherId(String)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitTeacherBinding} 或 {@code null} 至 {@code BindingHandler}，用于计算绑定结果与 {@code isBound} 标记。</li>
     * </ul>
     *
     * @param teacherId 教师标识 ID（对应 {@code doupi_recruit_teacher_binding.teacher_id}）
     * @return 匹配的 {@link DoupiRecruitTeacherBinding} 实体；未绑定时返回 {@code null}
     */
    public DoupiRecruitTeacherBinding selectDoupiRecruitTeacherBindingByTeacherId(String teacherId);

    /**
     * 按条件查询教师招生绑定列表
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * 委托 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding)}，
     * 按教师姓名、手机号、主管姓名（模糊）及审核状态、主管 ID（精确）过滤并按创建时间倒序返回列表。
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:list,recruit:binding:query')")} 校验；配合控制器 {@code startPage()} 支持 PageHelper 分页。<br>
     * 异常与边界处理：筛选条件全为空或无匹配记录时分别返回全量数据或空列表 {@code []}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/binding/list} 或 {@code GET /recruit/teacherBinding/list}（{@code DoupiRecruitBindingController#list}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@code List<DoupiRecruitTeacherBinding>} 至控制器，经 {@code getDataTable(list)} 包装为 {@code TableDataInfo}。</li>
     * </ul>
     *
     * @param binding 绑定查询条件实体（支持 {@code teacherName}、{@code teacherPhone}、{@code directorName}、{@code status}、{@code directorId}）
     * @return 按 {@code create_time} 倒序排列的 {@link DoupiRecruitTeacherBinding} 列表
     */
    public List<DoupiRecruitTeacherBinding> selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding binding);

    /**
     * 新增教师招生绑定记录
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 为 {@code binding} 自动设置 {@code createTime}；</li>
     *   <li>调用 {@code DoupiRecruitTeacherBindingMapper#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)} 插入数据库并回填自增主键 {@code bindingId}。</li>
     * </ol>
     * 事务与校验说明：无 {@code @Transactional}；管理后台入口由 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:add,recruit:binding:edit')")} 校验，网关 {@code BindingHandler} 无登录门禁；无参数注解校验。<br>
     * 异常与边界处理：若 {@code binding} 为 {@code null} 将在设置创建时间时抛出 {@link NullPointerException}；若数据库唯一键或非空约束冲突将抛出数据访问异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/binding} / {@code POST /recruit/teacherBinding}（{@code DoupiRecruitBindingController#add}）、{@code BindingHandler#handle}（动作 {@code binding.submitBindRequest}）；</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils#getNowDate()}、{@code DoupiRecruitTeacherBindingMapper#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)}；</li>
     *   <li>下游交互：插入数据表 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回受影响行数至控制器 {@code toAjax(int)} 或 {@code BindingHandler}。</li>
     * </ul>
     *
     * @param binding 待新增的教师绑定实体（非空，包含 {@code teacherId}、{@code teacherName}、{@code teacherPhone}、{@code directorId}、{@code directorName}、{@code status} 等）
     * @return 受影响行数（插入成功返回 {@code 1}）
     */
    public int insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding binding);

    /**
     * 修改教师招生绑定记录
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * 直接委托 {@code DoupiRecruitTeacherBindingMapper#updateDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)} 按主键 {@code bindingId} 更新状态、审核备注及审核时间等非空字段。
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:edit,recruit:binding:audit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：注意底层 Mapper XML 仅包含 {@code status}、{@code audit_remark}、{@code audit_time} 三个更新列；若 {@code bindingId} 为空或记录不存在则返回 {@code 0}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /recruit/binding} / {@code PUT /recruit/teacherBinding}（{@code DoupiRecruitBindingController#edit}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitTeacherBindingMapper#updateDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)}；</li>
     *   <li>下游交互：更新数据表 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param binding 待更新的教师绑定实体（须含主键 {@code bindingId} 及 {@code status}/{@code auditRemark}/{@code auditTime}）
     * @return 受影响行数（更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int updateDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding binding);

    /**
     * 审核教师招生绑定申请
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * <ol>
     *   <li>调用 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingById(Long)} 查询待审核记录；</li>
     *   <li>若记录不存在（{@code binding == null}），直接返回 {@code 0}；</li>
     *   <li>若记录存在，覆盖目标 {@code status} 与 {@code auditRemark}，自动填充当前系统时间至 {@code auditTime}，并调用 {@code updateDoupiRecruitTeacherBinding} 落库。</li>
     * </ol>
     * 事务与校验说明：实现类未标注 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:audit,recruit:binding:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：当 {@code bindingId} 对应的记录不存在时安全返回 {@code 0}（控制器 {@code toAjax(0)} 返回失败响应）；并发多次审核采用「后写覆盖」语义。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/binding/audit} / {@code POST /recruit/teacherBinding/audit}（{@code DoupiRecruitBindingController#audit}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitTeacherBindingMapper#selectDoupiRecruitTeacherBindingById / updateDoupiRecruitTeacherBinding}、{@code DateUtils#getNowDate()}；</li>
     *   <li>下游交互：读写数据表 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回受影响行数（{@code 1} 表示审核成功，{@code 0} 表示记录不存在）至控制器 {@code toAjax(int)}。</li>
     * </ul>
     *
     * @param bindingId   待审核的绑定记录主键 ID（非空）
     * @param status      目标审核状态（如 {@code "APPROVED"}、{@code "REJECTED"}）
     * @param auditRemark 审核意见备注（可选）
     * @return 受影响行数（记录不存在返回 {@code 0}，审核落库成功返回 {@code 1}）
     */
    public int auditBinding(Long bindingId, String status, String auditRemark);

    /**
     * 根据主键 ID 解除/删除教师招生绑定记录
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitTeacherBindingServiceImpl}）：
     * 直接委托 {@code DoupiRecruitTeacherBindingMapper#deleteDoupiRecruitTeacherBindingById(Long)} 物理删除指定绑定记录。
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:remove,recruit:binding:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：若 {@code bindingId} 为 {@code null} 或记录不存在，受影响行数为 {@code 0}，由控制器转为失败提示。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /recruit/binding/{bindingId}} / {@code DELETE /recruit/teacherBinding/{bindingId}}（{@code DoupiRecruitBindingController#remove}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitTeacherBindingMapper#deleteDoupiRecruitTeacherBindingById(Long)}；</li>
     *   <li>下游交互：删除数据表 {@code doupi_recruit_teacher_binding} 指定行；</li>
     *   <li>返回流向：返回删除受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param bindingId 待解除/删除的绑定记录主键 ID
     * @return 受影响行数（删除成功返回 {@code 1}，未匹配记录返回 {@code 0}）
     */
    public int deleteDoupiRecruitTeacherBindingById(Long bindingId);
}