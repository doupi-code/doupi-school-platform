package com.doupi.stock.mapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.doupi.stock.domain.vo.StockDetailVo;

/**
 * 仓储统计报表 Mapper 接口（分层：Mapper 数据访问层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与教务物资库存管理模块）。<br>
 * 核心职责：承担全校物资出入库聚合统计与明细穿透查询，涵盖月度入/出库总金额、实时库存总货值、低库存预警数、
 * 物品分类库存分布、近一年/年度各月出入库数量与金额趋势，以及入库与出库 {@code UNION ALL} 合并后的出入库明细台账检索。<br>
 * 整体功能定位：作为校园仓储看板、财务月度报表、管理后台明细对账及数字化校园大屏的只读分析型数据访问层，所有统计口径均自动排除作废单据（{@code status = '1'}）与逻辑删除记录（{@code del_flag = '0'}）。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 持久层框架：通过命名空间 {@code com.doupi.stock.mapper.StockReportMapper} 绑定 {@code StockReportMapper.xml} 中的聚合及联表 SQL，并使用 {@link Param} 显式命名查询参数</li>
 *   <li>视图模型：{@link StockDetailVo}（封装出入库合并明细报表行数据）</li>
 *   <li>JDK 基础库：{@link BigDecimal}（高精度金额统计）、{@link List}、{@link Map}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>管理后台仓储首页看板指标卡片、三大标准分类存量环形图及近 12 个月出入库折线趋势图；</li>
 *   <li>数字化校园智能运营大屏（{@code /screen/data}、{@code /screen/stream}）定时拉取/推送全校物资分类存量与月度趋势；</li>
 *   <li>仓储月度汇总报表查询与 Excel 导出；</li>
 *   <li>全校出入库流水明细多条件检索与 Excel 对账单导出。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.stock.service.impl.StockReportServiceImpl}（对接 {@code StockReportController} 暴露的 {@code /stock/report/*} 与 {@code /edu/report/*} 接口，以及 {@code DoupiScreenController} 暴露的 {@code /screen/data}、{@code /screen/stream} 大屏接口）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockReportMapper.xml}</li>
 *       <li>数据库表：涉及 {@code edu_goods}、{@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_supplier}、{@code edu_class} 七张表的只读联查与聚合统计</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public interface StockReportMapper 
{
    /**
     * 统计指定月份的正常入库总金额
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>关联入库主表 {@code edu_stock_in doc} 与明细表 {@code edu_stock_in_item item}（连接条件 {@code doc.in_id = item.in_id}）；</li>
     *   <li>过滤正常且未删除单据（{@code doc.status = '1' AND doc.del_flag = '0'}），并按 {@code DATE_FORMAT(doc.in_time, '%Y-%m') = #{month}} 匹配指定月份；</li>
     *   <li>对明细金额 {@code item.amount} 执行 {@code COALESCE(SUM(item.amount), 0)} 求和。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读聚合查询）。<br>
     * 权限校验：无（看板入口 {@code /stock/report/dashboard} 及大屏 {@code /screen/*} 由安全配置放行或登录态控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code @Param("month")} 绑定预编译参数。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>指定月份无入库记录或所有入库单均已作废/删除时，通过 {@code COALESCE(..., 0)} 返回 {@code 0}（而非 {@code null}）；</li>
     *   <li>{@code month} 格式需严格为 {@code yyyy-MM}（如 {@code "2026-09"}），若传入 {@code null} 或格式不匹配则返回 {@code 0}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.getMonthlyInAmount}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/report/dashboard} / {@code GET /edu/report/dashboard}（{@code StockReportController#getDashboard}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#getMonthlyInAmount}</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#getMonthlyInAmount}</li>
     *       <li>底层查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@link BigDecimal} 给 {@code StockReportServiceImpl#getDashboardData}（空值兜底为 {@code BigDecimal.ZERO} 后写入 {@code StockDashboardVo.monthlyInAmount}）</li>
     * </ul>
     * </p>
     *
     * @param month 统计月份字符串，格式约束为 {@code "yyyy-MM"}（如 {@code "2026-10"}）
     * @return 该月正常入库总金额（元）；无数据时返回 {@code 0}
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public BigDecimal getMonthlyInAmount(@Param("month") String month);

    /**
     * 统计指定月份的正常出库估算总金额（按物品最新入库单价折算）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>关联出库主表 {@code edu_stock_out doc} 与明细表 {@code edu_stock_out_item item}（连接条件 {@code doc.out_id = item.out_id}）；</li>
     *   <li>过滤正常且未删除单据（{@code doc.status = '1' AND doc.del_flag = '0'}），并按 {@code DATE_FORMAT(doc.out_time, '%Y-%m') = #{month}} 匹配月份；</li>
     *   <li>因出库明细表不单独存储成本单价，通过标量子查询读取该物品最近一次入库单价 {@code (SELECT price FROM edu_stock_in_item WHERE goods_id = item.goods_id ORDER BY item_id DESC LIMIT 1)}（无入库记录兜底 {@code 0}），计算 {@code SUM(item.quantity * price)}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读聚合查询）。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code @Param("month")} 绑定参数。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>当月无有效出库记录时通过 {@code COALESCE(..., 0)} 返回 {@code 0}；</li>
     *   <li>若某物品从未入库（无历史进价），其参考单价按 {@code 0} 计入，不抛异常；</li>
     *   <li>注意文印耗材按张扣减出库时，{@code item.quantity} 单位为张而进价可能按包/箱计价，估值口径直接遵循明细数量与最近入库单价相乘。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.getMonthlyOutAmount}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/report/dashboard} / {@code GET /edu/report/dashboard}（{@code StockReportController#getDashboard}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#getMonthlyOutAmount}</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#getMonthlyOutAmount}</li>
     *       <li>底层查询 MySQL 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@link BigDecimal} 给 {@code StockReportServiceImpl#getDashboardData}，写入 {@code StockDashboardVo.monthlyOutAmount}</li>
     * </ul>
     * </p>
     *
     * @param month 统计月份字符串，格式约束为 {@code "yyyy-MM"}
     * @return 该月正常出库折算总金额（元）；无数据时返回 {@code 0}
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public BigDecimal getMonthlyOutAmount(@Param("month") String month);

    /**
     * 统计当前全校在库物品的总货值（按各物品最新入库单价估值）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>扫描未逻辑删除的物品表 {@code edu_goods g}（{@code g.del_flag = '0'}）；</li>
     *   <li>对每件物品取 {@code edu_stock_in_item} 中 {@code item_id} 最大的最近一次入库单价（无进价记录兜底 {@code 0}），按 {@code g.stock_num * price} 累加求和。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读聚合查询）。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无入参。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>无有效物品时通过 {@code COALESCE(..., 0)} 返回 {@code 0}；</li>
     *   <li>只按整包装库存 {@code g.stock_num} 计算，不包含拆零余张 {@code remain_sheets}；历史未入库过的物品按 0 元估值。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.getTotalStockAmount}</li>
     *   <li>下游交互：{@code GET /stock/report/dashboard}（{@code StockReportController#getDashboard}）及 {@code /screen/data}、{@code /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#getTotalStockAmount} → MySQL 表 {@code edu_goods}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link BigDecimal} 给 {@code StockReportServiceImpl#getDashboardData}，写入 {@code StockDashboardVo.totalStockAmount}</li>
     * </ul>
     * </p>
     *
     * @return 当前全校库存总价值（元）；无数据时返回 {@code 0}
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public BigDecimal getTotalStockAmount();

    /**
     * 统计当前低于库存预警下限的物品种类数量
     * <p>
     * 核心 SQL 逻辑：统计 {@code edu_goods} 表中未删除（{@code del_flag = '0'}）且当前库存严格小于预警下限（{@code stock_num < warn_low}）的物品记录总数。
     * </p>
     * <p>
     * 事务控制：无（只读计数查询）。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无入参。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>当库存等于预警值（{@code stock_num == warn_low}）时不触发预警计数；</li>
     *   <li>无预警物品时 {@code COUNT(1)} 返回 {@code 0L}；若 {@code warn_low} 为 {@code NULL}，SQL 比较 {@code stock_num < NULL} 结果为未知，不会计入预警。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.getWarnLowCount}</li>
     *   <li>下游交互：{@code GET /stock/report/dashboard}（{@code StockReportController#getDashboard}）及 {@code /screen/data}、{@code /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#getWarnLowCount} → MySQL 表 {@code edu_goods}</li>
     *   <li>返回流向：返回 {@link Long} 预警计数给 {@code StockReportServiceImpl#getDashboardData}，写入 {@code StockDashboardVo.warnLowCount}</li>
     * </ul>
     * </p>
     *
     * @return 库存不足预警的物品种数（非负整数）
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public Long getWarnLowCount();

    /**
     * 按物品分类分组统计库存数量与物品种数
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>扫描 {@code edu_goods}（{@code del_flag = '0'}），按 {@code category} 分组并升序排列；</li>
     *   <li>通过 {@code CASE category} 将字典编码映射为中文名称（{@code '1'}→教师办公品、{@code '2'}→学生教材、{@code '3'}→文印耗材、其余→其他）；</li>
     *   <li>聚合计算各分类总库存量 {@code stockNum}（{@code COALESCE(SUM(stock_num), 0)}）与物品种类数 {@code goodsCount}（{@code COUNT(goods_id)}）。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读聚合查询）。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无入参。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若数据库中尚无某标准分类（1/2/3）的物品，SQL 结果集不包含该分类行；上游 {@code StockReportServiceImpl#getDashboardData} 会遍历标准分类数组自动补齐 0 值项；</li>
     *   <li>返回 Map 键值包含：{@code category}（分类码）、{@code name}（分类中文名）、{@code stockNum}（总库存）、{@code goodsCount}（品种数）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockReportServiceImpl#getDashboardData()}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.selectCategoryStockSummary}</li>
     *   <li>下游交互：{@code GET /stock/report/dashboard}（{@code StockReportController#getDashboard}）及 {@code /screen/data}、{@code /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#selectCategoryStockSummary} → MySQL 表 {@code edu_goods}</li>
     *   <li>返回流向：返回 {@code List<Map<String, Object>>} 给 {@code StockReportServiceImpl#getDashboardData}，经三大标准分类补齐后写入 {@code StockDashboardVo.categoryStock}</li>
     * </ul>
     * </p>
     *
     * @return 各分类库存汇总 Map 列表（键：{@code category}、{@code name}、{@code stockNum}、{@code goodsCount}）；无数据时返回空列表
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public List<Map<String, Object>> selectCategoryStockSummary();

    /**
     * 按月分组统计自指定起始月份以来的入库单数、入库总量及入库总额
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>关联 {@code edu_stock_in doc} 与 {@code edu_stock_in_item item}，过滤 {@code doc.status = '1' AND doc.del_flag = '0'}；</li>
     *   <li>若 {@code beginMonth} 非空，增加条件 {@code DATE_FORMAT(doc.in_time, '%Y-%m') >= #{beginMonth}} 限制起始月份；</li>
     *   <li>按 {@code DATE_FORMAT(doc.in_time, '%Y-%m')}（别名 {@code ym}）分组并升序排列，统计独立入库单数 {@code inOrders}、入库总数量 {@code inQty} 及入库总金额 {@code inAmount}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读聚合查询）。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code @Param("beginMonth")} 绑定参数。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code beginMonth} 为 {@code null} 或空串时不限制起始月份，汇总全部历史正常入库月份；</li>
     *   <li>无入库发生的历史月份不会出现在 SQL 返回列表中，由上游 {@code StockReportServiceImpl} 补零对齐 12 个月连续时间轴；</li>
     *   <li>注意当查询全年报表（{@code selectMonthlyReportList}）时传入 {@code year + "-01"}，SQL 返回该年起至最新月份数据，Service 按 {@code year-01} 到 {@code year-12} 提取对应年份。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockReportServiceImpl#getDashboardData()}（传入 11 个月前的 {@code yyyy-MM}，构建近 12 个月趋势）</li>
     *       <li>{@code StockReportServiceImpl#selectMonthlyReportList(String)}（传入 {@code year + "-01"}，构建指定年份 1-12 月统计报表）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.selectMonthlyInSummary}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/report/dashboard}（{@code StockReportController#getDashboard}）及 {@code /screen/data}、{@code /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#selectMonthlyInSummary}</li>
     *       <li>{@code GET /stock/report/monthly} / {@code POST /stock/report/monthly/export}（{@code StockReportController}） → {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyInSummary}</li>
     *       <li>底层查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code List<Map<String, Object>>}（键：{@code ym}、{@code inOrders}、{@code inQty}、{@code inAmount}）给 {@code StockReportServiceImpl} 组装趋势图数据或 {@code StockMonthlyReportVo} 列表</li>
     * </ul>
     * </p>
     *
     * @param beginMonth 起始统计月份（可选，格式 {@code "yyyy-MM"}，如 {@code "2026-01"}；为空则查询全部历史月份）
     * @return 按月升序排列的入库汇总 Map 列表（键：{@code ym}、{@code inOrders}、{@code inQty}、{@code inAmount}）
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public List<Map<String, Object>> selectMonthlyInSummary(@Param("beginMonth") String beginMonth);

    /**
     * 按月分组统计自指定起始月份以来的出库单数、出库总量及估算总额
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>关联 {@code edu_stock_out doc} 与 {@code edu_stock_out_item item}，过滤 {@code doc.status = '1' AND doc.del_flag = '0'}；</li>
     *   <li>若 {@code beginMonth} 非空，增加 {@code DATE_FORMAT(doc.out_time, '%Y-%m') >= #{beginMonth}} 过滤；</li>
     *   <li>按 {@code ym} 分组并升序排列，统计独立出库单数 {@code outOrders}、出库总数量 {@code outQty}，并通过标量子查询取各物品最近入库单价估算 {@code outAmount}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读聚合查询）。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code @Param("beginMonth")} 绑定参数。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code beginMonth} 为 {@code null} 或空串时查询全量历史月份；无出库的月份不返回行记录，由 Service 层补 0；</li>
     *   <li>某物品无历史入库单价时，其对应出库金额按 {@code 0} 累加。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockReportServiceImpl#getDashboardData()}（构建近 12 个月出库趋势）</li>
     *       <li>{@code StockReportServiceImpl#selectMonthlyReportList(String)}（构建指定年份 1-12 月出库统计）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.selectMonthlyOutSummary}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/report/dashboard}（{@code StockReportController#getDashboard}）及 {@code /screen/data}、{@code /screen/stream}（{@code DoupiScreenController}） → {@code StockReportServiceImpl#getDashboardData} → {@code StockReportMapper#selectMonthlyOutSummary}</li>
     *       <li>{@code GET /stock/report/monthly} / {@code POST /stock/report/monthly/export}（{@code StockReportController}） → {@code StockReportServiceImpl#selectMonthlyReportList} → {@code StockReportMapper#selectMonthlyOutSummary}</li>
     *       <li>底层查询 MySQL 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code List<Map<String, Object>>}（键：{@code ym}、{@code outOrders}、{@code outQty}、{@code outAmount}）给 {@code StockReportServiceImpl} 组装月度趋势或 {@code StockMonthlyReportVo} 列表</li>
     * </ul>
     * </p>
     *
     * @param beginMonth 起始统计月份（可选，格式 {@code "yyyy-MM"}；为空则查询全部历史月份）
     * @return 按月升序排列的出库汇总 Map 列表（键：{@code ym}、{@code outOrders}、{@code outQty}、{@code outAmount}）
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public List<Map<String, Object>> selectMonthlyOutSummary(@Param("beginMonth") String beginMonth);

    /**
     * 多条件查询出入库合并流水明细报表（入库与出库 UNION ALL 穿透视图，支持 PageHelper 分页）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>上半部分查询正常未删入库明细（{@code edu_stock_in} + {@code edu_stock_in_item} + {@code edu_goods} 左联 {@code edu_supplier}），映射单据大类为 {@code "入库"}、业务类型为采购/调拨/其他入库、往来对象为供应商名称；</li>
     *   <li>下半部分通过 {@code UNION ALL} 查询正常未删出库明细（{@code edu_stock_out} + {@code edu_stock_out_item} + {@code edu_goods}），映射单据大类为 {@code "出库"}、业务类型为教师领用/学生领书/耗材出库，单价与金额取物品最近入库单价估算，往来对象按 {@code out_type} 取领用人或联查 {@code edu_class} 年级班级；</li>
     *   <li>外层子查询 {@code t} 支持按 {@code docType}（精确）、{@code category}（精确）、{@code operator}（模糊）、{@code goodsName}（模糊）以及 {@code params.beginTime} / {@code params.endTime} 闭区间过滤；</li>
     *   <li>最终结果按发生时间 {@code t.docTime DESC} 倒序输出。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读查询）。<br>
     * 权限校验：无（由上游 {@code StockReportController} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，所有过滤键值均为可选。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若入参 {@code params} 为 {@code null}，MyBatis 动态判断 {@code docType != null} 等可能触发空指针/OGNL 异常（上游 Controller 始终构造非空 {@code HashMap} 并嵌套 {@code params} 子 Map）；</li>
     *   <li>{@code params.beginTime} / {@code params.endTime} 直接与 {@code DATETIME} 字段 {@code t.docTime} 比较（若前端仅传 {@code yyyy-MM-dd} 日期字符串作为 {@code endTime}，需留意当天零点之后的时分秒边界）；</li>
     *   <li>无匹配流水时返回空列表 {@code List}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockReportServiceImpl#selectStockDetailList(Map)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockReportMapper.selectStockDetailList}（映射至 {@link StockDetailVo}）</li>
     *   <li>下游交互：{@code GET /stock/report/detail}（{@code /edu/report/detail}）或 {@code POST /stock/report/detail/export}（{@code /edu/report/detail/export}）（{@code StockReportController#detailList/exportDetail}） → {@code StockReportServiceImpl#selectStockDetailList} → {@code StockReportMapper#selectStockDetailList} → MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}</li>
     *   <li>返回流向：返回 {@code List<StockDetailVo>} 给 {@code StockReportServiceImpl}，由 Controller 封装为分页 {@code TableDataInfo} 渲染报表表格或通过 {@code ExcelUtil} 导出为 Excel</li>
     * </ul>
     * </p>
     *
     * @param params 多条件查询参数 Map（非 {@code null}），支持键：{@code docType}（"入库"/"出库"）、{@code category}（"1"/"2"/"3"）、{@code goodsName}、{@code operator} 及嵌套子 Map {@code params}（含 {@code beginTime}、{@code endTime}）
     * @return 出入库明细视图对象集合（按 {@code docTime} 倒序）；无匹配记录时返回空列表
     * @throws org.springframework.dao.DataAccessException 当入参 Map 为 {@code null} 或数据库访问失败时抛出
     */
    public List<StockDetailVo> selectStockDetailList(Map<String, Object> params);
}
