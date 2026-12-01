package com.doupi.stock.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 出库单明细实体类（对应数据库表 {@code edu_stock_out_item}，含联表物品扩展属性）。
 *
 * <p><b>所属分层：</b>Entity/Domain/DTO/VO（仓储模块 {@code doupi-stock} 出库子表领域实体，兼作明细行查询条件、详情展示项及 Excel 导出模型）。</p>
 *
 * <p><b>核心职责与业务定位：</b></p>
 * <ul>
 *     <li>承载单张出库单（{@link StockOut}）下的具体物品领用/损耗明细行，记录物品主键与出库数量；</li>
 *     <li>在“整包扣减”场景下 {@code quantity} 对应包装单位（如本/盒/包），在“印刷用纸/文印耗材出库（{@code outType="3"} 且 {@code conversionRate > 1}）”场景下 {@code quantity} 对应基础单位（张）；</li>
 *     <li>通过 MyBatis 左联 {@code edu_goods} 补充 {@code goodsName}、{@code spec}、{@code unit}、{@code stockNum} 等展示字段，方便前端单据详情直接回显物品信息与当前库存。</li>
 * </ul>
 *
 * <p><b>依赖核心组件与第三方库：</b></p>
 * <ul>
 *     <li>{@link BaseEntity}：继承平台通用基类，复用 {@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime} 等审计字段；</li>
 *     <li>{@link Excel}：自定义 Excel 导出注解，用于 {@code StockOutItemController.export} 导出明细台账；</li>
 *     <li>{@link ToStringBuilder} / {@link ToStringStyle}（Apache Commons Lang3）：提供多行格式化对象字符串输出。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方：</b>
 *         <ul>
 *             <li>{@code com.doupi.stock.domain.StockOut}（作为主表 {@code itemList} 聚合集合的元素类型）；</li>
 *             <li>{@code com.doupi.web.controller.stock.StockOutItemController}（{@code /stock/outItem}、{@code /edu/outItem} 接口入参绑定、分页查询、详情返回与导出）；</li>
 *             <li>{@code com.doupi.stock.service.IStockOutItemService} 及其实现类 {@code StockOutItemServiceImpl}（单行明细 CRUD）；</li>
 *             <li>{@code com.doupi.stock.service.impl.StockOutServiceImpl}（新增出库单时逐行校验库存并扣减、批量落库；详情查询时装配明细并累加 {@code totalQuantity}；作废时逐行回退库存）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（教材发放同步构造出库明细）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（印刷用纸及印刷错误损耗同步构造出库明细）；</li>
 *             <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest}（单元测试构造并校验出库明细数量与物品映射）。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与数据交互：</b>
 *         <ul>
 *             <li>内部实体依赖：{@link BaseEntity}；</li>
 *             <li>持久层映射：{@code com.doupi.stock.mapper.StockOutItemMapper}（{@code StockOutItemMapper.xml}）操作子表 {@code edu_stock_out_item}，并左联 {@code edu_goods} 查询物品名称、规格、单位与当前库存。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class StockOutItem extends BaseEntity
{
    // 显式固定序列化版本号，确保明细实体在缓存或跨层传输时的序列化兼容性
    private static final long serialVersionUID = 1L;

    /**
     * 出库单明细主键 ID（自增主键）。
     * <p>对应数据库字段：{@code edu_stock_out_item.item_id}</p>
     */
    private Long itemId;

    /**
     * 所属出库单主表 ID（外键）。
     * <p>对应数据库字段：{@code edu_stock_out_item.out_id}，关联 {@code edu_stock_out.out_id}</p>
     * <p>赋值说明：通过主单据新增时，由 {@code StockOutServiceImpl.insertEduStockOut} 在主表插入获取自增 {@code outId} 后统一批量回填。</p>
     */
    @Excel(name = "出库单ID")
    private Long outId;

    /**
     * 出库物品 ID（外键）。
     * <p>对应数据库字段：{@code edu_stock_out_item.goods_id}，关联 {@code edu_goods.goods_id}</p>
     * <p>业务校验：主单据提交出库时不允许为 {@code null}，否则由 {@code StockOutServiceImpl.insertEduStockOut} 抛出 {@code ServiceException("出库明细中必须选择物品！")}。</p>
     */
    @Excel(name = "物品ID")
    private Long goodsId;

    /**
     * 出库数量。
     * <p>对应数据库字段：{@code edu_stock_out_item.quantity}</p>
     * <p>计量口径与校验：
     * <ul>
     *     <li>必须为大于 0 的正整数，否则主单据新增时抛出 {@code ServiceException("出库数量必须大于0！")}；</li>
     *     <li>普通出库按 {@code edu_goods.unit} 整包装计量；文印/印刷出库（{@code outType="3"} 且换算率 {@code > 1}）按基础单位“张”计量。</li>
     * </ul>
     * </p>
     */
    @Excel(name = "数量")
    private Long quantity;

    /**
     * 物品名称（联表查询展示字段，非 {@code edu_stock_out_item} 表字段）。
     * <p>映射来源：{@code StockOutItemMapper.xml} 左联 {@code edu_goods.goods_name}</p>
     */
    @Excel(name = "物品名称")
    private String goodsName;

    /**
     * 物品规格型号（联表查询展示字段，非 {@code edu_stock_out_item} 表字段）。
     * <p>映射来源：{@code StockOutItemMapper.xml} 左联 {@code edu_goods.spec}</p>
     */
    @Excel(name = "规格")
    private String spec;

    /**
     * 物品包装单位（联表查询展示字段，非 {@code edu_stock_out_item} 表字段）。
     * <p>映射来源：{@code StockOutItemMapper.xml} 左联 {@code edu_goods.unit}</p>
     */
    @Excel(name = "单位")
    private String unit;

    /**
     * 物品当前实时库存数量（联表查询参考字段，非 {@code edu_stock_out_item} 表字段）。
     * <p>映射来源：{@code StockOutItemMapper.xml} 左联 {@code edu_goods.stock_num}，仅作前端查看详情参考，库存扣减以数据库事务中的实时 {@code edu_goods} 记录为准。</p>
     */
    private Long stockNum;

    /**
     * 获取物品名称。
     *
     * <p><b>业务逻辑：</b>返回联表 {@code edu_goods} 查询获得的物品名称。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未联表查询或对应物品记录不存在时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemController.list/export/getInfo}、{@code StockOutController.getInfo} 序列化与导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code StockOutItemMapper.xml} 左联 {@code edu_goods.goods_name}。</li>
     *     <li>返回流向：返回前端出库明细表展示或写入 Excel 导出列。</li>
     * </ul>
     *
     * @return 物品名称，可为 {@code null}
     */
    public String getGoodsName() {
        return goodsName;
    }

    /**
     * 设置物品名称。
     *
     * <p><b>业务逻辑：</b>写入联表查询获得的物品名称展示值。</p>
     * <p><b>入参说明：</b>{@code goodsName} - 物品名称，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutItemMapper.xml} 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅写入内存字段 {@code goodsName}（不写回 {@code edu_stock_out_item}）。</li>
     *     <li>返回流向：供 {@link #getGoodsName()} 读取。</li>
     * </ul>
     *
     * @param goodsName 物品名称
     */
    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    /**
     * 获取物品规格。
     *
     * <p><b>业务逻辑：</b>返回联表 {@code edu_goods} 取得的物品规格描述。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>无规格或未联表查询时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemController.list/export/getInfo}、{@code StockOutController.getInfo}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code StockOutItemMapper.xml} 左联 {@code edu_goods.spec}。</li>
     *     <li>返回流向：返回前端出库明细视图与 Excel 导出文件。</li>
     * </ul>
     *
     * @return 物品规格，可为 {@code null}
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 设置物品规格。
     *
     * <p><b>业务逻辑：</b>写入联表查询获得的物品规格。</p>
     * <p><b>入参说明：</b>{@code spec} - 物品规格字符串，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutItemMapper.xml} 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅写入内存字段 {@code spec}。</li>
     *     <li>返回流向：供 {@link #getSpec()} 读取。</li>
     * </ul>
     *
     * @param spec 物品规格
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 获取物品单位。
     *
     * <p><b>业务逻辑：</b>返回联表 {@code edu_goods} 取得的包装计量单位。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未联表查询或物品未配置单位时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemController.list/export/getInfo}、{@code StockOutController.getInfo}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code StockOutItemMapper.xml} 左联 {@code edu_goods.unit}。</li>
     *     <li>返回流向：展示于前端出库明细单位列与导出文件。</li>
     * </ul>
     *
     * @return 物品单位，可为 {@code null}
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置物品单位。
     *
     * <p><b>业务逻辑：</b>写入联表查询获得的物品包装单位。</p>
     * <p><b>入参说明：</b>{@code unit} - 物品单位，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutItemMapper.xml} 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅写入内存字段 {@code unit}。</li>
     *     <li>返回流向：供 {@link #getUnit()} 读取。</li>
     * </ul>
     *
     * @param unit 物品单位
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取物品当前库存数量。
     *
     * <p><b>业务逻辑：</b>返回联表查询时刻对应物品的整包装库存量。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未联表查询时为 {@code null}；该值为快照参考，实际扣减以数据库原子条件为准，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemController.list/getInfo}、{@code StockOutController.getInfo} JSON 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code StockOutItemMapper.xml} 左联 {@code edu_goods.stock_num}。</li>
     *     <li>返回流向：流向前端明细视图展示当前余量。</li>
     * </ul>
     *
     * @return 物品当前库存数量，可为 {@code null}
     */
    public Long getStockNum() {
        return stockNum;
    }

    /**
     * 设置物品当前库存数量。
     *
     * <p><b>业务逻辑：</b>写入联表查询获得的物品当前库存。</p>
     * <p><b>入参说明：</b>{@code stockNum} - 当前库存数量，可为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：MyBatis {@code StockOutItemMapper.xml} 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：仅写入内存字段 {@code stockNum}。</li>
     *     <li>返回流向：供 {@link #getStockNum()} 读取。</li>
     * </ul>
     *
     * @param stockNum 物品当前库存数量
     */
    public void setStockNum(Long stockNum) {
        this.stockNum = stockNum;
    }

    /**
     * 设置明细主键 ID。
     *
     * <p><b>业务逻辑：</b>写入出库明细主键；单条插入时由 MyBatis {@code useGeneratedKeys="true"} 自动回填。</p>
     * <p><b>入参说明：</b>{@code itemId} - 出库单明细主键 ID。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemMapper.xml}（主键回填、查询映射）、{@code StockOutItemController.edit}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out_item.item_id}。</li>
     *     <li>返回流向：供 {@link #getItemId()} 读取。</li>
     * </ul>
     *
     * @param itemId 出库单明细主键 ID
     */
    public void setItemId(Long itemId) 
    {
        this.itemId = itemId;
    }

    /**
     * 获取明细主键 ID。
     *
     * <p><b>业务逻辑：</b>返回出库明细行唯一标识。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>批量插入前或未持久化的新建明细行返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemMapper.xml}（更新语句 {@code WHERE item_id = #{itemId}}）、{@code StockOutItemController}、{@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out_item.item_id}。</li>
     *     <li>返回流向：用于数据库行定位更新与前端响应。</li>
     * </ul>
     *
     * @return 出库单明细主键 ID，可为 {@code null}
     */
    public Long getItemId() 
    {
        return itemId;
    }

    /**
     * 设置所属出库单 ID。
     *
     * <p><b>业务逻辑：</b>绑定明细行所属的出库单主表 ID；在主单据批量保存明细前由服务层统一注入。</p>
     * <p><b>入参说明：</b>{@code outId} - 出库单主键 ID，对应 {@code edu_stock_out.out_id}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl.insertEduStockOut}（主表落库后回填 {@code item.setOutId(stockOut.getOutId())}）、{@code StockOutItemController.list/add/edit}、{@code StockOutItemMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out_item.out_id}。</li>
     *     <li>返回流向：供 {@link #getOutId()} 读取。</li>
     * </ul>
     *
     * @param outId 所属出库单 ID
     */
    public void setOutId(Long outId) 
    {
        this.outId = outId;
    }

    /**
     * 获取所属出库单 ID。
     *
     * <p><b>业务逻辑：</b>返回关联的出库单主表主键。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>新增主单据入参构造阶段尚未关联主表前可能为 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutItemMapper.xml}（批量插入、条件查询）、{@code StockOutItemController}、{@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_stock_out_item.out_id}。</li>
     *     <li>返回流向：用于子表落库外键绑定、按单号过滤及 Excel 导出。</li>
     * </ul>
     *
     * @return 所属出库单 ID，可为 {@code null}
     */
    public Long getOutId() 
    {
        return outId;
    }

    /**
     * 设置出库物品 ID。
     *
     * <p><b>业务逻辑：</b>指定当前明细行所领用或损耗的库存物品主键。</p>
     * <p><b>入参说明：</b>{@code goodsId} - 物品主键 ID，对应 {@code edu_goods.goods_id}；新增出库单时必填。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.add}、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}、{@code StockOutItemController}、{@code StockOutItemMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out_item.goods_id}。</li>
     *     <li>返回流向：供 {@link #getGoodsId()} 读取。</li>
     * </ul>
     *
     * @param goodsId 出库物品 ID
     */
    public void setGoodsId(Long goodsId) 
    {
        this.goodsId = goodsId;
    }

    /**
     * 获取出库物品 ID。
     *
     * <p><b>业务逻辑：</b>返回物品主键，供服务层查询物品档案、校验库存、执行扣减及作废回退时定位库存行。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>在 {@code StockOutServiceImpl.insertEduStockOut} 中若返回 {@code null} 则直接抛出 {@code ServiceException("出库明细中必须选择物品！")}。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl}（{@code insertEduStockOut}、{@code cancelEduStockOut}）、{@code StockOutItemMapper.xml}、{@code StockOutItemController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：传给 {@code StockGoodsMapper.selectEduGoodsByGoodsId/deductStock/addStock} 操作 {@code edu_goods}，并写入 {@code edu_stock_out_item.goods_id}。</li>
     *     <li>返回流向：驱动库存精确扣减/回退与明细保存。</li>
     * </ul>
     *
     * @return 出库物品 ID，未设置时为 {@code null}
     */
    public Long getGoodsId() 
    {
        return goodsId;
    }

    /**
     * 设置出库数量。
     *
     * <p><b>业务逻辑：</b>写入本明细行出库数量；不同出库类型下对应包装数量或基础“张”数。</p>
     * <p><b>入参说明：</b>{@code quantity} - 出库数量，主单据出库业务约束为正整数（{@code > 0}）。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutController.add}、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}、{@code StockOutItemController}、{@code StockOutItemMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_stock_out_item.quantity}。</li>
     *     <li>返回流向：供 {@link #getQuantity()} 读取。</li>
     * </ul>
     *
     * @param quantity 出库数量
     */
    public void setQuantity(Long quantity) 
    {
        this.quantity = quantity;
    }

    /**
     * 获取出库数量。
     *
     * <p><b>业务逻辑：</b>返回明细行出库数量，用于总数量汇总、库存校验、扣减以及作废回退计算。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>在 {@code StockOutServiceImpl.selectEduStockOutByOutId} 中会先判空再累加；在 {@code StockOutServiceImpl.insertEduStockOut} 中若为 {@code null} 或 {@code <= 0} 则抛出 {@code ServiceException("出库数量必须大于0！")}。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl}（{@code selectEduStockOutByOutId}、{@code insertEduStockOut}、{@code cancelEduStockOut}）、{@code StockOutItemMapper.xml}、{@code StockOutItemController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：作为扣减/加回值传入 {@code StockGoodsMapper.deductStock/addStock} 并写入 {@code edu_stock_out_item.quantity}。</li>
     *     <li>返回流向：影响主单 {@code totalQuantity}、{@code edu_goods} 库存余额及前端展示。</li>
     * </ul>
     *
     * @return 出库数量，未设置时为 {@code null}
     */
    public Long getQuantity() 
    {
        return quantity;
    }

    /**
     * 生成出库单明细核心字段的多行格式化字符串表示（用于日志与调试）。
     *
     * <p><b>业务逻辑：</b>基于 {@link ToStringBuilder} 与 {@link ToStringStyle#MULTI_LINE_STYLE}，依次输出明细表持久化字段及继承自 {@link BaseEntity} 的审计字段。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>返回值与异常：</b>返回多行格式字符串；空值字段由 {@link ToStringBuilder} 安全渲染，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：日志记录、调试器及测试输出隐式调用。</li>
     *     <li>内部依赖：调用本类持久化属性 getter 与父类 {@link BaseEntity} 审计 getter，委托 {@link ToStringBuilder} 拼接。</li>
     *     <li>下游交互：纯内存运算，无数据库或网络交互。</li>
     *     <li>返回流向：输出至日志或调试控制台。</li>
     * </ul>
     *
     * @return 出库单明细多行格式化字符串
     */
    @Override
    public String toString() {
        // 仅输出 edu_stock_out_item 表持久化字段与基类审计字段，不含联表冗余属性（goodsName/spec/unit/stockNum）
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("itemId", getItemId())
            .append("outId", getOutId())
            .append("goodsId", getGoodsId())
            .append("quantity", getQuantity())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
