package com.doupi.edu.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 教务物资领退统计大屏概览 VO
 *
 * <p>所属模块：doupi-edu（教务管理模块）
 * <p>所属分层：Entity/Domain/DTO/VO（视图对象层）
 * <p>核心职责：聚合承载教务日常物资领退统计报表的顶部核心 KPI 指标卡数据与多维可视化图表数据集
 * （品类占比环形图、各班级领用排行 TOP10、月度领退走势、高频领用物资 TOP8）。
 * <p>依赖组件：仅依赖 JDK 标准库（{@link Serializable}、{@link BigDecimal}、{@link List}、{@link Map}），
 * 不直接依赖 Spring 容器、业务 Service 或持久层 Mapper；序列化由 Jackson 自动完成。
 * <p>业务定位与适用场景：
 * <ul>
 *   <li>场景一：管理后台「教务物资领退统计报表」页面加载与按条件筛选时，作为接口响应体返回全景概览与图表数据；</li>
 *   <li>场景二：导出多工作表全维度综合审计 Excel 报表时，作为 Sheet 1「全校概览与指标」的 KPI 数据源。</li>
 * </ul>
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code EduMaterialController.getReportSummary(Map)}（{@code GET /edu/material/report/summary}，需权限 {@code edu:material:list}）
 *           → {@code IEduMaterialRecordService.selectReportSummary(Map)} → {@code EduMaterialRecordServiceImpl.selectReportSummary(Map)}，
 *           封装进 {@code AjaxResult} 返回前端渲染概览指标卡及 ECharts 图表；</li>
 *       <li>{@code EduMaterialController.exportReportComprehensive(HttpServletResponse, Map)}（{@code POST /edu/material/report/export/comprehensive}，需权限 {@code edu:material:export}）
 *           → {@code IEduMaterialRecordService.exportComprehensiveReport(...)} → {@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet(...)}
 *           调用 {@code selectReportSummary(params)} 读取 KPI 字段写入 Excel 首张工作表；</li>
 *       <li>单元测试 {@code ExportAuditVerifyTest.testExcelGenerationAndMerging()} 通过反射调用 {@code buildSummaryKpiSheet} 间接构建并校验本 VO 驱动的报表导出。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与数据来源：
 *     本类无直接下游依赖；字段数据由 {@code EduMaterialRecordServiceImpl.selectReportSummary(Map)} 调用 {@code EduMaterialRecordMapper} 的 5 个统计查询装配：
 *     {@code selectReportSummaryKpi}、{@code selectReportCategoryPie}、{@code selectReportClassRank}、
 *     {@code selectReportMonthlyTrend}、{@code selectReportTopGoods}，底层联查
 *     {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_stock_in_item}、{@code edu_class} 表。
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public class EduMaterialReportSummaryVo implements Serializable
{
    /** 序列化版本号，保障跨节点缓存或远程反序列化时的类结构兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 累计发放物资总件数
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code totalGrantQty}，
     * 汇总 {@code edu_material_record_item.quantity}（限定主表 {@code edu_material_record.del_flag='0'}、{@code status='0'} 正常有效单据，
     * 且业务类型字典 {@code record_type='1'}[发放领取]）。无数据时为 0。
     */
    private Integer totalGrantQty;

    /**
     * 累计归还回收件数
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code totalReturnQty}，
     * 汇总 {@code edu_material_record_item.quantity}（限定主表 {@code del_flag='0'}、{@code status='0'}，
     * 且业务类型字典 {@code record_type='2'}[退还回收]，含离职收回、退学退书等）。无数据时为 0。
     */
    private Integer totalReturnQty;

    /**
     * 净领用消耗总件数（累计发放件数减去累计归还回收件数）
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code netGrantQty}，
     * 按 {@code CASE WHEN r.record_type = '1' THEN item.quantity ELSE -item.quantity END} 求和。
     * 边界说明：若所选筛选区间内回收量大于发放量，该值可能为 0 或负数。
     */
    private Integer netGrantQty;

    /**
     * 参与领用/退还的去重总人次
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code totalPersonCount}，
     * 对应 {@code COUNT(DISTINCT r.target_name)}，按 {@code edu_material_record.target_name} 去重统计独立教师与学生人数。
     */
    private Integer totalPersonCount;

    /**
     * 覆盖班级总数
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code totalClassCount}，
     * 对应 {@code COUNT(DISTINCT r.class_id)}，统计有效单据中非空 {@code edu_material_record.class_id} 的去重数量。
     */
    private Integer totalClassCount;

    /**
     * 领退业务单据总笔数
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code totalOrderCount}，
     * 对应 {@code COUNT(DISTINCT r.record_id)}，统计筛选条件下未删除且未撤销的有效领退单据总数。
     */
    private Integer totalOrderCount;

    /**
     * 物资估算总价值（单位：元/RMB，保留 2 位小数）
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportSummaryKpi} 别名 {@code totalAmount}，
     * 由净领用数量（发放为正、退还为负）乘以对应物资在 {@code edu_stock_in_item} 表最新一条入库明细的 {@code price} 折算求和，
     * 无入库单价时按 {@code 0.00} 计；Service 层对非数值或空值兜底为 {@link BigDecimal#ZERO}。
     */
    private BigDecimal totalAmount;

    /**
     * 物资品类分布统计列表（用于前端环形图/饼图）
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportCategoryPie}，仅统计有效发放单（{@code record_type='1'}），
     * 按 {@code edu_goods.category} 分组并按数量降序排列。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code name}（String）：品类中文名，字典映射 {@code edu_goods.category}：
     *       {@code '1'}-教师办公品、{@code '2'}-学生教材、{@code '3'}-文印耗材、其余/空-其他物资；</li>
     *   <li>{@code value}（Number）：该品类累计发放总件数。</li>
     * </ul>
     */
    private List<Map<String, Object>> categoryPieData;

    /**
     * 各班级物资领用数量排行 TOP10（用于前端柱状图）
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportClassRank}，按 {@code edu_material_record.class_id} 分组，
     * 按净领用数量降序取前 10 条（{@code LIMIT 10}）。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code className}（String）：班级名称，优先取 {@code MAX(r.class_name)}，其次关联 {@code edu_class.class_name}，均为空时兜底为 {@code "通用公用"}；</li>
     *   <li>{@code quantity}（Number）：该班级净领用消耗总件数（发放减退还）。</li>
     * </ul>
     */
    private List<Map<String, Object>> classRankData;

    /**
     * 月度物资领退趋势统计列表（用于前端双折线/柱线图，最多返回 12 个月）
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportMonthlyTrend}，按 {@code DATE_FORMAT(r.operate_time, '%Y-%m')} 分组，
     * 支持通过参数 {@code beginMonth} 过滤起始月份，按月份升序排列（{@code LIMIT 12}）。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code month}（String）：统计年月，格式 {@code yyyy-MM}（如 {@code "2026-05"}）；</li>
     *   <li>{@code grantQty}（Number）：当月发放总件数（{@code record_type='1'}）；</li>
     *   <li>{@code returnQty}（Number）：当月退还回收总件数（{@code record_type='2'}）。</li>
     * </ul>
     */
    private List<Map<String, Object>> monthlyTrendData;

    /**
     * 高频领用物资 TOP8 排行列表
     * <p>数据来源：{@code EduMaterialRecordMapper.selectReportTopGoods}，仅统计有效发放单（{@code record_type='1'}），
     * 按物资分组并按累计发放数量降序取前 8 条（{@code LIMIT 8}）。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code goodsName}（String）：物资名称（优先取明细冗余名 {@code item.goods_name}，否则取 {@code edu_goods.goods_name}）；</li>
     *   <li>{@code unit}（String）：计量单位（默认兜底 {@code "件"}）；</li>
     *   <li>{@code quantity}（Number）：累计发放总件数；</li>
     *   <li>{@code personCount}（Number）：领用该物资的去重人次；</li>
     *   <li>{@code classCount}（Number）：领用该物资的覆盖班级数。</li>
     * </ul>
     */
    private List<Map<String, Object>> topGoodsList;

    /**
     * 获取累计发放物资总件数
     * <p>事务/权限/校验：无事务（非数据库操作）、无方法级权限注解、无参数校验注解。
     * <p>边界处理：若尚未通过 Service 装配或 KPI 查询结果为空，可能返回 {@code null}，调用方导出时需做判空兜底（如转为 0）。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}（Excel 导出读取指标值）、Jackson JSON 序列化器（响应 {@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code totalGrantQty}，无其他内部调用。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1 第 1 项 KPI 单元格，或序列化为接口响应字段 {@code data.totalGrantQty} 供前端 KPI 卡片展示。</li>
     * </ul>
     *
     * @return 累计发放物资总件数（非负整数，未赋值时为 {@code null}）
     */
    public Integer getTotalGrantQty() { return totalGrantQty; }

    /**
     * 设置累计发放物资总件数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null}；正常由 Service 层通过 {@code kpi.getOrDefault("totalGrantQty", 0)} 转换后写入非空整数。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code totalGrantQty}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi} 查询 {@code edu_material_record} 与 {@code edu_material_record_item} 表。</li>
     *   <li>返回流向：无返回值，状态保存在当前 VO 实例中供后续读取或序列化。</li>
     * </ul>
     *
     * @param totalGrantQty 累计发放物资总件数
     */
    public void setTotalGrantQty(Integer totalGrantQty) { this.totalGrantQty = totalGrantQty; }

    /**
     * 获取累计归还回收件数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：未装配时可能返回 {@code null}，Excel 导出层已做三元判空兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}、Jackson JSON 序列化器（{@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code totalReturnQty}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1「累计回收物资总数」行，或作为 JSON 字段 {@code data.totalReturnQty} 返回前端。</li>
     * </ul>
     *
     * @return 累计归还回收件数（非负整数，未赋值时为 {@code null}）
     */
    public Integer getTotalReturnQty() { return totalReturnQty; }

    /**
     * 设置累计归还回收件数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null}；Service 层默认兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code totalReturnQty}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param totalReturnQty 累计归还回收件数
     */
    public void setTotalReturnQty(Integer totalReturnQty) { this.totalReturnQty = totalReturnQty; }

    /**
     * 获取净领用消耗总件数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：未赋值时返回 {@code null}；当区间内归还量大于发放量时可为负值。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}、Jackson JSON 序列化器（{@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code netGrantQty}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1「净领用消耗总数」行，或作为 JSON 字段 {@code data.netGrantQty} 返回前端。</li>
     * </ul>
     *
     * @return 净领用消耗总件数（发放减回收，未赋值时为 {@code null}）
     */
    public Integer getNetGrantQty() { return netGrantQty; }

    /**
     * 设置净领用消耗总件数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null}、0 或负数；Service 层默认兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code netGrantQty}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param netGrantQty 净领用消耗总件数
     */
    public void setNetGrantQty(Integer netGrantQty) { this.netGrantQty = netGrantQty; }

    /**
     * 获取参与领用总人次（按领用人姓名去重）
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：未赋值时返回 {@code null}，导出层兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}、Jackson JSON 序列化器（{@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code totalPersonCount}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1「参与领用总人次」行，或作为 JSON 字段 {@code data.totalPersonCount} 返回前端。</li>
     * </ul>
     *
     * @return 参与领用总人次（非负整数，未赋值时为 {@code null}）
     */
    public Integer getTotalPersonCount() { return totalPersonCount; }

    /**
     * 设置参与领用总人次
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null}；Service 层默认兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code totalPersonCount}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param totalPersonCount 参与领用总人次
     */
    public void setTotalPersonCount(Integer totalPersonCount) { this.totalPersonCount = totalPersonCount; }

    /**
     * 获取覆盖班级总数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：未赋值时返回 {@code null}；若全部单据均为无班级的教师/公共领用，统计值为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}、Jackson JSON 序列化器（{@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code totalClassCount}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1「覆盖班级总数」行，或作为 JSON 字段 {@code data.totalClassCount} 返回前端。</li>
     * </ul>
     *
     * @return 覆盖班级总数（非负整数，未赋值时为 {@code null}）
     */
    public Integer getTotalClassCount() { return totalClassCount; }

    /**
     * 设置覆盖班级总数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null}；Service 层默认兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code totalClassCount}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param totalClassCount 覆盖班级总数
     */
    public void setTotalClassCount(Integer totalClassCount) { this.totalClassCount = totalClassCount; }

    /**
     * 获取领退业务单据总笔数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：未赋值时返回 {@code null}，导出层兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}、Jackson JSON 序列化器（{@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code totalOrderCount}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1「领退业务单据总笔数」行，或作为 JSON 字段 {@code data.totalOrderCount} 返回前端。</li>
     * </ul>
     *
     * @return 领退业务单据总笔数（非负整数，未赋值时为 {@code null}）
     */
    public Integer getTotalOrderCount() { return totalOrderCount; }

    /**
     * 设置领退业务单据总笔数
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null}；Service 层默认兜底为 0。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code totalOrderCount}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param totalOrderCount 领退业务单据总笔数
     */
    public void setTotalOrderCount(Integer totalOrderCount) { this.totalOrderCount = totalOrderCount; }

    /**
     * 获取物资估算总价值（单位：元）
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：未赋值时返回 {@code null}；Excel 导出层读取时判空兜底为 {@code 0.0}，并以金额样式 {@code #,##0.00} 格式化。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.buildSummaryKpiSheet}、Jackson JSON 序列化器（{@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code totalAmount}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入综合审计报表 Sheet 1「物资估算总金额」行，或作为 JSON 字段 {@code data.totalAmount} 返回前端。</li>
     * </ul>
     *
     * @return 物资估算总价值（精度保留 2 位小数的 {@link BigDecimal}，未赋值时为 {@code null}）
     */
    public BigDecimal getTotalAmount() { return totalAmount; }

    /**
     * 设置物资估算总价值（单位：元）
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：Service 层已兼容处理数据库返回的 {@link BigDecimal}、其他 {@link Number} 子类及 {@code null}（兜底 {@link BigDecimal#ZERO}）。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code totalAmount}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportSummaryKpi}（关联 {@code edu_stock_in_item} 最新入库单价折算）。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param totalAmount 物资估算总价值（元）
     */
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

    /**
     * 获取物资品类分布统计数据
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：无匹配记录时通常为空列表 {@code []}，未赋值时为 {@code null}。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化器（响应 {@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code categoryPieData}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：序列化为 {@code data.categoryPieData}，供前端渲染物资品类占比环形图/饼图。</li>
     * </ul>
     *
     * @return 品类分布统计集合，每个元素包含 {@code name}（品类名称）与 {@code value}（发放件数）
     */
    public List<Map<String, Object>> getCategoryPieData() { return categoryPieData; }

    /**
     * 设置物资品类分布统计数据
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入空列表或 {@code null}，不执行深拷贝，直接持有调用方传入的列表引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code categoryPieData}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportCategoryPie}（联查 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}）。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param categoryPieData 品类分布统计集合（元素含 {@code name}、{@code value}）
     */
    public void setCategoryPieData(List<Map<String, Object>> categoryPieData) { this.categoryPieData = categoryPieData; }

    /**
     * 获取各班级物资领用排行 TOP10 数据
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：无匹配记录时为空列表 {@code []}，未赋值时为 {@code null}。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化器（响应 {@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code classRankData}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：序列化为 {@code data.classRankData}，供前端渲染班级领用排行柱状图。</li>
     * </ul>
     *
     * @return 班级领用排行集合（最多 10 条），每个元素包含 {@code className} 与 {@code quantity}
     */
    public List<Map<String, Object>> getClassRankData() { return classRankData; }

    /**
     * 设置各班级物资领用排行 TOP10 数据
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入空列表或 {@code null}，直接保存列表引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code classRankData}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportClassRank}（联查 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}）。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param classRankData 班级领用排行集合（元素含 {@code className}、{@code quantity}）
     */
    public void setClassRankData(List<Map<String, Object>> classRankData) { this.classRankData = classRankData; }

    /**
     * 获取月度物资领退趋势统计数据
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：无匹配记录时为空列表 {@code []}，未赋值时为 {@code null}；SQL 层已按月份升序排列且最多 12 条。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化器（响应 {@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code monthlyTrendData}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：序列化为 {@code data.monthlyTrendData}，供前端渲染月度领用与归还对比趋势图。</li>
     * </ul>
     *
     * @return 月度趋势统计集合，每个元素包含 {@code month}、{@code grantQty}、{@code returnQty}
     */
    public List<Map<String, Object>> getMonthlyTrendData() { return monthlyTrendData; }

    /**
     * 设置月度物资领退趋势统计数据
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入空列表或 {@code null}，直接保存列表引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code monthlyTrendData}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportMonthlyTrend}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param monthlyTrendData 月度趋势统计集合（元素含 {@code month}、{@code grantQty}、{@code returnQty}）
     */
    public void setMonthlyTrendData(List<Map<String, Object>> monthlyTrendData) { this.monthlyTrendData = monthlyTrendData; }

    /**
     * 获取高频领用物资 TOP8 列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：无匹配记录时为空列表 {@code []}，未赋值时为 {@code null}；最多包含 8 条记录。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化器（响应 {@code GET /edu/material/report/summary}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code topGoodsList}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：序列化为 {@code data.topGoodsList}，供前端渲染高频领用物资 TOP8 榜单。</li>
     * </ul>
     *
     * @return 高频领用物资集合，每个元素包含 {@code goodsName}、{@code unit}、{@code quantity}、{@code personCount}、{@code classCount}
     */
    public List<Map<String, Object>> getTopGoodsList() { return topGoodsList; }

    /**
     * 设置高频领用物资 TOP8 列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入空列表或 {@code null}，直接保存列表引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController.getReportSummary} / {@code exportReportComprehensive} → {@code EduMaterialRecordServiceImpl.selectReportSummary}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code topGoodsList}。</li>
     *   <li>下游交互：数据源自 {@code EduMaterialRecordMapper.selectReportTopGoods}。</li>
     *   <li>返回流向：无返回值，写入当前 VO 实例属性。</li>
     * </ul>
     *
     * @param topGoodsList 高频领用物资集合（最多 8 条）
     */
    public void setTopGoodsList(List<Map<String, Object>> topGoodsList) { this.topGoodsList = topGoodsList; }
}
