package com.doupi.recruit.handler.impl;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 教师与后台看板统计数据处理器。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信网关 Action 处理器实现类，继承 {@link AbstractWxActionHandler} 并注册为 Spring {@code @Component}）</p>
 * <p>核心职责与功能定位：响应教师端及管理后台的招生预约看板统计查询指令，
 * 委托 {@link IDoupiRecruitAppointmentService#getDashboardStats()} 在当前员工数据范围内汇总总预约数、已核销数、待确认数及按状态/年级/日期维度的统计指标。</p>
 * <p>依赖组件：
 * <ul>
 *   <li>业务服务：{@link IDoupiRecruitAppointmentService}（聚合看板统计与行级数据范围控制）；</li>
 *   <li>网关底座与容器：{@link AbstractWxActionHandler}、{@link LoginUser}、Spring {@link Component} / {@link Autowired}。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：服务招生工作台与管理员驾驶舱数据看板（{@code teacher.stats}、{@code stats.dashboard}、{@code admin.dashboardStats}）。
 * 强制开启登录鉴权并声明需具备 {@code admin} 或 {@code teacher} 角色（其中 {@code admin.dashboardStats} 在网关 {@code DoupiWxDispatcherController.hasAccess} 中进一步收紧为仅 {@code wx:admin} 可访问）。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
 *     经 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#getHandler(String)} 路由分发调用；
 *     启动阶段由 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)} 读取 {@link #getActions()} 注册路由。</li>
 *   <li>下游依赖：
 *     {@link IDoupiRecruitAppointmentService#getDashboardStats()}
 *     （实现类 {@code DoupiRecruitAppointmentServiceImpl} → {@code RecruitLegacyWriteService.readScope("recruit:dashboard:view")} +
 *     {@code DoupiRecruitAppointmentMapper#countByStatus} / {@code countByGrade} / {@code countByVisitDate} →
 *     MySQL 表 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}）。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class TeacherStatsHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务，提供受校区与责任教师数据范围约束的看板汇总统计 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 声明本处理器支持的统计看板 Action 路由标识列表。
     *
     * <p>核心逻辑：将教师工作台统计、通用看板统计及管理员驾驶舱统计三个别名统一路由至本处理器。</p>
     * <p>事务与校验说明：无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解。</p>
     * <p>边界与异常说明：返回固定长度的 {@link List}，不为 {@code null}，不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（应用启动注入处理器 Bean 时调用）。</li>
     *   <li>内部依赖：调用 {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：将三个统计 Action 名称写入网关路由映射表。</li>
     * </ul>
     *
     * @return 包含 {@code teacher.stats}、{@code stats.dashboard}、{@code admin.dashboardStats} 的列表
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("teacher.stats", "stats.dashboard", "admin.dashboardStats");
    }

    /**
     * 声明本处理器强制要求登录认证。
     *
     * <p>核心逻辑：统计数据涉及校内招生体量与各校区生源分布，必须已登录在职员工方可访问，因此显式返回 {@code true}。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：恒返回 {@code true}，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（拦截未登录及外部微信访客请求）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：返回 {@code true} 触发网关 {@code MiniSessionService#current()} 会话校验，未登录返回 401。</li>
     * </ul>
     *
     * @return 固定返回 {@code true}
     */
    @Override
    public boolean isAuthRequired()
    {
        return true;
    }

    /**
     * 声明允许访问本统计处理器的网关扩展角色集合。
     *
     * <p>核心逻辑：声明要求具备 {@code "admin"} 或 {@code "teacher"} 角色（网关校验对应权限串 {@code "wx:admin"} / {@code "wx:teacher"}）；
     * 注意当具体 Action 为 {@code admin.dashboardStats} 时，网关 {@code hasAccess} 会优先收紧为仅允许 {@code "wx:admin"}（或通配符 {@code "*:*:*"}）访问。</p>
     * <p>事务与校验说明：无事务及 Spring Security 方法注解；角色列表由网关控制器统一比对。</p>
     * <p>边界与异常说明：返回固定两元素列表，不为 {@code null}，不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（提取后传入 {@code hasAccess}）。</li>
     *   <li>内部依赖：调用 {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：由网关对照当前登录员工 {@link LoginUser#getPermissions()} 判定放行或返回 403。</li>
     * </ul>
     *
     * @return 角色短名列表 {@code ["admin", "teacher"]}
     */
    @Override
    public List<String> getRequiredRoles()
    {
        return Arrays.asList("admin", "teacher");
    }

    /**
     * 执行招生预约统计看板数据查询。
     *
     * <p>核心逻辑：直接委托 {@link IDoupiRecruitAppointmentService#getDashboardStats()}，
     * 在当前员工权限及校区数据范围内聚合预约总数、已核销数、待确认数及按状态/年级/日期维度的统计数组。</p>
     * <p>事务与校验说明：本方法未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 前置网关角色校验由 {@code DoupiWxDispatcherController} 完成，数据范围与菜单权限 {@code recruit:dashboard:view} 由下游服务校验。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>本方法不读取 {@code payload} 与 {@code loginUser}（下游服务通过当前安全上下文解析员工身份与校区范围）；</li>
     *   <li>若当前员工缺少 {@code recruit:dashboard:view} 权限，下游 {@code readScope} 抛出 HTTP 403 {@code ServiceException}；</li>
     *   <li>数据库异常由上游网关控制器捕获并映射为 HTTP 503。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （承接 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 中的 {@code teacher.stats}、{@code stats.dashboard}、{@code admin.dashboardStats}）。</li>
     *   <li>内部依赖：委托 {@link IDoupiRecruitAppointmentService#getDashboardStats()}。</li>
     *   <li>下游交互：
     *     {@code DoupiRecruitAppointmentServiceImpl#getDashboardStats()} →
     *     {@code RecruitLegacyWriteService.readScope("recruit:dashboard:view")} +
     *     {@code DoupiRecruitAppointmentMapper}（{@code countByStatus}、{@code countByGrade}、{@code countByVisitDate}）→
     *     MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
     *   <li>返回流向：返回包含 {@code totalCount}、{@code verifiedCount}、{@code pendingCount}、{@code statusStats}、{@code gradeStats}、{@code dateStats} 的 {@link Map}
     *     至网关控制器，最终封装进响应 {@code data} 字段返回前端看板。</li>
     * </ul>
     *
     * @param payload 请求载荷 Map（统计查询无需额外业务过滤参数，当前未使用）
     * @param loginUser 当前已认证在职员工主体（下游服务从安全上下文读取，本方法未直接使用该引用）
     * @return 看板统计指标 {@link Map}（含汇总计数及多维度分布列表）
     * @throws Exception 权限不足抛出 {@code ServiceException} 或底层数据库访问异常
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        return appointmentService.getDashboardStats();
    }
}
