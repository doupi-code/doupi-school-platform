package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockCheckItem;

/**
 * 盘点明细 Mapper 接口
 * <p>
 * 所属分层：Mapper（数据访问层 / MyBatis 持久层接口，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>负责校园物资库存盘点单明细表 {@code edu_stock_check_item} 的持久化访问，绑定同名 XML 映射文件 {@code mapper/stock/StockCheckItemMapper.xml}。</li>
 *   <li>提供按盘点单主键联查盘点明细（补全物品档案展示字段）、批量新增盘点明细行以及按盘点单或明细主键清理明细记录的数据操作能力。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>MyBatis 3：通过接口全限定名与 {@code StockCheckItemMapper.xml} 中的 SQL 语句完成动态绑定与结果集映射（{@code StockCheckItemResult}）。</li>
 *   <li>{@link StockCheckItem}：盘点明细领域实体，承载明细表字段及联表只读展示字段（{@code goodsName}、{@code spec}、{@code unit}、{@code category}）。</li>
 *   <li>{@link java.util.List}：用于传递批量插入明细集合及返回明细列表查询结果。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务于校园物资库存盘点业务的子表持久化环节：在新建盘点单时批量落库各物资的账面数、实盘数与盈亏差异，在查看盘点详情和审核盘点单校准库存时读取完整明细快照。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.stock.service.impl.StockCheckServiceImpl}（通过 {@code selectItemsByCheckId}、{@code batchInsertCheckItems} 服务于盘点详情查询、新增盘点单及审核盘点单）。</li>
 *       <li>上层入口为 {@code StockCheckController}（路径 {@code /stock/check} 与兼容路径 {@code /edu/check}）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>MyBatis XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockCheckItemMapper.xml}</li>
 *       <li>操作数据表：主表 {@code edu_stock_check_item}（增/删/查），关联只读表 {@code edu_goods}（左连接补全物品名称、规格、单位、分类）。</li>
 *     </ol>
 *   </li>
 * </ul>
 */
public interface StockCheckItemMapper 
{
    /**
     * 根据盘点单主键查询关联盘点明细列表（含物品档案展示字段）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用 XML 片段 {@code selectStockCheckItemVo}，以 {@code edu_stock_check_item}（别名 {@code i}）为主表左连接 {@code edu_goods}（别名 {@code g}，关联条件 {@code i.goods_id = g.goods_id}）。</li>
     *   <li>按 {@code i.check_id = #{checkId}} 过滤出该盘点单下的全部明细行，并将结果映射到 {@link StockCheckItem}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 接口层不声明 {@code @Transactional}；被 {@code auditEduStockCheck} 调用时运行在 Service 事务内，被 {@code selectEduStockCheckByCheckId} 调用时为只读查询。</li>
     *   <li>权限校验：Mapper 层无 {@code @PreAuthorize}，权限控制由上层 {@code StockCheckController}（{@code stock:check:query / audit}）承担。</li>
     *   <li>参数校验：Mapper 层无 {@code @Validated}/{@code @Valid}，通过 MyBatis {@code #{checkId}} 参数绑定防 SQL 注入。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>数据库访问异常时由 MyBatis/Spring 封装为 {@code DataAccessException} 向上抛出。</li>
     *   <li>当 {@code checkId} 为 {@code null} 或无对应明细时，返回空集合 {@code []}（非 {@code null}）；若关联物品已被标记逻辑删除（{@code del_flag='2'}），因采用 {@code LEFT JOIN} 且未过滤物品删除标记，历史盘点明细仍可正常带出原物品名称等追溯信息。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/check/{checkId}}（{@code /edu/check/{checkId}}）→ {@code StockCheckController.getInfo} → {@code StockCheckServiceImpl.selectEduStockCheckByCheckId} → 本方法 → 表 {@code edu_stock_check_item}、{@code edu_goods}。</li>
     *       <li>{@code PUT /stock/check/audit/{checkId}}（{@code /edu/check/audit/{checkId}}）→ {@code StockCheckController.audit} → {@code StockCheckServiceImpl.auditEduStockCheck} → 本方法 → 表 {@code edu_stock_check_item}、{@code edu_goods}。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckItemMapper.xml#selectItemsByCheckId} 及公共 SQL 片段 {@code selectStockCheckItemVo}、结果映射 {@code StockCheckItemResult}。</li>
     *   <li>下游交互：只读查询主表 {@code edu_stock_check_item}，左连接只读表 {@code edu_goods}。</li>
     *   <li>返回流向：详情查询时装配至 {@code StockCheck.itemList} 返回前端展示；审核流程中遍历返回明细，逐项取出 {@code goodsId} 与 {@code realNum} 调用 {@code StockGoodsMapper.updateStockNum} 覆盖校准实际库存。</li>
     * </ul>
     *
     * @param checkId 盘点单主表主键 ID（对应 {@code edu_stock_check_item.check_id}）
     * @return 盘点明细实体列表（无明细时返回空集合）
     */
    // 左连接 edu_goods 而不限制 g.del_flag，保证即使物品后续被逻辑删除，历史盘点明细仍可回显名称与规格
    public List<StockCheckItem> selectItemsByCheckId(Long checkId);

    /**
     * 批量新增盘点明细记录
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>遍历传入的 {@code list} 集合，通过 MyBatis {@code <foreach>} 构造多值 {@code INSERT INTO edu_stock_check_item (...)} 语句。</li>
     *   <li>一次性写入 {@code check_id}、{@code goods_id}、{@code book_num}、{@code real_num}、{@code diff_num}、{@code create_by}、{@code create_time} 字段，减少批量明细落库的数据库往返次数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无 {@code @Transactional}，由上游 {@code StockCheckServiceImpl.insertEduStockCheck} 开启 {@code @Transactional(rollbackFor = Exception.class)} 保障主表与明细表原子提交。</li>
     *   <li>权限校验：无（由 {@code StockCheckController.add} 控制 {@code stock:check:add / edu:check:add}）。</li>
     *   <li>参数校验：无 Bean Validation 注解；上游 {@code StockCheckServiceImpl} 负责校验列表非空、重算 {@code diffNum = realNum - bookNum} 并回填主表生成的 {@code checkId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：由于 XML 中使用 {@code <foreach>} 拼接 {@code values} 且未判断集合非空，若传入 {@code null} 或空集合会触发 SQL 语法错误（{@code BadSqlGrammarException} / {@code PersistenceException}）；因此调用前必须确保 {@code list} 非空且每项均已赋值 {@code checkId} 与 {@code goodsId}。</li>
     *   <li>若违反数据库非空或外键约束，将抛出 {@code DataAccessException} 并触发 Service 层事务整体回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/check}（{@code /edu/check}）→ {@code StockCheckController.add} → {@code StockCheckServiceImpl.insertEduStockCheck} → 本方法 → 表 {@code edu_stock_check_item}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckItemMapper.xml#batchInsertCheckItems}。</li>
     *   <li>下游交互：批量写入数据表 {@code edu_stock_check_item}。</li>
     *   <li>返回流向：返回批量插入受影响行数（调用方 {@code StockCheckServiceImpl.insertEduStockCheck} 当前仅返回主表插入行数，异常时直接抛错回滚）。</li>
     * </ul>
     *
     * @param list 待插入的盘点明细集合（不可为 {@code null} 或空列表，元素需已填充 {@code checkId}、{@code goodsId}、{@code bookNum}、{@code realNum}、{@code diffNum}）
     * @return 成功插入的明细记录行数
     */
    public int batchInsertCheckItems(List<StockCheckItem> list);

    /**
     * 根据盘点单主键物理删除关联盘点明细
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行物理删除语句 {@code delete from edu_stock_check_item where check_id = #{checkId}}，清除指定盘点单下的所有明细行。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层不控制事务，若由上层调用需纳入所在业务事务。</li>
     *   <li>权限校验：Mapper 层无注解，若启用应由调用方控制操作权限。</li>
     *   <li>参数校验：无，通过 {@code #{checkId}} 预编译绑定参数。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>注意：本方法为<strong>物理删除</strong>（非逻辑删除），执行后明细记录不可恢复；目前盘点主表删除采用逻辑删除（{@code del_flag = '2'}）以保留追溯记录，故主流程未调用本方法。</li>
     *   <li>{@code checkId} 为 {@code null} 或无匹配记录时影响行数为 {@code 0}；数据库异常抛出 {@code DataAccessException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前在 Java 业务层暂无直接调用方（保留用于盘点单重建明细或专项清理扩展场景）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckItemMapper.xml#deleteCheckItemsByCheckId}。</li>
     *   <li>下游交互：物理删除数据表 {@code edu_stock_check_item} 中匹配 {@code check_id} 的行。</li>
     *   <li>返回流向：返回实际删除的明细行数，供调用方判断清理结果。</li>
     * </ul>
     *
     * @param checkId 盘点单主表主键 ID
     * @return 被物理删除的明细行数
     */
    // 注意：XML 中为物理 DELETE 语句；当前盘点删除主表仅走逻辑删除，本方法保留作明细重置或清理之用
    public int deleteCheckItemsByCheckId(Long checkId);

    /**
     * 根据明细主键数组批量物理删除盘点明细
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 MyBatis {@code <foreach collection="array">} 拼接 {@code IN (...)} 条件。</li>
     *   <li>执行 {@code delete from edu_stock_check_item where item_id in (...)} 物理删除指定明细行。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无 {@code @Transactional}，由上层业务按需声明。</li>
     *   <li>权限校验：无注解。</li>
     *   <li>参数校验：无注解；调用方需确保传入的 {@code itemIds} 非空且长度大于 0。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中 {@code <foreach>} 未做空数组保护，传入 {@code null} 或空数组 {@code new Long[0]} 将导致 {@code item_id in} 语法错误并抛出 {@code BadSqlGrammarException}。</li>
     *   <li>本方法为物理删除，执行后数据不可恢复。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前在 Java 业务层暂无直接调用方（保留用于按明细主键批量删除场景）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckItemMapper.xml#deleteEduStockCheckItemByItemIds}。</li>
     *   <li>下游交互：物理删除数据表 {@code edu_stock_check_item} 中匹配 {@code item_id} 集合的行。</li>
     *   <li>返回流向：返回实际删除的明细行数。</li>
     * </ul>
     *
     * @param itemIds 待删除的盘点明细主键数组（不可为 {@code null} 或空数组）
     * @return 被物理删除的明细行数
     */
    public int deleteEduStockCheckItemByItemIds(Long[] itemIds);
}
