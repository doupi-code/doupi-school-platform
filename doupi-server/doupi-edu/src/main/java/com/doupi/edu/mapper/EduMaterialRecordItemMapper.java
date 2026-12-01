package com.doupi.edu.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.doupi.edu.domain.EduMaterialRecordItem;

/**
 * 教务日常物资领退明细 Mapper 数据访问接口（主操作数据库表 {@code edu_material_record_item}，查询左联 {@code edu_goods}）。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务物资管理模块）</p>
 * <p><b>所属分层：</b>Mapper（数据访问层 / DAO 接口）</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 负责教务日常物资领用发放与退还回收流水主单（{@code edu_material_record}）下属行项目明细（{@code edu_material_record_item}）的持久化操作，
 * 具体 SQL 由 {@code mapper/edu/EduMaterialRecordItemMapper.xml} 实现，包括按主记录 ID 关联查询明细与实时库存、
 * 批量新增领退明细快照以及按主记录 ID 删除明细。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>MyBatis 持久化框架及 {@link Param} 注解：通过 {@code @Param("items")} 绑定批量插入集合，并借助 {@code EduMaterialRecordItemResult} 映射明细列及左联实时库存列。</li>
 *   <li>领域实体 {@link EduMaterialRecordItem}：承载物资快照（名称、规格、单位）、领退数量、物品状态、备注及只读辅助字段 {@code stockNum}。</li>
 *   <li>JDK 集合 {@link List}：承载明细列表查询结果及批量写入集合。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 服务于教务日常物资的发放登记（{@code LY} 单）、离职/退学退还回收（{@code HS} 单）、单据作废撤销（回滚库存）及详情回显场景；
 * 明细行同时保存业务发生时的物资冗余快照与后续核对所需的实时余量。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}：注入本接口，在 {@code selectEduMaterialRecordById} 与 {@code cancelRecord} 中调用 {@link #selectItemsByRecordId(Long)}，在 {@code grantMaterial} 与 {@code returnMaterial} 的事务内调用 {@link #batchInsertRecordItems(List)}。</li>
 *       <li>Web 控制层入口（经 {@code IEduMaterialRecordService} 间接触发）：{@code com.doupi.web.controller.edu.EduMaterialController}（{@code GET /edu/material/{recordId}}、{@code POST /edu/material/grant}、{@code POST /edu/material/recovery}、{@code PUT /edu/material/cancel/{recordId}}）。</li>
 *       <li>注：{@link #deleteItemsByRecordId(Long)} 当前未在 Service 层主动调用（撤销单据时仅将主单 {@code status} 设为 {@code '1'} 并保留明细供审计），作为 XML 配套清理接口保留。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML 映射：{@code doupi-edu/src/main/resources/mapper/edu/EduMaterialRecordItemMapper.xml}（namespace 为 {@code com.doupi.edu.mapper.EduMaterialRecordItemMapper}）。</li>
 *       <li>持久化实体：{@link com.doupi.edu.domain.EduMaterialRecordItem}。</li>
 *       <li>数据库表：主表 {@code edu_material_record_item}（读写），左联表 {@code edu_goods}（{@code selectItemsByRecordId} 关联读取实时库存 {@code stock_num}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface EduMaterialRecordItemMapper 
{
    /**
     * 根据领退主记录 ID 查询明细列表（左联物资主表补充当前可用库存）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从 {@code edu_material_record_item} 读取领退发生时固化的品名、规格、单位、数量与物品状态。</li>
     *   <li>通过 {@code LEFT JOIN edu_goods g ON mri.goods_id = g.goods_id} 读取当前实时库存，使用 {@code coalesce(g.stock_num, 0) as stock_num} 兜底。</li>
     *   <li>按 {@code mri.item_id ASC} 升序排列，还原单据录入顺序。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；在 {@code EduMaterialController#getInfo} 中为非事务只读详情查询，而在 {@code EduMaterialController#cancel} → {@code EduMaterialRecordServiceImpl#cancelRecord} 中处于 {@code @Transactional(rollbackFor = Exception.class)} 事务内，用于读取明细执行库存逆向回滚。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>使用 {@code LEFT JOIN} 而非 {@code INNER JOIN}，确保即使关联物资档案后续被删除或停用，历史领退明细台账仍能完整回显（此时 {@code stockNum} 兜底为 {@code 0}）。</li>
     *   <li>当 {@code recordId} 为 {@code null} 或无对应明细时返回空集合 {@code []}；数据库访问异常抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/material/{recordId}}（{@code EduMaterialController#getInfo}）→ {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordById} → 本方法（详情弹窗展示）。</li>
     *       <li>{@code PUT /edu/material/cancel/{recordId}}（{@code EduMaterialController#cancel}）→ {@code EduMaterialRecordServiceImpl#cancelRecord} → 本方法（按明细加回或扣回 {@code edu_goods} 库存）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 XML 语句 {@code selectItemsByRecordId} 与结果映射 {@code EduMaterialRecordItemResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_material_record_item}（主）并左联 {@code edu_goods}。</li>
     *   <li>返回流向：返回 {@code List<EduMaterialRecordItem>} 给 Service 层用于挂载 {@code record.itemList} 或遍历执行库存回滚运算。</li>
     * </ul>
     *
     * @param recordId 领退主记录主键 ID（对应 {@code edu_material_record_item.record_id}）
     * @return 明细列表（按 {@code item_id} 升序排列，含当前实时库存 {@code stockNum}）；无数据时返回空列表
     */
    public List<EduMaterialRecordItem> selectItemsByRecordId(Long recordId);

    /**
     * 批量新增教务物资领退明细快照记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 {@code @Param("items")} 绑定明细列表并在 XML 中使用 {@code <foreach collection="items">} 生成多值批量 {@code INSERT} 语句。</li>
     *   <li>持久化每条明细的 {@code recordId}、{@code goodsId}、物资快照（{@code goodsName}、{@code spec}、{@code unit}）、{@code quantity}、{@code itemStatus} 及 {@code remark}，其中 {@code create_time} 统一由数据库 {@code now()} 函数生成。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；上游 {@code EduMaterialRecordServiceImpl#grantMaterial} 与 {@code returnMaterial} 均标注 {@code @Transactional(rollbackFor = Exception.class)}，保证主单插入、库存扣减/回补与本批量明细插入同成同败。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界：</b>XML 未对空集合做 {@code <if>} 防护，若传入 {@code null} 或空集合会触发 SQL 语法错误；上游 Service 在方法入口已强制校验 {@code items != null && !items.isEmpty()}，并在主单落库后为每项回填 {@code recordId}。</li>
     *   <li>若字段违背非空约束或超长，抛出 {@code DataAccessException} 并触发整笔领退事务回滚（连带回滚前面扣减/增加的库存）。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code POST /edu/material/grant}（{@code EduMaterialController#grant}）→ {@code EduMaterialRecordServiceImpl#grantMaterial} → 本方法。</li>
     *       <li>{@code POST /edu/material/recovery}（{@code EduMaterialController#recovery}）→ {@code EduMaterialRecordServiceImpl#returnMaterial} → 本方法。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 XML 语句 {@code batchInsertRecordItems}（通过 {@code @Param("items")} 显式命名集合参数）。</li>
     *   <li>下游交互：批量插入 MySQL 表 {@code edu_material_record_item}。</li>
     *   <li>返回流向：返回批量插入的明细行数给 Service 层（上层方法以主单影响行数作为返回值）。</li>
     * </ul>
     *
     * @param items 待持久化的领退明细列表（不可为 {@code null} 或空集合，须已回填 {@code recordId} 与物资快照）
     * @return 数据库实际插入的明细条数
     */
    // 显式使用 @Param("items") 指定集合参数名，确保 XML <foreach collection="items"> 在任何编译/代理模式下均可正确解析
    public int batchInsertRecordItems(@Param("items") List<EduMaterialRecordItem> items);

    /**
     * 根据领退主记录 ID 物理删除关联的所有明细记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>执行 {@code delete from edu_material_record_item where record_id = #{recordId}}，清理指定领退主单名下全部子表条目。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；当前工程撤销流水采用置主单 {@code status='1'} 的作废策略以保留审计明细，因此本方法暂未在 Service 层启用，作为配套清理能力保留。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code recordId} 为 {@code null} 或名下无明细，返回 {@code 0} 不抛异常；本操作为不可逆物理删除，调用前应确保已妥善处理关联库存与主单状态。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：当前业务层暂未调用（{@code EduMaterialRecordServiceImpl#cancelRecord} 仅更新主单作废状态，保留明细），保留供后续单据物理清理或明细重建功能调用。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteItemsByRecordId}。</li>
     *   <li>下游交互：物理删除 MySQL 表 {@code edu_material_record_item} 中 {@code record_id = #{recordId}} 的记录。</li>
     *   <li>返回流向：返回实际删除的明细条数至潜在调用方。</li>
     * </ul>
     *
     * @param recordId 领退主记录主键 ID
     * @return 实际删除的明细条数
     */
    public int deleteItemsByRecordId(Long recordId);
}
