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
     * <p>对应数据库字段：{@code edu_material_record_item.quantity}（INT，非空，默认值 1）</p>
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

    /**
     * 获取领退明细主键 ID。
     * <p>
     * 核心逻辑：直接读取当前明细实体持有的 {@code itemId} 字段值。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解（纯实体属性读取方法）。<br>
     * 异常与边界：不抛出异常；明细尚未入库或未通过结果集映射赋值时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code GET /edu/material/{recordId}}（{@code EduMaterialController.getInfo}）经由 Jackson 序列化 {@code EduMaterialRecord.itemList} 时调用。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库字段 {@code edu_material_record_item.item_id}（由 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 映射）。<br>
     * - 返回流向：序列化为 JSON 字段 {@code itemId} 随 {@code AjaxResult} 返回给前端详情页。
     * </p>
     *
     * @return 明细主键 ID（{@link Long}），未持久化前可能为 {@code null}
     */
    public Long getItemId() {
        return itemId;
    }

    /**
     * 设置领退明细主键 ID。
     * <p>
     * 核心逻辑：将传入的明细主键 {@code itemId} 写入当前实体对象。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；允许传入 {@code null}（新增领退明细时由数据库自增生成，无需前端指定）。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：MyBatis 在执行 {@code GET /edu/material/{recordId}} / {@code PUT /edu/material/cancel/{recordId}}
     *   → {@code EduMaterialRecordServiceImpl.selectEduMaterialRecordById} / {@code cancelRecord}
     *   → {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 时通过 {@code EduMaterialRecordItemResult} 反射注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：映射自数据库表 {@code edu_material_record_item.item_id}。<br>
     * - 返回流向：无返回值，更新当前实体内存状态供上层读取或序列化。
     * </p>
     *
     * @param itemId 明细主键 ID（{@link Long}，非负自增主键，新增入参可为 {@code null}）
     */
    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    /**
     * 获取所属领退主记录 ID。
     * <p>
     * 核心逻辑：直接返回明细归属的主单主键 {@code recordId}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；在 Service 回填主单 ID 前可能为 {@code null}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：MyBatis 在 {@code POST /edu/material/grant} / {@code POST /edu/material/recovery}
     *   → {@code EduMaterialRecordServiceImpl.grantMaterial} / {@code returnMaterial}
     *   → {@code EduMaterialRecordItemMapper.batchInsertRecordItems} 绑定 {@code #{item.recordId}} 时读取；以及详情接口 JSON 序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：写入或读取数据库表 {@code edu_material_record_item.record_id}。<br>
     * - 返回流向：作为 SQL 绑定参数写入明细表外键列，或在详情响应中透出至前端。
     * </p>
     *
     * @return 主记录 ID（{@link Long}），关联 {@code edu_material_record.record_id}，未赋值时为 {@code null}
     */
    public Long getRecordId() {
        return recordId;
    }

    /**
     * 设置所属领退主记录 ID。
     * <p>
     * 核心逻辑：将主单主键 {@code recordId} 绑定到当前明细行。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；批量入库前必须在 Service 层回填非空主单 ID，否则数据库非空约束会报错。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl.grantMaterial}、
     *   {@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl.returnMaterial} 在主记录落库后显式调用；
     *   以及 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：最终随 {@code EduMaterialRecordItemMapper.batchInsertRecordItems} 持久化至 {@code edu_material_record_item.record_id}。<br>
     * - 返回流向：无返回值，完成明细与主单的关联绑定。
     * </p>
     *
     * @param recordId 所属领退主记录 ID（{@link Long}，对应 {@code edu_material_record.record_id}）
     */
    public void setRecordId(Long recordId) {
        this.recordId = recordId;
    }

    /**
     * 获取关联物资 ID。
     * <p>
     * 核心逻辑：直接返回当前明细行指向的库存物资主键 {@code goodsId}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解（空值校验在 Service 层触发 {@code ServiceException}）。<br>
     * 异常与边界：不抛出异常；若前端漏传则返回 {@code null}，由上游业务层拦截。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl.grantMaterial}、
     *   {@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl.returnMaterial}、
     *   {@code PUT /edu/material/cancel/{recordId}} → {@code EduMaterialRecordServiceImpl.cancelRecord}；
     *   以及 {@code EduMaterialRecordItemMapper.batchInsertRecordItems} 参数绑定与详情 JSON 序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：用于查询 {@code edu_goods}（{@code StockGoodsMapper.selectEduGoodsByGoodsId}）、
     *   增减库存（{@code deductStock}/{@code addStock}）、写入 {@code edu_material_record_item.goods_id} 与出库单明细 {@code edu_stock_out_item}。<br>
     * - 返回流向：驱动上游库存校验、库存原子更新、出库单同步及明细落库。
     * </p>
     *
     * @return 物资主键 ID（{@link Long}），关联 {@code edu_goods.goods_id}，未赋值时为 {@code null}
     */
    public Long getGoodsId() {
        return goodsId;
    }

    /**
     * 设置关联物资 ID。
     * <p>
     * 核心逻辑：将物资主键 {@code goodsId} 写入当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；发放与回收请求中必须传入存在于 {@code edu_goods} 表的有效 ID，否则 Service 层抛出 {@code ServiceException}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant}、{@code POST /edu/material/recovery} 请求体 JSON 反序列化注入；
     *   以及 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.goods_id}。<br>
     * - 返回流向：无返回值，供后续 Service 校验与持久化使用。
     * </p>
     *
     * @param goodsId 关联物资 ID（{@link Long}，对应 {@code edu_goods.goods_id}）
     */
    public void setGoodsId(Long goodsId) {
        this.goodsId = goodsId;
    }

    /**
     * 获取物资名称快照。
     * <p>
     * 核心逻辑：返回当前明细行记录的物资名称 {@code goodsName}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；在 Service 补全快照前前端未传时可能为 {@code null}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial}（构造数量/扣库存错误提示语）、
     *   {@code EduMaterialRecordItemMapper.batchInsertRecordItems}（绑定 {@code #{item.goodsName}}），
     *   以及 {@code GET /edu/material/{recordId}} 详情响应序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.goods_name}。<br>
     * - 返回流向：写入数据库历史快照、拼接异常提示信息或返回前端展示。
     * </p>
     *
     * @return 物资名称快照（{@link String}），未赋值时为 {@code null}
     */
    public String getGoodsName() {
        return goodsName;
    }

    /**
     * 设置物资名称快照。
     * <p>
     * 核心逻辑：写入当前明细行的物资名称 {@code goodsName}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；在发放/回收业务中会以数据库 {@code edu_goods.goods_name} 覆盖前端入参以防篡改。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl.grantMaterial}、
     *   {@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl.returnMaterial} 补全物资快照时调用；
     *   以及 Jackson 反序列化与 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：最终持久化至 {@code edu_material_record_item.goods_name}。<br>
     * - 返回流向：无返回值，更新实体快照字段。
     * </p>
     *
     * @param goodsName 物资名称快照（{@link String}，数据库最大长度 100）
     */
    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    /**
     * 获取物资规格型号快照。
     * <p>
     * 核心逻辑：返回当前明细行保存的规格型号 {@code spec}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；若物资档案未配置规格型号则返回 {@code null} 或空字符串。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code EduMaterialRecordItemMapper.batchInsertRecordItems} 绑定 {@code #{item.spec}}，
     *   以及 {@code GET /edu/material/{recordId}}（{@code EduMaterialController.getInfo}）响应序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.spec}。<br>
     * - 返回流向：持久化至明细表或序列化输出至前端详情界面。
     * </p>
     *
     * @return 规格型号快照（{@link String}），可为 {@code null}
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 设置物资规格型号快照。
     * <p>
     * 核心逻辑：将规格型号 {@code spec} 赋值到当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null}，写入流程由 Service 依据 {@code StockGoods.spec} 自动覆盖。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} / {@code returnMaterial} 补全物资快照；
     *   以及 Jackson 反序列化与 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.spec}。<br>
     * - 返回流向：无返回值，更新实体属性供落库或序列化。
     * </p>
     *
     * @param spec 规格型号快照（{@link String}，数据库最大长度 100，允许为 {@code null}）
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 获取物资计量单位快照。
     * <p>
     * 核心逻辑：返回当前明细行记录的计量单位 {@code unit}（如本、支、套、件）。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；若物资档案未配置单位则可能返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code EduMaterialRecordItemMapper.batchInsertRecordItems} 绑定 {@code #{item.unit}}，
     *   以及 {@code GET /edu/material/{recordId}} 详情响应序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.unit}。<br>
     * - 返回流向：写入数据库或随详情接口返回前端展示。
     * </p>
     *
     * @return 计量单位快照（{@link String}），可为 {@code null}
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置物资计量单位快照。
     * <p>
     * 核心逻辑：将计量单位 {@code unit} 写入当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null}，发放/回收流程中会从 {@code StockGoods.unit} 自动同步。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} / {@code returnMaterial} 补全物资快照；
     *   以及 Jackson 反序列化与 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.unit}。<br>
     * - 返回流向：无返回值，更新实体属性。
     * </p>
     *
     * @param unit 计量单位快照（{@link String}，数据库最大长度 20，允许为 {@code null}）
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取本次领用或退还数量。
     * <p>
     * 核心逻辑：直接返回当前明细行的变动数量 {@code quantity}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解（大于 0 的业务校验位于 Service 层）。<br>
     * 异常与边界：不抛出异常；若未赋值返回 {@code null}，在调用 {@code longValue()} 前由上游业务校验确保非空且大于 0。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl.grantMaterial}（校验余量、累加总件数、扣减库存及写入出库单明细）、
     *   {@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl.returnMaterial}（累加总件数、完好品加库存）、
     *   {@code PUT /edu/material/cancel/{recordId}} → {@code EduMaterialRecordServiceImpl.cancelRecord}（回滚库存），
     *   以及 {@code EduMaterialRecordItemMapper.batchInsertRecordItems} 与详情 JSON 序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：作用于 {@code edu_goods} 库存增减、{@code edu_material_record_item.quantity} 及 {@code edu_stock_out_item.quantity}。<br>
     * - 返回流向：决定单据总件数、实时库存变更量与出库台账数量。
     * </p>
     *
     * @return 领退数量（{@link Integer}），有效业务场景恒为正整数，未赋值时为 {@code null}
     */
    public Integer getQuantity() {
        return quantity;
    }

    /**
     * 设置本次领用或退还数量。
     * <p>
     * 核心逻辑：将数量 {@code quantity} 赋值到当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；若传入 {@code null} 或 {@code <= 0}，将在 {@code grantMaterial}/{@code returnMaterial} 中被拦截并抛出 {@code ServiceException}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant}、{@code POST /edu/material/recovery} 请求体 JSON 反序列化；
     *   以及 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.quantity}。<br>
     * - 返回流向：无返回值，供上游 Service 校验与库存运算使用。
     * </p>
     *
     * @param quantity 领退数量（{@link Integer}，业务约束为大于 0 的正整数）
     */
    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    /**
     * 获取物品状态。
     * <p>
     * 核心逻辑：返回当前明细行的物品状态描述 {@code itemStatus}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；在回收及撤销回收场景下，若返回 {@code null}、空串、{@code "完好"} 或 {@code "可再用"}，
     * 均按可回仓品处理，触发库存累加或撤销扣回；其他状态（如 {@code "轻微磨损"}、{@code "损坏报损"}）不触发库存变动。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl.returnMaterial}（判断是否自动回仓）、
     *   {@code PUT /edu/material/cancel/{recordId}} → {@code EduMaterialRecordServiceImpl.cancelRecord}（判断撤销回收是否需扣回库存）、
     *   {@code EduMaterialRecordItemMapper.batchInsertRecordItems}（绑定 {@code #{item.itemStatus}}）及详情 JSON 序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：决定是否调用 {@code StockGoodsMapper.addStock}/{@code deductStock} 操作 {@code edu_goods}，并持久化至 {@code edu_material_record_item.item_status}。<br>
     * - 返回流向：直接影响回收回仓分支判断、撤销库存回滚分支判断及前端详情展示。
     * </p>
     *
     * @return 物品状态（{@link String}），常见值：{@code "已领用"} / {@code "完好"} / {@code "可再用"} / {@code "轻微磨损"} / {@code "损坏报损"}，可为 {@code null}
     */
    public String getItemStatus() {
        return itemStatus;
    }

    /**
     * 设置物品状态。
     * <p>
     * 核心逻辑：将物品状态 {@code itemStatus} 写入当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；发放流程中 {@code grantMaterial} 会统一覆写为 {@code "已领用"}，回收流程中保留前端选择的验货状态。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl.grantMaterial} 显式设为 {@code "已领用"}；
     *   {@code POST /edu/material/recovery} 请求体反序列化注入；
     *   以及 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：最终持久化至 {@code edu_material_record_item.item_status}。<br>
     * - 返回流向：无返回值，更新实体状态字段。
     * </p>
     *
     * @param itemStatus 物品状态（{@link String}，数据库最大长度 20，默认 {@code "完好"}）
     */
    public void setItemStatus(String itemStatus) {
        this.itemStatus = itemStatus;
    }

    /**
     * 获取明细行备注。
     * <p>
     * 核心逻辑：返回当前明细行的备注文本 {@code remark}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；未填写备注时返回 {@code null}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code EduMaterialRecordItemMapper.batchInsertRecordItems} 绑定 {@code #{item.remark}}，
     *   以及 {@code GET /edu/material/{recordId}}（{@code EduMaterialController.getInfo}）响应序列化。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.remark}。<br>
     * - 返回流向：持久化至明细表或随详情接口返回前端展示。
     * </p>
     *
     * @return 明细行备注（{@link String}），可为 {@code null}
     */
    public String getRemark() {
        return remark;
    }

    /**
     * 设置明细行备注。
     * <p>
     * 核心逻辑：将备注文本 {@code remark} 赋值到当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null} 或空字符串，长度受数据库列 {@code VARCHAR(255)} 限制。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code POST /edu/material/grant}、{@code POST /edu/material/recovery} 请求体反序列化；
     *   以及 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 结果映射注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.remark}。<br>
     * - 返回流向：无返回值，更新实体备注属性。
     * </p>
     *
     * @param remark 明细行备注（{@link String}，可选，最长 255 字符）
     */
    public void setRemark(String remark) {
        this.remark = remark;
    }

    /**
     * 获取明细记录创建时间。
     * <p>
     * 核心逻辑：返回当前明细行的创建时间戳 {@code createTime}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；入库前返回 {@code null}（持久化时由 SQL {@code now()} 生成）。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code GET /edu/material/{recordId}}（{@code EduMaterialController.getInfo}）经由 Jackson 序列化详情数据时读取。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：对应数据库列 {@code edu_material_record_item.create_time}。<br>
     * - 返回流向：序列化后返回给前端展示明细生成时间。
     * </p>
     *
     * @return 明细创建时间（{@link Date}），未从数据库查询前可能为 {@code null}
     */
    public Date getCreateTime() {
        return createTime;
    }

    /**
     * 设置明细记录创建时间。
     * <p>
     * 核心逻辑：将创建时间 {@code createTime} 写入当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；允许为 {@code null}，批量插入 SQL 会忽略该值并统一采用数据库 {@code now()}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：MyBatis 执行 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 时通过 {@code EduMaterialRecordItemResult} 注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：映射自数据库列 {@code edu_material_record_item.create_time}。<br>
     * - 返回流向：无返回值，填充实体时间戳字段。
     * </p>
     *
     * @param createTime 明细创建时间（{@link Date}，可为 {@code null}）
     */
    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    /**
     * 获取关联物资的当前可用库存（辅助展示字段）。
     * <p>
     * 核心逻辑：直接返回查询时联表补齐的当前实时库存数量 {@code stockNum}。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；非联表查询构造的对象返回 {@code null}，联表查询且物资无库存记录时由 SQL {@code coalesce} 兜底为 {@code 0L}。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：{@code GET /edu/material/{recordId}}（{@code EduMaterialController.getInfo}）经由 Jackson 序列化明细列表时调用。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：非 {@code edu_material_record_item} 表字段，来源于 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 左联 {@code edu_goods.stock_num}。<br>
     * - 返回流向：随详情响应输出至前端，供教务人员核对当前实时余量。
     * </p>
     *
     * @return 当前可用库存数量（{@link Long}），未通过详情联表查询填充时为 {@code null}
     */
    public Long getStockNum() {
        return stockNum;
    }

    /**
     * 设置关联物资的当前可用库存（辅助展示字段）。
     * <p>
     * 核心逻辑：将联表查询得到的实时库存数量 {@code stockNum} 写入当前明细实体。<br>
     * 事务/权限/校验：无事务注解、无权限校验注解、无参数校验注解。<br>
     * 异常与边界：不抛出异常；仅用于查询结果映射与内存传递，持久化写入明细表时不会读取或保存该字段。
     * </p>
     * <p>
     * 【调用链路】<br>
     * - 上游调用方：MyBatis 执行 {@code GET /edu/material/{recordId}} → {@code EduMaterialRecordServiceImpl.selectEduMaterialRecordById}
     *   → {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 时通过 {@code EduMaterialRecordItemResult} 注入。<br>
     * - 内部依赖：无内部方法调用。<br>
     * - 下游交互：来源于 SQL 计算列 {@code coalesce(g.stock_num, 0) as stock_num}（关联表 {@code edu_goods}）。<br>
     * - 返回流向：无返回值，供上层序列化返回给前端展示。
     * </p>
     *
     * @param stockNum 当前可用库存数量（{@link Long}，查询结果兜底为非负整数，未查询时可为 {@code null}）
     */
    public void setStockNum(Long stockNum) {
        this.stockNum = stockNum;
    }
}
