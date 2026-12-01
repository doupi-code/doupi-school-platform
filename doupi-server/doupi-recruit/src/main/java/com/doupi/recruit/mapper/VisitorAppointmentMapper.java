package com.doupi.recruit.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;

/**
 * 微信小程序访客实名预约与通知 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Mapper}（MyBatis 数据访问层接口，对应 XML 映射文件 {@code mapper/recruit/VisitorAppointmentMapper.xml}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 承担微信外部身份（{@code visitor_identity_id}）维度下的访校预约核心读写、高并发名额锁校验、本人归属隔离查询及消息通知持久化，包括：
 * <ul>
 *   <li>预约提交时的校区发布锁（{@code lockCampus}）与同校区同日期同时段活跃名额行锁（{@code activeIds}），防止 Repeatable Read 快照读导致的超卖；</li>
 *   <li>新访校预约落库与主键回填（{@code insert}）；</li>
 *   <li>本人预约列表（{@code mine}）、按主键归属详情/锁定（{@code owned}）及按单号归属查单（{@code byNumber}）；</li>
 *   <li>乐观锁 CAS 取消本人预约并失效核销码（{@code cancel}）；</li>
 *   <li>访客侧预约操作审计记录（{@code audit}）及访客状态变更通知投递（{@code notifyVisitor}）。</li>
 * </ul></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>MyBatis 3（{@link Param} 参数绑定、{@code useGeneratedKeys} 主键回填及 {@code VisitorAppointmentMapper.xml} 动态锁映射）；</li>
 *   <li>MySQL 8.4（表 {@code doupi_recruit_campus}、{@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}、{@code sys_user}，行锁 {@code FOR UPDATE} 与 {@code UTC_TIMESTAMP(3)}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 服务于新版小程序家长/访客预约闭环，确保每条预约强绑定提交者的 {@code visitor_identity_id}（微信外部身份主键）并保存查询密钥摘要（{@code public_access_token_hash}），
 * 杜绝按手机号或自增 ID 遍历越权访问；同时 {@link #notifyVisitor} 也供后台员工办理预约后向访客发送进度通知。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code VisitorAppointmentService}（{@code create}、{@code mine}、{@code detail}、{@code query}、{@code cancel}、{@code command}）← {@code MiniPublicController}（{@code POST /api/v1/public/appointments}、{@code GET /api/v1/visitor/appointments}、{@code GET /api/v1/visitor/appointments/{id}}、{@code POST /api/v1/public/appointments/query}、{@code POST /api/v1/public/appointments/{id}/cancel}）；</li>
 *       <li>{@code RecruitLegacyWriteService#write}（仅调用 {@link #notifyVisitor}）← {@code DoupiRecruitAppointmentServiceImpl} ← {@code DoupiRecruitAppointmentController}（{@code PUT /recruit/appointment}、{@code POST /recruit/appointment/verify}）与网关处理器 {@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}（经 {@code DoupiWxDispatcherController}）；</li>
 *       <li>单元测试：{@code VisitorAppointmentServiceTest}、{@code RecruitLegacyWriteServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>{@code VisitorAppointmentMapper.xml} 中的同名 SQL 语句及 {@code <sql id="columns">} 片段，读写 MySQL 表 {@code doupi_recruit_campus}、{@code doupi_recruit_appointment}、{@code recruit_appointment_action}、{@code recruit_notification}，并左联只读 {@code sys_user}。</li>
 * </ul></p>
 */
public interface VisitorAppointmentMapper {
    /**
     * 悲观锁定已发布的目标校区记录，作为该校区并发预约创建的串行化互斥锚点
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT campus_id,campus_name FROM doupi_recruit_campus WHERE campus_id=#{id} AND published=1 FOR UPDATE}，
     * 一方面校验校区存在且已上线发布，另一方面利用校区行级排他锁将同一校区下的并发创建请求串行化，避免两个事务在空白时段下同时通过名额校验而产生幻读超卖。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；必须在 {@code VisitorAppointmentService#create} 的 {@code @Transactional} 事务内执行，使 {@code FOR UPDATE} 锁覆盖随后的 {@link #activeIds} 与 {@link #insert}。</li>
     *   <li>权限校验：Mapper 层无注解；仅放行 {@code published = 1} 的对外发布校区。</li>
     *   <li>参数校验：Mapper 层无注解；上层 {@code VisitorAppointmentService#create} 先校验 {@code campusId} 非空且长度 1~32。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当校区不存在或 {@code published != 1} 时返回 {@code null}，上层立即抛出 HTTP 404 {@code ServiceException("校区未开放预约")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）→ {@code VisitorAppointmentService#create(Map, String)} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <select id="lockCampus" resultType="map">}。</li>
     *   <li>下游交互：加行锁读取数据库表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回 {@code campus_id} 与 {@code campus_name}，供上层冗余写入预约快照字段 {@code campus_name} 并继续执行名额锁检查。</li>
     * </ul></p>
     *
     * @param id 目标校区编码（{@code campus_id}）
     * @return 包含 {@code campus_id} 与 {@code campus_name} 的 {@code Map}；校区未发布或不存在时返回 {@code null}
     */
    // 所有预约创建路径必须先锁校区行再查时段活跃名额，解决 MySQL RR 隔离级别下 COUNT 快照读无法防幻读超卖的问题
    Map<String,Object> lockCampus(@Param("id") String id);

    /**
     * 当前读锁定并查询指定校区、日期与时段下所有占用名额的活跃预约主键列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code SELECT appointment_id FROM doupi_recruit_appointment WHERE campus_id=#{campus} AND visit_date=#{date} AND time_slot=#{slot} AND status IN ('PENDING','APPROVED','VERIFIED') ORDER BY appointment_id FOR UPDATE}，
     * 按主键顺序加当前读行锁，统计有效占用名额（待确认、已确认、已核销，不含已取消/已驳回），并用内存 {@code size()} 与规则配额对比。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；依赖 {@code VisitorAppointmentService#create} 的 {@code @Transactional} 事务与前置 {@link #lockCampus(String)} 锁保证名额统计绝对准确。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：Mapper 层无注解；上层先校验 {@code visitDate} 为合法 {@code LocalDate} 且 {@code timeSlot} 在有效规则内。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当前时段无人预约时返回空列表 {@code []}（此时由前置 {@code lockCampus} 锁兜底防止并发穿刺）；</li>
     *   <li>上层判定 {@code size() >= quota} 时抛出 HTTP 409 {@code ServiceException("该时段预约已满，请选择其他时段")} 并回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）→ {@code VisitorAppointmentService#create(Map, String)} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <select id="activeIds" resultType="long">}。</li>
     *   <li>下游交互：加当前读行锁查询数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回占用名额的 {@code appointment_id} 列表，由服务层比较列表大小与时段最大配额 {@code rules.quota(slot)}。</li>
     * </ul></p>
     *
     * @param campus 校区编码（{@code campus_id}）
     * @param date   到访日期字符串（{@code yyyy-MM-dd}，对应 {@code visit_date}）
     * @param slot   预约时段标识（对应 {@code time_slot}）
     * @return 处于 {@code PENDING}/{@code APPROVED}/{@code VERIFIED} 状态的预约主键列表（按主键升序排列）
     */
    // 使用 FOR UPDATE 当前读而非 COUNT(*) 快照读，避免前期读规则/鉴权已开启 RR 事务快照导致读到旧名额
    List<Long> activeIds(@Param("campus") String campus,@Param("date") String date,@Param("slot") String slot);

    /**
     * 插入一条微信访客实名访校预约记录并回填自增主键
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 向 {@code doupi_recruit_appointment} 写入访客微信身份（{@code visitor_identity_id}、{@code openid}）、查单密钥哈希（{@code public_access_token_hash}）、
     * 家长与学生信息、校区与时段、生成单号（{@code appointment_no}）、初始状态（{@code PENDING} 或 {@code APPROVED}）、免审核时的核销码（{@code check_in_code}）、
     * 来源渠道（固定 {@code 'WECHAT_MINI'}）、幂等键与载荷摘要、初始版本号 {@code 0}、UTC 时间 {@code UTC_TIMESTAMP(3)} 及招生邀请归属（{@code invitation_id}、{@code inviter_user_id}），
     * 并回填自增主键 {@code appointment_id}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code VisitorAppointmentService#create} 事务内与审计日志、访客通知、幂等收据原子提交。</li>
     *   <li>权限校验：Mapper 层无注解；{@code visitor_identity_id} 与 {@code openid} 均从已鉴权的 {@code MiniSessionService#externalIdentity()} 注入。</li>
     *   <li>参数校验：Mapper 层无注解；所有表单字段、手机号正则、邀请码、日期范围与名额均已在服务层严格校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当规则 {@code needAudit=true} 时 {@code check_in_code} 为 {@code null}（使用 {@code jdbcType=VARCHAR} 显式声明类型以防 MyBatis 空参数报错）；</li>
     *   <li>若单号或幂等键唯一约束冲突将抛出 {@code DataAccessException} 触发事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）→ {@code VisitorAppointmentService#create(Map, String)} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <insert id="insert" useGeneratedKeys="true" keyProperty="appointment_id">}。</li>
     *   <li>下游交互：插入数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：通过 {@code row.get("appointment_id")} 回传自增主键，用于随后调用 {@link #audit}、{@link #notifyVisitor}、更新幂等表及 {@link #owned} 回查最新详情视图。</li>
     * </ul></p>
     *
     * @param row 可变参数 {@code Map}，包含 {@code appointment_no}、{@code identity}、{@code proof_hash}、{@code openid}、{@code status}、{@code parentName}、{@code parentPhone}、{@code studentName}、{@code studentGrade}、{@code campusId}、{@code campus_name}、{@code visitDate}、{@code timeSlot}、{@code check_in_code}、{@code key}、{@code actor}、{@code payload_hash}、{@code remark}、{@code invitation_id}、{@code inviter_user_id}；执行后回填 {@code appointment_id}
     */
    void insert(Map<String,Object> row);

    /**
     * 查询当前微信外部身份名下的本人访校预约简要列表（最多 100 条）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 从 {@code doupi_recruit_appointment} 筛选 {@code visitor_identity_id = #{identity}} 的记录，
     * 仅投影列表展示所需字段（{@code appointment_id}、{@code appointment_no}、{@code status}、{@code campus_name}、{@code visit_date}、{@code time_slot}、{@code version}），
     * 按 {@code appointment_id DESC LIMIT 100} 倒序返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：SQL 按 {@code visitor_identity_id = #{identity}} 严格行级隔离；{@code identity} 由服务层从当前微信登录会话提取。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>该访客暂无预约时返回空列表 {@code []}；最多截取最近 100 条记录。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#mine()}（{@code GET /api/v1/visitor/appointments}）→ {@code VisitorAppointmentService#mine()} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <select id="mine" resultType="map">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回列表经 {@code VisitorAppointmentService#view(Map)} 转为前端驼峰字段集合，包装为 {@code items} 返回给“我的预约”页面。</li>
     * </ul></p>
     *
     * @param identity 当前登录微信外部身份主键 {@code identity_id}
     * @return 本人预约摘要 {@code Map} 列表（最多 100 条，按主键倒序）
     */
    List<Map<String,Object>> mine(@Param("identity") long identity);

    /**
     * 按预约主键与微信外部身份双条件查询（并按需锁定）本人单条预约详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 通过 {@code WHERE a.appointment_id = #{id} AND a.visitor_identity_id = #{identity}} 强制校验行归属，
     * 左联 {@code sys_user u} 获取指定接待教师昵称（{@code assigned_teacher_name}），格式化核销时间 {@code verified_at} 为 UTC ISO-8601 字符串，
     * 当 {@code lock == true} 时追加 {@code FOR UPDATE} 锁定该记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；当 {@code lock = true} 时，必须位于 {@code VisitorAppointmentService#create}/{@code cancel} 的 {@code @Transactional} 事务内以持有行锁。</li>
     *   <li>权限校验：SQL 强绑定 {@code a.visitor_identity_id = #{identity}}，彻底封堵按自增 ID 越权查看他人预约的漏洞。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>预约不存在或归属他人时均统一返回 {@code null}，上层 {@code required(...)} 统一抛出 HTTP 404（不向攻击者泄露记录是否存在）；</li>
     *   <li>注意：在幂等指令框架 {@code VisitorAppointmentService#command} 中，即使命中重放也调用 {@code owned(..., true)} 刷新当前库状态，防止取消后重放创建接口意外复活已失效的核销码。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniPublicController#detail(long)}（{@code GET /api/v1/visitor/appointments/{id}}）→ {@code VisitorAppointmentService#detail(long)}（{@code lock=false}）→ 本方法；</li>
     *       <li>{@code MiniPublicController#cancel}（{@code POST /api/v1/public/appointments/{id}/cancel}）→ {@code VisitorAppointmentService#cancel}（{@code lock=true}）→ 本方法；</li>
     *       <li>{@code MiniPublicController#create}/{@code cancel} → {@code VisitorAppointmentService#command}（{@code lock=true}）→ 本方法；</li>
     *       <li>单元测试 {@code VisitorAppointmentServiceTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <select id="owned">} 与 {@code <sql id="columns">}。</li>
     *   <li>下游交互：查询（或加行锁查询）数据库表 {@code doupi_recruit_appointment}，左联 {@code sys_user}。</li>
     *   <li>返回流向：返回包含 {@code public_access_token_hash}、{@code check_in_code}、脱敏源手机号等的完整 {@code Map}，供上层核验查单凭证后由 {@code view(Map)} 脱敏输出。</li>
     * </ul></p>
     *
     * @param id       预约主键 {@code appointment_id}
     * @param identity 当前登录微信外部身份主键 {@code identity_id}
     * @param lock     是否附加 {@code FOR UPDATE} 排他行锁（{@code true} 用于写事务锁定/刷新最新状态，{@code false} 用于普通详情只读）
     * @return 本人预约详情 {@code Map}；记录不存在或非本人所有时返回 {@code null}
     */
    // 双重条件 (appointment_id + visitor_identity_id) 保证任何调用方都无法绕过身份归属隔离
    Map<String,Object> owned(@Param("id") long id,@Param("identity") long identity,@Param("lock") boolean lock);

    /**
     * 按预约单号与微信外部身份双条件查询本人预约详情（用于凭证查单）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 复用 {@code columns} 字段片段并左联 {@code sys_user} 获取接待教师姓名，按 {@code a.appointment_no = #{no} AND a.visitor_identity_id = #{identity}} 检索单条记录。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：SQL 绑定 {@code a.visitor_identity_id = #{identity}}，上层随后还会对返回的 {@code public_access_token_hash} 执行恒定时间（{@code MessageDigest.isEqual}）密钥摘要比对。</li>
     *   <li>参数校验：Mapper 层无注解；上层校验 {@code appointmentNo} 长度 1~32 及 {@code querySecret} 格式。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>单号不存在或不属于当前微信身份时返回 {@code null}，上层统一抛出 HTTP 404 {@code ServiceException("预约不存在或凭证无效")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#query(Map)}（{@code POST /api/v1/public/appointments/query}）→ {@code VisitorAppointmentService#query(Map)} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <select id="byNumber">} 与 {@code <sql id="columns">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_appointment}，左联 {@code sys_user}。</li>
     *   <li>返回流向：返回单条预约记录 {@code Map}，经 {@code verifyProof} 校验通过后由 {@code view(Map)} 脱敏输出给查单页。</li>
     * </ul></p>
     *
     * @param no       预约单号（{@code appointment_no}，如 {@code A...}）
     * @param identity 当前登录微信外部身份主键 {@code identity_id}
     * @return 匹配的本人预约详情 {@code Map}；未命中时返回 {@code null}
     */
    Map<String,Object> byNumber(@Param("no") String no,@Param("identity") long identity);

    /**
     * 访客以乐观锁 CAS 方式取消本人预约并清空到校核销码
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行条件更新 {@code UPDATE doupi_recruit_appointment SET status='CANCELLED', check_in_code=NULL, audit_remark=#{reason}, version=version+1, update_time=UTC_TIMESTAMP(3) WHERE appointment_id=#{id} AND visitor_identity_id=#{identity} AND version=#{version} AND status IN ('PENDING','APPROVED')}，
     * 仅当预约属于本人、版本号匹配且当前处于待确认或已确认状态时才允许取消，并同步清除 {@code check_in_code} 释放到校凭证。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code VisitorAppointmentService#cancel} 的 {@code @Transactional} 事务内与审计、通知及幂等完成同步提交。</li>
     *   <li>权限校验：SQL 强校验 {@code visitor_identity_id = #{identity}}，上层已通过 {@code verifyProof} 验证 {@code querySecret}。</li>
     *   <li>参数校验：Mapper 层无注解；上层校验 {@code reason}（1~500 字符）与非负 {@code expectedVersion}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若已被他人/后台核销或版本已递增，SQL 返回影响行数 {@code 0}；上层判定 {@code != 1} 时抛出 HTTP 409 {@code ServiceException("预约已变更，请刷新后重试")} 并回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#cancel}（{@code POST /api/v1/public/appointments/{id}/cancel}）→ {@code VisitorAppointmentService#cancel(long, Map, String)} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <update id="cancel">}。</li>
     *   <li>下游交互：条件更新数据库表 {@code doupi_recruit_appointment}。</li>
     *   <li>返回流向：返回受影响行数（期望 {@code 1}）；成功后继续记录 {@link #audit} 与 {@link #notifyVisitor}，并释放该时段的预约名额占用。</li>
     * </ul></p>
     *
     * @param id       待取消预约主键 {@code appointment_id}
     * @param identity 当前登录微信外部身份主键 {@code identity_id}
     * @param version  前端传入的期望乐观锁版本号 {@code expectedVersion}
     * @param reason   访客填写的取消原因（1~500 字符，写入 {@code audit_remark}）
     * @return 受影响行数（{@code 1} 表示取消成功，{@code 0} 表示归属不符、版本过期或状态已不可取消）
     */
    // 取消预约时同步置空 check_in_code 并递增 version，保证原到校二维码/核销码即刻作废
    int cancel(@Param("id") long id,@Param("identity") long identity,@Param("version") long version,@Param("reason") String reason);

    /**
     * 写入访客自主发起的预约操作审计日志（创建/取消）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 向 {@code recruit_appointment_action} 插入审计流水，记录目标预约 {@code appointment_id}、操作人外部身份 {@code actor_identity_id}、
     * 动作码 {@code action_code}（如 {@code CREATE}/{@code CANCEL}）、前置状态 {@code previous_status}（创建时可为 {@code null}，显式指定 {@code jdbcType=VARCHAR}）、
     * 变更后状态 {@code next_status}、操作说明 {@code remark} 及 {@code UTC_TIMESTAMP(3)}。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code VisitorAppointmentService#create}/{@code cancel} 的 {@code @Transactional} 事务内与主表写入同进退。</li>
     *   <li>权限校验：Mapper 层无注解；{@code identity} 为服务端已验证的当前微信外部身份主键。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code before} 为 {@code null}（新建预约场景）时，XML 通过 {@code #{before,jdbcType=VARCHAR}} 避免 JDBC {@code OTHER} 类型报错；</li>
     *   <li>写库异常抛出 {@code DataAccessException} 触发外层事务整体回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#create} / {@code #cancel} → {@code VisitorAppointmentService#create} / {@code #cancel} → 本方法（及 {@code VisitorAppointmentServiceTest}）。</li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <insert id="audit">}。</li>
     *   <li>下游交互：插入数据库表 {@code recruit_appointment_action}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id       预约主键 {@code appointment_id}
     * @param identity 操作访客外部身份主键 {@code actor_identity_id}
     * @param action   动作代码（如 {@code "CREATE"}、{@code "CANCEL"}）
     * @param before   变更前预约状态（新建预约时传 {@code null}，取消时传 {@code "PENDING"} 或 {@code "APPROVED"}）
     * @param after    变更后预约状态（如 {@code "PENDING"}、{@code "APPROVED"}、{@code "CANCELLED"}）
     * @param reason   审计备注说明（如 {@code "本人提交访校预约"} 或取消原因）
     */
    void audit(@Param("id") long id,@Param("identity") long identity,@Param("action") String action,@Param("before") String before,@Param("after") String after,@Param("reason") String reason);

    /**
     * 向指定微信外部身份写入一条访校预约站内通知记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 向 {@code recruit_notification} 插入包含关联预约 {@code appointment_id}、接收者外部身份 {@code recipient_identity_id}、
     * 通知标题 {@code title}、正文 {@code content} 及 {@code UTC_TIMESTAMP(3)} 的通知消息。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；随外层业务写事务（访客新建/取消，或员工确认/取消/核销预约）在同一事务内原子提交。</li>
     *   <li>权限校验：Mapper 层无注解；仅在业务主体操作成功且合法时由服务端触发写入。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>在 {@code RecruitLegacyWriteService#write} 中，仅当预约记录存在 {@code visitor_identity_id}（即新版微信访客创建）且状态发生实质变更时才调用本方法，兼容无 {@code visitor_identity_id} 的历史旧数据；</li>
     *   <li>数据库写入失败抛出 {@code DataAccessException} 触发事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniPublicController#create} / {@code #cancel} → {@code VisitorAppointmentService#create} / {@code #cancel} → 本方法；</li>
     *       <li>{@code DoupiRecruitAppointmentController#edit}（{@code PUT /recruit/appointment}）/{@code #verify}（{@code POST /recruit/appointment/verify}）与网关处理器 {@code AppointmentDetailHandler}/{@code TeacherVerifyHandler} → {@code DoupiRecruitAppointmentServiceImpl} → {@code RecruitLegacyWriteService#write} → 本方法；</li>
     *       <li>单元测试：{@code VisitorAppointmentServiceTest}、{@code RecruitLegacyWriteServiceTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code VisitorAppointmentMapper.xml} 中 {@code <insert id="notifyVisitor">}。</li>
     *   <li>下游交互：插入数据库表 {@code recruit_notification}。</li>
     *   <li>返回流向：无返回值（{@code void}）。</li>
     * </ul></p>
     *
     * @param id       关联的预约主键 {@code appointment_id}
     * @param identity 接收通知的访客微信外部身份主键 {@code recipient_identity_id}
     * @param title    通知标题（如 {@code "预约已登记"}、{@code "预约已取消"}、{@code "预约状态更新"}）
     * @param content  通知详情内容文案
     */
    void notifyVisitor(@Param("id") long id,@Param("identity") long identity,@Param("title") String title,@Param("content") String content);
}
