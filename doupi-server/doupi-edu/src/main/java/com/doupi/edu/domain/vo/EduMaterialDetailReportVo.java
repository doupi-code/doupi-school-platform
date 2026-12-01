package com.doupi.edu.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.doupi.common.annotation.Excel;

/**
 * 教务物资领退最细化明细台账视图对象（VO，细化到各班、个人及各个物资单品）
 * <p>
 * <b>所属分层：</b>Entity/Domain/DTO/VO（报表视图对象层）<br>
 * <b>所属模块：</b>doupi-edu（教务管理模块 - 日常物资领退统计与审计报表）<br>
 * <b>核心职责：</b>同时承担三种业务载体角色：
 * <ol>
 *   <li>单品穿透流水行：承载按单据明细展开的最细粒度领用/退还台账数据，支持前端分页检索与平铺 Excel 导出；</li>
 *   <li>聚合透视单品子行：承载按「班级+物资」或「人员+物资」聚合后的单品汇总行，供班级透视表与个人对账单进行纵横向合并单元格渲染；</li>
 *   <li>嵌套明细元素：作为 {@link EduMaterialClassStatVo#getItemList()} 与 {@link EduMaterialPersonStatVo#getItemList()} 的集合元素类型。</li>
 * </ol>
 * </p>
 * <p>
 * <b>核心依赖组件/工具/第三方库：</b>
 * <ul>
 *   <li>{@link com.doupi.common.annotation.Excel}：平台自定义 Excel 导出元信息注解，配合 {@code ExcelUtil} 完成平铺台账导出列映射与日期格式化</li>
 *   <li>{@link com.fasterxml.jackson.annotation.JsonFormat}：Jackson 日期序列化注解，将 {@code operateTime} 统一按 {@code yyyy-MM-dd HH:mm:ss} 格式输出给前端</li>
 *   <li>JDK 基础库：{@link java.io.Serializable}（支持序列化传输）、{@link java.math.BigDecimal}（参考单价与金额估算精确计算）、{@link java.util.Date}（经办时间）</li>
 * </ul>
 * </p>
 * <p>
 * <b>业务定位与适用场景：</b>
 * 服务于教务处与学校行政管理人员的物资领退全链路穿透审计、单品消耗核查以及按班级/个人拆分的合并单元格对账单生成。
 * 所有查询口径均剔除逻辑删除（{@code del_flag != '0'}）及已撤销作废（{@code status != '0'}）记录；
 * 在聚合单品模式（{@code selectClassGoodsItemsList} / {@code selectPersonGoodsItemsList}）下，{@code quantity} 与 {@code amount} 表示发放减退还后的净值。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#getReportDetailList}（{@code GET /edu/material/report/detail}，分页查询最细化穿透台账）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportDetail}（{@code POST /edu/material/report/export/detail}，通过 {@code ExcelUtil} 平铺导出单品穿透台账）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportByClass}（{@code POST /edu/material/report/export/by-class}，导出班级透视表中的单品明细列）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportByPerson}（{@code POST /edu/material/report/export/by-person}，导出个人对账单中的单品明细列）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportComprehensive}（{@code POST /edu/material/report/export/comprehensive}，导出综合审计报表 Sheet 2/3/4）</li>
 *       <li>{@code com.doupi.edu.service.IEduMaterialRecordService} 及其实现类 {@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code selectDetailReportList}、{@code buildClassStatSheet}、{@code buildPersonStatSheet}、{@code buildDetailReportSheet}、{@code fillGoodsItemCells}）</li>
 *       <li>同包组合引用：{@link EduMaterialClassStatVo}（{@code itemList} 元素）、{@link EduMaterialPersonStatVo}（{@code itemList} 元素）</li>
 *       <li>{@code com.doupi.edu.ExportAuditVerifyTest#testExcelGenerationAndMerging}（报表导出与合并单元格单元测试）</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖与数据来源：</b>
 *     <ul>
 *       <li>由 {@code com.doupi.edu.mapper.EduMaterialRecordMapper} 的 {@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}（映射 {@code EduMaterialRecordMapper.xml}）装配</li>
 *       <li>关联数据表：{@code edu_material_record}（领退主表）、{@code edu_material_record_item}（领退明细表）、{@code edu_goods}（物资主档表）、{@code edu_class}（班级表，补全缺失班级名）、{@code edu_stock_in_item}（入库明细表，子查询最新入库参考单价）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public class EduMaterialDetailReportVo implements Serializable
{
    /** 序列化版本号，显式固定为 1L 以保证反序列化兼容 */
    // 固定 UID 避免类新增注释或编译环境差异引起序列化版本冲突
    private static final long serialVersionUID = 1L;

    /**
     * 明细主键 ID
     * <p>
     * 对应数据库字段：{@code edu_material_record_item.item_id}。
     * 仅在单品穿透流水查询（{@code selectDetailReportList}）中赋值，在班级/个人聚合单品查询中为 {@code null}。
     * </p>
     */
    // 内部主键标识，不参与平铺 Excel 导出展示
    private Long itemId;

    /**
     * 领退主记录 ID
     * <p>
     * 对应数据库字段：{@code edu_material_record.record_id}。
     * 用于前端单品流水下钻关联主单详情或与主单记录对齐；聚合单品查询模式下为 {@code null}。
     * </p>
     */
    // 内部外键关联字段，不参与平铺 Excel 导出展示
    private Long recordId;

    /**
     * 领退流水单号（如 {@code LY20261005001}、{@code HS...}）
     * <p>
     * 对应数据库字段：{@code edu_material_record.record_no}。
     * 标注 {@code @Excel} 用于平铺导出时输出「流水单号」列（宽 18 字符）。
     * </p>
     */
    @Excel(name = "流水单号", width = 18)
    private String recordNo;

    /**
     * 业务类型中文名称（发放领取 / 退还回收 / 其他）
     * <p>
     * 对应数据库表达式：由 {@code edu_material_record.record_type} 经 SQL {@code CASE} 转换得到：
     * {@code '1'} → {@code '发放领取'}，{@code '2'} → {@code '退还回收'}，其余值 → {@code '其他'}。
     * </p>
     */
    @Excel(name = "业务类型", width = 12)
    private String recordTypeName;

    /**
     * 业务类型编码
     * <p>
     * 对应数据库字段：{@code edu_material_record.record_type}。
     * 字典枚举值：{@code "1"}-发放领取，{@code "2"}-退还回收。
     * </p>
     */
    // 未标注 @Excel：导出统一展示中文 recordTypeName，此处保留原始编码供前端样式区分与业务判断
    private String recordType;

    /**
     * 业务场景名称（如：期初教学办公物资领用、日常零星领用、离职退还等）
     * <p>
     * 对应数据库字段：{@code edu_material_record.business_category}。
     * </p>
     */
    @Excel(name = "业务场景", width = 18)
    private String businessCategory;

    /**
     * 经办领用/退还时间
     * <p>
     * 对应数据库字段：{@code edu_material_record.operate_time}。
     * 通过 {@code @JsonFormat} 按 {@code yyyy-MM-dd HH:mm:ss} 序列化给前端，同时通过 {@code @Excel} 指定导出日期格式与列宽。
     * </p>
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "经办领用时间", width = 20, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date operateTime;

    /**
     * 所属年级名称（如：高一年级、全校通用）
     * <p>
     * 对应数据库字段：{@code edu_material_record.grade}。
     * 在 {@code selectClassGoodsItemsList} 中若为空则 SQL 兜底为 {@code '全校通用'}；在 {@code selectPersonGoodsItemsList} 中通过 {@code MAX(r.grade)} 归并。
     * </p>
     */
    @Excel(name = "所属年级", width = 12)
    private String grade;

    /**
     * 班级名称（如：高一(1)班、通用公用）
     * <p>
     * 对应数据库表达式：优先取 {@code edu_material_record.class_name}，为空时回查 {@code edu_class.class_name}，
     * 仍为空时在明细/班级查询中兜底为 {@code '通用公用'}、在个人聚合查询中兜底为 {@code '-'}。
     * </p>
     */
    @Excel(name = "班级名称", width = 16)
    private String className;

    /**
     * 所属班级主键 ID
     * <p>
     * 对应数据库字段：{@code edu_material_record.class_id}。
     * 在 {@code selectClassGoodsItemsList} 中通过 {@code COALESCE(r.class_id, 0)} 兜底，
     * 在 {@code EduMaterialRecordServiceImpl#buildClassStatSheet} 中与 {@code grade} 拼接为 {@code classId_grade} 键用于把单品明细匹配到对应班级分组。
     * </p>
     */
    // 未标注 @Excel：内部关联与班级维度分组匹配键，不作为导出列展示
    private Long classId;

    /**
     * 领用对象类型中文名称（教师 / 学生 / 班级公用 / 其他）
     * <p>
     * 对应数据库表达式：由 {@code edu_material_record.target_type} 经 SQL {@code CASE} 转换得到：
     * {@code '1'} → {@code '教师'}，{@code '2'} → {@code '学生'}，{@code '3'} → {@code '班级公用'}，其余值 → {@code '其他'}。
     * </p>
     */
    @Excel(name = "领用对象类型", width = 14)
    private String targetTypeName;

    /**
     * 领用对象类型编码
     * <p>
     * 对应数据库字段：{@code edu_material_record.target_type}。
     * 字典枚举值：{@code "1"}-教师，{@code "2"}-学生，{@code "3"}-班级公用。
     * 在 {@code EduMaterialRecordServiceImpl#buildPersonStatSheet} 中与 {@code targetName} 拼接为 {@code targetType_targetName} 分组键。
     * </p>
     */
    // 未标注 @Excel：导出时展示中文 targetTypeName，保留原始编码以精确区分同名不同身份的领用对象
    private String targetType;

    /**
     * 领用人或归还人姓名
     * <p>
     * 对应数据库字段：{@code edu_material_record.target_name}。
     * </p>
     */
    @Excel(name = "领用人姓名", width = 14)
    private String targetName;

    /**
     * 所属学科或选科方向（如：数学、理科）
     * <p>
     * 对应数据库字段：{@code edu_material_record.subject}（个人单品聚合查询中使用 {@code MAX(r.subject)}）。
     * </p>
     */
    @Excel(name = "学科/选科", width = 14)
    private String subject;

    /**
     * 物资分类中文名称（教师办公品 / 学生教材 / 文印耗材 / 其他物资）
     * <p>
     * 对应数据库表达式：由 {@code edu_goods.category} 经 SQL {@code CASE} 转换得到：
     * {@code '1'} → {@code '教师办公品'}，{@code '2'} → {@code '学生教材'}，{@code '3'} → {@code '文印耗材'}，其余值 → {@code '其他物资'}。
     * </p>
     */
    @Excel(name = "物资分类", width = 14)
    private String categoryName;

    /**
     * 物资分类编码
     * <p>
     * 对应数据库字段：{@code edu_goods.category}。
     * 字典枚举值：{@code "1"}-教师办公品，{@code "2"}-学生教材，{@code "3"}-文印耗材。
     * </p>
     */
    // 未标注 @Excel：导出列输出中文 categoryName，编码字段仅供前端或筛选逻辑识别分类
    private String category;

    /**
     * 物资主键 ID
     * <p>
     * 对应数据库字段：{@code edu_material_record_item.goods_id}。
     * </p>
     */
    // 未标注 @Excel：内部物资主档外键，导出表格展示品名与规格即可
    private Long goodsId;

    /**
     * 物资名称（优先取明细表快照，缺失时回查物资主档表）
     * <p>
     * 对应数据库表达式：{@code COALESCE(edu_material_record_item.goods_name, edu_goods.goods_name)}。
     * </p>
     */
    @Excel(name = "物资名称", width = 20)
    private String goodsName;

    /**
     * 物资规格型号（如：0.5mm黑、人教版、70g/500张/包）
     * <p>
     * 对应数据库表达式：{@code COALESCE(edu_material_record_item.spec, edu_goods.spec, '-')}，缺省兜底为 {@code "-"}。
     * </p>
     */
    @Excel(name = "规格型号", width = 16)
    private String spec;

    /**
     * 计量单位（如：支、本、包、件）
     * <p>
     * 对应数据库表达式：{@code COALESCE(edu_material_record_item.unit, edu_goods.unit, '件')}，缺省兜底为 {@code "件"}。
     * </p>
     */
    @Excel(name = "单位", width = 10)
    private String unit;

    /**
     * 领退数量 / 净领用数量
     * <p>
     * 对应数据库来源：
     * <ul>
     *   <li>单品流水模式（{@code selectDetailReportList}）：直接对应 {@code edu_material_record_item.quantity}（正整数，业务方向由 {@code recordType} 区分）；</li>
     *   <li>班级/个人聚合单品模式（{@code selectClassGoodsItemsList} / {@code selectPersonGoodsItemsList}）：
     *       对应 {@code COALESCE(SUM(CASE WHEN r.record_type = '1' THEN item.quantity ELSE -item.quantity END), 0)}，
     *       即发放计正、退还计负后的净数量（退还大于发放时可为负数）。</li>
     * </ul>
     * </p>
     */
    @Excel(name = "领退数量", width = 12)
    private Integer quantity;

    /**
     * 物资参考单价（单位：人民币元）
     * <p>
     * 对应数据库子查询：从 {@code edu_stock_in_item} 中按 {@code goods_id} 查询最新一条入库单价
     * （{@code ORDER BY item_id DESC LIMIT 1}），若无历史入库记录则兜底为 {@code 0.00}。
     * </p>
     */
    @Excel(name = "参考单价(元)", width = 14)
    private BigDecimal price;

    /**
     * 金额估算小计（单位：人民币元）
     * <p>
     * 对应数据库表达式：{@code ROUND(quantity * price, 2)}（单品流水为明细数量乘以最新入库单价，班级/个人聚合单品为有符号净数量乘以最新入库单价后汇总保留两位小数）。
     * 使用 {@link BigDecimal} 存储以防止财务金额计算出现浮点精度误差。
     * </p>
     */
    @Excel(name = "金额估算(元)", width = 14)
    private BigDecimal amount;

    /**
     * 引用的办公/教材套装名称（如：高中教师开学标准办公包）
     * <p>
     * 对应数据库字段：{@code edu_material_record.kit_name}，非套装申领时可为 {@code null}。
     * </p>
     */
    @Excel(name = "引用套装", width = 18)
    private String kitName;

    /**
     * 经办教务人员姓名（默认“教务处”）
     * <p>
     * 对应数据库字段：{@code edu_material_record.operator}。
     * </p>
     */
    @Excel(name = "经办教务", width = 12)
    private String operator;

    /**
     * 物品明细状态
     * <p>
     * 对应数据库字段：{@code edu_material_record_item.item_status}。
     * 常见取值：发放时固定写入 {@code "已领用"}；退还回收时由前端或业务传入（如 {@code "完好"}、{@code "可再用"} 或损坏状态，其中空值/完好/可再用会自动回仓累加库存）。
     * </p>
     */
    @Excel(name = "物资状态", width = 12)
    private String itemStatus;

    /**
     * 领退拍照凭证图片 URL
     * <p>
     * 对应数据库字段：{@code edu_material_record.image_url}。
     * 存储学校服务器上的签领/回收凭证相对路径或授权访问地址，供前端台账页面预览查看。
     * </p>
     */
    // 未标注 @Excel：平铺报表仅导出文本业务字段，不导出图片 URL 路径
    private String imageUrl;

    /**
     * 备注说明
     * <p>
     * 对应数据库字段：{@code edu_material_record.remark}。
     * </p>
     */
    @Excel(name = "备注说明", width = 25)
    private String remark;

    /**
     * 获取明细主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解，访问权限由上游 Controller 控制。
     * 边界情况：在班级/个人聚合单品查询（{@code selectClassGoodsItemsList} / {@code selectPersonGoodsItemsList}）中该字段未被 SQL 投影，返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/detail}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无（仅读取内存字段 {@code this.itemId}）</li>
     *   <li>返回流向：返回明细行唯一标识给前端台账表格作为行 {@code key}</li>
     * </ul>
     * </p>
     *
     * @return 明细主键 ID（对应 {@code edu_material_record_item.item_id}），聚合查询或未赋值时为 {@code null}
     */
    public Long getItemId() { return itemId; }

    /**
     * 设置明细主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}，不做非空校验。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code itemId} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param itemId 明细主键 ID，允许为 {@code null}
     */
    public void setItemId(Long itemId) { this.itemId = itemId; }

    /**
     * 获取领退主记录 ID
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：聚合单品查询场景下返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/detail}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回主单 ID 供前端明细行点击查看领退单详情</li>
     * </ul>
     * </p>
     *
     * @return 领退主记录 ID（对应 {@code edu_material_record.record_id}），未赋值时为 {@code null}
     */
    public Long getRecordId() { return recordId; }

    /**
     * 设置领退主记录 ID
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code recordId} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param recordId 领退主记录 ID，允许为 {@code null}
     */
    public void setRecordId(Long recordId) { this.recordId = recordId; }

    /**
     * 获取领退流水单号
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：字段为 {@code null} 时，{@code buildDetailReportSheet} 会兜底输出 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 0 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回流水单号文本用于报表导出列与前端台账展示</li>
     * </ul>
     * </p>
     *
     * @return 流水单号（如 {@code "LY20261005001"}），未赋值时为 {@code null}
     */
    public String getRecordNo() { return recordNo; }

    /**
     * 设置领退流水单号
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code recordNo} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param recordNo 领退流水单号，对应 {@code edu_material_record.record_no}
     */
    public void setRecordNo(String recordNo) { this.recordNo = recordNo; }

    /**
     * 获取业务类型中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 1 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回业务类型展示名称给台账报表和前端表格</li>
     * </ul>
     * </p>
     *
     * @return 业务类型中文名称（发放领取/退还回收/其他），未赋值时为 {@code null}
     */
    public String getRecordTypeName() { return recordTypeName; }

    /**
     * 设置业务类型中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code recordTypeName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param recordTypeName 业务类型中文名称（如「发放领取」「退还回收」）
     */
    public void setRecordTypeName(String recordTypeName) { this.recordTypeName = recordTypeName; }

    /**
     * 获取业务类型编码
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：聚合单品查询中未投影该字段时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/detail}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回业务类型编码供前端标签颜色渲染或业务分支判断</li>
     * </ul>
     * </p>
     *
     * @return 业务类型编码（{@code "1"}-发放领取，{@code "2"}-退还回收），未赋值时为 {@code null}
     */
    public String getRecordType() { return recordType; }

    /**
     * 设置业务类型编码
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code recordType} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param recordType 业务类型编码（{@code "1"} 或 {@code "2"}），对应 {@code edu_material_record.record_type}
     */
    public void setRecordType(String recordType) { this.recordType = recordType; }

    /**
     * 获取业务场景描述
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 2 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回业务场景名称用于细化台账审计分类展示</li>
     * </ul>
     * </p>
     *
     * @return 业务场景名称（如「期初教学办公物资领用」），未赋值时为 {@code null}
     */
    public String getBusinessCategory() { return businessCategory; }

    /**
     * 设置业务场景描述
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code businessCategory} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param businessCategory 业务场景名称，对应 {@code edu_material_record.business_category}
     */
    public void setBusinessCategory(String businessCategory) { this.businessCategory = businessCategory; }

    /**
     * 获取经办领用/退还时间
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildDetailReportSheet} 会兜底输出 {@code "-"}；非空时由 {@code SimpleDateFormat} 或 {@code @JsonFormat} 按 {@code yyyy-MM-dd HH:mm:ss} 格式化。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 3 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回经办时间对象用于格式化展示与导出</li>
     * </ul>
     * </p>
     *
     * @return 经办领退时间，聚合查询或未赋值时为 {@code null}
     */
    public Date getOperateTime() { return operateTime; }

    /**
     * 设置经办领用/退还时间
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：直接保存 {@link Date} 引用，允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code operateTime} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param operateTime 经办领退时间，对应 {@code edu_material_record.operate_time}
     */
    public void setOperateTime(Date operateTime) { this.operateTime = operateTime; }

    /**
     * 获取所属年级名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildClassStatSheet} 拼接 {@code classId_grade} 键时兜底为空字符串 {@code ""}，{@code buildDetailReportSheet} 写入 Excel 时兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildClassStatSheet}（拼接班级分组键）、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 4 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回年级名称用于班级单品归并匹配及报表展示</li>
     * </ul>
     * </p>
     *
     * @return 所属年级名称（如「高一年级」「全校通用」），未赋值时为 {@code null}
     */
    public String getGrade() { return grade; }

    /**
     * 设置所属年级名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code grade} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param grade 所属年级名称，来自 {@code edu_material_record.grade}
     */
    public void setGrade(String grade) { this.grade = grade; }

    /**
     * 获取班级名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 5 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回班级名称用于台账明细展示</li>
     * </ul>
     * </p>
     *
     * @return 班级名称（如「高一(1)班」「通用公用」），未赋值时为 {@code null}
     */
    public String getClassName() { return className; }

    /**
     * 设置班级名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code className} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param className 班级名称，来自主表快照或回查 {@code edu_class.class_name}
     */
    public void setClassName(String className) { this.className = className; }

    /**
     * 获取所属班级主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildClassStatSheet} 在拼接分组键时会兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildClassStatSheet}（拼接 {@code classId_grade} 键）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回班级 ID 用于班级透视表合并单元格单品分组匹配</li>
     * </ul>
     * </p>
     *
     * @return 班级主键 ID（对应 {@code edu_material_record.class_id}），未绑定班级时通常为 {@code 0L} 或 {@code null}
     */
    public Long getClassId() { return classId; }

    /**
     * 设置所属班级主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或 {@code 0L}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code classId} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param classId 班级主键 ID，允许为 {@code null}
     */
    public void setClassId(Long classId) { this.classId = classId; }

    /**
     * 获取领用对象类型中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 6 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回对象类型展示文本给报表导出列及前端表格</li>
     * </ul>
     * </p>
     *
     * @return 领用对象类型中文名称（教师/学生/班级公用/其他），未赋值时为 {@code null}
     */
    public String getTargetTypeName() { return targetTypeName; }

    /**
     * 设置领用对象类型中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code targetTypeName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param targetTypeName 领用对象类型中文名称
     */
    public void setTargetTypeName(String targetTypeName) { this.targetTypeName = targetTypeName; }

    /**
     * 获取领用对象类型编码
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildPersonStatSheet} 拼接分组键时兜底为空字符串 {@code ""}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildPersonStatSheet}（拼接 {@code targetType_targetName} 分组键）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回对象类型编码用于个人对账单单品分组归并</li>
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
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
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
     * 获取领用人或归还人姓名
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：若为 {@code null}，{@code buildPersonStatSheet} 拼接键时兜底为空字符串 {@code ""}，{@code buildDetailReportSheet} 写入 Excel 时兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildPersonStatSheet}（拼接分组键）、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 7 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回领用人/归还人姓名用于个人单品分组匹配及明细展示</li>
     * </ul>
     * </p>
     *
     * @return 领用人或归还人姓名，未赋值时为 {@code null}
     */
    public String getTargetName() { return targetName; }

    /**
     * 设置领用人或归还人姓名
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code targetName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param targetName 领用人或归还人姓名，对应 {@code edu_material_record.target_name}
     */
    public void setTargetName(String targetName) { this.targetName = targetName; }

    /**
     * 获取所属学科或选科方向
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 8 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回学科/选科名称用于细化台账导出与前端表格展示</li>
     * </ul>
     * </p>
     *
     * @return 学科或选科名称，未赋值时为 {@code null}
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
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code subject} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param subject 学科或选科名称，对应 {@code edu_material_record.subject}
     */
    public void setSubject(String subject) { this.subject = subject; }

    /**
     * 获取物资分类中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillGoodsItemCells} 与 {@code buildDetailReportSheet} 写入 Excel 时均会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}（写入班级/个人报表物资品类列）、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 9 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回物资分类展示名称给各维度 Excel 报表与前端明细表格</li>
     * </ul>
     * </p>
     *
     * @return 物资分类中文名称（教师办公品/学生教材/文印耗材/其他物资），未赋值时为 {@code null}
     */
    public String getCategoryName() { return categoryName; }

    /**
     * 设置物资分类中文名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code categoryName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param categoryName 物资分类中文名称
     */
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }

    /**
     * 获取物资分类编码
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：在班级/个人聚合单品查询中未投影该字段，返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/detail}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回物资分类编码供前端标签区分</li>
     * </ul>
     * </p>
     *
     * @return 物资分类编码（{@code "1"}-教师办公品，{@code "2"}-学生教材，{@code "3"}-文印耗材），未赋值时为 {@code null}
     */
    public String getCategory() { return category; }

    /**
     * 设置物资分类编码
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code category} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param category 物资分类编码，对应 {@code edu_goods.category}
     */
    public void setCategory(String category) { this.category = category; }

    /**
     * 获取物资主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/detail}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回物资 ID 供前端联动查询物资库存或详情</li>
     * </ul>
     * </p>
     *
     * @return 物资主键 ID（对应 {@code edu_material_record_item.goods_id}），未赋值时为 {@code null}
     */
    public Long getGoodsId() { return goodsId; }

    /**
     * 设置物资主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code goodsId} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param goodsId 物资主键 ID，允许为 {@code null}
     */
    public void setGoodsId(Long goodsId) { this.goodsId = goodsId; }

    /**
     * 获取物资名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillGoodsItemCells} 与 {@code buildDetailReportSheet} 写入 Excel 时均会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 10 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回物资品名用于各类审计报表导出与前端列表展示</li>
     * </ul>
     * </p>
     *
     * @return 物资名称（如「得力黑色中性笔」），未赋值时为 {@code null}
     */
    public String getGoodsName() { return goodsName; }

    /**
     * 设置物资名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code goodsName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param goodsName 物资名称，来自 {@code edu_material_record_item.goods_name} 或 {@code edu_goods.goods_name}
     */
    public void setGoodsName(String goodsName) { this.goodsName = goodsName; }

    /**
     * 获取物资规格型号
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillGoodsItemCells} 与 {@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 11 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回规格型号文本用于报表与前端表格展示</li>
     * </ul>
     * </p>
     *
     * @return 物资规格型号（缺省通常为 {@code "-"}），未赋值时为 {@code null}
     */
    public String getSpec() { return spec; }

    /**
     * 设置物资规格型号
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code spec} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param spec 物资规格型号，来自 {@code edu_material_record_item.spec} 或 {@code edu_goods.spec}
     */
    public void setSpec(String spec) { this.spec = spec; }

    /**
     * 获取计量单位
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillGoodsItemCells} 与 {@code buildDetailReportSheet} 写入 Excel 时均会兜底为 {@code "件"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 12 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回计量单位文本用于各导出表单位列展示</li>
     * </ul>
     * </p>
     *
     * @return 计量单位（如「支」「本」「包」「件」），未赋值时为 {@code null}
     */
    public String getUnit() { return unit; }

    /**
     * 设置计量单位
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code unit} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param unit 计量单位，来自 {@code edu_material_record_item.unit} 或 {@code edu_goods.unit}
     */
    public void setUnit(String unit) { this.unit = unit; }

    /**
     * 获取领退变动数量或净领用数量
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：在聚合单品模式下当退还数量超过发放数量时可能返回负数；若未赋值返回 {@code null}，Excel 导出层会兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 13 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回单品数量值用于 Excel 整数格式化单元格及前端数值展示</li>
     * </ul>
     * </p>
     *
     * @return 单据明细变动数量（单品流水模式）或净领用数量（聚合单品模式），未赋值时为 {@code null}
     */
    public Integer getQuantity() { return quantity; }

    /**
     * 设置领退变动数量或净领用数量
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}、0 或负数（聚合净值场景），不做数值范围校验。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code quantity} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param quantity 变动数量或聚合净数量，允许为 {@code null}
     */
    public void setQuantity(Integer quantity) { this.quantity = quantity; }

    /**
     * 获取物资参考单价（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：无历史入库记录时 SQL 通常兜底为 {@code 0.00}；若未赋值则返回 {@code null}，Excel 导出层（{@code fillGoodsItemCells} / {@code buildDetailReportSheet}）会兜底为 {@code 0.0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 14 列并按 {@code #,##0.00} 格式化）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回最新入库参考单价用于审计报表展示</li>
     * </ul>
     * </p>
     *
     * @return 最新一次入库参考单价（人民币元），未赋值时为 {@code null}
     */
    public BigDecimal getPrice() { return price; }

    /**
     * 设置物资参考单价（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}，不强制调整小数标度。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code price} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param price 参考单价（单位：元），来源于 {@code edu_stock_in_item.price}
     */
    public void setPrice(BigDecimal price) { this.price = price; }

    /**
     * 获取金额估算小计（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：聚合模式下当净数量为负时金额可为负数；若未赋值则返回 {@code null}，Excel 导出层会兜底为 {@code 0.0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillGoodsItemCells}、{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 15 列并按 {@code #,##0.00} 格式化）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回单品金额估算值用于成本核算与报表展示</li>
     * </ul>
     * </p>
     *
     * @return 金额估算小计（人民币元，两位小数），未赋值时为 {@code null}
     */
    public BigDecimal getAmount() { return amount; }

    /**
     * 设置金额估算小计（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或负数（退还冲减场景）。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code selectDetailReportList}、{@code selectClassGoodsItemsList}、{@code selectPersonGoodsItemsList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code amount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param amount 金额估算小计（单位：元），允许为 {@code null}
     */
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    /**
     * 获取引用的套装名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：散单领用未引用套装时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 16 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回关联套装名称用于台账溯源展示</li>
     * </ul>
     * </p>
     *
     * @return 引用套装名称，未关联套装时为 {@code null}
     */
    public String getKitName() { return kitName; }

    /**
     * 设置引用的套装名称
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code kitName} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param kitName 引用套装名称，对应 {@code edu_material_record.kit_name}
     */
    public void setKitName(String kitName) { this.kitName = kitName; }

    /**
     * 获取经办教务人员姓名
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 17 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回经办教务人员名称用于审计责任追溯</li>
     * </ul>
     * </p>
     *
     * @return 经办教务人员姓名（如「教务处」），未赋值时为 {@code null}
     */
    public String getOperator() { return operator; }

    /**
     * 设置经办教务人员姓名
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code operator} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param operator 经办教务人员姓名，对应 {@code edu_material_record.operator}
     */
    public void setOperator(String operator) { this.operator = operator; }

    /**
     * 获取物品明细状态
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 18 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回物资状态文本用于台账导出与前端标签展示</li>
     * </ul>
     * </p>
     *
     * @return 物品明细状态（如「已领用」「完好」「可再用」），未赋值时为 {@code null}
     */
    public String getItemStatus() { return itemStatus; }

    /**
     * 设置物品明细状态
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code itemStatus} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param itemStatus 物品明细状态，对应 {@code edu_material_record_item.item_status}
     */
    public void setItemStatus(String itemStatus) { this.itemStatus = itemStatus; }

    /**
     * 获取拍照凭证 URL
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未上传拍照凭证或聚合查询时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/detail}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回凭证图片路径供前端明细列表预览凭证照片</li>
     * </ul>
     * </p>
     *
     * @return 拍照凭证 URL（对应 {@code edu_material_record.image_url}），未赋值时为 {@code null}
     */
    public String getImageUrl() { return imageUrl; }

    /**
     * 设置拍照凭证 URL
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code imageUrl} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param imageUrl 拍照凭证 URL，允许为 {@code null}
     */
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    /**
     * 获取备注说明
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code buildDetailReportSheet} 写入 Excel 时会兜底为空字符串 {@code ""}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildDetailReportSheet}（写入 Sheet 4 第 19 列）、{@code ExcelUtil} 反射读取、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回备注文本用于流水台账补充说明展示</li>
     * </ul>
     * </p>
     *
     * @return 备注说明文本，未赋值时为 {@code null}
     */
    public String getRemark() { return remark; }

    /**
     * 设置备注说明
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectDetailReportList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code remark} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param remark 备注说明文本，对应 {@code edu_material_record.remark}
     */
    public void setRemark(String remark) { this.remark = remark; }
}
