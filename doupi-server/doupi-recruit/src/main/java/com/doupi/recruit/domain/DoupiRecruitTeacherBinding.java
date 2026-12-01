package com.doupi.recruit.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 教师招生绑定实体对象（映射数据库表 {@code doupi_recruit_teacher_binding}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据模型层 / 持久化映射实体）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>承载普通教师与招生主管之间的归属绑定关系及审批流转状态，用于记录绑定申请、审批状态、审批意见及审批时间。</li>
 *     <li>同时服务于管理后台的绑定列表查询/审核/解除操作，以及微信小程序端教师发起绑定申请与查询绑定状态。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link BaseEntity}：平台通用实体基类，提供 {@code createTime} 等公共基础属性。</li>
 *     <li>{@link Excel}：平台 POI 表格导出注解，标注教师、招生主管、状态及审批意见等导出列。</li>
 *     <li>{@link JsonFormat}：Jackson 时间格式化注解，将 {@code auditTime} 统一格式化为 {@code yyyy-MM-dd HH:mm:ss}。</li>
 *     <li>{@link Date}：JDK 日期时间类型，承载绑定记录的审批时间。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于管理后台审核与维护教师招生归属关系，以及微信教师端提交绑定申请、查询当前是否已绑定招生主管。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code DoupiRecruitBindingController}（{@code /recruit/binding}、{@code /recruit/teacherBinding} 下的列表查询、详情、新增、修改、删除及 {@code /audit} 审核接口）。</li>
 *             <li>{@code BindingHandler}（{@code binding.submitBindRequest}、{@code binding.getMyBindRequestStatus}、{@code binding.status} 动作）构造并写入/读取绑定状态。</li>
 *             <li>{@code IDoupiRecruitTeacherBindingService} 及其实现类 {@code DoupiRecruitTeacherBindingServiceImpl}（含 {@code auditBinding} 审核方法）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与映射：
 *         <ul>
 *             <li>{@code DoupiRecruitTeacherBindingMapper} 接口及 {@code DoupiRecruitTeacherBindingMapper.xml}（resultMap {@code DoupiRecruitTeacherBindingResult}）。</li>
 *             <li>底层数据库表：{@code doupi_recruit_teacher_binding}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class DoupiRecruitTeacherBinding extends BaseEntity
{
    /** Java 序列化版本UID，确保实体序列化及跨模块传输时的结构兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 绑定记录主键ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.binding_id}（自增主键，新增入库时由 MyBatis {@code useGeneratedKeys="true"} 自动回填）
     */
    private Long bindingId;

    /**
     * 教师用户标识/ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.teacher_id}；用于按教师标识查询最新一条绑定记录（{@code selectDoupiRecruitTeacherBindingByTeacherId}）。
     */
    private String teacherId;

    /**
     * 教师姓名
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.teacher_name}；支持通过 {@link Excel} 导出列“教师姓名”，列表查询支持模糊匹配。
     */
    @Excel(name = "教师姓名")
    private String teacherName;

    /**
     * 教师手机号
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.teacher_phone}；支持通过 {@link Excel} 导出列“教师手机号”，列表查询支持模糊匹配。
     */
    @Excel(name = "教师手机号")
    private String teacherPhone;

    /**
     * 招生主管ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.director_id}；用于按招生主管精确筛选下属教师绑定记录。
     */
    private String directorId;

    /**
     * 招生主管姓名
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.director_name}；支持通过 {@link Excel} 导出列“招生主管”，列表查询支持模糊匹配。
     */
    @Excel(name = "招生主管")
    private String directorName;

    /**
     * 绑定审核状态
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.status}；支持通过 {@link Excel} 导出列“状态”，列表查询支持精确过滤。
     * <br>字典/枚举值说明：
     * <ul>
     *     <li>{@code PENDING}：待审核</li>
     *     <li>{@code APPROVED}：已通过（{@code BindingHandler} 中据此判断 {@code isBound = true}）</li>
     *     <li>{@code REJECTED}：已驳回</li>
     * </ul>
     */
    @Excel(name = "状态")
    private String status;

    /**
     * 审批意见备注
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.audit_remark}；支持通过 {@link Excel} 导出列“审批意见”。
     */
    @Excel(name = "审批意见")
    private String auditRemark;

    /**
     * 审批时间
     * <p>
     * 对应数据库字段：{@code doupi_recruit_teacher_binding.audit_time}；通过 {@link JsonFormat} 序列化为 {@code yyyy-MM-dd HH:mm:ss} 格式字符串，在 {@code DoupiRecruitTeacherBindingServiceImpl#auditBinding} 审核时写入当前时间。
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date auditTime;

    /**
     * 获取绑定记录主键ID
     * <p>
     * 业务与字段说明：读取 {@code bindingId} 属性值；无事务、权限或参数校验注解，不抛出异常；新构造尚未入库的对象返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（{@code updateDoupiRecruitTeacherBinding} 主键条件绑定）及 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code doupi_recruit_teacher_binding.binding_id}。</li>
     *     <li>返回流向：返回 {@link Long} 类型绑定主键给控制层或持久层。</li>
     * </ul>
     *
     * @return 绑定主键ID，未入库时可能为 {@code null}
     */
    public Long getBindingId() { return bindingId; }

    /**
     * 设置绑定记录主键ID
     * <p>
     * 业务与字段说明：写入 {@code bindingId} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code DoupiRecruitTeacherBindingResult} 映射（含新增自增主键回填）及 Spring MVC JSON 反序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于更新或定位绑定记录。</li>
     * </ul>
     *
     * @param bindingId 绑定主键ID
     */
    public void setBindingId(Long bindingId) { this.bindingId = bindingId; }

    /**
     * 获取教师用户标识/ID
     * <p>
     * 业务与字段说明：读取 {@code teacherId} 属性值；无事务、权限或参数校验注解，不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（新增非空字段拼接）及业务层/前端展示。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.teacher_id} 字段。</li>
     *     <li>返回流向：返回教师 ID 字符串给持久层或调用方。</li>
     * </ul>
     *
     * @return 教师用户标识/ID，未赋值时可能为 {@code null}
     */
    public String getTeacherId() { return teacherId; }

    /**
     * 设置教师用户标识/ID
     * <p>
     * 业务与字段说明：写入 {@code teacherId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}（{@code binding.submitBindRequest}）、Spring MVC 参数绑定及 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存至实体供新增持久化使用。</li>
     * </ul>
     *
     * @param teacherId 教师用户标识/ID
     */
    public void setTeacherId(String teacherId) { this.teacherId = teacherId; }

    /**
     * 获取教师姓名
     * <p>
     * 业务与字段说明：读取 {@code teacherName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（列表模糊检索及新增 SQL）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.teacher_name} 字段。</li>
     *     <li>返回流向：返回教师姓名字符串给查询构建或接口响应。</li>
     * </ul>
     *
     * @return 教师姓名，未设置时可能为 {@code null}
     */
    public String getTeacherName() { return teacherName; }

    /**
     * 设置教师姓名
     * <p>
     * 业务与字段说明：写入 {@code teacherName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}、Spring MVC 请求绑定及 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于条件过滤或数据库新增。</li>
     * </ul>
     *
     * @param teacherName 教师姓名
     */
    public void setTeacherName(String teacherName) { this.teacherName = teacherName; }

    /**
     * 获取教师手机号
     * <p>
     * 业务与字段说明：读取 {@code teacherPhone} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（列表模糊过滤、新增字段绑定）及前端序列化、Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.teacher_phone} 字段。</li>
     *     <li>返回流向：返回教师手机号字符串给持久层或视图响应。</li>
     * </ul>
     *
     * @return 教师手机号，未设置时可能为 {@code null}
     */
    public String getTeacherPhone() { return teacherPhone; }

    /**
     * 设置教师手机号
     * <p>
     * 业务与字段说明：写入 {@code teacherPhone} 属性值；无事务、权限或参数校验注解，不抛出异常；本方法不校验手机号格式。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，供查询或插入持久化使用。</li>
     * </ul>
     *
     * @param teacherPhone 教师手机号
     */
    public void setTeacherPhone(String teacherPhone) { this.teacherPhone = teacherPhone; }

    /**
     * 获取招生主管ID
     * <p>
     * 业务与字段说明：读取 {@code directorId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（列表精确查询、新增字段绑定）与 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.director_id} 字段。</li>
     *     <li>返回流向：返回招生主管 ID 字符串给持久层或调用方。</li>
     * </ul>
     *
     * @return 招生主管ID，未设置时可能为 {@code null}
     */
    public String getDirectorId() { return directorId; }

    /**
     * 设置招生主管ID
     * <p>
     * 业务与字段说明：写入 {@code directorId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于条件过滤或绑定记录插入。</li>
     * </ul>
     *
     * @param directorId 招生主管ID
     */
    public void setDirectorId(String directorId) { this.directorId = directorId; }

    /**
     * 获取招生主管姓名
     * <p>
     * 业务与字段说明：读取 {@code directorName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（列表模糊过滤、新增插入）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.director_name} 字段。</li>
     *     <li>返回流向：返回招生主管姓名字符串给上层或视图响应。</li>
     * </ul>
     *
     * @return 招生主管姓名，未设置时可能为 {@code null}
     */
    public String getDirectorName() { return directorName; }

    /**
     * 设置招生主管姓名
     * <p>
     * 业务与字段说明：写入 {@code directorName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}、Spring MVC 参数绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存到实体中供持久层读写。</li>
     * </ul>
     *
     * @param directorName 招生主管姓名
     */
    public void setDirectorName(String directorName) { this.directorName = directorName; }

    /**
     * 获取绑定审核状态
     * <p>
     * 业务与字段说明：读取 {@code status} 属性值（典型值 {@code PENDING}/{@code APPROVED}/{@code REJECTED}）；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code BindingHandler#handle}（判断 {@code isBound}）、{@code DoupiRecruitTeacherBindingMapper.xml}（列表过滤与增改 SQL）及前端序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.status} 字段。</li>
     *     <li>返回流向：返回审核状态字符串用于业务分支判断与接口返回。</li>
     * </ul>
     *
     * @return 审核状态（{@code PENDING}-待审核 {@code APPROVED}-已通过 {@code REJECTED}-已驳回），未设置时可能为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置绑定审核状态
     * <p>
     * 业务与字段说明：写入 {@code status} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingServiceImpl#auditBinding}、{@code BindingHandler#handle}、Spring MVC 请求绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，供数据库新增或审核更新落库。</li>
     * </ul>
     *
     * @param status 审核状态枚举字符串（如 {@code PENDING}、{@code APPROVED}、{@code REJECTED}）
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取审批意见备注
     * <p>
     * 业务与字段说明：读取 {@code auditRemark} 属性值；无事务、权限或参数校验注解，不抛出异常；未填写审核意见时可能返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（增改 SQL 动态列拼接）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.audit_remark} 字段。</li>
     *     <li>返回流向：返回审批意见文本给接口响应或持久化层。</li>
     * </ul>
     *
     * @return 审批意见备注，未填写时可能为 {@code null}
     */
    public String getAuditRemark() { return auditRemark; }

    /**
     * 设置审批意见备注
     * <p>
     * 业务与字段说明：写入 {@code auditRemark} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingServiceImpl#auditBinding}、Spring MVC 请求体绑定及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中待审核更新持久化。</li>
     * </ul>
     *
     * @param auditRemark 审批意见备注，可为 {@code null}
     */
    public void setAuditRemark(String auditRemark) { this.auditRemark = auditRemark; }

    /**
     * 获取审批时间
     * <p>
     * 业务与字段说明：读取 {@code auditTime} 属性值；无事务、权限或参数校验注解，不抛出异常；待审核记录该字段通常为 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingMapper.xml}（新增/更新非 {@code null} 拼接）与 Jackson 序列化（按 {@code yyyy-MM-dd HH:mm:ss} 格式输出）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_teacher_binding.audit_time} 字段。</li>
     *     <li>返回流向：返回审批 {@link Date} 对象给展示层或持久化层。</li>
     * </ul>
     *
     * @return 审批时间 {@link Date}，尚未审批时可能为 {@code null}
     */
    public Date getAuditTime() { return auditTime; }

    /**
     * 设置审批时间
     * <p>
     * 业务与字段说明：写入 {@code auditTime} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitTeacherBindingServiceImpl#auditBinding}（写入当前系统时间）、Spring MVC 反序列化及 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于更新审核时间字段并持久化。</li>
     * </ul>
     *
     * @param auditTime 审批时间，可为 {@code null}
     */
    public void setAuditTime(Date auditTime) { this.auditTime = auditTime; }
}
