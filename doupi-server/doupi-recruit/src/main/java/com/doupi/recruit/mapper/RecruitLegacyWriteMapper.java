package com.doupi.recruit.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;

/**
 * 管理后台与教职工受控预约写操作及数据范围校验 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Mapper}（MyBatis 数据访问层接口，对应 XML 映射文件 {@code mapper/recruit/RecruitLegacyWriteMapper.xml}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 为学校行政与招生工作人员对访校预约的读取鉴权、受控状态机流转（确认/取消/纯备注/到校核销）及审计留痕提供原子化数据访问能力，包括：
 * <ul>
 *   <li>预约记录悲观行锁读取（{@code FOR UPDATE}）；</li>
 *   <li>到校核销码反查与歧义探测（{@code LIMIT 2}）；</li>
 *   <li>基于部门集合的校区数据权限范围判定；</li>
 *   <li>基于乐观锁 {@code version} 与前置状态 {@code status} 的受控状态跃迁更新（CAS）；</li>
 *   <li>预约操作审计流水写入（{@code recruit_appointment_action}）。</li>
 * </ul></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>MyBatis 3（{@link Param} 参数绑定与 {@code RecruitLegacyWriteMapper.xml} 动态条件拼接）；</li>
 *   <li>MySQL 8.4（表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}，行级锁 {@code FOR UPDATE} 与 {@code UTC_TIMESTAMP(3)}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 配合 {@code RecruitLegacyWriteService} 改造旧后台预约入口的安全边界：禁止教职工通过通用编辑接口篡改家长、学生、校区、日期或接待人等业务事实，
 * 仅允许按严谨的状态机与版本控制进行确认、取消、备注及现场核销，并在同一事务中落库完整审计轨迹。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code RecruitLegacyWriteService}（{@code scope}、{@code requireRead}、{@code update}、{@code verify}、{@code write}）与 {@code RecruitInvitationService#rotate}（经 {@code RecruitLegacyWriteService#scope}）；</li>
 *       <li>间接上游服务与控制器：{@code DoupiRecruitAppointmentServiceImpl} → {@code DoupiRecruitAppointmentController}（{@code GET /recruit/appointment/list}、{@code POST /recruit/appointment/export}、{@code GET /recruit/appointment/{appointmentId}}、{@code PUT /recruit/appointment}、{@code POST /recruit/appointment/verify}）、{@code DoupiRecruitDashboardController}（{@code GET /recruit/dashboard/stats}）、{@code MiniPublicController}（{@code POST /api/v1/staff/appointment-invitation}），以及网关处理器 {@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}、{@code AppointmentAdminListHandler}、{@code TeacherStatsHandler}（经 {@code DoupiWxDispatcherController}）；</li>
 *       <li>单元测试：{@code RecruitLegacyWriteServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>{@code RecruitLegacyWriteMapper.xml} 中的同名 SQL 语句，读写 MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}、{@code recruit_appointment_action}。</li>
 * </ul></p>
 */
public interface RecruitLegacyWriteMapper {
    /**
     * 按主键悲观锁定并读取单条访校预约完整记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT * FROM doupi_recruit_appointment WHERE appointment_id=#{id} FOR UPDATE}，
     * 获取该预约记录当前所有列快照并加行级排他锁，用于后续字段不可变对比、校区归属鉴权以及状态机跃迁校验。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；需由上层 {@code RecruitLegacyWriteService#update}/{@code verify} 或 {@code DoupiRecruitAppointmentServiceImpl} 开启 {@code @Transactional}，否则 {@code FOR UPDATE} 锁会立即释放。</li>
     *   <li>权限校验：Mapper 层无注解；读取结果随后由 {@code RecruitLegacyWriteService#scope} 判定当前员工是否有权查看/办理该记录。</li>
     *   <li>参数校验：Mapper 层无注解；{@code id} 来自路径/请求实体非空校验或 {@link #idsByCode(String)} 反查结果。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code id} 不存在时返回 {@code null}，上层 {@code RecruitLegacyWriteService#required(Map)} 统一抛出 HTTP 404 {@code ServiceException("预约不存在")}；</li>
     *   <li>并发加锁等待超时或死锁时抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code DoupiRecruitAppointmentController#getInfo}（{@code GET /recruit/appointment/{appointmentId}}）→ {@code DoupiRecruitAppointmentServiceImpl#selectDoupiRecruitAppointmentById} → {@code RecruitLegacyWriteService#requireRead} → 本方法；</li>
     *       <li>{@code DoupiRecruitAppointmentController#edit}（{@code PUT /recruit/appointment}）→ {@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment} → {@code RecruitLegacyWriteService#update} → 本方法；</li>
     *       <li>{@code DoupiRecruitAppointmentController#verify}（{@code POST /recruit/appointment/verify}）→ {@code DoupiRecruitAppointmentServiceImpl#verifyAppointment} → {@code RecruitLegacyWriteService#verify} → 本方法；</li>
     *       <li>网关处理器 {@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}（经 {@code DoupiWxDispatcherController}）及单元测试 {@code RecruitLegacyWriteServiceTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code RecruitLegacyWriteMapper.xml} 中 {@code <select id="lock" resultType="map">}。</li>
     *   <li>下游交互：加行锁查询数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回完整字段 {@code Map} 给 {@code RecruitLegacyWriteService} 执行权限核验、不可变字段检查与状态变更构造。</li>
     * </ul></p>
     *
     * @param id 访校预约主键 {@code appointment_id}
     * @return 预约记录全字段 {@code Map}（键为数据库列名）；记录不存在时返回 {@code null}
     */
    // 使用 FOR UPDATE 锁定预约行，保证读取鉴权、不可变字段对比与后续状态更新处于同一并发序列化点
    Map<String,Object> lock(@Param("id") long id);

    /**
     * 根据到校核销码反查匹配的预约主键列表（最多返回 2 条用于歧义检测）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT appointment_id FROM doupi_recruit_appointment WHERE check_in_code=#{code} ORDER BY appointment_id LIMIT 2}，
     * 仅取前 2 条主键即可判断“不存在（0 条）”“唯一命中（1 条）”或“历史脏数据重复冲突（2 条）”。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；位于 {@code RecruitLegacyWriteService#verify} 的 {@code @Transactional} 事务内执行，之后立即对命中的主键调用 {@link #lock(long)} 二次复核核销码。</li>
     *   <li>权限校验：Mapper 层无注解；上层先校验 {@code recruit:verify:edit} 权限，拿到记录后再校验校区数据范围。</li>
     *   <li>参数校验：Mapper 层无注解；上层 {@code RecruitLegacyWriteService#verify} 先校验 {@code code} 符合 {@code [A-Za-z0-9_-]{6,64}}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>返回数量 {@code != 1}（即 0 条找不到或 2 条存在重复核销码歧义）时，上层拒绝自动核销并抛出 HTTP 404 {@code ServiceException("到校凭证不存在或有歧义，请人工核实")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiRecruitAppointmentController#verify}（{@code POST /recruit/appointment/verify}）与 {@code TeacherVerifyHandler}（经 {@code DoupiWxDispatcherController}）→ {@code DoupiRecruitAppointmentServiceImpl#verifyAppointment} → {@code RecruitLegacyWriteService#verify(String)} → 本方法（及 {@code RecruitLegacyWriteServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code RecruitLegacyWriteMapper.xml} 中 {@code <select id="idsByCode" resultType="long">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回最多包含 2 个 {@code appointment_id} 的 {@code List<Long>}，供 {@code verify} 验证唯一性后调用 {@link #lock(long)} 锁定目标行。</li>
     * </ul></p>
     *
     * @param code 访客出示的到校核销凭证码（{@code check_in_code}）
     * @return 匹配的 {@code appointment_id} 列表（长度 0、1 或 2）
     */
    // LIMIT 2 即可低成本识别“未找到（0条）”与“重复凭证冲突（>=2条）”，避免全量拉取
    List<Long> idsByCode(@Param("code") String code);

    /**
     * 校验指定校区是否落入当前员工授权的部门集合范围内
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 查询 {@code recruit_campus_scope} 表中同时满足 {@code campus_id = #{campus}} 且 {@code dept_id IN (#{departments})} 的记录条数；
     * 若 {@code departments} 为 {@code null} 或空集合，则动态拼接 {@code AND 1=0} 直接返回 0，防止空 IN 语法错误或意外放行。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读权限计数查询）。</li>
     *   <li>权限校验：Mapper 层无注解；本方法本身就是 {@code RecruitLegacyWriteService#scope} 实现部门-校区行权限过滤的核心 SQL 依据。</li>
     *   <li>参数校验：Mapper 层无注解；XML 内已对 {@code departments == null || departments.isEmpty()} 做安全兜底分支。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code campus} 为空字符串、{@code departments} 为空或两者在 {@code recruit_campus_scope} 无交集时返回 {@code 0}；</li>
     *   <li>上层 {@code scope(...)} 收到 {@code 0} 后（且非超管/非指定接待老师本人）直接抛出 HTTP 403 {@code ServiceException("无该校区或预约的办理权限")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code RecruitLegacyWriteService#scope(LoginUser, String, Map)} ← {@code requireRead} / {@code update} / {@code verify}（来自 {@code DoupiRecruitAppointmentController} 与网关处理器）以及 {@code RecruitInvitationService#rotate}（来自 {@code MiniPublicController} {@code POST /api/v1/staff/appointment-invitation}）；测试类 {@code RecruitLegacyWriteServiceTest}。</li>
     *   <li>内部依赖：关联 {@code RecruitLegacyWriteMapper.xml} 中 {@code <select id="campusAllowed" resultType="int">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code recruit_campus_scope}。</li>
     *   <li>返回流向：返回整型匹配计数（{@code > 0} 表示允许访问，{@code 0} 表示拒绝）。</li>
     * </ul></p>
     *
     * @param campus      目标校区编码（{@code campus_id}）
     * @param departments 当前员工在目标菜单权限下拥有的数据范围部门 ID 字符串集合（由 {@code MiniSessionService#scopeDeptIds} 计算）
     * @return 匹配的校区-部门授权关联记录数（0 表示无权限，大于 0 表示有权操作该校区）
     */
    int campusAllowed(@Param("campus") String campus,@Param("departments") Set<String> departments);

    /**
     * 以乐观锁 CAS 方式原子执行访校预约状态跃迁与配套字段更新
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>以 {@code WHERE appointment_id=#{id} AND version=#{version} AND status=#{before}} 作为原子 CAS 条件，统一推进 {@code status=#{after}}、{@code version=version+1}、{@code update_time=UTC_TIMESTAMP(3)} 与 {@code audit_remark=#{reason}}；</li>
     *   <li>当 {@code action == 'CONFIRM'}（确认预约）时，额外生成并写入核销码 {@code check_in_code=#{code}} 及接待教师归属 {@code assigned_teacher_user_id} / {@code teacher_id} / {@code teacher_name}；</li>
     *   <li>当 {@code action == 'CANCEL'}（取消预约）时，强制将 {@code check_in_code} 置为 {@code NULL} 使原核销凭证失效；</li>
     *   <li>当 {@code action == 'VERIFY'}（现场核销）时，写入核销时间 {@code verify_time=UTC_TIMESTAMP(3)}、核销人 {@code verifier_user_id=#{user}} 与 {@code verifier=#{name}}；</li>
     *   <li>当 {@code action == 'REMARK'}（仅改备注）时，仅更新上述通用字段及递增版本号。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；必须在 {@code RecruitLegacyWriteService#update}/{@code verify} 的 {@code @Transactional} 事务内与 {@link #audit(Map)} 同事务提交。</li>
     *   <li>权限校验：Mapper 层无注解；调用前已完成功能权限、校区数据范围及字段不可变检查。</li>
     *   <li>参数校验：Mapper 层无注解；所有参数由 {@code RecruitLegacyWriteService#write} 统一构造。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若并发修改导致 {@code version} 或前置 {@code status} 不再匹配，SQL 返回影响行数 {@code 0}；上层校验 {@code != 1} 时立即抛出 HTTP 409 {@code ServiceException("预约已变更，请刷新")} 并回滚事务。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code RecruitLegacyWriteService#write} ← {@code RecruitLegacyWriteService#update}/{@code verify} ← {@code DoupiRecruitAppointmentServiceImpl#updateDoupiRecruitAppointment}/{@code verifyAppointment} ← {@code DoupiRecruitAppointmentController#edit}（{@code PUT /recruit/appointment}）/{@code #verify}（{@code POST /recruit/appointment/verify}）与网关处理器 {@code AppointmentDetailHandler}/{@code TeacherVerifyHandler}；单元测试 {@code RecruitLegacyWriteServiceTest}。</li>
     *   <li>内部依赖：关联 {@code RecruitLegacyWriteMapper.xml} 中 {@code <update id="transition">}。</li>
     *   <li>下游交互：条件更新数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回实际更新行数（期望为 {@code 1}）；若为 {@code 0} 则由 {@code write} 抛出 409 冲突异常。</li>
     * </ul></p>
     *
     * @param command 状态跃迁命令参数 {@code Map}，须包含 {@code id}（Long 预约 ID）、{@code version}（期望版本号）、{@code before}（原状态）、{@code after}（目标状态）、{@code action}（动作码：{@code CONFIRM}/{@code CANCEL}/{@code VERIFY}/{@code REMARK}）、{@code reason}（办理备注）、{@code user}（操作员工 ID）、{@code name}（操作员工昵称）及 {@code code}（确认时生成的 32 位核销码）
     * @return 数据库受影响行数（{@code 1} 表示 CAS 状态跃迁成功，{@code 0} 表示版本或状态冲突）
     */
    // 状态更新同时校验 version 与前置 status，与外层 lock() 共同构成悲观锁 + 乐观 CAS 双重防并发保障
    int transition(Map<String,Object> command);

    /**
     * 向预约操作审计表写入员工办理流水记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 向 {@code recruit_appointment_action} 插入一条审计记录，记录目标预约 {@code appointment_id}、操作员工 {@code actor_user_id}、
     * 动作代码 {@code action_code}、变更前状态 {@code previous_status}、变更后状态 {@code next_status}、备注 {@code remark} 及 UTC 发生时间 {@code UTC_TIMESTAMP(3)}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code RecruitLegacyWriteService#write} 中紧随 {@link #transition(Map)} 成功之后同事务执行，失败时整体回滚。</li>
     *   <li>权限校验：Mapper 层无注解；{@code actor_user_id} 由服务端登录会话注入。</li>
     *   <li>参数校验：Mapper 层无注解；{@code command} 复用 {@code write} 构造的不可变核心字段集合。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>插入失败（如外键约束或数据库异常）抛出 {@code DataAccessException}，触发外层事务回滚，避免预约状态已改但审计缺失。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code RecruitLegacyWriteService#write} ← {@code update}/{@code verify} ← {@code DoupiRecruitAppointmentServiceImpl} ← {@code DoupiRecruitAppointmentController#edit}/{@code #verify} 与网关处理器 {@code AppointmentDetailHandler}/{@code TeacherVerifyHandler}；单元测试 {@code RecruitLegacyWriteServiceTest}。</li>
     *   <li>内部依赖：关联 {@code RecruitLegacyWriteMapper.xml} 中 {@code <insert id="audit">}。</li>
     *   <li>下游交互：插入数据库表 {@code recruit_appointment_action}。</li>
     *   <li>返回流向：无返回值（{@code void}）；执行成功后若状态发生变化，上层继续调用 {@code VisitorAppointmentMapper#notifyVisitor} 通知访客。</li>
     * </ul></p>
     *
     * @param command 审计记录参数 {@code Map}，须包含 {@code id}（appointment_id）、{@code user}（actor_user_id）、{@code action}（action_code）、{@code before}（previous_status）、{@code after}（next_status）、{@code reason}（remark）
     */
    void audit(Map<String,Object> command);
}
