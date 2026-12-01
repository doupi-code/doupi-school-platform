package com.doupi.edu.mapper;

import java.util.List;
import com.doupi.edu.domain.EduTeacher;

/**
 * 教职工档案 Mapper 接口
 * <p>
 * 所属分层：Mapper（持久层 / 数据访问层），隶属于 {@code doupi-edu} 教务管理模块，
 * 对应 MyBatis 映射文件 {@code classpath:mapper/edu/EduTeacherMapper.xml}。<br>
 * 核心职责：以系统基础用户表 {@code sys_user} 为底层存储载体，结合部门表 {@code sys_dept} 及角色体系
 * （{@code sys_user_role} / {@code sys_role}）实现校园教职工档案的查询、新建、更新与逻辑删除。<br>
 * 整体功能定位：统一教务业务与系统账号体系中的教职工人员数据源，避免额外维护独立教师表导致账号与人员信息割裂；
 * 同时向上支撑教职工管理、文印申请教师匹配与名称补全、以及微信/OCR 聊天解析时的教师姓名自动识别。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 映射引擎：通过 XML 动态 SQL 将 {@code sys_user} 与 {@code sys_dept} 字段别名为 {@link EduTeacher} 属性</li>
 *   <li>PageHelper 6.1.1：在 {@code EduTeacherController#list} 开启分页后对 {@code selectEduTeacherList} 执行物理分页</li>
 *   <li>领域实体：{@link EduTeacher}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 适用于管理后台“教职工管理”页面的档案维护与导出，班级/物资/文印/招生/出库等业务的教师下拉选择器数据源，
 * 以及文印登记与 OCR 解析时依据教师 ID 反查或依据全量教师名单模糊匹配教师身份。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduTeacherServiceImpl}（承接 {@code EduTeacherController} 的 {@code /edu/teacher/**} 全部增删改查及导出接口）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（在新增与修改印刷登记时调用 {@code selectEduTeacherByTeacherId} 补全教师姓名、年级及首个任教班级）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl}（在 OCR 截图、纯文本及微信结构化消息解析时调用 {@code selectEduTeacherList} 加载教师库用于姓名自动匹配）</li>
 *       <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest} 与 {@code com.doupi.edu.OcrParseTest}（单元测试通过动态代理 Mock 本接口）</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML：{@code doupi-edu/src/main/resources/mapper/edu/EduTeacherMapper.xml}</li>
 *       <li>底层数据表：主表 {@code sys_user}（将 {@code user_id} 映射为 {@code teacher_id}、{@code nick_name} 映射为 {@code teacher_name}、{@code phonenumber} 映射为 {@code phone}）、
 *           左连部门表 {@code sys_dept}、列表角色过滤表 {@code sys_user_role} 与 {@code sys_role}</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 * @date 2026-09-25
 */
// 本 Mapper 底层直接复用 sys_user 统一人员主表（非独立 edu_teacher 物理表），通过角色过滤区分教职工与系统其他用户
public interface EduTeacherMapper 
{
    /**
     * 根据主键 ID 查询单个教职工档案详情
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>左连 {@code sys_user} 与 {@code sys_dept}，将用户 ID、昵称、部门名、年级、班级 ID 串、任教学科及手机号别名为 {@link EduTeacher} 字段；</li>
     *   <li>按 {@code u.user_id = #{teacherId}} 精确查询单条记录。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：Mapper 无注解；跨业务（如印刷登记新增/修改）调用时运行在外层事务中，详情查询无事务；</li>
     *   <li>权限与参数校验：由 Controller 与 Service 负责。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>注意 XML 中本查询未追加 {@code u.del_flag = '0'} 与角色过滤条件，因此传入已逻辑删除教师的历史 {@code teacherId} 仍可查出快照信息（有利于历史文印单回显，但调用方如需区分在职状态应留意 {@code delFlag}）；</li>
     *   <li>当 {@code teacherId} 为 {@code null} 或库中无此用户 ID 时返回 {@code null}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/teacher/{teacherId}}（{@code EduTeacherController#getInfo} → {@code EduTeacherServiceImpl#selectEduTeacherByTeacherId}）</li>
     *       <li>{@code POST /edu/record} / {@code /batch}（{@code EduPrintRecordServiceImpl#doInsertEduPrintRecord}）</li>
     *       <li>{@code PUT /edu/record}（{@code EduPrintRecordServiceImpl#updateEduPrintRecord}）</li>
     *       <li>{@code EduPrintExtraPaperAndWechatImportTest}</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML 语句 {@code EduTeacherMapper.selectEduTeacherByTeacherId}（复用 {@code selectEduTeacherVo}）</li>
     *   <li>下游交互：MySQL 表 {@code sys_user} LEFT JOIN {@code sys_dept}</li>
     *   <li>返回流向：返回 {@link EduTeacher} 至管理后台表单回显，或供文印业务自动补全申请人姓名、年级与默认班级</li>
     * </ul>
     * </p>
     *
     * @param teacherId 教职工主键 ID（对应 {@code sys_user.user_id}）
     * @return 匹配的 {@link EduTeacher} 对象；未找到时返回 {@code null}
     */
    public EduTeacher selectEduTeacherByTeacherId(Long teacherId);

    /**
     * 按多条件动态查询有效教职工档案列表
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>左连 {@code sys_user} 与 {@code sys_dept}，固定限定 {@code u.del_flag = '0'}；</li>
     *   <li>通过 {@code EXISTS} 子查询关联 {@code sys_user_role} 与 {@code sys_role}，仅筛选拥有
     *       {@code 'teacher'}（任课老师）、{@code 'teacher_recruit'}（招生老师）或 {@code 'admin_staff'}（行政人员）角色的人员；</li>
     *   <li>动态匹配主键、姓名模糊、部门名称模糊、年级精确、班级串精确、学科模糊及手机号模糊条件，按 {@code u.user_id asc} 升序返回。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无事务（只读查询）；</li>
     *   <li>分页说明：仅当 {@code EduTeacherController#list} 调用 {@code startPage()} 时触发 PageHelper 分页；导出及 OCR 匹配全量加载时不分页。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>无任何角色或角色不在指定 {@code role_key} 集合中的系统用户不会出现在结果中；</li>
     *   <li>入参为空对象时返回全量有效教职工；无匹配记录时返回空集合 {@code []}；</li>
     *   <li>注意 {@code EduOcrServiceImpl#loadTeachersSafely} 调用本方法时捕获所有异常并降级返回空列表，确保即使查库失败也不阻断 OCR 主流程。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/teacher/list} 与 {@code POST /edu/teacher/export}（{@code EduTeacherController#list} / {@code export} → {@code EduTeacherServiceImpl#selectEduTeacherList}）</li>
     *       <li>{@code POST /edu/record/ocr-parse} / {@code /text-parse} / {@code /structured-parse}（{@code EduOcrServiceImpl#loadTeachersSafely}）</li>
     *       <li>{@code OcrParseTest}</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML 语句 {@code EduTeacherMapper.selectEduTeacherList}</li>
     *   <li>下游交互：MySQL 表 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}</li>
     *   <li>返回流向：返回 {@link EduTeacher} 列表至 Controller 分页/导出/下拉选框，或至 OCR 解析器匹配微信发送人教师身份</li>
     * </ul>
     * </p>
     *
     * @param eduTeacher 查询条件对象 {@link EduTeacher}，支持 {@code teacherId}、{@code teacherName}、{@code dept}、{@code grade}、{@code classIds}、{@code subject}、{@code phone}
     * @return 符合角色与过滤条件的在职 {@link EduTeacher} 集合（无数据返回空 {@link List}）
     */
    public List<EduTeacher> selectEduTeacherList(EduTeacher eduTeacher);

    /**
     * 新增教职工档案（写入 {@code sys_user} 并回填自增主键）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>向 {@code sys_user} 插入一条默认状态正常（{@code status = '0'}）、未删除（{@code del_flag = '0'}）的用户记录：
     *       登录名自动生成为 {@code concat('tea_', unix_timestamp())}，密码写入预设 BCrypt 密文，部门字段暂存入 {@code remark}；</li>
     *   <li>同步写入姓名（{@code nick_name}）、年级、班级 ID 串、学科、手机号与创建信息；</li>
     *   <li>通过 {@code useGeneratedKeys="true" keyProperty="teacherId"} 回填自增 {@code user_id} 至 {@code eduTeacher.teacherId}，
     *       供 {@code EduTeacherServiceImpl#insertEduTeacher} 紧接着向 {@code sys_user_role} 分配角色。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：运行在 {@code EduTeacherServiceImpl#insertEduTeacher} 的 {@code @Transactional} 事务内，保障用户主表与角色表原子落库。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>由于默认登录名依赖秒级 {@code unix_timestamp()}，同一秒内并发连续新增可能触发 {@code sys_user.user_name} 唯一索引冲突（{@code DuplicateKeyException}）；</li>
     *   <li>本方法仅插入主表记录而不写 {@code sys_user_role}，若 Service 层也未补写角色，新插入人员将无法被 {@link #selectEduTeacherList} 查询到。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/teacher}（{@code EduTeacherController#add} → {@code EduTeacherServiceImpl#insertEduTeacher}）</li>
     *   <li>内部依赖：XML 语句 {@code EduTeacherMapper.insertEduTeacher}</li>
     *   <li>下游交互：MySQL 表 {@code sys_user}</li>
     *   <li>返回流向：返回插入行数并回填 {@code teacherId} 至 {@code EduTeacherServiceImpl#insertEduTeacher} 继续执行角色绑定</li>
     * </ul>
     * </p>
     *
     * @param eduTeacher 待新增的教职工实体 {@link EduTeacher}
     * @return 数据库受影响行数（正常插入返回 {@code 1}）
     */
    public int insertEduTeacher(EduTeacher eduTeacher);

    /**
     * 修改教职工档案基本信息
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>按 {@code user_id = #{teacherId}} 匹配 {@code sys_user} 目标用户；</li>
     *   <li>动态更新非空的姓名（{@code nick_name}）、年级（{@code grade}）、任教班级（{@code class_ids}）、学科（{@code subject}）、
     *       联系电话（{@code phonenumber}）、更新人（{@code update_by}），并固定刷新 {@code update_time = sysdate()}。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无显式 {@code @Transactional}（单表 {@code UPDATE} 语句原子执行）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>若 {@code teacherId} 为 {@code null} 或库中无匹配记录，返回受影响行数 {@code 0}；</li>
     *   <li>注意 XML 更新语句未包含 {@code dept}/{@code dept_id}，故本接口不修改用户所属部门及角色关系。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/teacher}（{@code EduTeacherController#edit} → {@code EduTeacherServiceImpl#updateEduTeacher}）</li>
     *   <li>内部依赖：XML 语句 {@code EduTeacherMapper.updateEduTeacher}</li>
     *   <li>下游交互：MySQL 表 {@code sys_user}</li>
     *   <li>返回流向：返回受影响行数至 {@code EduTeacherServiceImpl#updateEduTeacher} 并经 {@code Controller#toAjax} 响应前端</li>
     * </ul>
     * </p>
     *
     * @param eduTeacher 包含主键 {@code teacherId} 及待修改信息的 {@link EduTeacher} 实体
     * @return 数据库受影响行数（正常更新返回 {@code 1}，未匹配记录时为 {@code 0}）
     */
    public int updateEduTeacher(EduTeacher eduTeacher);

    /**
     * 逻辑删除单个教职工档案（将 {@code sys_user.del_flag} 置为 {@code '2'}）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>执行 {@code update sys_user set del_flag = '2', update_time = sysdate() where user_id = #{teacherId}}；</li>
     *   <li>保留人员基础记录不物理删除，以确保历史班级班主任、文印登记等业务关联外键可正常回溯。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无显式 {@code @Transactional}（单表语句级原子更新）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>主键不存在时返回 {@code 0}；未限定原 {@code del_flag = '0'}，重复删除仍可能刷新 {@code update_time} 并返回 {@code 1}。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code EduTeacherServiceImpl#deleteEduTeacherByTeacherId}（供 Service 层按单 ID 删除教职工时调用，当前 Controller 统一走批量删除入口）</li>
     *   <li>内部依赖：XML 语句 {@code EduTeacherMapper.deleteEduTeacherByTeacherId}</li>
     *   <li>下游交互：MySQL 表 {@code sys_user}</li>
     *   <li>返回流向：返回受影响行数至 {@code EduTeacherServiceImpl#deleteEduTeacherByTeacherId}</li>
     * </ul>
     * </p>
     *
     * @param teacherId 待逻辑删除的教职工主键 ID（对应 {@code sys_user.user_id}）
     * @return 数据库受影响行数（命中记录为 {@code 1}，不存在时为 {@code 0}）
     */
    public int deleteEduTeacherByTeacherId(Long teacherId);

    /**
     * 批量逻辑删除教职工档案（将 {@code sys_user.del_flag} 批量置为 {@code '2'}）
     * <p>
     * 核心逻辑步骤：
     * <ol>
     *   <li>通过 MyBatis {@code <foreach>} 展开主键数组生成 {@code WHERE user_id IN (...)}；</li>
     *   <li>批量将对应用户的 {@code del_flag} 更新为 {@code '2'} 并同步刷新 {@code update_time = sysdate()}。</li>
     * </ol>
     * </p>
     * <p>
     * 横切属性说明：
     * <ul>
     *   <li>事务：无显式 {@code @Transactional}（单条批量 {@code UPDATE} 语句原子执行）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>传入 {@code null} 或空数组时 {@code IN ()} 会导致 SQL 语法异常，调用前需确保至少包含一个主键 ID；</li>
     *   <li>因为采用逻辑删除，历史文印或教务记录仍可通过主键回溯到教师姓名。</li>
     * </ul>
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/teacher/{teacherIds}}（{@code EduTeacherController#remove} → {@code EduTeacherServiceImpl#deleteEduTeacherByTeacherIds}）</li>
     *   <li>内部依赖：XML 语句 {@code EduTeacherMapper.deleteEduTeacherByTeacherIds}</li>
     *   <li>下游交互：MySQL 表 {@code sys_user}</li>
     *   <li>返回流向：返回批量更新受影响行数至 {@code EduTeacherServiceImpl#deleteEduTeacherByTeacherIds}，最终经 {@code Controller#toAjax} 响应前端</li>
     * </ul>
     * </p>
     *
     * @param teacherIds 待逻辑删除的教职工主键 ID 数组（非空且长度大于 0，对应 {@code sys_user.user_id}）
     * @return 数据库受影响行数
     */
    public int deleteEduTeacherByTeacherIds(Long[] teacherIds);
}
