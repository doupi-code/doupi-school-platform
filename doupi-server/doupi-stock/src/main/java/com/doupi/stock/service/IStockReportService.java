package com.doupi.stock.service;

import java.util.List;
import java.util.Map;
import com.doupi.stock.domain.vo.StockDashboardVo;
import com.doupi.stock.domain.vo.StockMonthlyReportVo;
import com.doupi.stock.domain.vo.StockDetailVo;

/**
 * 统计报表 Service 接口
 * <p>
 * 所属分层：Service（业务逻辑接口层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与物资管理模块）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *     <li>提供仓储管理域核心只读统计与分析报表能力，涵盖首页仪表盘聚合指标、出入库全量流水明细查询以及按年补齐 12 个月的月度出入库汇总报表。</li>
 *     <li>屏蔽底层跨表（入库主子表、出库主子表、物资档案表、供应商表、班级表）的复杂 SQL 聚合、最近入库单价折算及空月/空分类补零逻辑，向上输出标准化视图对象（VO）。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *     <li>展示视图对象（VO）：{@link StockDashboardVo}、{@link StockDetailVo}、{@link StockMonthlyReportVo}。</li>
 *     <li>JDK 标准集合：{@link java.util.List}、{@link java.util.Map}。</li>
 *     <li>实现层核心依赖（参见 {@code StockReportServiceImpl}）：{@code StockReportMapper}、{@code java.time.LocalDate}、{@code java.time.format.DateTimeFormatter}、{@code java.math.BigDecimal}、{@code StringUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>服务于后台「仓储管理首页看板」、「出入库明细报表」（分页检索与 Excel 导出）及「月度统计报表」（年度按月对账与 Excel 导出）。</li>
 *     <li>同时为校园数字化运营数据大屏提供仓储板块的核心指标、分类库存结构及近 12 个月资金/数量变化趋势。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController}（路由前缀 {@code /stock/report}、{@code /edu/report}）：承接看板拉取、明细分页/导出及月度报表查询/导出接口。</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（大屏接口 {@code GET /screen/data}、{@code GET /screen/stream}）：调用 {@link #getDashboardData()} 组装大屏仓储指标与总体汇总卡片。</li>
 *         </ul>
 *     </li>
 *     <li>下游实现与依赖：
 *         <ul>
 *             <li>默认实现类：{@code com.doupi.stock.service.impl.StockReportServiceImpl}。</li>
 *             <li>持久层 Mapper：{@code com.doupi.stock.mapper.StockReportMapper}（{@code StockReportMapper.xml}）。</li>
 *             <li>底层关联数据库表：{@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
public interface IStockReportService 
{
    // ==================== 一、首页与大屏看板聚合接口 ====================

    /**
     * 获取首页仪表盘与大屏仓储统计数据
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockReportServiceImpl#getDashboardData}）：
     * <ol>
     *     <li>以当前自然月（{@code yyyy-MM}）为口径，查询本月入库总金额、本月出库估算金额（按物品最新入库单价折算）、当前全库库存总金额及低库存预警物品数量（{@code stock_num < warn_low}），空值均兜底为 {@code 0}。</li>
     *     <li>查询 {@code edu_goods} 分类库存汇总，并按三大标准分类（{@code "1"}=教师办公品、{@code "2"}=学生教材、{@code "3"}=文印耗材）对齐补零，确保缺失分类仍返回 {@code stockNum=0L}、{@code goodsCount=0L}。</li>
     *     <li>以当前月回溯 11 个月为起点（共连续 12 个自然月），分别查询月度入库与出库汇总列表，按 {@code yyyy-MM} 归并填充缺失月份为 {@code 0}，组装 {@code monthlyTrends} 趋势列表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读统计聚合。</li>
     *     <li>权限：Controller 接口 {@code GET /stock/report/dashboard}（及 {@code /edu/report/dashboard}）与大屏 {@code /screen/**} 均未添加 {@code @PreAuthorize}，登录后台用户及大屏公开访问均可读取。</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>任一 SQL 聚合结果为 {@code null} 时，均由实现层显式兜底为 {@code BigDecimal.ZERO} 或 {@code 0L}，不会向前端返回空指标字段。</li>
     *     <li>依赖服务器当前系统日期（{@code LocalDate.now()}）计算月份窗口；不主动捕获数据库异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportController#getDashboard()}（{@code GET /stock/report/dashboard}、{@code GET /edu/report/dashboard}）、{@code DoupiScreenController#buildScreenDataMap()}（服务 {@code GET /screen/data} 与 {@code GET /screen/stream}）。</li>
     *     <li>内部依赖：实现类使用 {@code LocalDate}、{@code DateTimeFormatter("yyyy-MM")} 及内存 Map 归并补零逻辑。</li>
     *     <li>下游交互：{@code StockReportMapper} 依次调用 {@code getMonthlyInAmount}、{@code getMonthlyOutAmount}、{@code getTotalStockAmount}、{@code getWarnLowCount}、{@code selectCategoryStockSummary}、{@code selectMonthlyInSummary}、{@code selectMonthlyOutSummary} → 数据库表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}。</li>
     *     <li>返回流向：返回 {@link StockDashboardVo}，供后台仓储首页直接渲染，或由大屏控制器读取其分类存量、近 12 个月趋势与金额指标组装全景 JSON。</li>
     * </ul>
     *
     * @return 首页仪表盘统计视图对象 {@link StockDashboardVo}（非 {@code null}，内含 4 项核心 KPI、3 项标准分类存量及 12 个月趋势序列）
     */
    public StockDashboardVo getDashboardData();

    // ==================== 二、明细与月度对账报表接口 ====================

    /**
     * 查询出入库明细报表（入库与出库流水合并检索）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockReportServiceImpl#selectStockDetailList} 与 {@code StockReportMapper.xml}）：
     * <ol>
     *     <li>透传过滤参数 {@code params} 至 {@code StockReportMapper.selectStockDetailList}。</li>
     *     <li>SQL 层将有效入库明细（{@code status='1' AND del_flag='0'}，联查供应商）与有效出库明细（{@code status='1' AND del_flag='0'}，按最新入库单价折算金额，学生领书联查班级）通过 {@code UNION ALL} 合并。</li>
     *     <li>在外层依据 {@code docType}、{@code category}、{@code operator}、{@code goodsName} 及 {@code params.beginTime}/{@code params.endTime} 执行动态筛选，并按 {@code docTime DESC} 降序返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读查询。</li>
     *     <li>权限：Controller 分页列表接口与导出接口均标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:report:detail,edu:report:detail')")}，导出接口另标注 {@code @Log(BusinessType.EXPORT)}。</li>
     *     <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，所有过滤参数在 Controller 层均为可选参数。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>入参 {@code params} 可为 {@code null} 或空 Map，XML 中对 {@code params != null and params.beginTime != null} 已做判空保护；若传 {@code null}，MyBatis 不会进入嵌套时间条件。</li>
     *     <li>当经由 {@code StockReportController#detailList} 调用时前置了 {@code startPage()}，受 PageHelper 分页拦截；经由 {@code exportDetail} 调用时返回全量匹配流水。</li>
     *     <li>无匹配记录时返回空列表；数据库异常交由全局异常处理器处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportController#detailList(...)}（{@code GET /stock/report/detail}、{@code GET /edu/report/detail}）与 {@code StockReportController#exportDetail(...)}（{@code POST /stock/report/detail/export}、{@code POST /edu/report/detail/export}）。</li>
     *     <li>内部依赖：无额外业务加工，直接委托 Mapper 执行联合查询。</li>
     *     <li>下游交互：{@code StockReportMapper#selectStockDetailList} → 数据库表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
     *     <li>返回流向：在 Controller 中分页组装为 {@code TableDataInfo} 返回前端表格，或交由 {@code ExcelUtil<StockDetailVo>} 导出为 Excel 文件。</li>
     * </ul>
     *
     * @param params 查询条件参数 Map（常用键：{@code docType}（{@code "入库"}/{@code "出库"}）、{@code category}、{@code goodsName}、{@code operator}，以及嵌套时间区间 Map {@code params.beginTime}/{@code params.endTime}）
     * @return 按发生时间倒序排列的出入库明细视图列表 {@code List<StockDetailVo>}
     */
    public List<StockDetailVo> selectStockDetailList(Map<String, Object> params);

    /**
     * 查询指定年份的月度出入库统计报表（固定返回 1~12 月完整序列）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockReportServiceImpl#selectMonthlyReportList}）：
     * <ol>
     *     <li>若入参 {@code year} 为空或空字符串，则自动取当前系统年份（{@code LocalDate.now().getYear()}）作为默认统计年份。</li>
     *     <li>构造起始年月 {@code beginMonth = year + "-01"}，分别调用 {@code selectMonthlyInSummary} 与 {@code selectMonthlyOutSummary} 获取对应起始月起的月度入库与出库聚合结果，并按 {@code ym} 转存为 Map。</li>
     *     <li>遍历自然月 {@code 1..12} 拼接 {@code yyyy-MM}，构建 12 个 {@link StockMonthlyReportVo} 对象，匹配注入入库单数/件数/金额与出库单数/件数/估算金额（无业务的月份保持默认 0 值）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读统计。</li>
     *     <li>权限：Controller 查询与导出接口均标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:report:monthly,edu:report:monthly')")}，导出接口另标注 {@code @Log(BusinessType.EXPORT)}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，{@code year} 参数在 Controller 中 {@code required = false}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>{@code year} 为 {@code null} 或 {@code ""} 时安全兜底为当年，不会抛空指针异常；若传入非 4 位数字字符串，会导致构造的 {@code monthStr} 无法命中 SQL 的 {@code %Y-%m} 结果从而全部返回 0 值行。</li>
     *     <li>若数据库某字段为非数字格式（正常聚合不会发生），{@code new BigDecimal(...)} 或强转 {@code Number} 可能触发运行时异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportController#monthlyList(String)}（{@code GET /stock/report/monthly}、{@code GET /edu/report/monthly}）与 {@code StockReportController#exportMonthly(HttpServletResponse, String)}（{@code POST /stock/report/monthly/export}、{@code POST /edu/report/monthly/export}）。</li>
     *     <li>内部依赖：实现类调用 {@code StringUtils#isEmpty}、{@code LocalDate#now} 及 {@code String#format} 按 12 个月归并装配 VO。</li>
     *     <li>下游交互：{@code StockReportMapper#selectMonthlyInSummary / selectMonthlyOutSummary} → 数据库表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *     <li>返回流向：返回固定长度为 12 的 {@code List<StockMonthlyReportVo>}，由 Controller 封装为 {@code AjaxResult} 返回前端月报页或交由 {@code ExcelUtil} 导出。</li>
     * </ul>
     *
     * @param year 统计年份（4 位年份字符串，如 {@code "2026"}；为空时默认统计当前自然年）
     * @return 指定年份 1 至 12 月的月度统计报表列表 {@code List<StockMonthlyReportVo>}（恒含 12 条按月升序的记录）
     */
    public List<StockMonthlyReportVo> selectMonthlyReportList(String year);
}
