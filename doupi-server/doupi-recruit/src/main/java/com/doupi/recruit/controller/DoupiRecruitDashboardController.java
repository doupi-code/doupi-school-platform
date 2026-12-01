package com.doupi.recruit.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 招生数据看板控制器（后端分层：Controller）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）。<br>
 * 核心职责：向管理后台招生看板及大屏统计视图提供预约维度的聚合指标接口。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：若依基础控制器，提供 {@code success} 统一结果包装；</li>
 *   <li>{@link IDoupiRecruitAppointmentService}：访校预约业务接口（实现类 {@code DoupiRecruitAppointmentServiceImpl} 负责聚合计算）；</li>
 *   <li>Spring Security {@code @PreAuthorize}：接口级访问权限控制。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「招生数据看板」首页，按当前员工的权限范围汇总访校预约的总数、已核销数、待审核数、状态分布、年级分布及按访校日期趋势统计。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端 API 模块（{@code doupi-web-admin-react/src/api/recruit/dashboard.ts#getRecruitDashboardStats}，
 *       对应页面 {@code pages/recruit/dashboard/index.tsx}）；</li>
 *   <li>下游依赖：{@link IDoupiRecruitAppointmentService}（{@code DoupiRecruitAppointmentServiceImpl}）
 *       → {@code RecruitLegacyWriteService}（数据范围计算） &amp; {@code DoupiRecruitAppointmentMapper}
 *       → 数据表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/recruit/dashboard")
public class DoupiRecruitDashboardController extends BaseController
{
    /** 访校预约业务服务实例（复用于看板聚合统计，由 Spring 容器自动注入） */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 获取招生统计概览数据
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#getDashboardStats()}：
     *       服务层先通过 {@code RecruitLegacyWriteService.readScope("recruit:dashboard:view")} 推导当前登录员工的数据权限范围（全校区或负责/所属部门关联校区），
     *       随后依次调用 Mapper 按状态、按年级、按访校日期（全时间段）分组统计，并在内存中累加计算总预约数、已核销数（{@code VERIFIED}）与待审核数（{@code PENDING}）；</li>
     *   <li>调用 {@link BaseController#success(Object)} 将统计结果 {@code Map} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}（只读聚合查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:dashboard:view')")}；无入参，不涉及 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当权限范围内暂无预约数据时，{@code totalCount}/{@code verifiedCount}/{@code pendingCount} 为 {@code 0L}，各分布列表为空集合 {@code []}；若未登录或无员工权限，服务层抛出 401/403 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/dashboard/stats}（{@code dashboard.ts#getRecruitDashboardStats} → {@code pages/recruit/dashboard/index.tsx}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitAppointmentService#getDashboardStats()} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.getDashboardStats} → {@code RecruitLegacyWriteService.readScope("recruit:dashboard:view")} → {@code DoupiRecruitAppointmentMapper.countByStatus / countByGrade / countByVisitDate} → 聚合查询 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回包含看板统计字段（{@code totalCount}、{@code verifiedCount}、{@code pendingCount}、{@code statusStats}、{@code gradeStats}、{@code dateStats}）的 {@link AjaxResult} 供前端图表与指标卡片渲染。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@code Map<String, Object>}，包含汇总计数及按状态/年级/日期维度的统计列表
     */
    @PreAuthorize("@ss.hasPermi('recruit:dashboard:view')")
    @GetMapping("/stats")
    public AjaxResult getStats()
    {
        // 统计结果已由服务层按当前员工校区/接待权限过滤，确保看板数据不越权泄露跨校区明细
        Map<String, Object> stats = appointmentService.getDashboardStats();
        return success(stats);
    }
}
