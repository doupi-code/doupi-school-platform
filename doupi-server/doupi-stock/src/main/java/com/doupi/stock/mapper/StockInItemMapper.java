package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockInItem;

/**
 * 入库单明细 Mapper 接口
 * <p>
 * 所属分层：Mapper（数据访问层 / MyBatis 持久层接口，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>负责校园物资入库单明细表 {@code edu_stock_in_item} 的数据访问操作，绑定同名 XML 映射文件 {@code mapper/stock/StockInItemMapper.xml}。</li>
 *   <li>支持入库明细的单条/列表查询（左连接物品档案带出名称、规格、单位及当前库存）、单条与批量新增、修改、按明细主键物理删除以及按入库单主键查询/清理明细。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>MyBatis 3：绑定 {@code StockInItemMapper.xml} 中的动态 SQL 语句与结果映射 {@code StockInItemResult}。</li>
 *   <li>{@link StockInItem}：入库单明细实体类，包含入库数量、单价、金额以及联表只读字段（{@code goodsName}、{@code spec}、{@code unit}、{@code stockNum}）。</li>
 *   <li>{@link java.util.List}：承载明细列表查询结果及批量插入明细集合。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>一方面作为独立入库单明细管理入口（服务 {@code StockInItemServiceImpl} 与 {@code StockInItemController}）；另一方面深度嵌入入库主流程（服务 {@code StockInServiceImpl}），在入库制单时批量落库明细，在查看入库单详情及作废/删除入库单回退库存时按入库单 ID 读取全部明细行。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.stock.service.impl.StockInServiceImpl}（通过 {@code selectItemsByInId}、{@code batchInsertStockInItems} 服务于入库详情查看、新增入库单、作废及删除回退库存，入口 {@code StockInController}）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockInItemServiceImpl}（通过单表 CRUD 方法服务于 {@code StockInItemController}：{@code /stock/inItem} 与 {@code /edu/inItem}）</li>
 *       <li>单元测试：{@code com.doupi.stock.service.impl.StockInDeletionTest}</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>MyBatis XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockInItemMapper.xml}</li>
 *       <li>操作数据表：主表 {@code edu_stock_in_item}（增/改/物理删除/查），关联只读表 {@code edu_goods}（左连接补全物品名称、规格、单位及当前库存）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface StockInItemMapper 
{
    /**
     * 根据明细主键查询单条入库单明细（含物品详情）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用公共片段 {@code selectStockInItemVo}，以 {@code edu_stock_in_item i} 左连接 {@code edu_goods g}（{@code i.goods_id = g.goods_id}）。</li>
     *   <li>按 {@code where item_id = #{itemId}} 精确检索单条明细并映射为 {@link StockInItem}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解，Web 入口由 {@code StockInItemController.getInfo} 校验 {@code stock:inItem:query / edu:inItem:query}。</li>
     *   <li>参数校验：无注解，通过 {@code #{itemId}} 预编译参数绑定。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>数据库异常时抛出 {@code DataAccessException}；{@code itemId} 为 {@code null} 或无匹配记录时返回 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /stock/inItem/{itemId}}（{@code /edu/inItem/{itemId}}）→ {@code StockInItemController.getInfo} → {@code StockInItemServiceImpl.selectEduStockInItemByItemId} → 本方法 → 表 {@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#selectEduStockInItemByItemId} 及片段 {@code selectStockInItemVo}、结果映射 {@code StockInItemResult}。</li>
     *   <li>下游交互：只读查询 {@code edu_stock_in_item} 并左连接 {@code edu_goods}。</li>
     *   <li>返回流向：经 Service 返回 Controller，由 {@code success()} 包装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param itemId 入库单明细主键 ID（对应 {@code edu_stock_in_item.item_id}）
     * @return 入库单明细实体（含联表物品名称、规格、单位、库存）；未查到时返回 {@code null}
     */
    public StockInItem selectEduStockInItemByItemId(Long itemId);

    /**
     * 条件查询入库单明细列表（含物品详情）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectStockInItemVo} 左连接 {@code edu_goods}。</li>
     *   <li>按 {@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount} 等非空字段动态拼接 {@code WHERE} 条件。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解，Web 入口由 {@code StockInItemController.list / export} 校验对应权限。</li>
     *   <li>参数校验：无；当上层 {@code StockInItemController.list} 开启 {@code startPage()} 时受 PageHelper 分页拦截，导出时返回全量结果。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>传入 {@code null} 或空查询对象时返回全部明细记录；无匹配数据时返回空集合 {@code []}。</li>
     *   <li>注意：XML 中过滤列未加表别名 {@code i.}（如 {@code in_id = #{inId}}、{@code goods_id = #{goodsId}}），当前与 {@code edu_goods} 无重名列冲突，但扩展联表字段时需留意。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /stock/inItem/list} / {@code POST /stock/inItem/export}（及 {@code /edu/inItem/**}）→ {@code StockInItemController.list / export} → {@code StockInItemServiceImpl.selectEduStockInItemList} → 本方法 → 表 {@code edu_stock_in_item}、{@code edu_goods}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#selectEduStockInItemList} 及片段 {@code selectStockInItemVo}。</li>
     *   <li>下游交互：只读查询 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：分页场景包装为 {@code TableDataInfo} 返回；导出场景经 {@code ExcelUtil} 写入 HTTP 响应流。</li>
     * </ul>
     * 
     * @param stockInItem 入库单明细查询条件实体（各过滤属性均可选）
     * @return 入库单明细集合（含关联物品信息）
     */
    public List<StockInItem> selectEduStockInItemList(StockInItem stockInItem);

    /**
     * 新增单条入库单明细记录（自动回填自增主键）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 {@code <trim>} 动态插入非空列（{@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount}、创建/更新审计字段）。</li>
     *   <li>配置 {@code useGeneratedKeys="true" keyProperty="itemId"}，自动回填数据库生成的主键到 {@code stockInItem.itemId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层不声明 {@code @Transactional}，由单条 {@code INSERT} 提交。</li>
     *   <li>权限校验：无（由 {@code StockInItemController.add} 控制 {@code stock:inItem:add / edu:inItem:add}）。</li>
     *   <li>参数校验：无；需注意本单表方法不会自动联动增加 {@code edu_goods.stock_num}，完整入库加库存请走 {@code StockInServiceImpl.insertEduStockIn}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若入参全空或违反数据库非空/外键约束，将抛出 {@code DataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/inItem}（{@code /edu/inItem}）→ {@code StockInItemController.add} → {@code StockInItemServiceImpl.insertEduStockInItem} → 本方法 → 表 {@code edu_stock_in_item}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#insertEduStockInItem}。</li>
     *   <li>下游交互：向数据表 {@code edu_stock_in_item} 插入单条明细。</li>
     *   <li>返回流向：影响行数返回 Service 后通过 {@code toAjax} 响应前端。</li>
     * </ul>
     * 
     * @param stockInItem 待新增的入库单明细实体（执行成功后自动填充 {@code itemId}）
     * @return 插入影响行数（正常成功为 {@code 1}）
     */
    public int insertEduStockInItem(StockInItem stockInItem);

    /**
     * 动态修改单条入库单明细记录
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <trim prefix="SET">} 更新传入的非空字段（{@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount}、审计字段）。</li>
     *   <li>按 {@code where item_id = #{itemId}} 定位待更新明细行。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解（单条 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：无（由 {@code StockInItemController.edit} 校验 {@code stock:inItem:edit / edu:inItem:edit}）。</li>
     *   <li>参数校验：无；本单表更新不会同步重算 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code itemId} 为 {@code null} 或不存在时返回 {@code 0}；除 {@code itemId} 外无任何非空字段时会生成空 SET 子句导致 SQL 语法异常（Service 层会提前设置 {@code updateTime}）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /stock/inItem}（{@code /edu/inItem}）→ {@code StockInItemController.edit} → {@code StockInItemServiceImpl.updateEduStockInItem} → 本方法 → 表 {@code edu_stock_in_item}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#updateEduStockInItem}。</li>
     *   <li>下游交互：更新数据表 {@code edu_stock_in_item} 指定记录。</li>
     *   <li>返回流向：受影响行数经 Service 转为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockInItem 待修改的入库单明细实体（必须包含 {@code itemId} 及至少一个待更新非空字段）
     * @return 更新影响行数（成功为 {@code 1}，未匹配记录为 {@code 0}）
     */
    public int updateEduStockInItem(StockInItem stockInItem);

    /**
     * 根据主键物理删除单条入库单明细
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行物理删除 {@code delete from edu_stock_in_item where item_id = #{itemId}}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：Mapper 层无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>注意：本方法为物理删除且不联动回退物品库存；入库主流程删除入库单时故意保留明细表记录供追溯，不调用本方法。</li>
     *   <li>{@code itemId} 为 {@code null} 或不存在时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemServiceImpl.deleteEduStockInItemByItemId} → 本方法 → 表 {@code edu_stock_in_item}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#deleteEduStockInItemByItemId}。</li>
     *   <li>下游交互：物理删除数据表 {@code edu_stock_in_item} 中匹配 {@code item_id} 的行。</li>
     *   <li>返回流向：被删除行数返回 {@code StockInItemServiceImpl}。</li>
     * </ul>
     * 
     * @param itemId 入库单明细主键 ID
     * @return 被物理删除的行数
     */
    public int deleteEduStockInItemByItemId(Long itemId);

    /**
     * 根据主键数组批量物理删除入库单明细
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 MyBatis {@code <foreach collection="array">} 拼接 {@code item_id in (...)} 条件并执行物理 {@code DELETE}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解（单条批量 {@code DELETE} 语句）。</li>
     *   <li>权限校验：无（由 {@code StockInItemController.remove} 校验 {@code stock:inItem:remove / edu:inItem:remove}）。</li>
     *   <li>参数校验：无；调用方需保证数组非空且至少包含一个主键。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中 {@code <foreach>} 未判断数组为空，传入 {@code null} 或空数组会触发 {@code BadSqlGrammarException}。</li>
     *   <li>物理删除不可恢复，且不会联动修改 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /stock/inItem/{itemIds}}（{@code /edu/inItem/{itemIds}}）→ {@code StockInItemController.remove} → {@code StockInItemServiceImpl.deleteEduStockInItemByItemIds} → 本方法 → 表 {@code edu_stock_in_item}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#deleteEduStockInItemByItemIds}。</li>
     *   <li>下游交互：物理删除数据表 {@code edu_stock_in_item} 中的目标记录。</li>
     *   <li>返回流向：删除行数经 Service 与 {@code toAjax} 返回前端。</li>
     * </ul>
     * 
     * @param itemIds 待删除的入库单明细主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 被物理删除的明细行数
     */
    public int deleteEduStockInItemByItemIds(Long[] itemIds);

    /**
     * 根据入库单主键物理删除关联明细
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code delete from edu_stock_in_item where in_id = #{inId}}，一次性清除指定入库单下的全部明细行。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：Mapper 层无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>注意：为保留历史单据审计追溯链，{@code StockInServiceImpl.deleteEduStockInByInId} 在逻辑删除入库单时<strong>不会</strong>调用本方法清空明细，本方法仅作明细清理映射保留。</li>
     *   <li>{@code inId} 为 {@code null} 或无关联明细时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前在 Java 业务层暂无直接调用方（保留用于入库单明细重置或专项清理场景）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#deleteEduStockInItemByInId}。</li>
     *   <li>下游交互：物理删除数据表 {@code edu_stock_in_item} 中匹配 {@code in_id} 的记录。</li>
     *   <li>返回流向：返回实际删除的明细行数。</li>
     * </ul>
     * 
     * @param inId 入库单主表主键 ID
     * @return 被物理删除的明细行数
     */
    // 注意：入库主单删除当前采用软删且保留明细用于追溯，因此主流程不调用此物理清表方法
    public int deleteEduStockInItemByInId(Long inId);

    /**
     * 批量新增入库单明细
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <foreach item="item" collection="list" separator=",">} 拼接多行 {@code VALUES}，批量插入 {@code edu_stock_in_item}（字段：{@code in_id}、{@code goods_id}、{@code quantity}、{@code price}、{@code amount}、{@code create_by}、{@code create_time}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无 {@code @Transactional}，由上游 {@code StockInServiceImpl.insertEduStockIn} 的 {@code @Transactional(rollbackFor = Exception.class)} 统一控制，确保入库主表、库存累加与批量明细同成同败。</li>
     *   <li>权限校验：无（由 {@code StockInController.add} 控制 {@code stock:in:add / edu:in:add}）。</li>
     *   <li>参数校验：无；上游已校验列表非空、物品必选、数量 {@code > 0}，并计算好行金额 {@code amount} 与回填主表 {@code inId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中 {@code <foreach>} 未做空集合判断，传入 {@code null} 或空列表会抛出 {@code BadSqlGrammarException}；数据约束异常抛出 {@code DataAccessException} 并触发整单回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/in}（{@code /edu/in}）→ {@code StockInController.add} → {@code StockInServiceImpl.insertEduStockIn} → 本方法 → 表 {@code edu_stock_in_item}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#batchInsertStockInItems}。</li>
     *   <li>下游交互：批量写入数据表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：返回插入明细行数（异常时由外层事务整体回滚）。</li>
     * </ul>
     * 
     * @param list 待新增的入库单明细列表（不可为 {@code null} 或空列表，每项需含 {@code inId}、{@code goodsId}、{@code quantity}）
     * @return 成功插入的明细行数
     */
    public int batchInsertStockInItems(List<StockInItem> list);

    /**
     * 根据入库单主键查询全量入库明细（带物品详情）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectStockInItemVo} 左连接 {@code edu_goods}，按 {@code where i.in_id = #{inId}} 检索该入库单下的全部明细行。</li>
     *   <li>补齐每行物品的名称、规格、单位及实时库存数量，供展示或库存回退核对使用。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解；在作废与删除入库单流程中运行在 {@code StockInServiceImpl} 事务及主表行锁保护范围内。</li>
     *   <li>权限校验：无（由 {@code StockInController.getInfo / cancel / remove} 控制）。</li>
     *   <li>参数校验：无，通过 {@code #{inId}} 预编译绑定参数。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code inId} 为 {@code null} 或历史待核实单据尚未录入明细行时，返回空集合 {@code []}；详情接口在无明细时会自动回退使用主表 {@code declaredAmount} 汇总金额。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/in/{inId}}（{@code /edu/in/{inId}}）→ {@code StockInController.getInfo} → {@code StockInServiceImpl.selectEduStockInByInId} → 本方法（详情展示与总金额累加）</li>
     *       <li>{@code PUT /stock/in/cancel/{inId}} / {@code DELETE /stock/in/{inIds}} → {@code StockInController.cancel / remove} → {@code StockInServiceImpl.cancelEduStockIn} → 本方法（逐项读取入库数量并回退扣减库存）</li>
     *       <li>单元测试：{@code StockInDeletionTest}</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInItemMapper.xml#selectItemsByInId} 及片段 {@code selectStockInItemVo}、结果映射 {@code StockInItemResult}。</li>
     *   <li>下游交互：只读查询主表 {@code edu_stock_in_item}，左连接只读表 {@code edu_goods}。</li>
     *   <li>返回流向：详情接口中装配进 {@code StockIn.itemList} 并用于汇总 {@code totalAmount}；作废接口中遍历明细逐一校验并扣减 {@code edu_goods.stock_num}。</li>
     * </ul>
     * 
     * @param inId 入库单主表主键 ID（对应 {@code edu_stock_in_item.in_id}）
     * @return 该入库单下的明细列表（无明细时返回空集合）
     */
    public List<StockInItem> selectItemsByInId(Long inId);
}
