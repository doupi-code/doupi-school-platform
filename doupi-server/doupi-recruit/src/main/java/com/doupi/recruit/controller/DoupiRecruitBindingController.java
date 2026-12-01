package com.doupi.recruit.controller;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.recruit.domain.DoupiRecruitTeacherBinding;
import com.doupi.recruit.service.IDoupiRecruitTeacherBindingService;

import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 教师招生绑定管理控制器（后端分层：Controller）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）。<br>
 * 核心职责：提供教师与招生主管绑定关系的后台 CRUD 及审核 REST 接口，支持通过 {@code /recruit/binding} 与
 * {@code /recruit/teacherBinding} 双路由前缀访问（兼容新旧前端调用路径）。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：若依基础控制器，提供分页上下文初始化及统一表格/结果包装方法；</li>
 *   <li>{@link IDoupiRecruitTeacherBindingService}：教师招生绑定业务接口（实现类为 {@code DoupiRecruitTeacherBindingServiceImpl}）；</li>
 *   <li>Spring Security {@code @PreAuthorize} 与 {@link Log} 操作日志切面注解。</li>
 * </ul>
 * 业务定位与适用场景：用于管理后台「教师绑定管理」页面，维护校内教师与招生主管的归属关系，
 * 包括分页查询绑定申请、查看详情、新增/编辑绑定、解除绑定及主管审批（通过/驳回）。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端 API 模块（{@code doupi-web-admin-react/src/api/recruit/binding.ts} 中的
 *       {@code listTeacherBinding}、{@code getTeacherBinding}、{@code addTeacherBinding}、{@code updateTeacherBinding}、{@code delTeacherBinding}，
 *       以及对应页面 {@code pages/recruit/binding/index.tsx}）；</li>
 *   <li>下游依赖：{@link IDoupiRecruitTeacherBindingService}（{@code DoupiRecruitTeacherBindingServiceImpl}）
 *       → {@code DoupiRecruitTeacherBindingMapper}
 *       → 数据表 {@code doupi_recruit_teacher_binding}。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
// 同时映射 /recruit/binding 与 /recruit/teacherBinding 两个路径前缀，以兼容不同时期前端 API 的路由约定
@RequestMapping({"/recruit/binding", "/recruit/teacherBinding"})
public class DoupiRecruitBindingController extends BaseController
{
    /** 教师招生绑定业务服务实例（由 Spring 容器自动注入） */
    @Autowired
    private IDoupiRecruitTeacherBindingService bindingService;

    /**
     * 查询教师绑定列表（分页）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link BaseController#startPage()} 开启 PageHelper 分页；</li>
     *   <li>调用 {@link IDoupiRecruitTeacherBindingService#selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding)} 按教师姓名、手机号、主管姓名（模糊）及状态、主管 ID（精确）条件查询，按创建时间倒序排列；</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 封装分页结果 {@link TableDataInfo} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:list,recruit:binding:query')")}；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当 {@code binding} 筛选字段均为空时返回全部绑定记录分页结果；未授权访问由 Spring Security 拦截返回 403。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/teacherBinding/list} 或 {@code GET /recruit/binding/list}（{@code binding.ts#listTeacherBinding} → {@code pages/recruit/binding/index.tsx}）；</li>
     *   <li>内部依赖：{@link BaseController#startPage()} → {@link IDoupiRecruitTeacherBindingService#selectDoupiRecruitTeacherBindingList(DoupiRecruitTeacherBinding)} → {@link BaseController#getDataTable(List)}；</li>
     *   <li>下游交互：{@code DoupiRecruitTeacherBindingServiceImpl.selectDoupiRecruitTeacherBindingList} → {@code DoupiRecruitTeacherBindingMapper.selectDoupiRecruitTeacherBindingList} → 查询 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（含 {@code rows} 与 {@code total}）供管理后台表格渲染。</li>
     * </ul>
     *
     * @param binding 教师绑定查询条件对象（Query 参数绑定），支持 {@code teacherName}、{@code teacherPhone}、{@code directorName}、{@code status}、{@code directorId}，字段可为空
     * @return {@link TableDataInfo} 分页数据对象，{@code rows} 为 {@code List<DoupiRecruitTeacherBinding>}
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:binding:list,recruit:binding:query')")
    @GetMapping("/list")
    public TableDataInfo list(DoupiRecruitTeacherBinding binding)
    {
        startPage();
        List<DoupiRecruitTeacherBinding> list = bindingService.selectDoupiRecruitTeacherBindingList(binding);
        return getDataTable(list);
    }

    /**
     * 获取教师绑定详细信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>根据路径变量 {@code bindingId} 调用 {@link IDoupiRecruitTeacherBindingService#selectDoupiRecruitTeacherBindingById(Long)} 查询单条绑定记录；</li>
     *   <li>调用 {@link BaseController#success(Object)} 封装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:query,recruit:binding:list')")}；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code bindingId} 对应的记录不存在，{@code data} 为 {@code null} 仍返回 {@code success(null)}；若路径参数非数字类型，Spring MVC 抛出 400 参数绑定异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/teacherBinding/{bindingId}} 或 {@code GET /recruit/binding/{bindingId}}（{@code binding.ts#getTeacherBinding}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitTeacherBindingService#selectDoupiRecruitTeacherBindingById(Long)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitTeacherBindingServiceImpl.selectDoupiRecruitTeacherBindingById} → {@code DoupiRecruitTeacherBindingMapper.selectDoupiRecruitTeacherBindingById} → 查询 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回包含 {@link DoupiRecruitTeacherBinding} 详情的 {@link AjaxResult} 至前端详情/编辑弹窗。</li>
     * </ul>
     *
     * @param bindingId 绑定记录主键 ID（路径参数，对应 {@code doupi_recruit_teacher_binding.binding_id}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link DoupiRecruitTeacherBinding} 实例（不存在时为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:binding:query,recruit:binding:list')")
    @GetMapping(value = "/{bindingId}")
    public AjaxResult getInfo(@PathVariable("bindingId") Long bindingId)
    {
        return success(bindingService.selectDoupiRecruitTeacherBindingById(bindingId));
    }

    /**
     * 新增教师绑定
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收请求体中的 {@link DoupiRecruitTeacherBinding} 绑定信息；</li>
     *   <li>调用 {@link IDoupiRecruitTeacherBindingService#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)}，服务层填充创建时间并写入数据库（主键自增回填至 {@code bindingId}）；</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 根据插入行数返回成功或失败响应。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:add,recruit:binding:edit')")}；触发 {@link Log}（{@code BusinessType.INSERT}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若数据库必填列缺失或唯一索引冲突，将由 MyBatis/Spring 抛出 {@code DataAccessException} 并由全局异常处理器处理；受影响行数为 0 时 {@code toAjax(0)} 返回 {@code error()}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code POST /recruit/teacherBinding} 或 {@code POST /recruit/binding}（{@code binding.ts#addTeacherBinding}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitTeacherBindingService#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitTeacherBindingServiceImpl.insertDoupiRecruitTeacherBinding} → {@code DoupiRecruitTeacherBindingMapper.insertDoupiRecruitTeacherBinding} → 插入 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 操作结果给前端表单。</li>
     * </ul>
     *
     * @param binding 教师绑定实体（JSON 请求体），包含 {@code teacherId}、{@code teacherName}、{@code teacherPhone}、{@code directorId}、{@code directorName}、{@code status} 等字段
     * @return {@link AjaxResult} 操作结果（插入行数 &gt; 0 返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:binding:add,recruit:binding:edit')")
    @Log(title = "教师绑定", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody DoupiRecruitTeacherBinding binding)
    {
        return toAjax(bindingService.insertDoupiRecruitTeacherBinding(binding));
    }

    /**
     * 修改教师绑定
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收请求体中的 {@link DoupiRecruitTeacherBinding} 更新信息（含主键 {@code bindingId}）；</li>
     *   <li>调用 {@link IDoupiRecruitTeacherBindingService#updateDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)}，根据 Mapper XML 规则按主键更新 {@code status}、{@code auditRemark}、{@code auditTime} 非空字段；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回操作结果。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:edit,recruit:binding:audit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：注意 Mapper XML {@code updateDoupiRecruitTeacherBinding} 仅包含 {@code status}/{@code auditRemark}/{@code auditTime} 三个可更新列；若 {@code bindingId} 为空或不存在则影响 0 行，{@code toAjax(0)} 返回错误提示。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code PUT /recruit/teacherBinding} 或 {@code PUT /recruit/binding}（{@code binding.ts#updateTeacherBinding} → {@code pages/recruit/binding/index.tsx}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitTeacherBindingService#updateDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitTeacherBindingServiceImpl.updateDoupiRecruitTeacherBinding} → {@code DoupiRecruitTeacherBindingMapper.updateDoupiRecruitTeacherBinding} → 更新 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端提示更新成功/失败。</li>
     * </ul>
     *
     * @param binding 待更新的教师绑定实体（JSON 请求体），需包含 {@code bindingId} 及待更新字段（{@code status}、{@code auditRemark}、{@code auditTime}）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:binding:edit,recruit:binding:audit')")
    @Log(title = "教师绑定", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody DoupiRecruitTeacherBinding binding)
    {
        return toAjax(bindingService.updateDoupiRecruitTeacherBinding(binding));
    }

    /**
     * 解除/删除教师绑定
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从路径变量提取 {@code bindingId}；</li>
     *   <li>调用 {@link IDoupiRecruitTeacherBindingService#deleteDoupiRecruitTeacherBindingById(Long)} 执行物理删除；</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 封装删除结果返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:remove,recruit:binding:edit')")}；触发 {@link Log}（{@code BusinessType.DELETE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code bindingId} 不存在则影响行数为 0，{@code toAjax(0)} 返回失败提示。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code DELETE /recruit/teacherBinding/{bindingId}} 或 {@code DELETE /recruit/binding/{bindingId}}（{@code binding.ts#delTeacherBinding}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitTeacherBindingService#deleteDoupiRecruitTeacherBindingById(Long)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitTeacherBindingServiceImpl.deleteDoupiRecruitTeacherBindingById} → {@code DoupiRecruitTeacherBindingMapper.deleteDoupiRecruitTeacherBindingById} → 删除 {@code doupi_recruit_teacher_binding} 指定行；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端删除确认回调。</li>
     * </ul>
     *
     * @param bindingId 待解除/删除的绑定记录主键 ID（路径参数）
     * @return {@link AjaxResult} 删除操作结果
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:binding:remove,recruit:binding:edit')")
    @Log(title = "教师绑定", businessType = BusinessType.DELETE)
    @DeleteMapping("/{bindingId}")
    public AjaxResult remove(@PathVariable("bindingId") Long bindingId)
    {
        return toAjax(bindingService.deleteDoupiRecruitTeacherBindingById(bindingId));
    }

    /**
     * 审核教师绑定申请
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从请求体 {@code Map} 中解析 {@code bindingId}、目标状态 {@code status} 及审批意见 {@code auditRemark}；</li>
     *   <li>调用 {@link IDoupiRecruitTeacherBindingService#auditBinding(Long, String, String)}：先查询原绑定记录，若存在则设置 {@code status}、{@code auditRemark} 并自动填入当前系统时间 {@code auditTime} 后更新入库；</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 封装审核结果返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:binding:audit,recruit:binding:edit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若请求体缺少 {@code bindingId} 或为 {@code null}，{@code req.get("bindingId").toString()} 将抛出 {@link NullPointerException}；若 {@code bindingId} 无法转为长整型则抛出 {@link NumberFormatException}；若数据库中找不到该记录，服务层返回 {@code 0}，最终由 {@code toAjax(0)} 返回错误响应。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台或外部审核请求 {@code POST /recruit/binding/audit} 或 {@code POST /recruit/teacherBinding/audit}；</li>
     *   <li>内部依赖：{@link IDoupiRecruitTeacherBindingService#auditBinding(Long, String, String)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitTeacherBindingServiceImpl.auditBinding} → {@code DoupiRecruitTeacherBindingMapper.selectDoupiRecruitTeacherBindingById} / {@code updateDoupiRecruitTeacherBinding} → 读写 {@code doupi_recruit_teacher_binding}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 审批操作结果至调用方。</li>
     * </ul>
     *
     * @param req 审核参数 Map（JSON 请求体），需包含 {@code bindingId}（数字或数字字符串，不可为空）、{@code status}（目标状态，如 {@code APPROVED}/{@code REJECTED}）及可选 {@code auditRemark}（审批备注）
     * @return {@link AjaxResult} 操作结果（记录不存在或未更新时返回失败响应）
     */
    @PreAuthorize("@ss.hasAnyPermi('recruit:binding:audit,recruit:binding:edit')")
    @Log(title = "教师绑定审核", businessType = BusinessType.UPDATE)
    @PostMapping("/audit")
    public AjaxResult audit(@RequestBody Map<String, Object> req)
    {
        // 通过 toString() + Long.valueOf 兼容前端 JSON 中 bindingId 以 Integer/Long 或 String 形式传入的场景
        Long bindingId = Long.valueOf(req.get("bindingId").toString());
        String status = (String) req.get("status");
        String auditRemark = (String) req.get("auditRemark");
        return toAjax(bindingService.auditBinding(bindingId, status, auditRemark));
    }
}
