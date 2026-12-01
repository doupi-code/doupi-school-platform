package com.doupi.edu.service;

import java.util.List;
import com.doupi.edu.domain.EduTeacher;

/**
 * 教职工档案 Service 接口（教务人事档案核心业务契约）
 * <p>
 * 所属分层：Service（业务服务接口层，隶属于 {@code doupi-edu} 教务管理模块）
 * <p>
 * 所属模块：教务管理 - 教职工档案子模块（{@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义校园教职工档案信息的标准增删改查业务契约（主键查询、条件列表查询、新增建档并自动分配系统角色、基本信息修改、单条及批量逻辑删除）；</li>
 *   <li>在数据模型上复用平台统一用户表（{@code sys_user}），通过人员类型与角色映射（任课老师、招生老师、行政人员）实现校园人员在教务与系统权限体系中的统一管理。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库（含实现类侧依赖）：
 * <ul>
 *   <li>领域实体：{@link EduTeacher}（教职工档案领域对象，映射 {@code sys_user} 教职工视图字段及 {@code teacherType}/{@code roleIds} 等扩展参数）；</li>
 *   <li>实现层协作组件（{@code EduTeacherServiceImpl}）：Spring {@code @Service} 与 {@code @Transactional}、{@code EduTeacherMapper}、{@code SysUserRoleMapper}、{@code SysUserRole}、{@code DateUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 服务于管理后台「教职工管理」模块日常人员建档、维护与停用清理，同时为班级班主任指定、文印登记申请人选择、教材领用、招生接待核销与仓储领料人等全校各业务模块提供权威教职工名单数据源。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.edu.EduTeacherController}（{@code doupi-admin} 模块，对外提供 {@code /edu/teacher/*} 列表、导出、详情、新增、修改与批量删除接口）；</li>
 *       <li>{@code com.doupi.edu.service.impl.EduTeacherServiceImpl}（本接口在 {@code doupi-edu} 模块中的唯一业务实现类）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系（经由唯一实现类 {@code EduTeacherServiceImpl}）：
 *     <ol>
 *       <li>{@code EduTeacherMapper}（XML 映射 {@code EduTeacherMapper.xml}）：读写 {@code sys_user}（含逻辑删除标志 {@code del_flag}），查询时左连 {@code sys_dept} 并通过 {@code sys_user_role}/{@code sys_role} 过滤教职工/招生/行政角色；</li>
 *       <li>{@code SysUserRoleMapper}：仅在 {@link #insertEduTeacher(EduTeacher)} 新增教职工时批量写入 {@code sys_user_role} 角色关联。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IEduTeacherService 
{
    /**
     * 根据主键 ID 查询单条教职工档案信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收教职工主键 {@code teacherId}（对应 {@code sys_user.user_id}）；</li>
     *   <li>委托 {@code EduTeacherMapper#selectEduTeacherByTeacherId} 联表查询用户基础字段及关联部门名称。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（纯只读查询）；</li>
     *   <li>权限校验：接口层无注解，由上游 {@code EduTeacherController#getInfo} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:query')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>底层 SQL 按主键精确匹配，未额外过滤 {@code del_flag = '0'} 或角色范围；主键不存在时返回 {@code null}；</li>
     *   <li>数据库访问异常透传至全局异常处理器。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduTeacherController#getInfo(Long)}（{@code GET /edu/teacher/{teacherId}}）；</li>
     *   <li>内部依赖：实现类 {@code EduTeacherServiceImpl#selectEduTeacherByTeacherId} 直接透传 Mapper；</li>
     *   <li>下游交互：{@code GET /edu/teacher/{teacherId}} → {@code IEduTeacherService#selectEduTeacherByTeacherId} → {@code EduTeacherMapper#selectEduTeacherByTeacherId} → 查询 {@code sys_user} 左连 {@code sys_dept}；</li>
     *   <li>返回流向：返回 {@link EduTeacher} 实例至控制器封装为 {@code AjaxResult}，供前端编辑弹窗表单回显。</li>
     * </ul>
     * 
     * @param teacherId 教职工档案主键（对应 {@code sys_user.user_id}）
     * @return 匹配的 {@link EduTeacher} 档案对象；未命中时返回 {@code null}
     */
    public EduTeacher selectEduTeacherByTeacherId(Long teacherId);

    /**
     * 按条件查询有效教职工档案列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收查询条件实体 {@code eduTeacher}（支持按 {@code teacherId}、{@code teacherName}、{@code dept}、{@code grade}、{@code classIds}、{@code subject}、{@code phone} 筛选）；</li>
     *   <li>委托 {@code EduTeacherMapper#selectEduTeacherList} 查询 {@code sys_user} 中未删除（{@code del_flag = '0'}）且具备教职工相关角色（{@code teacher}/{@code teacher_recruit}/{@code admin_staff}）的人员列表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及事务（纯只读查询）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduTeacherController#list}（{@code edu:teacher:list}）与 {@code EduTeacherController#export}（{@code edu:teacher:export}）校验权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；</li>
     *   <li>分页说明：配合控制器 {@code startPage()} 使用时由 PageHelper 拦截首条 SQL 执行物理分页；导出场景不开启分页以获取全量数据。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>所有查询字段均为空时返回全量有效教职工；无匹配记录时返回空集合（非 {@code null}）；</li>
     *   <li>数据库异常透传上抛。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduTeacherController#list(EduTeacher)}（{@code GET /edu/teacher/list}）、{@code EduTeacherController#export(HttpServletResponse, EduTeacher)}（{@code POST /edu/teacher/export}）；</li>
     *   <li>内部依赖：实现类 {@code EduTeacherServiceImpl#selectEduTeacherList} 直接委托 Mapper；</li>
     *   <li>下游交互：{@code Controller} → {@code IEduTeacherService#selectEduTeacherList} → {@code EduTeacherMapper#selectEduTeacherList} → 查询 {@code sys_user}（左连 {@code sys_dept}，子查询过滤 {@code sys_user_role}/{@code sys_role}）；</li>
     *   <li>返回流向：返回 {@code List<EduTeacher>}，用于教职工分页表格展示、全校业务下拉选项加载或 Excel 档案导出。</li>
     * </ul>
     * 
     * @param eduTeacher 教职工档案筛选条件载体（所有属性均可选）
     * @return 符合条件的有效 {@link EduTeacher} 列表
     */
    public List<EduTeacher> selectEduTeacherList(EduTeacher eduTeacher);

    /**
     * 新增教职工档案并自动分配系统角色
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>设置默认逻辑删除标记 {@code delFlag = "0"} 及当前创建时间 {@code createTime}；</li>
     *   <li>调用 {@code EduTeacherMapper#insertEduTeacher} 向 {@code sys_user} 插入人员记录（SQL 自动生成 {@code tea_<时间戳>} 账号及默认密码）并回填主键 {@code teacherId}；</li>
     *   <li>若未显式传入 {@code roleIds}，则根据 {@code teacherType} 映射默认角色（{@code "1"} 任课老师 → 角色 ID {@code 4L}；{@code "2"} 行政人员 → 角色 ID {@code 6L}）；</li>
     *   <li>当解析后的 {@code roleIds} 非空时，构建 {@code SysUserRole} 列表并批量写入 {@code sys_user_role}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional}，保证 {@code sys_user} 主表插入与 {@code sys_user_role} 角色关联写入同成同败；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduTeacherController#add} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:add')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>未指定角色：若同时未传 {@code roleIds} 且 {@code teacherType} 不是 {@code "1"}/{@code "2"}，则不写 {@code sys_user_role}，该人员后续不会出现在按角色过滤的教职工列表中；</li>
     *   <li>并发主键/唯一键风险：SQL 使用秒级 {@code unix_timestamp()} 生成默认登录名，极高并发同一秒插入可能触发唯一索引异常（{@code DuplicateKeyException}）并由事务回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduTeacherController#add(EduTeacher)}（{@code POST /edu/teacher}）；</li>
     *   <li>内部依赖：实现类串联 {@code EduTeacherMapper} 与 {@code SysUserRoleMapper}；</li>
     *   <li>下游交互：{@code POST /edu/teacher} → {@code EduTeacherServiceImpl#insertEduTeacher} → {@code EduTeacherMapper#insertEduTeacher}（写 {@code sys_user}）+ {@code SysUserRoleMapper#batchUserRole}（写 {@code sys_user_role}）；</li>
     *   <li>返回流向：返回主表插入受影响行数（正常为 {@code 1}），经控制器 {@code toAjax} 返回前端提示建档结果。</li>
     * </ul>
     * 
     * @param eduTeacher 待新增的教职工档案实体（含姓名、部门、年级、班级、科目、电话及可选 {@code teacherType}/{@code roleIds}）
     * @return 主表插入受影响行数（正常为 {@code 1}）
     */
    public int insertEduTeacher(EduTeacher eduTeacher);

    /**
     * 修改教职工档案基本信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>刷新实体更新时间 {@code updateTime} 为当前时间；</li>
     *   <li>调用 {@code EduTeacherMapper#updateEduTeacher} 按主键 {@code teacherId} 动态更新非空基础字段（姓名、年级、班级 ID 串、科目、手机号、更新人等）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code sys_user} 单句更新）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduTeacherController#edit} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:edit')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>增量更新限制：仅更新传入的非空基本属性，不会变更 {@code dept_id} 或 {@code sys_user_role} 角色关系；</li>
     *   <li>无效主键：{@code teacherId} 为 {@code null} 或不存在时返回 {@code 0}，不抛业务异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduTeacherController#edit(EduTeacher)}（{@code PUT /edu/teacher}）；</li>
     *   <li>内部依赖：实现类刷新时间后委托 {@code EduTeacherMapper}；</li>
     *   <li>下游交互：{@code PUT /edu/teacher} → {@code EduTeacherServiceImpl#updateEduTeacher} → {@code EduTeacherMapper#updateEduTeacher} → 更新 {@code sys_user}；</li>
     *   <li>返回流向：返回更新受影响行数，经控制器 {@code toAjax} 返回前端编辑弹窗。</li>
     * </ul>
     * 
     * @param eduTeacher 待修改的教职工档案实体（须提供有效主键 {@code teacherId}）
     * @return 更新受影响行数（命中为 {@code 1}，未命中为 {@code 0}）
     */
    public int updateEduTeacher(EduTeacher eduTeacher);

    /**
     * 批量逻辑删除教职工档案
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>将待删除主键数组 {@code teacherIds} 透传给 {@code EduTeacherMapper#deleteEduTeacherByTeacherIds}；</li>
     *   <li>执行单条批量 {@code UPDATE sys_user SET del_flag = '2'}，保留历史教学与文印等外键引用完整性。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单条批量 UPDATE 语句自带原子性）；</li>
     *   <li>权限校验：接口层无注解，由 {@code EduTeacherController#remove} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:remove')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>主键均不存在时返回 {@code 0}；若入参为 {@code null} 或空数组可能导致 MyBatis {@code <foreach>} 拼出空 {@code IN ()} 语法错误（常规 HTTP 路径参数不会为空数组）；</li>
     *   <li>采用逻辑删除（{@code del_flag = '2'}），不会物理删除 {@code sys_user} 与 {@code sys_user_role} 数据。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduTeacherController#remove(Long[])}（{@code DELETE /edu/teacher/{teacherIds}}）；</li>
     *   <li>内部依赖：实现类直接透传 {@code EduTeacherMapper}；</li>
     *   <li>下游交互：{@code DELETE /edu/teacher/{teacherIds}} → {@code EduTeacherServiceImpl#deleteEduTeacherByTeacherIds} → {@code EduTeacherMapper#deleteEduTeacherByTeacherIds} → 逻辑更新 {@code sys_user.del_flag = '2'}；</li>
     *   <li>返回流向：返回逻辑删除受影响行数，经控制器 {@code toAjax} 返回前端刷新列表。</li>
     * </ul>
     * 
     * @param teacherIds 需要逻辑删除的教职工档案主键数组（非空数组，对应 {@code sys_user.user_id}）
     * @return 逻辑删除受影响的行数
     */
    public int deleteEduTeacherByTeacherIds(Long[] teacherIds);

    /**
     * 逻辑删除单条教职工档案信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收单个教职工主键 {@code teacherId}；</li>
     *   <li>调用 {@code EduTeacherMapper#deleteEduTeacherByTeacherId} 将对应 {@code sys_user} 记录的 {@code del_flag} 置为 {@code '2'}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表单句 UPDATE）；</li>
     *   <li>权限校验：接口层无注解（当前 Controller 对外统一走批量删除入口 {@link #deleteEduTeacherByTeacherIds(Long[])}，本方法作为标准单条删除契约保留）；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code teacherId} 为 {@code null} 或不存在时更新匹配 0 行，返回 {@code 0}；</li>
     *   <li>数据库异常透传上抛。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前暂无外部 Controller 直接调用（保留给后端内部或扩展单删入口调用，主删除入口走 {@link #deleteEduTeacherByTeacherIds(Long[])}）；</li>
     *   <li>内部依赖：实现类直接透传 {@code EduTeacherMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#deleteEduTeacherByTeacherId} → {@code EduTeacherMapper#deleteEduTeacherByTeacherId} → 逻辑更新 {@code sys_user.del_flag = '2'}；</li>
     *   <li>返回流向：返回更新受影响行数给调用方判定删除是否命中记录。</li>
     * </ul>
     * 
     * @param teacherId 教职工档案主键（对应 {@code sys_user.user_id}）
     * @return 逻辑删除受影响行数（命中为 {@code 1}，未命中为 {@code 0}）
     */
    public int deleteEduTeacherByTeacherId(Long teacherId);
}
