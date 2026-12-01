package com.doupi.recruit.service.impl;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.mapper.DoupiRecruitAppointmentMapper;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 访校预约 Service 业务层实现类（后端分层：ServiceImpl）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约管理模块）。<br>
 * 核心职责：实现 {@link IDoupiRecruitAppointmentService} 接口契约，承接管理后台员工端、招生大屏及微信网关历史
 * 处理器对访校预约的详情查询、条件列表查询、状态办理更新、现场到校核销及多维度统计看板聚合逻辑。<br>
 * 依赖组件与工具：
 * <ul>
 *   <li>{@link DoupiRecruitAppointmentMapper}：MyBatis 预约主表数据访问接口（对应 {@code doupi_recruit_appointment}）；</li>
 *   <li>{@link com.doupi.recruit.service.RecruitLegacyWriteService}：旧入口安全适配与权限/数据范围/状态机审计服务（依赖 {@code MiniSessionService}、{@code RecruitLegacyWriteMapper}、{@code VisitorAppointmentMapper}）；</li>
 *   <li>{@link com.github.pagehelper.PageHelper}：MyBatis 分页插件（用于列表查询前暂存与恢复线程本地分页上下文，防止权限范围查询污染分页）；</li>
 *   <li>{@link com.doupi.common.exception.ServiceException}：业务异常类（用于停用入口拦截与权限/状态冲突响应）；</li>
 *   <li>{@link DoupiRecruitAppointment}：访校预约核心领域实体；</li>
 *   <li>Spring Framework（{@code @Service}、{@code @Autowired}、{@code @Transactional}）。</li>
 * </ul>
 * 业务定位与适用场景：作为后台管理端「访校预约管理」「现场到校核销」「招生数据看板」「大屏全景统计」及部分历史微信网关
 * 动作的统一业务实现。在当前安全架构下，为防止绕过幂等控制、实名绑定与名额扣减事务锁，旧版直接新增与物理删除预约入口
 * 已被显式停用（固定抛出 409 {@code ServiceException}）；读取、状态办理与核销均统一经由 {@code RecruitLegacyWriteService}
 * 执行员工会话校验、校区数据范围过滤、行级锁保护与审计落库。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code DoupiRecruitAppointmentController}（{@code /recruit/appointment/*}）、
 *           {@code DoupiRecruitDashboardController}（{@code /recruit/dashboard/stats}）、
 *           {@code DoupiScreenController}（{@code /screen/data}、{@code /screen/stream}）；</li>
 *       <li>历史官网控制器：{@code DoupiSchoolPublicController}（保留字段注入以维持 Bean 兼容，相关对外端点已返回 410）；</li>
 *       <li>微信/Web 网关处理器：{@code AppointmentAdminListHandler}、{@code AppointmentCreateHandler}、
 *           {@code AppointmentDetailHandler}、{@code AppointmentListHandler}、{@code MessageHandler}、
 *           {@code TeacherStatsHandler}、{@code TeacherVerifyHandler}、{@code UserProfileHandler}。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@link com.doupi.recruit.service.RecruitLegacyWriteService} → {@code MiniSessionService}、{@code RecruitLegacyWriteMapper}、{@code VisitorAppointmentMapper}；</li>
 *       <li>{@link DoupiRecruitAppointmentMapper} → MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@Service
public class DoupiRecruitAppointmentServiceImpl implements IDoupiRecruitAppointmentService 
{
    /**
     * 访校预约持久化 Mapper（负责预约主表查询及状态/年级/日期维度的聚合统计）
     */
    @Autowired
    private DoupiRecruitAppointmentMapper appointmentMapper;
    /**
     * 旧入口安全适配器（负责员工身份鉴权、校区/接待归属范围校验、行锁控制、状态机流转、操作审计与访客通知）
     */
    @Autowired
    private com.doupi.recruit.service.RecruitLegacyWriteService legacyWrites;

    /**
     * 根据预约主键 ID 查询单条访校预约详情（带行锁权限核验）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code legacyWrites.requireRead(appointmentId, "recruit:appointment:query")}，验证当前登录员工是否具备查询权限，
     *       锁定目标预约记录（{@code SELECT ... FOR UPDATE}）并校验当前员工是否为指定接待教师或拥有对应校区部门权限；</li>
     *   <li>权限与记录存在性校验通过后，调用 {@code appointmentMapper.selectDoupiRecruitAppointmentById(appointmentId)} 查询并返回完整实体。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：标注 {@code @Transactional}，确保底层 {@code mapper.lock(id)} 的数据库行级锁在当前读取事务内生效；</li>
     *   <li>权限校验：服务层通过 {@code legacyWrites.requireRead(..., "recruit:appointment:query")} 强制校验菜单权限及校区/本人接待范围；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，依赖 {@code long} 拆箱及底层 {@code requireRead} 判空。</li>
     * </ul>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code appointmentId == null}：传参自动拆箱为 {@code long} 时将抛出 {@link NullPointerException}；</li>
     *   <li>员工未登录：抛出 {@code ServiceException}（HTTP 401）；</li>
     *   <li>无 {@code recruit:appointment:query} 权限或跨校区越权查看：抛出 {@code ServiceException}（HTTP 403）；</li>
     *   <li>记录不存在：抛出 {@code ServiceException}（HTTP 404）。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/appointment/{appointmentId}}（{@code DoupiRecruitAppointmentController#getInfo}）、{@code AppointmentDetailHandler#handle}；</li>
     *   <li>内部依赖：{@code RecruitLegacyWriteService#requireRead(long, String)}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentById(Long)}；</li>
     *   <li>下游交互：{@code RecruitLegacyWriteMapper#lock / campusAllowed} &amp; {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentById} → 查询并锁定 {@code doupi_recruit_appointment}、校验 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitAppointment} 实体至控制器或网关处理器，最终序列化为 {@code AjaxResult} 或网关 JSON 响应。</li>
     * </ul>
     *
     * @param appointmentId 访校预约主键 ID（非空，对应 {@code doupi_recruit_appointment.appointment_id}）
     * @return 匹配且具备读取权限的 {@link DoupiRecruitAppointment} 完整实体
     */
    @Override
    @org.springframework.transaction.annotation.Transactional
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentById(Long appointmentId)
    {
        // 先行加锁并核验员工对目标校区或指定接待预约的读取权，防止未授权跨校区窥探家长隐私数据
        legacyWrites.requireRead(appointmentId,"recruit:appointment:query");
        return appointmentMapper.selectDoupiRecruitAppointmentById(appointmentId);
    }

    /**
     * 根据预约单号查询单条访校预约详情
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code legacyWrites.staff("recruit:appointment:query")} 校验当前会话是否为合法员工且具备 {@code recruit:appointment:query} 权限；</li>
     *   <li>调用 {@code appointmentMapper.selectDoupiRecruitAppointmentByNo(appointmentNo)} 按 {@code appointment_no} 精确查询预约记录；</li>
     *   <li>若查询结果非空（{@code row != null}），追加调用 {@code legacyWrites.requireRead(row.getAppointmentId(), "recruit:appointment:query")} 核验当前员工对该记录所属校区/接待归属的读取权限；</li>
     *   <li>返回查询到的预约实体（未命中时返回 {@code null}）。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：标注 {@code @Transactional}，支撑后续 {@code requireRead} 内的行锁校验；</li>
     *   <li>权限校验：服务层两段式校验员工身份、{@code recruit:appointment:query} 权限及单行校区/接待归属权；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code appointmentNo} 为 {@code null}、空串或数据库中无对应单号时，查询返回 {@code null}，跳过二次校验并直接返回 {@code null}；</li>
     *   <li>未登录、无菜单权限或记录存在但属于无权查看的其他校区时，分别抛出 401/403 {@code ServiceException}。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code AppointmentDetailHandler#handle}（经 {@code DoupiWxDispatcherController} 分发，在传入 {@code appointmentNo} 时调用）；</li>
     *   <li>内部依赖：{@code RecruitLegacyWriteService#staff(String)}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentByNo(String)}、{@code RecruitLegacyWriteService#requireRead(long, String)}；</li>
     *   <li>下游交互：查询表 {@code doupi_recruit_appointment}，并在命中时校验 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitAppointment} 或 {@code null} 至 {@code AppointmentDetailHandler} 用于拼装详情响应。</li>
     * </ul>
     *
     * @param appointmentNo 访校预约单号（对应 {@code doupi_recruit_appointment.appointment_no}）
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体；单号不存在时返回 {@code null}
     */
    @Override
    @org.springframework.transaction.annotation.Transactional
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByNo(String appointmentNo)
    {
        // 先校验基础员工身份与查询权限，避免无权人员通过单号枚举探测记录是否存在
        legacyWrites.staff("recruit:appointment:query");
        var row=appointmentMapper.selectDoupiRecruitAppointmentByNo(appointmentNo);
        // 仅在记录存在时按主键复核校区及接待归属范围，避免对空结果触发 404 语义变化
        if(row!=null) legacyWrites.requireRead(row.getAppointmentId(),"recruit:appointment:query");
        return row;
    }

    /**
     * 根据到校核销码查询单条访校预约详情（仅限具备核销权限的员工）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code legacyWrites.staff("recruit:verify:edit")} 验证当前登录员工是否具备现场核销权限；</li>
     *   <li>调用 {@code appointmentMapper.selectDoupiRecruitAppointmentByCheckInCode(checkInCode)} 按 {@code check_in_code} 精确查询记录；</li>
     *   <li>若 {@code row != null}，调用 {@code legacyWrites.requireRead(row.getAppointmentId(), "recruit:verify:edit")} 核验该员工对记录所在校区或接待归属的核销查看权；</li>
     *   <li>返回预约实体或 {@code null}。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：标注 {@code @Transactional}，确保 {@code requireRead} 行锁在事务内持有；</li>
     *   <li>权限校验：强制校验 {@code recruit:verify:edit} 核销权限及目标记录校区归属权；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * 异常与边界处理：
     * <ul>
     *   <li>核销码无效或查无记录时返回 {@code null}；</li>
     *   <li>员工未登录、缺少 {@code recruit:verify:edit} 权限或跨校区越权查询时抛出 401/403 {@code ServiceException}。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code TeacherVerifyHandler#handle}（扫码核销前预检预约信息及核销完成后回查最新状态）；</li>
     *   <li>内部依赖：{@code RecruitLegacyWriteService#staff(String)}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentByCheckInCode(String)}、{@code RecruitLegacyWriteService#requireRead(long, String)}；</li>
     *   <li>下游交互：查询表 {@code doupi_recruit_appointment} 及校验 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitAppointment} 或 {@code null} 至 {@code TeacherVerifyHandler}，用于展示核销目标及最新核销状态。</li>
     * </ul>
     *
     * @param checkInCode 到校核销凭证码（对应 {@code doupi_recruit_appointment.check_in_code}）
     * @return 匹配的 {@link DoupiRecruitAppointment} 实体；无匹配记录时返回 {@code null}
     */
    @Override
    @org.springframework.transaction.annotation.Transactional
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByCheckInCode(String checkInCode)
    {
        legacyWrites.staff("recruit:verify:edit");
        var row=appointmentMapper.selectDoupiRecruitAppointmentByCheckInCode(checkInCode);
        // 核验员工对目标预约所属校区或接待归属的核销权限，防止跨校区扫码核销查看
        if(row!=null) legacyWrites.requireRead(row.getAppointmentId(),"recruit:verify:edit");
        return row;
    }

    /**
     * 按条件查询当前员工权限范围内的访校预约列表（兼容 PageHelper 分页）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>读取并暂存当前线程绑定的 PageHelper 分页对象（{@code PageHelper.getLocalPage()}），随后立即调用 {@code PageHelper.clearPage()} 清空线程分页上下文；</li>
     *   <li>调用 {@code legacyWrites.readScope("recruit:appointment:list")} 推导当前员工的数据范围（{@code staffUser}、{@code allCampuses}、{@code scopeDepartments}），
     *       并将权限参数合并注入 {@code appointment.getParams()}；</li>
     *   <li>若此前存在分页上下文（{@code page != null}），恢复 {@code PageHelper.setLocalPage(page)}，使分页仅作用于后续主查询；</li>
     *   <li>调用 {@code appointmentMapper.selectDoupiRecruitAppointmentList(appointment)} 按业务筛选条件及 {@code staffScope} 动态 SQL 查询列表并返回。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：未标注 {@code @Transactional}（纯只读查询）；</li>
     *   <li>权限校验：服务层调用 {@code legacyWrites.readScope("recruit:appointment:list")} 强制执行员工认证、权限判断及校区/接待范围推导；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code appointment} 为 {@code null}，调用 {@code appointment.getParams()} 会抛出 {@link NullPointerException}（控制器或 Handler 均会构造非空实体）；</li>
     *   <li>若无员工登录态或无 {@code recruit:appointment:list} 权限，{@code readScope} 抛出 401/403 {@code ServiceException}；</li>
     *   <li>无匹配数据时返回空集合，且在任何异常提前退出时需注意分页清理仅发生在步骤 1 之后。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /recruit/appointment/list} / {@code POST /recruit/appointment/export}（{@code DoupiRecruitAppointmentController#list / export}）；</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}）；</li>
     *       <li>微信网关处理器：{@code AppointmentAdminListHandler}、{@code AppointmentListHandler}、{@code MessageHandler}、{@code UserProfileHandler}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@code com.github.pagehelper.PageHelper}、{@code RecruitLegacyWriteService#readScope(String)}、{@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}；</li>
     *   <li>下游交互：执行 {@code doupi_recruit_appointment} 条件查询（{@code staffScope} 片段关联过滤 {@code recruit_campus_scope}，按 {@code create_time DESC} 排序）；</li>
     *   <li>返回流向：返回 {@code List<DoupiRecruitAppointment>} 至控制器（封装为 {@code TableDataInfo} 或导出 Excel）、大屏控制器或网关处理器。</li>
     * </ul>
     *
     * @param appointment 查询条件实体（可携带 {@code appointmentNo}、{@code status}、{@code parentName}、{@code parentPhone}、{@code studentName}、{@code studentGrade}、{@code campusId}、{@code visitDate}、{@code checkInCode}、{@code teacherId}、{@code openid}，其 {@code params} 会被注入服务端权限范围参数）
     * @return 符合筛选条件与员工数据权限范围的 {@link DoupiRecruitAppointment} 列表
     */
    @Override
    public List<DoupiRecruitAppointment> selectDoupiRecruitAppointmentList(DoupiRecruitAppointment appointment)
    {
        // 暂存并清除线程内 PageHelper 分页参数，防止 readScope 内部可能触发的部门/权限辅助 SQL 抢先消耗分页上下文
        var page=com.github.pagehelper.PageHelper.getLocalPage();
        com.github.pagehelper.PageHelper.clearPage();
        // 强制由服务端会话推导员工权限范围并写入 params，防止前端伪造或绕过校区/接待人隔离过滤
        appointment.getParams().putAll(legacyWrites.readScope("recruit:appointment:list"));
        // 仅在原调用方开启了分页（如 Controller 调用了 startPage()）时恢复分页上下文，确保分页精准作用于预约主查询
        if(page!=null) com.github.pagehelper.PageHelper.setLocalPage(page);
        return appointmentMapper.selectDoupiRecruitAppointmentList(appointment);
    }

    /**
     * 新增访校预约（旧写入口，已停用）
     * <p>
     * 核心业务逻辑步骤：
     * 直接阻断调用并固定抛出 HTTP 409 {@code ServiceException}，禁止经由旧版通用新增入口写入预约，要求调用方迁移至新版具备幂等控制、
     * 实名身份绑定与名额事务锁的 {@code VisitorAppointmentService}（或等待员工代约端接入）。<br>
     * 事务、权限与参数校验说明：未标注 {@code @Transactional}；控制器层可能存在 {@code @PreAuthorize}，但服务层直接拒止；无参数校验注解。<br>
     * 异常与边界处理：无论传入任何 {@code appointment}（含 {@code null}），均无条件抛出状态码为 {@code 409} 的 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/appointment}（{@code DoupiRecruitAppointmentController#add}）、{@code AppointmentCreateHandler#handle}；</li>
     *   <li>内部依赖：直接实例化并抛出 {@link com.doupi.common.exception.ServiceException}；</li>
     *   <li>下游交互：无数据库读写操作；</li>
     *   <li>返回流向：异常向上抛出至全局异常处理器，最终向调用方返回 409 冲突提示。</li>
     * </ul>
     *
     * @param appointment 访校预约实体（历史兼容入参，当前实现不会读取或落库）
     * @return 永不正常返回，固定抛出 409 异常
     */
    @Override
    public int insertDoupiRecruitAppointment(DoupiRecruitAppointment appointment)
    {
        // 旧版通用插入入口缺乏幂等键、访客实名校验与时段名额并发控制，已统一收敛下线并引导至新版预约流程
        throw new com.doupi.common.exception.ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409);
    }

    /**
     * 员工端办理/更新访校预约状态及审批备注
     * <p>
     * 核心业务逻辑步骤：
     * 直接委托 {@code legacyWrites.update(appointment)} 执行受控办理更新：
     * <ol>
     *   <li>校验当前员工 {@code recruit:appointment:edit} 权限，按 {@code appointmentId} 锁定预约行（{@code FOR UPDATE}）并校验证件/校区权限范围；</li>
     *   <li>逐字段校验家长/学生信息、校区、日期、时段、核销码、接待老师等非办理字段未被篡改（禁止旧入口直接替换预约主体要素）；</li>
     *   <li>校验审批备注长度（不超过 500 字符）及状态流转合法性（仅允许 {@code PENDING->APPROVED}、{@code PENDING/APPROVED->CANCELLED} 或同状态补充备注）；</li>
     *   <li>以乐观锁版本号更新状态、记录操作审计日志，并在状态发生变更时向访客推送状态变更通知。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：本方法未直接标注注解，事务边界由下游 {@code RecruitLegacyWriteService#update}（标注 {@code @Transactional}）开启；</li>
     *   <li>权限校验：下游 {@code legacyWrites.update} 强制校验 {@code recruit:appointment:edit} 权限及行级校区/接待归属；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由下游手工校验字段防篡改与长度限制。</li>
     * </ul>
     * 异常与边界处理：缺失主键或修改受限字段抛出 422；记录不存在抛出 404；状态流转非法或并发版本冲突抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /recruit/appointment}（{@code DoupiRecruitAppointmentController#edit}）、{@code AppointmentDetailHandler#handle}；</li>
     *   <li>内部依赖：{@code RecruitLegacyWriteService#update(DoupiRecruitAppointment)}；</li>
     *   <li>下游交互：{@code RecruitLegacyWriteMapper#lock / campusAllowed / transition / audit} &amp; {@code VisitorAppointmentMapper#notifyVisitor} → 读写 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}；</li>
     *   <li>返回流向：返回受影响行数（成功固定为 {@code 1}）至控制器 {@code toAjax(int)} 或网关处理器。</li>
     * </ul>
     *
     * @param appointment 待办理更新的预约实体（须携带 {@code appointmentId}，允许变更 {@code status} 与 {@code auditRemark}，其余要素字段须保持原值或 {@code null}）
     * @return 更新成功返回 {@code 1}
     */
    @Override
    public int updateDoupiRecruitAppointment(DoupiRecruitAppointment appointment)
    {
        return legacyWrites.update(appointment);
    }

    /**
     * 批量删除访校预约（旧写入口，已停用）
     * <p>
     * 核心业务逻辑步骤：
     * 直接拒止批量物理删除操作并固定抛出 HTTP 409 {@code ServiceException}，确保预约单据与审计流水的不可篡改与可追溯性。<br>
     * 事务、权限与参数校验说明：不涉及事务；控制器标有 {@code @PreAuthorize}，服务层直接阻断；无参数校验注解。<br>
     * 异常与边界处理：任何入参均固定抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /recruit/appointment/{appointmentIds}}（{@code DoupiRecruitAppointmentController#remove}）；</li>
     *   <li>内部依赖：直接抛出 {@link com.doupi.common.exception.ServiceException}；</li>
     *   <li>下游交互：无数据库操作；</li>
     *   <li>返回流向：异常由全局处理器转换为 409 响应返回调用方。</li>
     * </ul>
     *
     * @param appointmentIds 待删除预约主键 ID 数组（历史兼容入参，当前已停用）
     * @return 永不正常返回，固定抛出 409 异常
     */
    @Override
    public int deleteDoupiRecruitAppointmentByIds(Long[] appointmentIds)
    {
        // 预约数据关联名额账本与审计流水，禁止物理删除以保留完整操作追溯链
        throw new com.doupi.common.exception.ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409);
    }

    /**
     * 删除单条访校预约（旧写入口，已停用）
     * <p>
     * 核心业务逻辑步骤：
     * 与批量删除一致，直接拒止单条物理删除请求并固定抛出 HTTP 409 {@code ServiceException}。<br>
     * 事务、权限与参数校验说明：不涉及事务；服务层直接阻断；无参数校验注解。<br>
     * 异常与边界处理：任何入参均固定抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：历史内部删除接口契约（当前无活跃 Controller 直接路由至此单条删除方法）；</li>
     *   <li>内部依赖：直接抛出 {@link com.doupi.common.exception.ServiceException}；</li>
     *   <li>下游交互：无数据库操作；</li>
     *   <li>返回流向：固定抛出 409 异常。</li>
     * </ul>
     *
     * @param appointmentId 待删除预约主键 ID（历史兼容入参，当前已停用）
     * @return 永不正常返回，固定抛出 409 异常
     */
    @Override
    public int deleteDoupiRecruitAppointmentById(Long appointmentId)
    {
        throw new com.doupi.common.exception.ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409);
    }

    /**
     * 现场核销访校预约
     * <p>
     * 核心业务逻辑步骤：
     * 委托 {@code legacyWrites.verify(checkInCode)} 完成到校扫码/输码核销：
     * <ol>
     *   <li>验证当前员工 {@code recruit:verify:edit} 权限，并校验 {@code checkInCode} 格式符合 {@code [A-Za-z0-9_-]{6,64}}；</li>
     *   <li>按核销码反查唯一预约主键，锁定记录行（{@code FOR UPDATE}）并校验证件/校区核销权；</li>
     *   <li>校验证件码一致性及预约到访日期必须为当日（按 {@code Asia/Shanghai} 时区）；</li>
     *   <li>若预约已处于 {@code VERIFIED} 状态则幂等返回 {@code true}；若状态非 {@code APPROVED} 则抛 409；否则流转为 {@code VERIFIED}、记录核销审计并通知访客。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：由下游 {@code RecruitLegacyWriteService#verify} 上的 {@code @Transactional} 管理事务；</li>
     *   <li>权限校验：下游强制校验 {@code recruit:verify:edit} 权限及目标预约校区权限；</li>
     *   <li>参数校验：下游正则校验 {@code checkInCode}；为防止客户端伪造核销人，方法参数 {@code verifier} 被故意忽略，真实操作人由服务端会话提取。</li>
     * </ul>
     * 异常与边界处理：核销码格式错误抛出 422；凭证不存在或命中多条歧义记录抛出 404；非当日到访、状态不允许或并发冲突抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/appointment/verify}（{@code DoupiRecruitAppointmentController#verify}）、{@code TeacherVerifyHandler#handle}；</li>
     *   <li>内部依赖：{@code RecruitLegacyWriteService#verify(String)}；</li>
     *   <li>下游交互：{@code RecruitLegacyWriteMapper#idsByCode / lock / campusAllowed / transition / audit} &amp; {@code VisitorAppointmentMapper#notifyVisitor} → 读写 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}；</li>
     *   <li>返回流向：返回布尔值 {@code true} 至控制器（封装成功消息）或 {@code TeacherVerifyHandler}。</li>
     * </ul>
     *
     * @param checkInCode 到校核销凭证码（须为 6~64 位字母、数字、下划线或短横线）
     * @param verifier    历史入参传入的核销人名称（为防伪造操作人身份，实际写入审计的核销人由服务端会话推导，本参数不透传）
     * @return 核销成功或已处于已核销状态时返回 {@code true}
     */
    @Override
    public boolean verifyAppointment(String checkInCode, String verifier)
    {
        // 核销操作人身份必须从服务端当前登录员工会话读取，因此刻意不透传调用方传入的 verifier 以防止伪造
        return legacyWrites.verify(checkInCode);
    }

    /**
     * 获取招生看板多维度聚合统计数据
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code legacyWrites.readScope("recruit:dashboard:view")} 获取当前员工的校区与本人负责范围参数 {@code scope}；</li>
     *   <li>在权限范围内分别执行三项维度聚合查询：状态分布（{@code countByStatus}）、学生年级分布（{@code countByGrade}）与全量到访日期分布（{@code countByVisitDate}，不限起止日期）；</li>
     *   <li>遍历 {@code statusStats} 结果集，累计所有状态预约总数 {@code totalCount}，并分别统计 {@code VERIFIED}（已核销）与 {@code PENDING}（待审批）数量；</li>
     *   <li>组装并返回包含汇总指标与三组明细分布的统计结果 Map。</li>
     * </ol>
     * 事务、权限与参数校验说明：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（多条只读聚合查询）；</li>
     *   <li>权限校验：服务层通过 {@code legacyWrites.readScope("recruit:dashboard:view")} 校验看板查看权限并收敛统计数据范围；</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     * 异常与边界处理：
     * <ul>
     *   <li>未登录或无 {@code recruit:dashboard:view} 权限时，{@code readScope} 抛出 401/403 {@code ServiceException}；</li>
     *   <li>权限范围内无数据时，{@code totalCount}、{@code verifiedCount}、{@code pendingCount} 均为 {@code 0L}，各分布列表为空集合；</li>
     *   <li>状态匹配采用 {@code equalsIgnoreCase} 兼容大小写状态值。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/dashboard/stats}（{@code DoupiRecruitDashboardController#getStats}）、{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}）、{@code TeacherStatsHandler#handle}；</li>
     *   <li>内部依赖：{@code RecruitLegacyWriteService#readScope(String)}、{@code DoupiRecruitAppointmentMapper#countByStatus / countByGrade / countByVisitDate}；</li>
     *   <li>下游交互：分组聚合查询表 {@code doupi_recruit_appointment} 并关联校验 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回包含 6 个统计键的 {@code Map<String, Object>} 至看板/大屏控制器或网关处理器。</li>
     * </ul>
     *
     * @return 看板统计结果 Map，包含：
     *         {@code totalCount}（{@link Long}，总预约数）、
     *         {@code verifiedCount}（{@link Long}，已核销数）、
     *         {@code pendingCount}（{@link Long}，待审核数）、
     *         {@code statusStats}（{@link List}&lt;{@link Map}&gt;，按状态分组计数）、
     *         {@code gradeStats}（{@link List}&lt;{@link Map}&gt;，按年级分组计数）、
     *         {@code dateStats}（{@link List}&lt;{@link Map}&gt;，按到访日期升序分组计数）
     */
    @Override
    public Map<String, Object> getDashboardStats()
    {
        Map<String, Object> res = new HashMap<>();
        // 严格限定看板统计仅聚合当前员工被授权校区或本人接待的预约数据，避免跨校区数据泄露
        Map<String,Object> scope=legacyWrites.readScope("recruit:dashboard:view");
        List<Map<String, Object>> statusStats = appointmentMapper.countByStatus(scope);
        List<Map<String, Object>> gradeStats = appointmentMapper.countByGrade(scope);
        // startDate 与 endDate 传 null 以统计全周期历史及未来各到访日期分布趋势
        List<Map<String, Object>> dateStats = appointmentMapper.countByVisitDate(null, null, scope);

        long totalCount = 0;
        long verifiedCount = 0;
        long pendingCount = 0;

        for (Map<String, Object> map : statusStats)
        {
            String st = (String) map.get("status");
            // MySQL COUNT(1) 在不同驱动/版本下可能映射为 Long 或 BigInteger，通过 Number 统一安全转为 long
            long cnt = ((Number) map.get("total")).longValue();
            totalCount += cnt;
            // 忽略大小写统计核心关注状态（已核销与待处理），其余状态仅计入 totalCount 及 statusStats 明细
            if ("VERIFIED".equalsIgnoreCase(st)) { verifiedCount += cnt; }
            if ("PENDING".equalsIgnoreCase(st)) { pendingCount += cnt; }
        }

        res.put("totalCount", totalCount);
        res.put("verifiedCount", verifiedCount);
        res.put("pendingCount", pendingCount);
        res.put("statusStats", statusStats);
        res.put("gradeStats", gradeStats);
        res.put("dateStats", dateStats);
        return res;
    }
}
