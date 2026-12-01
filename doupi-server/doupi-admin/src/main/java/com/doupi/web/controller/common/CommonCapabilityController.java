package com.doupi.web.controller.common;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.doupi.common.annotation.Anonymous;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.capability.ExcelExportMapRequest;
import com.doupi.common.core.domain.capability.FileStorageResult;
import com.doupi.common.core.domain.capability.PushMessageRequest;
import com.doupi.common.core.domain.capability.SmsResult;
import com.doupi.common.core.service.FileStorageService;
import com.doupi.common.core.service.PushNotificationService;
import com.doupi.common.core.service.SmsService;
import com.doupi.common.utils.poi.DynamicExcelUtil;

/**
 * 统一核心能力控制台控制器（短信、消息推送、文件存储上下传、动态 Excel 导入导出）
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（Web 接口入口层）</p>
 * <p><b>所属分层：</b>Controller（HTTP 接口控制层）</p>
 * <p><b>核心职责与功能定位：</b>
 * 面向早期底座能力联调与统一网关暴露而设计的聚合控制器，将平台四类通用技术能力统一挂载在 {@code /common/capability} 路径下：
 * <ol>
 *   <li><b>短信能力（{@code /sms/*}）：</b>手机验证码下发（含 Redis 缓存与 60 秒防刷）、验证码核验及访校预约通知短信；</li>
 *   <li><b>消息推送能力（{@code /push/*}）：</b>站内信入库推送、站内信+微信订阅消息全渠道推送及预约状态变更一键触达；</li>
 *   <li><b>文件存储能力（{@code /file/*}）：</b>通用文件上传、图片白名单校验上传、安全流式下载及磁盘物理删除；</li>
 *   <li><b>动态 Excel 能力（{@code /excel/*}）：</b>基于 Map 结构的无实体动态流式导出与导入解析。</li>
 * </ol>
 * </p>
 * <p><b>核心依赖组件 / 工具 / 第三方库：</b>
 * <ul>
 *   <li>{@link SmsService}（实现类 {@code com.doupi.framework.service.impl.SmsServiceImpl}）：依托 {@code RedisCache} 实现验证码缓存与流控，预留腾讯云短信通道并在无凭证时自动降级为本地调试输出；</li>
 *   <li>{@link PushNotificationService}（实现类 {@code com.doupi.framework.service.impl.PushNotificationServiceImpl}）：依托 Spring {@code JdbcTemplate} 读写招生消息与预约表；</li>
 *   <li>{@link FileStorageService}（实现类 {@code com.doupi.framework.service.impl.FileStorageServiceImpl}）：依托 {@code DoupiConfig}、{@code ServerConfig}、Apache Commons IO 读写服务器本地目录；</li>
 *   <li>{@link DynamicExcelUtil}：依托 Apache POI（{@code SXSSFWorkbook} 流式写与 {@code WorkbookFactory} 读）完成动态表格处理。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与安全访问说明：</b>
 * 本控制器为历史遗留的通用能力控制台入口。尽管类上标注了 {@link Anonymous}（原本用于被 {@code PermitAllUrlProperties} 扫描为免登录 URL），
 * 但由于该控制台缺乏业务归属鉴权与公开契约约束，{@code com.doupi.framework.config.SecurityConfig#filterChain}
 * 已在注解放行规则之前显式声明 {@code requests.requestMatchers("/common/capability/**").denyAll()}，
 * 因此当前运行时所有外部 HTTP 请求（包含已认证用户请求）均会在 Spring Security 过滤器链层被拦截拒绝，仅保留控制器代码作为能力封装参考与内部测试映射。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>HTTP 入口映射：{@code /common/capability} 下的 12 个子端点（当前仓库内各前端工程无直接调用）；</li>
 *       <li>安全过滤链前置拦截：{@code com.doupi.framework.config.SecurityConfig#filterChain} 对 {@code /common/capability/**} 执行 {@code denyAll()} 强制拒绝。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>短信域：{@link SmsService} → {@code SmsServiceImpl} → Redis（{@code sms_code:{phone}}、{@code sms_rate:{phone}}）及云短信/调试日志通道；</li>
 *       <li>推送域：{@link PushNotificationService} → {@code PushNotificationServiceImpl} → MySQL 表 {@code doupi_recruit_message}（写入站内信）与 {@code doupi_recruit_appointment}（查询预约单详情）；</li>
 *       <li>文件域：{@link FileStorageService} → {@code FileStorageServiceImpl} → 本地文件系统（根目录 {@code DoupiConfig.getProfile()}，映射前缀 {@code /profile}）；</li>
 *       <li>Excel 域：{@link DynamicExcelUtil} → Apache POI（流式写出 {@code .xlsx} 至 HTTP 响应流 / 解析上传流为 {@code List<Map<String, Object>>}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@Anonymous
@RestController
@RequestMapping("/common/capability")
public class CommonCapabilityController
{
    /**
     * 短信服务接口，封装手机验证码生成/防刷/校验及业务通知短信下发能力
     */
    @Autowired
    private SmsService smsService;

    /**
     * 统一消息推送服务接口，封装站内信持久化、微信订阅消息触发及预约状态变更联动通知能力
     */
    @Autowired
    private PushNotificationService pushNotificationService;

    /**
     * 统一文件存储服务接口，封装文件/图片安全上传、防目录遍历流式下载及物理删除能力
     */
    @Autowired
    private FileStorageService fileStorageService;

    // ==================== 1. 短信能力 ====================

    /**
     * 发送手机验证码（自动缓存至 Redis，默认 5 分钟有效，内置 60 秒防刷流控）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），仅操作 Redis 缓存；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；但实际 HTTP 访问已被 {@code SecurityConfig#filterChain} 中 {@code /common/capability/**} 的 {@code denyAll()} 规则前置拒绝；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid} 注解；{@code phone} 由 Spring MVC 强制要求非缺失，{@code expireMinutes} 默认为 {@code 5}，空值与合法性由下游 {@code SmsServiceImpl} 兜底判断。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link SmsService#sendVerificationCode(String, int)} 执行 60 秒频控检查、生成 6 位随机数字验证码、写入 Redis 缓存，并按是否配置腾讯云凭证选择真实通道或本地降级输出；</li>
     *   <li>判断返回的 {@link SmsResult#isSuccess()}：成功时构造 {@link AjaxResult#success(String)}，额外放入请求流水号 {@code requestId} 与验证码 {@code verificationCode}；</li>
     *   <li>失败（如手机号为空、命中 60 秒频控或云短信异常）时，直接封装 {@link AjaxResult#error(String)} 返回底层失败原因。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空手机号 / 频控命中：</b>不抛异常，由 {@code SmsServiceImpl} 返回 {@code success=false}（频控码 {@code "429"}），本方法转为错误响应；</li>
     *   <li><b>非正数有效期：</b>当 {@code expireMinutes <= 0} 时，下游 {@code SmsServiceImpl} 自动回退为默认 5 分钟；</li>
     *   <li><b>参数缺失 / 类型错误：</b>缺少 {@code phone} 或 {@code expireMinutes} 非整数时由 Spring MVC 抛出参数绑定异常并交由全局异常处理器处理；</li>
     *   <li><b>调试验证码透出边界：</b>在生产配置了云短信凭证时 {@code res.getVerificationCode()} 为 {@code null}，仅在无云凭证的本地调试降级模式下非空。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/sms/send-code}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link SmsService#sendVerificationCode(String, int)}、{@link SmsResult}、{@link AjaxResult}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#sendSmsCode} → {@code SmsServiceImpl#sendVerificationCode} → 读取/写入 Redis 键 {@code sms_rate:{phone}}（60秒 TTL）与 {@code sms_code:{phone}}（{@code expireMinutes} 分钟 TTL），生产凭证就绪时触发腾讯云短信通道日志/下发；</li>
     *   <li><b>返回流向：</b>返回标准 JSON {@link AjaxResult} 给调用端，携带 {@code requestId} 用于日志追踪（调试环境额外携带 {@code verificationCode}）。</li>
     * </ul>
     *
     * @param phone 接收验证码的目标手机号（必填请求参数，不可为空串）
     * @param expireMinutes 验证码有效期，单位：分钟（可选，默认 {@code 5}；传入非正数时下游按 5 分钟处理）
     * @return {@link AjaxResult} 响应对象：
     *         <ul>
     *           <li>成功：{@code {code: 200, msg: "<发送提示>", requestId: "<流水号>", verificationCode: "<调试验证码或null>"}}；</li>
     *           <li>失败：{@code {code: 500, msg: "<失败原因，如请求过于频繁/手机号不能为空>"}}。</li>
     *         </ul>
     */
    @PostMapping("/sms/send-code")
    public AjaxResult sendSmsCode(@RequestParam("phone") String phone,
            @RequestParam(value = "expireMinutes", defaultValue = "5") int expireMinutes)
    {
        SmsResult res = smsService.sendVerificationCode(phone, expireMinutes);
        if (res.isSuccess())
        {
            AjaxResult ajax = AjaxResult.success(res.getMessage());
            ajax.put("requestId", res.getRequestId());
            // 生产模式下 SmsServiceImpl 不会回填 verificationCode，仅在无云凭证的本地降级模式下带出以便联调
            ajax.put("verificationCode", res.getVerificationCode()); // 仅在开发调试环境下输出
            return ajax;
        }
        return AjaxResult.error(res.getMessage());
    }

    /**
     * 校验手机验证码（一次性消费，校验成功后立即失效）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），仅执行 Redis 读取与删除；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code phone} 与 {@code code} 均由 {@code @RequestParam} 要求必传，空串检查由下游服务完成。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link SmsService#verifyCode(String, String)} 从 Redis 提取该手机号对应的缓存验证码并与去首尾空格后的输入码比对；</li>
     *   <li>比对一致时下游立即删除对应 Redis 键防止重放攻击并返回 {@code true}；</li>
     *   <li>根据布尔结果分别包装成功或失败的 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空值或过期边界：</b>手机号/验证码为空、Redis 中已过期或比对不一致时，均安全返回 {@code false} 并转为错误响应，不抛出业务异常；</li>
     *   <li><b>并发重放边界：</b>单次核验通过后下游会立即执行 {@code redisCache.deleteObject}，极端并发下依赖后续业务幂等控制；</li>
     *   <li><b>缺失必填参数：</b>缺少 {@code phone} 或 {@code code} 时由 Spring MVC 抛出 {@code MissingServletRequestParameterException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/sms/verify-code}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link SmsService#verifyCode(String, String)}、{@link AjaxResult}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#verifySmsCode} → {@code SmsServiceImpl#verifyCode} → 读取并（命中后）删除 Redis 键 {@code sms_code:{phone}}；</li>
     *   <li><b>返回流向：</b>返回 JSON 校验结果给调用方，供调用方决定是否放行后续手机号绑定或登录流程。</li>
     * </ul>
     *
     * @param phone 待校验的手机号（必填）
     * @param code 用户提交的 6 位短信验证码（必填，下游比对时会自动 {@code trim()} 去除首尾空白）
     * @return {@link AjaxResult} 响应对象：校验通过返回 {@code {code: 200, msg: "验证码校验通过"}}；失败或过期返回 {@code {code: 500, msg: "验证码错误或已过期"}}
     */
    @PostMapping("/sms/verify-code")
    public AjaxResult verifySmsCode(@RequestParam("phone") String phone, @RequestParam("code") String code)
    {
        boolean ok = smsService.verifyCode(phone, code);
        // 统一错误文案，不向调用方区分“验证码不存在/已过期”与“验证码填错”，降低探测风险
        return ok ? AjaxResult.success("验证码校验通过") : AjaxResult.error("验证码错误或已过期");
    }

    /**
     * 发送访校预约审核通过短信通知
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}）；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；五个请求参数均标记为必填 {@code @RequestParam}。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收家长手机号、学生姓名、到访日期、预约时段与现场核销码；</li>
     *   <li>委托 {@link SmsService#sendAppointmentNotification(String, String, String, String, String)} 拼接包含平台签名的访校提醒文案并触发短信下发；</li>
     *   <li>依据 {@link SmsResult#isSuccess()} 转换为对应的成功或失败 {@link AjaxResult}。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>参数缺失：</b>任意一个 {@code @RequestParam} 缺失均由 Spring MVC 返回参数缺失异常；</li>
     *   <li><b>下游通道状态：</b>当前 {@code SmsServiceImpl#sendAppointmentNotification} 将格式化文案写入业务日志并返回成功 {@link SmsResult}（携带 {@code sms_appt_} 前缀流水号），不抛出受检异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/sms/send-appointment-notice}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link SmsService#sendAppointmentNotification(String, String, String, String, String)}、{@link SmsResult}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#sendAppointmentNotice} → {@code SmsServiceImpl#sendAppointmentNotification} → 使用配置签名 {@code doupi.sms.signName} 拼装短信并输出至日志/短信通道（不涉及数据库或 Redis 写操作）；</li>
     *   <li><b>返回流向：</b>返回 JSON 结果给调用方，指示预约提醒短信是否触发成功。</li>
     * </ul>
     *
     * @param phone 接收通知的家长手机号（必填）
     * @param studentName 预约访校的学生姓名（必填）
     * @param visitDate 预约到访日期字符串，如 {@code "2026-05-01"}（必填）
     * @param timeSlot 预约到访时段描述，如 {@code "09:00-11:00"}（必填）
     * @param checkInCode 到校现场核销凭证码（必填）
     * @return {@link AjaxResult} 响应对象：成功返回 {@code {code: 200, msg: "<成功提示>"}}；失败返回 {@code {code: 500, msg: "<失败提示>"}}
     */
    @PostMapping("/sms/send-appointment-notice")
    public AjaxResult sendAppointmentNotice(@RequestParam("phone") String phone,
            @RequestParam("studentName") String studentName,
            @RequestParam("visitDate") String visitDate,
            @RequestParam("timeSlot") String timeSlot,
            @RequestParam("checkInCode") String checkInCode)
    {
        SmsResult res = smsService.sendAppointmentNotification(phone, studentName, visitDate, timeSlot, checkInCode);
        return res.isSuccess() ? AjaxResult.success(res.getMessage()) : AjaxResult.error(res.getMessage());
    }

    // ==================== 2. 消息推送能力 ====================

    /**
     * 发送站内消息并持久化至消息表
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无显式 {@code @Transactional}；下游单条 SQL INSERT 依赖数据源默认自动提交；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code userId}、{@code title}、{@code content} 为必填参数，{@code type} 默认为 {@code "APPOINTMENT"}。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收目标用户标识、消息标题、消息正文与业务类型；</li>
     *   <li>委托 {@link PushNotificationService#sendInAppMessage(String, String, String, String)} 向站内信表插入未读消息（{@code is_read = '0'}）；</li>
     *   <li>依据持久化是否成功返回对应的 {@link AjaxResult}。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空参数或数据源不可用：</b>当 {@code userId} 或 {@code title} 为空，或下游 {@code jdbcTemplate} 未装配时，{@code PushNotificationServiceImpl} 直接返回 {@code false}；</li>
     *   <li><b>数据库异常捕获：</b>SQL 写入异常已在 {@code PushNotificationServiceImpl} 内捕获并记入错误日志，向上返回 {@code false}，最终由本接口转为 {@code AjaxResult.error("站内消息发送失败")}；</li>
     *   <li><b>消息类型兜底：</b>{@code type} 未传或为空串时，控制器及服务层均兜底设为 {@code "APPOINTMENT"}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/push/send-inapp}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link PushNotificationService#sendInAppMessage(String, String, String, String)}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#sendInAppMessage} → {@code PushNotificationServiceImpl#sendInAppMessage} → {@code JdbcTemplate#update} → 写入 MySQL 表 {@code doupi_recruit_message}（字段：{@code user_id, title, content, type, is_read, create_time}）；</li>
     *   <li><b>返回流向：</b>返回 JSON 响应告知调用端站内信是否成功入库，入库后的记录将供用户端消息列表查询展示。</li>
     * </ul>
     *
     * @param userId 目标用户标识（如系统用户 ID、手机号或微信 openid，必填）
     * @param title 站内信标题（必填）
     * @param content 站内信正文内容（必填）
     * @param type 消息业务类型（可选，默认 {@code "APPOINTMENT"}，常见取值：{@code APPOINTMENT} / {@code NOTICE} / {@code REMINDER} / {@code AUDIT}）
     * @return {@link AjaxResult} 响应对象：成功返回 {@code {code: 200, msg: "站内消息发送成功"}}；失败返回 {@code {code: 500, msg: "站内消息发送失败"}}
     */
    @PostMapping("/push/send-inapp")
    public AjaxResult sendInAppMessage(@RequestParam("userId") String userId,
            @RequestParam("title") String title,
            @RequestParam("content") String content,
            @RequestParam(value = "type", defaultValue = "APPOINTMENT") String type)
    {
        boolean ok = pushNotificationService.sendInAppMessage(userId, title, content, type);
        return ok ? AjaxResult.success("站内消息发送成功") : AjaxResult.error("站内消息发送失败");
    }

    /**
     * 全渠道通用消息推送（按请求体字段组合触达站内信与微信小程序订阅消息）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无显式 {@code @Transactional}；站内信与微信订阅通道相互独立执行；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；由 {@code @RequestBody} 反序列化 JSON 为 {@link PushMessageRequest}，通道触发条件由下游逐项判空决定。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收 JSON 请求体并反序列化为 {@link PushMessageRequest}；</li>
     *   <li>调用 {@link PushNotificationService#sendPush(PushMessageRequest)}：
     *     <ul>
     *       <li>若 {@code targetUserId} 非空，触发站内信写入（{@code doupi_recruit_message}）；</li>
     *       <li>若 {@code openid} 与 {@code wechatTemplateId} 均非空，触发微信小程序订阅消息推送；</li>
     *     </ul>
     *   </li>
     *   <li>只要至少有一个渠道执行成功（{@code inAppSuccess || wechatSuccess}），即返回成功提示，否则返回失败提示。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空请求体或双渠道目标均缺失：</b>{@code request == null} 或既无 {@code targetUserId} 也无 {@code openid + wechatTemplateId} 时，下游返回 {@code false}，本方法返回错误响应；</li>
     *   <li><b>部分通道成功边界：</b>任一渠道成功即整体视为触发成功，避免单一辅通道失败导致整体误报；</li>
     *   <li><b>JSON 解析异常：</b>请求体格式非法时由 Spring MVC 抛出 {@code HttpMessageNotReadableException} 并交由全局异常处理器响应。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/push/send}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link PushNotificationService#sendPush(PushMessageRequest)}、{@link PushMessageRequest}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#sendPush} → {@code PushNotificationServiceImpl#sendPush} → 按需调用 {@code sendInAppMessage}（写入 MySQL 表 {@code doupi_recruit_message}）与 {@code sendWechatSubscribeMessage}（记录/触发微信订阅消息下发）；</li>
     *   <li><b>返回流向：</b>返回 JSON 响应给调用方，标明全渠道推送指令是否至少在一个通道触发成功。</li>
     * </ul>
     *
     * @param request 全渠道消息推送请求体 {@link PushMessageRequest}，核心字段包含：{@code targetUserId}（站内信接收人）、{@code openid}（微信用户标识）、{@code title}、{@code content}、{@code type}（默认 {@code APPOINTMENT}）、{@code module}、{@code targetId}、{@code wechatTemplateId}、{@code wechatPage}、{@code wechatData}
     * @return {@link AjaxResult} 响应对象：任一渠道成功返回 {@code {code: 200, msg: "推送指令触发成功"}}；均失败或目标缺失返回 {@code {code: 500, msg: "推送指令执行失败"}}
     */
    @PostMapping("/push/send")
    public AjaxResult sendPush(@RequestBody PushMessageRequest request)
    {
        boolean ok = pushNotificationService.sendPush(request);
        return ok ? AjaxResult.success("推送指令触发成功") : AjaxResult.error("推送指令执行失败");
    }

    /**
     * 一键全渠道触达访校预约状态变更通知（站内信 + 小程序模板联动）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无显式 {@code @Transactional}；下游包含一次预约单查询与一次站内信写入；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code appointmentId} 和 {@code newStatus} 为必填参数，{@code remark} 为可选参数。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>将预约主键 {@code appointmentId}、变更后状态 {@code newStatus} 与可选备注 {@code remark} 传递给 {@link PushNotificationService#notifyAppointmentStatusChange(Long, String, String)}；</li>
     *   <li>下游根据 {@code appointmentId} 查询预约单详情（含 {@code openid}、学生姓名、到访时间、核销码、接待老师）；</li>
     *   <li>按状态枚举（{@code VERIFIED} / {@code APPROVED} / {@code CANCELLED} / 其他）动态组装通知标题与正文；</li>
     *   <li>若预约单存在 {@code openid} 则自动下发站内信并触发小程序模板通知日志，最终依据执行布尔结果返回 {@link AjaxResult}。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>预约单不存在：</b>下游 {@code jdbcTemplate.queryForMap} 在查无记录时抛出 {@code EmptyResultDataAccessException}，已被 {@code PushNotificationServiceImpl} 捕获并转为 {@code false}，最终本接口返回错误响应；</li>
     *   <li><b>空备注处理：</b>{@code remark} 为空时不追加原因后缀，避免文案出现冗余空字段；</li>
     *   <li><b>ID 类型非法：</b>{@code appointmentId} 无法解析为 {@link Long} 时由 Spring MVC 抛出类型不匹配异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/push/notify-appointment}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link PushNotificationService#notifyAppointmentStatusChange(Long, String, String)}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#notifyAppointment} → {@code PushNotificationServiceImpl#notifyAppointmentStatusChange} → ① {@code JdbcTemplate#queryForMap} 查询 MySQL 表 {@code doupi_recruit_appointment} → ② {@code sendInAppMessage} 写入 MySQL 表 {@code doupi_recruit_message} → ③ 记录小程序模板推送日志；</li>
     *   <li><b>返回流向：</b>返回 JSON 响应告知调用方预约状态变更通知是否成功触达。</li>
     * </ul>
     *
     * @param appointmentId 访校预约单主键 ID（必填，对应 {@code doupi_recruit_appointment.appointment_id}）
     * @param newStatus 变更后的预约状态（必填，内置差异化文案支持 {@code VERIFIED}、{@code APPROVED}、{@code CANCELLED}，其余值走通用状态更新文案）
     * @param remark 附加说明/取消原因（可选，主要用于 {@code CANCELLED} 状态拼接原因说明）
     * @return {@link AjaxResult} 响应对象：成功返回 {@code {code: 200, msg: "状态触达全渠道通知成功"}}；记录不存在或执行异常返回 {@code {code: 500, msg: "状态通知触发失败"}}
     */
    @PostMapping("/push/notify-appointment")
    public AjaxResult notifyAppointment(@RequestParam("appointmentId") Long appointmentId,
            @RequestParam("newStatus") String newStatus,
            @RequestParam(value = "remark", required = false) String remark)
    {
        boolean ok = pushNotificationService.notifyAppointmentStatusChange(appointmentId, newStatus, remark);
        return ok ? AjaxResult.success("状态触达全渠道通知成功") : AjaxResult.error("状态通知触发失败");
    }

    // ==================== 3. 文件上传下载能力 ====================

    /**
     * 通用文件安全上传（按业务子目录与日期分层落盘）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），执行本地磁盘文件写入；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code file} 为必填 Multipart 字段，{@code subDir} 默认为 {@code "common"}，下游会过滤非法目录字符防止路径穿越。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收前端上传的 {@link MultipartFile} 与可选业务子目录 {@code subDir}；</li>
     *   <li>委托 {@link FileStorageService#uploadFile(MultipartFile, String)} 校验非空、清洗 {@code subDir}（仅保留 {@code [a-zA-Z0-9_-]}）、生成 {@code yyyy/MM/dd} 日期目录与随机 UUID 文件名并将文件转存至 {@code DoupiConfig.getProfile()} 下；</li>
     *   <li>返回封装有原始名、新文件名、相对路径 {@code /profile/...}、完整访问 URL 与文件大小的 {@link FileStorageResult}。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空文件校验：</b>{@code file == null} 或 {@code file.isEmpty()} 时，下游抛出 {@code ServiceException("上传的文件不能为空")}，由全局异常处理器转为错误 JSON；</li>
     *   <li><b>无扩展名文件：</b>原始文件名不含扩展名时下游自动回退使用 {@code "bin"} 作为扩展名；</li>
     *   <li><b>磁盘 IO 异常：</b>目录创建或 {@code transferTo} 失败时下游包装抛出 {@code ServiceException("文件上传异常: ...")}，本方法不局部吞掉异常；</li>
     *   <li><b>路径注入防护：</b>下游对 {@code subDir} 执行正则净化，阻断 {@code ../} 等目录穿越字符。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/file/upload}（{@code multipart/form-data}，当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link FileStorageService#uploadFile(MultipartFile, String)}、{@link FileStorageResult}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#uploadFile} → {@code FileStorageServiceImpl#uploadFile} → 写入服务器本地存储目录 {@code {DoupiConfig.getProfile()}/{subDir}/{yyyy/MM/dd}/{uuid}.{ext}}，并结合 {@code ServerConfig#getUrl} 拼接可访问 URL；</li>
     *   <li><b>返回流向：</b>返回携带 {@link FileStorageResult} 的 {@link AjaxResult} 给调用方，业务表单通常保存其中的 {@code relativePath} 或 {@code url}。</li>
     * </ul>
     *
     * @param file 上传的文件对象（必填，不可为空文件）
     * @param subDir 业务归档子目录名（可选，默认 {@code "common"}，下游仅保留字母、数字、下划线和短横线）
     * @return {@link AjaxResult} 响应对象：成功返回 {@code {code: 200, msg: "文件上传成功", data: FileStorageResult}}（包含 {@code originalName}、{@code newFileName}、{@code relativePath}、{@code url}、{@code absolutePath}、{@code size}、{@code humanSize}、{@code extension}）
     */
    @PostMapping("/file/upload")
    public AjaxResult uploadFile(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "subDir", defaultValue = "common") String subDir)
    {
        FileStorageResult result = fileStorageService.uploadFile(file, subDir);
        return AjaxResult.success("文件上传成功", result);
    }

    /**
     * 专属图片安全上传（白名单扩展名与体积上限校验）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），执行本地磁盘文件写入；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；文件体积上限与扩展名白名单校验在 {@code FileStorageServiceImpl#uploadImage} 内完成。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收上传图片 {@code file}、存储子目录 {@code subDir}（默认 {@code "images"}）和体积限制 {@code maxMb}（默认 {@code 10} MB）；</li>
     *   <li>调用 {@link FileStorageService#uploadImage(MultipartFile, String, int)}：依次校验非空、字节数不超过 {@code maxMb * 1024 * 1024}、扩展名属于白名单（{@code jpg/jpeg/png/gif/webp/svg}）；</li>
     *   <li>校验通过后复用通用上传逻辑完成落盘，并将 {@link FileStorageResult} 封装进 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空文件 / 超大文件 / 非法格式：</b>任一校验不通过时下游均抛出 {@code ServiceException}（分别提示不能为空、超过 MB 上限、非法图片类型），交由全局异常处理器转为错误响应；</li>
     *   <li><b>非正数上限值：</b>若传入 {@code maxMb <= 0}，下游自动回退采用默认 10 MB 限制；</li>
     *   <li><b>大小写扩展名：</b>下游统一转小写后与白名单比对，兼容 {@code .JPG}/{@code .PNG} 等大写文件名。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/file/upload-image}（{@code multipart/form-data}，当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link FileStorageService#uploadImage(MultipartFile, String, int)}、{@link FileStorageResult}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#uploadImage} → {@code FileStorageServiceImpl#uploadImage} → {@code FileStorageServiceImpl#uploadFile} → 写入服务器本地目录 {@code {DoupiConfig.getProfile()}/{subDir}/{yyyy/MM/dd}/{uuid}.{ext}}；</li>
     *   <li><b>返回流向：</b>返回包含图片元数据与访问地址的 {@link AjaxResult} 给调用方，供页面回显或业务入库。</li>
     * </ul>
     *
     * @param file 上传的图片文件（必填，仅允许 {@code jpg, jpeg, png, gif, webp, svg}）
     * @param subDir 图片存储子目录（可选，默认 {@code "images"}）
     * @param maxMb 允许上传的最大文件体积，单位 MB（可选，默认 {@code 10}；传入 {@code <= 0} 时按 10 MB 计算）
     * @return {@link AjaxResult} 响应对象：成功返回 {@code {code: 200, msg: "图片上传成功", data: FileStorageResult}}
     */
    @PostMapping("/file/upload-image")
    public AjaxResult uploadImage(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "subDir", defaultValue = "images") String subDir,
            @RequestParam(value = "maxMb", defaultValue = "10") int maxMb)
    {
        FileStorageResult result = fileStorageService.uploadImage(file, subDir, maxMb);
        return AjaxResult.success("图片上传成功", result);
    }

    /**
     * 安全文件流式下载
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），仅执行本地文件只读与 HTTP 流写出；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code filePath} 必填，空值及目录遍历防注入检查由下游完成。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收目标文件路径 {@code filePath}（支持 {@code /profile/...} 相对资源路径或profile下的子路径）；</li>
     *   <li>委托 {@link FileStorageService#downloadFile(String, HttpServletResponse)} 拦截包含 {@code ".."} 或 {@code "./"} 的非法路径、映射为服务器物理路径并校验目标存在且为普通文件；</li>
     *   <li>设置 {@code application/octet-stream} 响应类型及附件下载头，通过流拷贝将文件内容直接输出到 {@code response.getOutputStream()}。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>路径为空 / 目录穿越 / 文件不存在：</b>下游均抛出 {@code ServiceException}，由全局异常处理器接管；</li>
     *   <li><b>客户端提前断开连接或 IO 异常：</b>下游捕获所有 {@link Exception} 后统一包装为 {@code ServiceException("下载文件失败: ...")} 抛出；</li>
     *   <li><b>无返回值说明：</b>方法返回 {@code void}，因为二进制文件流已直接写入 {@link HttpServletResponse}，不能再由 Spring MVC 序列化 JSON 响应体。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code GET /common/capability/file/download?filePath=...}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link FileStorageService#downloadFile(String, HttpServletResponse)}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#downloadFile} → {@code FileStorageServiceImpl#downloadFile} → 读取本地磁盘文件（位于 {@code DoupiConfig.getProfile()} 下）并通过 {@code FileUtils#setAttachmentResponseHeader} 与 {@code IOUtils#copy} 写出至 HTTP 响应流；</li>
     *   <li><b>返回流向：</b>二进制文件字节流直接传输给客户端浏览器/调用端触发附件下载。</li>
     * </ul>
     *
     * @param filePath 待下载文件的相对资源路径（如 {@code /profile/common/2026/05/01/xxx.pdf}）或相对存储路径（必填，禁止含 {@code ..} 或 {@code ./}）
     * @param response HTTP 响应对象，用于设置附件下载响应头并输出文件二进制流
     */
    @GetMapping("/file/download")
    public void downloadFile(@RequestParam("filePath") String filePath, HttpServletResponse response)
    {
        // 直接委托服务层操作响应流，避免控制器层做二次缓冲导致大文件内存溢出
        fileStorageService.downloadFile(filePath, response);
    }

    /**
     * 删除已上传的本地存储文件
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），执行服务器本地磁盘物理删除（不可回滚）；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code filePath} 为必填请求参数。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收待删除文件的路径或完整 URL（{@code filePath}）；</li>
     *   <li>调用 {@link FileStorageService#deleteFile(String)} 剥离 {@code /profile} 前缀并映射至 {@code DoupiConfig.getProfile()} 物理路径，若存在且为文件则执行物理删除；</li>
     *   <li>根据删除结果布尔值返回对应的成功或失败 {@link AjaxResult}。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>文件不存在或为目录：</b>下游判断 {@code f.exists() && f.isFile()} 不满足时返回 {@code false}，不抛异常，本接口返回 {@code AjaxResult.error("文件不存在或删除失败")}；</li>
     *   <li><b>文件系统权限/删除异常：</b>下游捕获异常记入 warn 日志并返回 {@code false}，不会导致 500 堆栈外泄。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code DELETE /common/capability/file/delete?filePath=...}（当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link FileStorageService#deleteFile(String)}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#deleteFile} → {@code FileStorageServiceImpl#deleteFile} → 执行服务器本地磁盘 {@code File#delete()}；</li>
     *   <li><b>返回流向：</b>返回 JSON 响应告知调用方磁盘文件是否成功清理。</li>
     * </ul>
     *
     * @param filePath 待删除文件的相对路径、物理路径或包含 {@code /profile} 的完整 URL（必填）
     * @return {@link AjaxResult} 响应对象：删除成功返回 {@code {code: 200, msg: "文件删除成功"}}；不存在或失败返回 {@code {code: 500, msg: "文件不存在或删除失败"}}
     */
    @DeleteMapping("/file/delete")
    public AjaxResult deleteFile(@RequestParam("filePath") String filePath)
    {
        boolean ok = fileStorageService.deleteFile(filePath);
        return ok ? AjaxResult.success("文件删除成功") : AjaxResult.error("文件不存在或删除失败");
    }

    // ==================== 4. 动态 Excel 导入导出能力 ====================

    /**
     * 动态 Map 列表零约束导出为 Excel 表格（{@code .xlsx} 流式写出）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），纯内存/临时文件流式生成并写出 HTTP 响应；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；表头与字段长度一致性由 {@link DynamicExcelUtil#exportMapList} 校验。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>反序列化 JSON 请求体为 {@link ExcelExportMapRequest}，提取文件名、Sheet 名、表头列表、字段键列表及数据行列表；</li>
     *   <li>调用静态工具 {@link DynamicExcelUtil#exportMapList} 使用 Apache POI {@code SXSSFWorkbook(100)} 创建仅在内存驻留 100 行的流式工作簿；</li>
     *   <li>按列渲染统一样式表头与数据单元格（自动兼容 {@code Number}、{@code Boolean}、{@code Date} 及字符串），计算自适应列宽；</li>
     *   <li>自动补齐 {@code .xlsx} 后缀、进行 UTF-8 URL 编码设置 {@code Content-Disposition} 与 {@code Access-Control-Expose-Headers}，直接写出到响应输出流并清理临时文件。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>表头与字段不匹配：</b>{@code headers == null}、{@code fieldKeys == null} 或两者 {@code size()} 不等时，下游立即抛出 {@code ServiceException("导出的表头列表与字段列表长度不一致")}；</li>
     *   <li><b>空数据列表：</b>{@code dataList} 为 {@code null} 或空集合时正常导出仅含表头行的空模板 Excel；</li>
     *   <li><b>空文件名 / 空 Sheet 名：</b>{@code fileName} 为空时默认生成 {@code export_<timestamp>.xlsx}，{@code sheetName} 为空时默认使用 {@code "Sheet1"}；</li>
     *   <li><b>大数据集内存保护：</b>下游依托 {@code SXSSFWorkbook(100)} + 临时文件压缩避免大报表导出导致 JVM OOM。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/excel/export-map}（{@code application/json}，当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link ExcelExportMapRequest}、{@link DynamicExcelUtil#exportMapList(HttpServletResponse, String, String, List, List, List)}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#exportMapList} → {@code DynamicExcelUtil#exportMapList} → Apache POI {@code SXSSFWorkbook} 生成压缩临时文件并写入 {@code HttpServletResponse#getOutputStream}（不涉及数据库或 Redis）；</li>
     *   <li><b>返回流向：</b>直接以 {@code application/vnd.openxmlformats-officedocument.spreadsheetml.sheet} 二进制流返回客户端下载。</li>
     * </ul>
     *
     * @param request 动态 Excel 导出请求对象 {@link ExcelExportMapRequest}（包含 {@code fileName}、{@code sheetName}、{@code headers}、{@code fieldKeys}、{@code dataList}，其中 {@code headers} 与 {@code fieldKeys} 必须非空且等长）
     * @param response HTTP 响应对象，用于设置 Excel 下载头并直接输出 {@code .xlsx} 文件流
     */
    @PostMapping("/excel/export-map")
    public void exportMapList(@RequestBody ExcelExportMapRequest request, HttpServletResponse response)
    {
        // 直接把响应对象交由 DynamicExcelUtil 流式写入，避免先生成整文件 byte[] 占用堆内存
        DynamicExcelUtil.exportMapList(response, request.getFileName(), request.getSheetName(),
                request.getHeaders(), request.getFieldKeys(), request.getDataList());
    }

    /**
     * 动态 Excel 文件导入解析为 Map 列表（默认取第一个 Sheet，首行作为 Map 键名）
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li><b>事务控制：</b>无数据库事务（无 {@code @Transactional}），仅执行无状态流式解析，不直接写库；</li>
     *   <li><b>权限校验：</b>类级标注 {@code @Anonymous}，无方法级 {@code @PreAuthorize}；受 {@code SecurityConfig#filterChain} 的 {@code /common/capability/**} {@code denyAll()} 拦截；</li>
     *   <li><b>参数校验：</b>无 {@code @Validated}/{@code @Valid}；{@code file} 为必填上传文件，解析合法性由 Apache POI {@code WorkbookFactory} 校验。</li>
     * </ul>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收前端上传的 Excel 文件（支持 {@code .xls} 与 {@code .xlsx}）；</li>
     *   <li>调用 {@link DynamicExcelUtil#importToMapList(MultipartFile)} 打开第 0 个工作表，以第 0 行作为列头名称（空白表头自动命名为 {@code col_<索引>}）；</li>
     *   <li>遍历后续数据行组装有序 {@code LinkedHashMap<String, Object>}，自动跳过全空行；</li>
     *   <li>将解析出的记录集合放入 {@link AjaxResult} 的 {@code data} 字段，并附加 {@code total} 记录总条数后返回。</li>
     * </ol>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *   <li><b>空表 / 仅有表头无数据：</b>安全返回空列表且 {@code total = 0}，不抛出异常；</li>
     *   <li><b>全空行过滤：</b>Excel 尾部常见空白格式行会被下游 {@code allEmpty} 标志自动剔除，防止脏数据混入；</li>
     *   <li><b>文件损坏或非 Excel 格式：</b>{@code WorkbookFactory.create} 解析失败时下游捕获并抛出 {@code ServiceException("解析 Excel 文件失败: ...")}，由全局异常处理器返回错误信息。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li><b>上游调用方：</b>{@code POST /common/capability/excel/import-map}（{@code multipart/form-data}，当前受 {@code SecurityConfig} {@code denyAll()} 拦截）；</li>
     *   <li><b>内部依赖：</b>{@link DynamicExcelUtil#importToMapList(MultipartFile)}、{@link AjaxResult}；</li>
     *   <li><b>下游交互：</b>{@code CommonCapabilityController#importMapList} → {@code DynamicExcelUtil#importToMapList(MultipartFile)} → {@code DynamicExcelUtil#importToMapList(InputStream)} → Apache POI {@code WorkbookFactory#create} 读取解析（不涉及数据库或磁盘持久化）；</li>
     *   <li><b>返回流向：</b>返回包含解析结果列表与总行数的 JSON 响应给调用方，供前端预览或进一步提交业务入库接口。</li>
     * </ul>
     *
     * @param file 上传的 Excel 文件对象（必填，支持 {@code .xls}/{@code .xlsx} 格式，默认首行为表头）
     * @return {@link AjaxResult} 响应对象：成功返回 {@code {code: 200, msg: "Excel解析成功", data: List<Map<String, Object>>, total: <有效数据行数>}}
     */
    @PostMapping("/excel/import-map")
    public AjaxResult importMapList(@RequestParam("file") MultipartFile file)
    {
        List<Map<String, Object>> list = DynamicExcelUtil.importToMapList(file);
        AjaxResult ajax = AjaxResult.success("Excel解析成功", list);
        // 额外显式返回 total，方便前端导入预览组件直接展示解析条目数而无需二次遍历计算
        ajax.put("total", list.size());
        return ajax;
    }
}
