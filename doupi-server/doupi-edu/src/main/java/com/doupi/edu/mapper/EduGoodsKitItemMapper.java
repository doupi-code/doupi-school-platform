package com.doupi.edu.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.doupi.edu.domain.EduGoodsKitItem;

/**
 * 物资套装明细 Mapper 数据访问接口（主操作数据库表 {@code edu_goods_kit_item}，查询联表 {@code edu_goods}）。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务物资管理模块）</p>
 * <p><b>所属分层：</b>Mapper（数据访问层 / DAO 接口）</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 负责教务物资套装模版（{@code edu_goods_kit}）下属子表明细（{@code edu_goods_kit_item}）的持久化读写操作，
 * 具体 SQL 由 {@code mapper/edu/EduGoodsKitItemMapper.xml} 实现，包括按套装主键联表查询完整物资明细及当前实时库存、
 * 批量写入套装明细项以及按单/多个套装 ID 清理明细记录。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>MyBatis 持久化框架及 {@link Param} 注解：支持将集合参数以命名参数 {@code items} 传入 XML {@code <foreach>} 批量插入语句，并通过 {@code EduGoodsKitItemResult} 完成联表字段映射。</li>
 *   <li>领域实体 {@link EduGoodsKitItem}：承载明细持久字段及联表带出的只读物资属性（{@code goodsName}、{@code spec}、{@code unit}、{@code stockNum}、{@code category}）。</li>
 *   <li>JDK 集合 {@link List}：承载批量写入及明细查询结果集。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 与 {@link EduGoodsKitMapper} 协同实现物资套装模版的「主从表」事务化管理：在套装详情回显与领料单快捷套用场景下，
 * 实时关联未删除的物资主数据带出当前可用库存；在套装编辑场景下，配合事务采用「先删旧明细、再批量插新明细」策略实现明细全量重建。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduGoodsKitServiceImpl}：注入本接口并在 {@code selectEduGoodsKitByKitId}、{@code insertEduGoodsKit}、{@code updateEduGoodsKit}（内部方法 {@code insertKitItems}）中调用 {@link #selectItemsByKitId(Long)}、{@link #batchInsertKitItems(List)}、{@link #deleteItemsByKitId(Long)}。</li>
 *       <li>Web 控制层入口（经 {@code IEduGoodsKitService} 间接触发）：{@code com.doupi.web.controller.edu.EduGoodsKitController}（{@code GET /edu/kit/{kitId}}、{@code POST /edu/kit}、{@code PUT /edu/kit}）。</li>
 *       <li>注：{@link #deleteItemsByKitIds(Long[])} 当前未在 Service 层主动调用（删除套装时主表执行逻辑删除并保留子表历史明细），作为 XML 配套清理方法保留。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML 映射：{@code doupi-edu/src/main/resources/mapper/edu/EduGoodsKitItemMapper.xml}（namespace 为 {@code com.doupi.edu.mapper.EduGoodsKitItemMapper}）。</li>
 *       <li>持久化实体：{@link com.doupi.edu.domain.EduGoodsKitItem}。</li>
 *       <li>数据库表：主表 {@code edu_goods_kit_item}（读写），关联表 {@code edu_goods}（{@code selectItemsByKitId} 内联只读且过滤 {@code g.del_flag = '0'}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface EduGoodsKitItemMapper 
{
    /**
     * 根据套装 ID 联表查询该套装下的所有有效物资明细（含物资名称、规格、单位、实时库存与品类）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从 {@code edu_goods_kit_item} 读取明细条目，并 {@code INNER JOIN edu_goods g ON ki.goods_id = g.goods_id AND g.del_flag = '0'}，自动剔除已被逻辑删除的底层物资，避免前端一键领料时带出失效物品。</li>
     *   <li>将物资名称、规格型号、计量单位、当前库存 {@code stock_num} 与分类 {@code category} 一并映射至 {@link EduGoodsKitItem} 的扩展字段。</li>
     *   <li>按 {@code ki.sort_order ASC, ki.item_id ASC} 排序返回，保证展示顺序与配置顺序一致。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解（纯只读查询）；外层接口 {@code EduGoodsKitController#getInfo} 允许 {@code edu:kit:query} 与 {@code edu:material:list} 两种权限访问。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若套装无明细、{@code kitId} 为 {@code null} 或关联物资已全部逻辑删除，返回空列表 {@code []}（非 {@code null}）。</li>
     *   <li>数据库访问异常抛出 {@code DataAccessException} 由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/{kitId}}（{@code EduGoodsKitController#getInfo}）→ {@code EduGoodsKitServiceImpl#selectEduGoodsKitByKitId} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectItemsByKitId} 与结果映射 {@code EduGoodsKitItemResult}。</li>
     *   <li>下游交互：联表只读查询 MySQL 表 {@code edu_goods_kit_item}（主）与 {@code edu_goods}（内联）。</li>
     *   <li>返回流向：返回 {@code List<EduGoodsKitItem>} 并装配至 {@code EduGoodsKit.itemList}，最终返回前端编辑表单或教务领料工作台校验库存与填充明细。</li>
     * </ul>
     *
     * @param kitId 物资套装主表主键 ID（对应 {@code edu_goods_kit_item.kit_id}）
     * @return 关联有效物资明细列表（按 {@code sort_order} 升序排列）；无明细时返回空集合
     */
    public List<EduGoodsKitItem> selectItemsByKitId(Long kitId);

    /**
     * 批量新增物资套装明细记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 {@code @Param("items")} 将明细列表绑定为 XML 中 {@code <foreach collection="items">} 的迭代数据源。</li>
     *   <li>生成单条多值 {@code INSERT INTO edu_goods_kit_item (kit_id, goods_id, quantity, sort_order, remark) VALUES ...} 语句一次性批量落库，减少数据库往返次数。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；调用方 {@code EduGoodsKitServiceImpl#insertEduGoodsKit} 与 {@code updateEduGoodsKit} 均已标注 {@code @Transactional(rollbackFor = Exception.class)}，确保主表与明细表批量写入在同一事务内原子提交。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界：</b>XML 未对空列表做 {@code <if>} 判断，若直接传入 {@code null} 或空集合会生成非法 {@code VALUES} 后无数据的 SQL 报错；目前由 {@code EduGoodsKitServiceImpl#insertKitItems} 显式判空（{@code itemList != null && !itemList.isEmpty()}）后才调用本方法。</li>
     *   <li>若单条明细缺少非空列（如 {@code kit_id}、{@code goods_id}）将抛出 {@code DataAccessException} 并触发上层事务整体回滚。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/kit}（{@code EduGoodsKitController#add}）与 {@code PUT /edu/kit}（{@code EduGoodsKitController#edit}）→ {@code EduGoodsKitServiceImpl#insertEduGoodsKit} / {@code updateEduGoodsKit} → {@code EduGoodsKitServiceImpl#insertKitItems} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code batchInsertKitItems}，通过 {@code @Param("items")} 保证 MyBatis 能正确定位集合参数名。</li>
     *   <li>下游交互：批量写入 MySQL 表 {@code edu_goods_kit_item}。</li>
     *   <li>返回流向：返回批量插入受影响行数给 {@code insertKitItems}（上层方法未依赖该返回值）。</li>
     * </ul>
     *
     * @param items 待批量插入的套装明细列表（不可为 {@code null} 或空集合，每项须由上层回填有效 {@code kitId} 及默认 {@code sortOrder}）
     * @return 数据库实际插入的明细行数
     */
    // 显式指定 @Param("items")，以匹配 XML <foreach collection="items"> 并在多参数扩展时保持映射稳定
    public int batchInsertKitItems(@Param("items") List<EduGoodsKitItem> items);

    /**
     * 根据套装 ID 物理删除该套装下的全部明细记录（用于编辑套装时先删旧明细再重建）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>执行 {@code delete from edu_goods_kit_item where kit_id = #{kitId}}，一次性清除指定套装当前保存的全部行项目。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；上游 {@code EduGoodsKitServiceImpl#updateEduGoodsKit} 处于 {@code @Transactional(rollbackFor = Exception.class)} 事务中，保证「删除旧明细 + 插入新明细 + 更新主表」整体成功或回滚，避免明细丢失。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若目标套装原本无明细或 {@code kitId} 为 {@code null}，返回受影响行数 {@code 0}，不抛出异常。</li>
     *   <li><b>注意：</b>本操作为物理删除，仅允许在全量重建明细事务内或合法清理场景调用。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/kit}（{@code EduGoodsKitController#edit}）→ {@code EduGoodsKitServiceImpl#updateEduGoodsKit} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteItemsByKitId}。</li>
     *   <li>下游交互：物理删除 MySQL 表 {@code edu_goods_kit_item} 中 {@code kit_id = #{kitId}} 的全部行。</li>
     *   <li>返回流向：返回删除行数给 {@code EduGoodsKitServiceImpl#updateEduGoodsKit}，随后立即调用 {@code insertKitItems} 重建明细。</li>
     * </ul>
     *
     * @param kitId 物资套装主表主键 ID
     * @return 实际删除的明细条数
     */
    public int deleteItemsByKitId(Long kitId);

    /**
     * 根据套装 ID 数组批量物理删除对应套装下的全部明细记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML {@code <foreach collection="array">} 拼接 {@code IN (...)} 条件批量删除多套模版的所有明细行。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；目前作为 XML 配套清理接口保留，当前删除套装仅对主表做软删除（{@code del_flag = '2'}）而保留历史明细。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界：</b>XML 未对空数组判空，传入 {@code null} 或长度为 0 的数组将导致 SQL 语法错误并抛出 {@code BadSqlGrammarException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：当前工程业务层暂未直接调用（{@code EduGoodsKitServiceImpl#deleteEduGoodsKitByKitIds} 对主表执行逻辑删除，未清理子表），保留供物理清理套装或后续扩展任务调用。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteItemsByKitIds}。</li>
     *   <li>下游交互：批量物理删除 MySQL 表 {@code edu_goods_kit_item} 中的匹配行。</li>
     *   <li>返回流向：返回实际删除行数至未来调用方。</li>
     * </ul>
     *
     * @param kitIds 物资套装主表主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 实际删除的明细条数
     */
    public int deleteItemsByKitIds(Long[] kitIds);
}
