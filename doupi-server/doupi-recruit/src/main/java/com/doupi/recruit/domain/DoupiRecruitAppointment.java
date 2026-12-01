package com.doupi.recruit.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 访校预约实体对象（映射数据库表 {@code doupi_recruit_appointment}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据模型层 / 持久化映射实体）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>承载招生访校预约全生命周期的核心业务数据，涵盖家长及学生基础信息、意向校区与到校时段、预约状态流转、现场核销凭证码、接待教师归属以及核销/审核审计记录。</li>
 *     <li>作为管理后台预约管理、校园运营数据大屏汇总、以及小程序端家长查询/教师核销等多条业务线共用的主数据模型，并支持 Excel 导出与 {@code BaseEntity.params} 数据范围参数透传。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link BaseEntity}：平台通用实体基类，提供 {@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime} 审计属性，以及 {@code params} 容器（用于向 {@code DoupiRecruitAppointmentMapper.xml} 传递 {@code allCampuses}/{@code staffUser}/{@code scopeDepartments} 行级数据权限条件）。</li>
 *     <li>{@link Excel}：平台 POI 表格导出注解，标注预约单号、状态、家长/学生信息、访校日期、时间段、核销码、接待教师及核销时间等导出列。</li>
 *     <li>{@link JsonFormat}：Jackson 日期格式化注解，用于 {@code verifyTime} 按 {@code yyyy-MM-dd HH:mm:ss} 序列化。</li>
 *     <li>{@link Date}：JDK 日期时间类型，承载核销到校时间戳。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>管理后台预约管理与现场核销：{@code DoupiRecruitAppointmentController} 列表分页、Excel 导出、详情查看、预约状态办理（确认/取消/备注）与到校核销。</li>
 *     <li>校园运营大屏实时监控：{@code DoupiScreenController} 拉取最新预约流水与看板聚合数据。</li>
 *     <li>小程序端历史/兼容业务处理器：{@code AppointmentCreateHandler}、{@code AppointmentListHandler}、{@code AppointmentAdminListHandler}、{@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}、{@code MessageHandler}、{@code UserProfileHandler}。</li>
 *     <li>注意：旧通用增删改写入口已在 {@code DoupiRecruitAppointmentServiceImpl} 中停用，后台状态变更与核销由 {@code RecruitLegacyWriteService} 接管执行乐观锁校验与审计日志写入。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code DoupiRecruitAppointmentController}（{@code /recruit/appointment/list}、{@code /export}、{@code /{appointmentId}}、{@code POST}、{@code PUT}、{@code /{appointmentIds}}、{@code /verify}）。</li>
 *             <li>{@code DoupiSchoolPublicController}（{@code /api/public/v1} 公共门户网关类注入引用）。</li>
 *             <li>{@code DoupiScreenController}（{@code GET /screen/data}、{@code GET /screen/stream} 组装大屏实时预约流水与统计卡片）。</li>
 *             <li>微信业务处理器：{@code AppointmentCreateHandler}、{@code AppointmentListHandler}、{@code AppointmentAdminListHandler}、{@code AppointmentDetailHandler}、{@code TeacherVerifyHandler}、{@code MessageHandler}、{@code UserProfileHandler}。</li>
 *             <li>Service 层：{@code IDoupiRecruitAppointmentService}、{@code DoupiRecruitAppointmentServiceImpl}、{@code RecruitLegacyWriteService}（含单元测试 {@code RecruitLegacyWriteServiceTest}）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与映射：
 *         <ul>
 *             <li>{@code DoupiRecruitAppointmentMapper} 接口及 {@code DoupiRecruitAppointmentMapper.xml}（resultMap {@code DoupiRecruitAppointmentResult}）。</li>
 *             <li>底层数据库表：{@code doupi_recruit_appointment}（数据范围联查表 {@code recruit_campus_scope}）。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class DoupiRecruitAppointment extends BaseEntity
{
    /** Java 序列化版本UID，保证实体在跨服务传输或缓存反序列化时的版本兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 预约主键ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.appointment_id}（自增主键，新增入库由 MyBatis {@code useGeneratedKeys="true"} 回填）
     */
    private Long appointmentId;

    /**
     * 预约业务单号
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.appointment_no}；支持通过 {@link Excel} 导出列“预约单号”，列表查询支持模糊匹配，且支持按单号精确查询（{@code selectDoupiRecruitAppointmentByNo}）。
     */
    @Excel(name = "预约单号")
    private String appointmentNo;

    /**
     * 家长微信 OpenID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.openid}；用于关联微信端家长身份及列表过滤查询。
     */
    private String openid;

    /**
     * 预约状态
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.status}；支持通过 {@link Excel} 导出列“状态”，列表查询支持精确过滤。
     * <br>字典/枚举值说明（见 {@code RecruitLegacyWriteService} 与 {@code MessageHandler} 状态流转逻辑）：
     * <ul>
     *     <li>{@code PENDING}：待审核（初始提交状态，可确认转为 {@code APPROVED} 或取消转为 {@code CANCELLED}）</li>
     *     <li>{@code APPROVED}：已通过（已生成核销码，允许现场核销或取消）</li>
     *     <li>{@code CANCELLED}：已取消（不可再核销）</li>
     *     <li>{@code VERIFIED}：已核销（已完成当日到校现场核验）</li>
     * </ul>
     */
    @Excel(name = "状态")
    private String status;

    /**
     * 家长姓名
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.parent_name}；支持通过 {@link Excel} 导出列“家长姓名”，列表查询支持模糊匹配。
     */
    @Excel(name = "家长姓名")
    private String parentName;

    /**
     * 家长联系电话
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.parent_phone}；支持通过 {@link Excel} 导出列“联系电话”，列表查询支持模糊匹配（注：大屏接口输出前会进行脱敏掩码处理）。
     */
    @Excel(name = "联系电话")
    private String parentPhone;

    /**
     * 学生姓名
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.student_name}；支持通过 {@link Excel} 导出列“学生姓名”，列表查询支持模糊匹配。
     */
    @Excel(name = "学生姓名")
    private String studentName;

    /**
     * 学生性别
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.student_gender}；支持通过 {@link Excel} 导出列“性别”（常见值如“男”、“女”）。
     */
    @Excel(name = "性别")
    private String studentGender;

    /**
     * 意向/在读年级
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.student_grade}；支持通过 {@link Excel} 导出列“年级”，列表查询支持精确过滤，亦用于大屏与统计看板按年级分组聚合（{@code countByGrade}）。
     */
    @Excel(name = "年级")
    private String studentGrade;

    /**
     * 原就读学校
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.current_school}；支持通过 {@link Excel} 导出列“原就读学校”。
     */
    @Excel(name = "原就读学校")
    private String currentSchool;

    /**
     * 预约校区ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.campus_id}；关联 {@code doupi_recruit_campus.campus_id} 及行级权限表 {@code recruit_campus_scope.campus_id}，列表查询支持精确过滤。
     */
    private String campusId;

    /**
     * 预约校区名称
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.campus_name}；冗余存储校区名称以提升列表及导出展示效率，支持通过 {@link Excel} 导出列“校区”。
     */
    @Excel(name = "校区")
    private String campusName;

    /**
     * 预约访校日期
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.visit_date}；格式通常为 {@code yyyy-MM-dd} 字符串，支持 {@link Excel} 导出列“访校日期”。
     * <br>业务约束：{@code RecruitLegacyWriteService#verify} 强制校验仅当 {@code visit_date} 等于当前上海时区日期时才允许现场核销；亦用于 {@code countByVisitDate} 趋势统计。
     */
    @Excel(name = "访校日期")
    private String visitDate;

    /**
     * 预约时间段
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.time_slot}；支持通过 {@link Excel} 导出列“时间段”（例如 {@code 上午 09:00 - 11:30}）。
     */
    @Excel(name = "时间段")
    private String timeSlot;

    /**
     * 现场核销凭证码
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.check_in_code}；支持通过 {@link Excel} 导出列“核销码”，用于生成核销二维码及扫码/输码核验（{@code selectDoupiRecruitAppointmentByCheckInCode}）。
     */
    @Excel(name = "核销码")
    private String checkInCode;

    /**
     * 接待/对接教师ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.teacher_id}；列表查询支持精确过滤。
     */
    private String teacherId;

    /**
     * 对接教师姓名
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.teacher_name}；支持通过 {@link Excel} 导出列“接待教师”。
     */
    @Excel(name = "接待教师")
    private String teacherName;

    /**
     * 核销到校时间
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.verify_time}；通过 {@link JsonFormat} 格式化为 {@code yyyy-MM-dd HH:mm:ss}，同时支持 {@link Excel} 按相同格式导出列“核销时间”。
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "核销时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date verifyTime;

    /**
     * 现场核销操作人
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.verifier}；记录完成到校核验的校方工作人员名称或账号。
     */
    private String verifier;

    /**
     * 家长备注/诉求
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.remark}；在子类中显式覆写 {@link BaseEntity#remark} 及其 getter/setter，用于独立映射并承载家长提交的访校咨询诉求，与校方 {@code auditRemark} 区分。
     */
    private String remark;

    /**
     * 校方审核/办理备注
     * <p>
     * 对应数据库字段：{@code doupi_recruit_appointment.audit_remark}；在 {@code RecruitLegacyWriteService#update} 中限制最大长度为 500 字符。
     */
    private String auditRemark;

    /**
     * 获取预约主键ID
     * <p>
     * 业务与字段说明：读取 {@code appointmentId} 属性值；无事务、权限或参数校验注解，不抛出异常；新构建未落库对象返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（校验主键非空并加行锁）、{@code AppointmentDetailHandler#handle}、{@code MessageHandler#handle}、{@code DoupiRecruitAppointmentMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code doupi_recruit_appointment.appointment_id}。</li>
     *     <li>返回流向：返回 {@link Long} 类型主键给服务层锁行、消息组装或控制层 JSON 输出。</li>
     * </ul>
     *
     * @return 预约主键ID，未持久化时可能为 {@code null}
     */
    public Long getAppointmentId() { return appointmentId; }

    /**
     * 设置预约主键ID
     * <p>
     * 业务与字段说明：写入 {@code appointmentId} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentDetailHandler#handle}（构造取消更新对象）、Spring MVC JSON 反序列化及 MyBatis {@code DoupiRecruitAppointmentResult} 映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供定位更新或读取。</li>
     * </ul>
     *
     * @param appointmentId 预约主键ID
     */
    public void setAppointmentId(Long appointmentId) { this.appointmentId = appointmentId; }

    /**
     * 获取预约业务单号
     * <p>
     * 业务与字段说明：读取 {@code appointmentNo} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（校验不可变字段未被篡改）、{@code MessageHandler#handle}（拼接取消通知）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.appointment_no} 字段。</li>
     *     <li>返回流向：返回预约单号字符串给业务校验、消息展示或接口响应。</li>
     * </ul>
     *
     * @return 预约业务单号，未设置时可能为 {@code null}
     */
    public String getAppointmentNo() { return appointmentNo; }

    /**
     * 设置预约业务单号
     * <p>
     * 业务与字段说明：写入 {@code appointmentNo} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定（支持列表按单号模糊筛选）与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供查询或校验使用。</li>
     * </ul>
     *
     * @param appointmentNo 预约业务单号
     */
    public void setAppointmentNo(String appointmentNo) { this.appointmentNo = appointmentNo; }

    /**
     * 获取家长微信 OpenID
     * <p>
     * 业务与字段说明：读取 {@code openid} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变字段保护）、{@code DoupiRecruitAppointmentMapper.xml}（列表精确筛选及读写映射）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.openid} 字段。</li>
     *     <li>返回流向：返回微信 OpenID 字符串给服务层校验或 SQL 过滤。</li>
     * </ul>
     *
     * @return 家长微信 OpenID，未绑定或匿名时可能为 {@code null}
     */
    public String getOpenid() { return openid; }

    /**
     * 设置家长微信 OpenID
     * <p>
     * 业务与字段说明：写入 {@code openid} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentListHandler#handle}、{@code MessageHandler#handle}、{@code UserProfileHandler#handle}（设置查询条件）及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中用于数据过滤或持久化。</li>
     * </ul>
     *
     * @param openid 家长微信 OpenID
     */
    public void setOpenid(String openid) { this.openid = openid; }

    /**
     * 获取预约状态
     * <p>
     * 业务与字段说明：读取 {@code status} 属性值（{@code PENDING}/{@code APPROVED}/{@code CANCELLED}/{@code VERIFIED}）；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（状态机流转合法性判断）、{@code MessageHandler#handle}（生成状态文案）、{@code DoupiScreenController}（大屏展示）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.status} 字段。</li>
     *     <li>返回流向：返回状态枚举字符串给状态机、前端或导出表格。</li>
     * </ul>
     *
     * @return 预约状态字符串，未设置时可能为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置预约状态
     * <p>
     * 业务与字段说明：写入 {@code status} 属性值；无事务、权限或参数校验注解，不抛出异常；状态合法性在 {@code RecruitLegacyWriteService#update} 中校验。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentAdminListHandler#handle}（查询条件）、{@code AppointmentDetailHandler#handle}（设置 {@code CANCELLED}）、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体状态属性。</li>
     * </ul>
     *
     * @param status 预约状态（{@code PENDING}/{@code APPROVED}/{@code CANCELLED}/{@code VERIFIED}）
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取家长姓名
     * <p>
     * 业务与字段说明：读取 {@code parentName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code UserProfileHandler#handle}（兜底用户名展示）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.parent_name} 字段。</li>
     *     <li>返回流向：返回家长姓名字符串给调用方或视图层。</li>
     * </ul>
     *
     * @return 家长姓名，未设置时可能为 {@code null}
     */
    public String getParentName() { return parentName; }

    /**
     * 设置家长姓名
     * <p>
     * 业务与字段说明：写入 {@code parentName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供查询或校验。</li>
     * </ul>
     *
     * @param parentName 家长姓名
     */
    public void setParentName(String parentName) { this.parentName = parentName; }

    /**
     * 获取家长联系电话
     * <p>
     * 业务与字段说明：读取 {@code parentPhone} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentDetailHandler#handle}（校验本人手机号归属）、{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiScreenController}（脱敏展示）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.parent_phone} 字段。</li>
     *     <li>返回流向：返回家长手机号字符串给归属校验、脱敏或导出逻辑。</li>
     * </ul>
     *
     * @return 家长联系电话，未设置时可能为 {@code null}
     */
    public String getParentPhone() { return parentPhone; }

    /**
     * 设置家长联系电话
     * <p>
     * 业务与字段说明：写入 {@code parentPhone} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、{@code AppointmentListHandler#handle}、{@code MessageHandler#handle}、{@code UserProfileHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供条件过滤或校验。</li>
     * </ul>
     *
     * @param parentPhone 家长联系电话
     */
    public void setParentPhone(String parentPhone) { this.parentPhone = parentPhone; }

    /**
     * 获取学生姓名
     * <p>
     * 业务与字段说明：读取 {@code studentName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code MessageHandler#handle}（拼装通知文案）、{@code DoupiScreenController}（大屏流水展示）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.student_name} 字段。</li>
     *     <li>返回流向：返回学生姓名字符串给通知渲染、大屏或持久化层。</li>
     * </ul>
     *
     * @return 学生姓名，未设置时可能为 {@code null}
     */
    public String getStudentName() { return studentName; }

    /**
     * 设置学生姓名
     * <p>
     * 业务与字段说明：写入 {@code studentName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存至实体供查询条件构建或展示。</li>
     * </ul>
     *
     * @param studentName 学生姓名
     */
    public void setStudentName(String studentName) { this.studentName = studentName; }

    /**
     * 获取学生性别
     * <p>
     * 业务与字段说明：读取 {@code studentGender} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.student_gender} 字段。</li>
     *     <li>返回流向：返回学生性别字符串给业务校验或展示层。</li>
     * </ul>
     *
     * @return 学生性别，未设置时可能为 {@code null}
     */
    public String getStudentGender() { return studentGender; }

    /**
     * 设置学生性别
     * <p>
     * 业务与字段说明：写入 {@code studentGender} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供后续读取。</li>
     * </ul>
     *
     * @param studentGender 学生性别
     */
    public void setStudentGender(String studentGender) { this.studentGender = studentGender; }

    /**
     * 获取意向/在读年级
     * <p>
     * 业务与字段说明：读取 {@code studentGrade} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiScreenController}（大屏流水展示）、{@code DoupiRecruitAppointmentMapper.xml}（列表精确过滤及读写）及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.student_grade} 字段。</li>
     *     <li>返回流向：返回年级字符串给看板、列表或校验逻辑。</li>
     * </ul>
     *
     * @return 意向/在读年级，未设置时可能为 {@code null}
     */
    public String getStudentGrade() { return studentGrade; }

    /**
     * 设置意向/在读年级
     * <p>
     * 业务与字段说明：写入 {@code studentGrade} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供查询或校验使用。</li>
     * </ul>
     *
     * @param studentGrade 意向/在读年级（如“高一”、“复读”等）
     */
    public void setStudentGrade(String studentGrade) { this.studentGrade = studentGrade; }

    /**
     * 获取原就读学校
     * <p>
     * 业务与字段说明：读取 {@code currentSchool} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.current_school} 字段。</li>
     *     <li>返回流向：返回原就读学校名称字符串给调用方。</li>
     * </ul>
     *
     * @return 原就读学校，未填写时可能为 {@code null}
     */
    public String getCurrentSchool() { return currentSchool; }

    /**
     * 设置原就读学校
     * <p>
     * 业务与字段说明：写入 {@code currentSchool} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存至实体中。</li>
     * </ul>
     *
     * @param currentSchool 原就读学校名称
     */
    public void setCurrentSchool(String currentSchool) { this.currentSchool = currentSchool; }

    /**
     * 获取预约校区ID
     * <p>
     * 业务与字段说明：读取 {@code campusId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml}（列表按校区精确过滤）及 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.campus_id} 字段。</li>
     *     <li>返回流向：返回校区 ID 字符串给 SQL 查询或校验逻辑。</li>
     * </ul>
     *
     * @return 预约校区ID，未设置时可能为 {@code null}
     */
    public String getCampusId() { return campusId; }

    /**
     * 设置预约校区ID
     * <p>
     * 业务与字段说明：写入 {@code campusId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 查询参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供筛选或持久化。</li>
     * </ul>
     *
     * @param campusId 预约校区ID（如 {@code "default"}）
     */
    public void setCampusId(String campusId) { this.campusId = campusId; }

    /**
     * 获取预约校区名称
     * <p>
     * 业务与字段说明：读取 {@code campusName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml}、Excel 导出及前端序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.campus_name} 字段。</li>
     *     <li>返回流向：返回校区名称字符串给接口响应或导出文件。</li>
     * </ul>
     *
     * @return 预约校区名称，未设置时可能为 {@code null}
     */
    public String getCampusName() { return campusName; }

    /**
     * 设置预约校区名称
     * <p>
     * 业务与字段说明：写入 {@code campusName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体校区名称字段。</li>
     * </ul>
     *
     * @param campusName 预约校区名称
     */
    public void setCampusName(String campusName) { this.campusName = campusName; }

    /**
     * 获取预约访校日期
     * <p>
     * 业务与字段说明：读取 {@code visitDate} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code MessageHandler#handle}（拼装通知内容）、{@code DoupiScreenController}（大屏显示）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.visit_date} 字段。</li>
     *     <li>返回流向：返回访校日期字符串（如 {@code yyyy-MM-dd}）给展示层或校验层。</li>
     * </ul>
     *
     * @return 预约访校日期字符串，未设置时可能为 {@code null}
     */
    public String getVisitDate() { return visitDate; }

    /**
     * 设置预约访校日期
     * <p>
     * 业务与字段说明：写入 {@code visitDate} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、{@code AppointmentAdminListHandler#handle}、Spring MVC 查询参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于条件过滤或字段校验。</li>
     * </ul>
     *
     * @param visitDate 预约访校日期字符串
     */
    public void setVisitDate(String visitDate) { this.visitDate = visitDate; }

    /**
     * 获取预约时间段
     * <p>
     * 业务与字段说明：读取 {@code timeSlot} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml}、Excel 导出及 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.time_slot} 字段。</li>
     *     <li>返回流向：返回预约时间段文本给展示层或持久层。</li>
     * </ul>
     *
     * @return 预约时间段，未设置时可能为 {@code null}
     */
    public String getTimeSlot() { return timeSlot; }

    /**
     * 设置预约时间段
     * <p>
     * 业务与字段说明：写入 {@code timeSlot} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code AppointmentCreateHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中。</li>
     * </ul>
     *
     * @param timeSlot 预约时间段描述
     */
    public void setTimeSlot(String timeSlot) { this.timeSlot = timeSlot; }

    /**
     * 获取现场核销凭证码
     * <p>
     * 业务与字段说明：读取 {@code checkInCode} 属性值；无事务、权限或参数校验注解，不抛出异常；仅核销或已通过预约通常持有有效凭证码。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitAppointmentController#verify}（提取核销码传入服务层）、{@code RecruitLegacyWriteService#update}（不可变校验）、{@code MessageHandler#handle}（向家长展示核销码）、{@code DoupiRecruitAppointmentMapper.xml} 及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.check_in_code} 字段。</li>
     *     <li>返回流向：返回核销凭证码字符串给核销接口、消息通知或导出文件。</li>
     * </ul>
     *
     * @return 核销凭证码，未生成或未设置时可能为 {@code null}
     */
    public String getCheckInCode() { return checkInCode; }

    /**
     * 设置现场核销凭证码
     * <p>
     * 业务与字段说明：写入 {@code checkInCode} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求参数绑定（列表查询及 {@code /verify} 请求体）与 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供核销或筛选使用。</li>
     * </ul>
     *
     * @param checkInCode 现场核销凭证码
     */
    public void setCheckInCode(String checkInCode) { this.checkInCode = checkInCode; }

    /**
     * 获取接待/对接教师ID
     * <p>
     * 业务与字段说明：读取 {@code teacherId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml}（按教师精确筛选及读写映射）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.teacher_id} 字段。</li>
     *     <li>返回流向：返回教师 ID 字符串给持久层筛选或接口返回。</li>
     * </ul>
     *
     * @return 接待教师ID，未分配时可能为 {@code null}
     */
    public String getTeacherId() { return teacherId; }

    /**
     * 设置接待/对接教师ID
     * <p>
     * 业务与字段说明：写入 {@code teacherId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中。</li>
     * </ul>
     *
     * @param teacherId 接待/对接教师ID
     */
    public void setTeacherId(String teacherId) { this.teacherId = teacherId; }

    /**
     * 获取对接教师姓名
     * <p>
     * 业务与字段说明：读取 {@code teacherName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验）、{@code DoupiRecruitAppointmentMapper.xml}、Excel 导出及前端序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.teacher_name} 字段。</li>
     *     <li>返回流向：返回教师姓名字符串给前端展示或导出表格。</li>
     * </ul>
     *
     * @return 对接教师姓名，未分配时可能为 {@code null}
     */
    public String getTeacherName() { return teacherName; }

    /**
     * 设置对接教师姓名
     * <p>
     * 业务与字段说明：写入 {@code teacherName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部教师姓名属性。</li>
     * </ul>
     *
     * @param teacherName 对接教师姓名
     */
    public void setTeacherName(String teacherName) { this.teacherName = teacherName; }

    /**
     * 获取核销到校时间
     * <p>
     * 业务与字段说明：读取 {@code verifyTime} 属性值；无事务、权限或参数校验注解，不抛出异常；未核销前该字段为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code MessageHandler#handle}（拼装核销完成时间通知）、{@code DoupiRecruitAppointmentMapper.xml}、Excel 导出及 Jackson 序列化（格式化为 {@code yyyy-MM-dd HH:mm:ss}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.verify_time} 字段。</li>
     *     <li>返回流向：返回核销 {@link Date} 实例给消息组件、前端或 Excel 导出器。</li>
     * </ul>
     *
     * @return 核销到校时间，未核销时可能为 {@code null}
     */
    public Date getVerifyTime() { return verifyTime; }

    /**
     * 设置核销到校时间
     * <p>
     * 业务与字段说明：写入 {@code verifyTime} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code DoupiRecruitAppointmentResult} 映射及 Spring MVC 日期反序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中。</li>
     * </ul>
     *
     * @param verifyTime 核销到校时间 {@link Date}
     */
    public void setVerifyTime(Date verifyTime) { this.verifyTime = verifyTime; }

    /**
     * 获取现场核销操作人
     * <p>
     * 业务与字段说明：读取 {@code verifier} 属性值；无事务、权限或参数校验注解，不抛出异常；未核销时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitAppointmentMapper.xml} 及前端详情响应 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.verifier} 字段。</li>
     *     <li>返回流向：返回核销人姓名或账号字符串给接口调用方。</li>
     * </ul>
     *
     * @return 核销人标识或姓名，未核销时可能为 {@code null}
     */
    public String getVerifier() { return verifier; }

    /**
     * 设置现场核销操作人
     * <p>
     * 业务与字段说明：写入 {@code verifier} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code DoupiRecruitAppointmentResult} 映射及 Spring MVC 参数绑定。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部核销人字段。</li>
     * </ul>
     *
     * @param verifier 核销人名称或账号
     */
    public void setVerifier(String verifier) { this.verifier = verifier; }

    /**
     * 获取家长备注/诉求（覆写 {@link BaseEntity#getRemark()}）
     * <p>
     * 业务与字段说明：读取子类自身声明的 {@code remark} 属性，明确代表家长提交的访校诉求而非基类通用备注；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（不可变校验，防止后台办理接口篡改家长原始诉求）、{@code DoupiRecruitAppointmentMapper.xml} 及 Jackson 序列化。</li>
     *     <li>内部依赖：无（直接返回子类成员变量 {@code remark}）。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.remark} 字段。</li>
     *     <li>返回流向：返回家长备注字符串给校验逻辑或接口响应。</li>
     * </ul>
     *
     * @return 家长备注/诉求，未填写时可能为 {@code null}
     */
    @Override
    public String getRemark() { return remark; }

    /**
     * 设置家长备注/诉求（覆写 {@link BaseEntity#setRemark(String)}）
     * <p>
     * 业务与字段说明：写入子类自身的 {@code remark} 属性，确保与 {@code getRemark()} 操作同一成员字段；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code DoupiRecruitAppointmentResult} 映射及 Spring MVC 参数反序列化。</li>
     *     <li>内部依赖：无（直接写入子类成员变量 {@code remark}）。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中。</li>
     * </ul>
     *
     * @param remark 家长备注/诉求文本
     */
    @Override
    public void setRemark(String remark) { this.remark = remark; }

    /**
     * 获取校方审核/办理备注
     * <p>
     * 业务与字段说明：读取 {@code auditRemark} 属性值；无事务、权限或参数校验注解，不抛出异常；未办理前通常为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code RecruitLegacyWriteService#update}（读取并校验长度不超过 500 字符后写入审计记录）、{@code DoupiRecruitAppointmentMapper.xml} 及 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_appointment.audit_remark} 字段。</li>
     *     <li>返回流向：返回校方审核备注字符串给服务层办理流程或前端详情展示。</li>
     * </ul>
     *
     * @return 审核备注，未填写时可能为 {@code null}
     */
    public String getAuditRemark() { return auditRemark; }

    /**
     * 设置校方审核/办理备注
     * <p>
     * 业务与字段说明：写入 {@code auditRemark} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常（长度约束在 {@code RecruitLegacyWriteService#update} 中校验）。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化（{@code DoupiRecruitAppointmentController#edit}）与 MyBatis {@code DoupiRecruitAppointmentResult} 映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供审核办理服务读取。</li>
     * </ul>
     *
     * @param auditRemark 校方审核或办理备注
     */
    public void setAuditRemark(String auditRemark) { this.auditRemark = auditRemark; }
}
