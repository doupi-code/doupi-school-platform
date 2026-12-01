package com.doupi.recruit.handler.impl;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 预约详情与取消处理器
 * <p>
 * 所属模块：doupi-recruit（招生与访校预约模块）<br>
 * 所属分层：Handler（微信/Web 网关动作处理器组件，实现 {@link com.doupi.recruit.handler.WxActionHandler}）<br>
 * 核心职责：统一处理访校预约的详情查看（{@code appointment.detail} / {@code appointment.adminDetail}）与取消操作（{@code appointment.cancel} / {@code appointment.adminCancel}），并根据网关注入的 {@code _current_action} 区分家长本人操作与校方管理操作。<br>
 * 依赖组件：{@link AbstractWxActionHandler}（安全字段读取）、{@link IDoupiRecruitAppointmentService}（预约查询与更新服务）、{@link ServiceException}（业务异常）、{@link StringUtils}（字符串判空）、{@link LoginUser}（当前会话用户）。<br>
 * 业务定位与适用场景：复用同一处理器承载「查详情」和「取消」两类强关联场景。其中家长端入口（{@code appointment.detail}、{@code appointment.cancel}）在网关 {@code RETIRED_BOOKING_ACTIONS} 中已下线返回 410，而管理端入口（{@code appointment.adminDetail}、{@code appointment.adminCancel}）仍在网关 {@code hasAccess} 授权下服务校内管理员/教师。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li>上游调用方：Spring 启动时由 {@code WxActionHandlerRegistry#registerHandlers} 注册 4 个 Action；运行时由 {@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}）与 {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}）经 {@code execute} 与 {@code hasAccess} 校验权限后调用。</li>
 *   <li>下游依赖：{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentById} / {@code selectDoupiRecruitAppointmentByNo} / {@code updateDoupiRecruitAppointment} &rarr; {@code DoupiRecruitAppointmentServiceImpl} &rarr; {@code RecruitLegacyWriteService}（员工鉴权、数据范围校验、行锁与状态流转审计） &rarr; {@code DoupiRecruitAppointmentMapper} / {@code RecruitLegacyWriteMapper} &rarr; 数据库表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}。</li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@Component
public class AppointmentDetailHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务接口，负责按主键/预约编号查询及更新取消状态 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 获取当前处理器支持的所有网关 Action 名称
     * <p>
     * 业务步骤：注册家长端详情/取消及管理端详情/取消共 4 个 Action，复用同一套查询与归属处理框架。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验（由 {@code DoupiWxDispatcherController#hasAccess} 按具体 Action 分流校验）；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code WxActionHandlerRegistry#registerHandlers(List)}。</li>
     *   <li>内部依赖：{@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：注册至 {@code WxActionHandlerRegistry#handlerMap}。</li>
     * </ul>
     * </p>
     *
     * @return 包含 4 个预约详情/取消动作名称的列表
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("appointment.detail", "appointment.adminDetail", "appointment.cancel", "appointment.adminCancel");
    }

    /**
     * 根据当前网关 Action 执行预约详情查询或预约取消操作
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>读取网关注入的 {@code _current_action} 确定具体动作分支（网关在分发前已剥离客户端自传的下划线字段）。</li>
     *   <li>提取预约标识：优先取 {@code appointmentId}，其次取 {@code id}，同时读取 {@code appointmentNo}；若两者皆缺失则抛出 400 {@link ServiceException}。</li>
     *   <li>若存在数字主键 {@code id} 则调用 {@code selectDoupiRecruitAppointmentById}，否则按 {@code appointmentNo} 调用 {@code selectDoupiRecruitAppointmentByNo}；若结果为空则抛出 404 {@link ServiceException}。</li>
     *   <li>若动作为家长端 {@code appointment.detail} 或 {@code appointment.cancel}，核验当前登录用户手机号与预约记录 {@code parentPhone} 是否一致，不匹配同样抛出 404（避免暴露记录是否存在）。</li>
     *   <li>若动作为取消操作（{@code appointment.cancel} 或 {@code appointment.adminCancel}），构造仅含 {@code appointmentId} 与目标状态 {@code "CANCELLED"} 的更新对象并调用 {@code updateDoupiRecruitAppointment}；若影响行数为 0 则抛出 404，否则返回 {@code {"success": true}}。</li>
     *   <li>否则为详情查询操作，返回 {@code {"appointment": appointment}}。</li>
     * </ol>
     * 边界与异常说明：
     * <ul>
     *   <li>继承基类默认 {@code isAuthRequired() = true}，进入本方法前已由网关验证登录态；其中 {@code appointment.adminCancel} 需 {@code wx:admin} 权限，{@code appointment.adminDetail} 需 {@code wx:admin} 或 {@code wx:teacher} 权限。</li>
     *   <li>若 {@code id} 无法被 {@code Long.valueOf(id.toString())} 解析为长整型，会抛出 {@link NumberFormatException}（由网关捕获为 {@code IllegalArgumentException} 返回 400）。</li>
     *   <li>若在未经过网关鉴权的场景直接调用且 {@code loginUser} 或 {@code loginUser.getUser()} 为空，家长端分支校验手机号时会抛出 {@link NullPointerException}。</li>
     *   <li>若预约当前状态不允许变更为 {@code CANCELLED}（如已核销），下游 {@code RecruitLegacyWriteService#update} 会抛出 409 {@link ServiceException}；并发取消时乐观锁校验失败同样抛出 409。</li>
     * </ul>
     * 事务：本方法无 {@code @Transactional}，但下游 {@code selectDoupiRecruitAppointmentById}/{@code ByNo} 及 {@code RecruitLegacyWriteService#update} 均标注了 {@code @Transactional}；权限校验：无方法注解（依赖网关 {@code hasAccess} + 下游 {@code RecruitLegacyWriteService} 的 {@code recruit:appointment:query}/{@code edit} 校验）；参数校验：手工校验主键/单号非空。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}） / {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}） &rarr; {@code DoupiWxDispatcherController#execute}（注：{@code appointment.detail}/{@code cancel} 当前在网关层即被 {@code RETIRED_BOOKING_ACTIONS} 拦截返回 410）。</li>
     *   <li>内部依赖：{@link AbstractWxActionHandler#getSafeString(Map, String)}、{@link StringUtils#isEmpty(String)}、{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentByNo(String)}、{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentById(Long)}、{@link IDoupiRecruitAppointmentService#updateDoupiRecruitAppointment(DoupiRecruitAppointment)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>查询：{@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentById}/{@code ByNo} &rarr; {@code RecruitLegacyWriteService#requireRead}/{@code staff} &rarr; {@code DoupiRecruitAppointmentMapper} / {@code RecruitLegacyWriteMapper} &rarr; MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
     *       <li>取消：{@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment} &rarr; {@code RecruitLegacyWriteService#update} &rarr; {@code RecruitLegacyWriteMapper#lock}/{@code transition}/{@code audit} &rarr; MySQL 表 {@code doupi_recruit_appointment}（更新状态与清除核销码）、{@code recruit_appointment_action}（写审计日志）及按需触发 {@code VisitorAppointmentMapper#notifyVisitor}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：取消操作返回 {@code {"success": true}}，详情操作返回 {@code {"appointment": DoupiRecruitAppointment}} 给 {@code DoupiWxDispatcherController#execute} 封装响应。</li>
     * </ul>
     * </p>
     *
     * @param payload   请求载荷 Map；必含由网关写入的 {@code _current_action}，以及 {@code appointmentId}/{@code id}（可转 Long）或 {@code appointmentNo}（String）二者之一
     * @param loginUser 当前登录用户会话信息；在家长端分支用于读取 {@code loginUser.getUser().getPhonenumber()} 进行归属校验
     * @return 取消动作返回 {@code Map.of("success", true)}；详情动作返回 {@code Map.of("appointment", appointment)}
     * @throws ServiceException 当缺少预约标识（400）、预约不存在或非本人预约（404）、权限不足（403）或状态冲突（409）时抛出
     * @throws Exception        其他系统或数据访问异常
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        // 读取网关可信写入的当前 Action 名称，禁止信任客户端自带参数
        String action = getSafeString(payload, "_current_action");
        Object id = payload.getOrDefault("appointmentId", payload.get("id"));
        String number = getSafeString(payload, "appointmentNo");
        if (id == null && StringUtils.isEmpty(number))
        {
            throw new ServiceException("缺少预约标识", 400);
        }
        DoupiRecruitAppointment appointment = id == null
                ? appointmentService.selectDoupiRecruitAppointmentByNo(number)
                : appointmentService.selectDoupiRecruitAppointmentById(Long.valueOf(id.toString()));
        if (appointment == null)
        {
            throw new ServiceException("未找到预约", 404);
        }
        if ("appointment.detail".equals(action) || "appointment.cancel".equals(action))
        {
            String phone = loginUser.getUser().getPhonenumber();
            // 越权访问他人预约时统一返回 404，避免通过 403 泄露预约 ID/编号存在性
            if (StringUtils.isEmpty(phone) || !phone.equals(appointment.getParentPhone()))
            {
                throw new ServiceException("未找到预约", 404);
            }
        }
        if ("appointment.cancel".equals(action) || "appointment.adminCancel".equals(action))
        {
            // 仅传入主键与目标状态，避免触发下游 RecruitLegacyWriteService#unchanged 的字段防篡改校验失败
            DoupiRecruitAppointment update = new DoupiRecruitAppointment();
            update.setAppointmentId(appointment.getAppointmentId());
            update.setStatus("CANCELLED");
            if (appointmentService.updateDoupiRecruitAppointment(update) == 0)
            {
                throw new ServiceException("未找到预约", 404);
            }
            return Map.of("success", true);
        }
        return Map.of("appointment", appointment);
    }
}
