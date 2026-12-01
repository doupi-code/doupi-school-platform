package com.doupi.edu.domain;

import java.util.Date;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 教务日常物资领退主记录实体对象，对应数据库表 {@code edu_material_record}。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务物资管理模块）</p>
 * <p><b>所属分层：</b>Entity/Domain/DTO/VO（业务域实体层，同时承担分页条件查询入参、领退登记请求体及 Excel 台账导出模型职责）</p>
 * <p><b>核心职责与功能定位：</b>
 * 记录校园教务日常发生的每一笔物资“发放领取”与“退还回收”业务主单，涵盖业务流水号、业务类型、业务场景、
 * 领退对象（教师/学生/班级）、关联班级/年级/学科、引用物资套装、总件数、拍照凭证、经办人与经办时间、单据状态等信息；
 * 并通过非表聚合属性 {@link #itemList} 挂载明细从表（{@code edu_material_record_item}）的物品清单，
 * 实现主从单据的一体化接收、事务落库、库存联动及详情回显。
 * </p>
 * <p><b>依赖核心组件/库：</b>
 * <ul>
 *   <li>继承 {@link BaseEntity}：复用 {@link java.io.Serializable} 序列化支持、审计字段（{@code createBy}/{@code createTime}/{@code updateBy}/{@code updateTime}/{@code remark}）
 *       及动态查询参数容器 {@code params}（列表查询中利用 {@code params.beginTime}/{@code params.endTime} 按经办日期范围过滤）。</li>
 *   <li>{@link Excel}（{@code com.doupi.common.annotation.Excel}）：配合 {@code ExcelUtil<EduMaterialRecord>} 声明台账导出列名、日期格式与字典值转换表达式。</li>
 *   <li>{@link JsonFormat}（Jackson）：控制 {@link #operateTime} 在前后端 JSON 交互中的日期时间格式（{@code yyyy-MM-dd HH:mm:ss}）。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与适用场景：</b>
 * 面向教务处物资领退工作台，支撑教师入职办公套件领用、学生选科发书、日常零星文具申领、班级公用物资领用、
 * 教师离职交接回收、学生退学退书及误操作单据撤销（含自动库存回滚）等全流程业务，也是后续班级/个人/大屏统计报表的基础事实主表模型。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code EduMaterialController}（基础路径 {@code /edu/material}）：
 *           {@code GET /list}（分页查询）、{@code GET /{recordId}}（查单据及明细）、
 *           {@code POST /grant}（物资发放登记）、{@code POST /recovery}（物资退还回收登记）、
 *           {@code PUT /cancel/{recordId}}（撤销领退单）、{@code POST /export}（导出领退流水台账）。</li>
 *       <li>{@code IEduMaterialRecordService} / {@code EduMaterialRecordServiceImpl}：
 *           {@code selectEduMaterialRecordById}、{@code selectEduMaterialRecordList}、
 *           {@code grantMaterial}（校验库存、生成 {@code LY} 单号、扣减库存并同步生成出库单）、
 *           {@code returnMaterial}（生成 {@code HS} 单号、完好品回加库存）、
 *           {@code cancelRecord}（按单据类型逆向回滚库存并更新 {@code status = "1"}）。</li>
 *       <li>{@code EduMaterialRecordMapper}（及 {@code EduMaterialRecordMapper.xml}）：
 *           提供主表 CRUD（{@code selectEduMaterialRecordById}、{@code selectEduMaterialRecordList}、
 *           {@code insertEduMaterialRecord}、{@code updateEduMaterialRecord}）及基于 {@code edu_material_record} 的多维报表聚合查询。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>父类 {@link BaseEntity}、明细实体 {@link EduMaterialRecordItem}、导出注解 {@link Excel}、时间格式注解 {@link JsonFormat}。</li>
 *       <li>数据库主表 {@code edu_material_record}，业务事务中联动明细表 {@code edu_material_record_item}、
 *           库存物资表 {@code edu_goods} 以及同步出库台账表 {@code edu_stock_out} / {@code edu_stock_out_item}。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public class EduMaterialRecord extends BaseEntity
{
    /** 序列化版本唯一标识，保障对象序列化与反序列化过程的版本一致性 */
    private static final long serialVersionUID = 1L;

    /**
     * 领退主记录主键 ID。
     * <p>对应数据库字段：{@code edu_material_record.record_id}（BIGINT，自增主键）</p>
     * <p>业务约束：新增时由 {@code insertEduMaterialRecord} 通过 {@code useGeneratedKeys="true" keyProperty="recordId"}
     * 自动回填，随后下发至所有 {@link #itemList} 明细作为外键。</p>
     */
    private Long recordId;

    /**
     * 业务流水单号。
     * <p>对应数据库字段：{@code edu_material_record.record_no}（VARCHAR，唯一业务单号）</p>
     * <p>生成规则：由 {@code IStockSeqService.generateNo} 生成，发放单前缀 {@code "LY"}，回收单前缀 {@code "HS"}；
     * 列表查询支持按单号模糊匹配；Excel 导出列名“流水单号”。</p>
     */
    @Excel(name = "流水单号")
    private String recordNo;

    /**
     * 领退业务类型编码。
     * <p>对应数据库字段：{@code edu_material_record.record_type}（CHAR/VARCHAR）</p>
     * <p>字典值说明：
     * {@code "1"} = 发放领取（出库扣减库存，由 {@code grantMaterial} 强制写入）；
     * {@code "2"} = 退还回收（完好品回收入库，由 {@code returnMaterial} 强制写入）。
     * </p>
     * <p>导出映射：通过 {@code @Excel(readConverterExp = "1=发放领取,2=退还回收")} 转为中文导出。</p>
     */
    @Excel(name = "业务类型", readConverterExp = "1=发放领取,2=退还回收")
    private String recordType;

    /**
     * 业务场景分类描述。
     * <p>对应数据库字段：{@code edu_material_record.business_category}（VARCHAR）</p>
     * <p>常见取值：教师入职教学套件 / 学生选科领书 / 日常零星文具申领 / 班级领用 / 教师离职交接 / 学生退学退书 / 其他。</p>
     * <p>查询特性：列表及统计报表均支持模糊筛选；Excel 导出列名“业务场景”。</p>
     */
    @Excel(name = "业务场景")
    private String businessCategory;

    /**
     * 领用或归还对象类型编码。
     * <p>对应数据库字段：{@code edu_material_record.target_type}（CHAR/VARCHAR）</p>
     * <p>字典值说明：
     * {@code "1"} = 教师；
     * {@code "2"} = 学生；
     * {@code "3"} = 班级（报表中展示为“班级公用”）。
     * </p>
     * <p>联动规则：发放同步生成库存出库单（{@code StockOut}）时，{@code "2"} 映射为出库类型 {@code "2"}（学生领书），
     * 其余值映射为 {@code "1"}（教师领用）。</p>
     */
    @Excel(name = "对象类型", readConverterExp = "1=教师,2=学生,3=班级")
    private String targetType;

    /**
     * 关联对象业务主键 ID。
     * <p>对应数据库字段：{@code edu_material_record.target_id}（BIGINT，可空）</p>
     * <p>业务含义：当领退对象从系统人员/班级档案选取时，记录对应教师 ID、学生 ID 或班级 ID；手工临时填写姓名时允许为 {@code null}。</p>
     */
    private Long targetId;

    /**
     * 领用人或归还人姓名。
     * <p>对应数据库字段：{@code edu_material_record.target_name}（VARCHAR）</p>
     * <p>业务约束：发放（{@code grantMaterial}）与回收（{@code returnMaterial}）均强校验非空，否则抛出 {@code ServiceException}；
     * 同时用于同步出库单的领用人（{@code StockOut.receiver}）及个人领用汇总报表分组键。</p>
     */
    @Excel(name = "领用/归还人")
    private String targetName;

    /**
     * 关联班级主键 ID。
     * <p>对应数据库字段：{@code edu_material_record.class_id}（BIGINT，逻辑关联 {@code edu_class.class_id}，可空）</p>
     * <p>业务用途：用于按班级维度透视统计物资领用消耗，并同步写入库存出库单（{@code StockOut.classId}）；
     * 非班级维度领用（如公用/教师个人）可为 {@code null}。</p>
     */
    private Long classId;

    /**
     * 关联班级名称快照。
     * <p>对应数据库字段：{@code edu_material_record.class_name}（VARCHAR，可空）</p>
     * <p>业务用途：冗余记录发生领退时的班级名称，避免后续班级更名影响历史台账；若为空，统计报表会通过子查询兜底读取 {@code edu_class.class_name}。</p>
     */
    @Excel(name = "关联班级")
    private String className;

    /**
     * 所属年级。
     * <p>对应数据库字段：{@code edu_material_record.grade}（VARCHAR，可空）</p>
     * <p>常见取值：如高一、高二、高三、复读部等；列表查询按精确等值过滤，并同步写入库存出库单与多维透视报表。</p>
     */
    @Excel(name = "年级")
    private String grade;

    /**
     * 所属选科或任教学科。
     * <p>对应数据库字段：{@code edu_material_record.subject}（VARCHAR，可空）</p>
     * <p>常见取值：如物理类、历史类、物化生、语文、数学等；用于学生选科领书及教师学科物资归属追溯。</p>
     */
    @Excel(name = "选科/学科")
    private String subject;

    /**
     * 引用的物资套装模版 ID。
     * <p>对应数据库字段：{@code edu_material_record.kit_id}（BIGINT，逻辑关联 {@code edu_goods_kit.kit_id}，可空）</p>
     * <p>业务含义：若本次发放基于某个预定义物资套装一键带出，则记录该套装 ID；日常零星领用或退还时为 {@code null}。</p>
     */
    private Long kitId;

    /**
     * 引用的物资套装名称快照。
     * <p>对应数据库字段：{@code edu_material_record.kit_name}（VARCHAR，可空）</p>
     * <p>业务联动：非空时，发放流程会在同步生成的 {@code StockOut.remark} 中追加 {@code " (套装: " + kitName + ")"} 便于审计追溯。</p>
     */
    @Excel(name = "引用套装")
    private String kitName;

    /**
     * 本次领退单据的物品总件数。
     * <p>对应数据库字段：{@code edu_material_record.total_quantity}（INT）</p>
     * <p>计算规则：不依赖前端传入，由 {@code EduMaterialRecordServiceImpl.grantMaterial} / {@code returnMaterial}
     * 遍历 {@link #itemList} 累加各明细 {@code quantity} 后统一回填落库，用于看板实时指标统计。</p>
     */
    @Excel(name = "总件数")
    private Integer totalQuantity;

    /**
     * 实物或签领拍照留存图片 URL。
     * <p>对应数据库字段：{@code edu_material_record.image_url}（VARCHAR，非必填）</p>
     * <p>业务用途：保存现场发放签收或回收验货时的影像凭证地址，支持后续通过更新接口补充修改。</p>
     */
    @Excel(name = "拍照凭证")
    private String imageUrl;

    /**
     * 经办教务人员姓名。
     * <p>对应数据库字段：{@code edu_material_record.operator}（VARCHAR）</p>
     * <p>默认回退规则：若请求未指定经办人，服务端按顺序回退使用 {@code createBy}（当前登录用户名），若仍为空则默认写入 {@code "教务处"}。</p>
     */
    @Excel(name = "经办教务")
    private String operator;

    /**
     * 实际经办业务时间。
     * <p>对应数据库字段：{@code edu_material_record.operate_time}（DATETIME）</p>
     * <p>格式化与默认值：JSON 与 Excel 统一按 {@code yyyy-MM-dd HH:mm:ss} 格式化；新增时若未传则由服务端默认取当前时间，
     * 也是列表默认倒序排列（{@code operate_time DESC, record_id DESC}）及看板当日统计的基准时间列。</p>
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "经办时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date operateTime;

    /**
     * 领退单据业务状态编码。
     * <p>对应数据库字段：{@code edu_material_record.status}（CHAR/VARCHAR）</p>
     * <p>字典值说明：
     * {@code "0"} = 正常生效（新增默认赋值，纳入工作台看板及所有统计报表口径）；
     * {@code "1"} = 已撤销作废（由 {@code cancelRecord} 逆向回滚库存后置为该状态，不可重复撤销且不计入统计报表）。
     * </p>
     */
    @Excel(name = "状态", readConverterExp = "0=正常,1=已撤销")
    private String status;

    /**
     * 逻辑删除标志编码。
     * <p>对应数据库字段：{@code edu_material_record.del_flag}（CHAR）</p>
     * <p>字典值说明：{@code "0"} = 正常未删除（新增默认赋值）；{@code "2"} = 已逻辑删除。
     * 所有查询与报表 SQL 均强制附加 {@code del_flag = '0'} 过滤条件。</p>
     */
    private String delFlag;

    /**
     * 本次领退单据包含的物资明细列表（非 {@code edu_material_record} 表字段，主从聚合子集）。
     * <p>对应从表：{@code edu_material_record_item}（元素类型 {@link EduMaterialRecordItem}）。</p>
     * <p>业务用途：
     * 1）发起发放（{@code POST /edu/material/grant}）或回收（{@code POST /edu/material/recovery}）时作为必填明细数组提交；
     * 2）查询详情（{@code GET /edu/material/{recordId}}）时由 {@code selectEduMaterialRecordById} 查询明细表后装配返回。
     * </p>
     */
    // 非数据库表列，作为聚合根子集合承载一单多品明细，简化前后端主从事务提交与详情回显
    private List<EduMaterialRecordItem> itemList;

    public Long getRecordId() {
        return recordId;
    }

    public void setRecordId(Long recordId) {
        this.recordId = recordId;
    }

    public String getRecordNo() {
        return recordNo;
    }

    public void setRecordNo(String recordNo) {
        this.recordNo = recordNo;
    }

    public String getRecordType() {
        return recordType;
    }

    public void setRecordType(String recordType) {
        this.recordType = recordType;
    }

    public String getBusinessCategory() {
        return businessCategory;
    }

    public void setBusinessCategory(String businessCategory) {
        this.businessCategory = businessCategory;
    }

    public String getTargetType() {
        return targetType;
    }

    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    public Long getTargetId() {
        return targetId;
    }

    public void setTargetId(Long targetId) {
        this.targetId = targetId;
    }

    public String getTargetName() {
        return targetName;
    }

    public void setTargetName(String targetName) {
        this.targetName = targetName;
    }

    public Long getClassId() {
        return classId;
    }

    public void setClassId(Long classId) {
        this.classId = classId;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getGrade() {
        return grade;
    }

    public void setGrade(String grade) {
        this.grade = grade;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public Long getKitId() {
        return kitId;
    }

    public void setKitId(Long kitId) {
        this.kitId = kitId;
    }

    public String getKitName() {
        return kitName;
    }

    public void setKitName(String kitName) {
        this.kitName = kitName;
    }

    public Integer getTotalQuantity() {
        return totalQuantity;
    }

    public void setTotalQuantity(Integer totalQuantity) {
        this.totalQuantity = totalQuantity;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getOperator() {
        return operator;
    }

    public void setOperator(String operator) {
        this.operator = operator;
    }

    public Date getOperateTime() {
        return operateTime;
    }

    public void setOperateTime(Date operateTime) {
        this.operateTime = operateTime;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDelFlag() {
        return delFlag;
    }

    public void setDelFlag(String delFlag) {
        this.delFlag = delFlag;
    }

    public List<EduMaterialRecordItem> getItemList() {
        return itemList;
    }

    public void setItemList(List<EduMaterialRecordItem> itemList) {
        this.itemList = itemList;
    }
}
