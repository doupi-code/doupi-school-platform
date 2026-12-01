package com.doupi.stock.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.doupi.common.annotation.Excel;

/**
 * 出入库明细报表视图对象（VO）与 Excel 导出模型
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（报表视图对象与导出模型层）
 * <p>
 * 所属模块：doupi-stock（校园仓储与物资管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>统一承载仓储入库单明细与出库单明细经 SQL {@code UNION ALL} 联表聚合后的扁平化流水记录。</li>
 *     <li>兼作前端分页查询接口的行模型与后端通用 POI 工具 {@code ExcelUtil} 的导出字段映射载体。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link com.doupi.common.annotation.Excel}：平台自定义导出注解，供 {@code com.doupi.common.utils.poi.ExcelUtil} 通过反射生成表头、列宽及日期格式。</li>
 *     <li>{@link com.fasterxml.jackson.annotation.JsonFormat}：Jackson 序列化注解，控制发生日期 {@link #docTime} 按 {@code yyyy-MM-dd HH:mm:ss} 格式输出。</li>
 *     <li>JDK 标准库：{@link java.io.Serializable}、{@link java.math.BigDecimal}、{@link java.util.Date}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>用于管理后台「出入库明细报表」页面的多条件筛选（单据大类、物品分类、物品名称、经办人、时间区间）、分页浏览与全量 Excel 导出。</li>
 *     <li>本类为查询结果投影模型，无独立物理表；单据大类、业务类型、物品分类名称及往来对象均在 Mapper XML 查询阶段动态转换填充。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController#detailList(...)}（接口路径：{@code GET /stock/report/detail}、{@code GET /edu/report/detail}）：分页查询并包装为 {@code TableDataInfo} 返回。</li>
 *             <li>{@code com.doupi.web.controller.stock.StockReportController#exportDetail(...)}（接口路径：{@code POST /stock/report/detail/export}、{@code POST /edu/report/detail/export}）：读取全量明细并通过 {@code ExcelUtil<StockDetailVo>} 写出响应流。</li>
 *             <li>{@code com.doupi.stock.service.IStockReportService#selectStockDetailList(java.util.Map)} 及其实现 {@code com.doupi.stock.service.impl.StockReportServiceImpl#selectStockDetailList(java.util.Map)}：承接业务层查询调度。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据来源：
 *         <ul>
 *             <li>由 {@code com.doupi.stock.mapper.StockReportMapper#selectStockDetailList(java.util.Map)}（{@code StockReportMapper.xml}）作为 {@code resultType} 自动映射装配。</li>
 *             <li>底层关联数据库表：{@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_supplier}、{@code edu_class}。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
public class StockDetailVo implements Serializable
{
    /** Java 序列化版本唯一标识，用于保证对象序列化与反序列化结构兼容 */
    private static final long serialVersionUID = 1L;

    /**
     * 单据大类（入库/出库）
     * <p>
     * 数据来源：{@code StockReportMapper.xml#selectStockDetailList} 中 {@code UNION ALL} 两分支的常量投影列 {@code docType}。
     * <p>
     * 枚举/字典值说明：固定为 {@code "入库"}（对应 {@code edu_stock_in} 分支）或 {@code "出库"}（对应 {@code edu_stock_out} 分支）。
     */
    @Excel(name = "单据类型")
    private String docType;

    /**
     * 业务类型细分名称
     * <p>
     * 数据来源：SQL 层依据源单据类型字段动态转换生成的 {@code bizType}。
     * <p>
     * 字典值映射说明：
     * <ul>
     *     <li>入库分支（对应 {@code edu_stock_in.in_type}）：{@code '1'}=采购入库，{@code '2'}=调拨入库，{@code '3'}=其他入库，其他值兜底 {@code "入库"}。</li>
     *     <li>出库分支（对应 {@code edu_stock_out.out_type}）：{@code '1'}=教师领用，{@code '2'}=学生领书，{@code '3'}=耗材出库，其他值兜底 {@code "出库"}。</li>
     * </ul>
     */
    @Excel(name = "业务类型")
    private String bizType;

    /**
     * 业务单据号
     * <p>
     * 对应数据库字段：入库记录对应 {@code edu_stock_in.in_no}；出库记录对应 {@code edu_stock_out.out_no}。
     */
    @Excel(name = "单据号")
    private String docNo;

    /**
     * 业务发生日期时间
     * <p>
     * 对应数据库字段：入库记录对应 {@code edu_stock_in.in_time}；出库记录对应 {@code edu_stock_out.out_time}。
     * <p>
     * 格式说明：JSON 序列化及 Excel 导出均统一按 {@code yyyy-MM-dd HH:mm:ss} 格式化，列表默认按本字段降序排列。
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "发生日期", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date docTime;

    /**
     * 物品名称
     * <p>
     * 对应数据库字段：{@code edu_goods.goods_name}。
     */
    @Excel(name = "物品名称")
    private String goodsName;

    /**
     * 物品分类中文名称
     * <p>
     * 数据来源：SQL 层依据 {@code edu_goods.category} 编码转换生成的 {@code categoryName}。
     * <p>
     * 字典值映射说明：{@code '1'}=教师办公品，{@code '2'}=学生教材，{@code '3'}=文印耗材，其余值统一映射为 {@code "其他"}。
     */
    @Excel(name = "物品分类")
    private String categoryName;

    /**
     * 物品规格型号
     * <p>
     * 对应数据库字段：{@code edu_goods.spec}。
     */
    @Excel(name = "规格")
    private String spec;

    /**
     * 物品计量单位（如包、盒、本、令）
     * <p>
     * 对应数据库字段：{@code edu_goods.unit}。
     */
    @Excel(name = "单位")
    private String unit;

    /**
     * 本次出入库变动数量
     * <p>
     * 对应数据库字段：入库记录对应 {@code edu_stock_in_item.quantity}；出库记录对应 {@code edu_stock_out_item.quantity}。
     */
    @Excel(name = "数量")
    private Integer quantity;

    /**
     * 物品单价（单位：元）
     * <p>
     * 对应数据库字段与计算规则：入库记录直接取 {@code edu_stock_in_item.price}；出库记录因出库明细未单独记录成本，由 SQL 子查询取该物品在 {@code edu_stock_in_item} 按 {@code item_id DESC} 排序的最新入库单价（无历史入库价时兜底为 {@code 0}）。
     */
    @Excel(name = "单价")
    private BigDecimal price;

    /**
     * 明细金额（单位：元）
     * <p>
     * 对应数据库字段与计算规则：入库记录直接取 {@code edu_stock_in_item.amount}；出库记录按 {@code edu_stock_out_item.quantity * 最新入库单价} 估算得到。
     */
    @Excel(name = "金额")
    private BigDecimal amount;

    /**
     * 业务经办人姓名
     * <p>
     * 对应数据库字段：入库记录对应 {@code edu_stock_in.operator}；出库记录对应 {@code edu_stock_out.operator}。
     */
    @Excel(name = "经办人")
    private String operator;

    /**
     * 往来单位或领用对象名称
     * <p>
     * 对应数据库字段与映射规则：
     * <ul>
     *     <li>入库记录：左联 {@code edu_supplier} 表取供应商名称 {@code edu_supplier.supplier_name}。</li>
     *     <li>出库记录（按 {@code edu_stock_out.out_type} 区分）：{@code '2'}（学生领书）按 {@code edu_stock_out.class_id} 关联 {@code edu_class} 拼接 {@code grade + " " + class_name}；{@code '1'}（教师领用）及其他类型直接取 {@code edu_stock_out.receiver}。</li>
     * </ul>
     */
    @Excel(name = "往来单位/领用对象")
    private String target;

    /**
     * 单据备注信息
     * <p>
     * 对应数据库字段：入库记录对应 {@code edu_stock_in.remark}；出库记录对应 {@code edu_stock_out.remark}。
     */
    @Excel(name = "备注")
    private String remark;

    /**
     * 获取单据大类（入库/出库）
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #docType} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器（{@code GET /stock/report/detail}、{@code GET /edu/report/detail}）及 {@code ExcelUtil} 反射导出（{@code POST /stock/report/detail/export}、{@code POST /edu/report/detail/export}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性由 MyBatis 映射 {@code StockReportMapper#selectStockDetailList}（表 {@code edu_stock_in}、{@code edu_stock_out}）注入。</li>
     *     <li>返回流向：输出至前端明细表格或 Excel「单据类型」列。</li>
     * </ul>
     *
     * @return 单据大类（{@code "入库"} 或 {@code "出库"}）
     */
    public String getDocType() {
        return docType;
    }

    /**
     * 设置单据大类（入库/出库）
     * <p>
     * 核心业务逻辑：将 SQL 投影得到的单据大类标识写入 {@link #docType} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不做枚举白名单强制校验，允许传入 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList} → {@code StockReportServiceImpl#selectStockDetailList} → {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code StockReportMapper.xml} 中 {@code edu_stock_in} 与 {@code edu_stock_out} 的 {@code UNION ALL} 查询。</li>
     *     <li>返回流向：无返回值（{@code void}），保存在当前行对象实例中。</li>
     * </ul>
     *
     * @param docType 单据大类字符串（{@code "入库"} / {@code "出库"}）
     */
    public void setDocType(String docType) {
        this.docType = docType;
    }

    /**
     * 获取具体业务类型名称
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #bizType} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil} 导出反射读取（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性由 {@code StockReportMapper#selectStockDetailList} 查询 {@code edu_stock_in.in_type} / {@code edu_stock_out.out_type} 转换注入。</li>
     *     <li>返回流向：输出至前端表格或 Excel「业务类型」列。</li>
     * </ul>
     *
     * @return 业务类型中文名称（如 {@code 采购入库}、{@code 教师领用} 等）
     */
    public String getBizType() {
        return bizType;
    }

    /**
     * 设置具体业务类型名称
     * <p>
     * 核心业务逻辑：将映射后的业务类型中文名称写入 {@link #bizType} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不做非空或长度校验；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in}、{@code edu_stock_out}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param bizType 业务类型名称
     */
    public void setBizType(String bizType) {
        this.bizType = bizType;
    }

    /**
     * 获取业务单据号
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #docNo} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil} 导出反射读取（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in.in_no} / {@code edu_stock_out.out_no}。</li>
     *     <li>返回流向：输出至前端明细列表或 Excel「单据号」列。</li>
     * </ul>
     *
     * @return 业务单据号
     */
    public String getDocNo() {
        return docNo;
    }

    /**
     * 设置业务单据号
     * <p>
     * 核心业务逻辑：将入库或出库单据编号写入 {@link #docNo} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in}、{@code edu_stock_out}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param docNo 单据号
     */
    public void setDocNo(String docNo) {
        this.docNo = docNo;
    }

    /**
     * 获取单据发生日期时间
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #docTime} 字段引用。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；{@link java.util.Date} 为可变对象，调用方勿直接修改其时间戳；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器（按 {@code @JsonFormat} 格式化）与 {@code ExcelUtil}（按 {@code @Excel.dateFormat} 格式化），服务于 {@code StockReportController#detailList / exportDetail}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in.in_time} / {@code edu_stock_out.out_time}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「发生日期」列。</li>
     * </ul>
     *
     * @return 单据发生日期时间
     */
    public Date getDocTime() {
        return docTime;
    }

    /**
     * 设置单据发生日期时间
     * <p>
     * 核心业务逻辑：将业务发生日期时间写入 {@link #docTime} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：允许传入 {@code null}；直接保存 {@link Date} 引用；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in}、{@code edu_stock_out}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param docTime 单据发生日期时间
     */
    public void setDocTime(Date docTime) {
        this.docTime = docTime;
    }

    /**
     * 获取物品名称
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #goodsName} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_goods.goods_name}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「物品名称」列。</li>
     * </ul>
     *
     * @return 物品名称
     */
    public String getGoodsName() {
        return goodsName;
    }

    /**
     * 设置物品名称
     * <p>
     * 核心业务逻辑：将关联物资的档案名称写入 {@link #goodsName} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_goods}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param goodsName 物品名称
     */
    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    /**
     * 获取物品分类中文名称
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #categoryName} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_goods.category} 并转换。</li>
     *     <li>返回流向：输出至前端表格或 Excel「物品分类」列。</li>
     * </ul>
     *
     * @return 物品分类中文名称（教师办公品/学生教材/文印耗材/其他）
     */
    public String getCategoryName() {
        return categoryName;
    }

    /**
     * 设置物品分类中文名称
     * <p>
     * 核心业务逻辑：将转换后的物品分类中文名称写入 {@link #categoryName} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_goods}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param categoryName 物品分类中文名称
     */
    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    /**
     * 获取物品规格型号
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #spec} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；部分物品未配置规格时可能为 {@code null} 或空串；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_goods.spec}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「规格」列。</li>
     * </ul>
     *
     * @return 物品规格型号
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 设置物品规格型号
     * <p>
     * 核心业务逻辑：将物品规格型号写入 {@link #spec} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_goods}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param spec 物品规格型号
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 获取物品计量单位
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #unit} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未配置单位时可能返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_goods.unit}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「单位」列。</li>
     * </ul>
     *
     * @return 物品计量单位
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置物品计量单位
     * <p>
     * 核心业务逻辑：将物品计量单位写入 {@link #unit} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_goods}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param unit 物品计量单位
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取本次出入库变动数量
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #quantity} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in_item.quantity} / {@code edu_stock_out_item.quantity}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「数量」列。</li>
     * </ul>
     *
     * @return 本次变动数量
     */
    public Integer getQuantity() {
        return quantity;
    }

    /**
     * 设置本次出入库变动数量
     * <p>
     * 核心业务逻辑：将单据明细变动数量写入 {@link #quantity} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：不做正负边界检查，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in_item}、{@code edu_stock_out_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param quantity 本次变动数量
     */
    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    /**
     * 获取物品单价
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #price} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；出库记录在无历史入库单价时由 SQL {@code COALESCE(..., 0)} 置为 {@code 0}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in_item.price}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「单价」列。</li>
     * </ul>
     *
     * @return 物品单价（单位：元）
     */
    public BigDecimal getPrice() {
        return price;
    }

    /**
     * 设置物品单价
     * <p>
     * 核心业务逻辑：将明细单价写入 {@link #price} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param price 物品单价（单位：元）
     */
    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    /**
     * 获取明细金额
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #amount} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in_item.amount} 或由 {@code edu_stock_out_item.quantity} 与最新入库单价估算。</li>
     *     <li>返回流向：输出至前端表格或 Excel「金额」列。</li>
     * </ul>
     *
     * @return 明细金额（单位：元）
     */
    public BigDecimal getAmount() {
        return amount;
    }

    /**
     * 设置明细金额
     * <p>
     * 核心业务逻辑：将明细金额写入 {@link #amount} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in_item}、{@code edu_stock_out_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param amount 明细金额（单位：元）
     */
    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    /**
     * 获取业务经办人姓名
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #operator} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；未赋值时返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in.operator} / {@code edu_stock_out.operator}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「经办人」列。</li>
     * </ul>
     *
     * @return 经办人姓名
     */
    public String getOperator() {
        return operator;
    }

    /**
     * 设置业务经办人姓名
     * <p>
     * 核心业务逻辑：将单据经办人姓名写入 {@link #operator} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in}、{@code edu_stock_out}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param operator 经办人姓名
     */
    public void setOperator(String operator) {
        this.operator = operator;
    }

    /**
     * 获取往来单位或领用对象名称
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #target} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；当入库单未关联供应商或学生领书未关联有效班级时可能返回 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_supplier.supplier_name}、{@code edu_stock_out.receiver} 或 {@code edu_class}（{@code grade + ' ' + class_name}）。</li>
     *     <li>返回流向：输出至前端表格或 Excel「往来单位/领用对象」列。</li>
     * </ul>
     *
     * @return 供应商名称、领用人或领用班级名称
     */
    public String getTarget() {
        return target;
    }

    /**
     * 设置往来单位或领用对象名称
     * <p>
     * 核心业务逻辑：将往来供应商或领用人/班级名称写入 {@link #target} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_supplier}、{@code edu_stock_out}、{@code edu_class}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param target 往来单位或领用对象名称
     */
    public void setTarget(String target) {
        this.target = target;
    }

    /**
     * 获取单据备注信息
     * <p>
     * 核心业务逻辑：直接返回当前流水行的 {@link #remark} 属性值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Getter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：无入参；单据未填写备注时返回 {@code null} 或空串；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson 序列化器与 {@code ExcelUtil}（对应 {@code StockReportController#detailList / exportDetail}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：属性源自 {@code StockReportMapper#selectStockDetailList} 查询表 {@code edu_stock_in.remark} / {@code edu_stock_out.remark}。</li>
     *     <li>返回流向：输出至前端表格或 Excel「备注」列。</li>
     * </ul>
     *
     * @return 单据备注
     */
    public String getRemark() {
        return remark;
    }

    /**
     * 设置单据备注信息
     * <p>
     * 核心业务逻辑：将单据备注写入 {@link #remark} 字段。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯内存 Setter 方法，无 {@code @Transactional}、无权限注解、无参数校验。
     * <p>
     * 边界与异常说明：直接赋值，允许 {@code null}；不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 结果集映射器（{@code StockReportMapper#selectStockDetailList}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：源数据来自表 {@code edu_stock_in}、{@code edu_stock_out}。</li>
     *     <li>返回流向：无返回值（{@code void}），存储于当前 VO 实例。</li>
     * </ul>
     *
     * @param remark 单据备注
     */
    public void setRemark(String remark) {
        this.remark = remark;
    }
}
