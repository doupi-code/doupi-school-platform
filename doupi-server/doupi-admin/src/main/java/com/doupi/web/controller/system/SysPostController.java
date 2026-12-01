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
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.system.domain.SysPost;
import com.doupi.system.service.ISysPostService;

/**
 * 岗位信息操作处理控制器
 *
 * <p>所属分层：Controller（Web 控制层）</p>
 * <p>所属模块：doupi-admin（系统管理 Web 接口模块）</p>
 * <p>核心职责：对外提供学校组织架构中岗位基础数据的分页查询、详情查询、新增、修改、删除、Excel 导出以及下拉选择框数据加载等 RESTful 接口。</p>
 * <p>核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：提供统一的分页初始化（{@code startPage}）、分页响应封装（{@code getDataTable}）、操作结果转换（{@code toAjax}）及当前登录用户信息获取能力；</li>
 *   <li>{@link ISysPostService}：岗位业务逻辑接口（默认实现为 {@code SysPostServiceImpl}），负责岗位数据读写与名称/编码唯一性、关联用户占用校验；</li>
 *   <li>{@link ExcelUtil}：基于 POI 的通用 Excel 导出工具类，依据 {@link SysPost} 字段上的 {@code @Excel} 注解生成工作簿并写入 HTTP 响应流；</li>
 *   <li>Spring Security（{@code @PreAuthorize}）与 Spring Validation（{@code @Validated}）及自定义操作日志切面（{@code @Log}）。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：服务于管理后台「系统管理 -> 岗位管理」模块，供学校行政管理员维护教职工岗位体系，并在用户新增/编辑界面提供岗位下拉选项列表。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：管理后台前端及遵循 RBAC 授权体系的 HTTP 客户端，通过 {@code /system/post} 下属路由发起请求（本类未被其他后端 Java 类直接引用）。</li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@link ISysPostService}（{@code SysPostServiceImpl}） -&gt; {@code SysPostMapper}（操作数据表 {@code sys_post}）与 {@code SysUserPostMapper}（删除校验时查询数据表 {@code sys_user_post}）；</li>
 *       <li>{@link BaseController} -&gt; {@code PageUtils} / {@code SecurityUtils}（读取 ThreadLocal 分页参数及当前登录会话信息）；</li>
 *       <li>{@link ExcelUtil} -&gt; {@code HttpServletResponse} 输出流（导出岗位数据 Excel 文件）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/post")
public class SysPostController extends BaseController
{
    /**
     * 岗位信息业务服务层接口，负责岗位 CRUD、唯一性校验及用户岗位引用计数检查
     */
    @Autowired
    private ISysPostService postService;

    /**
     * 分页查询岗位信息列表
     *
     * <p>核心业务逻辑：
     * 1. 调用父类 {@link #startPage()} 从当前请求参数中解析页码（{@code pageNum}）、每页条数（{@code pageSize}）及排序字段并绑定到 PageHelper 线程上下文；
     * 2. 调用 {@code postService.selectPostList(post)} 按岗位编码（模糊）、状态（精确）、岗位名称（模糊）条件执行查询（自动被 PageHelper 拦截改写为分页 SQL 与总数统计）；
     * 3. 调用父类 {@link #getDataTable(List)} 将查询结果封装为标准分页响应对象 {@link TableDataInfo} 返回。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，纯只读查询）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('system:post:list')")}，要求当前登录用户拥有 {@code system:post:list} 权限标识；</li>
     *   <li>参数校验：无 Bean Validation 注解，查询条件字段均允许为空。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：当 {@code post} 对象为全空字段时返回全部岗位分页结果；若前端未传分页参数，则按 {@code PageUtils.startPage()} 默认分页行为处理；查询无数据时 {@code rows} 为空集合且 {@code total} 为 0；若未登录或无权限，由 Spring Security 拦截抛出认证/鉴权异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code GET /system/post/list}（管理后台岗位列表页查询/翻页请求）。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()} 开启分页线程变量，调用 {@link BaseController#getDataTable(List)} 构造 {@link TableDataInfo}。</li>
     *   <li>下游交互：{@code GET /system/post/list} -&gt; {@code SysPostController.list} -&gt; {@code ISysPostService.selectPostList} -&gt; {@code SysPostMapper.selectPostList} -&gt; 数据库表 {@code sys_post}。</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（包含 {@code code=200}、{@code msg}、{@code rows}、{@code total}），经 Spring MVC 序列化为 JSON 响应给前端列表组件。</li>
     * </ul>
     *
     * @param post 岗位查询条件对象（支持 {@code postCode} 模糊匹配、{@code postName} 模糊匹配、{@code status} 状态精确筛选），以 URL Query 参数绑定，字段均可为 {@code null} 或空串
     * @return {@link TableDataInfo} 分页表格数据对象，包含状态码、提示消息、当前页岗位列表 {@code rows} 及总记录数 {@code total}
     */
    @PreAuthorize("@ss.hasPermi('system:post:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysPost post)
    {
        // 在查询前初始化 PageHelper 分页上下文，确保紧随其后的第一条 MyBatis 查询自动分页
        startPage();
        List<SysPost> list = postService.selectPostList(post);
        return getDataTable(list);
    }
    
    /**
     * 导出岗位数据至 Excel 文件流
     *
     * <p>核心业务逻辑：
     * 1. 根据传入的筛选条件 {@code post} 查询全量匹配岗位列表（未调用 {@code startPage()}，不分页以导出完整筛选结果）；
     * 2. 实例化 {@link ExcelUtil} 并传入 {@link SysPost} 实体类型，解析 {@code @Excel} 注解配置；
     * 3. 调用 {@code util.exportExcel(response, list, "岗位数据")} 将数据集写入 HTTP 响应输出流供浏览器下载。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，只读查询导出）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('system:post:export')")}，要求具备 {@code system:post:export} 权限；</li>
     *   <li>参数校验：无 Bean Validation 注解，筛选条件均可为空；</li>
     *   <li>操作日志：标注 {@code @Log(title = "岗位管理", businessType = BusinessType.EXPORT)}，由日志切面异步记录导出审计日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：查询结果为空列表时仍会输出含表头的空 Excel；导出过程中若发生响应流写入失败等 I/O 异常，由 {@link ExcelUtil#exportExcel} 内部处理或向全局异常处理器抛出；方法返回 {@code void}，直接通过 {@code HttpServletResponse} 输出二进制流。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code POST /system/post/export}（管理后台岗位列表页「导出」按钮触发）。</li>
     *   <li>内部依赖：构造 {@link ExcelUtil} 实例并调用 {@code exportExcel} 方法生成工作簿并写入响应流。</li>
     *   <li>下游交互：{@code POST /system/post/export} -&gt; {@code SysPostController.export} -&gt; {@code ISysPostService.selectPostList} -&gt; {@code SysPostMapper.selectPostList} -&gt; 数据库表 {@code sys_post}。</li>
     *   <li>返回流向：无方法返回值（{@code void}），Excel 二进制内容直接写入 {@link HttpServletResponse} 返回给客户端下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于设置下载响应头并输出 Excel 二进制文件流，由 Spring MVC 注入（非空）
     * @param post 岗位查询过滤条件（{@code postCode}、{@code postName}、{@code status}），允许为空字段以导出全部岗位
     */
    @Log(title = "岗位管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:post:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysPost post)
    {
        // 不开启分页，确保导出当前查询条件下的全量岗位数据而非仅当前页
        List<SysPost> list = postService.selectPostList(post);
        ExcelUtil<SysPost> util = new ExcelUtil<SysPost>(SysPost.class);
        util.exportExcel(response, list, "岗位数据");
    }

    /**
     * 根据岗位编号获取岗位详细信息
     *
     * <p>核心业务逻辑：
     * 1. 接收路径参数 {@code postId}；
     * 2. 调用 {@code postService.selectPostById(postId)} 查询单条岗位明细；
     * 3. 通过 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回给前端（常用于编辑弹窗回显）。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('system:post:query')")}，要求具备 {@code system:post:query} 权限；</li>
     *   <li>参数校验：无额外 Bean Validation 注解，依赖 Spring MVC 对路径变量 {@code Long} 类型的自动转换（非数字路径参数将触发类型转换异常 {@code MethodArgumentTypeMismatchException}）。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：当 {@code postId} 对应的记录不存在时，{@code selectPostById} 返回 {@code null}，{@code success(null)} 返回状态码 200 且 {@code data} 为 {@code null} 的 {@link AjaxResult}。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code GET /system/post/{postId}}（管理后台修改岗位前加载表单详情）。</li>
     *   <li>内部依赖：调用 {@link BaseController#success(Object)} 封装响应结果。</li>
     *   <li>下游交互：{@code GET /system/post/{postId}} -&gt; {@code SysPostController.getInfo} -&gt; {@code ISysPostService.selectPostById} -&gt; {@code SysPostMapper.selectPostById} -&gt; 数据库表 {@code sys_post}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 字段为 {@link SysPost} 详情对象），序列化为 JSON 返回前端渲染表单。</li>
     * </ul>
     *
     * @param postId 岗位主键 ID（路径参数，须为有效正整数格式的 {@code Long} 值）
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code data} 为对应的 {@link SysPost} 实体（未查到时为 {@code null}）
     */
    @PreAuthorize("@ss.hasPermi('system:post:query')")
    @GetMapping(value = "/{postId}")
    public AjaxResult getInfo(@PathVariable Long postId)
    {
        return success(postService.selectPostById(postId));
    }

    /**
     * 新增岗位信息
     *
     * <p>核心业务逻辑：
     * 1. 通过 {@code @Validated} 校验请求体 {@link SysPost} 的必填与长度约束（如 {@code postCode} 非空且不超过64字符、{@code postName} 非空且不超过50字符、{@code postSort} 非空）；
     * 2. 调用 {@code postService.checkPostNameUnique(post)} 校验岗位名称是否全局唯一，若不唯一直接返回错误提示；
     * 3. 调用 {@code postService.checkPostCodeUnique(post)} 校验岗位编码是否全局唯一，若不唯一直接返回错误提示；
     * 4. 通过 {@link BaseController#getUsername()} 从当前登录态提取操作人用户名并写入 {@code createBy}；
     * 5. 调用 {@code postService.insertPost(post)} 持久化岗位记录，并通过 {@link BaseController#toAjax(int)} 根据影响行数返回成功或失败响应。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（Controller 及 {@code SysPostServiceImpl.insertPost} 均未标注 {@code @Transactional}，单条 INSERT 依赖数据库默认自动提交）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('system:post:add')")}，要求具备 {@code system:post:add} 权限；</li>
     *   <li>参数校验：方法入参使用 {@code @Validated} 触发 {@link SysPost} 上的 JSR-303/Jakarta Validation 注解校验；</li>
     *   <li>操作日志：标注 {@code @Log(title = "岗位管理", businessType = BusinessType.INSERT)}，记录新增审计日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 参数校验失败时抛出 {@code MethodArgumentNotValidException}，由全局异常处理器捕获并返回参数错误信息；
     * - 岗位名称或岗位编码重复时返回 {@code AjaxResult.error(...)}（HTTP 200，业务码 500）；
     * - 并发新增相同名称或编码时，前置唯一性检查在应用层无锁执行，若数据库层存在唯一索引可能抛出数据完整性异常，否则按影响行数判断结果。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code POST /system/post}（管理后台岗位新增弹窗提交）。</li>
     *   <li>内部依赖：调用 {@link BaseController#getUsername()} 获取创建人，调用 {@link BaseController#error(String)} / {@link BaseController#toAjax(int)} 构造响应。</li>
     *   <li>下游交互：{@code POST /system/post} -&gt; {@code SysPostController.add} -&gt; {@code ISysPostService.checkPostNameUnique / checkPostCodeUnique / insertPost} -&gt; {@code SysPostMapper.checkPostNameUnique / checkPostCodeUnique / insertPost} -&gt; 数据库表 {@code sys_post}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（成功 {@code code=200} 或错误 {@code code=500} 及失败原因文案），供前端提示操作结果并刷新列表。</li>
     * </ul>
     *
     * @param post 待新增的岗位 JSON 请求体对象，需满足 {@link SysPost} 校验规则（{@code postCode}、{@code postName}、{@code postSort} 必填）
     * @return {@link AjaxResult} 操作结果对象（校验失败返回具体重复提示，持久化影响行数 &gt; 0 返回成功，否则返回失败）
     */
    @PreAuthorize("@ss.hasPermi('system:post:add')")
    @Log(title = "岗位管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysPost post)
    {
        // 新增前先校验岗位名称与岗位编码的全局唯一性，避免重复数据写入
        if (!postService.checkPostNameUnique(post))
        {
            return error("新增岗位'" + post.getPostName() + "'失败，岗位名称已存在");
        }
        else if (!postService.checkPostCodeUnique(post))
        {
            return error("新增岗位'" + post.getPostName() + "'失败，岗位编码已存在");
        }
        // 从当前认证上下文注入创建人，防止前端伪造审计字段
        post.setCreateBy(getUsername());
        return toAjax(postService.insertPost(post));
    }

    /**
     * 修改保存岗位信息
     *
     * <p>核心业务逻辑：
     * 1. 通过 {@code @Validated} 对请求体 {@link SysPost} 进行字段格式与非空校验；
     * 2. 调用 {@code postService.checkPostNameUnique(post)} 校验岗位名称是否与除当前 {@code postId} 之外的记录冲突；
     * 3. 调用 {@code postService.checkPostCodeUnique(post)} 校验岗位编码是否与除当前 {@code postId} 之外的记录冲突；
     * 4. 从当前登录会话提取用户名写入 {@code updateBy}；
     * 5. 调用 {@code postService.updatePost(post)} 更新数据库记录，并将影响行数转换为 {@link AjaxResult} 返回。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}，单条 UPDATE 语句执行）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('system:post:edit')")}，要求具备 {@code system:post:edit} 权限；</li>
     *   <li>参数校验：使用 {@code @Validated} 校验 {@link SysPost} 属性；</li>
     *   <li>操作日志：标注 {@code @Log(title = "岗位管理", businessType = BusinessType.UPDATE)}，记录修改审计日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 唯一性检查时，Service 层会比对查询到的记录 {@code postId} 是否等于当前传入的 {@code post.getPostId()}（若 {@code postId} 为空则按 {@code -1L} 处理，此时任何同名记录都会判重）；
     * - 若 {@code postId} 不存在或更新影响行数为 0，{@code toAjax(0)} 返回失败消息；
     * - 字段校验失败抛出 {@code MethodArgumentNotValidException}，由全局异常处理器处理。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code PUT /system/post}（管理后台岗位编辑弹窗提交）。</li>
     *   <li>内部依赖：调用 {@link BaseController#getUsername()}、{@link BaseController#error(String)} 及 {@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code PUT /system/post} -&gt; {@code SysPostController.edit} -&gt; {@code ISysPostService.checkPostNameUnique / checkPostCodeUnique / updatePost} -&gt; {@code SysPostMapper.checkPostNameUnique / checkPostCodeUnique / updatePost} -&gt; 数据库表 {@code sys_post}。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 至前端页面，提示修改成功或具体冲突原因。</li>
     * </ul>
     *
     * @param post 待更新的岗位 JSON 请求体对象，需包含有效的 {@code postId} 及通过 {@link SysPost} 约束校验的字段值
     * @return {@link AjaxResult} 操作结果对象（名称或编码冲突返回错误文案；更新影响行数 &gt; 0 返回成功，否则返回失败）
     */
    @PreAuthorize("@ss.hasPermi('system:post:edit')")
    @Log(title = "岗位管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysPost post)
    {
        // Service 层会自动排除自身 postId 进行名称与编码唯一性判重
        if (!postService.checkPostNameUnique(post))
        {
            return error("修改岗位'" + post.getPostName() + "'失败，岗位名称已存在");
        }
        else if (!postService.checkPostCodeUnique(post))
        {
            return error("修改岗位'" + post.getPostName() + "'失败，岗位编码已存在");
        }
        // 统一在服务端设置更新者用户名，确保操作审计真实可信
        post.setUpdateBy(getUsername());
        return toAjax(postService.updatePost(post));
    }

    /**
     * 批量删除岗位信息
     *
     * <p>核心业务逻辑：
     * 1. 解析路径参数中的岗位 ID 数组 {@code postIds}；
     * 2. 委托 {@code postService.deletePostByIds(postIds)} 遍历检查每个岗位是否已被用户分配；
     * 3. 若全部岗位均未被用户绑定，则执行批量物理删除并将影响行数转换为 {@link AjaxResult} 返回。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（Controller 及 {@code SysPostServiceImpl.deletePostByIds} 均未标注 {@code @Transactional}，校验在前、批量 DELETE 在后）；</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('system:post:remove')")}，要求具备 {@code system:post:remove} 权限；</li>
     *   <li>参数校验：无 Bean Validation 注解，依赖 Spring MVC 绑定逗号分隔的路径数组。</li>
     *   <li>操作日志：标注 {@code @Log(title = "岗位管理", businessType = BusinessType.DELETE)}，记录删除审计日志。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：
     * - 若待删除岗位中存在已被任意用户关联的岗位（{@code userPostMapper.countUserPostById(postId) > 0}），{@code SysPostServiceImpl.deletePostByIds} 会抛出 {@link com.doupi.common.exception.ServiceException}（提示「xxx已分配,不能删除」），由全局异常处理器捕获后向前端返回错误提示；
     * - 注意：若某个 {@code postId} 不存在且恰好关联记录数为 0，不会触发异常；但若不存在的 {@code postId} 存在孤立关联记录，调用 {@code post.getPostName()} 可能引发 {@code NullPointerException}；
     * - 若待删除记录不存在导致影响行数为 0，{@code toAjax(0)} 返回操作失败。
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code DELETE /system/post/{postIds}}（管理后台岗位列表单行删除或批量删除）。</li>
     *   <li>内部依赖：调用 {@link BaseController#toAjax(int)} 转换删除结果。</li>
     *   <li>下游交互：{@code DELETE /system/post/{postIds}} -&gt; {@code SysPostController.remove} -&gt; {@code ISysPostService.deletePostByIds} -&gt; {@code SysPostMapper.selectPostById}（{@code sys_post}）、{@code SysUserPostMapper.countUserPostById}（{@code sys_user_post}）、{@code SysPostMapper.deletePostByIds}（{@code sys_post}）。</li>
     *   <li>返回流向：返回 {@link AjaxResult} 通知前端删除是否成功；若抛出 {@code ServiceException} 则经全局异常处理器转为错误响应 JSON。</li>
     * </ul>
     *
     * @param postIds 待删除的岗位主键 ID 数组（支持单个或多个以逗号分隔传入的路径变量）
     * @return {@link AjaxResult} 操作结果对象（删除行数 &gt; 0 返回成功，否则返回失败）
     */
    @PreAuthorize("@ss.hasPermi('system:post:remove')")
    @Log(title = "岗位管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{postIds}")
    public AjaxResult remove(@PathVariable Long[] postIds)
    {
        return toAjax(postService.deletePostByIds(postIds));
    }

    /**
     * 获取全部岗位选择框列表
     *
     * <p>核心业务逻辑：
     * 1. 调用 {@code postService.selectPostAll()} 查询系统内全部岗位记录；
     * 2. 通过 {@link BaseController#success(Object)} 将列表封装进 {@link AjaxResult} 的 {@code data} 字段返回。
     * </p>
     * <p>事务与校验标注：
     * <ul>
     *   <li>事务：不涉及（未标注 {@code @Transactional}）；</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，仅依赖全局登录认证拦截（任意已登录用户可获取岗位下拉选项）；</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     * </p>
     * <p>边界与异常说明：当系统中暂无岗位数据时，{@code posts} 为空集合，返回 {@code code=200} 且 {@code data=[]} 的 {@link AjaxResult}；注意底层 {@code selectPostAll} SQL 未过滤 {@code status}，会返回所有岗位供表单筛选或展示。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：HTTP {@code GET /system/post/optionselect}（用户管理等模块的岗位下拉选择框数据加载）。</li>
     *   <li>内部依赖：调用 {@link BaseController#success(Object)} 包装列表结果。</li>
     *   <li>下游交互：{@code GET /system/post/optionselect} -&gt; {@code SysPostController.optionselect} -&gt; {@code ISysPostService.selectPostAll} -&gt; {@code SysPostMapper.selectPostAll} -&gt; 数据库表 {@code sys_post}。</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code List<SysPost>}），供前端下拉选择控件渲染岗位选项。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为全部岗位实体列表 {@code List<SysPost>}
     */
    @GetMapping("/optionselect")
    public AjaxResult optionselect()
    {
        List<SysPost> posts = postService.selectPostAll();
        return success(posts);
    }
}
