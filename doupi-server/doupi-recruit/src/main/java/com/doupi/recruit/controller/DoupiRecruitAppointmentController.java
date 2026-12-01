package com.doupi.recruit.controller;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 访校预约管理控制器（后端分层：Controller）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）。<br>
 * 核心职责：对外提供学校行政/招生人员使用的访校预约后台管理 REST 接口，涵盖预约列表分页查询、Excel 导出、详情查询、
 * 新增/修改/删除预约（其中旧写入口已受限或按新规拦截）以及现场到校核销操作。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：若依体系基础控制器，提供 {@code startPage()} 分页启动、{@code getDataTable()} 组装分页响应及 {@code success/error/toAjax} 统一结果封装；</li>
 *   <li>{@link IDoupiRecruitAppointmentService}：访校预约业务服务接口（实际由 {@code DoupiRecruitAppointmentServiceImpl} 配合 {@code RecruitLegacyWriteService} 实现权限范围校验与状态流转）；</li>
 *   <li>{@link SecurityUtils}：Spring Security 上下文工具类，用于从服务端会话提取当前登录员工用户名；</li>
 *   <li>{@link ExcelUtil}：POI Excel 导入导出工具，基于实体 {@code @Excel} 注解生成访校预约台账；</li>
 *   <li>Spring Security {@code @PreAuthorize} 与自定义操作日志注解 {@link Log}（基于 AOP 切面记录业务操作日志）。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「访校预约管理」「现场核销」及大屏最近动态等校内教职工操作场景；
 * 家长小程序端访校预约的自助创建/取消已迁移至新版访客门户接口，本控制器的旧新增/删除入口在服务层已停用，仅保留查询、导出、合规状态办理及现场核销。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端 API 模块（{@code doupi-web-admin-react/src/api/recruit/appointment.ts} 中的
 *       {@code listAppointment}、{@code getAppointment}、{@code addAppointment}、{@code updateAppointment}、{@code delAppointment}、{@code verifyAppointment}），
 *       对应页面 {@code pages/recruit/appointment/index.tsx}、{@code pages/recruit/verify/index.tsx} 及大屏组件 {@code pages/screen/components/RecentFlow.tsx}；</li>
 *   <li>下游依赖：{@link IDoupiRecruitAppointmentService}（实现类 {@code DoupiRecruitAppointmentServiceImpl}）
 *       → {@code RecruitLegacyWriteService}（员工权限与校区范围校验、悲观锁行状态机流转及审计）
 *       → {@code DoupiRecruitAppointmentMapper} / {@code RecruitLegacyWriteMapper} / {@code VisitorAppointmentMapper}
 *       → 数据表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/recruit/appointment")
public class DoupiRecruitAppointmentController extends BaseController
{
    /** 访校预约业务服务实例（由 Spring 容器自动注入） */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 查询访校预约列表（分页）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}/{@code pageSize}/{@code orderByColumn} 并绑定 PageHelper 线程局部变量；</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}，服务层会先清空并暂存 PageHelper 分页上下文、注入当前员工的数据范围（本人负责或所属部门关联校区），再恢复分页并执行条件查询；</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 将查询集合及 PageHelper 统计的总条数包装为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}（只读列表查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:list')")}；未使用 {@code @Validated}/{@code @Valid}（查询条件实体允许字段全部为空）。<br>
     * 边界与异常处理：当 {@code appointment} 为空或所有筛选条件均为空时，仍受服务层 {@code readScope} 限制仅返回当前员工权限范围内数据；若当前未登录或无员工权限，服务层抛出 401/403 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/appointment/list}（{@code appointment.ts#listAppointment} → {@code appointment/index.tsx}、{@code RecentFlow.tsx}）；</li>
     *   <li>内部依赖：{@link BaseController#startPage()} → {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} → {@link BaseController#getDataTable(List)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.selectDoupiRecruitAppointmentList} → {@code RecruitLegacyWriteService.readScope("recruit:appointment:list")} → {@code DoupiRecruitAppointmentMapper.selectDoupiRecruitAppointmentList} → 查询 {@code doupi_recruit_appointment}（关联过滤 {@code recruit_campus_scope}）；</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（含 {@code rows} 预约列表与 {@code total} 总记录数）经 Spring MVC 序列化为 JSON 响应给管理后台表格与大屏列表。</li>
     * </ul>
     *
     * @param appointment 访校预约查询条件对象（通过 QueryString 自动绑定），常用筛选字段包括 {@code appointmentNo}（单号模糊）、{@code status}（状态精确）、{@code parentName}/{@code parentPhone}/{@code studentName}（模糊）、{@code studentGrade}/{@code campusId}/{@code visitDate}/{@code checkInCode}/{@code teacherId}/{@code openid}（精确），可为空对象
     * @return {@link TableDataInfo} 分页表格数据对象，包含状态码 {@code code}、消息 {@code msg}、总条数 {@code total} 及当前页 {@code rows}（{@code List<DoupiRecruitAppointment>}）；无数据时 {@code rows} 为空列表、{@code total} 为 0
     */
    @PreAuthorize("@ss.hasPermi('recruit:appointment:list')")
    @GetMapping("/list")
    public TableDataInfo list(DoupiRecruitAppointment appointment)
    {
        // 在执行查询前初始化 PageHelper 分页上下文，使紧随其后的 Mapper 查询自动附加 LIMIT 分页与 COUNT 统计
        startPage();
        List<DoupiRecruitAppointment> list = appointmentService.selectDoupiRecruitAppointmentList(appointment);
        return getDataTable(list);
    }

    /**
     * 导出访校预约列表为 Excel 文件
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>不开启 {@code startPage()} 分页，直接按查询条件获取当前员工数据权限范围内的全量匹配预约记录；</li>
     *   <li>构建 {@link ExcelUtil} 实例并解析 {@link DoupiRecruitAppointment} 上的 {@code @Excel} 字段注解；</li>
     *   <li>通过 {@code util.exportExcel} 将数据写入 {@link HttpServletResponse} 输出流（sheet 名称为「访校预约数据」）。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:export')")}；触发 {@link Log}（{@code BusinessType.EXPORT}）操作日志；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若导出结果集为空，仍会生成仅含表头的空 Excel 文件流；若无权限或会话失效，服务层抛出 401/403 {@code ServiceException}；响应流写出失败时由 {@code ExcelUtil} 内部处理或抛出运行时异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台导出请求 {@code POST /recruit/appointment/export}（{@code pages/recruit/appointment/index.tsx} 导出按钮触发）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}、{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.selectDoupiRecruitAppointmentList} → {@code RecruitLegacyWriteService.readScope} → {@code DoupiRecruitAppointmentMapper.selectDoupiRecruitAppointmentList} → 查询 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：无返回值（{@code void}），Excel 二进制文件流直接写入 {@code HttpServletResponse} 供浏览器下载。</li>
     * </ul>
     *
     * @param response    HTTP 响应对象，用于设置下载响应头并输出 Excel 二进制流，不可为 {@code null}
     * @param appointment 访校预约过滤条件实体（表单/请求参数绑定），用于限定导出的记录范围，字段可为空
     */
    @PreAuthorize("@ss.hasPermi('recruit:appointment:export')")
    @Log(title = "访校预约", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, DoupiRecruitAppointment appointment)
    {
        // 导出场景故意不调用 startPage()，确保导出的台账包含筛选条件下的全部权限内记录而非仅当前页
        List<DoupiRecruitAppointment> list = appointmentService.selectDoupiRecruitAppointmentList(appointment);
        ExcelUtil<DoupiRecruitAppointment> util = new ExcelUtil<DoupiRecruitAppointment>(DoupiRecruitAppointment.class);
        util.exportExcel(response, list, "访校预约数据");
    }

    /**
     * 获取访校预约详细信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从路径变量提取 {@code appointmentId}；</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentById(Long)}，服务层先执行行级锁读取校验该记录存在性及当前员工对该校区/接待归属的读取权限，再查询完整预约实体；</li>
     *   <li>使用 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务与校验说明：Controller 层未标注 {@code @Transactional}，但下游 {@code DoupiRecruitAppointmentServiceImpl.selectDoupiRecruitAppointmentById} 标注了 {@code @Transactional}（配合 {@code FOR UPDATE} 锁定校验）；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:query')")}；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code appointmentId} 非合法数字由 Spring MVC 抛出参数绑定异常（400）；若记录不存在，服务层抛出 404 {@code ServiceException("预约不存在")}；若无权限访问该校区/预约，服务层抛出 403 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/appointment/{appointmentId}}（{@code appointment.ts#getAppointment} → {@code appointment/index.tsx} 查看/编辑弹窗）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentById(Long)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.selectDoupiRecruitAppointmentById} → {@code RecruitLegacyWriteService.requireRead(appointmentId, "recruit:appointment:query")}（{@code RecruitLegacyWriteMapper.lock} / {@code campusAllowed}）→ {@code DoupiRecruitAppointmentMapper.selectDoupiRecruitAppointmentById} → 查询 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}；</li>
     *   <li>返回流向：返回包含 {@link DoupiRecruitAppointment} 完整字段的 {@link AjaxResult}，供前端详情抽屉/表单回显。</li>
     * </ul>
     *
     * @param appointmentId 访校预约主键 ID（路径参数，对应表 {@code doupi_recruit_appointment.appointment_id}），需为有效正整数
     * @return {@link AjaxResult} 统一响应对象，{@code data} 字段为 {@link DoupiRecruitAppointment} 实例
     */
    @PreAuthorize("@ss.hasPermi('recruit:appointment:query')")
    @GetMapping(value = "/{appointmentId}")
    public AjaxResult getInfo(@PathVariable("appointmentId") Long appointmentId)
    {
        return success(appointmentService.selectDoupiRecruitAppointmentById(appointmentId));
    }

    /**
     * 新增访校预约（旧后台写入口，已在服务层受控停用）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link SecurityUtils#getUsername()} 从服务端安全上下文获取当前操作人账号并写入 {@code createBy}（防止前端伪造创建人）；</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#insertDoupiRecruitAppointment(DoupiRecruitAppointment)}；</li>
     *   <li>根据服务层返回受影响行数调用 {@link BaseController#toAjax(int)} 封装响应（当前实现中服务层会直接拦截并抛出 409 异常）。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:add')")}；触发 {@link Log}（{@code BusinessType.INSERT}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：根据当前 {@code DoupiRecruitAppointmentServiceImpl} 策略，旧预约写入口已停用，调用该方法将固定抛出 {@code ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409)}；若当前未登录导致 {@code SecurityUtils.getUsername()} 获取失败，将抛出认证异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code POST /recruit/appointment}（{@code appointment.ts#addAppointment}）；</li>
     *   <li>内部依赖：{@link SecurityUtils#getUsername()} → {@link IDoupiRecruitAppointmentService#insertDoupiRecruitAppointment(DoupiRecruitAppointment)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.insertDoupiRecruitAppointment}（当前直接抛出 409 {@code ServiceException}，未落库 {@code doupi_recruit_appointment}）；</li>
     *   <li>返回流向：正常情况下返回 {@link AjaxResult} 操作结果；当前停用状态下由全局异常处理器捕获 409 异常并向前端返回业务冲突提示。</li>
     * </ul>
     *
     * @param appointment 请求体 JSON 反序列化的预约实体对象，不可为 {@code null}
     * @return {@link AjaxResult} 操作结果（影响行数 &gt; 0 返回成功，否则失败）；当前旧入口拦截模式下抛出 409 业务异常
     */
    @PreAuthorize("@ss.hasPermi('recruit:appointment:add')")
    @Log(title = "访校预约", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody DoupiRecruitAppointment appointment)
    {
        // 由服务端会话推导创建人账号，禁止信任前端传入的 createBy
        appointment.setCreateBy(SecurityUtils.getUsername());
        return toAjax(appointmentService.insertDoupiRecruitAppointment(appointment));
    }

    /**
     * 修改访校预约（仅允许合规状态流转与办理备注更新）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link SecurityUtils#getUsername()} 注入服务端当前操作人到 {@code updateBy}；</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#updateDoupiRecruitAppointment(DoupiRecruitAppointment)}，内部委托 {@code RecruitLegacyWriteService.update} 执行严格保护逻辑：
     *       校验员工权限及校区数据范围、悲观锁锁定原记录、禁止篡改家长/学生/校区/日期/时间段/核销码/接待教师等核心字段、仅允许 {@code PENDING->APPROVED}、{@code PENDING/APPROVED->CANCELLED} 或纯备注更新，并写入操作审计与访客通知。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将更新结果封装为 {@link AjaxResult}。</li>
     * </ol>
     * 事务与校验说明：Controller 层未标注 {@code @Transactional}，由下游 {@code RecruitLegacyWriteService.update} 的 {@code @Transactional} 保障状态变更、审计日志与通知在同一事务内提交；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:edit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：缺少 {@code appointmentId} 或尝试修改不可变更字段或 {@code auditRemark} 超过 500 字抛出 422 {@code ServiceException}；记录不存在抛出 404；无权限抛出 403；状态非法跃迁或乐观锁版本冲突（{@code version} 不匹配）抛出 409。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code PUT /recruit/appointment}（{@code appointment.ts#updateAppointment} → {@code appointment/index.tsx} 审核/取消/备注操作）；</li>
     *   <li>内部依赖：{@link SecurityUtils#getUsername()} → {@link IDoupiRecruitAppointmentService#updateDoupiRecruitAppointment(DoupiRecruitAppointment)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.updateDoupiRecruitAppointment} → {@code RecruitLegacyWriteService.update} → {@code RecruitLegacyWriteMapper.lock / campusAllowed / transition / audit} &amp; {@code VisitorAppointmentMapper.notifyVisitor} → 读写表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端管理页，触发列表刷新与结果提示。</li>
     * </ul>
     *
     * @param appointment 待更新的访校预约对象（JSON 请求体），必须包含 {@code appointmentId}，可携带合法目标 {@code status}（{@code APPROVED}/{@code CANCELLED}）及 {@code auditRemark}（长度 &le; 500），其余身份与预约核心字段若传值则必须与库中一致
     * @return {@link AjaxResult} 操作结果，更新成功返回 {@code code=200}
     */
    @PreAuthorize("@ss.hasPermi('recruit:appointment:edit')")
    @Log(title = "访校预约", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody DoupiRecruitAppointment appointment)
    {
        // 由服务端会话强制覆盖更新人，避免前端越权伪造操作人标识
        appointment.setUpdateBy(SecurityUtils.getUsername());
        return toAjax(appointmentService.updateDoupiRecruitAppointment(appointment));
    }

    /**
     * 批量删除访校预约（旧后台写入口，已在服务层受控停用）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收路径参数中的预约主键数组 {@code appointmentIds}；</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#deleteDoupiRecruitAppointmentByIds(Long[])}；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回执行结果（当前实现中服务层直接拦截抛出 409 异常）。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:appointment:remove')")}；触发 {@link Log}（{@code BusinessType.DELETE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：为保证预约审计链与名额账本完整，服务层 {@code DoupiRecruitAppointmentServiceImpl.deleteDoupiRecruitAppointmentByIds} 已停用物理删除，调用时固定抛出 409 {@code ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code DELETE /recruit/appointment/{appointmentIds}}（{@code appointment.ts#delAppointment}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitAppointmentService#deleteDoupiRecruitAppointmentByIds(Long[])} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.deleteDoupiRecruitAppointmentByIds}（当前直接抛出 409 {@code ServiceException}，不执行 {@code doupi_recruit_appointment} 删除）；</li>
     *   <li>返回流向：由全局异常处理器返回 409 业务提示至管理后台。</li>
     * </ul>
     *
     * @param appointmentIds 待删除的访校预约 ID 数组（逗号分隔路径变量自动绑定为 {@code Long[]}）
     * @return {@link AjaxResult} 操作结果；当前停用模式下抛出 409 业务异常
     */
    @PreAuthorize("@ss.hasPermi('recruit:appointment:remove')")
    @Log(title = "访校预约", businessType = BusinessType.DELETE)
	@DeleteMapping("/{appointmentIds}")
    public AjaxResult remove(@PathVariable Long[] appointmentIds)
    {
        return toAjax(appointmentService.deleteDoupiRecruitAppointmentByIds(appointmentIds));
    }

    /**
     * 现场到校核销操作
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从请求体提取核销凭证码 {@code checkInCode}；</li>
     *   <li>调用 {@link IDoupiRecruitAppointmentService#verifyAppointment(String, String)}，传入核销码与当前登录员工用户名，底层委托 {@code RecruitLegacyWriteService.verify} 完成核销：
     *       校验凭证格式（6~64 位字母数字下划线短横线）、反查唯一记录并加行锁、校验校区权限、校验访校日期必须为当天（Asia/Shanghai）、幂等处理已核销状态（直接返回 {@code true}）、要求原状态为 {@code APPROVED} 后流转为 {@code VERIFIED} 并记录核销人与审计/通知；</li>
     *   <li>根据布尔结果返回成功文案或失败提示 {@link AjaxResult}。</li>
     * </ol>
     * 事务与校验说明：Controller 层未标注 {@code @Transactional}，由下游 {@code RecruitLegacyWriteService.verify} 的 {@code @Transactional} 保障原子性；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:verify:edit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code req} 为 {@code null} 将触发 {@code NullPointerException}；若凭证格式无效（422）、不存在或存在歧义（404）、无权核销该校区（403）、非当日到访或状态非 {@code APPROVED}（409），下游将直接抛出对应 {@code ServiceException}；若服务返回 {@code false} 则兜底返回 {@link BaseController#error(String)} 提示未找到有效核销码或预约已取消。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code POST /recruit/appointment/verify}（{@code appointment.ts#verifyAppointment} → {@code pages/recruit/verify/index.tsx} 扫码/输码核销）；</li>
     *   <li>内部依赖：{@link SecurityUtils#getUsername()} → {@link IDoupiRecruitAppointmentService#verifyAppointment(String, String)} → {@link BaseController#success(String)} / {@link BaseController#error(String)}；</li>
     *   <li>下游交互：{@code DoupiRecruitAppointmentServiceImpl.verifyAppointment} → {@code RecruitLegacyWriteService.verify} → {@code RecruitLegacyWriteMapper.idsByCode / lock / campusAllowed / transition / audit} &amp; {@code VisitorAppointmentMapper.notifyVisitor} → 读写表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}、{@code recruit_notification}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 成功或失败消息至核销页面展示核验结果。</li>
     * </ul>
     *
     * @param req 请求体封装对象，核心需传入 {@code checkInCode}（到校核销码，需符合 {@code [A-Za-z0-9_-]{6,64}} 格式），不可为 {@code null}
     * @return {@link AjaxResult} 核销结果；核销成功（含已核销幂等）返回 {@code success("核销成功！已完成到校核验。")}，返回 {@code false} 时返回 {@code error(...)}
     */
    @PreAuthorize("@ss.hasPermi('recruit:verify:edit')")
    @Log(title = "访校核销", businessType = BusinessType.UPDATE)
    @PostMapping("/verify")
    public AjaxResult verify(@RequestBody DoupiRecruitAppointment req)
    {
        String checkInCode = req.getCheckInCode();
        // 注意：下游 RecruitLegacyWriteService.verify 实际从 MiniSessionService 获取核销人身份与 userId，此处传入 username 保持接口签名兼容
        boolean ok = appointmentService.verifyAppointment(checkInCode, SecurityUtils.getUsername());
        if (ok)
        {
            return success("核销成功！已完成到校核验。");
        }
        else
        {
            return error("核销失败：未找到有效核销码或该预约已取消");
        }
    }
}
