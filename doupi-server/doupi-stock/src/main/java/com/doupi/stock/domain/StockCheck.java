package com.doupi.stock.domain;

import java.util.Date;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 库存盘点单主表实体类（对应数据库表 {@code edu_stock_check}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据实体与传输模型层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>映射数据库盘点主表 {@code edu_stock_check} 的业务字段，同时继承 {@link BaseEntity} 获得审计字段（{@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}、{@code remark}）与动态查询参数容器 {@code params}。</li>
 *   <li>兼具前后端交互传输对象（DTO/VO）职责：在分页筛选时承载查询条件（含 {@code params.beginTime}/{@code params.endTime}），在新建提交与详情查看时通过 {@code itemList} 聚合 {@link StockCheckItem} 盘点明细集合。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>{@link BaseEntity}：提供 {@code Serializable} 序列化支持、基础审计字段及 {@code params} 扩展参数映射。</li>
 *   <li>{@link Excel}（{@code com.doupi.common.annotation.Excel}）：配合 {@code ExcelUtil} 实现盘点主表字段的 Excel 导出与字典值转换。</li>
 *   <li>{@link JsonFormat}（Jackson）：规范 {@code checkTime} 在 HTTP JSON 报文中的 {@code yyyy-MM-dd HH:mm:ss} 格式化与反序列化。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>用于学校行政与仓库管理中的全量盘点（{@code checkType="1"}）或按分类盘点（{@code checkType="2"}）业务单据流转。</li>
 *   <li>支撑盘点单创建（初始状态 {@code "1"} 待审核）、详情回显、审核生效（状态流转为 {@code "2"} 并校准库存）、作废（状态流转为 {@code "3"}）及逻辑删除（{@code delFlag="2"}）。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockCheckController}（在 {@code list}、{@code export}、{@code getInfo}、{@code add}、{@code edit} 接口中作为请求参数/请求体或响应载体）</li>
 *       <li>{@code com.doupi.stock.service.IStockCheckService} 及实现类 {@code com.doupi.stock.service.impl.StockCheckServiceImpl}</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>聚合子实体 {@link StockCheckItem}（通过 {@code itemList} 关联盘点明细）</li>
 *       <li>持久化映射接口 {@code com.doupi.stock.mapper.StockCheckMapper} 及其 XML {@code StockCheckMapper.xml}（操作表 {@code edu_stock_check}）</li>
 *     </ol>
 *   </li>
 * </ul>
 */
public class StockCheck extends BaseEntity
{
    /** Java 序列化版本标识（确保跨进程/缓存反序列化兼容性） */
    private static final long serialVersionUID = 1L;

    /** 盘点单主键 ID（对应表字段：edu_stock_check.check_id，自增主键） */
    private Long checkId;

    /** 盘点单号（对应表字段：edu_stock_check.check_no，新增时由 StockSeqService 按 PD+yyyyMMdd+3位流水号 生成） */
    @Excel(name = "盘点单号")
    private String checkNo;

    /** 盘点类型（对应表字段：edu_stock_check.check_type；字典值：1-全量盘点，2-按分类盘点） */
    @Excel(name = "盘点类型", readConverterExp = "1=全量,2=按分类")
    private String checkType;

    /** 物品分类编码（对应表字段：edu_stock_check.category；字典值：1-教师办公用品，2-学生教材，3-文印耗材；全量盘点时可为空） */
    @Excel(name = "物品分类", readConverterExp = "1=教师办公用品,2=学生教材,3=文印耗材")
    private String category;

    /** 盘点时间（对应表字段：edu_stock_check.check_time；新增未传时服务端默认取当前时间） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "盘点时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date checkTime;

    /** 经办人用户名（对应表字段：edu_stock_check.operator；新增未填时 Controller 自动填充当前登录用户名） */
    @Excel(name = "经办人")
    private String operator;

    /** 盘点单状态（对应表字段：edu_stock_check.status；枚举值：1-待审核，2-已审核，3-已作废） */
    @Excel(name = "状态", readConverterExp = "1=待审核,2=已审核,3=已作废")
    private String status;

    /** 逻辑删除标志（对应表字段：edu_stock_check.del_flag；枚举值：0-正常，2-已删除） */
    private String delFlag;

    /** 盘点明细列表（非数据库表字段，聚合子表 edu_stock_check_item 记录，用于新增提交与详情返回） */
    private List<StockCheckItem> itemList;

    /**
     * 获取盘点单主键 ID
     * <p>
     * 业务逻辑：直接读取实体主键值 {@code checkId}，无计算或状态变更；POJO 属性访问方法不涉及事务（无 {@code @Transactional}）、权限校验与参数校验。
     * <p>
     * 边界说明：新建盘点单尚未落库前返回 {@code null}，插入主表后由 MyBatis {@code useGeneratedKeys="true"} 自动回填。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}（回填后读取主键绑定明细）、{@code StockCheckMapper.xml}（{@code updateEduStockCheck} WHERE 条件）及 Jackson/Excel 序列化。</li>
     *   <li>内部依赖：无（直接返回成员字段 {@code checkId}）。</li>
     *   <li>下游交互：读取结果传递给明细实体 {@code StockCheckItem.setCheckId} 或返回前端 JSON。</li>
     *   <li>返回流向：流向盘点明细外键关联及前端盘点单主键标识（列表勾选、详情查看、审核、作废）。</li>
     * </ul>
     *
     * @return 盘点单主键 ID（未持久化时可能为 {@code null}）
     */
    public Long getCheckId() {
        return checkId;
    }

    /**
     * 设置盘点单主键 ID
     * <p>
     * 业务逻辑：将传入的 {@code checkId} 赋值给实体字段；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许传入 {@code null}；MyBatis 执行 {@code insertEduStockCheck} 后会自动调用本方法回填数据库自增主键。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：MyBatis {@code StockCheckMapper.xml}（结果映射与主键回填）、{@code StockCheckServiceImpl.auditEduStockCheck}/{@code cancelEduStockCheck}（构造更新对象）及 Jackson 反序列化。</li>
     *   <li>内部依赖：无（直接写入成员字段 {@code checkId}）。</li>
     *   <li>下游交互：无数据库直连，赋值后供 {@code StockCheckMapper.updateEduStockCheck} 条件匹配使用。</li>
     *   <li>返回流向：无返回值（{@code void}），更新当前 {@link StockCheck} 实例状态。</li>
     * </ul>
     *
     * @param checkId 盘点单主键 ID（对应 {@code edu_stock_check.check_id}，更新场景下应为有效非空主键）
     */
    public void setCheckId(Long checkId) {
        this.checkId = checkId;
    }

    /**
     * 获取盘点单号
     * <p>
     * 业务逻辑：读取盘点单业务编号 {@code checkNo}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新建提交前可能为 {@code null}，由服务端统一生成后填充；可能为模糊查询关键字或完整单号。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckMapper.xml}（{@code selectEduStockCheckList} 模糊检索及插入/更新动态 SQL）、{@code ExcelUtil} 导出及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：绑定至 MyBatis 参数 {@code #{checkNo}} 或输出至前端/Excel。</li>
     *   <li>返回流向：流向数据库查询条件、写入字段或前端盘点列表单号列展示。</li>
     * </ul>
     *
     * @return 盘点单号（格式通常为 {@code PD+yyyyMMdd+3位流水号}，未赋值时为 {@code null}）
     */
    public String getCheckNo() {
        return checkNo;
    }

    /**
     * 设置盘点单号
     * <p>
     * 业务逻辑：设置盘点单业务编号 {@code checkNo}；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增盘点单时即使前端传入该值，也会被 {@code StockCheckServiceImpl.insertEduStockCheck} 调用 {@code stockSeqService.generateNo("PD")} 覆写。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}、MyBatis 结果映射及 Spring MVC 查询参数绑定。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无外部交互，供后续持久化和序列化读取。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code checkNo} 字段。</li>
     * </ul>
     *
     * @param checkNo 盘点单号（列表查询时可为模糊匹配子串，落库时由服务端生成）
     */
    public void setCheckNo(String checkNo) {
        this.checkNo = checkNo;
    }

    /**
     * 获取盘点类型
     * <p>
     * 业务逻辑：返回盘点范围类型编码；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：未设置时返回 {@code null}；Excel 导出时通过 {@code @Excel(readConverterExp = "1=全量,2=按分类")} 自动翻译。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckMapper.xml}（列表筛选与插入/更新）、{@code ExcelUtil} 导出及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：绑定至 {@code edu_stock_check.check_type} 读写。</li>
     *   <li>返回流向：用于前端盘点类型标签渲染与列表精确筛选。</li>
     * </ul>
     *
     * @return 盘点类型编码（{@code "1"}=全量盘点，{@code "2"}=按分类盘点，未设置时为 {@code null}）
     */
    public String getCheckType() {
        return checkType;
    }

    /**
     * 设置盘点类型
     * <p>
     * 业务逻辑：设置盘点类型编码；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许传入 {@code null}（如部分更新场景仅更新状态时保持为空，跳过动态 SQL 更新）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 请求参数/JSON 反序列化、MyBatis {@code StockCheckResult} 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckMapper.xml} 持久化至 {@code edu_stock_check.check_type}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code checkType} 字段。</li>
     * </ul>
     *
     * @param checkType 盘点类型编码（{@code "1"}=全量，{@code "2"}=按分类）
     */
    public void setCheckType(String checkType) {
        this.checkType = checkType;
    }

    /**
     * 获取物品分类编码
     * <p>
     * 业务逻辑：读取盘点单关联的物资分类编码；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：当 {@code checkType="1"}（全量盘点）时本字段通常为 {@code null} 或空串；导出时由 {@code @Excel} 表达式转为中文分类名称。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckMapper.xml}（条件查询、新增/修改 SQL）、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应数据表字段 {@code edu_stock_check.category}。</li>
     *   <li>返回流向：返回给前端展示盘点分类或作为数据库筛选条件。</li>
     * </ul>
     *
     * @return 物品分类编码（{@code "1"}=教师办公用品，{@code "2"}=学生教材，{@code "3"}=文印耗材，全量盘点时可为 {@code null}）
     */
    public String getCategory() {
        return category;
    }

    /**
     * 设置物品分类编码
     * <p>
     * 业务逻辑：设置盘点单针对的物品分类编码；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许为 {@code null}；在 {@code StockCheckMapper.xml} 中只要非 {@code null} 即可参与插入与更新。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：Spring MVC 参数绑定/JSON 反序列化、MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_stock_check.category}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code category} 字段。</li>
     * </ul>
     *
     * @param category 物品分类编码（{@code "1"}=教师办公用品，{@code "2"}=学生教材，{@code "3"}=文印耗材）
     */
    public void setCategory(String category) {
        this.category = category;
    }

    /**
     * 获取盘点时间
     * <p>
     * 业务逻辑：读取盘点业务发生时间；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增盘点单时若未传入，{@code StockCheckServiceImpl.insertEduStockCheck} 会判断 {@code getCheckTime() == null} 后自动兜底为当前时间。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}、{@code StockCheckMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应数据表字段 {@code edu_stock_check.check_time}。</li>
     *   <li>返回流向：经 {@code @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")} 格式化后输出至管理后台或 Excel。</li>
     * </ul>
     *
     * @return 盘点时间 {@link Date} 对象（未设置时为 {@code null}）
     */
    public Date getCheckTime() {
        return checkTime;
    }

    /**
     * 设置盘点时间
     * <p>
     * 业务逻辑：设置盘点业务时间；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许为 {@code null}（新增时交由 Service 填充默认时间，更新时为空则保持原库值不变）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}、Jackson 反序列化及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckMapper.xml} 写入 {@code edu_stock_check.check_time}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code checkTime} 字段。</li>
     * </ul>
     *
     * @param checkTime 盘点时间（JSON 传入格式应符合 {@code yyyy-MM-dd HH:mm:ss}）
     */
    public void setCheckTime(Date checkTime) {
        this.checkTime = checkTime;
    }

    /**
     * 获取盘点经办人
     * <p>
     * 业务逻辑：读取盘点单经办人用户名/姓名；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：在 {@code StockCheckController.add} 中会校验 {@code getOperator() == null || trim().isEmpty()}，为空时以当前登录用户名兜底。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.add}、{@code StockCheckMapper.xml}（模糊查询与插入/更新）、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应数据表字段 {@code edu_stock_check.operator}。</li>
     *   <li>返回流向：用于后端空值兜底判断、SQL 过滤及前端/Excel 经办人列展示。</li>
     * </ul>
     *
     * @return 经办人用户名或姓名（查询/未填场景下可能为 {@code null}）
     */
    public String getOperator() {
        return operator;
    }

    /**
     * 设置盘点经办人
     * <p>
     * 业务逻辑：赋值盘点经办人信息；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许传入 {@code null} 或空串，新增接口会在 Controller 层自动补齐当前操作账号。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.add}（兜底设置 {@code getUsername()}）、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_stock_check.operator}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code operator} 字段。</li>
     * </ul>
     *
     * @param operator 经办人用户名或姓名（列表筛选时支持模糊匹配）
     */
    public void setOperator(String operator) {
        this.operator = operator;
    }

    /**
     * 获取盘点单状态
     * <p>
     * 业务逻辑：读取盘点单审核状态编码；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：审核（{@code auditEduStockCheck}）与作废（{@code cancelEduStockCheck}）前会强制校验状态必须为 {@code "1"}（待审核），非 {@code "1"} 时抛出 {@code ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.auditEduStockCheck}/{@code cancelEduStockCheck}（状态机前置校验）、{@code StockCheckMapper.xml}、{@code ExcelUtil} 及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应数据表字段 {@code edu_stock_check.status}。</li>
     *   <li>返回流向：决定单据是否允许审核/作废，并供前端展示状态标签（待审核/已审核/已作废）。</li>
     * </ul>
     *
     * @return 盘点单状态编码（{@code "1"}=待审核，{@code "2"}=已审核，{@code "3"}=已作废，未设置时为 {@code null}）
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置盘点单状态
     * <p>
     * 业务逻辑：赋值盘点单状态编码；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增盘点单时由 {@code StockCheckServiceImpl.insertEduStockCheck} 强制置为 {@code "1"}，防止前端越权直设已审核状态。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}/{@code auditEduStockCheck}/{@code cancelEduStockCheck}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持久化至 {@code edu_stock_check.status}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code status} 字段。</li>
     * </ul>
     *
     * @param status 盘点单状态编码（{@code "1"}=待审核，{@code "2"}=已审核，{@code "3"}=已作废）
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取逻辑删除标志
     * <p>
     * 业务逻辑：读取盘点单逻辑删除状态；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：列表查询固定在 SQL 中过滤 {@code del_flag = '0'}，删除接口仅将标志更新为 {@code "2"} 而不物理移除记录。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckMapper.xml}（{@code insertEduStockCheck}、{@code updateEduStockCheck}）及 Jackson 序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：对应数据表字段 {@code edu_stock_check.del_flag}。</li>
     *   <li>返回流向：写入数据库或随详情对象返回。</li>
     * </ul>
     *
     * @return 删除标志（{@code "0"}=正常，{@code "2"}=逻辑删除，未设置时为 {@code null}）
     */
    public String getDelFlag() {
        return delFlag;
    }

    /**
     * 设置逻辑删除标志
     * <p>
     * 业务逻辑：赋值逻辑删除标志；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：新增盘点单时由 {@code StockCheckServiceImpl.insertEduStockCheck} 强制初始化为 {@code "0"}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}、MyBatis 结果映射及 Jackson 反序列化。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：供 {@code StockCheckMapper.xml} 写入 {@code edu_stock_check.del_flag}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code delFlag} 字段。</li>
     * </ul>
     *
     * @param delFlag 删除标志（{@code "0"}=正常，{@code "2"}=已删除）
     */
    public void setDelFlag(String delFlag) {
        this.delFlag = delFlag;
    }

    /**
     * 获取盘点明细列表
     * <p>
     * 业务逻辑：返回挂接在本盘点单下的 {@link StockCheckItem} 集合；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：分页列表查询（{@code list}）不会加载明细，此时返回 {@code null}；新增盘点单时若返回 {@code null} 或空集合，{@code StockCheckServiceImpl.insertEduStockCheck} 会抛出 {@code ServiceException("盘点明细列表不能为空！")}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.insertEduStockCheck}（校验非空并逐行计算差异、批量落库）及详情接口 Jackson 序列化。</li>
     *   <li>内部依赖：关联实体 {@link StockCheckItem}。</li>
     *   <li>下游交互：经 Service 遍历后调用 {@code StockCheckItemMapper.batchInsertCheckItems} 写入表 {@code edu_stock_check_item}。</li>
     *   <li>返回流向：用于前端盘点详情弹窗渲染盘点物品明细表，或作为新增事务的数据来源。</li>
     * </ul>
     *
     * @return 盘点明细列表 {@code List<StockCheckItem>}（未装配明细时为 {@code null}）
     */
    public List<StockCheckItem> getItemList() {
        return itemList;
    }

    /**
     * 设置盘点明细列表
     * <p>
     * 业务逻辑：将查询出的或前端提交的 {@link StockCheckItem} 集合装配到盘点主表对象；不涉及事务、权限校验与参数校验。
     * <p>
     * 边界说明：允许传入空列表或 {@code null}；详情查询 {@code selectEduStockCheckByCheckId} 会在主表存在时调用本方法装配子表明细。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckServiceImpl.selectEduStockCheckByCheckId}（详情查询装配子表数据）、{@code StockCheckController.add}（Jackson 反序列化前端请求体明细数组）。</li>
     *   <li>内部依赖：关联实体 {@link StockCheckItem}。</li>
     *   <li>下游交互：无直接数据库操作，装配后供详情接口返回或新增接口落库。</li>
     *   <li>返回流向：无返回值（{@code void}），更新实例 {@code itemList} 引用。</li>
     * </ul>
     *
     * @param itemList 盘点明细对象集合
     */
    public void setItemList(List<StockCheckItem> itemList) {
        this.itemList = itemList;
    }
}
