package com.doupi.stock.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.utils.StringUtils;
import com.doupi.stock.domain.vo.StockDashboardVo;
import com.doupi.stock.domain.vo.StockMonthlyReportVo;
import com.doupi.stock.domain.vo.StockDetailVo;
import com.doupi.stock.mapper.StockReportMapper;
import com.doupi.stock.service.IStockReportService;

/**
 * 统计报表 Service 业务层实现类
 *
 * <p><b>所属分层：</b>ServiceImpl（业务逻辑实现层，所属模块：{@code doupi-stock}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b></p>
 * <ul>
 *     <li>实现 {@link IStockReportService} 接口，负责仓储模块的多维度统计分析、实时看板汇总与业务明细流水查询；</li>
 *     <li>对底层 SQL 分组统计结果执行“缺失维度补零”处理：确保首页分类分布固定呈现三大标准分类（教师办公品、学生教材、文印耗材），近 12 个月趋势及年度月报固定输出连续月份桶，避免前端图表或表格断档；</li>
 *     <li>承接管理端出入库明细台账查询及年度月度对账报表生成。</li>
 * </ul>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *     <li>Spring Framework：{@link Service}、{@link Autowired}；</li>
 *     <li>持久层 Mapper：{@link StockReportMapper}；</li>
 *     <li>工具与基础库：{@link StringUtils}、{@link BigDecimal}、{@link LocalDate}、{@link DateTimeFormatter}；</li>
 *     <li>视图对象：{@link StockDashboardVo}、{@link StockDetailVo}、{@link StockMonthlyReportVo}。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b></p>
 * <ul>
 *     <li>支撑学校后勤/教务管理员在管理后台查看仓储首页看板、查询并导出出入库明细流水和年度月度对账单；</li>
 *     <li>同时向校园运营数据大屏（{@code DoupiScreenController}）实时供给全库库存总值、月度出入库额、分类库存占比与近一年趋势数据。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方：</b>
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController}（接口前缀 {@code /stock/report}、{@code /edu/report}：{@code getDashboard}、{@code detailList}、{@code exportDetail}、{@code monthlyList}、{@code exportMonthly}）；</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（接口 {@code GET /screen/data}、{@code GET /screen/stream} 中的 {@code buildScreenDataMap} 调用 {@code getDashboardData}）。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与数据交互：</b>
 *         <ul>
 *             <li>{@link StockReportMapper}（对应 {@code StockReportMapper.xml}）：只读聚合查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
@Service
public class StockReportServiceImpl implements IStockReportService 
{
    /** 仓储统计报表持久层 Mapper，负责执行看板指标、分类汇总、月度趋势及出入库流水联合查询 */
    @Autowired
    private StockReportMapper stockReportMapper;

    /** 年月格式化器（格式 {@code yyyy-MM}，用于构造当月条件、近 12 个月起始月份及趋势时间桶键值匹配） */
    private static final DateTimeFormatter YM_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");

    /**
     * 获取首页数据看板与校园大屏所需仓储统计数据
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li><b>核心指标卡片聚合：</b>按当前自然月（{@code yyyy-MM}）分别查询本月入库总金额、本月出库估算金额（按最新入库单价折算）、当前全库库存总值及低库存预警物品数量（{@code stock_num < warn_low}），对 {@code null} 返回值统一兜底为 {@code BigDecimal.ZERO} 或 {@code 0L}；</li>
     *     <li><b>物资分类库存分布补齐：</b>查询按 {@code category} 分组的库存汇总并转为索引 Map；按固定三大标准分类（{@code 1}-教师办公品、{@code 2}-学生教材、{@code 3}-文印耗材）顺序装配结果，缺失分类自动补零（{@code stockNum=0L, goodsCount=0L}）；</li>
     *     <li><b>近 12 个月连续趋势构建：</b>以 {@code 当前月减 11 个月} 为起点（{@code beginMonth}）分别查询月度入库与出库汇总，映射为按 {@code ym} 索引的 Map；随后从 {@code startMonthDate} 起按月递增循环 12 次，生成连续 12 个 {@code yyyy-MM} 月份桶，填入入库/出库金额与件数（无数据月份补 {@code BigDecimal.ZERO} 与 {@code 0}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}（多条只读统计查询）；无方法级权限或参数校验注解（Controller 层 {@code getDashboard} 未加 {@code @PreAuthorize}，大屏接口按自身配置控制）。</p>
     *
     * <p><b>入参说明：</b>无入参，统计基准月份由服务端系统当前日期 {@link LocalDate#now()} 动态计算。</p>
     *
     * <p><b>返回值说明：</b>返回完整装配后的 {@link StockDashboardVo} 对象，包含 {@code monthlyInAmount}、{@code monthlyOutAmount}、{@code totalStockAmount}、{@code warnLowCount}、{@code categoryStock}（固定 3 项标准分类）和 {@code monthlyTrends}（固定 12 个连续月份桶）。</p>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *     <li>不主动抛出业务异常；</li>
     *     <li>数据库返回空集合或聚合值为 {@code null} 时均安全兜底为零值，确保前端卡片与 ECharts 趋势图/饼图不会因缺月或无记录报错；</li>
     *     <li>注意：标准分类之外的其他分类编码（如未在 {@code standardCats} 中列出的分类）在步骤 2 中不会加入 {@code completeCatList}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockReportController#getDashboard()}（{@code GET /stock/report/dashboard}、{@code GET /edu/report/dashboard}）、{@code DoupiScreenController#buildScreenDataMap()}（{@code GET /screen/data}、{@code GET /screen/stream}）。</li>
     *     <li><b>内部依赖：</b>{@link #YM_FORMATTER}、{@link LocalDate#now()}。</li>
     *     <li><b>下游交互：</b>{@code StockReportMapper#getMonthlyInAmount} / {@code getMonthlyOutAmount} / {@code getTotalStockAmount} / {@code getWarnLowCount} / {@code selectCategoryStockSummary} / {@code selectMonthlyInSummary} / {@code selectMonthlyOutSummary} → 只读查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}。</li>
     *     <li><b>返回流向：</b>返回 {@link StockDashboardVo} 给 {@code StockReportController} 包装为 {@code AjaxResult} 响应管理端首页，或返回给 {@code DoupiScreenController} 装配校园大屏数据面板与 SSE 推送载荷。</li>
     * </ul>
     *
     * @return 仓储首页数据看板视图对象
     */
    @Override
    public StockDashboardVo getDashboardData() 
    {
        StockDashboardVo vo = new StockDashboardVo();
        String currentMonth = LocalDate.now().format(YM_FORMATTER);

        // 1. 核心指标卡片
        BigDecimal monthlyIn = stockReportMapper.getMonthlyInAmount(currentMonth);
        BigDecimal monthlyOut = stockReportMapper.getMonthlyOutAmount(currentMonth);
        BigDecimal totalStock = stockReportMapper.getTotalStockAmount();
        Long warnCount = stockReportMapper.getWarnLowCount();

        vo.setMonthlyInAmount(monthlyIn != null ? monthlyIn : BigDecimal.ZERO);
        vo.setMonthlyOutAmount(monthlyOut != null ? monthlyOut : BigDecimal.ZERO);
        vo.setTotalStockAmount(totalStock != null ? totalStock : BigDecimal.ZERO);
        vo.setWarnLowCount(warnCount != null ? warnCount : 0L);

        // 2. 分类占比（确保三大标准分类完整呈现，即使未录入某类物品时也能平稳显示0存量）
        List<Map<String, Object>> catList = stockReportMapper.selectCategoryStockSummary();
        Map<String, Map<String, Object>> catMap = new HashMap<>();
        if (catList != null) 
        {
            for (Map<String, Object> map : catList) 
            {
                if (map.get("category") != null) 
                {
                    catMap.put(map.get("category").toString(), map);
                }
            }
        }
        List<Map<String, Object>> completeCatList = new ArrayList<>();
        // 固定三大标准物资分类编码与名称映射，防止库中尚无某类物品时前端图表缺少类目
        String[][] standardCats = {{"1", "教师办公品"}, {"2", "学生教材"}, {"3", "文印耗材"}};
        for (String[] catDef : standardCats) 
        {
            Map<String, Object> map = catMap.get(catDef[0]);
            if (map == null) 
            {
                map = new HashMap<>();
                map.put("category", catDef[0]);
                map.put("name", catDef[1]);
                map.put("stockNum", 0L);
                map.put("goodsCount", 0L);
            }
            completeCatList.add(map);
        }
        vo.setCategoryStock(completeCatList);

        // 3. 近12个月出入库趋势
        // 含当前月共取连续 12 个月，因此起始月向前回溯 11 个月
        LocalDate startMonthDate = LocalDate.now().minusMonths(11);
        String beginMonth = startMonthDate.format(YM_FORMATTER);

        List<Map<String, Object>> inSummary = stockReportMapper.selectMonthlyInSummary(beginMonth);
        List<Map<String, Object>> outSummary = stockReportMapper.selectMonthlyOutSummary(beginMonth);

        Map<String, Map<String, Object>> inMap = new HashMap<>();
        if (inSummary != null) 
        {
            for (Map<String, Object> map : inSummary) 
            {
                if (map.get("ym") != null) 
                {
                    inMap.put(map.get("ym").toString(), map);
                }
            }
        }

        Map<String, Map<String, Object>> outMap = new HashMap<>();
        if (outSummary != null) 
        {
            for (Map<String, Object> map : outSummary) 
            {
                if (map.get("ym") != null) 
                {
                    outMap.put(map.get("ym").toString(), map);
                }
            }
        }

        List<Map<String, Object>> trends = new ArrayList<>();
        LocalDate cur = startMonthDate;
        // 逐月展开 12 个连续时间桶，将无出入库发生月份补零以保证趋势折线图 X 轴连续
        for (int i = 0; i < 12; i++) 
        {
            String ym = cur.format(YM_FORMATTER);
            Map<String, Object> item = new HashMap<>();
            item.put("month", ym);

            Map<String, Object> inData = inMap.get(ym);
            item.put("inAmount", inData != null && inData.get("inAmount") != null ? inData.get("inAmount") : BigDecimal.ZERO);
            item.put("inQty", inData != null && inData.get("inQty") != null ? inData.get("inQty") : 0);

            Map<String, Object> outData = outMap.get(ym);
            item.put("outAmount", outData != null && outData.get("outAmount") != null ? outData.get("outAmount") : BigDecimal.ZERO);
            item.put("outQty", outData != null && outData.get("outQty") != null ? outData.get("outQty") : 0);

            trends.add(item);
            cur = cur.plusMonths(1);
        }
        vo.setMonthlyTrends(trends);

        return vo;
    }

    /**
     * 查询出入库明细报表列表
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>直接透传前端多条件筛选参数至 {@code stockReportMapper.selectStockDetailList}，由底层 SQL 通过 {@code UNION ALL} 合并已生效且未删除的入库单明细与出库单明细，并按发生时间 {@code docTime} 降序返回。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}（只读查询）；权限由 {@code StockReportController#detailList} 与 {@code exportDetail} 的 {@code @PreAuthorize} 控制；无注解式参数校验。</p>
     *
     * <p><b>入参说明：</b>{@code params} - 动态查询条件 {@code Map<String, Object>}，支持键：{@code docType}（{@code "入库"}/{@code "出库"}）、{@code category}（{@code "1"}/{@code "2"}/{@code "3"}）、{@code goodsName}（模糊匹配）、{@code operator}（模糊匹配）及嵌套 {@code params.beginTime}/{@code params.endTime}。</p>
     *
     * <p><b>返回值说明：</b>返回 {@link StockDetailVo} 列表；无匹配记录时返回空列表。</p>
     *
     * <p><b>异常与边界处理：</b>不主动抛出业务异常；若上游 {@code StockReportController#detailList} 调用了 {@code startPage()}，MyBatis 会由 PageHelper 自动拦截分页，而导出接口 {@code exportDetail} 不分页直接拉取全量记录。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockReportController#detailList}（{@code GET /stock/report/detail}、{@code /edu/report/detail}）及 {@code StockReportController#exportDetail}（{@code POST /stock/report/detail/export}、{@code /edu/report/detail/export}）。</li>
     *     <li><b>内部依赖：</b>无。</li>
     *     <li><b>下游交互：</b>{@code StockReportMapper#selectStockDetailList(Map)} → MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
     *     <li><b>返回流向：</b>返回至 {@code StockReportController} 包装为分页 {@code TableDataInfo} 渲染报表表格，或经 {@code ExcelUtil<StockDetailVo>} 导出为 Excel 文件流。</li>
     * </ul>
     *
     * @param params 查询条件参数 Map
     * @return 出入库明细报表视图列表
     */
    @Override
    public List<StockDetailVo> selectStockDetailList(Map<String, Object> params) 
    {
        return stockReportMapper.selectStockDetailList(params);
    }

    /**
     * 查询指定年份 1~12 月月度出入库统计报表
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li><b>年份默认值兜底：</b>若入参 {@code year} 为空或空白字符串，默认取当前自然年 {@code LocalDate.now().getYear()}；</li>
     *     <li><b>拉取起始月起的月度聚合：</b>以 {@code year + "-01"} 为 {@code beginMonth} 分别查询入库与出库月度汇总，并分别按 {@code ym}（{@code yyyy-MM}）转为索引 Map；</li>
     *     <li><b>构造全年 12 个月固定报表行：</b>循环 {@code m = 1..12} 生成 {@code yyyy-01} 至 {@code yyyy-12} 的 {@link StockMonthlyReportVo}：若该月存在入库/出库聚合记录，则提取单数（{@code inOrders}/{@code outOrders}）、件数（{@code inQty}/{@code outQty}）与金额（{@code inAmount}/{@code outAmount}）写入 VO；无数据的月份保留 VO 默认零值（{@code 0L} / {@code BigDecimal.ZERO}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}（只读查询）；权限由 {@code StockReportController#monthlyList} 与 {@code exportMonthly} 的 {@code @PreAuthorize} 控制；无注解式参数校验。</p>
     *
     * <p><b>入参说明：</b>{@code year} - 目标统计年份字符串（如 {@code "2026"}），允许为 {@code null} 或空串（此时自动取当前系统年份）。</p>
     *
     * <p><b>返回值说明：</b>返回固定长度为 12、按 {@code 01}~{@code 12} 月升序排列的 {@link StockMonthlyReportVo} 列表。</p>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *     <li>{@code inSummary}/{@code outSummary} 为 {@code null} 或缺失部分月份时均不会抛异常，缺失月份自动保持 0 值；</li>
     *     <li>聚合 Map 中金额先通过 {@code toString()} 再构造 {@link BigDecimal}，保留 SQL 返回的精度；单数与件数通过 {@link Number#longValue()} 兼容不同 JDBC 数值类型（如 {@code Long} / {@code BigDecimal} / {@code Integer}）；</li>
     *     <li>注意：SQL 条件为 {@code >= beginMonth}，当查询往年时同时也会查出之后年份的汇总记录，但外层仅遍历目标年份 {@code 01..12} 进行取值匹配，因此不会混入其他年份数据。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockReportController#monthlyList(String)}（{@code GET /stock/report/monthly}、{@code /edu/report/monthly}）及 {@code StockReportController#exportMonthly}（{@code POST /stock/report/monthly/export}、{@code /edu/report/monthly/export}）。</li>
     *     <li><b>内部依赖：</b>{@link StringUtils#isEmpty(String)}、{@link LocalDate#now()}。</li>
     *     <li><b>下游交互：</b>{@code StockReportMapper#selectMonthlyInSummary(String)} / {@code selectMonthlyOutSummary(String)} → 只读查询 MySQL 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}。</li>
     *     <li><b>返回流向：</b>返回 12 个月完整报表列表给 {@code StockReportController}，封装为 {@code AjaxResult} 返回前端展示或通过 {@code ExcelUtil<StockMonthlyReportVo>} 导出为 Excel。</li>
     * </ul>
     *
     * @param year 统计年份（如 {@code "2026"}），为空时默认当年
     * @return 全年 12 个月的月度统计报表视图列表
     */
    @Override
    public List<StockMonthlyReportVo> selectMonthlyReportList(String year) 
    {
        if (StringUtils.isEmpty(year)) 
        {
            year = String.valueOf(LocalDate.now().getYear());
        }

        String beginMonth = year + "-01";
        List<Map<String, Object>> inSummary = stockReportMapper.selectMonthlyInSummary(beginMonth);
        List<Map<String, Object>> outSummary = stockReportMapper.selectMonthlyOutSummary(beginMonth);

        Map<String, Map<String, Object>> inMap = new HashMap<>();
        if (inSummary != null) 
        {
            for (Map<String, Object> map : inSummary) 
            {
                if (map.get("ym") != null) 
                {
                    inMap.put(map.get("ym").toString(), map);
                }
            }
        }

        Map<String, Map<String, Object>> outMap = new HashMap<>();
        if (outSummary != null) 
        {
            for (Map<String, Object> map : outSummary) 
            {
                if (map.get("ym") != null) 
                {
                    outMap.put(map.get("ym").toString(), map);
                }
            }
        }

        List<StockMonthlyReportVo> list = new ArrayList<>();
        // 按 1~12 月固定遍历，保证年度报表始终输出完整 12 行
        for (int m = 1; m <= 12; m++) 
        {
            String monthStr = String.format("%s-%02d", year, m);
            StockMonthlyReportVo vo = new StockMonthlyReportVo();
            vo.setMonth(monthStr);

            Map<String, Object> inData = inMap.get(monthStr);
            if (inData != null) 
            {
                // 通过 Number#longValue 兼容 MySQL SUM/COUNT 返回的 BigDecimal 或 Long 类型，金额经字符串构造避免精度丢失
                vo.setInOrderCount(inData.get("inOrders") != null ? ((Number) inData.get("inOrders")).longValue() : 0L);
                vo.setInQuantity(inData.get("inQty") != null ? ((Number) inData.get("inQty")).longValue() : 0L);
                vo.setInAmount(inData.get("inAmount") != null ? new BigDecimal(inData.get("inAmount").toString()) : BigDecimal.ZERO);
            }

            Map<String, Object> outData = outMap.get(monthStr);
            if (outData != null) 
            {
                vo.setOutOrderCount(outData.get("outOrders") != null ? ((Number) outData.get("outOrders")).longValue() : 0L);
                vo.setOutQuantity(outData.get("outQty") != null ? ((Number) outData.get("outQty")).longValue() : 0L);
                vo.setOutAmount(outData.get("outAmount") != null ? new BigDecimal(outData.get("outAmount").toString()) : BigDecimal.ZERO);
            }

            list.add(vo);
        }
        return list;
    }
}
