package com.doupi.web.controller.system;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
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
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysDept;
import com.doupi.common.core.domain.entity.SysRole;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.framework.web.service.SysPermissionService;
import com.doupi.framework.web.service.TokenService;
import com.doupi.system.domain.SysUserRole;
import com.doupi.system.service.ISysDeptService;
import com.doupi.system.service.ISysRoleService;
import com.doupi.system.service.ISysUserService;

/**
 * 角色信息控制器（所属分层：Controller，所属模块：doupi-admin 系统管理 Web 层）
 * <p>
 * 核心职责与功能定位：
 * 对外暴露管理后台「角色管理」模块的 RESTful 接口（路由前缀 {@code /system/role}），
 * 负责接收角色列表查询、Excel 导出、角色详情查看、新增与修改、数据权限范围配置、
 * 启停状态切换、批量删除、角色下用户授权与取消授权以及关联部门树查询等 HTTP 请求，
 * 完成权限注解鉴权、参数校验与响应结果封装。
 * <p>
 * 业务定位与适用场景：
 * 服务于校园办公平台管理后台 RBAC 权限体系中的角色配置与授权中心，供具备对应
 * {@code system:role:*} 权限的管理员维护岗位角色定义、菜单权限、数据范围及人员绑定关系。
 * <p>
 * 核心依赖组件：
 * {@link ISysRoleService}（角色业务核心处理）、{@link ISysUserService}（关联用户查询与当前用户重载）、
 * {@link ISysDeptService}（角色数据范围部门树查询）、{@link SysPermissionService}（菜单权限重算）、
 * {@link TokenService}（Redis 会话缓存刷新）、{@link ExcelUtil}（POI Excel 导出），
 * 并依托 Spring Security（{@code @PreAuthorize}）、操作日志切面（{@code @Log}）、
 * Jakarta Validation（{@code @Validated}）及父类 {@link BaseController}（PageHelper 分页与统一响应）。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端通过 {@code /system/role/**} 发起 HTTP 请求，经 Spring Security 鉴权与 {@code @Log} 切面拦截后路由至本类各接口方法。</li>
 *   <li>下游依赖：调用 {@link ISysRoleService}、{@link ISysUserService}、{@link ISysDeptService}、{@link SysPermissionService}、{@link TokenService}，
 *       经 Service 与 Mapper 层间接读写 {@code sys_role}、{@code sys_role_menu}、{@code sys_role_dept}、{@code sys_user_role}、{@code sys_user}、{@code sys_dept}、{@code sys_menu} 等表及 Redis 登录会话缓存。</li>
 * </ul>
 * 
 * @author doupi
 */
@RestController
@RequestMapping("/system/role")
public class SysRoleController extends BaseController
{
    /** 角色业务服务接口，负责角色 CRUD、唯一性校验、数据范围校验及菜单/部门/用户关联维护 */
    @Autowired
    private ISysRoleService roleService;

    /** 令牌会话服务，用于在角色权限变更后同步刷新 Redis 中当前登录用户的缓存权限 */
    @Autowired
    private TokenService tokenService;

    /** 权限计算服务，用于在修改角色后重新汇总非超级管理员用户的菜单权限集合 */
    @Autowired
    private SysPermissionService permissionService;

    /** 用户业务服务接口，用于查询角色已分配/未分配用户及重新加载当前登录用户信息 */
    @Autowired
    private ISysUserService userService;

    /** 部门业务服务接口，用于获取角色数据权限对应的部门 ID 列表及全量部门树 */
    @Autowired
    private ISysDeptService deptService;

    /**
     * 分页查询角色列表
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link BaseController#startPage()} 从当前 HTTP 请求中解析分页参数（{@code pageNum}、{@code pageSize}、排序字段）并绑定至 PageHelper 线程上下文；
     * 2. 调用 {@link ISysRoleService#selectRoleList(SysRole)} 按角色名称、权限字符、状态、创建时间等条件查询角色列表（受 {@code @DataScope(deptAlias = "d")} 数据范围切面过滤）；
     * 3. 调用 {@link BaseController#getDataTable(List)} 封装分页总条数与当前页数据集合返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:list')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：当查询条件均为空时返回当前用户数据权限内的全量分页角色；若分页参数缺失则沿用 {@code PageUtils} 默认分页规则；底层 SQL 异常交由全局异常处理器兜底。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端角色列表页通过 {@code GET /system/role/list} 触发。</li>
     *   <li>内部依赖：依次调用 {@link BaseController#startPage()}、{@link ISysRoleService#selectRoleList(SysRole)}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/role/list → SysRoleServiceImpl.selectRoleList → SysRoleMapper.selectRoleList → sys_role / sys_user_role / sys_user / sys_dept}。</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（含 {@code code}、{@code msg}、{@code rows}、{@code total}）序列化为 JSON 响应给前端表格组件渲染。</li>
     * </ul>
     *
     * @param role 角色查询条件对象（支持 {@code roleId}、{@code roleName}、{@code roleKey}、{@code status} 及 {@code params.beginTime/endTime} 等筛选条件，可为空字段）
     * @return {@link TableDataInfo} 分页表格数据对象，{@code rows} 为 {@link SysRole} 列表，{@code total} 为总记录数
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysRole role)
    {
        // 开启 PageHelper 线程级分页拦截，仅对紧随其后的第一条查询 SQL 生效
        startPage();
        List<SysRole> list = roleService.selectRoleList(role);
        return getDataTable(list);
    }

    /**
     * 导出角色数据为 Excel 文件
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysRoleService#selectRoleList(SysRole)} 根据筛选条件查询全量符合数据权限的角色列表（不分页）；
     * 2. 构建 {@link ExcelUtil} 实例并调用 {@code exportExcel} 将角色集合写入 {@link HttpServletResponse} 输出流，生成名为「角色数据」的 Excel 文件下载响应。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读导出）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:export')")}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.EXPORT)}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：当查询结果为空列表时仍会导出仅含表头的空 Excel 文件；流写入异常由 {@link ExcelUtil} 内部处理或向上抛出。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端角色列表页点击「导出」按钮发起 {@code POST /system/role/export} 请求。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#selectRoleList(SysRole)} 与 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：完整链路 {@code POST /system/role/export → SysRoleServiceImpl.selectRoleList → SysRoleMapper.selectRoleList → sys_role / sys_user_role / sys_user / sys_dept}，并将二进制流写入 HTTP 响应。</li>
     *   <li>返回流向：无方法返回值（{@code void}），文件流直接通过 {@link HttpServletResponse} 下发至浏览器触发文件下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于设置下载响应头并输出 Excel 二进制文件流（非空）
     * @param role     角色筛选条件对象（字段含义同列表查询，用于限定导出范围）
     */
    @Log(title = "角色管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:role:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysRole role)
    {
        List<SysRole> list = roleService.selectRoleList(role);
        ExcelUtil<SysRole> util = new ExcelUtil<SysRole>(SysRole.class);
        util.exportExcel(response, list, "角色数据");
    }

    /**
     * 根据角色编号获取详细信息
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysRoleService#checkRoleDataScope(Long...)} 校验当前登录用户是否具备访问该角色的数据权限；
     * 2. 调用 {@link ISysRoleService#selectRoleById(Long)} 查询角色完整详情并封装为 {@link AjaxResult} 成功响应。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:query')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：若当前用户非超级管理员且目标角色不在其数据权限范围内，{@code checkRoleDataScope} 会抛出 {@link com.doupi.common.exception.ServiceException}（"没有权限访问角色数据！"），由全局异常处理器统一捕获返回错误 JSON；若 {@code roleId} 不存在则返回 {@code data} 为 {@code null}（非超管情况下前置数据范围校验会先拦截）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端打开角色编辑或分配数据权限弹窗时通过 {@code GET /system/role/{roleId}} 触发。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#checkRoleDataScope(Long...)}、{@link ISysRoleService#selectRoleById(Long)} 及 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/role/{roleId} → SysRoleServiceImpl.checkRoleDataScope / selectRoleById → SysRoleMapper.selectRoleList / selectRoleById → sys_role / sys_user_role / sys_user / sys_dept}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@link SysRole} 实例）供前端回填角色表单数据。</li>
     * </ul>
     *
     * @param roleId 角色主键 ID（路径变量，必填正整数）
     * @return {@link AjaxResult} 成功响应，{@code data} 字段携带对应的 {@link SysRole} 详情对象
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping(value = "/{roleId}")
    public AjaxResult getInfo(@PathVariable Long roleId)
    {
        // 非超级管理员需先校验是否具备该角色的数据访问范围，防止越权横向查询
        roleService.checkRoleDataScope(roleId);
        return success(roleService.selectRoleById(roleId));
    }

    /**
     * 新增保存角色
     * <p>
     * 核心业务逻辑：
     * 1. 通过 {@code @Validated} 校验请求体 {@link SysRole} 的必填与格式约束；
     * 2. 调用 {@link ISysRoleService#checkRoleNameUnique(SysRole)} 与 {@link ISysRoleService#checkRoleKeyUnique(SysRole)} 依次校验角色名称与角色权限字符（{@code roleKey}）在未删除角色中是否唯一；
     * 3. 绑定创建人（当前登录用户名 {@link BaseController#getUsername()}），调用 {@link ISysRoleService#insertRole(SysRole)} 写入角色主表并批量绑定角色菜单关联表。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysRoleServiceImpl.insertRole} 开启 {@code @Transactional} 保障角色主表与菜单关联写入原子性；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:add')")}；参数校验 {@code @Validated}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.INSERT)}。
     * <p>
     * 边界与异常：若角色名称或权限字符重复则返回错误提示 {@link AjaxResult#error(String)}；Bean 校验不通过抛出 {@code MethodArgumentNotValidException} 由全局异常处理。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色管理页点击「新增」提交表单，触发 {@code POST /system/role}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#checkRoleNameUnique(SysRole)}、{@link ISysRoleService#checkRoleKeyUnique(SysRole)}、{@link BaseController#getUsername()}、{@link ISysRoleService#insertRole(SysRole)} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code POST /system/role → SysRoleServiceImpl.checkRoleNameUnique / checkRoleKeyUnique / insertRole → SysRoleMapper.checkRoleNameUnique / checkRoleKeyUnique / insertRole + SysRoleMenuMapper.batchRoleMenu → sys_role / sys_role_menu}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（成功 {@code code=200} 或唯一性冲突失败提示）给前端弹窗关闭并刷新列表。</li>
     * </ul>
     *
     * @param role 角色实体请求体（包含 {@code roleName}、{@code roleKey}、{@code roleSort}、{@code status}、{@code menuIds} 等，受 {@code @Validated} 校验）
     * @return {@link AjaxResult} 操作结果，受影响行数大于 0 返回成功，唯一性校验失败或插入失败返回错误消息
     */
    @PreAuthorize("@ss.hasPermi('system:role:add')")
    @Log(title = "角色管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysRole role)
    {
        if (!roleService.checkRoleNameUnique(role))
        {
            return error("新增角色'" + role.getRoleName() + "'失败，角色名称已存在");
        }
        else if (!roleService.checkRoleKeyUnique(role))
        {
            return error("新增角色'" + role.getRoleName() + "'失败，角色权限已存在");
        }
        // 由服务端会话推导创建人，避免前端伪造审计字段
        role.setCreateBy(getUsername());
        return toAjax(roleService.insertRole(role));

    }

    /**
     * 修改保存角色并刷新当前登录用户权限缓存
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysRoleService#checkRoleAllowed(SysRole)} 禁止修改超级管理员角色（{@code roleId == 1L}）；
     * 2. 调用 {@link ISysRoleService#checkRoleDataScope(Long...)} 校验当前操作者是否具备该角色的数据访问权限；
     * 3. 分别校验角色名称与角色权限字符在排除自身 ID 后是否唯一；
     * 4. 设置更新人并调用 {@link ISysRoleService#updateRole(SysRole)} 更新角色主表并重建角色-菜单关联；
     * 5. 若更新成功，获取当前 {@link LoginUser}，当登录主体非超级管理员时，重新从数据库加载其用户对象与菜单权限集合并刷新 Redis 会话缓存，使权限变更立即生效。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysRoleServiceImpl.updateRole} 开启 {@code @Transactional} 保障角色更新与菜单关联重建一致；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:edit')")}；参数校验 {@code @Validated}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.UPDATE)}。
     * <p>
     * 边界与异常：修改超级管理员角色或越权修改无数据权限角色时，下游抛出 {@link com.doupi.common.exception.ServiceException}；仅刷新当前发起请求管理员的 Redis 会话缓存（超管默认拥有 {@code *. *. *} 全权限无需重算）；受影响行数为 0 时返回联系管理员错误。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色编辑弹窗提交修改，触发 {@code PUT /system/role}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService}（校验与更新）、{@link ISysUserService#selectUserByUserName(String)}、{@link SysPermissionService#getMenuPermission(SysUser)}、{@link TokenService#setLoginUser(LoginUser)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/role → SysRoleServiceImpl.updateRole / SysUserServiceImpl.selectUserByUserName / SysPermissionService.getMenuPermission / TokenService.setLoginUser → SysRoleMapper / SysRoleMenuMapper / SysUserMapper / SysMenuMapper → sys_role / sys_role_menu / sys_user / sys_menu + Redis 会话缓存}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（成功或失败消息）给前端确认操作结果。</li>
     * </ul>
     *
     * @param role 待更新的角色实体（需包含 {@code roleId} 及待保存属性与 {@code menuIds}，受 {@code @Validated} 校验）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysRole role)
    {
        // 先校验是否允许操作（禁止编辑超管角色）及数据范围，再校验唯一性，防止越权试探角色名/权限字符
        roleService.checkRoleAllowed(role);
        roleService.checkRoleDataScope(role.getRoleId());
        if (!roleService.checkRoleNameUnique(role))
        {
            return error("修改角色'" + role.getRoleName() + "'失败，角色名称已存在");
        }
        else if (!roleService.checkRoleKeyUnique(role))
        {
            return error("修改角色'" + role.getRoleName() + "'失败，角色权限已存在");
        }
        role.setUpdateBy(getUsername());
        
        if (roleService.updateRole(role) > 0)
        {
            // 更新缓存用户权限
            LoginUser loginUser = getLoginUser();
            // 超级管理员拥有全局通配权限无需重算；普通管理员若自身持有被修改角色，需即时刷新会话权限避免等待重登
            if (StringUtils.isNotNull(loginUser.getUser()) && !loginUser.getUser().isAdmin())
            {
                loginUser.setUser(userService.selectUserByUserName(loginUser.getUser().getUserName()));
                loginUser.setPermissions(permissionService.getMenuPermission(loginUser.getUser()));
                tokenService.setLoginUser(loginUser);
            }
            return success();
        }
        return error("修改角色'" + role.getRoleName() + "'失败，请联系管理员");
    }

    /**
     * 修改保存角色数据权限
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysRoleService#checkRoleAllowed(SysRole)} 禁止修改超级管理员角色的数据权限；
     * 2. 调用 {@link ISysRoleService#checkRoleDataScope(Long...)} 校验当前操作者对该角色拥有访问权；
     * 3. 调用 {@link ISysRoleService#authDataScope(SysRole)} 更新角色表的 {@code data_scope} 字段，清空原有 {@code sys_role_dept} 记录，并在自定义数据权限（{@code deptIds} 非空）时批量插入新的角色-部门关联。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysRoleServiceImpl.authDataScope} 开启 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:edit')")}；无 {@code @Validated}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.UPDATE)}。
     * <p>
     * 边界与异常：操作超级管理员或越权操作无权限角色时抛出 {@link com.doupi.common.exception.ServiceException}；当数据范围非「自定义部门」且 {@code deptIds} 为空数组时，下游仅更新 {@code data_scope} 并清空部门关联表，返回 {@code rows = 1}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色「数据权限」弹窗提交配置，触发 {@code PUT /system/role/dataScope}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#checkRoleAllowed(SysRole)}、{@link ISysRoleService#checkRoleDataScope(Long...)}、{@link ISysRoleService#authDataScope(SysRole)} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/role/dataScope → SysRoleServiceImpl.authDataScope → SysRoleMapper.updateRole + SysRoleDeptMapper.deleteRoleDeptByRoleId / batchRoleDept → sys_role / sys_role_dept}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（成功或失败状态）给前端。</li>
     * </ul>
     *
     * @param role 角色数据权限配置对象（需包含 {@code roleId}、{@code dataScope}、{@code deptCheckStrictly} 及自定义范围时的 {@code deptIds}）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/dataScope")
    public AjaxResult dataScope(@RequestBody SysRole role)
    {
        roleService.checkRoleAllowed(role);
        roleService.checkRoleDataScope(role.getRoleId());
        return toAjax(roleService.authDataScope(role));
    }

    /**
     * 修改角色启停状态
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysRoleService#checkRoleAllowed(SysRole)} 与 {@link ISysRoleService#checkRoleDataScope(Long...)} 拦截超级管理员及越权角色操作；
     * 2. 写入服务端当前登录用户名作为更新人 {@code updateBy}；
     * 3. 调用 {@link ISysRoleService#updateRoleStatus(SysRole)} 更新角色 {@code status} 状态字段（正常/停用）。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（单表更新操作）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:edit')")}；无 {@code @Validated}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.UPDATE)}。
     * <p>
     * 边界与异常：停用或启用超级管理员角色将抛出 {@link com.doupi.common.exception.ServiceException}（"不允许操作超级管理员角色"）；越权角色抛出无权访问异常。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色列表行内「状态开关」切换时触发 {@code PUT /system/role/changeStatus}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#checkRoleAllowed(SysRole)}、{@link ISysRoleService#checkRoleDataScope(Long...)}、{@link BaseController#getUsername()}、{@link ISysRoleService#updateRoleStatus(SysRole)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/role/changeStatus → SysRoleServiceImpl.updateRoleStatus → SysRoleMapper.updateRole → sys_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端决定是否保持开关切换后状态。</li>
     * </ul>
     *
     * @param role 仅需携带目标 {@code roleId} 与目标 {@code status}（{@code "0"} 正常，{@code "1"} 停用）的角色对象
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody SysRole role)
    {
        roleService.checkRoleAllowed(role);
        roleService.checkRoleDataScope(role.getRoleId());
        role.setUpdateBy(getUsername());
        return toAjax(roleService.updateRoleStatus(role));
    }

    /**
     * 批量删除角色
     * <p>
     * 核心业务逻辑：
     * 接收路径参数 {@code roleIds} 数组并委托 {@link ISysRoleService#deleteRoleByIds(Long[])} 执行：
     * 逐个校验非超管角色、数据权限范围以及是否仍被用户占用（{@code countUserRoleByRoleId > 0}），校验全部通过后批量清理角色-菜单、角色-部门关联及角色主表记录（逻辑删除 {@code del_flag = '2'}）。
     * <p>
     * 事务/权限/校验标注：Controller 无 {@code @Transactional}，由下游 {@code SysRoleServiceImpl.deleteRoleByIds} 开启 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:remove')")}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.DELETE)}。
     * <p>
     * 边界与异常：若数组中包含超级管理员角色、无权限角色或已绑定用户的角色，下游抛出 {@link com.doupi.common.exception.ServiceException} 并整体回滚，不会产生部分删除。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色列表点击「删除」或顶部「批量删除」触发 {@code DELETE /system/role/{roleIds}}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#deleteRoleByIds(Long[])} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code DELETE /system/role/{roleIds} → SysRoleServiceImpl.deleteRoleByIds → SysUserRoleMapper.countUserRoleByRoleId + SysRoleMenuMapper.deleteRoleMenu + SysRoleDeptMapper.deleteRoleDept + SysRoleMapper.deleteRoleByIds → sys_user_role / sys_role_menu / sys_role_dept / sys_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端刷新列表并提示删除结果。</li>
     * </ul>
     *
     * @param roleIds 待删除的角色 ID 数组（路径变量，逗号分隔自动绑定为 {@code Long[]}）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:remove')")
    @Log(title = "角色管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{roleIds}")
    public AjaxResult remove(@PathVariable Long[] roleIds)
    {
        return toAjax(roleService.deleteRoleByIds(roleIds));
    }

    /**
     * 获取角色下拉选择框全量列表
     * <p>
     * 核心业务逻辑：
     * 调用 {@link ISysRoleService#selectRoleAll()}（内部通过 AOP 代理走 {@code selectRoleList(new SysRole())} 以触发 {@code @DataScope} 切面），返回当前用户数据范围内的全部角色列表。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:query')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：不分页返回全部匹配角色；若无可用角色则返回空列表。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台其他模块或角色选择控件通过 {@code GET /system/role/optionselect} 获取下拉选项。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#selectRoleAll()} 及 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/role/optionselect → SysRoleServiceImpl.selectRoleAll → SysRoleServiceImpl.selectRoleList → SysRoleMapper.selectRoleList → sys_role / sys_user_role / sys_user / sys_dept}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code List<SysRole>}）供下拉选择组件渲染。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 成功响应，{@code data} 字段为角色列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping("/optionselect")
    public AjaxResult optionselect()
    {
        return success(roleService.selectRoleAll());
    }

    /**
     * 分页查询已分配指定角色的用户列表
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link BaseController#startPage()} 开启 PageHelper 分页上下文；
     * 2. 调用 {@link ISysUserService#selectAllocatedList(SysUser)} 查询指定 {@code roleId} 下已绑定的未删除用户列表（受 {@code @DataScope(deptAlias = "d", userAlias = "u")} 数据范围过滤）；
     * 3. 封装为 {@link TableDataInfo} 分页结果返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:list')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：若未传 {@code roleId} 则按 SQL 等值条件不会匹配任何已分配记录（返回空分页）；支持按用户名与手机号模糊筛选。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色「分配用户」页面加载已授权用户表格时发起 {@code GET /system/role/authUser/allocatedList}。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()}、{@link ISysUserService#selectAllocatedList(SysUser)} 及 {@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/role/authUser/allocatedList → SysUserServiceImpl.selectAllocatedList → SysUserMapper.selectAllocatedList → sys_user / sys_dept / sys_user_role / sys_role}。</li>
     *   <li>返回流向：返回 {@link TableDataInfo} 给前端已分配用户列表渲染。</li>
     * </ul>
     *
     * @param user 用户查询条件（需传入 {@code roleId} 指定目标角色，并可附带 {@code userName}、{@code phonenumber} 过滤）
     * @return {@link TableDataInfo} 分页表格数据对象
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/authUser/allocatedList")
    public TableDataInfo allocatedList(SysUser user)
    {
        startPage();
        List<SysUser> list = userService.selectAllocatedList(user);
        return getDataTable(list);
    }

    /**
     * 分页查询未分配指定角色的用户列表
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link BaseController#startPage()} 开启 PageHelper 分页上下文；
     * 2. 调用 {@link ISysUserService#selectUnallocatedList(SysUser)} 查询未关联目标 {@code roleId} 的有效用户列表（通过 {@code NOT IN} 排除同一用户拥有多角色时已绑定该角色的情况，并受 {@code @DataScope} 数据范围过滤）；
     * 3. 封装为 {@link TableDataInfo} 返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:list')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：多角色用户只要未绑定目标 {@code roleId} 仍会出现在候选列表；无匹配数据时返回空分页。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色「分配用户 → 添加用户」选择弹窗发起 {@code GET /system/role/authUser/unallocatedList}。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()}、{@link ISysUserService#selectUnallocatedList(SysUser)} 及 {@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/role/authUser/unallocatedList → SysUserServiceImpl.selectUnallocatedList → SysUserMapper.selectUnallocatedList → sys_user / sys_dept / sys_user_role / sys_role}。</li>
     *   <li>返回流向：返回 {@link TableDataInfo} 给前端待选用户列表渲染。</li>
     * </ul>
     *
     * @param user 用户查询条件（需传入 {@code roleId} 指定待排除的角色，并可附带 {@code userName}、{@code phonenumber} 过滤）
     * @return {@link TableDataInfo} 分页表格数据对象
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/authUser/unallocatedList")
    public TableDataInfo unallocatedList(SysUser user)
    {
        startPage();
        List<SysUser> list = userService.selectUnallocatedList(user);
        return getDataTable(list);
    }

    /**
     * 取消单个用户的角色授权
     * <p>
     * 核心业务逻辑：
     * 接收包含 {@code userId} 与 {@code roleId} 的 {@link SysUserRole} 关联对象，调用 {@link ISysRoleService#deleteAuthUser(SysUserRole)} 从关联表中删除该条用户-角色映射。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（单条 DELETE）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:edit')")}；无 {@code @Validated}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.GRANT)}。
     * <p>
     * 边界与异常：若目标映射记录不存在，删除影响行数为 0，{@code toAjax(0)} 将返回错误提示。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色已分配用户列表点击单行「取消授权」发起 {@code PUT /system/role/authUser/cancel}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#deleteAuthUser(SysUserRole)} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/role/authUser/cancel → SysRoleServiceImpl.deleteAuthUser → SysUserRoleMapper.deleteUserRoleInfo → sys_user_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端刷新已分配用户列表。</li>
     * </ul>
     *
     * @param userRole 用户与角色关联对象（需包含 {@code userId} 与 {@code roleId}）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/cancel")
    public AjaxResult cancelAuthUser(@RequestBody SysUserRole userRole)
    {
        return toAjax(roleService.deleteAuthUser(userRole));
    }

    /**
     * 批量取消用户的角色授权
     * <p>
     * 核心业务逻辑：
     * 接收角色 ID 与用户 ID 数组，调用 {@link ISysRoleService#deleteAuthUsers(Long, Long[])} 批量删除指定角色与这些用户之间的关联关系。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（单条批量 DELETE SQL）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:edit')")}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.GRANT)}。
     * <p>
     * 边界与异常：若 {@code userIds} 为空数组，Mapper 动态 SQL {@code IN ()} 可能触发 SQL 语法异常，调用方前端需保证至少勾选一名用户；若记录均不存在则返回失败提示。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台角色已分配用户列表勾选多行点击「批量取消授权」发起 {@code PUT /system/role/authUser/cancelAll}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#deleteAuthUsers(Long, Long[])} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/role/authUser/cancelAll → SysRoleServiceImpl.deleteAuthUsers → SysUserRoleMapper.deleteUserRoleInfos → sys_user_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端刷新授权用户列表。</li>
     * </ul>
     *
     * @param roleId  角色主键 ID（表单/查询参数，必填）
     * @param userIds 需要取消该角色授权的用户 ID 数组（表单/查询参数，非空数组）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/cancelAll")
    public AjaxResult cancelAuthUserAll(Long roleId, Long[] userIds)
    {
        return toAjax(roleService.deleteAuthUsers(roleId, userIds));
    }

    /**
     * 批量选择用户授予指定角色
     * <p>
     * 核心业务逻辑：
     * 1. 调用 {@link ISysRoleService#checkRoleDataScope(Long...)} 校验当前操作者对该 {@code roleId} 拥有数据访问权，防止越权把高权限或跨范围角色授予他人；
     * 2. 调用 {@link ISysRoleService#insertAuthUsers(Long, Long[])} 组装 {@link SysUserRole} 集合并批量写入用户-角色关联表。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（单条批量 INSERT SQL）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:edit')")}；记录操作日志 {@code @Log(title = "角色管理", businessType = BusinessType.GRANT)}。
     * <p>
     * 边界与异常：越权角色抛出 {@link com.doupi.common.exception.ServiceException}；若 {@code userIds} 为空数组，批量插入无数据可能引发 SQL 语法异常，前端弹窗需校验非空勾选。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台「选择用户」弹窗勾选用户点击「确定」发起 {@code PUT /system/role/authUser/selectAll}。</li>
     *   <li>内部依赖：调用 {@link ISysRoleService#checkRoleDataScope(Long...)}、{@link ISysRoleService#insertAuthUsers(Long, Long[])} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：完整链路 {@code PUT /system/role/authUser/selectAll → SysRoleServiceImpl.checkRoleDataScope / insertAuthUsers → SysRoleMapper.selectRoleList + SysUserRoleMapper.batchUserRole → sys_role / sys_user_role}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 给前端关闭选人弹窗并刷新已分配列表。</li>
     * </ul>
     *
     * @param roleId  角色主键 ID（表单/查询参数，必填）
     * @param userIds 待授予该角色的用户 ID 数组（表单/查询参数，非空数组）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/selectAll")
    public AjaxResult selectAuthUserAll(Long roleId, Long[] userIds)
    {
        roleService.checkRoleDataScope(roleId);
        return toAjax(roleService.insertAuthUsers(roleId, userIds));
    }

    /**
     * 获取对应角色的数据权限部门树及已选部门节点
     * <p>
     * 核心业务逻辑：
     * 1. 创建 {@link AjaxResult} 成功响应对象；
     * 2. 调用 {@link ISysDeptService#selectDeptListByRoleId(Long)} 查询该角色已关联且符合父子联动模式（{@code deptCheckStrictly}）的部门 ID 集合，存入 {@code checkedKeys}；
     * 3. 调用 {@link ISysDeptService#selectDeptTreeList(SysDept)} 构建当前用户数据范围内的完整部门树结构，存入 {@code depts} 返回。
     * <p>
     * 事务/权限/校验标注：无 {@code @Transactional}（只读查询）；权限校验 {@code @PreAuthorize("@ss.hasPermi('system:role:query')")}；无 Bean 参数校验注解。
     * <p>
     * 边界与异常：当 {@code deptCheckStrictly} 为 {@code true}（父子联动）时，SQL 会自动剔除仍有子部门的父节点 ID，仅返回叶子选中节点以适配前端树控件半选态回显；若 {@code roleId} 不存在会导致下游 {@code role.isDeptCheckStrictly()} 空指针，调用前需确保角色存在。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台打开角色「分配数据权限」弹窗时发起 {@code GET /system/role/deptTree/{roleId}}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#selectDeptListByRoleId(Long)} 与 {@link ISysDeptService#selectDeptTreeList(SysDept)}。</li>
     *   <li>下游交互：完整链路 {@code GET /system/role/deptTree/{roleId} → SysDeptServiceImpl.selectDeptListByRoleId / selectDeptTreeList → SysRoleMapper.selectRoleById + SysDeptMapper.selectDeptListByRoleId / selectDeptList → sys_role / sys_dept / sys_role_dept}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（含 {@code checkedKeys} 与 {@code depts} 键）供前端部门权限树勾选回显。</li>
     * </ul>
     *
     * @param roleId 目标角色主键 ID（路径变量，必填）
     * @return {@link AjaxResult} 成功响应，包含 {@code checkedKeys}（已选部门 ID 列表）和 {@code depts}（部门树列表）
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping(value = "/deptTree/{roleId}")
    public AjaxResult deptTree(@PathVariable("roleId") Long roleId)
    {
        AjaxResult ajax = AjaxResult.success();
        // checkedKeys 根据角色的 deptCheckStrictly 决定是否过滤非叶子父节点，以正确还原前端树半选状态
        ajax.put("checkedKeys", deptService.selectDeptListByRoleId(roleId));
        ajax.put("depts", deptService.selectDeptTreeList(new SysDept()));
        return ajax;
    }
}
