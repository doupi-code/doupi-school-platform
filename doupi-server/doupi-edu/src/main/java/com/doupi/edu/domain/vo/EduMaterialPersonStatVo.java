package com.doupi.edu.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import com.doupi.common.annotation.Excel;

/**
 * 个人（教师/学生/班级公用）物资领用汇总透视视图对象（VO）
 * <p>
 * <b>所属分层：</b>Entity/Domain/DTO/VO（报表视图对象层）<br>
 * <b>所属模块：</b>doupi-edu（教务管理模块 - 日常物资领退统计分析）<br>
 * <b>核心职责：</b>封装按「领用对象类型（target_type）+ 领用人姓名（target_name）」维度聚合的物资净领用汇总指标与摘要清单，
 * 用于管理后台个人维度的领用统计分页展示、个人对账单 Excel 导出以及全维度综合审计报表 Sheet 3 的汇总列渲染。
 * </p>
 * <p>
 * <b>核心依赖组件/工具：</b>
 * <ul>
 *   <li>{@link com.doupi.common.annotation.Excel}：平台自定义 Excel 导出元信息注解，声明列名与列宽，支持通用 Excel 导出能力</li>
 *   <li>{@link EduMaterialDetailReportVo}：同包下教务物资单品明细 VO，作为 {@code itemList} 的元素类型承载前端表格下钻明细</li>
 *   <li>JDK 基础库：{@link java.io.Serializable}（支持序列化传输与缓存）、{@link java.math.BigDecimal}（精确金额估值）、{@link java.util.List}</li>
 * </ul>
 * </p>
 * <p>
 * <b>业务定位与适用场景：</b>
 * 服务于教务处对教职工办公用品、学生教材领用以及离职/退学物资核销的个人对账场景，
 * 统计口径固定排除逻辑删除（{@code del_flag != '0'}）及已撤销作废（{@code status != '0'}）的流水记录，并按净领用件数降序排列。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#getReportByPerson}（{@code GET /edu/material/report/by-person}，分页查询返回 {@code TableDataInfo}）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportByPerson}（{@code POST /edu/material/report/export/by-person}，导出单工作表个人领用对账单 Excel）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportComprehensive}（{@code POST /edu/material/report/export/comprehensive}，导出四工作表综合审计 Excel 的 Sheet 3）</li>
 *       <li>{@code com.doupi.edu.service.IEduMaterialRecordService#selectPersonStatList} 及其实现类 {@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code selectPersonStatList}、{@code buildPersonStatSheet}、{@code fillPersonBaseCells}）</li>
 *       <li>{@code com.doupi.edu.ExportAuditVerifyTest#testExcelGenerationAndMerging}（报表导出与合并单元格单元测试）</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖与数据来源：</b>
 *     <ul>
 *       <li>由 {@code com.doupi.edu.mapper.EduMaterialRecordMapper#selectPersonStatList}（映射 {@code EduMaterialRecordMapper.xml}）从 MySQL 聚合装配</li>
 *       <li>关联数据表：{@code edu_material_record}（领退主表）、{@code edu_material_record_item}（领退明细表）、{@code edu_goods}（物资主档表）、{@code edu_class}（班级表，用于回查缺失班级名称）、{@code edu_stock_in_item}（入库明细表，用于获取最新入库参考单价）</li>
 *       <li>内部组合依赖：{@link EduMaterialDetailReportVo}（用于承载可选的个人物资明细子列表）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public class EduMaterialPersonStatVo implements Serializable
{
    /** 序列化版本号，显式固定为 1L 以避免类结构变动导致反序列化失败 */
    // 显式声明固定值 1L，保障不同编译版本间序列化兼容性
    private static final long serialVersionUID = 1L;

    /**
     * 领用对象类型中文名称（如：教师、学生、班级公用、其他）
     * <p>
     * 对应数据库表达式：由 {@code edu_material_record.target_type} 经 SQL {@code CASE} 转换得到：
     * {@code '1'} → {@code '教师'}，{@code '2'} → {@code '学生'}，{@code '3'} → {@code '班级公用'}，其余值 → {@code '其他'}。
     * </p>
     */
    @Excel(name = "人员类型", width = 12)
    private String targetTypeName;

    /**
     * 领用对象类型编码
     * <p>
     * 对应数据库字段：{@code edu_material_record.target_type}。
     * 字典枚举值：{@code "1"}-教师，{@code "2"}-学生，{@code "3"}-班级公用。
     * </p>
     */
    // 未标注 @Excel：导出时展示中文 targetTypeName，此处保留原始编码用于在 buildPersonStatSheet 中拼接 targetType_targetName 聚合键
    private String targetType;

    /**
     * 领用人姓名（与 {@code targetType} 共同构成人员维度的聚合分组键）
     * <p>
     * 对应数据库字段：{@code edu_material_record.target_name}。
     * </p>
     */
    @Excel(name = "领用人姓名", width = 14)
    private String targetName;

    /**
     * 领用人所在班级或部门名称
     * <p>
     * 对应数据库表达式：{@code COALESCE(MAX(r.class_name), (SELECT class_name FROM edu_class WHERE class_id = MAX(r.class_id)), '-')}。
     * 因同一人员可能存在多笔领退记录，SQL 使用 {@code MAX} 归并代表性班级名称，无班级关联时兜底为 {@code "-"}。
     * </p>
     */
    @Excel(name = "所在班级/部门", width = 16)
    private String className;

    /**
     * 所属年级（例如：高一年级）
     * <p>
     * 对应数据库聚合表达式：{@code MAX(r.grade)}（来自 {@code edu_material_record.grade}），无年级信息时可为 {@code null}。
     * </p>
     */
    @Excel(name = "所属年级", width = 12)
    private String grade;

    /**
     * 教师任教学科或学生选科方向（例如：数学、理科）
     * <p>
     * 对应数据库聚合表达式：{@code MAX(r.subject)}（来自 {@code edu_material_record.subject}），未填写时可为 {@code null}。
     * </p>
     */
    @Excel(name = "学科/选科", width = 14)
    private String subject;

    /**
     * 个人有效领退业务单据总笔数（领用次数）
     * <p>
     * 对应数据库聚合表达式：{@code COUNT(DISTINCT r.record_id)}（来自 {@code edu_material_record.record_id}）。
     * 采用去重计数以防止主从表联查后按明细行数重复放大单据次数。
     * </p>
     */
    @Excel(name = "领用次数", width = 12)
    private Integer orderCount;

    /**
     * 个人累计净领用物资总件数
     * <p>
     * 对应数据库聚合表达式：{@code COALESCE(SUM(CASE WHEN r.record_type = '1' THEN item.quantity ELSE -item.quantity END), 0)}，
     * 来源表字段：{@code edu_material_record.record_type} 与 {@code edu_material_record_item.quantity}。
     * 业务口径：发放领取（{@code '1'}）计为正，退还回收（{@code '2'}）计为负，以反映个人当前实际净持有/消耗件数。
     * </p>
     */
    @Excel(name = "累计领用件数", width = 14)
    private Integer totalQuantity;

    /**
     * 个人领用涉及的物资品类数（不同物资 ID 去重数）
     * <p>
     * 对应数据库聚合表达式：{@code COUNT(DISTINCT item.goods_id)}（来自 {@code edu_material_record_item.goods_id}）。
     * </p>
     */
    @Excel(name = "领用品类数", width = 12)
    private Integer goodsTypesCount;

    /**
     * 个人净领用物资估算总金额（单位：人民币元）
     * <p>
     * 对应数据库计算逻辑：按单品净数量乘以 {@code edu_stock_in_item} 中对应物资最新一次入库单价
     * （{@code ORDER BY item_id DESC LIMIT 1}，无入库价按 {@code 0.00}），汇总后 {@code ROUND(..., 2)} 保留两位小数。
     * </p>
     */
    @Excel(name = "领用物资估值(元)", width = 16)
    private BigDecimal totalAmount;

    /**
     * 个人领用主要物资摘要清单
     * <p>
     * 对应数据库聚合表达式：{@code GROUP_CONCAT(DISTINCT CONCAT(COALESCE(item.goods_name, g.goods_name), '*', item.quantity, COALESCE(item.unit, g.unit, '件')) SEPARATOR '；')}。
     * 列宽设为 35 以适配多品类拼接展示。
     * </p>
     */
    @Excel(name = "主要领用清单", width = 35)
    private String goodsSummary;

    /**
     * 个人领用明细子列表（预留用于前端表格行展开下钻展示）
     * <p>
     * 无直接对应的数据库列；在 {@code EduMaterialRecordMapper#selectPersonStatList} 直接查询时为 {@code null}。
     * Excel 导出时由 {@code EduMaterialRecordServiceImpl#buildPersonStatSheet} 另查 {@code selectPersonGoodsItemsList} 按 {@code targetType_targetName} 聚合实现跨行合并单元格。
     * </p>
     */
    // 未标注 @Excel：个人对账单 Excel 通过 Apache POI 定制合并单元格渲染，不经通用注解平铺集合字段
    private List<EduMaterialDetailReportVo> itemList;

    /**
     * 获取领用对象类型中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解，权限控制由上游 Controller 完成。
     * 边界情况：未赋值时返回 {@code null}，{@code fillPersonBaseCells} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 0 列）、Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-person}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回人员类型展示文本用于 Excel 对账单与前端列表列渲染</li>
     * </ul>
     * </p>
     *
     * @return 人员类型中文名称（教师/学生/班级公用/其他），未赋值时为 {@code null}
     */
    public String getTargetTypeName() { return targetTypeName; }

    /**
     * 设置领用对象类型中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串，不做字典合法性校验。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code targetTypeName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param targetTypeName 领用对象类型中文名称（如「教师」「学生」「班级公用」）
     */
    public void setTargetTypeName(String targetTypeName) { this.targetTypeName = targetTypeName; }

    /**
     * 获取领用对象类型编码
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildPersonStatSheet} 在拼接分组键时会兜底为空字符串 {@code ""}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildPersonStatSheet}（拼接 {@code targetType_targetName} 分组键）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回对象类型编码供个人明细匹配或前端状态区分</li>
     * </ul>
     * </p>
     *
     * @return 领用对象类型编码（{@code "1"}-教师，{@code "2"}-学生，{@code "3"}-班级公用），未赋值时为 {@code null}
     */
    public String getTargetType() { return targetType; }

    /**
     * 设置领用对象类型编码
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code targetType} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param targetType 领用对象类型编码（{@code "1"}/{@code "2"}/{@code "3"}），对应 {@code edu_material_record.target_type}
     */
    public void setTargetType(String targetType) { this.targetType = targetType; }

    /**
     * 获取领用人姓名
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildPersonStatSheet} 拼接键时兜底为空串，{@code fillPersonBaseCells} 写入 Excel 时兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildPersonStatSheet}、{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 1 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回领用人姓名用于明细归并匹配及报表/页面展示</li>
     * </ul>
     * </p>
     *
     * @return 领用人姓名，未赋值时为 {@code null}
     */
    public String getTargetName() { return targetName; }

    /**
     * 设置领用人姓名
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串，不做去空格处理。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code targetName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param targetName 领用人姓名，对应 {@code edu_material_record.target_name}
     */
    public void setTargetName(String targetName) { this.targetName = targetName; }

    /**
     * 获取关联班级或部门名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillPersonBaseCells} 读取为 {@code null} 时兜底输出 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 2 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回班级/部门名称供个人对账单与前端列表展示</li>
     * </ul>
     * </p>
     *
     * @return 所在班级或部门名称（无关联时 SQL 通常返回 {@code "-"}），未赋值时为 {@code null}
     */
    public String getClassName() { return className; }

    /**
     * 设置关联班级或部门名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code className} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param className 所在班级或部门名称
     */
    public void setClassName(String className) { this.className = className; }

    /**
     * 获取所属年级
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillPersonBaseCells} 会将其兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 3 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回所属年级文本给报表渲染与前端展示</li>
     * </ul>
     * </p>
     *
     * @return 所属年级名称，未赋值时为 {@code null}
     */
    public String getGrade() { return grade; }

    /**
     * 设置所属年级
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code grade} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param grade 所属年级名称，来源于 {@code MAX(edu_material_record.grade)}
     */
    public void setGrade(String grade) { this.grade = grade; }

    /**
     * 获取所属学科或选科方向
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillPersonBaseCells} 会将其兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 4 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回学科/选科文本用于个人对账单与管理后台表格渲染</li>
     * </ul>
     * </p>
     *
     * @return 学科或选科名称（如「数学」「理科」），未赋值时为 {@code null}
     */
    public String getSubject() { return subject; }

    /**
     * 设置所属学科或选科方向
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code subject} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param subject 学科或选科名称，来源于 {@code MAX(edu_material_record.subject)}
     */
    public void setSubject(String subject) { this.subject = subject; }

    /**
     * 获取领用总频次（有效单据数）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillPersonBaseCells} 会将其兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 5 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回该人员的去重领退单据笔数用于报表与页面统计展示</li>
     * </ul>
     * </p>
     *
     * @return 有效领退单据去重总数（非负整数），未赋值时为 {@code null}
     */
    public Integer getOrderCount() { return orderCount; }

    /**
     * 设置领用总频次（有效单据数）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code orderCount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param orderCount 有效领退单据去重总数（非负整数，允许 {@code null}）
     */
    public void setOrderCount(Integer orderCount) { this.orderCount = orderCount; }

    /**
     * 获取个人累计净领用物资总件数
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若退还数量大于发放数量可能返回负数；未赋值时返回 {@code null}，{@code fillPersonBaseCells} 会兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 6 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回个人净领用件数用于对账与列表展示</li>
     * </ul>
     * </p>
     *
     * @return 个人累计净领用物资总件数，未赋值时为 {@code null}
     */
    public Integer getTotalQuantity() { return totalQuantity; }

    /**
     * 设置个人累计净领用物资总件数
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}、0 或负数（纯退还统计区间场景）。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code totalQuantity} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param totalQuantity 个人累计净领用物资总件数，允许为 {@code null}
     */
    public void setTotalQuantity(Integer totalQuantity) { this.totalQuantity = totalQuantity; }

    /**
     * 获取个人领用物资品类数
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-person}）、通用 {@code ExcelUtil} 反射读取</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回个人领用的去重物资种类数供前端列表展示</li>
     * </ul>
     * </p>
     *
     * @return 领用涉及的不同物资去重种类数（{@code COUNT(DISTINCT goods_id)}），未赋值时为 {@code null}
     */
    public Integer getGoodsTypesCount() { return goodsTypesCount; }

    /**
     * 设置个人领用物资品类数
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code goodsTypesCount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param goodsTypesCount 去重后的物资种类数量（非负整数，允许 {@code null}）
     */
    public void setGoodsTypesCount(Integer goodsTypesCount) { this.goodsTypesCount = goodsTypesCount; }

    /**
     * 获取物资估算总金额（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillPersonBaseCells} 写入 Excel 时兜底为 {@code 0.0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillPersonBaseCells}（写入 Excel 第 7 列并格式化为 {@code #,##0.00}）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回个人物资估值总额用于审计对账及页面展示</li>
     * </ul>
     * </p>
     *
     * @return 个人净领用物资估算总金额（人民币元，保留两位小数），未赋值时为 {@code null}
     */
    public BigDecimal getTotalAmount() { return totalAmount; }

    /**
     * 设置物资估算总金额（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或负数（退还冲减场景），不做标度强转。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code totalAmount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param totalAmount 物资估算总金额（单位：元），允许为 {@code null}
     */
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

    /**
     * 获取领用主要物资摘要文本
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：无有效明细或未赋值时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-person}）、通用 {@code ExcelUtil} 反射读取</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回个人领用物资摘要字符串供前端表格快速浏览</li>
     * </ul>
     * </p>
     *
     * @return 主要领用物资摘要（分号分隔的「品名*数量单位」串），未赋值时为 {@code null}
     */
    public String getGoodsSummary() { return goodsSummary; }

    /**
     * 设置领用主要物资摘要文本
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectPersonStatList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code goodsSummary} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param goodsSummary 主要领用物资摘要文本，通常由 SQL {@code GROUP_CONCAT} 拼接生成
     */
    public void setGoodsSummary(String goodsSummary) { this.goodsSummary = goodsSummary; }

    /**
     * 获取个人领用明细子列表
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未二次装配时为 {@code null}，遍历前需做判空处理。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（供前端表格行展开下钻消费）</li>
     *   <li>内部依赖：引用集合元素类型 {@link EduMaterialDetailReportVo}</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回该人员名下的物资明细列表对象引用</li>
     * </ul>
     * </p>
     *
     * @return 个人领用明细列表，未装配时为 {@code null}
     */
    public List<EduMaterialDetailReportVo> getItemList() { return itemList; }

    /**
     * 设置个人领用明细子列表
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：直接持有外部传入集合引用（非深拷贝），允许传入 {@code null} 或空列表。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：业务层二次聚合装配逻辑或单元测试</li>
     *   <li>内部依赖：引用集合元素类型 {@link EduMaterialDetailReportVo}</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code itemList} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param itemList 个人领用明细子列表，允许为 {@code null}
     */
    public void setItemList(List<EduMaterialDetailReportVo> itemList) { this.itemList = itemList; }
}
