package com.doupi.stock.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 校园物资入库单实体类（对应数据库主表 {@code edu_stock_in} 及联表/汇总扩展视图属性）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（领域模型与数据持久化映射对象，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>作为校园仓储入库业务的核心领域对象，同时承担 MyBatis 持久化映射实体（映射 {@code edu_stock_in} 表核心字段）、REST 接口入参/出参载体（接收主单与 {@code itemList} 明细集合）以及 Apache POI Excel 导出模型（通过 {@link Excel} 注解声明导出列）。</li>
 *   <li>继承 {@link BaseEntity}，复用审计字段（{@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}）、备注（{@code remark}）及动态扩展参数容器 {@code params}（用于列表查询传递 {@code beginTime}/{@code endTime} 过滤条件）。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>{@link BaseEntity}（{@code doupi-common}）：提供基础序列化能力、公共审计属性及 {@code params} 请求参数映射表。</li>
 *   <li>{@link Excel}（{@code com.doupi.common.annotation.Excel}）：标注需导出至 Excel 的业务列名称、列宽与日期格式。</li>
 *   <li>{@link JsonFormat}（Jackson）：控制 {@code inTime} 字段 JSON 序列化/反序列化的日期格式（{@code yyyy-MM-dd}）。</li>
 *   <li>{@link ToStringBuilder} / {@link ToStringStyle}（Apache Commons Lang3）：提供多行格式化的对象调试字符串输出。</li>
 *   <li>{@link java.util.Date}、{@link java.util.List}、{@link java.math.BigDecimal}（JDK 标准库）：分别承载入库日期、入库明细列表与高精度金额字段。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>适用于学校行政及后勤仓管人员登记采购入库、调拨入库、其他/捐赠入库、盘盈入库单据，以及入库台账分页检索、详情查看（含明细与总金额）、Excel 导出、作废回退库存与数据大屏近期入库动态展示。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockInController}（暴露 {@code /stock/in/**} 与 {@code /edu/in/**} 接口接收查询/新增/修改 {@link StockIn} 请求体并输出分页/详情/Excel 数据）。</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（调用入库单列表服务汇总大屏近 15 条入库流水及最近 3 条采购入库动态）。</li>
 *       <li>{@code com.doupi.stock.service.IStockInService} 及其实现类 {@code com.doupi.stock.service.impl.StockInServiceImpl}（组装单号、规范化入库类型、校验供应商、装配 {@code itemList} 与 {@code totalAmount} 及执行作废状态更新）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@code com.doupi.stock.domain.StockInItem}（通过 {@code itemList} 聚合入库单下属各物资明细行）。</li>
 *       <li>{@code com.doupi.stock.mapper.StockInMapper} 及映射文件 {@code StockInMapper.xml}（将本实体持久化至 {@code edu_stock_in}，并在查询时左连接 {@code edu_supplier} 与 {@code sys_user} 填充 {@code supplierName} 和 {@code operatorNickName}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class StockIn extends BaseEntity
{
    // 显式固定序列化版本号，确保实体增减字段或跨服务/缓存反序列化时保持兼容性
    private static final long serialVersionUID = 1L;

    /** 入库单主键ID（对应数据库表 {@code edu_stock_in.in_id}，自增主键） */
    private Long inId;

    /** 入库单号（对应数据库表 {@code edu_stock_in.in_no}，唯一索引 {@code uk_in_no}；新增时由序列号服务生成 {@code RK+yyyyMMdd+3位流水号}） */
    @Excel(name = "入库单号")
    private String inNo;

    /** 入库类型编码（对应数据库表 {@code edu_stock_in.in_type}；字典/枚举值：1-采购入库，2-调拨入库，3-其他入库/捐赠入库，4-盘盈入库；空值默认规范化为 1） */
    @Excel(name = "入库类型")
    private String inType;

    /** 供应商ID（对应数据库表 {@code edu_stock_in.supplier_id}，关联 {@code edu_supplier.supplier_id}；当 {@code inType="1"} 采购入库时业务强制必填） */
    @Excel(name = "供应商ID")
    private Long supplierId;

    /** 入库业务时间（对应数据库表 {@code edu_stock_in.in_time}；前后端统一按 {@code yyyy-MM-dd} 日期维度展示与导出） */
    // 入库单台账按自然日维度录入与检索，因此统一格式化为 yyyy-MM-dd
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "入库时间", width = 30, dateFormat = "yyyy-MM-dd")
    private Date inTime;

    /** 经办人名称快照（对应数据库表 {@code edu_stock_in.operator}；新增若未传则自动取当前登录用户昵称，缺省回退 {@code createBy} 或“管理员”） */
    @Excel(name = "经办人")
    private String operator;

    /** 经办人系统用户ID（对应数据库表 {@code edu_stock_in.operator_id}，关联 {@code sys_user.user_id}；新增若为空由后端从登录态自动注入） */
    private Long operatorId;

    /** 经办人实时昵称（非 {@code edu_stock_in} 表物理字段；查询时通过 {@code LEFT JOIN sys_user} 取 {@code u.nick_name} 用于页面展示） */
    private String operatorNickName;

    /** 入库单状态（对应数据库表 {@code edu_stock_in.status}；状态值：0-历史进货待核实，1-正常，2-已作废；默认值为 1） */
    @Excel(name = "状态")
    private String status;

    /** 逻辑删除标志（对应数据库表 {@code edu_stock_in.del_flag}；状态值：0-正常未删除，2-已逻辑删除；列表及行锁查询固定过滤 {@code del_flag = '0'}） */
    private String delFlag;

    /** 供应商名称（非 {@code edu_stock_in} 表物理字段；查询时通过 {@code LEFT JOIN edu_supplier} 取 {@code s.supplier_name} 用于台账与大屏展示） */
    @Excel(name = "供应商名称")
    private String supplierName;

    /** 入库单明细列表（非 {@code edu_stock_in} 表物理字段；新增时由前端传入并批量写入 {@code edu_stock_in_item}，查询详情时联表装配） */
    private java.util.List<StockInItem> itemList;

    /** 入库单总金额（非 {@code edu_stock_in} 表物理字段；查询详情时由 {@code itemList} 明细小计累加，无明细时若存在历史确认金额则回退取 {@code declaredAmount}） */
    private java.math.BigDecimal totalAmount;

    /** 历史进货确认的总箱数（对应数据库表 {@code edu_stock_in.declared_package_count}；用于历史纸型待核实单据的箱数留档） */
    @Excel(name = "确认箱数(待核实)")
    private Integer declaredPackageCount;

    /** 历史进货确认的总金额（对应数据库表 {@code edu_stock_in.declared_amount}；历史待核实单据无明细行时，作为详情页 {@code totalAmount} 的兜底展示金额） */
    @Excel(name = "确认总金额(元)")
    private java.math.BigDecimal declaredAmount;

    /**
     * 获取供应商名称（联表展示字段）
     * <p>
     * 核心业务逻辑：直接返回当前实体内存中缓存的供应商名称字符串。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；当未通过联表查询赋值或关联供应商不存在时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.list}/{@code export}/{@code getInfo}（Jackson 序列化与 {@code ExcelUtil} 导出读取）、{@code DoupiScreenController}（拼接大屏入库流水及采购动态文案）。</li>
     *   <li>内部依赖：无其他子方法或工具类调用。</li>
     *   <li>下游交互：无直接数据库操作，其值源自 {@code StockInMapper.xml} 左连接 {@code edu_supplier.supplier_name}。</li>
     *   <li>返回流向：返回至 JSON 序列化器、Excel 导出单元格或大屏展示 Map。</li>
     * </ul>
     *
     * @return 供应商名称，未联表或无供应商时可能为 {@code null}
     */
    public String getSupplierName() {
        return supplierName;
    }

    /**
     * 设置供应商名称（联表展示字段）
     * <p>
     * 核心业务逻辑：将联表查询或外部传入的供应商名称写入当前实体属性。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null}（非采购入库单无供应商时）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInResult} 结果集映射（查询 {@code edu_stock_in} 左连接 {@code edu_supplier}）或 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅更新内存字段，不写入 {@code edu_stock_in} 表。</li>
     *   <li>返回流向：无返回值，供后续 {@link #getSupplierName()} 读取。</li>
     * </ul>
     *
     * @param supplierName 供应商名称字符串（非数据库持久化列）
     */
    public void setSupplierName(String supplierName) {
        this.supplierName = supplierName;
    }

    /**
     * 获取入库单明细集合
     * <p>
     * 核心业务逻辑：返回关联在当前入库单下的 {@link StockInItem} 明细列表引用。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；在仅查询主表列表（如 {@code selectEduStockInList}）时未装配明细，返回值为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.add}（{@code POST /stock/in}）→ {@code StockInServiceImpl.insertEduStockIn} 校验并保存明细；{@code StockInController.getInfo}（{@code GET /stock/in/{inId}}）序列化详情响应。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，列表内容对应 {@code edu_stock_in_item} 表及联查 {@code edu_goods}。</li>
     *   <li>返回流向：在新增入库时流向库存累加逻辑与批量明细插入；在详情查询时序列化为前端明细表格数据。</li>
     * </ul>
     *
     * @return 入库明细列表 {@code List<StockInItem>}，未装配或未传入时可能为 {@code null}
     */
    public java.util.List<StockInItem> getItemList() {
        return itemList;
    }

    /**
     * 设置入库单明细集合
     * <p>
     * 核心业务逻辑：将入库明细列表绑定到当前入库单主实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null} 或空集合（业务非空校验在 {@code StockInServiceImpl.insertEduStockIn} 中执行）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.add} 请求体 Jackson 反序列化；{@code StockInController.getInfo} → {@code StockInServiceImpl.selectEduStockInByInId} 查询 {@code StockInItemMapper.selectItemsByInId} 后回填。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，数据最终在新增流程中批量写入 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：无返回值，供后续新增持久化或详情接口返回使用。</li>
     * </ul>
     *
     * @param itemList 入库单明细项列表
     */
    public void setItemList(java.util.List<StockInItem> itemList) {
        this.itemList = itemList;
    }

    /**
     * 获取入库单计算总金额
     * <p>
     * 核心业务逻辑：返回内存中保存的入库总金额。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；列表查询未汇总金额时返回 {@code null}，详情查询正常返回 {@link java.math.BigDecimal}（最小为 {@code 0}）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo}（详情 JSON 序列化）、{@code DoupiScreenController}（读取近期入库金额字段）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，金额由 {@code StockInServiceImpl.selectEduStockInByInId} 汇总 {@code edu_stock_in_item.amount} 或回退 {@code edu_stock_in.declared_amount}。</li>
     *   <li>返回流向：输出至前端详情页展示或大屏流水数据。</li>
     * </ul>
     *
     * @return 入库总金额（元），未汇总计算时可能为 {@code null}
     */
    public java.math.BigDecimal getTotalAmount() {
        return totalAmount;
    }

    /**
     * 设置入库单计算总金额
     * <p>
     * 核心业务逻辑：写入由明细汇总或历史确认金额兜底计算得到的总金额。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null} 或 {@code BigDecimal.ZERO}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.getInfo} → {@code StockInServiceImpl.selectEduStockInByInId} 在加载完明细后计算并回填本字段。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅内存赋值，不直接持久化至数据库。</li>
     *   <li>返回流向：无返回值，随 {@link StockIn} 详情对象返回给前端。</li>
     * </ul>
     *
     * @param totalAmount 入库单总金额（元）
     */
    public void setTotalAmount(java.math.BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    /**
     * 设置入库单主键ID
     * <p>
     * 核心业务逻辑：将入库单主键 ID 写入实体属性（新增时由 MyBatis {@code useGeneratedKeys="true"} 自动回填）。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增前为 {@code null}，修改/作废时应为有效正整数。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInMapper.insertEduStockIn} 自增主键回填、{@code StockInMapper.xml} 查询映射、{@code StockInServiceImpl.cancelEduStockIn} 构造更新条件对象及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.in_id} 主键列。</li>
     *   <li>返回流向：无返回值，回填后的 {@code inId} 随后用于绑定入库明细的 {@code item.setInId(stockIn.getInId())}。</li>
     * </ul>
     *
     * @param inId 入库单主键 ID
     */
    public void setInId(Long inId) 
    {
        this.inId = inId;
    }

    /**
     * 获取入库单主键ID
     * <p>
     * 核心业务逻辑：返回当前入库单的主键唯一标识。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未持久化前可能为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（读取自增后的 {@code inId} 写入各明细行）、{@code StockInMapper.updateEduStockIn}（作为 {@code WHERE in_id = #{inId}} 条件）、{@code DoupiScreenController}（排序与封装流水 {@code id}）、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.in_id}。</li>
     *   <li>返回流向：流向明细表外键关联、主表更新条件及前端列表行主键。</li>
     * </ul>
     *
     * @return 入库单主键 ID，未入库前可能为 {@code null}
     */
    public Long getInId() 
    {
        return inId;
    }

    /**
     * 设置入库单号
     * <p>
     * 核心业务逻辑：将入库单号写入当前实体属性。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增业务中由服务端强制覆盖生成，不依赖前端传入值。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（调用 {@code stockSeqService.generateNo("RK")} 后赋值）、MyBatis {@code StockInResult} 映射及查询条件绑定。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应持久化字段 {@code edu_stock_in.in_no}（受唯一索引 {@code uk_in_no} 约束）。</li>
     *   <li>返回流向：无返回值，随实体插入数据库或回传前端。</li>
     * </ul>
     *
     * @param inNo 入库单号（格式通常为 {@code RK+yyyyMMdd+3位流水号}，最大长度 30）
     */
    public void setInNo(String inNo) 
    {
        this.inNo = inNo;
    }

    /**
     * 获取入库单号
     * <p>
     * 核心业务逻辑：返回当前入库单业务编号。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未生成或未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInMapper.xml}（列表模糊搜索与插入/更新参数绑定）、{@code DoupiScreenController}（大屏近期流水及验收动态文案）、{@code StockInController} 响应与 Excel 导出、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：映射表列 {@code edu_stock_in.in_no}。</li>
     *   <li>返回流向：返回至 SQL 过滤条件、前端台账展示及导出文件。</li>
     * </ul>
     *
     * @return 入库单号字符串，未赋值时可能为 {@code null}
     */
    public String getInNo() 
    {
        return inNo;
    }

    /**
     * 设置入库类型
     * <p>
     * 核心业务逻辑：设置入库单类型编码（或前端提交的待规范化中文类型描述）。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；若传入中文（如“采购入库”）或空串，后续在 {@code StockInServiceImpl.insertEduStockIn} 中通过 {@code normalizeInType} 转为标准单字符编码。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求反序列化、{@code StockInServiceImpl.insertEduStockIn}（写入规范化后的编码）、MyBatis 查询映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应数据库列 {@code edu_stock_in.in_type}（{@code CHAR(1)}）。</li>
     *   <li>返回流向：无返回值，供后续采购供应商校验与持久化使用。</li>
     * </ul>
     *
     * @param inType 入库类型（标准值：{@code "1"}-采购入库，{@code "2"}-调拨入库，{@code "3"}-其他/捐赠入库，{@code "4"}-盘盈入库）
     */
    public void setInType(String inType) 
    {
        this.inType = inType;
    }

    /**
     * 获取入库类型
     * <p>
     * 核心业务逻辑：返回当前入库单类型编码。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未设置时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（读取并规范化入库类型，判断采购入库时强校验供应商）、{@code StockInMapper.xml}（列表精确筛选及插入/更新）、{@code StockInController} 序列化/导出、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.in_type}。</li>
     *   <li>返回流向：流向业务规则校验、SQL 条件及前端表格标签渲染。</li>
     * </ul>
     *
     * @return 入库类型编码字符串，未设置时可能为 {@code null}
     */
    public String getInType() 
    {
        return inType;
    }

    /**
     * 设置供应商ID
     * <p>
     * 核心业务逻辑：将关联供应商主键 ID 写入实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；非采购入库允许为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 请求参数反序列化、MyBatis {@code StockInResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.supplier_id} 列。</li>
     *   <li>返回流向：无返回值，供 {@link #getSupplierId()} 在校验与入库持久化时读取。</li>
     * </ul>
     *
     * @param supplierId 供应商主键 ID（关联 {@code edu_supplier.supplier_id}）
     */
    public void setSupplierId(Long supplierId) 
    {
        this.supplierId = supplierId;
    }

    /**
     * 获取供应商ID
     * <p>
     * 核心业务逻辑：返回当前入库单关联的供应商主键 ID。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；调拨/盘盈/其他入库时通常返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（当 {@code "1".equals(inType)} 时校验非空，否则抛 {@code ServiceException}）、{@code StockInMapper.xml}（条件筛选与增改字段绑定）、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.supplier_id}，查询时用于左连接 {@code edu_supplier}。</li>
     *   <li>返回流向：用于业务合法性检查、数据库存取及前端表单回显。</li>
     * </ul>
     *
     * @return 供应商主键 ID，非采购入库或未指定时为 {@code null}
     */
    public Long getSupplierId() 
    {
        return supplierId;
    }

    /**
     * 设置入库时间
     * <p>
     * 核心业务逻辑：设置入库单的业务入库时间。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增入库若调用方传入 {@code null}，{@code StockInServiceImpl.insertEduStockIn} 会自动填充当前系统时间 {@code DateUtils.getNowDate()}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 按 {@code yyyy-MM-dd} 反序列化前端日期、{@code StockInServiceImpl.insertEduStockIn} 兜底填充默认时间、MyBatis {@code StockInResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.in_time} 列（{@code DATETIME} 非空）。</li>
     *   <li>返回流向：无返回值，随实体写入数据库或返回前端。</li>
     * </ul>
     *
     * @param inTime 入库业务日期时间对象
     */
    public void setInTime(Date inTime) 
    {
        this.inTime = inTime;
    }

    /**
     * 获取入库时间
     * <p>
     * 核心业务逻辑：返回当前入库单的业务入库时间。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（判空兜底填充当前时间）、{@code StockInMapper.xml}（写入/更新列值）、{@code DoupiScreenController}（优先取 {@code inTime} 格式化大屏入库日期，空则回退 {@code createTime}）、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.in_time}。</li>
     *   <li>返回流向：返回至 JSON 序列化（按 {@code yyyy-MM-dd}）、Excel 导出及大屏动态时间显示。</li>
     * </ul>
     *
     * @return 入库业务日期时间对象，未设置时可能为 {@code null}
     */
    public Date getInTime() 
    {
        return inTime;
    }

    /**
     * 设置经办人名称
     * <p>
     * 核心业务逻辑：将入库单经办人名称快照写入实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增入库若传入空串或 {@code null}，下游业务层会自动从当前登录会话用户昵称补全。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Jackson 反序列化、{@code StockInServiceImpl.insertEduStockIn}（自动填充当前登录用户昵称）、MyBatis {@code StockInResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.operator}（{@code VARCHAR(50)} 非空）。</li>
     *   <li>返回流向：无返回值，随实体入库留存历史经办人名称快照。</li>
     * </ul>
     *
     * @param operator 经办人名称或查询模糊关键字
     */
    public void setOperator(String operator) 
    {
        this.operator = operator;
    }

    /**
     * 获取经办人名称
     * <p>
     * 核心业务逻辑：返回当前入库单记录的经办人名称。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（判空后补全）、{@code StockInMapper.xml}（列表 {@code operator LIKE} 模糊检索与增改参数绑定）、{@code StockInController} 列表/导出响应、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.operator}。</li>
     *   <li>返回流向：流向 SQL 查询条件、Excel 导出列及前端列表展示。</li>
     * </ul>
     *
     * @return 经办人名称字符串，未设置时可能为 {@code null}
     */
    public String getOperator() 
    {
        return operator;
    }

    /**
     * 设置经办人用户ID
     * <p>
     * 核心业务逻辑：将经办人关联的系统用户主键 {@code user_id} 写入实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增入库时若为 {@code null}，由 {@code StockInServiceImpl.insertEduStockIn} 填充 {@code SecurityUtils.getUserId()}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（注入登录态用户 ID）、MyBatis {@code StockInResult} 映射、Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.operator_id} 列。</li>
     *   <li>返回流向：无返回值，持久化后用于关联 {@code sys_user} 查询实时昵称。</li>
     * </ul>
     *
     * @param operatorId 经办人系统用户 ID（关联 {@code sys_user.user_id}）
     */
    public void setOperatorId(Long operatorId) 
    {
        this.operatorId = operatorId;
    }

    /**
     * 获取经办人用户ID
     * <p>
     * 核心业务逻辑：返回经办人对应的系统用户主键 ID。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；早期历史数据或未绑定登录用户时可能返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（判空兜底注入）、{@code StockInMapper.xml}（插入/更新绑定）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.operator_id}。</li>
     *   <li>返回流向：写入数据库或随详情 JSON 返回前端。</li>
     * </ul>
     *
     * @return 经办人用户 ID，未绑定用户时可能为 {@code null}
     */
    public Long getOperatorId() 
    {
        return operatorId;
    }

    /**
     * 设置经办人昵称（联表展示字段）
     * <p>
     * 核心业务逻辑：将联表 {@code sys_user.nick_name} 查出的经办人实时昵称写入当前实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；当 {@code operator_id} 为空或对应用户被清理时传入 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInResult} 结果集映射（在 {@code StockInMapper.xml} 中通过 {@code LEFT JOIN sys_user u ON i.operator_id = u.user_id} 读取 {@code u.nick_name}）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：仅内存展示字段，不对应 {@code edu_stock_in} 物理表列。</li>
     *   <li>返回流向：无返回值，随查询结果序列化返回给前端展示。</li>
     * </ul>
     *
     * @param operatorNickName 经办人系统用户昵称
     */
    public void setOperatorNickName(String operatorNickName) 
    {
        this.operatorNickName = operatorNickName;
    }

    /**
     * 获取经办人昵称（联表展示字段）
     * <p>
     * 核心业务逻辑：返回联表查询得到的经办人用户昵称。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未关联 {@code operatorId} 时返回 {@code null}（前端可回退展示 {@code operator} 快照）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController.list} 与 {@code StockInController.getInfo} 的 Jackson JSON 序列化器。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无直接数据库操作，其值源自 {@code sys_user.nick_name}。</li>
     *   <li>返回流向：输出至前端入库单列表与详情界面展示。</li>
     * </ul>
     *
     * @return 经办人昵称，未关联或未联表查询时可能为 {@code null}
     */
    public String getOperatorNickName() 
    {
        return operatorNickName;
    }

    /**
     * 设置入库单状态
     * <p>
     * 核心业务逻辑：更新实体中的入库单状态编码。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；状态流转合法性（如禁止直接作废 {@code "0"} 与重复作废 {@code "2"}）由 {@code StockInServiceImpl.cancelEduStockIn} 校验。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（初始化为 {@code "1"}）、{@code StockInServiceImpl.cancelEduStockIn}（更新为 {@code "2"}）、MyBatis {@code StockInResult} 映射及查询条件绑定。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.status} 列（{@code CHAR(1)}）。</li>
     *   <li>返回流向：无返回值，随实体持久化状态变更。</li>
     * </ul>
     *
     * @param status 入库单状态编码（{@code "0"}-历史进货待核实，{@code "1"}-正常，{@code "2"}-已作废）
     */
    public void setStatus(String status) 
    {
        this.status = status;
    }

    /**
     * 获取入库单状态
     * <p>
     * 核心业务逻辑：返回当前入库单状态编码。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.cancelEduStockIn}（拦截 {@code "2"} 重复作废与 {@code "0"} 历史待核实单据）、{@code StockInServiceImpl.deleteEduStockInByInId}（判断是否需要回退库存）、{@code StockInMapper.xml}（状态筛选与增改字段绑定）、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.status}。</li>
     *   <li>返回流向：流向作废/删除状态机校验、SQL 参数及前端状态标签展示。</li>
     * </ul>
     *
     * @return 状态编码字符串（{@code "0"}/{@code "1"}/{@code "2"}），未赋值时可能为 {@code null}
     */
    public String getStatus() 
    {
        return status;
    }

    /**
     * 设置逻辑删除标志
     * <p>
     * 核心业务逻辑：将逻辑删除状态标识写入当前实体。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；新增入库单由业务层强制设为 {@code "0"}，逻辑删除由 Mapper SQL 直接置为 {@code "2"}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.insertEduStockIn}（设为 {@code "0"}）、MyBatis {@code StockInResult} 映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.del_flag} 列（{@code CHAR(1)}）。</li>
     *   <li>返回流向：无返回值，随实体保存至数据库。</li>
     * </ul>
     *
     * @param delFlag 删除标志（{@code "0"}-正常未删除，{@code "2"}-已逻辑删除）
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志
     * <p>
     * 核心业务逻辑：返回当前入库单的逻辑删除标识。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInMapper.xml}（插入/更新语句读取字段值）、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.del_flag}。</li>
     *   <li>返回流向：随实体序列化或在日志打印中体现删除状态。</li>
     * </ul>
     *
     * @return 删除标志字符串（{@code "0"} 或 {@code "2"}），未设置时可能为 {@code null}
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 获取历史进货确认的总箱数（待核实）
     * <p>
     * 核心业务逻辑：返回历史进货补录/导入时记录的确认箱数。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；常规在线新增入库单不填此字段，返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInController} 列表/详情 JSON 序列化与 Excel 导出（列“确认箱数(待核实)”）、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.declared_package_count}。</li>
     *   <li>返回流向：展示于后台台账及导出表格，供纸型核实与历史账目对账参考。</li>
     * </ul>
     *
     * @return 历史进货确认箱数，常规入库单为 {@code null}
     */
    public Integer getDeclaredPackageCount() {
        return declaredPackageCount;
    }

    /**
     * 设置历史进货确认的总箱数（待核实）
     * <p>
     * 核心业务逻辑：写入历史进货确认的箱数数值。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInResult} 映射、Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.declared_package_count} 列。</li>
     *   <li>返回流向：无返回值，供查询展示与主表增改 SQL 读取。</li>
     * </ul>
     *
     * @param declaredPackageCount 历史进货确认总箱数
     */
    public void setDeclaredPackageCount(Integer declaredPackageCount) {
        this.declaredPackageCount = declaredPackageCount;
    }

    /**
     * 获取历史进货确认的总金额
     * <p>
     * 核心业务逻辑：返回历史进货补录/导入时记录的确认总金额。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段读取方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；常规入库单通过明细实时汇总，此字段可能为 {@code null}；历史待核实单据无明细时由业务层兜底读取。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockInServiceImpl.selectEduStockInByInId}（当 {@code itemList} 为空时回退将其赋值给 {@code totalAmount}）、{@code StockInController} 导出/响应序列化、{@link #toString()}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.declared_amount}。</li>
     *   <li>返回流向：流向详情总金额兜底计算及 Excel 导出列“确认总金额(元)”。</li>
     * </ul>
     *
     * @return 历史进货确认总金额（元），未填写时为 {@code null}
     */
    public java.math.BigDecimal getDeclaredAmount() {
        return declaredAmount;
    }

    /**
     * 设置历史进货确认的总金额
     * <p>
     * 核心业务逻辑：写入历史进货确认总金额。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯字段赋值方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；允许传入 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockInResult} 映射、Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应 {@code edu_stock_in.declared_amount} 列（{@code DECIMAL(12, 2)}）。</li>
     *   <li>返回流向：无返回值，持久化后供详情金额兜底及导出使用。</li>
     * </ul>
     *
     * @param declaredAmount 历史进货确认总金额（元）
     */
    public void setDeclaredAmount(java.math.BigDecimal declaredAmount) {
        this.declaredAmount = declaredAmount;
    }

    /**
     * 生成入库单实体的多行调试字符串表示
     * <p>
     * 核心业务逻辑：通过 {@link ToStringBuilder}（{@link ToStringStyle#MULTI_LINE_STYLE}）依次拼接本类主表核心属性及父类 {@link BaseEntity} 中的审计/备注字段，输出便于日志排查的键值对文本。
     * <p>
     * 事务 / 权限 / 参数校验说明：纯对象格式化方法，不涉及 {@code @Transactional}、权限校验注解及参数校验注解。
     * <p>
     * 异常与边界处理：不抛出异常；字段值为 {@code null} 时由 {@code ToStringBuilder} 安全格式化为 {@code <null>}，且刻意未拼接 {@code itemList} 等集合扩展字段以避免大列表日志膨胀。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Java 运行时日志打印、调试断点预览或 {@code @Log} 审计切面（若直接打印参数对象）。</li>
     *   <li>内部依赖：{@link ToStringBuilder}、{@link ToStringStyle#MULTI_LINE_STYLE}、本类各 getter 及父类 {@link BaseEntity} 的 {@code getRemark}/{@code getCreateBy}/{@code getCreateTime}/{@code getUpdateBy}/{@code getUpdateTime}。</li>
     *   <li>下游交互：无数据库或外部服务调用。</li>
     *   <li>返回流向：返回格式化后的多行字符串供调用方记录日志或控制台输出。</li>
     * </ul>
     *
     * @return 包含入库单主表核心字段与基础审计字段的多行格式字符串
     */
    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("inId", getInId())
            .append("inNo", getInNo())
            .append("inType", getInType())
            .append("supplierId", getSupplierId())
            .append("inTime", getInTime())
            .append("operator", getOperator())
            .append("remark", getRemark())
            .append("status", getStatus())
            .append("declaredPackageCount", getDeclaredPackageCount())
            .append("declaredAmount", getDeclaredAmount())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
