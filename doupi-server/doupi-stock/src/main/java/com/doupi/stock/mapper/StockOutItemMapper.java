package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockOutItem;

/**
 * 出库单明细 Mapper 接口（分层：Mapper 数据访问层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与教务物资库存管理模块）。<br>
 * 核心职责：封装出库单明细表 {@code edu_stock_out_item} 的持久层操作，提供明细单条查询、多条件列表检索（左联 {@code edu_goods} 补全物品名称/规格/单位/实时库存）、
 * 单条与批量新增、明细修改、按明细主键或出库单主键物理删除，以及按出库单 ID 查询完整明细等数据库访问能力。<br>
 * 整体功能定位：作为出库流水主从结构的明细数据访问通道，支撑仓储出库单开单与作废回滚、明细独立台账维护，以及教务日常物资领用发放后同步写入全校出库台账。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 持久层框架：通过命名空间 {@code com.doupi.stock.mapper.StockOutItemMapper} 绑定 {@code StockOutItemMapper.xml} 中的动态 SQL 与结果映射 {@code StockOutItemResult}</li>
 *   <li>领域模型：{@link StockOutItem}（映射 {@code edu_stock_out_item} 主表字段及 {@code edu_goods} 关联展示字段）</li>
 *   <li>JDK 集合框架：{@link List}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>仓库出库单开单与文印耗材自动出库时批量落库出库明细，并按 {@code outId} 加载出库单明细执行详情展示或作废回退库存；</li>
 *   <li>教务日常物资发放成功后同步生成全校大盘出库流水明细，保证教务台账与全校仓储报表统计口径一致；</li>
 *   <li>后台出库单明细独立查询、Excel 导出及维护操作。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.stock.service.impl.StockOutItemServiceImpl}（对接 {@code StockOutItemController} 暴露的 {@code /stock/outItem} 与 {@code /edu/outItem} 接口）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockOutServiceImpl}（对接 {@code StockOutController} 暴露的 {@code /stock/out} 与 {@code /edu/out} 接口，以及 {@code EduPrintRecordServiceImpl} 的文印耗材联动出库）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code grantMaterial} 方法同步写入出库明细，对接 {@code EduMaterialController} 的 {@code POST /edu/material/grant} 接口）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockOutItemMapper.xml}</li>
 *       <li>数据库表：主操作表 {@code edu_stock_out_item}（增删改查）；联表查询表 {@code edu_goods}（通过 {@code goods_id} 左联补充物品名称、规格、单位及当前库存）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface StockOutItemMapper 
{
    /**
     * 根据明细主键查询单条出库单明细（关联物品档案信息）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>复用 XML 片段 {@code selectStockOutItemVo}，以 {@code edu_stock_out_item i} 左联 {@code edu_goods g}（连接条件 {@code i.goods_id = g.goods_id}）；</li>
     *   <li>按 {@code where item_id = #{itemId}} 精确过滤并返回单条记录，通过 {@code StockOutItemResult} 映射实体属性。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（Mapper 层只读查询，不标注 {@code @Transactional}）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code #{itemId}} 预编译防注入。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code itemId} 为 {@code null} 或数据库不存在对应记录时，返回 {@code null}；</li>
     *   <li>若关联的 {@code edu_goods} 记录已被清理或不存在，左联仍返回明细基础字段，{@code goodsName}/{@code spec}/{@code unit}/{@code stockNum} 为 {@code null}；</li>
     *   <li>XML 中 {@code where item_id = #{itemId}} 未显式加别名 {@code i.}，依赖两表不存在同名主键列 {@code item_id}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemServiceImpl#selectEduStockOutItemByItemId(Long)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.selectEduStockOutItemByItemId} → {@code <sql id="selectStockOutItemVo">} / {@code <resultMap id="StockOutItemResult">}</li>
     *   <li>下游交互：{@code GET /stock/outItem/{itemId}} 或 {@code GET /edu/outItem/{itemId}}（{@code StockOutItemController#getInfo}） → {@code StockOutItemServiceImpl#selectEduStockOutItemByItemId} → {@code StockOutItemMapper#selectEduStockOutItemByItemId} → MySQL 表 {@code edu_stock_out_item} 左联 {@code edu_goods}</li>
     *   <li>返回流向：返回 {@link StockOutItem} 对象（或 {@code null}）给 {@code StockOutItemServiceImpl}，最终由 Controller 封装为 {@code AjaxResult} 响应前端详情查询</li>
     * </ul>
     * </p>
     * 
     * @param itemId 出库单明细主键 ID（{@code edu_stock_out_item.item_id}），建议为正整数
     * @return 出库单明细对象（含关联物品名称、规格、单位、当前库存）；未查到匹配记录时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库连接异常或 SQL 执行出错时由 MyBatis/Spring 持久层抛出
     */
    public StockOutItem selectEduStockOutItemByItemId(Long itemId);

    /**
     * 多条件查询出库单明细列表（关联物品档案信息，支持 PageHelper 分页）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>复用 {@code selectStockOutItemVo} 查询明细字段及关联 {@code edu_goods} 物品展示字段；</li>
     *   <li>通过 {@code <where>} 动态拼接非空过滤条件：{@code out_id = #{outId}}、{@code goods_id = #{goodsId}}、{@code quantity = #{quantity}}；</li>
     *   <li>不内置默认排序，若上游调用了 {@code PageHelper.startPage()}，将自动改写为分页查询与总数统计。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（Mapper 层只读查询，不标注 {@code @Transactional}）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，XML 通过 {@code <if test="... != null">} 动态过滤。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>各过滤条件均为 {@code null} 时，查询全量出库单明细（受 PageHelper 分页限制或导出全量）；</li>
     *   <li>若传入 {@code stockOutItem == null}，XML OGNL 解析 {@code outId} 等属性可能抛出 {@code PersistenceException}，上游应保证非空实体对象；</li>
     *   <li>无匹配记录时返回空列表（{@code List} size 为 0），不返回 {@code null}；</li>
     *   <li>注意 XML 动态条件中的 {@code goods_id} 未加 {@code i.} 别名，因 {@code edu_goods} 亦有 {@code goods_id} 列但已在 {@code ON i.goods_id = g.goods_id} 关联，实际若按 {@code goodsId} 过滤需留意多表同名列歧义风险。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemServiceImpl#selectEduStockOutItemList(StockOutItem)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.selectEduStockOutItemList} → {@code <sql id="selectStockOutItemVo">} / {@code <resultMap id="StockOutItemResult">}</li>
     *   <li>下游交互：{@code GET /stock/outItem/list}（{@code /edu/outItem/list}）或 {@code POST /stock/outItem/export}（{@code /edu/outItem/export}） → {@code StockOutItemController#list/export} → {@code StockOutItemServiceImpl#selectEduStockOutItemList} → {@code StockOutItemMapper#selectEduStockOutItemList} → MySQL 表 {@code edu_stock_out_item} 左联 {@code edu_goods}</li>
     *   <li>返回流向：返回 {@code List<StockOutItem>} 给 {@code StockOutItemServiceImpl}，由 Controller 封装为分页 {@code TableDataInfo} 或导出为 Excel 文件流</li>
     * </ul>
     * </p>
     * 
     * @param stockOutItem 出库单明细查询条件对象（非 {@code null}），支持按 {@code outId}、{@code goodsId}、{@code quantity} 精确匹配
     * @return 出库单明细集合（含关联物品信息）；无匹配数据时返回空集合
     * @throws org.springframework.dao.DataAccessException 当入参为 {@code null} 引发 OGNL 解析异常、SQL 同名列歧义或数据库异常时抛出
     */
    public List<StockOutItem> selectEduStockOutItemList(StockOutItem stockOutItem);

    /**
     * 新增单条出库单明细（自增主键自动回填）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>向 {@code edu_stock_out_item} 表执行动态列插入，通过 {@code <trim>} 跳过为 {@code null} 的字段；</li>
     *   <li>开启 {@code useGeneratedKeys="true" keyProperty="itemId"}，插入成功后由 MyBatis 自动将数据库生成的自增主键值回填到入参 {@code stockOutItem.itemId}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解，直接调用 {@code StockOutItemServiceImpl#insertEduStockOutItem} 时为单条 SQL 自动提交；若被外层事务包裹则加入外层事务。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，非空列约束依赖数据库表结构与上游业务校验。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若 {@code stockOutItem} 为 {@code null} 或核心字段缺失导致 {@code insert into edu_stock_out_item () values ()}，将抛出 SQL 语法或非空约束异常；</li>
     *   <li>单条插入不会自动扣减 {@code edu_goods} 库存，仅落库明细记录（完整出库扣减流程需走 {@code StockOutServiceImpl#insertEduStockOut}）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemServiceImpl#insertEduStockOutItem(StockOutItem)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.insertEduStockOutItem}</li>
     *   <li>下游交互：{@code POST /stock/outItem} 或 {@code POST /edu/outItem}（{@code StockOutItemController#add}） → {@code StockOutItemServiceImpl#insertEduStockOutItem}（填充 {@code createTime}） → {@code StockOutItemMapper#insertEduStockOutItem} → MySQL 表 {@code edu_stock_out_item}</li>
     *   <li>返回流向：返回受影响行数（成功通常为 1，并回填 {@code stockOutItem.itemId}）给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回操作结果</li>
     * </ul>
     * </p>
     * 
     * @param stockOutItem 待新增的出库单明细实体（非 {@code null}），需包含 {@code outId}、{@code goodsId}、{@code quantity} 等字段
     * @return 数据库受影响的行数（正常插入返回 {@code 1}）
     * @throws org.springframework.dao.DataAccessException 当违反数据库非空/外键约束、字段超长或 SQL 执行失败时抛出
     */
    public int insertEduStockOutItem(StockOutItem stockOutItem);

    /**
     * 按主键动态修改出库单明细
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>基于 {@code <trim prefix="SET" suffixOverrides=",">} 动态生成更新列，仅更新入参中非 {@code null} 的属性（支持 {@code outId}、{@code goodsId}、{@code quantity}、审计字段）；</li>
     *   <li>按 {@code where item_id = #{itemId}} 定位待更新记录。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解，由调用方事务状态决定（{@code StockOutItemServiceImpl#updateEduStockOutItem} 未标注 {@code @Transactional}）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，需确保 {@code itemId} 非空且至少存在一个非 {@code null} 更新字段。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若 {@code itemId} 为 {@code null} 或目标记录不存在，更新不影响任何行，返回 {@code 0}；</li>
     *   <li>若除 {@code itemId} 外所有待更新字段均为 {@code null}，将生成非法 SQL {@code update edu_stock_out_item where item_id = ?} 并抛异常（上游 Service 会先设置 {@code updateTime}，可避免空 SET）；</li>
     *   <li>仅修改明细表数据，不联动调整主单或商品库存数量。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemServiceImpl#updateEduStockOutItem(StockOutItem)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.updateEduStockOutItem}</li>
     *   <li>下游交互：{@code PUT /stock/outItem} 或 {@code PUT /edu/outItem}（{@code StockOutItemController#edit}） → {@code StockOutItemServiceImpl#updateEduStockOutItem}（填充 {@code updateTime}） → {@code StockOutItemMapper#updateEduStockOutItem} → MySQL 表 {@code edu_stock_out_item}</li>
     *   <li>返回流向：返回受影响行数（1 表示更新成功，0 表示未命中记录）给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回前端</li>
     * </ul>
     * </p>
     * 
     * @param stockOutItem 待更新的出库单明细实体（非 {@code null}），{@code itemId} 必须指定
     * @return 数据库受影响的行数（命中更新返回 {@code 1}，未找到记录返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当无任何更新字段、数据类型不匹配或数据库异常时抛出
     */
    public int updateEduStockOutItem(StockOutItem stockOutItem);

    /**
     * 根据明细主键物理删除单条出库单明细
     * <p>
     * 核心 SQL 逻辑：直接执行物理删除 {@code delete from edu_stock_out_item where item_id = #{itemId}}（该明细表无逻辑删除标志 {@code del_flag}）。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解，由上游调用方决定。<br>
     * 权限校验：无。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code itemId} 为 {@code null} 或记录不存在时，不产生异常，返回 {@code 0}；</li>
     *   <li>本方法执行物理删除且不会自动回退 {@code edu_goods} 库存，请谨慎调用。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemServiceImpl#deleteEduStockOutItemByItemId(Long)}（当前 {@code StockOutItemController} 未直接调用单条删除，改用批量删除接口）</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.deleteEduStockOutItemByItemId}</li>
     *   <li>下游交互：{@code StockOutItemServiceImpl#deleteEduStockOutItemByItemId} → {@code StockOutItemMapper#deleteEduStockOutItemByItemId} → MySQL 表 {@code edu_stock_out_item}</li>
     *   <li>返回流向：返回删除行数（0 或 1）给 {@code StockOutItemServiceImpl}</li>
     * </ul>
     * </p>
     * 
     * @param itemId 出库单明细主键 ID
     * @return 数据库受影响的行数（成功删除返回 {@code 1}，记录不存在返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当受外键约束限制或数据库访问异常时抛出
     */
    public int deleteEduStockOutItemByItemId(Long itemId);

    /**
     * 根据明细主键数组批量物理删除出库单明细
     * <p>
     * 核心 SQL 逻辑：使用 {@code <foreach collection="array">} 拼接 {@code delete from edu_stock_out_item where item_id in (...)} 执行批量物理删除。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解（{@code StockOutItemServiceImpl#deleteEduStockOutItemByItemIds} 亦未标注 {@code @Transactional}，由单条批量 SQL 保证原子性）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，XML 未对空数组做防御判断。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li><strong>关键边界</strong>：若 {@code itemIds} 为 {@code null} 或长度为 0 的空数组，MyBatis 会生成 {@code where item_id in ()} 或抛出迭代空指针，导致 SQL 语法异常！调用方须确保数组非空；</li>
     *   <li>部分 ID 不存在时仅删除存在的记录，返回实际删除的行数，不抛出异常。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutItemServiceImpl#deleteEduStockOutItemByItemIds(Long[])}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.deleteEduStockOutItemByItemIds}</li>
     *   <li>下游交互：{@code DELETE /stock/outItem/{itemIds}} 或 {@code DELETE /edu/outItem/{itemIds}}（{@code StockOutItemController#remove}） → {@code StockOutItemServiceImpl#deleteEduStockOutItemByItemIds} → {@code StockOutItemMapper#deleteEduStockOutItemByItemIds} → MySQL 表 {@code edu_stock_out_item}</li>
     *   <li>返回流向：返回实际删除的总行数给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回前端</li>
     * </ul>
     * </p>
     * 
     * @param itemIds 需要删除的出库单明细主键数组（必须非 {@code null} 且长度 &gt; 0）
     * @return 数据库实际删除的记录行数
     * @throws org.springframework.dao.DataAccessException 当入参为 {@code null}/空数组导致 SQL 语法错误或数据库访问失败时抛出
     */
    public int deleteEduStockOutItemByItemIds(Long[] itemIds);

    /**
     * 根据出库单主表 ID 物理删除该出库单下的全部明细记录
     * <p>
     * 核心 SQL 逻辑：执行 {@code delete from edu_stock_out_item where out_id = #{outId}}，一次性清理归属于同一出库单的所有明细行。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解，若用于主从联动清理需由外层 {@code @Transactional} 托管。<br>
     * 权限校验：无。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null} 或该出库单下无任何明细时，返回 {@code 0}；</li>
     *   <li>当前 {@code StockOutServiceImpl#deleteEduStockOutByOutId} 对主表采用逻辑删除（{@code del_flag = '2'}），故当前代码库未直接调用本物理清理方法。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前代码库暂无直接调用方（保留给按出库单主表级联清理明细的扩展入口）</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.deleteEduStockOutItemByOutId}</li>
     *   <li>下游交互：{@code StockOutItemMapper#deleteEduStockOutItemByOutId} → MySQL 表 {@code edu_stock_out_item}</li>
     *   <li>返回流向：返回被删除的明细行数给调用方</li>
     * </ul>
     * </p>
     * 
     * @param outId 出库单主表主键 ID（{@code edu_stock_out.out_id}）
     * @return 被删除的明细记录行数（无匹配记录返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当数据库访问异常时抛出
     */
    public int deleteEduStockOutItemByOutId(Long outId);

    /**
     * 批量新增出库单明细记录
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>通过 {@code <foreach item="item" collection="list" separator=",">} 拼接多值 {@code insert into edu_stock_out_item (out_id, goods_id, quantity, create_by, create_time) values (...)}；</li>
     *   <li>单条 SQL 批量落库同一出库单下的所有商品明细行，减少数据库网络往返。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解，但上游所有调用方均位于 {@code @Transactional(rollbackFor = Exception.class)} 事务方法内，保证与出库主单生成及库存扣减原子提交/回滚。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，XML 未对空集合做保护。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li><strong>关键边界</strong>：入参 {@code list} 必须非 {@code null} 且非空，否则将生成缺少 {@code values} 数据的非法 SQL 并触发 {@code PersistenceException}；</li>
     *   <li>注意 XML 语句未配置 {@code useGeneratedKeys="true"}，因此批量插入后不会自动回填每条 {@code StockOutItem} 的 {@code itemId}；</li>
     *   <li>仅写入 {@code out_id}、{@code goods_id}、{@code quantity}、{@code create_by}、{@code create_time} 五个列，调用前需确保 {@code outId}、{@code goodsId}、{@code quantity} 已赋值。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockOutServiceImpl#insertEduStockOut(StockOut)}（常规出库与文印耗材出库）</li>
     *       <li>{@code EduMaterialRecordServiceImpl#grantMaterial(EduMaterialRecord)}（教务日常物资发放后 try/catch 同步出库台账）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.batchInsertStockOutItems}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code POST /stock/out} / {@code POST /edu/out}（{@code StockOutController#add}） → {@code StockOutServiceImpl#insertEduStockOut} → {@code StockOutItemMapper#batchInsertStockOutItems} → MySQL 表 {@code edu_stock_out_item}</li>
     *       <li>{@code POST /edu/record} / {@code POST /edu/record/batch} / {@code PUT /edu/record/recordPrintError}（{@code EduPrintRecordController}） → {@code EduPrintRecordServiceImpl} → {@code StockOutServiceImpl#insertEduStockOut} → {@code StockOutItemMapper#batchInsertStockOutItems} → MySQL 表 {@code edu_stock_out_item}</li>
     *       <li>{@code POST /edu/material/grant}（{@code EduMaterialController#grant}） → {@code EduMaterialRecordServiceImpl#grantMaterial} → {@code StockOutItemMapper#batchInsertStockOutItems} → MySQL 表 {@code edu_stock_out_item}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回批量插入的明细行数给上游 Service（{@code StockOutServiceImpl} 校验并参与事务提交；{@code EduMaterialRecordServiceImpl} 中位于 {@code try/catch} 同步块内，异常被捕获且不回滚主领用单）</li>
     * </ul>
     * </p>
     * 
     * @param list 待批量插入的出库单明细集合（必须非 {@code null} 且元素个数 &gt; 0，且每项须已设置 {@code outId}、{@code goodsId}、{@code quantity}）
     * @return 成功插入的明细记录总行数
     * @throws org.springframework.dao.DataAccessException 当集合为空导致 SQL 语法错误、违反数据库约束或执行超时时抛出
     */
    public int batchInsertStockOutItems(List<StockOutItem> list);

    /**
     * 根据出库单主键查询全部明细列表（联表附带物品名称、规格、单位与当前库存）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>复用 {@code selectStockOutItemVo} 查询 {@code edu_stock_out_item i} 并左联 {@code edu_goods g}；</li>
     *   <li>按 {@code where i.out_id = #{outId}} 精准过滤该出库单下所有明细行。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解；在 {@code StockOutServiceImpl#cancelEduStockOut} 事务中调用时参与同一数据库事务，读取明细以回退库存。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null} 或无明细时返回空集合 {@code List}（不会返回 {@code null}）；</li>
     *   <li>若出库单作废时上游正在并发修改库存，该查询仅读取明细快照中的 {@code goodsId} 与 {@code quantity}，实际库存回退由 {@code StockGoodsMapper#addStock} 或更新库存语句完成。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockOutServiceImpl#selectEduStockOutByOutId(Long)}（加载出库单详情并汇总总出库数量 {@code totalQuantity}）</li>
     *       <li>{@code StockOutServiceImpl#cancelEduStockOut(Long)}（作废出库单前获取明细以逐项回退物品库存）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutItemMapper.selectItemsByOutId} → {@code <sql id="selectStockOutItemVo">} / {@code <resultMap id="StockOutItemResult">}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/out/{outId}} / {@code GET /edu/out/{outId}}（{@code StockOutController#getInfo}） → {@code StockOutServiceImpl#selectEduStockOutByOutId} → {@code StockOutItemMapper#selectItemsByOutId} → MySQL 表 {@code edu_stock_out_item} 左联 {@code edu_goods}</li>
     *       <li>{@code PUT /stock/out/cancel/{outId}} / {@code DELETE /stock/out/{outIds}}（{@code StockOutController#cancel/remove}）及 {@code EduPrintRecordServiceImpl}（作废/删除印刷记录或重算错误耗材时） → {@code StockOutServiceImpl#cancelEduStockOut} → {@code StockOutItemMapper#selectItemsByOutId} → MySQL 表 {@code edu_stock_out_item} 左联 {@code edu_goods}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code List<StockOutItem>} 给 {@code StockOutServiceImpl}，用于填充 {@code StockOut.itemList} 展示详情或驱动库存回补循环</li>
     * </ul>
     * </p>
     * 
     * @param outId 出库单主表主键 ID（{@code edu_stock_out.out_id}）
     * @return 该出库单下的全部明细列表（含物品名称、规格、单位与当前库存）；无数据时返回空列表
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public List<StockOutItem> selectItemsByOutId(Long outId);
}
