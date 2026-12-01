package com.doupi.recruit.service;

import java.util.List;
import java.util.Map;
import com.doupi.recruit.domain.DoupiRecruitAppointment;

/**
 * 访校预约服务接口（后端分层：Service）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约管理模块）。<br>
 * 核心职责：定义后台员工侧及历史网关适配器使用的访校预约查询、状态办理（审核确认/取消/备注）、
 * 现场核销以及招生看板统计聚合契约。需注意在当前安全架构下，旧版直接新增与物理删除预约入口已在实现类中停用
 * （固定抛出 409 {@code ServiceException}），新建预约与家长查单由 {@link VisitorAppointmentService} 承接，
 * 本接口的读/改/核销能力在实现层 {@code DoupiRecruitAppointmentServiceImpl} 中委托 {@link RecruitLegacyWriteService}
 * 执行员工会话认证、校区数据范围过滤与状态机审计。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link DoupiRecruitAppointment}：访校预约核心领域实体（映射表 {@code doupi_recruit_appointment}）；</li>
 *   <li>实现类 {@code DoupiRecruitAppointmentServiceImpl}（内部组合 {@code DoupiRecruitAppointmentMapper} 与 {@link RecruitLegacyWriteService}）。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「访校预约管理」「现场到校核销」「招生数据看板」「大屏全景统计」
 * 以及微信网关历史员工/档案 Handler（如列表、详情、核销、统计）。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code DoupiRecruitAppointmentController}（{@code /recruit/appointment/*}）、
 *           {@code DoupiRecruitDashboardController}（{@code /recruit/dashboard/stats}）、
 *           {@code DoupiScreenController}（{@code /screen/data}、{@code /screen/stream}）；</li>
 *       <li>历史官网控制器：{@code DoupiSchoolPublicController}（保留字段注入兼容，具体接口已返回 410）；</li>
 *       <li>微信/Web 网关处理器：{@code AppointmentAdminListHandler}、{@code AppointmentCreateHandler}、
 *           {@code AppointmentDetailHandler}、{@code AppointmentListHandler}、{@code MessageHandler}、
 *           {@code TeacherStatsHandler}、{@code TeacherVerifyHandler}、{@code UserProfileHandler}。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖（由唯一实现类 {@code DoupiRecruitAppointmentServiceImpl} 承载）：
 *     {@link RecruitLegacyWriteService}（权限/范围/状态机/通知） &amp; {@code DoupiRecruitAppointmentMapper}
 *     → 数据表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}。
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface IDoupiRecruitAppointmentService 
{
    /**
     * 根据预约主键 ID 查询单条访校预约详情（含员工读权限与行锁校验）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * <ol>
     *   <li>调用 {@code RecruitLegacyWriteService#requireRead(long, String)}，校验当前员工是否拥有 {@code recruit:appointment:query} 权限，
     *       锁定目标预约行（{@code FOR UPDATE}）并核验当前员工是否为指定接待老师或拥有对应校区权限；</li>
     *   <li>权限通过后调用 {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentById(Long)} 返回完整预约实体。</li>
     * </ol>
     * 事务与校验说明：接口未声明注解，实现类该方法标注了 {@code @Transactional}（支撑底层行级锁定校验）；
     * 权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:query')")} 与服务层 {@code requireRead} 双重校验；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 异常与边界处理：未登录员工抛出 401、无权限或越权跨校区访问抛出 403、{@code appointmentId} 不存在抛出 404 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/appointment/{appointmentId}}（{@code DoupiRecruitAppointmentController#getInfo}）、{@code AppointmentDetailHandler#handle}；</li>
     *   <li>内部依赖：实现类调用 {@code RecruitLegacyWriteService#requireRead}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentById}；</li>
     *   <li>下游交互：查询并锁定表 {@code doupi_recruit_appointment}，关联校验表 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitAppointment} 至控制器或处理器，封装为 {@code AjaxResult} / 网关 JSON 响应。</li>
     * </ul>
     *
     * @param appointmentId 访校预约主键 ID（非空，对应 {@code doupi_recruit_appointment.appointment_id}）
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体对象（若记录不存在或无权限则由实现类直接抛异常中断）
     */
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentById(Long appointmentId);

    /**
     * 根据预约单号查询访校预约详情（含员工权限校验）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * <ol>
     *   <li>调用 {@code RecruitLegacyWriteService#staff("recruit:appointment:query")} 验证员工身份与查询权限；</li>
     *   <li>调用 {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentByNo(String)} 按 {@code appointment_no} 查询记录；</li>
     *   <li>若记录存在（{@code row != null}），追加调用 {@code requireRead(row.getAppointmentId(), "recruit:appointment:query")} 核验校区与接待归属权。</li>
     * </ol>
     * 事务与校验说明：实现类该方法标注 {@code @Transactional}；权限由实现层 {@code staff/requireRead} 校验 {@code recruit:appointment:query}；无参数注解校验。<br>
     * 异常与边界处理：未查到匹配单号时返回 {@code null}；未登录/无权限/跨校区越权时抛出 401/403 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code AppointmentDetailHandler#handle}（当请求携带 {@code appointmentNo} 时触发）；</li>
     *   <li>内部依赖：实现类调用 {@code RecruitLegacyWriteService#staff / requireRead}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentByNo}；</li>
     *   <li>下游交互：查询表 {@code doupi_recruit_appointment} 及校验表 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitAppointment} 或 {@code null} 至 {@code AppointmentDetailHandler} 渲染预约详情。</li>
     * </ul>
     *
     * @param appointmentNo 预约单号（对应 {@code doupi_recruit_appointment.appointment_no}）
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体；单号不存在时返回 {@code null}
     */
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByNo(String appointmentNo);

    /**
     * 根据到校核销凭证码查询访校预约详情（仅限有核销权限的员工）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * <ol>
     *   <li>调用 {@code RecruitLegacyWriteService#staff("recruit:verify:edit")} 验证员工是否具备核销权限；</li>
     *   <li>调用 {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentByCheckInCode(String)} 精确查询预约记录；</li>
     *   <li>若查询结果非空，再次调用 {@code requireRead(row.getAppointmentId(), "recruit:verify:edit")} 校验该员工是否有权查看/核销对应校区预约。</li>
     * </ol>
     * 事务与校验说明：实现类该方法标注 {@code @Transactional}；服务层强制校验 {@code recruit:verify:edit} 权限；无参数注解校验。<br>
     * 异常与边界处理：核销码不存在或已置空时返回 {@code null}；员工无核销权限或跨校区越权访问抛出 401/403 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code TeacherVerifyHandler#handle}（现场扫码核销前预查询及核销后回查最新预约信息）；</li>
     *   <li>内部依赖：实现类调用 {@code RecruitLegacyWriteService#staff / requireRead}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentByCheckInCode}；</li>
     *   <li>下游交互：查询表 {@code doupi_recruit_appointment} 及 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitAppointment} 至 {@code TeacherVerifyHandler}，用于判空校验与回传核销后预约详情。</li>
     * </ul>
     *
     * @param checkInCode 到校核销码（对应 {@code doupi_recruit_appointment.check_in_code}）
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体；核销码无效或不存在时返回 {@code null}
     */
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByCheckInCode(String checkInCode);

    /**
     * 按条件查询访校预约列表（自动注入员工校区数据范围并兼容 PageHelper 分页）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * <ol>
     *   <li>暂存并清除当前线程的 PageHelper 分页参数（避免后续权限推导中的辅助查询被错误分页）；</li>
     *   <li>调用 {@code RecruitLegacyWriteService#readScope("recruit:appointment:list")} 计算当前员工可见的校区部门列表或全部权限标志，
     *       并写入 {@code appointment.getParams()} 供 Mapper XML 动态拼接 {@code staffScope} 过滤条件；</li>
     *   <li>恢复先前的 PageHelper 分页上下文后，调用 {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} 返回列表。</li>
     * </ol>
     * 事务与校验说明：不涉及 {@code @Transactional}；实现层强制要求 {@code recruit:appointment:list} 权限；无参数注解校验。<br>
     * 异常与边界处理：若调用方未传入员工登录态或无 {@code recruit:appointment:list} 权限，{@code readScope} 抛出 401/403 {@code ServiceException}；无匹配数据时返回空集合。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /recruit/appointment/list} / {@code POST /recruit/appointment/export}（{@code DoupiRecruitAppointmentController#list / export}）；</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}）；</li>
     *       <li>网关处理器：{@code AppointmentAdminListHandler}、{@code AppointmentListHandler}、{@code MessageHandler}、{@code UserProfileHandler}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：实现类调用 {@code PageHelper}、{@code RecruitLegacyWriteService#readScope}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList}；</li>
     *   <li>下游交互：查询表 {@code doupi_recruit_appointment} 并关联子查询 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@code List<DoupiRecruitAppointment>} 供分页包装、Excel 导出或大屏聚合统计。</li>
     * </ul>
     *
     * @param appointment 查询过滤条件实体（支持 {@code parentName}、{@code parentPhone}、{@code studentName}、{@code campusId}、{@code visitDate}、{@code status}、{@code teacherId}、{@code openid} 等；{@code params} 将被注入服务端权限范围参数）
     * @return 当前员工权限范围内的访校预约实体列表
     */
    public List<DoupiRecruitAppointment> selectDoupiRecruitAppointmentList(DoupiRecruitAppointment appointment);

    /**
     * 新增访校预约（旧写入口，当前实现已停用）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * 为防止绕过幂等控制、实名绑定与名额并发锁，当前实现已停用该旧新增方法，调用即直接抛出 HTTP 409 {@code ServiceException}，
     * 提示使用新版访客预约入口（{@link VisitorAppointmentService#create}）。<br>
     * 事务与校验说明：不涉及事务；控制器层原有 {@code @PreAuthorize}，但服务层直接阻断。<br>
     * 异常与边界处理：任何入参均固定抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/appointment}（{@code DoupiRecruitAppointmentController#add}）、{@code AppointmentCreateHandler#handle}；</li>
     *   <li>内部依赖：实现类直接抛出 {@code com.doupi.common.exception.ServiceException}；</li>
     *   <li>下游交互：无 Mapper 或数据库写入；</li>
     *   <li>返回流向：异常由全局处理器转换为 409 失败响应返回调用方。</li>
     * </ul>
     *
     * @param appointment 预约实体对象（历史参数，当前实现不再消费）
     * @return 正常情况下不会返回，固定抛出 409 异常
     */
    public int insertDoupiRecruitAppointment(DoupiRecruitAppointment appointment);

    /**
     * 员工端办理/更新访校预约状态与审批备注
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl} 与 {@link RecruitLegacyWriteService#update}）：
     * <ol>
     *   <li>校验员工 {@code recruit:appointment:edit} 权限并锁定目标预约记录（{@code FOR UPDATE}），核验校区/接待归属；</li>
     *   <li>严格校验所有身份、资料、校区、时段、日期与接待归属字段均未被篡改（禁止旧入口直接替换预约要素）；</li>
     *   <li>校验备注长度（{@code <= 500}）及状态流转合法性（仅允许 {@code PENDING->APPROVED}、{@code PENDING/APPROVED->CANCELLED} 或同状态补充备注）；</li>
     *   <li>基于乐观锁版本号更新状态、写入 {@code recruit_appointment_action} 审计流水，并在状态变化时向访客发送 {@code recruit_notification} 通知。</li>
     * </ol>
     * 事务与校验说明：下游 {@code RecruitLegacyWriteService#update} 标注 {@code @Transactional}；要求 {@code recruit:appointment:edit} 权限；手工字段级防篡改校验。<br>
     * 异常与边界处理：缺失 ID 或修改受限字段抛 422；记录不存在抛 404；状态冲突或版本号并发冲突抛 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /recruit/appointment}（{@code DoupiRecruitAppointmentController#edit}）、{@code AppointmentDetailHandler#handle}；</li>
     *   <li>内部依赖：实现类委托 {@code RecruitLegacyWriteService#update(DoupiRecruitAppointment)}；</li>
     *   <li>下游交互：{@code RecruitLegacyWriteMapper#lock / campusAllowed / transition / audit} &amp; {@code VisitorAppointmentMapper#notifyVisitor} → 读写 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}；</li>
     *   <li>返回流向：返回受影响行数（成功固定返回 {@code 1}）至控制器或处理器。</li>
     * </ul>
     *
     * @param appointment 待办理更新的预约实体（必须含 {@code appointmentId}，可变更 {@code status} 与 {@code auditRemark}，其余业务字段须保持原值或为 {@code null}）
     * @return 更新成功返回 {@code 1}
     */
    public int updateDoupiRecruitAppointment(DoupiRecruitAppointment appointment);

    /**
     * 批量删除访校预约（旧写入口，当前实现已停用）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * 为保障预约历史与审计流水不可抹除，当前实现直接拒绝物理批量删除请求并固定抛出 HTTP 409 {@code ServiceException}。<br>
     * 事务与校验说明：不涉及事务；控制器层标有 {@code @PreAuthorize}，服务层直接阻断。<br>
     * 异常与边界处理：任何入参均固定抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /recruit/appointment/{appointmentIds}}（{@code DoupiRecruitAppointmentController#remove}）；</li>
     *   <li>内部依赖：实现类直接抛出 {@code ServiceException}；</li>
     *   <li>下游交互：无数据库操作；</li>
     *   <li>返回流向：异常由全局处理器转换为 409 响应返回调用方。</li>
     * </ul>
     *
     * @param appointmentIds 待删除的预约主键 ID 数组（当前实现已停用）
     * @return 正常情况下不会返回，固定抛出 409 异常
     */
    public int deleteDoupiRecruitAppointmentByIds(Long[] appointmentIds);

    /**
     * 删除单条访校预约（旧写入口，当前实现已停用）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * 与批量删除保持一致，直接拒绝物理删除操作并固定抛出 HTTP 409 {@code ServiceException}。<br>
     * 事务与校验说明：不涉及事务；服务层直接阻断。<br>
     * 异常与边界处理：任何入参均固定抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：历史内部删除调用点（当前仓库无活跃 Controller 直接路由至此单条删除方法）；</li>
     *   <li>内部依赖：实现类直接抛出 {@code ServiceException}；</li>
     *   <li>下游交互：无数据库操作；</li>
     *   <li>返回流向：固定抛出 409 异常。</li>
     * </ul>
     *
     * @param appointmentId 待删除的预约主键 ID（当前实现已停用）
     * @return 正常情况下不会返回，固定抛出 409 异常
     */
    public int deleteDoupiRecruitAppointmentById(Long appointmentId);

    /**
     * 现场核销访校预约
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl} 与 {@link RecruitLegacyWriteService#verify}）：
     * <ol>
     *   <li>校验当前登录员工是否拥有 {@code recruit:verify:edit} 权限，并校验核销码格式（6~64 位字母数字及 {@code _-}）；</li>
     *   <li>按核销码反查预约主键（若非唯一命中则抛 404），锁定目标行（{@code FOR UPDATE}）并校验员工对该校区的权限；</li>
     *   <li>校验凭证一致性与到访日期必须为当日（按 {@code Asia/Shanghai} 时区）；</li>
     *   <li>若状态已为 {@code VERIFIED} 则幂等返回 {@code true}；若非 {@code APPROVED} 则抛 409；否则更新状态为 {@code VERIFIED}，记录审计动作与访客通知后返回 {@code true}。</li>
     * </ol>
     * 注意：实际审计写入的核销人取自 {@code RecruitLegacyWriteService} 当前安全上下文中的员工账号信息，忽略外传 {@code verifier} 字符串以防伪造。<br>
     * 事务与校验说明：下游 {@code RecruitLegacyWriteService#verify} 标注 {@code @Transactional}；要求 {@code recruit:verify:edit} 权限；正则校验核销码格式。<br>
     * 异常与边界处理：格式非法抛 422；凭证不存在或存在歧义抛 404；非当日到访、状态非法或并发版本冲突抛 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/appointment/verify}（{@code DoupiRecruitAppointmentController#verify}）、{@code TeacherVerifyHandler#handle}；</li>
     *   <li>内部依赖：实现类委托 {@code RecruitLegacyWriteService#verify(String)}；</li>
     *   <li>下游交互：{@code RecruitLegacyWriteMapper#idsByCode / lock / campusAllowed / transition / audit} &amp; {@code VisitorAppointmentMapper#notifyVisitor} → 读写 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}；</li>
     *   <li>返回流向：返回核销成功布尔值 {@code true} 至控制器或 {@code TeacherVerifyHandler}。</li>
     * </ul>
     *
     * @param checkInCode 到校核销凭证码（须满足 {@code [A-Za-z0-9_-]{6,64}}）
     * @param verifier    调用方传入的核销人展示名（实现层为防伪造实际使用服务端登录会话中的员工信息）
     * @return 核销成功或已幂等核销时返回 {@code true}
     */
    public boolean verifyAppointment(String checkInCode, String verifier);

    /**
     * 获取招生看板多维度聚合统计数据
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitAppointmentServiceImpl}）：
     * <ol>
     *   <li>调用 {@code RecruitLegacyWriteService#readScope("recruit:dashboard:view")} 推导当前员工的数据权限范围；</li>
     *   <li>依次调用 Mapper 统计状态分布（{@code countByStatus}）、意向年级分布（{@code countByGrade}）与全量到访日期分布（{@code countByVisitDate}）；</li>
     *   <li>在内存中遍历状态分布统计项，累加得到 {@code totalCount}（总预约数）、{@code verifiedCount}（{@code VERIFIED} 数量）与 {@code pendingCount}（{@code PENDING} 数量）；</li>
     *   <li>将汇总计数与三组分布明细组装为 {@code Map<String, Object>} 返回。</li>
     * </ol>
     * 事务与校验说明：不涉及 {@code @Transactional}；实现层强制校验 {@code recruit:dashboard:view} 权限；无参数注解校验。<br>
     * 异常与边界处理：未登录或无看板查看权限时抛出 401/403 {@code ServiceException}；权限范围内无数据时各计数字段为 {@code 0L}，各分布列表为空集合。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/dashboard/stats}（{@code DoupiRecruitDashboardController#getStats}）、{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}）、{@code TeacherStatsHandler#handle}；</li>
     *   <li>内部依赖：实现类调用 {@code RecruitLegacyWriteService#readScope}、{@code DoupiRecruitAppointmentMapper#countByStatus / countByGrade / countByVisitDate}；</li>
     *   <li>下游交互：聚合查询表 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回包含 {@code totalCount}、{@code verifiedCount}、{@code pendingCount}、{@code statusStats}、{@code gradeStats}、{@code dateStats} 的 {@code Map} 至看板或大屏控制器。</li>
     * </ul>
     *
     * @return 统计结果 Map，固定包含 {@code totalCount}、{@code verifiedCount}、{@code pendingCount}、{@code statusStats}、{@code gradeStats}、{@code dateStats} 六个键
     */
    public Map<String, Object> getDashboardStats();
}