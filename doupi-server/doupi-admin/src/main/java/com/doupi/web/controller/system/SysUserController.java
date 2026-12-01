package com.doupi.web.controller.system;

import java.util.List;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.ArrayUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysDept;
import com.doupi.common.core.domain.entity.SysRole;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.system.service.ISysDeptService;
import com.doupi.system.service.ISysPostService;
import com.doupi.system.service.ISysRoleService;
import com.doupi.system.service.ISysUserService;

/**
 * 用户信息控制器（所属分层：Controller，所属模块：doupi-admin 系统管理 Web 层）
 * <p>
 * 核心职责与功能定位：
 * 对外暴露管理后台「用户管理」模块的 RESTful 接口（路由前缀 {@code /system/user}），
 * 负责处理用户分页查询、Excel 导出与批量导入、导入模板下载、用户详情及岗位/角色基础选项获取、
 * 用户新增与修改、批量删除、密码重置、启停状态变更、用户角色授权以及部门筛选树查询等请求，
 * 并在控制器层执行前置权限校验、数据权限范围检查、唯一性校验与统一结果封装。
 * <p>
 * 业务定位与适用场景：
 * 服务于校园办公平台管理后台的组织人事与账号管理中心，供具备 {@code system:user:*} 权限的
 * 学校行政及系统管理员维护教职工账号、所属部门、岗位、角色授权及账号状态。
 * <p>
 * 核心依赖组件：
 * {@link ISysUserService}（用户核心 CRUD、唯一性校验、导入与角色授权）、{@link ISysRoleService}（角色下拉与用户角色关联校验）、
 * {@link ISysDeptService}（部门数据权限校验与部门树构建）、{@link ISysPostService}（岗位下拉与用户岗位查询）、
 * {@link SecurityUtils}（BCrypt 密码加密与超管判断）、{@link ExcelUtil}（POI 导入/导出/模板下载）、
 * {@link ArrayUtils}（批量删除自删防护），并依托 Spring Security（{@code @PreAuthorize}）、
 * 操作日志切面（{@code @Log}）、Jakarta Validation（{@code @Validated}）及父类 {@link BaseController}。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端通过 {@code /system/user/**} 发起 HTTP 请求，经 Spring Security 鉴权与 {@code @Log} 切面拦截后路由至本类各接口方法。</li>
 *   <li>下游依赖：调用 {@link ISysUserService}、{@link ISysRoleService}、{@link ISysDeptService}、{@link ISysPostService}，
 *       经 Service 与 Mapper 层间接读写 {@code sys_user}、{@code sys_dept}、{@code sys_role}、{@code sys_post}、{@code sys_user_role}、{@code sys_user_post} 及 {@code sys_config}（初始密码配置）等数据表。</li>
 * </ul>
 * 
 * @author doupi
 */
@RestController
@RequestMapping("/system/user")
public class SysUserController extends BaseController
{
    /** 用户业务服务接口，负责用户列表查询、增删改、唯一性校验、数据范围校验、批量导入与角色授权 */
    @Autowired
    private ISysUserService userService;

    /** 角色业务服务接口，负责角色列表查询、按用户查询已授权角色及角色数据范围校验 */
    @Autowired
    private ISysRoleService roleService;

    /** 部门业务服务接口，负责部门数据范围校验及前端部门树结构构建 */
    @Autowired
    private ISysDeptService deptService;

    /** 岗位业务服务接口，负责全量岗位选项查询及指定用户的已绑定岗位查询 */
    @Autowired
    private ISysPostService postService;

    /**
     * 分页获取用户列表
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link BaseController#startPage()} 从当前请求中提取分页及排序参数初始化 PageHelper；
     * 2. 调用 {@link ISysUserService#selectUserList(SysUser)} 根据部门（含子孙部门）、账号、姓名、手机号、状态、角色等条件查询用户列表（受 {@code @DataScope(deptAlias = "d", userAlias = "u")} 数据范围切面过滤）；
     * 3. 调用 {@link BaseController#getDataTable(List)} 构造分页结果返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:list')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：支持按 {@code deptId} 递归匹配子部门下的用户；仅查询未逻辑删除（{@code del_flag = '0'}）的账号；无数据权限的用户仅能看到授权范围内的部门/本人数据。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户管理列表页、部门树联动筛选等通过 {@code GET /system/user/list} 触发。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()}、{@link ISysUserService#selectUserList(SysUser)}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/user/list → SysUserServiceImpl.selectUserList → SysUserMapper.selectUserList → sys_user / sys_dept / sys_user_role / sys_role}。</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（{@code rows} 为 {@link SysUser} 列表，{@code total} 为总条数）给前端用户列表表格渲染。</li>
     * </ul>
     *
     * @param user 用户查询条件对象（支持 {@code userId}、{@code userName}、{@code nickName}、{@code status}、{@code phonenumber}、{@code deptId}、{@code roleId}、{@code roleKey}、{@code grade}、{@code subject} 及时间区间等）
     * @return {@link TableDataInfo} 分页表格数据对象
     */
    @PreAuthorize("@ss.hasPermi('system:user:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysUser user)
    {
        // 开启 PageHelper 分页上下文，确保后续主查询自动拼接 COUNT 与 LIMIT
        startPage();
        List<SysUser> list = userService.selectUserList(user);
        return getDataTable(list);
    }

    /**
     * 导出用户数据为 Excel 文件
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysUserService#selectUserList(SysUser)} 查询满足筛选条件及当前操作者数据范围的全部用户；
     * 2. 使用 {@link ExcelUtil} 按 {@link SysUser} 实体注解导出列配置，将数据写入 HTTP 响应流生成「用户数据」Excel 文件。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读导出）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:export')")}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.EXPORT)}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：列表为空时导出仅含表头的空工作簿；底层 IO 或 Excel 生成异常由全局异常处理器捕获。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户管理页面点击「导出」触发 {@code POST /system/user/export}。</li>
     *   <li>内部依赖：调用 {@link ISysUserService#selectUserList(SysUser)} 与 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：完整链路 {@code POST /system/user/export → SysUserServiceImpl.selectUserList → SysUserMapper.selectUserList → sys_user / sys_dept / sys_user_role / sys_role}，并输出二进制流至响应。</li>
     *   <li>返回流向：无返回值（{@code void}），文件内容通过 {@link HttpServletResponse} 直接返回给客户端下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于承载导出的 Excel 文件流
     * @param user     用户筛选条件对象，决定需要导出的用户数据集
     */
    @Log(title = "用户管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:user:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysUser user)
    {
        List<SysUser> list = userService.selectUserList(user);
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        util.exportExcel(response, list, "用户数据");
    }

    /**
     * 批量导入用户数据
     * <p>
     * 核心业务逻辑：
     * 1. 通过 {@link ExcelUtil#importExcel(java.io.InputStream)} 解析上传的 Excel 文件输入流为 {@link SysUser} 列表；
     * 2. 通过 {@link BaseController#getUsername()} 获取当前登录操作人账号名；
     * 3. 调用 {@link ISysUserService#importUser(List, Boolean, String)} 逐行执行数据校验（Bean Validation）、部门数据范围校验、初始密码读取与加密、新增或按 {@code updateSupport} 更新已存在账号，并汇总导入结果文案返回。
     * <p>
     * 事务/权限/校验标注：Controller 与 {@code SysUserServiceImpl.importUser} 均未声明 {@code @Transactional}（单行逐条校验并捕获异常汇总失败明细）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:import')")}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.IMPORT)}；内部对每行实体调用 {@code BeanValidators} 校验。
     * <p>
     * 边界与异常：
     * - 声明 {@code throws Exception}，当文件流读取失败或 Excel 格式不合法时直接抛出解析异常；
     * - 当解析后用户列表为空或存在任意一条校验/权限/重复失败记录时，{@code userService.importUser} 抛出 {@link com.doupi.common.exception.ServiceException}，携带汇总的逐条错误原因供前端弹窗展示。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户导入弹窗上传文件后发起 {@code POST /system/user/importData}。</li>
     *   <li>内部依赖：调用 {@link ExcelUtil#importExcel(java.io.InputStream)}、{@link BaseController#getUsername()}、{@link ISysUserService#importUser(List, Boolean, String)} 及 {@link BaseController#success(String)}。</li>
     *   <li>下游交互：完整链路 {@code POST /system/user/importData → SysUserServiceImpl.importUser → SysUserMapper.selectUserByUserName / insertUser / updateUser、SysDeptServiceImpl.checkDeptDataScope、SysConfigServiceImpl.selectConfigByKey → sys_user / sys_dept / sys_config}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code msg} 为全部导入成功的汇总信息）给前端提示用户。</li>
     * </ul>
     *
     * @param file          上传的 Excel 文件对象（{@code MultipartFile}，非空）
     * @param updateSupport 是否覆盖更新已存在的用户数据（{@code true} 允许更新已存在且有权限操作的非超管用户，{@code false} 遇到重名账号记为失败）
     * @return {@link AjaxResult} 导入成功摘要响应
     * @throws Exception 文件读取失败、Excel 解析异常或业务校验失败抛出 {@link com.doupi.common.exception.ServiceException}
     */
    @Log(title = "用户管理", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('system:user:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, boolean updateSupport) throws Exception
    {
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        List<SysUser> userList = util.importExcel(file.getInputStream());
        String operName = getUsername();
        String message = userService.importUser(userList, updateSupport, operName);
        return success(message);
    }

    /**
     * 下载用户导入 Excel 模板
     * <p>
     * 核心业务逻辑：
     * 构建 {@link SysUser} 对应的 {@link ExcelUtil} 实例，调用 {@code importTemplateExcel} 输出仅包含规范表头和示例/批注约束的空白导入模板至响应流。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}；无 {@code @PreAuthorize} 权限注解（已登录认证用户即可下载模板，受全局安全配置约束）；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：无入参业务校验，响应写入异常由全局异常机制或容器处理。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户导入弹窗点击「下载模板」发起 {@code POST /system/user/importTemplate}。</li>
     *   <li>内部依赖：调用 {@link ExcelUtil#importTemplateExcel(HttpServletResponse, String)}。</li>
     *   <li>下游交互：不访问数据库，直接基于 {@link SysUser} 字段注解元数据生成 Excel 流写入 {@link HttpServletResponse}。</li>
     *   <li>返回流向：无返回值（{@code void}），模板文件流直接响应给浏览器下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于输出「用户数据」导入模板 Excel 流
     */
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SysUser> util = new ExcelUtil<SysUser>(SysUser.class);
        util.importTemplateExcel(response, "用户数据");
    }

    /**
     * 根据用户编号获取详细信息及表单下拉基础数据（岗位列表与角色列表）
     * <p>
     * 核心业务逻辑：
     * 1. 创建 {@link AjaxResult} 成功响应容器；
     * 2. 若路径传入了 {@code userId}（编辑用户场景）：先调用 {@link ISysUserService#checkUserDataScope(Long)} 校验数据权限，再查询用户实体、已绑定岗位 ID 集合（{@code postIds}）及已绑定角色 ID 集合（{@code roleIds}）放入响应；若未传 {@code userId}（新增用户打开弹窗场景）则跳过用户信息查询；
     * 3. 查询当前数据权限内的全部角色列表，若目标 {@code userId} 非超级管理员则过滤掉超级管理员角色，防止误授超管权限；同时查询全部岗位选项（{@code posts}）一并返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:query')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：兼容 {@code GET /system/user/}（{@code userId} 为 {@code null}）与 {@code GET /system/user/{userId}} 两条路径；若非超管操作者查询无数据权限的目标用户，{@code checkUserDataScope} 抛出 {@link com.doupi.common.exception.ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台点击「新增用户」或「修改用户」打开表单弹窗时触发 {@code GET /system/user/} 或 {@code GET /system/user/{userId}}。</li>
     *   <li>内部依赖：调用 {@link ISysUserService#checkUserDataScope(Long)}、{@link ISysUserService#selectUserById(Long)}、{@link ISysPostService#selectPostListByUserId(Long)}、{@link ISysRoleService#selectRoleAll()}、{@link ISysPostService#selectPostAll()} 及 {@link SecurityUtils#isAdmin(Long)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/user/{userId} → SysUserServiceImpl / SysPostServiceImpl / SysRoleServiceImpl → SysUserMapper / SysPostMapper / SysRoleMapper → sys_user / sys_dept / sys_user_post / sys_post / sys_user_role / sys_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}，扩展字段包含 {@code data}（{@link SysUser}）、{@code postIds}、{@code roleIds}、{@code roles}、{@code posts}，供前端表单初始化下拉框与回显。</li>
     * </ul>
     *
     * @param userId 用户主键 ID（可选路径参数，新增初始化时为 {@code null}，编辑回显时为目标用户 ID）
     * @return {@link AjaxResult} 包含用户详情与可选角色/岗位集合的复合响应对象
     */
    @PreAuthorize("@ss.hasPermi('system:user:query')")
    @GetMapping(value = { "/", "/{userId}" })
    public AjaxResult getInfo(@PathVariable(value = "userId", required = false) Long userId)
    {
        AjaxResult ajax = AjaxResult.success();
        // 同一接口兼顾「新增初始化（无 userId）」与「编辑回显（有 userId）」，仅在传入 userId 时校验数据范围并查询详情
        if (StringUtils.isNotNull(userId))
        {
            userService.checkUserDataScope(userId);
            SysUser sysUser = userService.selectUserById(userId);
            ajax.put(AjaxResult.DATA_TAG, sysUser);
            ajax.put("postIds", postService.selectPostListByUserId(userId));
            ajax.put("roleIds", sysUser.getRoles().stream().map(SysRole::getRoleId).collect(Collectors.toList()));
        }
        List<SysRole> roles = roleService.selectRoleAll();
        // 仅当查看/编辑超级管理员自身时保留超管角色选项，其余场景剔除超管角色避免越权授予
        ajax.put("roles", SecurityUtils.isAdmin(userId) ? roles : roles.stream().filter(r -> !r.isAdmin()).collect(Collectors.toList()));
        ajax.put("posts", postService.selectPostAll());
        return ajax;
    }

    /**
     * 新增保存用户
     * <p>
     * 核心业务逻辑：
     * 1. 通过 {@code @Validated} 对 {@link SysUser} 执行 Bean 校验；
     * 2. 调用 {@link ISysDeptService#checkDeptDataScope(Long)} 与 {@link ISysRoleService#checkRoleDataScope(Long...)} 校验目标部门与拟分配角色均在当前操作者的数据权限范围内；
     * 3. 依次校验登录账号（{@code userName}）、非空手机号（{@code phonenumber}）、非空邮箱（{@code email}）在未删除用户中的唯一性；
     * 4. 从服务端会话获取当前操作人作为 {@code createBy}，使用 {@link SecurityUtils#encryptPassword(String)} 对明文密码进行 BCrypt 加密，最后调用 {@link ISysUserService#insertUser(SysUser)} 写入用户主表及用户-岗位、用户-角色关联表。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysUserServiceImpl.insertUser} 开启 {@code @Transactional} 保障主表与岗位/角色关联写入原子性；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:add')")}；参数校验 {@code @Validated}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.INSERT)}。
     * <p>
     * 边界与异常：部门或角色越权时抛出 {@link com.doupi.common.exception.ServiceException}；手机号或邮箱为空字符串时不触发唯一性校验，避免空值误判冲突；唯一性冲突直接返回 {@link AjaxResult#error(String)}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台新增用户表单点击「确定」提交 {@code POST /system/user}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#checkDeptDataScope(Long)}、{@link ISysRoleService#checkRoleDataScope(Long...)}、{@link ISysUserService} 唯一性校验与插入方法、{@link SecurityUtils#encryptPassword(String)}。</li>
     *   <li>下游交互：完整链路 {@code POST /system/user → SysDeptServiceImpl.checkDeptDataScope / SysRoleServiceImpl.checkRoleDataScope / SysUserServiceImpl.insertUser → SysDeptMapper / SysRoleMapper / SysUserMapper / SysUserPostMapper / SysUserRoleMapper → sys_dept / sys_role / sys_user / sys_user_post / sys_user_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（成功 {@code code=200} 或唯一性冲突失败提示）给前端刷新列表。</li>
     * </ul>
     *
     * @param user 新增用户实体请求体（包含账号、昵称、密码、部门 ID、岗位 ID 数组、角色 ID 数组等，受 {@code @Validated} 校验）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:user:add')")
    @Log(title = "用户管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysUser user)
    {
        // 前置校验目标部门与拟授予角色的数据范围，防止通过接口越权创建跨部门或高权限账号
        deptService.checkDeptDataScope(user.getDeptId());
        roleService.checkRoleDataScope(user.getRoleIds());
        if (!userService.checkUserNameUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，登录账号已存在");
        }
        else if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，手机号码已存在");
        }
        else if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user))
        {
            return error("新增用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        user.setCreateBy(getUsername());
        user.setPassword(SecurityUtils.encryptPassword(user.getPassword()));
        return toAjax(userService.insertUser(user));
    }

    /**
     * 修改保存用户
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysUserService#checkUserAllowed(SysUser)} 禁止编辑超级管理员账号；
     * 2. 依次校验当前操作者对目标用户（{@code userId}）、目标归属部门（{@code deptId}）及拟配置角色集合（{@code roleIds}）的数据权限；
     * 3. 校验账号、非空手机号、非空邮箱在排除当前用户 ID 后是否仍保持唯一；
     * 4. 填充更新人 {@code updateBy} 并调用 {@link ISysUserService#updateUser(SysUser)} 重建用户-角色、用户-岗位关联并更新用户主表信息。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysUserServiceImpl.updateUser} 开启 {@code @Transactional} 保障关联删插与主表更新原子性；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:edit')")}；参数校验 {@code @Validated}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.UPDATE)}。
     * <p>
     * 边界与异常：修改超管或越权修改用户/部门/角色时抛出 {@link com.doupi.common.exception.ServiceException}；此接口不更新密码（密码变更走独立重置接口）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台编辑用户弹窗保存时提交 {@code PUT /system/user}。</li>
     *   <li>内部依赖：调用 {@link ISysUserService}（权限/唯一性校验与更新）、{@link ISysDeptService#checkDeptDataScope(Long)}、{@link ISysRoleService#checkRoleDataScope(Long...)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/user → SysUserServiceImpl.updateUser → SysUserRoleMapper.deleteUserRoleByUserId / batchUserRole + SysUserPostMapper.deleteUserPostByUserId / batchUserPost + SysUserMapper.updateUser → sys_user_role / sys_user_post / sys_user / sys_dept / sys_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（操作成功或唯一性冲突提示）给前端。</li>
     * </ul>
     *
     * @param user 待修改的用户实体请求体（需包含 {@code userId} 及更新字段，受 {@code @Validated} 校验）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysUser user)
    {
        // 多重权限防线：先禁止修改超管，再依次校验原用户、新部门及新角色均在当前操作者数据范围内
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        deptService.checkDeptDataScope(user.getDeptId());
        roleService.checkRoleDataScope(user.getRoleIds());
        if (!userService.checkUserNameUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，登录账号已存在");
        }
        else if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，手机号码已存在");
        }
        else if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user))
        {
            return error("修改用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        user.setUpdateBy(getUsername());
        return toAjax(userService.updateUser(user));
    }

    /**
     * 批量删除用户
     * <p>
     * 核心业务逻辑：
     * 1. 先检查待删除 {@code userIds} 数组中是否包含当前登录操作人自身 ID（{@link BaseController#getUserId()}），若包含则立即拒绝并返回错误提示，防止管理员误删当前登录账号；
     * 2. 调用 {@link ISysUserService#deleteUserByIds(Long[])} 逐个校验非超管及数据范围权限，然后清理用户-角色、用户-岗位关联并将用户主表标记逻辑删除（{@code del_flag = '2'}）。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysUserServiceImpl.deleteUserByIds} 开启 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:remove')")}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.DELETE)}。
     * <p>
     * 边界与异常：包含当前用户自身直接返回 {@link AjaxResult#error(String)}；包含超级管理员或越权用户时下游抛出 {@link com.doupi.common.exception.ServiceException} 并整体回滚。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户列表行内「删除」或顶部「批量删除」发起 {@code DELETE /system/user/{userIds}}。</li>
     *   <li>内部依赖：调用 {@link ArrayUtils#contains(Object[], Object)}、{@link BaseController#getUserId()}、{@link ISysUserService#deleteUserByIds(Long[])} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code DELETE /system/user/{userIds} → SysUserServiceImpl.deleteUserByIds → SysUserRoleMapper.deleteUserRole + SysUserPostMapper.deleteUserPost + SysUserMapper.deleteUserByIds → sys_user_role / sys_user_post / sys_user}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端更新表格状态。</li>
     * </ul>
     *
     * @param userIds 待删除的用户 ID 数组（路径变量，逗号分隔自动解析为 {@code Long[]}）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:user:remove')")
    @Log(title = "用户管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{userIds}")
    public AjaxResult remove(@PathVariable Long[] userIds)
    {
        // 防呆拦截：禁止管理员在批量删除操作中删除自己正在使用的登录账号
        if (ArrayUtils.contains(userIds, getUserId()))
        {
            return error("当前用户不能删除");
        }
        return toAjax(userService.deleteUserByIds(userIds));
    }

    /**
     * 重置指定用户登录密码
     * <p>
     * 核心业务逻辑：
     * 1. 校验目标用户非超级管理员（{@link ISysUserService#checkUserAllowed(SysUser)}）及当前操作者对其拥有数据范围权限（{@link ISysUserService#checkUserDataScope(Long)}）；
     * 2. 使用 {@link SecurityUtils#encryptPassword(String)} 对新密码做 BCrypt 不可逆哈希加密，并写入 {@code updateBy}；
     * 3. 调用 {@link ISysUserService#resetPwd(SysUser)} 更新密码字段及密码最后修改时间（{@code pwd_update_date}）。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（单表字段更新）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:resetPwd')")}；无 {@code @Validated}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.UPDATE)}。
     * <p>
     * 边界与异常：尝试重置超管密码或越权重置他人密码时抛出 {@link com.doupi.common.exception.ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户行操作「重置密码」弹窗确认时提交 {@code PUT /system/user/resetPwd}。</li>
     *   <li>内部依赖：调用 {@link ISysUserService#checkUserAllowed(SysUser)}、{@link ISysUserService#checkUserDataScope(Long)}、{@link SecurityUtils#encryptPassword(String)}、{@link BaseController#getUsername()}、{@link ISysUserService#resetPwd(SysUser)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/user/resetPwd → SysUserServiceImpl.resetPwd → SysUserMapper.resetUserPwd → sys_user}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端提示重置结果。</li>
     * </ul>
     *
     * @param user 携带目标 {@code userId} 与明文新密码 {@code password} 的用户对象
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:user:resetPwd')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/resetPwd")
    public AjaxResult resetPwd(@RequestBody SysUser user)
    {
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        user.setPassword(SecurityUtils.encryptPassword(user.getPassword()));
        user.setUpdateBy(getUsername());
        return toAjax(userService.resetPwd(user));
    }

    /**
     * 修改用户启停状态
     * <p>
     * 核心业务逻辑：
     * 1. 校验目标用户非超级管理员且在当前操作者数据范围内；
     * 2. 设置服务端操作人 {@code updateBy} 并调用 {@link ISysUserService#updateUserStatus(SysUser)} 更新账号 {@code status} 字段。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（单表状态更新）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:edit')")}；无 {@code @Validated}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.UPDATE)}。
     * <p>
     * 边界与异常：禁止停用超级管理员或跨权限修改他人账号状态，违反时抛出 {@link com.doupi.common.exception.ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户列表行内「状态开关」切换时触发 {@code PUT /system/user/changeStatus}。</li>
     *   <li>内部依赖：调用 {@link ISysUserService#checkUserAllowed(SysUser)}、{@link ISysUserService#checkUserDataScope(Long)}、{@link BaseController#getUsername()}、{@link ISysUserService#updateUserStatus(SysUser)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/user/changeStatus → SysUserServiceImpl.updateUserStatus → SysUserMapper.updateUserStatus → sys_user}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端同步状态开关 UI。</li>
     * </ul>
     *
     * @param user 携带目标 {@code userId} 与目标 {@code status}（{@code "0"} 正常，{@code "1"} 停用）的用户对象
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody SysUser user)
    {
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        user.setUpdateBy(getUsername());
        return toAjax(userService.updateUserStatus(user));
    }

    /**
     * 根据用户编号查询用户信息及角色分配状态列表
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysUserService#selectUserById(Long)} 查询目标用户基础信息；
     * 2. 调用 {@link ISysRoleService#selectRolesByUserId(Long)} 查询当前数据范围内的全量角色并标记目标用户已持有的角色（{@code flag = true}）；
     * 3. 若目标用户不是超级管理员，则从可选角色集合中过滤掉超级管理员角色，随用户对象一并封装返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:query')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：当 {@code userId} 不存在时 {@code user} 为 {@code null}，{@code SecurityUtils.isAdmin(userId)} 返回 {@code false} 并正常返回过滤后的角色列表。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户管理「分配角色」页面加载时通过 {@code GET /system/user/authRole/{userId}} 触发。</li>
     *   <li>内部依赖：调用 {@link ISysUserService#selectUserById(Long)}、{@link ISysRoleService#selectRolesByUserId(Long)} 及 {@link SecurityUtils#isAdmin(Long)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/user/authRole/{userId} → SysUserServiceImpl.selectUserById / SysRoleServiceImpl.selectRolesByUserId → SysUserMapper.selectUserById / SysRoleMapper.selectRolePermissionByUserId + selectRoleList → sys_user / sys_dept / sys_user_role / sys_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（包含 {@code user} 与 {@code roles} 键）供前端分配角色勾选列表渲染。</li>
     * </ul>
     *
     * @param userId 目标用户主键 ID（路径变量，必填）
     * @return {@link AjaxResult} 成功响应，包含 {@code user}（用户详情）和 {@code roles}（带选中标记的角色列表）
     */
    @PreAuthorize("@ss.hasPermi('system:user:query')")
    @GetMapping("/authRole/{userId}")
    public AjaxResult authRole(@PathVariable("userId") Long userId)
    {
        AjaxResult ajax = AjaxResult.success();
        SysUser user = userService.selectUserById(userId);
        List<SysRole> roles = roleService.selectRolesByUserId(userId);
        ajax.put("user", user);
        // 非超级管理员账号禁止展示/分配超级管理员角色，防止前端误勾选提升权限
        ajax.put("roles", SecurityUtils.isAdmin(userId) ? roles : roles.stream().filter(r -> !r.isAdmin()).collect(Collectors.toList()));
        return ajax;
    }

    /**
     * 保存用户角色授权关系
     * <p>
     * 核心业务逻辑：
     * 1. 校验当前操作者具备目标用户（{@code userId}）及拟授予角色集合（{@code roleIds}）的数据权限；
     * 2. 调用 {@link ISysUserService#insertUserAuth(Long, Long[])} 先删除该用户原有全部角色关联，再批量写入本次提交的角色关联。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysUserServiceImpl.insertUserAuth} 开启 {@code @Transactional} 保障先删后插原子性；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:edit')")}；记录操作日志 {@code @Log(title = "用户管理", businessType = BusinessType.GRANT)}。
     * <p>
     * 边界与异常：若 {@code roleIds} 为空或空数组，仅清空该用户既有角色而不插入新记录；用户或角色不在操作者数据范围内时抛出 {@link com.doupi.common.exception.ServiceException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台「分配角色」页面点击「提交」时发起 {@code PUT /system/user/authRole}。</li>
     *   <li>内部依赖：调用 {@link ISysUserService#checkUserDataScope(Long)}、{@link ISysRoleService#checkRoleDataScope(Long...)}、{@link ISysUserService#insertUserAuth(Long, Long[])} 及 {@link BaseController#success()}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/user/authRole → SysUserServiceImpl.insertUserAuth → SysUserRoleMapper.deleteUserRoleByUserId + batchUserRole → sys_user_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult#success()} 给前端确认授权成功。</li>
     * </ul>
     *
     * @param userId  被授权的目标用户主键 ID（查询/表单参数，必填）
     * @param roleIds 授予的角色 ID 数组（查询/表单参数，可为空表示清空全部角色）
     * @return {@link AjaxResult} 操作成功响应
     */
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    @Log(title = "用户管理", businessType = BusinessType.GRANT)
    @PutMapping("/authRole")
    public AjaxResult insertAuthRole(Long userId, Long[] roleIds)
    {
        userService.checkUserDataScope(userId);
        roleService.checkRoleDataScope(roleIds);
        userService.insertUserAuth(userId, roleIds);
        return success();
    }

    /**
     * 获取部门树形结构列表（用于用户列表左侧组织架构树筛选）
     * <p>
     * 核心业务逻辑：
     * 调用 {@link ISysDeptService#selectDeptTreeList(SysDept)} 查询当前登录用户数据权限内的部门列表（受 {@code @DataScope(deptAlias = "d")} 过滤），并按父子层级组装为前端 {@link com.doupi.common.core.domain.TreeSelect} 树结构返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:user:list')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：支持按 {@code deptName}、{@code status} 等条件过滤部门节点；当所有节点均非彼此子部门或数据权限仅包含叶子部门时，{@code buildDeptTree} 会直接返回平铺节点避免树构建为空。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台用户管理页面加载左侧部门树组件时发起 {@code GET /system/user/deptTree}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#selectDeptTreeList(SysDept)} 及 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/user/deptTree → SysDeptServiceImpl.selectDeptTreeList / selectDeptList → SysDeptMapper.selectDeptList → sys_dept}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code List<TreeSelect>}）供左侧部门树控件渲染。</li>
     * </ul>
     *
     * @param dept 部门筛选条件对象（可为空字段，常用于按部门名称搜索过滤树节点）
     * @return {@link AjaxResult} 成功响应，{@code data} 字段为部门树节点列表
     */
    @PreAuthorize("@ss.hasPermi('system:user:list')")
    @GetMapping("/deptTree")
    public AjaxResult deptTree(SysDept dept)
    {
        return success(deptService.selectDeptTreeList(dept));
    }
}
