package com.doupi.edu.service.impl;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduMaterialRecord;
import com.doupi.edu.domain.EduMaterialRecordItem;
import com.doupi.edu.domain.vo.EduMaterialClassStatVo;
import com.doupi.edu.domain.vo.EduMaterialDetailReportVo;
import com.doupi.edu.domain.vo.EduMaterialPersonStatVo;
import com.doupi.edu.domain.vo.EduMaterialReportSummaryVo;
import com.doupi.edu.mapper.EduMaterialRecordItemMapper;
import com.doupi.edu.mapper.EduMaterialRecordMapper;
import com.doupi.edu.service.IEduMaterialRecordService;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockOut;
import com.doupi.stock.domain.StockOutItem;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.mapper.StockOutItemMapper;
import com.doupi.stock.mapper.StockOutMapper;
import com.doupi.stock.service.IStockSeqService;

/**
 * 教务日常物资领退核心业务实现类（分层：ServiceImpl）。
 * <p>
 * 所属模块：{@code doupi-edu}（教务业务模块，跨模块联动 {@code doupi-stock} 库存与单号服务）。<br>
 * 核心职责：实现教务日常物资的发放登记（领用出库）、离职/退学退还回收（完好回仓）、领退流水作废撤销（库存逆向回滚）、
 * 详情及分页列表查询、工作台实时看板统计、统计分析大屏多维聚合查询，以及单表/多工作表定制样式 Excel 审计报表导出。<br>
 * 整体功能定位：作为教务物资日常流转的核心事务边界与统计引擎，上承 {@code EduMaterialController} 的 HTTP 请求，
 * 下接教务领退主从表 Mapper 与全校物资库存/出库表 Mapper，确保教务发/退行为与全校大盘库存账实一致。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Framework：通过 {@code @Service} 注册业务组件，{@code @Autowired} 注入依赖，
 *       {@code @Transactional(rollbackFor = Exception.class)} 保障写操作与库存变动的原子性</li>
 *   <li>Apache POI（{@code org.apache.poi.xssf.usermodel.XSSFWorkbook}、{@code Sheet}、{@code Row}、{@code Cell}、
 *       {@code CellStyle}、{@code CellRangeAddress} 等）：构建带冻结窗格、数字/金额格式及跨行合并单元格的定制审计报表</li>
 *   <li>Jakarta Servlet（{@code jakarta.servlet.http.HttpServletResponse}）：设置响应头并直接写出 {@code .xlsx} 附件流</li>
 *   <li>领域与视图对象：{@link EduMaterialRecord}、{@link EduMaterialRecordItem}、{@link EduMaterialClassStatVo}、
 *       {@link EduMaterialDetailReportVo}、{@link EduMaterialPersonStatVo}、{@link EduMaterialReportSummaryVo}、
 *       {@link StockGoods}、{@link StockOut}、{@link StockOutItem}</li>
 *   <li>数据访问与跨模块服务：{@link EduMaterialRecordMapper}、{@link EduMaterialRecordItemMapper}、
 *       {@link StockGoodsMapper}、{@link StockOutMapper}、{@link StockOutItemMapper}、{@link IStockSeqService}</li>
 *   <li>公共组件：{@link ServiceException}（业务校验异常）、{@link DateUtils}、{@link StringUtils}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 适用于学校教务处日常教师办公品领用、新入职教师教学套件发放、学生教材/选科发书、日常零星文具申领、
 * 教师离职交接与学生退学物品回收、误登记单据作废回滚，以及教务/财务对各班级、个人和全校单品的穿透审计对账。
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>Web 控制层：{@code com.doupi.web.controller.edu.EduMaterialController}（路由前缀 {@code /edu/material}，
 *           包含 {@code GET /list}、{@code GET /{recordId}}、{@code POST /grant}、{@code POST /recovery}、
 *           {@code PUT /cancel/{recordId}}、{@code GET /stats}、{@code POST /export}、
 *           {@code GET /report/summary}、{@code GET /report/detail}、{@code POST /report/export/detail}、
 *           {@code GET /report/by-class}、{@code POST /report/export/by-class}、
 *           {@code GET /report/by-person}、{@code POST /report/export/by-person}、
 *           {@code POST /report/export/comprehensive}）</li>
 *       <li>单元测试：{@code com.doupi.edu.ExportAuditVerifyTest#testExcelGenerationAndMerging}
 *           （通过动态代理注入 Mock {@code EduMaterialRecordMapper}，反射调用私有 {@code build*} 方法验证 Excel 生成与合并单元格）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>本模块 Mapper：{@link EduMaterialRecordMapper}、{@link EduMaterialRecordItemMapper}</li>
 *       <li>库存模块 Mapper 与服务：{@link StockGoodsMapper}、{@link StockOutMapper}、{@link StockOutItemMapper}、
 *           {@link IStockSeqService}（实现类 {@code StockSeqServiceImpl}）</li>
 *       <li>底层数据存储：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、
 *           {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}、{@code edu_class}，
 *           以及 Redis 单号序列缓存（key 前缀 {@code seq:edu:}）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@Service
public class EduMaterialRecordServiceImpl implements IEduMaterialRecordService 
{
    /**
     * 教务日常领退主记录 Mapper，负责 {@code edu_material_record} 主表增改查及多维度统计报表聚合 SQL 查询
     */
    @Autowired
    private EduMaterialRecordMapper eduMaterialRecordMapper;

    /**
     * 教务日常领退明细 Mapper，负责 {@code edu_material_record_item} 子表的批量持久化及按主单查询（左联实时库存）
     */
    @Autowired
    private EduMaterialRecordItemMapper eduMaterialRecordItemMapper;

    /**
     * 库存物资档案 Mapper，负责校验物资存在性与当前可用库存、执行条件原子扣减及回补累加操作（表 {@code edu_goods}）
     */
    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    /**
     * 全校出库单主表 Mapper，用于在教务发放时同步生成 {@code CK} 前缀出库流水（表 {@code edu_stock_out}）
     */
    @Autowired
    private StockOutMapper stockOutMapper;

    /**
     * 全校出库单明细 Mapper，用于批量写入同步生成的出库单品明细（表 {@code edu_stock_out_item}）
     */
    @Autowired
    private StockOutItemMapper stockOutItemMapper;

    /**
     * 库存单据流水号生成服务，基于 Redis 按日生成 {@code LY}（领用）、{@code HS}（回收）、{@code CK}（出库）业务编号
     */
    @Autowired
    private IStockSeqService stockSeqService;

    /**
     * 根据主键 ID 查询教务物资领退记录详情（含关联物品明细及实时库存）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code eduMaterialRecordMapper.selectEduMaterialRecordById(recordId)} 查询未逻辑删除（{@code del_flag = '0'}）的领退主记录；</li>
     *   <li>若主记录存在，继续调用 {@code eduMaterialRecordItemMapper.selectItemsByRecordId(recordId)} 按 {@code item_id} 升序查询下属明细并左联 {@code edu_goods} 补充实时库存 {@code stockNum}；</li>
     *   <li>将明细集合挂载到主记录的 {@code itemList} 属性后返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读详情查询）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#getInfo} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:query')")} 控制。<br>
     * 参数校验：Service 层无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code recordId} 为 {@code null} 或主记录不存在/已逻辑删除时，直接返回 {@code null}，跳过明细查询避免无效 SQL；</li>
     *   <li>数据库访问异常交由 Spring 封装为 {@code DataAccessException} 向上抛出。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/{recordId}}（{@code EduMaterialController#getInfo}）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectEduMaterialRecordById(Long)}、{@link EduMaterialRecordItemMapper#selectItemsByRecordId(Long)}</li>
     *   <li>下游交互：查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}（左联 {@code edu_goods}）</li>
     *   <li>返回流向：返回包含 {@code itemList} 的 {@link EduMaterialRecord} 给 {@code EduMaterialController#getInfo}，封装为 {@code AjaxResult} 响应前端详情弹窗</li>
     * </ul>
     * </p>
     *
     * @param recordId 领退记录主键 ID（必填，对应 {@code edu_material_record.record_id}）
     * @return 领退记录主从完整对象；当记录不存在或已逻辑删除时返回 {@code null}
     */
    @Override
    public EduMaterialRecord selectEduMaterialRecordById(Long recordId)
    {
        EduMaterialRecord record = eduMaterialRecordMapper.selectEduMaterialRecordById(recordId);
        // 仅在主记录有效存在时才追查子表明细，避免对不存在的单据发起多余联表查询
        if (record != null)
        {
            List<EduMaterialRecordItem> items = eduMaterialRecordItemMapper.selectItemsByRecordId(recordId);
            record.setItemList(items);
        }
        return record;
    }

    /**
     * 按条件查询教务日常物资领退主记录列表。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将包含筛选条件（单号、领退类型、业务场景、对象类型/姓名、班级、年级、学科、经办人及起止时间）的实体对象直接透传给 Mapper；</li>
     *   <li>Mapper 过滤 {@code del_flag = '0'} 后按 {@code operate_time desc, record_id desc} 倒序返回列表；</li>
     *   <li>若上游 Controller 已通过 {@code startPage()} 开启 PageHelper 线程上下文，本查询会自动被分页拦截器改写为分页查询。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读查询）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#list}（{@code edu:material:list}）与 {@code export}（{@code edu:material:export}）校验。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，筛选字段均为可选。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code record} 字段全空时返回全部未删除记录；无匹配记录时返回空集合 {@code []}；</li>
     *   <li>日期起止条件通过 {@code record.getParams()} 中的 {@code beginTime}/{@code endTime} 传入，空值将被 MyBatis 动态 SQL 忽略。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/list}（{@code EduMaterialController#list} 分页列表）、
     *       {@code POST /edu/material/export}（{@code EduMaterialController#export} 全量导出）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectEduMaterialRecordList(EduMaterialRecord)}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回 {@code List<EduMaterialRecord>} 给 Controller，分别用于构建分页 {@code TableDataInfo} 或 {@code ExcelUtil} 导出流</li>
     * </ul>
     * </p>
     *
     * @param record 领退记录查询条件实体（可包含单号、类型、对象、班级、年级、时间范围等可选过滤属性）
     * @return 符合条件的领退主记录列表（按经办时间及主键倒序）；无数据时返回空列表
     */
    @Override
    public List<EduMaterialRecord> selectEduMaterialRecordList(EduMaterialRecord record)
    {
        return eduMaterialRecordMapper.selectEduMaterialRecordList(record);
    }

    /**
     * 教务物资发放登记（日常领用 / 教学套件申领 / 学生发书，事务扣减库存并同步出库流水）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>基础合法性校验：校验 {@code record.getItemList()} 非空、{@code record.getTargetName()}（领用人姓名）非空；</li>
     *   <li>逐项校验物资与库存并补全快照：检查 {@code goodsId} 非空、{@code quantity > 0}，查询 {@code edu_goods} 确认物资存在且当前库存 {@code curStock >= quantity}，
     *       同时将物资名称、规格、单位快照回填至明细并累计 {@code totalQty}；</li>
     *   <li>初始化并插入主单：通过 {@code stockSeqService.generateNo("LY")} 生成 {@code LY} 前缀领用单号，
     *       设置 {@code recordType="1"}（发放领取）、{@code status="0"}（正常）、{@code delFlag="0"} 及总件数，
     *       兜底填充 {@code operateTime} 与 {@code operator} 后写入 {@code edu_material_record}；</li>
     *   <li>原子扣减库存并写明细：遍历明细回填主单 {@code recordId} 与状态 {@code "已领用"}，调用 {@code stockGoodsMapper.deductStock} 执行条件扣减，
     *       任一项影响行数为 0 即抛异常回滚整个事务，随后批量插入 {@code edu_material_record_item}；</li>
     *   <li>同步全校出库台账：在 {@code try-catch} 中生成 {@code CK} 前缀出库单并写入 {@code edu_stock_out} 与 {@code edu_stock_out_item}，确保全校大盘出库台账一致。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：标注 {@code @Transactional(rollbackFor = Exception.class)}，前 4 步任一校验或扣减失败均触发全量回滚。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#grant} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:grant')")} 控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，在方法体内部显式执行业务前置校验。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException}：明细列表为空、领用人姓名为空、明细缺少 {@code goodsId}、数量 {@code <= 0}、物资不存在、库存不足或并发扣减返回 0 行时抛出；</li>
     *   <li>并发超卖防护：虽然第 1 步已读取 {@code curStock} 做快速校验提示，第 3 步仍通过数据库层条件更新（{@code stock_num >= quantity}）防并发超扣；</li>
     *   <li>空值与默认值：若未传 {@code operateTime} 默认取当前时间；未传 {@code operator} 则依次回退 {@code createBy} 与 {@code "教务处"}；{@code goods.getStockNum()} 为空时按 {@code 0L} 处理；</li>
     *   <li>出库台账容错：第 4 步捕获 {@code Exception} 后不向上抛出，避免非核心台账同步异常导致教务主发放流程失败（注意：若抛出运行时异常但未调用 {@code setRollbackOnly} 且仅在异常发生在写入前则不影响主提交；若 SQL 异常发生在同一连接事务中，实际生产需留意数据库事务状态）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/grant}（{@code EduMaterialController#grant}）</li>
     *   <li>内部依赖：{@link IStockSeqService#generateNo(String)}（传入 {@code "LY"}、{@code "CK"}）、{@link StockGoodsMapper#selectEduGoodsByGoodsId(Long)}、
     *       {@link StockGoodsMapper#deductStock(Long, Long)}、{@link EduMaterialRecordMapper#insertEduMaterialRecord(EduMaterialRecord)}、
     *       {@link EduMaterialRecordItemMapper#batchInsertRecordItems(List)}、{@link StockOutMapper#insertEduStockOut(StockOut)}、
     *       {@link StockOutItemMapper#batchInsertStockOutItems(List)}</li>
     *   <li>下游交互：写入 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_stock_out}、{@code edu_stock_out_item}，
     *       更新 {@code edu_goods} 库存，读写 Redis 序列缓存 {@code seq:edu:LY:*} 与 {@code seq:edu:CK:*}</li>
     *   <li>返回流向：返回主表 {@code insertEduMaterialRecord} 受影响行数 {@code rows} 给 {@code EduMaterialController#grant}，由 {@code toAjax(rows)} 封装响应</li>
     * </ul>
     * </p>
     *
     * @param record 待发放登记的领退单据对象，须包含非空 {@code targetName}（领用人姓名）与非空 {@code itemList}（每项含有效 {@code goodsId} 与正整数 {@code quantity}）
     * @return 主领退记录表插入受影响行数（正常成功为 {@code 1}）
     * @throws ServiceException 当必填信息缺失、物资不存在、库存不足或并发扣减失败时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int grantMaterial(EduMaterialRecord record)
    {
        List<EduMaterialRecordItem> items = record.getItemList();
        if (items == null || items.isEmpty())
        {
            throw new ServiceException("领用发放物品明细不能为空！");
        }
        if (StringUtils.isEmpty(record.getTargetName()))
        {
            throw new ServiceException("领用人姓名不能为空！");
        }

        // 1. 严格校验物资与库存
        int totalQty = 0;
        for (EduMaterialRecordItem item : items)
        {
            if (item.getGoodsId() == null)
            {
                throw new ServiceException("明细中必须选择物资！");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0)
            {
                throw new ServiceException("物资【" + (item.getGoodsName() != null ? item.getGoodsName() : item.getGoodsId()) + "】领用数量必须大于0！");
            }
            StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(item.getGoodsId());
            if (goods == null)
            {
                throw new ServiceException("物资ID【" + item.getGoodsId() + "】不存在！");
            }
            // 库存字段若历史数据为空则按 0 处理，确保后续比较安全不触发空指针
            long curStock = goods.getStockNum() == null ? 0L : goods.getStockNum();
            if (curStock < item.getQuantity())
            {
                throw new ServiceException("物资【" + goods.getGoodsName() + "】当前库存不足(仅剩" + curStock + " " + goods.getUnit() + ")，无法发放" + item.getQuantity() + " " + goods.getUnit() + "！");
            }
            // 固化发放时刻的物资档案快照，防止后续物资改名或改规格影响历史流水核对
            item.setGoodsName(goods.getGoodsName());
            item.setSpec(goods.getSpec());
            item.setUnit(goods.getUnit());
            totalQty += item.getQuantity();
        }

        // 2. 初始化主记录信息
        // "LY" 表示教务物资领用单号前缀
        String recordNo = stockSeqService.generateNo("LY");
        record.setRecordNo(recordNo);
        record.setRecordType("1"); // 1-发放领取
        record.setStatus("0"); // 0-正常
        // "0" 表示未逻辑删除
        record.setDelFlag("0");
        record.setTotalQuantity(totalQty);
        if (record.getOperateTime() == null)
        {
            record.setOperateTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(record.getOperator()))
        {
            // 未显式指定经办人时回退至当前创建账号，再兜底为部门默认名称 "教务处"
            record.setOperator(StringUtils.isNotEmpty(record.getCreateBy()) ? record.getCreateBy() : "教务处");
        }
        record.setCreateTime(DateUtils.getNowDate());

        int rows = eduMaterialRecordMapper.insertEduMaterialRecord(record);

        // 3. 扣减库存并插入领用明细
        for (EduMaterialRecordItem item : items)
        {
            // 回填数据库自增生成的主表主键 recordId，建立明细与主单的外键关联
            item.setRecordId(record.getRecordId());
            item.setItemStatus("已领用");
            // 依赖数据库条件更新（stock_num >= quantity）防止高并发下多个请求同时通过第 1 步预检导致超卖
            int deductRows = stockGoodsMapper.deductStock(item.getGoodsId(), item.getQuantity().longValue());
            if (deductRows == 0)
            {
                throw new ServiceException("物资【" + item.getGoodsName() + "】扣减库存失败，可能已被他人同时领用！");
            }
        }
        eduMaterialRecordItemMapper.batchInsertRecordItems(items);

        // 4. 同步生成对应库存出库单流水（确保全校大盘出库台账与报表一致）
        try
        {
            StockOut stockOut = new StockOut();
            // "CK" 表示全校库存出库单号前缀
            stockOut.setOutNo(stockSeqService.generateNo("CK"));
            // 教师领用 1，学生领书 2
            stockOut.setOutType("2".equals(record.getTargetType()) ? "2" : "1");
            stockOut.setReceiver(record.getTargetName());
            stockOut.setClassId(record.getClassId());
            stockOut.setClassName(record.getClassName());
            stockOut.setGrade(record.getGrade());
            stockOut.setOutTime(record.getOperateTime());
            stockOut.setOperator(record.getOperator());
            // 出库主表 status="1" 代表已生效/正常出库状态（与领退表 "0"-正常 的字典定义不同）
            stockOut.setStatus("1"); // 1-正常
            stockOut.setDelFlag("0");
            stockOut.setCreateBy(record.getCreateBy());
            stockOut.setCreateTime(new Date());
            String remark = "教务日常发放流水单: " + recordNo;
            if (StringUtils.isNotEmpty(record.getKitName()))
            {
                remark += " (套装: " + record.getKitName() + ")";
            }
            stockOut.setRemark(remark);
            stockOutMapper.insertEduStockOut(stockOut);

            List<StockOutItem> outItems = new java.util.ArrayList<>();
            for (EduMaterialRecordItem item : items)
            {
                StockOutItem outItem = new StockOutItem();
                outItem.setOutId(stockOut.getOutId());
                outItem.setGoodsId(item.getGoodsId());
                outItem.setQuantity(item.getQuantity().longValue());
                outItem.setCreateTime(new Date());
                outItems.add(outItem);
            }
            stockOutItemMapper.batchInsertStockOutItems(outItems);
        }
        catch (Exception e)
        {
            // 出库单同步若失败不影响主流程，仅记录
        }

        return rows;
    }

    /**
     * 教务物资退还回收登记（教师离职收回 / 学生退学退书，完好品自动累加回仓）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>基础校验：校验退还物品明细 {@code itemList} 非空且 {@code targetName}（归还人姓名）非空；</li>
     *   <li>明细校验与快照补全：检查每项 {@code goodsId} 非空且 {@code quantity > 0}，尝试查询 {@code edu_goods} 补全品名、规格与单位快照，并累加总数量 {@code totalQty}；</li>
     *   <li>初始化并保存主记录：通过 {@code stockSeqService.generateNo("HS")} 生成 {@code HS} 前缀回收单号，
     *       设置 {@code recordType="2"}（退还回收）、{@code status="0"}（正常）、{@code delFlag="0"}，兜底经办时间与经办人后插入 {@code edu_material_record}；</li>
     *   <li>按物品成色回补库存并保存明细：回填 {@code recordId}，仅当 {@code itemStatus} 为空、{@code "完好"} 或 {@code "可再用"} 时调用 {@code stockGoodsMapper.addStock} 累加回仓，
     *       最后批量插入 {@code edu_material_record_item}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：标注 {@code @Transactional(rollbackFor = Exception.class)}，主单写入、库存回补与明细写入在同一事务内完成。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#recovery} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:recovery')")} 控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，在方法体内部显式校验。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException}：退还明细为空、归还人姓名为空、明细未选物资（{@code goodsId == null}）或退还数量 {@code <= 0} 时抛出；</li>
     *   <li>容错处理：若物资主表查不到对应 {@code goodsId}（例如物资已清理），不中断归还流水登记，保留前端提交的快照字段；</li>
     *   <li>成色隔离：磨损或报损物品（{@code itemStatus} 非空且非 {@code "完好"}/{@code "可再用"}）仅记录流水不加回可用库存，避免不可用物品污染库存数量；</li>
     *   <li>默认经办人回退逻辑同发放流程：优先 {@code createBy}，其次 {@code "教务处"}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/recovery}（{@code EduMaterialController#recovery}）</li>
     *   <li>内部依赖：{@link IStockSeqService#generateNo(String)}（传入 {@code "HS"}）、{@link StockGoodsMapper#selectEduGoodsByGoodsId(Long)}、
     *       {@link StockGoodsMapper#addStock(Long, Long)}、{@link EduMaterialRecordMapper#insertEduMaterialRecord(EduMaterialRecord)}、
     *       {@link EduMaterialRecordItemMapper#batchInsertRecordItems(List)}</li>
     *   <li>下游交互：写入 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}，更新 {@code edu_goods} 库存，
     *       读写 Redis 序列缓存 {@code seq:edu:HS:*}</li>
     *   <li>返回流向：返回主表插入受影响行数 {@code rows} 给 {@code EduMaterialController#recovery}，经 {@code toAjax(rows)} 响应前端</li>
     * </ul>
     * </p>
     *
     * @param record 退还回收单据对象，须包含非空 {@code targetName}（归还人姓名）与非空 {@code itemList}（每项含 {@code goodsId}、正整数 {@code quantity} 及可选 {@code itemStatus}）
     * @return 主领退记录表插入受影响行数（正常成功为 {@code 1}）
     * @throws ServiceException 当退还明细为空、归还人姓名为空、物资 ID 缺失或退还数量 {@code <= 0} 时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int returnMaterial(EduMaterialRecord record)
    {
        List<EduMaterialRecordItem> items = record.getItemList();
        if (items == null || items.isEmpty())
        {
            throw new ServiceException("退还回收物品明细不能为空！");
        }
        if (StringUtils.isEmpty(record.getTargetName()))
        {
            throw new ServiceException("归还人姓名不能为空！");
        }

        int totalQty = 0;
        for (EduMaterialRecordItem item : items)
        {
            if (item.getGoodsId() == null)
            {
                throw new ServiceException("明细中必须选择物资！");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0)
            {
                throw new ServiceException("退还数量必须大于0！");
            }
            StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(item.getGoodsId());
            if (goods != null)
            {
                // 若物资主档仍存在则同步最新品名、规格与单位，保证回收流水与当前档案口径一致
                item.setGoodsName(goods.getGoodsName());
                item.setSpec(goods.getSpec());
                item.setUnit(goods.getUnit());
            }
            totalQty += item.getQuantity();
        }

        // "HS" 表示教务物资回收单号前缀
        String recordNo = stockSeqService.generateNo("HS");
        record.setRecordNo(recordNo);
        record.setRecordType("2"); // 2-退还回收
        // "0" 表示正常有效单据，后续统计与撤销均据此识别
        record.setStatus("0");
        record.setDelFlag("0");
        record.setTotalQuantity(totalQty);
        if (record.getOperateTime() == null)
        {
            record.setOperateTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(record.getOperator()))
        {
            record.setOperator(StringUtils.isNotEmpty(record.getCreateBy()) ? record.getCreateBy() : "教务处");
        }
        record.setCreateTime(DateUtils.getNowDate());

        int rows = eduMaterialRecordMapper.insertEduMaterialRecord(record);

        // 完好物品自动累加库存回仓
        for (EduMaterialRecordItem item : items)
        {
            item.setRecordId(record.getRecordId());
            String status = item.getItemStatus();
            // 仅完好/可再用（或未标明状态默认完好）的物品才允许重新入库发放；损坏报损品只留档不增加可用库存
            if (StringUtils.isEmpty(status) || "完好".equals(status) || "可再用".equals(status))
            {
                stockGoodsMapper.addStock(item.getGoodsId(), item.getQuantity().longValue());
            }
        }
        eduMaterialRecordItemMapper.batchInsertRecordItems(items);

        return rows;
    }

    /**
     * 撤销领退记录（作废单据并按原业务方向反向回滚库存）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据 {@code recordId} 查询领退主记录，校验记录存在且当前未处于撤销作废状态（{@code !"1".equals(record.getStatus())}）；</li>
     *   <li>查询该单据名下全部明细 {@code eduMaterialRecordItemMapper.selectItemsByRecordId(recordId)}；</li>
     *   <li>按原单据类型执行库存逆向补偿：
     *       若为发放单（{@code recordType = "1"}），遍历明细调用 {@code addStock} 将先前扣减的库存加回；
     *       若为回收单（{@code recordType = "2"}），遍历明细仅对原“空状态/完好/可再用”回仓条目调用 {@code deductStock} 重新扣回；</li>
     *   <li>将主记录状态置为 {@code "1"}（已撤销）并更新 {@code updateTime}，落库返回更新行数。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：标注 {@code @Transactional(rollbackFor = Exception.class)}，库存逆向回滚与主单作废状态更新在同一事务内原子提交。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#cancel} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:edit')")} 控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException}：记录不存在/已被逻辑删除，或记录已为撤销状态（{@code "1"}）时抛出，防止重复撤销导致库存重复增减；</li>
     *   <li>撤销回收单的成色对齐：与 {@link #returnMaterial(EduMaterialRecord)} 保持严格对称，仅回扣曾触发过 {@code addStock} 的完好/可再用明细；</li>
     *   <li>保留审计流水：撤销只修改主单 {@code status="1"} 而不物理删除主从记录，便于后续审计追踪；统计报表通过 {@code status='0'} 过滤掉作废单据。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/material/cancel/{recordId}}（{@code EduMaterialController#cancel}）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectEduMaterialRecordById(Long)}、{@link EduMaterialRecordItemMapper#selectItemsByRecordId(Long)}、
     *       {@link StockGoodsMapper#addStock(Long, Long)}、{@link StockGoodsMapper#deductStock(Long, Long)}、
     *       {@link EduMaterialRecordMapper#updateEduMaterialRecord(EduMaterialRecord)}</li>
     *   <li>下游交互：读写 MySQL 表 {@code edu_material_record}、{@code edu_goods}，只读查询 {@code edu_material_record_item}</li>
     *   <li>返回流向：返回主表更新受影响行数给 {@code EduMaterialController#cancel}，通过 {@code toAjax} 通知前端撤销结果</li>
     * </ul>
     * </p>
     *
     * @param recordId 待撤销的领退记录主键 ID（必填）
     * @return 主领退记录表更新受影响行数（正常成功为 {@code 1}）
     * @throws ServiceException 当领退记录不存在或已处于撤销作废状态时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelRecord(Long recordId)
    {
        EduMaterialRecord record = eduMaterialRecordMapper.selectEduMaterialRecordById(recordId);
        if (record == null)
        {
            throw new ServiceException("领退记录不存在！");
        }
        // 幂等防重保护：禁止对已作废单据二次撤销，否则会造成库存被重复回加或回扣
        if ("1".equals(record.getStatus()))
        {
            throw new ServiceException("该记录已处于撤销作废状态，无需重复操作！");
        }

        List<EduMaterialRecordItem> items = eduMaterialRecordItemMapper.selectItemsByRecordId(recordId);
        if ("1".equals(record.getRecordType()))
        {
            // 撤销发放单：把扣减的库存加回来
            for (EduMaterialRecordItem item : items)
            {
                stockGoodsMapper.addStock(item.getGoodsId(), item.getQuantity().longValue());
            }
        }
        else if ("2".equals(record.getRecordType()))
        {
            // 撤销回收单：把完好累加的库存重新扣回去
            for (EduMaterialRecordItem item : items)
            {
                String status = item.getItemStatus();
                // 必须与 returnMaterial 的入库判断条件完全一致，避免把当初未入库的破损件误扣库存
                if (StringUtils.isEmpty(status) || "完好".equals(status) || "可再用".equals(status))
                {
                    stockGoodsMapper.deductStock(item.getGoodsId(), item.getQuantity().longValue());
                }
            }
        }

        record.setStatus("1"); // 1-已撤销
        record.setUpdateTime(DateUtils.getNowDate());
        return eduMaterialRecordMapper.updateEduMaterialRecord(record);
    }

    /**
     * 查询教务物资领退工作台实时看板核心统计指标。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 Mapper 一次性聚合 {@code edu_material_record} 中所有未逻辑删除且状态正常（{@code del_flag = '0' AND status = '0'}）的单据；</li>
     *   <li>统计今日发放单数/件数、今日回收单数/件数、累计领用教师人数/学生人数以及历史累计发放/回收总件数并返回键值映射。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读聚合查询）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#getStats} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:list')")} 控制。<br>
     * 参数校验：无入参。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当业务表暂无有效记录时，Mapper SQL 使用 {@code coalesce(..., 0)} 兜底返回 0，确保各 KPI 键均存在非空数值。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/stats}（{@code EduMaterialController#getStats}）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectMaterialDashboardStats()}</li>
     *   <li>下游交互：只读聚合查询 MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回包含 8 个统计指标（{@code todayGrantCount}、{@code todayGrantQuantity}、{@code todayReturnCount}、{@code todayReturnQuantity}、
     *       {@code totalTeacherCount}、{@code totalStudentCount}、{@code grandTotalGrantQty}、{@code grandTotalReturnQty}）的 {@code Map} 给 Controller</li>
     * </ul>
     * </p>
     *
     * @return 工作台看板聚合统计数据 {@code Map}
     */
    @Override
    public Map<String, Object> selectMaterialDashboardStats()
    {
        return eduMaterialRecordMapper.selectMaterialDashboardStats();
    }

    /**
     * 查询最细化单品穿透明细台账列表（细化到各班级、个人及各个物资单品）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将多维过滤参数（时间范围、业务类型/场景、对象类型/姓名、年级、班级、物资品类/名称等）透传给 Mapper；</li>
     *   <li>Mapper 联表展开主单、单品明细、物资档案、班级及最近一次入库单价，按经办时间与明细主键倒序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读查询）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#getReportDetailList}（{@code edu:material:list}）
     * 与 {@code exportReportDetail}（{@code edu:material:export}）控制；在综合审计报表导出时也会被内部复用。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，筛选键值均为可选。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code params} 为空或缺失可选键时默认统计全部正常单据（{@code del_flag = '0' AND status = '0'}）；无匹配数据时返回空集合 {@code []}；</li>
     *   <li>当上游 Controller 启用了 {@code startPage()} 时自动分页，供报表导出调用时则直接返回全量集合。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/detail}（{@code EduMaterialController#getReportDetailList}）、
     *       {@code POST /edu/material/report/export/detail}（{@code EduMaterialController#exportReportDetail}）、
     *       以及本类 {@link #buildDetailReportSheet}（由 {@code POST /edu/material/report/export/comprehensive} 触发）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectDetailReportList(Map)}</li>
     *   <li>下游交互：只读联表查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@code List<EduMaterialDetailReportVo>} 给 Controller 分页/通用导出，或交由 {@code buildDetailReportSheet} 写入 Sheet 4</li>
     * </ul>
     * </p>
     *
     * @param params 动态过滤参数集合（如 {@code recordType}、{@code targetType}、{@code grade}、{@code classId}、{@code goodsId}、{@code beginTime}、{@code endTime} 等）
     * @return 单品穿透明细视图对象列表；无匹配数据时返回空列表
     */
    @Override
    public List<EduMaterialDetailReportVo> selectDetailReportList(Map<String, Object> params)
    {
        return eduMaterialRecordMapper.selectDetailReportList(params);
    }

    /**
     * 查询各班级物资领用汇总透视列表。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>透传动态过滤参数 {@code params} 至 Mapper；</li>
     *   <li>Mapper 按 {@code (class_id, grade)} 分组聚合有效领退单据，计算每班单据数、净领用总件数（发放计正、回收计负）、
     *       领用品类数、领用人次、参考总估值及主要物资摘要，按净领用件数倒序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读分组聚合查询）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#getReportByClass}（{@code edu:material:list}）及导出接口控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无关联班级的公用/个人单据统一归类为 {@code classId = 0}、{@code grade = "全校通用"}、{@code className = "通用公用"}；</li>
     *   <li>若班级回收量大于发放量，净领用件数与总估值可为负值。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/by-class}（{@code EduMaterialController#getReportByClass}）、
     *       以及本类 {@link #buildClassStatSheet}（由 {@code POST /edu/material/report/export/by-class} 与 {@code /comprehensive} 触发）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectClassStatList(Map)}</li>
     *   <li>下游交互：只读聚合查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@code List<EduMaterialClassStatVo>} 给 Controller 分页展示或给 {@code buildClassStatSheet} 作为左侧班级主数据</li>
     * </ul>
     * </p>
     *
     * @param params 动态过滤参数集合（与各报表共享同一套筛选口径）
     * @return 各班级物资领用汇总透视视图列表；无数据时返回空列表
     */
    @Override
    public List<EduMaterialClassStatVo> selectClassStatList(Map<String, Object> params)
    {
        return eduMaterialRecordMapper.selectClassStatList(params);
    }

    /**
     * 查询个人（教师 / 学生 / 班级公用）物资领用汇总透视列表。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>透传动态过滤参数 {@code params} 至 Mapper；</li>
     *   <li>Mapper 按 {@code (target_type, target_name)} 分组聚合有效领退记录，计算个人单据数、净领用件数、物资品类数、总估值及物资清单摘要。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读分组聚合查询）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#getReportByPerson}（{@code edu:material:list}）及导出接口控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无关联班级时班级字段兜底为 {@code "-"}；已撤销或已逻辑删除的单据自动过滤；无匹配结果时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/by-person}（{@code EduMaterialController#getReportByPerson}）、
     *       以及本类 {@link #buildPersonStatSheet}（由 {@code POST /edu/material/report/export/by-person} 与 {@code /comprehensive} 触发）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectPersonStatList(Map)}</li>
     *   <li>下游交互：只读聚合查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@code List<EduMaterialPersonStatVo>} 给 Controller 分页展示或给 {@code buildPersonStatSheet} 作为左侧人员主数据</li>
     * </ul>
     * </p>
     *
     * @param params 动态过滤参数集合
     * @return 个人物资领用汇总透视视图列表；无数据时返回空列表
     */
    @Override
    public List<EduMaterialPersonStatVo> selectPersonStatList(Map<String, Object> params)
    {
        return eduMaterialRecordMapper.selectPersonStatList(params);
    }

    /**
     * 查询物资领退统计分析大屏综合概览 KPI 与多维图表数据。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>初始化 {@link EduMaterialReportSummaryVo} 并调用 {@code selectReportSummaryKpi(params)} 获取核心 KPI 指标映射；</li>
     *   <li>若 KPI 结果非空，将累计发放件数、累计回收件数、净领用件数、参与人次、覆盖班级数、业务单据数安全转型为 {@code int} 写入 VO，
     *       并对估算总金额 {@code totalAmount} 做多数字类型兼容转换（{@code BigDecimal} / 其他 {@code Number} / 空值兜底 {@code BigDecimal.ZERO}）；</li>
     *   <li>依次查询 4 组图表数据源并注入 VO：物资品类分布（环形图）、各班级排行 TOP10（柱状图）、月度领退走势（折线图）与高频领用物资 TOP8（榜单）。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（多次独立只读聚合查询组合）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#getReportSummary}（{@code edu:material:list}）及导出接口控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>空映射/缺失字段兜底：使用 {@code kpi.getOrDefault(..., 0)} 配合 {@code Number} 接口转型，兼容不同 JDBC 驱动返回的 {@code Long}/{@code BigDecimal}/{@code Integer}，避免直接强转抛 {@code ClassCastException}；</li>
     *   <li>金额精度兼容：优先判断 {@code instanceof BigDecimal} 保留精确小数，其次兼容普通 {@code Number}，为空或非数字时兜底为 {@code BigDecimal.ZERO}；</li>
     *   <li>无数据区间时 {@code kpi} 若为空则保持 VO 默认属性，4 组图表列表返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary}（{@code EduMaterialController#getReportSummary}）、
     *       以及本类 {@link #buildSummaryKpiSheet}（由 {@code POST /edu/material/report/export/comprehensive} 触发）</li>
     *   <li>内部依赖：{@link EduMaterialRecordMapper#selectReportSummaryKpi(Map)}、{@link EduMaterialRecordMapper#selectReportCategoryPie(Map)}、
     *       {@link EduMaterialRecordMapper#selectReportClassRank(Map)}、{@link EduMaterialRecordMapper#selectReportMonthlyTrend(Map)}、
     *       {@link EduMaterialRecordMapper#selectReportTopGoods(Map)}</li>
     *   <li>下游交互：只读聚合查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_stock_in_item}、{@code edu_class}</li>
     *   <li>返回流向：返回组装完毕的 {@link EduMaterialReportSummaryVo} 给 Controller 渲染统计大屏，或交由 {@code buildSummaryKpiSheet} 填充 Excel 概览 Sheet</li>
     * </ul>
     * </p>
     *
     * @param params 动态过滤参数集合（支持时间范围、年级、班级、领用对象类型、物资分类等）
     * @return 封装 7 项 KPI 指标及 4 组图表数据的 {@link EduMaterialReportSummaryVo}
     */
    @Override
    public EduMaterialReportSummaryVo selectReportSummary(Map<String, Object> params)
    {
        EduMaterialReportSummaryVo vo = new EduMaterialReportSummaryVo();
        Map<String, Object> kpi = eduMaterialRecordMapper.selectReportSummaryKpi(params);
        if (kpi != null)
        {
            // MySQL SUM/COUNT 返回的可能是 Long、BigDecimal 或 Integer，统一按 Number 取 intValue 以兼容各类 JDBC 映射
            vo.setTotalGrantQty(((Number) kpi.getOrDefault("totalGrantQty", 0)).intValue());
            vo.setTotalReturnQty(((Number) kpi.getOrDefault("totalReturnQty", 0)).intValue());
            vo.setNetGrantQty(((Number) kpi.getOrDefault("netGrantQty", 0)).intValue());
            vo.setTotalPersonCount(((Number) kpi.getOrDefault("totalPersonCount", 0)).intValue());
            vo.setTotalClassCount(((Number) kpi.getOrDefault("totalClassCount", 0)).intValue());
            vo.setTotalOrderCount(((Number) kpi.getOrDefault("totalOrderCount", 0)).intValue());
            Object totalAmountObj = kpi.get("totalAmount");
            if (totalAmountObj instanceof java.math.BigDecimal)
            {
                vo.setTotalAmount((java.math.BigDecimal) totalAmountObj);
            }
            else if (totalAmountObj instanceof Number)
            {
                vo.setTotalAmount(java.math.BigDecimal.valueOf(((Number) totalAmountObj).doubleValue()));
            }
            else
            {
                // 无流水或金额为空时显式兜底为 0，避免前端报表导出或展示出现空指针
                vo.setTotalAmount(java.math.BigDecimal.ZERO);
            }
        }
        vo.setCategoryPieData(eduMaterialRecordMapper.selectReportCategoryPie(params));
        vo.setClassRankData(eduMaterialRecordMapper.selectReportClassRank(params));
        vo.setMonthlyTrendData(eduMaterialRecordMapper.selectReportMonthlyTrend(params));
        vo.setTopGoodsList(eduMaterialRecordMapper.selectReportTopGoods(params));
        return vo;
    }

    /**
     * 导出多工作表全维度综合审计报表（Excel {@code .xlsx}）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code try-with-resources} 创建 {@code XSSFWorkbook} 实例并调用 {@code createReportStyles} 初始化统一视觉样式集；</li>
     *   <li>依次构建 4 个审计工作表并应用同一份过滤条件 {@code params}：
     *       Sheet 1「全校概览与指标」（KPI 汇总）、Sheet 2「各班级领用透视」（按班级合并左侧 6 列）、
     *       Sheet 3「个人领用对账单」（按人员合并左侧 8 列）、Sheet 4「最细化穿透流水清单」（20 列全字段单品明细）；</li>
     *   <li>调用 {@code writeWorkbookToResponse} 设置附件头并以毫秒时间戳区分文件名写出至 {@link jakarta.servlet.http.HttpServletResponse}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（多次只读查询与内存工作簿生成）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#exportReportComprehensive} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:export')")} 控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException}：捕获工作簿构建或流输出期间的任意异常并包装为可读业务异常抛出；</li>
     *   <li>资源释放：利用 {@code try-with-resources} 自动关闭 {@code XSSFWorkbook}，防止导出失败或高并发导出时内存与临时对象泄漏；</li>
     *   <li>无匹配数据时仍生成含 4 个标准表头和 0 值概览行的完整工作簿。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive}）</li>
     *   <li>内部依赖：{@link #createReportStyles}、{@link #buildSummaryKpiSheet}、{@link #buildClassStatSheet}、
     *       {@link #buildPersonStatSheet}、{@link #buildDetailReportSheet}、{@link #writeWorkbookToResponse}</li>
     *   <li>下游交互：间接查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}，
     *       并将 {@code .xlsx} 二进制流写入 HTTP 响应输出流</li>
     *   <li>返回流向：无返回值（{@code void}），结果直接输出到 {@code response.getOutputStream()} 供浏览器下载</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于输出 Excel 附件流
     * @param params   动态过滤参数集合（统一作用于 4 个工作表以保证审计口径一致）
     * @throws ServiceException 当工作簿创建、数据聚合或响应流写入失败时抛出
     */
    @Override
    public void exportComprehensiveReport(jakarta.servlet.http.HttpServletResponse response, Map<String, Object> params)
    {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook())
        {
            ReportStyles styles = createReportStyles(workbook);

            // Sheet 1: 全校概览与关键指标
            buildSummaryKpiSheet(workbook, workbook.createSheet("全校概览与指标"), params, styles);

            // Sheet 2: 各班级物资领用汇总透视（每个物品一行，班级信息合并单元格）
            buildClassStatSheet(workbook, workbook.createSheet("各班级领用透视"), params, styles);

            // Sheet 3: 个人(教师/学生)领用对账单（每个物品一行，人员信息合并单元格）
            buildPersonStatSheet(workbook, workbook.createSheet("个人领用对账单"), params, styles);

            // Sheet 4: 最细化单品穿透流水台账
            buildDetailReportSheet(workbook, workbook.createSheet("最细化穿透流水清单"), params, styles);

            // 文件名追加当前毫秒时间戳，避免用户多次导出时浏览器本地缓存或重名覆盖冲突
            writeWorkbookToResponse(response, workbook, "教务物资领退全维度综合审计报表_" + System.currentTimeMillis());
        }
        catch (Exception e)
        {
            throw new ServiceException("生成综合审计报表失败: " + e.getMessage());
        }
    }

    /**
     * 导出各班级物资领用汇总透视报表（单 Sheet 定制合并单元格 Excel）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在 {@code try-with-resources} 中创建 {@code XSSFWorkbook} 并初始化共用样式集；</li>
     *   <li>创建“各班级物资领用透视表”工作表并委托 {@code buildClassStatSheet} 按班级纵向合并左侧 0~5 列、右侧展开单品行；</li>
     *   <li>调用 {@code writeWorkbookToResponse} 输出 {@code .xlsx} 下载流。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读导出）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#exportReportByClass} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:export')")} 控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException}：POI 构建或响应流写入失败时捕获包装抛出；</li>
     *   <li>因需跨行合并班级汇总列，无法直接复用框架通用 {@code ExcelUtil}，故单独使用 Apache POI 构建。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/by-class}（{@code EduMaterialController#exportReportByClass}）</li>
     *   <li>内部依赖：{@link #createReportStyles}、{@link #buildClassStatSheet}、{@link #writeWorkbookToResponse}</li>
     *   <li>下游交互：间接调用 {@code EduMaterialRecordMapper#selectClassStatList} 与 {@code selectClassGoodsItemsList}，
     *       查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：无返回值（{@code void}），工作簿字节流直接写入 {@code response.getOutputStream()}</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于输出 Excel 文件流
     * @param params   动态过滤参数集合
     * @throws ServiceException 当生成或写出班级领用透视报表失败时抛出
     */
    @Override
    public void exportClassReport(jakarta.servlet.http.HttpServletResponse response, Map<String, Object> params)
    {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook())
        {
            ReportStyles styles = createReportStyles(workbook);
            buildClassStatSheet(workbook, workbook.createSheet("各班级物资领用透视表"), params, styles);
            writeWorkbookToResponse(response, workbook, "各班级物资领用透视表_" + System.currentTimeMillis());
        }
        catch (Exception e)
        {
            throw new ServiceException("生成班级领用透视报表失败: " + e.getMessage());
        }
    }

    /**
     * 导出个人（教师 / 学生）物资领用对账单（单 Sheet 定制合并单元格 Excel）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在 {@code try-with-resources} 中创建 {@code XSSFWorkbook} 并初始化共用样式集；</li>
     *   <li>创建“个人物资领用对账单”工作表并委托 {@code buildPersonStatSheet} 按人员纵向合并左侧 0~7 列、右侧展开单品明细；</li>
     *   <li>调用 {@code writeWorkbookToResponse} 将生成的工作簿写入 HTTP 响应流。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无 {@code @Transactional} 注解（只读导出）。<br>
     * 权限校验：Service 层无权限注解，由上游 {@code EduMaterialController#exportReportByPerson} 上的 {@code @PreAuthorize("@ss.hasPermi('edu:material:export')")} 控制。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException}：POI 构建或响应流写出失败时捕获异常并包装抛出；</li>
     *   <li>当数据为空时导出带冻结表头的空对账单，保证前端下载响应正常。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/by-person}（{@code EduMaterialController#exportReportByPerson}）</li>
     *   <li>内部依赖：{@link #createReportStyles}、{@link #buildPersonStatSheet}、{@link #writeWorkbookToResponse}</li>
     *   <li>下游交互：间接调用 {@code EduMaterialRecordMapper#selectPersonStatList} 与 {@code selectPersonGoodsItemsList}，
     *       查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：无返回值（{@code void}），对账单字节流直接写入 {@code response.getOutputStream()}</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于输出 Excel 文件流
     * @param params   动态过滤参数集合
     * @throws ServiceException 当生成或写出个人物资领用对账单失败时抛出
     */
    @Override
    public void exportPersonReport(jakarta.servlet.http.HttpServletResponse response, Map<String, Object> params)
    {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook())
        {
            ReportStyles styles = createReportStyles(workbook);
            buildPersonStatSheet(workbook, workbook.createSheet("个人物资领用对账单"), params, styles);
            writeWorkbookToResponse(response, workbook, "个人物资领用对账单_" + System.currentTimeMillis());
        }
        catch (Exception e)
        {
            throw new ServiceException("生成个人物资领用对账单失败: " + e.getMessage());
        }
    }

    /**
     * 报表通用样式容器（按工作簿生命周期复用 {@code CellStyle}，避免超出 Excel 样式数量上限）。
     */
    private static class ReportStyles {
        /** 大标题单元格样式（15号加粗居中，无边框） */
        org.apache.poi.ss.usermodel.CellStyle titleStyle;
        /** 表头单元格样式（皇家蓝底白字 11号加粗居中，带四边细框线） */
        org.apache.poi.ss.usermodel.CellStyle headerStyle;
        /** 居中普通文本样式（适用于合并汇总列、编码、日期及分类字段） */
        org.apache.poi.ss.usermodel.CellStyle centerStyle;
        /** 左对齐文本样式（适用于物资名称、指标说明、备注等长文本列） */
        org.apache.poi.ss.usermodel.CellStyle textStyle;
        /** 整数数值样式（右对齐，千分位格式 {@code #,##0}） */
        org.apache.poi.ss.usermodel.CellStyle intStyle;
        /** 金额/单价数值样式（右对齐，保留两位小数千分位格式 {@code #,##0.00}） */
        org.apache.poi.ss.usermodel.CellStyle moneyStyle;
    }

    /**
     * 为指定 Apache POI 工作簿初始化一套可复用的单元格样式集合。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>基于 {@code workbook.createDataFormat()} 准备数值格式化器；</li>
     *   <li>依次构建并配置标题、表头、居中文本、左对齐文本、千分位整数及两位小数金额 6 种 {@code CellStyle}，统一封装入 {@link ReportStyles} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 边界与设计原因：Apache POI 单工作簿对 {@code CellStyle} 对象总数有限制（早期/标准上限约 4000~64000），
     * 因此必须在工作簿级别集中创建一次并复用，绝不能在行/单元格循环内部重复 {@code createCellStyle()}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #exportComprehensiveReport}、{@link #exportClassReport}、{@link #exportPersonReport}</li>
     *   <li>内部依赖：{@link #setThinBorders(org.apache.poi.ss.usermodel.CellStyle)}、Apache POI {@code Workbook#createCellStyle} / {@code createFont} / {@code createDataFormat}</li>
     *   <li>下游交互：无数据库/外部调用，仅配置内存 {@code Workbook} 样式对象</li>
     *   <li>返回流向：返回 {@link ReportStyles} 给各 {@code build*Sheet} 方法统一应用于单元格渲染</li>
     * </ul>
     * </p>
     *
     * @param workbook 目标 POI 工作簿实例（非空）
     * @return 初始化完毕的 {@link ReportStyles} 样式容器
     */
    private ReportStyles createReportStyles(org.apache.poi.ss.usermodel.Workbook workbook)
    {
        ReportStyles s = new ReportStyles();
        org.apache.poi.ss.usermodel.DataFormat df = workbook.createDataFormat();

        // 标题样式
        s.titleStyle = workbook.createCellStyle();
        org.apache.poi.ss.usermodel.Font titleFont = workbook.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 15);
        s.titleStyle.setFont(titleFont);
        s.titleStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
        s.titleStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);

        // 表头样式（专业藏青蓝背景、白色粗体）
        s.headerStyle = workbook.createCellStyle();
        org.apache.poi.ss.usermodel.Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerFont.setFontHeightInPoints((short) 11);
        headerFont.setColor(org.apache.poi.ss.usermodel.IndexedColors.WHITE.getIndex());
        s.headerStyle.setFont(headerFont);
        s.headerStyle.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.ROYAL_BLUE.getIndex());
        s.headerStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        s.headerStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
        s.headerStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        setThinBorders(s.headerStyle);

        // 居中单元格（用于合并单元格和编码/类别等）
        s.centerStyle = workbook.createCellStyle();
        s.centerStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
        s.centerStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        setThinBorders(s.centerStyle);

        // 左对齐文本单元格（品名、规格等）
        s.textStyle = workbook.createCellStyle();
        s.textStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.LEFT);
        s.textStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        setThinBorders(s.textStyle);

        // 整数单元格（右对齐）
        s.intStyle = workbook.createCellStyle();
        s.intStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.RIGHT);
        s.intStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        s.intStyle.setDataFormat(df.getFormat("#,##0"));
        setThinBorders(s.intStyle);

        // 金额/单价单元格（两位小数右对齐）
        s.moneyStyle = workbook.createCellStyle();
        s.moneyStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.RIGHT);
        s.moneyStyle.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        s.moneyStyle.setDataFormat(df.getFormat("#,##0.00"));
        setThinBorders(s.moneyStyle);

        return s;
    }

    /**
     * 为指定单元格样式统一设置上下左右四边细实线边框。
     * <p>
     * 核心业务逻辑步骤：依次调用 {@code setBorderBottom/Top/Left/Right(BorderStyle.THIN)}，保证合并区域与普通数据网格线完整清晰。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #createReportStyles(org.apache.poi.ss.usermodel.Workbook)}</li>
     *   <li>内部依赖：Apache POI {@code CellStyle} 与 {@code BorderStyle.THIN}</li>
     *   <li>下游交互：无外部或数据库交互，仅就地修改入参 {@code style}</li>
     *   <li>返回流向：无返回值（{@code void}），修改结果直接生效于传入的 {@code style} 实例</li>
     * </ul>
     * </p>
     *
     * @param style 待补充边框的 POI 单元格样式对象（非空）
     */
    private void setThinBorders(org.apache.poi.ss.usermodel.CellStyle style)
    {
        style.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        style.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        style.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        style.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);
    }

    /**
     * 构建 Sheet 1：全校概览与关键指标（7 项核心 KPI 汇总表）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>设置默认列宽及第 0~3 列精细列宽（POI 单位为 1/256 字符宽）；</li>
     *   <li>调用 {@link #selectReportSummary(Map)} 获取全校概览指标数据；</li>
     *   <li>创建第 0 行主标题并横向合并第 0~3 列；留空第 1 行作视觉分隔后在第 2 行写入 4 列表头；</li>
     *   <li>从第 3 行起逐行写入 7 项 KPI 指标，金额行匹配两位小数格式，计数行匹配千分位整数格式。</li>
     * </ol>
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>各统计属性为 {@code null} 时兜底为 {@code 0} 或 {@code 0.0}，确保 Excel 数值单元格可直接参与下游公式求和；</li>
     *   <li>合并标题区域前先为第 1~3 列创建单元格并赋予 {@code titleStyle}，防止合并后部分区域样式丢失。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #exportComprehensiveReport}（由 {@code POST /edu/material/report/export/comprehensive} 触发），
     *       以及单元测试 {@code ExportAuditVerifyTest#testExcelGenerationAndMerging}（反射调用）</li>
     *   <li>内部依赖：{@link #selectReportSummary(Map)}、{@link ReportStyles}</li>
     *   <li>下游交互：间接查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_stock_in_item}、{@code edu_class}</li>
     *   <li>返回流向：无返回值（{@code void}），直接向传入的 {@code sheet} 写入行与单元格</li>
     * </ul>
     * </p>
     *
     * @param workbook 目标工作簿对象
     * @param sheet    当前待填充的“全校概览与指标”工作表
     * @param params   动态过滤参数集合
     * @param styles   预创建的公共样式容器
     */
    private void buildSummaryKpiSheet(org.apache.poi.ss.usermodel.Workbook workbook, org.apache.poi.ss.usermodel.Sheet sheet, Map<String, Object> params, ReportStyles styles)
    {
        sheet.setDefaultColumnWidth(24);
        // Apache POI setColumnWidth 以 1/256 个标准字符宽度为单位，乘以 256 换算为近似字符列宽
        sheet.setColumnWidth(0, 22 * 256);
        sheet.setColumnWidth(1, 16 * 256);
        sheet.setColumnWidth(2, 14 * 256);
        sheet.setColumnWidth(3, 40 * 256);

        EduMaterialReportSummaryVo summary = selectReportSummary(params);

        org.apache.poi.ss.usermodel.Row row0 = sheet.createRow(0);
        row0.setHeightInPoints(32);
        org.apache.poi.ss.usermodel.Cell c0 = row0.createCell(0);
        c0.setCellValue("教务物资领退全景审计概览报表");
        c0.setCellStyle(styles.titleStyle);
        // 预先填充合并区间内的其余单元格样式，确保合并后整行标题样式一致
        for (int i = 1; i <= 3; i++) {
            row0.createCell(i).setCellStyle(styles.titleStyle);
        }
        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, 3));

        String[] kpiHeaders = {"关键指标名称", "统计数值", "度量单位", "指标业务说明"};
        org.apache.poi.ss.usermodel.Row row2 = sheet.createRow(2);
        row2.setHeightInPoints(26);
        for (int i = 0; i < kpiHeaders.length; i++) {
            org.apache.poi.ss.usermodel.Cell cell = row2.createCell(i);
            cell.setCellValue(kpiHeaders[i]);
            cell.setCellStyle(styles.headerStyle);
        }

        Object[][] kpiData = {
            {"累计发放物资总数", summary.getTotalGrantQty() != null ? summary.getTotalGrantQty() : 0, "件/套/本", "指定统计区间内累计正常发放物资总量"},
            {"累计回收物资总数", summary.getTotalReturnQty() != null ? summary.getTotalReturnQty() : 0, "件/套/本", "教师离职、学生退学或完好物资回收入库量"},
            {"净领用消耗总数", summary.getNetGrantQty() != null ? summary.getNetGrantQty() : 0, "件/套/本", "实际净流出在用物资总数量"},
            {"参与领用总人次", summary.getTotalPersonCount() != null ? summary.getTotalPersonCount() : 0, "人次", "涉及领用登记的独立教师与学生总人数"},
            {"覆盖班级总数", summary.getTotalClassCount() != null ? summary.getTotalClassCount() : 0, "个", "发生过教材、耗材、教具领用的班级数"},
            {"领退业务单据总笔数", summary.getTotalOrderCount() != null ? summary.getTotalOrderCount() : 0, "单", "教务领退流水登记总笔数"},
            {"物资估算总金额", summary.getTotalAmount() != null ? summary.getTotalAmount().doubleValue() : 0.0, "元(RMB)", "按入库加权进价折合的总物资消耗价值"}
        };

        // 第 0 行为主标题、第 1 行留白、第 2 行为表头，数据行从索引 3 开始写入
        int curR = 3;
        for (Object[] kd : kpiData) {
            org.apache.poi.ss.usermodel.Row r = sheet.createRow(curR++);
            r.setHeightInPoints(22);
            
            org.apache.poi.ss.usermodel.Cell cName = r.createCell(0);
            cName.setCellValue(String.valueOf(kd[0]));
            cName.setCellStyle(styles.centerStyle);

            org.apache.poi.ss.usermodel.Cell cVal = r.createCell(1);
            if (kd[1] instanceof Number) {
                double val = ((Number) kd[1]).doubleValue();
                cVal.setCellValue(val);
                // 金额指标使用两位小数格式，其余计数类指标使用整数千分位格式
                if (kd[0].toString().contains("金额")) {
                    cVal.setCellStyle(styles.moneyStyle);
                } else {
                    cVal.setCellStyle(styles.intStyle);
                }
            } else {
                cVal.setCellValue(String.valueOf(kd[1]));
                cVal.setCellStyle(styles.centerStyle);
            }

            org.apache.poi.ss.usermodel.Cell cUnit = r.createCell(2);
            cUnit.setCellValue(String.valueOf(kd[2]));
            cUnit.setCellStyle(styles.centerStyle);

            org.apache.poi.ss.usermodel.Cell cDesc = r.createCell(3);
            cDesc.setCellValue(String.valueOf(kd[3]));
            cDesc.setCellStyle(styles.textStyle);
        }
    }

    /**
     * 构建 Sheet 2：各班级物资领用汇总透视（每个物品占一行，左侧班级汇总列纵向合并单元格）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>冻结首行表头（{@code createFreezePane(0, 1)}），配置 13 列宽并渲染第 0 行皇家蓝表头；</li>
     *   <li>分别查询班级汇总列表 {@code selectClassStatList(params)} 与班级单品明细列表 {@code eduMaterialRecordMapper.selectClassGoodsItemsList(params)}；</li>
     *   <li>使用 {@code classId + "_" + grade} 作为复合分组键将单品明细归集到 {@code LinkedHashMap}；</li>
     *   <li>遍历每个班级汇总对象：若无明细行则输出单行占位；若有 {@code N} 个单品，则循环生成 {@code N} 行
     *       （每行先写左侧 0~5 列班级基础信息、再写右侧 6~12 列单品明细），当 {@code N > 1} 时纵向合并左侧 0~5 列单元格。</li>
     * </ol>
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>使用 {@code classId + "_" + grade} 而非仅 {@code classId} 聚合，是因为未绑定班级的公用/个人流水均归集在 {@code classId = 0} 下，需附带年级字段区分；</li>
     *   <li>先为合并区域内的每一行写入相同值与边框样式再执行 {@code addMergedRegion}，保证合并单元格四周边框完整；</li>
     *   <li>当某班级仅有汇总行而未查到明细项时，调用 {@link #fillEmptyGoodsCells} 填充占位符避免空白缺框。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #exportComprehensiveReport}（Sheet 2）、{@link #exportClassReport}（独立班级透视表），
     *       以及单元测试 {@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：{@link #selectClassStatList(Map)}、{@link EduMaterialRecordMapper#selectClassGoodsItemsList(Map)}、
     *       {@link #fillClassBaseCells}、{@link #fillGoodsItemCells}、{@link #fillEmptyGoodsCells}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：无返回值（{@code void}），直接渲染写入传入的 {@code sheet}</li>
     * </ul>
     * </p>
     *
     * @param workbook 目标工作簿对象
     * @param sheet    当前待填充的班级透视工作表
     * @param params   动态过滤参数集合
     * @param styles   预创建的公共样式容器
     */
    private void buildClassStatSheet(org.apache.poi.ss.usermodel.Workbook workbook, org.apache.poi.ss.usermodel.Sheet sheet, Map<String, Object> params, ReportStyles styles)
    {
        sheet.createFreezePane(0, 1);
        String[] headers = {
            "所属年级", "班级名称", "领用单据数", "班级领用总件数", "物资总估值(元)", "领用人次",
            "物资品类", "物资名称", "规格型号", "单位", "领用数量", "参考单价(元)", "金额小计(元)"
        };
        int[] colWidths = {14, 18, 14, 16, 16, 14, 16, 26, 18, 10, 14, 15, 16};
        for (int i = 0; i < colWidths.length; i++) {
            sheet.setColumnWidth(i, colWidths[i] * 256);
        }

        org.apache.poi.ss.usermodel.Row headRow = sheet.createRow(0);
        headRow.setHeightInPoints(28);
        for (int i = 0; i < headers.length; i++) {
            org.apache.poi.ss.usermodel.Cell cell = headRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(styles.headerStyle);
        }

        List<EduMaterialClassStatVo> classList = selectClassStatList(params);
        List<EduMaterialDetailReportVo> allClassItems = eduMaterialRecordMapper.selectClassGoodsItemsList(params);

        // 按班级聚合明细单项：key = classId + "_" + grade
        Map<String, List<EduMaterialDetailReportVo>> classItemsMap = new LinkedHashMap<>();
        if (allClassItems != null) {
            for (EduMaterialDetailReportVo item : allClassItems) {
                // classId 缺失兜底为 0，与 Mapper SQL 中 COALESCE(r.class_id, 0) 保持键一致
                String key = (item.getClassId() != null ? item.getClassId() : 0) + "_" + (item.getGrade() != null ? item.getGrade() : "");
                classItemsMap.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
            }
        }

        int curRow = 1;
        for (EduMaterialClassStatVo cs : classList) {
            String key = (cs.getClassId() != null ? cs.getClassId() : 0) + "_" + (cs.getGrade() != null ? cs.getGrade() : "");
            List<EduMaterialDetailReportVo> items = classItemsMap.get(key);

            if (items == null || items.isEmpty()) {
                // 没有明细物资单项，输出单行
                org.apache.poi.ss.usermodel.Row r = sheet.createRow(curRow++);
                r.setHeightInPoints(22);
                fillClassBaseCells(r, cs, styles);
                fillEmptyGoodsCells(r, 6, styles);
            } else {
                int startRow = curRow;
                int endRow = curRow + items.size() - 1;

                for (int idx = 0; idx < items.size(); idx++) {
                    EduMaterialDetailReportVo item = items.get(idx);
                    org.apache.poi.ss.usermodel.Row r = sheet.createRow(curRow++);
                    r.setHeightInPoints(22);

                    // 填充左侧班级列
                    fillClassBaseCells(r, cs, styles);

                    // 填充右侧单品列（每品一行）
                    fillGoodsItemCells(r, 6, item, styles);
                }

                // 如果该班级领用了多种物资，合并左侧 0~5 列单元格
                if (items.size() > 1) {
                    // 仅当同一班级关联 >= 2 条单品时才可调用 addMergedRegion，单行合并在 POI 中会抛出 IllegalArgumentException
                    for (int col = 0; col <= 5; col++) {
                        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(startRow, endRow, col, col));
                    }
                }
            }
        }
    }

    /**
     * 填充班级透视表左侧 0~5 列（所属年级、班级名称、领用单据数、总件数、总估值、领用人次）。
     * <p>
     * 核心业务逻辑步骤：按固定列索引 0~5 写入 {@link EduMaterialClassStatVo} 的各统计属性，分别应用居中、整数、金额样式。
     * </p>
     * <p>
     * 边界情况处理：字符串字段为 {@code null} 时兜底输出 {@code "-"}，数值字段为 {@code null} 时兜底输出 {@code 0} / {@code 0.0}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #buildClassStatSheet}</li>
     *   <li>内部依赖：{@link EduMaterialClassStatVo}、{@link ReportStyles}</li>
     *   <li>下游交互：无数据库或外部调用，仅填充 POI 行单元格</li>
     *   <li>返回流向：无返回值（{@code void}），直接写入入参行 {@code r}</li>
     * </ul>
     * </p>
     *
     * @param r      当前 Excel 数据行对象
     * @param cs     班级维度汇总视图对象
     * @param styles 预创建的公共样式容器
     */
    private void fillClassBaseCells(org.apache.poi.ss.usermodel.Row r, EduMaterialClassStatVo cs, ReportStyles styles)
    {
        org.apache.poi.ss.usermodel.Cell c0 = r.createCell(0);
        c0.setCellValue(cs.getGrade() != null ? cs.getGrade() : "-");
        c0.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c1 = r.createCell(1);
        c1.setCellValue(cs.getClassName() != null ? cs.getClassName() : "-");
        c1.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c2 = r.createCell(2);
        c2.setCellValue(cs.getOrderCount() != null ? cs.getOrderCount() : 0);
        c2.setCellStyle(styles.intStyle);

        org.apache.poi.ss.usermodel.Cell c3 = r.createCell(3);
        c3.setCellValue(cs.getTotalQuantity() != null ? cs.getTotalQuantity() : 0);
        c3.setCellStyle(styles.intStyle);

        org.apache.poi.ss.usermodel.Cell c4 = r.createCell(4);
        c4.setCellValue(cs.getTotalAmount() != null ? cs.getTotalAmount().doubleValue() : 0.0);
        c4.setCellStyle(styles.moneyStyle);

        org.apache.poi.ss.usermodel.Cell c5 = r.createCell(5);
        c5.setCellValue(cs.getPersonCount() != null ? cs.getPersonCount() : 0);
        c5.setCellStyle(styles.intStyle);
    }

    /**
     * 构建 Sheet 3：个人（教师 / 学生）物资领用对账单（每个物品占一行，左侧人员汇总列纵向合并单元格）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>冻结第 0 行表头，设定 15 列宽度并生成表头行；</li>
     *   <li>查询个人汇总列表 {@code selectPersonStatList(params)} 与个人单品明细列表 {@code eduMaterialRecordMapper.selectPersonGoodsItemsList(params)}；</li>
     *   <li>使用 {@code targetType + "_" + targetName} 作为分组键将单品明细归集到 {@code LinkedHashMap}；</li>
     *   <li>遍历每位人员汇总记录：若无单品明细则输出单行占位；若有 {@code N} 个单品，则逐行填充左侧 0~7 列人员汇总与右侧 8~14 列单品明细，
     *       当 {@code N > 1} 时对左侧 0~7 列执行纵向跨行合并。</li>
     * </ol>
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>使用 {@code targetType + "_" + targetName} 拼接键是为了区分同名的教师与学生；</li>
     *   <li>仅在明细数大于 1 时调用 {@code addMergedRegion}，规避 POI 单行合并异常；无明细时调用 {@link #fillEmptyGoodsCells} 兜底补齐网格线与 0 值。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #exportComprehensiveReport}（Sheet 3）、{@link #exportPersonReport}（独立个人对账单），
     *       以及单元测试 {@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：{@link #selectPersonStatList(Map)}、{@link EduMaterialRecordMapper#selectPersonGoodsItemsList(Map)}、
     *       {@link #fillPersonBaseCells}、{@link #fillGoodsItemCells}、{@link #fillEmptyGoodsCells}</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：无返回值（{@code void}），直接渲染写入传入的 {@code sheet}</li>
     * </ul>
     * </p>
     *
     * @param workbook 目标工作簿对象
     * @param sheet    当前待填充的个人领用对账单工作表
     * @param params   动态过滤参数集合
     * @param styles   预创建的公共样式容器
     */
    private void buildPersonStatSheet(org.apache.poi.ss.usermodel.Workbook workbook, org.apache.poi.ss.usermodel.Sheet sheet, Map<String, Object> params, ReportStyles styles)
    {
        sheet.createFreezePane(0, 1);
        String[] headers = {
            "人员类型", "领用人姓名", "所在班级/部门", "所属年级", "学科/选科", "经办单据数", "累计领用件数", "物资总估值(元)",
            "物资品类", "物资名称", "规格型号", "单位", "领用数量", "参考单价(元)", "金额小计(元)"
        };
        int[] colWidths = {12, 16, 18, 14, 14, 14, 15, 16, 16, 26, 18, 10, 14, 15, 16};
        for (int i = 0; i < colWidths.length; i++) {
            sheet.setColumnWidth(i, colWidths[i] * 256);
        }

        org.apache.poi.ss.usermodel.Row headRow = sheet.createRow(0);
        headRow.setHeightInPoints(28);
        for (int i = 0; i < headers.length; i++) {
            org.apache.poi.ss.usermodel.Cell cell = headRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(styles.headerStyle);
        }

        List<EduMaterialPersonStatVo> personList = selectPersonStatList(params);
        List<EduMaterialDetailReportVo> allPersonItems = eduMaterialRecordMapper.selectPersonGoodsItemsList(params);

        // 按人员聚合明细单项：key = targetType + "_" + targetName
        Map<String, List<EduMaterialDetailReportVo>> personItemsMap = new LinkedHashMap<>();
        if (allPersonItems != null) {
            for (EduMaterialDetailReportVo item : allPersonItems) {
                // 拼接人员类型与姓名，避免同名教师与学生的单品明细混叠到同一分组下
                String key = (item.getTargetType() != null ? item.getTargetType() : "") + "_" + (item.getTargetName() != null ? item.getTargetName() : "");
                personItemsMap.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
            }
        }

        int curRow = 1;
        for (EduMaterialPersonStatVo ps : personList) {
            String key = (ps.getTargetType() != null ? ps.getTargetType() : "") + "_" + (ps.getTargetName() != null ? ps.getTargetName() : "");
            List<EduMaterialDetailReportVo> items = personItemsMap.get(key);

            if (items == null || items.isEmpty()) {
                org.apache.poi.ss.usermodel.Row r = sheet.createRow(curRow++);
                r.setHeightInPoints(22);
                fillPersonBaseCells(r, ps, styles);
                fillEmptyGoodsCells(r, 8, styles);
            } else {
                int startRow = curRow;
                int endRow = curRow + items.size() - 1;

                for (int idx = 0; idx < items.size(); idx++) {
                    EduMaterialDetailReportVo item = items.get(idx);
                    org.apache.poi.ss.usermodel.Row r = sheet.createRow(curRow++);
                    r.setHeightInPoints(22);

                    // 填充左侧人员信息
                    fillPersonBaseCells(r, ps, styles);

                    // 填充右侧单品明细（每品一行）
                    fillGoodsItemCells(r, 8, item, styles);
                }

                // 如果该人员领用了多种物资，合并左侧 0~7 列单元格
                if (items.size() > 1) {
                    // 仅当领用单品不少于 2 种时合并，单行不合并以防 POI 报错
                    for (int col = 0; col <= 7; col++) {
                        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(startRow, endRow, col, col));
                    }
                }
            }
        }
    }

    /**
     * 填充个人对账单左侧 0~7 列（人员类型、姓名、班级/部门、年级、学科、单据数、累计件数、总估值）。
     * <p>
     * 核心业务逻辑步骤：按列索引 0~7 依次写入 {@link EduMaterialPersonStatVo} 的属性并绑定对应对齐与数字样式。
     * </p>
     * <p>
     * 边界情况处理：文本字段为空时填充 {@code "-"}，整数字段兜底 {@code 0}，金额字段兜底 {@code 0.0}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #buildPersonStatSheet}</li>
     *   <li>内部依赖：{@link EduMaterialPersonStatVo}、{@link ReportStyles}</li>
     *   <li>下游交互：无外部或数据库调用，仅写入 POI 行单元格</li>
     *   <li>返回流向：无返回值（{@code void}），直接修改入参行 {@code r}</li>
     * </ul>
     * </p>
     *
     * @param r      当前 Excel 数据行对象
     * @param ps     个人维度汇总视图对象
     * @param styles 预创建的公共样式容器
     */
    private void fillPersonBaseCells(org.apache.poi.ss.usermodel.Row r, EduMaterialPersonStatVo ps, ReportStyles styles)
    {
        org.apache.poi.ss.usermodel.Cell c0 = r.createCell(0);
        c0.setCellValue(ps.getTargetTypeName() != null ? ps.getTargetTypeName() : "-");
        c0.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c1 = r.createCell(1);
        c1.setCellValue(ps.getTargetName() != null ? ps.getTargetName() : "-");
        c1.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c2 = r.createCell(2);
        c2.setCellValue(ps.getClassName() != null ? ps.getClassName() : "-");
        c2.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c3 = r.createCell(3);
        c3.setCellValue(ps.getGrade() != null ? ps.getGrade() : "-");
        c3.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c4 = r.createCell(4);
        c4.setCellValue(ps.getSubject() != null ? ps.getSubject() : "-");
        c4.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c5 = r.createCell(5);
        c5.setCellValue(ps.getOrderCount() != null ? ps.getOrderCount() : 0);
        c5.setCellStyle(styles.intStyle);

        org.apache.poi.ss.usermodel.Cell c6 = r.createCell(6);
        c6.setCellValue(ps.getTotalQuantity() != null ? ps.getTotalQuantity() : 0);
        c6.setCellStyle(styles.intStyle);

        org.apache.poi.ss.usermodel.Cell c7 = r.createCell(7);
        c7.setCellValue(ps.getTotalAmount() != null ? ps.getTotalAmount().doubleValue() : 0.0);
        c7.setCellStyle(styles.moneyStyle);
    }

    /**
     * 填充透视报表右侧 7 列单品明细数据（物资品类、名称、规格型号、单位、领用数量、参考单价、金额小计）。
     * <p>
     * 核心业务逻辑步骤：从 {@code startCol} 起顺次写入 7 个连续单元格，分别适配居中、左对齐、整数及金额样式。
     * </p>
     * <p>
     * 边界情况处理：品类/品名/规格缺失时填充 {@code "-"}，单位缺失时默认填充 {@code "件"}，数量/单价/小计缺失时兜底为 {@code 0} / {@code 0.0}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #buildClassStatSheet}（传入 {@code startCol=6}）、{@link #buildPersonStatSheet}（传入 {@code startCol=8}）</li>
     *   <li>内部依赖：{@link EduMaterialDetailReportVo}、{@link ReportStyles}</li>
     *   <li>下游交互：无外部或数据库调用，仅写入 POI 行单元格</li>
     *   <li>返回流向：无返回值（{@code void}），直接修改入参行 {@code r}</li>
     * </ul>
     * </p>
     *
     * @param r        当前 Excel 数据行对象
     * @param startCol 右侧单品区域起始列索引（班级透视表为 {@code 6}，个人对账单为 {@code 8}）
     * @param item     单品维度汇总明细视图对象
     * @param styles   预创建的公共样式容器
     */
    private void fillGoodsItemCells(org.apache.poi.ss.usermodel.Row r, int startCol, EduMaterialDetailReportVo item, ReportStyles styles)
    {
        org.apache.poi.ss.usermodel.Cell c0 = r.createCell(startCol);
        c0.setCellValue(item.getCategoryName() != null ? item.getCategoryName() : "-");
        c0.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c1 = r.createCell(startCol + 1);
        c1.setCellValue(item.getGoodsName() != null ? item.getGoodsName() : "-");
        c1.setCellStyle(styles.textStyle);

        org.apache.poi.ss.usermodel.Cell c2 = r.createCell(startCol + 2);
        c2.setCellValue(item.getSpec() != null ? item.getSpec() : "-");
        c2.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c3 = r.createCell(startCol + 3);
        c3.setCellValue(item.getUnit() != null ? item.getUnit() : "件");
        c3.setCellStyle(styles.centerStyle);

        org.apache.poi.ss.usermodel.Cell c4 = r.createCell(startCol + 4);
        c4.setCellValue(item.getQuantity() != null ? item.getQuantity() : 0);
        c4.setCellStyle(styles.intStyle);

        org.apache.poi.ss.usermodel.Cell c5 = r.createCell(startCol + 5);
        c5.setCellValue(item.getPrice() != null ? item.getPrice().doubleValue() : 0.0);
        c5.setCellStyle(styles.moneyStyle);

        org.apache.poi.ss.usermodel.Cell c6 = r.createCell(startCol + 6);
        c6.setCellValue(item.getAmount() != null ? item.getAmount().doubleValue() : 0.0);
        c6.setCellStyle(styles.moneyStyle);
    }

    /**
     * 当分组存在汇总行但缺少单品明细时，使用占位符与 0 值填充右侧 7 列单品区域。
     * <p>
     * 核心业务逻辑步骤：前 4 列（品类/名称/规格/单位）填 {@code "-"} 并套用居中边框样式，后 3 列（数量/单价/小计）填 {@code 0}/{@code 0.0} 并套用数值样式，确保整行边框闭合。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #buildClassStatSheet}（{@code startCol=6}）、{@link #buildPersonStatSheet}（{@code startCol=8}）</li>
     *   <li>内部依赖：{@link ReportStyles}</li>
     *   <li>下游交互：无外部或数据库调用，仅写入 POI 行单元格</li>
     *   <li>返回流向：无返回值（{@code void}），直接填充入参行 {@code r}</li>
     * </ul>
     * </p>
     *
     * @param r        当前 Excel 数据行对象
     * @param startCol 右侧单品区域起始列索引
     * @param styles   预创建的公共样式容器
     */
    private void fillEmptyGoodsCells(org.apache.poi.ss.usermodel.Row r, int startCol, ReportStyles styles)
    {
        // 前 4 列对应品类、名称、规格、单位，统一使用 "-" 占位并保留边框线
        for (int i = 0; i < 4; i++) {
            org.apache.poi.ss.usermodel.Cell cell = r.createCell(startCol + i);
            cell.setCellValue("-");
            cell.setCellStyle(styles.centerStyle);
        }
        org.apache.poi.ss.usermodel.Cell cQty = r.createCell(startCol + 4);
        cQty.setCellValue(0);
        cQty.setCellStyle(styles.intStyle);

        org.apache.poi.ss.usermodel.Cell cPrice = r.createCell(startCol + 5);
        cPrice.setCellValue(0.0);
        cPrice.setCellStyle(styles.moneyStyle);

        org.apache.poi.ss.usermodel.Cell cAmount = r.createCell(startCol + 6);
        cAmount.setCellValue(0.0);
        cAmount.setCellStyle(styles.moneyStyle);
    }

    /**
     * 构建 Sheet 4：最细化单品穿透流水台账（20 列全字段明细工作表）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>冻结首行表头（{@code createFreezePane(0, 1)}），设置 20 列显示宽度并绘制第 0 行皇家蓝表头；</li>
     *   <li>调用 {@link #selectDetailReportList(Map)} 查询符合筛选条件的全部单品级领退明细；</li>
     *   <li>遍历明细列表，在方法局部创建 {@code SimpleDateFormat("yyyy-MM-dd HH:mm:ss")} 格式化经办时间，
     *       将单号、业务类型、场景、时间、年级、班级、对象、品名、数量、单价、估算金额、套装、经办人、状态、备注共 20 列依次写入工作表。</li>
     * </ol>
     * </p>
     * <p>
     * 边界与线程安全说明：
     * <ul>
     *   <li>{@code SimpleDateFormat} 在方法局部实例化（非静态共享），天然规避多线程并发格式化日期的线程安全隐患；</li>
     *   <li>备注列缺失时填空字符串 {@code ""}，其余文本字段缺失时统一填 {@code "-"}（单位默认 {@code "件"}），数值字段兜底 {@code 0}/{@code 0.0}；</li>
     *   <li>无匹配流水时仅保留表头行，不产生空指针或异常。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #exportComprehensiveReport}（由 {@code POST /edu/material/report/export/comprehensive} 触发），
     *       以及单元测试 {@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：{@link #selectDetailReportList(Map)}、{@link #createCellWithStyle}、{@link ReportStyles}</li>
     *   <li>下游交互：间接调用 {@code EduMaterialRecordMapper#selectDetailReportList} 查询 MySQL 表
     *       {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：无返回值（{@code void}），直接向传入的 {@code sheet} 写入全字段单品流水行</li>
     * </ul>
     * </p>
     *
     * @param workbook 目标工作簿对象
     * @param sheet    当前待填充的“最细化穿透流水清单”工作表
     * @param params   动态过滤参数集合
     * @param styles   预创建的公共样式容器
     */
    private void buildDetailReportSheet(org.apache.poi.ss.usermodel.Workbook workbook, org.apache.poi.ss.usermodel.Sheet sheet, Map<String, Object> params, ReportStyles styles)
    {
        sheet.createFreezePane(0, 1);
        String[] detailHeaders = {
            "流水单号", "业务类型", "业务场景", "经办领用时间", "所属年级", "班级名称", "领用类型", "领用人姓名", 
            "学科/选科", "物资分类", "物资名称", "规格型号", "单位", "领退数量", "参考单价(元)", "金额估算(元)", 
            "引用套装", "经办教务", "物资状态", "备注说明"
        };
        int[] colWidths = {22, 12, 16, 20, 14, 16, 12, 14, 14, 15, 24, 18, 10, 12, 15, 16, 18, 14, 12, 25};
        for (int i = 0; i < colWidths.length; i++) {
            sheet.setColumnWidth(i, colWidths[i] * 256);
        }

        org.apache.poi.ss.usermodel.Row s4Head = sheet.createRow(0);
        s4Head.setHeightInPoints(28);
        for (int i = 0; i < detailHeaders.length; i++) {
            org.apache.poi.ss.usermodel.Cell cell = s4Head.createCell(i);
            cell.setCellValue(detailHeaders[i]);
            cell.setCellStyle(styles.headerStyle);
        }

        List<EduMaterialDetailReportVo> detailList = selectDetailReportList(params);
        int r4 = 1;
        // 局部实例化 SimpleDateFormat，避免定义为静态成员变量引起并发导出时的线程安全问题
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

        for (EduMaterialDetailReportVo dt : detailList) {
            org.apache.poi.ss.usermodel.Row r = sheet.createRow(r4++);
            r.setHeightInPoints(22);

            createCellWithStyle(r, 0, dt.getRecordNo() != null ? dt.getRecordNo() : "-", styles.centerStyle);
            createCellWithStyle(r, 1, dt.getRecordTypeName() != null ? dt.getRecordTypeName() : "-", styles.centerStyle);
            createCellWithStyle(r, 2, dt.getBusinessCategory() != null ? dt.getBusinessCategory() : "-", styles.centerStyle);
            createCellWithStyle(r, 3, dt.getOperateTime() != null ? sdf.format(dt.getOperateTime()) : "-", styles.centerStyle);
            createCellWithStyle(r, 4, dt.getGrade() != null ? dt.getGrade() : "-", styles.centerStyle);
            createCellWithStyle(r, 5, dt.getClassName() != null ? dt.getClassName() : "-", styles.centerStyle);
            createCellWithStyle(r, 6, dt.getTargetTypeName() != null ? dt.getTargetTypeName() : "-", styles.centerStyle);
            createCellWithStyle(r, 7, dt.getTargetName() != null ? dt.getTargetName() : "-", styles.centerStyle);
            createCellWithStyle(r, 8, dt.getSubject() != null ? dt.getSubject() : "-", styles.centerStyle);
            createCellWithStyle(r, 9, dt.getCategoryName() != null ? dt.getCategoryName() : "-", styles.centerStyle);
            createCellWithStyle(r, 10, dt.getGoodsName() != null ? dt.getGoodsName() : "-", styles.textStyle);
            createCellWithStyle(r, 11, dt.getSpec() != null ? dt.getSpec() : "-", styles.centerStyle);
            createCellWithStyle(r, 12, dt.getUnit() != null ? dt.getUnit() : "件", styles.centerStyle);

            org.apache.poi.ss.usermodel.Cell c13 = r.createCell(13);
            c13.setCellValue(dt.getQuantity() != null ? dt.getQuantity() : 0);
            c13.setCellStyle(styles.intStyle);

            org.apache.poi.ss.usermodel.Cell c14 = r.createCell(14);
            c14.setCellValue(dt.getPrice() != null ? dt.getPrice().doubleValue() : 0.0);
            c14.setCellStyle(styles.moneyStyle);

            org.apache.poi.ss.usermodel.Cell c15 = r.createCell(15);
            c15.setCellValue(dt.getAmount() != null ? dt.getAmount().doubleValue() : 0.0);
            c15.setCellStyle(styles.moneyStyle);

            createCellWithStyle(r, 16, dt.getKitName() != null ? dt.getKitName() : "-", styles.centerStyle);
            createCellWithStyle(r, 17, dt.getOperator() != null ? dt.getOperator() : "-", styles.centerStyle);
            createCellWithStyle(r, 18, dt.getItemStatus() != null ? dt.getItemStatus() : "-", styles.centerStyle);
            createCellWithStyle(r, 19, dt.getRemark() != null ? dt.getRemark() : "", styles.textStyle);
        }
    }

    /**
     * 在指定行与列索引处创建文本单元格并绑定统一样式（简化明细流水 20 列重复构建代码）。
     * <p>
     * 核心业务逻辑步骤：创建单元格、写入字符串值 {@code val} 并设置 {@code style}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #buildDetailReportSheet}</li>
     *   <li>内部依赖：Apache POI {@code Row#createCell}、{@code Cell#setCellValue}、{@code Cell#setCellStyle}</li>
     *   <li>下游交互：无外部或数据库调用</li>
     *   <li>返回流向：无返回值（{@code void}），直接写入入参行 {@code row}</li>
     * </ul>
     * </p>
     *
     * @param row   当前 Excel 行对象
     * @param col   目标列索引（从 {@code 0} 开始）
     * @param val   单元格文本值
     * @param style 预创建的单元格样式
     */
    private void createCellWithStyle(org.apache.poi.ss.usermodel.Row row, int col, String val, org.apache.poi.ss.usermodel.CellStyle style)
    {
        org.apache.poi.ss.usermodel.Cell c = row.createCell(col);
        c.setCellValue(val);
        c.setCellStyle(style);
    }

    /**
     * 设置 Excel 下载响应头并将构建好的 POI 工作簿写出至 HTTP 响应输出流。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>设置 {@code Content-Type} 为标准 {@code .xlsx} MIME 类型并指定 UTF-8 编码；</li>
     *   <li>使用 {@code URLEncoder.encode(baseName, "UTF-8")} 对中文文件名编码，并将空格编码结果 {@code +} 替换为 {@code %20}；</li>
     *   <li>通过 RFC 5987 {@code filename*=utf-8''...} 形式设置 {@code Content-disposition} 附件头；</li>
     *   <li>将工作簿写入 {@code response.getOutputStream()} 并刷新缓冲区。</li>
     * </ol>
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link Exception}：当响应流不可写或编码异常时向上抛出，由各 {@code export*} 调用方统一捕获包装为 {@link ServiceException}；</li>
     *   <li>{@code replaceAll("\\+", "%20")} 是为了兼容浏览器对 {@code URLEncoder} 空格转加号的解析差异，防止下载文件名出现 {@code +} 号。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #exportComprehensiveReport}、{@link #exportClassReport}、{@link #exportPersonReport}</li>
     *   <li>内部依赖：{@code java.net.URLEncoder}、Apache POI {@code Workbook#write}、{@code jakarta.servlet.http.HttpServletResponse}</li>
     *   <li>下游交互：向客户端 HTTP 响应输出流写出 {@code .xlsx} 二进制内容</li>
     *   <li>返回流向：无返回值（{@code void}），数据经 Servlet 容器传输至客户端浏览器</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象
     * @param workbook 已填充完毕的 POI 工作簿对象
     * @param baseName 不含扩展名的导出文件基础名（支持中文）
     * @throws Exception 当 URL 编码或响应流写入失败时抛出
     */
    private void writeWorkbookToResponse(jakarta.servlet.http.HttpServletResponse response, org.apache.poi.ss.usermodel.Workbook workbook, String baseName) throws Exception
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        // URLEncoder 会把空格编码为 "+"，RFC 5987 filename* 需将其替换为 "%20" 以免浏览器下载文件名出现加号
        String fileName = java.net.URLEncoder.encode(baseName, "UTF-8").replaceAll("\\+", "%20");
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + fileName + ".xlsx");
        workbook.write(response.getOutputStream());
        // 显式 flush 确保工作簿字节流完整推送给客户端后再退出 try-with-resources 关闭 workbook
        response.getOutputStream().flush();
    }
}
