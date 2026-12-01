package com.doupi.edu.mapper;

import java.util.List;
import com.doupi.edu.domain.EduPrintRecord;

/**
 * 印刷登记 Mapper 接口
 * <p>
 * 所属分层：Mapper（持久层 / 数据访问层），隶属于 {@code doupi-edu} 教务管理模块，
 * 对应 MyBatis 映射文件 {@code classpath:mapper/edu/EduPrintRecordMapper.xml}。<br>
 * 核心职责：提供校园文印登记单（{@code edu_print_record}）的全量增删改查、按关联出库单反查、
 * 微信导出来源防重锁控与当前读（{@code edu_print_source_lock} / {@code FOR UPDATE}）、
 * 以及面向文印统计看板的多维度聚合统计查询能力。<br>
 * 整体功能定位：作为教务文印台账与耗材联动体系的底层持久层契约，向上支撑单条/批量登记、耗材出库联动与冲突并发防重、
 * 完工留证、印刷错误补扣、单据作废退库、以及本地 OCR/微信结构化导入查重和统计报表渲染。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 映射引擎：通过 XML 动态 SQL、6 表联合 {@code resultMap}（关联教师、用户、班级、纸张物资、出库单与错误出库单）及 {@code Map} 聚合结果映射数据</li>
 *   <li>InnoDB 事务锁与当前读：借助 {@code INSERT ... ON DUPLICATE KEY UPDATE} 与 {@code SELECT ... FOR UPDATE}（配合 {@code useCache="false" flushCache="true"}）
 *       实现多实例并发登记下的来源幂等防护</li>
 *   <li>PageHelper 6.1.1：由上游 Controller 开启分页后对 {@code selectEduPrintRecordList} 执行物理分页拦截</li>
 *   <li>领域实体：{@link EduPrintRecord}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 适用于学校文印室文印工单登记与审核、微信聊天/导出文件批量导入去重、仓储出库单跨模块穿透反查、
 * 印刷损耗核销，以及按纸张型号、年级、教师、月度维度的文印耗纸统计报表分析。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（核心业务实现，承接 {@code EduPrintRecordController} 的 {@code /edu/record/**} 接口）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl}（OCR/文本/微信结构化导入解析时调用 {@code selectEduPrintRecordList} 进行会话已登记状态与历史同名查重）</li>
 *       <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest} 与 {@code com.doupi.edu.OcrParseTest}（单元测试通过动态代理 Mock 本接口验证防重锁与解析流程）</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML：{@code doupi-edu/src/main/resources/mapper/edu/EduPrintRecordMapper.xml}</li>
 *       <li>主控数据表：{@code edu_print_record}（文印登记主表）、{@code edu_print_source_lock}（来源会话并发互斥锁表，键为 {@code source_conversation_id}）</li>
 *       <li>联表查询关联表：{@code sys_user}（系统用户教师）、{@code edu_teacher}（历史/兼容教师档案）、
 *           {@code edu_class}（班级表）、{@code edu_goods}（纸张耗材主档）、{@code edu_stock_out}（正常出库单及错误损耗出库单）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 * @date 2026-09-25
 */
public interface EduPrintRecordMapper 
{
    /**
     * 根据主键查询单条印刷登记详情（含关联教师、班级、纸张品名及正/误出库单号）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>通过 {@code selectEduPrintRecordVo} 公共片段左连 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}
     *       及两次左连 {@code edu_stock_out}（分别对应正常耗材出库单 {@code out_id} 与错误损耗出库单 {@code error_out_id}）；</li>
     *   <li>按 {@code r.print_id = #{printId}} 精确查询主记录，并优先从申请单自身、系统用户、教师表及班级表回填年级与班级名称。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：Mapper 无注解；只读详情直接查询，编辑/完工/作废/记录错误/删除等场景均运行在 Service 写事务内；</li>
     *   <li>权限与参数校验：由 Controller 与 Service 保证，Mapper 层不标注安全或校验注解。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>注意 XML 中本查询未限定 {@code r.del_flag = '0'}，故已逻辑删除的记录按主键仍可查出，上游 {@code deleteEduPrintRecordByPrintId} 等逻辑需注意幂等判断；</li>
     *   <li>当 {@code printId} 为 {@code null} 或库中无此主键时返回 {@code null}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/{printId}}、{@code PUT /edu/record}、{@code PUT /edu/record/complete}、
     *       {@code PUT /edu/record/complete/batch}、{@code PUT /edu/record/cancel/{printId}}、{@code PUT /edu/record/cancel/batch}、
     *       {@code PUT /edu/record/recordPrintError}、{@code DELETE /edu/record/{printIds}}
     *       → {@code EduPrintRecordServiceImpl} 各对应业务方法</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectEduPrintRecordByPrintId}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 至 Service 用于详情回显、旧值合并、状态校验及出库单联动处理</li>
     * </ul>
     * </p>
     *
     * @param printId 印刷登记主键 ID，对应 {@code edu_print_record.print_id}
     * @return 完整联表视图的 {@link EduPrintRecord} 对象；记录不存在时返回 {@code null}
     */
    public EduPrintRecord selectEduPrintRecordByPrintId(Long printId);

    /**
     * 根据关联耗材出库单 ID 反查印刷登记详情
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectEduPrintRecordVo} 六表关联视图；</li>
     *   <li>按 {@code r.out_id = #{outId} and r.del_flag = '0'} 过滤，并使用 {@code limit 1} 保证至多返回一条有效文印记录。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读反查）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>非文印关联生成的普通出库单，或关联文印单已被逻辑删除（{@code del_flag = '2'}）时返回 {@code null}；</li>
     *   <li>使用 {@code limit 1} 防止历史异常数据出现多条同 {@code out_id} 记录导致 MyBatis 抛出 {@code TooManyResultsException}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/byOut/{outId}}（{@code EduPrintRecordController#getByOutId} → {@code EduPrintRecordServiceImpl#selectEduPrintRecordByOutId}）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectEduPrintRecordByOutId}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 至仓储出库模块前端展示来源文印详情</li>
     * </ul>
     * </p>
     *
     * @param outId 关联耗材出库单主键 ID，对应 {@code edu_print_record.out_id}
     * @return 匹配的 {@link EduPrintRecord} 对象；无关联有效文印单时返回 {@code null}
     */
    public EduPrintRecord selectEduPrintRecordByOutId(Long outId);

    /**
     * 按多条件动态查询印刷登记列表
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectEduPrintRecordVo} 六表联查基础列，强制过滤未逻辑删除记录（{@code r.del_flag = '0'}）；</li>
     *   <li>支持印刷名称、纸张物品/型号、单双面、黑白彩色（兼容“黑白/彩色”与编码“1/2”）、用途、教师、学生姓名、
     *       年级（“全校通用”同时匹配空值）、班级、经办人、起止印刷日期、状态（支持 {@code params.excludeCancelled = 'true'} 排除已作废）、
     *       出库单 ID/单号及微信来源会话/消息 ID 组合检索；</li>
     *   <li>按印刷时间 {@code r.print_time desc}、主键 {@code r.print_id desc} 倒序排列。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读查询）；</li>
     *   <li>分页说明：仅当上游 {@code EduPrintRecordController#list} 调用 {@code startPage()} 时触发 PageHelper 分页；导出及内部查重调用时不分页。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>传入空过滤对象时返回全量未删除记录，无匹配数据时返回空集合 {@code []}；</li>
     *   <li>注意当高并发批量查重（如 OCR/微信导出解析）调用本方法时，如未限定条件会拉取全量列表，因此 {@code EduOcrServiceImpl} 已按 {@code sourceConversationId} 或 {@code printName} 缩窄条件并做了查询次数保护。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/record/list}（{@code EduPrintRecordController#list}）与 {@code POST /edu/record/export}（{@code EduPrintRecordController#export}）</li>
     *       <li>{@code POST /edu/record/wechat-export/status}（{@code EduPrintRecordServiceImpl#selectRegisteredConversationCounts}）</li>
     *       <li>{@code POST /edu/record/ocr-parse}、{@code /text-parse}、{@code /structured-parse}（{@code EduOcrServiceImpl#checkExistingRecordsAndArrangeQueue}）</li>
     *       <li>{@code EduPrintExtraPaperAndWechatImportTest}、{@code OcrParseTest}</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectEduPrintRecordList}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}</li>
     *   <li>返回流向：返回 {@link EduPrintRecord} 列表至 Controller 分页/导出，或至 Service 执行微信会话登记数统计与防重比对</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 查询条件载体 {@link EduPrintRecord}，所有字段及 {@code params} 键值均为可选条件
     * @return 符合筛选条件的 {@link EduPrintRecord} 集合（无结果时返回空 {@link List}）
     */
    public List<EduPrintRecord> selectEduPrintRecordList(EduPrintRecord eduPrintRecord);

    /**
     * 在当前数据库事务中获取指定微信来源会话的持久化行级排他锁
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code INSERT INTO edu_print_source_lock (source_conversation_id) VALUES (#{sourceConversationId}) ON DUPLICATE KEY UPDATE source_conversation_id = source_conversation_id}；</li>
     *   <li>无论该会话 ID 是否首次出现，InnoDB 都会对该索引行施加 X 锁并持续持有至外层 {@code @Transactional} 提交或回滚，
     *       从而在多节点集群或同节点并发请求间串行化同一来源会话的登记校验与落库流程。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：<b>必须在激活的 {@code @Transactional} 事务内调用</b>（由 {@code insertEduPrintRecord} 与 {@code insertEduPrintRecordBatch} 开启），否则语句执行完立即自动提交，锁会瞬间失效；</li>
     *   <li>死锁防护：批量导入时 {@code insertEduPrintRecordBatch} 会先用 {@code TreeMap} 对会话 ID 按字典序排序后再依次调用本方法加锁，消除交叉加锁死锁。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>仅当来源会话 ID 与消息 ID 均非空时由 Service 调用；若传入 {@code null} 或超长字符串，可能触发非空或字段长度数据库异常；</li>
     *   <li>并发锁等待超时时数据库抛出 {@code CannotAcquireLockException} / {@code LockTimeoutException} 并回滚当前事务。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record}（{@code EduPrintRecordServiceImpl#insertEduPrintRecord}）与
     *       {@code POST /edu/record/batch}（{@code EduPrintRecordServiceImpl#insertEduPrintRecordBatch}）
     *       → {@code EduPrintRecordServiceImpl#lockSourceRegistration}；{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.lockSourceRegistration}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_source_lock}（主键/唯一键列 {@code source_conversation_id}）</li>
     *   <li>返回流向：无返回值（{@code void}），通过事务锁副作用阻塞同一来源会话的并发写入</li>
     * </ul>
     * </p>
     *
     * @param sourceConversationId 微信导出来源会话唯一标识（非空且已去除首尾空格）
     */
    // 借由专用锁表 edu_print_source_lock 的唯一键执行幂等插入/空更新，在多实例部署下也能跨 JVM 持有 InnoDB 行锁直到事务结束
    /** Acquire a persistent source row lock for the current database transaction. */
    void lockSourceRegistration(String sourceConversationId);

    /**
     * 在持有来源锁后执行当前读（FOR UPDATE），查询指定来源会话下所有有效印刷登记记录
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>绕过 MyBatis 一/二级缓存（XML 显式配置 {@code useCache="false" flushCache="true"}）；</li>
     *   <li>使用 {@code SELECT ... FOR UPDATE} 执行 InnoDB 当前读，精确查询 {@code source_conversation_id = #{sourceConversationId}}
     *       且未删除、未作废（{@code del_flag = '0' AND status != '2'}）的记录主键及来源标识，确保能读到在等锁期间其他已提交事务的新增数据；</li>
     *   <li>交由 Service 层校验当前消息令牌是否与已登记记录重叠，防止绕过重印确认造成重复扣库存。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：<b>必须在 {@code @Transactional} 事务内且在 {@link #lockSourceRegistration} 之后调用</b>，方能发挥当前读与行锁的串行防重效果。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若外层事务采用默认的 {@code REPEATABLE READ} 隔离级别，普通 {@code SELECT} 只能看到事务开始时的快照，必须通过 {@code FOR UPDATE} + {@code flushCache="true"} 强制读取最新已提交版本；</li>
     *   <li>已作废（{@code status = '2'}）和已删除（{@code del_flag = '2'}）的记录已被排除，允许作废后重新登记；无结果时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record}（{@code insertEduPrintRecord}）与 {@code POST /edu/record/batch}（{@code insertEduPrintRecordBatch}）
     *       → {@code doInsertEduPrintRecord} → {@code EduPrintRecordServiceImpl#assertSourceNotDuplicate}；{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectSourceRecordsForUpdate}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}（索引列 {@code source_conversation_id}）</li>
     *   <li>返回流向：返回有效记录集合至 {@code assertSourceNotDuplicate} 进行来源消息 Token 重叠检测</li>
     * </ul>
     * </p>
     *
     * @param sourceConversationId 微信导出来源会话唯一标识（非空且已 {@code trim()}）
     * @return 该来源会话下所有有效（未删且未作废）的 {@link EduPrintRecord} 精简记录列表（仅含 {@code printId}、{@code sourceConversationId}、{@code sourceMessageId}、{@code status}、{@code delFlag}）
     */
    // 必须配合 FOR UPDATE 当前读并关闭/刷新 MyBatis 缓存，避免 REPEATABLE READ 快照读漏掉等锁期间刚提交的并发记录
    /** Current read after acquiring the source lock; excludes cancelled/deleted records. */
    List<EduPrintRecord> selectSourceRecordsForUpdate(String sourceConversationId);

    /**
     * 新增印刷登记记录
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>通过 XML 动态 {@code <trim>} 插入全部非空业务字段及关联出库单 ID（{@code out_id}）、来源会话/消息标识等；</li>
     *   <li>启用 {@code useGeneratedKeys="true"} 与 {@code keyProperty="printId"}，插入完成后自动将数据库自增主键回填至入参对象，供批量保存时记录同批次 sibling ID 集合。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：运行在 {@code EduPrintRecordServiceImpl#insertEduPrintRecord} / {@code insertEduPrintRecordBatch} 的 {@code @Transactional(rollbackFor = Exception.class)} 事务中，与耗材出库单创建及库存扣减同事务提交或回滚。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>必填列校验（申请人、用纸物品、印数、总耗纸、出库单 ID）已由上游 {@code doInsertEduPrintRecord} 完成；</li>
     *   <li>若违反数据库字段长度或约束，抛出 {@code DataAccessException} 触发整个事务（含已扣减库存的出库单）回滚。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record}（{@code EduPrintRecordController#add}）与 {@code POST /edu/record/batch}（{@code EduPrintRecordController#addBatch}）
     *       → {@code EduPrintRecordServiceImpl#doInsertEduPrintRecord}；{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.insertEduPrintRecord}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回受影响行数至 Service，同时将自增 {@code printId} 回填至 {@code eduPrintRecord} 供批量防重集合登记</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 印刷登记实体（已完成耗纸计算、状态默认值设置及 {@code outId} 回写）
     * @return 数据库受影响行数（正常插入返回 {@code 1}）
     */
    public int insertEduPrintRecord(EduPrintRecord eduPrintRecord);

    /**
     * 修改印刷登记记录（支持增量局部字段更新及显式清空申请教师）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>以 {@code print_id = #{printId}} 定位待更新记录；</li>
     *   <li>按动态 {@code <trim prefix="SET">} 更新非空的业务字段、耗纸量、关联出库单 ID、状态、错误损耗字段及审计字段；</li>
     *   <li>针对 {@code teacher_id} 使用 {@code <choose>}：若 {@code teacherId != null} 则更新为新教师 ID，若显式设置 {@code clearTeacher == true} 则将 {@code teacher_id} 置为 {@code NULL}（用于从教师申请切换为纯学生申请）。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：所有上游修改/完工/作废/记录错误接口均在 {@code @Transactional(rollbackFor = Exception.class)} 下调用本方法，保证与出库单冲销或补扣的原子性。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若 {@code printId} 不存在，影响行数为 {@code 0}；</li>
     *   <li>仅传递局部字段（如仅更新 {@code status = "2"} 或 {@code errorCount}/{@code errorOutId}）时，其余 {@code null} 字段不会被覆盖置空（{@code clearTeacher} 除外）。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/record}（{@code updateEduPrintRecord}）、{@code PUT /edu/record/complete}（{@code updateEduPrintRecord}）、
     *       {@code PUT /edu/record/complete/batch}（{@code completeEduPrintRecordByPrintIds}）、{@code PUT /edu/record/cancel/{printId}}（{@code cancelEduPrintRecord}）、
     *       {@code PUT /edu/record/cancel/batch}（{@code cancelEduPrintRecordByPrintIds}）、{@code PUT /edu/record/recordPrintError}（{@code recordPrintError}）
     *       → {@code EduPrintRecordServiceImpl}；{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.updateEduPrintRecord}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回更新影响行数至 Service，最终经 Controller 返回给前端操作结果</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 包含 {@code printId} 及待更新字段的印刷登记对象
     * @return 数据库受影响行数（正常更新为 {@code 1}，未匹配主键时为 {@code 0}）
     */
    public int updateEduPrintRecord(EduPrintRecord eduPrintRecord);

    /**
     * 逻辑删除单条印刷登记记录（将 {@code del_flag} 置为 {@code '2'}）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code update edu_print_record set del_flag = '2' where print_id = #{printId}}；</li>
     *   <li>保留物理行数据以便与出库单及历史审计溯源对齐，仅在常规查询中隐藏。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：运行在 {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintId} 的 {@code @Transactional(rollbackFor = Exception.class)} 事务中，且在级联删除关联出库单并回退库存之后执行。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>主键不存在时返回 {@code 0}；本方法不校验历史基准数据锁定，基准保护由 Service 层 {@code isHistoricalBaselinePrintRecord} 提前拦截。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/record/{printIds}}（{@code EduPrintRecordController#remove} →
     *       {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds} → {@code deleteEduPrintRecordByPrintId}）；
     *       {@code EduPrintExtraPaperAndWechatImportTest}</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.deleteEduPrintRecordByPrintId}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回更新影响行数至 Service 汇总删除结果</li>
     * </ul>
     * </p>
     *
     * @param printId 待逻辑删除的印刷登记主键 ID
     * @return 数据库受影响行数（命中记录为 {@code 1}，不存在时为 {@code 0}）
     */
    public int deleteEduPrintRecordByPrintId(Long printId);

    /**
     * 批量逻辑删除印刷登记记录（将 {@code del_flag} 批量置为 {@code '2'}）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>通过 MyBatis {@code <foreach>} 展开主键数组生成 {@code WHERE print_id IN (...)}；</li>
     *   <li>将匹配记录的 {@code del_flag} 统一更新为 {@code '2'}。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：若调用时需联动回退各单关联出库单库存，应注意本批量 SQL 本身不联动出库单；当前 {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds}
     *       实际采用逐条调用 {@link #deleteEduPrintRecordByPrintId} 的方式以保证逐单校验历史基准并级联退库。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若传入空数组（{@code printIds.length == 0}），XML 中 {@code IN ()} 会触发 SQL 语法错误，调用前必须确保数组非空。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Mapper/XML 预留批量删除接口（当前业务层 {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds} 改用循环单删以实现级联出库处理）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.deleteEduPrintRecordByPrintIds}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回批量逻辑删除的受影响行数</li>
     * </ul>
     * </p>
     *
     * @param printIds 需要逻辑删除的印刷登记主键 ID 数组（须非空且长度大于 0）
     * @return 数据库受影响行数
     */
    public int deleteEduPrintRecordByPrintIds(Long[] printIds);

    /**
     * 统计文印综合概览指标（总批次、总印数、总耗纸、按状态拆分及错误损耗）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>在 {@code del_flag = '0'} 及传入动态过滤条件下扫描 {@code edu_print_record}；</li>
     *   <li>使用条件 {@code SUM} 一次性聚合四组口径指标：有效单据（{@code status != '2'}）的任务数/印数/总耗纸/模板用纸/预览用纸/错误张数、
     *       已完成（{@code status = '1'}）各指标、待印刷（{@code status = '0'}）各指标、以及已作废（{@code status = '2'}）各指标。</li>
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
     *   <li>所有求和表达式均包裹 {@code coalesce(..., 0)}，无数据时仍返回各统计键为 0 的 Map；Service 层还会进一步叠加系统参数单价与每令张数计算 {@code totalReams} 与 {@code totalCost}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/report}（{@code EduPrintRecordController#report} → {@code EduPrintRecordServiceImpl#getPrintReport}）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectPrintSummary}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回 {@code Map<String, Object>} 至 {@code getPrintReport} 补充成本估值后写入 {@code EduPrintReportVo#summary}</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 统计筛选条件载体（支持 {@code status}、{@code printName}、{@code paperType}、{@code grade}、{@code teacherId}、{@code studentName} 及 {@code params.beginTime}/{@code params.endTime}）
     * @return 文印概览指标 {@link java.util.Map}，包含 {@code totalJobs}、{@code totalPrintCount}、{@code totalPages}、{@code completedPages} 等 17 项指标
     */
    public java.util.Map<String, Object> selectPrintSummary(EduPrintRecord eduPrintRecord);

    /**
     * 统计不同纸张型号的文印消耗分布
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>过滤未逻辑删除记录，若未显式传入 {@code status} 则默认排除已作废记录（{@code status != '2'}）；</li>
     *   <li>按 {@code coalesce(nullif(paper_type, ''), '未指定')} 分组统计工单数、总耗纸张数、总印数与总错误张数；</li>
     *   <li>按总耗纸张数 {@code totalPages desc} 降序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读分组统计查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>纸张型号为空串或 {@code NULL} 时统一归入“未指定”；无匹配记录时返回空集合 {@code []}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/report}（{@code EduPrintRecordController#report} → {@code EduPrintRecordServiceImpl#getPrintReport}）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectPaperTypeStats}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回列表填充至 {@code EduPrintReportVo#paperTypeStats} 驱动报表纸张分布图表</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 统计筛选条件载体（同 {@link #selectPrintSummary}，不含 {@code paperType} 自身筛选）
     * @return 纸张分布统计列表，每项 {@link java.util.Map} 包含 {@code paperType}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}、{@code totalErrorCount}
     */
    public java.util.List<java.util.Map<String, Object>> selectPaperTypeStats(EduPrintRecord eduPrintRecord);

    /**
     * 统计各年级文印量分布
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>过滤未逻辑删除且有效（未显式指定状态时排除 {@code status = '2'}）的文印单据；</li>
     *   <li>按 {@code coalesce(nullif(grade, ''), '全校通用')} 分组统计各年级的任务数、总耗纸、总印数及错误张数，按总耗纸降序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读分组统计查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>未填写年级或空串的通用行政印刷统一归并至“全校通用”；当筛选条件 {@code grade == '全校通用'} 时同步匹配空值与“全校通用”记录；无数据返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/report}（{@code EduPrintRecordController#report} → {@code EduPrintRecordServiceImpl#getPrintReport}）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectGradePrintStats}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回列表填充至 {@code EduPrintReportVo#gradeStats} 驱动报表年级维度图表</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 统计筛选条件载体 {@link EduPrintRecord}
     * @return 年级统计列表，每项 {@link java.util.Map} 包含 {@code grade}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}、{@code totalErrorCount}
     */
    public java.util.List<java.util.Map<String, Object>> selectGradePrintStats(EduPrintRecord eduPrintRecord);

    /**
     * 统计教师（及学生申请）文印耗纸排行 TOP100
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>将 {@code edu_print_record} 左连 {@code sys_user} 与 {@code edu_teacher}，优先获取教师姓名与学科，
     *       若无关联教师且存在 {@code student_name} 则回退显示“学生：<姓名>”与“学生申请”，否则兜底“未知教师/学科通用”；</li>
     *   <li>按 {@code (teacher_id, teacherName, subject)} 分组统计任务数、总耗纸、总印数及错误张数；</li>
     *   <li>按总耗纸 {@code totalPages desc} 降序排列并限制最多返回前 100 名（{@code limit 100}）。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读联表聚合查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>未指定状态时默认排除已作废单据（{@code r.status != '2'}）；无匹配数据时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/report}（{@code EduPrintRecordController#report} → {@code EduPrintRecordServiceImpl#getPrintReport}）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectTeacherPrintStats}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}</li>
     *   <li>返回流向：返回列表填充至 {@code EduPrintReportVo#teacherStats} 驱动报表教师用纸排行榜渲染</li>
     * </ul>
     * </p>
     *
     * @param eduPrintRecord 统计筛选条件载体 {@link EduPrintRecord}
     * @return 教师/申请人用纸排行列表（至多 100 条），每项 {@link java.util.Map} 包含 {@code teacherName}、{@code subject}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}、{@code totalErrorCount}
     */
    public java.util.List<java.util.Map<String, Object>> selectTeacherPrintStats(EduPrintRecord eduPrintRecord);

    /**
     * 统计近 6 个月文印耗纸月度走势
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>筛选未逻辑删除、非作废（{@code status != '2'}）且 {@code print_time >= date_sub(curdate(), interval 6 month)} 的文印记录；</li>
     *   <li>按 {@code YYYY-MM} 月份格式分组聚合工单数、总耗纸与总印数，并按月份升序排列返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读趋势聚合查询）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>本方法无筛选入参，固定统计全校近半年宏观走势；若某月份无文印业务发生则不生成零值补齐行；无数据时返回空集合。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/record/report}（{@code EduPrintRecordController#report} → {@code EduPrintRecordServiceImpl#getPrintReport}）</li>
     *   <li>内部依赖：XML 语句 {@code EduPrintRecordMapper.selectMonthlyPrintStats}</li>
     *   <li>下游交互：MySQL 表 {@code edu_print_record}</li>
     *   <li>返回流向：返回列表填充至 {@code EduPrintReportVo#monthlyTrends} 驱动前端近 6 个月文印耗纸趋势图渲染</li>
     * </ul>
     * </p>
     *
     * @return 近 6 个月文印统计列表，每项 {@link java.util.Map} 包含 {@code month}（{@code YYYY-MM}）、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}
     */
    public java.util.List<java.util.Map<String, Object>> selectMonthlyPrintStats();
}
