package com.doupi.stock.domain;

import java.math.BigDecimal;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 校园物资入库单明细实体类（对应数据库子表 {@code edu_stock_in_item} 及物品主数据联表展示字段）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（领域模型与数据持久化映射对象，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>作为入库单主表 {@link StockIn} 的子表明细模型，承担 MyBatis 持久化映射（映射 {@code edu_stock_in_item} 表核心明细字段）、REST 请求/响应载体（作为 {@code StockIn.itemList} 元素或独立明细接口参数）以及 Excel 导出数据结构（通过 {@link Excel} 注解声明导出列）。</li>
 *   <li>继承 {@link BaseEntity}，复用基础序列化能力与 {@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}、{@code remark} 等公共属性。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>{@link BaseEntity}（{@code doupi-common}）：提供序列化基类及公共审计字段。</li>
 *   <li>{@link Excel}（{@code com.doupi.common.annotation.Excel}）：标注需导出至 Excel 的明细列名称。</li>
 *   <li>{@link ToStringBuilder} / {@link ToStringStyle}（Apache Commons Lang3）：提供多行格式化调试字符串输出。</li>
 *   <li>{@link BigDecimal}（JDK 标准库）：精确承载单价与小计金额，避免浮点精度误差。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>适用于入库单新增时接收前端提交的物品清单并批量落库、入库单详情查询时展示各物品名称/规格/单位/当前库存及金额小计、入库单作废时逐项校对并回退物品库存，以及独立的入库明细查询与导出管理。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.stock.domain.StockIn}（通过 {@code itemList} 聚合持有多条入库明细）。</li>
 *       <li>{@code com.doupi.web.controller.stock.StockInItemController}（暴露 {@code /stock/inItem/**} 与 {@code /edu/inItem/**} 接口提供明细独立分页查询、导出、详情与增删改）。</li>
 *       <li>{@code com.doupi.stock.service.IStockInItemService} 及其实现类 {@code StockInItemServiceImpl}。</li>
 *       <li>{@code com.doupi.stock.service.impl.StockInServiceImpl}（在新增入库时校验明细数量与物品、计算 {@code amount}、绑定 {@code inId}、批量入库并累加库存；在查询详情与作废单据时读取明细并校验库存回退）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@code com.doupi.stock.mapper.StockInItemMapper} 及映射文件 {@code StockInItemMapper.xml}（将本实体持久化至 {@code edu_stock_in_item}，并在查询时左连接 {@code edu_goods} 填充 {@code goodsName}、{@code spec}、{@code unit} 与 {@code stockNum}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class StockInItem extends BaseEntity
{
    // 显式固定序列化版本号，确保跨版本或缓存反序列化兼容 BaseEntity
    private static final long serialVersionUID = 1L;

    /** 入库明细主键ID（对应数据库表 {@code edu_stock_in_item.item_id}，自增主键） */
    private Long itemId;

    /** 所属入库单ID（对应数据库表 {@code edu_stock_in_item.in_id}，关联 {@code edu_stock_in.in_id}，建有普通索引 {@code idx_in_id}） */
    @Excel(name = "入库单ID")
    private Long inId;

    /** 物品ID（对应数据库表 {@code edu_stock_in_item.goods_id}，关联 {@code edu_goods.goods_id}；新增入库时业务校验必填） */
    @Excel(name = "物品ID")
    private Long goodsId;

    /** 入库数量（对应数据库表 {@code edu_stock_in_item.quantity}；新增入库单时业务强制校验必须大于 0） */
    @Excel(name = "数量")
    private Long quantity;

    /** 入库单价（对应数据库表 {@code edu_stock_in_item.price}，类型 {@code DECIMAL(10, 2)}，默认值 {@code 0.00}；使用 BigDecimal 防止精度丢失） */
    @Excel(name = "单价")
    private BigDecimal price;

    /** 明细小计金额（对应数据库表 {@code edu_stock_in_item.amount}，类型 {@code DECIMAL(10, 2)}，默认值 {@code 0.00}；新增入库时由服务端按 {@code price * quantity} 计算，单价为空时置为 0） */
    @Excel(name = "小计")
    private BigDecimal amount;

    /** 物品名称（非 {@code edu_stock_in_item} 表物理字段；查询时通过 {@code LEFT JOIN edu_goods g ON i.goods_id = g.goods_id} 取 {@code g.goods_name} 展示） */
    @Excel(name = "物品名称")
    private String goodsName;

    /** 物品规格型号（非 {@code edu_stock_in_item} 表物理字段；查询时左连接 {@code edu_goods} 取 {@code g.spec} 展示） */
    @Excel(name = "规格")
    private String spec;

    /** 物品计量单位（非 {@code edu_stock_in_item} 表物理字段；当前 {@code StockInItemMapper.xml} 通过左连接 {@code edu_goods} 取 {@code g.unit} 展示） */
    @Excel(name = "单位")
    private String unit;

    /** 物品当前即时库存数量（非 {@code edu_stock_in_item} 表物理字段；查询时左连接 {@code edu_goods} 取 {@code g.stock_num} 展示） */
    private Long stockNum;

    /**
     * 获取物品名称（联表展示字段）
     * <p>
     * 核心业务逻辑：返回当前入库明细关联物品的名称字符串。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未通过联表查询赋值或关联物品记录不存在时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo}、{@code StockInItemController.list}/{@code export}/{@code getInfo}（Jackson JSON 序列化与 {@code ExcelUtil} 导出读取）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，其值源自 {@code StockInItemMapper.xml} 左连接 {@code edu_goods.goods_name}。</li>
     *   <li>返回流向：返回至前端明细表格展示及 Excel 导出列“物品名称”。</li>
     * </ul>
     *
     * @return 物品名称，未联表或物品不存在时可能为 {@code null}
     */
    public String getGoodsName() {
        return goodsName;
    }

    /**
     * 设置物品名称（联表展示字段）
     * <p>
     * 核心业务逻辑：将联表查出的物品名称写入实体属性。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInItemResult} 结果集映射（在 {@code StockInItemMapper.xml} 中通过 {@code LEFT JOIN edu_goods} 填充）或 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅内存赋值，不写入 {@code edu_stock_in_item} 表。</li>
     *   <li>返回流向：无返回值，供后续 {@link #getGoodsName()} 读取展示。</li>
     * </ul>
     *
     * @param goodsName 物品名称字符串
     */
    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    /**
     * 获取物品规格（联表展示字段）
     * <p>
     * 核心业务逻辑：返回关联物品的规格型号描述。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；物品未配置规格或未联表查询时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo}、{@code StockInItemController.list}/{@code export}/{@code getInfo} 序列化与导出。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，其值源自 {@code edu_goods.spec}。</li>
     *   <li>返回流向：返回至前端入库明细展示及 Excel 导出列“规格”。</li>
     * </ul>
     *
     * @return 物品规格字符串，未配置或未联表时可能为 {@code null}
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 设置物品规格（联表展示字段）
     * <p>
     * 核心业务逻辑：将联表查询所得的物品规格写入实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInItemResult} 结果集映射或 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅内存赋值，不直接写入数据库。</li>
     *   <li>返回流向：无返回值，供 {@link #getSpec()} 读取。</li>
     * </ul>
     *
     * @param spec 物品规格型号字符串
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 获取物品单位（联表展示字段）
     * <p>
     * 核心业务逻辑：返回关联物品的计量单位（如“包”“箱”“支”）。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未联表查询时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo}、{@code StockInItemController.list}/{@code export}/{@code getInfo} 序列化与导出。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，其值源自 {@code StockInItemMapper.xml} 左连接 {@code edu_goods.unit}。</li>
     *   <li>返回流向：返回至前端明细列表及 Excel 导出列“单位”。</li>
     * </ul>
     *
     * @return 物品计量单位字符串，未联表时可能为 {@code null}
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置物品单位（联表展示字段）
     * <p>
     * 核心业务逻辑：将联表查出的物品计量单位写入当前实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInItemResult} 结果集映射或 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅内存赋值，当前 {@code StockInItemMapper.xml} 插入/更新语句不读写此字段。</li>
     *   <li>返回流向：无返回值，供 {@link #getUnit()} 读取。</li>
     * </ul>
     *
     * @param unit 物品计量单位字符串
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取物品当前库存数量（联表展示字段）
     * <p>
     * 核心业务逻辑：返回关联物品在物品主表中的最新实时库存量。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未联表查询或物品不存在时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo}、{@code StockInItemController.list}/{@code getInfo} 的 JSON 序列化响应。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，其值源自 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：输出至前端展示该入库物品当前的实时库存水平。</li>
     * </ul>
     *
     * @return 物品当前库存数量，未联表或物品不存在时可能为 {@code null}
     */
    public Long getStockNum() {
        return stockNum;
    }

    /**
     * 设置物品当前库存数量（联表展示字段）
     * <p>
     * 核心业务逻辑：将联表查出的物品即时库存量写入当前实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInItemResult} 结果集映射（源自 {@code g.stock_num}）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅内存展示字段，不对应 {@code edu_stock_in_item} 表列。</li>
     *   <li>返回流向：无返回值，供 {@link #getStockNum()} 读取。</li>
     * </ul>
     *
     * @param stockNum 物品当前库存数量
     */
    public void setStockNum(Long stockNum) {
        this.stockNum = stockNum;
    }

    /**
     * 设置入库明细主键ID
     * <p>
     * 核心业务逻辑：将入库单明细主键 ID 写入实体属性（单条插入时由 MyBatis {@code useGeneratedKeys="true"} 自动回填）。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增前通常为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInItemMapper.insertEduStockInItem} 主键回填、{@code StockInItemResult} 映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.item_id} 主键列。</li>
     *   <li>返回流向：无返回值，供修改条件或前端标识明细行唯一键使用。</li>
     * </ul>
     *
     * @param itemId 入库明细主键 ID
     */
    public void setItemId(Long itemId) 
    {
        this.itemId = itemId;
    }

    /**
     * 获取入库明细主键ID
     * <p>
     * 核心业务逻辑：返回当前入库明细行的主键唯一标识。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未持久化前可能为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemMapper.updateEduStockInItem}（作为 {@code WHERE item_id = #{itemId}} 更新定位条件）、{@code StockInController.getInfo} / {@code StockInItemController} 序列化响应、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.item_id}。</li>
     *   <li>返回流向：流向数据库更新定位条件及前端行主键标识。</li>
     * </ul>
     *
     * @return 入库明细主键 ID，未入库前可能为 {@code null}
     */
    public Long getItemId() 
    {
        return itemId;
    }

    /**
     * 设置所属入库单ID
     * <p>
     * 核心业务逻辑：将所属入库单主表的主键 {@code in_id} 关联写入当前明细实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；在 {@code StockInServiceImpl.insertEduStockIn} 中先插入主表获取自增 {@code inId} 后再统一调用本方法绑定。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（遍历 {@code itemList} 绑定 {@code stockIn.getInId()}）、MyBatis {@code StockInItemResult} 映射、Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.in_id} 外键列。</li>
     *   <li>返回流向：无返回值，随后随批量插入 SQL 写入数据库建立主从关联。</li>
     * </ul>
     *
     * @param inId 所属入库单主键 ID
     */
    public void setInId(Long inId) 
    {
        this.inId = inId;
    }

    /**
     * 获取所属入库单ID
     * <p>
     * 核心业务逻辑：返回当前明细归属的入库单主表 ID。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；在新增主单尚未落库前可能为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInItemMapper.xml}（{@code selectEduStockInItemList} 按 {@code in_id} 筛选以及 {@code batchInsertStockInItems}/{@code insertEduStockInItem}/{@code updateEduStockInItem} 读取参数）、{@code StockInItemController} 导出/响应、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.in_id}。</li>
     *   <li>返回流向：流向 SQL 查询与持久化参数、Excel 导出列及前端明细关联展示。</li>
     * </ul>
     *
     * @return 所属入库单主键 ID，未绑定时可能为 {@code null}
     */
    public Long getInId() 
    {
        return inId;
    }

    /**
     * 设置物品ID
     * <p>
     * 核心业务逻辑：将入库物品的主键 {@code goods_id} 写入明细实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增入库时若传入 {@code null}，将在 {@code StockInServiceImpl.insertEduStockIn} 中触发“入库明细中必须选择物品！”业务异常。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化、MyBatis {@code StockInItemResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.goods_id} 列。</li>
     *   <li>返回流向：无返回值，供后续校验、增减库存与持久化读取。</li>
     * </ul>
     *
     * @param goodsId 物品主键 ID（关联 {@code edu_goods.goods_id}）
     */
    public void setGoodsId(Long goodsId) 
    {
        this.goodsId = goodsId;
    }

    /**
     * 获取物品ID
     * <p>
     * 核心业务逻辑：返回当前明细关联的物品主键 ID。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未选择物品时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（校验非空并调用 {@code stockGoodsMapper.addStock(item.getGoodsId(), ...)}）、{@code StockInServiceImpl.cancelEduStockIn}（查询 {@code edu_goods} 并调用 {@code stockGoodsMapper.deductStock} 回退库存）、{@code StockInItemMapper.xml} 增改查参数绑定、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.goods_id}，并作为定位 {@code edu_goods} 库存更新的目标主键。</li>
     *   <li>返回流向：流向物品库存加减操作、数据库持久化及前端/Excel 展示。</li>
     * </ul>
     *
     * @return 物品主键 ID，未设置时可能为 {@code null}
     */
    public Long getGoodsId() 
    {
        return goodsId;
    }

    /**
     * 设置入库数量
     * <p>
     * 核心业务逻辑：将本次入库的物品数量写入明细实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；业务合法性（必须为正整数 {@code > 0}）由 {@code StockInServiceImpl.insertEduStockIn} 统一校验。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化、MyBatis {@code StockInItemResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.quantity} 列（{@code BIGINT} 非空）。</li>
     *   <li>返回流向：无返回值，供小计计算、库存累加与持久化读取。</li>
     * </ul>
     *
     * @param quantity 入库数量（业务要求大于 0 的正整数）
     */
    public void setQuantity(Long quantity) 
    {
        this.quantity = quantity;
    }

    /**
     * 获取入库数量
     * <p>
     * 核心业务逻辑：返回当前入库明细行的物品数量。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（校验 {@code > 0}、计算 {@code amount} 及调用 {@code addStock} 累加库存）、{@code StockInServiceImpl.cancelEduStockIn}（校验当前库存是否足够回退并调用 {@code deductStock}）、{@code StockInItemMapper.xml} 参数绑定、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.quantity}，并直接决定 {@code edu_goods.stock_num} 的增减幅度。</li>
     *   <li>返回流向：流向金额计算、库存原子增减、数据库存储与前端/Excel 展示。</li>
     * </ul>
     *
     * @return 入库数量，未赋值时可能为 {@code null}
     */
    public Long getQuantity() 
    {
        return quantity;
    }

    /**
     * 设置入库单价
     * <p>
     * 核心业务逻辑：将入库物品单价写入明细实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许为 {@code null}（非采购或无价入库场景下，服务端计算小计时自动按 {@code BigDecimal.ZERO} 处理）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化、MyBatis {@code StockInItemResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.price} 列（{@code DECIMAL(10, 2)}）。</li>
     *   <li>返回流向：无返回值，供小计金额计算与落库读取。</li>
     * </ul>
     *
     * @param price 入库单价（元，精度两位小数）
     */
    public void setPrice(BigDecimal price) 
    {
        this.price = price;
    }

    /**
     * 获取入库单价
     * <p>
     * 核心业务逻辑：返回当前入库明细的物品单价。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未填写单价时可能返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（读取后与 {@code quantity} 相乘计算行小计 {@code amount}）、{@code StockInItemMapper.xml} 参数绑定、{@code StockInController.getInfo}/{@code StockInItemController} 序列化与导出、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.price}。</li>
     *   <li>返回流向：流向明细金额计算、数据库读写及前端/Excel 单价展示。</li>
     * </ul>
     *
     * @return 入库单价（元），未填写时可能为 {@code null}
     */
    public BigDecimal getPrice() 
    {
        return price;
    }

    /**
     * 设置明细小计金额
     * <p>
     * 核心业务逻辑：写入当前明细行的小计金额。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增入库时由服务端按 {@code price * quantity} 重算覆盖（单价为空则置 {@code BigDecimal.ZERO}），防止前端篡改金额。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（服务端计算后赋值）、MyBatis {@code StockInItemResult} 映射、Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.amount} 列（{@code DECIMAL(10, 2)}）。</li>
     *   <li>返回流向：无返回值，持久化后供入库单总金额汇总读取。</li>
     * </ul>
     *
     * @param amount 明细小计金额（元）
     */
    public void setAmount(BigDecimal amount) 
    {
        this.amount = amount;
    }

    /**
     * 获取明细小计金额
     * <p>
     * 核心业务逻辑：返回当前入库明细行的小计金额。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未计算或未赋值时可能为 {@code null}（汇总累加时需判空）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.selectEduStockInByInId}（遍历累加计算入库单 {@code totalAmount}）、{@code StockInItemMapper.xml} 参数绑定、{@code StockInController.getInfo}/{@code StockInItemController} 序列化与导出、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in_item.amount}。</li>
     *   <li>返回流向：流向入库单总金额汇总、数据库存储以及前端/Excel 小计列展示。</li>
     * </ul>
     *
     * @return 明细小计金额（元），未计算时可能为 {@code null}
     */
    public BigDecimal getAmount() 
    {
        return amount;
    }

    /**
     * 生成入库明细实体的多行调试字符串表示
     * <p>
     * 核心业务逻辑：借助 {@link ToStringBuilder}（{@link ToStringStyle#MULTI_LINE_STYLE}）依次拼接明细表核心持久化字段及父类 {@link BaseEntity} 审计字段，便于日志排查与问题追踪。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯对象格式化方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；空属性由 {@code ToStringBuilder} 安全处理为 {@code <null>}，且仅输出持久化基础字段，未包含 {@code goodsName}/{@code spec} 等联表扩展属性。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：日志打印、调试断点查看或审计日志参数输出。</li>
     *   <li>内部依赖：{@link ToStringBuilder}、{@link ToStringStyle#MULTI_LINE_STYLE}、本类 getter 及父类 {@link BaseEntity} 的 {@code getCreateBy}/{@code getCreateTime}/{@code getUpdateBy}/{@code getUpdateTime}。</li>
     *   <li>下游交互：无数据库或外部服务调用。</li>
     *   <li>返回流向：返回多行格式化的实体属性文本给调用方。</li>
     * </ul>
     *
     * @return 包含入库明细核心持久化字段与基础审计字段的多行格式字符串
     */
    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("itemId", getItemId())
            .append("inId", getInId())
            .append("goodsId", getGoodsId())
            .append("quantity", getQuantity())
            .append("price", getPrice())
            .append("amount", getAmount())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
