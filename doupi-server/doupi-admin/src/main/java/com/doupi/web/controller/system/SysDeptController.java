package com.doupi.web.controller.system;

import java.util.List;
import java.util.Map;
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
import com.doupi.common.annotation.Log;
import com.doupi.common.constant.UserConstants;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysDept;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.StringUtils;
import com.doupi.system.service.ISysDeptService;

/**
 * 部门组织架构信息控制器
 *
 * <p>所属模块：doupi-admin（后台管理接口模块）<br>
 * 所属分层：Controller（控制层）<br>
 * 核心职责：提供学校及组织部门（{@code sys_dept}）的列表查询、编辑排除节点过滤、详情查询、
 * 新增、修改（含祖级路径与子部门状态联动）、批量排序调整以及删除前置校验与逻辑删除接口。</p>
 *
 * <p>依赖组件：
 * <ul>
 *   <li>{@link ISysDeptService}：部门核心业务服务（实现类 {@code SysDeptServiceImpl}，集成 {@code @DataScope} 数据权限过滤）。</li>
 *   <li>{@link BaseController}：Web 控制层基类，提供统一 {@link AjaxResult} 响应封装与登录用户名获取。</li>
 *   <li>{@link ArrayUtils} / {@link StringUtils}：用于部门祖级列表字符串切分与排除当前节点及其下级节点的集合过滤。</li>
 *   <li>{@link UserConstants}：部门正常/停用状态常量定义。</li>
 *   <li>Spring Security {@link PreAuthorize}、{@link Log} 审计切面与 {@link Validated} 入参校验。</li>
 * </ul>
 * 业务定位与适用场景：支撑校园办公平台管理后台「系统管理 - 部门管理」模块，维护学校院系、职能科室树形组织结构及数据权限隔离边界。</p>
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端（通过 HTTP 请求访问 {@code /system/dept/**} 路径）；经代码索引核实，服务端暂无其他 Java 类直接引用本控制器。</li>
 *   <li>下游依赖：{@link ISysDeptService}（{@code SysDeptServiceImpl}） → {@code SysDeptMapper}（{@code SysDeptMapper.xml}） → 操作数据库表 {@code sys_dept}（并关联查询 {@code sys_user}、{@code sys_role_dept}）。</li>
 * </ul></p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/dept")
public class SysDeptController extends BaseController
{
    /** 部门管理业务服务接口 */
    @Autowired
    private ISysDeptService deptService;

    /**
     * 获取部门列表
     *
     * <p>业务步骤：调用 {@link ISysDeptService#selectDeptList(SysDept)}（该服务方法标注 {@code @DataScope(deptAlias = "d")} 自动注入数据权限过滤 SQL）查询当前用户可见的部门列表，并封装为 {@link AjaxResult} 返回。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dept:list')")}，且受服务层 {@code @DataScope} 行级数据范围约束。<br>
     * 参数校验：未启用 {@code @Validated}，允许 {@code dept} 查询条件为空。</p>
     *
     * @param dept 部门查询条件对象（支持 {@code deptId}、{@code parentId}、{@code deptName} 模糊及 {@code status} 状态过滤）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为按 {@code parent_id, order_num} 排序的 {@link SysDept} 列表
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台部门管理列表页发起 {@code GET /system/dept/list}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#selectDeptList(SysDept)} 与 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysDeptServiceImpl.selectDeptList}（触发 {@code DataScopeAspect} 注入数据范围）→ {@code SysDeptMapper.selectDeptList} → 查询 {@code sys_dept} 表（{@code del_flag = '0'}）。</li>
     *   <li>返回流向：部门集合经 {@link AjaxResult} 返回前端构建树形表格。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:list')")
    @GetMapping("/list")
    public AjaxResult list(SysDept dept)
    {
        List<SysDept> depts = deptService.selectDeptList(dept);
        return success(depts);
    }

    /**
     * 查询部门列表（排除指定节点及其所有下级节点）
     *
     * <p>业务步骤：
     * <ol>
     *   <li>查询当前登录用户数据权限范围内所有有效部门。</li>
     *   <li>利用 {@link List#removeIf} 遍历剔除 {@code deptId} 等于入参节点自身，或 {@code ancestors} 祖级逗号串中包含该 {@code deptId} 的所有子孙节点。</li>
     *   <li>返回过滤后的可选上级部门集合。</li>
     * </ol>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dept:list')")}，同时受服务层 {@code @DataScope} 限制。<br>
     * 参数校验：{@code deptId} 标注了 {@code required = false}；但注意若 {@code deptId} 为 {@code null} 时 {@code d.getDeptId().intValue() == deptId} 自动拆箱会抛出 {@link NullPointerException}，且超过 {@code Integer.MAX_VALUE} 时 {@code intValue()} 存在截断风险。</p>
     *
     * @param deptId 需要排除的部门 ID（路径参数，当前实现要求非空且处于 int 数值范围内）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为排除当前部门及其子孙部门后的 {@link SysDept} 列表
     * @throws NullPointerException 当路径未传递 {@code deptId} 导致其为 {@code null} 进行拆箱比较时可能抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台修改部门打开「上级部门」下拉树时请求 {@code GET /system/dept/list/exclude/{deptId}}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#selectDeptList(SysDept)}、{@link StringUtils#split(String, String)}、{@link ArrayUtils#contains(Object[], Object)}、{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysDeptServiceImpl.selectDeptList} → {@code SysDeptMapper.selectDeptList} → 查询 {@code sys_dept} 表。</li>
     *   <li>返回流向：过滤后的部门列表返回前端下拉选择器，防止用户将上级部门选为自身或自身下级造成树环。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:list')")
    @GetMapping("/list/exclude/{deptId}")
    public AjaxResult excludeChild(@PathVariable(value = "deptId", required = false) Long deptId)
    {
        List<SysDept> depts = deptService.selectDeptList(new SysDept());
        // 修改部门选择上级节点时，必须同时排除自身及 ancestors 中包含自身的所有子孙节点，防止组织树形成循环引用
        depts.removeIf(d -> d.getDeptId().intValue() == deptId || ArrayUtils.contains(StringUtils.split(d.getAncestors(), ","), deptId + ""));
        return success(depts);
    }

    /**
     * 根据部门编号获取部门详细信息
     *
     * <p>业务步骤：
     * <ol>
     *   <li>先调用 {@link ISysDeptService#checkDeptDataScope(Long)} 校验当前非管理员用户是否拥有访问该部门的数据权限，无权限则由业务层抛出 {@link com.doupi.common.exception.ServiceException}。</li>
     *   <li>校验通过后查询部门实体详情（含父部门名称 {@code parentName}）并封装返回。</li>
     * </ol>
     * 事务说明：无事务注解（只读校验与查询）。<br>
     * 权限校验：兼具功能权限 {@code @PreAuthorize("@ss.hasPermi('system:dept:query')")} 与行级数据权限 {@code checkDeptDataScope}。<br>
     * 参数校验：路径变量绑定 {@code Long deptId}。</p>
     *
     * @param deptId 部门主键 ID，必传
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link SysDept} 详情对象（不存在时为 {@code null}）
     * @throws com.doupi.common.exception.ServiceException 当当前非超级管理员用户无权访问该部门数据时抛出「没有权限访问部门数据！」
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台点击编辑部门回填表单时请求 {@code GET /system/dept/{deptId}}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#checkDeptDataScope(Long)}、{@link ISysDeptService#selectDeptById(Long)}、{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code checkDeptDataScope} → {@code selectDeptList}（带 {@code @DataScope}）→ {@code SysDeptMapper.selectDeptList}；随后 {@code SysDeptMapper.selectDeptById} → 查询 {@code sys_dept} 表。</li>
     *   <li>返回流向：部门详细信息封装为 {@link AjaxResult} 返回至前端编辑界面。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:query')")
    @GetMapping(value = "/{deptId}")
    public AjaxResult getInfo(@PathVariable Long deptId)
    {
        // 先校验行级数据范围再返回详情，防止越权通过猜测 deptId 窥探其他校区或部门信息
        deptService.checkDeptDataScope(deptId);
        return success(deptService.selectDeptById(deptId));
    }

    /**
     * 新增部门
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验部门名称、排序号必填及手机号、邮箱格式/长度约束。</li>
     *   <li>调用 {@link ISysDeptService#checkDeptNameUnique(SysDept)} 校验同级父部门下部门名称是否唯一，若重复则直接返回错误响应。</li>
     *   <li>写入当前登录用户名作为 {@code createBy}。</li>
     *   <li>调用 {@link ISysDeptService#insertDept(SysDept)}（业务层会检查父节点是否处于正常状态，若父部门已停用则抛 {@link com.doupi.common.exception.ServiceException}，并自动拼接 {@code ancestors} 祖级路径后入库）。</li>
     * </ol>
     * 事务说明：Controller 层未声明 {@code @Transactional}。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dept:add')")}；并通过 {@code @Log} 记录新增日志。<br>
     * 参数校验：启用 {@code @Validated} 校验 {@link SysDept} 字段；若父节点不存在，业务层读取父节点状态时可能触发空指针异常。</p>
     *
     * @param dept 待新增的部门请求体对象，需包含有效的 {@code parentId}、{@code deptName}、{@code orderNum} 等字段
     * @return {@link AjaxResult} 统一响应对象；同级重名或写入失败返回错误响应，成功返回成功响应
     * @throws com.doupi.common.exception.ServiceException 当所选父部门处于停用状态时由业务层抛出「部门停用，不允许新增」
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台新增部门提交 {@code POST /system/dept}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#checkDeptNameUnique(SysDept)}、{@link BaseController#getUsername()}、{@link ISysDeptService#insertDept(SysDept)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDeptMapper.checkDeptNameUnique} / {@code selectDeptById} / {@code insertDept} 操作 {@code sys_dept} 表。</li>
     *   <li>返回流向：封装的 {@link AjaxResult} 返回至前端刷新部门树。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:add')")
    @Log(title = "部门管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysDept dept)
    {
        // 同级（同一 parentId）下禁止存在同名部门，保证组织树展示和检索清晰无歧义
        if (!deptService.checkDeptNameUnique(dept))
        {
            return error("新增部门'" + dept.getDeptName() + "'失败，部门名称已存在");
        }
        // 由服务端登录态填充创建人，避免伪造审计信息
        dept.setCreateBy(getUsername());
        return toAjax(deptService.insertDept(dept));
    }

    /**
     * 修改部门
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验请求体参数。</li>
     *   <li>调用 {@link ISysDeptService#checkDeptDataScope(Long)} 校验当前用户对该部门的数据操作权限。</li>
     *   <li>校验同级下部门名称唯一性（排除自身 {@code deptId}）。</li>
     *   <li>校验 {@code parentId} 不能等于自身 {@code deptId}，避免自引用死循环。</li>
     *   <li>若目标状态为停用（{@link UserConstants#DEPT_DISABLE}），检查是否存在正常状态的子部门，存在则拒绝停用。</li>
     *   <li>设置 {@code updateBy} 并调用 {@link ISysDeptService#updateDept(SysDept)}（业务层会联动更新所有子孙部门的 {@code ancestors}，且当本部门启用时自动将所有上级部门置为正常状态）。</li>
     * </ol>
     * 事务说明：Controller 层未声明 {@code @Transactional}，子部门路径更新与自身更新均在 {@code SysDeptServiceImpl.updateDept} 中按顺序执行。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dept:edit')")} + 数据权限 {@code checkDeptDataScope} + {@code @Log} 审计。<br>
     * 参数校验：启用 {@code @Validated}；若 {@code dept.getParentId()} 为 {@code null} 时调用 {@code equals} 会抛出 {@link NullPointerException}。</p>
     *
     * @param dept 待修改的部门对象，需包含 {@code deptId}、{@code parentId}、{@code deptName}、{@code orderNum} 等信息
     * @return {@link AjaxResult} 统一响应对象；任意前置校验不通过或更新 0 行时返回错误提示，成功则返回成功响应
     * @throws com.doupi.common.exception.ServiceException 当当前用户无权操作该部门数据时抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台修改部门保存提交 {@code PUT /system/dept}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#checkDeptDataScope(Long)}、{@link ISysDeptService#checkDeptNameUnique(SysDept)}、{@link ISysDeptService#selectNormalChildrenDeptById(Long)}、{@link BaseController#getUsername()}、{@link ISysDeptService#updateDept(SysDept)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDeptMapper.selectDeptList} / {@code checkDeptNameUnique} / {@code selectNormalChildrenDeptById} / {@code selectDeptById} / {@code selectChildrenDeptById} / {@code updateDeptChildren} / {@code updateDept} / {@code updateDeptStatusNormal} 操作 {@code sys_dept} 表。</li>
     *   <li>返回流向：操作结果 {@link AjaxResult} 返回至前端通知修改状态。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:edit')")
    @Log(title = "部门管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysDept dept)
    {
        Long deptId = dept.getDeptId();
        // 先核验当前操作人对该部门的数据范围权限，禁止越权修改
        deptService.checkDeptDataScope(deptId);
        if (!deptService.checkDeptNameUnique(dept))
        {
            return error("修改部门'" + dept.getDeptName() + "'失败，部门名称已存在");
        }
        else if (dept.getParentId().equals(deptId))
        {
            // 防止将部门的上级节点设置为自己导致树结构自环
            return error("修改部门'" + dept.getDeptName() + "'失败，上级部门不能是自己");
        }
        else if (StringUtils.equals(UserConstants.DEPT_DISABLE, dept.getStatus()) && deptService.selectNormalChildrenDeptById(deptId) > 0)
        {
            // 停用父部门前必须确保其下级无正常启用的子部门，防止组织树状态不一致
            return error("该部门包含未停用的子部门！");
        }
        dept.setUpdateBy(getUsername());
        return toAjax(deptService.updateDept(dept));
    }

    /**
     * 批量保存部门排序
     *
     * <p>业务步骤：
     * <ol>
     *   <li>从请求体 {@code params} 中分别取出以逗号分隔的 {@code deptIds} 与 {@code orderNums} 字符串并拆分为数组。</li>
     *   <li>调用 {@link ISysDeptService#updateDeptSort(String[], String[])} 在事务内逐条更新各部门的 {@code order_num}。</li>
     *   <li>返回成功响应。</li>
     * </ol>
     * 事务说明：Controller 层无注解，但下游 {@code SysDeptServiceImpl.updateDeptSort} 标注了 {@code @Transactional}，保证批量排序更新的原子性。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dept:edit')")}；并通过 {@code @Log} 记录排序更新日志。<br>
     * 参数校验：未启用 {@code @Validated}；若 {@code params} 中缺少 {@code deptIds} 或 {@code orderNums} 键将抛出 {@link NullPointerException}，若两数组长度不一致（{@code deptIds} 长于 {@code orderNums}）将在服务层触发数组越界并被包装为 {@link com.doupi.common.exception.ServiceException} 回滚。</p>
     *
     * @param params 包含 {@code deptIds}（逗号分隔的部门 ID 串）与 {@code orderNums}（逗号分隔的对应排序号串）的参数映射表
     * @return {@link AjaxResult} 统一成功响应对象
     * @throws com.doupi.common.exception.ServiceException 当服务层解析或批量更新排序发生异常时抛出「保存排序异常，请联系管理员」
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台部门拖拽或排序保存触发 {@code PUT /system/dept/updateSort}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#updateDeptSort(String[], String[])} 与 {@link BaseController#success()}。</li>
     *   <li>下游交互：{@code SysDeptServiceImpl.updateDeptSort}（事务内循环）→ {@code SysDeptMapper.updateDeptSort} → 更新 {@code sys_dept} 表 {@code order_num} 字段。</li>
     *   <li>返回流向：统一成功结果返回至前端确认排序已保存。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:edit')")
    @Log(title = "保存部门排序", businessType = BusinessType.UPDATE)
    @PutMapping("/updateSort")
    public AjaxResult updateSort(@RequestBody Map<String, String> params)
    {
        // 前端以位置对齐的逗号分隔字符串成对传递部门 ID 与目标排序值
        String[] deptIds = params.get("deptIds").split(",");
        String[] orderNums = params.get("orderNums").split(",");
        deptService.updateDeptSort(deptIds, orderNums);
        return success();
    }

    /**
     * 删除部门
     *
     * <p>业务步骤：
     * <ol>
     *   <li>调用 {@link ISysDeptService#hasChildByDeptId(Long)} 检查是否存在未删除的下级子部门，若存在则返回警告提示。</li>
     *   <li>调用 {@link ISysDeptService#checkDeptExistUser(Long)} 检查该部门下是否仍挂有未删除用户，若存在则返回警告提示。</li>
     *   <li>调用 {@link ISysDeptService#checkDeptDataScope(Long)} 校验当前用户对该部门的数据操作权限。</li>
     *   <li>调用 {@link ISysDeptService#deleteDeptById(Long)} 执行逻辑删除（将 {@code del_flag} 置为 {@code '2'}）。</li>
     * </ol>
     * 事务说明：Controller 层未声明 {@code @Transactional}；校验与删除分步执行，并发下若删除前瞬间有新子部门或用户挂入，可能受限于数据库未加锁而未能拦截。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dept:remove')")} + 数据权限 {@code checkDeptDataScope} + {@code @Log} 删除日志。<br>
     * 参数校验：路径参数绑定 {@code Long deptId}。</p>
     *
     * @param deptId 待删除的部门主键 ID
     * @return {@link AjaxResult} 统一响应对象；存在子部门或关联用户时返回 {@code warn} 警告响应，无权限时抛出异常，删除成功返回成功响应
     * @throws com.doupi.common.exception.ServiceException 当当前用户无权删除该部门数据时由 {@code checkDeptDataScope} 抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台部门列表点击删除触发 {@code DELETE /system/dept/{deptId}}。</li>
     *   <li>内部依赖：调用 {@link ISysDeptService#hasChildByDeptId(Long)}、{@link ISysDeptService#checkDeptExistUser(Long)}、{@link ISysDeptService#checkDeptDataScope(Long)}、{@link ISysDeptService#deleteDeptById(Long)}、{@link BaseController#warn(String)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDeptMapper.hasChildByDeptId}（查 {@code sys_dept}）、{@code SysDeptMapper.checkDeptExistUser}（查 {@code sys_user}）、{@code SysDeptMapper.selectDeptList}（校验数据权限）、{@code SysDeptMapper.deleteDeptById}（逻辑更新 {@code sys_dept.del_flag = '2'}）。</li>
     *   <li>返回流向：操作结果或警告信息返回至前端列表提示用户。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dept:remove')")
    @Log(title = "部门管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{deptId}")
    public AjaxResult remove(@PathVariable Long deptId)
    {
        // 先校验下级部门与关联用户，避免删除后出现孤立组织节点或悬空人员归属
        if (deptService.hasChildByDeptId(deptId))
        {
            return warn("存在下级部门,不允许删除");
        }
        if (deptService.checkDeptExistUser(deptId))
        {
            return warn("部门存在用户,不允许删除");
        }
        // 核验当前操作人对该部门的数据范围权限，避免越权删除
        deptService.checkDeptDataScope(deptId);
        return toAjax(deptService.deleteDeptById(deptId));
    }
}
