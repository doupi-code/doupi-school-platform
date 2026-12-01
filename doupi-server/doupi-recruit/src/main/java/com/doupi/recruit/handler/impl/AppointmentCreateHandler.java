package com.doupi.recruit.handler.impl;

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
 * 访校预约创建处理器
 * <p>
 * 所属模块：doupi-recruit（招生与访校预约模块）<br>
 * 所属分层：Handler（微信/Web 网关动作处理器组件，实现 {@link com.doupi.recruit.handler.WxActionHandler}）<br>
 * 核心职责：历史用于处理微信小程序/Web 网关提交访校预约创建请求（{@code appointment.create}），解析家长、学生、校区、日期与时段等入参并调用预约服务入库。<br>
 * 依赖组件：{@link AbstractWxActionHandler}（安全读取载荷字段）、{@link IDoupiRecruitAppointmentService}（预约业务服务）、{@link StringUtils}（空串判空工具）、{@link LoginUser}（登录用户模型）。<br>
 * 业务定位与适用场景：早期公开访校预约创建动作处理器。需注意当前版本中，网关 {@code DoupiWxDispatcherController.RETIRED_BOOKING_ACTIONS} 已将该动作标记为下线（返回 410），且下游 {@code DoupiRecruitAppointmentServiceImpl#insertDoupiRecruitAppointment} 亦已停用旧写入口（抛出 409 {@code ServiceException}），仅保留本处理器以维持历史注册与代码兼容。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li>上游调用方：Spring 启动时由 {@code WxActionHandlerRegistry#registerHandlers} 注册；网关入口为 {@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}）与 {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}），但当前会被 {@code execute} 中的 {@code RETIRED_BOOKING_ACTIONS} 前置拦截并返回 410。</li>
 *   <li>下游依赖：{@link IDoupiRecruitAppointmentService#insertDoupiRecruitAppointment} &rarr; {@code DoupiRecruitAppointmentServiceImpl#insertDoupiRecruitAppointment}（当前直接抛出 409 {@code ServiceException}，不再落库 {@code doupi_recruit_appointment}）。</li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@Component
public class AppointmentCreateHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务接口，用于执行预约创建持久化操作 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 获取当前处理器支持的网关 Action 名称列表
     * <p>
     * 业务步骤：返回单元素集合 {@code "appointment.create"}，供注册表建立动作路由。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code WxActionHandlerRegistry#registerHandlers(List)}。</li>
     *   <li>内部依赖：{@link Collections#singletonList(Object)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：写入 {@code WxActionHandlerRegistry#handlerMap}。</li>
     * </ul>
     * </p>
     *
     * @return 包含 {@code "appointment.create"} 的不可变单元素列表
     */
    @Override
    public List<String> getActions()
    {
        return Collections.singletonList("appointment.create");
    }

    /**
     * 声明该处理器是否要求登录认证
     * <p>
     * 业务步骤：返回 {@code false}，保留历史公开提交语义（家长与访客未登录也可提交预约）；但网关侧当前已先于鉴权将该动作拦截为 410 下线状态。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#execute}（若未被 {@code RETIRED_BOOKING_ACTIONS} 拦截且配合 {@code PUBLIC_ACTIONS} 判断）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：指示网关在放行该动作时跳过强登录校验。</li>
     * </ul>
     * </p>
     *
     * @return {@code false} 表示允许匿名调用
     */
    @Override
    public boolean isAuthRequired()
    {
        return false; // 家长与访客可提交预约
    }

    /**
     * 解析预约载荷并执行访校预约创建
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>初始化 {@link DoupiRecruitAppointment} 实体，提取 {@code parentName}、{@code parentPhone}、{@code studentName}，并为 {@code studentGender} 提供默认值 {@code "男"}。</li>
     *   <li>按新旧字段兼容顺序提取学生年级：优先读取 {@code studentGrade}，为空时回退读取 {@code intentionGrade}，仍为空时默认 {@code "高一"}。</li>
     *   <li>提取原毕业学校、校区 ID（默认 {@code "default"}）及校区名称（默认 {@code "汉外华襄主校区"}）。</li>
     *   <li>按兼容顺序提取预约日期（{@code visitDate} &rarr; {@code appointmentDate} &rarr; {@code "2026-10-01"}）与时段（{@code timeSlot} &rarr; {@code visitTime} &rarr; {@code "上午 09:00 - 11:30"}）。</li>
     *   <li>提取 {@code openid}：优先取载荷字段，若为空且 {@code loginUser} 及内部用户对象非空，则从用户 {@code remark} 中读取；最终兜底为空串，并设置 {@code remark} 与初始状态 {@code "APPROVED"}。</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#insertDoupiRecruitAppointment} 落库（注：当前实现会直接抛出 409 {@code ServiceException} 提示旧写入口已停用）。</li>
     *   <li>若入库成功，封装 {@code id}、{@code appointmentId}、{@code appointmentNo}、{@code checkInCode} 与 {@code status} 返回。</li>
     * </ol>
     * 边界与异常说明：
     * <ul>
     *   <li>所有字段均通过 {@code getSafeString} 提取，{@code payload} 中缺失或为 {@code null} 时使用兜底值，避免空指针；但若直接传入 {@code payload == null} 且未走网关包装，{@code getSafeString} 同样安全返回默认值。</li>
     *   <li>由于 {@code DoupiWxDispatcherController#execute} 会先在网关层过滤 {@code openid} 字段并拦截 {@code appointment.create}（返回 410），以及 {@code DoupiRecruitAppointmentServiceImpl#insertDoupiRecruitAppointment} 会抛出 409 {@code ServiceException}，正常运行时不会触发落库；若后续异常发生，由网关统一捕获返回对应错误码。</li>
     * </ul>
     * 事务：本方法无 {@code @Transactional}；权限校验：无注解校验（声明为无需认证）；参数校验：无 {@code @Validated}，仅做字段映射与默认值填充。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}） / {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}） &rarr; {@code DoupiWxDispatcherController#execute}（当前已被 {@code RETIRED_BOOKING_ACTIONS} 拦截返回 410）。</li>
     *   <li>内部依赖：基类 {@link AbstractWxActionHandler#getSafeString(Map, String, String)}/{@code getSafeString(Map, String)}、{@link StringUtils#isEmpty(String)}、{@link IDoupiRecruitAppointmentService#insertDoupiRecruitAppointment(DoupiRecruitAppointment)}。</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl#insertDoupiRecruitAppointment}（当前实现直接抛出 409 {@code ServiceException} 停用旧写入口，不操作数据库）。</li>
     *   <li>返回流向：正常情况下返回新预约的主键、编号、核销码与状态 Map 给网关封装；当前实际流向为在网关或 Service 层抛出业务异常响应。</li>
     * </ul>
     * </p>
     *
     * @param payload   请求载荷 Map；可包含 {@code parentName}、{@code parentPhone}、{@code studentName}、{@code studentGender}、{@code studentGrade}/{@code intentionGrade}、{@code currentSchool}、{@code campusId}、{@code campusName}、{@code visitDate}/{@code appointmentDate}、{@code timeSlot}/{@code visitTime}、{@code openid}、{@code remark}
     * @param loginUser 当前登录用户对象（公开访问场景下可为 {@code null}，非空时用于兜底读取 {@code remark} 中的 {@code openid}）
     * @return 创建成功时返回包含 {@code id}、{@code appointmentId}、{@code appointmentNo}、{@code checkInCode}、{@code status} 的 Map
     * @throws Exception 当下游服务抛出 {@code ServiceException}（如旧写入口已停用 409）或发生其他系统异常时抛出
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        DoupiRecruitAppointment app = new DoupiRecruitAppointment();
        app.setParentName(getSafeString(payload, "parentName", ""));
        app.setParentPhone(getSafeString(payload, "parentPhone", ""));
        app.setStudentName(getSafeString(payload, "studentName", ""));
        app.setStudentGender(getSafeString(payload, "studentGender", "男"));
        
        // 兼容历史小程序字段 intentionGrade，优先采用标准字段 studentGrade
        String grade = getSafeString(payload, "studentGrade");
        if (StringUtils.isEmpty(grade))
        {
            grade = getSafeString(payload, "intentionGrade", "高一");
        }
        app.setStudentGrade(grade);
        app.setCurrentSchool(getSafeString(payload, "currentSchool", ""));
        app.setCampusId(getSafeString(payload, "campusId", "default"));
        app.setCampusName(getSafeString(payload, "campusName", "汉外华襄主校区"));
        
        // 兼容历史字段 appointmentDate 与固定默认到访日期
        String vDate = getSafeString(payload, "visitDate");
        if (StringUtils.isEmpty(vDate))
        {
            vDate = getSafeString(payload, "appointmentDate", "2026-10-01");
        }
        app.setVisitDate(vDate);
        
        // 按新字段 timeSlot -> 旧字段 visitTime -> 默认上午时段 的优先级回退解析
        String timeSlot = getSafeString(payload, "timeSlot");
        if (StringUtils.isEmpty(timeSlot))
        {
            timeSlot = getSafeString(payload, "visitTime");
        }
        if (StringUtils.isEmpty(timeSlot))
        {
            timeSlot = "上午 09:00 - 11:30";
        }
        app.setTimeSlot(timeSlot);
        
        // 若当前已登录，记录 openid（历史用户表曾将 openid 暂存于 remark 字段）
        String openid = getSafeString(payload, "openid");
        if (StringUtils.isEmpty(openid) && loginUser != null && loginUser.getUser() != null)
        {
            openid = loginUser.getUser().getRemark();
        }
        app.setOpenid(openid != null ? openid : "");
        app.setRemark(getSafeString(payload, "remark", ""));
        // 旧版自助预约提交后直接置为 APPROVED，无需人工初审
        app.setStatus("APPROVED");

        appointmentService.insertDoupiRecruitAppointment(app);

        Map<String, Object> res = new HashMap<>();
        // 同时返回 id 与 appointmentId 以兼容不同前端版本的字段取值习惯
        res.put("id", app.getAppointmentId());
        res.put("appointmentId", app.getAppointmentId());
        res.put("appointmentNo", app.getAppointmentNo());
        res.put("checkInCode", app.getCheckInCode());
        res.put("status", app.getStatus());
        return res;
    }
}
