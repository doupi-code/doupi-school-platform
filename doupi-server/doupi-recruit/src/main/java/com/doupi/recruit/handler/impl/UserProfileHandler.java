package com.doupi.recruit.handler.impl;

import java.util.Arrays;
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
 * 用户个人中心与资料处理器。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信统一网关 {@code Action} 处理器实现类，位于网关控制器与业务 Service 层之间）</p>
 * <p>核心职责与功能定位：
 * 承接网关指令 {@code user.getProfile} 与 {@code profile.home}，结合当前已认证会话主体及安全覆盖后的手机号/OpenID 条件，
 * 统计名下关联预约记录数并解析展示姓名与网关角色标识，为前端个人中心首页提供聚合资料视图。</p>
 * <p>核心依赖组件与第三方库：
 * <ul>
 *   <li>继承 {@link AbstractWxActionHandler}：复用空值安全的请求载荷提取方法（{@code getSafeString}）。</li>
 *   <li>注入 {@link IDoupiRecruitAppointmentService}：按手机号/OpenID 及数据权限范围检索预约列表用于统计数量与补充姓名。</li>
 *   <li>依赖 {@link LoginUser}、{@link StringUtils}、{@link DoupiRecruitAppointment} 与 Spring {@link Component}/{@link Autowired}、JDK 集合类。</li>
 * </ul></p>
 * <p>业务定位与适用场景：
 * 用于小程序或 Web 端加载「我的 / 个人中心」基础资料与预约数量摘要。
 * 因 {@code user.getProfile} 与 {@code profile.home} 已被网关列入 {@code PERSONAL_ACTIONS}（且外部微信会话暂被网关拦截返回 403），
 * 实际线上请求进入本处理器前，网关会自动校验员工登录态并使用已核验手机号覆盖 {@code payload.phone}，防止越权查询他人资料。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.handler.WxActionHandlerRegistry}（Spring 启动时收集本 Bean 并注册 {@code user.getProfile}、{@code profile.home} 路由）、
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 经 {@code execute()} 鉴权与手机号注入后调度本类 {@code handle()}）。</li>
 *   <li>下游依赖：
 *     {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}
 *     （由 {@code DoupiRecruitAppointmentServiceImpl}、{@code RecruitLegacyWriteService}、{@code DoupiRecruitAppointmentMapper}
 *     访问 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope} 数据表）。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class UserProfileHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务，用于按条件查询当前用户数据权限范围内的关联预约列表 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 声明本处理器支持的所有网关 Action 路由标识列表。
     *
     * <p>核心业务逻辑：同时注册 {@code "user.getProfile"} 与别名 {@code "profile.home"}，兼容不同前端版本对个人中心资料接口的调用习惯。</p>
     * <p>入参说明：无入参。</p>
     * <p>返回值说明：固定包含 {@code "user.getProfile"} 和 {@code "profile.home"} 的定长列表。</p>
     * <p>异常与边界说明：无入参校验与受检异常抛出，基于 {@link Arrays#asList(Object[])} 返回非 {@code null} 列表。</p>
     * <p>事务 / 权限 / 参数校验标注：不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（应用启动自动注入注册阶段）。</li>
     *   <li>内部依赖：JDK {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：两个动作名分别作为 Key 写入 {@code WxActionHandlerRegistry.handlerMap}，均路由至本实例。</li>
     * </ul>
     *
     * @return 个人中心处理器支持的 Action 名称列表 {@code ["user.getProfile", "profile.home"]}
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("user.getProfile", "profile.home");
    }

    /**
     * 声明该处理器是否要求登录认证。
     *
     * <p>核心业务逻辑：显式返回 {@code true}，禁止未登录匿名访问个人资料与预约统计。</p>
     * <p>入参说明：无入参。</p>
     * <p>返回值说明：固定返回布尔值 {@code true}。</p>
     * <p>异常与边界说明：无条件返回 {@code true}，不抛出异常。</p>
     * <p>事务 / 权限 / 参数校验标注：不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；认证闸门由网关控制器统一执行。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（请求路由后、鉴权校验前）。</li>
     *   <li>内部依赖：无内部子方法调用。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回 {@code true} 触发网关控制器通过 {@code MiniSessionService} 校验当前会话主体并执行 {@code PERSONAL_ACTIONS} 手机号覆盖注入。</li>
     * </ul>
     *
     * @return 固定返回 {@code true}，表示必须经过登录认证
     */
    @Override
    public boolean isAuthRequired()
    {
        return true;
    }

    /**
     * 查询并组装当前登录用户的个人中心基础资料与预约统计摘要。
     *
     * <p>核心业务逻辑步骤：
     * <ol>
     *   <li><b>查询条件提取与上下文兜底：</b>从 {@code payload} 中安全提取 {@code phone} 与 {@code openid}（默认值均为空串 {@code ""}）；
     *     若 {@code phone} 为空且 {@code loginUser} 携带有效用户信息，则兜底读取 {@code loginUser.getUser().getPhonenumber()}。
     *     （经 {@code DoupiWxDispatcherController} 分发时，{@code openid} 已被剥离且 {@code phone} 已被登录员工核验手机号覆盖。）</li>
     *   <li><b>关联预约查询与数量统计：</b>构造 {@link DoupiRecruitAppointment} 查询对象（按非空 {@code phone}、{@code openid} 填充过滤条件），
     *     调用 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} 获取列表并计算条数 {@code count}。</li>
     *   <li><b>用户展示名称解析：</b>默认值为 {@code "访客家长"}；优先读取 {@code loginUser.getUser().getNickName()}，
     *     若为空则尝试回退取首条关联预约记录的 {@code parentName}。</li>
     *   <li><b>网关角色推导：</b>默认角色为 {@code "user"}；若 {@code loginUser.getPermissions()} 包含 {@code "wx:admin"} 则判定为 {@code "admin"}，
     *     否则若包含 {@code "wx:teacher"} 则判定为 {@code "teacher"}。</li>
     *   <li><b>组装结果：</b>将 {@code name}、{@code phone}、{@code role}、{@code appointmentCount} 写入 {@link Map} 返回。</li>
     * </ol></p>
     *
     * <p>入参说明：
     * <ul>
     *   <li>{@code payload}：网关清洗并注入个人手机号后的请求载荷 {@link Map}（允许空 Map；其中 {@code openid} 键在经过网关时已被剔除，直接单测调用时可作为可选过滤条件）。</li>
     *   <li>{@code loginUser}：当前服务端会话解析出的登录主体（网关调用时非 {@code null}；本方法内部对 {@code loginUser}、{@code getUser()} 与 {@code getPermissions()} 均做了空值防御）。</li>
     * </ul></p>
     *
     * <p>返回值说明：
     * 返回包含 4 个键的 {@link Map}&lt;{@link String}, {@link Object}&gt;：
     * <ul>
     *   <li>{@code name}（{@code String}）：用户展示名称（昵称 / 首条预约家长姓名 / 兜底 {@code "访客家长"}）。</li>
     *   <li>{@code phone}（{@code String}）：当前查询使用的手机号（无值时为空串 {@code ""}）。</li>
     *   <li>{@code role}（{@code String}）：网关端角色标识，取值为 {@code "admin"}、{@code "teacher"} 或 {@code "user"}。</li>
     *   <li>{@code appointmentCount}（{@code Integer}）：符合条件且在当前用户数据权限范围内的预约记录总数（空结果时为 {@code 0}）。</li>
     * </ul></p>
     *
     * <p>异常与边界处理：
     * <ul>
     *   <li>{@code loginUser} 为 {@code null}、{@code list} 为 {@code null} 或空列表时均安全降级，不会抛出 {@code NullPointerException}。</li>
     *   <li>下游 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} 内部会校验
     *     {@code recruit:appointment:list} 权限：若当前员工缺少该菜单权限或非有效员工会话，将抛出 {@code ServiceException}（401/403），由网关控制器统一拦截映射。</li>
     *   <li>若上游开启了 {@code PageHelper} 分页上下文，下游 Service 会保留并在拼接数据范围后恢复分页，导致 {@code count} 为当前页记录数；普通网关调用未开启分页时为全量命中数。</li>
     * </ul></p>
     *
     * <p>事务 / 权限 / 参数校验标注：本方法自身未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 前置登录认证与个人手机号覆盖由 {@code DoupiWxDispatcherController} 执行，列表查询权限与校区数据范围由下游 Service 层强制校验。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch(Map)}（{@code POST /api/wx/dispatcher}）及 {@code dispatchV1(Map)}（{@code POST /api/v1/wx/dispatcher}）→ {@code execute(Map, String)}。</li>
     *   <li>内部依赖：父类 {@link #getSafeString(Map, String, String)}、{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}。</li>
     *   <li>下游交互：{@code DoupiWxDispatcherController} → {@code UserProfileHandler#handle} → {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} → {@code DoupiRecruitAppointmentServiceImpl}（注入 {@code RecruitLegacyWriteService.readScope("recruit:appointment:list")}）→ {@code DoupiRecruitAppointmentMapper#selectDoupiRecruitAppointmentList}（查询 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}）。</li>
     *   <li>返回流向：返回包含个人资料摘要的 {@link Map}，经 {@code DoupiWxDispatcherController} 封装为旧版 {@code {ok, errCode, errMsg, requestId, data}} 或新版 {@code ApiV1Response} 返回给小程序/Web 个人中心页面。</li>
     * </ul>
     *
     * @param payload   网关清洗并覆盖注入手机号后的请求载荷
     * @param loginUser 当前服务端会话认证通过的登录用户主体
     * @return 包含 {@code name}、{@code phone}、{@code role}、{@code appointmentCount} 的个人中心资料 Map
     * @throws Exception 透传下游权限校验异常（如 {@code ServiceException} 401/403）或数据库访问异常
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        String phone = getSafeString(payload, "phone", "");
        String openid = getSafeString(payload, "openid", "");
        
        // 若入参未指定则从当前登录上下文中提取
        if (StringUtils.isEmpty(phone) && loginUser != null && loginUser.getUser() != null)
        {
            phone = loginUser.getUser().getPhonenumber();
        }

        DoupiRecruitAppointment q = new DoupiRecruitAppointment();
        // 仅在非空时设置过滤字段，避免空串覆盖 Mapper 动态 SQL 条件
        if (StringUtils.isNotEmpty(phone)) { q.setParentPhone(phone); }
        if (StringUtils.isNotEmpty(openid)) { q.setOpenid(openid); }
        
        List<DoupiRecruitAppointment> list = appointmentService.selectDoupiRecruitAppointmentList(q);
        int count = list != null ? list.size() : 0;
        // 优先展示系统账号昵称；无昵称时退化使用首条预约登记的家长姓名，最后兜底为通用访客称呼
        String userName = "访客家长";
        if (loginUser != null && loginUser.getUser() != null && StringUtils.isNotEmpty(loginUser.getUser().getNickName()))
        {
            userName = loginUser.getUser().getNickName();
        }
        else if (list != null && !list.isEmpty() && StringUtils.isNotEmpty(list.get(0).getParentName()))
        {
            userName = list.get(0).getParentName();
        }

        // 基于网关权限标识推导前端展示角色，管理员优先级高于教师
        String role = "user";
        if (loginUser != null && loginUser.getPermissions() != null)
        {
            if (loginUser.getPermissions().contains("wx:admin"))
            {
                role = "admin";
            }
            else if (loginUser.getPermissions().contains("wx:teacher"))
            {
                role = "teacher";
            }
        }

        Map<String, Object> res = new HashMap<>();
        res.put("name", userName);
        res.put("phone", phone);
        res.put("role", role);
        res.put("appointmentCount", count);
        return res;
    }
}
