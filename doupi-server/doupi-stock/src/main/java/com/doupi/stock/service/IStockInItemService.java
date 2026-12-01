package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockInItem;

/**
 * 入库单明细 Service 业务接口
 * <p>
 * 所属分层：Service（业务逻辑接口层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义入库单明细实体（{@link StockInItem}）的基础 CRUD 业务接口，支持按明细主键查询、按入库单/物品等条件查询明细列表、新增单条明细、修改明细及单条/批量物理删除明细。</li>
 *   <li>与主表联动接口 {@link IStockInService} 分工明确：整单入库与库存累加/回退由 {@link IStockInService} 事务控制，本接口主要服务于明细台账独立检索、导出与运维级单表维护。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>领域模型：依赖 {@link StockInItem}（入库单明细实体）及 JDK {@link List} 集合。</li>
 *   <li>标准实现类 {@code com.doupi.stock.service.impl.StockInItemServiceImpl} 进一步依赖 {@code StockInItemMapper} 与 {@code com.doupi.common.utils.DateUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务于管理后台对入库明细记录的独立分页查询、Excel 导出及单条明细维护接口。</li>
 *   <li>注意：本接口的增删改操作仅操作明细表 {@code edu_stock_in_item}，不会联动修改主表状态或 {@code edu_goods.stock_num} 库存数量。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockInItemController}（路由前缀 {@code /stock/inItem} 与兼容前缀 {@code /edu/inItem}）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与实现：
 *     <ol>
 *       <li>唯一实现类：{@code com.doupi.stock.service.impl.StockInItemServiceImpl}</li>
 *       <li>底层 Mapper 与数据表：{@code StockInItemMapper}（主表 {@code edu_stock_in_item}，查询时左连接 {@code edu_goods} 补全物品名称、规格、单位和当前库存）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IStockInItemService 
{
    /**
     * 根据主键查询单条入库单明细信息
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接委派 {@code StockInItemMapper.selectEduStockInItemByItemId(itemId)} 查询明细记录。</li>
     *   <li>Mapper 关联 {@code edu_goods} 带出物品名称 {@code goodsName}、规格 {@code spec}、单位 {@code unit} 及当前库存 {@code stockNum}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：由上游 {@code StockInItemController.getInfo} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:query,edu:inItem:query')")} 控制访问权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：当 {@code itemId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController.getInfo(Long)}（{@code GET /stock/inItem/{itemId}} 及兼容路径 {@code GET /edu/inItem/{itemId}}）。</li>
     *   <li>内部依赖：实现类直接调用 {@code StockInItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/inItem/{itemId}} → {@code IStockInItemService.selectEduStockInItemByItemId} → {@code StockInItemServiceImpl.selectEduStockInItemByItemId} → {@code StockInItemMapper.selectEduStockInItemByItemId} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：返回的 {@link StockInItem} 经 {@code StockInItemController.getInfo} 包装为 {@code AjaxResult} 返回客户端。</li>
     * </ul>
     * 
     * @param itemId 入库单明细主键（对应 {@code edu_stock_in_item.item_id}）
     * @return 入库单明细对象 {@link StockInItem}（含关联物品信息）；不存在时返回 {@code null}
     */
    public StockInItem selectEduStockInItemByItemId(Long itemId);

    /**
     * 按条件查询入库单明细列表
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接调用 {@code StockInItemMapper.selectEduStockInItemList(stockInItem)}。</li>
     *   <li>Mapper 联查 {@code edu_stock_in_item} 与 {@code edu_goods}，支持按入库单 ID {@code inId}、物品 ID {@code goodsId}、数量 {@code quantity}、单价 {@code price} 与金额 {@code amount} 精确过滤。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：由上游 {@code StockInItemController.list}（{@code stock:inItem:list,edu:inItem:list}）与 {@code StockInItemController.export}（{@code stock:inItem:export,edu:inItem:export}）通过 {@code @PreAuthorize} 校验。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，筛选条件均为可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 执行异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：条件字段全部为空时返回全量入库明细；无匹配数据时返回空集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController.list(StockInItem)}（{@code GET /stock/inItem/list}，分页查询）与 {@code StockInItemController.export(HttpServletResponse, StockInItem)}（{@code POST /stock/inItem/export}，Excel 导出），含兼容路径 {@code /edu/inItem/*}。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockInItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/inItem/list} 或 {@code POST /stock/inItem/export} → {@code IStockInItemService.selectEduStockInItemList} → {@code StockInItemServiceImpl.selectEduStockInItemList} → {@code StockInItemMapper.selectEduStockInItemList} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：返回至 {@code StockInItemController}，分别通过 {@code getDataTable(list)} 封装分页结果或通过 {@code ExcelUtil} 输出 Excel 流。</li>
     * </ul>
     * 
     * @param stockInItem 入库单明细查询条件对象（支持 {@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount} 等条件过滤）
     * @return 入库单明细 {@link StockInItem} 集合（无记录时返回空集合）
     */
    public List<StockInItem> selectEduStockInItemList(StockInItem stockInItem);

    /**
     * 新增单条入库单明细（不触发库存变更）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInItemServiceImpl} 实现）：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 为 {@code stockInItem} 填充 {@code createTime}。</li>
     *   <li>调用 {@code StockInItemMapper.insertEduStockInItem(stockInItem)} 执行单表插入并回填自增主键 {@code itemId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code INSERT} 操作）。</li>
     *   <li>权限校验：由上游 {@code StockInItemController.add} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:add,edu:inItem:add')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：入参为 {@code null} 时触发 {@code NullPointerException}；数据库非空或类型约束异常由 {@code GlobalExceptionHandler} 拦截。</li>
     *   <li>边界说明：本方法不重算行金额也不累加 {@code edu_goods.stock_num}，常规入库业务应使用 {@link IStockInService#insertEduStockIn(com.doupi.stock.domain.StockIn)}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController.add(StockInItem)}（{@code POST /stock/inItem} 及兼容路径 {@code POST /edu/inItem}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockInItemMapper}。</li>
     *   <li>下游交互：{@code POST /stock/inItem} → {@code IStockInItemService.insertEduStockInItem} → {@code StockInItemServiceImpl.insertEduStockInItem} → {@code StockInItemMapper.insertEduStockInItem} → 写入表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回插入受影响行数至 {@code StockInItemController.add}，通过 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回。</li>
     * </ul>
     * 
     * @param stockInItem 待新增的入库单明细对象
     * @return 数据库插入受影响行数（成功返回 {@code 1}）
     */
    public int insertEduStockInItem(StockInItem stockInItem);

    /**
     * 修改入库单明细（不触发库存变更）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInItemServiceImpl} 实现）：
     * <ol>
     *   <li>刷新 {@code stockInItem.updateTime} 为当前服务器时间。</li>
     *   <li>调用 {@code StockInItemMapper.updateEduStockInItem(stockInItem)} 按非空字段动态更新指定明细记录。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 操作）。</li>
     *   <li>权限校验：由上游 {@code StockInItemController.edit} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:edit,edu:inItem:edit')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，需携带有效主键 {@code itemId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：入参为 {@code null} 时触发 {@code NullPointerException}；数据库异常由全局异常处理器捕获。</li>
     *   <li>边界说明：{@code itemId} 不存在时 SQL 影响行数为 {@code 0}；本方法不联动调整物品库存，若需修正已入库数量应作废原入库单后重新录单。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController.edit(StockInItem)}（{@code PUT /stock/inItem} 及兼容路径 {@code PUT /edu/inItem}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockInItemMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/inItem} → {@code IStockInItemService.updateEduStockInItem} → {@code StockInItemServiceImpl.updateEduStockInItem} → {@code StockInItemMapper.updateEduStockInItem} → 更新表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回更新受影响行数至 {@code StockInItemController.edit}，经 {@code toAjax(int)} 转为 {@code AjaxResult} 返回。</li>
     * </ul>
     * 
     * @param stockInItem 待修改的入库单明细对象（须携带有效 {@code itemId}）
     * @return 数据库更新受影响行数（成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int updateEduStockInItem(StockInItem stockInItem);

    /**
     * 批量物理删除入库单明细信息（不回退库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接将主键数组 {@code itemIds} 传递至 {@code StockInItemMapper.deleteEduStockInItemByItemIds(itemIds)}。</li>
     *   <li>Mapper 执行物理 {@code DELETE FROM edu_stock_in_item WHERE item_id IN (...)}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量物理删除 SQL）。</li>
     *   <li>权限校验：由上游 {@code StockInItemController.remove} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:remove,edu:inItem:remove')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：传入 {@code null} 或空数组会导致 MyBatis {@code <foreach>} 产生空 {@code IN ()} 子句并抛出 SQL 异常，由 {@code GlobalExceptionHandler} 拦截。</li>
     *   <li>边界说明：本方法为物理删除且不回退 {@code edu_goods.stock_num}；若需作废并回退库存请调用 {@link IStockInService#cancelEduStockIn(Long)} 或 {@link IStockInService#deleteEduStockInByInIds(Long[])}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController.remove(Long[])}（{@code DELETE /stock/inItem/{itemIds}} 及兼容路径 {@code DELETE /edu/inItem/{itemIds}}）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockInItemMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/inItem/{itemIds}} → {@code IStockInItemService.deleteEduStockInItemByItemIds} → {@code StockInItemServiceImpl.deleteEduStockInItemByItemIds} → {@code StockInItemMapper.deleteEduStockInItemByItemIds} → 物理删除表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回实际删除行数至 {@code StockInItemController.remove}，通过 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param itemIds 需要删除的入库单明细主键集合（不可为 {@code null} 或空数组）
     * @return 数据库物理删除受影响的行数
     */
    public int deleteEduStockInItemByItemIds(Long[] itemIds);

    /**
     * 物理删除单条入库单明细信息（不回退库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockInItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接调用 {@code StockInItemMapper.deleteEduStockInItemByItemId(itemId)} 按主键物理删除明细行。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条物理删除 SQL）。</li>
     *   <li>权限校验：接口层无注解；当前仓库中暂无外部 Controller 直接调用本单条删除方法（前端删除统一走批量接口 {@link #deleteEduStockInItemByItemIds(Long[])}）。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：{@code itemId} 为 {@code null} 或记录不存在时返回 {@code 0}；不触发库存回退。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前仓库无外部 Controller 直接调用（保留作单条明细删除能力）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockInItemMapper}。</li>
     *   <li>下游交互：{@code IStockInItemService.deleteEduStockInItemByItemId} → {@code StockInItemServiceImpl.deleteEduStockInItemByItemId} → {@code StockInItemMapper.deleteEduStockInItemByItemId} → 物理删除表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回删除受影响行数（成功为 {@code 1}，未命中为 {@code 0}）给调用方。</li>
     * </ul>
     * 
     * @param itemId 入库单明细主键（对应 {@code edu_stock_in_item.item_id}）
     * @return 数据库物理删除受影响的行数
     */
    public int deleteEduStockInItemByItemId(Long itemId);
}
