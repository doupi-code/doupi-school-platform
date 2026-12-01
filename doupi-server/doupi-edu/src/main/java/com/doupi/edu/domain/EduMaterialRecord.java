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

    /**
     * 获取领退主记录主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>新增未落库前为 {@code null}，插入主表后由 MyBatis 回填自增主键；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 与 {@code returnMaterial} 在主表落库后读取
     *       并写入明细 {@code item.setRecordId(record.getRecordId())}；MyBatis 在 {@code updateEduMaterialRecord} 读取 {@code #{recordId}}；
     *       Jackson 在 {@code GET /edu/material/list} 与 {@code GET /edu/material/{recordId}} 序列化时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.recordId}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.record_id}，并作为外键写入 {@code edu_material_record_item.record_id}。</li>
     *   <li>返回流向：用于绑定主从明细外键、定位待更新主记录，以及作为前端详情/撤销操作的主键标识。</li>
     * </ul>
     *
     * @return 主记录主键 ID（BIGINT），未入库时为 {@code null}
     */
    public Long getRecordId() {
        return recordId;
    }

    /**
     * 设置领退主记录主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；新增入库成功后由 MyBatis {@code useGeneratedKeys="true"} 自动反射调用回填；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code insertEduMaterialRecord} 主键回填及 {@code selectEduMaterialRecordById} /
     *       {@code selectEduMaterialRecordList} 结果映射时反射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.recordId}。</li>
     *   <li>下游交互：对应数据库列 {@code edu_material_record.record_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），使当前主记录对象持有持久化主键以供明细绑定。</li>
     * </ul>
     *
     * @param recordId 主记录主键 ID，可为 {@code null}
     */
    public void setRecordId(Long recordId) {
        this.recordId = recordId;
    }

    /**
     * 获取业务流水单号。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未生成或查询未传过滤条件时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code selectEduMaterialRecordList}（模糊查询）及 {@code insertEduMaterialRecord} 读取 {@code #{recordNo}}；
     *       {@code ExcelUtil} 在 {@code POST /edu/material/export} 反射读取导出“流水单号”列；Jackson 序列化响应。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.recordNo}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.record_no}。</li>
     *   <li>返回流向：落库存储、列表模糊检索或输出至前端与 Excel 台账。</li>
     * </ul>
     *
     * @return 业务流水单号（发放单 {@code LY} 开头、回收单 {@code HS} 开头），可为 {@code null}
     */
    public String getRecordNo() {
        return recordNo;
    }

    /**
     * 设置业务流水单号。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解（写入事务由上层 Service 控制）。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null} 或空串；发放/回收场景由服务端统一生成并覆盖；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 传入 {@code stockSeqService.generateNo("LY")}；
     *       {@code returnMaterial} 传入 {@code stockSeqService.generateNo("HS")}；Spring MVC 绑定查询参数及 MyBatis 映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.recordNo}。</li>
     *   <li>下游交互：最终写入 {@code edu_material_record.record_no}。</li>
     *   <li>返回流向：无返回值（{@code void}），确定本笔领退单的唯一业务编号。</li>
     * </ul>
     *
     * @param recordNo 业务流水单号
     */
    public void setRecordNo(String recordNo) {
        this.recordNo = recordNo;
    }

    /**
     * 获取领退业务类型编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>字典值 {@code "1"}（发放领取）/{@code "2"}（退还回收）；未设置时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.cancelRecord} 读取 {@code record.getRecordType()} 判断撤销库存回滚方向
     *       （{@code "1"} 加回库存，{@code "2"} 扣回完好品库存）；MyBatis 在查询过滤与插入时读取；{@code ExcelUtil} 导出转换中文。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.recordType}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.record_type}。</li>
     *   <li>返回流向：决定单据撤销时的库存逆向操作分支，并作为列表筛选项及台账导出展示字段。</li>
     * </ul>
     *
     * @return 业务类型编码（{@code "1"}=发放领取，{@code "2"}=退还回收），可为 {@code null}
     */
    public String getRecordType() {
        return recordType;
    }

    /**
     * 设置领退业务类型编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>发放/回收业务由 Service 强制写为 {@code "1"}/{@code "2"}，忽略前端伪造值；方法本身允许 {@code null} 且不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 置为 {@code "1"}；
     *       {@code returnMaterial} 置为 {@code "2"}；Spring MVC 在 {@code GET /edu/material/list} 绑定查询参数；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.recordType}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.record_type}。</li>
     *   <li>返回流向：无返回值（{@code void}），标识主单据的出库或入库业务属性。</li>
     * </ul>
     *
     * @param recordType 业务类型编码（{@code "1"}=发放领取，{@code "2"}=退还回收）
     */
    public void setRecordType(String recordType) {
        this.recordType = recordType;
    }

    /**
     * 获取业务场景分类描述。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code selectEduMaterialRecordList}（模糊筛选）与 {@code insertEduMaterialRecord} 读取；
     *       {@code ExcelUtil} 在 {@code POST /edu/material/export} 导出“业务场景”列；Jackson 序列化响应。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.businessCategory}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.business_category}。</li>
     *   <li>返回流向：用于台账场景分类展示、查询筛选及报表统计分组。</li>
     * </ul>
     *
     * @return 业务场景名称（如“教师入职教学套件”“学生选科领书”等），可为 {@code null}
     */
    public String getBusinessCategory() {
        return businessCategory;
    }

    /**
     * 设置业务场景分类描述。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null} 或空串；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /edu/material/grant} / {@code /recovery} 反序列化注入；
     *       Spring MVC 在 {@code GET /list} / {@code POST /export} 绑定查询条件；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.businessCategory}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.business_category}。</li>
     *   <li>返回流向：无返回值（{@code void}），记录单据所属教务业务场景。</li>
     * </ul>
     *
     * @param businessCategory 业务场景分类描述
     */
    public void setBusinessCategory(String businessCategory) {
        this.businessCategory = businessCategory;
    }

    /**
     * 获取领用或归还对象类型编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>字典值 {@code "1"}（教师）/{@code "2"}（学生）/{@code "3"}（班级）；未设置时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 读取 {@code record.getTargetType()}
     *       用于转换同步出库单 {@code StockOut.outType}（{@code "2"} 转为学生领书，其余转为教师领用）；
     *       MyBatis 在查询筛选与插入时读取；{@code ExcelUtil} 导出字典转换。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.targetType}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.target_type}，并影响 {@code edu_stock_out.out_type}。</li>
     *   <li>返回流向：用于同步出库单分类、看板教师/学生人次统计及个人维度报表聚合。</li>
     * </ul>
     *
     * @return 对象类型编码（{@code "1"}=教师，{@code "2"}=学生，{@code "3"}=班级），可为 {@code null}
     */
    public String getTargetType() {
        return targetType;
    }

    /**
     * 设置领用或归还对象类型编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；
     *       Spring MVC 在 {@code GET /list} 绑定筛选条件；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.targetType}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.target_type}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新当前单据的领退对象分类。</li>
     * </ul>
     *
     * @param targetType 对象类型编码（{@code "1"}=教师，{@code "2"}=学生，{@code "3"}=班级）
     */
    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    /**
     * 获取关联对象的业务主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>手工录入姓名未关联系统档案时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code insertEduMaterialRecord} 读取 {@code #{targetId}}；
     *       Jackson 在 {@code GET /list} 与 {@code GET /{recordId}} 序列化响应时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.targetId}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.target_id}。</li>
     *   <li>返回流向：持久化保存或返回前端供档案穿透关联。</li>
     * </ul>
     *
     * @return 关联对象主键 ID（教师/学生/班级 ID），可为 {@code null}
     */
    public Long getTargetId() {
        return targetId;
    }

    /**
     * 设置关联对象的业务主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.targetId}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.target_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），绑定领退对象系统 ID。</li>
     * </ul>
     *
     * @param targetId 关联对象主键 ID，可为 {@code null}
     */
    public void setTargetId(Long targetId) {
        this.targetId = targetId;
    }

    /**
     * 获取领用人或归还人姓名。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解（必填校验在 Service 层执行）。</p>
     * <p><b>边界与异常：</b>若发放/回收时为空字符串或 {@code null}，上层 Service 将抛出 {@code ServiceException}；本方法不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial}（必填校验并写入 {@code StockOut.receiver}）与
     *       {@code returnMaterial}（必填校验）；MyBatis 在列表模糊查询与新增时读取；{@code ExcelUtil} 导出“领用/归还人”列。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.targetName}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.target_name}，并同步写入 {@code edu_stock_out.receiver}。</li>
     *   <li>返回流向：用于业务非空校验、出库单领用人同步、个人对账单分组及台账展示。</li>
     * </ul>
     *
     * @return 领用人或归还人姓名，未填写时为 {@code null}
     */
    public String getTargetName() {
        return targetName;
    }

    /**
     * 设置领用人或归还人姓名。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}，但提交发放/回收时业务层要求非空；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；
     *       Spring MVC 在 {@code GET /list} 绑定模糊查询条件；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.targetName}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.target_name}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新领用/归还人信息。</li>
     * </ul>
     *
     * @param targetName 领用人或归还人姓名
     */
    public void setTargetName(String targetName) {
        this.targetName = targetName;
    }

    /**
     * 获取关联班级主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>非班级领用或未选择班级时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 读取并同步至 {@code StockOut.setClassId}；
     *       MyBatis 在 {@code insertEduMaterialRecord} 读取；Jackson 序列化响应。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.classId}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.class_id}，并同步至 {@code edu_stock_out.class_id}。</li>
     *   <li>返回流向：供库存出库单同步及班级领用汇总报表（{@code GROUP BY r.class_id}）统计使用。</li>
     * </ul>
     *
     * @return 关联班级主键 ID（{@code edu_class.class_id}），可为 {@code null}
     */
    public Long getClassId() {
        return classId;
    }

    /**
     * 设置关联班级主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.classId}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.class_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），记录物资归属班级 ID。</li>
     * </ul>
     *
     * @param classId 关联班级主键 ID，可为 {@code null}
     */
    public void setClassId(Long classId) {
        this.classId = classId;
    }

    /**
     * 获取关联班级名称快照。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未关联班级时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 读取并同步至 {@code StockOut.setClassName}；
     *       MyBatis 在列表模糊查询及新增时读取；{@code ExcelUtil} 导出“关联班级”列；Jackson 序列化响应。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.className}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.class_name}，并同步至 {@code edu_stock_out.class_name}。</li>
     *   <li>返回流向：用于台账展示、出库单同步及班级汇总报表优先取值。</li>
     * </ul>
     *
     * @return 关联班级名称，可为 {@code null}
     */
    public String getClassName() {
        return className;
    }

    /**
     * 设置关联班级名称快照。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；
     *       Spring MVC 在 {@code GET /list} 绑定模糊查询参数；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.className}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.class_name}。</li>
     *   <li>返回流向：无返回值（{@code void}），保存历史班级名称快照。</li>
     * </ul>
     *
     * @param className 关联班级名称
     */
    public void setClassName(String className) {
        this.className = className;
    }

    /**
     * 获取所属年级。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未填写时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 读取并同步至 {@code StockOut.setGrade}；
     *       MyBatis 在 {@code selectEduMaterialRecordList}（精确筛选）与 {@code insertEduMaterialRecord} 读取；
     *       {@code ExcelUtil} 导出“年级”列。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.grade}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.grade}，并同步至 {@code edu_stock_out.grade}。</li>
     *   <li>返回流向：供列表按年级过滤、出库单同步以及班级/个人透视报表分组展示。</li>
     * </ul>
     *
     * @return 所属年级（如“高一”“高二”“高三”），可为 {@code null}
     */
    public String getGrade() {
        return grade;
    }

    /**
     * 设置所属年级。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；
     *       Spring MVC 在 {@code GET /list} 绑定查询参数；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.grade}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.grade}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新单据所属年级。</li>
     * </ul>
     *
     * @param grade 所属年级
     */
    public void setGrade(String grade) {
        this.grade = grade;
    }

    /**
     * 获取所属选科或任教学科。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未填写时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code selectEduMaterialRecordList}（模糊查询）及 {@code insertEduMaterialRecord} 读取；
     *       {@code ExcelUtil} 导出“选科/学科”列；Jackson 序列化响应。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.subject}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.subject}。</li>
     *   <li>返回流向：用于台账展示、按学科筛选及个人对账单导出。</li>
     * </ul>
     *
     * @return 所属选科或学科名称，可为 {@code null}
     */
    public String getSubject() {
        return subject;
    }

    /**
     * 设置所属选科或任教学科。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；
     *       Spring MVC 在 {@code GET /list} 绑定模糊查询参数；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.subject}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.subject}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新单据学科属性。</li>
     * </ul>
     *
     * @param subject 所属选科或学科名称
     */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /**
     * 获取引用的物资套装模版 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>非套装零星领退时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code insertEduMaterialRecord} 读取 {@code #{kitId}}；
     *       Jackson 在 {@code GET /list} 与 {@code GET /{recordId}} 序列化响应时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.kitId}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.kit_id}（逻辑关联 {@code edu_goods_kit.kit_id}）。</li>
     *   <li>返回流向：记录单据与标准套装模版的来源关联。</li>
     * </ul>
     *
     * @return 引用的物资套装 ID，未引用套装时为 {@code null}
     */
    public Long getKitId() {
        return kitId;
    }

    /**
     * 设置引用的物资套装模版 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.kitId}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.kit_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），绑定引用套装 ID。</li>
     * </ul>
     *
     * @param kitId 引用的物资套装 ID，可为 {@code null}
     */
    public void setKitId(Long kitId) {
        this.kitId = kitId;
    }

    /**
     * 获取引用的物资套装名称快照。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>非套装领用时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 读取并在非空时拼接到同步出库单备注 {@code StockOut.remark}；
     *       MyBatis 在 {@code insertEduMaterialRecord} 读取；{@code ExcelUtil} 导出“引用套装”列。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.kitName}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.kit_name}，并间接写入 {@code edu_stock_out.remark}。</li>
     *   <li>返回流向：用于台账展示及出库单备注追溯套装来源。</li>
     * </ul>
     *
     * @return 引用的物资套装名称，可为 {@code null}
     */
    public String getKitName() {
        return kitName;
    }

    /**
     * 设置引用的物资套装名称快照。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.kitName}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.kit_name}。</li>
     *   <li>返回流向：无返回值（{@code void}），保存套装名称快照。</li>
     * </ul>
     *
     * @param kitName 引用的物资套装名称
     */
    public void setKitName(String kitName) {
        this.kitName = kitName;
    }

    /**
     * 获取本次领退单据的物品总件数。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>在 Service 层汇总明细前可能为 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code insertEduMaterialRecord} 读取 {@code #{totalQuantity}}；
     *       {@code ExcelUtil} 导出“总件数”列；Jackson 序列化列表与详情响应。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.totalQuantity}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.total_quantity}（同时被看板 SQL {@code selectMaterialDashboardStats} 汇总）。</li>
     *   <li>返回流向：用于单据列表快速展示件数及工作台实时看板聚合统计。</li>
     * </ul>
     *
     * @return 本单所有明细项数量累加总件数，可为 {@code null}
     */
    public Integer getTotalQuantity() {
        return totalQuantity;
    }

    /**
     * 设置本次领退单据的物品总件数。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>发放/回收业务中由 Service 遍历 {@code itemList} 严格重新计算并覆盖，防止前后端数量不一致；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 与 {@code returnMaterial} 累加后显式赋值；
     *       MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.totalQuantity}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.total_quantity}。</li>
     *   <li>返回流向：无返回值（{@code void}），同步主单总件数与明细合计数一致。</li>
     * </ul>
     *
     * @param totalQuantity 本单物资总件数
     */
    public void setTotalQuantity(Integer totalQuantity) {
        this.totalQuantity = totalQuantity;
    }

    /**
     * 获取实物或签领拍照留存图片 URL。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>该字段非必填，未上传照片时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code insertEduMaterialRecord} 与 {@code updateEduMaterialRecord} 读取；
     *       {@code ExcelUtil} 导出“拍照凭证”列；Jackson 序列化响应供前端预览凭证图片。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.imageUrl}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.image_url}。</li>
     *   <li>返回流向：落库留存或返回前端展示实物签领影像凭证。</li>
     * </ul>
     *
     * @return 拍照留存图片 URL，未上传时为 {@code null}
     */
    public String getImageUrl() {
        return imageUrl;
    }

    /**
     * 设置实物或签领拍照留存图片 URL。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null} 或空字符串；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /grant} / {@code /recovery} 反序列化注入；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.imageUrl}。</li>
     *   <li>下游交互：写入或更新 {@code edu_material_record.image_url}。</li>
     *   <li>返回流向：无返回值（{@code void}），绑定单据拍照凭证地址。</li>
     * </ul>
     *
     * @param imageUrl 拍照留存图片 URL，可为 {@code null}
     */
    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    /**
     * 获取经办教务人员姓名。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>新增判空回退前可能为 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial}（判空兜底并同步至 {@code StockOut.setOperator}）与
     *       {@code returnMaterial}（判空兜底）；MyBatis 在列表模糊筛选与插入时读取；{@code ExcelUtil} 导出“经办教务”列。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.operator}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.operator}，并同步写入 {@code edu_stock_out.operator}。</li>
     *   <li>返回流向：用于审计追踪经办人及同步出库单经办人字段。</li>
     * </ul>
     *
     * @return 经办教务人员姓名，未填充前可能为 {@code null}
     */
    public String getOperator() {
        return operator;
    }

    /**
     * 设置经办教务人员姓名。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>若前端未传，Service 层依次回退为 {@code createBy} 或 {@code "教务处"}；方法本身不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 与 {@code returnMaterial} 在缺省时回填；
     *       Jackson 反序列化、Spring MVC 查询参数绑定及 MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.operator}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.operator}。</li>
     *   <li>返回流向：无返回值（{@code void}），记录单据经办教务人员。</li>
     * </ul>
     *
     * @param operator 经办教务人员姓名
     */
    public void setOperator(String operator) {
        this.operator = operator;
    }

    /**
     * 获取实际经办业务时间。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>新增未指定时返回 {@code null}，由 Service 层补齐当前系统时间；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial}（判空补齐并同步至 {@code StockOut.setOutTime}）与
     *       {@code returnMaterial}（判空补齐）；MyBatis 在 {@code insertEduMaterialRecord} 读取；
     *       Jackson（按 {@code @JsonFormat}）与 {@code ExcelUtil} 格式化输出。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.operateTime}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.operate_time}，并同步至 {@code edu_stock_out.out_time}。</li>
     *   <li>返回流向：作为领退时间展示、出库时间同步及报表按日/月时间区间统计依据。</li>
     * </ul>
     *
     * @return 经办业务时间（{@link Date}），未补齐前可能为 {@code null}
     */
    public Date getOperateTime() {
        return operateTime;
    }

    /**
     * 设置实际经办业务时间。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}（保存前若为空将自动赋 {@code DateUtils.getNowDate()}）；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 与 {@code returnMaterial} 缺省补齐；
     *       Jackson 按 {@code yyyy-MM-dd HH:mm:ss} 反序列化注入；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.operateTime}。</li>
     *   <li>下游交互：写入 {@code edu_material_record.operate_time}。</li>
     *   <li>返回流向：无返回值（{@code void}），确定本笔领退业务的记账时间。</li>
     * </ul>
     *
     * @param operateTime 经办业务时间，可为 {@code null}
     */
    public void setOperateTime(Date operateTime) {
        this.operateTime = operateTime;
    }

    /**
     * 获取领退单据业务状态编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>字典值 {@code "0"}（正常）/{@code "1"}（已撤销）；未赋值时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.cancelRecord} 读取 {@code "1".equals(record.getStatus())} 防止重复撤销；
     *       MyBatis 在 {@code insertEduMaterialRecord} / {@code updateEduMaterialRecord} 读取；{@code ExcelUtil} 转换中文导出。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.status}。</li>
     *   <li>下游交互：映射 {@code edu_material_record.status}（看板与报表均仅统计 {@code status = '0'} 的有效单据）。</li>
     *   <li>返回流向：用于幂等防重撤销判断、前端状态标签展示及台账导出。</li>
     * </ul>
     *
     * @return 单据状态编码（{@code "0"}=正常，{@code "1"}=已撤销），可为 {@code null}
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置领退单据业务状态编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解（撤销事务由 {@code cancelRecord} 管理）。</p>
     * <p><b>边界与异常：</b>新增由 Service 强制置为 {@code "0"}，撤销由 {@code cancelRecord} 置为 {@code "1"}；方法本身不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} / {@code returnMaterial} 置为 {@code "0"}；
     *       {@code cancelRecord} 置为 {@code "1"} 后调用 {@code updateEduMaterialRecord}；MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.status}。</li>
     *   <li>下游交互：写入或更新 {@code edu_material_record.status}。</li>
     *   <li>返回流向：无返回值（{@code void}），驱动单据在“正常”与“已撤销”状态间流转。</li>
     * </ul>
     *
     * @param status 单据状态编码（{@code "0"}=正常，{@code "1"}=已撤销）
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取逻辑删除标志编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>字典值 {@code "0"}（未删除）/{@code "2"}（已删除）；未设置时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code insertEduMaterialRecord} 与 {@code updateEduMaterialRecord} 读取 {@code #{delFlag}}；
     *       Jackson 序列化响应时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.delFlag}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_material_record.del_flag}。</li>
     *   <li>返回流向：用于持久化记录存活状态，所有查询固定过滤 {@code del_flag = '0'}。</li>
     * </ul>
     *
     * @return 逻辑删除标志（{@code "0"}=正常，{@code "2"}=已删除），可为 {@code null}
     */
    public String getDelFlag() {
        return delFlag;
    }

    /**
     * 设置逻辑删除标志编码。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>新增场景下由 Service 强制置为 {@code "0"}；方法本身不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 与 {@code returnMaterial} 显式置为 {@code "0"}；
     *       MyBatis 结果映射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.delFlag}。</li>
     *   <li>下游交互：写入或更新 {@code edu_material_record.del_flag}。</li>
     *   <li>返回流向：无返回值（{@code void}），维护主记录软删除标记。</li>
     * </ul>
     *
     * @param delFlag 逻辑删除标志（{@code "0"}=正常，{@code "2"}=已删除）
     */
    public void setDelFlag(String delFlag) {
        this.delFlag = delFlag;
    }

    /**
     * 获取本次领退单据包含的物资明细列表（非表聚合字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解（非空及明细合法性校验在 Service 层执行）。</p>
     * <p><b>边界与异常：</b>列表分页查询（{@code GET /edu/material/list}）不加载明细，此字段为 {@code null}；
     * 发起发放/回收时若为 {@code null} 或空集合，Service 将抛出 {@code ServiceException}；本方法不抛异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialRecordServiceImpl.grantMaterial} 与 {@code returnMaterial} 遍历校验物资、
     *       计算总件数、扣减/回加库存并批量写入明细表；Jackson 在 {@code GET /edu/material/{recordId}} 序列化详情时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.itemList}。</li>
     *   <li>下游交互：关联从表 {@code edu_material_record_item}（经 {@code EduMaterialRecordItemMapper.batchInsertRecordItems} 落库），
     *       同时联动 {@code edu_goods} 库存更新与 {@code edu_stock_out_item} 出库明细生成。</li>
     *   <li>返回流向：驱动主从事务中的明细落库与库存增减，或在单据详情接口中完整返回前端渲染物品清单。</li>
     * </ul>
     *
     * @return 领退物资明细列表（{@code List<EduMaterialRecordItem>}），列表查询或未装配时可能为 {@code null}
     */
    public List<EduMaterialRecordItem> getItemList() {
        return itemList;
    }

    /**
     * 设置本次领退单据包含的物资明细列表（非表聚合字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null} 或空列表；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduMaterialController#getInfo}（{@code GET /edu/material/{recordId}}）→
     *       {@code EduMaterialRecordServiceImpl.selectEduMaterialRecordById} 查询明细后显式调用 {@code record.setItemList(items)}；
     *       Jackson 在 {@code POST /edu/material/grant} / {@code /recovery} 反序列化请求体 JSON 时反射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.itemList}。</li>
     *   <li>下游交互：数据来自 {@code EduMaterialRecordItemMapper.selectItemsByRecordId} 查询结果或前端提交请求体，不直接映射到主表列。</li>
     *   <li>返回流向：无返回值（{@code void}），完成主单与明细集合的内存聚合装配。</li>
     * </ul>
     *
     * @param itemList 领退物资明细列表（{@code List<EduMaterialRecordItem>}），可为 {@code null}
     */
    public void setItemList(List<EduMaterialRecordItem> itemList) {
        this.itemList = itemList;
    }
}
