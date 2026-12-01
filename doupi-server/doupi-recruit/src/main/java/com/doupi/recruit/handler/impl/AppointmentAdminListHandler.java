package com.doupi.recruit.handler.impl;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 管理员/教师预约全局列表处理器（受角色严格保护）
 * <p>
 * 所属模块：doupi-recruit（招生与访校预约模块）<br>
 * 所属分层：Handler（微信/Web 网关动作处理器组件，实现 {@link com.doupi.recruit.handler.WxActionHandler}）<br>
 * 核心职责：响应管理端/教师端按状态、到访日期筛选访校预约列表的网关指令，是教职工在小程序/Web 网关侧查看全局预约数据的统一动作入口。<br>
 * 依赖组件：{@link AbstractWxActionHandler}（基类参数安全提取能力）、{@link IDoupiRecruitAppointmentService}（预约业务服务接口）、{@link LoginUser}（当前登录用户模型）、Spring {@code @Component}/{@code @Autowired}。<br>
 * 业务定位与适用场景：仅面向校内管理员（{@code admin}）与教师（{@code teacher}）开放，用于移动端或管理网关拉取受权限与校区数据范围约束的访校预约记录。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li>上游调用方：Spring 启动时由 {@code WxActionHandlerRegistry#registerHandlers} 扫描并注册；运行时由 {@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}）及 {@code DoupiWxDispatcherController#dispatchV1}（{@code POST /api/v1/wx/dispatcher}）统一通过 {@code execute} 分发调用。</li>
 *   <li>下游依赖：{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList} &rarr; {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList} &rarr; {@code RecruitLegacyWriteService#readScope}（员工鉴权与校区数据范围计算） &rarr; {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList} &rarr; 数据库表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@Component
public class AppointmentAdminListHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务接口，用于按条件及数据权限范围查询预约记录 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 获取当前处理器支持的所有网关 Action 名称
     * <p>
     * 业务步骤：返回两个兼容别名 {@code appointment.adminList} 与 {@code appointment.globalList}，供网关注册表建立路由映射。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验（由注册中心读取后交由网关统一鉴权）；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code WxActionHandlerRegistry#registerHandlers(List)}（容器初始化阶段）。</li>
     *   <li>内部依赖：{@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据库或外部接口调用。</li>
     *   <li>返回流向：返回列表注册至 {@code WxActionHandlerRegistry#handlerMap}，供 {@code DoupiWxDispatcherController} 根据请求 {@code action} 路由到本实例。</li>
     * </ul>
     * </p>
     *
     * @return 支持的 Action 名称列表，固定包含 {@code "appointment.adminList"} 和 {@code "appointment.globalList"}，不会为 {@code null}
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("appointment.adminList", "appointment.globalList");
    }

    /**
     * 声明该处理器是否要求请求必须经过登录认证
     * <p>
     * 业务步骤：显式返回 {@code true}，强制要求网关在分发前校验调用方会话有效性，防止未登录访客枚举全校预约列表。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验（网关依据本方法返回值执行认证拦截）；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#execute} 在校验 {@code PUBLIC_ACTIONS} 后调用。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库或外部接口调用。</li>
     *   <li>返回流向：返回 {@code true} 触发网关执行 {@code MiniSessionService#principal}/{@code current} 会话校验，未登录则返回 401。</li>
     * </ul>
     * </p>
     *
     * @return {@code true} 表示必须登录认证后方可访问
     */
    @Override
    public boolean isAuthRequired()
    {
        return true;
    }

    /**
     * 获取允许调用本处理器的角色标识列表
     * <p>
     * 业务步骤：限定仅拥有 {@code admin} 或 {@code teacher} 角色（对应网关权限前缀 {@code wx:admin} / {@code wx:teacher}）的员工可访问。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无注解校验（由网关 {@code DoupiWxDispatcherController#hasAccess} 比对权限集合）；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#execute} 调用并传入 {@code DoupiWxDispatcherController#hasAccess}。</li>
     *   <li>内部依赖：{@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据库或外部接口调用。</li>
     *   <li>返回流向：网关将角色拼接 {@code "wx:"} 前缀与用户 {@code permissions} 匹配（超管 {@code *:*:*} 直接放行），不匹配则返回 403。</li>
     * </ul>
     * </p>
     *
     * @return 允许访问的角色列表，固定为 {@code ["admin", "teacher"]}
     */
    @Override
    public List<String> getRequiredRoles()
    {
        return Arrays.asList("admin", "teacher");
    }

    /**
     * 执行管理端/教师端访校预约全局列表查询
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>构建查询条件实体 {@link DoupiRecruitAppointment}。</li>
     *   <li>从请求载荷 {@code payload} 中按需提取可选过滤条件 {@code status}（预约状态）和 {@code visitDate}（到访日期），通过基类 {@code getSafeString} 防止空值与首尾空白字符干扰。</li>
     *   <li>委托 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList} 查询符合条件的预约集合（底层会自动注入当前员工的校区/分配教师数据范围）。</li>
     *   <li>组装包含 {@code list} 与 {@code total} 的结果 Map，若底层返回 {@code null} 则兜底为空列表与 {@code 0}。</li>
     * </ol>
     * 边界与异常说明：
     * <ul>
     *   <li>若 {@code payload} 中未传 {@code status} 或 {@code visitDate}，则不设置对应过滤条件；注意网关已提前保证 {@code payload} 非 {@code null}，若外部单元测试直接传入 {@code null} 则 {@code payload.containsKey} 会抛出 {@link NullPointerException}。</li>
     *   <li>若底层服务鉴权失败或数据范围不足，会抛出 {@code ServiceException}（如 401/403），由 {@code DoupiWxDispatcherController#execute} 统一捕获并转换为错误响应。</li>
     * </ul>
     * 事务：本方法无 {@code @Transactional}；权限校验：无方法注解（依赖网关角色校验 + 下游 {@code RecruitLegacyWriteService#readScope} 的 {@code recruit:appointment:list} 权限及数据范围校验）；参数校验：无 {@code @Validated}，依赖 {@code getSafeString} 做字符串安全转换。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}） / {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}） &rarr; {@code DoupiWxDispatcherController#execute}。</li>
     *   <li>内部依赖：基类 {@link AbstractWxActionHandler#getSafeString(Map, String)}、{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}。</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentList} &rarr; {@code RecruitLegacyWriteService#readScope("recruit:appointment:list")} &rarr; {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList} &rarr; MySQL 表 {@code doupi_recruit_appointment}（联合 {@code recruit_campus_scope} 过滤校区权限）。</li>
     *   <li>返回流向：返回包含 {@code list}、{@code total} 的 {@code Map} 给 {@code DoupiWxDispatcherController#execute}，最终封装为旧网关格式或 {@code ApiV1Response} 响应客户端。</li>
     * </ul>
     * </p>
     *
     * @param payload   请求载荷 Map；支持可选键 {@code status}（字符串，预约状态如 {@code PENDING}/{@code APPROVED}/{@code VERIFIED}/{@code CANCELLED}）与 {@code visitDate}（字符串，到访日期如 {@code yyyy-MM-dd}）
     * @param loginUser 当前已认证的登录用户信息（本方法未直接使用，实际员工身份及数据范围由下游 Service 从会话上下文读取）
     * @return 结果 Map，包含键 {@code list}（{@code List<DoupiRecruitAppointment>}，永不为 {@code null}）和 {@code total}（{@code int}，列表条数）
     * @throws Exception 当下游业务鉴权失败（{@code ServiceException}）或数据库访问异常（{@code DataAccessException}）时向上抛出，由网关统一处理
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        DoupiRecruitAppointment q = new DoupiRecruitAppointment();
        // 仅在请求显式携带筛选键时注入查询条件，避免未传参时写入空字符串影响动态 SQL 判断
        if (payload.containsKey("status")) { q.setStatus(getSafeString(payload, "status")); }
        if (payload.containsKey("visitDate")) { q.setVisitDate(getSafeString(payload, "visitDate")); }
        
        List<DoupiRecruitAppointment> list = appointmentService.selectDoupiRecruitAppointmentList(q);
        Map<String, Object> res = new HashMap<>();
        // 对 Service 返回值做空指针兜底，保证前端/小程序始终收到标准集合结构
        res.put("list", list != null ? list : Collections.emptyList());
        res.put("total", list != null ? list.size() : 0);
        return res;
    }
}
