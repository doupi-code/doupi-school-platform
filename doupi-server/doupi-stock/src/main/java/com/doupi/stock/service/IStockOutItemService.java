package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockOutItem;

/**
 * 出库单明细 Service 业务接口
 * <p>
 * 所属分层：Service（业务逻辑接口层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义出库单明细实体（{@link StockOutItem}）的基础 CRUD 业务契约，覆盖按明细主键查询、多条件筛选查询明细列表、新增单条明细、修改明细及单条/批量物理删除明细。</li>
 *   <li>与出库主表服务 {@link IStockOutService} 分工明确：常规出库单保存、库存扣减与作废/删除回补由 {@link IStockOutService} 统一在事务内控制，本接口提供独立的明细台账查询、导出与单表运维能力。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>领域模型：依赖 {@link StockOutItem}（出库单明细实体）及 JDK {@link List} 集合。</li>
 *   <li>标准实现类 {@code com.doupi.stock.service.impl.StockOutItemServiceImpl} 进一步依赖 {@code StockOutItemMapper} 与 {@code com.doupi.common.utils.DateUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务于管理后台出库单明细表的分页检索、Excel 导出及单条明细维护操作。</li>
 *   <li>注意：本接口仅操作明细表 {@code edu_stock_out_item}，不自动扣减或回补 {@code edu_goods.stock_num} 库存数量。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockOutItemController}（路由前缀 {@code /stock/outItem} 与兼容前缀 {@code /edu/outItem}）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与实现：
 *     <ol>
 *       <li>唯一实现类：{@code com.doupi.stock.service.impl.StockOutItemServiceImpl}</li>
 *       <li>底层 Mapper 与数据表：{@code StockOutItemMapper}（主表 {@code edu_stock_out_item}，查询时左连接 {@code edu_goods} 补全物品名称、规格、单位及当前库存）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IStockOutItemService 
{
    /**
     * 根据主键查询单条出库单明细信息
     * <p>
     * 核心业务逻辑步骤（由 {@code StockOutItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接委派 {@code StockOutItemMapper.selectEduStockOutItemByItemId(itemId)} 查询出库明细记录。</li>
     *   <li>Mapper 左连接 {@code edu_goods} 补全物品名称 {@code goodsName}、规格 {@code spec}、单位 {@code unit} 及当前库存 {@code stockNum}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：由上游 {@code StockOutItemController.getInfo} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:query,edu:outItem:query')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 异常由 {@code GlobalExceptionHandler} 统一处理。</li>
     *   <li>空值与边界：当 {@code itemId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemController.getInfo(Long)}（{@code GET /stock/outItem/{itemId}} 及兼容路径 {@code GET /edu/outItem/{itemId}}）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockOutItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/outItem/{itemId}} → {@code IStockOutItemService.selectEduStockOutItemByItemId} → {@code StockOutItemServiceImpl.selectEduStockOutItemByItemId} → {@code StockOutItemMapper.selectEduStockOutItemByItemId} → 联查表 {@code edu_stock_out_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：返回的 {@link StockOutItem} 经 {@code StockOutItemController.getInfo} 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param itemId 出库单明细主键（对应 {@code edu_stock_out_item.item_id}）
     * @return 出库单明细详情 {@link StockOutItem}（含关联物品信息）；不存在时返回 {@code null}
     */
    public StockOutItem selectEduStockOutItemByItemId(Long itemId);

    /**
     * 按条件查询出库单明细列表
     * <p>
     * 核心业务逻辑步骤（由 {@code StockOutItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接调用 {@code StockOutItemMapper.selectEduStockOutItemList(stockOutItem)}。</li>
     *   <li>Mapper 联查 {@code edu_stock_out_item} 与 {@code edu_goods}，支持按出库单 ID {@code outId}、物品 ID {@code goodsId} 与出库数量 {@code quantity} 过滤。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：由上游 {@code StockOutItemController.list}（{@code stock:outItem:list,edu:outItem:list}）与 {@code StockOutItemController.export}（{@code stock:outItem:export,edu:outItem:export}）通过 {@code @PreAuthorize} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，过滤条件均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；数据库异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：条件全为空时返回全量出库明细；无匹配数据时返回空集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemController.list(StockOutItem)}（{@code GET /stock/outItem/list}，分页查询）与 {@code StockOutItemController.export(HttpServletResponse, StockOutItem)}（{@code POST /stock/outItem/export}，全量导出），含兼容路径 {@code /edu/outItem/*}。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockOutItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/outItem/list} 或 {@code POST /stock/outItem/export} → {@code IStockOutItemService.selectEduStockOutItemList} → {@code StockOutItemServiceImpl.selectEduStockOutItemList} → {@code StockOutItemMapper.selectEduStockOutItemList} → 联查表 {@code edu_stock_out_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：返回至 {@code StockOutItemController}，分别通过 {@code getDataTable(list)} 封装分页响应或通过 {@code ExcelUtil} 写出 Excel 文件流。</li>
     * </ul>
     * 
     * @param stockOutItem 出库单明细查询条件对象（支持 {@code outId}、{@code goodsId}、{@code quantity} 过滤）
     * @return 出库单明细 {@link StockOutItem} 集合（无记录时返回空集合）
     */
    public List<StockOutItem> selectEduStockOutItemList(StockOutItem stockOutItem);

    /**
     * 新增单条出库单明细（不触发库存扣减）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockOutItemServiceImpl} 实现）：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 填充 {@code createTime}。</li>
     *   <li>调用 {@code StockOutItemMapper.insertEduStockOutItem(stockOutItem)} 插入单条明细并回填自增主键 {@code itemId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code INSERT} 操作）。</li>
     *   <li>权限校验：由上游 {@code StockOutItemController.add} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:add,edu:outItem:add')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：入参为 {@code null} 时抛出 {@code NullPointerException}；数据库约束异常由 {@code GlobalExceptionHandler} 捕获。</li>
     *   <li>边界说明：本方法不扣减 {@code edu_goods.stock_num}，常规出库业务应调用 {@code IStockOutService} 的整单新增接口。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemController.add(StockOutItem)}（{@code POST /stock/outItem} 及兼容路径 {@code POST /edu/outItem}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockOutItemMapper}。</li>
     *   <li>下游交互：{@code POST /stock/outItem} → {@code IStockOutItemService.insertEduStockOutItem} → {@code StockOutItemServiceImpl.insertEduStockOutItem} → {@code StockOutItemMapper.insertEduStockOutItem} → 写入表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：返回插入受影响行数至 {@code StockOutItemController.add}，经 {@code toAjax(int)} 转为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockOutItem 待新增的出库单明细实体
     * @return 数据库插入受影响行数（成功返回 {@code 1}）
     */
    public int insertEduStockOutItem(StockOutItem stockOutItem);

    /**
     * 修改出库单明细（不触发库存变更）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockOutItemServiceImpl} 实现）：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 刷新 {@code updateTime}。</li>
     *   <li>调用 {@code StockOutItemMapper.updateEduStockOutItem(stockOutItem)} 按非空字段动态更新出库明细记录。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 操作）。</li>
     *   <li>权限校验：由上游 {@code StockOutItemController.edit} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:edit,edu:outItem:edit')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，须携带有效 {@code itemId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：入参为 {@code null} 时触发 {@code NullPointerException}；SQL 异常由全局异常处理器捕获。</li>
     *   <li>边界说明：{@code itemId} 不存在时 SQL 影响行数为 {@code 0}；本方法不联动修正 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemController.edit(StockOutItem)}（{@code PUT /stock/outItem} 及兼容路径 {@code PUT /edu/outItem}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockOutItemMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/outItem} → {@code IStockOutItemService.updateEduStockOutItem} → {@code StockOutItemServiceImpl.updateEduStockOutItem} → {@code StockOutItemMapper.updateEduStockOutItem} → 更新表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：返回更新受影响行数至 {@code StockOutItemController.edit}，经 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回。</li>
     * </ul>
     * 
     * @param stockOutItem 待修改的出库单明细实体（须包含有效 {@code itemId}）
     * @return 数据库更新受影响行数（成功返回 {@code 1}，未命中返回 {@code 0}）
     */
    public int updateEduStockOutItem(StockOutItem stockOutItem);

    /**
     * 批量物理删除出库单明细信息（不回补库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockOutItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接将 {@code itemIds} 传给 {@code StockOutItemMapper.deleteEduStockOutItemByItemIds(itemIds)}。</li>
     *   <li>Mapper 执行物理 {@code DELETE FROM edu_stock_out_item WHERE item_id IN (...)}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量物理删除 SQL）。</li>
     *   <li>权限校验：由上游 {@code StockOutItemController.remove} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:remove,edu:outItem:remove')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：入参为 {@code null} 或空数组会导致 MyBatis {@code <foreach>} 构造空 {@code IN ()} 子句并抛出 SQL 异常，由 {@code GlobalExceptionHandler} 捕获。</li>
     *   <li>边界说明：本方法为物理删除且不回补物品库存；如需作废/删除出库单并回补库存，应通过 {@code IStockOutService} 执行整单处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemController.remove(Long[])}（{@code DELETE /stock/outItem/{itemIds}} 及兼容路径 {@code DELETE /edu/outItem/{itemIds}}）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockOutItemMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/outItem/{itemIds}} → {@code IStockOutItemService.deleteEduStockOutItemByItemIds} → {@code StockOutItemServiceImpl.deleteEduStockOutItemByItemIds} → {@code StockOutItemMapper.deleteEduStockOutItemByItemIds} → 物理删除表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：返回物理删除受影响行数至 {@code StockOutItemController.remove}，经 {@code toAjax(int)} 返回 {@code AjaxResult} 给前端。</li>
     * </ul>
     * 
     * @param itemIds 需要删除的出库单明细主键集合（不可为 {@code null} 或空数组）
     * @return 数据库物理删除受影响的行数
     */
    public int deleteEduStockOutItemByItemIds(Long[] itemIds);

    /**
     * 物理删除单条出库单明细信息（不回补库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockOutItemServiceImpl} 实现）：
     * <ol>
     *   <li>直接调用 {@code StockOutItemMapper.deleteEduStockOutItemByItemId(itemId)} 按主键物理删除单条明细记录。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条物理删除 SQL）。</li>
     *   <li>权限校验：接口层无注解；当前仓库中暂无外部 Controller 直接调用本单条删除方法（前端删除统一走批量接口 {@link #deleteEduStockOutItemByItemIds(Long[])}）。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：{@code itemId} 为 {@code null} 或记录不存在时返回 {@code 0}；不触发库存回补。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前仓库无外部 Controller 直接调用（保留作单条明细删除能力）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockOutItemMapper}。</li>
     *   <li>下游交互：{@code IStockOutItemService.deleteEduStockOutItemByItemId} → {@code StockOutItemServiceImpl.deleteEduStockOutItemByItemId} → {@code StockOutItemMapper.deleteEduStockOutItemByItemId} → 物理删除表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：返回删除受影响行数（成功为 {@code 1}，未命中为 {@code 0}）给调用方。</li>
     * </ul>
     * 
     * @param itemId 出库单明细主键（对应 {@code edu_stock_out_item.item_id}）
     * @return 数据库物理删除受影响的行数
     */
    public int deleteEduStockOutItemByItemId(Long itemId);
}
