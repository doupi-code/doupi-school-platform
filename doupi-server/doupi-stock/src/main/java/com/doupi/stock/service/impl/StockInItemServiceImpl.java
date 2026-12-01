package com.doupi.stock.service.impl;

import java.util.List;
import com.doupi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.stock.mapper.StockInItemMapper;
import com.doupi.stock.domain.StockInItem;
import com.doupi.stock.service.IStockInItemService;

/**
 * 入库单明细核心业务逻辑实现类
 * <p>
 * 所属分层：ServiceImpl（业务逻辑实现层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>实现 {@link IStockInItemService} 接口，提供入库单明细实体 {@link StockInItem} 的标准 CRUD 业务封装，包括按明细主键查询详情、按入库单/物品等条件查询明细列表、单条新增（自动填充创建时间）、修改（自动填充更新时间）以及批量或单条物理删除。</li>
 *   <li>作为入库单明细独立维护接口的业务层实现，直接委派 {@link StockInItemMapper} 完成 {@code edu_stock_in_item} 表操作（并在查询时左连接 {@code edu_goods} 补充物品名称、规格、单位和即时库存）。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>Spring Framework（{@code @Service}、{@code @Autowired}）：管理 Service Bean 注册与 Mapper 注入。</li>
 *   <li>{@link StockInItemMapper}：MyBatis 持久化映射器，负责 {@code edu_stock_in_item} 的单表增删改及联表 {@code edu_goods} 查询。</li>
 *   <li>{@link DateUtils}：提供系统当前时间 {@code DateUtils.getNowDate()}，用于写入 {@code createTime} 与 {@code updateTime} 审计字段。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务于 {@code StockInItemController} 对外暴露的独立入库明细查询、Excel 导出与维护接口；注意常规整单入库、库存累加与整单作废库存回退由 {@code StockInServiceImpl} 直接编排 {@link StockInItemMapper} 完成，本类增删改方法不联动更新 {@code edu_goods.stock_num}。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockInItemController}（映射 REST 路由 {@code /stock/inItem} 与兼容历史路由 {@code /edu/inItem} 下的 {@code list}、{@code export}、{@code getInfo}、{@code add}、{@code edit}、{@code remove}）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link StockInItemMapper}（{@code StockInItemMapper.xml} → 主表 {@code edu_stock_in_item}，查询时左连接物品表 {@code edu_goods}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class StockInItemServiceImpl implements IStockInItemService 
{
    /** 入库单明细 MyBatis Mapper（负责 edu_stock_in_item 的增删改查及与 edu_goods 的联表查询） */
    @Autowired
    private StockInItemMapper stockInItemMapper;

    /**
     * 根据明细主键查询入库单明细详情
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接调用 {@link StockInItemMapper#selectEduStockInItemByItemId(Long)} 按主键查询 {@code edu_stock_in_item}，并左连接 {@code edu_goods} 带出物品名称、规格、单位和当前库存。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，单条只读查询）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}/{@code @Anonymous} 等注解，由上游 {@code StockInItemController.getInfo} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:query,edu:inItem:query')")} 控制。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动抛出或捕获异常；SQL 执行异常向上透传至全局异常处理器。</li>
     *   <li>空值边界：当 {@code itemId} 为 {@code null} 或库中无对应明细记录时，返回 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController#getInfo(Long)}（接口 {@code GET /stock/inItem/{itemId}} 或兼容路径 {@code GET /edu/inItem/{itemId}}）。</li>
     *   <li>内部依赖：{@link StockInItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/inItem/{itemId}} → {@code StockInItemServiceImpl#selectEduStockInItemByItemId} → {@code StockInItemMapper#selectEduStockInItemByItemId} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：返回的 {@link StockInItem} 经 {@code StockInItemController.getInfo} 包装为 {@code AjaxResult} 序列化后返回前端。</li>
     * </ul>
     * 
     * @param itemId 入库单明细主键 ID（对应 {@code edu_stock_in_item.item_id}）
     * @return 包含物品关联信息的 {@link StockInItem} 实体；未找到记录时返回 {@code null}
     */
    @Override
    public StockInItem selectEduStockInItemByItemId(Long itemId)
    {
        return stockInItemMapper.selectEduStockInItemByItemId(itemId);
    }

    /**
     * 条件查询入库单明细列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将过滤条件透传给 {@link StockInItemMapper#selectEduStockInItemList(StockInItem)}。</li>
     *   <li>由 Mapper 联查 {@code edu_stock_in_item} 与 {@code edu_goods}，按 {@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount} 精确条件动态过滤返回集合。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读列表查询）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockInItemController.list}（{@code stock:inItem:list,edu:inItem:list}）和 {@code StockInItemController.export}（{@code stock:inItem:export,edu:inItem:export}）控制。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解，所有过滤字段均可空。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；数据库异常直接向上透传。</li>
     *   <li>空值边界：当过滤条件字段全部为 {@code null} 时返回全量明细；若上游调用了 {@code startPage()} 则返回当前分页结果；无匹配记录时返回空集合 {@code []}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController#list(StockInItem)}（{@code GET /stock/inItem/list} / {@code GET /edu/inItem/list}）与 {@code StockInItemController#export}（{@code POST /stock/inItem/export} / {@code POST /edu/inItem/export}）。</li>
     *   <li>内部依赖：{@link StockInItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/inItem/list}（或 {@code POST /stock/inItem/export}）→ {@code StockInItemServiceImpl#selectEduStockInItemList} → {@code StockInItemMapper#selectEduStockInItemList} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：列表接口返回给 {@code getDataTable()} 封装分页 {@code TableDataInfo}；导出接口交由 {@code ExcelUtil} 写回 Excel 响应流。</li>
     * </ul>
     * 
     * @param stockInItem 入库单明细查询条件实体（支持按 {@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount} 筛选）
     * @return 符合条件的入库单明细集合 {@code List<StockInItem>}（无数据时为空集合）
     */
    @Override
    public List<StockInItem> selectEduStockInItemList(StockInItem stockInItem)
    {
        return stockInItemMapper.selectEduStockInItemList(stockInItem);
    }

    /**
     * 新增单条入库单明细
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link DateUtils#getNowDate()} 为 {@code stockInItem} 填充创建时间 {@code createTime}。</li>
     *   <li>调用 {@link StockInItemMapper#insertEduStockInItem(StockInItem)} 按非空字段插入 {@code edu_stock_in_item} 表并回填自增主键 {@code itemId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code INSERT} 语句）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockInItemController.add} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:add,edu:inItem:add')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解；未自动重算小计 {@code amount}，亦不触发主单总金额或物品库存变更。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若入参缺失数据库非空列（如 {@code in_id}、{@code goods_id}、{@code quantity}），将由 MySQL 抛出完整性约束异常（如 {@code DataIntegrityViolationException}）并向上传递。</li>
     *   <li>业务边界：本方法属于底层明细单表新增，不会像 {@code StockInServiceImpl#insertEduStockIn} 那样自动累加 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController#add(StockInItem)}（接口 {@code POST /stock/inItem} 或兼容路径 {@code POST /edu/inItem}）。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link StockInItemMapper}。</li>
     *   <li>下游交互：{@code POST /stock/inItem} → {@code StockInItemServiceImpl#insertEduStockInItem} → {@code StockInItemMapper#insertEduStockInItem} → 写入表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回插入影响行数给 {@code StockInItemController.add}，经 {@code toAjax()} 转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param stockInItem 待新增的入库单明细对象（需包含有效 {@code inId}、{@code goodsId}、{@code quantity} 等非空字段）
     * @return 数据库插入受影响行数（正常为 {@code 1}）
     */
    @Override
    public int insertEduStockInItem(StockInItem stockInItem)
    {
        // 统一在 Service 层补齐服务端创建时间，避免依赖客户端时钟或遗漏审计字段
        stockInItem.setCreateTime(DateUtils.getNowDate());
        return stockInItemMapper.insertEduStockInItem(stockInItem);
    }

    /**
     * 修改入库单明细
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link DateUtils#getNowDate()} 刷新 {@code stockInItem.updateTime}。</li>
     *   <li>调用 {@link StockInItemMapper#updateEduStockInItem(StockInItem)} 按 {@code itemId} 动态更新非空字段。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockInItemController.edit} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:edit,edu:inItem:edit')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；数据库异常向上透传。</li>
     *   <li>边界说明：当 {@code itemId} 为 {@code null} 或记录不存在时 SQL 影响行数为 {@code 0}；本方法仅更新 {@code edu_stock_in_item} 单表字段，不联动重算小计或调整 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController#edit(StockInItem)}（接口 {@code PUT /stock/inItem} 或兼容路径 {@code PUT /edu/inItem}）。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link StockInItemMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/inItem} → {@code StockInItemServiceImpl#updateEduStockInItem} → {@code StockInItemMapper#updateEduStockInItem} → 更新表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回更新影响行数给 {@code StockInItemController.edit}，经 {@code toAjax()} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockInItem 待更新的入库单明细对象（必须携带有效 {@code itemId} 及需要修改的非空字段）
     * @return 数据库更新受影响行数（未匹配到记录时返回 {@code 0}）
     */
    @Override
    public int updateEduStockInItem(StockInItem stockInItem)
    {
        // 自动刷新服务端更新时间，保证明细变更时间可追溯
        stockInItem.setUpdateTime(DateUtils.getNowDate());
        return stockInItemMapper.updateEduStockInItem(stockInItem);
    }

    /**
     * 批量删除入库单明细
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将明细主键数组 {@code itemIds} 透传至 {@link StockInItemMapper#deleteEduStockInItemByItemIds(Long[])} 执行批量物理删除。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单条批量 {@code DELETE FROM edu_stock_in_item WHERE item_id IN (...)} 语句）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockInItemController.remove} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:remove,edu:inItem:remove')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>空值边界：若 {@code itemIds} 为 {@code null} 或空数组，MyBatis {@code <foreach>} 会生成空 {@code IN ()} 子句导致 SQL 语法异常。</li>
     *   <li>业务边界：注意底层 XML 为物理 {@code DELETE} 语句，删除后不可恢复，且不会自动扣减或回退关联物品的 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemController#remove(Long[])}（接口 {@code DELETE /stock/inItem/{itemIds}} 或兼容路径 {@code DELETE /edu/inItem/{itemIds}}）。</li>
     *   <li>内部依赖：{@link StockInItemMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/inItem/{itemIds}} → {@code StockInItemServiceImpl#deleteEduStockInItemByItemIds} → {@code StockInItemMapper#deleteEduStockInItemByItemIds} → 物理删除表 {@code edu_stock_in_item} 记录。</li>
     *   <li>返回流向：返回实际删除行数给 {@code StockInItemController.remove}，经 {@code toAjax()} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param itemIds 需要删除的入库单明细主键 ID 数组（非空且至少包含一个元素）
     * @return 物理删除受影响的行数（未匹配到记录时返回 {@code 0}）
     */
    @Override
    public int deleteEduStockInItemByItemIds(Long[] itemIds)
    {
        return stockInItemMapper.deleteEduStockInItemByItemIds(itemIds);
    }

    /**
     * 删除单条入库单明细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link StockInItemMapper#deleteEduStockInItemByItemId(Long)} 按主键从 {@code edu_stock_in_item} 表中物理删除对应明细行。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单条物理 {@code DELETE} 语句）。</li>
     *   <li>权限校验：本层无注解（实现 {@link IStockInItemService#deleteEduStockInItemByItemId(Long)} 接口契约，当前 {@code StockInItemController} 统一调用批量删除接口 {@link #deleteEduStockInItemByItemIds(Long[])}）。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；数据库异常直接向上抛出。</li>
     *   <li>边界说明：当 {@code itemId} 为 {@code null} 或不存在时影响行数为 {@code 0}；本方法为物理删除且不联动回退物品库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：实现 {@link IStockInItemService#deleteEduStockInItemByItemId(Long)} 接口（当前仓库内无 Controller 直接调用本单条方法，供服务内部或扩展调用）。</li>
     *   <li>内部依赖：{@link StockInItemMapper}。</li>
     *   <li>下游交互：{@code StockInItemServiceImpl#deleteEduStockInItemByItemId} → {@code StockInItemMapper#deleteEduStockInItemByItemId} → 物理删除表 {@code edu_stock_in_item} 记录。</li>
     *   <li>返回流向：返回物理删除受影响行数（{@code 1} 表示成功删除，{@code 0} 表示主键不存在）给调用方。</li>
     * </ul>
     * 
     * @param itemId 入库单明细主键 ID（对应 {@code edu_stock_in_item.item_id}）
     * @return 物理删除受影响的行数
     */
    @Override
    public int deleteEduStockInItemByItemId(Long itemId)
    {
        return stockInItemMapper.deleteEduStockInItemByItemId(itemId);
    }
}
