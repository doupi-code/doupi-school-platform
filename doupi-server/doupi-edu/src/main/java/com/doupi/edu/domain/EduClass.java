package com.doupi.edu.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 班级档案实体对象（映射数据库表 {@code edu_class}）
 * <p>
 * 所属模块：教务管理模块（{@code doupi-edu}）<br>
 * 所属分层：{@code Entity/Domain/DTO/VO}（领域实体 / 数据传输承载对象）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *     <li>承载学校行政教学班级的核心档案信息（所属年级、班级名称、在校人数、班主任关联及逻辑删除标识）；</li>
 *     <li>支撑后台教务管理端的班级档案维护、同年级重名校验与 Excel 导出；</li>
 *     <li>支撑数字化校园大屏的班级数量、总学生人数、分年级班级/人数分布及平均班额等核心 KPI 实时聚合；</li>
 *     <li>作为文印登记与本地 OCR 微信聊天截图意图解析的班级基础主数据，用于班级自动匹配与年级回填。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖组件与基类：
 * <ul>
 *     <li>继承 {@link BaseEntity}：复用通用审计字段（{@code createBy}/{@code create_by}、{@code createTime}/{@code create_time}、
 *         {@code updateBy}/{@code update_by}、{@code updateTime}/{@code update_time}）及序列化能力；</li>
 *     <li>注解 {@link Excel}：配合 {@code ExcelUtil} 实现班级档案列表的 Excel 导出列映射；</li>
 *     <li>Apache Commons Lang3 {@link ToStringBuilder} / {@link ToStringStyle}：提供多行格式化调试输出。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.edu.EduClassController}（班级管理接口 {@code /edu/class}：列表分页、导出、详情、新增、修改、删除）；</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（大屏数据接口 {@code /screen/data}、{@code /screen/stream} 中 {@code buildScreenDataMap} 统计班级与学生规模）；</li>
 *             <li>{@code com.doupi.edu.service.IEduClassService} / {@code com.doupi.edu.service.impl.EduClassServiceImpl}（班级 CRUD 与同年级班级名称唯一性校验 {@code checkGradeClassNameUnique}）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（{@code doInsertEduPrintRecord} 按 {@code classId} 回填文印记录的 {@code className} 与 {@code grade}）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl}（{@code getClasses} 加载班级档案库）与 {@code com.doupi.edu.service.impl.ocr.EduPrintIntentExtractor}（{@code matchClass} 从聊天文本匹配系统班级）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>{@code com.doupi.edu.mapper.EduClassMapper} 及 {@code EduClassMapper.xml}（执行 {@code edu_class} 表的查询、写入与逻辑删除 SQL）；</li>
 *             <li>{@code com.doupi.common.core.domain.BaseEntity}（提供序列化及审计基类属性）；</li>
 *             <li>{@code com.doupi.common.annotation.Excel} 与 {@code org.apache.commons.lang3.builder.ToStringBuilder}。</li>
 *         </ul>
 *     </li>
 * </ul>
 * </p>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class EduClass extends BaseEntity
{
    // 显式固定序列化版本号，避免实体结构微调导致缓存或 RPC 反序列化不兼容
    private static final long serialVersionUID = 1L;

    /**
     * 班级主键 ID
     * <p>
     * 对应数据库字段：{@code edu_class.class_id}（BIGINT，自增主键）<br>
     * 业务说明：唯一标识一个教学班级；新增时由数据库自增并通过 MyBatis {@code useGeneratedKeys} 回填，
     * 同时作为文印登记、OCR 识别结果及教师授课班级的关联标识。
     * </p>
     */
    private Long classId;

    /**
     * 所属年级
     * <p>
     * 对应数据库字段：{@code edu_class.grade}<br>
     * 业务说明：如“高一”“高二”“高三”等年级名称；与 {@link #className} 在 {@code EduClassServiceImpl.checkGradeClassNameUnique}
     * 中联合做同年级内班级名称唯一性校验；在列表查询中按精确等值过滤。
     * </p>
     */
    @Excel(name = "年级")
    private String grade;

    /**
     * 班级名称
     * <p>
     * 对应数据库字段：{@code edu_class.class_name}<br>
     * 业务说明：如“高三1班”“1班”等教学班名；后台列表查询支持模糊匹配，同时作为 {@code EduPrintIntentExtractor.matchClass}
     * 解析微信聊天文本中的班级归属时的比对基准。
     * </p>
     */
    @Excel(name = "班级名称")
    private String className;

    /**
     * 班级在校人数
     * <p>
     * 对应数据库字段：{@code edu_class.student_num}<br>
     * 业务说明：记录该班级当前学生总人数；大屏 {@code DoupiScreenController.buildScreenDataMap} 会汇总所有正常班级的该字段，
     * 用于计算全校学生总数、分年级人数、平均班额及师生比。
     * </p>
     */
    @Excel(name = "班级人数")
    private Long studentNum;

    /**
     * 班主任教师 ID
     * <p>
     * 对应数据库字段：{@code edu_class.head_teacher_id}<br>
     * 业务说明：关联教职工/教师档案主键 ID，用于后台维护与关系绑定（不导出至 Excel 表格）。
     * </p>
     */
    private Long headTeacherId;

    /**
     * 班主任姓名
     * <p>
     * 对应数据库字段：{@code edu_class.head_teacher}<br>
     * 业务说明：冗余存储班主任显示姓名，便于班级列表直接展示、模糊查询及 Excel 导出，减少关联查表开销。
     * </p>
     */
    @Excel(name = "班主任")
    private String headTeacher;

    /**
     * 逻辑删除标志
     * <p>
     * 对应数据库字段：{@code edu_class.del_flag}<br>
     * 字典值说明：{@code "0"} = 正常存在（新增时由 Service 自动设为 {@code "0"}，列表查询默认仅查 {@code del_flag = '0'}），
     * {@code "2"} = 已逻辑删除（由 {@code deleteEduClassByClassId} / {@code deleteEduClassByClassIds} 置为 {@code '2'}，保留历史关联外键完整性）。
     * </p>
     */
    private String delFlag;

    /**
     * 设置班主任教师 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（表示暂未指定班主任），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化（{@code POST/PUT /edu/class}）、MyBatis {@code EduClassResult} 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #headTeacherId} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_class.head_teacher_id}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param headTeacherId 班主任教师主键 ID，可为 {@code null}
     */
    public void setHeadTeacherId(Long headTeacherId) 
    {
        this.headTeacherId = headTeacherId;
    }

    /**
     * 获取班主任教师 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未绑定班主任时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code insertEduClass} / {@code updateEduClass} 参数读取、Jackson JSON 序列化、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #headTeacherId} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.head_teacher_id}。</li>
     *     <li>返回流向：返回至管理后台前端表单编辑页或持久化 SQL 参数。</li>
     * </ul>
     * </p>
     *
     * @return 班主任教师主键 ID；未赋值时为 {@code null}
     */
    public Long getHeadTeacherId() 
    {
        return headTeacherId;
    }

    /**
     * 设置班主任姓名
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询场景表示不按班主任姓名过滤；修改场景若非空则覆盖更新），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化（{@code /edu/class} 接口）、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #headTeacher} 字段）。</li>
     *     <li>下游交互：写入 {@code edu_class.head_teacher} 或作为列表模糊查询条件。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param headTeacher 班主任姓名，可为 {@code null}
     */
    public void setHeadTeacher(String headTeacher) 
    {
        this.headTeacher = headTeacher;
    }

    /**
     * 获取班主任姓名
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduClassMapper.xml} 动态查询与持久化参数读取、{@code ExcelUtil} 导出、Jackson 序列化、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #headTeacher} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.head_teacher}。</li>
     *     <li>返回流向：输出至前端班级档案表格及导出 Excel 文件。</li>
     * </ul>
     * </p>
     *
     * @return 班主任姓名；未赋值时为 {@code null}
     */
    public String getHeadTeacher() 
    {
        return headTeacher;
    }

    /**
     * 设置班级主键 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（新增场景下由数据库自增生成），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化（{@code PUT /edu/class}）、MyBatis 结果映射与 {@code insertEduClass} 自增主键回填。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #classId} 字段）。</li>
     *     <li>下游交互：用于 {@code updateEduClass} 定位 {@code edu_class.class_id} 及唯一性校验排除自身记录。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param classId 班级主键 ID，可为 {@code null}
     */
    public void setClassId(Long classId) 
    {
        this.classId = classId;
    }

    /**
     * 获取班级主键 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未入库持久化前返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduClassServiceImpl.checkGradeClassNameUnique}、{@code DoupiScreenController.buildScreenDataMap}、
     *         {@code EduPrintIntentExtractor.matchClass}、MyBatis 更新条件读取、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #classId} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.class_id}。</li>
     *     <li>返回流向：传递给大屏班级明细、OCR 识别结果 {@code EduPrintOcrResult.classId} 及管理端接口响应。</li>
     * </ul>
     * </p>
     *
     * @return 班级主键 ID；未赋值时为 {@code null}
     */
    public Long getClassId() 
    {
        return classId;
    }

    /**
     * 设置所属年级
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时不按年级过滤；新增/修改时为空会跳过同年级重名校验），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化、{@code EduClassServiceImpl.checkGradeClassNameUnique}（构造查询对象）、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #grade} 字段）。</li>
     *     <li>下游交互：写入或过滤 {@code edu_class.grade}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param grade 所属年级名称，可为 {@code null}
     */
    public void setGrade(String grade) 
    {
        this.grade = grade;
    }

    /**
     * 获取所属年级
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，调用方在大屏统计中会兜底归类为“未分年级”，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduClassServiceImpl.checkGradeClassNameUnique}、{@code DoupiScreenController.buildScreenDataMap}、
     *         {@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、{@code EduPrintIntentExtractor.matchClass}、{@code ExcelUtil} 导出、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #grade} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.grade}。</li>
     *     <li>返回流向：流向大屏年级聚合数据、文印记录年级自动补全、OCR 班级匹配过滤及接口/Excel 输出。</li>
     * </ul>
     * </p>
     *
     * @return 所属年级名称；未赋值时为 {@code null}
     */
    public String getGrade() 
    {
        return grade;
    }

    /**
     * 设置班级名称
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时不按班级名过滤），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化、{@code EduClassServiceImpl.checkGradeClassNameUnique}、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #className} 字段）。</li>
     *     <li>下游交互：写入或模糊查询 {@code edu_class.class_name}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param className 班级名称，可为 {@code null}
     */
    public void setClassName(String className) 
    {
        this.className = className;
    }

    /**
     * 获取班级名称
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduClassServiceImpl.checkGradeClassNameUnique}、{@code DoupiScreenController.buildScreenDataMap}、
     *         {@code EduPrintRecordServiceImpl.doInsertEduPrintRecord}、{@code EduPrintIntentExtractor.matchClass}、{@code ExcelUtil} 导出、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #className} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.class_name}。</li>
     *     <li>返回流向：流向文印记录班级名回填、OCR 班级槽位识别、大屏班级列表及后台管理页面。</li>
     * </ul>
     * </p>
     *
     * @return 班级名称；未赋值时为 {@code null}
     */
    public String getClassName() 
    {
        return className;
    }

    /**
     * 设置班级在校人数
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，建议传入非负整数，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化、MyBatis {@code EduClassResult} 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #studentNum} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_class.student_num} 或作为列表等值查询条件。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param studentNum 班级人数，可为 {@code null}
     */
    public void setStudentNum(Long studentNum) 
    {
        this.studentNum = studentNum;
    }

    /**
     * 获取班级在校人数
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，大屏汇总时会将其按 {@code 0L} 兜底累加，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}、MyBatis SQL 参数读取、{@code ExcelUtil} 导出、Jackson 序列化、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #studentNum} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.student_num}。</li>
     *     <li>返回流向：参与大屏全校学生数、平均班额、师生比计算，并输出至前端与 Excel。</li>
     * </ul>
     * </p>
     *
     * @return 班级人数；未赋值时为 {@code null}
     */
    public Long getStudentNum() 
    {
        return studentNum;
    }

    /**
     * 设置逻辑删除标志
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}；业务约定正常为 {@code "0"}、删除为 {@code "2"}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduClassServiceImpl.insertEduClass}（新增时强制初始化为 {@code "0"}）、MyBatis {@code EduClassResult} 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #delFlag} 字段）。</li>
     *     <li>下游交互：写入 {@code edu_class.del_flag}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param delFlag 逻辑删除标志（{@code "0"} 正常，{@code "2"} 已删除），可为 {@code null}
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code insertEduClass} / {@code updateEduClass} 参数读取、Jackson 序列化、{@link #toString()}。</li>
     *     <li>内部依赖：无（直接读取 {@link #delFlag} 字段）。</li>
     *     <li>下游交互：映射表字段 {@code edu_class.del_flag}。</li>
     *     <li>返回流向：用于数据库持久化字段绑定与日志调试输出。</li>
     * </ul>
     * </p>
     *
     * @return 逻辑删除标志（{@code "0"} 正常，{@code "2"} 已删除）；未赋值时为 {@code null}
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 将当前班级档案实体格式化为多行字符串（包含自身业务字段与父类 {@link BaseEntity} 审计字段）
     * <p>
     * 核心逻辑：借助 Apache Commons Lang3 {@link ToStringBuilder} 配合 {@link ToStringStyle#MULTI_LINE_STYLE}，
     * 依次拼接班级主键、年级、班级名、人数、班主任信息、创建/更新审计信息与逻辑删除标志，便于日志排障与单元测试核对。<br>
     * 事务/权限/校验：无事务、无权限校验、无入参校验。<br>
     * 异常与边界：任意字段为 {@code null} 时由 {@code ToStringBuilder} 安全格式化为 {@code <null>}，不会抛出 {@code NullPointerException}。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：日志框架（SLF4J/Logback）、调试器或操作日志切面隐式调用。</li>
     *     <li>内部依赖：调用本类所有字段 Getter 及父类 {@link BaseEntity} 的 {@code getCreateBy}/{@code getCreateTime}/{@code getUpdateBy}/{@code getUpdateTime}，委托 {@link ToStringBuilder} 拼接。</li>
     *     <li>下游交互：无数据库及外部网络交互。</li>
     *     <li>返回流向：返回完整可读的字符串给日志输出或调试调用方。</li>
     * </ul>
     * </p>
     *
     * @return 多行键值对格式的班级档案实体描述字符串（永不为 {@code null}）
     */
    @Override
    public String toString() {
        // 使用 MULTI_LINE_STYLE 便于在多字段日志打印时逐行比对，并一并输出父类 BaseEntity 审计字段以还原完整持久化快照
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("classId", getClassId())
            .append("grade", getGrade())
            .append("className", getClassName())
            .append("studentNum", getStudentNum())
            .append("headTeacherId", getHeadTeacherId())
            .append("headTeacher", getHeadTeacher())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
