package com.doupi.stock.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import com.doupi.common.annotation.Excel;

/**
 * 月度出入库统计报表视图对象（VO）与 Excel 导出模型
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（报表视图对象与导出模型层）
 * <p>
 * 所属模块：doupi-stock（校园仓储与物资管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>封装仓储模块按自然月度汇总的入库单数、入库件数、入库金额与出库单数、出库件数、出库估算金额六项核心对账指标。</li>
 *     <li>支持后台「月度出入库统计报表」按年份（1~12 月完整补全）展示与一键导出 Excel 文件。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link com.doupi.common.annotation.Excel}：平台自定义导出注解，供 {@code com.doupi.common.utils.poi.ExcelUtil} 反射生成导出 Excel 列头与数据列。</li>
 *     <li>JDK 标准库：{@link java.io.Serializable}（序列化支持）、{@link java.math.BigDecimal}（高精度金额存储）。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于行政后勤、财务及仓储管理员按年检视各月物资采购与领用消耗规模，进行年度预算核对与 Excel 归档导出。</li>
 *     <li>本类各数值字段均自带零值默认初始化（{@code 0L} / {@link BigDecimal#ZERO}），确保某月无任何出入库业务时仍可平稳展示 0 统计行。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController#monthlyList(String)}（接口路径：{@code GET /stock/report/monthly}、{@code GET /edu/report/monthly}）：返回年度 12 个月的 {@code List<StockMonthlyReportVo>}。</li>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController#exportMonthly(jakarta.servlet.http.HttpServletResponse, String)}（接口路径：{@code POST /stock/report/monthly/export}、{@code POST /edu/report/monthly/export}）：通过 {@code ExcelUtil<StockMonthlyReportVo>} 导出年度月报。</li>
 *             <li>{@code com.doupi.stock.service.IStockReportService#selectMonthlyReportList(String)} 及其实现 {@code com.doupi.stock.service.impl.StockReportServiceImpl#selectMonthlyReportList(String)}：遍历 1~12 月创建并装配本 VO 列表。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据来源：
 *         <ul>
 *             <li>本类无主动依赖的服务或 Mapper；字段数据由 {@code StockReportServiceImpl#selectMonthlyReportList} 调用 {@code com.doupi.stock.mapper.StockReportMapper#selectMonthlyInSummary} 与 {@code selectMonthlyOutSummary}，查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item} 后按月归并填充。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
public class StockMonthlyReportVo implements Serializable
{
    /** Java 序列化版本唯一标识，保证对象跨环境序列化一致性 */
    private static final long serialVersionUID = 1L;

    /**
     * 统计月份（格式：{@code yyyy-MM}，例如 {@code 2026-09}）
     * <p>
     * 数据来源：由 {@code StockReportServiceImpl#selectMonthlyReportList(String)} 按指定年份生成 {@code 01}~{@code 12} 月完整序列，并与 {@code StockReportMapper} 聚合结果的 {@code ym}（{@code DATE_FORMAT(in_time/out_time, '%Y-%m')}）对齐匹配。
     */
    @Excel(name = "统计月份")
    private String month;

    /**
     * 当月已生效入库单数量（单位：单）
     * <p>
     * 数据来源：{@code StockReportMapper#selectMonthlyInSummary} 统计表 {@code edu_stock_in}（{@code status='1'} 且 {@code del_flag='0'}）的 {@code COUNT(DISTINCT doc.in_id)}（映射键 {@code inOrders}）。
     * <p>
     * 默认值：{@code 0L}，当月无入库业务时保持 0。
     */
    @Excel(name = "入库单数")
    private Long inOrderCount = 0L;

    /**
     * 当月入库物资总件数
     * <p>
     * 数据来源：{@code StockReportMapper#selectMonthlyInSummary} 汇总表 {@code edu_stock_in_item.quantity}（映射键 {@code inQty}，限定所属入库单 {@code status='1'} 且 {@code del_flag='0'}）。
     * <p>
     * 默认值：{@code 0L}。
     */
    @Excel(name = "入库总件数")
    private Long inQuantity = 0L;

    /**
     * 当月入库总金额（单位：元）
     * <p>
     * 数据来源：{@code StockReportMapper#selectMonthlyInSummary} 汇总表 {@code edu_stock_in_item.amount}（映射键 {@code inAmount}，限定所属入库单 {@code status='1'} 且 {@code del_flag='0'}）。
     * <p>
     * 默认值：{@link BigDecimal#ZERO}。
     */
    @Excel(name = "入库总金额")
    private BigDecimal inAmount = BigDecimal.ZERO;

    /**
     * 当月已生效出库单数量（单位：单）
     * <p>
     * 数据来源：{@code StockReportMapper#selectMonthlyOutSummary} 统计表 {@code edu_stock_out}（{@code status='1'} 且 {@code del_flag='0'}）的 {@code COUNT(DISTINCT doc.out_id)}（映射键 {@code outOrders}）。
     * <p>
     * 默认值：{@code 0L}，当月无出库业务时保持 0。
     */
    @Excel(name = "出库单数")
    private Long outOrderCount = 0L;

    /**
     * 当月出库物资总件数
     * <p>
     * 数据来源：{@code StockReportMapper#selectMonthlyOutSummary} 汇总表 {@code edu_stock_out_item.quantity}（映射键 {@code outQty}，限定所属出库单 {@code status='1'} 且 {@code del_flag='0'}）。
     * <p>
     * 默认值：{@code 0L}。
     */
    @Excel(name = "出库总件数")
    private Long outQuantity = 0L;

    /**
     * 当月出库估算总金额（单位：元）
     * <p>
     * 数据来源：{@code StockReportMapper#selectMonthlyOutSummary} 汇总表 {@code edu_stock_out_item.quantity} 乘以对应物品在 {@code edu_stock_in_item} 按 {@code item_id DESC} 取到的最新入库单价 {@code price}（无入库单价时按 {@code 0} 计，映射键 {@code outAmount}）。
     * <p>
     * 默认值：{@link BigDecimal#ZERO}。
     */
    @Excel(name = "出库总金额")
    private BigDecimal outAmount = BigDecimal.ZERO;

    /**
     * 获取统计月份
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #month} 字符串。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未初始化前为 {@code null}，经 {@code StockReportServiceImpl#selectMonthlyReportList} 装配后固定为 {@code yyyy-MM} 格式；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器（{@code GET /stock/report/monthly}、{@code GET /edu/report/monthly}）及 {@code ExcelUtil} 反射读取（{@code POST /stock/report/monthly/export}、{@code POST /edu/report/monthly/export}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；由 {@code StockReportServiceImpl#selectMonthlyReportList} 生成并匹配 {@code StockReportMapper#selectMonthlyInSummary / selectMonthlyOutSummary} 的 {@code ym} 字段。</li>
     *     <li>返回流向：输出至前端月度报表表格或 Excel「统计月份」列。</li>
     * </ul>
     *
     * @return 统计月份（格式 {@code yyyy-MM}）
     */
    public String getMonth() {
        return month;
    }

    /**
     * 设置统计月份
     * <p>
     * 核心业务逻辑：将格式化后的年月字符串写入 {@link #month} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不做正则格式校验，允许传入 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}（由 {@code StockReportController#monthlyList / exportMonthly} 触发）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作，用于作为与数据库月度聚合键 {@code ym} 匹配的标识。</li>
     *     <li>返回流向：无返回值（{@code void}），保存在当前 VO 实例中。</li>
     * </ul>
     *
     * @param month 统计月份（格式 {@code yyyy-MM}）
     */
    public void setMonth(String month) {
        this.month = month;
    }

    /**
     * 获取当月入库单数量
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #inOrderCount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；默认值为 {@code 0L}，仅当显式传入 {@code null} 时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器与 {@code ExcelUtil} 反射导出（对应 {@code StockReportController#monthlyList / exportMonthly}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：字段值源自 {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyInSummary} → 表 {@code edu_stock_in}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「入库单数」列。</li>
     * </ul>
     *
     * @return 当月入库单数量，默认 {@code 0L}
     */
    public Long getInOrderCount() {
        return inOrderCount;
    }

    /**
     * 设置当月入库单数量
     * <p>
     * 核心业务逻辑：将当月入库单据统计数写入 {@link #inOrderCount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：允许传入 {@code null}（会覆盖默认 {@code 0L}），调用方在读取 Map 时已做空兜底；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyInSummary} → 表 {@code edu_stock_in}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param inOrderCount 当月入库单数量
     */
    public void setInOrderCount(Long inOrderCount) {
        this.inOrderCount = inOrderCount;
    }

    /**
     * 获取当月入库物资总件数
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #inQuantity} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；默认值为 {@code 0L}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器与 {@code ExcelUtil} 反射导出（对应 {@code StockReportController#monthlyList / exportMonthly}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：字段值源自 {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyInSummary} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「入库总件数」列。</li>
     * </ul>
     *
     * @return 当月入库物资总件数，默认 {@code 0L}
     */
    public Long getInQuantity() {
        return inQuantity;
    }

    /**
     * 设置当月入库物资总件数
     * <p>
     * 核心业务逻辑：将当月入库明细数量合计写入 {@link #inQuantity} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyInSummary} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param inQuantity 当月入库物资总件数
     */
    public void setInQuantity(Long inQuantity) {
        this.inQuantity = inQuantity;
    }

    /**
     * 获取当月入库总金额
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #inAmount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；默认值为 {@link BigDecimal#ZERO}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器与 {@code ExcelUtil} 反射导出（对应 {@code StockReportController#monthlyList / exportMonthly}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：字段值源自 {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyInSummary} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「入库总金额」列。</li>
     * </ul>
     *
     * @return 当月入库总金额（单位：元），默认 {@link BigDecimal#ZERO}
     */
    public BigDecimal getInAmount() {
        return inAmount;
    }

    /**
     * 设置当月入库总金额
     * <p>
     * 核心业务逻辑：将当月入库金额合计写入 {@link #inAmount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyInSummary} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param inAmount 当月入库总金额（单位：元）
     */
    public void setInAmount(BigDecimal inAmount) {
        this.inAmount = inAmount;
    }

    /**
     * 获取当月出库单数量
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #outOrderCount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；默认值为 {@code 0L}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器与 {@code ExcelUtil} 反射导出（对应 {@code StockReportController#monthlyList / exportMonthly}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：字段值源自 {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyOutSummary} → 表 {@code edu_stock_out}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「出库单数」列。</li>
     * </ul>
     *
     * @return 当月出库单数量，默认 {@code 0L}
     */
    public Long getOutOrderCount() {
        return outOrderCount;
    }

    /**
     * 设置当月出库单数量
     * <p>
     * 核心业务逻辑：将当月出库单据统计数写入 {@link #outOrderCount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyOutSummary} → 表 {@code edu_stock_out}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param outOrderCount 当月出库单数量
     */
    public void setOutOrderCount(Long outOrderCount) {
        this.outOrderCount = outOrderCount;
    }

    /**
     * 获取当月出库物资总件数
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #outQuantity} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；默认值为 {@code 0L}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器与 {@code ExcelUtil} 反射导出（对应 {@code StockReportController#monthlyList / exportMonthly}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：字段值源自 {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyOutSummary} → 表 {@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「出库总件数」列。</li>
     * </ul>
     *
     * @return 当月出库物资总件数，默认 {@code 0L}
     */
    public Long getOutQuantity() {
        return outQuantity;
    }

    /**
     * 设置当月出库物资总件数
     * <p>
     * 核心业务逻辑：将当月出库明细数量合计写入 {@link #outQuantity} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyOutSummary} → 表 {@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param outQuantity 当月出库物资总件数
     */
    public void setOutQuantity(Long outQuantity) {
        this.outQuantity = outQuantity;
    }

    /**
     * 获取当月出库估算总金额
     * <p>
     * 核心业务逻辑：直接返回当前月报行的 {@link #outAmount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；默认值为 {@link BigDecimal#ZERO}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器与 {@code ExcelUtil} 反射导出（对应 {@code StockReportController#monthlyList / exportMonthly}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：字段值源自 {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyOutSummary} → 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「出库总金额」列。</li>
     * </ul>
     *
     * @return 当月出库估算总金额（单位：元），默认 {@link BigDecimal#ZERO}
     */
    public BigDecimal getOutAmount() {
        return outAmount;
    }

    /**
     * 设置当月出库估算总金额
     * <p>
     * 核心业务逻辑：将当月出库估算金额合计写入 {@link #outAmount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#selectMonthlyReportList(String)}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyOutSummary} → 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param outAmount 当月出库估算总金额（单位：元）
     */
    public void setOutAmount(BigDecimal outAmount) {
        this.outAmount = outAmount;
    }
}
