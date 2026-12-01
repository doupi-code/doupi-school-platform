package com.doupi.edu.mapper;

import java.util.List;
import java.util.Map;
import com.doupi.edu.domain.EduMaterialRecord;
import com.doupi.edu.domain.vo.EduMaterialClassStatVo;
import com.doupi.edu.domain.vo.EduMaterialDetailReportVo;
import com.doupi.edu.domain.vo.EduMaterialPersonStatVo;

/**
 * 教务日常物资领退记录 Mapper 接口
 * <p>
 * 所属分层：Mapper（持久层 / 数据访问层），隶属于 {@code doupi-edu} 教务管理模块，
 * 对应 MyBatis 映射文件 {@code classpath:mapper/edu/EduMaterialRecordMapper.xml}。<br>
 * 核心职责：提供教务日常物资领用发放与退还回收主表（{@code edu_material_record}）的基础 CRUD、
 * 实时工作台看板统计、多维报表聚合（大屏 KPI、品类分布、班级排行 TOP10、月度走势、高频物资 TOP8）、
 * 以及面向分页展示与合并单元格 Excel 导出的单品/班级/个人穿透明细查询能力。<br>
 * 整体功能定位：作为教务日常物资流转与审计分析的底层数据访问入口，所有写操作均由上层 Service 统一管控事务与库存一致性，
 * 所有统计与报表查询均通过 SQL 聚合与过滤口径保障跨页面、跨导出文件统计数据的一致性。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 映射引擎：通过 XML 动态 SQL 与 {@code resultMap} / {@code HashMap} / VO 完成实体与多表聚合结果绑定</li>
 *   <li>PageHelper 6.1.1（由上游 Controller/Service 间接触发）：对 {@code selectEduMaterialRecordList}、{@code selectDetailReportList}、
 *       {@code selectClassStatList}、{@code selectPersonStatList} 执行物理分页拦截</li>
 *   <li>领域模型与报表 VO：{@link EduMaterialRecord}、{@link EduMaterialDetailReportVo}、
 *       {@link EduMaterialClassStatVo}、{@link EduMaterialPersonStatVo}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 适用于教务处教师办公品/教学套件发放、学生教材领用、离职退学物资回收、误录单据撤销、
 * 工作台今日实时数据看板、教务物资领退大屏可视化分析，以及按班级/个人/单品维度的财务审计与 Excel 对账导出。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（核心业务实现类，承接 {@code EduMaterialController} 暴露的 {@code /edu/material/**} 接口）</li>
 *       <li>{@code com.doupi.edu.ExportAuditVerifyTest}（单元测试中通过 JDK 动态代理 Mock 本接口以验证多 Sheet 审计 Excel 导出与单元格合并逻辑）</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML：{@code doupi-edu/src/main/resources/mapper/edu/EduMaterialRecordMapper.xml}</li>
 *       <li>关联数据表：{@code edu_material_record}（领退主表）、{@code edu_material_record_item}（领退明细表）、
 *           {@code edu_goods}（物资主档表）、{@code edu_class}（班级表，用于补全缺失班级名称）、
 *           {@code edu_stock_in_item}（入库明细表，子查询最近一次入库参考单价用于金额估算）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public interface EduMaterialRecordMapper 
{
    /**
     * 根据主键查询单条教务日常物资领退记录详情
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>根据主表主键 {@code record_id} 精确查询 {@code edu_material_record} 全量字段；</li>
     *   <li>强制附加逻辑删除过滤条件 {@code del_flag = '0'}，避免返回已被逻辑清理的数据。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：Mapper 接口无 {@code @Transactional}；只读查询时无事务，被 {@code cancelRecord} 调用时运行在 Service 写事务中；</li>
     *   <li>权限校验与参数校验：Mapper 层不标注 {@code @PreAuthorize} 或 {@code @Validated}，均由 Controller 与 Service 层保证。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>当 {@code recordId} 为 {@code null}、对应记录不存在或已被逻辑删除（{@code del_flag != '0'}）时返回 {@code null}；</li>
     *   <li>注意本方法仅查询主表记录，不自动填充 {@code itemList}（由 Service 层按需另行查询明细表）；</li>
     *   <li>底层 SQL 执行异常时由 MyBatis 包装为 {@code PersistenceException}（Spring 转换为 {@code DataAccessException}）向上抛出。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/{recordId}}（{@code EduMaterialController#getInfo} → {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordById}）
     *       与 {@code PUT /edu/material/cancel/{recordId}}（{@code EduMaterialController#cancel} → {@code EduMaterialRecordServiceImpl#cancelRecord}）</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectEduMaterialRecordById}（复用 {@code selectEduMaterialRecordVo} 片段与 {@code EduMaterialRecordResult} 映射）</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回至 {@code EduMaterialRecordServiceImpl}（用于挂载明细后返回前端详情，或在撤销前校验单据状态与类型）</li>
     * </ul>
     * </p>
     *
     * @param recordId 领退记录主键 ID，非空正整数，对应 {@code edu_material_record.record_id}
     * @return 匹配的 {@link EduMaterialRecord} 实体对象（不含子明细 {@code itemList}）；未命中或已逻辑删除时返回 {@code null}
     */
    public EduMaterialRecord selectEduMaterialRecordById(Long recordId);

    /**
     * 按多条件动态查询教务日常物资领退主记录列表
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>固定过滤未逻辑删除记录（{@code del_flag = '0'}），不限制 {@code status}（允许在流水列表中同时看到正常与已撤销单据）；</li>
     *   <li>依据入参动态拼接单号/场景/领用人/班级/学科/经办人模糊匹配、领退类型/对象类型/年级精确匹配，以及 {@code params.beginTime} 至 {@code params.endTime} 日期范围过滤；</li>
     *   <li>默认按经办时间 {@code operate_time desc}、主键 {@code record_id desc} 倒序排列返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读列表/导出查询）；</li>
     *   <li>权限与参数校验：Mapper 层无注解，由 Controller {@code @PreAuthorize} 控制访问；</li>
     *   <li>分页说明：若上游 Controller 先调用 {@code startPage()} 则由 PageHelper 6.1.1 自动追加 {@code LIMIT} 与总数统计；导出场景下不启用分页。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>所有过滤字段为 {@code null} 或空串时退化为查询全部有效流水记录；无匹配数据时返回空集合 {@code []}，不会返回 {@code null}；</li>
     *   <li>需注意 XML 中直接访问 {@code params.beginTime}/{@code params.endTime}，入参 {@code record} 若为外部构造对象需确保 {@code getParams()} 非空（{@code BaseEntity#getParams()} 已默认懒初始化）。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/list}（{@code EduMaterialController#list}）与 {@code POST /edu/material/export}（{@code EduMaterialController#export}）
     *       → {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordList}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectEduMaterialRecordList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回至 {@code EduMaterialController}，经 {@code getDataTable} 包装为分页结果或交由 {@code ExcelUtil} 导出 Excel</li>
     * </ul>
     * </p>
     *
     * @param record 查询过滤条件载体 {@link EduMaterialRecord}，支持 {@code recordNo}、{@code recordType}、{@code businessCategory}、
     *               {@code targetType}、{@code targetName}、{@code className}、{@code grade}、{@code subject}、{@code operator}
     *               及 {@code params.beginTime}/{@code params.endTime}
     * @return 符合条件的 {@link EduMaterialRecord} 列表（无结果时返回空 {@link List}）
     */
    public List<EduMaterialRecord> selectEduMaterialRecordList(EduMaterialRecord record);

    /**
     * 新增教务日常物资领退主记录
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>使用动态 {@code <trim>} 按非空字段向 {@code edu_material_record} 插入发放或回收主记录；</li>
     *   <li>通过 MyBatis {@code useGeneratedKeys="true"} 与 {@code keyProperty="recordId"} 将数据库自增主键自动回填至入参 {@code record} 对象，
     *       以便紧随其后的明细批量插入（{@code EduMaterialRecordItemMapper#batchInsertRecordItems}）获取主外键关联。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：本接口无注解，但所有上游调用方（{@code grantMaterial}、{@code returnMaterial}）均运行在 {@code @Transactional(rollbackFor = Exception.class)} 事务中；</li>
     *   <li>权限与参数校验：由 Controller 权限注解与 Service 层前置非空/库存校验保障。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>主键唯一或业务单号 {@code record_no} 唯一约束冲突时抛出 {@code DuplicateKeyException}（{@code DataAccessException} 子类），触发 Service 事务整体回滚；</li>
     *   <li>必填字段缺失且无默认值时触发数据库 {@code DataIntegrityViolationException}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/grant}（{@code EduMaterialController#grant} → {@code EduMaterialRecordServiceImpl#grantMaterial}）
     *       与 {@code POST /edu/material/recovery}（{@code EduMaterialController#recovery} → {@code EduMaterialRecordServiceImpl#returnMaterial}）</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.insertEduMaterialRecord}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回插入影响行数至 Service，同时将自增 {@code recordId} 回填至入参对象供后续写入 {@code edu_material_record_item}</li>
     * </ul>
     * </p>
     *
     * @param record 待新增的领退主记录实体，{@code recordNo}（LY/HS 前缀）、{@code recordType}（1发放/2回收）、{@code targetName}、
     *               {@code totalQuantity}、{@code status}（0正常）、{@code delFlag}（0未删）等已由 Service 初始化
     * @return 数据库受影响行数（正常插入成功时返回 {@code 1}）
     */
    public int insertEduMaterialRecord(EduMaterialRecord record);

    /**
     * 更新教务日常物资领退记录状态或局部属性（主要用于撤销作废）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>按 {@code record_id = #{recordId}} 精准匹配主记录；</li>
     *   <li>动态更新非空的 {@code status}（如设为 {@code '1'} 已撤销）、{@code delFlag}、{@code imageUrl}、{@code remark}、{@code updateBy} 及 {@code updateTime}。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：调用方 {@code EduMaterialRecordServiceImpl#cancelRecord} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保证与库存回滚同一事务提交；</li>
     *   <li>权限与参数校验：由 Controller 与 Service 前置校验单据存在性及未处于已撤销状态。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若 {@code record.getRecordId()} 为 {@code null} 或库中无此 ID，更新受影响行数为 {@code 0}；</li>
     *   <li>注意 XML 仅开放了状态、删除标识、图片、备注与审计字段的更新，故意屏蔽对领用数量与对象等历史事实字段的篡改，保障审计不可变性。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/material/cancel/{recordId}}（{@code EduMaterialController#cancel} → {@code EduMaterialRecordServiceImpl#cancelRecord}）</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.updateEduMaterialRecord}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回更新影响行数至 {@code EduMaterialRecordServiceImpl#cancelRecord}，最终经 {@code Controller#toAjax} 响应前端</li>
     * </ul>
     * </p>
     *
     * @param record 含主键 {@code recordId} 及待变更字段（典型为 {@code status = "1"} 与 {@code updateTime}）的实体对象
     * @return 数据库受影响行数（正常更新为 {@code 1}，未匹配记录时为 {@code 0}）
     */
    public int updateEduMaterialRecord(EduMaterialRecord record);

    /**
     * 统计日常领退工作台实时看板核心数据
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>限定有效单据口径 {@code del_flag = '0' and status = '0'}（自动剔除已删除与已撤销单据）；</li>
     *   <li>基于数据库当前日期 {@code curdate()} 聚合统计今日发放笔数/件数与今日回收笔数/件数；</li>
     *   <li>全量统计历史累计领用独立教师人数（{@code target_type = '1'}）、独立学生人数（{@code target_type = '2'}）及累计发放/回收总件数。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读全表聚合查询）；</li>
     *   <li>权限与参数校验：无入参，由 Controller {@code @PreAuthorize("@ss.hasPermi('edu:material:list')")} 鉴权。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>表内无有效记录时，所有指标均通过 {@code coalesce(..., 0)} 兜底返回 {@code 0}，不会返回字段缺失或空值（Map 本身非空）；</li>
     *   <li>今日统计依赖数据库服务器 {@code curdate()} 时区与 {@code operate_time} 保持一致。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/stats}（{@code EduMaterialController#getStats} → {@code EduMaterialRecordServiceImpl#selectMaterialDashboardStats}）</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectMaterialDashboardStats}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回包含 8 个统计指标键值的 Map 至 Controller 包装为 {@code AjaxResult}，驱动工作台顶部统计卡片渲染</li>
     * </ul>
     * </p>
     *
     * @return 工作台看板聚合指标 {@link Map}，固定包含键：
     *         {@code todayGrantCount}、{@code todayGrantQuantity}、{@code todayReturnCount}、{@code todayReturnQuantity}、
     *         {@code totalTeacherCount}、{@code totalStudentCount}、{@code grandTotalGrantQty}、{@code grandTotalReturnQty}
     */
    public Map<String, Object> selectMaterialDashboardStats();

    /**
     * 查询最细化领退台账（单品粒度穿透至各班、个人及各个物资）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>关联 {@code edu_material_record}（主表）JOIN {@code edu_material_record_item}（明细）LEFT JOIN {@code edu_goods}（物资主档），
     *       仅统计有效单据（{@code r.del_flag = '0' AND r.status = '0'}）；</li>
     *   <li>通过 {@code CASE} 映射业务类型名称、对象类型名称、物资分类名称；若主表缺少班级名称则子查询 {@code edu_class} 补全并兜底为“通用公用”；</li>
     *   <li>子查询 {@code edu_stock_in_item} 获取对应物资最近一次入库单价（无记录则兜底 {@code 0.00}），并计算单行参考金额 {@code quantity * price}；</li>
     *   <li>按条件动态过滤后，按 {@code operate_time DESC, item_id DESC} 倒序返回单品流水。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读多表联查，可与 PageHelper 分页插件配合使用）；</li>
     *   <li>权限与参数校验：由 Controller 层按列表查询或导出权限分别鉴权，所有 {@code params} 过滤条件均为可选。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>{@code params} 为空 Map 时查询全量有效单品明细；无结果返回空集合 {@code []}；</li>
     *   <li>单品记录存在但对应物资尚未有过入库价格记录时，{@code price} 与 {@code amount} 兜底为 {@code 0.00}，避免空指针或乘法溢出。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/material/report/detail}（{@code EduMaterialController#getReportDetailList}，分页）</li>
     *       <li>{@code POST /edu/material/report/export/detail}（{@code EduMaterialController#exportReportDetail}，平铺导出）</li>
     *       <li>{@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive} → {@code buildDetailReportSheet}，导出 Sheet 4）</li>
     *       <li>{@code ExportAuditVerifyTest}（单元测试 Mock 验证）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectDetailReportList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link EduMaterialDetailReportVo} 列表至 Service/Controller 用于前端穿透表格渲染或 Excel 台账导出</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），支持 {@code recordType}、{@code businessCategory}、{@code targetType}、
     *               {@code targetName}、{@code grade}、{@code classId}、{@code className}、{@code goodsId}、{@code goodsName}、
     *               {@code category}、{@code beginTime}、{@code endTime}
     * @return 最细化单品台账 {@link EduMaterialDetailReportVo} 列表（无数据返回空 {@link List}）
     */
    public List<EduMaterialDetailReportVo> selectDetailReportList(Map<String, Object> params);

    /**
     * 查询各班级物资领用汇总透视列表
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>基于有效单据及其明细按 {@code (r.class_id, r.grade)} 分组聚合；</li>
     *   <li>计算每个班级的领用单据数（{@code COUNT(DISTINCT record_id)}）、净领用总件数（发放计正、回收计负）、
     *       物资种类数、领用独立人次、按最近入库单价折算的净总估值，以及 {@code GROUP_CONCAT} 拼接的物资清单摘要；</li>
     *   <li>按净领用总件数 {@code totalQuantity DESC} 降序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读分组聚合查询）；</li>
     *   <li>分页说明：支持在分页查询接口中被 PageHelper 拦截分页，在透视 Excel 导出中被全量读取。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>未关联具体班级的公用/个人流水以 {@code classId = 0}、{@code grade = '全校通用'}、{@code className = '通用公用'} 归并；</li>
     *   <li>若统计区间内班级退还量超过发放量，{@code totalQuantity} 与 {@code totalAmount} 可能为负值，真实体现净变动；</li>
     *   <li>注意 {@code goodsSummary} 受限于 MySQL {@code group_concat_max_len} 参数长度，超长时可能被截断（仅用于列表概览展示，精准导出请使用 {@link #selectClassGoodsItemsList}）。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/material/report/by-class}（{@code EduMaterialController#getReportByClass}，分页）</li>
     *       <li>{@code POST /edu/material/report/export/by-class}（{@code EduMaterialController#exportReportByClass} → {@code buildClassStatSheet}）</li>
     *       <li>{@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive} → {@code buildClassStatSheet}）</li>
     *       <li>{@code ExportAuditVerifyTest}（单元测试 Mock 验证）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectClassStatList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link EduMaterialClassStatVo} 列表，供前端班级透视表展示或与 {@link #selectClassGoodsItemsList} 联合构建合并单元格 Excel</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），过滤字段与 {@link #selectDetailReportList} 一致
     * @return 各班级领用汇总 {@link EduMaterialClassStatVo} 列表（无数据返回空 {@link List}）
     */
    public List<EduMaterialClassStatVo> selectClassStatList(Map<String, Object> params);

    /**
     * 查询各班级物资明细单项列表（专用于 Excel 合并单元格展开导出）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>沿用与 {@link #selectClassStatList} 相同的有效单据与筛选条件；</li>
     *   <li>按 {@code (r.class_id, r.grade, item.goods_id, goodsName, spec, unit, categoryName)} 分组聚合，
     *       汇总每个班级下每种物资的净领用数量、最近入库参考单价及净估值金额；</li>
     *   <li>按 {@code r.class_id, quantity DESC} 排序输出，确保同班级多种物资连续排列。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读分组聚合查询）；</li>
     *   <li>设计意图：复用 {@link EduMaterialDetailReportVo} 承载“班级+单品”聚合子行，避免为导出中间结构额外增设冗余 VO 类。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>上游 {@code EduMaterialRecordServiceImpl#buildClassStatSheet} 使用 {@code classId + "_" + grade} 作为聚合键将本方法结果与班级汇总列表关联；</li>
     *   <li>若某班级下不存在任何单品行，Service 会自动兜底填充占位空单元格，不会越界或报空指针。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/by-class}（{@code EduMaterialController#exportReportByClass}）
     *       与 {@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive}）
     *       → {@code EduMaterialRecordServiceImpl#buildClassStatSheet}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectClassGoodsItemsList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回至 {@code buildClassStatSheet}，驱动每物资一行展开及左侧班级信息列的跨行合并单元格生成</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），须与同期调用的 {@link #selectClassStatList} 传入相同过滤参数以保证口径对齐
     * @return 班级-物资聚合明细 {@link EduMaterialDetailReportVo} 列表（无数据返回空 {@link List}）
     */
    // 返回值复用 EduMaterialDetailReportVo 承载“班级 + 单品”聚合明细行，供 Service 按 classId_grade 键合并左侧单元格
    public List<EduMaterialDetailReportVo> selectClassGoodsItemsList(Map<String, Object> params);

    /**
     * 查询个人（教师/学生/班级公用）物资领用汇总透视列表
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>基于有效单据及其明细按 {@code (r.target_type, r.target_name)} 分组聚合；</li>
     *   <li>统计每位领用对象的经办单据数、净领用总件数（发放计正、回收计负）、物资品类数、净总估值、代表性班级/年级/学科及物资摘要；</li>
     *   <li>按净领用总件数 {@code totalQuantity DESC} 降序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读分组聚合查询）；</li>
     *   <li>分页说明：支持在分页接口中被 PageHelper 拦截分页，在个人对账单导出中被全量拉取。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>同一人名下存在多条跨班级记录时，通过 {@code MAX(class_name)} 与子查询兜底展示代表性班级，无班级时返回 {@code "-"}；</li>
     *   <li>不同 {@code targetType} 下的同名人员（如教师与学生同名）不会错误合并统计；但同 {@code targetType} 下纯按 {@code targetName} 分组。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/material/report/by-person}（{@code EduMaterialController#getReportByPerson}，分页）</li>
     *       <li>{@code POST /edu/material/report/export/by-person}（{@code EduMaterialController#exportReportByPerson} → {@code buildPersonStatSheet}）</li>
     *       <li>{@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive} → {@code buildPersonStatSheet}）</li>
     *       <li>{@code ExportAuditVerifyTest}（单元测试 Mock 验证）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectPersonStatList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link EduMaterialPersonStatVo} 列表，供前端个人领用透视表展示或与 {@link #selectPersonGoodsItemsList} 联合构建对账单 Excel</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），过滤字段与 {@link #selectDetailReportList} 一致
     * @return 个人领用汇总 {@link EduMaterialPersonStatVo} 列表（无数据返回空 {@link List}）
     */
    public List<EduMaterialPersonStatVo> selectPersonStatList(Map<String, Object> params);

    /**
     * 查询个人物资明细单项列表（专用于 Excel 合并单元格展开导出）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>沿用与 {@link #selectPersonStatList} 一致的有效单据过滤口径；</li>
     *   <li>按 {@code (r.target_type, r.target_name, item.goods_id, goodsName, spec, unit, categoryName)} 分组聚合，
     *       统计每位领用人名下每种物资的净领用数量、最近入库参考单价及净金额小计；</li>
     *   <li>按 {@code r.target_name, quantity DESC} 排序输出，保证同一人员的物资行连续输出。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读分组聚合查询）；</li>
     *   <li>设计意图：复用 {@link EduMaterialDetailReportVo} 承载“人员 + 单品”聚合明细行，供 POI 导出器构建带纵向合并单元格的对账单。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>上游 {@code EduMaterialRecordServiceImpl#buildPersonStatSheet} 通过 {@code targetType + "_" + targetName} 键值匹配人员汇总行与单品明细行；</li>
     *   <li>当人员无单品明细匹配时，Service 自动填充占位单元格，避免表结构错位。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/material/report/export/by-person}（{@code EduMaterialController#exportReportByPerson}）
     *       与 {@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive}）
     *       → {@code EduMaterialRecordServiceImpl#buildPersonStatSheet}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectPersonGoodsItemsList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回至 {@code buildPersonStatSheet}，驱动每物资一行展开及左侧人员信息列的跨行合并单元格生成</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），须与同期调用的 {@link #selectPersonStatList} 保持过滤条件一致
     * @return 个人-物资聚合明细 {@link EduMaterialDetailReportVo} 列表（无数据返回空 {@link List}）
     */
    // 返回值复用 EduMaterialDetailReportVo 承载“人员 + 单品”聚合明细行，供 Service 按 targetType_targetName 键合并左侧单元格
    public List<EduMaterialDetailReportVo> selectPersonGoodsItemsList(Map<String, Object> params);

    /**
     * 查询大屏概览 KPI 汇总指标
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>按筛选条件关联有效流水主从表、物资表及最近入库单价子查询；</li>
     *   <li>一次性聚合计算：累计发放总数（{@code totalGrantQty}）、累计回收总数（{@code totalReturnQty}）、
     *       净领用总数（{@code netGrantQty}）、参与领用独立人次（{@code totalPersonCount}）、
     *       覆盖班级数（{@code totalClassCount}）、有效单据总笔数（{@code totalOrderCount}）及净消耗估算总金额（{@code totalAmount}）。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读聚合查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>无任何匹配流水时，SQL 聚合字段通过 {@code COALESCE(..., 0)} 兜底返回 0，Service 层亦对 {@code kpi == null} 及 {@code totalAmount} 类型（{@code BigDecimal}/{@code Number}）做了兼容转换。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary}（{@code EduMaterialController#getReportSummary}）
     *       与 {@code POST /edu/material/report/export/comprehensive}（{@code EduMaterialController#exportReportComprehensive} → {@code buildSummaryKpiSheet}）
     *       → {@code EduMaterialRecordServiceImpl#selectReportSummary}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectReportSummaryKpi}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 KPI 键值 {@link Map} 至 {@code selectReportSummary} 填充 {@code EduMaterialReportSummaryVo} 指标属性</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），过滤字段与 {@link #selectDetailReportList} 一致
     * @return KPI 指标键值对 {@link Map}（含 {@code totalGrantQty}、{@code totalReturnQty}、{@code netGrantQty}、
     *         {@code totalPersonCount}、{@code totalClassCount}、{@code totalOrderCount}、{@code totalAmount}）
     */
    public Map<String, Object> selectReportSummaryKpi(Map<String, Object> params);

    /**
     * 查询物资品类领用分布数据（用于统计大屏环形图）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>限定有效发放流水（{@code r.del_flag = '0' AND r.status = '0' AND r.record_type = '1'}）；</li>
     *   <li>关联 {@code edu_goods} 按 {@code g.category} 分组，将品类编码翻译为中文名称（{@code 1}教师办公品、{@code 2}学生教材、{@code 3}文印耗材、其余为其他物资），汇总领用数量并按降序排列。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读统计查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>注意本查询固定聚焦正向发放结构（{@code record_type = '1'}），未绑定物资分类或关联不到 {@code edu_goods} 的记录统一归入“其他物资”；无数据时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary} 与 {@code POST /edu/material/report/export/comprehensive}
     *       → {@code EduMaterialRecordServiceImpl#selectReportSummary}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectReportCategoryPie}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}</li>
     *   <li>返回流向：返回列表填充至 {@code EduMaterialReportSummaryVo#categoryPieData} 驱动前端环形饼图渲染</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），支持场景、对象、年级、班级、物资与时间范围等条件
     * @return 饼图分项列表，每项 {@link Map} 包含 {@code name}（品类名称）与 {@code value}（领用总量）
     */
    public List<Map<String, Object>> selectReportCategoryPie(Map<String, Object> params);

    /**
     * 查询各班级物资净领用数量排行 TOP10（用于统计大屏柱状图）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>基于有效单据及明细按 {@code r.class_id} 分组（班级名称空缺时子查询 {@code edu_class} 并兜底“通用公用”）；</li>
     *   <li>计算各班级净领用总量（发放计正、回收计负），按 {@code quantity DESC} 排序并截取前 10 名（{@code LIMIT 10}）。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读排行统计查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若多笔无班级记录（{@code class_id IS NULL}）净领用靠前，它们会共同归入同一“通用公用”分组参与 TOP10 排名；无数据时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary} 与 {@code POST /edu/material/report/export/comprehensive}
     *       → {@code EduMaterialRecordServiceImpl#selectReportSummary}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectReportClassRank}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}</li>
     *   <li>返回流向：返回列表填充至 {@code EduMaterialReportSummaryVo#classRankData} 驱动前端柱状图渲染</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），过滤字段与 {@link #selectDetailReportList} 一致
     * @return 班级排行 TOP10 列表，每项 {@link Map} 包含 {@code className}（班级名称）与 {@code quantity}（净领用数量）
     */
    public List<Map<String, Object>> selectReportClassRank(Map<String, Object> params);

    /**
     * 查询月度物资领退走势（近 12 个月，用于统计大屏双折线图）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>按 {@code DATE_FORMAT(r.operate_time, '%Y-%m')} 将有效领退流水按月分组；</li>
     *   <li>分别汇总每月发放数量（{@code grantQty}）与回收数量（{@code returnQty}），支持可选 {@code beginMonth}（{@code YYYY-MM}）过滤；</li>
     *   <li>按月份升序（{@code month ASC}）排列并最多返回 12 个月（{@code LIMIT 12}）。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读趋势统计查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>无流水的月份不会自动补零行；若未传 {@code beginMonth} 且历史跨度超过 12 个月，受 {@code ORDER BY month ASC LIMIT 12} 影响将从最早有数据的月份起取前 12 个月。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary} 与 {@code POST /edu/material/report/export/comprehensive}
     *       → {@code EduMaterialRecordServiceImpl#selectReportSummary}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectReportMonthlyTrend}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}</li>
     *   <li>返回流向：返回列表填充至 {@code EduMaterialReportSummaryVo#monthlyTrendData} 驱动前端领退趋势折线图渲染</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），除常规筛选键外额外支持 {@code beginMonth}（格式 {@code YYYY-MM}）
     * @return 月度趋势列表，每项 {@link Map} 包含 {@code month}（{@code YYYY-MM}）、{@code grantQty}（发放量）、{@code returnQty}（回收量）
     */
    public List<Map<String, Object>> selectReportMonthlyTrend(Map<String, Object> params);

    /**
     * 查询高频领用物资 TOP8 榜单
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>限定有效发放流水（{@code r.del_flag = '0' AND r.status = '0' AND r.record_type = '1'}）；</li>
     *   <li>按 {@code (item.goods_id, goodsName, unit)} 分组统计每种物资的累计发放数量、领用独立人次与覆盖班级数；</li>
     *   <li>按发放数量降序排列并截取前 8 名（{@code LIMIT 8}）。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读排行统计查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若 {@code item} 明细缺省品名或单位，使用 {@code COALESCE} 从 {@code edu_goods} 主档补齐，单位最终兜底为 {@code '件'}；无数据时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/material/report/summary} 与 {@code POST /edu/material/report/export/comprehensive}
     *       → {@code EduMaterialRecordServiceImpl#selectReportSummary}；{@code ExportAuditVerifyTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduMaterialRecordMapper.selectReportTopGoods}</li>
     *   <li>下游交互：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}</li>
     *   <li>返回流向：返回列表填充至 {@code EduMaterialReportSummaryVo#topGoodsList} 驱动统计大屏高频物资榜单展示</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（{@link Map}），支持对象、年级、班级、分类及起止时间过滤
     * @return 高频领用物资 TOP8 列表，每项 {@link Map} 包含 {@code goodsName}、{@code unit}、{@code quantity}、{@code personCount}、{@code classCount}
     */
    public List<Map<String, Object>> selectReportTopGoods(Map<String, Object> params);
}
