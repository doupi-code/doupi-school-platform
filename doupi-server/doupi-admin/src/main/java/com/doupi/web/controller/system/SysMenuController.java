package com.doupi.web.controller.system;

import java.util.List;
import java.util.Map;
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
import com.doupi.common.constant.UserConstants;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysMenu;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.StringUtils;
import com.doupi.system.service.ISysMenuService;

/**
 * 系统菜单权限管理控制器
 * <p>
 * 所属分层：Controller（控制器层，位于 {@code doupi-admin} 模块，继承自 {@link BaseController}）
 * <p>
 * 核心职责与业务定位：
 * 1. 负责校园办公平台管理后台的菜单、目录及按钮权限资源的增删改查；
 * 2. 提供角色授权页面与菜单上级选择所需的树形下拉数据（{@code /treeselect}、{@code /roleMenuTreeselect/{roleId}}）；
 * 3. 支持菜单排序批量保存（{@code /updateSort}），并执行菜单名称唯一性、外链协议合法性、路由路径/名称唯一性及删前子节点/角色占用校验。
 * <p>
 * 依赖组件与工具：
 * <ul>
 *     <li>{@link ISysMenuService}：菜单查询、树构建、唯一性校验、排序批量更新及持久化操作；</li>
 *     <li>{@link BaseController}：提供统一响应封装（{@code success}/{@code error}/{@code warn}/{@code toAjax}）及当前登录用户获取（{@code getUserId}/{@code getUsername}）；</li>
 *     <li>{@link UserConstants}、{@link StringUtils}：外链标记判断与 HTTP/HTTPS 协议前缀校验；</li>
 *     <li>{@link PreAuthorize}、{@link Log}、{@link Validated}：Spring Security 接口鉴权、操作审计日志与 JSR-380 参数校验。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：管理后台「系统管理 - 菜单管理」及「角色管理 - 分配菜单权限」页面通过 {@code /system/menu} 路径下各接口发起请求。</li>
 *     <li>下游依赖：{@code ISysMenuService}（实现类 {@code SysMenuServiceImpl}）→ {@code SysMenuMapper} / {@code SysRoleMapper} / {@code SysRoleMenuMapper} → 数据库表 {@code sys_menu}、{@code sys_role}、{@code sys_role_menu}、{@code sys_user_role}。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/menu")
public class SysMenuController extends BaseController
{
    /** 菜单业务接口（处理菜单树查询、校验、排序及 CRUD） */
    @Autowired
    private ISysMenuService menuService;

    /**
     * 获取当前用户可见的菜单列表
     * <p>
     * 业务流程：提取当前登录用户 ID，委托 {@link ISysMenuService#selectMenuList(SysMenu, Long)} 按过滤条件查询菜单列表（超管看全量，非超管按角色关联过滤）。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：需具备 {@code system:menu:list} 权限（{@code @PreAuthorize("@ss.hasPermi('system:menu:list')")}）；</li>
     *     <li>参数校验：无 {@code @Validated}/{@code @Valid}，支持空条件对象全量检索。</li>
     * </ul>
     * <p>
     * 边界与异常：无 {@code menu} 过滤条件时返回当前用户有权限的全部菜单平铺列表；权限不足时抛出 {@code AccessDeniedException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：菜单管理列表页调用 {@code GET /system/menu/list}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUserId()} 与 {@link BaseController#success(Object)}；</li>
     *     <li>下游交互：Controller {@code GET /system/menu/list} → {@code ISysMenuService#selectMenuList(SysMenu, Long)} → {@code SysMenuMapper#selectMenuList}/{@code selectMenuListByUserId} → 数据库表 {@code sys_menu}（非超管联表 {@code sys_role_menu}、{@code sys_user_role}、{@code sys_role}）；</li>
     *     <li>返回流向：返回包含 {@code List<SysMenu>} 的 {@link AjaxResult}，前端按 {@code parentId} 组装树形表格。</li>
     * </ul>
     *
     * @param menu 查询条件实体 {@link SysMenu}（支持 {@code menuName} 模糊查询及 {@code visible}、{@code status} 精确过滤）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为满足条件的菜单集合
     */
    @PreAuthorize("@ss.hasPermi('system:menu:list')")
    @GetMapping("/list")
    public AjaxResult list(SysMenu menu)
    {
        // 传入当前登录用户 ID，由 Service 层决定按超管全量查询还是按角色权限范围过滤
        List<SysMenu> menus = menuService.selectMenuList(menu, getUserId());
        return success(menus);
    }

    /**
     * 根据菜单编号获取菜单详细信息
     * <p>
     * 业务流程：根据路径变量 {@code menuId} 查询单条菜单记录详情，用于菜单编辑弹窗回显。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：需具备 {@code system:menu:query} 权限（{@code @PreAuthorize("@ss.hasPermi('system:menu:query')")}）；</li>
     *     <li>参数校验：路径参数 {@code menuId} 由 Spring MVC 绑定为 {@link Long}，非数字将触发参数类型不匹配异常。</li>
     * </ul>
     * <p>
     * 边界与异常：当 {@code menuId} 对应记录不存在时，{@code data} 字段为 {@code null}；权限不足时抛出 {@code AccessDeniedException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：菜单管理编辑按钮调用 {@code GET /system/menu/{menuId}}；</li>
     *     <li>内部依赖：调用 {@link BaseController#success(Object)}；</li>
     *     <li>下游交互：Controller {@code GET /system/menu/{menuId}} → {@code ISysMenuService#selectMenuById} → {@code SysMenuMapper#selectMenuById} → 数据库表 {@code sys_menu}；</li>
     *     <li>返回流向：返回携带 {@link SysMenu} 对象的 {@link AjaxResult}，供编辑表单回填字段。</li>
     * </ul>
     *
     * @param menuId 菜单主键 ID（路径参数，非空长整型）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为查询到的菜单详情（不存在时为 {@code null}）
     */
    @PreAuthorize("@ss.hasPermi('system:menu:query')")
    @GetMapping(value = "/{menuId}")
    public AjaxResult getInfo(@PathVariable Long menuId)
    {
        return success(menuService.selectMenuById(menuId));
    }

    /**
     * 获取当前用户可见的菜单下拉树结构列表
     * <p>
     * 业务流程：查询当前用户可见菜单列表，并调用 {@link ISysMenuService#buildMenuTreeSelect(List)} 构建前端树形选择器所需的 {@code TreeSelect} 结构。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受全局认证规则保护（需已登录），内部按当前 {@code userId} 隔离可见菜单；</li>
     *     <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常：若结果集无顶级父节点或为空，{@code buildMenuTree} 会自动兜底返回原列表以避免树结构丢失。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：新增/修改菜单弹窗中「上级菜单」下拉树组件调用 {@code GET /system/menu/treeselect}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUserId()} 与 {@link BaseController#success(Object)}；</li>
     *     <li>下游交互：Controller {@code GET /system/menu/treeselect} → {@code ISysMenuService#selectMenuList(SysMenu, Long)} → {@code SysMenuMapper#selectMenuList}/{@code selectMenuListByUserId} → 数据库表 {@code sys_menu}（及角色关联表）→ {@code ISysMenuService#buildMenuTreeSelect}；</li>
     *     <li>返回流向：返回 {@code List<TreeSelect>} 结构封装于 {@link AjaxResult}，直接绑定至前端树选择器。</li>
     * </ul>
     *
     * @param menu 菜单过滤条件 {@link SysMenu}（可选，通常为空对象）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为树形下拉节点列表
     */
    @GetMapping("/treeselect")
    public AjaxResult treeselect(SysMenu menu)
    {
        List<SysMenu> menus = menuService.selectMenuList(menu, getUserId());
        return success(menuService.buildMenuTreeSelect(menus));
    }

    /**
     * 加载指定角色已选中的菜单 ID 集合及当前用户可选的菜单树
     * <p>
     * 业务流程：
     * 1. 查询当前登录用户可见的完整菜单集合；
     * 2. 查询目标角色 {@code roleId} 关联的菜单 ID 列表（遵循角色的 {@code menuCheckStrictly} 父子联动策略）；
     * 3. 构建树形下拉结构并与 {@code checkedKeys} 一同返回。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受全局认证拦截保护（需已登录）；</li>
     *     <li>参数校验：路径参数 {@code roleId} 为必填长整型。</li>
     * </ul>
     * <p>
     * 边界与异常：若 {@code roleId} 在 {@code sys_role} 中不存在，{@code SysMenuServiceImpl#selectMenuListByRoleId} 中 {@code role.isMenuCheckStrictly()} 可能触发 {@code NullPointerException}，调用方需传入有效角色 ID。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：角色管理页面编辑角色或分配菜单权限时调用 {@code GET /system/menu/roleMenuTreeselect/{roleId}}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUserId()} 与 {@link AjaxResult#success()}；</li>
     *     <li>下游交互：Controller → {@code ISysMenuService#selectMenuList(Long)}（查 {@code sys_menu} 等）→ {@code ISysMenuService#selectMenuListByRoleId}（{@code SysRoleMapper#selectRoleById} 查 {@code sys_role}，{@code SysMenuMapper#selectMenuListByRoleId} 查 {@code sys_menu}/{@code sys_role_menu}）→ {@code ISysMenuService#buildMenuTreeSelect}；</li>
     *     <li>返回流向：返回包含 {@code checkedKeys}（已勾选菜单ID列表）和 {@code menus}（完整菜单树）的 {@link AjaxResult}，供前端回显角色权限树。</li>
     * </ul>
     *
     * @param roleId 目标角色 ID（路径参数，非空且应对应有效角色记录）
     * @return {@link AjaxResult} 统一响应对象，包含 {@code checkedKeys} 与 {@code menus} 两个扩展字段
     */
    @GetMapping(value = "/roleMenuTreeselect/{roleId}")
    public AjaxResult roleMenuTreeselect(@PathVariable("roleId") Long roleId)
    {
        List<SysMenu> menus = menuService.selectMenuList(getUserId());
        AjaxResult ajax = AjaxResult.success();
        ajax.put("checkedKeys", menuService.selectMenuListByRoleId(roleId));
        ajax.put("menus", menuService.buildMenuTreeSelect(menus));
        return ajax;
    }

    /**
     * 新增菜单记录
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@code @Validated} 校验 {@link SysMenu} 必填项与长度约束（如菜单名称、显示顺序等）；
     * 2. 调用 {@link ISysMenuService#checkMenuNameUnique(SysMenu)} 校验同父菜单下菜单名称是否唯一；
     * 3. 若配置为外链（{@code isFrame == UserConstants.YES_FRAME}，即 {@code "0"}），校验路由地址必须以 {@code http://} 或 {@code https://} 开头；
     * 4. 调用 {@link ISysMenuService#checkRouteConfigUnique(SysMenu)} 校验同级路由路径、根目录路径及全局路由名称唯一性，避免 Vue3 路由覆盖冲突；
     * 5. 设置创建人为当前登录用户名 {@link BaseController#getUsername()} 并持久化入库。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单表插入默认自动提交；</li>
     *     <li>权限：需具备 {@code system:menu:add} 权限（{@code @PreAuthorize("@ss.hasPermi('system:menu:add')")}），并记录操作日志（{@code @Log}，{@code BusinessType.INSERT}）；</li>
     *     <li>参数校验：启用 {@code @Validated} 校验请求体 {@link SysMenu}，不通过时抛出 {@code MethodArgumentNotValidException}。</li>
     * </ul>
     * <p>
     * 边界与异常：任一唯一性或外链协议校验失败均返回 {@link BaseController#error(String)} 错误提示；受并发新增同名菜单时仍以数据库及最终写入行数为准。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：菜单管理「新增」弹窗提交调用 {@code POST /system/menu}；</li>
     *     <li>内部依赖：调用 {@link StringUtils#ishttp(String)}、{@link BaseController#getUsername()}、{@link BaseController#error(String)}、{@link BaseController#toAjax(int)}；</li>
     *     <li>下游交互：Controller {@code POST /system/menu} → {@code ISysMenuService#checkMenuNameUnique}/{@code checkRouteConfigUnique}/{@code insertMenu} → {@code SysMenuMapper#checkMenuNameUnique}/{@code selectMenusByPathOrRouteName}/{@code insertMenu} → 数据库表 {@code sys_menu}（审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult} 操作结果（成功或具体冲突原因），前端据此刷新菜单列表。</li>
     * </ul>
     *
     * @param menu 待新增的菜单实体 {@link SysMenu}（JSON 请求体，需通过 JSR-380 校验）
     * @return {@link AjaxResult} 统一响应对象，成功返回操作成功，校验失败或影响行数为 0 返回错误信息
     */
    @PreAuthorize("@ss.hasPermi('system:menu:add')")
    @Log(title = "菜单管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysMenu menu)
    {
        if (!menuService.checkMenuNameUnique(menu))
        {
            return error("新增菜单'" + menu.getMenuName() + "'失败，菜单名称已存在");
        }
        // 外链类型菜单必须使用 http(s):// 绝对路径，防止前端跳转解析为站内相对路由
        else if (UserConstants.YES_FRAME.equals(menu.getIsFrame()) && !StringUtils.ishttp(menu.getPath()))
        {
            return error("新增菜单'" + menu.getMenuName() + "'失败，地址必须以http(s)://开头");
        }
        // 校验路由 path 与 routeName 唯一性，避免 Vue3 Router 同名路由覆盖导致页面不可达
        else if (!menuService.checkRouteConfigUnique(menu))
        {
            return error("新增菜单'" + menu.getMenuName() + "'失败，路由名称或地址已存在");
        }
        // 创建人必须由服务端当前登录态推导，防止伪造审计字段
        menu.setCreateBy(getUsername());
        return toAjax(menuService.insertMenu(menu));
    }

    /**
     * 修改菜单记录
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@code @Validated} 校验 {@link SysMenu} 合法性；
     * 2. 校验同父菜单下菜单名称唯一性（排除自身 {@code menuId}）；
     * 3. 若为外链菜单（{@code isFrame == "0"}），校验地址必须以 {@code http://} 或 {@code https://} 开头；
     * 4. 校验 {@code parentId} 不能等于自身 {@code menuId}，防止形成自环导致菜单树构建死循环；
     * 5. 校验路由地址与路由名称全局/同级唯一性；
     * 6. 填充更新人为当前登录用户名并更新数据库记录。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单表更新自动提交；</li>
     *     <li>权限：需具备 {@code system:menu:edit} 权限（{@code @PreAuthorize("@ss.hasPermi('system:menu:edit')")}），并记录操作日志（{@code BusinessType.UPDATE}）；</li>
     *     <li>参数校验：启用 {@code @Validated} 校验请求体 {@link SysMenu}。</li>
     * </ul>
     * <p>
     * 边界与异常：若 {@code menu.getMenuId()} 为 {@code null}，在判断 {@code menu.getMenuId().equals(menu.getParentId())} 时可能抛出 {@code NullPointerException}，因此修改请求必须携带非空 {@code menuId}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：菜单管理「修改」弹窗提交调用 {@code PUT /system/menu}；</li>
     *     <li>内部依赖：调用 {@link StringUtils#ishttp(String)}、{@link BaseController#getUsername()}、{@link BaseController#error(String)}、{@link BaseController#toAjax(int)}；</li>
     *     <li>下游交互：Controller {@code PUT /system/menu} → {@code ISysMenuService#checkMenuNameUnique}/{@code checkRouteConfigUnique}/{@code updateMenu} → {@code SysMenuMapper#checkMenuNameUnique}/{@code selectMenusByPathOrRouteName}/{@code updateMenu} → 数据库表 {@code sys_menu}（审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult} 操作结果，前端据此关闭弹窗并刷新菜单数据。</li>
     * </ul>
     *
     * @param menu 待更新的菜单实体 {@link SysMenu}（JSON 请求体，须包含有效 {@code menuId}）
     * @return {@link AjaxResult} 统一响应对象，校验不通过返回具体错误信息
     */
    @PreAuthorize("@ss.hasPermi('system:menu:edit')")
    @Log(title = "菜单管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysMenu menu)
    {
        if (!menuService.checkMenuNameUnique(menu))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，菜单名称已存在");
        }
        // 外链类型菜单必须使用 http(s):// 协议前缀
        else if (UserConstants.YES_FRAME.equals(menu.getIsFrame()) && !StringUtils.ishttp(menu.getPath()))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，地址必须以http(s)://开头");
        }
        // 禁止将上级菜单指向自身，否则构建递归菜单树时会导致父子关系异常或死循环
        else if (menu.getMenuId().equals(menu.getParentId()))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，上级菜单不能选择自己");
        }
        else if (!menuService.checkRouteConfigUnique(menu))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，路由名称或地址已存在");
        }
        menu.setUpdateBy(getUsername());
        return toAjax(menuService.updateMenu(menu));
    }

    /**
     * 批量保存菜单显示排序
     * <p>
     * 核心业务逻辑步骤：
     * 1. 从请求体 Map 中分别提取逗号分隔的 {@code "menuIds"} 与 {@code "orderNums"} 字符串并拆分为等长数组；
     * 2. 调用 {@link ISysMenuService#updateMenuSort(String[], String[])} 在事务内逐条更新菜单的 {@code order_num}。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无注解，下游 {@code SysMenuServiceImpl#updateMenuSort} 声明了 {@code @Transactional} 保证整批排序更新原子回滚；</li>
     *     <li>权限：需具备 {@code system:menu:edit} 权限（{@code @PreAuthorize("@ss.hasPermi('system:menu:edit')")}），并记录操作日志（{@code BusinessType.UPDATE}）；</li>
     *     <li>参数校验：未加 {@code @Validated}，约定请求体必须同时包含非空的 {@code menuIds} 与 {@code orderNums} 字符串且数量一致。</li>
     * </ul>
     * <p>
     * 边界与异常：
     * - 若缺少 {@code menuIds} 或 {@code orderNums} 键将抛出 {@code NullPointerException}；
     * - 若两数组长度不等或包含非数字字符，{@code SysMenuServiceImpl#updateMenuSort} 会捕获异常并抛出 {@code ServiceException("保存排序异常，请联系管理员")}，触发事务回滚。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：菜单管理页面拖拽或行内编辑排序后点击「保存排序」调用 {@code PUT /system/menu/updateSort}；</li>
     *     <li>内部依赖：调用 {@link String#split(String)} 与 {@link BaseController#success()}；</li>
     *     <li>下游交互：Controller {@code PUT /system/menu/updateSort} → {@code ISysMenuService#updateMenuSort}（{@code @Transactional}）→ {@code SysMenuMapper#updateMenuSort} → 数据库表 {@code sys_menu}（审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：成功返回 {@link AjaxResult#success()}，异常时返回 {@code ServiceException} 封装的错误响应。</li>
     * </ul>
     *
     * @param params 请求体参数 Map，须包含 {@code "menuIds"}（逗号分隔菜单ID串）与 {@code "orderNums"}（逗号分隔排序值串）
     * @return {@link AjaxResult} 统一响应对象，成功返回操作成功
     */
    @PreAuthorize("@ss.hasPermi('system:menu:edit')")
    @Log(title = "保存菜单排序", businessType = BusinessType.UPDATE)
    @PutMapping("/updateSort")
    public AjaxResult updateSort(@RequestBody Map<String, String> params)
    {
        // 前端以逗号分隔字符串成对传递菜单ID和对应排序号，索引位置一一对应
        String[] menuIds = params.get("menuIds").split(",");
        String[] orderNums = params.get("orderNums").split(",");
        menuService.updateMenuSort(menuIds, orderNums);
        return success();
    }

    /**
     * 删除指定菜单
     * <p>
     * 核心业务逻辑步骤：
     * 1. 调用 {@link ISysMenuService#hasChildByMenuId(Long)} 检查该菜单下是否仍存在子菜单，存在则以警告形式拒绝删除；
     * 2. 调用 {@link ISysMenuService#checkMenuExistRole(Long)} 检查该菜单是否已被分配给任何角色，已分配则拒绝删除；
     * 3. 校验全部通过后调用 {@link ISysMenuService#deleteMenuById(Long)} 执行物理删除。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单条删除自动提交；</li>
     *     <li>权限：需具备 {@code system:menu:remove} 权限（{@code @PreAuthorize("@ss.hasPermi('system:menu:remove')")}），并记录操作日志（{@code BusinessType.DELETE}）；</li>
     *     <li>参数校验：路径参数 {@code menuId} 由 Spring MVC 绑定为 {@link Long}。</li>
     * </ul>
     * <p>
     * 边界与异常：前置检查返回 {@link BaseController#warn(String)}（对应业务警告状态码，而非系统错误）；若删除的 {@code menuId} 不存在则影响行数为 0，{@code toAjax(0)} 返回失败响应。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：菜单管理列表操作列「删除」按钮调用 {@code DELETE /system/menu/{menuId}}；</li>
     *     <li>内部依赖：调用 {@link BaseController#warn(String)} 与 {@link BaseController#toAjax(int)}；</li>
     *     <li>下游交互：Controller {@code DELETE /system/menu/{menuId}} → {@code ISysMenuService#hasChildByMenuId}（{@code SysMenuMapper#hasChildByMenuId} 查 {@code sys_menu}）→ {@code ISysMenuService#checkMenuExistRole}（{@code SysRoleMenuMapper#checkMenuExistRole} 查 {@code sys_role_menu}）→ {@code ISysMenuService#deleteMenuById}（{@code SysMenuMapper#deleteMenuById} 删 {@code sys_menu}，审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult}（警告信息或删除结果），前端据此提示用户或刷新树表。</li>
     * </ul>
     *
     * @param menuId 待删除的菜单 ID（路径参数，非空长整型）
     * @return {@link AjaxResult} 统一响应对象，存在子菜单或已关联角色时返回 {@code warn} 警告消息
     */
    @PreAuthorize("@ss.hasPermi('system:menu:remove')")
    @Log(title = "菜单管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{menuId}")
    public AjaxResult remove(@PathVariable("menuId") Long menuId)
    {
        // 先拦截仍挂载子菜单的节点，避免删除父节点后产生孤立脏数据
        if (menuService.hasChildByMenuId(menuId))
        {
            return warn("存在子菜单,不允许删除");
        }
        // 已授权给角色的菜单须先解除角色绑定再删除，保护权限配置完整性
        if (menuService.checkMenuExistRole(menuId))
        {
            return warn("菜单已分配,不允许删除");
        }
        return toAjax(menuService.deleteMenuById(menuId));
    }
}