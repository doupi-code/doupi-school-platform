package com.doupi.stock.service.impl;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockCheck;
import com.doupi.stock.domain.StockCheckItem;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.mapper.StockCheckItemMapper;
import com.doupi.stock.mapper.StockCheckMapper;
import com.doupi.stock.service.IStockSeqService;
import com.doupi.stock.service.IStockCheckService;

/**
 * 库存盘点核心业务逻辑实现类
 * <p>
 * 所属分层：ServiceImpl（业务逻辑实现层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>实现 {@link IStockCheckService} 接口，承接校园物资库存盘点单的全生命周期业务处理，包括盘点单详情查询（主从表组装）、条件列表检索、盘点账面库存快照预载、盘点单创建（含盈亏差异服务端重算与流水号生成）、主表更新、审核生效（按实盘数量强制校准物品库存）、作废及批量逻辑删除。</li>
 *   <li>在多表写入场景（新增主从表、审核校准多物品库存、状态流转）中通过 Spring 声明式事务 {@code @Transactional} 保障数据一致性，并执行单据状态机合法性校验。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>Spring Framework（{@code @Service}、{@code @Autowired}、{@code @Transactional}）：管理 Bean 注册、依赖注入及声明式数据库事务回滚控制。</li>
 *   <li>{@link StockCheckMapper}、{@link StockCheckItemMapper}、{@link StockGoodsMapper}：MyBatis 持久化映射器，分别操作盘点主表、盘点明细表及物品档案表。</li>
 *   <li>{@link IStockSeqService}（实现类 {@code StockSeqServiceImpl}）：生成 {@code PD+yyyyMMdd+3位流水号} 格式的盘点单编号（基于 Redis 序列缓存）。</li>
 *   <li>{@link ServiceException}、{@link DateUtils}、{@link StringUtils}：平台通用业务异常、服务器当前时间工具及空串安全判断工具。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政与后勤仓库管理人员进行周期性全量盘点（{@code checkType="1"}）或按分类盘点（{@code checkType="2"}）。</li>
 *   <li>盘点单新建后处于待审核状态（{@code status="1"}），仅在审核通过（{@code status="2"}）时才会将 {@code edu_goods.stock_num} 校准为实盘数量，避免未复核录入直接污染账面库存。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockCheckController}（映射 REST 路由 {@code /stock/check} 与兼容历史路由 {@code /edu/check} 下的 {@code list}、{@code export}、{@code getInfo}、{@code prepareItems}、{@code add}、{@code edit}、{@code audit}、{@code cancel}、{@code remove}）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link StockCheckMapper}（{@code StockCheckMapper.xml} → 数据表 {@code edu_stock_check}）</li>
 *       <li>{@link StockCheckItemMapper}（{@code StockCheckItemMapper.xml} → 数据表 {@code edu_stock_check_item}，查询时左连接 {@code edu_goods}）</li>
 *       <li>{@link StockGoodsMapper}（{@code StockGoodsMapper.xml} → 数据表 {@code edu_goods}，列表查询时左连接 {@code edu_supplier}）</li>
 *       <li>{@link IStockSeqService}（{@code StockSeqServiceImpl} → 读写 Redis 键 {@code seq:edu:PD:yyyyMMdd}）</li>
 *     </ol>
 *   </li>
 * </ul>
 */
@Service
public class StockCheckServiceImpl implements IStockCheckService 
{
    /** 盘点单主表 MyBatis Mapper（负责 edu_stock_check 的查询、新增、动态更新与逻辑删除） */
    @Autowired
    private StockCheckMapper stockCheckMapper;

    /** 盘点单明细表 MyBatis Mapper（负责 edu_stock_check_item 的联表查询与批量插入） */
    @Autowired
    private StockCheckItemMapper stockCheckItemMapper;

    /** 物品档案 MyBatis Mapper（负责盘点预载拉取当前库存以及审核时覆盖更新 stock_num） */
    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    /** 单号序列号生成服务（为新建盘点单生成 PD+yyyyMMdd+3位流水号 唯一单号） */
    @Autowired
    private IStockSeqService stockSeqService;

    /**
     * 根据盘点单主键查询盘点单详情（含关联盘点明细列表）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link StockCheckMapper#selectEduStockCheckByCheckId(Long)} 查询 {@code edu_stock_check} 主表记录。</li>
     *   <li>判断主表记录非空后，调用 {@link StockCheckItemMapper#selectItemsByCheckId(Long)} 联查 {@code edu_stock_check_item} 与 {@code edu_goods}，获取包含物品名称、规格、单位、分类的明细列表。</li>
     *   <li>将明细集合装配至 {@code check.setItemList(items)} 后返回完整主从实体。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，两次只读查询）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}/{@code @Anonymous} 等注解，接口权限由上游 {@code StockCheckController.getInfo} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:query,edu:check:query')")} 控制。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动抛出业务异常；若数据库连接异常或 SQL 执行异常则向上透传至全局异常处理器。</li>
     *   <li>空值边界：当 {@code checkId} 为 {@code null} 或库中无对应记录时，{@code check} 为 {@code null}，直接跳过明细查询并返回 {@code null}，避免无意义的明细表查询与空指针异常；注意主表查询 SQL 未过滤 {@code del_flag}，若传入已逻辑删除的 ID 仍可按主键查出。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#getInfo(Long)}（接口 {@code GET /stock/check/{checkId}} 或兼容路径 {@code GET /edu/check/{checkId}}）。</li>
     *   <li>内部依赖：本类注入的 {@link StockCheckMapper}、{@link StockCheckItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/check/{checkId}} → {@code StockCheckServiceImpl#selectEduStockCheckByCheckId} → {@code StockCheckMapper#selectEduStockCheckByCheckId}（查表 {@code edu_stock_check}）+ {@code StockCheckItemMapper#selectItemsByCheckId}（联查表 {@code edu_stock_check_item} 与 {@code edu_goods}）。</li>
     *   <li>返回流向：返回的 {@link StockCheck} 经 {@code StockCheckController.getInfo} 包装为 {@code AjaxResult} 并序列化为 JSON，供管理后台盘点详情弹窗渲染主表与明细表。</li>
     * </ul>
     *
     * @param checkId 盘点单主键 ID（对应 {@code edu_stock_check.check_id}，一般为非空正整数）
     * @return 装配好 {@code itemList} 的 {@link StockCheck} 详情对象；主键不存在或为 {@code null} 时返回 {@code null}
     */
    @Override
    public StockCheck selectEduStockCheckByCheckId(Long checkId) 
    {
        StockCheck check = stockCheckMapper.selectEduStockCheckByCheckId(checkId);
        // 仅在主表存在时再查询明细并装配，避免无效主键值触发多余的明细联表查询
        if (check != null) 
        {
            List<StockCheckItem> items = stockCheckItemMapper.selectItemsByCheckId(checkId);
            check.setItemList(items);
        }
        return check;
    }

    /**
     * 条件查询库存盘点单列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接将查询条件对象透传至 {@link StockCheckMapper#selectEduStockCheckList(StockCheck)}。</li>
     *   <li>由 Mapper XML 固定过滤未删除记录（{@code del_flag = '0'}），并按 {@code checkNo} 模糊、{@code checkType}、{@code category}、{@code operator} 模糊、{@code status} 及 {@code params.beginTime/endTime} 日期范围动态筛选，最终按 {@code check_id desc} 倒序返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，纯只读列表查询）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.list}（{@code stock:check:list,edu:check:list}）和 {@code StockCheckController.export}（{@code stock:check:export,edu:check:export}）控制访问权限。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，所有过滤字段均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；SQL 异常直接向上透传。</li>
     *   <li>边界说明：当列表无匹配数据时返回空集合 {@code []}；注意仅返回主表字段而不加载 {@code itemList} 明细，避免列表查询 N+1 性能开销。若上游调用了 {@code PageHelper.startPage()} 则自动返回分页集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#list(StockCheck)}（{@code GET /stock/check/list} / {@code GET /edu/check/list}）与 {@code StockCheckController#export}（{@code POST /stock/check/export} / {@code POST /edu/check/export}）。</li>
     *   <li>内部依赖：{@link StockCheckMapper}。</li>
     *   <li>下游交互：{@code GET /stock/check/list}（或 {@code POST /stock/check/export}）→ {@code StockCheckServiceImpl#selectEduStockCheckList} → {@code StockCheckMapper#selectEduStockCheckList} → 查询表 {@code edu_stock_check}。</li>
     *   <li>返回流向：在 {@code list} 场景下经 {@code getDataTable()} 封装为 {@code TableDataInfo} 返回前端表格；在 {@code export} 场景下交由 {@code ExcelUtil} 写出为 Excel 下载流。</li>
     * </ul>
     *
     * @param stockCheck 盘点单查询过滤条件实体（支持单号、类型、分类、经办人、状态及起止盘点时间参数，可为空字段）
     * @return 符合条件的盘点单主表集合 {@code List<StockCheck>}（不含明细列表；无记录时为空集合）
     */
    @Override
    public List<StockCheck> selectEduStockCheckList(StockCheck stockCheck) 
    {
        return stockCheckMapper.selectEduStockCheckList(stockCheck);
    }

    /**
     * 预加载待盘点物品明细清单（快照当前账面库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>构造 {@link StockGoods} 查询对象；仅当盘点类型 {@code checkType} 为 {@code "2"}（按分类盘点）且 {@code category} 非空串时，设置分类过滤条件 {@code query.setCategory(category)}；其余情况（如全量盘点 {@code "1"}）查询全部未删除物资。</li>
     *   <li>调用 {@link StockGoodsMapper#selectEduGoodsList(StockGoods)} 获取最新物品档案集合。</li>
     *   <li>遍历物品档案，逐一转换为 {@link StockCheckItem}：复制 {@code goodsId}、{@code goodsName}、{@code spec}、{@code unit}、{@code category}；读取 {@code stockNum}（为 {@code null} 时兜底 {@code 0L}）作为账面库存 {@code bookNum}，同时将默认实盘数 {@code realNum} 初始化为相同值，初始差异 {@code diffNum} 置 {@code 0L}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，纯只读快照生成）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.prepareItems} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过 {@link StringUtils#isNotEmpty(String)} 对可选分类判空。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>空值边界：{@code category} 为 {@code null}/空串或 {@code checkType} 不为 {@code "2"} 时自动退化为全量物资拉取；物品 {@code stockNum} 为 {@code null} 时安全兜底为 {@code 0L}；当 {@code goodsList} 为 {@code null} 或空时返回空列表 {@code []}。</li>
     *   <li>并发边界：本方法读取的是调用瞬间的库存快照且不加行锁，若盘点录入期间发生出入库变动，审核时仍以审核事务中提交的实盘数 {@code realNum} 覆盖当前库内库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#prepareItems(String, String)}（接口 {@code GET /stock/check/prepare-items} 或兼容路径 {@code GET /edu/check/prepare-items}）。</li>
     *   <li>内部依赖：{@link StringUtils#isNotEmpty(String)}、{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code GET /stock/check/prepare-items} → {@code StockCheckServiceImpl#prepareCheckItems} → {@code StockGoodsMapper#selectEduGoodsList} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：返回的 {@code List<StockCheckItem>} 经 {@code StockCheckController.prepareItems} 包装为 {@code AjaxResult} 返回前端，用于初始化新建盘点单时的可编辑盘点明细列表。</li>
     * </ul>
     *
     * @param checkType 盘点类型（{@code "1"}=全量盘点，{@code "2"}=按分类盘点）
     * @param category  物品分类编码（可选，仅在 {@code checkType="2"} 时生效；如 {@code "1"}=教师办公用品、{@code "2"}=学生教材、{@code "3"}=文印耗材）
     * @return 预填充了账面库存与默认实盘数量的 {@code List<StockCheckItem>} 集合（无匹配物品时返回空集合）
     */
    @Override
    public List<StockCheckItem> prepareCheckItems(String checkType, String category) 
    {
        StockGoods query = new StockGoods();
        // 仅在“按分类盘点(2)”且明确指定了分类时才附加分类过滤，全量盘点(1)或未选分类时拉取全部在库物资
        if ("2".equals(checkType) && StringUtils.isNotEmpty(category)) 
        {
            query.setCategory(category);
        }
        List<StockGoods> goodsList = stockGoodsMapper.selectEduGoodsList(query);
        List<StockCheckItem> items = new ArrayList<>();
        if (goodsList != null) 
        {
            for (StockGoods g : goodsList) 
            {
                StockCheckItem item = new StockCheckItem();
                item.setGoodsId(g.getGoodsId());
                item.setGoodsName(g.getGoodsName());
                item.setSpec(g.getSpec());
                item.setUnit(g.getUnit());
                item.setCategory(g.getCategory());
                // 防止历史或异常物品档案 stockNum 为空导致前端或后续差异计算拆箱报错
                long stock = g.getStockNum() == null ? 0L : g.getStockNum();
                item.setBookNum(stock);
                // 预设实盘数等于账面数且差异为 0，便于盘点人员在大部分账实相符时仅修改有差异的行
                item.setRealNum(stock); // 默认实盘数量等于账面数量
                item.setDiffNum(0L);
                items.add(item);
            }
        }
        return items;
    }

    /**
     * 新增库存盘点单（主从表事务落库）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从 {@code stockCheck.getItemList()} 提取盘点明细列表，若为 {@code null} 或空集合则立即中断并抛出 {@link ServiceException}。</li>
     *   <li>遍历明细列表，在服务端重新计算每一行的盘点差异 {@code diffNum = realNum - bookNum}（两者为 {@code null} 时分别兜底为 {@code 0L}）。</li>
     *   <li>调用 {@link IStockSeqService#generateNo(String)} 传入前缀 {@code "PD"} 生成当日唯一盘点单号。</li>
     *   <li>初始化主表固定状态字段：强制置 {@code status = "1"}（待审核）、{@code delFlag = "0"}（未删除）；若未传入 {@code checkTime} 则取当前服务器时间，并填充 {@code createTime}。</li>
     *   <li>调用 {@link StockCheckMapper#insertEduStockCheck(StockCheck)} 写入主表（MyBatis 自动回填自增主键 {@code checkId}）。</li>
     *   <li>遍历明细绑定主表主键 {@code checkId} 与 {@code createTime}，最后调用 {@link StockCheckItemMapper#batchInsertCheckItems(List)} 批量写入明细表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，发生任何受检或非受检异常均整体回滚，确保主表与批量明细同成同败。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.add} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")} 控制。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过代码显式校验明细列表非空。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：当 {@code itemList == null || itemList.isEmpty()} 时抛出 {@link ServiceException}（提示 {@code "盘点明细列表不能为空！"}），由全局异常处理器捕获返回给前端。</li>
     *   <li>防篡改与空值边界：强制覆写 {@code diffNum}、{@code status="1"}、{@code delFlag="0"} 与 {@code checkNo}，防止前端传入非法状态跳过审核直接生效；明细数量字段为 {@code null} 时按 {@code 0L} 处理。</li>
     *   <li>并发与序列号说明：{@code stockSeqService.generateNo("PD")} 为 {@code synchronized} 方法且依赖 Redis 缓存 {@code seq:edu:PD:yyyyMMdd}；需注意 {@code StockSeqServiceImpl} 当前仅对 {@code "RK"} 与 {@code "CK"} 配置了数据库兜底查询，若同日内 Redis 键失效，{@code "PD"} 流水号会重新从 {@code 001} 递增。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#add(StockCheck)}（接口 {@code POST /stock/check} 或兼容路径 {@code POST /edu/check}）。</li>
     *   <li>内部依赖：{@link IStockSeqService#generateNo(String)}、{@link DateUtils#getNowDate()}、{@link StockCheckMapper}、{@link StockCheckItemMapper}。</li>
     *   <li>下游交互：{@code POST /stock/check} → {@code StockCheckServiceImpl#insertEduStockCheck} → {@code StockSeqServiceImpl#generateNo("PD")}（读写 Redis 键 {@code seq:edu:PD:yyyyMMdd}）+ {@code StockCheckMapper#insertEduStockCheck}（写入表 {@code edu_stock_check}）+ {@code StockCheckItemMapper#batchInsertCheckItems}（批量写入表 {@code edu_stock_check_item}）。</li>
     *   <li>返回流向：返回主表插入影响行数 {@code rows} 给 {@code StockCheckController.add}，经 {@code toAjax(rows)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param stockCheck 盘点单主表及明细集合实体（要求 {@code itemList} 非空；{@code checkNo}、{@code status}、{@code delFlag} 与明细 {@code diffNum} 将由服务端统一生成/覆写）
     * @return 主表插入成功影响的行数（正常为 {@code 1}）
     * @throws ServiceException 当盘点明细列表 {@code itemList} 为 {@code null} 或空集合时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduStockCheck(StockCheck stockCheck) 
    {
        List<StockCheckItem> items = stockCheck.getItemList();
        if (items == null || items.isEmpty()) 
        {
            throw new ServiceException("盘点明细列表不能为空！");
        }

        // 计算差异
        // 在服务端基于实盘与账面数量重算盈亏差额，避免信任前端传入的计算结果造成账目失真
        for (StockCheckItem item : items) 
        {
            long book = item.getBookNum() == null ? 0L : item.getBookNum();
            long real = item.getRealNum() == null ? 0L : item.getRealNum();
            item.setDiffNum(real - book);
        }

        String checkNo = stockSeqService.generateNo("PD");
        stockCheck.setCheckNo(checkNo);
        // 新建盘点单必须从“待审核”状态起步，禁止外部直接提交已审核状态绕过库存校准审批
        stockCheck.setStatus("1"); // 1-待审核
        stockCheck.setDelFlag("0");
        if (stockCheck.getCheckTime() == null) 
        {
            stockCheck.setCheckTime(DateUtils.getNowDate());
        }
        stockCheck.setCreateTime(DateUtils.getNowDate());

        // 先插入主表以触发 MyBatis useGeneratedKeys 回填 checkId，再为所有子明细绑定外键
        int rows = stockCheckMapper.insertEduStockCheck(stockCheck);

        for (StockCheckItem item : items) 
        {
            item.setCheckId(stockCheck.getCheckId());
            item.setCreateTime(DateUtils.getNowDate());
        }
        stockCheckItemMapper.batchInsertCheckItems(items);

        return rows;
    }

    /**
     * 修改库存盘点单主表信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>自动设置 {@code stockCheck.setUpdateTime(DateUtils.getNowDate())} 记录本次修改时间。</li>
     *   <li>调用 {@link StockCheckMapper#updateEduStockCheck(StockCheck)} 按非空字段动态更新 {@code edu_stock_check} 主表并返回受影响行数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单条 SQL {@code UPDATE} 语句）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.edit} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:edit,edu:check:edit')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，依赖调用方传入有效主键 {@code checkId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；SQL 异常直接向上传播。</li>
     *   <li>边界说明：当 {@code checkId} 为 {@code null} 或对应记录不存在时影响行数为 {@code 0}；本方法仅更新主表非空字段，不级联更新明细表 {@code edu_stock_check_item}，也不校验原单据状态。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#edit(StockCheck)}（接口 {@code PUT /stock/check} 或兼容路径 {@code PUT /edu/check}）。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link StockCheckMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/check} → {@code StockCheckServiceImpl#updateEduStockCheck} → {@code StockCheckMapper#updateEduStockCheck} → 更新表 {@code edu_stock_check}。</li>
     *   <li>返回流向：返回更新影响行数给 {@code StockCheckController.edit}，通过 {@code toAjax()} 转换为 {@code AjaxResult} 响应。</li>
     * </ul>
     *
     * @param stockCheck 待更新的盘点单实体（需携带 {@code checkId} 及需要变更的非空字段）
     * @return 数据库更新受影响行数（未匹配到记录时返回 {@code 0}）
     */
    @Override
    public int updateEduStockCheck(StockCheck stockCheck) 
    {
        stockCheck.setUpdateTime(DateUtils.getNowDate());
        return stockCheckMapper.updateEduStockCheck(stockCheck);
    }

    /**
     * 审核库存盘点单并强制校准物品账面库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据 {@code checkId} 查询盘点单主表记录；若不存在则抛出 {@link ServiceException}。</li>
     *   <li>校验单据状态必须为 {@code "1"}（待审核），否则抛出 {@link ServiceException} 阻断重复审核或审核已作废单据。</li>
     *   <li>调用 {@link StockCheckItemMapper#selectItemsByCheckId(Long)} 查询该盘点单全部明细。</li>
     *   <li>遍历明细，将实盘数 {@code realNum}（为 {@code null} 时兜底 {@code 0L}）通过 {@link StockGoodsMapper#updateStockNum(Long, Long)} 强制覆盖写入对应物品的 {@code edu_goods.stock_num}。</li>
     *   <li>构造仅含 {@code checkId}、{@code status = "2"}（已审核）与 {@code updateTime} 的轻量更新对象，调用 {@link StockCheckMapper#updateEduStockCheck(StockCheck)} 完成状态流转。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，保证所有物品库存更新与盘点单状态变更在同一事务内原子提交或回滚。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.audit} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:audit,edu:check:audit')")} 控制审核权限。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过业务代码校验单据存在性与状态机合法性。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：盘点单不存在时抛出 {@code ServiceException("盘点单不存在！")}；状态非 {@code "1"} 时抛出 {@code ServiceException("只有待审核状态的盘点单才可以审核！")}，两者均触发事务回滚并交由 {@code GlobalExceptionHandler} 返回错误提示。</li>
     *   <li>空值与并发边界：明细 {@code realNum} 为 {@code null} 时按 {@code 0L} 覆盖库存；当 {@code items} 为 {@code null} 时跳过库存更新直接流转状态；当前方法未加悲观锁/乐观锁，极端并发下连续两次点击审核依赖数据库事务隔离及状态检查拦截。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#audit(Long)}（接口 {@code PUT /stock/check/audit/{checkId}} 或兼容路径 {@code PUT /edu/check/audit/{checkId}}）。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link StockCheckMapper}、{@link StockCheckItemMapper}、{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/check/audit/{checkId}} → {@code StockCheckServiceImpl#auditEduStockCheck} → {@code StockCheckMapper#selectEduStockCheckByCheckId}（查 {@code edu_stock_check}）+ {@code StockCheckItemMapper#selectItemsByCheckId}（联查 {@code edu_stock_check_item} 与 {@code edu_goods}）+ {@code StockGoodsMapper#updateStockNum}（覆盖更新 {@code edu_goods.stock_num}）+ {@code StockCheckMapper#updateEduStockCheck}（置 {@code edu_stock_check.status='2'}）。</li>
     *   <li>返回流向：返回主表状态更新影响行数（正常为 {@code 1}）给 {@code StockCheckController.audit}，经 {@code toAjax()} 返回前端刷新页面状态与库存。</li>
     * </ul>
     *
     * @param checkId 待审核的盘点单主键 ID（对应 {@code edu_stock_check.check_id}）
     * @return 主表状态更新受影响行数（正常为 {@code 1}）
     * @throws ServiceException 当盘点单不存在或当前状态不是 {@code "1"}（待审核）时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int auditEduStockCheck(Long checkId) 
    {
        StockCheck check = stockCheckMapper.selectEduStockCheckByCheckId(checkId);
        if (check == null) 
        {
            throw new ServiceException("盘点单不存在！");
        }
        // 状态机保护：防止已审核单据重复覆盖库存，或对已作废单据执行审核
        if (!"1".equals(check.getStatus())) 
        {
            throw new ServiceException("只有待审核状态的盘点单才可以审核！");
        }

        List<StockCheckItem> items = stockCheckItemMapper.selectItemsByCheckId(checkId);
        if (items != null) 
        {
            for (StockCheckItem item : items) 
            {
                // 盘点校准以实盘绝对数量为准直接覆写库存，而非按差异做增量加减
                // 强制将物品库存更新为实盘数量
                long realNum = item.getRealNum() == null ? 0L : item.getRealNum();
                stockGoodsMapper.updateStockNum(item.getGoodsId(), realNum);
            }
        }

        // 仅构造需变更字段的轻量对象，配合动态 SQL 避免意外覆写主表其它业务列
        StockCheck updateObj = new StockCheck();
        updateObj.setCheckId(checkId);
        updateObj.setStatus("2"); // 2-已审核
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return stockCheckMapper.updateEduStockCheck(updateObj);
    }

    /**
     * 作废库存盘点单
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按 {@code checkId} 查询盘点单主表记录；若记录不存在则抛出 {@link ServiceException}。</li>
     *   <li>校验单据状态必须为 {@code "1"}（待审核），禁止作废已审核或已作废的盘点单。</li>
     *   <li>构造仅包含 {@code checkId}、{@code status = "3"}（已作废）及 {@code updateTime} 的更新对象，调用 {@link StockCheckMapper#updateEduStockCheck(StockCheck)} 持久化状态变更。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，保证校验与状态更新处于同一事务上下文中。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.cancel} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:cancel,edu:check:cancel')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过业务代码校验单据存在性与状态机约束。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：单据不存在时抛出 {@code ServiceException("盘点单不存在！")}；单据状态非 {@code "1"} 时抛出 {@code ServiceException("只有待审核状态的盘点单才可以作废！")}，均交由全局异常处理器返回前端。</li>
     *   <li>业务边界：因仅待审核单据允许作废且待审核期间尚未修改过 {@code edu_goods.stock_num}，作废操作无需回退库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#cancel(Long)}（接口 {@code PUT /stock/check/cancel/{checkId}} 或兼容路径 {@code PUT /edu/check/cancel/{checkId}}）。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link StockCheckMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/check/cancel/{checkId}} → {@code StockCheckServiceImpl#cancelEduStockCheck} → {@code StockCheckMapper#selectEduStockCheckByCheckId} + {@code StockCheckMapper#updateEduStockCheck} → 读写表 {@code edu_stock_check}。</li>
     *   <li>返回流向：返回影响行数（正常为 {@code 1}）给 {@code StockCheckController.cancel}，经 {@code toAjax()} 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param checkId 待作废的盘点单主键 ID（对应 {@code edu_stock_check.check_id}）
     * @return 主表状态更新受影响行数（正常为 {@code 1}）
     * @throws ServiceException 当盘点单不存在或当前状态不是 {@code "1"}（待审核）时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduStockCheck(Long checkId) 
    {
        StockCheck check = stockCheckMapper.selectEduStockCheckByCheckId(checkId);
        if (check == null) 
        {
            throw new ServiceException("盘点单不存在！");
        }
        // 已审核单据已实际校准过库存，不允许直接作废，仅允许待审核单据作废
        if (!"1".equals(check.getStatus())) 
        {
            throw new ServiceException("只有待审核状态的盘点单才可以作废！");
        }

        // 仅更新状态与更新时间，保留原有盘点单属性供后续作废记录追溯
        StockCheck updateObj = new StockCheck();
        updateObj.setCheckId(checkId);
        updateObj.setStatus("3"); // 3-已作废
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return stockCheckMapper.updateEduStockCheck(updateObj);
    }

    /**
     * 批量逻辑删除库存盘点单
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将盘点单主键数组 {@code checkIds} 透传至 {@link StockCheckMapper#deleteEduStockCheckByCheckIds(Long[])}。</li>
     *   <li>由 Mapper 执行批量逻辑删除 SQL（将对应记录的 {@code del_flag} 更新为 {@code '2'}，保留原始盘点主从记录供历史审计）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单条批量 {@code UPDATE ... WHERE check_id IN (...)} 语句）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockCheckController.remove} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:remove,edu:check:remove')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常说明：若传入 {@code checkIds} 为 {@code null} 或空数组，MyBatis {@code <foreach>} 可能拼接空 {@code IN ()} 导致 SQL 语法异常并向上抛出。</li>
     *   <li>业务边界：本方法仅逻辑隐藏盘点主表记录（不物理删除，也不清除 {@code edu_stock_check_item} 子表），且不会回退已审核盘点单曾经校准过的物品库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController#remove(Long[])}（接口 {@code DELETE /stock/check/{checkIds}} 或兼容路径 {@code DELETE /edu/check/{checkIds}}）。</li>
     *   <li>内部依赖：{@link StockCheckMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/check/{checkIds}} → {@code StockCheckServiceImpl#deleteEduStockCheckByCheckIds} → {@code StockCheckMapper#deleteEduStockCheckByCheckIds} → 逻辑删除表 {@code edu_stock_check}（更新 {@code del_flag = '2'}）。</li>
     *   <li>返回流向：返回逻辑删除影响行数给 {@code StockCheckController.remove}，经 {@code toAjax()} 转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     *
     * @param checkIds 需要逻辑删除的盘点单主键 ID 数组（非空且至少包含一个元素）
     * @return 逻辑删除受影响的行数（未匹配到有效主键时返回 {@code 0}）
     */
    @Override
    public int deleteEduStockCheckByCheckIds(Long[] checkIds) 
    {
        return stockCheckMapper.deleteEduStockCheckByCheckIds(checkIds);
    }
}
