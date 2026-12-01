package com.doupi.stock.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 库存盘点单明细实体类（对应数据库主表 {@code edu_stock_check_item}，并聚合关联表 {@code edu_goods} 展示字段）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据实体与传输模型层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>映射数据库盘点明细表 {@code edu_stock_check_item} 的核心数量与关联字段（{@code itemId}、{@code checkId}、{@code goodsId}、{@code bookNum}、{@code realNum}、{@code diffNum}），并复用 {@link BaseEntity} 中的 {@code createBy}、{@code createTime} 审计字段入库。</li>
 *   <li>携带联表展示属性（{@code goodsName}、{@code spec}、{@code unit}、{@code category}），用于盘点预载清单（{@code prepare-items}）、详情明细渲染以及明细数据导出。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@code Serializable} 序列化支持及 {@code createBy}/{@code createTime} 等基础审计字段。</li>
 *   <li>{@link Excel}（{@code com.doupi.common.annotation.Excel}）：配合 {@code ExcelUtil} 声明盘点明细导出列名称。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>新建盘点单前置预载：由 {@code StockCheckServiceImpl.prepareCheckItems} 基于 {@code edu_goods} 当前库存生成账面快照集合返回前端。</li>
 *   <li>盘点单提交与审核：提交时承载每件物品的实盘数量并由服务端重算盈亏差异 {@code diffNum = realNum - bookNum}；审核通过时以明细的 {@code realNum} 强制覆盖 {@code edu_goods.stock_num}。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@link StockCheck}（通过 {@code itemList} 一对多聚合）</li>
 *       <li>{@code com.doupi.web.controller.stock.StockCheckController}（{@code prepareItems} 接口直接返回 {@code List<StockCheckItem>}，{@code getInfo}/{@code add} 经 {@link StockCheck} 间接传输）</li>
 *       <li>{@code com.doupi.stock.service.IStockCheckService} 及实现类 {@code com.doupi.stock.service.impl.StockCheckServiceImpl}</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>持久化映射接口 {@code com.doupi.stock.mapper.StockCheckItemMapper} 及其 XML {@code StockCheckItemMapper.xml}（写入表 {@code edu_stock_check_item}，查询时左连接 {@code edu_goods}）</li>
 *     </ol>
 *   </li>
 * </ul>
 */
public class StockCheckItem extends BaseEntity
{
    /** Java 序列化版本标识（确保序列化/反序列化版本一致） */
    private static final long serialVersionUID = 1L;

    /** 盘点明细主键 ID（对应表字段：edu_stock_check_item.item_id，自增主键） */
    private Long itemId;

    /** 所属盘点单主表 ID（对应表字段：edu_stock_check_item.check_id，外键关联 edu_stock_check.check_id） */
    private Long checkId;

    /** 盘点物品 ID（对应表字段：edu_stock_check_item.goods_id，外键关联 edu_goods.goods_id） */
    private Long goodsId;

    /** 账面库存数量（对应表字段：edu_stock_check_item.book_num；预载快照时取 edu_goods.stock_num，null 兜底为 0） */
    @Excel(name = "账面库存")
    private Long bookNum;

    /** 实盘数量（对应表字段：edu_stock_check_item.real_num；预载默认等于账面数，审核生效后将覆盖 edu_goods.stock_num） */
    @Excel(name = "实盘数量")
    private Long realNum;

    /** 差异数量（对应表字段：edu_stock_check_item.diff_num；新增落库时由服务端按 realNum - bookNum 重算：正为盘盈，负为盘亏） */
    @Excel(name = "差异数量")
    private Long diffNum;

    /** 物品名称（非 edu_stock_check_item 本表字段，查询时左连接 edu_goods.goods_name 或预载时从 StockGoods 拷贝） */
    @Excel(name = "物品名称")
    private String goodsName;

    /** 物品规格型号（非 edu_stock_check_item 本表字段，查询时左连接 edu_goods.spec 或预载时从 StockGoods 拷贝） */
    @Excel(name = "规格")
    private String spec;

    /** 计量单位（非 edu_stock_check_item 本表字段，查询时左连接 edu_goods.unit 或预载时从 StockGoods 拷贝） */
    @Excel(name = "单位")
    private String unit;

    /** 物品分类编码（非 edu_stock_check_item 本表字段，联表带出 edu_goods.category；字典值：1-教师办公用品，2-学生教材，3-文印耗材） */
    private String category;

    /**
     * 获取盘点明细主键 ID
     * <p>
     * 业务逻辑：直接读取明细行主键 {@code itemId}；POJO 属性访问方法不涉及事务（无 {@code @Transactional}）、权限校验与参数校验。
     * <p>
     * 边界说明：内存预载（{@code prepareCheckItems}）或前端提交新增前本字段为 {@code null}，仅在持久化查询后具有自增 ID。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 序列化（详情接口返回明细行主键）及前端表格 {@code rowKey} 渲染。</li>
     *   <li>内部依赖：无（直接读取 {@code itemId}）。</li>
     *   <li>下游交互：对应表字段 {@code edu_stock_check_item.item_id}。</li>
     *   <li>返回流向：随 {@link StockCheck} 详情对象返回调用方前端展示。</li>
     * </ul>
     *
     * @return 盘点明细主键 ID（预载或未落库时为 {@code null}）
     */
    public Long getItemId() {
        return itemId;
    }

    /**
     * 设置盘点明细主键 ID
     * <p>
     * 业务逻辑：赋值明细行主键 {@code itemId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许传入 {@code null}；批量插入（{@code batchInsertCheckItems}）由数据库自增生成，不依赖传入值。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockCheckItemMapper.xml}（{@code StockCheckItemResult} 结果映射）及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作。</li>
     *   <li>返回流向：无返回值（{@code void}），更新当前实例 {@code itemId}。</li>
     * </ul>
     *
     * @param itemId 盘点明细主键 ID（对应 {@code edu_stock_check_item.item_id}）
     */
    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    /**
     * 获取所属盘点单主键 ID
     * <p>
     * 业务逻辑：读取关联盘点主表 ID {@code checkId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：在 {@code batchInsertCheckItems} 中作为必填外键写入明细表。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckItemMapper.xml}（{@code batchInsertCheckItems} 取值 {@code #{item.checkId}}）及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：写入表字段 {@code edu_stock_check_item.check_id}。</li>
     *   <li>返回流向：用于数据库外键绑定及前端详情归属标识。</li>
     * </ul>
     *
     * @return 所属盘点单 ID（未绑定主单前可能为 {@code null}）
     */
    public Long getCheckId() {
        return checkId;
    }

    /**
     * 设置所属盘点单主键 ID
     * <p>
     * 业务逻辑：赋值外键 {@code checkId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：在 {@code StockCheckServiceImpl.insertEduStockCheck} 插入主表获取自增 {@code checkId} 后，遍历所有明细调用本方法统一绑定主单 ID。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckItemMapper.batchInsertCheckItems} 落库。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code checkId}。</li>
     * </ul>
     *
     * @param checkId 所属盘点单主表 ID（对应 {@code edu_stock_check.check_id}）
     */
    public void setCheckId(Long checkId) {
        this.checkId = checkId;
    }

    /**
     * 获取物品档案 ID
     * <p>
     * 业务逻辑：读取盘点明细关联的物资主键 {@code goodsId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增明细及盘点审核时必须存在有效 {@code goodsId}，审核逻辑依据该值定位 {@code edu_goods} 记录更新库存。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.auditEduStockCheck}（传参给 {@code stockGoodsMapper.updateStockNum}）、{@code StockCheckItemMapper.xml}（批量插入与联表）及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_check_item.goods_id}，并用于定位更新 {@code edu_goods.goods_id}。</li>
     *   <li>返回流向：驱动库存校准目标物品定位，并用于联查物品名称/规格等属性。</li>
     * </ul>
     *
     * @return 物品档案主键 ID
     */
    public Long getGoodsId() {
        return goodsId;
    }

    /**
     * 设置物品档案 ID
     * <p>
     * 业务逻辑：赋值明细关联的物品主键 {@code goodsId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：预载明细时从 {@code StockGoods.getGoodsId()} 拷贝赋值。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckItemMapper.batchInsertCheckItems} 写入表 {@code edu_stock_check_item}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code goodsId}。</li>
     * </ul>
     *
     * @param goodsId 物品档案主键 ID（对应 {@code edu_goods.goods_id}）
     */
    public void setGoodsId(Long goodsId) {
        this.goodsId = goodsId;
    }

    /**
     * 获取账面库存数量
     * <p>
     * 业务逻辑：读取盘点时点记录的账面库存快照 {@code bookNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：{@code StockCheckServiceImpl.insertEduStockCheck} 计算差异时若本字段为 {@code null} 会按 {@code 0L} 兜底处理。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}（计算 {@code diffNum = realNum - bookNum}）、{@code StockCheckItemMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_stock_check_item.book_num}。</li>
     *   <li>返回流向：用于服务端盈亏差异计算以及前端/Excel 展示账面参考数量。</li>
     * </ul>
     *
     * @return 账面库存数量（可能为 {@code null}，计算时按 {@code 0L} 处理）
     */
    public Long getBookNum() {
        return bookNum;
    }

    /**
     * 设置账面库存数量
     * <p>
     * 业务逻辑：赋值账面库存快照 {@code bookNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：预载清单时若 {@code StockGoods.getStockNum()} 为 {@code null}，Service 层统一兜底设为 {@code 0L}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckItemMapper.batchInsertCheckItems} 写入 {@code edu_stock_check_item.book_num}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code bookNum}。</li>
     * </ul>
     *
     * @param bookNum 账面库存数量（非负长整型）
     */
    public void setBookNum(Long bookNum) {
        this.bookNum = bookNum;
    }

    /**
     * 获取实盘数量
     * <p>
     * 业务逻辑：读取盘点人员实际清点录入的数量 {@code realNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增计算差异与审核覆盖库存时若本字段为 {@code null}，Service 层均按 {@code 0L} 兜底。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}（计算差异）、{@code StockCheckServiceImpl.auditEduStockCheck}（传参给 {@code stockGoodsMapper.updateStockNum}）、{@code StockCheckItemMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_check_item.real_num}，并在审核时同步更新至 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：决定盘点差异值及审核通过后的最终实物库存值。</li>
     * </ul>
     *
     * @return 实盘数量（可能为 {@code null}，业务计算兜底为 {@code 0L}）
     */
    public Long getRealNum() {
        return realNum;
    }

    /**
     * 设置实盘数量
     * <p>
     * 业务逻辑：赋值实盘数量 {@code realNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：预载清单阶段默认设为与 {@code bookNum} 相等，后续由盘点页面用户按实际清点值修改提交。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、Jackson 反序列化（新增提交）及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckItemMapper.batchInsertCheckItems} 写入 {@code edu_stock_check_item.real_num}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code realNum}。</li>
     * </ul>
     *
     * @param realNum 实盘清点数量
     */
    public void setRealNum(Long realNum) {
        this.realNum = realNum;
    }

    /**
     * 获取盘点差异数量
     * <p>
     * 业务逻辑：读取实盘与账面的差额 {@code diffNum}（{@code realNum - bookNum}）；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：正数代表盘盈，负数代表盘亏，{@code 0} 代表账实相符。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckItemMapper.xml}（{@code batchInsertCheckItems} 写入）、{@code ExcelUtil} 导出及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_stock_check_item.diff_num}。</li>
     *   <li>返回流向：返回给管理后台详情表与导出表格展示盈亏状态与数量。</li>
     * </ul>
     *
     * @return 差异数量（正数盘盈、负数盘亏、0 无差异，未计算时可能为 {@code null}）
     */
    public Long getDiffNum() {
        return diffNum;
    }

    /**
     * 设置盘点差异数量
     * <p>
     * 业务逻辑：赋值盘点差异数量 {@code diffNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增盘点单时，服务端 {@code StockCheckServiceImpl.insertEduStockCheck} 会无条件重新按 {@code real - book} 覆盖计算，防止前端传入篡改差异值。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}（初始化为 {@code 0L}）、{@code StockCheckServiceImpl.insertEduStockCheck}（按 {@code real - book} 重算）及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckItemMapper.batchInsertCheckItems} 写入 {@code edu_stock_check_item.diff_num}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code diffNum}。</li>
     * </ul>
     *
     * @param diffNum 差异数量（{@code realNum - bookNum}）
     */
    public void setDiffNum(Long diffNum) {
        this.diffNum = diffNum;
    }

    /**
     * 获取物品名称
     * <p>
     * 业务逻辑：读取冗余展示字段物品名称 {@code goodsName}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非 {@code edu_stock_check_item} 表字段，仅在联表查询或预载组装时有值，若关联物资被物理移除可能为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code ExcelUtil} 导出及 Jackson 序列化（预载接口与详情接口返回给前端）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：值源自 {@code edu_goods.goods_name}。</li>
     *   <li>返回流向：流向前端盘点明细表格与 Excel 导出文件的“物品名称”列。</li>
     * </ul>
     *
     * @return 物品名称（未联表赋值时为 {@code null}）
     */
    public String getGoodsName() {
        return goodsName;
    }

    /**
     * 设置物品名称
     * <p>
     * 业务逻辑：赋值联表或预载带出的物品名称 {@code goodsName}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：仅用于前端展示与导出，不写入 {@code edu_stock_check_item} 表。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、MyBatis {@code StockCheckItemResult} 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库写入。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code goodsName}。</li>
     * </ul>
     *
     * @param goodsName 物品名称
     */
    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    /**
     * 获取物品规格型号
     * <p>
     * 业务逻辑：读取冗余展示字段物品规格 {@code spec}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非明细表物理字段，来源为 {@code edu_goods.spec}，部分无规格物资可能为 {@code null} 或空串。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code ExcelUtil} 导出及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：值源自 {@code edu_goods.spec}。</li>
     *   <li>返回流向：流向前端盘点明细列表与 Excel “规格”列展示。</li>
     * </ul>
     *
     * @return 物品规格型号（无规格或未赋值时为 {@code null}）
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 设置物品规格型号
     * <p>
     * 业务逻辑：赋值物品规格展示字段 {@code spec}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：仅作视图展示用途，不参与 {@code edu_stock_check_item} 持久化。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、MyBatis {@code StockCheckItemResult} 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库写入。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code spec}。</li>
     * </ul>
     *
     * @param spec 物品规格型号
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 获取计量单位
     * <p>
     * 业务逻辑：读取冗余展示字段计量单位 {@code unit}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非明细表物理字段，来源为 {@code edu_goods.unit}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code ExcelUtil} 导出及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：值源自 {@code edu_goods.unit}。</li>
     *   <li>返回流向：流向前端盘点录入/详情界面与 Excel “单位”列展示。</li>
     * </ul>
     *
     * @return 计量单位（如“包”、“本”、“支”，未赋值时为 {@code null}）
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置计量单位
     * <p>
     * 业务逻辑：赋值计量单位展示字段 {@code unit}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：仅作视图展示用途，不持久化至 {@code edu_stock_check_item}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、MyBatis {@code StockCheckItemResult} 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库写入。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code unit}。</li>
     * </ul>
     *
     * @param unit 计量单位
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取物品分类编码
     * <p>
     * 业务逻辑：读取冗余展示字段物品分类编码 {@code category}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非明细表物理字段，来源为 {@code edu_goods.category}，未联表或物品缺失时可能为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 序列化（返回预载清单与盘点详情明细行分类标识）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：值源自 {@code edu_goods.category}。</li>
     *   <li>返回流向：流向前端明细行渲染物品所属分类标签。</li>
     * </ul>
     *
     * @return 物品分类编码（{@code "1"}=教师办公用品，{@code "2"}=学生教材，{@code "3"}=文印耗材，未赋值时为 {@code null}）
     */
    public String getCategory() {
        return category;
    }

    /**
     * 设置物品分类编码
     * <p>
     * 业务逻辑：赋值物品分类展示字段 {@code category}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：仅作视图展示用途，不持久化至 {@code edu_stock_check_item}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、MyBatis {@code StockCheckItemResult} 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库写入。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code category}。</li>
     * </ul>
     *
     * @param category 物品分类编码
     */
    public void setCategory(String category) {
        this.category = category;
    }
}
