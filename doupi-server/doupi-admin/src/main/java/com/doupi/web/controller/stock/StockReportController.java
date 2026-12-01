package com.doupi.web.controller.stock;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.stock.domain.vo.StockDashboardVo;
import com.doupi.stock.domain.vo.StockMonthlyReportVo;
import com.doupi.stock.domain.vo.StockDetailVo;
import com.doupi.stock.service.IStockReportService;

/**
 * 仓储统计报表控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>对外暴露校园仓储模块的统计看板（{@code /dashboard}）、出入库明细聚合流水报表查询与导出（{@code /detail}、{@code /detail/export}）以及年度 12 个月度对账报表查询与导出（{@code /monthly}、{@code /monthly/export}）。</li>
 *   <li>负责 HTTP 请求路由与查询参数整理（如将起止时间嵌套封装进 {@code params} 子映射以匹配 MyBatis XML 动态条件）、权限注解校验（{@code @PreAuthorize}）、导出审计日志记录（{@code @Log}）、PageHelper 分页触发及 Excel 文件流输出。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping}、{@code @GetMapping}、{@code @PostMapping}、{@code @RequestParam}）：承担路由分发及可选查询参数绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} 配合 {@code @ss.hasAnyPermi}）：为明细报表与月度报表接口同时兼容 {@code stock:report:*} 与历史 {@code edu:report:*} 双套权限标识；首页看板接口 {@code /dashboard} 未加接口级 {@code @PreAuthorize}。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable(List)}、{@code success(Object)} 通用分页与响应封装。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：将 {@link StockDetailVo} 与 {@link StockMonthlyReportVo} 报表结果导出为 Excel 响应流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）与 {@link BusinessType}：记录明细报表与月度报表的导出审计日志。</li>
 *   <li>{@link IStockReportService}（业务实现 {@code StockReportServiceImpl}）：承接看板聚合补零、出入库明细联查及年度 1~12 月连续对账统计。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政、后勤及财务人员查看校园仓储运营概况、检索并导出出入库全流水台账、以及按自然年核对每月入库/出库单数、件数与金额汇总。</li>
 *   <li>类级别同时映射 {@code /stock/report} 与 {@code /edu/report}，保持仓储独立拆分前后接口路由的向后兼容。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台报表 API {@code doupi-web-admin-react/src/api/stock/report.ts}（{@code getStockDetailReport} 调用 {@code GET /stock/report/detail}、{@code getStockMonthlyReport} 调用 {@code GET /stock/report/monthly}，供 {@code pages/stock/report/detail.tsx} 与 {@code pages/stock/report/monthly.tsx} 使用）。</li>
 *       <li>兼容旧路径 {@code /edu/report/**}、仪表盘及导出按钮触发的 HTTP 请求（注：后端大屏 {@code DoupiScreenController} 直接注入并调用 {@link IStockReportService#getDashboardData()}，不经过本 Controller）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockReportService}（实现类 {@code com.doupi.stock.service.impl.StockReportServiceImpl}）。</li>
 *       <li>进一步通过 {@code com.doupi.stock.mapper.StockReportMapper}（{@code StockReportMapper.xml}）只读查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时映射新版 /stock/report 与历史 /edu/report 双路由前缀，兼容既有菜单与接口路径
@RequestMapping({"/stock/report", "/edu/report"})
public class StockReportController extends BaseController
{
    /** 仓储统计报表业务服务接口（运行时由 Spring 注入 {@code StockReportServiceImpl}） */
    @Autowired
    private IStockReportService stockReportService;

    /**
     * 获取仓储首页数据看板汇总统计
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link IStockReportService#getDashboardData()} 汇总当月入库金额、当月出库估算金额、全库库存总值、低库存预警种数、三大标准分类库存占比（缺类补零）及近 12 个月连续出入库趋势（缺月补零）。</li>
     *   <li>调用父类 {@link BaseController#success(Object)} 将 {@link StockDashboardVo} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（多条只读统计聚合）。</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize} 或 {@code @Anonymous}，依赖全局 Spring Security 登录认证过滤器放行已登录用户访问。</li>
     *   <li>参数校验：无入参；统计基准月份由服务端系统当前日期 {@code LocalDate.now()} 决定。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>底层查询为空或聚合值为 {@code null} 时，Service 层均已兜底为 {@code BigDecimal.ZERO} / {@code 0L}，不会向前端返回缺月或空指针数据。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或仓储首页看板调用 {@code GET /stock/report/dashboard} / {@code GET /edu/report/dashboard}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code GET /stock/report/dashboard} → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper} 7 个统计方法 → 只读查询表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为 {@link StockDashboardVo}）序列化返回前端渲染指标卡片、分类饼图与 12 月趋势图。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link StockDashboardVo} 看板视图数据
     */
    @GetMapping("/dashboard")
    public AjaxResult getDashboard()
    {
        StockDashboardVo data = stockReportService.getDashboardData();
        return success(data);
    }

    /**
     * 分页查询出入库明细聚合报表列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>组装过滤参数 {@code params}：放入 {@code docType}、{@code category}、{@code goodsName}、{@code operator}，并将 {@code beginTime}/{@code endTime} 嵌套存入键 {@code "params"} 中，以适配 {@code StockReportMapper.xml} 中的 {@code params.beginTime}/{@code params.endTime} OGNL 表达式。</li>
     *   <li>调用父类 {@link BaseController#startPage()} 开启 PageHelper 线程级分页拦截。</li>
     *   <li>调用 {@link IStockReportService#selectStockDetailList(Map)} 执行入库明细与出库明细的 {@code UNION ALL} 联查，并按发生时间 {@code docTime DESC} 降序返回。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 封装分页结果 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读报表分页查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:report:detail,edu:report:detail')")}。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；6 个 {@code @RequestParam} 均显式声明 {@code required = false}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；所有条件均不传时分页查询全部已生效且未删除（{@code status='1' AND del_flag='0'}）的出入库明细流水。</li>
     *   <li>无匹配数据时返回 {@code rows=[]}、{@code total=0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/report.ts#getStockDetailReport}（页面 {@code pages/stock/report/detail.tsx}）及兼容路径 {@code GET /edu/report/detail}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/report/detail} → {@code StockReportServiceImpl#selectStockDetailList} → {@code StockReportMapper#selectStockDetailList} → 只读联查表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端渲染出入库流水报表表格。</li>
     * </ul>
     *
     * @param docType 单据大类筛选（可选，取值 {@code "入库"} 或 {@code "出库"}）
     * @param category 物品分类编码（可选，{@code "1"} 教师办公品 / {@code "2"} 学生教材 / {@code "3"} 文印耗材）
     * @param goodsName 物品名称关键字（可选，SQL 中执行左右模糊匹配）
     * @param operator 经办人姓名关键字（可选，SQL 中执行左右模糊匹配）
     * @param beginTime 业务发生起始时间字符串（可选，对应 {@code t.docTime >= beginTime}）
     * @param endTime 业务发生截止时间字符串（可选，对应 {@code t.docTime <= endTime}）
     * @return {@link TableDataInfo} 分页响应对象（含 {@code rows} 视图列表 {@code List<StockDetailVo>} 与 {@code total} 总数）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:report:detail,edu:report:detail')")
    @GetMapping("/detail")
    public TableDataInfo detailList(@RequestParam(value = "docType", required = false) String docType,
                                    @RequestParam(value = "category", required = false) String category,
                                    @RequestParam(value = "goodsName", required = false) String goodsName,
                                    @RequestParam(value = "operator", required = false) String operator,
                                    @RequestParam(value = "beginTime", required = false) String beginTime,
                                    @RequestParam(value = "endTime", required = false) String endTime)
    {
        Map<String, Object> params = new HashMap<>();
        params.put("docType", docType);
        params.put("category", category);
        params.put("goodsName", goodsName);
        params.put("operator", operator);
        
        // 将起止时间嵌套放入 "params" 子 Map，以对齐 StockReportMapper.xml 中 #{params.beginTime} / #{params.endTime} 的参数路径
        Map<String, Object> dateParams = new HashMap<>();
        dateParams.put("beginTime", beginTime);
        dateParams.put("endTime", endTime);
        params.put("params", dateParams);

        // 紧贴目标报表查询前开启分页上下文，避免后续其他 SQL 抢占分页参数
        startPage();
        List<StockDetailVo> list = stockReportService.selectStockDetailList(params);
        return getDataTable(list);
    }

    /**
     * 导出出入库明细聚合报表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按与 {@link #detailList} 相同的参数结构封装过滤条件 {@code params}（含嵌套 {@code params.beginTime}/{@code endTime}）。</li>
     *   <li>调用 {@link IStockReportService#selectStockDetailList(Map)} 查询全量匹配明细（不调用 {@code startPage()} 分页）。</li>
     *   <li>通过 {@link ExcelUtil} 依据 {@link StockDetailVo} 注解写出 Excel 下载流至 {@link HttpServletResponse}，工作表名为「出入库明细报表」。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读导出查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:report:detail,edu:report:detail')")}；配合 {@code @Log(title = "出入库明细报表", businessType = BusinessType.EXPORT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；全部查询参数 {@code required = false}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；导出流写出异常交由全局处理器处理。</li>
     *   <li>查询结果为空时生成仅含表头的空 Excel 文件，不会抛异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台导出功能或外部客户端调用 {@code POST /stock/report/detail/export} / {@code POST /edu/report/detail/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/report/detail/export} → {@code StockReportServiceImpl#selectStockDetailList} → {@code StockReportMapper#selectStockDetailList} → 只读联查表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
     *   <li>返回流向：方法无返回值，生成的 Excel 二进制数据通过 {@link HttpServletResponse} 下发给客户端浏览器下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于写入 Excel 文件流与下载响应头
     * @param docType 单据大类筛选（可选，{@code "入库"} / {@code "出库"}）
     * @param category 物品分类编码（可选，{@code "1"}/{@code "2"}/{@code "3"}）
     * @param goodsName 物品名称关键字（可选，模糊匹配）
     * @param operator 经办人姓名关键字（可选，模糊匹配）
     * @param beginTime 业务发生起始时间字符串（可选）
     * @param endTime 业务发生截止时间字符串（可选）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:report:detail,edu:report:detail')")
    @Log(title = "出入库明细报表", businessType = BusinessType.EXPORT)
    @PostMapping("/detail/export")
    public void exportDetail(HttpServletResponse response,
                             @RequestParam(value = "docType", required = false) String docType,
                             @RequestParam(value = "category", required = false) String category,
                             @RequestParam(value = "goodsName", required = false) String goodsName,
                             @RequestParam(value = "operator", required = false) String operator,
                             @RequestParam(value = "beginTime", required = false) String beginTime,
                             @RequestParam(value = "endTime", required = false) String endTime)
    {
        Map<String, Object> params = new HashMap<>();
        params.put("docType", docType);
        params.put("category", category);
        params.put("goodsName", goodsName);
        params.put("operator", operator);

        // 保持与 detailList 一致的嵌套 params 结构，复用同一套 Mapper 动态时间过滤条件
        Map<String, Object> dateParams = new HashMap<>();
        dateParams.put("beginTime", beginTime);
        dateParams.put("endTime", endTime);
        params.put("params", dateParams);

        // 导出场景不开启分页，拉取全部匹配明细记录写入 Excel
        List<StockDetailVo> list = stockReportService.selectStockDetailList(params);
        ExcelUtil<StockDetailVo> util = new ExcelUtil<>(StockDetailVo.class);
        util.exportExcel(response, list, "出入库明细报表");
    }

    /**
     * 查询指定年份 1~12 月度出入库统计报表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收可选年份参数 {@code year}，委托 {@link IStockReportService#selectMonthlyReportList(String)} 聚合目标年份各月入库与出库单数、件数及金额，并补齐全年 12 个月（{@code yyyy-01} 至 {@code yyyy-12}）固定行（无数据月份补 0）。</li>
     *   <li>通过 {@link BaseController#success(Object)} 将结果列表包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读年度汇总查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:report:monthly,edu:report:monthly')")}。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code year} 设为 {@code required = false}，为空时 Service 自动取当前自然年。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}。</li>
     *   <li>{@code year} 为空或库中当年无流水时，依然稳定返回包含 12 条零值统计行的列表，保证前端年度报表展示结构完整。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/report.ts#getStockMonthlyReport}（页面 {@code pages/stock/report/monthly.tsx}）及兼容路径 {@code GET /edu/report/monthly}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/report/monthly} → {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyInSummary} / {@code selectMonthlyOutSummary} → 只读查询表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为固定 12 项的 {@code List<StockMonthlyReportVo>}）序列化返回前端渲染月度统计表。</li>
     * </ul>
     *
     * @param year 统计年份字符串（可选，如 {@code "2026"}；为空时服务端默认取当前系统年份）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 携带 1~12 月 {@link StockMonthlyReportVo} 列表
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:report:monthly,edu:report:monthly')")
    @GetMapping("/monthly")
    public AjaxResult monthlyList(@RequestParam(value = "year", required = false) String year)
    {
        List<StockMonthlyReportVo> list = stockReportService.selectMonthlyReportList(year);
        return success(list);
    }

    /**
     * 导出指定年份月度出入库统计报表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link IStockReportService#selectMonthlyReportList(String)} 获取指定年份（为空时默认当年）完整 1~12 月统计数据。</li>
     *   <li>使用 {@link ExcelUtil} 基于 {@link StockMonthlyReportVo} 注解生成 Excel 并写出至 {@link HttpServletResponse}，工作表名为「月度出入库统计报表」。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读导出查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:report:monthly,edu:report:monthly')")}；配合 {@code @Log(title = "月度统计报表", businessType = BusinessType.EXPORT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code year} 设为 {@code required = false}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；Excel 写出异常由全局处理器捕获。</li>
     *   <li>即使目标年份全年无业务发生，导出的 Excel 仍完整包含 12 个月的零值对账行。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台月度报表导出入口或外部客户端调用 {@code POST /stock/report/monthly/export} / {@code POST /edu/report/monthly/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/report/monthly/export} → {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyInSummary} / {@code selectMonthlyOutSummary} → 只读查询表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *   <li>返回流向：方法无返回值，生成的 Excel 文件流通过 {@link HttpServletResponse} 下发给客户端下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于写入 Excel 文件流与下载响应头
     * @param year 统计年份字符串（可选，如 {@code "2026"}；为空时服务端默认取当前系统年份）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:report:monthly,edu:report:monthly')")
    @Log(title = "月度统计报表", businessType = BusinessType.EXPORT)
    @PostMapping("/monthly/export")
    public void exportMonthly(HttpServletResponse response,
                              @RequestParam(value = "year", required = false) String year)
    {
        List<StockMonthlyReportVo> list = stockReportService.selectMonthlyReportList(year);
        ExcelUtil<StockMonthlyReportVo> util = new ExcelUtil<>(StockMonthlyReportVo.class);
        util.exportExcel(response, list, "月度出入库统计报表");
    }
}
