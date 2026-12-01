package com.doupi.edu.service.impl;

import java.util.ArrayList;
import java.util.List;
import com.doupi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.edu.mapper.EduTeacherMapper;
import com.doupi.edu.domain.EduTeacher;
import com.doupi.edu.service.IEduTeacherService;
import com.doupi.system.domain.SysUserRole;
import com.doupi.system.mapper.SysUserRoleMapper;

/**
 * 教职工档案 Service 业务层实现类
 * <p>
 * 所属分层：ServiceImpl（业务服务实现层，隶属于 {@code doupi-edu} 教务管理模块）
 * <p>
 * 所属模块：教务管理 - 教职工档案子模块（{@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>作为 {@link IEduTeacherService} 在系统中的唯一实现类，承担教职工档案信息的详情查询、多条件列表查询、
 *       新增建档（含事务内自动角色授权）、基本信息修改及单条/批量逻辑删除的核心业务编排；</li>
 *   <li>在持久化层复用平台统一用户表 {@code sys_user} 作为教职工主数据载体，通过 {@code SysUserRoleMapper}
 *       维护用户与系统角色关联表 {@code sys_user_role}，打通教务档案与系统权限体系。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Framework：{@code @Service}（服务组件注册）、{@code @Autowired}（依赖注入）、
 *       {@code @Transactional}（新增教职工与角色授权事务一致性控制）；</li>
 *   <li>持久层 Mapper：{@link EduTeacherMapper}（映射 {@code EduTeacherMapper.xml}，操作 {@code sys_user} 并关联 {@code sys_dept} / {@code sys_user_role} / {@code sys_role}）、
 *       {@link SysUserRoleMapper}（映射 {@code SysUserRoleMapper.xml}，批量写入 {@code sys_user_role}）；</li>
 *   <li>领域模型：{@link EduTeacher}（教职工档案载体及 {@code teacherType} / {@code roleIds} 传参）、{@link SysUserRole}（用户角色关联实体）；</li>
 *   <li>通用工具与集合：{@link DateUtils}（生成当前 {@link java.util.Date} 时间）、{@link ArrayList} / {@link List}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务于管理后台「教职工管理」页面的全部增删改查及 Excel 导出业务；</li>
 *   <li>为全校各关联模块（班级管理、教材与耗材出库、文印登记、教务记录、报修报表、招生预约）提供统一的教职工选择数据源；</li>
 *   <li>注：文印业务（{@code EduPrintRecordServiceImpl}）与 OCR 解析服务（{@code EduOcrServiceImpl}）直接调用 {@code EduTeacherMapper}，
 *       管理后台 HTTP 请求则统一经由 {@code EduTeacherController} 调用本服务实现类。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduTeacherController}（通过 {@link IEduTeacherService} 接口调用：
 *           {@code GET /edu/teacher/list}、{@code POST /edu/teacher/export}、{@code GET /edu/teacher/{teacherId}}、
 *           {@code POST /edu/teacher}、{@code PUT /edu/teacher}、{@code DELETE /edu/teacher/{teacherIds}}）。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>{@link EduTeacherMapper} → {@code EduTeacherMapper.xml} → 操作 MySQL 表 {@code sys_user}（含逻辑删除标记 {@code del_flag}），
 *           查询时左连 {@code sys_dept} 并通过 {@code sys_user_role} / {@code sys_role} 过滤有效教职工角色；</li>
 *       <li>{@link SysUserRoleMapper} → {@code SysUserRoleMapper.xml} → 在 {@link #insertEduTeacher(EduTeacher)} 中批量写入 MySQL 表 {@code sys_user_role}。</li>
 *     </ul>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class EduTeacherServiceImpl implements IEduTeacherService 
{
    /** 教职工档案持久层 Mapper，底层复用 {@code sys_user} 表并关联 {@code sys_dept}/{@code sys_user_role}/{@code sys_role} */
    @Autowired
    private EduTeacherMapper eduTeacherMapper;

    /** 系统用户与角色关联持久层 Mapper，仅在新增教职工时用于批量写入 {@code sys_user_role} */
    @Autowired
    private SysUserRoleMapper sysUserRoleMapper;

    /**
     * 根据教职工主键 ID 查询单条档案详情
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收控制器传入的教职工主键 {@code teacherId}（对应 {@code sys_user.user_id}）；</li>
     *   <li>直接委托 {@link EduTeacherMapper#selectEduTeacherByTeacherId(Long)} 执行左连接查询，返回教职工基础信息与所属部门名称。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（纯只读单次查询）；</li>
     *   <li>权限校验：本方法无权限注解，接口级权限由上游 {@code EduTeacherController#getInfo} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:query')")}；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>底层 SQL 按 {@code u.user_id = #{teacherId}} 精确匹配，未额外过滤 {@code u.del_flag = '0'} 与角色范围；
     *       因此 {@code teacherId} 为 {@code null} 或库中无此用户时返回 {@code null}，而传入已逻辑删除的用户 ID 仍可查出档案快照；</li>
     *   <li>数据访问层抛出的 {@code DataAccessException} 等运行时异常直接向上透传至全局异常处理器。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/teacher/{teacherId}} → {@code EduTeacherController#getInfo(Long)}；</li>
     *   <li>内部依赖：无其他本地辅助方法，直接调用 {@link #eduTeacherMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#selectEduTeacherByTeacherId} → {@code EduTeacherMapper#selectEduTeacherByTeacherId}
     *       → MySQL 表 {@code sys_user} LEFT JOIN {@code sys_dept}；</li>
     *   <li>返回流向：返回 {@link EduTeacher} 实例（或 {@code null}）至 {@code EduTeacherController#getInfo} 包装为 {@code AjaxResult}，供前端编辑表单回显。</li>
     * </ul>
     * 
     * @param teacherId 教职工档案主键（对应 {@code sys_user.user_id}，正常应为有效正整数）
     * @return 匹配的 {@link EduTeacher} 档案对象；未查询到对应记录时返回 {@code null}
     */
    @Override
    public EduTeacher selectEduTeacherByTeacherId(Long teacherId)
    {
        // 直接透传 Mapper 按主键 user_id 查询；未过滤 del_flag，以便需要时仍可回显已停用/删除人员的档案详情
        return eduTeacherMapper.selectEduTeacherByTeacherId(teacherId);
    }

    /**
     * 按多条件查询有效教职工档案列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收查询条件实体 {@code eduTeacher}（支持主键、姓名模糊、部门名称模糊、年级精确、班级 ID 串精确、学科模糊、手机号模糊过滤）；</li>
     *   <li>直接委托 {@link EduTeacherMapper#selectEduTeacherList(EduTeacher)} 查询 {@code sys_user} 中未逻辑删除（{@code del_flag = '0'}）
     *       且拥有 {@code teacher}/{@code teacher_recruit}/{@code admin_staff} 角色的在职教职工集合。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（纯只读查询）；</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code EduTeacherController#list}（{@code edu:teacher:list}）与
     *       {@code EduTeacherController#export}（{@code edu:teacher:export}）执行权限控制；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，所有筛选条件均可选；</li>
     *   <li>分页说明：当上游 {@code EduTeacherController#list} 调用 {@code startPage()} 时，紧邻的本查询会被 PageHelper 拦截执行物理分页；
     *       当 {@code export} 未开启分页时则返回全量列表。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code eduTeacher} 各字段全为空（或仅含空字符串）时返回全量有效教职工；无匹配记录时返回空集合 {@code List}（非 {@code null}）；</li>
     *   <li>底层 SQL 若触发数据库异常（如连接异常），直接透传至调用方及全局异常处理器。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /edu/teacher/list} → {@code EduTeacherController#list(EduTeacher)}；
     *       {@code POST /edu/teacher/export} → {@code EduTeacherController#export(HttpServletResponse, EduTeacher)}；</li>
     *   <li>内部依赖：直接调用 {@link #eduTeacherMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#selectEduTeacherList} → {@code EduTeacherMapper#selectEduTeacherList}
     *       → MySQL 表 {@code sys_user}（左连 {@code sys_dept}，{@code EXISTS} 子查询关联 {@code sys_user_role} 与 {@code sys_role}）；</li>
     *   <li>返回流向：返回 {@code List<EduTeacher>} 至控制器组装 {@code TableDataInfo} 分页表格数据、下拉选项数据源或交由 {@code ExcelUtil} 导出下载。</li>
     * </ul>
     * 
     * @param eduTeacher 教职工档案查询条件载体（所有属性均可选，支持 {@code teacherId}、{@code teacherName}、{@code dept}、{@code grade}、{@code classIds}、{@code subject}、{@code phone}）
     * @return 符合角色与过滤条件的有效 {@link EduTeacher} 集合（无匹配时返回空列表）
     */
    @Override
    public List<EduTeacher> selectEduTeacherList(EduTeacher eduTeacher)
    {
        // 若 Controller 层前置调用了 startPage()，PageHelper 会通过 ThreadLocal 自动拦截该 Mapper 查询并改写为分页 SQL
        return eduTeacherMapper.selectEduTeacherList(eduTeacher);
    }

    /**
     * 新增教职工档案并在同一事务内自动完成系统角色分配
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>初始化档案状态与审计时间：将 {@code delFlag} 设为 {@code "0"}（正常存在），并通过 {@link DateUtils#getNowDate()} 填充 {@code createTime}；</li>
     *   <li>写入人员主表：调用 {@link EduTeacherMapper#insertEduTeacher(EduTeacher)} 向 {@code sys_user} 插入记录
     *       （SQL 生成默认登录名 {@code tea_<秒级时间戳>}、默认 BCrypt 密码及启用状态，同时将 {@code dept} 暂存至 {@code remark}），
     *       并由 MyBatis {@code useGeneratedKeys="true"} 将自增 {@code user_id} 回填至 {@code eduTeacher.teacherId}；</li>
     *   <li>解析目标角色：优先读取请求显式传入的 {@code eduTeacher.getRoleIds()}；仅当 {@code roleIds == null} 时，
     *       依据 {@code eduTeacher.getTeacherType()} 映射默认系统角色（{@code "1"} 任课老师 → {@code 4L}；{@code "2"} 行政人员 → {@code 6L}）；</li>
     *   <li>批量授权落库：若最终解析的 {@code roleIds} 非空且长度大于 0，则循环构造 {@link SysUserRole}（绑定回填后的 {@code teacherId} 与 {@code roleId}），
     *       调用 {@link SysUserRoleMapper#batchUserRole(List)} 批量写入 {@code sys_user_role}；</li>
     *   <li>返回主表插入受影响行数 {@code rows}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：标注 {@code @Transactional}（Spring 默认 {@code RuntimeException} 与 {@code Error} 回滚），
     *       确保 {@code sys_user} 主表插入与 {@code sys_user_role} 角色关联写入保持原子性，避免出现“无角色孤立用户”；</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code EduTeacherController#add} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:add')")}；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>未指定角色边界：若 {@code roleIds} 为 {@code null} 且 {@code teacherType} 既非 {@code "1"} 也非 {@code "2"}（或为空），
     *       或传入空数组 {@code new Long[0]}，则跳过 {@code batchUserRole} 避免拼出非法空 {@code INSERT VALUES} SQL；
     *       但需注意此类无角色人员后续无法被 {@link #selectEduTeacherList(EduTeacher)} 的角色过滤条件查出；</li>
     *   <li>空参异常：若 {@code eduTeacher} 为 {@code null} 将在第 1 步触发 {@code NullPointerException}；</li>
     *   <li>并发唯一键异常：底层 SQL 使用秒级 {@code unix_timestamp()} 生成默认账号 {@code tea_<时间戳>}，同秒内高并发连续新增会触发
     *       {@code sys_user.user_name} 唯一索引冲突并抛出 {@code DuplicateKeyException}，触发事务回滚；</li>
     *   <li>外键/角色异常：若写入 {@code sys_user_role} 失败，{@code @Transactional} 会将已插入的 {@code sys_user} 记录一并回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/teacher} → {@code EduTeacherController#add(EduTeacher)}；</li>
     *   <li>内部依赖：调用 {@link DateUtils#getNowDate()} 获取当前时间，串联 {@link #eduTeacherMapper} 与 {@link #sysUserRoleMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#insertEduTeacher} → {@code EduTeacherMapper#insertEduTeacher}（写 MySQL {@code sys_user} 并回填 {@code teacherId}）
     *       + {@code SysUserRoleMapper#batchUserRole}（批量写 MySQL {@code sys_user_role}）；</li>
     *   <li>返回流向：返回主表插入行数（正常为 {@code 1}）至 {@code EduTeacherController#add}，经 {@code toAjax} 转换为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param eduTeacher 待新增的教职工档案实体（须包含非空 {@code teacherName}，可选 {@code dept}、{@code grade}、{@code classIds}、{@code subject}、{@code phone} 及角色入参 {@code roleIds}/{@code teacherType}）
     * @return 主表 {@code sys_user} 插入受影响行数（正常成功为 {@code 1}）
     */
    @Override
    @Transactional
    public int insertEduTeacher(EduTeacher eduTeacher)
    {
        // 同步初始化内存实体的有效标志与创建时间，保持 Java 对象状态与数据库默认值（del_flag='0'）一致
        eduTeacher.setDelFlag("0");
        eduTeacher.setCreateTime(DateUtils.getNowDate());
        // XML 配置了 useGeneratedKeys="true" keyProperty="teacherId"，执行后自增 user_id 会自动回填到 eduTeacher.teacherId
        int rows = eduTeacherMapper.insertEduTeacher(eduTeacher);

        // 根据前端传入的人员类型或角色ID，为新用户分配角色
        // 显式传入的 roleIds 优先级高于 teacherType；仅当未传 roleIds 时才按人员类型推导默认角色
        Long[] roleIds = eduTeacher.getRoleIds();
        if (roleIds == null && eduTeacher.getTeacherType() != null)
        {
            // 人员类型：1=任课老师(role_id=4) 2=行政人员(role_id=6)
            if ("1".equals(eduTeacher.getTeacherType()))
            {
                roleIds = new Long[]{4L};
            }
            else if ("2".equals(eduTeacher.getTeacherType()))
            {
                roleIds = new Long[]{6L};
            }
        }
        // batchUserRole 的 XML 使用 <foreach> 直接拼接 VALUES，必须确保数组非空且长度大于 0 以防止空列表引发 SQL 语法错误
        if (roleIds != null && roleIds.length > 0)
        {
            List<SysUserRole> list = new ArrayList<>(roleIds.length);
            for (Long roleId : roleIds)
            {
                SysUserRole ur = new SysUserRole();
                // 使用主表插入后回填的 teacherId（即 sys_user.user_id）建立用户与角色的关联
                ur.setUserId(eduTeacher.getTeacherId());
                ur.setRoleId(roleId);
                list.add(ur);
            }
            sysUserRoleMapper.batchUserRole(list);
        }

        return rows;
    }

    /**
     * 修改教职工档案基本信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@link DateUtils#getNowDate()} 刷新 {@code eduTeacher.updateTime}；</li>
     *   <li>委托 {@link EduTeacherMapper#updateEduTeacher(EduTeacher)} 按主键 {@code user_id = #{teacherId}} 动态更新传入的非空基础字段
     *       （{@code nick_name}、{@code grade}、{@code class_ids}、{@code subject}、{@code phonenumber}、{@code update_by} 及 {@code update_time}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code sys_user} 单条 {@code UPDATE} 语句执行）；</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code EduTeacherController#edit} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:edit')")}；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>更新范围限制：底层 XML 仅支持修改姓名、年级、班级 ID 串、科目、手机号及更新人，不会修改部门（{@code dept}/{@code dept_id}）或用户角色（{@code sys_user_role}）；</li>
     *   <li>空参异常：若 {@code eduTeacher} 为 {@code null} 将在设置 {@code updateTime} 时抛出 {@code NullPointerException}；</li>
     *   <li>无效主键：若 {@code teacherId} 为 {@code null} 或对应记录不存在，SQL 匹配 0 行并返回 {@code 0}（不抛出异常）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/teacher} → {@code EduTeacherController#edit(EduTeacher)}；</li>
     *   <li>内部依赖：调用 {@link DateUtils#getNowDate()} 与 {@link #eduTeacherMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#updateEduTeacher} → {@code EduTeacherMapper#updateEduTeacher} → 更新 MySQL 表 {@code sys_user}；</li>
     *   <li>返回流向：返回更新受影响行数至 {@code EduTeacherController#edit}，经 {@code toAjax} 包装后响应前端。</li>
     * </ul>
     * 
     * @param eduTeacher 待更新的教职工档案实体（须提供有效主键 {@code teacherId} 及待修改的非空属性）
     * @return 数据库更新受影响行数（命中记录通常为 {@code 1}，未匹配时为 {@code 0}）
     */
    @Override
    public int updateEduTeacher(EduTeacher eduTeacher)
    {
        // 即使 Mapper XML 中使用 sysdate() 落库，此处仍同步刷新实体 updateTime，保证上层后续读取内存对象时时间准确
        eduTeacher.setUpdateTime(DateUtils.getNowDate());
        return eduTeacherMapper.updateEduTeacher(eduTeacher);
    }

    /**
     * 批量逻辑删除教职工档案
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收待删除的教职工主键数组 {@code teacherIds}（对应 {@code sys_user.user_id}）；</li>
     *   <li>直接委托 {@link EduTeacherMapper#deleteEduTeacherByTeacherIds(Long[])} 批量将 {@code sys_user.del_flag} 置为 {@code '2'} 并刷新 {@code update_time}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 {@code UPDATE ... WHERE user_id IN (...)} 语句具备语句级原子性）；</li>
     *   <li>权限校验：本方法无权限注解，由上游 {@code EduTeacherController#remove} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:teacher:remove')")}；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空数组风险：本方法未对 {@code teacherIds == null || teacherIds.length == 0} 做拦截；若直接传入空数组，
     *       XML 中的 {@code <foreach>} 会生成非法 SQL {@code IN ()} 并抛出数据库语法异常（HTTP 路径参数正常不会为空）；</li>
     *   <li>逻辑删除语义：仅更新 {@code del_flag = '2'}（不物理删除 {@code sys_user} 与 {@code sys_user_role}），以保留历史文印登记与教务记录的外键回溯完整性；</li>
     *   <li>幂等边界：SQL 未限制原 {@code del_flag = '0'}，重复删除已删除 ID 仍会更新 {@code update_time} 并计入受影响行数；ID 均不存在时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/teacher/{teacherIds}} → {@code EduTeacherController#remove(Long[])}；</li>
     *   <li>内部依赖：直接调用 {@link #eduTeacherMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#deleteEduTeacherByTeacherIds} → {@code EduTeacherMapper#deleteEduTeacherByTeacherIds}
     *       → 逻辑更新 MySQL 表 {@code sys_user}（{@code del_flag = '2'}）；</li>
     *   <li>返回流向：返回批量逻辑删除受影响行数至 {@code EduTeacherController#remove}，经 {@code toAjax} 响应前端。</li>
     * </ul>
     * 
     * @param teacherIds 需要逻辑删除的教职工档案主键数组（非空且长度大于 0，对应 {@code sys_user.user_id}）
     * @return 逻辑删除受影响的行数
     */
    @Override
    public int deleteEduTeacherByTeacherIds(Long[] teacherIds)
    {
        // 采用逻辑删除（del_flag='2'）而非物理 DELETE，防止班级、文印登记等历史关联记录丢失教师名称回溯
        return eduTeacherMapper.deleteEduTeacherByTeacherIds(teacherIds);
    }

    /**
     * 逻辑删除单条教职工档案信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收单个教职工主键 {@code teacherId}（对应 {@code sys_user.user_id}）；</li>
     *   <li>委托 {@link EduTeacherMapper#deleteEduTeacherByTeacherId(Long)} 将对应 {@code sys_user} 记录的 {@code del_flag} 更新为 {@code '2'} 并刷新 {@code update_time}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 语句原子执行）；</li>
     *   <li>权限校验：本方法无权限注解（当前 {@code EduTeacherController} 统一通过 {@code remove} 入口调用 {@link #deleteEduTeacherByTeacherIds(Long[])}，
     *       本方法作为 {@link IEduTeacherService} 标准单删契约保留）；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code teacherId} 为 {@code null} 或库中无匹配记录时，更新匹配 0 行并返回 {@code 0}，不抛异常；</li>
     *   <li>与批量删除一致，采用逻辑删除且未限定原 {@code del_flag = '0'}，重复调用仍可能更新时间戳并返回 {@code 1}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前暂无外部 Controller 直接调用（保留供内部业务或后续扩展单删接口调用，现有 Web 删除入口走 {@link #deleteEduTeacherByTeacherIds(Long[])}）；</li>
     *   <li>内部依赖：直接调用 {@link #eduTeacherMapper}；</li>
     *   <li>下游交互：{@code EduTeacherServiceImpl#deleteEduTeacherByTeacherId} → {@code EduTeacherMapper#deleteEduTeacherByTeacherId}
     *       → 逻辑更新 MySQL 表 {@code sys_user}（{@code del_flag = '2'}）；</li>
     *   <li>返回流向：返回逻辑删除受影响行数（{@code 1} 或 {@code 0}）供调用方判断删除是否命中有效记录。</li>
     * </ul>
     * 
     * @param teacherId 教职工档案主键（对应 {@code sys_user.user_id}）
     * @return 逻辑删除受影响行数（命中为 {@code 1}，未命中为 {@code 0}）
     */
    @Override
    public int deleteEduTeacherByTeacherId(Long teacherId)
    {
        // 执行单条逻辑删除（sys_user.del_flag='2'），保留用户历史关联数据完整性
        return eduTeacherMapper.deleteEduTeacherByTeacherId(teacherId);
    }
}
