package com.doupi.recruit.mapper;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/**
 * 招生老师专属预约邀请码（二维码密钥）Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Mapper}（MyBatis 数据访问层接口，对应 XML 映射文件 {@code mapper/recruit/RecruitInvitationMapper.xml}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 负责招生员工专属访校邀请码（{@code recruit_invitation}）的全生命周期持久化与权限校验查询，包括：
 * <ul>
 *   <li>访客提交预约时对招生邀请码的实时有效性、员工在职状态、菜单权限及校区部门数据范围的强一致联表核验（{@code FOR SHARE}）；</li>
 *   <li>员工查询自己当前正在生效的邀请码；</li>
 *   <li>员工轮换邀请码时的所属权行锁回查（{@code FOR UPDATE}）、旧有效码作废及新 30 天有效期邀请码落库。</li>
 * </ul></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>MyBatis 3（{@link Param} 参数绑定、{@code useGeneratedKeys} 主键回填与 {@code RecruitInvitationMapper.xml} 映射）；</li>
 *   <li>MySQL 8.4（表 {@code recruit_invitation} 及权限联查表 {@code sys_user}、{@code sys_user_role}、{@code sys_role}、{@code sys_role_menu}、{@code sys_menu}、{@code recruit_campus_scope}、{@code sys_dept}、{@code sys_role_dept}，使用 {@code FOR SHARE} / {@code FOR UPDATE} 锁与 {@code UTC_TIMESTAMP(3)}）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 支撑“扫码归属招生老师”的访校预约链路，确保只有仍在职且仍持有对应校区 {@code recruit:appointment:invite} 授权的员工所签发的未过期邀请码才能用于创建预约，防止离职或降权员工历史二维码被滥用。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code RecruitInvitationService}（{@code current()}、{@code rotate(String, String)}）← {@code MiniPublicController}（{@code GET /api/v1/staff/appointment-invitation}、{@code POST /api/v1/staff/appointment-invitation}）；</li>
 *       <li>{@code VisitorAppointmentService#create(Map, String)} ← {@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）；</li>
 *       <li>单元测试：{@code VisitorAppointmentServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>{@code RecruitInvitationMapper.xml} 中的同名 SQL 语句及 {@code <sql id="fields">} 片段，读写 {@code recruit_invitation} 并关联查询 {@code sys_user}、{@code sys_user_role}、{@code sys_role}、{@code sys_role_menu}、{@code sys_menu}、{@code recruit_campus_scope}、{@code sys_dept}、{@code sys_role_dept}。</li>
 * </ul></p>
 */
public interface RecruitInvitationMapper {
    /**
     * 核验并共享锁定指定校区下正在生效且签发人仍具备授权的邀请码
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>关联 {@code recruit_invitation i} 与 {@code sys_user u}，要求员工账号在职未删除（{@code u.status='0' AND u.del_flag='0'}）；</li>
     *   <li>通过 {@code i.invite_key = #{key} AND BINARY i.invite_key = BINARY #{key}} 实现既走索引又严格区分大小写的精确密钥匹配；</li>
     *   <li>限定目标校区 {@code i.campus_id = #{campus}}、邀请状态 {@code i.status = 'ACTIVE'} 且未过期（{@code i.expires_at > UTC_TIMESTAMP(3)}）；</li>
     *   <li>实时校验签发人权限：超管（{@code u.user_id = 1}）直接放行，否则要求员工拥有启用状态的角色及启用状态的 {@code recruit:appointment:invite} 菜单权限，且该角色的数据范围（{@code data_scope} 为 {@code '1'} 全部、{@code '2'} 自定义部门、{@code '3'} 本部门、{@code '4'} 本部门及子孙部门）覆盖目标校区在 {@code recruit_campus_scope} 中绑定的有效部门；</li>
     *   <li>附加 {@code FOR SHARE} 共享锁，防止校验通过后、预约写入提交前该邀请记录被并发作废或篡改。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；调用方 {@code VisitorAppointmentService#create} 标注了 {@code @Transactional}，确保 {@code FOR SHARE} 锁持续至整个预约创建事务结束。</li>
     *   <li>权限校验：Mapper 层无注解，但 SQL 本身承担了签发员工实时授权与校区数据范围兜底核验职责。</li>
     *   <li>参数校验：Mapper 层无注解；上层 {@code VisitorAppointmentService#create} 先校验 {@code inviteKey} 匹配 32 位小写十六进制 {@code [a-f0-9]{32}} 且 {@code campusId} 非空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>密钥不存在、大小写不符、非目标校区、已轮换作废（{@code REVOKED}）、已过期、签发员工已停用/降权时均返回 {@code null}；</li>
     *   <li>上层收到 {@code null} 或空 Map 后抛出 HTTP 422 {@code ServiceException("招生二维码无效、已过期或不适用于该校区，请联系老师重新获取")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）→ {@code VisitorAppointmentService#create(Map, String)} → 本方法（及 {@code VisitorAppointmentServiceTest} 模拟调用）。</li>
     *   <li>内部依赖：关联 {@code RecruitInvitationMapper.xml} 中 {@code <select id="active" resultType="map">}。</li>
     *   <li>下游交互：加共享锁读取 {@code recruit_invitation}，联表只读校验 {@code sys_user}、{@code sys_user_role}、{@code sys_role}、{@code sys_role_menu}、{@code sys_menu}、{@code recruit_campus_scope}、{@code sys_dept}、{@code sys_role_dept}。</li>
     *   <li>返回流向：返回包含 {@code invitation_id}、{@code staff_user_id}、{@code campus_id} 的 {@code Map}，供 {@code VisitorAppointmentService#create} 写入预约归属字段 {@code invitation_id} 与 {@code inviter_user_id}。</li>
     * </ul></p>
     *
     * @param key    32 位邀请密钥字符串（{@code invite_key}）
     * @param campus 访客当前选择的校区编码（{@code campus_id}）
     * @return 校验通过的邀请码核心字段 {@code Map}（含 {@code invitation_id}、{@code staff_user_id}、{@code campus_id}）；无效、过期或权限不足时返回 {@code null}
     */
    // SQL 中同时使用普通等值与 BINARY 对比，兼顾索引命中与大小写敏感校验，并加 FOR SHARE 防止事务内并发失效
    Map<String,Object> active(@Param("key") String key,@Param("campus") String campus);

    /**
     * 查询指定招生员工当前最新生效的邀请码记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 从 {@code recruit_invitation} 查询 {@code staff_user_id = #{user}}、{@code status = 'ACTIVE'} 且 {@code expires_at > UTC_TIMESTAMP(3)} 的记录，
     * 按 {@code invitation_id DESC LIMIT 1} 返回最新一条，并将 {@code expires_at} 格式化为 UTC ISO-8601 字符串（{@code %Y-%m-%dT%H:%i:%sZ}）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解；上层 {@code RecruitInvitationService#current()} 已通过 {@code staff("recruit:appointment:invite")} 验证当前员工登录态与菜单权限。</li>
     *   <li>参数校验：Mapper 层无注解；{@code user} 由服务端会话 {@code actor.getUserId()} 提取，严禁前端传入。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>员工尚未生成过邀请码、原邀请码已被作废或已超过 30 天有效期时返回 {@code null}，上层转换为空 Map {@code {}}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#invitation()}（{@code GET /api/v1/staff/appointment-invitation}）→ {@code RecruitInvitationService#current()} → 本方法。</li>
     *   <li>内部依赖：关联 {@code RecruitInvitationMapper.xml} 中 {@code <select id="current">} 与 {@code <sql id="fields">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code recruit_invitation}。</li>
     *   <li>返回流向：返回行 {@code Map} 由 {@code RecruitInvitationService#view(Map)} 映射为驼峰视图（{@code invitationId}、{@code campusId}、{@code inviteKey}、{@code status}、{@code expiresAt}）返回给前端。</li>
     * </ul></p>
     *
     * @param user 服务端会话解析出的当前员工 {@code user_id}
     * @return 当前有效的邀请码字段 {@code Map}；无有效记录时返回 {@code null}
     */
    Map<String,Object> current(@Param("user") long user);

    /**
     * 按主键与归属员工 ID 悲观锁定并读取单条邀请码记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 使用 {@code WHERE invitation_id = #{id} AND staff_user_id = #{user} FOR UPDATE} 锁定并读取邀请码详情，
     * 既强制校验记录归属当前操作员工，又保证刚插入或幂等重放回查时读取到一致的提交/锁定快照。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；由上层 {@code RecruitInvitationService#rotate} 的 {@code @Transactional} 承载 {@code FOR UPDATE} 行锁生命周期。</li>
     *   <li>权限校验：SQL 强制绑定 {@code staff_user_id = #{user}} 防止跨员工读取。</li>
     *   <li>参数校验：Mapper 层无注解；{@code id} 来自新建自增主键或已校验的 {@code channel_idempotency} 幂等结果 JSON。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若记录不存在或不属于该 {@code user} 则返回 {@code null}，上层 {@code view(Map)} 兜底返回空 Map {@code {}}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#invitation(Map, String)}（{@code POST /api/v1/staff/appointment-invitation}）→ {@code RecruitInvitationService#rotate(String, String)} → 本方法。</li>
     *   <li>内部依赖：关联 {@code RecruitInvitationMapper.xml} 中 {@code <select id="owned">} 与 {@code <sql id="fields">}。</li>
     *   <li>下游交互：加行级排他锁读取数据库表 {@code recruit_invitation}。</li>
     *   <li>返回流向：在首次轮换和幂等重放两种分支下均返回 {@code Map} 给 {@code RecruitInvitationService#view(Map)} 组装最新响应视图。</li>
     * </ul></p>
     *
     * @param id   邀请码主键 {@code invitation_id}
     * @param user 归属员工 {@code user_id}
     * @return 锁定读取的邀请码字段 {@code Map}；不匹配时返回 {@code null}
     */
    Map<String,Object> owned(@Param("id") long id,@Param("user") long user);

    /**
     * 作废指定员工名下所有处于 {@code ACTIVE} 状态的旧邀请码
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 执行 {@code UPDATE recruit_invitation SET status='REVOKED' WHERE staff_user_id=#{user} AND status='ACTIVE'}，
     * 在签发新邀请码前将旧有效码批量置为 {@code REVOKED}，确保同一员工同时最多只有一条最新有效邀请码。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；与后续 {@link #insert(Map)} 同处于 {@code RecruitInvitationService#rotate} 的 {@code @Transactional} 事务内，保证作废旧码与签发新码原子提交或一起回滚。</li>
     *   <li>权限校验：Mapper 层无注解；仅作用于上层已鉴权员工的 {@code user_id}。</li>
     *   <li>参数校验：Mapper 层无注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>若员工名下原本无 {@code ACTIVE} 邀请码，SQL 影响 0 行并正常返回，不会抛出异常。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#invitation(Map, String)}（{@code POST /api/v1/staff/appointment-invitation}）→ {@code RecruitInvitationService#rotate(String, String)} → 本方法。</li>
     *   <li>内部依赖：关联 {@code RecruitInvitationMapper.xml} 中 {@code <update id="revoke">}。</li>
     *   <li>下游交互：更新数据库表 {@code recruit_invitation} 的 {@code status} 字段。</li>
     *   <li>返回流向：无返回值（{@code void}）；随后同一事务继续调用 {@link #insert(Map)} 写入新邀请码。</li>
     * </ul></p>
     *
     * @param user 需要作废旧邀请码的员工 {@code user_id}
     */
    void revoke(@Param("user") long user);

    /**
     * 插入一条新的招生员工邀请码记录并回填自增主键
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 向 {@code recruit_invitation} 插入新记录，状态固定为 {@code 'ACTIVE'}，创建时间取 {@code UTC_TIMESTAMP(3)}，
     * 过期时间固定为 {@code UTC_TIMESTAMP(3) + INTERVAL 30 DAY}（30 天有效期），并利用 MyBatis {@code useGeneratedKeys="true"} 将生成的 {@code invitation_id} 回填至入参 {@code row} Map 中。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Mapper 层无注解；运行于 {@code RecruitInvitationService#rotate} 的 {@code @Transactional} 事务中。</li>
     *   <li>权限校验：Mapper 层无注解；上层已完成 {@code recruit:appointment:invite} 菜单权限、目标校区发布状态及部门数据范围校验，并锁定了活跃员工账号。</li>
     *   <li>参数校验：Mapper 层无注解；上层保证 {@code campus} 符合 {@code [A-Za-z0-9_-]{1,32}}，{@code key} 为去掉短横线的 32 位 UUID 小写字符串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code row} 必须为可变 {@code Map}（上层显式使用 {@code new HashMap<>(...)}），否则 MyBatis 回填 {@code invitation_id} 时会抛出 {@code UnsupportedOperationException}；</li>
     *   <li>若唯一键冲突或数据库约束失败将抛出 {@code DataAccessException} 触发事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code MiniPublicController#invitation(Map, String)}（{@code POST /api/v1/staff/appointment-invitation}）→ {@code RecruitInvitationService#rotate(String, String)} → 本方法。</li>
     *   <li>内部依赖：关联 {@code RecruitInvitationMapper.xml} 中 {@code <insert id="insert" useGeneratedKeys="true" keyProperty="invitation_id">}。</li>
     *   <li>下游交互：插入数据库表 {@code recruit_invitation}。</li>
     *   <li>返回流向：通过入参 {@code row.get("invitation_id")} 回传自增主键，供后续写入 {@code channel_idempotency} 幂等收据及调用 {@link #owned(long, long)} 查回展示视图。</li>
     * </ul></p>
     *
     * @param row 可变参数 {@code Map}，须包含键 {@code user}（Long 员工 ID）、{@code campus}（String 校区 ID）、{@code key}（String 32 位密钥）；执行后自动写入键 {@code invitation_id}
     */
    // 必须传入可变 Map，以便 MyBatis useGeneratedKeys 回填生成的 invitation_id
    void insert(Map<String,Object> row);
}
