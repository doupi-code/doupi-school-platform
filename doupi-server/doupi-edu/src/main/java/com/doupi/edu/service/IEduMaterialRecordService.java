package com.doupi.edu.service;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import com.doupi.edu.domain.EduMaterialRecord;
import com.doupi.edu.domain.vo.EduMaterialClassStatVo;
import com.doupi.edu.domain.vo.EduMaterialDetailReportVo;
import com.doupi.edu.domain.vo.EduMaterialPersonStatVo;
import com.doupi.edu.domain.vo.EduMaterialReportSummaryVo;

/**
 * 教务日常物资领退业务服务接口。
 *
 * <p><b>所属分层：</b>Service 接口层（业务契约层），隶属于 {@code doupi-edu} 教务业务模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 定义教务日常物资领用发放、离职/退学退还回收、领退单据撤销回滚、工作台看板统计、
 * 多维度统计报表透视（综合概览、最细化单品台账、班级透视、个人透视）以及基于 Apache POI 的定制化合并单元格 Excel 审计报表导出契约。</p>
 *
 * <p><b>依赖的核心组件 / 模型 / 下游实现：</b></p>
 * <ul>
 *   <li>核心实体与视图对象：{@link EduMaterialRecord}、{@code EduMaterialRecordItem}、{@link EduMaterialReportSummaryVo}、
 *       {@link EduMaterialDetailReportVo}、{@link EduMaterialClassStatVo}、{@link EduMaterialPersonStatVo}。</li>
 *   <li>默认实现类：{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（协调教务领退 Mapper、仓储物品/出库 Mapper、序列号服务 {@code IStockSeqService} 及 Apache POI {@code XSSFWorkbook}）。</li>
 *   <li>Servlet 与集合依赖：{@link HttpServletResponse}、{@link List}、{@link Map}。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 承担教务处日常办公用品发放、教师教学套装领用、学生教材分发、教师离职/学生退学物资回收、误录单据撤销冲正，
 * 以及教务与财务核算部门按班级、按个人、按单品进行物资消耗穿透对账与审计归档的核心逻辑编排。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController}：暴露 {@code /edu/material} 路由组下全套领退工作台与统计分析报表接口（服务管理后台 React 页面及移动端 App {@code GET /edu/material/list}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>实现类：{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code grantMaterial}、{@code returnMaterial}、{@code cancelRecord} 开启 {@code @Transactional(rollbackFor = Exception.class)}）。</li>
 *       <li>持久层与跨模块服务：{@code EduMaterialRecordMapper}、{@code EduMaterialRecordItemMapper}、{@code StockGoodsMapper}、{@code StockOutMapper}、{@code StockOutItemMapper}、{@code IStockSeqService}。</li>
 *       <li>数据表与缓存：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}、{@code edu_class}，以及 Redis 单号序号缓存（{@code seq:edu:*}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface IEduMaterialRecordService 
{
    /**
     * 查询领退记录详情（包含关联明细物品及实时库存）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>按 {@code recordId} 查询未逻辑删除（{@code del_flag = '0'}）的领退主记录。</li>
     *   <li>若主记录存在，继续查询 {@code edu_material_record_item} 并左联 {@code edu_goods} 补全实时库存 {@code stockNum}，装配至 {@code record.itemList}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读两步查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#getInfo} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:query')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若记录不存在或已逻辑删除，直接返回 {@code null}，不触发明细查询。</li>
     *   <li>左联物资主表时使用 {@code coalesce(g.stock_num, 0)} 兜底，即使原物资已删仍可查看历史单据明细。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/{recordId}} → {@code EduMaterialController#getInfo}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordById}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectEduMaterialRecordById} &amp; {@code EduMaterialRecordItemMapper#selectItemsByRecordId} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}。</li>
     *   <li>返回流向：返回包含 {@code itemList} 的 {@link EduMaterialRecord} 至 Controller 包装返回前端展示单据详情。</li>
     * </ul>
     *
     * @param recordId 领退记录主键 ID
     * @return 包含明细物品列表的 {@link EduMaterialRecord} 对象；不存在或已删除时返回 {@code null}
     */
    public EduMaterialRecord selectEduMaterialRecordById(Long recordId);

    /**
     * 按条件查询教务物资领退主流水列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>固定过滤 {@code del_flag = '0'} 的有效流水记录。</li>
     *   <li>按单号、业务类型（1发放/2回收）、场景、领用对象类型/姓名、班级、年级、学科、经办人及 {@code params.beginTime}/{@code params.endTime} 过滤，并按经办时间与主键倒序返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code /edu/material/list} 校验 {@code edu:material:list}，{@code /edu/material/export} 校验 {@code edu:material:export}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，支持上游 {@code startPage()} 分页。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>仅返回主表记录（不加载 {@code itemList}）；包含已撤销单据（{@code status = '1'}）以便审计追溯；无匹配数据时返回空集合。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/list}（{@code EduMaterialController#list}）及 {@code POST /edu/material/export}（{@code EduMaterialController#export}）。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordList}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectEduMaterialRecordList} → MySQL 表 {@code edu_material_record}。</li>
     *   <li>返回流向：返回 {@code List<EduMaterialRecord>} 至 Controller 渲染流水台账或导出 Excel。</li>
     * </ul>
     *
     * @param record 查询过滤条件实体，各条件属性均可选
     * @return 符合条件的 {@link EduMaterialRecord} 集合，无数据时返回空列表
     */
    public List<EduMaterialRecord> selectEduMaterialRecordList(EduMaterialRecord record);

    /**
     * 教务物资发放登记（日常零星领用 / 整套办公用品申领 / 学生教材发放，严格事务扣减库存并生成流水）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>校验 {@code itemList} 非空与 {@code targetName}（领用人姓名）非空。</li>
     *   <li>逐项校验物资主键有效、领用数量 {@code > 0}、物资存在且当前库存 {@code stockNum >= quantity}，同时回填物资名称、规格、单位快照并累计总件数。</li>
     *   <li>调用序列号服务生成 {@code "LY"} 前缀单号，初始化 {@code recordType = "1"}、{@code status = "0"}、{@code delFlag = "0"}、经办时间与经办人后插入主表。</li>
     *   <li>逐项执行原子条件扣减库存（{@code stock_num >= quantity}），若扣减影响行数为 0 则立即抛异常回滚，并批量写入领用明细。</li>
     *   <li>同步生成全校大盘对应的出库单（{@code "CK"} 前缀单号，教师对应 {@code outType="1"}、学生对应 {@code "2"}）及出库明细（同步容错，失败不阻断主发放事务）。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，保障主单据、明细与库存扣减原子一致。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#grant} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:grant')")} 并注入 {@code createBy}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由实现类执行严格的业务规则校验。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：明细为空、领用人为空、未选物资、数量 {@code <= 0}、物资不存在、库存不足或并发扣减库存失败（返回 0 行）时抛出并回滚全部写入。</li>
     *   <li>并发控制：底层扣减 SQL 带 {@code stock_num >= num} 条件防止超卖。</li>
     *   <li>同步出库单异常会被 {@code try-catch} 捕获忽略，避免影响教务主发放流程。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/grant} → {@code EduMaterialController#grant}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#grantMaterial} → {@code IStockSeqService#generateNo}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code deductStock}（表 {@code edu_goods}）、{@code EduMaterialRecordMapper#insertEduMaterialRecord}（表 {@code edu_material_record}）、{@code EduMaterialRecordItemMapper#batchInsertRecordItems}（表 {@code edu_material_record_item}）、{@code StockOutMapper#insertEduStockOut}（表 {@code edu_stock_out}）、{@code StockOutItemMapper#batchInsertStockOutItems}（表 {@code edu_stock_out_item}）及 Redis {@code seq:edu:*}。</li>
     *   <li>返回流向：返回主表插入行数至 Controller 经 {@code toAjax} 包装后响应前端。</li>
     * </ul>
     *
     * @param record 物资发放登记单对象，必填 {@code targetName} 与非空 {@code itemList}（每项含 {@code goodsId} 与正整数 {@code quantity}）
     * @return 主表插入影响行数（成功通常为 {@code 1}）
     */
    // 实现层开启事务并以条件 SQL (stock_num >= quantity) 防止并发超卖
    public int grantMaterial(EduMaterialRecord record);

    /**
     * 教务物资退还回收登记（离职收回 / 退学退书，完好品自动累加库存回仓）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>校验 {@code itemList} 非空与 {@code targetName}（归还人姓名）非空。</li>
     *   <li>校验每项明细包含有效 {@code goodsId} 与正整数 {@code quantity}，存在物资档案时补全品名、规格与单位快照并汇总总数量。</li>
     *   <li>生成 {@code "HS"} 前缀单号，设置 {@code recordType = "2"}、{@code status = "0"}、{@code delFlag = "0"} 及默认经办信息后写入主表。</li>
     *   <li>遍历明细：仅当 {@code itemStatus} 为空、{@code "完好"} 或 {@code "可再用"} 时调用 {@code addStock} 回补可用库存；磨损/损坏件仅留痕不回仓，最后批量写入明细表。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，保障回收单、明细与库存回补一致。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#recovery} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:recovery')")} 并注入 {@code createBy}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由实现类执行非空与数量合法性校验。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：退还明细为空、归还人姓名为空、缺少 {@code goodsId} 或数量 {@code <= 0} 时抛出并回滚。</li>
     *   <li>若某 {@code goodsId} 已不存在于物资主表，不阻断回收记录写入，仅按传入快照入库明细。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/recovery} → {@code EduMaterialController#recovery}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#returnMaterial} → {@code IStockSeqService#generateNo}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code addStock}（表 {@code edu_goods}）、{@code EduMaterialRecordMapper#insertEduMaterialRecord}（表 {@code edu_material_record}）、{@code EduMaterialRecordItemMapper#batchInsertRecordItems}（表 {@code edu_material_record_item}）及 Redis {@code seq:edu:*}。</li>
     *   <li>返回流向：返回主表插入影响行数至 Controller 经 {@code toAjax} 返回前端。</li>
     * </ul>
     *
     * @param record 退还回收登记单对象，必填 {@code targetName} 与非空 {@code itemList}
     * @return 主表插入影响行数（成功通常为 {@code 1}）
     */
    // 仅状态为空、“完好”或“可再用”的退还物资允许累加可用库存
    public int returnMaterial(EduMaterialRecord record);

    /**
     * 撤销领退记录并反向回滚库存。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>查询领退主记录，校验记录存在且当前未处于已撤销状态（{@code status != "1"}）。</li>
     *   <li>查询单据明细：若原单据为发放单（{@code recordType = "1"}），逐项执行 {@code addStock} 将原扣减库存加回；若原单据为回收单（{@code recordType = "2"}），对原触发过回仓的完好/可再用/空状态明细执行 {@code deductStock} 重新扣回库存。</li>
     *   <li>将主记录状态置为 {@code "1"}（已撤销）并更新 {@code updateTime}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，确保库存冲正与状态作废同成同败。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#cancel} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:edit')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：记录不存在或已处于撤销状态（{@code status = "1"}）时抛出，防止重复撤销导致库存翻倍错乱。</li>
     *   <li>撤销记录仍保留在数据库中供流水查验，但会被各类看板及统计报表 SQL（{@code status = '0'}）自动排除。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/material/cancel/{recordId}} → {@code EduMaterialController#cancel}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#cancelRecord} → {@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectEduMaterialRecordById} / {@code updateEduMaterialRecord}（表 {@code edu_material_record}）、{@code EduMaterialRecordItemMapper#selectItemsByRecordId}（表 {@code edu_material_record_item}）、{@code StockGoodsMapper#addStock} / {@code deductStock}（表 {@code edu_goods}）。</li>
     *   <li>返回流向：返回主表更新行数至 Controller 经 {@code toAjax} 响应前端刷新流水与看板。</li>
     * </ul>
     *
     * @param recordId 待撤销的领退记录主键 ID
     * @return 主表状态更新受影响行数（成功通常为 {@code 1}）
     */
    // 幂等校验防止同一单据重复撤销造成库存重复回补或超扣
    public int cancelRecord(Long recordId);

    /**
     * 查询日常领退工作台顶部看板统计指标。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>针对有效且未撤销的单据（{@code del_flag = '0' and status = '0'}）执行全表聚合查询。</li>
     *   <li>统计今日发放单数/件数、今日回收单数/件数、累计领用教师人数、累计领用学生人数以及历史累计发放/回收总件数。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读聚合查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#getStats} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>无有效记录时 SQL 各指标通过 {@code coalesce(..., 0)} 兜底返回 {@code 0}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/stats} → {@code EduMaterialController#getStats}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectMaterialDashboardStats}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectMaterialDashboardStats} → MySQL 表 {@code edu_material_record}。</li>
     *   <li>返回流向：返回含 8 项看板指标的 {@code Map<String, Object>} 至 Controller 包装返回前端卡片展示。</li>
     * </ul>
     *
     * @return 看板统计指标 Map（键含 {@code todayGrantCount}、{@code todayGrantQuantity}、{@code todayReturnCount}、{@code todayReturnQuantity}、{@code totalTeacherCount}、{@code totalStudentCount}、{@code grandTotalGrantQty}、{@code grandTotalReturnQty}）
     */
    public Map<String, Object> selectMaterialDashboardStats();

    /**
     * 查询最细化明细台账列表（穿透至各班级、个人及各个单品物资）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>关联领退主表、明细表与物资主表（过滤 {@code r.del_flag = '0' AND r.status = '0'}），并按条件动态筛选。</li>
     *   <li>关联 {@code edu_class} 补全班级名（缺失兜底「通用公用」），关联 {@code edu_stock_in_item} 取最近入库单价估算单品金额，按经办时间与明细主键倒序返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读联表查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code /edu/material/report/detail} 校验 {@code edu:material:list}，{@code /export/detail} 校验 {@code edu:material:export}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，通过 {@code Map} 接收可选筛选条件；列表接口启用 PageHelper 分页。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>无入库单价记录的物资，单价与金额均兜底为 {@code 0.00}；无匹配数据时返回空集合。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/detail}（{@code EduMaterialController#getReportDetailList}）、{@code POST /edu/material/report/export/detail}（{@code EduMaterialController#exportReportDetail}）及本类 {@code buildDetailReportSheet}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectDetailReportList}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectDetailReportList} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回 {@code List<EduMaterialDetailReportVo>} 供分页台账展示或 Excel 导出。</li>
     * </ul>
     *
     * @param params 动态查询过滤参数集合（支持 {@code recordType}、{@code businessCategory}、{@code targetType}、{@code targetName}、{@code grade}、{@code classId}、{@code className}、{@code goodsId}、{@code goodsName}、{@code category}、{@code beginTime}、{@code endTime}）
     * @return 最细化单品台账 {@link EduMaterialDetailReportVo} 列表
     */
    public List<EduMaterialDetailReportVo> selectDetailReportList(Map<String, Object> params);

    /**
     * 查询各班级物资领用汇总透视列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>按 {@code (class_id, grade)} 对有效正常单据（{@code del_flag = '0' AND status = '0'}）分组聚合。</li>
     *   <li>计算各班级领用单据数、净领用总件数（发放计正、回收计负）、物资品类数、领用人次、参考估值总金额及主要物品摘要，按净领用件数倒序排列。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读分组聚合查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code /edu/material/report/by-class} 校验 {@code edu:material:list}，导出时校验 {@code edu:material:export}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，支持 PageHelper 分页。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>未关联具体班级的记录以 {@code classId = 0}、{@code grade = "全校通用"}、{@code className = "通用公用"} 归集；回收量大于发放量时净件数与净金额允许为负值。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/by-class}（{@code EduMaterialController#getReportByClass}）及实现类 {@code buildClassStatSheet}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectClassStatList}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectClassStatList} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回 {@code List<EduMaterialClassStatVo>} 供前端班级透视表或 Excel 透视表渲染。</li>
     * </ul>
     *
     * @param params 动态查询过滤参数集合（筛选口径同 {@link #selectDetailReportList(Map)}）
     * @return 按净领用件数降序排列的 {@link EduMaterialClassStatVo} 集合
     */
    public List<EduMaterialClassStatVo> selectClassStatList(Map<String, Object> params);

    /**
     * 查询个人（教师 / 学生 / 班级公用）物资领用汇总透视列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>按 {@code (target_type, target_name)} 对有效正常单据分组聚合。</li>
     *   <li>统计每人累计单据数、净领用总件数（发放计正、回收计负）、领用品类数、估算总金额及主要物资清单，按净领用件数倒序返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读分组聚合查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code /edu/material/report/by-person} 校验 {@code edu:material:list}，导出时校验 {@code edu:material:export}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，支持 PageHelper 分页。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>无关联班级时班级字段兜底为 {@code "-"}；已撤销与已删除单据均自动排除；无数据时返回空列表。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/by-person}（{@code EduMaterialController#getReportByPerson}）及实现类 {@code buildPersonStatSheet}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectPersonStatList}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectPersonStatList} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回 {@code List<EduMaterialPersonStatVo>} 供前端个人对账表或 Excel 对账单渲染。</li>
     * </ul>
     *
     * @param params 动态查询过滤参数集合（筛选口径同 {@link #selectDetailReportList(Map)}）
     * @return 按净领用件数降序排列的 {@link EduMaterialPersonStatVo} 集合
     */
    public List<EduMaterialPersonStatVo> selectPersonStatList(Map<String, Object> params);

    /**
     * 查询统计报表顶部综合概览 KPI 与多维可视化图表数据。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>查询概览 KPI 指标（累计发放、累计回收、净领用、领用人次、覆盖班级数、单据数、估算总金额），兼容转换各类 {@code Number}/{@code BigDecimal} 返回类型并装配进 {@link EduMaterialReportSummaryVo}。</li>
     *   <li>依次查询物资品类分布环形图、各班级领用 TOP10 柱状图、近 12 个月领退走势折线图及高频领用物资 TOP8 榜单并挂载到 VO 返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（多次只读聚合查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code /edu/material/report/summary} 校验 {@code edu:material:list}，综合报表导出校验 {@code edu:material:export}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有条件可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>区间无数据时 KPI 数值兜底为 {@code 0} / {@code BigDecimal.ZERO}，各图表列表为空集合，防止空指针。</li>
     *   <li>品类环形图与高频物资 TOP8 在 Mapper 中固定仅统计发放单（{@code record_type = '1'}）。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary}（{@code EduMaterialController#getReportSummary}）及实现类 {@code buildSummaryKpiSheet}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#selectReportSummary}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper} 的 {@code selectReportSummaryKpi}、{@code selectReportCategoryPie}、{@code selectReportClassRank}、{@code selectReportMonthlyTrend}、{@code selectReportTopGoods} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回 {@link EduMaterialReportSummaryVo} 至 Controller 或 Sheet 1 概览渲染。</li>
     * </ul>
     *
     * @param params 动态查询过滤参数集合（另支持 {@code beginMonth} 过滤月度走势起止年月）
     * @return 综合统计概览与图表视图对象 {@link EduMaterialReportSummaryVo}
     */
    public EduMaterialReportSummaryVo selectReportSummary(Map<String, Object> params);

    /**
     * 导出多工作表综合审计报表（总览 + 班级透视 + 个人对账单 + 最细明细）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>创建 Apache POI {@code XSSFWorkbook} 及统一样式集（标题、表头、居中、左对齐、整数、金额两位小数）。</li>
     *   <li>依次构建 4 个 Sheet：「全校概览与指标」（KPI 汇总）、「各班级领用透视」（按班级合并左侧 6 列、单品分行）、「个人领用对账单」（按人员合并左侧 8 列、单品分行）与「最细化穿透流水清单」（20 列全字段流水）。</li>
     *   <li>设置 {@code .xlsx} 附件响应头并将工作簿流直接写出至 {@link HttpServletResponse} 输出流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读多维度聚合查询并写响应流）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#exportReportComprehensive} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：任意 Sheet 构建失败或向响应流写出失败时捕获并包装抛出；通过 {@code try-with-resources} 确保 {@code XSSFWorkbook} 资源释放。</li>
     *   <li>4 个 Sheet 共用同一份 {@code params}，保障跨维度审计口径一致。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/comprehensive} → {@code EduMaterialController#exportReportComprehensive}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#exportComprehensiveReport} → {@code createReportStyles}、{@code buildSummaryKpiSheet}、{@code buildClassStatSheet}、{@code buildPersonStatSheet}、{@code buildDetailReportSheet}、{@code writeWorkbookToResponse}。</li>
     *   <li>下游交互：间接调用 {@code selectReportSummary}、{@code selectClassStatList}、{@code selectPersonStatList}、{@code selectDetailReportList} 及 {@code EduMaterialRecordMapper#selectClassGoodsItemsList} / {@code selectPersonGoodsItemsList} → MySQL 相关领退与库存表；输出流直写 {@link HttpServletResponse}。</li>
     *   <li>返回流向：无返回值，{@code .xlsx} 二进制文件流直接响应浏览器下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于设置附件下载头并写出多工作表 Excel 流
     * @param params   动态导出过滤参数集合（作用于全部 4 个工作表）
     */
    // 因需多 Sheet 联动与跨行合并单元格样式，由 Service 直接操纵 XSSFWorkbook 输出流
    public void exportComprehensiveReport(HttpServletResponse response, Map<String, Object> params);

    /**
     * 导出各班级物资领用汇总透视报表（每个单品一行，班级信息纵向合并单元格）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>创建 {@code XSSFWorkbook} 与冻结首行的「各班级物资领用透视表」工作表。</li>
     *   <li>分别查询班级汇总列表与班级单品汇总明细，按 {@code classId + "_" + grade} 归集，单品逐行写出并在同一班级包含多种物资时纵向合并左侧第 0~5 列单元格。</li>
     *   <li>写入 UTF-8 编码下载响应头并输出 {@code .xlsx} 字节流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读查询并生成 POI 文件流）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#exportReportByClass} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：工作簿构建或写流异常时包装抛出。</li>
     *   <li>若某班级无单品明细（{@code items} 为空），右侧物品列自动以 {@code "-"} / {@code 0} 占位输出单行。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/by-class} → {@code EduMaterialController#exportReportByClass}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#exportClassReport} → {@code createReportStyles}、{@code buildClassStatSheet}、{@code writeWorkbookToResponse}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectClassStatList} &amp; {@code selectClassGoodsItemsList} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}；结果直写 {@link HttpServletResponse}。</li>
     *   <li>返回流向：无返回值，{@code .xlsx} 文件流直接返回客户端触发下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于写出班级透视报表 Excel 文件流
     * @param params   动态导出过滤参数集合（与 {@link #selectClassStatList(Map)} 口径一致）
     */
    public void exportClassReport(HttpServletResponse response, Map<String, Object> params);

    /**
     * 导出个人（教师 / 学生）物资领用对账单（每个单品一行，人员信息纵向合并单元格）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>创建 {@code XSSFWorkbook} 与冻结首行的「个人物资领用对账单」工作表。</li>
     *   <li>分别查询个人汇总列表与个人单品汇总明细，按 {@code targetType + "_" + targetName} 归集，每个物资占独立一行；同一人领用多种物资时纵向合并左侧第 0~7 列人员与汇总列。</li>
     *   <li>设置 {@code .xlsx} 附件头并将工作簿写入 {@link HttpServletResponse} 输出流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读查询并生成 POI 文件流）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduMaterialController#exportReportByPerson} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>抛出 {@code com.doupi.common.exception.ServiceException}：工作簿构建或写流失败时包装抛出。</li>
     *   <li>若人员汇总行无对应单品明细，右侧物资列自动填充占位符与 0 值，确保对账单结构完整。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/by-person} → {@code EduMaterialController#exportReportByPerson}。</li>
     *   <li>内部依赖：实现类 {@code EduMaterialRecordServiceImpl#exportPersonReport} → {@code createReportStyles}、{@code buildPersonStatSheet}、{@code writeWorkbookToResponse}。</li>
     *   <li>下游交互：{@code EduMaterialRecordMapper#selectPersonStatList} &amp; {@code selectPersonGoodsItemsList} → MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}；结果直写 {@link HttpServletResponse}。</li>
     *   <li>返回流向：无返回值，{@code .xlsx} 对账单文件流直接返回浏览器下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于写出个人对账单 Excel 文件流
     * @param params   动态导出过滤参数集合（与 {@link #selectPersonStatList(Map)} 口径一致）
     */
    public void exportPersonReport(HttpServletResponse response, Map<String, Object> params);
}
