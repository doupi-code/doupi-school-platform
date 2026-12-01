package com.doupi.web.controller.stock;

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
import com.doupi.stock.domain.StockSupplier;
import com.doupi.stock.service.IStockSupplierService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 供应商管理 Controller（所属分层：Controller / Web 控制层）
 * <p>
 * 所属模块：{@code doupi-admin}（管理后台 Web 接口聚合模块，对外暴露仓储基础档案接口，实际业务委托 {@code doupi-stock} 模块执行）。<br>
 * 核心职责：对外提供校园仓储物资供应商主数据（对应数据库表 {@code edu_supplier}）的 RESTful 接口，包括分页条件列表查询、Excel 全量导出、
 * 按主键查询详情、新增供应商、修改供应商信息以及单条/批量逻辑删除（{@code del_flag = '2'}）。<br>
 * 整体功能定位：作为校园物资采购业务往来单位档案的前后端交互入口，统筹 Spring Security 权限校验（{@code @PreAuthorize}）、
 * 操作审计日志采集（{@code @Log}）、PageHelper 线程级分页开启（{@code startPage()}）与统一响应封装（{@code TableDataInfo} / {@code AjaxResult}）。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Web MVC：{@link RestController}、{@link RequestMapping}、{@link GetMapping}、{@link PostMapping}、{@link PutMapping}、{@link DeleteMapping}、{@link PathVariable}、{@link RequestBody}；</li>
 *   <li>Spring Security：{@link PreAuthorize} 结合 {@code @ss.hasAnyPermi(...)} 进行双权限标识（{@code stock:supplier:*} 与历史 {@code edu:supplier:*}）鉴权；</li>
 *   <li>框架基类与统一响应：{@link BaseController}（提供 {@code startPage()}、{@code getDataTable()}、{@code success()}、{@code toAjax()}）、{@link TableDataInfo}、{@link AjaxResult}；</li>
 *   <li>操作日志与导出工具：{@link Log} 与 {@link BusinessType}（AOP 切面记录写/导出审计日志）、{@link ExcelUtil}（POI 封装 Excel 导出）、{@link HttpServletResponse}；</li>
 *   <li>业务服务与领域模型：{@link IStockSupplierService}（默认实现 {@code StockSupplierServiceImpl}）、{@link StockSupplier}。</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>管理后台「供应商信息」页面（{@code src/pages/stock/supplier/index.tsx}）：支撑分页表格检索、弹窗新增/编辑回显、删除及导出；</li>
 *   <li>管理后台「商品管理」与「采购入库」页面（{@code src/pages/stock/goods/index.tsx}、{@code src/pages/stock/in/index.tsx}）：通过列表接口拉取供应商下拉选项；</li>
 *   <li>路由双前缀兼容：同时映射 {@code /stock/supplier} 与 {@code /edu/supplier}，用于平滑兼容历史教务菜单/前端请求路径。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台前端 API {@code doupi-web-admin-react/src/api/stock/supplier.ts}（{@code listSupplier}、{@code getSupplier}、{@code addSupplier}、{@code updateSupplier}、{@code delSupplier}）通过 HTTP 请求 {@code /stock/supplier} 前缀下各接口；</li>
 *       <li>兼容历史菜单（{@code doupi-server/sql/supplierMenu.sql}）配置的 {@code /edu/supplier} 路由前缀与 {@code edu:supplier:*} 权限字符；</li>
 *       <li>Java 仓库内部无其他类直接引用本 Controller（由 Spring MVC DispatcherServlet 通过反射路由分发调用）。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>继承父类 {@link BaseController}：调用 {@code startPage()}（{@code PageUtils.startPage()}）、{@code getDataTable(List)}（封装 {@code PageInfo} 总条数）、{@code success(Object)} 与 {@code toAjax(int)}；</li>
 *       <li>业务接口 {@link IStockSupplierService}（实现类 {@code com.doupi.stock.service.impl.StockSupplierServiceImpl}）→ 持久层 {@code StockSupplierMapper}（{@code StockSupplierMapper.xml}）→ MySQL 数据表 {@code edu_supplier}；</li>
 *       <li>工具依赖 {@link ExcelUtil}：将 {@code List<StockSupplier>} 导出为 Excel 文件流写入 {@link HttpServletResponse}。</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时映射 /stock/supplier（新版仓储模块路径）与 /edu/supplier（历史教务模块路径），确保旧菜单与现有客户端平滑兼容
@RequestMapping({"/stock/supplier", "/edu/supplier"})
public class StockSupplierController extends BaseController
{
    /** 供应商业务服务接口（实际注入 {@code StockSupplierServiceImpl}） */
    @Autowired
    private IStockSupplierService stockSupplierService;

    /**
     * 分页查询供应商列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}/{@code pageSize}/排序参数并写入 PageHelper 线程本地变量；</li>
     *   <li>调用 {@link IStockSupplierService#selectEduSupplierList(StockSupplier)} 查询未逻辑删除（{@code del_flag = '0'}）的供应商列表（由 PageHelper 拦截紧随其后的首条 SQL 完成分页与总数统计）；</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 将查询结果与 {@code PageInfo.getTotal()} 封装为统一分页结构 {@link TableDataInfo} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，纯只读分页查询；</li>
     *   <li>权限校验：标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:list,edu:supplier:list')")}，要求当前登录用户至少拥有新旧两套供应商列表权限之一；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，通过 Spring MVC 查询参数绑定自动装配 {@link StockSupplier}。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常说明：
     * <ul>
     *   <li>异常类型与触发条件：无列表权限时由 Spring Security 抛出 {@code AccessDeniedException}；若请求排序字段存在 SQL 注入风险，{@code PageUtils.startPage()} 内置 {@code SqlUtil.escapeOrderBySql} 会抛出 {@code UtilException}；均由全局异常处理器捕获并转换为 JSON 错误响应；</li>
     *   <li>边界情况：当 {@code stockSupplier} 各查询属性均为 {@code null} 或空串时，查询全部未删除供应商；无匹配数据时返回 {@code rows} 为空列表、{@code total = 0}、{@code code = 200} 的 {@link TableDataInfo}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端 {@code src/api/stock/supplier.ts#listSupplier}（被 {@code pages/stock/supplier/index.tsx} 分页表格及 {@code pages/stock/goods/index.tsx}、{@code pages/stock/in/index.tsx} 下拉选择调用），请求 {@code GET /stock/supplier/list}（兼容 {@code /edu/supplier/list}）；</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link IStockSupplierService#selectEduSupplierList(StockSupplier)}、{@link BaseController#getDataTable(List)}；</li>
     *   <li>下游交互：{@code GET /stock/supplier/list}（或 {@code /edu/supplier/list}） → {@code StockSupplierServiceImpl#selectEduSupplierList} → {@code StockSupplierMapper#selectEduSupplierList} → MySQL 表 {@code edu_supplier}；</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（含 {@code code}、{@code msg}、{@code rows}、{@code total}）序列化为 JSON 响应给前端渲染表格或下拉选项。</li>
     * </ul>
     * </p>
     *
     * @param stockSupplier 供应商查询条件实体（可绑定 {@code supplierName} 模糊匹配、{@code contact} 精确匹配、{@code phone} 精确匹配等字段；未传条件时为主对象空属性）
     * @return {@link TableDataInfo} 分页数据对象（{@code code} 状态码、{@code msg} 提示语、{@code rows} 当前页 {@link StockSupplier} 列表、{@code total} 匹配总记录数）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:supplier:list,edu:supplier:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockSupplier stockSupplier)
    {
        // 开启 PageHelper 线程级分页，必须紧邻真正需要分页的 Service 查询调用前执行
        startPage();
        List<StockSupplier> list = stockSupplierService.selectEduSupplierList(stockSupplier);
        // 提取 PageInfo 总记录数并封装为前端 ProTable 约定的 {rows, total, code, msg} 分页响应
        return getDataTable(list);
    }

    /**
     * 导出供应商列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接调用 {@link IStockSupplierService#selectEduSupplierList(StockSupplier)} 按筛选条件查询全量未删除（{@code del_flag = '0'}）供应商记录（故意不调用 {@code startPage()}，避免仅导出当前页）；</li>
     *   <li>实例化 {@link ExcelUtil}（传入 {@code StockSupplier.class} 读取实体字段上的 {@code @Excel} 注解元信息）；</li>
     *   <li>调用 {@code util.exportExcel(response, list, "供应商数据")} 生成工作簿并将文件二进制流直接写入 {@link HttpServletResponse}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，纯只读全量查询后流式输出；</li>
     *   <li>权限校验：标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:export,edu:supplier:export')")}，且标注 {@code @Log(title = "供应商", businessType = BusinessType.EXPORT)} 记录导出审计日志；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常说明：
     * <ul>
     *   <li>返回值说明：方法返回类型为 {@code void}，不经过消息转换器返回 JSON，而是直接通过 {@link HttpServletResponse} 输出文件下载流；</li>
     *   <li>异常类型与触发条件：无导出权限抛出 {@code AccessDeniedException}；响应流写出异常或 POI 生成异常时由 {@code ExcelUtil} 抛出 {@code UtilException}/运行时异常，交由全局异常处理器处理；</li>
     *   <li>边界情况：当 {@code list} 为空集合时仍会输出仅包含表头（供应商名称、联系人、联系电话）的空 Excel 文件；未做分页限制，若未来供应商数据量极大需注意内存占用。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：具备导出权限的管理后台请求 {@code POST /stock/supplier/export}（兼容 {@code /edu/supplier/export}）；</li>
     *   <li>内部依赖：{@link IStockSupplierService#selectEduSupplierList(StockSupplier)}、{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}、{@code @Log} 操作日志 AOP 切面；</li>
     *   <li>下游交互：{@code POST /stock/supplier/export}（或 {@code /edu/supplier/export}） → {@code StockSupplierServiceImpl#selectEduSupplierList} → {@code StockSupplierMapper#selectEduSupplierList} → MySQL 表 {@code edu_supplier}；</li>
     *   <li>返回流向：将生成的 Excel 二进制字节流直接写入 {@link HttpServletResponse} 输出流触发浏览器下载，同时通过 {@code @Log} 切面落库操作审计记录。</li>
     * </ul>
     * </p>
     *
     * @param response      Servlet HTTP 响应对象，用于设置下载响应头并写出 Excel 二进制文件流
     * @param stockSupplier 供应商导出筛选条件实体（支持 {@code supplierName}、{@code contact}、{@code phone} 条件过滤，为空时导出全部未删除记录）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:supplier:export,edu:supplier:export')")
    @Log(title = "供应商", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockSupplier stockSupplier)
    {
        // 导出场景不调用 startPage()，确保按当前检索条件全量导出而非仅导出第一页
        List<StockSupplier> list = stockSupplierService.selectEduSupplierList(stockSupplier);
        ExcelUtil<StockSupplier> util = new ExcelUtil<StockSupplier>(StockSupplier.class);
        util.exportExcel(response, list, "供应商数据");
    }

    /**
     * 根据主键获取供应商详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从 URL 路径提取 {@code supplierId} 并调用 {@link IStockSupplierService#selectEduSupplierBySupplierId(Long)} 查询供应商详情；</li>
     *   <li>通过 {@link BaseController#success(Object)} 将结果实体包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，纯只读主键查询；</li>
     *   <li>权限校验：标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:query,edu:supplier:query')")}；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，依赖 {@code @PathVariable("supplierId")} 将路径段转换为 {@link Long}。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常说明：
     * <ul>
     *   <li>异常类型与触发条件：无查询权限时抛出 {@code AccessDeniedException}；若路径参数非合法数字将触发 Spring MVC {@code MethodArgumentTypeMismatchException}，均由全局异常处理器兜底返回错误 {@link AjaxResult}；</li>
     *   <li>边界情况：底层 XML 按 {@code supplier_id = #{supplierId}} 精确查询且未过滤 {@code del_flag = '0'}，因此已逻辑删除的历史供应商也可查出；若主键不存在，Service 返回 {@code null}，本方法仍返回成功态 {@code AjaxResult}（其中 {@code data} 为 {@code null}）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端 {@code src/api/stock/supplier.ts#getSupplier}（被 {@code pages/stock/supplier/index.tsx} 编辑弹窗打开及丢弃草稿恢复数据时调用），请求 {@code GET /stock/supplier/{supplierId}}（兼容 {@code /edu/supplier/{supplierId}}）；</li>
     *   <li>内部依赖：{@link IStockSupplierService#selectEduSupplierBySupplierId(Long)}、{@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code GET /stock/supplier/{supplierId}}（或 {@code /edu/supplier/{supplierId}}） → {@code StockSupplierServiceImpl#selectEduSupplierBySupplierId} → {@code StockSupplierMapper#selectEduSupplierBySupplierId} → MySQL 表 {@code edu_supplier}；</li>
     *   <li>返回流向：封装为 {@link AjaxResult}（{@code code=200}、{@code msg}、{@code data} 为 {@link StockSupplier}）返回前端，用于表单详情回显。</li>
     * </ul>
     * </p>
     *
     * @param supplierId 供应商主键 ID（URL 路径变量，对应 {@code edu_supplier.supplier_id}，需为有效长整型数值）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 字段携带查询到的 {@link StockSupplier} 实体（记录不存在时 {@code data} 为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:supplier:query,edu:supplier:query')")
    @GetMapping(value = "/{supplierId}")
    public AjaxResult getInfo(@PathVariable("supplierId") Long supplierId)
    {
        return success(stockSupplierService.selectEduSupplierBySupplierId(supplierId));
    }

    /**
     * 新增供应商
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 请求体并反序列化为 {@link StockSupplier} 实体；</li>
     *   <li>调用 {@link IStockSupplierService#insertEduSupplier(StockSupplier)} 执行名称唯一性校验（{@code checkSupplierNameUnique}）、初始化 {@code delFlag = "0"} 与 {@code createTime} 后写入数据库；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将受影响行数转换为标准 {@link AjaxResult}（{@code rows > 0} 返回成功，否则返回失败）。</li>
     * </ol>
     * </p>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 与 {@code StockSupplierServiceImpl#insertEduSupplier} 均未标注 {@code @Transactional}，依赖单条 INSERT 语句自身原子性；</li>
     *   <li>权限校验：标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:add,edu:supplier:add')")}，且标注 {@code @Log(title = "供应商", businessType = BusinessType.INSERT)} 记录新增操作日志；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}（前端表单校验 {@code supplierName} 必填，后端 Service 层通过 {@code checkSupplierNameUnique} 做重名拦截）。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常说明：
     * <ul>
     *   <li>异常类型与触发条件：无权限抛出 {@code AccessDeniedException}；名称查重冲突时 Service 抛出 {@code ServiceException}（提示供应商名称已存在）；请求体缺失或 JSON 非法抛出 {@code HttpMessageNotReadableException}；数据库约束异常抛出 {@code DataAccessException}；均由全局异常处理器捕获并返回错误 {@link AjaxResult}；</li>
     *   <li>并发与查重边界：底层 {@code checkSupplierNameUnique} 复用 {@code selectEduSupplierList}（对 {@code supplier_name} 使用 {@code LIKE} 模糊查询且无分布式锁），若新名称为已有名称子串会触发查重失败，并发提交同名记录则可能依赖数据库约束兜底。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端 {@code src/api/stock/supplier.ts#addSupplier}（被 {@code pages/stock/supplier/index.tsx#handleSave} 新增提交调用），请求 {@code POST /stock/supplier}（兼容 {@code /edu/supplier}）；</li>
     *   <li>内部依赖：{@link IStockSupplierService#insertEduSupplier(StockSupplier)}、{@link BaseController#toAjax(int)}、{@code @Log} 操作日志 AOP 切面；</li>
     *   <li>下游交互：{@code POST /stock/supplier}（或 {@code /edu/supplier}） → {@code StockSupplierServiceImpl#insertEduSupplier}（名称查重 + 插入） → {@code StockSupplierMapper#selectEduSupplierList} / {@code insertEduSupplier} → MySQL 表 {@code edu_supplier}；</li>
     *   <li>返回流向：将插入受影响行数经 {@code toAjax(int)} 转为 {@link AjaxResult} 返回前端，驱动关闭弹窗、清理草稿并刷新表格。</li>
     * </ul>
     * </p>
     *
     * @param stockSupplier 待新增的供应商实体（JSON 请求体，通常包含 {@code supplierName}、{@code contact}、{@code phone} 等字段）
     * @return {@link AjaxResult} 操作结果（插入行数 &gt; 0 返回成功态 {@code AjaxResult.success()}，否则返回 {@code AjaxResult.error()}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:supplier:add,edu:supplier:add')")
    @Log(title = "供应商", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockSupplier stockSupplier)
    {
        // toAjax(rows) 将受影响行数 > 0 映射为操作成功，<= 0 映射为操作失败
        return toAjax(stockSupplierService.insertEduSupplier(stockSupplier));
    }

    /**
     * 修改供应商信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端提交的 {@link StockSupplier} JSON 请求体（需携带主键 {@code supplierId}）；</li>
     *   <li>调用 {@link IStockSupplierService#updateEduSupplier(StockSupplier)} 执行名称唯一性校验（按 {@code supplierId} 排除自身）、刷新 {@code updateTime} 并按主键动态更新非空字段；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将数据库受影响行数转换为标准 {@link AjaxResult} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 与 {@code StockSupplierServiceImpl#updateEduSupplier} 均未标注 {@code @Transactional}，由单条 UPDATE 语句保证原子性；</li>
     *   <li>权限校验：标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:edit,edu:supplier:edit')")}，且标注 {@code @Log(title = "供应商", businessType = BusinessType.UPDATE)} 记录修改操作日志；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常说明：
     * <ul>
     *   <li>异常类型与触发条件：无修改权限抛出 {@code AccessDeniedException}；修改后的名称与其他有效供应商冲突时抛出 {@code ServiceException}；请求体格式错误抛出 {@code HttpMessageNotReadableException}；均由全局异常处理器捕获返回错误信息；</li>
     *   <li>边界情况：若 {@code supplierId} 为 {@code null}，Service 层查重会按新增模式判定任意命中均冲突；若 {@code supplierId} 不存在且无名称冲突，Mapper 更新影响行数为 {@code 0}，{@code toAjax(0)} 将返回错误态 {@link AjaxResult}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端 {@code src/api/stock/supplier.ts#updateSupplier}（被 {@code pages/stock/supplier/index.tsx#handleSave} 编辑提交调用），请求 {@code PUT /stock/supplier}（兼容 {@code /edu/supplier}）；</li>
     *   <li>内部依赖：{@link IStockSupplierService#updateEduSupplier(StockSupplier)}、{@link BaseController#toAjax(int)}、{@code @Log} 操作日志 AOP 切面；</li>
     *   <li>下游交互：{@code PUT /stock/supplier}（或 {@code /edu/supplier}） → {@code StockSupplierServiceImpl#updateEduSupplier}（排除自身查重 + 动态更新） → {@code StockSupplierMapper#selectEduSupplierList} / {@code updateEduSupplier} → MySQL 表 {@code edu_supplier}；</li>
     *   <li>返回流向：将更新影响行数经 {@code toAjax(int)} 转为 {@link AjaxResult} 返回前端，驱动关闭弹窗、清除本地编辑草稿并刷新表格。</li>
     * </ul>
     * </p>
     *
     * @param stockSupplier 待修改的供应商实体（JSON 请求体，必须包含有效的 {@code supplierId} 及待更新属性）
     * @return {@link AjaxResult} 操作结果（更新行数 &gt; 0 返回成功态 {@code AjaxResult.success()}，否则返回 {@code AjaxResult.error()}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:supplier:edit,edu:supplier:edit')")
    @Log(title = "供应商", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockSupplier stockSupplier)
    {
        return toAjax(stockSupplierService.updateEduSupplier(stockSupplier));
    }

    /**
     * 删除供应商（支持单个或批量逻辑删除）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从 URL 路径解析逗号分隔的主键列表为 {@code Long[]} 数组 {@code supplierIds}；</li>
     *   <li>调用 {@link IStockSupplierService#deleteEduSupplierBySupplierIds(Long[])} 批量将对应记录的 {@code del_flag} 更新为 {@code '2'}（逻辑删除，保留历史入库单外键关联）；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将实际逻辑删除影响行数转换为统一 {@link AjaxResult} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 与 {@code StockSupplierServiceImpl#deleteEduSupplierBySupplierIds} 均未标注 {@code @Transactional}，由单条批量 {@code UPDATE ... WHERE supplier_id IN (...)} 保证原子性；</li>
     *   <li>权限校验：标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:remove,edu:supplier:remove')")}，且标注 {@code @Log(title = "供应商", businessType = BusinessType.DELETE)} 记录删除操作日志；</li>
     *   <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与异常说明：
     * <ul>
     *   <li>异常类型与触发条件：无删除权限抛出 {@code AccessDeniedException}；路径中包含非数字 ID 时触发 {@code MethodArgumentTypeMismatchException}；若调用方绕过路径格式传入空数组，Mapper 层 {@code <foreach>} 拼接空 {@code IN ()} 会触发 SQL 语法异常；均由全局异常处理器捕获；</li>
     *   <li>边界情况：若传入的 {@code supplierIds} 在库中均不存在，返回受影响行数为 {@code 0}，{@code toAjax(0)} 返回错误态 {@link AjaxResult}；因采用逻辑删除（{@code del_flag = '2'}），重复删除同一存在主键仍命中并返回成功。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台前端 {@code src/api/stock/supplier.ts#delSupplier}（被 {@code pages/stock/supplier/index.tsx#handleDelete} 确认删除调用），请求 {@code DELETE /stock/supplier/{supplierIds}}（兼容 {@code /edu/supplier/{supplierIds}}）；</li>
     *   <li>内部依赖：{@link IStockSupplierService#deleteEduSupplierBySupplierIds(Long[])}、{@link BaseController#toAjax(int)}、{@code @Log} 操作日志 AOP 切面；</li>
     *   <li>下游交互：{@code DELETE /stock/supplier/{supplierIds}}（或 {@code /edu/supplier/{supplierIds}}） → {@code StockSupplierServiceImpl#deleteEduSupplierBySupplierIds} → {@code StockSupplierMapper#deleteEduSupplierBySupplierIds} → MySQL 表 {@code edu_supplier}（更新 {@code del_flag = '2'}）；</li>
     *   <li>返回流向：将受影响行数经 {@code toAjax(int)} 转为 {@link AjaxResult} 返回前端，提示删除成功并刷新列表。</li>
     * </ul>
     * </p>
     *
     * @param supplierIds 待逻辑删除的供应商主键 ID 数组（URL 路径支持单个如 {@code /1} 或逗号分隔多个如 {@code /1,2}，须至少包含 1 个有效正整数 ID）
     * @return {@link AjaxResult} 操作结果（更新行数 &gt; 0 返回成功态 {@code AjaxResult.success()}，否则返回 {@code AjaxResult.error()}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:supplier:remove,edu:supplier:remove')")
    @Log(title = "供应商", businessType = BusinessType.DELETE)
	@DeleteMapping("/{supplierIds}")
    public AjaxResult remove(@PathVariable Long[] supplierIds)
    {
        // 底层采用 del_flag = '2' 逻辑删除，避免物理删除导致历史采购入库单关联供应商名称丢失
        return toAjax(stockSupplierService.deleteEduSupplierBySupplierIds(supplierIds));
    }
}
