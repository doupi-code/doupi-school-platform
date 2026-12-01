package com.doupi.web.controller.edu;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.enums.BusinessType;
import com.doupi.edu.domain.EduTeacher;
import com.doupi.edu.service.IEduTeacherService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 教职工档案 REST 接口控制器。
 *
 * <p><b>所属分层：</b>Controller 层（表现层 / Web 接口层），隶属于 {@code doupi-admin} 接口聚合模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 统一暴露校园「教职工档案」管理的 HTTP RESTful 接口（路由前缀 {@code /edu/teacher}），负责接收并绑定
 * 管理后台请求参数、执行接口级权限校验与操作日志采集，并委派 {@link IEduTeacherService} 完成教职工的
 * 分页查询、Excel 导出、详情查询、新增（含默认账号与角色绑定）、信息修改及批量逻辑删除。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link IEduTeacherService}：教职工档案业务服务接口（实现类为 {@code doupi-edu} 模块的 {@code EduTeacherServiceImpl}）。</li>
 *   <li>{@link BaseController}：框架通用控制器基类，提供 PageHelper 分页上下文初始化（{@code startPage}）、
 *       分页结果包装（{@code getDataTable}）以及统一响应体构建（{@code success}/{@code toAjax}）。</li>
 *   <li>{@link ExcelUtil}：基于 Apache POI 的 Excel 导入导出工具，根据 {@link EduTeacher} 字段上的 {@code @Excel} 注解生成工作表并写入响应流。</li>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping} 等）：路由分发与 Query/Path/JSON 请求体绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} + {@code @ss.hasPermi}）：方法级 RBAC 按钮权限拦截。</li>
 *   <li>自定义审计注解 {@link Log}：结合 AOP 日志切面记录导出、新增、修改、删除等写操作与导出审计日志。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 作为学校人事与教务系统的核心基础人员接口，主要服务于管理后台「教职工管理」页面的日常维护，同时在
 * 班级档案（选择班主任）、教材管理与领料报表、教务工作记录、日常报修/报表、招生预约以及库存出库等模块中
 * 作为教师下拉选择数据源被广泛复用（底层复用了系统用户表 {@code sys_user} 中具备教师/招生/行政角色的人员）。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>管理后台前端 API 模块（{@code doupi-web-admin-react/src/api/edu/teacher.ts}）：封装 {@code listTeacher}、{@code getTeacher}、{@code addTeacher}、{@code updateTeacher}、{@code delTeacher}。</li>
 *       <li>教职工管理主页面（{@code doupi-web-admin-react/src/pages/edu/teacher/index.tsx}）：调用上述全部增删改查接口。</li>
 *       <li>跨模块人员选择引用方（主要调用 {@code listTeacher} 获取教职工列表）：{@code pages/edu/class/index.tsx}、{@code pages/edu/material/index.tsx}、{@code pages/edu/material/report/index.tsx}、{@code pages/edu/record/index.tsx}、{@code pages/edu/report/index.tsx}、{@code pages/recruit/appointment/index.tsx}、{@code pages/stock/out/index.tsx}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>业务层：{@code com.doupi.edu.service.IEduTeacherService} → {@code com.doupi.edu.service.impl.EduTeacherServiceImpl}。</li>
 *       <li>持久层：{@code com.doupi.edu.mapper.EduTeacherMapper}（XML 映射 {@code EduTeacherMapper.xml}）与 {@code com.doupi.system.mapper.SysUserRoleMapper}（仅新增分配角色时联动）。</li>
 *       <li>数据表：主表 {@code sys_user}（逻辑删除标志 {@code del_flag}）、左连部门表 {@code sys_dept}、角色关联过滤/写入表 {@code sys_user_role} 与 {@code sys_role}。</li>
 *       <li>横切组件：PageHelper 分页插件、Spring Security 权限表达式引擎、{@code @Log} 操作日志切面、全局异常处理器及 {@link ExcelUtil} 响应流导出器。</li>
 *     </ul>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@RestController
@RequestMapping("/edu/teacher")
public class EduTeacherController extends BaseController
{
    /** 教职工档案业务服务接口，负责教职工信息的查询、新增联动角色分配、修改与逻辑删除 */
    @Autowired
    private IEduTeacherService eduTeacherService;

    /**
     * 分页查询有效教职工档案列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()}，从当前 HTTP 请求提取 {@code pageNum}/{@code pageSize}/{@code orderByColumn} 等分页参数并绑定至 PageHelper 线程上下文。</li>
     *   <li>调用 {@link IEduTeacherService#selectEduTeacherList(EduTeacher)}，查询 {@code sys_user} 中未删除（{@code del_flag = '0'}）且具备教职工/招生/行政角色（{@code role_key in ('teacher', 'teacher_recruit', 'admin_staff')}）的记录。</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 读取 {@code PageInfo} 总条数并组装为 {@link TableDataInfo} 分页响应对象。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:teacher:list')")}，校验当前登录用户是否持有教职工列表权限。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，所有查询条件均为可选过滤字段。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当请求未携带分页参数（如其他模块拉取全量教职工下拉框）时，{@code PageUtils.startPage()} 将按默认分页参数或非分页策略执行，调用方需显式传入足够大的 {@code pageSize} 以免下拉数据被截断。</li>
     *   <li>未匹配到符合条件的记录时返回 {@code code = 200}、{@code total = 0}、{@code rows = []}，不会抛出空指针异常。</li>
     *   <li>权限不足时抛出 {@code AccessDeniedException}，SQL 或参数绑定异常由全局异常处理器统一捕获并返回错误响应。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/teacher/list} ← {@code doupi-web-admin-react/src/api/edu/teacher.ts#listTeacher} ← 教职工管理页及班级、教材、领料报表、教务记录、报修报表、招生预约、出库管理页。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code EduTeacherController#list} → {@code EduTeacherServiceImpl#selectEduTeacherList} → {@code EduTeacherMapper#selectEduTeacherList} → MySQL 表 {@code sys_user}（左连 {@code sys_dept}，子查询过滤 {@code sys_user_role}/{@code sys_role}）。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端，用于表格分页渲染或教师选择框数据源填充。</li>
     * </ul>
     *
     * @param eduTeacher 查询条件载体（Query 参数绑定），支持 {@code teacherId}（精确）、{@code teacherName}（模糊）、{@code dept}（部门名模糊）、{@code grade}（精确）、{@code classIds}（精确）、{@code subject}（模糊）、{@code phone}（模糊），全部可选
     * @return {@link TableDataInfo} 分页数据对象，{@code code} 为状态码（200 成功）、{@code msg} 为提示消息、{@code total} 为总记录数、{@code rows} 为 {@link EduTeacher} 列表
     */
    @PreAuthorize("@ss.hasPermi('edu:teacher:list')")
    @GetMapping("/list")
    public TableDataInfo list(EduTeacher eduTeacher)
    {
        // PageHelper 通过 ThreadLocal 消费紧随其后的第一条 MyBatis 查询 SQL，因此 startPage 必须紧贴列表查询之前且中间不能穿插其他查询
        startPage();
        List<EduTeacher> list = eduTeacherService.selectEduTeacherList(eduTeacher);
        return getDataTable(list);
    }

    /**
     * 按筛选条件导出教职工档案为 Excel 文件。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>直接调用 {@link IEduTeacherService#selectEduTeacherList(EduTeacher)} 获取满足条件的全部有效教职工数据（不分页）。</li>
     *   <li>实例化 {@link ExcelUtil}（目标模型为 {@link EduTeacher}），解析类上 {@code @Excel} 注解配置的表头（教师姓名、所属部门、任教年级、任教班级、任教科目、联系电话）。</li>
     *   <li>调用 {@code util.exportExcel(response, list, "教职工档案数据")} 将生成的 {@code .xlsx} 二进制流直接写入 HTTP 响应输出流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询后导出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:teacher:export')")}。</li>
     *   <li>操作日志：{@code @Log(title = "教职工档案", businessType = BusinessType.EXPORT)}，通过 AOP 记录导出审计日志。</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，筛选条件均为可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当无满足条件的数据（{@code list} 为空集合）时仍会导出仅包含列头的空白 Excel 文件；已逻辑删除（{@code del_flag = '2'}）的人员不会被导出。</li>
     *   <li>写响应流阶段发生的 IO 或 POI 异常在 {@link ExcelUtil#exportExcel(HttpServletResponse)} 内部被捕获并记录错误日志，方法返回类型为 {@code void}；鉴权或查询阶段异常由全局异常处理器处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/teacher/export} ← 管理后台教职工档案导出请求。</li>
     *   <li>内部依赖：{@link ExcelUtil#ExcelUtil(Class)}、{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code EduTeacherController#export} → {@code EduTeacherServiceImpl#selectEduTeacherList} → {@code EduTeacherMapper#selectEduTeacherList} → MySQL 表 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}；文件字节流写入 {@code HttpServletResponse}。</li>
     *   <li>返回流向：无返回值（{@code void}），Excel 工作簿二进制数据直接通过 HTTP 响应体下发至客户端浏览器触发文件下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于设置 Content-Type（xlsx）/UTF-8 编码并输出 Excel 二进制文件流
     * @param eduTeacher 导出筛选条件（字段含义及约束同 {@link #list(EduTeacher)}，均可选）
     */
    @PreAuthorize("@ss.hasPermi('edu:teacher:export')")
    @Log(title = "教职工档案", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, EduTeacher eduTeacher)
    {
        // 导出业务需要完整数据集，因此此处故意不调用 startPage()，避免仅导出当前分页数据；同时由 ExcelUtil 直接接管 response 输出流
        List<EduTeacher> list = eduTeacherService.selectEduTeacherList(eduTeacher);
        ExcelUtil<EduTeacher> util = new ExcelUtil<EduTeacher>(EduTeacher.class);
        util.exportExcel(response, list, "教职工档案数据");
    }

    /**
     * 根据教师主键 ID 获取单个教职工档案详情。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 {@code @PathVariable("teacherId")} 从请求路径提取教师主键 ID（对应 {@code sys_user.user_id}）。</li>
     *   <li>调用 {@link IEduTeacherService#selectEduTeacherByTeacherId(Long)} 查询教职工基础信息及关联部门名称。</li>
     *   <li>调用 {@link BaseController#success(Object)} 将查询结果封装为 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:teacher:query')")}。</li>
     *   <li>参数校验：依赖 Spring MVC 对 {@code Long} 路径变量的自动类型转换，未加额外 Bean Validation 注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>底层 SQL 仅按 {@code u.user_id = #{teacherId}} 精确查询，未过滤 {@code del_flag = '0'} 与角色范围；若传入不存在的 ID，{@link AjaxResult} 的 {@code data} 字段为 {@code null}；若传入已逻辑删除用户的 ID 仍会返回该记录。</li>
     *   <li>路径变量非合法长整型数值时，Spring MVC 抛出 {@code MethodArgumentTypeMismatchException}，由全局异常处理器捕获并返回错误提示。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/teacher/{teacherId}} ← {@code doupi-web-admin-react/src/api/edu/teacher.ts#getTeacher} ← {@code pages/edu/teacher/index.tsx}（点击编辑按钮回显表单）。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduTeacherController#getInfo} → {@code EduTeacherServiceImpl#selectEduTeacherByTeacherId} → {@code EduTeacherMapper#selectEduTeacherByTeacherId} → MySQL 表 {@code sys_user}、{@code sys_dept}。</li>
     *   <li>返回流向：{@link AjaxResult}（含 {@code data: EduTeacher}）序列化为 JSON 返回管理后台编辑弹窗进行表单回显。</li>
     * </ul>
     *
     * @param teacherId 教职工主键 ID（路径参数，对应 {@code sys_user.user_id}，须为有效正整数）
     * @return {@link AjaxResult} 统一响应体，成功时 {@code data} 为 {@link EduTeacher} 实例（未命中时为 {@code null}）
     */
    @PreAuthorize("@ss.hasPermi('edu:teacher:query')")
    @GetMapping(value = "/{teacherId}")
    public AjaxResult getInfo(@PathVariable("teacherId") Long teacherId)
    {
        return success(eduTeacherService.selectEduTeacherByTeacherId(teacherId));
    }

    /**
     * 新增教职工档案并自动分配系统角色。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收前端提交的 JSON 请求体并反序列化为 {@link EduTeacher}（其中 {@code classIds} 支持逗号字符串或 JSON 数组格式）。</li>
     *   <li>调用 {@link IEduTeacherService#insertEduTeacher(EduTeacher)}：
     *       <ul>
     *         <li>在主表 {@code sys_user} 插入教职工记录（SQL 自动生成 {@code tea_<时间戳>} 登录账号、写入默认 BCrypt 密码、置 {@code status='0'} 与 {@code del_flag='0'}，并将 {@code dept} 写入 {@code remark}，回填自增主键 {@code teacherId}）。</li>
     *         <li>依据显式传入的 {@code roleIds}，或当 {@code roleIds == null} 时按 {@code teacherType} 映射默认角色（{@code "1"}→任课老师 {@code 4L}，{@code "2"}→行政人员 {@code 6L}），批量写入 {@code sys_user_role}。</li>
     *       </ul>
     *   </li>
     *   <li>调用 {@link BaseController#toAjax(int)} 将受影响行数转换为操作成功/失败 {@link AjaxResult}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：Controller 层无注解，但下游 {@code EduTeacherServiceImpl#insertEduTeacher} 标注了 {@code @Transactional}，保障用户主表与用户角色关联表原子落库。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:teacher:add')")}。</li>
     *   <li>操作日志：{@code @Log(title = "教职工档案", businessType = BusinessType.INSERT)}，自动保存请求与响应审计日志。</li>
     *   <li>参数校验：未加 {@code @Validated}/{@code @Valid}，字段非空与格式约束主要由前端表单及数据库列约束保障。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若同时未传 {@code roleIds} 且 {@code teacherType} 不为 {@code "1"}/{@code "2"}，仅插入 {@code sys_user} 而不写 {@code sys_user_role}，该人员随后不会出现在按角色过滤的 {@code /edu/teacher/list} 列表中。</li>
     *   <li>并发高频新增时因 {@code user_name} 采用 {@code concat('tea_', unix_timestamp())} 秒级时间戳生成，同一秒内并发插入可能触发唯一索引冲突（{@code DuplicateKeyException}），需由全局异常处理器捕获并触发事务回滚。</li>
     *   <li>请求体缺失或 JSON 格式非法会抛出 {@code HttpMessageNotReadableException}；受影响行数 {@code <= 0} 时 {@code toAjax} 返回错误 {@link AjaxResult}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/teacher} ← {@code doupi-web-admin-react/src/api/edu/teacher.ts#addTeacher} ← {@code pages/edu/teacher/index.tsx}（新增教职工表单提交）。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduTeacherController#add} → {@code EduTeacherServiceImpl#insertEduTeacher} → {@code EduTeacherMapper#insertEduTeacher}（写 {@code sys_user}）与 {@code SysUserRoleMapper#batchUserRole}（写 {@code sys_user_role}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，提示保存结果并触发列表刷新。</li>
     * </ul>
     *
     * @param eduTeacher 待新增的教职工实体（JSON 请求体），常用入参含 {@code teacherName}、{@code dept}、{@code grade}、{@code classIds}、{@code subject}、{@code phone} 及角色推导字段 {@code teacherType}/{@code roleIds}
     * @return {@link AjaxResult} 操作结果，插入行数 {@code > 0} 返回成功响应，否则返回错误响应
     */
    @PreAuthorize("@ss.hasPermi('edu:teacher:add')")
    @Log(title = "教职工档案", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody EduTeacher eduTeacher)
    {
        // 仅当主表插入受影响行数大于 0 时判定成功；角色关联表的写入在同一 Service 事务内完成，异常时整笔回滚
        return toAjax(eduTeacherService.insertEduTeacher(eduTeacher));
    }

    /**
     * 修改教职工档案基本信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收并绑定修改后的 {@link EduTeacher} 实体（须包含主键 {@code teacherId}）。</li>
     *   <li>调用 {@link IEduTeacherService#updateEduTeacher(EduTeacher)}，刷新 {@code updateTime} 并更新 {@code sys_user} 中对应用户的姓名（{@code nick_name}）、年级、班级 ID 串、学科、手机号及更新人。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 根据更新影响行数返回操作结果。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（单表 {@code sys_user} 更新操作）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:teacher:edit')")}。</li>
     *   <li>操作日志：{@code @Log(title = "教职工档案", businessType = BusinessType.UPDATE)}，记录修改审计日志。</li>
     *   <li>参数校验：未加 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>底层更新 SQL 仅更新非空传入的 {@code teacherName}/{@code grade}/{@code classIds}/{@code subject}/{@code phone}/{@code updateBy} 与 {@code update_time}，不会修改 {@code dept}/{@code dept_id} 及用户角色 {@code sys_user_role}。</li>
     *   <li>若 {@code teacherId} 为 {@code null} 或在库中不存在，SQL 匹配 0 行，{@code toAjax(0)} 将返回失败 {@link AjaxResult}。</li>
     *   <li>数据库异常或请求体反序列化异常由全局异常处理器捕获并返回规范错误响应。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/teacher} ← {@code doupi-web-admin-react/src/api/edu/teacher.ts#updateTeacher} ← {@code pages/edu/teacher/index.tsx}（编辑教职工弹窗提交）。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduTeacherController#edit} → {@code EduTeacherServiceImpl#updateEduTeacher} → {@code EduTeacherMapper#updateEduTeacher} → MySQL 表 {@code sys_user}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端弹窗，提示修改结果并刷新教职工列表。</li>
     * </ul>
     *
     * @param eduTeacher 待更新的教职工档案实体（JSON 请求体），须提供有效的 {@code teacherId} 及待变更字段
     * @return {@link AjaxResult} 操作结果，更新行数 {@code > 0} 返回成功响应，否则返回错误响应
     */
    @PreAuthorize("@ss.hasPermi('edu:teacher:edit')")
    @Log(title = "教职工档案", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody EduTeacher eduTeacher)
    {
        // updateEduTeacher 仅针对传入的非 null 字段动态生成 SET 子句；若 teacherId 不存在则返回 0 行并由 toAjax 转为错误提示
        return toAjax(eduTeacherService.updateEduTeacher(eduTeacher));
    }

    /**
     * 批量逻辑删除教职工档案。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 {@code @PathVariable} 解析 URL 路径中逗号分隔的教职工主键数组 {@code teacherIds}。</li>
     *   <li>调用 {@link IEduTeacherService#deleteEduTeacherByTeacherIds(Long[])} 将 {@code sys_user} 中对应主键的 {@code del_flag} 置为 {@code '2'} 并更新 {@code update_time}（逻辑删除，不物理删除行数据及关联记录）。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 根据更新影响行数返回成功或失败响应。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（单条批量 {@code UPDATE ... WHERE user_id IN (...)} 语句本身具备语句级原子性）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:teacher:remove')")}。</li>
     *   <li>操作日志：{@code @Log(title = "教职工档案", businessType = BusinessType.DELETE)}，记录删除操作审计日志。</li>
     *   <li>参数校验：依赖 Spring MVC 将路径变量自动拆分为 {@code Long[]}，未加额外校验注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若路径传入的 ID 均不存在，更新返回 0 行，{@code toAjax(0)} 返回错误 {@link AjaxResult}；若部分 ID 已是删除状态（{@code del_flag = '2'}），由于 SQL 未限定原 {@code del_flag = '0'}，仍计入受影响行数。</li>
     *   <li>若数组为空（通常被路由匹配拦截）或包含非数字字符，将分别触发路由 404/405 或 {@code MethodArgumentTypeMismatchException}，由全局异常处理器处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/teacher/{teacherIds}} ← {@code doupi-web-admin-react/src/api/edu/teacher.ts#delTeacher} ← {@code pages/edu/teacher/index.tsx}（单条删除或批量勾选删除）。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduTeacherController#remove} → {@code EduTeacherServiceImpl#deleteEduTeacherByTeacherIds} → {@code EduTeacherMapper#deleteEduTeacherByTeacherIds} → MySQL 表 {@code sys_user}（逻辑更新 {@code del_flag = '2'}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端页面，提示删除结果并重新加载表格数据。</li>
     * </ul>
     *
     * @param teacherIds 待删除的教职工主键 ID 数组（路径参数，多个 ID 以英文逗号分隔，对应 {@code sys_user.user_id}）
     * @return {@link AjaxResult} 操作结果，受影响行数 {@code > 0} 返回成功响应，否则返回错误响应
     */
    @PreAuthorize("@ss.hasPermi('edu:teacher:remove')")
    @Log(title = "教职工档案", businessType = BusinessType.DELETE)
	@DeleteMapping("/{teacherIds}")
    public AjaxResult remove(@PathVariable Long[] teacherIds)
    {
        // 执行的是逻辑删除（sys_user.del_flag='2'），保留历史教学、印刷登记等业务关联外键完整性
        return toAjax(eduTeacherService.deleteEduTeacherByTeacherIds(teacherIds));
    }
}
