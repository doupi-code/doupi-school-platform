package com.doupi.recruit.handler.impl;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 教师/管理端现场预约核销处理器（严格角色控制 + 真实核销人审计）。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信统一网关 {@code Action} 处理器实现类，位于网关控制器与业务 Service 层之间）</p>
 * <p>核心职责与功能定位：
 * 承接网关指令 {@code teacher.verifyAppointment}，对小程序/Web 端提交的到校核销码执行入参提取、核销人身份解析、
 * 预约存在性与权限范围校验以及到校核销状态流转，并在核销成功后回查最新预约详情返回给前端展示。</p>
 * <p>核心依赖组件与第三方库：
 * <ul>
 *   <li>继承 {@link AbstractWxActionHandler}：复用空值安全的请求载荷提取方法（{@code getSafeString}）。</li>
 *   <li>注入 {@link IDoupiRecruitAppointmentService}：执行核销码查询与到校核销事务处理。</li>
 *   <li>依赖 {@link LoginUser}、{@link StringUtils}、{@link DoupiRecruitAppointment} 与 Spring {@link Component}/{@link Autowired}、JDK 集合类。</li>
 * </ul></p>
 * <p>业务定位与适用场景：
 * 应用于学校招生接待老师或管理员在访客到校现场扫码/输码核销预约的场景；通过强制认证与角色限定（仅 {@code admin}/{@code teacher}），
 * 并由服务端安全上下文提取操作人，防止未授权人员或客户端伪造核销人完成现场核销。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.handler.WxActionHandlerRegistry}（Spring 容器启动时收集本 Bean 并注册 {@code teacher.verifyAppointment} 路由）、
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 经 {@code execute()} 鉴权后调度本类 {@code handle()}）。</li>
 *   <li>下游依赖：
 *     {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentByCheckInCode(String)} 与
 *     {@link IDoupiRecruitAppointmentService#verifyAppointment(String, String)}
 *     （由 {@code DoupiRecruitAppointmentServiceImpl}、{@code RecruitLegacyWriteService}、{@code DoupiRecruitAppointmentMapper}、
 *     {@code RecruitLegacyWriteMapper} 及 {@code VisitorAppointmentMapper} 访问 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、
 *     {@code recruit_appointment_action}、{@code recruit_notification} 数据表）。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class TeacherVerifyHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务，负责按核销码查询预约记录及执行现场核销状态流转 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 声明本处理器绑定的网关 Action 路由标识列表。
     *
     * <p>核心业务逻辑：返回仅包含 {@code "teacher.verifyAppointment"} 的不可变单元素列表，供网关路由注册表建立动作索引。</p>
     * <p>入参说明：无入参。</p>
     * <p>返回值说明：不可变的单元素字符串列表（固定包含 {@code "teacher.verifyAppointment"}），永不为 {@code null}。</p>
     * <p>异常与边界说明：无入参校验及受检异常抛出，基于 {@link Collections#singletonList(Object)} 返回只读列表。</p>
     * <p>事务 / 权限 / 参数校验标注：不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（应用启动自动注入注册阶段）。</li>
     *   <li>内部依赖：JDK {@link Collections#singletonList(Object)}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：动作标识作为 Key 写入 {@code WxActionHandlerRegistry.handlerMap}，供 {@code DoupiWxDispatcherController} 路由匹配。</li>
     * </ul>
     *
     * @return 仅包含 {@code "teacher.verifyAppointment"} 的不可变 Action 名称列表
     */
    @Override
    public List<String> getActions()
    {
        return Collections.singletonList("teacher.verifyAppointment");
    }

    /**
     * 声明该处理器是否要求登录认证。
     *
     * <p>核心业务逻辑：显式返回 {@code true}，强制要求调用方必须具备有效服务端登录会话。</p>
     * <p>入参说明：无入参。</p>
     * <p>返回值说明：固定返回布尔值 {@code true}。</p>
     * <p>异常与边界说明：无条件返回 {@code true}，不抛出异常。</p>
     * <p>事务 / 权限 / 参数校验标注：不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；认证闸门由网关控制器读取本方法结果后统一执行。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（请求路由后、鉴权校验前）。</li>
     *   <li>内部依赖：无内部子方法调用。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回 {@code true} 触发网关控制器通过 {@code MiniSessionService} 校验当前会话主体及外部微信身份隔离。</li>
     * </ul>
     *
     * @return 固定返回 {@code true}，表示必须已通过登录认证
     */
    @Override
    public boolean isAuthRequired()
    {
        return true;
    }

    /**
     * 声明允许执行本核销动作的网关扩展角色列表。
     *
     * <p>核心业务逻辑：限定仅拥有 {@code "admin"} 或 {@code "teacher"} 角色（对应权限标识 {@code wx:admin} 或 {@code wx:teacher}）的员工访问。</p>
     * <p>入参说明：无入参。</p>
     * <p>返回值说明：包含 {@code "admin"} 与 {@code "teacher"} 的固定长度列表（基于 {@link Arrays#asList(Object[])}）。</p>
     * <p>异常与边界说明：永不返回 {@code null}；若后续网关校验时登录主体缺少对应 {@code wx:} 角色且非 {@code *:*:*} 超管，将被网关以 403 拦截。</p>
     * <p>事务 / 权限 / 参数校验标注：不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；实际权限比对由网关控制器 {@code hasAccess} 完成。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（提取后传入 {@code hasAccess}）。</li>
     *   <li>内部依赖：JDK {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：传回网关控制器与 {@link LoginUser#getPermissions()} 比对，不满足时直接返回 403「无权限执行此操作」。</li>
     * </ul>
     *
     * @return 允许访问的角色短名列表 {@code ["admin", "teacher"]}
     */
    @Override
    public List<String> getRequiredRoles()
    {
        return Arrays.asList("admin", "teacher");
    }

    /**
     * 执行教师/管理员现场预约核销业务处理。
     *
     * <p>核心业务逻辑步骤：
     * <ol>
     *   <li><b>核销码提取与非空校验：</b>优先从 {@code payload} 读取 {@code checkInCode}，为空时兼容读取历史字段 {@code verifyCodePayload}；两者均为空则抛出 {@link IllegalArgumentException}。</li>
     *   <li><b>真实核销人审计解析：</b>初始化默认展示名 {@code "现场老师"}；若 {@code loginUser} 及其内部 {@code SysUser} 非空，则优先取用户昵称 {@code nickName}，为空时回退使用登录账号 {@code username}。</li>
     *   <li><b>核销前存在性与数据权限预检：</b>调用 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentByCheckInCode(String)} 查询预约记录（内部同时校验 {@code recruit:verify:edit} 权限与校区/接待归属范围）；记录不存在则抛出 {@link IllegalArgumentException}。</li>
     *   <li><b>执行核销状态流转：</b>调用 {@link IDoupiRecruitAppointmentService#verifyAppointment(String, String)} 完成事务化核销（乐观锁更新状态、记录审计流水与访客通知）；若返回 {@code false} 则抛出 {@link RuntimeException}。</li>
     *   <li><b>组装响应载荷：</b>回查更新后的最新预约实体，与 {@code success=true}、{@code message="核销成功"}、{@code verifier} 一并封装为 {@link Map} 返回。</li>
     * </ol></p>
     *
     * <p>入参说明：
     * <ul>
     *   <li>{@code payload}：网关清洗后的请求参数 {@link Map}（非 {@code null}，至少应包含 {@code checkInCode} 或 {@code verifyCodePayload} 字符串之一，否则触发参数异常）。</li>
     *   <li>{@code loginUser}：当前服务端会话认证通过的员工主体（正常网关流程非 {@code null}；本方法内部仍对 {@code loginUser} 及其 {@code getUser()} 做判空兜底）。</li>
     * </ul></p>
     *
     * <p>返回值说明：
     * 返回包含 4 个键的 {@link Map}&lt;{@link String}, {@link Object}&gt;：
     * <ul>
     *   <li>{@code success}（{@code Boolean}）：固定为 {@code true}（失败场景均通过异常中断，不返回 {@code false}）。</li>
     *   <li>{@code message}（{@code String}）：固定为 {@code "核销成功"}。</li>
     *   <li>{@code verifier}（{@code String}）：从 {@code loginUser} 提取的核销人名称（或兜底值 {@code "现场老师"}）。</li>
     *   <li>{@code appointment}（{@link DoupiRecruitAppointment}）：核销后回查的预约最新完整记录。</li>
     * </ul></p>
     *
     * <p>异常与边界处理：
     * <ul>
     *   <li>{@link IllegalArgumentException}：核销码为空或未查询到对应预约记录时抛出；上游 {@code DoupiWxDispatcherController} 捕获后统一映射为 400「请求参数无效」。</li>
     *   <li>{@code ServiceException}：下游 {@code DoupiRecruitAppointmentServiceImpl} / {@code RecruitLegacyWriteService} 在无 {@code recruit:verify:edit} 权限、越权校区（403）、核销码格式非法（422）、记录不存在/有歧义（404）、非当日到访或状态非 {@code APPROVED}（409）时抛出，由网关按白名单映射对应状态码。</li>
     *   <li>{@link RuntimeException}：{@code verifyAppointment} 返回 {@code false} 时抛出，网关捕获后映射为 500「服务处理异常」。</li>
     *   <li>并发与幂等：状态更新由下游 {@code RecruitLegacyWriteService.verify} 基于数据库行锁（{@code FOR UPDATE}）与 {@code version} 乐观锁控制；已核销（{@code VERIFIED}）记录会幂等返回 {@code true}。</li>
     * </ul></p>
     *
     * <p>事务 / 权限 / 参数校验标注：本方法自身未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 前置身份/角色校验由 {@code DoupiWxDispatcherController} 完成，事务与细粒度权限/数据范围校验由下游 Service 层承接。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch(Map)}（{@code POST /api/wx/dispatcher}）及 {@code dispatchV1(Map)}（{@code POST /api/v1/wx/dispatcher}）→ {@code execute(Map, String)}。</li>
     *   <li>内部依赖：父类 {@link #getSafeString(Map, String)}、{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}。</li>
     *   <li>下游交互：
     *     <ol>
     *       <li>{@code DoupiWxDispatcherController} → {@code TeacherVerifyHandler#handle} → {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentByCheckInCode(String)} → {@code DoupiRecruitAppointmentServiceImpl} → {@code RecruitLegacyWriteService.staff/requireRead} + {@code DoupiRecruitAppointmentMapper.selectDoupiRecruitAppointmentByCheckInCode}（查询 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}）；</li>
     *       <li>→ {@link IDoupiRecruitAppointmentService#verifyAppointment(String, String)} → {@code DoupiRecruitAppointmentServiceImpl} → {@code RecruitLegacyWriteService.verify}（{@code @Transactional}）→ {@code RecruitLegacyWriteMapper.idsByCode/lock/campusAllowed/transition/audit} + {@code VisitorAppointmentMapper.notifyVisitor}（操作 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}）；</li>
     *       <li>→ 再次调用 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentByCheckInCode(String)} 回查更新后的 {@code doupi_recruit_appointment} 记录。</li>
     *     </ol>
     *   </li>
     *   <li>返回流向：返回结果 {@link Map} 经 {@code DoupiWxDispatcherController} 封装为旧版 {@code {ok, errCode, errMsg, requestId, data}} 或新版 {@code ApiV1Response} 响应给前端。</li>
     * </ul>
     *
     * @param payload   清洗后的请求业务载荷，需包含 {@code checkInCode} 或 {@code verifyCodePayload}
     * @param loginUser 当前已认证的员工登录主体（用于审计核销人身份）
     * @return 包含 {@code success}、{@code message}、{@code verifier} 与核销后 {@code appointment} 对象的响应 Map
     * @throws Exception 参数缺失/记录不存在抛出 {@link IllegalArgumentException}，核销失败抛出 {@link RuntimeException}，或透传下游业务/数据异常
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        String code = getSafeString(payload, "checkInCode");
        // 兼容旧版前端字段名 verifyCodePayload，确保不同版本扫码组件平滑过渡
        if (StringUtils.isEmpty(code))
        {
            code = getSafeString(payload, "verifyCodePayload");
        }
        if (StringUtils.isEmpty(code))
        {
            throw new IllegalArgumentException("核销码不能为空");
        }

        // 真实核销人取自当前已通过认证的安全上下文，防止客户端篡改
        String verifier = "现场老师";
        if (loginUser != null && loginUser.getUser() != null)
        {
            // 优先使用教职工昵称作为展示核销人，未设置昵称时回退为登录用户名
            verifier = StringUtils.isNotEmpty(loginUser.getUser().getNickName()) 
                ? loginUser.getUser().getNickName() 
                : loginUser.getUsername();
        }

        // 核销前先查询确认预约存在且当前员工拥有对应校区的核销查验权限，避免无效写锁竞争
        DoupiRecruitAppointment existing = appointmentService.selectDoupiRecruitAppointmentByCheckInCode(code);
        if (existing == null)
        {
            throw new IllegalArgumentException("核销码无效或预约记录不存在");
        }
        // 委托 Service 层在事务及行锁/乐观锁保护下完成核销（注：底层持久化到表的 verifier 以服务端登录上下文昵称为准）
        boolean ok = appointmentService.verifyAppointment(code, verifier);
        if (!ok)
        {
            throw new RuntimeException("核销底层处理异常，请检查数据库连接后重试");
        }

        Map<String, Object> res = new HashMap<>();
        res.put("success", true);
        res.put("message", "核销成功");
        res.put("verifier", verifier);
        // 回查核销后的最新预约状态与 verifyTime 等持久化字段返回给前端即时刷新页面
        res.put("appointment", appointmentService.selectDoupiRecruitAppointmentByCheckInCode(code));
        return res;
    }
}
