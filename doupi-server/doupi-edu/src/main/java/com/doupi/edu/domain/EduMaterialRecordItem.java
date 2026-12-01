package com.doupi.edu.domain;

import java.io.Serializable;
import java.util.Date;

/**
 * 教务日常物资领退明细实体类（对应数据库表 {@code edu_material_record_item}）
 * <p>
 * 所属模块：教务管理模块（{@code doupi-edu}）<br>
 * 所属分层：Entity/Domain/DTO/VO（领域实体对象，同时承载前端领退请求明细入参与详情查询出参）<br>
 * 核心职责：描述单笔教务日常物资领退主记录（{@link EduMaterialRecord}）下包含的具体物资行项目，
 * 保存领用或退还发生时的物资名称、规格型号、计量单位等冗余快照、变动数量与物品状态，并携带当前实时库存辅助字段用于详情展示。
 * </p>
 * <p>
 * 依赖组件：仅依赖 JDK 标准库 {@link Serializable}（支持序列化传输与缓存）及 {@link Date}（记录创建时间）；
 * 持久化层由 MyBatis（{@code EduMaterialRecordItemMapper.xml}）的 {@code EduMaterialRecordItemResult} 完成列字段映射，
 * 控制层由 Jackson 完成 JSON 序列化与反序列化。
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>教务物资发放登记：教师入职教学套件、日常零星文具申领、学生选科发书、班级领用等场景下的逐项物资明细校验、扣减库存与落库。</li>
 *   <li>教务物资退还回收登记：教师离职交接、学生退学退书等场景下的明细登记，并依据物品状态决定是否自动回仓累加库存。</li>
 *   <li>领退记录详情回显与撤销回滚：按主单 {@code recordId} 关联查询明细及实时可用库存；撤销单据时按明细逐项执行库存加回或扣回。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】<br>
 * - 上游调用方：
 *   1. {@code com.doupi.edu.domain.EduMaterialRecord}：通过 {@code itemList} 属性一对多持有本明细集合，作为主从表聚合载体。<br>
 *   2. {@code com.doupi.web.controller.edu.EduMaterialController}：通过接口
 *      {@code GET /edu/material/{recordId}}（详情查询）、
 *      {@code POST /edu/material/grant}（发放登记）、
 *      {@code POST /edu/material/recovery}（退还回收）、
 *      {@code PUT /edu/material/cancel/{recordId}}（撤销回滚）经由主单间接流转本实体。<br>
 *   3. {@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}：在 {@code selectEduMaterialRecordById}、
 *      {@code grantMaterial}、{@code returnMaterial}、{@code cancelRecord} 中读写本实体属性，完成入参校验、物资快照补全、库存变更及出库单明细同步。<br>
 *   4. {@code com.doupi.edu.mapper.EduMaterialRecordItemMapper}（及 {@code EduMaterialRecordItemMapper.xml}）：
 *      通过 {@code selectItemsByRecordId} 将查询结果封装为本实体列表，通过 {@code batchInsertRecordItems} 批量持久化本实体集合。<br>
 * - 下游依赖：
 *   无其他业务类或工具类直接依赖；持久化对应数据库表 {@code edu_material_record_item}，查询详情时左联 {@code edu_goods} 表获取实时库存 {@code stock_num}。
 * </p>
 * 
 * @author doupi
 */
public class EduMaterialRecordItem implements Serializable
{
    /** Java 序列化版本唯一标识（固定为 1L，用于保障跨版本反序列化兼容） */
    private static final long serialVersionUID = 1L; // 显式声明固定版本号，防止类结构微调导致反序列化 InvalidClassException

    /**
     * 明细主键ID
     * <p>对应数据库字段：{@code edu_material_record_item.item_id}（BIGINT，主键自增）</p>
     * <p>取值说明：新增批量写入时由数据库自增生成，查询明细列表时按该字段升序返回。</p>
     */
    private Long itemId;

    /**
     * 所属领退主记录ID
     * <p>对应数据库字段：{@code edu_material_record_item.record_id}（BIGINT，非空，索引 {@code idx_record_id}）</p>
     * <p>取值说明：外键关联主表 {@code edu_material_record.record_id}；发放或回收落库时由 Service 在插入主记录后统一回填。</p>
     */
    private Long recordId;

    /**
     * 关联物资ID
     * <p>对应数据库字段：{@code edu_material_record_item.goods_id}（BIGINT，非空，索引 {@code idx_goods_id}）</p>
     * <p>取值说明：关联库存物资表 {@code edu_goods.goods_id}；发放与回收业务中为必填项，用于查验库存、补全快照及执行库存增减。</p>
     */
    private Long goodsId;

    /**
     * 物资名称（业务发生时的冗余快照）
     * <p>对应数据库字段：{@code edu_material_record_item.goods_name}（VARCHAR(100)，非空）</p>
     * <p>取值说明：在发放或回收时由服务端根据 {@code goodsId} 从 {@code edu_goods} 表同步填充，避免后续物资档案更名导致历史领退台账失真。</p>
     */
    private String goodsName;

    /**
     * 物资规格型号（业务发生时的冗余快照）
     * <p>对应数据库字段：{@code edu_material_record_item.spec}（VARCHAR(100)，可为空）</p>
     * <p>取值说明：由服务端从 {@code StockGoods.spec} 自动补全，用于领退单详情展示与报表核对。</p>
     */
    private String spec;

    /**
     * 物资计量单位（业务发生时的冗余快照）
     * <p>对应数据库字段：{@code edu_material_record_item.unit}（VARCHAR(20)，可为空）</p>
     * <p>取值说明：由服务端从 {@code StockGoods.unit} 自动补全（如：本、支、套、件等）。</p>
     */
    private String unit;

    /**
     * 本次领用或退还数量
     * <p>对应数据库字段：{@code edu_material_record_item.quantity}（BIGINT，非空，默认值 1）</p>
     * <p>取值约束：业务层强制校验必须为正整数（{@code > 0}）；用于校验库存余量、扣减/累加库存及汇总主单 {@code totalQuantity}。</p>
     */
    private Integer quantity;

    /**
     * 物品状态
     * <p>对应数据库字段：{@code edu_material_record_item.item_status}（VARCHAR(20)，默认 {@code '完好'}）</p>
     * <p>字典/枚举业务值说明：
     * <ul>
     *   <li>发放场景：{@code EduMaterialRecordServiceImpl.grantMaterial} 强制写为 {@code "已领用"}。</li>
     *   <li>回收场景：常见状态为 {@code "完好"}、{@code "可再用"}、{@code "轻微磨损"}、{@code "损坏报损"}；
     *       当值为空（{@code null}/空串）、{@code "完好"} 或 {@code "可再用"} 时，回收会自动累加库存回仓，撤销回收单时同步扣回库存；
     *       其余状态（如 {@code "轻微磨损"}、{@code "损坏报损"}）仅登记台账不回仓。</li>
     * </ul>
     * </p>
     */
    private String itemStatus;

    /**
     * 明细行备注
     * <p>对应数据库字段：{@code edu_material_record_item.remark}（VARCHAR(255)，可为空）</p>
     * <p>取值说明：记录单行物资的补充说明（如磨损/损坏情况描述、特殊领用备注等）。</p>
     */
    private String remark;

    /**
     * 明细记录创建时间
     * <p>对应数据库字段：{@code edu_material_record_item.create_time}（DATETIME，默认 {@code CURRENT_TIMESTAMP()}）</p>
     * <p>取值说明：批量插入 SQL 中直接使用数据库 {@code now()} 函数写入，不依赖调用方传入值。</p>
     */
    private Date createTime;

    /**
     * 当前可用库存（非 {@code edu_material_record_item} 表持久化字段，仅作查询展示辅助字段）
     * <p>对应查询结果列：{@code coalesce(g.stock_num, 0) as stock_num}（来源于左联 {@code edu_goods.stock_num}）</p>
     * <p>取值说明：仅在 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 查询详情时填充，若关联物资不存在或库存为空则默认为 {@code 0L}；写入操作忽略此字段。</p>
     */
    private Long stockNum; // 辅助展示字段，不对应明细表物理列，仅通过关联查询实时回填当前库存

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public Long getRecordId() {
        return recordId;
    }

    public void setRecordId(Long recordId) {
        this.recordId = recordId;
    }

    public Long getGoodsId() {
        return goodsId;
    }

    public void setGoodsId(Long goodsId) {
        this.goodsId = goodsId;
    }

    public String getGoodsName() {
        return goodsName;
    }

    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    public String getSpec() {
        return spec;
    }

    public void setSpec(String spec) {
        this.spec = spec;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public String getItemStatus() {
        return itemStatus;
    }

    public void setItemStatus(String itemStatus) {
        this.itemStatus = itemStatus;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Long getStockNum() {
        return stockNum;
    }

    public void setStockNum(Long stockNum) {
        this.stockNum = stockNum;
    }
}
