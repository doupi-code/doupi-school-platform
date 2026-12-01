package com.doupi.edu.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 教职工档案领域实体对象（分层：Entity/Domain/DTO/VO）
 * <p>
 * 所属模块：教务管理模块（{@code doupi-edu}）。
 * 核心职责：封装教职工基础档案信息、任教维度信息（年级/班级/科目）以及新建教职工时的角色分配传参，
 * 同时兼具查询条件载体、列表/详情返回实体、Excel 导出数据模型与 OCR/印刷业务的教职工匹配模型职责。
 * </p>
 * <p>
 * 持久化映射说明：历史代码生成注释中曾标记为 {@code edu_teacher}，但在当前系统实现中，
 * {@code EduTeacherMapper.xml} 直接复用系统用户主表 {@code sys_user} 进行增删改查，
 * 查询时左连接部门表 {@code sys_dept} 获取部门名称（{@code dept}），
 * 并通过 {@code sys_user_role} 与 {@code sys_role} 过滤角色标识为
 * {@code teacher}、{@code teacher_recruit}、{@code admin_staff} 的有效教职工记录。
 * </p>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link BaseEntity}：提供 {@link java.io.Serializable} 序列化支持及通用审计字段
 *         （{@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime}、{@code remark}、{@code params}）。</li>
 *     <li>{@link Excel}：标注 Excel 导入导出列头映射，供 {@code ExcelUtil<EduTeacher>} 反射生成导出表格。</li>
 *     <li>Jackson {@code @JsonDeserialize} 与 {@code SysUser.StringOrArrayDeserializer}：
 *         兼容前端传入 JSON 字符串数组或逗号分隔字符串反序列化为 {@code classIds}。</li>
 *     <li>Apache Commons Lang3 {@link ToStringBuilder}、{@link ToStringStyle}：
 *         用于 {@link #toString()} 的多行结构化日志输出。</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ol>
 *     <li>教职工档案管理：支撑管理后台教职工列表分页查询、条件筛选、详情查看、新增（含自动分配角色）、编辑与 Excel 导出。</li>
 *     <li>文印登记联动：新增/修改印刷登记时根据 {@code teacherId} 反查教职工档案，自动补全申请教师姓名、默认任教年级与首个任教班级。</li>
 *     <li>OCR 与聊天记录智能预填：在微信截图识别与聊天记录结构化解析阶段，加载全量教职工列表匹配发送人/称谓并回填教师、年级与学科信息。</li>
 * </ol>
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.edu.EduTeacherController}：作为 {@code /edu/teacher} 下
 *                 {@code list}、{@code export}、{@code getInfo}、{@code add}、{@code edit} 接口的请求入参绑定对象、导出模型及响应数据载体。</li>
 *             <li>{@code com.doupi.edu.service.IEduTeacherService} / {@code com.doupi.edu.service.impl.EduTeacherServiceImpl}：
 *                 教职工档案查询、新增（联动写入 {@code sys_user_role}）、修改业务处理。</li>
 *             <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}：
 *                 {@code doInsertEduPrintRecord} 与 {@code updateEduPrintRecord} 中查询教师档案以补全领用人姓名、年级及首个班级 ID。</li>
 *             <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl}：
 *                 {@code getTeachers}、{@code matchTeachersForTasks}、{@code findUniqueMatchingTeacher} 中拉取教职工集合并执行发送人唯一匹配。</li>
 *             <li>{@code com.doupi.edu.service.impl.ocr.EduPrintIntentExtractor}：
 *                 {@code extract}、{@code matchTeacher}、{@code fillMatchedTeacher} 中执行教师全名/姓氏+学科匹配及任务槽位预填。</li>
 *             <li>{@code com.doupi.edu.OcrParseTest}：单元测试中构造 Mock 教职工数据以验证 OCR 及微信聊天记录解析逻辑。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与交互：
 *         <ul>
 *             <li>继承自 {@code com.doupi.common.core.domain.BaseEntity}；注解依赖 {@code com.doupi.common.annotation.Excel}
 *                 及 {@code com.doupi.common.core.domain.entity.SysUser.StringOrArrayDeserializer}。</li>
 *             <li>通过 {@code com.doupi.edu.mapper.EduTeacherMapper} 及 {@code EduTeacherMapper.xml}
 *                 与 MySQL 数据库表 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role} 交互。</li>
 *         </ul>
 *     </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public class EduTeacher extends BaseEntity
{
    /** Java 序列化版本号（固定为 1L，避免类结构微调导致分布式缓存或会话反序列化不兼容） */
    // 显式声明 serialVersionUID，与父类 BaseEntity 保持一致，防止 JVM 自动计算导致跨版本反序列化失败
    private static final long serialVersionUID = 1L;

    /**
     * 教师ID（主键标识）
     * <p>
     * 数据库映射：对应 {@code sys_user.user_id}（查询别名为 {@code teacher_id}）。
     * 新增教职工时由 MyBatis {@code useGeneratedKeys="true"} 自动回填自增主键，供后续分配用户角色使用。
     * 字典/约束：正整数自增主键；新增请求可为空，修改请求必填。
     * </p>
     */
    private Long teacherId;

    /**
     * 教师姓名（展示名称）
     * <p>
     * 数据库映射：对应 {@code sys_user.nick_name}（查询别名为 {@code teacher_name}）。
     * 查询行为：列表查询使用模糊匹配（{@code like concat('%', #{teacherName}, '%')}）。
     * Excel 映射：导出列名为「教师姓名」。
     * </p>
     */
    @Excel(name = "教师姓名")
    private String teacherName;

    /**
     * 所属部门名称
     * <p>
     * 数据库映射：查询时通过 {@code left join sys_dept d on u.dept_id = d.dept_id} 映射自 {@code sys_dept.dept_name}；
     * 新增记录时在 {@code EduTeacherMapper.xml#insertEduTeacher} 中暂存至 {@code sys_user.remark}；
     * 修改接口 {@code updateEduTeacher} 不更新该字段。
     * 查询行为：列表查询按 {@code d.dept_name} 模糊匹配。
     * Excel 映射：导出列名为「所属部门」。
     * </p>
     */
    @Excel(name = "所属部门")
    private String dept;

    /**
     * 任教年级
     * <p>
     * 数据库映射：对应 {@code sys_user.grade}。
     * 取值说明：年级中文名称（如「高一」「高二」「高三」「初一」等），列表查询为精确等值匹配。
     * 业务用途：用于印刷登记和 OCR 识别命中教师后自动补全默认年级。
     * Excel 映射：导出列名为「任教年级」。
     * </p>
     */
    @Excel(name = "任教年级")
    private String grade;

    /**
     * 任教班级 ID 集合
     * <p>
     * 数据库映射：对应 {@code sys_user.class_ids}，库内以英文逗号分隔存储多个班级主键（如 {@code "101,102"}）。
     * 反序列化说明：使用 {@code SysUser.StringOrArrayDeserializer}，支持前端多选组件直接提交 JSON 数组
     * （自动去除空白项并以逗号拼接），同时兼容直接提交逗号分隔字符串。
     * 业务用途：文印登记未显式指定班级时，{@code EduPrintRecordServiceImpl} 取其逗号分隔后的首个班级 ID 自动补全。
     * Excel 映射：导出列名为「任教班级」。
     * </p>
     */
    @Excel(name = "任教班级")
    // 复用 SysUser 的反序列化器，兼容前端多选框传 JSON 数组（["101","102"]）或纯逗号串（"101,102"）两种入参形态
    @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = com.doupi.common.core.domain.entity.SysUser.StringOrArrayDeserializer.class)
    private String classIds;

    /**
     * 任教科目
     * <p>
     * 数据库映射：对应 {@code sys_user.subject}。
     * 取值说明：学科名称（如「语文」「数学」「英语」「物理」等），列表查询使用模糊匹配。
     * 业务用途：OCR 解析遇到同姓多教师时结合上下文学科进一步消歧，并在唯一命中后自动回填任务学科。
     * Excel 映射：导出列名为「任教科目」。
     * </p>
     */
    @Excel(name = "任教科目")
    private String subject;

    /**
     * 联系电话（手机号码）
     * <p>
     * 数据库映射：对应 {@code sys_user.phonenumber}（查询别名为 {@code phone}）。
     * 查询行为：列表查询使用模糊匹配。
     * Excel 映射：导出列名为「联系电话」。
     * </p>
     */
    @Excel(name = "联系电话")
    private String phone;

    /**
     * 删除标志（逻辑删除状态位）
     * <p>
     * 数据库映射：对应 {@code sys_user.del_flag}。
     * 字典/枚举值：{@code "0"} = 存在（正常有效），{@code "2"} = 已删除（逻辑删除）。
     * 列表查询固定过滤 {@code del_flag = '0'}；新增时由服务层及 SQL 置为 {@code "0"}；删除操作更新为 {@code "2"}。
     * </p>
     */
    private String delFlag;

    /**
     * 人员类型（前端传入，用于新建时分配角色：1任课老师 2行政人员），不持久化
     * <p>
     * 数据库映射：无对应数据库字段（非持久化业务扩展入参）。
     * 字典/枚举值：{@code "1"} = 任课老师（对应系统角色 {@code role_id = 4L}），
     * {@code "2"} = 行政人员（对应系统角色 {@code role_id = 6L}）；其他值或 {@code null} 不触发默认角色映射。
     * 优先级说明：在 {@code EduTeacherServiceImpl.insertEduTeacher} 中仅当 {@link #roleIds} 为 {@code null} 时生效。
     * </p>
     */
    private String teacherType;

    /**
     * 角色ID数组（前端传入，用于新建时分配角色），不持久化
     * <p>
     * 数据库映射：无对应数据库列；在新增教职工事务中拆分写入用户角色关联表 {@code sys_user_role}。
     * 优先级说明：若前端显式传入非空 {@code roleIds}，则优先按该数组批量写入 {@code sys_user_role}，
     * 不再根据 {@link #teacherType} 推导默认角色。
     * </p>
     */
    private Long[] roleIds;

    /**
     * 设置教师主键 ID。
     * <p>
     * 逻辑说明：直接将入参赋值给成员变量 {@link #teacherId}，不做额外校验或转换。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null}（例如新增前未生成主键或作为空查询条件），不抛出异常；
     * 实体对象为可变 POJO，多线程并发修改同一实例需由调用方保证线程安全。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code PUT /edu/teacher} 绑定参数时调用；MyBatis 在 {@code EduTeacherMapper.xml} 的
     *         {@code selectEduTeacherList}、{@code selectEduTeacherByTeacherId} 结果集映射及
     *         {@code insertEduTeacher} 主键回填（{@code keyProperty="teacherId"}）时反射调用；
     *         {@code OcrParseTest.getMockedService} 构造测试样本时调用。</li>
     *     <li>内部依赖：无其他方法调用，仅更新实例字段 {@code this.teacherId}。</li>
     *     <li>下游交互：间接对应数据库字段 {@code sys_user.user_id}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更状态存储于当前 {@link EduTeacher} 实例中。</li>
     * </ul>
     * </p>
     *
     * @param teacherId 教师主键 ID（对应 {@code sys_user.user_id}），可为 {@code null}
     */
    public void setTeacherId(Long teacherId) 
    {
        this.teacherId = teacherId;
    }

    /**
     * 获取教师主键 ID。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #teacherId} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未赋值时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code POST /edu/teacher} → {@code EduTeacherController.add} → {@code EduTeacherServiceImpl.insertEduTeacher}（读取自增回填的主键以写入 {@code sys_user_role.user_id}）；</li>
     *             <li>{@code PUT /edu/teacher} → {@code EduTeacherController.edit} → {@code EduTeacherServiceImpl.updateEduTeacher} → {@code EduTeacherMapper.updateEduTeacher}（作为 SQL {@code WHERE user_id = #{teacherId}} 条件）；</li>
     *             <li>{@code GET /edu/teacher/list} / {@code GET /edu/teacher/{teacherId}} 响应序列化（Jackson）；</li>
     *             <li>{@code EduOcrServiceImpl.matchTeachersForTasks} 与 {@code EduPrintIntentExtractor.fillMatchedTeacher}（回填 OCR 任务的 {@code teacherId}）；</li>
     *             <li>本类 {@link #toString()}。</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：映射自数据库表 {@code sys_user.user_id}，并用于写入 {@code sys_user_role.user_id}。</li>
     *     <li>返回流向：返回至 Service 层角色绑定逻辑、OCR 结果对象、MyBatis SQL 参数或 JSON 响应体。</li>
     * </ul>
     * </p>
     *
     * @return 教师主键 ID（对应 {@code sys_user.user_id}），未设置时为 {@code null}
     */
    public Long getTeacherId() 
    {
        return teacherId;
    }

    /**
     * 设置教师姓名。
     * <p>
     * 逻辑说明：将入参赋值给成员变量 {@link #teacherName}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空字符串（列表查询时表示不按姓名筛选），不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code POST /edu/teacher}、{@code PUT /edu/teacher} 参数绑定时调用；
     *         MyBatis 结果集映射（{@code EduTeacherResult}）将 {@code sys_user.nick_name} 写入本字段；
     *         {@code OcrParseTest.getMockedService} 构造测试教师数据时调用。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：后续持久化对应 {@code sys_user.nick_name}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param teacherName 教师姓名（对应 {@code sys_user.nick_name}），可为 {@code null}
     */
    public void setTeacherName(String teacherName) 
    {
        this.teacherName = teacherName;
    }

    /**
     * 获取教师姓名。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #teacherName} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未赋值时返回 {@code null}，调用方进行匹配或展示前应判空（如 {@code StringUtils.isNotEmpty}），本方法不抛异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code EduTeacherController.list/export/getInfo/add/edit} → {@code EduTeacherServiceImpl} → {@code EduTeacherMapper}（SQL 查询过滤与写入 {@code sys_user.nick_name}、Excel 导出及 JSON 响应）；</li>
     *             <li>{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord/updateEduPrintRecord}（获取教师姓名作为耗材出库单领用人 {@code receiver}）；</li>
     *             <li>{@code EduOcrServiceImpl.matchTeachersForTasks/findUniqueMatchingTeacher}（精确及包含匹配聊天发送人并回填任务教师姓名）；</li>
     *             <li>{@code EduPrintIntentExtractor.matchTeacher/fillMatchedTeacher}（全名精确匹配、姓氏模糊匹配及回填任务教师姓名）；</li>
     *             <li>本类 {@link #toString()}。</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库表 {@code sys_user.nick_name}。</li>
     *     <li>返回流向：流向前端表格展示、Excel 导出单元格、印刷出库单领用人字段及 OCR 预填结果。</li>
     * </ul>
     * </p>
     *
     * @return 教师姓名（对应 {@code sys_user.nick_name}），未设置时为 {@code null}
     */
    public String getTeacherName() 
    {
        return teacherName;
    }

    /**
     * 设置教职工所属部门名称。
     * <p>
     * 逻辑说明：直接赋值至成员变量 {@link #dept}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空字符串，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code POST /edu/teacher} 绑定参数时调用；MyBatis 查询结果集映射（{@code EduTeacherResult}）
     *         将 {@code sys_dept.dept_name} 别名列 {@code dept} 写入本字段。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：查询时对应 {@code sys_dept.dept_name}，新增时对应 {@code sys_user.remark}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param dept 所属部门名称，可为 {@code null}
     */
    public void setDept(String dept) 
    {
        this.dept = dept;
    }

    /**
     * 获取教职工所属部门名称。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #dept} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：当 {@code sys_user.dept_id} 未关联有效部门时查询结果可能为 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code GET /edu/teacher/{teacherId}}、{@code POST /edu/teacher} 经由 {@code EduTeacherController} →
     *         {@code EduTeacherServiceImpl} → {@code EduTeacherMapper}（SQL 条件过滤、新增写入 {@code sys_user.remark}、
     *         {@code ExcelUtil} 导出及 JSON 序列化）；本类 {@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：查询来源为 {@code sys_dept.dept_name}，新增写入 {@code sys_user.remark}。</li>
     *     <li>返回流向：返回至前端列表/详情展示、Excel 导出文件或 MyBatis SQL 参数绑定。</li>
     * </ul>
     * </p>
     *
     * @return 所属部门名称，未关联或未设置时为 {@code null}
     */
    public String getDept() 
    {
        return dept;
    }

    /**
     * 设置任教年级。
     * <p>
     * 逻辑说明：直接将入参赋值给成员变量 {@link #grade}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空字符串（行政人员通常无任教年级），不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code POST /edu/teacher}、{@code PUT /edu/teacher} 参数绑定时调用；
     *         MyBatis 结果集映射将 {@code sys_user.grade} 写入本字段；
     *         {@code OcrParseTest.getMockedService} 构造 Mock 教师时调用。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化对应 {@code sys_user.grade}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param grade 任教年级（如「高一」「高三」），可为 {@code null}
     */
    public void setGrade(String grade) 
    {
        this.grade = grade;
    }

    /**
     * 获取任教年级。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #grade} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未配置任教年级时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code EduTeacherController} 全量读写/导出接口 → {@code EduTeacherServiceImpl} → {@code EduTeacherMapper}（SQL 等值筛选、写入 {@code sys_user.grade}、Excel 导出与 JSON 响应）；</li>
     *             <li>{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}（印刷登记未填年级时从教师档案自动补全）；</li>
     *             <li>{@code EduOcrServiceImpl.matchTeachersForTasks} 与 {@code EduPrintIntentExtractor.fillMatchedTeacher}（OCR 匹配教师后自动补全任务年级）；</li>
     *             <li>本类 {@link #toString()}。</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code sys_user.grade}。</li>
     *     <li>返回流向：流向前端展示、Excel 导出、印刷登记默认年级字段及 OCR 解析任务项。</li>
     * </ul>
     * </p>
     *
     * @return 任教年级，未设置时为 {@code null}
     */
    public String getGrade() 
    {
        return grade;
    }

    /**
     * 设置任教班级 ID 集合字符串。
     * <p>
     * 逻辑说明：直接将入参赋值给成员变量 {@link #classIds}。当通过 JSON 请求体反序列化时，
     * Jackson 会先经 {@code SysUser.StringOrArrayDeserializer} 将数组转换为英文逗号分隔字符串后再注入。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空字符串，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code POST /edu/teacher}、{@code PUT /edu/teacher} 绑定参数时调用；
     *         MyBatis 结果集映射将 {@code sys_user.class_ids} 写入本字段。</li>
     *     <li>内部依赖：反序列化阶段依赖 {@code SysUser.StringOrArrayDeserializer}；方法体内无其他依赖。</li>
     *     <li>下游交互：持久化对应 {@code sys_user.class_ids}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param classIds 任教班级 ID 集合（英文逗号分隔字符串，如 {@code "101,102"}），可为 {@code null}
     */
    public void setClassIds(String classIds) 
    {
        this.classIds = classIds;
    }

    /**
     * 获取任教班级 ID 集合字符串。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #classIds} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未配置任教班级时返回 {@code null}；调用方拆分逗号解析数字 ID 时需自行处理非数字异常（如 {@code EduPrintRecordServiceImpl} 已做 try-catch 兜底），本方法不抛异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code EduTeacherController} 查询/导出/新增/修改接口 → {@code EduTeacherServiceImpl} → {@code EduTeacherMapper}（SQL 等值过滤、写入 {@code sys_user.class_ids}、Excel 导出及 JSON 响应）；</li>
     *             <li>{@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}（印刷登记未指定班级时取逗号分隔首个班级 ID 解析为默认 {@code classId}）；</li>
     *             <li>本类 {@link #toString()}。</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code sys_user.class_ids}。</li>
     *     <li>返回流向：流向前端表单回显、Excel 导出及印刷登记的默认班级推导逻辑。</li>
     * </ul>
     * </p>
     *
     * @return 逗号分隔的任教班级 ID 字符串，未设置时为 {@code null}
     */
    public String getClassIds() 
    {
        return classIds;
    }

    /**
     * 设置任教科目。
     * <p>
     * 逻辑说明：直接将入参赋值给成员变量 {@link #subject}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空字符串（行政人员可为空），不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code POST /edu/teacher}、{@code PUT /edu/teacher} 绑定参数时调用；
     *         MyBatis 结果集映射将 {@code sys_user.subject} 写入本字段；
     *         {@code OcrParseTest.getMockedService} 构造测试数据时调用。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化对应 {@code sys_user.subject}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param subject 任教科目（如「语文」「数学」「英语」），可为 {@code null}
     */
    public void setSubject(String subject) 
    {
        this.subject = subject;
    }

    /**
     * 获取任教科目。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #subject} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未配置任教科目时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <ul>
     *             <li>{@code EduTeacherController} 查询/导出/新增/修改接口 → {@code EduTeacherServiceImpl} → {@code EduTeacherMapper}（SQL 模糊筛选、写入 {@code sys_user.subject}、Excel 导出及 JSON 响应）；</li>
     *             <li>{@code EduOcrServiceImpl.matchTeachersForTasks}（唯一匹配教师后自动补全任务学科）；</li>
     *             <li>{@code EduPrintIntentExtractor.matchTeacher}（同姓多教师时按学科筛选消歧）与 {@code fillMatchedTeacher}（自动补全解析结果学科）；</li>
     *             <li>本类 {@link #toString()}。</li>
     *         </ul>
     *     </li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code sys_user.subject}。</li>
     *     <li>返回流向：流向前端表格展示、Excel 导出及 OCR 印刷意图解析的学科消歧与预填。</li>
     * </ul>
     * </p>
     *
     * @return 任教科目，未设置时为 {@code null}
     */
    public String getSubject() 
    {
        return subject;
    }

    /**
     * 设置联系电话。
     * <p>
     * 逻辑说明：直接将入参赋值给成员变量 {@link #phone}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空字符串，格式长度约束依赖前端及数据库字段 {@code sys_user.phonenumber}，本方法不抛异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：Spring MVC / Jackson 在 {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、
     *         {@code POST /edu/teacher}、{@code PUT /edu/teacher} 绑定参数时调用；
     *         MyBatis 结果集映射将 {@code sys_user.phonenumber} 别名列 {@code phone} 写入本字段。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化对应 {@code sys_user.phonenumber}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param phone 联系电话（对应 {@code sys_user.phonenumber}），可为 {@code null}
     */
    public void setPhone(String phone) 
    {
        this.phone = phone;
    }

    /**
     * 获取联系电话。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #phone} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未填写联系电话时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code EduTeacherController.list/export/getInfo/add/edit} →
     *         {@code EduTeacherServiceImpl} → {@code EduTeacherMapper}（SQL 模糊筛选、写入 {@code sys_user.phonenumber}、
     *         {@code ExcelUtil} 导出及 JSON 响应序列化）；本类 {@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code sys_user.phonenumber}。</li>
     *     <li>返回流向：流向前端档案展示、Excel 导出文件及数据库写入参数。</li>
     * </ul>
     * </p>
     *
     * @return 联系电话（对应 {@code sys_user.phonenumber}），未设置时为 {@code null}
     */
    public String getPhone() 
    {
        return phone;
    }

    /**
     * 设置逻辑删除标志。
     * <p>
     * 逻辑说明：直接将入参赋值给成员变量 {@link #delFlag}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：字典约定 {@code "0"} 为存在、{@code "2"} 为已删除；允许传入 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/teacher} → {@code EduTeacherController.add} →
     *         {@code EduTeacherServiceImpl.insertEduTeacher}（显式调用 {@code setDelFlag("0")} 初始化有效状态）；
     *         MyBatis 查询结果集映射（{@code EduTeacherResult}）将 {@code sys_user.del_flag} 写入本字段。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应数据库字段 {@code sys_user.del_flag}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param delFlag 删除标志（{@code "0"}=存在，{@code "2"}=删除），可为 {@code null}
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #delFlag} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：未赋值时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /edu/teacher/list}、{@code GET /edu/teacher/{teacherId}} 响应 JSON 序列化（Jackson）；
     *         本类 {@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：映射自数据库字段 {@code sys_user.del_flag}。</li>
     *     <li>返回流向：返回至接口响应 JSON 或日志字符串。</li>
     * </ul>
     * </p>
     *
     * @return 删除标志（{@code "0"}=存在，{@code "2"}=删除），未设置时为 {@code null}
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 设置人员类型（非持久化传参，仅新建教职工分配默认角色时使用）。
     * <p>
     * 逻辑说明：直接将前端传入的人员类型编码赋值给成员变量 {@link #teacherType}。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：合法业务枚举为 {@code "1"}（任课老师）与 {@code "2"}（行政人员）；
     * 允许传入 {@code null} 或其他值（服务层仅识别 {@code "1"}/{@code "2"}，其余值不分配默认角色），不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/teacher} → {@code EduTeacherController.add}（Jackson 反序列化请求体 JSON 时注入）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：不直接落库，仅在内存实体中流转至 {@code EduTeacherServiceImpl.insertEduTeacher}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param teacherType 人员类型（{@code "1"}=任课老师，{@code "2"}=行政人员），可为 {@code null}
     */
    public void setTeacherType(String teacherType) 
    {
        this.teacherType = teacherType;
    }

    /**
     * 获取人员类型（非持久化传参）。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #teacherType} 的当前值。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：查询数据库返回的实体此字段恒为 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/teacher} → {@code EduTeacherController.add} →
     *         {@code EduTeacherServiceImpl.insertEduTeacher}（当 {@code roleIds == null} 时，
     *         按 {@code "1" -> role_id=4L}、{@code "2" -> role_id=6L} 推导待分配角色）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：间接决定写入 {@code sys_user_role} 表的默认角色 ID。</li>
     *     <li>返回流向：返回至 {@code EduTeacherServiceImpl.insertEduTeacher} 角色推导分支。</li>
     * </ul>
     * </p>
     *
     * @return 人员类型编码（{@code "1"}=任课老师，{@code "2"}=行政人员），未传入或查询场景为 {@code null}
     */
    public String getTeacherType() 
    {
        return teacherType;
    }

    /**
     * 设置待分配的系统角色 ID 数组（非持久化传参，仅新建教职工时使用）。
     * <p>
     * 逻辑说明：直接将入参数组引用赋值给成员变量 {@link #roleIds}（浅拷贝引用）。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：允许传入 {@code null} 或空数组；传入非空数组时将覆盖 {@link #teacherType} 的默认角色映射逻辑，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/teacher} → {@code EduTeacherController.add}（Jackson 反序列化请求体 JSON 时注入）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：不直接写入 {@code sys_user}，在 {@code EduTeacherServiceImpl.insertEduTeacher} 中批量写入 {@code sys_user_role}。</li>
     *     <li>返回流向：无返回值（{@code void}），更新当前实例状态。</li>
     * </ul>
     * </p>
     *
     * @param roleIds 角色主键 ID 数组（对应 {@code sys_role.role_id}），可为 {@code null}
     */
    public void setRoleIds(Long[] roleIds) 
    {
        this.roleIds = roleIds;
    }

    /**
     * 获取待分配的系统角色 ID 数组（非持久化传参）。
     * <p>
     * 逻辑说明：直接返回成员变量 {@link #roleIds} 的当前引用。
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：查询接口返回的实体此字段为 {@code null}，不抛出异常。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /edu/teacher} → {@code EduTeacherController.add} →
     *         {@code EduTeacherServiceImpl.insertEduTeacher}（读取角色数组并组装 {@code SysUserRole} 列表，
     *         调用 {@code sysUserRoleMapper.batchUserRole} 写入 {@code sys_user_role}）。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：最终写入数据库关联表 {@code sys_user_role}。</li>
     *     <li>返回流向：返回至 {@code EduTeacherServiceImpl.insertEduTeacher} 角色批量落库流程。</li>
     * </ul>
     * </p>
     *
     * @return 角色主键 ID 数组，未传入或查询场景为 {@code null}
     */
    public Long[] getRoleIds() 
    {
        return roleIds;
    }

    /**
     * 将教职工档案实体格式化为多行可读字符串，用于日志排查与调试输出。
     * <p>
     * 业务步骤：
     * <ol>
     *     <li>以 {@link ToStringStyle#MULTI_LINE_STYLE} 创建 {@link ToStringBuilder} 实例；</li>
     *     <li>按顺序拼接全部持久化核心字段（{@code teacherId}、{@code teacherName}、{@code dept}、{@code grade}、
     *         {@code classIds}、{@code subject}、{@code phone}）、父类审计字段（{@code createBy}、{@code createTime}、
     *         {@code updateBy}、{@code updateTime}）以及逻辑删除标志（{@code delFlag}）；</li>
     *     <li>生成完整字符串返回。</li>
     * </ol>
     * 事务/权限/校验：无 {@code @Transactional}、无权限注解、无参数校验注解。
     * 异常与边界：各字段为 {@code null} 时由 {@link ToStringBuilder} 安全输出 {@code <null>}，不抛出异常；
     * 刻意未输出非持久化临时入参 {@code teacherType} 与 {@code roleIds}，聚焦持久化档案快照。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：日志框架（SLF4J/Logback）、调试器或任意打印 {@link EduTeacher} 实例的调用方。</li>
     *     <li>内部依赖：调用本类各持久化字段 Getter、父类 {@link BaseEntity} 审计字段 Getter，
     *         以及 {@link ToStringBuilder#append(String, Object)} 与 {@link ToStringBuilder#toString()}。</li>
     *     <li>下游交互：无数据库或外部服务调用。</li>
     *     <li>返回流向：返回格式化后的对象描述字符串给调用方用于日志记录或控制台输出。</li>
     * </ul>
     * </p>
     *
     * @return 包含教职工档案持久化字段与审计字段的多行格式字符串，永不为 {@code null}
     */
    @Override
    public String toString() {
        // 使用 Apache Commons Lang3 多行风格统一输出所有持久化字段与父类审计字段，便于排查问题；临时传参 teacherType/roleIds 不纳入快照
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("teacherId", getTeacherId())
            .append("teacherName", getTeacherName())
            .append("dept", getDept())
            .append("grade", getGrade())
            .append("classIds", getClassIds())
            .append("subject", getSubject())
            .append("phone", getPhone())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
