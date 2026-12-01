package com.doupi.recruit.service;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.mapper.RecruitLegacyWriteMapper;
import com.doupi.recruit.mapper.VisitorAppointmentMapper;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/**
 * 旧版管理后台与教职工预约写操作安全适配器单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与访校预约模块）<br>
 * <b>所属分层：</b>单元测试（{@code Service} 层 {@link RecruitLegacyWriteService} 的鉴权、不可变字段保护与核销状态机测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 使用 Mockito 隔离会话服务与数据访问 Mapper，验证旧版员工办理预约适配服务 {@link RecruitLegacyWriteService} 的核心安全控制：
 * <ol>
 *   <li>未登录或未落在接待归属/授权校区数据范围内的教职工禁止确认预约，且不得触发状态跃迁 SQL；</li>
 *   <li>旧版通用编辑接口禁止篡改既有预约日期等业务事实字段（修改日期抛出 422 拒绝）；</li>
 *   <li>当日已确认（{@code APPROVED}）的预约允许经凭证核销为 {@code VERIFIED}，并同步写入操作审计流水；</li>
 *   <li>非当日未来日期预约或已取消（{@code CANCELLED}）预约严禁核销，防止提前核销或死灰复燃。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5 与 Mockito：构造 Mock 依赖及校验状态跃迁与审计调用次数；</li>
 *   <li>{@link RecruitLegacyWriteService}：被测旧版写操作安全适配器；</li>
 *   <li>{@link MiniSessionService}、{@link RecruitLegacyWriteMapper}、{@link VisitorAppointmentMapper}（均 Mock 化）；</li>
 *   <li>{@link DoupiRecruitAppointment}、{@link SysUser}、{@link LoginUser}、{@link ServiceException}、{@link ZoneId}（采用 {@code Asia/Shanghai} 核对当日来访日期）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 保障旧版后台编辑/核销入口与小程序教职工核销接口在兼容迁移后的权限隔离与状态机严谨性。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器；对应生产链路为 {@code DoupiRecruitAppointmentController}（{@code PUT /recruit/appointment}、{@code POST /recruit/appointment/verify}）→ {@code DoupiRecruitAppointmentServiceImpl} → {@link RecruitLegacyWriteService}，以及微信网关处理器 {@code TeacherVerifyHandler}。</li>
 *   <li><b>下游依赖：</b>调用被测 {@link RecruitLegacyWriteService#update(DoupiRecruitAppointment)} 与 {@link RecruitLegacyWriteService#verify(String)}；内部通过 Mockito 替身拦截 {@link MiniSessionService}、{@link RecruitLegacyWriteMapper}（生产表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}）与 {@link VisitorAppointmentMapper}。</li>
 * </ul></p>
 */
class RecruitLegacyWriteServiceTest {
    /** 模拟的会话与部门权限范围服务 */
    final MiniSessionService sessions=mock(MiniSessionService.class);
    /** 模拟的旧版预约受控写操作与审计 Mapper */
    final RecruitLegacyWriteMapper mapper=mock(RecruitLegacyWriteMapper.class);
    /** 模拟的访客消息通知 Mapper */
    final VisitorAppointmentMapper notices=mock(VisitorAppointmentMapper.class);
    /** 注入 Mock 依赖的被测旧版预约写操作适配服务 */
    final RecruitLegacyWriteService service=new RecruitLegacyWriteService(sessions,mapper,notices);
    /**
     * 为当前测试线程模拟登录的教职工账号及指定权限标识。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>创建编号为 {@code 42L}、昵称为 {@code "测试接待员"} 的 {@link SysUser}；</li>
     *   <li>打桩 {@code sessions.current()} 返回归属部门 {@code 5L} 且携带入参 {@code permission} 的 {@link LoginUser}；</li>
     *   <li>打桩 {@code sessions.scopeDeptIds(user, permission)} 返回部门范围 {@code {"5"}}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>测试辅助方法，无事务、安全与校验注解。</p>
     * <p><b>边界与异常处理：</b>假设传入 {@code permission} 非空；返回的 Mock 会话将在后续测试方法中被 {@link RecruitLegacyWriteService#staff(String)} 与 {@link RecruitLegacyWriteService#scope} 读取。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>本测试类内 {@link #unauthorizedOrOutOfScopeCannotConfirm()}、{@link #confirmedAppointmentCannotBeMovedToAnotherDate()}、{@link #approvedSameDayVisitCanBeVerifiedWithRootVersionAndAudit()}、{@link #futureVisitAndCancelledVisitCannotBeVerified()}。</li>
     *   <li><b>内部依赖：</b>{@link SysUser}、{@link LoginUser}。</li>
     *   <li><b>下游交互：</b>打桩 Mock {@link MiniSessionService#current()} 与 {@link MiniSessionService#scopeDeptIds}。</li>
     *   <li><b>返回流向：</b>无返回值，直接更新 Mock {@code sessions} 行为桩供被测服务读取。</li>
     * </ul></p>
     *
     * @param permission 授予模拟员工的菜单权限标识（如 {@code "recruit:appointment:edit"} 或 {@code "recruit:verify:edit"}）
     */
    void actor(String permission) {
        var user=new SysUser(42L); user.setNickName("测试接待员");
        when(sessions.current()).thenReturn(new LoginUser(42L,5L,user,Set.of(permission)));
        when(sessions.scopeDeptIds(user,permission)).thenReturn(Set.of("5"));
    }
    /**
     * 构造模拟数据库中已锁定的当日访校预约记录可变 Map 快照。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 使用 {@link HashMap} 包装不可变模板键值（含 {@code appointment_id=9L}、{@code campus_id="test"}、按 {@code Asia/Shanghai} 计算的当日 {@code visit_date}、乐观锁 {@code version=0L}、核销码 {@code "synthetic"} 及接待老师 {@code 42L}），以便各用例按需覆盖或移除字段。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>测试辅助方法，无事务、安全与校验注解。</p>
     * <p><b>边界与异常处理：</b>特意使用 {@link HashMap} 而非直接返回 {@code Map.of(...)}，以支持后续用例执行 {@code row.remove(...)} 或 {@code row.put(...)} 模拟数据边界变化。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>本测试类各 {@code @Test} 用例用于打桩 {@code mapper.lock(9L)} 返回值。</li>
     *   <li><b>内部依赖：</b>{@link LocalDate#now(ZoneId)}（与生产核销逻辑保持同一 {@code Asia/Shanghai} 时区基准）。</li>
     *   <li><b>下游交互：</b>无数据库交互（构造内存行数据模型，对应 {@code doupi_recruit_appointment} 表字段）。</li>
     *   <li><b>返回流向：</b>返回可变预约行 {@link Map} 供 {@code when(mapper.lock(9L)).thenReturn(...)} 使用。</li>
     * </ul></p>
     *
     * @param status 预约当前状态字符串（如 {@code "PENDING"}、{@code "APPROVED"}、{@code "CANCELLED"}）
     * @return 包含完整核心列的可变预约行快照 {@link Map}
     */
    Map<String,Object> row(String status) {
        // 使用 Asia/Shanghai 今日日期与 HashMap 可变副本，便于测试中局部修改 visit_date 或移除 assigned_teacher_user_id
        return new HashMap<>(Map.of("appointment_id",9L,"status",status,"campus_id","test","visit_date",LocalDate.now(ZoneId.of("Asia/Shanghai")).toString(),"version",0L,"check_in_code","synthetic","assigned_teacher_user_id",42L));
    }
    /**
     * 验证未登录或超出本人接待/授权校区范围的教职工无法确认预约。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>在未打桩 {@code sessions.current()}（默认返回 {@code null}）时调用 {@link RecruitLegacyWriteService#update(DoupiRecruitAppointment)} 尝试确认预约 {@code 9L}，断言抛出 {@link ServiceException}（401 未登录）；</li>
     *   <li>赋予员工 {@code recruit:appointment:edit} 权限，构造移除 {@code assigned_teacher_user_id}（非本人接待）且 {@code mapper.campusAllowed} 默认返回 {@code 0}（不在授权校区内）的待审记录；</li>
     *   <li>再次调用 {@code service.update(req)}，断言抛出状态码 403 的 {@link ServiceException}，并校验 {@code mapper.transition} 从未被调用。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解（被测 {@code update} 方法标注了 {@code @Transactional}）。</p>
     * <p><b>异常与边界处理：</b>验证认证门禁（401）与行级校区/接待归属授权门禁（403）协同生效，权限不足时提前阻断写库。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code PUT /recruit/appointment} → {@code DoupiRecruitAppointmentController#edit} → {@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment} → {@link RecruitLegacyWriteService#update}。</li>
     *   <li><b>内部依赖：</b>{@link RecruitLegacyWriteService#update} → {@code staff(String)}、{@code scope(LoginUser, String, Map)}。</li>
     *   <li><b>下游交互：</b>Mock {@link MiniSessionService} 与 {@link RecruitLegacyWriteMapper#lock}/{@code campusAllowed}（验证未触发 {@code transition}）。</li>
     *   <li><b>返回流向：</b>分别捕获 401/403 {@link ServiceException} 并验证状态码。</li>
     * </ul></p>
     */
    @Test void unauthorizedOrOutOfScopeCannotConfirm() {
        var req=new DoupiRecruitAppointment();req.setAppointmentId(9L);req.setStatus("APPROVED");
        assertThrows(ServiceException.class,()->service.update(req));
        // 移除本人接待归属且 campusAllowed 默认返回 0，验证无权限且非授权校区的员工被 403 拦截
        actor("recruit:appointment:edit"); var row=row("PENDING");row.remove("assigned_teacher_user_id");when(mapper.lock(9L)).thenReturn(row);
        assertEquals(403,assertThrows(ServiceException.class,()->service.update(req)).getCode());
        verify(mapper,never()).transition(anyMap());
    }
    /**
     * 验证旧版通用编辑接口不允许修改已确认预约的到访日期。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>设置具备 {@code recruit:appointment:edit} 权限的接待员，并打桩 {@code mapper.lock(9L)} 返回 {@code APPROVED} 状态记录；</li>
     *   <li>构造将 {@code visitDate} 篡改为 {@code "2099-01-01"} 的编辑请求并调用 {@link RecruitLegacyWriteService#update}；</li>
     *   <li>断言抛出状态码 422 的 {@link ServiceException}，且 {@code mapper.transition} 从未执行。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证不可变事实字段保护机制（{@code unchanged} 检查），禁止旧后台接口绕过名额与改期流程直接改写预约日期。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code PUT /recruit/appointment} → {@code DoupiRecruitAppointmentController#edit} → {@link RecruitLegacyWriteService#update}。</li>
     *   <li><b>内部依赖：</b>{@link RecruitLegacyWriteService#update} → {@code unchanged(Map, String, Object)}。</li>
     *   <li><b>下游交互：</b>Mock {@link RecruitLegacyWriteMapper#lock}（验证未调用 {@code transition}）。</li>
     *   <li><b>返回流向：</b>422 {@link ServiceException} 被 {@code assertThrows} 捕获并核验错误码。</li>
     * </ul></p>
     */
    @Test void confirmedAppointmentCannotBeMovedToAnotherDate() {
        actor("recruit:appointment:edit");when(mapper.lock(9L)).thenReturn(row("APPROVED"));
        var req=new DoupiRecruitAppointment();req.setAppointmentId(9L);req.setVisitDate("2099-01-01");
        assertEquals(422,assertThrows(ServiceException.class,()->service.update(req)).getCode());
        verify(mapper,never()).transition(anyMap());
    }
    /**
     * 验证当日已确认预约可通过合法核销码完成现场核销并写入审计记录。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>设置具备 {@code recruit:verify:edit} 权限的核销员；</li>
     *   <li>打桩 {@code mapper.idsByCode("synthetic")} 返回唯一主键 {@code [9L]}，{@code mapper.lock(9L)} 返回当日 {@code APPROVED} 记录（含 {@code version=0L}），且 {@code mapper.transition} 返回影响行数 {@code 1}；</li>
     *   <li>调用 {@link RecruitLegacyWriteService#verify(String)} 传入 {@code "synthetic"}，断言返回 {@code true} 且验证调用了 {@link RecruitLegacyWriteMapper#audit(Map)} 落库审计记录。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解（被测 {@code verify} 方法标注了 {@code @Transactional}）。</p>
     * <p><b>异常与边界处理：</b>验证正常核销全路径（码反查唯一性、权限与部门范围、凭证一致性、上海时区当日校验、CAS 版本更新及审计留痕）畅通无阻。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /recruit/appointment/verify}（或 {@code TeacherVerifyHandler}）→ {@link RecruitLegacyWriteService#verify(String)}。</li>
     *   <li><b>内部依赖：</b>{@link RecruitLegacyWriteService#verify(String)} → {@code staff}、{@code scope}、{@code write}。</li>
     *   <li><b>下游交互：</b>Mock {@link RecruitLegacyWriteMapper#idsByCode}、{@code lock}、{@code transition}、{@code audit}（生产对应表 {@code doupi_recruit_appointment}、{@code recruit_appointment_action}）。</li>
     *   <li><b>返回流向：</b>断言 {@code verify} 返回 {@code true} 且确认审计方法被触发。</li>
     * </ul></p>
     */
    @Test void approvedSameDayVisitCanBeVerifiedWithRootVersionAndAudit() {
        actor("recruit:verify:edit");when(mapper.idsByCode("synthetic")).thenReturn(List.of(9L));when(mapper.lock(9L)).thenReturn(row("APPROVED"));when(mapper.transition(anyMap())).thenReturn(1);
        assertTrue(service.verify("synthetic"));verify(mapper).audit(anyMap());
    }
    /**
     * 验证非当日的未来日期预约与已取消状态的预约均不得被核销。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>设置具备 {@code recruit:verify:edit} 权限的核销员并打桩 {@code idsByCode("synthetic")} 返回 {@code [9L]}；</li>
     *   <li>首先将 {@code visit_date} 篡改为未来日期 {@code "2099-01-01"} 调用 {@code service.verify("synthetic")}，断言抛出 {@link ServiceException}（409 仅可核销当日）；</li>
     *   <li>随后打桩 {@code mapper.lock(9L)} 返回当日但状态为 {@code CANCELLED} 的预约再次调用 {@code verify}，断言同样抛出 {@link ServiceException}（409 禁止核销已取消预约）；</li>
     *   <li>断言整个过程中 {@code mapper.transition} 从未被执行。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证核销前同时强制检查到访日期（上海时区当日）与前置状态（仅 {@code APPROVED} 可核销），杜绝提前核销或误核销已取消预约。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /recruit/appointment/verify}（或 {@code TeacherVerifyHandler}）→ {@link RecruitLegacyWriteService#verify(String)}。</li>
     *   <li><b>内部依赖：</b>{@link RecruitLegacyWriteService#verify(String)}。</li>
     *   <li><b>下游交互：</b>Mock {@link RecruitLegacyWriteMapper#idsByCode}、{@code lock}（验证未触达 {@code transition}）。</li>
     *   <li><b>返回流向：</b>两次 {@link ServiceException} 均被 {@code assertThrows} 捕获核验。</li>
     * </ul></p>
     */
    @Test void futureVisitAndCancelledVisitCannotBeVerified() {
        actor("recruit:verify:edit");when(mapper.idsByCode("synthetic")).thenReturn(List.of(9L));
        // 场景一：虽然状态为 APPROVED 但预约日期在未来，违反“仅限当日核销”约束
        var future=row("APPROVED");future.put("visit_date","2099-01-01");when(mapper.lock(9L)).thenReturn(future);
        assertThrows(ServiceException.class,()->service.verify("synthetic"));
        // 场景二：虽然为当日预约但状态已变为 CANCELLED，严禁核销
        when(mapper.lock(9L)).thenReturn(row("CANCELLED"));assertThrows(ServiceException.class,()->service.verify("synthetic"));
        verify(mapper,never()).transition(anyMap());
    }
}
