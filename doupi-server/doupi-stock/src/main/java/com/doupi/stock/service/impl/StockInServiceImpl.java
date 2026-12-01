package com.doupi.stock.service.impl;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockIn;
import com.doupi.stock.domain.StockInItem;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.mapper.StockInItemMapper;
import com.doupi.stock.mapper.StockInMapper;
import com.doupi.stock.service.IStockSeqService;
import com.doupi.stock.service.IStockInService;

/**
 * 入库单业务实现类
 * <p>
 * 所属分层：ServiceImpl（业务逻辑层实现，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>实现 {@link IStockInService} 接口，承接校园物资入库单的全生命周期业务规则、事务控制与库存一致性维护。</li>
 *   <li>核心能力涵盖：入库单详情查询（装配明细与汇总总金额）、多条件入库单台账检索、新增入库单（校验明细与供应商、生成 {@code RK} 流水号、写入主从表并原子累加物品库存）、主表信息修改、入库单作废（悲观行锁 + 原子扣减回退库存）及单条/批量逻辑删除（先回退未作废单据库存再软删主表）。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Framework：通过 {@code @Service} 注册为业务 Bean，{@code @Autowired} 装配依赖，{@code @Transactional(rollbackFor = Exception.class)} 保障入库、作废、删除的跨表事务原子性。</li>
 *   <li>{@link StockInMapper}：操作入库主表 {@code edu_stock_in}（含 {@code FOR UPDATE} 悲观行锁查询）。</li>
 *   <li>{@link StockInItemMapper}：操作入库明细表 {@code edu_stock_in_item}（按单查明细、批量写入明细）。</li>
 *   <li>{@link StockGoodsMapper}：操作物品档案主表 {@code edu_goods}（查询实时库存、{@code addStock} 原子加库存、{@code deductStock} 条件原子扣库存）。</li>
 *   <li>{@link IStockSeqService}（实现 {@code StockSeqServiceImpl}）：基于 Redis 与数据库兜底生成 {@code RK + yyyyMMdd + 3位流水号} 入库单号。</li>
 *   <li>公共工具与异常：{@link DateUtils}、{@link StringUtils}、{@link SecurityUtils}、{@link ServiceException}、{@link BigDecimal}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政与后勤仓管人员进行采购入库、调拨入库、捐赠/其他入库及盘盈入库记账，同时为校园数据大屏提供最新入库流水，并在误录单据作废或删除时保障账实一致与可审计追溯。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockInController}（映射 {@code /stock/in} 与兼容路径 {@code /edu/in}，调用全部 7 个接口方法）</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（{@code buildScreenDataMap} 调用 {@code selectEduStockInList} 组装大屏最新入库流水）</li>
 *       <li>单元测试：{@code com.doupi.stock.service.impl.StockInDeletionTest}（验证事务、行锁并发删除及库存回退逻辑）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系：
 *     <ol>
 *       <li>{@link StockInMapper} → {@code StockInMapper.xml} → 数据表 {@code edu_stock_in}（主表 CRUD/行锁）及左联只读表 {@code edu_supplier}、{@code sys_user}</li>
 *       <li>{@link StockInItemMapper} → {@code StockInItemMapper.xml} → 数据表 {@code edu_stock_in_item}（明细查询/批量插入）及左联只读表 {@code edu_goods}</li>
 *       <li>{@link StockGoodsMapper} → {@code StockGoodsMapper.xml} → 数据表 {@code edu_goods}（档案查询与库存原子加减）</li>
 *       <li>{@link IStockSeqService} → {@code StockSeqServiceImpl} → Redis 缓存 {@code seq:edu:RK:yyyyMMdd} 与 {@code StockInMapper.selectMaxInNo}（表 {@code edu_stock_in}）</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class StockInServiceImpl implements IStockInService 
{
    /** 入库单主表数据访问接口（负责 {@code edu_stock_in} 增删改查、联表查询与 {@code FOR UPDATE} 行锁） */
    @Autowired
    private StockInMapper stockInMapper;

    /** 入库单明细数据访问接口（负责 {@code edu_stock_in_item} 明细查询与批量写入） */
    @Autowired
    private StockInItemMapper stockInItemMapper;

    /** 物品档案数据访问接口（负责 {@code edu_goods} 实时库存查询与原子加减） */
    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    /** 库存流水号生成服务（生成 {@code RK + yyyyMMdd + 3位流水号} 唯一入库单号） */
    @Autowired
    private IStockSeqService stockSeqService;

    /**
     * 查询入库单详情（自动装配明细列表并汇总计算入库总金额）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link StockInMapper#selectEduStockInByInId(Long)} 查询入库单主表记录（联查供应商名称与经办人昵称）。</li>
     *   <li>若主表记录存在，调用 {@link StockInItemMapper#selectItemsByInId(Long)} 加载全部关联入库明细并设置到 {@code stockIn.itemList}。</li>
     *   <li>计算入库单总金额 {@code totalAmount}：当存在明细行时累加每行非空 {@code item.amount}；当明细为空且存在历史申报总金额 {@code declaredAmount} 时，回退取 {@code declaredAmount}（兼容历史待核实或无明细单据）；均不存在时保持为 {@code BigDecimal.ZERO}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（包含主表与明细两次只读查询）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockInController.getInfo} 校验 {@code stock:in:query / edu:in:query}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；{@code inId} 为空或未命中时安全返回 {@code null}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>空值与历史单据兼容：当 {@code stockIn == null} 时直接返回 {@code null}；明细项 {@code item.getAmount()} 为 {@code null} 时自动跳过防空指针；历史无明细单据通过 {@code declaredAmount} 兜底展示金额。</li>
     *   <li>数据库异常：由持久层向上抛出 {@code DataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /stock/in/{inId}}（兼容路径 {@code GET /edu/in/{inId}}）→ {@code StockInController#getInfo(Long)} → 本方法</li>
     *   <li>内部依赖：{@link BigDecimal#ZERO}、{@link BigDecimal#add(BigDecimal)}</li>
     *   <li>下游交互：
     *     <ol>
     *       <li>{@link StockInMapper#selectEduStockInByInId(Long)} → 主表 {@code edu_stock_in}（左联 {@code edu_supplier}、{@code sys_user}）</li>
     *       <li>{@link StockInItemMapper#selectItemsByInId(Long)} → 明细表 {@code edu_stock_in_item}（左联 {@code edu_goods}）</li>
     *     </ol>
     *   </li>
     *   <li>返回流向：返回已装配 {@code itemList} 与 {@code totalAmount} 的 {@link StockIn} 实体至 {@code StockInController#getInfo}，封装为 {@code AjaxResult} 供前端详情弹窗渲染。</li>
     * </ul>
     * 
     * @param inId 入库单主键 ID（对应 {@code edu_stock_in.in_id}）
     * @return 完整入库单详情实体（含明细集合与总金额）；若主键无对应记录则返回 {@code null}
     */
    @Override
    public StockIn selectEduStockInByInId(Long inId)
    {
        StockIn stockIn = stockInMapper.selectEduStockInByInId(inId);
        if (stockIn != null)
        {
            List<StockInItem> items = stockInItemMapper.selectItemsByInId(inId);
            stockIn.setItemList(items);
            BigDecimal total = BigDecimal.ZERO;
            if (items != null && !items.isEmpty())
            {
                for (StockInItem item : items)
                {
                    // 跳过未填写金额的明细行（如无单价的捐赠/盘盈入库），防止 BigDecimal.add 触发空指针
                    if (item.getAmount() != null)
                    {
                        total = total.add(item.getAmount());
                    }
                }
            }
            // 历史迁移或待核实单据可能尚未拆分为明细行，此时回退展示主表记录的申报总金额
            else if (stockIn.getDeclaredAmount() != null)
            {
                total = stockIn.getDeclaredAmount();
            }
            stockIn.setTotalAmount(total);
        }
        return stockIn;
    }

    /**
     * 条件查询入库单主表列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接透传查询条件实体至 {@link StockInMapper#selectEduStockInList(StockIn)}，按未逻辑删除（{@code del_flag = '0'}）及单号、类型、供应商、经办人、状态、入库起止时间过滤，并按 {@code in_id desc} 倒序返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 分页与导出入口分别由 {@code StockInController.list / export} 控制权限；大屏聚合接口 {@code DoupiScreenController} 同步读取全量未删流水。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；需确保入参 {@code stockIn} 非 {@code null}（XML 内读取 {@code params.beginTime/endTime}）。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无匹配记录时返回空列表（{@code []}）；若外层启用 PageHelper（{@code startPage()}）则仅返回当前页数据，否则返回全量匹配结果。</li>
     *   <li>注意：本列表查询仅返回主表与关联名称摘要，不会逐单查询明细表装配 {@code itemList}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/in/list}（{@code /edu/in/list}）→ {@code StockInController#list(StockIn)} → 本方法</li>
     *       <li>{@code POST /stock/in/export}（{@code /edu/in/export}）→ {@code StockInController#export(HttpServletResponse, StockIn)} → 本方法</li>
     *       <li>{@code GET /screen/data}、{@code GET /screen/stream} → {@code DoupiScreenController#buildScreenDataMap()} → 本方法</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：无额外工具或子方法调用。</li>
     *   <li>下游交互：{@link StockInMapper#selectEduStockInList(StockIn)} → 主表 {@code edu_stock_in}（左联 {@code edu_supplier}、{@code sys_user}）。</li>
     *   <li>返回流向：返回 {@code List<StockIn>} 至 Controller，分别用于分页表格 {@code TableDataInfo}、Excel 导出流或大屏最近 15 条入库流水展示。</li>
     * </ul>
     * 
     * @param stockIn 入库单查询条件实体（不可为 {@code null}，各筛选属性与 {@code params.beginTime/endTime} 均可选）
     * @return 符合条件的未删除入库单主表集合（按 {@code in_id} 降序）
     */
    @Override
    public List<StockIn> selectEduStockInList(StockIn stockIn)
    {
        return stockInMapper.selectEduStockInList(stockIn);
    }

    /**
     * 新增入库单（开启强事务控制，同步写入主表、明细表并原子累加对应物品库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>校验明细列表 {@code stockIn.itemList} 非空；若为空则直接抛出 {@link ServiceException} 中止入库。</li>
     *   <li>调用 {@link #normalizeInType(String)} 将入库类型统一规范化为单字符编码；当为采购入库（{@code "1"}）时强制校验必须选择供应商 {@code supplierId}。</li>
     *   <li>遍历校验每条明细：必须选择物品（{@code goodsId != null}）、入库数量必须大于 {@code 0}；若填写了单价 {@code price} 则计算 {@code amount = price * quantity}，否则置为 {@code BigDecimal.ZERO}。</li>
     *   <li>调用 {@link IStockSeqService#generateNo(String)} 生成 {@code RK + yyyyMMdd + 3位流水号} 入库单号，初始化 {@code status = "1"}（正常）、{@code delFlag = "0"}（未删除），并补全默认入库时间、经办人昵称、经办人用户 ID 与创建时间。</li>
     *   <li>调用 {@link StockInMapper#insertEduStockIn(StockIn)} 插入入库主表以获取数据库自增主键 {@code inId}。</li>
     *   <li>逐条回填明细外键 {@code inId} 与创建时间并调用 {@link StockGoodsMapper#addStock(Long, Long)} 原子累加 {@code edu_goods.stock_num}，最后调用 {@link StockInItemMapper#batchInsertStockInItems(List)} 批量写入明细表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}，发生任何业务校验或数据库异常时，入库主表、明细表与库存累加全部回滚。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockInController#add} 校验 {@code stock:in:add / edu:in:add}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，明细非空、物品必选、数量大于 0 与采购供应商必填均在方法内显式抛出 {@link ServiceException}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException} 的场景：明细为空、采购入库未选供应商、明细未选物品、明细数量为 {@code null} 或 {@code <= 0}。</li>
     *   <li>空值与默认值兜底：{@code inType} 为空时默认规范化为 {@code "1"}（采购入库）；{@code inTime} 为空时默认当前系统时间；{@code operator} 为空时依次从当前登录用户昵称、{@code createBy}、{@code "管理员"} 兜底；{@code operatorId} 为空时取 {@link SecurityUtils#getUserId()}。</li>
     *   <li>并发安全：通过 {@code StockSeqServiceImpl#generateNo} 的同步锁生成唯一单号，库存通过数据库 {@code stock_num = stock_num + #{num}} 原子增量更新避免丢失更新。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/in}（兼容路径 {@code POST /edu/in}）→ {@code StockInController#add(StockIn)} → 本方法</li>
     *   <li>内部依赖：{@link #normalizeInType(String)}、{@link DateUtils#getNowDate()}、{@link StringUtils}、{@link SecurityUtils}</li>
     *   <li>下游交互：
     *     <ol>
     *       <li>{@link IStockSeqService#generateNo(String)}（{@code "RK"}）→ Redis {@code seq:edu:RK:yyyyMMdd} / 表 {@code edu_stock_in}</li>
     *       <li>{@link StockInMapper#insertEduStockIn(StockIn)} → 插入表 {@code edu_stock_in} 并回填 {@code inId}</li>
     *       <li>{@link StockGoodsMapper#addStock(Long, Long)} → 原子累加表 {@code edu_goods.stock_num}</li>
     *       <li>{@link StockInItemMapper#batchInsertStockInItems(List)} → 批量插入表 {@code edu_stock_in_item}</li>
     *     </ol>
     *   </li>
     *   <li>返回流向：返回主表插入影响行数（正常为 {@code 1}）至 {@code StockInController#add}，经 {@code toAjax} 转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param stockIn 新增入库单实体（不可为 {@code null}，需携带非空 {@code itemList}，采购入库时需含 {@code supplierId}）
     * @return 主表插入受影响行数（成功为 {@code 1}）
     * @throws ServiceException 当入库明细为空、未选物品、数量不大于 0 或采购入库未选供应商时抛出并触发事务回滚
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduStockIn(StockIn stockIn)
    {
        List<StockInItem> items = stockIn.getItemList();
        if (items == null || items.isEmpty())
        {
            throw new ServiceException("入库明细列表不能为空！");
        }
        // 入库类型规范化：兼容前端提交的中文描述或数字编码，统一映射为单字符编码
        stockIn.setInType(normalizeInType(stockIn.getInType()));
        // 仅采购入库（编码 "1"）强依赖供应商核算来源；调拨、捐赠/其他、盘盈入库允许不选供应商
        if ("1".equals(stockIn.getInType()) && stockIn.getSupplierId() == null)
        {
            throw new ServiceException("采购入库类型必须选择供应商！");
        }
        for (StockInItem item : items)
        {
            if (item.getGoodsId() == null)
            {
                throw new ServiceException("入库明细中必须选择物品！");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0)
            {
                throw new ServiceException("入库明细数量必须大于0！");
            }
            // 在服务端重算行金额，防止前端篡改金额或单价/数量变更后小计不一致；无单价场景兜底为 0
            if (item.getPrice() != null)
            {
                item.setAmount(item.getPrice().multiply(new BigDecimal(item.getQuantity())));
            }
            else
            {
                item.setAmount(BigDecimal.ZERO);
            }
        }

        // 生成自动流水单号 RK + yyyyMMdd + 3位流水号
        String inNo = stockSeqService.generateNo("RK");
        stockIn.setInNo(inNo);
        stockIn.setStatus("1"); // 1-正常
        stockIn.setDelFlag("0");
        if (stockIn.getInTime() == null)
        {
            stockIn.setInTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(stockIn.getOperator()))
        {
            // 经办人统一记录当前登录用户：operator 存昵称、operator_id 存用户ID
            String nickName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                    ? SecurityUtils.getLoginUser().getUser().getNickName() : null;
            stockIn.setOperator(StringUtils.isNotEmpty(nickName) ? nickName
                    : (StringUtils.isNotEmpty(stockIn.getCreateBy()) ? stockIn.getCreateBy() : "管理员"));
        }
        // 记录经办人用户ID
        if (stockIn.getOperatorId() == null)
        {
            stockIn.setOperatorId(SecurityUtils.getUserId());
        }
        stockIn.setCreateTime(DateUtils.getNowDate());

        // 必须先插入主表获取 MyBatis 回填的自增主键 inId，后续明细才能绑定外键
        int rows = stockInMapper.insertEduStockIn(stockIn);

        // 保存明细并累加对应物品库存
        for (StockInItem item : items)
        {
            item.setInId(stockIn.getInId());
            item.setCreateTime(DateUtils.getNowDate());
            // 使用数据库原子增量而非内存累加，避免并发入库时产生库存覆盖丢失
            stockGoodsMapper.addStock(item.getGoodsId(), item.getQuantity());
        }
        stockInItemMapper.batchInsertStockInItems(items);

        return rows;
    }

    /**
     * 修改入库单主表信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link DateUtils#getNowDate()} 刷新入库单主表的 {@code updateTime}。</li>
     *   <li>调用 {@link StockInMapper#updateEduStockIn(StockIn)} 按主键 {@code inId} 动态更新非空主表字段。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockInController#edit} 校验 {@code stock:in:edit / edu:in:edit}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；调用方需确保传入有效的 {@code inId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li><strong>业务边界</strong>：本方法仅更新 {@code edu_stock_in} 主表元数据（如备注、入库时间等），<strong>不会</strong>变更入库明细也不重算 {@code edu_goods} 库存；如需修正入库数量，应作废原单后重新录单。</li>
     *   <li>当 {@code inId} 为 {@code null} 或无匹配记录时返回 {@code 0}；入参 {@code stockIn} 为 {@code null} 时抛出 {@link NullPointerException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /stock/in}（兼容路径 {@code PUT /edu/in}）→ {@code StockInController#edit(StockIn)} → 本方法</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}</li>
     *   <li>下游交互：{@link StockInMapper#updateEduStockIn(StockIn)} → 更新数据表 {@code edu_stock_in}。</li>
     *   <li>返回流向：返回受影响行数（{@code 1} 或 {@code 0}）至 {@code StockInController#edit}，经 {@code toAjax} 返回前端。</li>
     * </ul>
     * 
     * @param stockIn 待修改的入库单主表实体（不可为 {@code null}，必须携带 {@code inId}）
     * @return 主表更新受影响行数（命中更新返回 {@code 1}，未匹配返回 {@code 0}）
     */
    @Override
    public int updateEduStockIn(StockIn stockIn)
    {
        // 自动刷新更新时间，同时避免动态 UPDATE 的 SET 子句为空
        stockIn.setUpdateTime(DateUtils.getNowDate());
        return stockInMapper.updateEduStockIn(stockIn);
    }

    /**
     * 作废入库单（强制事务与行锁并发控制，原子扣减回退对应物品库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在事务内调用 {@link StockInMapper#selectEduStockInByInIdForUpdate(Long)} 对未逻辑删除（{@code del_flag = '0'}）的入库单加 InnoDB 排他行锁（{@code FOR UPDATE}）。</li>
     *   <li>校验单据状态机：单据不存在（含已逻辑删除）抛出 {@link ServiceException}；状态为 {@code "2"}（已作废）拦截重复作废；状态为 {@code "0"}（历史进货待核实）禁止直接作废。</li>
     *   <li>调用 {@link StockInItemMapper#selectItemsByInId(Long)} 加载该单全部入库明细，逐项查询物品当前档案 {@link StockGoods}，校验物品存在且 {@code stockNum >= item.quantity}。</li>
     *   <li>调用 {@link StockGoodsMapper#deductStock(Long, Long)} 执行数据库条件原子扣减（{@code stock_num >= num}）；若返回 {@code 0} 行说明并发下库存已被其他业务消耗，抛出 {@link ServiceException} 回滚整个作废事务。</li>
     *   <li>构建仅含 {@code inId}、{@code status = "2"} 与 {@code updateTime} 的更新实体，调用 {@link StockInMapper#updateEduStockIn(StockIn)} 将入库单置为已作废。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}；与 {@code FOR UPDATE} 行锁配合，保证状态校验、逐项库存扣减及主表状态更新在同一事务内原子生效或整体回滚。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockInController#cancel} 校验 {@code stock:in:edit / edu:in:edit}（以及删除入口 {@code remove} 校验 {@code stock:in:remove / edu:in:remove}）。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解，单据存在性、状态流转合法性与库存余额均由代码显式校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@link ServiceException} 的场景：单据不存在或已逻辑删除、已作废（{@code "2"}）、历史待核实（{@code "0"}）、明细关联物品不存在、当前库存不足以回退、并发扣减返回 {@code 0} 行。</li>
     *   <li>并发控制：多个请求同时作废或删除同一 {@code inId} 时，后置事务在 {@code FOR UPDATE} 处阻塞，待前置事务提交后即读取到 {@code status = "2"}（或 {@code del_flag = "2"} 返回 {@code null}）而被安全拦截，彻底防止库存重复扣减。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code PUT /stock/in/cancel/{inId}}（{@code /edu/in/cancel/{inId}}）→ {@code StockInController#cancel(Long)} → 本方法</li>
     *       <li>本类 {@link #deleteEduStockInByInId(Long)}（删除未作废入库单时内部先调用本方法回退库存）</li>
     *       <li>单元测试：{@code StockInDeletionTest}（验证作废、先作废再删除不重复扣减、历史单据拦截等）</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}</li>
     *   <li>下游交互：
     *     <ol>
     *       <li>{@link StockInMapper#selectEduStockInByInIdForUpdate(Long)} → 加锁只读查询表 {@code edu_stock_in}</li>
     *       <li>{@link StockInItemMapper#selectItemsByInId(Long)} → 查询表 {@code edu_stock_in_item}（左联 {@code edu_goods}）</li>
     *       <li>{@link StockGoodsMapper#selectEduGoodsByGoodsId(Long)} / {@link StockGoodsMapper#deductStock(Long, Long)} → 校验并条件原子扣减表 {@code edu_goods.stock_num}</li>
     *       <li>{@link StockInMapper#updateEduStockIn(StockIn)} → 更新表 {@code edu_stock_in.status = '2'}</li>
     *     </ol>
     *   </li>
     *   <li>返回流向：返回主表状态更新行数（成功为 {@code 1}）至 {@code StockInController#cancel}（经 {@code toAjax} 返回前端）或内部返回 {@code deleteEduStockInByInId}。</li>
     * </ul>
     * 
     * @param inId 待作废的入库单主键 ID
     * @return 主表状态更新受影响行数（成功为 {@code 1}）
     * @throws ServiceException 当单据不存在、已作废、属历史待核实单据、物品缺失或库存不足以回退时抛出并回滚事务
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduStockIn(Long inId)
    {
        // 通过 FOR UPDATE 对未删除单据加排他行锁，串行化并发作废/删除请求，避免重复读到 status="1" 导致双倍扣库
        StockIn stockIn = stockInMapper.selectEduStockInByInIdForUpdate(inId);
        if (stockIn == null)
        {
            throw new ServiceException("入库单不存在！");
        }
        if ("2".equals(stockIn.getStatus()))
        {
            throw new ServiceException("该入库单已作废，请勿重复操作！");
        }
        // status="0" 为历史进货待核实单据，尚未建立规范明细与库存映射，禁止直接联动扣减库存
        if ("0".equals(stockIn.getStatus()))
        {
            throw new ServiceException("历史进货待核实单据禁止直接作废，如需调整请走专项运维流程！");
        }
        List<StockInItem> items = stockInItemMapper.selectItemsByInId(inId);
        if (items != null)
        {
            for (StockInItem item : items)
            {
                StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(item.getGoodsId());
                if (goods == null)
                {
                    throw new ServiceException("物品数据不存在，无法作废！");
                }
                // 先做可读性校验以便给出包含物品名称与数量的明确提示；后续 deductStock 仍带并发条件防超扣
                if (goods.getStockNum() == null || goods.getStockNum() < item.getQuantity())
                {
                    throw new ServiceException("物品【" + goods.getGoodsName() + "】当前库存为 " + goods.getStockNum()
                            + "，低于入库数量 " + item.getQuantity() + "，无法回退扣减库存，作废失败！");
                }
                // 使用带 stock_num >= num 条件的原子扣减，防止读取档案后、扣减前被并发出库消耗库存
                int updateRows = stockGoodsMapper.deductStock(item.getGoodsId(), item.getQuantity());
                if (updateRows == 0)
                {
                    throw new ServiceException("物品【" + goods.getGoodsName() + "】扣减库存失败！");
                }
            }
        }
        // 仅构造必要更新字段，避免动态 UPDATE 误覆盖其他主表属性
        StockIn updateObj = new StockIn();
        updateObj.setInId(inId);
        updateObj.setStatus("2"); // 2-已作废
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return stockInMapper.updateEduStockIn(updateObj);
    }

    /**
     * 批量逻辑删除入库单（事务内逐单先回退正常单据库存，再逻辑删除主表）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>初始化累计删除行数 {@code rows = 0}。</li>
     *   <li>当 {@code inIds != null} 时，循环调用 {@link #deleteEduStockInByInId(Long)} 对每张入库单依次执行：加行锁校验 → 若未作废则先作废回退库存 → 逻辑删除主表，并累加实际删除行数。</li>
     *   <li>若批量中任意一单回退失败抛出异常，依托方法级 {@code @Transactional} 事务将整批已回退库存与已标记删除的单据全部回滚。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}；整批删除处于同一事务边界内，保证批量删除“全成或全撤”，不直接调用 {@code StockInMapper.deleteEduStockInByInIds}（因后者无法逐单核对状态并回退库存）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockInController#remove} 校验 {@code stock:in:remove / edu:in:remove}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；{@code inIds} 为 {@code null} 或空数组时安全返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>重复 ID 与幂等：若 {@code inIds} 中包含重复 ID（如 {@code [1L, 1L]}），第一轮已置 {@code del_flag = '2'}，第二轮在同事务内 {@code selectEduStockInByInIdForUpdate} 过滤 {@code del_flag = '0'} 返回 {@code null}，自动跳过且不重复扣减库存。</li>
     *   <li>批内部分失败：若第二单库存不足或属 {@code status = "0"} 历史待核实单据，抛出 {@link ServiceException}，第一单的库存扣减与逻辑删除一并回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code DELETE /stock/in/{inIds}}（{@code /edu/in/{inIds}}）→ {@code StockInController#remove(Long[])} → 本方法</li>
     *       <li>单元测试：{@code StockInDeletionTest}（验证批量删除、重复 ID、批内失败整体回滚及空数组边界）</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：本类 {@link #deleteEduStockInByInId(Long)}（同事务内自调用）</li>
     *   <li>下游交互：间接通过 {@link #deleteEduStockInByInId(Long)} 与 {@link #cancelEduStockIn(Long)} 交互 {@code edu_stock_in}、{@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：返回累计逻辑删除行数至 {@code StockInController#remove}，经 {@code toAjax} 转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param inIds 需要逻辑删除的入库单主键 ID 数组（允许为 {@code null} 或空数组）
     * @return 实际逻辑删除的入库单主表行数（已跳过不存在或已删除的单据）
     * @throws ServiceException 当批量中任一单据回退库存失败或禁止删除/作废时抛出并整体回滚
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduStockInByInIds(Long[] inIds)
    {
        int rows = 0;
        if (inIds != null)
        {
            for (Long inId : inIds)
            {
                // 逐单走带行锁与库存回退的删除逻辑，而不直接批量 SQL 软删，避免正常单据库存未回退造成账实不符
                rows += deleteEduStockInByInId(inId);
            }
        }
        return rows;
    }

    /**
     * 逻辑删除单条入库单（事务内自动识别未作废单据并先回退库存，保留原始明细供审计追溯）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在事务内调用 {@link StockInMapper#selectEduStockInByInIdForUpdate(Long)} 对未逻辑删除的单据加排他行锁；若返回 {@code null}（记录不存在或已逻辑删除），直接返回 {@code 0} 实现幂等。</li>
     *   <li>判断单据状态：若尚未作废（{@code !"2".equals(stockIn.getStatus())}），先调用 {@link #cancelEduStockIn(Long)} 回退对应物品库存并将主表状态置为 {@code "2"}；若已作废则跳过库存回退，避免重复扣减。</li>
     *   <li>调用 {@link StockInMapper#deleteEduStockInByInId(Long)} 将主表置为 {@code del_flag = '2'}，故意保留 {@code edu_stock_in_item} 明细记录以备财务与仓储审计追溯。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional(rollbackFor = Exception.class)}；单条删除外部调用时独立开启事务，被 {@link #deleteEduStockInByInIds(Long[])} 同类自调用时共享外层批处理事务与行锁。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，通过批量接口由 {@code StockInController#remove} 控制删除权限。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>幂等与并发：多线程并发删除同一 {@code inId} 时，后到达线程在 {@code FOR UPDATE} 等待先到达线程提交后，再查得 {@code null} 并返回 {@code 0}，确保仅扣减一次库存、返回总删除数为 {@code 1}。</li>
     *   <li>历史待核实单据（{@code status = "0"}）或库存不足回退时，内部 {@link #cancelEduStockIn(Long)} 抛出 {@link ServiceException} 阻断删除并回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>本类 {@link #deleteEduStockInByInIds(Long[])}（进而来自 {@code DELETE /stock/in/{inIds}} → {@code StockInController#remove}）</li>
     *       <li>单元测试：{@code StockInDeletionTest}（直接测试单条删除、并发删除、历史单据拦截等）</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：本类 {@link #cancelEduStockIn(Long)}（当状态不为 {@code "2"} 时调用）</li>
     *   <li>下游交互：
     *     <ol>
     *       <li>{@link StockInMapper#selectEduStockInByInIdForUpdate(Long)} → 加锁查询表 {@code edu_stock_in}</li>
     *       <li>（条件触发）{@link #cancelEduStockIn(Long)} → 扣减 {@code edu_goods.stock_num} 并置 {@code edu_stock_in.status = '2'}</li>
     *       <li>{@link StockInMapper#deleteEduStockInByInId(Long)} → 更新表 {@code edu_stock_in.del_flag = '2'}（不删 {@code edu_stock_in_item}）</li>
     *     </ol>
     *   </li>
     *   <li>返回流向：返回逻辑删除影响行数（{@code 1} 或 {@code 0}）至 {@link #deleteEduStockInByInIds(Long[])} 或测试调用方。</li>
     * </ul>
     * 
     * @param inId 待逻辑删除的入库单主键 ID
     * @return 逻辑删除影响行数（成功删除返回 {@code 1}，记录不存在或已删除返回 {@code 0}）
     * @throws ServiceException 当单据未作废且在执行 {@link #cancelEduStockIn(Long)} 回退库存时发生业务拦截或库存不足时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduStockInByInId(Long inId)
    {
        // 加行锁读取未删除单据；若已被其他请求或同批重复 ID 逻辑删除，则直接返回 0 保持幂等
        StockIn stockIn = stockInMapper.selectEduStockInByInIdForUpdate(inId);
        if (stockIn == null)
        {
            return 0;
        }
        // 已作废单据在作废时已回退过库存，仅对尚未作废的单据补执行作废回退流程，防止重复扣减
        if (!"2".equals(stockIn.getStatus()))
        {
            cancelEduStockIn(inId);
        }
        // 仅软删主表而保留 edu_stock_in_item 明细，确保历史入库数量与金额可随时审计追溯
        return stockInMapper.deleteEduStockInByInId(inId);
    }

    /**
     * 入库类型编码规范化（内部辅助方法）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若入参为空字符串或 {@code null}，默认归类为 {@code "1"}（采购入库）。</li>
     *   <li>去除首尾空白后匹配中文名称或简称：采购入库/采购 → {@code "1"}；调拨入库/调拨 → {@code "2"}；捐赠入库/捐赠/其他入库/其他 → {@code "3"}；盘盈入库/盘盈 → {@code "4"}。</li>
     *   <li>未命中中文别名（如前端已直接传标准编码 {@code "1"}~{@code "4"}）时原样返回去除空白后的字符串。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：私有纯内存转换方法，无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不抛出异常；对 {@code null}、空串及前后带空格的中文描述均做安全容错。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：仅由本类 {@link #insertEduStockIn(StockIn)} 在校验供应商前调用。</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}</li>
     *   <li>下游交互：无数据库或外部服务交互；转换后的单字符编码将写入 {@code edu_stock_in.in_type}。</li>
     *   <li>返回流向：返回规范化后的入库类型编码回填至 {@code stockIn.inType}，参与后续是否强校验供应商的分支判断。</li>
     * </ul>
     *
     * @param inType 前端传入的入库类型字符串（支持编码 {@code "1"}~{@code "4"}、中文名称或为空）
     * @return 规范化后的入库类型编码（{@code "1"}-采购入库、{@code "2"}-调拨入库、{@code "3"}-其他/捐赠入库、{@code "4"}-盘盈入库；非空未知值原样透传）
     */
    private String normalizeInType(String inType)
    {
        if (StringUtils.isEmpty(inType))
        {
            return "1";
        }
        String t = inType.trim();
        switch (t)
        {
            case "采购入库": case "采购": return "1";
            case "调拨入库": case "调拨": return "2";
            // 捐赠入库与系统字典"3-其他入库"合并归口，便于统一统计非采购类无偿来源入库
            case "捐赠入库": case "捐赠": return "3";
            case "盘盈入库": case "盘盈": return "4";
            case "其他入库": case "其他": return "3";
            default: return t;
        }
    }
}
