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
 * 家长个人预约列表处理器
 * <p>
 * 所属模块：doupi-recruit（招生与访校预约模块）<br>
 * 所属分层：Handler（微信/Web 网关动作处理器组件，实现 {@link com.doupi.recruit.handler.WxActionHandler}）<br>
 * 核心职责：响应家长查询本人访校预约列表的网关指令（{@code appointment.list} / {@code appointment.queryByPhone}），按手机号或 {@code openid} 过滤预约记录并拦截无条件全表查询。<br>
 * 依赖组件：{@link AbstractWxActionHandler}（安全参数提取）、{@link IDoupiRecruitAppointmentService}（预约业务服务）、{@link StringUtils}（字符串判空）、{@link LoginUser}（登录用户模型）。<br>
 * 业务定位与适用场景：早期家长个人预约查询入口。当前版本中，网关 {@code DoupiWxDispatcherController} 已将 {@code appointment.list} 与 {@code appointment.queryByPhone} 纳入 {@code RETIRED_BOOKING_ACTIONS}（直接返回 410 引导使用新版入口）并列入 {@code PERSONAL_ACTIONS}（强制要求已认证且手机号已核验，且剥离客户端传入的 {@code openid}）；同时下游 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList} 会校验员工权限。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li>上游调用方：Spring 启动时由 {@code WxActionHandlerRegistry#registerHandlers} 注册；网关入口为 {@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}）与 {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}），当前会被网关 {@code RETIRED_BOOKING_ACTIONS} 前置拦截返回 410。</li>
 *   <li>下游依赖：{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList} &rarr; {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList} &rarr; {@code RecruitLegacyWriteService#readScope} &rarr; {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList} &rarr; 数据库表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@Component
public class AppointmentListHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务接口，用于执行条件化预约列表查询 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 获取当前处理器支持的网关 Action 名称列表
     * <p>
     * 业务步骤：返回 {@code appointment.list} 与历史别名 {@code appointment.queryByPhone}。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验；参数校验：无入参。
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
     * @return 支持的两个家长端查询动作名称列表
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("appointment.list", "appointment.queryByPhone");
    }

    /**
     * 声明该处理器是否要求登录认证
     * <p>
     * 业务步骤：返回 {@code false} 以兼容早期按手机号直查逻辑；但需注意网关 {@code DoupiWxDispatcherController} 未将本组动作列入 {@code PUBLIC_ACTIONS}，因此在网关侧实际仍强制要求认证（且当前已在网关层返回 410 下线）。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#execute}（用于与 {@code PUBLIC_ACTIONS} 组合判定认证开关）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回给网关鉴权分支；由于动作不在 {@code PUBLIC_ACTIONS} 中，网关仍会触发会话认证。</li>
     * </ul>
     * </p>
     *
     * @return {@code false}
     */
    @Override
    public boolean isAuthRequired()
    {
        return false; // 支持提供手机号查询，若已登录自动取当前用户
    }

    /**
     * 执行家长个人预约列表查询
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从 {@code payload} 依次提取 {@code parentPhone}，为空时回退提取 {@code phone}，并提取 {@code openid}。</li>
     *   <li>若传入的手机号与 {@code openid} 均为空，且当前 {@code loginUser} 及其用户对象非空，则自动从当前登录用户读取 {@code phonenumber}。</li>
     *   <li>空条件防护：若经过上述回退后手机号与 {@code openid} 仍然同时为空，直接返回空结果 {@code {"list": [], "total": 0}}，防止动态 SQL 退化为全表查询。</li>
     *   <li>将非空的 {@code phone} 与 {@code openid} 注入查询实体 {@link DoupiRecruitAppointment}，调用 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList} 获取匹配结果。</li>
     *   <li>组装 {@code list} 与 {@code total} 返回，并对 {@code null} 列表做空集合兜底。</li>
     * </ol>
     * 边界与异常说明：
     * <ul>
     *   <li>条件全空时直接短路返回空集合，不触发数据库 IO。</li>
     *   <li>即使 {@code payload} 或 {@code loginUser} 为 {@code null}，本方法内部分支均可安全处理而不抛空指针。</li>
     *   <li>若穿透至下游 {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList}，下游会调用 {@code RecruitLegacyWriteService#readScope("recruit:appointment:list")}，非授权员工会话将抛出 401/403 {@code ServiceException}，由网关统一捕获。</li>
     * </ul>
     * 事务：本方法无 {@code @Transactional}；权限校验：无注解校验（网关侧配置在 {@code RETIRED_BOOKING_ACTIONS} 与 {@code PERSONAL_ACTIONS}，下游 Service 校验 {@code recruit:appointment:list}）；参数校验：手工空条件拦截。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}） / {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}） &rarr; {@code DoupiWxDispatcherController#execute}（当前在网关层被 {@code RETIRED_BOOKING_ACTIONS} 拦截返回 410）。</li>
     *   <li>内部依赖：基类 {@link AbstractWxActionHandler#getSafeString(Map, String)}、{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}、{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}。</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList} &rarr; {@code RecruitLegacyWriteService#readScope("recruit:appointment:list")} &rarr; {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList} &rarr; MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
     *   <li>返回流向：返回 {@code {"list": ..., "total": ...}} 给网关封装响应或直接作为短路空结果返回。</li>
     * </ul>
     * </p>
     *
     * @param payload   请求载荷 Map；可包含 {@code parentPhone}/{@code phone}（家长手机号）与 {@code openid}（微信用户标识，网关侧会被清洗）
     * @param loginUser 当前登录用户会话信息（可为 {@code null}，未传查询条件时用于读取已绑定手机号）
     * @return 结果 Map，包含键 {@code list}（{@code List<DoupiRecruitAppointment>}，永不为 {@code null}）与 {@code total}（{@code int}，条数）
     * @throws Exception 当下游业务鉴权失败（{@code ServiceException}）或数据库查询异常时抛出
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        DoupiRecruitAppointment q = new DoupiRecruitAppointment();
        // 优先取标准字段 parentPhone，兼容旧版小程序传入的 phone 字段
        String phone = getSafeString(payload, "parentPhone");
        if (StringUtils.isEmpty(phone))
        {
            phone = getSafeString(payload, "phone");
        }
        String openid = getSafeString(payload, "openid");

        // 仅当未显式提供查询标识时，才回退取当前登录会话绑定的手机号
        if (StringUtils.isEmpty(phone) && StringUtils.isEmpty(openid) && loginUser != null && loginUser.getUser() != null)
        {
            phone = loginUser.getUser().getPhonenumber();
        }

        // 防范未传条件的全表泄露：无任何本人标识时直接短路返回空集合
        if (StringUtils.isEmpty(phone) && StringUtils.isEmpty(openid))
        {
            Map<String, Object> emptyRes = new HashMap<>();
            emptyRes.put("list", Collections.emptyList());
            emptyRes.put("total", 0);
            return emptyRes;
        }

        if (StringUtils.isNotEmpty(phone)) { q.setParentPhone(phone); }
        if (StringUtils.isNotEmpty(openid)) { q.setOpenid(openid); }

        List<DoupiRecruitAppointment> list = appointmentService.selectDoupiRecruitAppointmentList(q);
        Map<String, Object> res = new HashMap<>();
        // 对底层返回的 null 结果做兜底，保持接口输出结构稳定
        res.put("list", list != null ? list : Collections.emptyList());
        res.put("total", list != null ? list.size() : 0);
        return res;
    }
}
