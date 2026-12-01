package com.doupi.edu.service;

import java.util.List;
import com.doupi.edu.domain.EduPrintRecord;

/**
 * 印刷登记 Service 接口（教务文印管理与耗材库存联动核心业务契约）
 * <p>
 * 所属分层：Service（业务服务接口层，隶属于 {@code doupi-edu} 教务管理模块）
 * <p>
 * 所属模块：教务管理 - 文印登记与耗材联动子模块（{@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义校园文印登记单全生命周期的业务接口契约，涵盖单条/按出库单/列表查询、单条与批量新增、编辑修改、单条与批量完工、单条与批量作废、印刷错误损耗记录以及逻辑删除；</li>
 *   <li>承担“文印登记 ↔ 仓储耗材出库”双向强一致性联动入口职责：新增扣减纸张库存、修改重算并冲销旧出库单、作废/删除自动回退库存、错误损耗独立追加出库扣减；</li>
 *   <li>提供微信导出会话已登记数量统计与多维度文印统计报表（概览、纸张分布、年级分布、教师排行、近 6 个月趋势）的数据聚合契约。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库（含实现类侧依赖）：
 * <ul>
 *   <li>领域模型与 VO：{@link EduPrintRecord}（印刷登记实体）、{@link com.doupi.edu.domain.vo.EduPrintReportVo}（文印统计报表视图对象）；</li>
 *   <li>实现层协作组件（{@code EduPrintRecordServiceImpl}）：Spring {@code @Service} 与 {@code @Transactional} 声明式事务、{@code EduPrintRecordMapper}、{@code StockGoodsMapper}、{@code EduTeacherMapper}、{@code EduClassMapper}、{@code IStockOutService}（跨模块仓储出库服务）、{@code ISysConfigService}（系统参数服务）、{@code ServiceException}、{@code DateUtils}、{@code StringUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 作为校园办公线上化中“文印室管理”的唯一核心业务服务入口，服务于教务文印台账维护、微信聊天记录导入登记防重（依托来源会话行锁与消息 Token 去重）、盘点历史基准数据保护以及校园数据大屏实时态势聚合。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.edu.EduPrintRecordController}（{@code doupi-admin} 模块，对外暴露 {@code /edu/record/*} REST 接口，覆盖本接口全部增删改查、批量操作、作废、完工、错误记录、微信会话状态与统计报表调用）；</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（{@code doupi-admin} 模块，在 {@code buildScreenDataMap()} 中调用 {@link #getPrintReport(EduPrintRecord)} 与 {@link #selectEduPrintRecordList(EduPrintRecord)} 驱动 {@code /screen/data} 与 {@code /screen/stream} 大屏展示）；</li>
 *       <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（本接口在 {@code doupi-edu} 模块中的唯一标准业务实现类）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系（经由唯一实现类 {@code EduPrintRecordServiceImpl}）：
 *     <ol>
 *       <li>持久层：{@code EduPrintRecordMapper}（操作 {@code edu_print_record} 与 {@code edu_print_source_lock}）、{@code StockGoodsMapper}（查询 {@code edu_goods}）、{@code EduTeacherMapper}（查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}）、{@code EduClassMapper}（查询 {@code edu_class}）；</li>
 *       <li>跨模块服务：{@code IStockOutService}（创建/作废/删除 {@code edu_stock_out} 与 {@code edu_stock_out_item} 并联动更新 {@code edu_goods} 库存）、{@code ISysConfigService}（读取 {@code sys_config} 中历史基准阈值 {@code edu.stock.baseline.maxPrintId}、单张纸价与每令张数）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IEduPrintRecordService 
{
    /**
     * 根据主键查询单条印刷登记详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>根据主键 {@code printId} 委托 Mapper 执行单条联表查询（过滤 {@code del_flag = '0'}）；</li>
     *   <li>自动关联带出用纸物品名称、出库单号、错误出库单号、申请教师姓名及所属班级等扩展展示字段。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（实现类未标注 {@code @Transactional}，纯只读查询）；</li>
     *   <li>权限校验：接口层无注解，由上游 {@code EduPrintRecordController#getInfo} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:query')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code printId} 为 {@code null} 或库中无匹配（或已逻辑删除）记录时，返回 {@code null}，不抛出业务异常；</li>
     *   <li>不主动捕获底层 SQL/MyBatis 异常，发生数据库访问异常时向上透传至全局异常处理器。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#getInfo(Long)}（{@code GET /edu/record/{printId}}）；</li>
     *   <li>内部依赖：实现类 {@code EduPrintRecordServiceImpl#selectEduPrintRecordByPrintId} 直接透传调用 {@code EduPrintRecordMapper}；</li>
     *   <li>下游交互：{@code GET /edu/record/{printId}} → {@code IEduPrintRecordService#selectEduPrintRecordByPrintId} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 对象至控制器封装为 {@code AjaxResult}，最终回传前端详情/编辑弹窗回显。</li>
     * </ul>
     * 
     * @param printId 印刷登记主键（对应 {@code edu_print_record.print_id}，正整数）
     * @return 匹配的 {@link EduPrintRecord} 详情对象；未命中或已逻辑删除时返回 {@code null}
     */
    public EduPrintRecord selectEduPrintRecordByPrintId(Long printId);

    /**
     * 根据关联耗材出库单 ID 查询印刷登记详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按 {@code out_id = #{outId}} 检索未删除（{@code del_flag = '0'}）的印刷登记记录；</li>
     *   <li>通过 SQL {@code limit 1} 保障返回单条关联文印详情，支撑仓储模块反向追溯耗材去向。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（纯只读查询）；</li>
     *   <li>权限校验：接口层无注解，由上游 {@code EduPrintRecordController#getByOutId} 标注 {@code @PreAuthorize("@ss.hasAnyPermi('edu:record:query,stock:out:query,edu:out:query')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null} 或该出库单非文印登记联动生成时，返回 {@code null}；</li>
     *   <li>若底层意外存在多条同 {@code out_id} 数据，Mapper SQL 的 {@code limit 1} 防止 {@code TooManyResultsException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#getByOutId(Long)}（{@code GET /edu/record/byOut/{outId}}）；</li>
     *   <li>内部依赖：实现类 {@code EduPrintRecordServiceImpl#selectEduPrintRecordByOutId} 直接委托 {@code EduPrintRecordMapper}；</li>
     *   <li>下游交互：{@code GET /edu/record/byOut/{outId}} → {@code IEduPrintRecordService#selectEduPrintRecordByOutId} → {@code EduPrintRecordMapper#selectEduPrintRecordByOutId} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 至控制器封装后供仓储出库单页面展示来源文印详情。</li>
     * </ul>
     * 
     * @param outId 关联耗材出库单主键（对应 {@code edu_print_record.out_id}）
     * @return 关联的 {@link EduPrintRecord} 详情对象；无关联记录时返回 {@code null}
     */
    public EduPrintRecord selectEduPrintRecordByOutId(Long outId);

    /**
     * 按多维条件查询印刷登记列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将筛选条件实体 {@code eduPrintRecord} 透传给 {@code EduPrintRecordMapper} 动态 SQL；</li>
     *   <li>支持按印刷名称、纸张物品、纸张类型、单双面、黑白/彩色、用途、教师/学生、年级/班级、经办人、状态、出库单、来源会话/消息 ID 及起止日期、排除作废等条件组合过滤，默认按 {@code print_time desc, print_id desc} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（纯只读查询）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#list}（{@code edu:record:list}）、{@code EduPrintRecordController#export}（{@code edu:record:export}）控制；{@code DoupiScreenController} 大屏聚合端为放行端点；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有过滤字段均可选；</li>
     *   <li>分页说明：配合上游 {@code BaseController#startPage()} 使用时由 PageHelper 拦截本方法触发的首条 SQL 完成物理分页。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>传入空条件对象时返回全部未逻辑删除（{@code del_flag = '0'}）记录；若传入 {@code null} 需依赖 Mapper XML 对属性判空的容错（通常上游均传入非空实例）；</li>
     *   <li>无匹配数据时返回空集合（不会返回 {@code null}），数据库异常透传上抛。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#list}（{@code GET /edu/record/list}）、{@code EduPrintRecordController#export}（{@code POST /edu/record/export}）、{@code DoupiScreenController#buildScreenDataMap}（{@code GET /screen/data} / {@code GET /screen/stream}）；</li>
     *   <li>内部依赖：实现类 {@code EduPrintRecordServiceImpl#selectEduPrintRecordList} 调用 {@code EduPrintRecordMapper#selectEduPrintRecordList}；</li>
     *   <li>下游交互：{@code Controller} → {@code IEduPrintRecordService#selectEduPrintRecordList} → {@code EduPrintRecordMapper#selectEduPrintRecordList} → 联表查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}；</li>
     *   <li>返回流向：返回 {@code List<EduPrintRecord>}，分别流向分页表格封装、双 Sheet Excel 台账导出或大屏学科耗纸统计聚合。</li>
     * </ul>
     * 
     * @param eduPrintRecord 印刷登记查询条件载体（字段均可选，支持 {@code params.beginTime}/{@code params.endTime}/{@code params.excludeCancelled} 等扩展过滤参数）
     * @return 符合条件的 {@link EduPrintRecord} 列表（无结果时返回空列表）
     */
    public List<EduPrintRecord> selectEduPrintRecordList(EduPrintRecord eduPrintRecord);

    /**
     * 新增单条印刷登记（同步校验防重、扣减纸张库存并生成耗材出库单）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若携带来源微信会话与消息 ID，通过 {@code edu_print_source_lock} 获取 InnoDB 事务行锁并执行当前读（{@code FOR UPDATE}），拦截未勾选“选择重印”的重复提交；</li>
     *   <li>校验“申请教师”与“申请学生”至少填一项，规范化学生姓名（≤100 字符）与附件 URL（过滤本地相对路径并统一为 {@code https://doupi.cloud/profile/...}）；</li>
     *   <li>若未传 {@code paperGoodsId} 则按 {@code paperType} 关键词兜底匹配仓储纸张；校验 {@code printCount > 0}，强制设置模板用纸 1 张、预览用纸 1 张，并按单/双面换算公式计算总耗纸量；</li>
     *   <li>校验证件对应纸张总库存（{@code 整箱数 × 转换率 + 散张余量}）充足后，调用 {@code IStockOutService#insertEduStockOut} 生成 {@code out_type = '3'} 耗材出库单扣减库存；</li>
     *   <li>补全教师/班级信息与默认状态（{@code 0-待印刷}），将出库单主键 {@code outId} 回写并插入 {@code edu_print_record}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，保证来源锁、库存扣减、出库单写入与印刷登记落库在同一事务内原子提交或回滚；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#add} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，业务合法性全部由实现类手工校验。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常类型：抛出 {@code com.doupi.common.exception.ServiceException}，触发条件包括：同来源消息重复提交且未确认重印、教师和学生均为空、学生姓名超 100 字、未匹配到用纸物品、用纸物品不存在、印刷份数 ≤ 0、纸张库存不足；</li>
     *   <li>空值与默认值：{@code colorCategory} 默认为“黑白”，{@code pageCount <= 0} 默认按 1 页计算，{@code printSide} 默认“1”（单页印刷），{@code printTime} 为空取当前时间；</li>
     *   <li>并发控制：基于数据库行锁 {@code lockSourceRegistration} 实现跨实例并发防重，避免 Java 内存锁在多实例下失效。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#add(EduPrintRecord)}（{@code POST /edu/record}）；</li>
     *   <li>内部依赖：实现类私有方法 {@code lockSourceRegistration}、{@code doInsertEduPrintRecord}、{@code assertSourceNotDuplicate}、{@code normalizeAttachmentForStorage}、{@code normalizeStudentName}、{@code resolveApplicantReceiver}；</li>
     *   <li>下游交互：{@code POST /edu/record} → {@code EduPrintRecordServiceImpl#insertEduPrintRecord} → {@code EduPrintRecordMapper}（{@code lockSourceRegistration}/{@code selectSourceRecordsForUpdate}/{@code insertEduPrintRecord}）+ {@code StockGoodsMapper} + {@code EduTeacherMapper} + {@code EduClassMapper} + {@code IStockOutService#insertEduStockOut} → 读写 {@code edu_print_source_lock}、{@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods} 并查询 {@code sys_user}、{@code edu_class}；</li>
     *   <li>返回流向：返回插入受影响行数（通常为 1），经控制器 {@code toAjax} 转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param eduPrintRecord 待新增的印刷登记实体（须至少提供有效的 {@code teacherId} 或非空 {@code studentName}、可用纸张及正数 {@code printCount}）
     * @return 成功插入的数据库记录行数（正常为 {@code 1}）；校验不通过时直接抛出 {@code ServiceException}
     */
    public int insertEduPrintRecord(EduPrintRecord eduPrintRecord);

    /**
     * 批量新增印刷登记（同一事务，用于试卷与答案拆分登记等原子保存场景）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>校验入参集合非 {@code null} 且非空，同时校验集合内不存在 {@code null} 元素；</li>
     *   <li>提取批次内所有携带微信来源信息的记录，使用 {@code TreeMap} 按 {@code sourceConversationId} 字典序统一加锁，防止多请求交叉加锁引起数据库死锁；</li>
     *   <li>维护同批次已插入主键集合 {@code currentBatchPrintIds}，逐条执行与单条新增一致的校验、库存扣减与落库流程（允许同批次试卷与答案共享基础消息 ID，但禁止含 {@code #answer} 的完整标识重复），累加返回总插入条数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，任一条校验失败或库存不足均触发整批回滚（已扣库存与出库单同步回滚）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#addBatch} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由实现类显式判空校验。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空集合或空元素：列表为 {@code null}/空或含 {@code null} 元素时抛出 {@code ServiceException}；</li>
     *   <li>同批重复：同一批内若出现完全相同的 {@code sourceMessageId} 则抛出 {@code ServiceException} 阻断保存；</li>
     *   <li>累计耗纸超库存：即使单条未超库存，但前几条扣减后导致后续记录库存不足时，仍会抛出 {@code ServiceException} 并回滚整批操作。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#addBatch(List)}（{@code POST /edu/record/batch}）；</li>
     *   <li>内部依赖：实现类 {@code lockSourceRegistration}、{@code doInsertEduPrintRecord}；</li>
     *   <li>下游交互：{@code POST /edu/record/batch} → {@code EduPrintRecordServiceImpl#insertEduPrintRecordBatch} → {@code EduPrintRecordMapper} + {@code StockGoodsMapper} + {@code EduTeacherMapper} + {@code EduClassMapper} + {@code IStockOutService#insertEduStockOut} → 事务性操作 {@code edu_print_source_lock}、{@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回整批成功插入的总条数，经控制器 {@code toAjax} 返回批量保存成功/失败状态至前端。</li>
     * </ul>
     * 
     * @param eduPrintRecords 待批量新增的印刷登记列表（不可为 {@code null} 或空集合，元素均不可为 {@code null}）
     * @return 累计成功插入的记录总行数；任一条失败时抛出 {@code ServiceException} 并整批回滚
     */
    public int insertEduPrintRecordBatch(List<EduPrintRecord> eduPrintRecords);

    /**
     * 统计微信导出会话已登记的有效记录数
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若传入了 {@code conversationIds}，先在有序结果 Map 中为每个非空会话 ID 初始化计数 {@code 0}；</li>
     *   <li>查询全部未删除印刷登记记录，过滤掉已作废（{@code status = "2"}）、已删除（{@code delFlag = "2"}）及无 {@code sourceConversationId} 的记录；</li>
     *   <li>按是否传入过滤集合统计各会话的有效登记次数并返回映射。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（只读统计逻辑）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#wechatExportStatus} 标注 {@code @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:record:add')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code conversationIds} 为 {@code null} 或空列表时，不执行会话过滤，返回库内所有带 {@code sourceConversationId} 有效记录的统计计数；</li>
     *   <li>作废或删除后的历史登记不计入有效数，使对应会话在界面重新显示为“未登记”。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#wechatExportStatus(Map)}（{@code POST /edu/record/wechat-export/status}）；</li>
     *   <li>内部依赖：实现类构造 {@code LinkedHashMap} 并在内存中聚合统计；</li>
     *   <li>下游交互：{@code POST /edu/record/wechat-export/status} → {@code EduPrintRecordServiceImpl#selectRegisteredConversationCounts} → {@code EduPrintRecordMapper#selectEduPrintRecordList} → 查询 {@code edu_print_record}；</li>
     *   <li>返回流向：返回 {@code Map<String, Integer>} 至控制器，最终供前端展示微信导出会话列表中每个会话的已登记条数。</li>
     * </ul>
     *
     * @param conversationIds 会话 ID 列表（为 {@code null} 或空集合时统计全部含来源会话 ID 的有效记录）
     * @return 会话 ID 到已登记有效记录数的保序映射（{@code LinkedHashMap}）；未命中记录的传入会话值为 {@code 0}
     */
    // 使用全限定返回类型 java.util.Map 以保持原文件 import 列表精简且与现有签名完全一致
    public java.util.Map<String, Integer> selectRegisteredConversationCounts(List<String> conversationIds);

    /**
     * 修改印刷登记（待印刷状态下若耗材字段变更则联动冲销旧出库单并新建出库单）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按 {@code printId} 查询原记录，不存在则抛出 {@code ServiceException}；保留原记录固化的 {@code templatePaperCount} 与 {@code previewPaperCount}（兼容历史 0 额外用纸记录）；</li>
     *   <li>校验申请人修改合法性（支持通过 {@code clearTeacher=true} 或传入 {@code teacherId <= 0} 清空教师，但编辑态下教师和学生不能同时为空）；</li>
     *   <li>仅当原状态为 {@code "0"}（待印刷）、本次非完工/作废变更且存在 {@code outId} 时，重算总耗纸量；若用纸物品或总耗纸量变化，则先调用 {@code IStockOutService#cancelEduStockOut} 作废旧出库单回退库存，校验新库存充足后新建出库单扣减并更新 {@code outId}；</li>
     *   <li>规范化附件路径、按需从班级档案补全 {@code className}/{@code grade}、刷新 {@code updateTime} 并更新数据库。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，保障出库单作废、重建与文印更新的原子性；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#edit} 与 {@code EduPrintRecordController#complete} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>局部更新支持：未传的用纸/份数/页数/单双面字段自动继承原记录值后再比对是否需要同步库存；</li>
     *   <li>完工/作废状态保护：原单已完工（{@code "1"}）或本次请求为完工（{@code "1"}）/作废（{@code "2"}）时，跳过库存重算与出库单冲销；</li>
     *   <li>异常触发：记录不存在、修改后申请人均为空、印刷份数 ≤ 0、新用纸物品不存在或库存不足时抛出 {@code ServiceException} 并回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#edit(EduPrintRecord)}（{@code PUT /edu/record}）、{@code EduPrintRecordController#complete(EduPrintRecord)}（{@code PUT /edu/record/complete}）；</li>
     *   <li>内部依赖：实现类 {@code normalizeStudentName}、{@code hasValidTeacherId}、{@code resolveApplicantReceiver}、{@code normalizeAttachmentForStorage}；</li>
     *   <li>下游交互：{@code PUT /edu/record}（或 {@code /complete}）→ {@code EduPrintRecordServiceImpl#updateEduPrintRecord} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId}/{@code updateEduPrintRecord} + {@code IStockOutService#cancelEduStockOut}/{@code insertEduStockOut} + {@code StockGoodsMapper} + {@code EduTeacherMapper} + {@code EduClassMapper} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回更新受影响行数，经控制器 {@code toAjax} 返回前端操作结果。</li>
     * </ul>
     * 
     * @param eduPrintRecord 待修改的印刷登记对象（须包含有效的 {@code printId}，其余字段按需传入）
     * @return 更新受影响行数（正常为 {@code 1}）；校验或库存不足时抛出 {@code ServiceException}
     */
    public int updateEduPrintRecord(EduPrintRecord eduPrintRecord);

    /**
     * 批量逻辑删除印刷登记（级联处理关联出库单并自动回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>判断 {@code printIds} 非空后，在统一事务内循环委托 {@link #deleteEduPrintRecordByPrintId(Long)}；</li>
     *   <li>逐条校验历史基准锁定、级联删除关联出库单并回退库存，最后执行逻辑删除。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，任一条删除或级联退库失败则整批回滚；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#remove} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:remove')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code printIds} 为 {@code null} 或空数组时直接返回 {@code 0}；</li>
     *   <li>若数组中任意一条记录命中历史基准盘点锁定或出库单级联异常，{@link #deleteEduPrintRecordByPrintId(Long)} 抛出 {@code ServiceException} 导致整批回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#remove(Long[])}（{@code DELETE /edu/record/{printIds}}）；</li>
     *   <li>内部依赖：循环调用本类 {@link #deleteEduPrintRecordByPrintId(Long)}；</li>
     *   <li>下游交互：{@code DELETE /edu/record/{printIds}} → {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds} → {@code deleteEduPrintRecordByPrintId} → {@code EduPrintRecordMapper} + {@code IStockOutService#deleteEduStockOutByOutId} + {@code ISysConfigService} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回待删除数组长度（空数组返回 {@code 0}），经控制器 {@code toAjax} 返回前端刷新列表。</li>
     * </ul>
     * 
     * @param printIds 需要删除的印刷登记主键数组
     * @return 成功提交时返回传入数组长度；{@code printIds} 为空时返回 {@code 0}
     */
    public int deleteEduPrintRecordByPrintIds(Long[] printIds);

    /**
     * 删除单条印刷登记信息（级联删除关联出库单并自动回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>查询目标记录，校验是否属于历史盘点基准锁定范围（{@code printId <= maxPrintId}，默认 {@code 1110}，可通过系统参数 {@code edu.stock.baseline.maxPrintId} 调整）；</li>
     *   <li>若存在关联出库单 {@code outId}，调用 {@code IStockOutService#deleteEduStockOutByOutId}（内部先自动作废未作废的出库单回退库存再删除）；</li>
     *   <li>执行 {@code EduPrintRecordMapper#deleteEduPrintRecordByPrintId} 将 {@code del_flag} 置为 {@code '2'}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：接口层无注解，外层由 {@code EduPrintRecordController#remove} 经批量接口间接调用；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>历史基准锁定：命中基准 ID 区间时抛出 {@code ServiceException} 禁止删除；</li>
     *   <li>联动出库异常：捕获 {@code stockOutService.deleteEduStockOutByOutId} 抛出的异常并包装为 {@code ServiceException} 触发事务回滚；</li>
     *   <li>记录不存在：若查询结果为 {@code null}，跳过基准校验与出库联动直接执行删除 SQL 返回 0。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds(Long[])}（间接受 {@code DELETE /edu/record/{printIds}} 触发）；</li>
     *   <li>内部依赖：实现类私有方法 {@code isHistoricalBaselinePrintRecord}；</li>
     *   <li>下游交互：{@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintId} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId}/{@code deleteEduPrintRecordByPrintId} + {@code ISysConfigService#selectConfigByKey} + {@code IStockOutService#deleteEduStockOutByOutId} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回受影响行数给调用方或批量删除循环。</li>
     * </ul>
     * 
     * @param printId 印刷登记主键（对应 {@code edu_print_record.print_id}）
     * @return 删除受影响行数（命中记录为 {@code 1}，未命中为 {@code 0}）
     */
    public int deleteEduPrintRecordByPrintId(Long printId);

    /**
     * 作废单条印刷登记（同步作废关联耗材出库单并回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>查询单据并校验存在性、当前未处于 {@code "2"}（已作废）状态，且未落入历史盘点基准锁定区间；</li>
     *   <li>若存在 {@code outId}，调用 {@code IStockOutService#cancelEduStockOut} 作废关联出库单并自动回退对应纸张库存；</li>
     *   <li>将印刷登记状态更新为 {@code "2"}（已作废）并刷新 {@code updateTime}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#cancel} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>异常触发：单据不存在、已作废（防重复退库）、或属于历史基准数据（提示走专项运维核查流程）时抛出 {@code ServiceException}；</li>
     *   <li>无出库单历史记录：若 {@code outId == null}，跳过出库作废步骤，仅更新文印状态为已作废。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#cancel(Long)}（{@code PUT /edu/record/cancel/{printId}}）；</li>
     *   <li>内部依赖：实现类私有方法 {@code isHistoricalBaselinePrintRecord}；</li>
     *   <li>下游交互：{@code PUT /edu/record/cancel/{printId}} → {@code EduPrintRecordServiceImpl#cancelEduPrintRecord} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId}/{@code updateEduPrintRecord} + {@code ISysConfigService#selectConfigByKey} + {@code IStockOutService#cancelEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code sys_config}；</li>
     *   <li>返回流向：返回更新行数（正常为 {@code 1}），经控制器 {@code toAjax} 返回前端刷新单据状态。</li>
     * </ul>
     * 
     * @param printId 印刷登记主键（对应 {@code edu_print_record.print_id}）
     * @return 更新受影响行数；业务规则拦截时抛出 {@code ServiceException}
     */
    public int cancelEduPrintRecord(Long printId);

    /**
     * 批量完成印刷登记（将选中记录标记为已完成，不改动库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在事务内遍历 {@code printIds}，逐条查询原单据；</li>
     *   <li>跳过不存在或已作废（{@code status = "2"}）的记录，对其余记录将 {@code status} 更新为 {@code "1"}（已完成）并累加更新行数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#completeBatch} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空值与过滤：{@code printIds} 为 {@code null}、空数组或全部为已作废/不存在记录时返回 {@code 0}，不抛异常；</li>
     *   <li>幂等特性：已完成单据再次提交批量完工仍能安全覆盖更新时间，不涉及任何库存扣减。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#completeBatch(Long[])}（{@code PUT /edu/record/complete/batch}）；</li>
     *   <li>内部依赖：无额外私有辅助方法，直接循环调用 Mapper 查询与更新；</li>
     *   <li>下游交互：{@code PUT /edu/record/complete/batch} → {@code EduPrintRecordServiceImpl#completeEduPrintRecordByPrintIds} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId}/{@code updateEduPrintRecord} → 读写 {@code edu_print_record}；</li>
     *   <li>返回流向：返回实际更新成功条数，经控制器 {@code toAjax} 返回前端多选操作反馈。</li>
     * </ul>
     * 
     * @param printIds 需要标记为已完成的印刷登记主键数组
     * @return 实际完成状态更新的记录条数
     */
    public int completeEduPrintRecordByPrintIds(Long[] printIds);

    /**
     * 批量作废印刷登记（同步作废关联耗材出库单并回退库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在事务内遍历 {@code printIds}，逐条查询记录并跳过不存在或已作废（{@code status = "2"}）的记录；</li>
     *   <li>对有效记录若存在 {@code outId} 则调用 {@code IStockOutService#cancelEduStockOut} 回退库存，随后将 {@code status} 置为 {@code "2"} 并累加计数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，任一关联出库单作废异常均导致整批回滚；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#cancelBatch} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>已作废容错：与单条作废接口不同，批量作废遇到已作废记录会静默跳过而不是中断整批；</li>
     *   <li>空数组：传入 {@code null} 或空数组时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#cancelBatch(Long[])}（{@code PUT /edu/record/cancel/batch}）；</li>
     *   <li>内部依赖：直接循环协同 {@code EduPrintRecordMapper} 与 {@code IStockOutService}；</li>
     *   <li>下游交互：{@code PUT /edu/record/cancel/batch} → {@code EduPrintRecordServiceImpl#cancelEduPrintRecordByPrintIds} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId}/{@code updateEduPrintRecord} + {@code IStockOutService#cancelEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回实际作废条数，经控制器 {@code toAjax} 返回前端刷新台账。</li>
     * </ul>
     * 
     * @param printIds 需要批量作废的印刷登记主键数组
     * @return 实际作废成功的记录条数
     */
    public int cancelEduPrintRecordByPrintIds(Long[] printIds);

    /**
     * 记录印刷错误损耗（创建错误出库单扣减库存，并回写 {@code error_count} / {@code error_out_id}）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>查询原单并校验其存在、未作废，且入参 {@code errorCount > 0}；</li>
     *   <li>若原单此前已关联 {@code errorOutId}，先尝试作废旧的错误出库单以回退库存，支持多次修正错误损耗数；</li>
     *   <li>根据原单关联的 {@code paperGoodsId} 校验纸张库存足以扣减 {@code errorCount}；</li>
     *   <li>新建一条 {@code out_type = '3'} 的错误损耗出库单扣减库存，并将 {@code errorCount}、{@code errorRemark} 及新 {@code errorOutId} 回写 {@code edu_print_record}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#recordPrintError} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:edit')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>重复修正兼容：若旧错误出库单已被人工提前作废，捕获 {@code cancelEduStockOut} 异常后静默忽略并继续扣减新数量；</li>
     *   <li>业务拒绝：记录不存在、已作废、{@code errorCount <= 0}、关联纸张不存在或总库存不足时抛出 {@code ServiceException} 并回滚事务。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#recordPrintError(EduPrintRecord)}（{@code PUT /edu/record/recordPrintError}）；</li>
     *   <li>内部依赖：实现类私有方法 {@code resolveApplicantReceiver}；</li>
     *   <li>下游交互：{@code PUT /edu/record/recordPrintError} → {@code EduPrintRecordServiceImpl#recordPrintError} → {@code EduPrintRecordMapper#selectEduPrintRecordByPrintId}/{@code updateEduPrintRecord} + {@code StockGoodsMapper#selectEduGoodsByGoodsId} + {@code IStockOutService#cancelEduStockOut}/{@code insertEduStockOut} → 读写 {@code edu_print_record}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}；</li>
     *   <li>返回流向：返回更新受影响行数，经控制器 {@code toAjax} 返回前端刷新单据损耗统计。</li>
     * </ul>
     * 
     * @param eduPrintRecord 包含 {@code printId}（必传）、{@code errorCount}（必传且 > 0）、{@code errorRemark}（可选）与 {@code operator}（可选）的实体对象
     * @return 更新受影响行数（正常为 {@code 1}）；校验或库存不足时抛出 {@code ServiceException}
     */
    public int recordPrintError(EduPrintRecord eduPrintRecord);

    /**
     * 获取多维度文印统计报表数据
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 Mapper 查询总览指标（总/已完成/待打印/已作废的任务数、份数与总耗纸页数）；</li>
     *   <li>从 {@code ISysConfigService} 读取 {@code edu.print.paperPricePerSheet}（默认 0.06 元/张）与 {@code edu.print.sheetsPerReam}（默认 500 张/令），按已完成页数估算总令数 {@code totalReams} 与总费用 {@code totalCost} 并写入 {@code summary}；</li>
     *   <li>依次查询纸张类型分布、各年级文印分布、教师文印排行及近 6 个月月度走势，组装返回 {@link com.doupi.edu.domain.vo.EduPrintReportVo}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（多次只读聚合查询）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduPrintRecordController#report} 标注 {@code @PreAuthorize("@ss.hasAnyPermi('edu:record:list,edu:report:list')")}；{@code DoupiScreenController} 大屏聚合端为放行端点；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空数据集兜底：汇总为空时自动补齐全 0 指标 Map，各分布列表为 {@code null} 时兜底为 {@code Collections.emptyList()}，防止调用方空指针；</li>
     *   <li>配置解析容错：系统参数缺失或数值格式错误时静默捕获异常并回退默认值（0.06 元/张、500 张/令）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#report(EduPrintRecord)}（{@code GET /edu/record/report}）、{@code DoupiScreenController#buildScreenDataMap()}（{@code GET /screen/data} / {@code GET /screen/stream}）；</li>
     *   <li>内部依赖：实现类 {@code EduPrintRecordServiceImpl#getPrintReport} 串联 5 个统计查询与 {@code ISysConfigService} 参数读取；</li>
     *   <li>下游交互：{@code Controller} → {@code EduPrintRecordServiceImpl#getPrintReport} → {@code EduPrintRecordMapper#selectPrintSummary}/{@code selectPaperTypeStats}/{@code selectGradePrintStats}/{@code selectTeacherPrintStats}/{@code selectMonthlyPrintStats} + {@code ISysConfigService#selectConfigByKey} → 聚合查询 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code sys_config}；</li>
     *   <li>返回流向：返回 {@link com.doupi.edu.domain.vo.EduPrintReportVo} 至文印报表控制器或校园数据大屏聚合层渲染统计卡片与图表。</li>
     * </ul>
     * 
     * @param eduPrintRecord 统计筛选条件对象（可按时间范围、状态、纸张类型、年级、教师、学生或印刷名称过滤）
     * @return {@link com.doupi.edu.domain.vo.EduPrintReportVo} 报表视图对象（含概览汇总与四个统计分布/趋势集合，保证非空）
     */
    // 使用全限定返回类型避免修改原有 import 语句，保持与原文件结构零差异
    public com.doupi.edu.domain.vo.EduPrintReportVo getPrintReport(EduPrintRecord eduPrintRecord);
}
