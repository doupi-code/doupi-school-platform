package com.doupi.edu.domain.vo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import com.doupi.common.annotation.Excel;

/**
 * 各班级物资领用汇总透视视图对象（VO）
 * <p>
 * <b>所属分层：</b>Entity/Domain/DTO/VO（报表视图对象层）<br>
 * <b>所属模块：</b>doupi-edu（教务管理模块 - 日常物资领退统计分析）<br>
 * <b>核心职责：</b>封装按「班级ID（class_id）+ 所属年级（grade）」维度聚合的物资净领用汇总指标与摘要清单，
 * 用于管理后台班级维度的领用统计分页展示、班级透视 Excel 导出以及全维度综合审计报表 Sheet 2 的汇总列渲染。
 * </p>
 * <p>
 * <b>核心依赖组件/工具：</b>
 * <ul>
 *   <li>{@link com.doupi.common.annotation.Excel}：平台自定义 Excel 导出元信息注解，声明列名与列宽，支持通用 Excel 导出能力</li>
 *   <li>{@link EduMaterialDetailReportVo}：同包下教务物资单品明细 VO，作为 {@code itemList} 的元素类型承载前端表格下钻明细</li>
 *   <li>JDK 基础库：{@link java.io.Serializable}（支持缓存与序列化传输）、{@link java.math.BigDecimal}（精确金额估值）、{@link java.util.List}</li>
 * </ul>
 * </p>
 * <p>
 * <b>业务定位与适用场景：</b>
 * 服务于教务处与学校行政管理人员的物资消耗审计，帮助按班级核算教材、办公品、文印耗材的净领用件数、覆盖人次与估算成本，
 * 统计口径固定排除逻辑删除（{@code del_flag != '0'}）及已撤销作废（{@code status != '0'}）的流水记录。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#getReportByClass}（{@code GET /edu/material/report/by-class}，分页查询返回 {@code TableDataInfo}）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportByClass}（{@code POST /edu/material/report/export/by-class}，导出单工作表班级透视 Excel）</li>
 *       <li>{@code com.doupi.web.controller.edu.EduMaterialController#exportReportComprehensive}（{@code POST /edu/material/report/export/comprehensive}，导出四工作表综合审计 Excel 的 Sheet 2）</li>
 *       <li>{@code com.doupi.edu.service.IEduMaterialRecordService#selectClassStatList} 及其实现类 {@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code selectClassStatList}、{@code buildClassStatSheet}、{@code fillClassBaseCells}）</li>
 *       <li>{@code com.doupi.edu.ExportAuditVerifyTest#testExcelGenerationAndMerging}（报表导出与合并单元格单元测试）</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖与数据来源：</b>
 *     <ul>
 *       <li>由 {@code com.doupi.edu.mapper.EduMaterialRecordMapper#selectClassStatList}（映射 {@code EduMaterialRecordMapper.xml}）从 MySQL 聚合装配</li>
 *       <li>关联数据表：{@code edu_material_record}（领退主表）、{@code edu_material_record_item}（领退明细表）、{@code edu_goods}（物资主档表）、{@code edu_class}（班级表，用于回查缺失班级名称）、{@code edu_stock_in_item}（入库明细表，用于获取最新入库参考单价）</li>
 *       <li>内部组合依赖：{@link EduMaterialDetailReportVo}（用于承载可选的班级物资明细子列表）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public class EduMaterialClassStatVo implements Serializable
{
    /** 序列化版本号，显式固定为 1L 以避免类结构微小变动导致反序列化不兼容 */
    // 显式声明固定值 1L，防止不同编译环境自动生成不一致的 UID 导致 Redis/RPC 反序列化失败
    private static final long serialVersionUID = 1L;

    /**
     * 班级主键 ID
     * <p>
     * 对应数据库字段：{@code edu_material_record.class_id}，SQL 中通过 {@code COALESCE(r.class_id, 0)} 兜底。
     * 当领用流水未绑定具体班级（如全校公用物资）时，该值为 {@code 0L}；
     * 在 {@code EduMaterialRecordServiceImpl#buildClassStatSheet} 中与 {@code grade} 拼接为 {@code classId_grade} 键，用于匹配同班级单品明细实现跨行合并单元格。
     * </p>
     */
    private Long classId;

    /**
     * 所属年级名称（例如：高一年级、初二年级）
     * <p>
     * 对应数据库字段：{@code edu_material_record.grade}，SQL 中通过 {@code COALESCE(r.grade, '全校通用')} 进行空值兜底；
     * 标注 {@code @Excel} 用于定义导出列标题「年级」及列宽 12 字符。
     * </p>
     */
    @Excel(name = "年级", width = 12)
    private String grade;

    /**
     * 班级名称（例如：高一(1)班）
     * <p>
     * 对应数据库字段：优先取 {@code MAX(edu_material_record.class_name)}（保留领用当时的快照名称），
     * 若主表未记录则子查询回查 {@code edu_class.class_name}，仍为空时统一兜底为 {@code '通用公用'}。
     * </p>
     */
    @Excel(name = "班级名称", width = 16)
    private String className;

    /**
     * 有效领退业务单据总笔数（领用总频次）
     * <p>
     * 对应数据库聚合表达式：{@code COUNT(DISTINCT r.record_id)}（来自 {@code edu_material_record.record_id}）。
     * 采用去重计数是因为主表与明细表 {@code JOIN} 后一笔单据会展开为多条物资行，避免按明细行数重复累加单据数。
     * </p>
     */
    @Excel(name = "领用单据数", width = 12)
    private Integer orderCount;

    /**
     * 班级净领用物资总件数
     * <p>
     * 对应数据库聚合表达式：{@code COALESCE(SUM(CASE WHEN r.record_type = '1' THEN item.quantity ELSE -item.quantity END), 0)}，
     * 来源表字段：{@code edu_material_record.record_type} 与 {@code edu_material_record_item.quantity}。
     * 业务口径：发放领取（{@code record_type = '1'}）计为正数，退还回收（{@code record_type = '2'}）计为负数；若统计区间内退还量大于发放量，该值可能为负数或 0。
     * </p>
     */
    @Excel(name = "领用物资总件数", width = 14)
    private Integer totalQuantity;

    /**
     * 该班级领用涉及的物资品类数（不同物资 ID 去重数）
     * <p>
     * 对应数据库聚合表达式：{@code COUNT(DISTINCT item.goods_id)}（来自 {@code edu_material_record_item.goods_id}）。
     * 用于衡量班级领用物资的丰富度，与明细行总笔数区分。
     * </p>
     */
    @Excel(name = "领用物资品类数", width = 14)
    private Integer goodsTypesCount;

    /**
     * 该班级涉及的领用总人数（按领用人姓名去重）
     * <p>
     * 对应数据库聚合表达式：{@code COUNT(DISTINCT r.target_name)}（来自 {@code edu_material_record.target_name}）。
     * Excel 列标题展示为「领用总人次」，实际口径为该班级下发生有效流水的独立领用人去重数。
     * </p>
     */
    @Excel(name = "领用总人次", width = 12)
    private Integer personCount;

    /**
     * 该班级净领用物资估算总金额（单位：人民币元）
     * <p>
     * 对应数据库计算逻辑：按每条明细的净数量（发放为正、退还为负）乘以 {@code edu_stock_in_item} 中该物资最新一次入库单价
     * （{@code ORDER BY item_id DESC LIMIT 1}，无入库记录时默认 {@code 0.00}），汇总后四舍五入保留两位小数（{@code ROUND(..., 2)}）。
     * 使用 {@link BigDecimal} 承载以避免浮点精度丢失。
     * </p>
     */
    @Excel(name = "领用物资总估值(元)", width = 16)
    private BigDecimal totalAmount;

    /**
     * 该班级主要领用物资摘要清单
     * <p>
     * 对应数据库聚合表达式：{@code GROUP_CONCAT(DISTINCT CONCAT(COALESCE(item.goods_name, g.goods_name), '*', item.quantity, COALESCE(item.unit, g.unit, '件')) SEPARATOR '；')}，
     * 展示示例：「得力黑色中性笔*50支；A4双胶复印纸*40包」。
     * 列宽设为 35 以容纳较长的拼接文本；注意在 MySQL {@code group_concat_max_len} 限制下超长文本可能被截断。
     * </p>
     */
    @Excel(name = "主要领用物资清单", width = 35)
    private String goodsSummary;

    /**
     * 班级领用具体物资明细子列表（预留用于前端表格行展开下钻展示）
     * <p>
     * 无直接对应的单列数据库字段，亦未标注 {@code @Excel}（不参与注解式平铺导出）。
     * 在 {@code EduMaterialRecordMapper#selectClassStatList} 直接查询时默认为 {@code null}；
     * Excel 合并单元格导出场景由 {@code EduMaterialRecordServiceImpl#buildClassStatSheet} 单独查询 {@code selectClassGoodsItemsList} 后按班级键归并渲染。
     * </p>
     */
    // 未标注 @Excel：Excel 合并单元格导出走 Apache POI 定制逻辑（buildClassStatSheet），不通过通用注解平铺该子列表
    private List<EduMaterialDetailReportVo> itemList;

    /**
     * 获取班级主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解，访问控制由上游 Controller 负责。
     * 边界情况：SQL 聚合通常兜底为 {@code 0L}，若对象为手工构建且未赋值则返回 {@code null}，调用方需做判空兜底。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildClassStatSheet}（拼接 {@code classId_grade} 聚合键）、Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-class}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无（仅读取内存字段 {@code this.classId}）</li>
     *   <li>返回流向：返回班级 ID 给报表分组映射逻辑或前端班级透视表格</li>
     * </ul>
     * </p>
     *
     * @return 班级主键 ID，未绑定班级时通常为 {@code 0L}，未初始化时可能为 {@code null}
     */
    public Long getClassId() { return classId; }

    /**
     * 设置班级主键 ID
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或 {@code 0L}（表示未关联具体班级的全校公用物资），不做额外校验。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code classId} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param classId 班级主键 ID，对应 {@code edu_material_record.class_id}，允许为 {@code null} 或 {@code 0L}
     */
    public void setClassId(Long classId) { this.classId = classId; }

    /**
     * 获取所属年级名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：当字段为 {@code null} 时直接返回 {@code null}，Excel 渲染层（{@code fillClassBaseCells}）会将其转换为 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#buildClassStatSheet}（拼接分组键）、{@code EduMaterialRecordServiceImpl#fillClassBaseCells}（写入 Excel 第 0 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回年级文本给 Excel 单元格或前端列表列渲染</li>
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
     * 边界情况：允许传入 {@code null} 或空字符串，不做裁剪或格式转换。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code grade} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param grade 所属年级名称，来自 {@code edu_material_record.grade} 或 SQL 兜底值 {@code '全校通用'}
     */
    public void setGrade(String grade) { this.grade = grade; }

    /**
     * 获取班级名称
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillClassBaseCells} 读取为 {@code null} 时兜底输出 {@code "-"}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillClassBaseCells}（写入 Excel 第 1 列）、Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-class}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回班级名称用于 Excel 合并单元格显示及前端表格展示</li>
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
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code className} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param className 班级名称，来源于 {@code edu_material_record.class_name} 或 {@code edu_class.class_name}
     */
    public void setClassName(String className) { this.className = className; }

    /**
     * 获取领用单据总数（领用总频次）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：字段为 {@code null} 时返回 {@code null}，{@code fillClassBaseCells} 会将其兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillClassBaseCells}（写入 Excel 第 2 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回去重后的有效单据数量给报表渲染或前端统计列表</li>
     * </ul>
     * </p>
     *
     * @return 该班级有效领退单据去重笔数，通常为非负整数，未赋值时为 {@code null}
     */
    public Integer getOrderCount() { return orderCount; }

    /**
     * 设置领用单据总数（领用总频次）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}，由上游聚合 SQL 或测试代码保证非负语义。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code orderCount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param orderCount 有效领退单据去重笔数（非负整数，允许 {@code null}）
     */
    public void setOrderCount(Integer orderCount) { this.orderCount = orderCount; }

    /**
     * 获取班级净领用物资总件数
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：当退还数量大于发放数量时返回值可为负数；未赋值时返回 {@code null}，Excel 导出层会兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillClassBaseCells}（写入 Excel 第 3 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回班级物资净领用件数用于报表排序与展示</li>
     * </ul>
     * </p>
     *
     * @return 班级净领用物资总件数（发放减退还），未赋值时为 {@code null}
     */
    public Integer getTotalQuantity() { return totalQuantity; }

    /**
     * 设置班级净领用物资总件数
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}、0 或负整数（纯退还区间场景）。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code totalQuantity} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param totalQuantity 净领用物资总件数，允许为 {@code null}
     */
    public void setTotalQuantity(Integer totalQuantity) { this.totalQuantity = totalQuantity; }

    /**
     * 获取涉及物资品类数
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-class}）、通用 {@code ExcelUtil} 反射读取</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回该班级领用的去重物资种类数给前端透视表格</li>
     * </ul>
     * </p>
     *
     * @return 领用涉及的不同物资种类数（{@code COUNT(DISTINCT goods_id)}），未赋值时为 {@code null}
     */
    public Integer getGoodsTypesCount() { return goodsTypesCount; }

    /**
     * 设置涉及物资品类数
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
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
     * 获取班级涉及领用人数（领用总人次）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未赋值时返回 {@code null}，{@code fillClassBaseCells} 会将其兜底为 {@code 0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillClassBaseCells}（写入 Excel 第 5 列）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回去重领用人数用于报表展示</li>
     * </ul>
     * </p>
     *
     * @return 班级内去重领用人数量（{@code COUNT(DISTINCT target_name)}），未赋值时为 {@code null}
     */
    public Integer getPersonCount() { return personCount; }

    /**
     * 设置班级涉及领用人数（领用总人次）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code personCount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param personCount 去重领用人数量（非负整数，允许 {@code null}）
     */
    public void setPersonCount(Integer personCount) { this.personCount = personCount; }

    /**
     * 获取物资估算总金额（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：当无入库参考价时通常为 {@code 0.00}；若未赋值则返回 {@code null}，{@code fillClassBaseCells} 会将其兜底为 {@code 0.0}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl#fillClassBaseCells}（写入 Excel 第 4 列并格式化为 {@code #,##0.00}）、Jackson JSON 序列化</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回精确金额估值给财务审计报表及前端统计列</li>
     * </ul>
     * </p>
     *
     * @return 班级净领用物资估算总金额（人民币元，两位小数），未赋值时为 {@code null}
     */
    public BigDecimal getTotalAmount() { return totalAmount; }

    /**
     * 设置物资估算总金额（单位：元）
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或负数（退还冲减场景），不主动调整小数标度。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）、{@code ExportAuditVerifyTest#testExcelGenerationAndMerging}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：写入当前 VO 实例的 {@code totalAmount} 字段</li>
     *   <li>返回流向：无返回值（{@code void}）</li>
     * </ul>
     * </p>
     *
     * @param totalAmount 物资估算总金额（单位：元），建议保留两位小数，允许为 {@code null}
     */
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

    /**
     * 获取该班主要领用物资摘要文本
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：无有效明细或未赋值时返回 {@code null}。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（响应 {@code GET /edu/material/report/by-class}）、通用 {@code ExcelUtil} 反射读取</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回拼接好的物资清单摘要供前端表格快速浏览</li>
     * </ul>
     * </p>
     *
     * @return 物资名称、数量与单位拼接的摘要字符串（分号分隔），未赋值时为 {@code null}
     */
    public String getGoodsSummary() { return goodsSummary; }

    /**
     * 设置该班主要领用物资摘要文本
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：允许传入 {@code null} 或空字符串。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：MyBatis 结果集映射（{@code EduMaterialRecordMapper#selectClassStatList}）</li>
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
     * 获取班级领用具体物资子列表
     * <p>
     * 事务/权限/校验说明：VO 属性读取方法，无事务、权限或参数校验注解。
     * 边界情况：未执行二次装配时为 {@code null}，调用方遍历前必须判空。
     * 异常说明：不主动抛出任何异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Jackson JSON 序列化（供前端表格行展开下钻消费）</li>
     *   <li>内部依赖：引用集合元素类型 {@link EduMaterialDetailReportVo}</li>
     *   <li>下游交互：无</li>
     *   <li>返回流向：返回该班级下的物资明细列表对象引用</li>
     * </ul>
     * </p>
     *
     * @return 班级领用具体物资明细列表，未装配时为 {@code null}
     */
    public List<EduMaterialDetailReportVo> getItemList() { return itemList; }

    /**
     * 设置班级领用具体物资子列表
     * <p>
     * 事务/权限/校验说明：VO 属性写入方法，无事务、权限或参数校验注解。
     * 边界情况：直接保存列表引用（非防御性拷贝），允许传入 {@code null} 或空集合。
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
     * @param itemList 班级领用具体物资明细子列表，允许为 {@code null}
     */
    public void setItemList(List<EduMaterialDetailReportVo> itemList) { this.itemList = itemList; }
}
