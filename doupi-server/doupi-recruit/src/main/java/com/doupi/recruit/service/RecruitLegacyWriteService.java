package com.doupi.recruit.service;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.mapper.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 校园招生访校预约受控读写鉴权、状态机流转及旧后台适配服务。
 * <p>Temporary adapter for the existing staff UI; never permits generic appointment replacement.</p>
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 核心业务服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 在保留原有管理后台与微信端教职工入口兼容性的同时，收口所有员工侧预约查询鉴权与写操作安全边界，具体职责包括：
 * <ol>
 *   <li>实时员工身份、菜单权限与校区-部门数据范围校验（{@link #staff(String)}、{@link #scope(LoginUser, String, Map)}、{@link #readScope(String)}、{@link #requireRead(long, String)}）；</li>
 *   <li>受控预约办理更新（{@link #update(DoupiRecruitAppointment)}）：严禁修改家长、学生、校区、日期、核销码或接待人等事实字段，仅允许合法的状态跃迁（确认/取消）与审核备注更新；</li>
 *   <li>到校凭证现场核销（{@link #verify(String)}）：校验凭证唯一性、校区权限、当日到访日期（按 {@code Asia/Shanghai} 时区）及状态前置条件；</li>
 *   <li>统一状态变更落库、操作审计流水记录与访客通知投递（{@link #write(LoginUser, Map, String, String, String)}）。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniSessionService}：提供实时员工会话 {@code current()} 及指定权限对应的部门范围 {@code scopeDeptIds}；</li>
 *   <li>{@link RecruitLegacyWriteMapper}：操作 {@code doupi_recruit_appointment}（行锁、凭证反查、CAS 状态跃迁）、{@code recruit_campus_scope}（校区权限匹配）及 {@code recruit_appointment_action}（操作审计）；</li>
 *   <li>{@link VisitorAppointmentMapper}：向已绑定外部身份的访客发送状态变更通知（{@code notifyVisitor} → {@code recruit_notification}）；</li>
 *   <li>Java Time（{@link LocalDate}、{@link ZoneId}）与 Spring {@link Transactional} 事务管理。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为旧版招生预约读写入口的“安全护栏服务”，杜绝后台通用编辑接口任意篡改预约核心事实或越权跨校区操作，并同时为新版招生邀请码服务提供一致的员工与校区数据范围校验能力。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code DoupiRecruitAppointmentServiceImpl}（{@code selectDoupiRecruitAppointmentById}、{@code selectDoupiRecruitAppointmentByNo}、{@code selectDoupiRecruitAppointmentByCheckInCode}、{@code selectDoupiRecruitAppointmentList}、{@code updateDoupiRecruitAppointment}、{@code verifyAppointment}、{@code getDashboardStats}）← {@code DoupiRecruitAppointmentController}（{@code GET /recruit/appointment/list}、{@code POST /recruit/appointment/export}、{@code GET /recruit/appointment/{appointmentId}}、{@code PUT /recruit/appointment}、{@code POST /recruit/appointment/verify}）、{@code DoupiRecruitDashboardController}（{@code GET /recruit/dashboard/stats}）及微信网关处理器 {@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}、{@code AppointmentAdminListHandler}、{@code TeacherStatsHandler}（经 {@code DoupiWxDispatcherController}）；</li>
 *       <li>{@code RecruitInvitationService}（{@code current()} 与 {@code rotate(String, String)} 调用 {@link #staff(String)} 与 {@link #scope(LoginUser, String, Map)}）← {@code MiniPublicController}（{@code GET/POST /api/v1/staff/appointment-invitation}）；</li>
 *       <li>单元测试：{@code RecruitLegacyWriteServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniSessionService}（实时会话与部门范围计算）；</li>
 *       <li>{@link RecruitLegacyWriteMapper} → {@code RecruitLegacyWriteMapper.xml}（MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}）；</li>
 *       <li>{@link VisitorAppointmentMapper} → {@code VisitorAppointmentMapper.xml}（MySQL 表 {@code recruit_notification}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class RecruitLegacyWriteService {
    /** 实时会话与部门数据权限计算服务 */
    private final MiniSessionService sessions;
    /** 预约受控写操作、校区范围及审计 Mapper */
    private final RecruitLegacyWriteMapper mapper;
    /** 访客预约 Mapper（此处仅用于发送状态变更通知） */
    private final VisitorAppointmentMapper notices;
    /**
     * 构造受控预约写服务实例。
     *
     * <p><b>核心业务逻辑：</b>注入实时会话服务、受控写操作 Mapper 与访客通知 Mapper。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；无安全权限注解；无 Bean Validation 注解。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器装配或单元测试 {@code RecruitLegacyWriteServiceTest} 直接构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持有 3 个协作组件的不可变引用。</li>
     *   <li>返回流向：注入 {@code DoupiRecruitAppointmentServiceImpl} 与 {@code RecruitInvitationService}。</li>
     * </ul></p>
     *
     * @param sessions 实时会话解析服务，不可为 {@code null}
     * @param mapper   受控预约写操作 Mapper，不可为 {@code null}
     * @param notices  访客通知 Mapper，不可为 {@code null}
     */
    public RecruitLegacyWriteService(MiniSessionService sessions,RecruitLegacyWriteMapper mapper,VisitorAppointmentMapper notices) {this.sessions=sessions;this.mapper=mapper;this.notices=notices;}
    /**
     * 校验并返回当前具备指定功能权限的实时有效学校员工会话。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link MiniSessionService#current()} 获取实时核验后的员工主体（访客或失效绑定将返回 {@code null}）；</li>
     *   <li>若 {@code actor == null} 抛出 401；</li>
     *   <li>校验 {@code actor.getPermissions()} 是否包含通配符 {@code "*:*:*"} 或目标权限 {@code permission}，不具备则抛出 403。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无事务（只读会话核验）。</li>
     *   <li>权限校验：强制校验登录态（401）及菜单权限字符（403）。</li>
     *   <li>参数校验：假定 {@code permission} 为有效权限标识字符串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 匿名、小程序访客（{@code userId == 0}）、账号停用或绑定已撤销均返回 401；权限集缺失对应标识返回 403。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #readScope(String)}、{@link #requireRead(long, String)}、{@link #update(DoupiRecruitAppointment)}、{@link #verify(String)}；{@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentByNo}/{@code ByCheckInCode}；{@code RecruitInvitationService#current}/{@code rotate}。</li>
     *   <li>内部依赖：{@link #error(int, String)}。</li>
     *   <li>下游交互：{@link MiniSessionService#current()} → 查询 {@code sys_user}、{@code sys_role}、{@code sys_menu}、{@code sys_external_identity}。</li>
     *   <li>返回流向：返回已通过认证与功能权限检查的 {@link LoginUser}，供后续数据范围校验与操作人审计使用。</li>
     * </ul></p>
     *
     * @param permission 必须具备的功能权限字符（如 {@code "recruit:appointment:edit"}、{@code "recruit:verify:edit"}、{@code "recruit:appointment:invite"}）
     * @return 实时有效的学校员工 {@link LoginUser}
     * @throws ServiceException 未登录或账号/绑定失效（401）、无对应功能权限（403）
     */
    public LoginUser staff(String permission) {
        LoginUser actor=sessions.current();
        if(actor==null) throw error(401,"请使用有效学校员工账号");
        if(!actor.getPermissions().contains("*:*:*")&&!actor.getPermissions().contains(permission)) throw error(403,"无此办理权限");
        return actor;
    }
    /**
     * 校验指定员工在某功能权限下是否有权访问或办理目标业务行（预约记录或目标校区）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>超级管理员（{@code actor.getUser().isAdmin()}）或拥有通配权限 {@code "*:*:*"} 直接放行；</li>
     *   <li>若目标行中的 {@code assigned_teacher_user_id} 等于当前员工 {@code userId}（即本人名下待接待预约），直接放行；</li>
     *   <li>否则计算当前员工在该 {@code permission} 下拥有的部门集合 {@code sessions.scopeDeptIds(actor.getUser(), permission)}，并查询 {@code mapper.campusAllowed(campusId, departments)}；若结果为 0 则抛出 403。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无独立事务注解；常在调用方的只读或 {@code @Transactional} 写事务内执行。</li>
     *   <li>权限校验：实现行级数据范围（校区-部门关联 + 指定接待老师本人）隔离。</li>
     *   <li>参数校验：使用 {@code Objects.toString(..., "")} 安全处理缺失键或 {@code null} 值。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code row} 中无 {@code campus_id} 或 {@code scopeDeptIds} 为空集合时，{@code campusAllowed} 返回 0 并统一拒绝 403。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类 {@link #requireRead(long, String)}、{@link #update(DoupiRecruitAppointment)}、{@link #verify(String)}；{@code RecruitInvitationService#rotate(String, String)}。</li>
     *   <li>内部依赖：{@link #error(int, String)}。</li>
     *   <li>下游交互：{@link MiniSessionService#scopeDeptIds(com.doupi.common.core.domain.entity.SysUser, String)}（表 {@code sys_dept}、{@code sys_role_dept}）、{@link RecruitLegacyWriteMapper#campusAllowed(String, Set)}（表 {@code recruit_campus_scope}）。</li>
     *   <li>返回流向：校验通过正常返回；无权限时抛出 403 {@link ServiceException} 中断流程。</li>
     * </ul></p>
     *
     * @param actor      已通过 {@link #staff(String)} 校验的员工会话主体
     * @param permission 当前业务操作对应的菜单权限字符
     * @param row        目标业务记录 Map（须包含 {@code campus_id}，预约记录可额外包含 {@code assigned_teacher_user_id}）
     * @throws ServiceException 当既非管理员、非指定接待老师且无目标校区部门权限时抛出 403
     */
    public void scope(LoginUser actor,String permission,Map<String,Object> row) {
        if(actor.getUser().isAdmin()||actor.getPermissions().contains("*:*:*")) return;
        // 若预约已明确指派当前员工为接待老师，则允许本人查看与办理
        if(Objects.equals(Objects.toString(row.get("assigned_teacher_user_id"),""),actor.getUserId().toString())) return;
        if(mapper.campusAllowed(Objects.toString(row.get("campus_id"),""),sessions.scopeDeptIds(actor.getUser(),permission))==0) throw error(403,"无该校区或预约的办理权限");
    }
    /**
     * 为列表查询或看板统计生成服务端强制数据范围过滤参数 Map。
     *
     * <p><b>核心业务逻辑：</b>
     * 先通过 {@link #staff(String)} 校验员工会话与 {@code permission}，再组装包含当前员工 ID（{@code staffUser}）、
     * 是否全校区可见（{@code allCampuses}）以及该权限允许访问的部门集合（{@code scopeDepartments}）的参数 Map，供 Mapper XML 拼接数据范围条件。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：无事务。</li>
     *   <li>权限校验：强制执行 {@link #staff(String)} 检查，禁止无权员工跳过控制器或绕过列表数据范围。</li>
     *   <li>参数校验：无 Bean Validation。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 当外部（如 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList}）开启了 PageHelper 分页时，需注意在调用本方法前暂存并清理本地分页状态，避免内部权限查询意外被分页拦截。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList}、{@code DoupiRecruitAppointmentServiceImpl#getDashboardStats}（来自 {@code DoupiRecruitAppointmentController}、{@code DoupiRecruitDashboardController}、{@code AppointmentAdminListHandler}、{@code TeacherStatsHandler}）。</li>
     *   <li>内部依赖：{@link #staff(String)}。</li>
     *   <li>下游交互：{@link MiniSessionService#current()}、{@link MiniSessionService#scopeDeptIds}（表 {@code sys_user}、{@code sys_role}、{@code sys_menu}、{@code sys_dept}、{@code sys_role_dept}）。</li>
     *   <li>返回流向：返回包含 {@code staffUser}、{@code allCampuses}、{@code scopeDepartments} 的 Map，注入 {@code DoupiRecruitAppointment#getParams()} 或传给看板统计 Mapper。</li>
     * </ul></p>
     *
     * @param permission 列表或看板权限字符（如 {@code "recruit:appointment:list"}、{@code "recruit:dashboard:view"}）
     * @return 供下游列表/统计 SQL 使用的数据范围参数 Map
     */
    public Map<String,Object> readScope(String permission) {
        LoginUser actor=staff(permission);
        return Map.of("staffUser",actor.getUserId(),"allCampuses",actor.getUser().isAdmin()||actor.getPermissions().contains("*:*:*"),
            "scopeDepartments",sessions.scopeDeptIds(actor.getUser(),permission));
    }
    /**
     * 校验当前员工是否有权读取指定 ID 的访校预约详情。
     *
     * <p><b>核心业务逻辑：</b>先通过 {@link #staff(String)} 校验登录态与菜单权限，再调用 {@link RecruitLegacyWriteMapper#lock(long)} 查出目标预约（不存在抛出 404），最后执行 {@link #scope(LoginUser, String, Map)} 验证数据范围。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无独立 {@code @Transactional}（若上层开启只读/读写事务则自动加入）；同时校验功能权限（401/403）与行级校区/归属范围（403）。</p>
     * <p><b>边界与异常处理：</b>预约不存在抛出 404；无该预约或校区权限抛出 403。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentById}/{@code ByNo}/{@code ByCheckInCode} ← {@code DoupiRecruitAppointmentController#getInfo}、{@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}；{@code RecruitLegacyWriteServiceTest}。</li>
     *   <li>内部依赖：{@link #staff(String)}、{@link #required(Map)}、{@link #scope(LoginUser, String, Map)}。</li>
     *   <li>下游交互：{@link RecruitLegacyWriteMapper#lock(long)}（表 {@code doupi_recruit_appointment}）、{@link RecruitLegacyWriteMapper#campusAllowed}（表 {@code recruit_campus_scope}）。</li>
     *   <li>返回流向：校验通过正常返回，否则抛出 {@link ServiceException} 阻断后续详情返回。</li>
     * </ul></p>
     *
     * @param id         访校预约主键 {@code appointment_id}
     * @param permission 读取场景所需权限字符（如 {@code "recruit:appointment:query"}、{@code "recruit:verify:edit"}）
     */
    public void requireRead(long id,String permission) {
        LoginUser actor=staff(permission);scope(actor,permission,required(mapper.lock(id)));
    }
    /**
     * 旧后台员工编辑预约的受控办理入口（仅允许合法状态跃迁与审核备注更新）。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验员工登录态及 {@code "recruit:appointment:edit"} 权限，校验 {@code request.getAppointmentId()} 非空；</li>
     *   <li>调用 {@link RecruitLegacyWriteMapper#lock(long)} 悲观锁定预约行并通过 {@link #scope} 校验校区/指派人权限；</li>
     *   <li>通过 {@link #unchanged} 逐项比对 16 个核心业务事实与凭证字段（家长姓名/手机、学生信息、校区、日期时段、openid、核销码、预约单号、接待老师、访客备注），任何非空传参若与原值不一致立即抛出 422 拒绝篡改；</li>
     *   <li>读取原状态 {@code before} 与期望状态 {@code after}，清洗 {@code auditRemark}（缺省为 {@code "学校办理预约"}，最长 500 字符）；若状态与备注均未变化则幂等返回 {@code 1}；</li>
     *   <li>按严格状态机映射动作码：{@code PENDING → APPROVED} 为 {@code CONFIRM}，{@code PENDING/APPROVED → CANCELLED} 为 {@code CANCEL}，状态不变仅改备注为 {@code REMARK}；其他跃迁一律抛出 409；</li>
     *   <li>调用 {@link #write} 原子更新状态、记录审计流水并在状态变化时通知访客。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保障行锁持有至 CAS 更新、审计入库与访客通知全部提交完成。</li>
     *   <li>权限校验：校验 {@code recruit:appointment:edit} 权限及目标预约的数据范围（401/403）。</li>
     *   <li>参数校验：校验 {@code appointmentId} 非空（422）、{@code auditRemark} 长度 ≤ 500（422）及 16 个禁止修改字段的不可变性（422）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 预约不存在返回 404；尝试篡改事实字段或备注超长返回 422；非法状态流转（如已取消再确认、已核销再取消）或并发版本冲突返回 409。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment} ← {@code DoupiRecruitAppointmentController#edit}（{@code PUT /recruit/appointment}）、{@code AppointmentDetailHandler}（经 {@code DoupiWxDispatcherController}）；{@code RecruitLegacyWriteServiceTest}。</li>
     *   <li>内部依赖：{@link #staff(String)}、{@link #required(Map)}、{@link #scope(LoginUser, String, Map)}、{@link #unchanged(Map, String, Object)}、{@link #write(LoginUser, Map, String, String, String)}、{@link #error(int, String)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link RecruitLegacyWriteMapper#lock(long)} / {@link RecruitLegacyWriteMapper#campusAllowed} / {@link RecruitLegacyWriteMapper#transition(Map)} / {@link RecruitLegacyWriteMapper#audit(Map)} → 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}；</li>
     *       <li>{@link VisitorAppointmentMapper#notifyVisitor} → 表 {@code recruit_notification}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回影响行数 {@code 1} 给上层服务与控制器/网关处理器。</li>
     * </ul></p>
     *
     * @param request 旧后台提交的预约更新请求实体
     * @return 成功办理或无变更幂等返回 {@code 1}
     * @throws ServiceException 未登录（401）、无权限（403）、预约不存在（404）、状态跃迁非法或版本冲突（409）、缺少 ID/篡改禁用字段/备注超长（422）
     */
    @Transactional
    public int update(DoupiRecruitAppointment request) {
        String permission="recruit:appointment:edit"; LoginUser actor=staff(permission);
        if(request.getAppointmentId()==null) throw error(422,"缺少预约编号");
        Map<String,Object> row=required(mapper.lock(request.getAppointmentId()));scope(actor,permission,row);
        // 锁定核心业务事实与凭证归属字段，防止旧编辑接口被用于任意替换家长、学生、校区或接待人
        unchanged(row,"parent_name",request.getParentName());unchanged(row,"parent_phone",request.getParentPhone());
        unchanged(row,"student_name",request.getStudentName());unchanged(row,"student_grade",request.getStudentGrade());
        unchanged(row,"student_gender",request.getStudentGender());unchanged(row,"current_school",request.getCurrentSchool());
        unchanged(row,"campus_id",request.getCampusId());unchanged(row,"campus_name",request.getCampusName());
        unchanged(row,"visit_date",request.getVisitDate());unchanged(row,"time_slot",request.getTimeSlot());
        unchanged(row,"openid",request.getOpenid());unchanged(row,"check_in_code",request.getCheckInCode());
        unchanged(row,"appointment_no",request.getAppointmentNo());unchanged(row,"teacher_id",request.getTeacherId());
        unchanged(row,"teacher_name",request.getTeacherName());unchanged(row,"remark",request.getRemark());
        String before=Objects.toString(row.get("status"),"");String after=request.getStatus()==null?before:request.getStatus();
        String reason=request.getAuditRemark()==null?"学校办理预约":request.getAuditRemark().trim();
        if(reason.length()>500) throw error(422,"备注过长");
        if(before.equals(after) && Objects.equals(Objects.toString(row.get("audit_remark"),""),reason)) return 1;
        String action;
        if("PENDING".equals(before)&&"APPROVED".equals(after)) action="CONFIRM";
        else if(List.of("PENDING","APPROVED").contains(before)&&"CANCELLED".equals(after)) action="CANCEL";
        else if(before.equals(after)) action="REMARK";
        else throw error(409,"预约状态已变更，不允许该操作");
        write(actor,row,action,after,reason);return 1;
    }
    /**
     * 根据到校核销凭证码在现场执行访校预约核销。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验员工登录态及 {@code "recruit:verify:edit"} 权限；</li>
     *   <li>校验 {@code code} 符合 {@code [A-Za-z0-9_-]{6,64}} 格式，调用 {@link RecruitLegacyWriteMapper#idsByCode(String)} 反查匹配记录；若数量 {@code != 1}（不存在或存在重复核销码歧义）则抛出 404；</li>
     *   <li>调用 {@link RecruitLegacyWriteMapper#lock(long)} 悲观锁定唯一命中记录并执行 {@link #scope} 校验校区/指派人权限；</li>
     *   <li>加锁后再次核对 {@code check_in_code} 仍与入参一致（防止加锁前已被取消置空或替换），并校验预约 {@code visit_date} 必须等于 {@code Asia/Shanghai} 当日日期；</li>
     *   <li>若状态已为 {@code VERIFIED} 则幂等返回 {@code true}；若非 {@code APPROVED} 则抛出 409 拒绝核销；</li>
     *   <li>调用 {@link #write} 以 {@code action="VERIFY"}、目标状态 {@code "VERIFIED"} 更新记录、写审计流水并通知访客，最后返回 {@code true}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保加锁复核、CAS 状态跃迁、审计写入与通知在同一事务内提交。</li>
     *   <li>权限校验：校验 {@code recruit:verify:edit} 权限及目标预约的校区/接待人数据范围（401/403）。</li>
     *   <li>参数校验：正则校验 {@code code} 格式（{@code [A-Za-z0-9_-]{6,64}}），不通过抛出 422。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>重复核销同一个已处于 {@code VERIFIED} 状态（且仍为当日）的预约时幂等返回 {@code true}，不重复写审计与通知；</li>
     *   <li>非当日到访日期、凭证在并发中被取消置空或处于 {@code PENDING}/{@code CANCELLED} 状态均抛出 409。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiRecruitAppointmentServiceImpl#verifyAppointment} ← {@code DoupiRecruitAppointmentController#verify}（{@code POST /recruit/appointment/verify}）、{@code TeacherVerifyHandler}（经 {@code DoupiWxDispatcherController}）；{@code RecruitLegacyWriteServiceTest}。</li>
     *   <li>内部依赖：{@link #staff(String)}、{@link #required(Map)}、{@link #scope(LoginUser, String, Map)}、{@link #write(LoginUser, Map, String, String, String)}、{@link #error(int, String)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link RecruitLegacyWriteMapper#idsByCode(String)} / {@link RecruitLegacyWriteMapper#lock(long)} / {@link RecruitLegacyWriteMapper#campusAllowed} / {@link RecruitLegacyWriteMapper#transition(Map)} / {@link RecruitLegacyWriteMapper#audit(Map)} → 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}；</li>
     *       <li>{@link VisitorAppointmentMapper#notifyVisitor} → 表 {@code recruit_notification}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code true} 给上层服务与控制器/网关处理器。</li>
     * </ul></p>
     *
     * @param code 访客出示的到校核销码（6~64 位字母、数字、下划线或短横线）
     * @return 核销成功或已核销幂等返回 {@code true}
     * @throws ServiceException 未登录（401）、无权限（403）、凭证不存在或有歧义（404）、凭证失效/非当日/状态不可核销/并发冲突（409）、凭证格式无效（422）
     */
    @Transactional
    public boolean verify(String code) {
        LoginUser actor=staff("recruit:verify:edit");
        if(code==null||!code.matches("[A-Za-z0-9_-]{6,64}")) throw error(422,"到校凭证格式无效");
        List<Long> ids=mapper.idsByCode(code);if(ids.size()!=1) throw error(404,"到校凭证不存在或有歧义，请人工核实");
        Map<String,Object> row=required(mapper.lock(ids.get(0)));scope(actor,"recruit:verify:edit",row);
        // 加锁后二次比对 check_in_code，防止 idsByCode 与 lock 间隙内预约被取消导致凭证已清除
        if(!Objects.equals(code,row.get("check_in_code"))) throw error(409,"凭证已失效");
        // 到访日期展示与核销边界统一以 Asia/Shanghai 本地自然日为准
        if(!LocalDate.now(ZoneId.of("Asia/Shanghai")).toString().equals(Objects.toString(row.get("visit_date"),""))) throw error(409,"仅可核销当日到访预约");
        if("VERIFIED".equals(row.get("status"))) return true;
        if(!"APPROVED".equals(row.get("status"))) throw error(409,"预约未确认或已取消，不能核销");
        write(actor,row,"VERIFY","VERIFIED","学校现场核验到校");return true;
    }
    /**
     * 统一执行预约 CAS 状态跃迁、审计流水落库及访客状态变更通知投递。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>组装包含预约 ID、当前员工 ID/昵称（缺省 {@code "学校接待员"}）、原状态、目标状态、乐观锁 {@code version}、动作码、办理备注及新生成的 32 位核销码 {@code code} 的命令 Map；</li>
     *   <li>调用 {@link RecruitLegacyWriteMapper#transition(Map)} 执行带 {@code version} 与 {@code status} 的 CAS 更新，若影响行数 {@code != 1} 则抛出 409 回滚；</li>
     *   <li>调用 {@link RecruitLegacyWriteMapper#audit(Map)} 写入 {@code recruit_appointment_action} 审计轨迹；</li>
     *   <li>若预约绑定了访客外部身份 {@code visitor_identity_id} 且状态确实发生了改变，调用 {@link VisitorAppointmentMapper#notifyVisitor} 向访客推送站内通知。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无独立事务注解，完全运行于 {@link #update} / {@link #verify} 开启的 {@code @Transactional} 事务内；纯内部协作写方法。</p>
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>仅当 {@code row.get("visitor_identity_id")} 为数值类型（即新版微信访客预约，旧历史无主数据跳过）且状态变更时才发通知，避免纯改备注触发无效打扰；</li>
     *   <li>CAS 更新返回非 1 立即抛出 409 回滚事务，确保状态更新与审计留痕严格原子一致。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #update(DoupiRecruitAppointment)}、{@link #verify(String)}。</li>
     *   <li>内部依赖：{@link #error(int, String)}。</li>
     *   <li>下游交互：{@link RecruitLegacyWriteMapper#transition(Map)}（更新 {@code doupi_recruit_appointment}）、{@link RecruitLegacyWriteMapper#audit(Map)}（插入 {@code recruit_appointment_action}）、{@link VisitorAppointmentMapper#notifyVisitor}（插入 {@code recruit_notification}）。</li>
     *   <li>返回流向：无返回值；失败时通过异常触发事务回滚。</li>
     * </ul></p>
     *
     * @param actor  当前操作员工会话主体
     * @param row    已加行锁的预约数据库行 Map
     * @param action 状态机动作码（{@code CONFIRM} / {@code CANCEL} / {@code VERIFY} / {@code REMARK}）
     * @param after  目标状态值
     * @param reason 办理说明或备注
     */
    private void write(LoginUser actor,Map<String,Object> row,String action,String after,String reason) {
        Map<String,Object> command=new HashMap<>();
        long id=((Number)row.get("appointment_id")).longValue();
        command.putAll(Map.of("id",id,"user",actor.getUserId(),"name",Objects.toString(actor.getUser().getNickName(),"学校接待员"),
            "before",row.get("status"),"after",after,"version",row.get("version"),"action",action,"reason",reason,
            "code",UUID.randomUUID().toString().replace("-","")));
        if(mapper.transition(command)!=1) throw error(409,"预约已变更，请刷新");
        mapper.audit(command);
        // 仅针对绑定了新版微信外部身份的预约且状态实际发生变化时发送通知，纯修改备注不打扰访客
        if(row.get("visitor_identity_id") instanceof Number identity && !Objects.equals(row.get("status"),after))
            notices.notifyVisitor(id,identity.longValue(),"预约状态更新","请在本人预约详情查看学校办理结果。");
    }
    /**
     * 校验旧编辑入口传入的可选字段未篡改数据库既有业务事实。
     *
     * <p><b>核心业务逻辑：</b>若请求参数 {@code input} 不为 {@code null} 且其字符串表示与数据库原值不相等，则抛出 422 拒绝修改。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态参数不可变守护工具方法。</p>
     * <p><b>边界与异常处理：</b>当前端未传该字段（{@code input == null}）时视为未修改直接放行；使用 {@code Objects.toString(value, "")} 统一处理空值与非字符串字段（如 Date/Long）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #update(DoupiRecruitAppointment)}。</li>
     *   <li>内部依赖：{@link #error(int, String)}。</li>
     *   <li>下游交互：无数据库交互。</li>
     *   <li>返回流向：一致则正常返回，不一致则抛出 422 {@link ServiceException} 阻断更新。</li>
     * </ul></p>
     *
     * @param row   锁定读取的数据库原始行 Map
     * @param key   数据库列名
     * @param input 请求实体对应字段值
     */
    private static void unchanged(Map<String,Object> row,String key,Object input) {
        if(input!=null&&!Objects.toString(input,"").equals(Objects.toString(row.get(key),""))) throw error(422,"该旧入口不能修改预约身份、资料、校区、日期或接待归属，请使用专用办理流程");
    }
    /**
     * 校验查询或加锁返回的预约行非空，不存在时统一抛出 404 异常。
     *
     * <p><b>核心业务逻辑：</b>判断 {@code row == null || row.isEmpty()}，为空则抛出 404 {@link ServiceException}，否则原样返回。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态非空断言方法。</p>
     * <p><b>边界与异常处理：</b>兜底拦截 {@code null} 与空 Map，防止后续字段读取抛出空指针。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #requireRead(long, String)}、{@link #update(DoupiRecruitAppointment)}、{@link #verify(String)}。</li>
     *   <li>内部依赖：{@link #error(int, String)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回确认非空的预约记录 Map。</li>
     * </ul></p>
     *
     * @param row {@link RecruitLegacyWriteMapper#lock(long)} 返回的预约行 Map
     * @return 非空的预约记录 Map
     */
    private static Map<String,Object> required(Map<String,Object> row) {if(row==null||row.isEmpty()) throw error(404,"预约不存在");return row;}
    /**
     * 构造带 HTTP 状态码的业务异常实例。
     *
     * <p><b>核心业务逻辑：</b>创建并返回 {@code new ServiceException(message, code)}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务；静态异常工厂方法。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类各业务与校验方法。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：交由上层控制器或全局异常处理器映射为对应 HTTP 状态码响应。</li>
     * </ul></p>
     *
     * @param code    HTTP 状态码（如 401、403、404、409、422）
     * @param message 面向用户的中文错误提示
     * @return 封装好状态码与文案的 {@link ServiceException}
     */
    private static ServiceException error(int code,String message) {return new ServiceException(message,code);}
}
