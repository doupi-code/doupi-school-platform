package com.doupi.stock.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 物品档案实体类（对应数据库主表 {@code edu_goods}，并关联展示 {@code edu_supplier} 供应商名称）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据实体与传输模型层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>映射校园物资基础档案表 {@code edu_goods} 的全量字段，包含物品名称、分类、适用年级、规格、主计量单位、包装库存、预警下限、库位及多级包装换算字段（{@code conversionRate}、{@code baseUnit}、{@code remainSheets}）。</li>
 *   <li>继承 {@link BaseEntity} 复用审计字段（{@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}、{@code remark}）及动态筛选参数容器 {@code params}（如 {@code params.isWarn="true"} 触发低库存预警筛选）。</li>
 *   <li>同时承载联表展示字段 {@code supplierName} 与档案编辑重算模式控制参数 {@code recalcMode}，兼具查询条件 DTO 与视图输出 VO 职责。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@code Serializable} 序列化契约、通用审计字段及 {@code params} 扩展查询参数映射。</li>
 *   <li>{@link Excel}（{@code com.doupi.common.annotation.Excel}）：配合 {@code ExcelUtil} 实现物资档案表头的 Excel 导出映射。</li>
 *   <li>{@link ToStringBuilder} / {@link ToStringStyle}（Apache Commons Lang3）：实现多行可读性良好的 {@link #toString()} 调试日志输出。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>校园库存核心主数据模型，支撑办公用品、学生教材（强制绑定年级）、文印耗材（支持整包拆散张按换算率扣减）三大类物资的档案维护与库存核算。</li>
 *   <li>跨模块服务于入库管理、出库管理、库存盘点、校园数据大屏展示，以及教务模块（{@code doupi-edu}）的教材发放、文印纸张消耗登记与 OCR 文印意图纸张自动匹配。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台与大屏控制层：{@code StockGoodsController}（{@code /stock/goods}、{@code /edu/goods} 增删改查及导出）、{@code DoupiScreenController}（大屏物资/低库存统计）。</li>
 *       <li>库存核心业务层：{@code IStockGoodsService} / {@code StockGoodsServiceImpl}、{@code StockCheckServiceImpl}（盘点预载）、{@code StockInServiceImpl}（入库校验与加库存）、{@code StockOutServiceImpl}（出库校验、拆包散张扣减）。</li>
 *       <li>教务跨模块业务与测试：{@code EduMaterialRecordServiceImpl}（教材发放与退回库存联动）、{@code EduPrintRecordServiceImpl}（文印耗材匹配与扣减）、{@code EduOcrServiceImpl} &amp; {@code EduPrintIntentExtractor}（OCR 识别纸张规格匹配），以及单元测试 {@code EduPrintExtraPaperAndWechatImportTest}、{@code OcrParseTest}。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>持久化映射接口 {@code com.doupi.stock.mapper.StockGoodsMapper} 及其 XML {@code StockGoodsMapper.xml}（主表 {@code edu_goods}，列表/详情查询左连接 {@code edu_supplier}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public class StockGoods extends BaseEntity
{
    /** Java 序列化版本标识（保障实体序列化兼容性） */
    private static final long serialVersionUID = 1L;

    /** 物品档案主键 ID（对应表字段：edu_goods.goods_id，自增主键） */
    private Long goodsId;

    /** 物品名称（对应表字段：edu_goods.goods_name；列表查询支持模糊检索，OCR 文印匹配时用于识别纸张品类） */
    @Excel(name = "物品名称")
    private String goodsName;

    /** 物品分类编码（对应表字段：edu_goods.category；常见字典值：1-教师办公用品，2-学生教材，3-文印耗材；分类为 2 时年级必填） */
    @Excel(name = "分类")
    private String category;

    /** 默认供应商 ID（对应表字段：edu_goods.supplier_id，外键关联 edu_supplier.supplier_id） */
    private Long supplierId;

    /** 默认供应商名称（非 edu_goods 本表字段，查询时由 StockGoodsMapper.xml 左连接 edu_supplier.supplier_name 带出） */
    private String supplierName;

    /** 适用年级（对应表字段：edu_goods.grade；如“高一”、“初一”，当 category="2" 学生教材时强制必填，非教材类可为空；Excel 注解沿用既有生成配置） */
    @Excel(name = "适用年级", readConverterExp = "如=高一、初一，非教材类为空")
    private String grade;

    /** 物品规格型号（对应表字段：edu_goods.spec；如 A4、A3、70g 等规格描述） */
    @Excel(name = "规格")
    private String spec;

    /** 主库存计量单位（对应表字段：edu_goods.unit；如“包”、“箱”、“本”、“支”） */
    @Excel(name = "单位")
    private String unit;

    /** 当前包装库存数量（对应表字段：edu_goods.stock_num；新建强制置 0，编辑禁改，仅允许出入库、教材发放与盘点审核变更） */
    @Excel(name = "当前库存")
    private Long stockNum;

    /** 库存预警下限阈值（对应表字段：edu_goods.warn_low；当 params.isWarn="true" 时筛选 stock_num < warn_low 的预警物资） */
    @Excel(name = "库存下限")
    private Long warnLow;

    /** 仓库存放位置（对应表字段：edu_goods.location；如货架号、储物间编号） */
    @Excel(name = "存放位置")
    private String location;

    /** 每主包装包含的基础数量换算率（对应表字段：edu_goods.conversion_rate；如 500 或 1000 张/包，更新时非法值默认兜底 500） */
    @Excel(name = "包装换算率")
    private Integer conversionRate;

    /** 最小基础计量单位（对应表字段：edu_goods.base_unit；如“张”、“支”，编辑未传时默认兜底为“张”） */
    @Excel(name = "基础单位")
    private String baseUnit;

    /** 散张/零头余量（对应表字段：edu_goods.remain_sheets；整包拆封后剩余不足一包的基础单位数，与 stockNum*conversionRate 合计为总余量） */
    @Excel(name = "散张余量")
    private Integer remainSheets;

    /** 换算率变更时的库存重算模式参数（非数据库表字段；'A'[默认]-包装数与散张不变按新换算率重算总张数，'B'-总张数不变按新换算率折算包装数与余量） */
    private String recalcMode;

    /** 逻辑删除标志（对应表字段：edu_goods.del_flag；枚举值：0-正常存在，2-已逻辑删除） */
    private String delFlag;

    /**
     * 获取每包装基础数量换算率
     * <p>
     * 业务逻辑：读取主包装单位与最小基础单位的换算倍率 {@code conversionRate}；POJO 访问方法不涉及事务（无 {@code @Transactional}）、权限校验与参数校验。
     * <p>
     * 边界说明：库中未配置或值为 {@code null}/{@code <=0} 时，{@code StockGoodsServiceImpl.updateEduGoods} 默认按 {@code 500} 兜底，{@code StockOutServiceImpl} 拆包扣减时默认按 {@code 1}（不拆包）处理。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}、{@code StockOutServiceImpl.insertEduStockOut}（判断是否启用散张拆包出库）、{@code EduPrintRecordServiceImpl}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无（直接读取 {@code conversionRate}）。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.conversion_rate}。</li>
     *   <li>返回流向：用于包装/基础单位换算、拆包散张扣减计算及前端档案表单回显。</li>
     * </ul>
     *
     * @return 每包装基础数量换算率（如 500、1000，未配置时可能为 {@code null}）
     */
    public Integer getConversionRate() 
    {
        return conversionRate;
    }

    /**
     * 设置每包装基础数量换算率
     * <p>
     * 业务逻辑：赋值包装换算率 {@code conversionRate}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：更新接口传入 {@code null} 或 {@code <=0} 时会被 {@code StockGoodsServiceImpl.updateEduGoods} 替换为原合法换算率（原值亦非法时取 500）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}、MyBatis {@code StockGoodsResult} 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.conversion_rate}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code conversionRate}。</li>
     * </ul>
     *
     * @param conversionRate 每包装基础数量换算率（如 500、1000）
     */
    public void setConversionRate(Integer conversionRate) 
    {
        this.conversionRate = conversionRate;
    }

    /**
     * 获取最小基础计量单位
     * <p>
     * 业务逻辑：读取最小拆分单位名称 {@code baseUnit}（如“张”、“支”）；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：若为空串或 {@code null}，{@code StockGoodsServiceImpl.updateEduGoods} 会优先沿用原档案值，仍为空则兜底设为 {@code "张"}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.base_unit}。</li>
     *   <li>返回流向：用于前端物资档案、散张出库提示与 Excel 导出“基础单位”列展示。</li>
     * </ul>
     *
     * @return 最小基础计量单位（未配置时可能为 {@code null}）
     */
    public String getBaseUnit() 
    {
        return baseUnit;
    }

    /**
     * 设置最小基础计量单位
     * <p>
     * 业务逻辑：赋值最小基础计量单位 {@code baseUnit}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许传入 {@code null} 或空串，修改档案时由 Service 层执行兜底。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.base_unit}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code baseUnit}。</li>
     * </ul>
     *
     * @param baseUnit 最小基础计量单位（如“张”、“支”）
     */
    public void setBaseUnit(String baseUnit) 
    {
        this.baseUnit = baseUnit;
    }

    /**
     * 获取散张/零头余量
     * <p>
     * 业务逻辑：读取整包拆开后尚未用完的零散基础单位数量 {@code remainSheets}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未初始化或非拆包类物品可能为 {@code null}，参与换算或出库计算时服务端统一按 {@code 0} 处理。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}（重算折合总张数）、{@code StockOutServiceImpl}（散张拆包扣减校验）、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.remain_sheets}。</li>
     *   <li>返回流向：参与总基础单位库存 {@code stockNum * conversionRate + remainSheets} 核算及前端余量展示。</li>
     * </ul>
     *
     * @return 散张余量（可能为 {@code null}，计算时兜底为 0）
     */
    public Integer getRemainSheets() 
    {
        return remainSheets;
    }

    /**
     * 设置散张/零头余量
     * <p>
     * 业务逻辑：赋值散张余量 {@code remainSheets}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：修改物资档案时前端传入的本字段会被 {@code StockGoodsServiceImpl.updateEduGoods} 忽略，仅在换算率变更且为模式 {@code "B"} 时由服务端重算写入。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.remain_sheets}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code remainSheets}。</li>
     * </ul>
     *
     * @param remainSheets 散张/零头余量（正常范围为 {@code 0 ~ conversionRate - 1}）
     */
    public void setRemainSheets(Integer remainSheets) 
    {
        this.remainSheets = remainSheets;
    }

    /**
     * 获取换算率重算模式参数
     * <p>
     * 业务逻辑：读取档案编辑时传入的重算模式标识 {@code recalcMode}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非数据库表字段；当为 {@code null} 或空串时，{@code StockGoodsServiceImpl.updateEduGoods} 默认按模式 {@code "A"} 处理；仅当 {@code "B"}（忽略大小写）且换算率变化时按总张数不变重算包数。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅用于内存策略分支判断，不写入数据库。</li>
     *   <li>返回流向：决定档案变更换算率时库存包数与散张余量的重算方式。</li>
     * </ul>
     *
     * @return 重算模式编码（{@code "A"}=包数不变，{@code "B"}=总张数不变，未传时为 {@code null}）
     */
    public String getRecalcMode() 
    {
        return recalcMode;
    }

    /**
     * 设置换算率重算模式参数
     * <p>
     * 业务逻辑：接收前端在编辑物品档案时选择的换算率重算模式；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：仅在 {@code PUT /stock/goods}（或 {@code /edu/goods}）请求体绑定时使用，不持久化到 {@code edu_goods}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController.edit}（Jackson 反序列化前端表单参数）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockGoodsServiceImpl.updateEduGoods} 读取。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code recalcMode}。</li>
     * </ul>
     *
     * @param recalcMode 重算模式参数（{@code "A"} 或 {@code "B"}）
     */
    public void setRecalcMode(String recalcMode) 
    {
        this.recalcMode = recalcMode;
    }

    /**
     * 设置物品档案主键 ID
     * <p>
     * 业务逻辑：赋值物品主键 {@code goodsId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增插入后由 MyBatis {@code useGeneratedKeys="true"} 自动回填；更新场景下必须为有效主键否则 SQL 影响行数为 0。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockGoodsMapper.xml}（结果映射与自增主键回填）、单元测试及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockGoodsMapper.updateEduGoods} 作为 WHERE 条件。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code goodsId}。</li>
     * </ul>
     *
     * @param goodsId 物品档案主键 ID（对应 {@code edu_goods.goods_id}）
     */
    public void setGoodsId(Long goodsId) 
    {
        this.goodsId = goodsId;
    }

    /**
     * 获取物品档案主键 ID
     * <p>
     * 业务逻辑：读取物品主键 {@code goodsId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增尚未落库前为 {@code null}；在编辑更新中若为 {@code null} 将导致 {@code selectEduGoodsByGoodsId(null)} 返回 {@code null} 并触发 {@code ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}、{@code StockCheckServiceImpl.prepareCheckItems}、{@code EduPrintRecordServiceImpl}、{@code EduPrintIntentExtractor}、{@code StockGoodsMapper.xml} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.goods_id}。</li>
     *   <li>返回流向：用于跨模块业务关联（盘点、入库、出库、教材、文印）与前端选择器绑定值。</li>
     * </ul>
     *
     * @return 物品档案主键 ID（未持久化时可能为 {@code null}）
     */
    public Long getGoodsId() 
    {
        return goodsId;
    }

    /**
     * 设置物品名称
     * <p>
     * 业务逻辑：赋值物品名称 {@code goodsName}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：在列表查询场景下可传入模糊关键词；新增/修改场景下由数据库及业务层保证其有效性。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射及教务 OCR 单测构造测试数据。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.goods_name}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code goodsName}。</li>
     * </ul>
     *
     * @param goodsName 物品名称（查询时可为模糊关键字）
     */
    public void setGoodsName(String goodsName) 
    {
        this.goodsName = goodsName;
    }

    /**
     * 获取物品名称
     * <p>
     * 业务逻辑：读取物品名称 {@code goodsName}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：列表查询条件为空串或 {@code null} 时不拼接 {@code LIKE} 过滤；用于 OCR 纸张匹配与库存不足提示拼接。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.deleteEduGoodsByGoodsIds}（拼接错误提示）、{@code StockCheckServiceImpl.prepareCheckItems}、{@code EduPrintRecordServiceImpl}、{@code EduPrintIntentExtractor.matchPaperGoods}、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.goods_name}。</li>
     *   <li>返回流向：展示于管理端/移动端物资列表、盘点预载清单及异常提示文本。</li>
     * </ul>
     *
     * @return 物品名称（未赋值时为 {@code null}）
     */
    public String getGoodsName() 
    {
        return goodsName;
    }

    /**
     * 设置物品分类编码
     * <p>
     * 业务逻辑：赋值物品分类编码 {@code category}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：当设置为 {@code "2"}（学生教材）时，新增与修改接口会强制校验 {@code grade} 不得为空。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}（构造查询过滤条件）、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockGoodsMapper.xml} 筛选或写入 {@code edu_goods.category}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code category}。</li>
     * </ul>
     *
     * @param category 物品分类编码（常见值：{@code "1"}=教师办公用品，{@code "2"}=学生教材，{@code "3"}=文印耗材）
     */
    public void setCategory(String category) 
    {
        this.category = category;
    }

    /**
     * 获取物品分类编码
     * <p>
     * 业务逻辑：读取物品分类编码 {@code category}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：在 {@code StockGoodsServiceImpl} 新增与编辑校验中判断 {@code "2".equals(getCategory())} 以强制要求教材类填写适用年级。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.insertEduGoods}/{@code updateEduGoods}、{@code StockCheckServiceImpl.prepareCheckItems}、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.category}。</li>
     *   <li>返回流向：驱动教材年级校验、盘点分类拷贝及前端分类标签展示。</li>
     * </ul>
     *
     * @return 物品分类编码（未赋值时为 {@code null}）
     */
    public String getCategory() 
    {
        return category;
    }

    /**
     * 设置默认供应商 ID
     * <p>
     * 业务逻辑：赋值物品默认供应商主键 {@code supplierId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许为 {@code null}（非采购类或暂未指定供应商的物资）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.supplier_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code supplierId}。</li>
     * </ul>
     *
     * @param supplierId 默认供应商主键 ID（关联 {@code edu_supplier.supplier_id}）
     */
    public void setSupplierId(Long supplierId) 
    {
        this.supplierId = supplierId;
    }

    /**
     * 获取默认供应商 ID
     * <p>
     * 业务逻辑：读取默认供应商主键 {@code supplierId}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未关联供应商时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsMapper.xml}（列表筛选、插入/更新及左连接 {@code edu_supplier}）及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.supplier_id}。</li>
     *   <li>返回流向：用于编辑弹窗回显默认供应商选择器，或入库单联动默认供应商。</li>
     * </ul>
     *
     * @return 默认供应商 ID（未绑定时为 {@code null}）
     */
    public Long getSupplierId() 
    {
        return supplierId;
    }

    /**
     * 设置默认供应商名称
     * <p>
     * 业务逻辑：赋值联表查询带出的供应商名称 {@code supplierName}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非 {@code edu_goods} 物理列，仅由 MyBatis 结果映射写入，修改档案时不会持久化到 {@code edu_goods}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockGoodsMapper.xml}（{@code StockGoodsResult} 左连接 {@code edu_supplier} 映射）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据库写入。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code supplierName}。</li>
     * </ul>
     *
     * @param supplierName 默认供应商名称
     */
    public void setSupplierName(String supplierName) 
    {
        this.supplierName = supplierName;
    }

    /**
     * 获取默认供应商名称
     * <p>
     * 业务逻辑：读取联表查询带出的默认供应商名称 {@code supplierName}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未设置默认供应商或供应商已被移除时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 序列化（列表与详情接口返回）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：值源自 {@code edu_supplier.supplier_name}。</li>
     *   <li>返回流向：返回给前端物品档案列表与详情视图展示供应商名称。</li>
     * </ul>
     *
     * @return 默认供应商名称（未关联时为 {@code null}）
     */
    public String getSupplierName() 
    {
        return supplierName;
    }

    /**
     * 设置适用年级
     * <p>
     * 业务逻辑：赋值适用年级 {@code grade}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非教材类物资可传 {@code null} 或空串；当 {@code category="2"}（学生教材）时，若为空或仅空白字符将在 Service 层抛出 {@code ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.grade}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code grade}。</li>
     * </ul>
     *
     * @param grade 适用年级（如“高一”、“初一”）
     */
    public void setGrade(String grade) 
    {
        this.grade = grade;
    }

    /**
     * 获取适用年级
     * <p>
     * 业务逻辑：读取适用年级 {@code grade}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：非教材类物品通常返回 {@code null}；教材新增与编辑时由 {@code StockGoodsServiceImpl} 校验 {@code grade != null && !grade.trim().isEmpty()}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.insertEduGoods}/{@code updateEduGoods}（教材必填校验）、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.grade}。</li>
     *   <li>返回流向：用于教材合规校验、列表按年级筛选及前端表格/导出展示。</li>
     * </ul>
     *
     * @return 适用年级（非教材类可为 {@code null}）
     */
    public String getGrade() 
    {
        return grade;
    }

    /**
     * 设置物品规格型号
     * <p>
     * 业务逻辑：赋值物品规格 {@code spec}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许为 {@code null}，无特殊格式限制。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射及 OCR 单元测试数据构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.spec}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code spec}。</li>
     * </ul>
     *
     * @param spec 物品规格型号（如 A4、A3、80g）
     */
    public void setSpec(String spec) 
    {
        this.spec = spec;
    }

    /**
     * 获取物品规格型号
     * <p>
     * 业务逻辑：读取物品规格 {@code spec}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：部分无规格物资可能返回 {@code null}；在盘点预载与 OCR 纸张匹配中用于进一步识别规格。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、{@code EduPrintIntentExtractor.matchPaperGoods}、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.spec}。</li>
     *   <li>返回流向：流向盘点明细预载、文印纸张匹配与前端/Excel 规格展示。</li>
     * </ul>
     *
     * @return 物品规格型号（未设置时为 {@code null}）
     */
    public String getSpec() 
    {
        return spec;
    }

    /**
     * 设置主库存计量单位
     * <p>
     * 业务逻辑：赋值物品主计量单位 {@code unit}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：入库/出库默认按本单位计数量（文印散张出库除外）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.unit}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code unit}。</li>
     * </ul>
     *
     * @param unit 主库存计量单位（如“包”、“本”、“支”）
     */
    public void setUnit(String unit) 
    {
        this.unit = unit;
    }

    /**
     * 获取主库存计量单位
     * <p>
     * 业务逻辑：读取物品主计量单位 {@code unit}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.prepareCheckItems}、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.unit}。</li>
     *   <li>返回流向：流向盘点预载明细、档案列表与 Excel 单位列展示。</li>
     * </ul>
     *
     * @return 主库存计量单位
     */
    public String getUnit() 
    {
        return unit;
    }

    /**
     * 设置当前包装库存数量
     * <p>
     * 业务逻辑：赋值当前库存量 {@code stockNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新建档案时会被 {@code StockGoodsServiceImpl.insertEduGoods} 强制覆写为 {@code 0L}；编辑档案时前端传入值会被忽略，始终回填数据库当前值（或按模式 B 重算后的新包数）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.insertEduGoods}/{@code updateEduGoods}、MyBatis 结果映射及单元测试构造数据。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockGoodsMapper.xml} 写入 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code stockNum}。</li>
     * </ul>
     *
     * @param stockNum 当前包装库存数量
     */
    public void setStockNum(Long stockNum) 
    {
        this.stockNum = stockNum;
    }

    /**
     * 获取当前包装库存数量
     * <p>
     * 业务逻辑：读取当前包装库存数量 {@code stockNum}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：可能为 {@code null}，各下游业务（盘点预载、出库扣减、换算重算、教材校验、删除校验）读取时均先判空并兜底 {@code 0L}；删除档案时若 {@code > 0} 将拦截删除并抛出 {@code ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.updateEduGoods}/{@code deleteEduGoodsByGoodsId}/{@code deleteEduGoodsByGoodsIds}、{@code StockCheckServiceImpl.prepareCheckItems}、{@code StockOutServiceImpl}、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}、{@code DoupiScreenController}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：用于库存充足性校验、低库存预警计算、盘点账面快照及各端库存展示。</li>
     * </ul>
     *
     * @return 当前包装库存数量（未初始化时可能为 {@code null}）
     */
    public Long getStockNum() 
    {
        return stockNum;
    }

    /**
     * 设置库存预警下限阈值
     * <p>
     * 业务逻辑：赋值低库存预警下限 {@code warnLow}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许为 {@code null}（不设预警阈值时）；当查询参数 {@code params.isWarn="true"} 时触发 {@code stock_num < warn_low} 筛选。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.warn_low}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code warnLow}。</li>
     * </ul>
     *
     * @param warnLow 库存预警下限阈值
     */
    public void setWarnLow(Long warnLow) 
    {
        this.warnLow = warnLow;
    }

    /**
     * 获取库存预警下限阈值
     * <p>
     * 业务逻辑：读取低库存预警下限 {@code warnLow}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未设置预警线时返回 {@code null}；大屏与前端列表会据此高亮显示库存告急物品。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DoupiScreenController}、{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.warn_low}。</li>
     *   <li>返回流向：用于校园运营大屏预警统计与管理后台物资预警标红判断。</li>
     * </ul>
     *
     * @return 库存预警下限阈值（未配置时为 {@code null}）
     */
    public Long getWarnLow() 
    {
        return warnLow;
    }

    /**
     * 设置仓库存放位置
     * <p>
     * 业务逻辑：赋值存放位置描述 {@code location}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许为 {@code null} 或空串。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_goods.location}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code location}。</li>
     * </ul>
     *
     * @param location 存放位置（如库房、货架编号）
     */
    public void setLocation(String location) 
    {
        this.location = location;
    }

    /**
     * 获取仓库存放位置
     * <p>
     * 业务逻辑：读取存放位置 {@code location}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未登记库位时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.location}。</li>
     *   <li>返回流向：用于前端列表/详情库位展示及精确库位过滤。</li>
     * </ul>
     *
     * @return 存放位置（未设置时为 {@code null}）
     */
    public String getLocation() 
    {
        return location;
    }

    /**
     * 设置逻辑删除标志
     * <p>
     * 业务逻辑：赋值逻辑删除标志 {@code delFlag}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增物品档案时由 {@code StockGoodsServiceImpl.insertEduGoods} 强制初始化为 {@code "0"}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.insertEduGoods}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockGoodsMapper.xml} 写入 {@code edu_goods.del_flag}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code delFlag}。</li>
     * </ul>
     *
     * @param delFlag 逻辑删除标志（{@code "0"}=存在，{@code "2"}=删除）
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志
     * <p>
     * 业务逻辑：读取逻辑删除标志 {@code delFlag}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：列表查询在 SQL 中固定拼接 {@code g.del_flag = '0'} 过滤已删除档案。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsMapper.xml}、{@link #toString()} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应表字段 {@code edu_goods.del_flag}。</li>
     *   <li>返回流向：参与数据库持久化与对象调试文本输出。</li>
     * </ul>
     *
     * @return 逻辑删除标志（{@code "0"}=存在，{@code "2"}=删除，未赋值时为 {@code null}）
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 生成物品档案对象的多行可读字符串表示
     * <p>
     * 业务逻辑：基于 Apache Commons Lang3 {@link ToStringBuilder} 与 {@link ToStringStyle#MULTI_LINE_STYLE}，依次拼接核心档案字段及从 {@link BaseEntity} 继承的创建/更新审计字段；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：各字段为 {@code null} 时 {@code ToStringBuilder} 会安全输出 {@code <null>} 而不抛出 {@code NullPointerException}；注意本方法继承了代码生成器初始字段列表，未包含后期扩展的 {@code supplierId}、{@code supplierName}、{@code conversionRate}、{@code baseUnit}、{@code remainSheets}、{@code recalcMode}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：日志打印、异常堆栈调试及单元测试断言输出等隐式字符串转换场景（如 {@code String.valueOf(goods)}）。</li>
     *   <li>内部依赖：Apache Commons Lang3 {@link ToStringBuilder}、{@link ToStringStyle#MULTI_LINE_STYLE}，以及本类与父类 {@link BaseEntity} 的各 getter 方法。</li>
     *   <li>下游交互：纯内存字符串构建，不访问数据库或外部服务。</li>
     *   <li>返回流向：返回格式化文本供日志系统或开发者调试查看。</li>
     * </ul>
     *
     * @return 包含核心属性与审计信息的多行格式化字符串
     */
    @Override
    public String toString() {
        // 使用 MULTI_LINE_STYLE 按行格式化主要业务与审计属性，便于排查档案数据状态
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("goodsId", getGoodsId())
            .append("goodsName", getGoodsName())
            .append("category", getCategory())
            .append("grade", getGrade())
            .append("spec", getSpec())
            .append("unit", getUnit())
            .append("stockNum", getStockNum())
            .append("warnLow", getWarnLow())
            .append("location", getLocation())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
