package com.doupi.recruit.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.VisitorAppointmentMapper;
import com.doupi.recruit.mapper.RecruitInvitationMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * {@link VisitorAppointmentService} 核心安全与并发预约行为单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code 单元测试}（针对 {@code Service} 层 {@link VisitorAppointmentService} 的纯 Mockito 隔离单测）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 在脱离数据库与 Spring 容器的纯内存环境中，通过 Mock 会话、Mapper 与公开规则服务，重点回归验证微信小程序访客实名预约的六条关键安全与并发底线：
 * <ol>
 *   <li><b>匿名访问阻断（{@link #missingIdentityCannotReadOrCreate()}）：</b>未持有有效微信外部身份时，拒绝查询本人预约及创建预约并立即中断下游访问；</li>
 *   <li><b>横向越权防护（{@link #wrongOwnerGetsSameNotFound()}）：</b>查询非本人名下预约时统一返回 404，避免暴露他人记录是否存在；</li>
 *   <li><b>时段满额原子拦截（{@link #fullSlotDoesNotInsertBusinessFacts()}）：</b>在时段名额已满时返回 409 冲突，并确保绝不写入预约主表或审计流水；</li>
 *   <li><b>幂等重放与凭证状态实时同步（{@link #replayDoesNotInsertAndRefreshesRevokedCredential()}）：</b>重复提交相同 {@code Idempotency-Key} 时不重复插库，且对已取消预约不再返回旧的 {@code checkInCode}；</li>
 *   <li><b>同键异载防篡改（{@link #changedPayloadConflictsBeforeBusinessWork()}）：</b>相同幂等键携带不同请求体时在进入业务查库前即返回 409 冲突；</li>
 *   <li><b>招生邀请码强制归因（{@link #missingOrRevokedInvitationCannotReserve()}）：</b>缺失或无效/已撤销的招生老师 {@code inviteKey} 均返回 422 拒绝预约，不触碰校区锁或预约表。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5（{@link Test}、{@link org.junit.jupiter.api.Assertions}）：测试生命周期驱动与状态码/返回值断言；</li>
 *   <li>Mockito（{@link org.mockito.Mockito}）：模拟 {@link MiniSessionService}、{@link VisitorAppointmentMapper}、{@link MiniIdentityMapper}、{@link MiniPublicService} 与 {@link RecruitInvitationMapper} 并验证零交互/零写入；</li>
 *   <li>JDK {@link LocalDate}、{@link ZoneId}（{@code Asia/Shanghai}）、{@link Map}/{@link HashMap}/{@link List} 与 {@link ServiceException}。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为招生访校预约服务端核心不变量（Identity Isolation、Idempotency、Quota Concurrency、Invitation Attribution）的快速回归防线，在每次修改 {@link VisitorAppointmentService} 逻辑或本地 Maven 构建时执行。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器（无生产代码直接引用本测试类）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>被测目标：{@link VisitorAppointmentService}（{@code mine()}、{@code detail(long)}、{@code create(Map, String)}、{@code hash(Map)}）；</li>
 *       <li>Mock 协作者：{@link MiniSessionService}、{@link VisitorAppointmentMapper}、{@link MiniIdentityMapper}、{@link MiniPublicService}、{@link RecruitInvitationMapper}；</li>
 *       <li>内部规则模型：{@link AppointmentRules#parse(String, String)}。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
class VisitorAppointmentServiceTest {
    /** Mock 微信与后台实时会话服务，用于模拟未登录或已绑定 {@code VISITOR} 外部身份 */
    private final MiniSessionService sessions=mock(MiniSessionService.class);
    /** Mock 访客预约持久层 Mapper，用于验证本人归属查询、校区锁、时段余量及零意外写库 */
    private final VisitorAppointmentMapper mapper=mock(VisitorAppointmentMapper.class);
    /** Mock 通道幂等命令 Mapper，用于模拟 {@code channel_idempotency} 账本加锁与重放快照 */
    private final MiniIdentityMapper commands=mock(MiniIdentityMapper.class);
    /** Mock 小程序公开配置服务，用于提供可控的预约开放天数与时段配额规则 */
    private final MiniPublicService publicSite=mock(MiniPublicService.class);
    /** Mock 招生邀请码 Mapper，用于模拟招生二维码有效性与失效拦截 */
    private final RecruitInvitationMapper invitations=mock(RecruitInvitationMapper.class);
    /** 被测 {@link VisitorAppointmentService} 实例（通过构造器注入全部 Mock 协作者） */
    private final VisitorAppointmentService service=new VisitorAppointmentService(sessions,mapper,commands,publicSite,invitations);
    /**
     * 桩化当前测试线程的微信访客已登录会话状态。
     *
     * <p><b>核心业务逻辑步骤：</b>配置 {@link MiniSessionService#externalIdentity()} 返回固定主键为 {@code 7L}、类型 {@code "VISITOR"} 的外部身份记录。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及事务；无权限与参数校验注解（测试辅助夹具方法）。</p>
     * <p><b>边界与异常处理：</b>不抛出异常；未调用本方法时 Mockito 默认返回 {@code null}，正好用于测试未登录场景。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类除 {@link #missingIdentityCannotReadOrCreate()} 外的各 {@code @Test} 测试方法。</li>
     *   <li>内部依赖：Mockito {@code when(...).thenReturn(...)}。</li>
     *   <li>下游交互：打桩 {@link MiniSessionService#externalIdentity()}（真实场景对应查询 {@code sys_external_identity} 等表）。</li>
     *   <li>返回流向：无返回值；后续被测方法通过 {@code actor()} 读取到 {@code identityId=7L}。</li>
     * </ul></p>
     */
    private void signedIn() { when(sessions.externalIdentity()).thenReturn(new MiniIdentityMapper.Identity(7L,null,"VISITOR",null,"app","subject",null)); }
    /**
     * 构造一份全部字段均合法的标准访校预约请求载荷。
     *
     * <p><b>核心业务逻辑步骤：</b>生成包含家长姓名/手机、学生姓名/年级、测试校区、东八区明日预约日期、上午时段、43 位查询密钥与 32 位十六进制邀请密钥的不可变 {@link Map}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及事务；无权限与参数校验注解（测试夹具构造方法）。</p>
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>日期严格使用 {@code Asia/Shanghai} 时区加 1 天，避免在 UTC 跨零点跑单测时触发“日期不在开放预约范围”误报；</li>
     *   <li>{@code querySecret} 长度设为 43 位、{@code inviteKey} 设为 32 位小写字母，精确满足服务端最小长度与字符集正则门槛。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本类各创建预约相关 {@code @Test} 方法（既作为入参也用于计算 {@link VisitorAppointmentService#hash(Map)}）。</li>
     *   <li>内部依赖：{@link LocalDate#now(ZoneId)}。</li>
     *   <li>下游交互：无外部或数据库交互。</li>
     *   <li>返回流向：返回不可变请求 {@link Map} 供 {@link VisitorAppointmentService#create(Map, String)} 及幂等哈希桩使用。</li>
     * </ul></p>
     *
     * @return 字段完整且格式合规的预约请求参数 {@link Map}
     */
    private Map<String,Object> body() {
        // 按东八区业务日历取明天，确保无论本机/CI 在何种时区或凌晨时段执行都在合法开放窗口内
        // querySecret 取最小合规长度 43（对应 256-bit Base64URL 熵要求），inviteKey 取 32 位十六进制字符
        return Map.of("parentName","测试家长","parentPhone","13800000000","studentName","测试学生","studentGrade","高一",
                "campusId","test","visitDate",LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(1).toString(),
                "timeSlot","上午","querySecret","a".repeat(43),"inviteKey","b".repeat(32));
    }
    /**
     * 验证缺失微信外部身份时禁止读取本人列表或提交创建预约。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>不调用 {@link #signedIn()}，使 {@link MiniSessionService#externalIdentity()} 返回 {@code null}；</li>
     *   <li>分别调用 {@link VisitorAppointmentService#mine()} 与 {@link VisitorAppointmentService#create(Map, String)}，断言均抛出 {@link ServiceException} 且读接口状态码为 {@code 401}；</li>
     *   <li>通过 {@code verifyNoInteractions(mapper, commands)} 确认未向持久层或幂等账本发起任何操作。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及真实数据库事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>验证匿名或失效会话在 {@code actor()} 守卫处快速失败，杜绝匿名入库或占位幂等记录。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link #body()}、{@link org.junit.jupiter.api.Assertions#assertThrows}、{@link org.mockito.Mockito#verifyNoInteractions}。</li>
     *   <li>下游交互：触发 {@link VisitorAppointmentService#mine()}、{@link VisitorAppointmentService#create(Map, String)} → {@link MiniSessionService#externalIdentity()}（验证 {@link VisitorAppointmentMapper} 与 {@link MiniIdentityMapper} 零交互）。</li>
     *   <li>返回流向：无返回值；断言通过即表示未登录拦截契约有效。</li>
     * </ul></p>
     */
    @Test void missingIdentityCannotReadOrCreate() {
        assertEquals(401,assertThrows(ServiceException.class,()->service.mine()).getCode());
        assertThrows(ServiceException.class,()->service.create(body(),"test-key-0001"));
        // 身份守卫必须在写命令幂等占坑与任何 SQL 查询之前失败，防止匿名请求污染 channel_idempotency 表
        verifyNoInteractions(mapper,commands);
    }
    /**
     * 验证查询非本人名下的预约记录时返回与“不存在”完全一致的 404 状态码。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>桩化当前微信访客身份 {@code identityId = 7L}；</li>
     *   <li>桩化 {@link VisitorAppointmentMapper#owned(long, long, boolean)} 对 {@code (1L, 7L, false)} 返回 {@code null}（模拟主键存在但归属他人或不存在）；</li>
     *   <li>调用 {@link VisitorAppointmentService#detail(long)} 并断言抛出 HTTP {@code 404} {@link ServiceException}。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>通过统一 404 语义而非 403，避免攻击者通过主键枚举探测他人的预约 ID 是否存在。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link #signedIn()}。</li>
     *   <li>下游交互：触发 {@link VisitorAppointmentService#detail(long)} → {@link VisitorAppointmentMapper#owned(long, long, boolean)}（对应真实路径 {@code GET /api/v1/visitor/appointments/{id}} 查询 {@code doupi_recruit_appointment}）。</li>
     *   <li>返回流向：无返回值；通过异常状态码 {@code 404} 验证防越权枚举规则。</li>
     * </ul></p>
     */
    @Test void wrongOwnerGetsSameNotFound() {
        signedIn(); when(mapper.owned(1L,7L,false)).thenReturn(null);
        assertEquals(404,assertThrows(ServiceException.class,()->service.detail(1L)).getCode());
    }
    /**
     * 验证预约时段名额已满时抛出 409 冲突且绝对不写入业务预约与审计表。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>桩化已登录身份、有效招生邀请码（{@code invitation_id=1L, staff_user_id=2L}）、无历史结果的幂等锁记录、{@code "上午"} 最大配额为 1 的规则及已发布的 {@code "test"} 校区；</li>
     *   <li>桩化 {@link VisitorAppointmentMapper#activeIds} 返回 1 条活跃预约 {@code List.of(9L)}（达到配额上限 1）；</li>
     *   <li>调用 {@link VisitorAppointmentService#create(Map, String)}，断言抛出 HTTP {@code 409} {@link ServiceException}；</li>
     *   <li>验证 {@link VisitorAppointmentMapper#insert} 与 {@link VisitorAppointmentMapper#audit} 从未被调用。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及真实事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>模拟并发或边界满额场景，确保配额超限先被拦截，不会留下半成品预约或审计脏数据。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link #signedIn()}、{@link #body()}、{@link AppointmentRules#parse(String, String)}、{@link VisitorAppointmentService#hash(Map)}。</li>
     *   <li>下游交互：触发 {@link VisitorAppointmentService#create(Map, String)} → {@link RecruitInvitationMapper#active}、{@link MiniIdentityMapper#lockCommand}、{@link MiniPublicService#rules}、{@link VisitorAppointmentMapper#lockCampus}/{@code activeIds}（并断言未触达 {@code insert}/{@code audit}）。</li>
     *   <li>返回流向：无返回值；验证名额满额异常与零业务写入不变量。</li>
     * </ul></p>
     */
    @Test void fullSlotDoesNotInsertBusinessFacts() {
        signedIn();
        when(invitations.active("b".repeat(32),"test")).thenReturn(Map.of("invitation_id",1L,"staff_user_id",2L));
        when(commands.lockCommand(anyString(),anyString(),anyString())).thenAnswer(i->new MiniIdentityMapper.Command(1L,VisitorAppointmentService.hash(body()),null));
        when(publicSite.rules()).thenReturn(AppointmentRules.parse("{\"openDaysAhead\":14,\"needAudit\":true}","[{\"name\":\"上午\",\"maxQuota\":1}]"));
        when(mapper.lockCampus("test")).thenReturn(Map.of("campus_id","test","campus_name","测试校区"));
        // 模拟库中已有 1 条有效占位（等于 maxQuota=1），触发满额冲突分支
        when(mapper.activeIds(eq("test"),anyString(),eq("上午"))).thenReturn(List.of(9L));
        assertEquals(409,assertThrows(ServiceException.class,()->service.create(body(),"test-key-0001")).getCode());
        verify(mapper,never()).insert(anyMap()); verify(mapper,never()).audit(anyLong(),anyLong(),anyString(),any(),anyString(),anyString());
    }
    /**
     * 验证相同幂等键重放时不会重复插库，且已取消预约的旧核销码在重放响应中必须被置空屏蔽。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>桩化 {@link MiniIdentityMapper#lockCommand} 返回哈希匹配且已固化收据 {@code {"appointmentId":"9"}} 的幂等命令；</li>
     *   <li>桩化 {@link VisitorAppointmentMapper#owned(9L, 7L, true)} 返回状态为 {@code "CANCELLED"} 但库列中仍残留 {@code "stale"} 值的预约行（模拟旧数据或极端并发视图投影）；</li>
     *   <li>调用 {@link VisitorAppointmentService#create(Map, String)}，断言返回结果的 {@code replayed()} 为 {@code true} 且 {@code data().get("checkInCode")} 为 {@code null}；</li>
     *   <li>验证未触发 {@link VisitorAppointmentMapper#insert}，也未调用 {@link MiniPublicService} 与 {@link RecruitInvitationMapper}。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及真实事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>证明“幂等表只存 {@code appointmentId}、重放时实时回查当前行并按状态动态过滤 {@code checkInCode}”的设计生效，防止已取消预约的旧到校凭证因客户端重试而复活。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link #signedIn()}、{@link #body()}、{@link VisitorAppointmentService#hash(Map)}。</li>
     *   <li>下游交互：触发 {@link VisitorAppointmentService#create(Map, String)} → {@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}、{@link VisitorAppointmentMapper#owned(long, long, boolean)}（验证零 {@code insert} 且零规则/邀请码访问）。</li>
     *   <li>返回流向：将 {@link VisitorAppointmentService.Result} 断言 {@code replayed == true} 且 {@code checkInCode == null}。</li>
     * </ul></p>
     */
    @Test void replayDoesNotInsertAndRefreshesRevokedCredential() {
        signedIn();
        when(commands.lockCommand(anyString(),anyString(),anyString())).thenReturn(new MiniIdentityMapper.Command(1L,VisitorAppointmentService.hash(body()),"{\"appointmentId\":\"9\"}"));
        // 故意在 CANCELLED 行中放入残留字段 "stale"，验证 view() 仅在 APPROVED 状态才透出 checkInCode
        when(mapper.owned(9L,7L,true)).thenReturn(new HashMap<>(Map.of("appointment_id",9L,"appointment_no","A9","status","CANCELLED","version",1L,"check_in_code","stale")));
        var result=service.create(body(),"test-key-0001");
        assertTrue(result.replayed()); assertNull(result.data().get("checkInCode"));
        // 重放命中历史收据后必须直接回查视图，不再重新校验邀请码、开放规则或执行 insert
        verify(mapper,never()).insert(anyMap()); verifyNoInteractions(publicSite,invitations);
    }
    /**
     * 验证复用相同 {@code Idempotency-Key} 但篡改请求体载荷时，在任何业务查询前即抛出 409 冲突。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>桩化 {@link MiniIdentityMapper#lockCommand} 返回与当前载荷哈希不一致的历史摘要 {@code "other"}；</li>
     *   <li>调用 {@link VisitorAppointmentService#create(Map, String)}，断言抛出 HTTP {@code 409} {@link ServiceException}；</li>
     *   <li>验证未对 {@link VisitorAppointmentMapper} 与 {@link MiniPublicService} 发起任何调用。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及真实事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>防止客户端因 Bug 或恶意复用旧 {@code Idempotency-Key} 提交不同预约参数时被误判为成功重放。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link #signedIn()}、{@link #body()}。</li>
     *   <li>下游交互：触发 {@link VisitorAppointmentService#create(Map, String)} → {@link MiniIdentityMapper#upsertCommand}/{@code lockCommand}（验证预约与规则层零交互）。</li>
     *   <li>返回流向：无返回值；断言抛出状态码 {@code 409} 的冲突异常。</li>
     * </ul></p>
     */
    @Test void changedPayloadConflictsBeforeBusinessWork() {
        signedIn(); when(commands.lockCommand(anyString(),anyString(),anyString())).thenReturn(new MiniIdentityMapper.Command(1L,"other",null));
        assertEquals(409,assertThrows(ServiceException.class,()->service.create(body(),"test-key-0001")).getCode());
        verifyNoInteractions(mapper,publicSite);
    }
    /**
     * 验证缺失或已失效/撤销的招生邀请码（{@code inviteKey}）均无法创建预约。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>循环构造两种异常入参：{@code absent=false}（保留 32 位 {@code inviteKey}，但 {@link RecruitInvitationMapper#active} 未打桩返回 {@code null}，模拟已过期/撤销/跨校区无效码）与 {@code absent=true}（移除 {@code inviteKey} 字段）；</li>
     *   <li>分别为两种入参桩化哈希匹配的幂等锁记录，调用 {@link VisitorAppointmentService#create(Map, String)} 均断言抛出 HTTP {@code 422} {@link ServiceException}；</li>
     *   <li>验证全程未触碰 {@link MiniPublicService} 与 {@link VisitorAppointmentMapper}（未加校区排他锁、未写入预约）。</li>
     * </ol></p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>不涉及真实事务；无权限与参数校验注解（JUnit 5 {@code @Test} 方法）。</p>
     * <p><b>边界与异常处理：</b>同时覆盖“字段完全缺失”与“格式合法但库中已失效”两类边界，确保无法绕过招生老师二维码归因约束。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：JUnit 5 测试引擎。</li>
     *   <li>内部依赖：{@link #signedIn()}、{@link #body()}、{@link VisitorAppointmentService#hash(Map)}。</li>
     *   <li>下游交互：触发 {@link VisitorAppointmentService#create(Map, String)} → {@link MiniIdentityMapper#lockCommand}、{@link RecruitInvitationMapper#active}（验证 {@link MiniPublicService} 与 {@link VisitorAppointmentMapper} 零交互）。</li>
     *   <li>返回流向：无返回值；断言两种情形均以 {@code 422} 快速拒绝。</li>
     * </ul></p>
     */
    @Test void missingOrRevokedInvitationCannotReserve() {
        signedIn();
        // 分别覆盖“有 inviteKey 但库中失效/未命中(false)”与“请求体完全缺少 inviteKey(true)”两条失败路径
        for(boolean absent: List.of(false,true)) {
            Map<String,Object> input=new HashMap<>(body());if(absent) input.remove("inviteKey");
            when(commands.lockCommand(anyString(),anyString(),anyString())).thenReturn(new MiniIdentityMapper.Command(1L,VisitorAppointmentService.hash(input),null));
            assertEquals(422,assertThrows(ServiceException.class,()->service.create(input,"test-key-0001")).getCode());
        }
        // 邀请码前置校验失败后不得继续读取预约规则或加校区排他锁
        verifyNoInteractions(publicSite,mapper);
    }
}
