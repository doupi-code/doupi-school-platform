package com.doupi.stock.service.impl;

import java.util.List;
import com.doupi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.stock.mapper.StockOutItemMapper;
import com.doupi.stock.domain.StockOutItem;
import com.doupi.stock.service.IStockOutItemService;

/**
 * 出库单明细业务实现类
 * <p>
 * 所属分层：ServiceImpl（业务逻辑层实现，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>实现 {@link IStockOutItemService} 接口，负责出库单明细表 {@code edu_stock_out_item} 的标准增删改查与时间审计字段自动填充。</li>
 *   <li>面向出库明细独立台账维护与明细导出场景提供轻量级透传封装；注意完整出库单开单与作废联动扣减/回退物品库存逻辑位于 {@code StockOutServiceImpl}，本类仅维护明细行自身记录。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Framework：通过 {@code @Service} 注册为业务 Bean，{@code @Autowired} 注入持久层接口。</li>
 *   <li>{@link StockOutItemMapper}：绑定 {@code StockOutItemMapper.xml} 执行 {@code edu_stock_out_item} 的持久化与左联 {@code edu_goods} 查询。</li>
 *   <li>{@link DateUtils}：公共日期工具类，在新增与修改明细时自动填充 {@code createTime} 与 {@code updateTime}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>适用于管理后台出库单明细独立查询、Excel 导出、单条明细查看以及特殊运维场景下的明细行直接维护。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockOutItemController}（映射 {@code /stock/outItem} 与兼容路径 {@code /edu/outItem}，调用本类查询、导出、新增、修改与批量删除方法）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系：
 *     <ol>
 *       <li>{@link StockOutItemMapper} → {@code StockOutItemMapper.xml} → 主操作表 {@code edu_stock_out_item}（增/改/物理删/查），查询时左联只读表 {@code edu_goods} 补充物品名称、规格、单位及当前库存</li>
 *       <li>{@link DateUtils}（生成当前系统时间写入审计字段）</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class StockOutItemServiceImpl implements IStockOutItemService 
{
    /** 出库单明细数据访问接口（绑定 {@code StockOutItemMapper.xml} 操作 {@code edu_stock_out_item} 表） */
    @Autowired
    private StockOutItemMapper stockOutItemMapper;

    /**
     * 根据明细主键查询单条出库单明细详情（含联表物品档案信息）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接委派 {@link StockOutItemMapper#selectEduStockOutItemByItemId(Long)} 根据主键 {@code itemId} 查询出库明细记录，并左联 {@code edu_goods} 补全物品名称、规格、单位与当前库存。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条只读查询）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockOutItemController#getInfo} 校验 {@code stock:outItem:query / edu:outItem:query}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code itemId} 为 {@code null} 或记录不存在时返回 {@code null}；关联物品已不存在时仍返回明细基础列，物品扩展字段为 {@code null}。</li>
     *   <li>数据库异常由持久层向上抛出 {@code DataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /stock/outItem/{itemId}}（兼容路径 {@code GET /edu/outItem/{itemId}}）→ {@code StockOutItemController#getInfo(Long)} → 本方法</li>
     *   <li>内部依赖：无其他内部子方法或工具类调用。</li>
     *   <li>下游交互：{@link StockOutItemMapper#selectEduStockOutItemByItemId(Long)} → 数据表 {@code edu_stock_out_item}（左联 {@code edu_goods}）。</li>
     *   <li>返回流向：返回 {@link StockOutItem} 实例（或 {@code null}）至 {@code StockOutItemController#getInfo}，封装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param itemId 出库单明细主键 ID（对应 {@code edu_stock_out_item.item_id}）
     * @return 出库单明细实体（含关联物品信息）；未查询到时返回 {@code null}
     */
    @Override
    public StockOutItem selectEduStockOutItemByItemId(Long itemId)
    {
        return stockOutItemMapper.selectEduStockOutItemByItemId(itemId);
    }

    /**
     * 多条件查询出库单明细列表（含联表物品档案信息）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将筛选条件实体透传给 {@link StockOutItemMapper#selectEduStockOutItemList(StockOutItem)}，按 {@code outId}、{@code goodsId}、{@code quantity} 动态过滤并左联 {@code edu_goods} 返回明细列表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockOutItemController#list / export} 校验 {@code stock:outItem:list / export} 权限。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解；当 Controller 列表接口前置调用 {@code startPage()} 时受 PageHelper 自动分页拦截，导出接口返回全量结果。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无匹配记录时返回空列表 {@code []}；若传入 {@code stockOutItem == null} 可能在 MyBatis OGNL 动态条件解析中触发异常，调用方应传非空对象。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/outItem/list}（{@code /edu/outItem/list}）→ {@code StockOutItemController#list(StockOutItem)} → 本方法</li>
     *       <li>{@code POST /stock/outItem/export}（{@code /edu/outItem/export}）→ {@code StockOutItemController#export(HttpServletResponse, StockOutItem)} → 本方法</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：无额外子方法调用。</li>
     *   <li>下游交互：{@link StockOutItemMapper#selectEduStockOutItemList(StockOutItem)} → 数据表 {@code edu_stock_out_item}（左联 {@code edu_goods}）。</li>
     *   <li>返回流向：返回 {@code List<StockOutItem>} 至 Controller，用于分页封装为 {@code TableDataInfo} 或通过 {@code ExcelUtil} 导出 Excel 文件。</li>
     * </ul>
     * 
     * @param stockOutItem 出库单明细查询条件对象（支持按 {@code outId}、{@code goodsId}、{@code quantity} 精确筛选）
     * @return 出库单明细集合（含关联物品名称、规格、单位及实时库存）
     */
    @Override
    public List<StockOutItem> selectEduStockOutItemList(StockOutItem stockOutItem)
    {
        return stockOutItemMapper.selectEduStockOutItemList(stockOutItem);
    }

    /**
     * 新增单条出库单明细记录
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link DateUtils#getNowDate()} 自动填充明细实体的创建时间 {@code createTime}。</li>
     *   <li>调用 {@link StockOutItemMapper#insertEduStockOutItem(StockOutItem)} 写入 {@code edu_stock_out_item} 表，并由 MyBatis 回填自增主键 {@code itemId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 {@code INSERT} 语句默认自动提交，若被外层事务调用则加入外层事务）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockOutItemController#add} 校验 {@code stock:outItem:add / edu:outItem:add}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；需确保入参非空且满足表字段约束。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li><strong>业务边界</strong>：本方法仅单独插入出库明细记录，<strong>不会</strong>校验或扣减 {@code edu_goods} 物品库存；标准出库开单扣减库存需调用 {@code StockOutServiceImpl#insertEduStockOut}。</li>
     *   <li>入参 {@code stockOutItem} 为 {@code null} 时在设置 {@code createTime} 处会抛出 {@link NullPointerException}；数据库约束冲突时抛出 {@code DataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/outItem}（兼容路径 {@code POST /edu/outItem}）→ {@code StockOutItemController#add(StockOutItem)} → 本方法</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}</li>
     *   <li>下游交互：{@link StockOutItemMapper#insertEduStockOutItem(StockOutItem)} → 写入数据表 {@code edu_stock_out_item}（并回填自增主键 {@code itemId}）。</li>
     *   <li>返回流向：返回插入影响行数（正常为 {@code 1}）至 {@code StockOutItemController#add}，经 {@code toAjax} 转为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockOutItem 待新增的出库单明细实体（不可为 {@code null}，需携带 {@code outId}、{@code goodsId}、{@code quantity} 等字段）
     * @return 数据库插入受影响行数（成功返回 {@code 1}）
     */
    @Override
    public int insertEduStockOutItem(StockOutItem stockOutItem)
    {
        // 自动补全服务端当前时间，确保审计创建时间统一且不依赖前端传值
        stockOutItem.setCreateTime(DateUtils.getNowDate());
        return stockOutItemMapper.insertEduStockOutItem(stockOutItem);
    }

    /**
     * 修改出库单明细记录
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link DateUtils#getNowDate()} 自动更新明细实体的 {@code updateTime}。</li>
     *   <li>调用 {@link StockOutItemMapper#updateEduStockOutItem(StockOutItem)} 按主键 {@code itemId} 动态更新非空字段。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockOutItemController#edit} 校验 {@code stock:outItem:edit / edu:outItem:edit}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；需提供有效的主键 {@code itemId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li><strong>业务边界</strong>：本方法仅更新明细表记录本身，<strong>不会</strong>联动修正 {@code edu_goods} 库存差额，也不影响同批其他明细。</li>
     *   <li>即使调用方仅传 {@code itemId}，前置填充 {@code updateTime} 也可避免 XML 动态 {@code <set>} 子句为空导致的 SQL 语法错误；若 {@code itemId} 不存在则返回 {@code 0}。</li>
     *   <li>入参为 {@code null} 时抛出 {@link NullPointerException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /stock/outItem}（兼容路径 {@code PUT /edu/outItem}）→ {@code StockOutItemController#edit(StockOutItem)} → 本方法</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}</li>
     *   <li>下游交互：{@link StockOutItemMapper#updateEduStockOutItem(StockOutItem)} → 更新数据表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：返回更新影响行数（{@code 1} 成功，{@code 0} 未命中）至 {@code StockOutItemController#edit}，经 {@code toAjax} 响应前端。</li>
     * </ul>
     * 
     * @param stockOutItem 待修改的出库单明细实体（不可为 {@code null}，必须指定 {@code itemId}）
     * @return 数据库更新受影响行数（命中更新返回 {@code 1}，未匹配返回 {@code 0}）
     */
    @Override
    public int updateEduStockOutItem(StockOutItem stockOutItem)
    {
        // 强制刷新修改时间，既记录审计变更时间又可防止其余字段全空时动态 SET 子句为空
        stockOutItem.setUpdateTime(DateUtils.getNowDate());
        return stockOutItemMapper.updateEduStockOutItem(stockOutItem);
    }

    /**
     * 批量物理删除出库单明细记录
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接调用 {@link StockOutItemMapper#deleteEduStockOutItemByItemIds(Long[])}，通过 SQL {@code IN (...)} 语句批量物理删除目标出库单明细。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（由单条批量 {@code DELETE} SQL 保证原子执行）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，Web 入口由 {@code StockOutItemController#remove} 校验 {@code stock:outItem:remove / edu:outItem:remove}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；本方法未对空数组判空，调用方须确保 {@code itemIds} 非空且长度大于 0。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li><strong>关键边界</strong>：{@code edu_stock_out_item} 表无逻辑删除字段，本操作为<strong>物理删除</strong>且<strong>不会回退物品库存</strong>；若 {@code itemIds} 为 {@code null} 或空数组，Mapper XML 中的 {@code <foreach>} 将触发 MyBatis/SQL 异常。</li>
     *   <li>部分 ID 不存在时不报错，仅返回实际被删除的行数。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /stock/outItem/{itemIds}}（兼容路径 {@code DELETE /edu/outItem/{itemIds}}）→ {@code StockOutItemController#remove(Long[])} → 本方法</li>
     *   <li>内部依赖：无额外子方法调用。</li>
     *   <li>下游交互：{@link StockOutItemMapper#deleteEduStockOutItemByItemIds(Long[])} → 物理删除数据表 {@code edu_stock_out_item} 中匹配的明细行。</li>
     *   <li>返回流向：返回实际删除行数至 {@code StockOutItemController#remove}，经 {@code toAjax} 返回操作结果给前端。</li>
     * </ul>
     * 
     * @param itemIds 需要删除的出库单明细主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 实际被物理删除的记录行数
     */
    @Override
    public int deleteEduStockOutItemByItemIds(Long[] itemIds)
    {
        return stockOutItemMapper.deleteEduStockOutItemByItemIds(itemIds);
    }

    /**
     * 根据主键物理删除单条出库单明细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接调用 {@link StockOutItemMapper#deleteEduStockOutItemByItemId(Long)} 物理删除指定 {@code itemId} 的出库明细记录。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 {@code DELETE} SQL）。</li>
     *   <li>权限校验：本层无 {@code @PreAuthorize}，作为接口规范保留方法供内部或扩展调用。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>执行物理删除且<strong>不联动回退物品库存</strong>；{@code itemId} 为 {@code null} 或无匹配记录时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前项目内暂无直接调用方（{@code StockOutItemController} 统一调用 {@link #deleteEduStockOutItemByItemIds(Long[])}，本方法按 {@link IStockOutItemService} 接口契约保留）。</li>
     *   <li>内部依赖：无其他子方法调用。</li>
     *   <li>下游交互：{@link StockOutItemMapper#deleteEduStockOutItemByItemId(Long)} → 物理删除数据表 {@code edu_stock_out_item} 指定行。</li>
     *   <li>返回流向：返回删除影响行数（{@code 1} 或 {@code 0}）给调用方。</li>
     * </ul>
     * 
     * @param itemId 出库单明细主键 ID
     * @return 物理删除受影响行数（成功返回 {@code 1}，未命中返回 {@code 0}）
     */
    @Override
    public int deleteEduStockOutItemByItemId(Long itemId)
    {
        return stockOutItemMapper.deleteEduStockOutItemByItemId(itemId);
    }
}
