package com.doupi.recruit.controller;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.enums.BusinessType;
import com.doupi.recruit.domain.DoupiRecruitCampus;
import com.doupi.recruit.service.IDoupiRecruitCampusService;

/**
 * 校区信息管理控制器（后端分层：Controller）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）。<br>
 * 核心职责：提供招生校区的列表查询、单校区（含默认校区回退）详情获取及校区基础信息维护接口。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：若依基础控制器，提供 {@code success} 与 {@code toAjax} 统一响应封装；</li>
 *   <li>{@link IDoupiRecruitCampusService}：校区信息服务接口（实现类为 {@code DoupiRecruitCampusServiceImpl}）；</li>
 *   <li>Spring Security {@code @PreAuthorize} 与 {@link Log} 操作日志切面注解。</li>
 * </ul>
 * 业务定位与适用场景：用于管理后台「校区信息管理」配置校区展示标题、图文简介、经纬度、联系电话及发布状态，
 * 其中详情接口 {@code getInfo} 未设权限注解以便公共/门户或默认校区场景直接读取。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端 API 模块（{@code doupi-web-admin-react/src/api/recruit/campus.ts} 中的
 *       {@code listCampus}、{@code getCampus}、{@code updateCampus}，对应页面 {@code pages/recruit/campus/index.tsx}）；</li>
 *   <li>下游依赖：{@link IDoupiRecruitCampusService}（{@code DoupiRecruitCampusServiceImpl}）
 *       → {@code DoupiRecruitCampusMapper}
 *       → 数据表 {@code doupi_recruit_campus}。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/recruit/campus")
public class DoupiRecruitCampusController extends BaseController
{
    /** 校区信息业务服务实例（由 Spring 容器自动注入） */
    @Autowired
    private IDoupiRecruitCampusService campusService;

    /**
     * 获取校区信息列表（全量按排序号升序）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>构造空的 {@link DoupiRecruitCampus} 查询条件对象（不启用分页，返回全部校区配置）；</li>
     *   <li>调用 {@link IDoupiRecruitCampusService#selectDoupiRecruitCampusList(DoupiRecruitCampus)} 按 {@code sort_order ASC} 查询校区列表；</li>
     *   <li>调用 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:campus:list,recruit:campus:edit')")}；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：无校区数据时返回空集合 {@code []} 封装在 {@code AjaxResult.data} 中；未授权访问由 Spring Security 拦截返回 403。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/campus/list}（{@code campus.ts#listCampus} → {@code pages/recruit/campus/index.tsx}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitCampusService#selectDoupiRecruitCampusList(DoupiRecruitCampus)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitCampusServiceImpl.selectDoupiRecruitCampusList} → {@code DoupiRecruitCampusMapper.selectDoupiRecruitCampusList} → 查询 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回包含 {@code List<DoupiRecruitCampus>} 的 {@link AjaxResult} 至前端校区列表页/下拉选择器。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为按 {@code sort_order} 升序排列的校区实体列表
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:campus:list,recruit:campus:edit')")
    @GetMapping("/list")
    public AjaxResult list()
    {
        // 校区数量较少且常用于全量下拉选择，此处直接传入空条件实体查询全部校区
        List<DoupiRecruitCampus> list = campusService.selectDoupiRecruitCampusList(new DoupiRecruitCampus());
        return success(list);
    }

    /**
     * 获取默认或指定校区详细信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收可选路径参数 {@code campusId}（同时映射 {@code /recruit/campus} 与 {@code /recruit/campus/{campusId}}）；</li>
     *   <li>若 {@code campusId} 为 {@code null} 或空字符串 {@code ""}，则自动回退为固定默认校区标识 {@code "default"}；</li>
     *   <li>调用 {@link IDoupiRecruitCampusService#selectDoupiRecruitCampusById(String)} 查询校区详情并封装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；无 {@code @PreAuthorize} 权限注解（放行给已认证或开放配置的调用端读取校区基础介绍）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当指定的 {@code campusId}（或默认 {@code "default"}）在表中不存在时，{@code campus} 为 {@code null}，返回 {@code success(null)}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台或客户端 {@code GET /recruit/campus} / {@code GET /recruit/campus/{campusId}}（{@code campus.ts#getCampus}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitCampusService#selectDoupiRecruitCampusById(String)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitCampusServiceImpl.selectDoupiRecruitCampusById} → {@code DoupiRecruitCampusMapper.selectDoupiRecruitCampusById} → 查询 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回包含 {@link DoupiRecruitCampus} 的 {@link AjaxResult} 至前端详情展示或编辑表单。</li>
     * </ul>
     *
     * @param campusId 校区主键 ID（可选路径参数，如 {@code "default"} 或具体校区编码）；未传或为空字符串时默认查询 {@code "default"}
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link DoupiRecruitCampus} 详情（未匹配到记录时为 {@code null}）
     */
    @GetMapping(value = {"", "/{campusId}"})
    public AjaxResult getInfo(@PathVariable(value = "campusId", required = false) String campusId)
    {
        // 未指定具体校区 ID 时兜底回退至主校区标识 "default"，兼容单校区直接请求 /recruit/campus 的调用方式
        if (campusId == null || "".equals(campusId))
        {
            campusId = "default";
        }
        DoupiRecruitCampus campus = campusService.selectDoupiRecruitCampusById(campusId);
        return success(campus);
    }

    /**
     * 修改校区信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收请求体中的 {@link DoupiRecruitCampus} 校区更新对象；</li>
     *   <li>调用 {@link IDoupiRecruitCampusService#updateDoupiRecruitCampus(DoupiRecruitCampus)}，服务层设置更新时间后按 {@code campusId} 更新所有非空字段（名称、标题、简介、图文、地址、经纬度、电话、性质、学段、封面、发布状态、排序等）；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回更新结果。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:campus:edit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code campusId} 为空或对应记录不存在，数据库受影响行数为 0，{@code toAjax(0)} 返回错误响应。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code PUT /recruit/campus}（{@code campus.ts#updateCampus} → {@code pages/recruit/campus/index.tsx}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitCampusService#updateDoupiRecruitCampus(DoupiRecruitCampus)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitCampusServiceImpl.updateDoupiRecruitCampus} → {@code DoupiRecruitCampusMapper.updateDoupiRecruitCampus} → 更新 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 更新结果给管理后台校区编辑页面。</li>
     * </ul>
     *
     * @param campus 校区更新实体（JSON 请求体），需包含 {@code campusId} 及待修改的校区展示属性
     * @return {@link AjaxResult} 操作结果（影响行数 &gt; 0 返回成功）
     */
    @PreAuthorize("@ss.hasPermi('recruit:campus:edit')")
    @Log(title = "校区信息", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody DoupiRecruitCampus campus)
    {
        return toAjax(campusService.updateDoupiRecruitCampus(campus));
    }
}
