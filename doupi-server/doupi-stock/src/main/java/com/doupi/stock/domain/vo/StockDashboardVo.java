package com.doupi.stock.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 仓储首页仪表板与校园运营大屏统计数据视图对象（VO）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据展示视图对象层）
 * <p>
 * 所属模块：doupi-stock（校园仓储与物资管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>统一封装仓储统计看板所需的三大类核心指标：当月及全库资金汇总（月入库额、月出库额、库存总值）、低库存预警物品数量、近 12 个月出入库趋势以及三大标准物资分类库存分布。</li>
 *     <li>同时服务于后台仓储管理首页看板接口与校园数字化运营数据大屏，屏蔽底层多张入库、出库与商品档案表的分散聚合逻辑。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>JDK 标准库：{@link java.io.Serializable}（支持序列化传输）、{@link java.math.BigDecimal}（金额高精度表示）、{@link java.util.List} 与 {@link java.util.Map}（承载动态趋势桶与分类统计明细）。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于校内后勤/行政人员查看仓储总览看板，以及校园大厅数据大屏定时拉取或 SSE 实时推送仓储资产指标。</li>
 *     <li>本对象为纯只读展示载体，不直接映射单张数据库物理表，所有字段均由 {@code StockReportServiceImpl#getDashboardData()} 聚合并注入初始默认值（{@code BigDecimal.ZERO} / {@code 0L}）。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController#getDashboard()}（接口路径：{@code GET /stock/report/dashboard}、{@code GET /edu/report/dashboard}）：直接作为 {@code AjaxResult.data} 返回给仓储首页前端。</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController#buildScreenDataMap()}（服务于 {@code GET /screen/data} 与 {@code GET /screen/stream}）：读取 {@code categoryStock}、{@code monthlyTrends}、{@code totalStockAmount}、{@code monthlyInAmount}、{@code monthlyOutAmount} 组装大屏 {@code stock} 板块与 {@code summary} KPI。</li>
 *             <li>{@code com.doupi.stock.service.IStockReportService#getDashboardData()} 及其实现 {@code com.doupi.stock.service.impl.StockReportServiceImpl#getDashboardData()}：创建并装配本 VO 实例。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据来源：
 *         <ul>
 *             <li>本类无主动依赖的服务或 Mapper；字段数据由 {@code StockReportServiceImpl#getDashboardData()} 调用 {@code com.doupi.stock.mapper.StockReportMapper} 查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods} 聚合填充。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
public class StockDashboardVo implements Serializable
{
    /** Java 序列化版本唯一标识，确保分布式缓存或跨端序列化兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 本月入库总金额（单位：元）
     * <p>
     * 数据来源：{@code StockReportMapper#getMonthlyInAmount} 聚合表 {@code edu_stock_in}（限定 {@code status='1'} 已生效且 {@code del_flag='0'} 未删除，按 {@code DATE_FORMAT(in_time, '%Y-%m')} 匹配当前自然月）关联 {@code edu_stock_in_item.amount} 求和。
     * <p>
     * 默认值：{@link BigDecimal#ZERO}，防止无入库单据时出现空指针或前端金额展示异常。
     */
    private BigDecimal monthlyInAmount = BigDecimal.ZERO;

    /**
     * 本月出库估算总金额（单位：元）
     * <p>
     * 数据来源：{@code StockReportMapper#getMonthlyOutAmount} 聚合表 {@code edu_stock_out}（限定 {@code status='1'} 且 {@code del_flag='0'}，按 {@code DATE_FORMAT(out_time, '%Y-%m')} 匹配当前自然月）关联 {@code edu_stock_out_item.quantity}，并按 {@code goods_id} 取 {@code edu_stock_in_item} 中按 {@code item_id DESC} 排序的最新一次入库单价 {@code price} 折算金额（无入库单价记录时按 {@code 0} 计算）。
     * <p>
     * 默认值：{@link BigDecimal#ZERO}。
     */
    private BigDecimal monthlyOutAmount = BigDecimal.ZERO;

    /**
     * 当前全库物资库存估算总金额（单位：元）
     * <p>
     * 数据来源：{@code StockReportMapper#getTotalStockAmount} 扫描 {@code edu_goods}（{@code del_flag='0'}）中各物品当前库存 {@code stock_num}，乘以该物品在 {@code edu_stock_in_item} 中的最新入库单价 {@code price} 汇总求和（无入库记录时单价按 {@code 0} 计）。
     * <p>
     * 默认值：{@link BigDecimal#ZERO}。
     */
    private BigDecimal totalStockAmount = BigDecimal.ZERO;

    /**
     * 库存预警物品种类数（单位：种）
     * <p>
     * 数据来源：{@code StockReportMapper#getWarnLowCount} 统计 {@code edu_goods} 表中 {@code del_flag='0' AND stock_num < warn_low} 的物资档案条数。
     * <p>
     * 默认值：{@code 0L}（注：{@code DoupiScreenController} 大屏列表明细另按 {@code stockNum <= warnLow && warnLow > 0} 过滤，二者边界阈值含义略有差异）。
     */
    private Long warnLowCount = 0L;

    /**
     * 近 12 个月出入库趋势统计集合（按年月升序排列，固定包含 12 个连续月份桶）
     * <p>
     * 数据来源：由 {@code StockReportServiceImpl#getDashboardData()} 基于 {@code StockReportMapper#selectMonthlyInSummary}（表 {@code edu_stock_in}、{@code edu_stock_in_item}）与 {@code selectMonthlyOutSummary}（表 {@code edu_stock_out}、{@code edu_stock_out_item}）按月归并，缺失月份自动补零以保证图表 X 轴连续。
     * <p>
     * 元素数据结构（{@code Map<String, Object>} 固定键）：
     * <ul>
     *     <li>{@code month}（{@code String}）：统计月份，格式 {@code yyyy-MM}。</li>
     *     <li>{@code inAmount}（{@code BigDecimal}）：当月入库金额，无数据时兜底 {@link BigDecimal#ZERO}。</li>
     *     <li>{@code inQty}（{@code Number}）：当月入库总件数，无数据时兜底 {@code 0}。</li>
     *     <li>{@code outAmount}（{@code BigDecimal}）：当月出库估算金额，无数据时兜底 {@link BigDecimal#ZERO}。</li>
     *     <li>{@code outQty}（{@code Number}）：当月出库总件数，无数据时兜底 {@code 0}。</li>
     * </ul>
     */
    private List<Map<String, Object>> monthlyTrends;

    /**
     * 物资分类库存统计集合
     * <p>
     * 数据来源：由 {@code StockReportServiceImpl#getDashboardData()} 调用 {@code StockReportMapper#selectCategoryStockSummary}（统计 {@code edu_goods} 表 {@code del_flag='0'} 按 {@code category} 分组），并对三大标准分类补零后输出。
     * <p>
     * 元素数据结构（{@code Map<String, Object>} 键）与字典说明：
     * <ul>
     *     <li>{@code category}（{@code String}）：分类编码字典值（{@code "1"}=教师办公品，{@code "2"}=学生教材，{@code "3"}=文印耗材；SQL 层对其他编码映射为 {@code "其他"}）。</li>
     *     <li>{@code name}（{@code String}）：分类中文名称。</li>
     *     <li>{@code stockNum}（{@code Long}/{@code BigDecimal}）：该分类下物资当前库存总量（对应 {@code edu_goods.stock_num} 求和），缺失分类兜底 {@code 0L}。</li>
     *     <li>{@code goodsCount}（{@code Long}）：该分类下物资种类数（{@code COUNT(goods_id)}），缺失分类兜底 {@code 0L}。</li>
     * </ul>
     */
    private List<Map<String, Object>> categoryStock;

    /**
     * 获取本月入库总金额
     * <p>
     * 核心业务逻辑：直接读取并返还内存中已装配的 {@link #monthlyInAmount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解（{@code @PreAuthorize}/{@code @Anonymous}）、无参数校验。
     * <p>
     * 边界与异常说明：无入参；不抛出异常；正常初始化时默认返回 {@link BigDecimal#ZERO}，仅当显式调用 {@link #setMonthlyInAmount(BigDecimal)} 传入 {@code null} 时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController#buildScreenDataMap()}（读取并填入大屏 {@code summary.monthlyInAmount}）、Jackson JSON 序列化器（响应 {@code GET /stock/report/dashboard} 或 {@code GET /edu/report/dashboard}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；字段值由 {@code StockReportServiceImpl#getDashboardData()} → {@code StockReportMapper#getMonthlyInAmount} → 表 {@code edu_stock_in}、{@code edu_stock_in_item} 聚合写入。</li>
     *     <li>返回流向：返回至 {@code DoupiScreenController} 组装大屏 KPI，或经 Spring MVC 序列化为 JSON 返回前端看板。</li>
     * </ul>
     *
     * @return 本月入库总金额（单位：元），默认 {@link BigDecimal#ZERO}
     */
    public BigDecimal getMonthlyInAmount() {
        return monthlyInAmount;
    }

    /**
     * 设置本月入库总金额
     * <p>
     * 核心业务逻辑：将计算得到的本月入库总金额写入 {@link #monthlyInAmount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不做非负或空值拦截，若传入 {@code null} 会覆盖默认 {@link BigDecimal#ZERO}，调用方需预先做空值兜底；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}（由 {@code GET /stock/report/dashboard}、{@code GET /edu/report/dashboard}、{@code GET /screen/data}、{@code GET /screen/stream} 触发）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#getMonthlyInAmount} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），结果保存在当前 VO 实例中供后续读取或序列化。</li>
     * </ul>
     *
     * @param monthlyInAmount 本月入库总金额（单位：元），建议由调用方保证非 {@code null}
     */
    public void setMonthlyInAmount(BigDecimal monthlyInAmount) {
        this.monthlyInAmount = monthlyInAmount;
    }

    /**
     * 获取本月出库估算总金额
     * <p>
     * 核心业务逻辑：直接读取并返还内存中已装配的 {@link #monthlyOutAmount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；不抛出异常；默认返回 {@link BigDecimal#ZERO}，若此前显式置 {@code null} 则返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController#buildScreenDataMap()}（读取并填入 {@code summary.monthlyOutAmount}）、Jackson JSON 序列化器（响应 {@code GET /stock/report/dashboard} 或 {@code GET /edu/report/dashboard}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；字段值由 {@code StockReportServiceImpl#getDashboardData()} → {@code StockReportMapper#getMonthlyOutAmount} → 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item} 聚合写入。</li>
     *     <li>返回流向：传递至大屏 {@code summary} 节点或管理后台仪表盘 JSON 响应。</li>
     * </ul>
     *
     * @return 本月出库估算总金额（单位：元），默认 {@link BigDecimal#ZERO}
     */
    public BigDecimal getMonthlyOutAmount() {
        return monthlyOutAmount;
    }

    /**
     * 设置本月出库估算总金额
     * <p>
     * 核心业务逻辑：将计算得到的本月出库估算总金额写入 {@link #monthlyOutAmount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：允许传入 {@code null}（会覆盖默认值），调用方在装配前已完成空兜底；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#getMonthlyOutAmount} → 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），持久化于当前 VO 实例状态中。</li>
     * </ul>
     *
     * @param monthlyOutAmount 本月出库估算总金额（单位：元），建议非 {@code null}
     */
    public void setMonthlyOutAmount(BigDecimal monthlyOutAmount) {
        this.monthlyOutAmount = monthlyOutAmount;
    }

    /**
     * 获取当前全库物资库存估算总金额
     * <p>
     * 核心业务逻辑：直接读取并返还内存中已装配的 {@link #totalStockAmount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；不抛出异常；默认返回 {@link BigDecimal#ZERO}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController#buildScreenDataMap()}（读取并填入 {@code summary.totalStockAmount}）、Jackson JSON 序列化器（响应 {@code GET /stock/report/dashboard} 或 {@code GET /edu/report/dashboard}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；字段值由 {@code StockReportServiceImpl#getDashboardData()} → {@code StockReportMapper#getTotalStockAmount} → 表 {@code edu_goods}、{@code edu_stock_in_item} 聚合写入。</li>
     *     <li>返回流向：返回至大屏汇总卡片或前端仪表盘资产总值卡片。</li>
     * </ul>
     *
     * @return 当前全库物资库存估算总金额（单位：元），默认 {@link BigDecimal#ZERO}
     */
    public BigDecimal getTotalStockAmount() {
        return totalStockAmount;
    }

    /**
     * 设置当前全库物资库存估算总金额
     * <p>
     * 核心业务逻辑：将当前库存总金额写入 {@link #totalStockAmount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不做参数校验，传入 {@code null} 将覆盖默认零值；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#getTotalStockAmount} → 表 {@code edu_goods}、{@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前 VO 实例属性。</li>
     * </ul>
     *
     * @param totalStockAmount 当前全库物资库存估算总金额（单位：元）
     */
    public void setTotalStockAmount(BigDecimal totalStockAmount) {
        this.totalStockAmount = totalStockAmount;
    }

    /**
     * 获取库存低于预警下限的物品数量
     * <p>
     * 核心业务逻辑：直接读取并返还内存中已装配的 {@link #warnLowCount} 字段值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；不抛出异常；默认返回 {@code 0L}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器（响应 {@code StockReportController#getDashboard()} 对应的 {@code GET /stock/report/dashboard}、{@code GET /edu/report/dashboard}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；字段值由 {@code StockReportServiceImpl#getDashboardData()} → {@code StockReportMapper#getWarnLowCount} → 表 {@code edu_goods} 查询写入。</li>
     *     <li>返回流向：序列化至后台仓储首页看板的库存预警指标卡片。</li>
     * </ul>
     *
     * @return 低库存预警物品种类数量，默认 {@code 0L}
     */
    public Long getWarnLowCount() {
        return warnLowCount;
    }

    /**
     * 设置库存低于预警下限的物品数量
     * <p>
     * 核心业务逻辑：将统计得到的低库存预警物品数量写入 {@link #warnLowCount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不校验正负或空值，调用方需在空值时兜底为 {@code 0L}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#getWarnLowCount} → 表 {@code edu_goods}。</li>
     *     <li>返回流向：无返回值（{@code void}），供后续视图序列化读取。</li>
     * </ul>
     *
     * @param warnLowCount 低库存预警物品种类数量
     */
    public void setWarnLowCount(Long warnLowCount) {
        this.warnLowCount = warnLowCount;
    }

    /**
     * 获取近 12 个月出入库趋势统计列表
     * <p>
     * 核心业务逻辑：直接读取并返还内存中已装配的 {@link #monthlyTrends} 集合引用。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：未赋值前默认值为 {@code null}，由 {@code StockReportServiceImpl#getDashboardData()} 装配为长度固定 12 的 {@code ArrayList}；返回原集合引用，调用方不应直接修改内部元素；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController#buildScreenDataMap()}（读取并填入大屏 {@code stock.monthlyTrends}）、Jackson JSON 序列化器（响应 {@code GET /stock/report/dashboard} 或 {@code GET /edu/report/dashboard}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；字段值由 {@code StockReportServiceImpl#getDashboardData()} → {@code StockReportMapper#selectMonthlyInSummary / selectMonthlyOutSummary} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item} 聚合写入。</li>
     *     <li>返回流向：传递至大屏及仓储后台前端，驱动近 12 个月出入库金额与数量折线/柱状图渲染。</li>
     * </ul>
     *
     * @return 近 12 个月出入库趋势列表（每项含 {@code month}、{@code inAmount}、{@code inQty}、{@code outAmount}、{@code outQty}），未初始化时可能为 {@code null}
     */
    public List<Map<String, Object>> getMonthlyTrends() {
        return monthlyTrends;
    }

    /**
     * 设置近 12 个月出入库趋势统计列表
     * <p>
     * 核心业务逻辑：将按月补齐后的近 12 个月出入库趋势集合赋值至 {@link #monthlyTrends}。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接保存集合引用，允许传入空集合或 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectMonthlyInSummary / selectMonthlyOutSummary} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），保存在 VO 实例中供前端序列化或大屏聚合消费。</li>
     * </ul>
     *
     * @param monthlyTrends 近 12 个月出入库趋势统计列表
     */
    public void setMonthlyTrends(List<Map<String, Object>> monthlyTrends) {
        this.monthlyTrends = monthlyTrends;
    }

    /**
     * 获取物资分类库存统计列表
     * <p>
     * 核心业务逻辑：直接读取并返还内存中已装配的 {@link #categoryStock} 集合引用。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：未赋值前默认值为 {@code null}，经 {@code StockReportServiceImpl#getDashboardData()} 装配后固定包含三大标准分类（教师办公品、学生教材、文印耗材）；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController#buildScreenDataMap()}（读取并填入大屏 {@code stock.categoryStock}）、Jackson JSON 序列化器（响应 {@code GET /stock/report/dashboard} 或 {@code GET /edu/report/dashboard}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接数据库操作；字段值由 {@code StockReportServiceImpl#getDashboardData()} → {@code StockReportMapper#selectCategoryStockSummary} → 表 {@code edu_goods} 查询写入。</li>
     *     <li>返回流向：传递至大屏及仓储后台前端，用于渲染物资分类库存占比饼图/柱状图。</li>
     * </ul>
     *
     * @return 物资分类库存统计列表（每项含 {@code category}、{@code name}、{@code stockNum}、{@code goodsCount}），未初始化时可能为 {@code null}
     */
    public List<Map<String, Object>> getCategoryStock() {
        return categoryStock;
    }

    /**
     * 设置物资分类库存统计列表
     * <p>
     * 核心业务逻辑：将按标准分类补全后的物资库存统计集合赋值至 {@link #categoryStock}。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接保存传入集合引用，允许为空列表或 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：数据源自 {@code StockReportMapper#selectCategoryStockSummary} → 表 {@code edu_goods}。</li>
     *     <li>返回流向：无返回值（{@code void}），保存在 VO 实例中供上层控制器及大屏读取。</li>
     * </ul>
     *
     * @param categoryStock 物资分类库存统计列表
     */
    public void setCategoryStock(List<Map<String, Object>> categoryStock) {
        this.categoryStock = categoryStock;
    }
}
