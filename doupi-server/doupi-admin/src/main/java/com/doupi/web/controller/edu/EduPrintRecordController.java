package com.doupi.web.controller.edu;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.enums.BusinessType;
import com.doupi.edu.domain.EduPrintRecord;
import com.doupi.edu.domain.dto.EduPrintOcrResult;
import com.doupi.edu.domain.dto.WechatStructuredParseRequest;
import com.doupi.edu.service.IEduOcrService;
import com.doupi.edu.service.IEduPrintRecordService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 印刷登记 Controller（教务文印管理核心 HTTP 接口层）
 * <p>
 * 所属分层：Controller（位于 {@code doupi-admin} 模块，对外暴露 {@code /edu/record} 路由组）
 * <p>
 * 所属模块：教务管理 - 文印登记与耗材联动子模块（{@code doupi-admin} / {@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>提供校园文印登记单的全生命周期管理接口，包括分页查询、单条/按出库单反查详情、单条与批量新增、编辑修改、单条与批量完工、单条与批量作废、印刷错误损耗补扣以及逻辑删除；</li>
 *   <li>承接文印智能预填与辅助解析能力，包括本地离线 OCR 微信截图解析、纯聊天文本提取、微信导出目录结构化消息批量解析、导出会话已登记状态核验，以及 PDF/Word/Excel 文档页数与纸张规格自动分析；</li>
 *   <li>提供文印双 Sheet 专业台账 Excel 导出及多维度文印统计报表查询入口。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *   <li>框架与安全：Spring MVC（{@code @RestController}/{@code @RequestMapping}）、Spring Security 方法级权限校验（{@code @PreAuthorize} + {@code @ss} 权限服务）、{@link BaseController}（统一分页、响应封装）；</li>
 *   <li>审计日志：自定义 {@link Log} 注解配合 AOP 切面自动记录业务操作日志（{@link BusinessType}）；</li>
 *   <li>业务服务：{@link IEduPrintRecordService}（文印核心 CRUD、事务控制、耗材库存联动与报表汇总）、{@link IEduOcrService}（基于 RapidOCR/PaddleOCR ONNX 引擎与对话拓扑解析器的智能预填及文档页数分析）、{@link com.doupi.edu.service.IPrintLedgerExportService}（基于 Apache POI XSSF 的双 Sheet 专业台账流式导出）；</li>
 *   <li>分页组件：PageHelper（通过 {@code BaseController#startPage()} 拦截紧邻的 MyBatis 查询实现物理分页）。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 面向学校文印室管理员、教务行政人员及移动端审批/申请入口，实现“教师/学生提交文印需求 → 智能解析预填 → 登记并自动扣减纸张耗材库存 → 完工留证/损耗补扣/作废退库 → 统计报表与台账导出”的校园办公线上化闭环。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台前端 API 封装：{@code doupi-web-admin-react/src/api/edu/record.ts}、{@code doupi-web-admin-react/src/api/edu/report.ts}；</li>
 *       <li>管理后台业务页面与公共组件：{@code pages/edu/record/index.tsx}（文印登记主页面）、{@code pages/print/record/index.tsx}（文印路由复用入口）、{@code pages/edu/report/index.tsx}（文印统计报表与台账导出）、{@code pages/stock/out/index.tsx}（出库单反查关联文印详情）、{@code components/FileDropUpload/index.tsx}（拖拽截图触发 OCR 解析）；</li>
 *       <li>App 端（uni-app x）接口封装：{@code doupi-app/api/edu.uts}（调用列表、新增与详情接口）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系：
 *     <ol>
 *       <li>{@link IEduPrintRecordService}（实现类 {@code EduPrintRecordServiceImpl}）→ {@code EduPrintRecordMapper} / {@code StockGoodsMapper} / {@code EduTeacherMapper} / {@code EduClassMapper} / {@code IStockOutService} / {@code ISysConfigService} → 操作数据表 {@code edu_print_record}、{@code edu_print_source_lock}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}，并关联查询 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code sys_config}；</li>
 *       <li>{@link IEduOcrService}（实现类 {@code EduOcrServiceImpl}）→ RapidOCR ONNX 推理引擎（{@code InferenceEngine}）、对话版面与拓扑解析器（{@code ChatLayoutSegmenter}/{@code ChatTopologyParser}/{@code ChatPrefillParser}/{@code WechatExportStructuredParser}）、文档分析工具（{@code DocumentPageAnalyzer}）以及 {@code EduTeacherMapper} / {@code EduPrintRecordMapper} → 关联查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}、{@code edu_print_record}；</li>
 *       <li>{@link com.doupi.edu.service.IPrintLedgerExportService}（实现类 {@code PrintLedgerExportServiceImpl}）→ Apache POI {@code XSSFWorkbook} → 直接向 {@link HttpServletResponse} 输出流写入双 Sheet（总览 + 明细）xlsx 文件。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@RestController
@RequestMapping("/edu/record")
public class EduPrintRecordController extends BaseController
{
    /** 印刷登记核心业务服务，负责文印单据 CRUD、库存出库单联动、防重锁控与统计报表聚合 */
    @Autowired
    private IEduPrintRecordService eduPrintRecordService;

    /** 本地离线 OCR、微信聊天文本/结构化导出解析及文档页数规格分析服务 */
    @Autowired
    private IEduOcrService eduOcrService;

    /** 生产级文印双 Sheet 专业台账（总览 + 明细）Excel 导出服务 */
    @Autowired
    private com.doupi.edu.service.IPrintLedgerExportService printLedgerExportService;

    /**
     * 分页查询印刷登记列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}、{@code pageSize}、{@code orderByColumn} 等分页参数并绑定至 PageHelper 线程上下文；</li>
     *   <li>调用 {@link IEduPrintRecordService#selectEduPrintRecordList(EduPrintRecord)} 执行动态条件联表查询（自动过滤 {@code del_flag = '0'}，默认按 {@code print_time desc, print_id desc} 排序）；</li>
     *   <li>通过 {@link BaseController#getDataTable(List)} 提取 PageHelper 总记录数并组装标准分页响应对象。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询，Controller 与底层 Service 均无 {@code @Transactional}）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:list')")}，需具备文印登记列表查询权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，所有筛选字段均为可选条件；</li>
     *   <li>操作日志：未标注 {@code @Log}，高频列表查询不落库审计日志。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空值与默认分页：查询条件为空对象或各属性为 {@code null} 时返回全量未删除记录；未传分页参数时沿用 PageHelper 默认分页策略；</li>
     *   <li>特殊筛选逻辑：{@code grade = "全校通用"} 会匹配年级为空或“全校通用”的记录；{@code colorCategory} 兼容“黑白/彩色”与“1/2”；{@code params.excludeCancelled = "true"} 可排除已作废单据；{@code params.beginTime}/{@code params.endTime} 按印刷日期过滤；</li>
     *   <li>异常场景：无权限时 Spring Security 抛出 {@code AccessDeniedException}；数据库异常交由全局异常处理器封装错误响应。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#listRecord}（供 {@code pages/edu/record/index.tsx}、{@code pages/edu/report/index.tsx} 调用）、App 端 {@code doupi-app/api/edu.uts#listPrintRecord}；</li>
     *   <li>内部依赖：{@link BaseController#startPage()} → {@link IEduPrintRecordService#selectEduPrintRecordList(EduPrintRecord)} → {@link BaseController#getDataTable(List)}；</li>
     *   <li>下游交互：{@code GET /edu/record/list} → {@code EduPrintRecordServiceImpl#selectEduPrintRecordList} → {@code EduPrintRecordMapper#selectEduPrintRecordList} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（含 {@code total}、{@code rows}、{@code code}、{@code msg}）至前端表格组件渲染分页列表。</li>
     * </ul>
     *
     * @param eduPrintRecord 查询条件对象（Query 参数自动绑定），支持按印刷名称、纸张物品 ID/类型、单双面、黑白彩色、用途、教师 ID、学生姓名、年级、班级、经办人、状态、关联出库单 ID/单号、来源会话/消息 ID 及 {@code params.beginTime}/{@code params.endTime}/{@code params.excludeCancelled} 组合检索
     * @return 标准分页结果 {@link TableDataInfo}，包含当前页 {@link EduPrintRecord} 列表与符合条件的总条数；无数据时 {@code rows} 为空集合且 {@code total} 为 0
     */
    @PreAuthorize("@ss.hasPermi('edu:record:list')")
    @GetMapping("/list")
    public TableDataInfo list(EduPrintRecord eduPrintRecord)
    {
        // 必须紧贴查询方法前调用 startPage()，确保 PageHelper 仅拦截下方第一条 MyBatis SQL，避免分页上下文泄漏或被其他查询消费
        startPage();
        List<EduPrintRecord> list = eduPrintRecordService.selectEduPrintRecordList(eduPrintRecord);
        return getDataTable(list);
    }

    /**
     * 导出印刷登记列表（双 Sheet 专业台账：总览 + 明细）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按传入的筛选条件调用 {@link IEduPrintRecordService#selectEduPrintRecordList(EduPrintRecord)} 拉取全量符合条件的印刷登记明细（不开启分页，确保导出完整台账）；</li>
     *   <li>调用 {@link com.doupi.edu.service.IPrintLedgerExportService#exportLedger(HttpServletResponse, List)} 设置 xlsx 响应头及 UTF-8 编码文件名，并利用 Apache POI 生成包含“总览”（按教师聚合统计）和“明细”（逐条流水及附件超链接）的双 Sheet 工作簿写入响应输出流。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询并流式导出）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:export')")}，需具备文印台账导出权限；</li>
     *   <li>操作日志：{@code @Log(title = "印刷登记", businessType = BusinessType.EXPORT)}，自动记录导出操作审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，筛选条件均为可选。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空列表处理：当查询结果为空集合或 {@code null} 时，{@code PrintLedgerExportServiceImpl} 会兜底为空集合并仍输出包含完整表头的双 Sheet 空白台账，不抛出空指针；</li>
     *   <li>大结果集注意：导出未启用分页，前端应配合时间范围等条件控制导出体量；</li>
     *   <li>异常场景：若客户端断开连接或响应输出流写入失败，向上抛出 {@link java.io.IOException}；无权限时由安全框架拦截抛出 {@code AccessDeniedException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code pages/edu/report/index.tsx}（通过 {@code downloadExcel('/edu/record/export', ...)} 触发文件下载）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#selectEduPrintRecordList(EduPrintRecord)} → {@link com.doupi.edu.service.IPrintLedgerExportService#exportLedger(HttpServletResponse, List)}；</li>
     *   <li>下游交互：{@code POST /edu/record/export} → {@code EduPrintRecordServiceImpl#selectEduPrintRecordList} → {@code EduPrintRecordMapper#selectEduPrintRecordList}（查询 {@code edu_print_record} 及其关联表）→ {@code PrintLedgerExportServiceImpl#exportLedgerToStream}（Apache POI {@code XSSFWorkbook} 写入 HTTP 响应流）；</li>
     *   <li>返回流向：方法返回值为 {@code void}，二进制 xlsx 流通过 {@link HttpServletResponse} 直接返回浏览器触发文件下载。</li>
     * </ul>
     *
     * @param response       HTTP 响应对象，用于设置 {@code Content-Type}、{@code Content-Disposition} 下载头并写入 Excel 二进制流
     * @param eduPrintRecord 导出筛选条件对象，字段含义与列表查询接口一致
     * @throws java.io.IOException 当获取响应输出流或写入 Excel 工作簿字节流失败时抛出
     */
    @PreAuthorize("@ss.hasPermi('edu:record:export')")
    @Log(title = "印刷登记", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, EduPrintRecord eduPrintRecord) throws java.io.IOException
    {
        // 故意不调用 startPage()，保证导出数据为筛选条件下的全量台账而非当前页
        List<EduPrintRecord> list = eduPrintRecordService.selectEduPrintRecordList(eduPrintRecord);
        printLedgerExportService.exportLedger(response, list);
    }

    /**
     * 根据主键 ID 获取单条印刷登记详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收路径参数 {@code printId}；</li>
     *   <li>调用 {@link IEduPrintRecordService#selectEduPrintRecordByPrintId(Long)} 联表查询该印刷登记单及其关联的教师姓名、纸张名称、出库单号及错误损耗出库单号；</li>
     *   <li>使用 {@link BaseController#success(Object)} 将结果封装为统一 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（单条主键只读查询）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:query')")}，需具备文印详情查询权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 Spring MVC {@code @PathVariable} 完成 {@code Long} 类型转换。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>记录不存在：底层查询返回 {@code null} 时，接口仍返回成功态 {@link AjaxResult}（{@code data = null}），由前端按空详情处理；</li>
     *   <li>非法路径参数：若路径段无法解析为 {@code Long}，Spring MVC 抛出 {@code MethodArgumentTypeMismatchException} 并由全局异常处理器响应错误；</li>
     *   <li>权限不足：抛出 {@code AccessDeniedException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#getRecord}（供 {@code pages/edu/record/index.tsx} 编辑回显、{@code pages/stock/out/index.tsx} 关联查看）、App 端 {@code doupi-app/api/edu.uts#getPrintRecord}；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#selectEduPrintRecordByPrintId(Long)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code GET /edu/record/{printId}} → {@code EduPrintRecordServiceImpl#selectEduPrintRecordByPrintId} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@link EduPrintRecord}）至前端表单弹窗或详情抽屉进行回显。</li>
     * </ul>
     *
     * @param printId 印刷登记主键 ID（路径参数，必传，正整数）
     * @return {@link AjaxResult}，成功时 {@code data} 字段携带对应的 {@link EduPrintRecord} 详情对象（不存在时为 {@code null}）
     */
    @PreAuthorize("@ss.hasPermi('edu:record:query')")
    @GetMapping(value = "/{printId}")
    public AjaxResult getInfo(@PathVariable("printId") Long printId)
    {
        return success(eduPrintRecordService.selectEduPrintRecordByPrintId(printId));
    }

    /**
     * 根据关联耗材出库单 ID 反查印刷登记详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收路径参数 {@code outId}（耗材出库单主键）；</li>
     *   <li>调用 {@link IEduPrintRecordService#selectEduPrintRecordByOutId(Long)} 查询 {@code out_id = outId} 且未删除（{@code del_flag = '0'}）的首条印刷登记详情；</li>
     *   <li>使用 {@link BaseController#success(Object)} 包装为统一响应返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:record:query,stock:out:query,edu:out:query')")}，同时放行文印查询角色与仓储出库查询角色，便于仓储模块跨模块穿透查看来源文印单；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 {@code @PathVariable} 完成 {@code Long} 绑定。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>无关联记录：若该出库单非文印联动生成或对应文印单已删除，查询返回 {@code null}，接口返回成功态且 {@code data = null}；</li>
     *   <li>多条匹配兜底：底层 SQL 使用 {@code limit 1} 保证至多返回一条结果，避免 {@code TooManyResultsException}；</li>
     *   <li>非法参数/无权限：分别触发类型转换异常或 {@code AccessDeniedException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：仓储出库模块需要按出库单 ID 反查来源文印记录时调用本接口（路径为 {@code /edu/record/byOut/{outId}}）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#selectEduPrintRecordByOutId(Long)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code GET /edu/record/byOut/{outId}} → {@code EduPrintRecordServiceImpl#selectEduPrintRecordByOutId} → {@code EduPrintRecordMapper#selectEduPrintRecordByOutId} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为关联的 {@link EduPrintRecord}）供出库明细视图展示来源文印信息。</li>
     * </ul>
     *
     * @param outId 关联的耗材出库单主键 ID（路径参数，必传，正整数）
     * @return {@link AjaxResult}，成功时 {@code data} 字段携带关联的 {@link EduPrintRecord} 对象（无关联文印记录时为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:record:query,stock:out:query,edu:out:query')")
    @GetMapping(value = "/byOut/{outId}")
    public AjaxResult getByOutId(@PathVariable("outId") Long outId)
    {
        return success(eduPrintRecordService.selectEduPrintRecordByOutId(outId));
    }

    /**
     * 新增单条印刷登记（自动联动生成耗材出库单并扣减纸张库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 请求体并反序列化为 {@link EduPrintRecord}；</li>
     *   <li>委托 {@link IEduPrintRecordService#insertEduPrintRecord(EduPrintRecord)} 在同一数据库事务内完成：
     *     <ul>
     *       <li>若携带微信来源会话与消息 ID，通过 {@code edu_print_source_lock} 获取 InnoDB 行级互斥锁并校验来源不重复（除非显式 {@code reprintConfirmed = true}）；</li>
     *       <li>校验“申请教师”或“申请学生”至少填一项、校验并匹配用纸物品（支持按 {@code paperType} 自动兜底匹配仓储纸张）、规范化附件路径；</li>
     *       <li>按“每份页数 × 单/双面换算 × 份数 + 模板用纸 1 张 + 预览用纸 1 张”计算总耗纸量，并校验纸张总库存（整箱 × 转换率 + 散张余量）充足；</li>
     *       <li>自动生成 {@code out_type = '3'}（耗材出库）的出库单扣减库存，将生成的 {@code outId} 回写至印刷登记后落库（默认状态 {@code 0-待印刷}）。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将受影响行数转换为标准成功/失败 {@link AjaxResult}。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#insertEduPrintRecord} 开启 {@code @Transactional(rollbackFor = Exception.class)}，保证出库扣库存与登记入库原子一致；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}，需具备文印登记新增权限；</li>
     *   <li>操作日志：{@code @Log(title = "印刷登记", businessType = BusinessType.INSERT)}，记录新增审计日志；</li>
     *   <li>参数校验：未加 {@code @Validated}/{@code @Valid} 注解，核心业务规则校验全部下沉至 Service 层执行。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>并发防重：多端并发提交同一微信来源消息时，依托数据库行锁与当前读（{@code FOR UPDATE}）防止绕过重印确认导致的重复扣库存；</li>
     *   <li>业务校验失败：缺少申请人、用纸物品不存在、印刷份数 ≤ 0、纸张库存不足、学生姓名超 100 字符或重复提交未确认重印时，Service 抛出 {@link com.doupi.common.exception.ServiceException}，事务完整回滚并由全局异常处理器返回可读错误提示；</li>
     *   <li>异常入参：请求体 JSON 缺失或字段类型非法时由 Spring MVC 抛出 {@code HttpMessageNotReadableException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#addRecord}（{@code pages/edu/record/index.tsx}）、App 端 {@code doupi-app/api/edu.uts#addPrintRecord}；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#insertEduPrintRecord(EduPrintRecord)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code POST /edu/record} → {@code EduPrintRecordServiceImpl#insertEduPrintRecord} → {@code EduPrintRecordMapper#lockSourceRegistration} / {@code selectSourceRecordsForUpdate} / {@code insertEduPrintRecord} + {@code StockGoodsMapper#selectEduGoodsByGoodsId} + {@code EduTeacherMapper#selectEduTeacherByTeacherId} + {@code EduClassMapper#selectEduClassByClassId} + {@code IStockOutService#insertEduStockOut} → 读写 {@code edu_print_source_lock}、{@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods} 并查询 {@code sys_user}、{@code edu_class}；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（受影响行数 > 0 返回成功态）至前端关闭新增弹窗并刷新文印列表与库存数据。</li>
     * </ul>
     *
     * @param eduPrintRecord 待新增的印刷登记实体（JSON 请求体），需至少提供 {@code teacherId} 或 {@code studentName}、有效的 {@code paperGoodsId}（或可匹配的 {@code paperType}）以及大于 0 的 {@code printCount}
     * @return {@link AjaxResult}，成功时 {@code code = 200}；业务校验失败时由全局异常处理返回错误码及具体提示
     */
    @PreAuthorize("@ss.hasPermi('edu:record:add')")
    @Log(title = "印刷登记", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody EduPrintRecord eduPrintRecord)
    {
        return toAjax(eduPrintRecordService.insertEduPrintRecord(eduPrintRecord));
    }

    /**
     * 批量新增印刷登记（同一事务内原子保存并联动扣减库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 数组形式的 {@link EduPrintRecord} 列表（典型场景为试卷与参考答案拆分后需成对原子落库）；</li>
     *   <li>调用 {@link IEduPrintRecordService#insertEduPrintRecordBatch(List)} 在单一事务内执行：
     *     <ul>
     *       <li>先将批次内所有带来源会话 ID 的记录按会话 ID 字典序排序（{@code TreeMap}）后统一加锁，消除不同顺序批量提交引发的数据库死锁风险；</li>
     *       <li>记录本批次已插入的 {@code printId} 集合，允许同批次试卷与答案共享基础微信消息 ID（但禁止含 {@code #answer} 的完整标识重复）；</li>
     *       <li>逐条执行耗材库存校验、生成出库单扣减库存及写入印刷登记表，累加成功条数。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装批量保存结果。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#insertEduPrintRecordBatch} 开启 {@code @Transactional(rollbackFor = Exception.class)}，任一条校验或扣库存失败则整批回滚，绝不会出现只保存一半的脏状态；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}，复用新增权限；</li>
     *   <li>操作日志：{@code @Log(title = "批量印刷登记", businessType = BusinessType.INSERT)}，记录批量新增审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，空列表与元素为 {@code null} 的校验由 Service 层兜底。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空列表/空元素：传入 {@code null}、空数组或数组中含 {@code null} 元素时，Service 抛出 {@link com.doupi.common.exception.ServiceException} 拒绝执行；</li>
     *   <li>并发与死锁防护：通过固定顺序对 {@code edu_print_source_lock} 加锁避免并发交叉批量请求的死锁；</li>
     *   <li>部分库存不足：批次内靠后的记录若导致累计扣纸超出库存，抛出 {@code ServiceException} 并回滚前面已生成的出库单与登记记录。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#addRecordBatch}（{@code pages/edu/record/index.tsx} 拆分试卷/答案批量登记）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#insertEduPrintRecordBatch(List)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code POST /edu/record/batch} → {@code EduPrintRecordServiceImpl#insertEduPrintRecordBatch} → {@code EduPrintRecordMapper#lockSourceRegistration} / {@code selectSourceRecordsForUpdate} / {@code insertEduPrintRecord} + {@code StockGoodsMapper} + {@code IStockOutService#insertEduStockOut} → 事务性写入 {@code edu_print_source_lock}、{@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端提示整批入库成功并刷新登记队列与列表。</li>
     * </ul>
     *
     * @param eduPrintRecords 待批量新增的印刷登记列表（JSON 数组，非空且元素不可为 {@code null}）
     * @return {@link AjaxResult}，整批写入成功返回成功态（{@code totalInserted > 0}）；任一条失败则事务回滚并返回异常响应
     */
    @PreAuthorize("@ss.hasPermi('edu:record:add')")
    @Log(title = "批量印刷登记", businessType = BusinessType.INSERT)
    @PostMapping("/batch")
    public AjaxResult addBatch(@RequestBody List<EduPrintRecord> eduPrintRecords)
    {
        return toAjax(eduPrintRecordService.insertEduPrintRecordBatch(eduPrintRecords));
    }

    /**
     * 修改印刷登记信息（待印刷状态下若耗纸参数变动则自动冲销旧出库单并重建新出库单）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 请求体 {@link EduPrintRecord}（必须携带主键 {@code printId}）；</li>
     *   <li>调用 {@link IEduPrintRecordService#updateEduPrintRecord(EduPrintRecord)} 执行更新：
     *     <ul>
     *       <li>查询原记录并保留其历史 {@code templatePaperCount}/{@code previewPaperCount} 规则（不暗中对历史 0 值记录补扣额外用纸）；</li>
     *       <li>处理申请人变更校验（支持 {@code clearTeacher} 显式清空申请教师，但编辑态下教师与学生仍须至少保留一项）；</li>
     *       <li>仅当原单处于 {@code 0-待印刷}、本次非完工/作废操作且存在关联出库单时，若用纸物品或重算总耗纸量发生变化，则在事务内先作废旧出库单回退库存、重新校验库存充足后新建出库单扣减并回写新 {@code outId}；</li>
     *       <li>规范化附件 URL、按需从班级档案补全班级名称与年级，最后更新 {@code edu_print_record}。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回操作结果。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#updateEduPrintRecord} 开启 {@code @Transactional(rollbackFor = Exception.class)}，确保旧出库单作废、新出库单扣库存与文印记录更新原子一致；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}，需具备文印登记修改权限；</li>
     *   <li>操作日志：{@code @Log(title = "印刷登记", businessType = BusinessType.UPDATE)}，记录修改审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 Service 层校验记录存在性、申请人非空、份数大于 0 及库存充足性。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>部分字段更新：前端仅传局部字段时，Service 自动与旧记录字段合并后再计算耗纸差异；</li>
     *   <li>已完成/已作废记录：不会触发库存重算与出库单冲销，避免破坏已定型的库存流水；</li>
     *   <li>异常场景：记录不存在、修改后耗纸超出回退后可用库存、印刷份数 ≤ 0 或申请人均为空时，抛出 {@link com.doupi.common.exception.ServiceException} 并整体回滚事务。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#updateRecord}（{@code pages/edu/record/index.tsx} 编辑保存）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#updateEduPrintRecord(EduPrintRecord)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code PUT /edu/record} → {@code EduPrintRecordServiceImpl#updateEduPrintRecord} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} +（耗纸变更时）{@code IStockOutService#cancelEduStockOut} / {@code insertEduStockOut} + {@code StockGoodsMapper#selectEduGoodsByGoodsId} + {@code EduTeacherMapper} / {@code EduClassMapper} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端关闭编辑抽屉并刷新表格行数据。</li>
     * </ul>
     *
     * @param eduPrintRecord 待更新的印刷登记对象（JSON 请求体），{@code printId} 必传，其余字段按需传递实现增量更新
     * @return {@link AjaxResult}，更新成功返回成功态，失败返回错误提示
     */
    @PreAuthorize("@ss.hasPermi('edu:record:edit')")
    @Log(title = "印刷登记", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody EduPrintRecord eduPrintRecord)
    {
        return toAjax(eduPrintRecordService.updateEduPrintRecord(eduPrintRecord));
    }

    /**
     * 完成单条印刷登记（将状态强制置为已完成，并保存印刷效果实物图等信息）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在 Controller 入口显式将入参的 {@code status} 字段覆盖为 {@code "1"}（已完成），防止前端遗漏或传入非完工状态码；</li>
     *   <li>复用 {@link IEduPrintRecordService#updateEduPrintRecord(EduPrintRecord)} 更新记录状态及 {@code resultImg} 等完工留证字段；因状态为 {@code "1"}，Service 层会识别为完工操作，不再重复校验/扣减纸张库存；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装并返回结果。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code updateEduPrintRecord} 开启 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}，需具备文印编辑权限；</li>
     *   <li>操作日志：{@code @Log(title = "完成印刷", businessType = BusinessType.UPDATE)}，单独标记业务标题便于审计区分普通编辑与完工确认；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 Service 层校验 {@code printId} 对应记录是否存在。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>库存不二次变动：复用 {@code updateEduPrintRecord} 时，底层依据 {@code "1".equals(status)} 跳过出库单冲销逻辑，确保完工动作纯改状态与效果图、不碰库存；</li>
     *   <li>记录不存在：若 {@code printId} 不存在则抛出 {@link com.doupi.common.exception.ServiceException}；</li>
     *   <li>空请求体：Spring MVC 抛出 {@code HttpMessageNotReadableException}，避免下方 {@code setStatus} 出现空指针。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#completeRecord}（{@code pages/edu/record/index.tsx} 完工确认并上传印刷实物效果图）；</li>
     *   <li>内部依赖：{@link EduPrintRecord#setStatus(String)} → {@link IEduPrintRecordService#updateEduPrintRecord(EduPrintRecord)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code PUT /edu/record/complete} → {@code EduPrintRecordServiceImpl#updateEduPrintRecord} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} → 更新 {@code edu_print_record}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端更新单据状态为“已完成”并刷新列表。</li>
     * </ul>
     *
     * @param eduPrintRecord 包含 {@code printId} 及可选 {@code resultImg}（印刷效果实物图 URL）、{@code remark} 等信息的请求体；无论前端是否传入 {@code status}，均会被强制设为 {@code "1"}
     * @return {@link AjaxResult}，更新成功返回成功态，单据不存在时返回业务错误
     */
    @PreAuthorize("@ss.hasPermi('edu:record:edit')")
    @Log(title = "完成印刷", businessType = BusinessType.UPDATE)
    @PutMapping("/complete")
    public AjaxResult complete(@RequestBody EduPrintRecord eduPrintRecord)
    {
        // 服务端强制锁定目标状态为"1"(已完成)，既防止前端误传状态值，又触发 Service 层跳过库存同步分支
        eduPrintRecord.setStatus("1"); // 1-已完成
        return toAjax(eduPrintRecordService.updateEduPrintRecord(eduPrintRecord));
    }

    /**
     * 批量完成印刷登记（批量置为已完成状态，不涉及库存变动）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 数组格式的印刷登记主键集合 {@code printIds}；</li>
     *   <li>调用 {@link IEduPrintRecordService#completeEduPrintRecordByPrintIds(Long[])} 在单一事务内逐条查询并更新状态为 {@code "1"}（已完成），自动跳过不存在或已作废（{@code status = "2"}）的记录；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 根据实际更新成功条数返回响应。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#completeEduPrintRecordByPrintIds} 开启 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}，需具备文印编辑权限；</li>
     *   <li>操作日志：{@code @Log(title = "批量完成印刷", businessType = BusinessType.UPDATE)}，记录批量完工操作日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空数组或全部不可完工：若 {@code printIds} 为空或所选记录均不存在/已作废，Service 返回更新条数 {@code 0}，{@code toAjax(0)} 将返回失败态 {@link AjaxResult}；</li>
     *   <li>幂等容错：已作废的单据会被安全跳过，不会被误标为已完成。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#completeRecords}（{@code pages/edu/record/index.tsx} 表格多选批量完工）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#completeEduPrintRecordByPrintIds(Long[])} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code PUT /edu/record/complete/batch} → {@code EduPrintRecordServiceImpl#completeEduPrintRecordByPrintIds} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} → 更新 {@code edu_print_record}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端清空多选状态并刷新列表。</li>
     * </ul>
     *
     * @param printIds 待批量标记为已完成的印刷登记主键 ID 数组（JSON 数组）
     * @return {@link AjaxResult}，实际更新条数 > 0 返回成功态，否则返回失败态
     */
    @PreAuthorize("@ss.hasPermi('edu:record:edit')")
    @Log(title = "批量完成印刷", businessType = BusinessType.UPDATE)
    @PutMapping("/complete/batch")
    public AjaxResult completeBatch(@RequestBody Long[] printIds)
    {
        return toAjax(eduPrintRecordService.completeEduPrintRecordByPrintIds(printIds));
    }

    /**
     * 作废单条印刷登记（同步作废关联耗材出库单并自动回退纸张库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收路径参数 {@code printId}；</li>
     *   <li>调用 {@link IEduPrintRecordService#cancelEduPrintRecord(Long)} 在同一事务内执行：
     *     <ul>
     *       <li>校验单据存在、当前未处于 {@code 2-已作废} 状态，且不属于盘点锁定的历史基准数据（默认 {@code printId <= 1110}，可通过系统参数 {@code edu.stock.baseline.maxPrintId} 配置）；</li>
     *       <li>若存在关联出库单 {@code outId}，先调用 {@code IStockOutService#cancelEduStockOut} 作废出库单并自动回退对应纸张库存；</li>
     *       <li>将印刷登记状态更新为 {@code "2"}（已作废）并刷新更新时间。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装并返回操作结果。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#cancelEduPrintRecord} 开启 {@code @Transactional(rollbackFor = Exception.class)}，保证出库单作废回退库存与印刷单状态变更为原子操作；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}，需具备文印编辑权限；</li>
     *   <li>操作日志：{@code @Log(title = "作废印刷登记", businessType = BusinessType.UPDATE)}，记录作废审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 {@code @PathVariable} 完成主键绑定，状态及基准锁定规则由 Service 校验。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>重复作废拦截：单据已为 {@code "2"} 时抛出 {@link com.doupi.common.exception.ServiceException}，防止重复回退库存造成账面虚增；</li>
     *   <li>历史基准保护：命中历史盘点锁定范围的记录禁止经由日常接口作废，抛出 {@code ServiceException} 提示走专项运维流程；</li>
     *   <li>记录不存在：抛出 {@code ServiceException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#cancelRecord}（{@code pages/edu/record/index.tsx} 单条作废按钮）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#cancelEduPrintRecord(Long)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code PUT /edu/record/cancel/{printId}} → {@code EduPrintRecordServiceImpl#cancelEduPrintRecord} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} + {@code ISysConfigService#selectConfigByKey} + {@code IStockOutService#cancelEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端更新单据状态为“已作废”并提示库存已回退。</li>
     * </ul>
     *
     * @param printId 待作废的印刷登记主键 ID（路径参数，必传）
     * @return {@link AjaxResult}，作废并退库成功返回成功态，业务拦截或异常时返回错误信息
     */
    @PreAuthorize("@ss.hasPermi('edu:record:edit')")
    @Log(title = "作废印刷登记", businessType = BusinessType.UPDATE)
    @PutMapping("/cancel/{printId}")
    public AjaxResult cancel(@PathVariable Long printId)
    {
        return toAjax(eduPrintRecordService.cancelEduPrintRecord(printId));
    }

    /**
     * 批量作废印刷登记（同步作废关联耗材出库单并回退纸张库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 数组格式的印刷登记主键集合 {@code printIds}；</li>
     *   <li>调用 {@link IEduPrintRecordService#cancelEduPrintRecordByPrintIds(Long[])} 在单一事务内遍历各主键：自动跳过不存在或已作废的记录，对有效记录先作废关联出库单回退库存，再更新文印状态为 {@code "2"}（已作废）；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将实际作废条数转换为统一响应返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#cancelEduPrintRecordByPrintIds} 开启 {@code @Transactional(rollbackFor = Exception.class)}，任一条退库失败时整批回滚；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}，需具备文印编辑权限；</li>
     *   <li>操作日志：{@code @Log(title = "批量作废印刷登记", businessType = BusinessType.UPDATE)}，记录批量作废审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空数组或全部已作废：实际作废条数为 {@code 0} 时 {@code toAjax(0)} 返回失败态；</li>
     *   <li>联动退库异常：若关联出库单作废失败抛出异常，事务整体回滚，确保文印状态与仓储库存一致。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#cancelRecords}（{@code pages/edu/record/index.tsx} 表格多选批量作废）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#cancelEduPrintRecordByPrintIds(Long[])} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code PUT /edu/record/cancel/batch} → {@code EduPrintRecordServiceImpl#cancelEduPrintRecordByPrintIds} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} + {@code IStockOutService#cancelEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端清空多选并刷新列表。</li>
     * </ul>
     *
     * @param printIds 待批量作废的印刷登记主键 ID 数组（JSON 数组）
     * @return {@link AjaxResult}，实际作废条数 > 0 返回成功态，否则返回失败态
     */
    @PreAuthorize("@ss.hasPermi('edu:record:edit')")
    @Log(title = "批量作废印刷登记", businessType = BusinessType.UPDATE)
    @PutMapping("/cancel/batch")
    public AjaxResult cancelBatch(@RequestBody Long[] printIds)
    {
        return toAjax(eduPrintRecordService.cancelEduPrintRecordByPrintIds(printIds));
    }

    /**
     * 记录印刷错误损耗（联动生成错误损耗出库单扣减纸张库存，并回写错误张数与错误出库单 ID）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收包含 {@code printId}、{@code errorCount}、{@code errorRemark}（及可选 {@code operator}）的请求体；</li>
     *   <li>调用 {@link IEduPrintRecordService#recordPrintError(EduPrintRecord)} 在同一事务内执行：
     *     <ul>
     *       <li>校验原单存在且未作废、{@code errorCount > 0}；</li>
     *       <li>若该记录此前已登记过错误损耗（{@code errorOutId != null}），先作废旧的错误出库单回退库存，以支持对错误张数的多次修正；</li>
     *       <li>按原单相同的 {@code paperGoodsId} 校验纸张库存充足后，创建一条 {@code out_type = '3'} 的错误损耗出库单扣减库存；</li>
     *       <li>将 {@code errorCount}、{@code errorRemark} 与新生成的 {@code errorOutId} 回写至 {@code edu_print_record}。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回执行结果。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#recordPrintError} 开启 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}，需具备文印编辑权限；</li>
     *   <li>操作日志：{@code @Log(title = "记录印刷错误", businessType = BusinessType.UPDATE)}，记录异常损耗扣减审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 Service 层强制校验单据状态、错误张数及库存余额。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>多次修正容错：旧错误出库单若已被人工提前作废，Service 捕获并忽略该异常后继续按最新错误张数扣减；</li>
     *   <li>业务拒绝：单据不存在、已作废、{@code errorCount == null || errorCount <= 0}、关联纸张不存在或库存不足时，抛出 {@link com.doupi.common.exception.ServiceException} 并整体回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#recordPrintError}（{@code pages/edu/record/index.tsx} “记录印刷错误”弹窗）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#recordPrintError(EduPrintRecord)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code PUT /edu/record/recordPrintError} → {@code EduPrintRecordServiceImpl#recordPrintError} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code updateEduPrintRecord} + {@code StockGoodsMapper#selectEduGoodsByGoodsId} + {@code IStockOutService#cancelEduStockOut} / {@code insertEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端更新该条记录的错误损耗张数与关联错误出库单号。</li>
     * </ul>
     *
     * @param eduPrintRecord 包含 {@code printId}（必传）、{@code errorCount}（必传且大于 0）、{@code errorRemark}（可选错误说明）与 {@code operator}（可选经办人）的请求体
     * @return {@link AjaxResult}，扣减与回写成功返回成功态，校验失败时返回业务错误提示
     */
    @PreAuthorize("@ss.hasPermi('edu:record:edit')")
    @Log(title = "记录印刷错误", businessType = BusinessType.UPDATE)
    @PutMapping("/recordPrintError")
    public AjaxResult recordPrintError(@RequestBody EduPrintRecord eduPrintRecord)
    {
        return toAjax(eduPrintRecordService.recordPrintError(eduPrintRecord));
    }

    /**
     * 本地离线 OCR 微信截图智能解析预填
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 {@code multipart/form-data} 上传的微信聊天截图文件 {@code file}；</li>
     *   <li>调用 {@link IEduOcrService#parseScreenshot(MultipartFile)}：写入临时文件 → 通过并发信号量（最多 2 路并发）限流保护 CPU → 调用本地 RapidOCR/PaddleOCR ONNX（{@code Model.ONNX_PPOCR_V3}）提取文字坐标 → 经 {@code ChatLayoutSegmenter} 自适应版面切分、{@code ChatTopologyParser} 对话拓扑建模与角色分离、{@code ChatPrefillParser} 提取印刷任务槽位 → 查询历史同名登记提示疑似重复 → 最终清理临时文件；</li>
     *   <li>将解析出的 {@link EduPrintOcrResult} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及写事务（纯推理计算与只读查重）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}，仅允许拥有文印新增权限的人员触发 OCR 推理，防止算力被未授权滥用；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，文件是否为空由 {@code EduOcrServiceImpl#parseScreenshot} 校验；</li>
     *   <li>操作日志：未标注 {@code @Log}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空文件：传入空文件时 Service 不抛异常，而是返回 {@code success = false} 且带提示文案的 {@link EduPrintOcrResult}；</li>
     *   <li>并发限流：底层使用 {@code Semaphore(2)} 且限制纯 CPU 最多 2 核推理，防止多并发 OCR 占满 Web 服务线程；</li>
     *   <li>推理异常兜底：底层捕获 {@code Throwable}（包括本地 ONNX 依赖加载异常），确保临时文件必被删除并返回 {@code success = false} 的错误结果；若请求缺少 {@code file} 分片，Spring MVC 抛出 {@code MissingServletRequestPartException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#ocrParse}（{@code pages/edu/record/index.tsx} 截图智能识别、{@code components/FileDropUpload/index.tsx} 拖拽截图解析）；</li>
     *   <li>内部依赖：{@link IEduOcrService#parseScreenshot(MultipartFile)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code POST /edu/record/ocr-parse} → {@code EduOcrServiceImpl#parseScreenshot} → RapidOCR {@code InferenceEngine} + {@code ChatLayoutSegmenter} / {@code ChatTopologyParser} / {@code ChatMessageNormalizer} / {@code ChatPrefillParser} + {@code EduPrintRecordMapper#selectEduPrintRecordList}（查询 {@code edu_print_record} 核对历史同名/同来源记录）；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@link EduPrintOcrResult}，含识别文本、结构化候选任务队列 {@code taskList} 及疑似重复提示）至前端自动填充登记表单。</li>
     * </ul>
     *
     * @param file 上传的微信聊天截图文件（表单字段名固定为 {@code file}，通常为 png/jpg 图片）
     * @return {@link AjaxResult}，外层为成功响应，内部 {@code data}（{@link EduPrintOcrResult}）通过其 {@code success}、{@code msg} 与 {@code taskList} 表达具体解析成败与预填数据
     */
    @PreAuthorize("@ss.hasPermi('edu:record:add')")
    @PostMapping("/ocr-parse")
    public AjaxResult ocrParse(@RequestParam("file") MultipartFile file)
    {
        EduPrintOcrResult result = eduOcrService.parseScreenshot(file);
        return success(result);
    }

    /**
     * 微信聊天文本智能解析预填（支持直接粘贴微信对话文字）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从请求体 {@code Map} 中安全提取键 {@code "text"} 对应的聊天原文（当 {@code body} 为 {@code null} 时兜底为空字符串 {@code ""}）；</li>
     *   <li>调用 {@link IEduOcrService#extractInfoFromText(String)} 通过 {@code ChatPrefillParser} 解析对话中的材料名称、份数、页数、纸张与单双面，并依次匹配系统内唯一教师档案及核对历史同名记录；</li>
     *   <li>在 Controller 层显式补齐 {@code result.setSuccess(true)} 与统一提示文案后通过 {@link BaseController#success(Object)} 返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及写事务（纯文本解析与只读档案/历史查重）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}，需具备文印新增权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，通过三元表达式对 {@code body} 进行空值防御。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空请求体或空文本：{@code body == null} 时传入空字符串，{@code body.get("text")} 为 {@code null} 时交由 {@code ChatPrefillParser} 容错返回空候选列表；</li>
     *   <li>教师同名歧义：底层仅在教师档案唯一匹配时自动填充 {@code teacherId}，同名或未命中时留空交由人工确认；</li>
     *   <li>为何在此显式赋值 {@code success/msg}：{@code extractInfoFromText} 复用的 {@code ChatPrefillParser#parse} 侧重纯槽位抽取、不一定设置前端弹窗所需的统一完成提示，因此在控制器统一补齐，保持与 {@code ocr-parse} 返回契约一致。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#textParse}（{@code pages/edu/record/index.tsx} “粘贴微信文本解析”入口）；</li>
     *   <li>内部依赖：{@link IEduOcrService#extractInfoFromText(String)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code POST /edu/record/text-parse} → {@code EduOcrServiceImpl#extractInfoFromText} → {@code ChatPrefillParser#parse} + {@code EduTeacherMapper#selectEduTeacherList}（查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}）+ {@code EduPrintRecordMapper#selectEduPrintRecordList}（查询 {@code edu_print_record}）；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@link EduPrintOcrResult}）供前端渲染解析出的待登记候选任务队列。</li>
     * </ul>
     *
     * @param body JSON 对象，约定包含键 {@code "text"}（粘贴的微信聊天文本内容）
     * @return {@link AjaxResult}，{@code data} 为结构化解析结果 {@link EduPrintOcrResult}（{@code success} 固定置为 {@code true}）
     */
    @PreAuthorize("@ss.hasPermi('edu:record:add')")
    @PostMapping("/text-parse")
    public AjaxResult textParse(@RequestBody java.util.Map<String, String> body)
    {
        // 防御极端情况下反序列化为 null 的请求体，避免直接 get("text") 触发 NullPointerException
        String text = body != null ? body.get("text") : "";
        EduPrintOcrResult result = eduOcrService.extractInfoFromText(text);
        // 统一补齐前端预填组件依赖的状态标志与提示文案，与 ocr-parse 接口响应语义保持一致
        result.setSuccess(true);
        result.setMsg("文本信息智能提取完成！");
        return success(result);
    }

    /**
     * 微信导出目录结构化聊天记录解析预填（各会话独立解析，保留会话 ID、消息 ID 与附件引用）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端上传的 {@link WechatStructuredParseRequest}（支持按 {@code conversations} 分组或扁平化 {@code messages} 列表，以及可选 {@code startDate}/{@code endDate} 日期过滤范围）；</li>
     *   <li>调用 {@link IEduOcrService#parseStructuredMessages(WechatStructuredParseRequest)}：通过 {@code WechatExportStructuredParser} 对每个会话独立提取文印候选任务并保留 {@code sourceConversationId}、{@code sourceMessageId} 与附件相对路径/导出媒体链接 → 自动唯一匹配教师档案 → 批量按会话查库标记 {@code alreadyRegistered}（已登记）与疑似重复记录，并定位首个未登记候选索引 {@code firstUnregisteredIndex}；</li>
     *   <li>使用 {@link BaseController#success(Object)} 返回解析结果。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及写事务（纯内存结构化解析与只读查重）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}，需具备文印新增权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>大报文与性能保护：前端调用本接口时已将超时放宽至 60 秒；底层按会话预拉历史记录并针对跨会话查重限制最多 100 次查询，防止大导出目录引发 N+1 慢查询；</li>
     *   <li>附件秒传复用：若候选缺少附件但历史同名记录已存档原稿附件，Service 会自动复用历史附件链接、页数与纸张规格；</li>
     *   <li>空会话/空消息：请求内无有效消息时返回空 {@code taskList} 且不抛异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#structuredParse}（{@code pages/edu/record/index.tsx} 微信导出目录批量导入解析）；</li>
     *   <li>内部依赖：{@link IEduOcrService#parseStructuredMessages(WechatStructuredParseRequest)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code POST /edu/record/structured-parse} → {@code EduOcrServiceImpl#parseStructuredMessages} → {@code WechatExportStructuredParser#parse} + {@code EduTeacherMapper#selectEduTeacherList}（查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}）+ {@code EduPrintRecordMapper#selectEduPrintRecordList}（查询 {@code edu_print_record}）；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@link EduPrintOcrResult}）至前端驱动批量审核队列并高亮已登记/需重印条目。</li>
     * </ul>
     *
     * @param request 微信导出目录结构化消息解析请求 DTO，包含会话分组/扁平消息列表及可选起止日期过滤条件
     * @return {@link AjaxResult}，{@code data} 为 {@link EduPrintOcrResult}，包含各会话候选任务、已登记标记及首个未登记索引
     */
    @PreAuthorize("@ss.hasPermi('edu:record:add')")
    @PostMapping("/structured-parse")
    public AjaxResult structuredParse(@RequestBody WechatStructuredParseRequest request)
    {
        EduPrintOcrResult result = eduOcrService.parseStructuredMessages(request);
        return success(result);
    }

    /**
     * 批量查询微信导出会话 ID 的已登记有效记录数（用于导出清单列表展示“是否登记”）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从请求体 {@code Map} 提取 {@code "conversationIds"} 会话 ID 列表（{@code body} 为 {@code null} 时兜底为空列表）；</li>
     *   <li>调用 {@link IEduPrintRecordService#selectRegisteredConversationCounts(List)} 统计各会话下有效（未删除且非 {@code 2-已作废}）的印刷登记记录数，未命中记录的传入会话默认计为 {@code 0}；</li>
     *   <li>通过 {@link BaseController#success(Object)} 返回 {@code Map<String, Integer>} 映射。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（只读统计查询）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:record:add')")}，同时允许仅看列表或可新增登记的角色查询状态标记；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，空请求体由三元表达式兜底。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空会话列表：{@code conversationIds} 为 {@code null} 或空集合时，底层不过滤会话集合，返回库中所有带 {@code sourceConversationId} 的有效记录按会话聚合的计数映射；</li>
     *   <li>已作废单据排除：作废（{@code status = '2'}）或已删（{@code del_flag = '2'}）记录不计入已登记数，保证作废后会话可重新登记。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#getWechatExportRegisteredStatus}（{@code pages/edu/record/index.tsx} 微信导出目录会话清单状态徽标渲染）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#selectRegisteredConversationCounts(List)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code POST /edu/record/wechat-export/status} → {@code EduPrintRecordServiceImpl#selectRegisteredConversationCounts} → {@code EduPrintRecordMapper#selectEduPrintRecordList} → 查询 {@code edu_print_record}；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code Map<String, Integer>}，键为 {@code sourceConversationId}、值为有效登记次数）至前端渲染“已登记 N 条/未登记”标签。</li>
     * </ul>
     *
     * @param body JSON 对象，约定包含键 {@code "conversationIds"}（待核验的微信导出会话 ID 字符串列表）
     * @return {@link AjaxResult}，{@code data} 为按输入顺序保序的 {@code Map<String, Integer>} 会话有效登记次数映射
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:record:add')")
    @PostMapping("/wechat-export/status")
    public AjaxResult wechatExportStatus(@RequestBody java.util.Map<String, List<String>> body)
    {
        // 请求体为空时兜底为空不可变集合，防止空指针并交由 Service 按无过滤列表分支处理
        List<String> conversationIds = body != null ? body.get("conversationIds") : java.util.Collections.emptyList();
        return success(eduPrintRecordService.selectRegisteredConversationCounts(conversationIds));
    }

    /**
     * 解析上传文档的页数与源纸张规格（支持 PDF / Word / Excel），用于文印登记自动换算耗纸数
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收 {@code multipart/form-data} 上传的原稿文档文件 {@code file}；</li>
     *   <li>调用 {@link IEduOcrService#analyzeDocument(MultipartFile)}，底层委托 {@code DocumentPageAnalyzer#analyze} 读取文档页数（Excel 按 Sheet 数）与页面尺寸推断出的纸张规格（A4/A3/8K/16K）；</li>
     *   <li>通过 {@link BaseController#success(Object)} 返回 {@link com.doupi.edu.domain.dto.DocumentAnalysisResult}。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（无数据库读写，纯内存/流式文档解析）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}，需具备文印新增权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，不支持的文件格式或损坏文件由 {@code DocumentPageAnalyzer} 兜底封装失败结果。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>不可解析文件：格式不支持、加密文档或空文件不会导致 HTTP 500，而是返回 {@code parseable = false} 及原因说明，前端降级为人工输入页数；</li>
     *   <li>缺少文件分片：未携带 {@code file} 参数时由 Spring MVC 抛出 {@code MissingServletRequestPartException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#analyzeDocument}（{@code pages/edu/record/index.tsx} 上传原稿附件后自动测算页数与纸张规格）；</li>
     *   <li>内部依赖：{@link IEduOcrService#analyzeDocument(MultipartFile)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code POST /edu/record/analyze-document} → {@code EduOcrServiceImpl#analyzeDocument} → {@code DocumentPageAnalyzer#analyze}（无数据库交互，调用 PDF/Office 文档解析工具库）；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code DocumentAnalysisResult}，含 {@code pageCount}、{@code sourcePaperType}、{@code parseable}、{@code msg}）至前端自动回填“每份页数”和“纸张类型”表单项。</li>
     * </ul>
     *
     * @param file 上传的待分析原稿文档文件（表单字段名 {@code file}，支持 PDF/Word/Excel）
     * @return {@link AjaxResult}，{@code data} 为文档解析结果对象，指示是否可解析、总页数及源纸张规格
     */
    @PreAuthorize("@ss.hasPermi('edu:record:add')")
    @PostMapping("/analyze-document")
    public AjaxResult analyzeDocument(@RequestParam("file") MultipartFile file)
    {
        return success(eduOcrService.analyzeDocument(file));
    }

    /**
     * 批量删除印刷登记（逻辑删除，并级联删除关联耗材出库单与自动回退纸张库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>解析路径参数中逗号分隔的主键数组 {@code printIds}；</li>
     *   <li>调用 {@link IEduPrintRecordService#deleteEduPrintRecordByPrintIds(Long[])} 在单一事务内逐条执行：
     *     <ul>
     *       <li>校验单据不属于历史基准盘点锁定范围（否则拒绝删除）；</li>
     *       <li>若存在关联出库单 {@code outId}，级联调用 {@code IStockOutService#deleteEduStockOutByOutId}（未作废的出库单会自动先作废回退库存后再置删）；</li>
     *       <li>将 {@code edu_print_record.del_flag} 置为 {@code '2'} 完成逻辑删除。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装删除结果返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：Controller 层无 {@code @Transactional}；底层 {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds} 与 {@code deleteEduPrintRecordByPrintId} 均开启 {@code @Transactional(rollbackFor = Exception.class)}，任一条删除或联动作废退库失败则整批回滚；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:record:remove')")}，需具备文印删除高危权限；</li>
     *   <li>操作日志：{@code @Log(title = "印刷登记", businessType = BusinessType.DELETE)}，记录删除审计日志；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 {@code @PathVariable} 完成数组转换。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>历史基准数据保护：命中盘点锁定基准范围的单据抛出 {@link com.doupi.common.exception.ServiceException}，阻止删除以防止破坏实物盘点基准；</li>
     *   <li>出库联动失败：级联删除关联出库单发生异常时包装为 {@code ServiceException} 抛出并回滚整批删除事务；</li>
     *   <li>空数组：返回 {@code 0}，由 {@code toAjax(0)} 返回失败态。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/record.ts#delRecord}（{@code pages/edu/record/index.tsx} 单条/批量删除操作）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#deleteEduPrintRecordByPrintIds(Long[])} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DELETE /edu/record/{printIds}} → {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds} → {@code deleteEduPrintRecordByPrintId} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} / {@code deleteEduPrintRecordByPrintId} + {@code ISysConfigService#selectConfigByKey} + {@code IStockOutService#deleteEduStockOutByOutId} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端提示删除成功并刷新文印列表。</li>
     * </ul>
     *
     * @param printIds 待删除的印刷登记主键 ID 数组（路径参数，多个 ID 以英文逗号分隔，如 {@code /edu/record/101,102}）
     * @return {@link AjaxResult}，删除成功返回成功态；命中历史基准锁定或联动出库异常时返回业务错误
     */
    @PreAuthorize("@ss.hasPermi('edu:record:remove')")
    @Log(title = "印刷登记", businessType = BusinessType.DELETE)
	@DeleteMapping("/{printIds}")
    public AjaxResult remove(@PathVariable Long[] printIds)
    {
        return toAjax(eduPrintRecordService.deleteEduPrintRecordByPrintIds(printIds));
    }

    /**
     * 获取多维度文印统计报表数据
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收查询条件 {@link EduPrintRecord}（支持按时间范围、状态、纸张类型、年级、教师、学生姓名及印刷名称筛选）；</li>
     *   <li>调用 {@link IEduPrintRecordService#getPrintReport(EduPrintRecord)} 依次聚合五大统计维度并组装为 {@link com.doupi.edu.domain.vo.EduPrintReportVo}：
     *     <ul>
     *       <li>概览汇总（{@code summary}）：有效/已完成/待印刷/已作废的任务数、份数、总耗纸、模板/预览用纸、错误损耗，并结合系统参数 {@code edu.print.paperPricePerSheet}（默认 0.06 元/张）与 {@code edu.print.sheetsPerReam}（默认 500 张/令）估算总令数与总成本；</li>
     *       <li>纸张类型分布（{@code paperTypeStats}）：按 {@code paper_type} 聚合耗纸量降序排列；</li>
     *       <li>各年级文印分布（{@code gradeStats}）：按年级聚合（空值归为“全校通用”）；</li>
     *       <li>教师文印排行（{@code teacherStats}）：关联教师/学生申请维度聚合，取前 100 名；</li>
     *       <li>近 6 个月月度走势（{@code monthlyTrends}）：按 {@code YYYY-MM} 升序聚合。</li>
     *     </ul>
     *   </li>
     *   <li>使用 {@link BaseController#success(Object)} 包装返回。</li>
     * </ol>
     * <p>
     * 事务与安全说明：
     * <ul>
     *   <li>事务：不涉及事务（多条只读统计聚合查询）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:report:list')")}，同时允许文印列表权限与文印报表权限访问；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有筛选条件均可选。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>无数据兜底：当筛选范围内无任何文印记录时，Service 自动填充全 0 的 {@code summary} 与空列表集合，保证前端图表组件不出现空指针；</li>
     *   <li>配置容错：系统参数单价或每令张数未配置或格式非法时，静默回退默认值（0.06 元/张、500 张/令）；</li>
     *   <li>作废口径：除显式指定 {@code status} 外，分类分布与月度走势默认排除 {@code status = '2'}（已作废）单据。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code api/edu/report.ts}（{@code pages/edu/report/index.tsx} 文印统计看板）；</li>
     *   <li>内部依赖：{@link IEduPrintRecordService#getPrintReport(EduPrintRecord)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code GET /edu/record/report} → {@code EduPrintRecordServiceImpl#getPrintReport} → {@code EduPrintRecordMapper#selectPrintSummary} / {@code selectPaperTypeStats} / {@code selectGradePrintStats} / {@code selectTeacherPrintStats} / {@code selectMonthlyPrintStats} + {@code ISysConfigService#selectConfigByKey} → 聚合查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code sys_config}；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code EduPrintReportVo}）驱动前端指标卡、柱状/饼图、教师排行及月度趋势图渲染。</li>
     * </ul>
     *
     * @param eduPrintRecord 统计报表筛选条件对象（Query 参数绑定，支持 {@code params.beginTime}/{@code params.endTime}、{@code status}、{@code paperType}、{@code grade}、{@code teacherId}、{@code studentName}、{@code printName}）
     * @return {@link AjaxResult}，{@code data} 为 {@code EduPrintReportVo}，包含概览汇总与四个分布/趋势统计列表
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:report:list')")
    @GetMapping("/report")
    public AjaxResult report(EduPrintRecord eduPrintRecord)
    {
        return success(eduPrintRecordService.getPrintReport(eduPrintRecord));
    }
}
