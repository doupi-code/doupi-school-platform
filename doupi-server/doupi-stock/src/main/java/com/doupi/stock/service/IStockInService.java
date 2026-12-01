package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockIn;

/**
 * 入库单 Service 业务接口
 * <p>
 * 所属分层：Service（业务逻辑接口层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义校园物资入库单的核心业务契约，包括入库单详情查询（含明细与总金额自动汇总）、入库单条件分页/全量列表查询、新增入库单（事务联动实时累加物品库存）、修改入库单主表、作废入库单（悲观行锁并发控制并条件扣减回退库存）以及单条/批量逻辑删除（先自动回退未作废单据库存，再逻辑删除主表并保留明细追溯）。</li>
 *   <li>作为仓储入库账实一致性的核心服务接口，确保“采购必选供应商”、“入库加库存、作废/删除正常单减库存且不扣成负数”、“历史待核实单据（{@code status="0"}）禁止直接作废/删除”等规则严格受事务与锁保护。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>领域模型：依赖 {@link StockIn}（入库单主表实体）及 JDK {@link List} 集合。</li>
 *   <li>标准实现类 {@code com.doupi.stock.service.impl.StockInServiceImpl} 进一步依赖 {@code StockInMapper}、{@code StockInItemMapper}、{@code StockGoodsMapper}、{@code IStockSeqService}（依赖 Redis 序列号缓存）、{@code SecurityUtils}、{@code DateUtils}、{@code StringUtils}、{@code ServiceException}、{@code BigDecimal} 与 Spring {@code @Transactional}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政/后勤仓库人员办理采购入库、调拨入库、捐赠/其他入库及盘盈入库，并为运营数据大屏提供最新采购入库实时流水。</li>
 *   <li>支撑并发场景下的安全作废与删除（单元测试 {@code StockInDeletionTest} 基于 H2 + MyBatis + Spring 事务代理验证了单删、批删、幂等防重复扣减及多线程并发删除仅扣减一次库存的行为）。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockInController}（路由前缀 {@code /stock/in} 与兼容前缀 {@code /edu/in}）</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（方法 {@code buildScreenDataMap()} 拉取入库流水组装 {@code stock.recentInList} 与 {@code activities}，供 {@code GET /screen/data} 与 SSE {@code GET /screen/stream} 使用）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockInDeletionTest}（集成测试验证删除与作废回退库存语义）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与实现：
 *     <ol>
 *       <li>唯一实现类：{@code com.doupi.stock.service.impl.StockInServiceImpl}</li>
 *       <li>底层 Mapper 与数据表：{@code StockInMapper}（主表 {@code edu_stock_in}，左联 {@code edu_supplier}、{@code sys_user}）、{@code StockInItemMapper}（表 {@code edu_stock_in_item}，左联 {@code edu_goods}）、{@code StockGoodsMapper}（表 {@code edu_goods}）及 {@code IStockSeqService}（Redis 键 {@code seq:edu:RK:yyyyMMdd}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IStockInService 
{
    /**
     * 查询入库单详细信息（含关联明细列表与总金额自动汇总）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>调用 {@code StockInMapper.selectEduStockInByInId(inId)} 查询入库主表（联查供应商名 {@code supplierName} 与经办人昵称 {@code operatorNickName}）。</li>
     *   <li>若主表存在，继续调用 {@code StockInItemMapper.selectItemsByInId(inId)} 拉取全部明细 {@code StockInItem} 并设置到 {@code stockIn.itemList}。</li>
     *   <li>汇总总金额 {@code totalAmount}：若明细列表非空则累加各明细 {@code amount}；若明细为空但存在历史确认总金额 {@code declaredAmount}，则使用 {@code declaredAmount} 兜底。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：由上游 {@code StockInController.getInfo} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:in:query,edu:in:query')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；数据库异常向上抛出由 {@code GlobalExceptionHandler} 处理。</li>
     *   <li>空值与边界：{@code inId} 为 {@code null} 或主表不存在时直接返回 {@code null}；单条明细 {@code amount} 为 {@code null} 时安全跳过；历史导入无明细的单据可依赖 {@code declaredAmount} 正常展示总金额。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo(Long)}（{@code GET /stock/in/{inId}} 及兼容路径 {@code GET /edu/in/{inId}}）。</li>
     *   <li>内部依赖：实现类调用 {@code StockInMapper}、{@code StockInItemMapper} 与 {@code BigDecimal} 汇总。</li>
     *   <li>下游交互：{@code GET /stock/in/{inId}} → {@code IStockInService.selectEduStockInByInId} → {@code StockInServiceImpl.selectEduStockInByInId} → {@code StockInMapper.selectEduStockInByInId}（联查 {@code edu_stock_in}、{@code edu_supplier}、{@code sys_user}）+ {@code StockInItemMapper.selectItemsByInId}（联查 {@code edu_stock_in_item}、{@code edu_goods}）。</li>
     *   <li>返回流向：返回的 {@link StockIn} 经 {@code StockInController.getInfo} 封装为 {@code AjaxResult} 返回前端，供入库单详情弹窗展示。</li>
     * </ul>
     * 
     * @param inId 入库单主键（对应 {@code edu_stock_in.in_id}）
     * @return 装配好 {@code itemList} 与 {@code totalAmount} 的入库单详情 {@link StockIn}；记录不存在时返回 {@code null}
     */
    public StockIn selectEduStockInByInId(Long inId);

    /**
     * 按条件查询未删除的入库单主表列表
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>直接委派 {@code StockInMapper.selectEduStockInList(stockIn)} 查询入库主表集合。</li>
     *   <li>Mapper 固定过滤 {@code i.del_flag = '0'} 并左连接 {@code edu_supplier} 与 {@code sys_user}，支持按入库单号模糊、入库类型、供应商、入库日期范围（{@code params.beginTime/endTime}）、经办人模糊与状态筛选，按 {@code i.in_id desc} 倒序排列。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：在 {@code StockInController.list}（{@code stock:in:list,edu:in:list}）与 {@code StockInController.export}（{@code stock:in:export,edu:in:export}）中通过 {@code @PreAuthorize} 鉴权；{@code DoupiScreenController.buildScreenDataMap} 在大屏公开端点下直接调用。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，所有过滤条件均为可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：传入空条件实体时返回全部未删除入库单；无匹配数据时返回空集合；列表查询不级联加载 {@code itemList}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code StockInController.list(StockIn)}（{@code GET /stock/in/list}，分页查询）与 {@code StockInController.export(HttpServletResponse, StockIn)}（{@code POST /stock/in/export}，全量导出），含兼容路径 {@code /edu/in/*}。</li>
     *       <li>{@code DoupiScreenController.buildScreenDataMap()}（{@code GET /screen/data} 与 SSE {@code GET /screen/stream} 内部调用，截取最新 15 条入库流水及最近 3 条综合动态）。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：实现类直接委派 {@code StockInMapper}。</li>
     *   <li>下游交互：{@code GET /stock/in/list} 或 {@code /screen/data} → {@code IStockInService.selectEduStockInList} → {@code StockInServiceImpl.selectEduStockInList} → {@code StockInMapper.selectEduStockInList} → 联查表 {@code edu_stock_in}、{@code edu_supplier}、{@code sys_user}。</li>
     *   <li>返回流向：在 {@code StockInController} 中封装为 {@code TableDataInfo} 或导出为 Excel；在 {@code DoupiScreenController} 中组装为大屏 {@code stock.recentInList} 与 {@code activities}。</li>
     * </ul>
     * 
     * @param stockIn 入库单查询条件对象（支持 {@code inNo} 模糊、{@code inType}、{@code supplierId}、{@code operator} 模糊、{@code status}、{@code params.beginTime/endTime}）
     * @return 入库单 {@link StockIn} 集合（按 {@code in_id} 倒序；无数据时为空集合）
     */
    public List<StockIn> selectEduStockInList(StockIn stockIn);

    /**
     * 新增入库单（事务控制，生成单号并实时累加对应物品库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>校验 {@code stockIn.getItemList()} 非空；调用私有方法将 {@code inType} 规范化为单字符编码（1-采购、2-调拨、3-其他/捐赠、4-盘盈），若为采购入库（{@code "1"}）则校验必须选择 {@code supplierId}。</li>
     *   <li>遍历校验每条明细：必选 {@code goodsId}、入库数量 {@code quantity > 0}，并计算行金额 {@code amount = price * quantity}（单价为空则置 {@code BigDecimal.ZERO}）。</li>
     *   <li>调用 {@code IStockSeqService.generateNo("RK")} 生成唯一入库单号，初始化 {@code status="1"}（正常）、{@code delFlag="0"}、默认 {@code inTime}、当前登录用户昵称 {@code operator} 与用户 ID {@code operatorId} 及 {@code createTime}。</li>
     *   <li>插入入库主表 {@code edu_stock_in}，随后循环明细调用 {@code StockGoodsMapper.addStock} 实时累加 {@code edu_goods.stock_num}，最后批量插入明细表 {@code edu_stock_in_item}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockInServiceImpl.insertEduStockIn} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保证主表、明细表与库存累加原子提交或回滚。</li>
     *   <li>权限校验：由上游 {@code StockInController.add} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:in:add,edu:in:add')")} 鉴权。</li>
     *   <li>参数校验：接口无校验注解，明细非空、采购供应商必填、物品与数量合法性均在实现类内部校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：明细为空、采购入库无供应商、明细未选物品或数量 {@code <= 0} 时，实现类抛出 {@code ServiceException}，触发事务回滚并由 {@code GlobalExceptionHandler} 返回具体提示。</li>
     *   <li>空值与并发：{@code inType} 为空时默认规范化为 {@code "1"}；{@code operator}/{@code operatorId} 为空时从 Spring Security 登录态自动获取（登录态昵称为空时兜底 {@code createBy} 或 {@code "管理员"}）；单号由 Redis 原子序列保证并发唯一，库存累加采用数据库 {@code stock_num = stock_num + #{num}} 原子更新。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.add(StockIn)}（{@code POST /stock/in} 及兼容路径 {@code POST /edu/in}）。</li>
     *   <li>内部依赖：实现类调用 {@code IStockSeqService.generateNo("RK")}、{@code SecurityUtils}、{@code DateUtils}、{@code StringUtils}。</li>
     *   <li>下游交互：{@code POST /stock/in} → {@code IStockInService.insertEduStockIn} → {@code StockInServiceImpl.insertEduStockIn} → {@code StockSeqServiceImpl.generateNo("RK")}（Redis 键 {@code seq:edu:RK:yyyyMMdd}）+ {@code StockInMapper.insertEduStockIn}（表 {@code edu_stock_in}）+ {@code StockGoodsMapper.addStock}（更新表 {@code edu_goods.stock_num}）+ {@code StockInItemMapper.batchInsertStockInItems}（表 {@code edu_stock_in_item}）。</li>
     *   <li>返回流向：返回插入主表的受影响行数至 {@code StockInController.add}，经 {@code toAjax(int)} 返回 {@code AjaxResult} 给前端。</li>
     * </ul>
     * 
     * @param stockIn 待新增的入库单实体（必须包含非空 {@code itemList}，采购入库时需包含 {@code supplierId}）
     * @return 数据库插入主表的受影响行数（成功返回 {@code 1}）
     */
    public int insertEduStockIn(StockIn stockIn);

    /**
     * 修改入库单主表信息（不重算明细与库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>刷新 {@code stockIn.updateTime} 为当前服务器时间。</li>
     *   <li>调用 {@code StockInMapper.updateEduStockIn(stockIn)} 按非空字段动态更新 {@code edu_stock_in} 主表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：由上游 {@code StockInController.edit} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:in:edit,edu:in:edit')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，须由调用方传入有效 {@code inId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：入参为 {@code null} 时触发 {@code NullPointerException}；数据库异常由全局异常处理器捕获。</li>
     *   <li>边界说明：{@code inId} 不存在时 SQL 影响行数为 {@code 0}；本方法不修改入库明细也不调整物品库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.edit(StockIn)}（{@code PUT /stock/in} 及兼容路径 {@code PUT /edu/in}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockInMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/in} → {@code IStockInService.updateEduStockIn} → {@code StockInServiceImpl.updateEduStockIn} → {@code StockInMapper.updateEduStockIn} → 更新表 {@code edu_stock_in}。</li>
     *   <li>返回流向：返回更新受影响行数至 {@code StockInController.edit}，经 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockIn 待修改的入库单主表对象（须包含有效 {@code inId}）
     * @return 数据库更新受影响行数（成功返回 {@code 1}，未命中返回 {@code 0}）
     */
    public int updateEduStockIn(StockIn stockIn);

    /**
     * 批量逻辑删除入库单（事务内自动先回退未作废单据库存，再逻辑删除）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>若 {@code inIds} 非空，逐个调用 {@link #deleteEduStockInByInId(Long)} 执行单据删除。</li>
     *   <li>对每张未删除单据先加行锁查询，若状态不为 {@code "2"}（已作废）则先调用 {@link #cancelEduStockIn(Long)} 安全回退对应物品库存，再逻辑删除主表并保留明细供审计。</li>
     *   <li>累计返回实际被逻辑删除的主表行数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockInServiceImpl.deleteEduStockInByInIds} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保障整批单据的库存回退与逻辑删除同成同败。</li>
     *   <li>权限校验：由上游 {@code StockInController.remove} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:in:remove,edu:in:remove')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：批量中任意单据为历史待核实状态（{@code "0"}）或对应物品库存不足以回退时，内部 {@code cancelEduStockIn} 抛出 {@code ServiceException}，导致整批事务回滚（前面已处理的单据库存与删除标记全部撤销）。</li>
     *   <li>空值与边界：{@code inIds} 为 {@code null} 或空数组时安全返回 {@code 0}；数组中包含重复 ID 时，首次删除置 {@code del_flag='2'} 后，同一事务内后续重复 ID 加锁查询返回 {@code null} 从而跳过，仅扣减一次库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.remove(Long[])}（{@code DELETE /stock/in/{inIds}} 及兼容路径 {@code DELETE /edu/in/{inIds}}）以及单元测试 {@code StockInDeletionTest}。</li>
     *   <li>内部依赖：实现类循环调用同类方法 {@code deleteEduStockInByInId(Long)}（注意内部直接调用在同一事务内执行）。</li>
     *   <li>下游交互：{@code DELETE /stock/in/{inIds}} → {@code IStockInService.deleteEduStockInByInIds} → {@code StockInServiceImpl.deleteEduStockInByInIds} → {@code StockInMapper.selectEduStockInByInIdForUpdate} +（必要时 {@code StockGoodsMapper.deductStock}、{@code StockInMapper.updateEduStockIn}）+ {@code StockInMapper.deleteEduStockInByInId} → 操作表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>返回流向：返回累计逻辑删除行数至 {@code StockInController.remove}，经 {@code toAjax(int)} 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param inIds 需要删除的入库单主键集合（允许为 {@code null} 或空数组，此时返回 {@code 0}）
     * @return 累计逻辑删除成功的入库单数量
     */
    public int deleteEduStockInByInIds(Long[] inIds);

    /**
     * 逻辑删除单条入库单信息（未作废单据先回退库存，已作废单据不重复扣减，保留原始明细供追溯）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>通过 {@code StockInMapper.selectEduStockInByInIdForUpdate(inId)} 加悲观行锁查询未删除的入库单（{@code del_flag = '0'}）。</li>
     *   <li>若单据不存在或已被逻辑删除，直接返回 {@code 0}。</li>
     *   <li>若单据当前状态不为 {@code "2"}（已作废），先调用 {@link #cancelEduStockIn(Long)} 校验并扣减回退对应物品库存、将状态置为 {@code "2"}。</li>
     *   <li>调用 {@code StockInMapper.deleteEduStockInByInId(inId)} 逻辑删除入库主表（{@code del_flag = '2'}），不删除 {@code edu_stock_in_item} 明细表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockInServiceImpl.deleteEduStockInByInId} 标注 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限校验：接口层无注解；被同服务 {@link #deleteEduStockInByInIds(Long[])} 及测试类 {@code StockInDeletionTest} 直接调用。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：若单据状态为 {@code "0"}（历史待核实）或物品当前库存低于入库数量，内部 {@code cancelEduStockIn} 抛出 {@code ServiceException} 并回滚事务。</li>
     *   <li>并发与幂等：通过 {@code FOR UPDATE} 串行化对同一 {@code inId} 的并发删除或作废请求；后进入的线程在锁释放后查询到 {@code del_flag='2'} 直接返回 {@code 0}，确保高并发下仅扣减一次库存；已作废单据直接跳过回退步骤直接逻辑删除。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：同类批量方法 {@code StockInServiceImpl.deleteEduStockInByInIds(Long[])} 及单元测试 {@code StockInDeletionTest}。</li>
     *   <li>内部依赖：实现类调用 {@code StockInMapper} 与同类方法 {@code cancelEduStockIn(Long)}。</li>
     *   <li>下游交互：{@code IStockInService.deleteEduStockInByInId} → {@code StockInServiceImpl.deleteEduStockInByInId} → {@code StockInMapper.selectEduStockInByInIdForUpdate} +（未作废时走 {@code cancelEduStockIn} 扣减 {@code edu_goods.stock_num}）+ {@code StockInMapper.deleteEduStockInByInId}（置 {@code edu_stock_in.del_flag='2'}）。</li>
     *   <li>返回流向：返回逻辑删除受影响行数（{@code 1} 或 {@code 0}）给调用方。</li>
     * </ul>
     * 
     * @param inId 入库单主键（对应 {@code edu_stock_in.in_id}）
     * @return 数据库逻辑删除受影响的行数（单据不存在或已删除返回 {@code 0}，成功删除返回 {@code 1}）
     */
    public int deleteEduStockInByInId(Long inId);

    /**
     * 作废入库单（行锁并发控制并条件扣减回退物品库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInServiceImpl} 实现）：
     * <ol>
     *   <li>调用 {@code StockInMapper.selectEduStockInByInIdForUpdate(inId)} 对未删除入库单加悲观行锁。</li>
     *   <li>校验单据存在性及状态机：拦截单据不存在、已作废（{@code status="2"}）及历史待核实单据（{@code status="0"}）。</li>
     *   <li>拉取入库单明细列表 {@code items}，逐项查询物品当前库存，确认物品存在且 {@code stockNum >= item.quantity}，再调用数据库条件原子扣减 {@code StockGoodsMapper.deductStock}（{@code WHERE stock_num >= num}）回退库存。</li>
     *   <li>全部明细安全回退后，将入库单状态更新为 {@code "2"}（已作废）并刷新 {@code updateTime}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockInServiceImpl.cancelEduStockIn} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保证库存回退与单据作废状态变更的原子性。</li>
     *   <li>权限校验：由上游 {@code StockInController.cancel} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:in:edit,edu:in:edit')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，所有状态与库存门槛校验在实现类执行。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：单据不存在（或已逻辑删除）、已作废、历史待核实（{@code status="0"}）、物品不存在、当前库存小于入库数量，或并发下 {@code deductStock} 返回 {@code 0} 行时，均抛出 {@code ServiceException}，触发整单事务回滚并由 {@code GlobalExceptionHandler} 返回错误信息。</li>
     *   <li>并发控制：{@code SELECT ... FOR UPDATE} 防止同一入库单被并发重复作废；{@code deductStock} 的条件 {@code stock_num >= #{num}} 防止与并发出库交错时将库存扣为负数。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.cancel(Long)}（{@code PUT /stock/in/cancel/{inId}} 及兼容路径 {@code PUT /edu/in/cancel/{inId}}）、同类方法 {@code deleteEduStockInByInId(Long)} 及单元测试 {@code StockInDeletionTest}。</li>
     *   <li>内部依赖：实现类调用 {@code StockInMapper}、{@code StockInItemMapper}、{@code StockGoodsMapper} 与 {@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code PUT /stock/in/cancel/{inId}} → {@code IStockInService.cancelEduStockIn} → {@code StockInServiceImpl.cancelEduStockIn} → {@code StockInMapper.selectEduStockInByInIdForUpdate}（表 {@code edu_stock_in}）+ {@code StockInItemMapper.selectItemsByInId}（表 {@code edu_stock_in_item}）+ {@code StockGoodsMapper.selectEduGoodsByGoodsId} / {@code deductStock}（表 {@code edu_goods}）+ {@code StockInMapper.updateEduStockIn}（更新 {@code edu_stock_in.status='2'}）。</li>
     *   <li>返回流向：返回主表状态更新受影响行数至 {@code StockInController.cancel}，经 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param inId 入库单主键（对应 {@code edu_stock_in.in_id}）
     * @return 主表状态更新的受影响行数（作废成功返回 {@code 1}）
     */
    public int cancelEduStockIn(Long inId);
}
