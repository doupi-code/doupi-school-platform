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
import com.doupi.stock.domain.StockInItem;
import com.doupi.stock.service.IStockInItemService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 入库单明细管理控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>对外暴露校园物资入库单明细实体 {@link StockInItem} 的独立 REST 接口，覆盖分页查询、Excel 导出、按主键查询详情、单条新增、单条修改以及单条/批量物理删除。</li>
 *   <li>负责 HTTP 路由映射、Spring Security 细粒度权限拦截（{@code @PreAuthorize}）、操作审计日志采集（{@code @Log}）与统一分页/响应结果封装，具体数据存取委托给 {@link IStockInItemService}。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping}、{@code @GetMapping}、{@code @PostMapping}、{@code @PutMapping}、{@code @DeleteMapping} 等）：承担 REST 路由分发与请求参数绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} 配合 {@code @ss.hasAnyPermi}）：同时兼容新版 {@code stock:inItem:*} 与历史 {@code edu:inItem:*} 双套权限标识。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable(List)}、{@code success(Object)}、{@code toAjax(int)} 等通用控制层基础能力。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：将 {@link StockInItem} 查询结果集合导出为 Excel 下载流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）与 {@link BusinessType}：记录新增、修改、删除与导出等写/导出操作审计日志。</li>
 *   <li>{@link IStockInItemService}（业务实现 {@code StockInItemServiceImpl}）：承接入库单明细 CRUD 与时间审计字段填充。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>用于管理后台「入库明细」台账页面的独立分页检索（前端主要调用 {@code /stock/inItem/list}），以及按需单条明细查看、Excel 导出与运维级明细行维护。</li>
 *   <li>需要特别注意：常规整单入库加库存与整单作废退库由 {@code StockInController} → {@code StockInServiceImpl} 统一在事务内编排完成；本控制器的增、删、改接口仅直接操作明细表 {@code edu_stock_in_item}，不会联动变更 {@code edu_goods.stock_num}。</li>
 *   <li>类级别同时映射 {@code /stock/inItem} 与 {@code /edu/inItem}，用于保障仓储模块从教务模块拆分后的历史路由平滑兼容。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台入库明细 API {@code doupi-web-admin-react/src/api/stock/inItem.ts#listInItem}（供 {@code doupi-web-admin-react/src/pages/stock/inItem/index.tsx} 分页查询明细列表，调用 {@code GET /stock/inItem/list}）。</li>
 *       <li>兼容旧版 {@code /edu/inItem/**} 路径或平台内置 CRUD 权限菜单发起的详情、导出、增删改请求（后端 Java 代码内部无直接调用本 Controller 的类）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockInItemService}（实现类 {@code com.doupi.stock.service.impl.StockInItemServiceImpl}）。</li>
 *       <li>进一步通过 {@code com.doupi.stock.mapper.StockInItemMapper}（{@code StockInItemMapper.xml}）操作 MySQL 表 {@code edu_stock_in_item}，并在查询时左连接 {@code edu_goods} 补充物品名称、规格、单位及当前库存。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时映射新版 /stock/inItem 与历史 /edu/inItem 双路由前缀，兼容仓储独立前后的菜单与接口调用
@RequestMapping({"/stock/inItem", "/edu/inItem"})
public class StockInItemController extends BaseController
{
    /** 入库单明细业务服务接口（运行时由 Spring 注入 {@code StockInItemServiceImpl}） */
    @Autowired
    private IStockInItemService stockInItemService;

    /**
     * 分页查询入库单明细列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()}，从当前 HTTP 请求提取 {@code pageNum}、{@code pageSize}、排序字段等参数并开启 PageHelper 线程级分页拦截。</li>
     *   <li>调用 {@link IStockInItemService#selectEduStockInItemList(StockInItem)}，按入库单 ID、物品 ID、数量、单价、小计精确条件查询 {@code edu_stock_in_item} 并左联 {@code edu_goods} 带出物品信息。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 封装分页总数与当前页列表为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读分页查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:list,edu:inItem:list')")}，校验新版或旧版入库明细列表权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；查询条件绑定至 {@link StockInItem}，所有筛选字段均为可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>权限不足时由 Spring Security 抛出 {@code AccessDeniedException}，交由全局异常处理器返回 403 响应。</li>
     *   <li>所有条件均为空时分页返回全量入库明细；无匹配数据时返回 {@code rows=[]}、{@code total=0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/inItem.ts#listInItem}（页面 {@code pages/stock/inItem/index.tsx} 表格分页加载）及历史兼容路径 {@code GET /edu/inItem/list}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/inItem/list}（或 {@code /edu/inItem/list}）→ {@code StockInItemServiceImpl#selectEduStockInItemList} → {@code StockInItemMapper#selectEduStockInItemList} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端渲染入库明细台账表格与分页器。</li>
     * </ul>
     *
     * @param stockInItem 入库单明细查询条件对象（支持按 {@code inId}、{@code goodsId}、{@code quantity}、{@code price}、{@code amount} 筛选）
     * @return {@link TableDataInfo} 分页结果对象（含 {@code code}、{@code msg}、{@code rows} 明细集合与 {@code total} 总条数）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:inItem:list,edu:inItem:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockInItem stockInItem)
    {
        // 紧贴查询前开启 PageHelper 线程分页上下文，避免被其他前置查询误消费
        startPage();
        List<StockInItem> list = stockInItemService.selectEduStockInItemList(stockInItem);
        return getDataTable(list);
    }

    /**
     * 导出入库单明细列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link IStockInItemService#selectEduStockInItemList(StockInItem)} 按当前筛选条件查询全部匹配的入库单明细（不开启分页）。</li>
     *   <li>实例化 {@link ExcelUtil}（绑定 {@link StockInItem} 类上的 {@code @Excel} 注解列定义），将全量列表写出至 {@link HttpServletResponse} 输出流，工作表名称为「入库单明细数据」。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读全量导出查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:export,edu:inItem:export')")}；配合 {@code @Log(title = "入库单明细", businessType = BusinessType.EXPORT)} 记录导出操作审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；表单/查询参数绑定至 {@link StockInItem}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；Excel 生成或响应流写入失败时由 {@code ExcelUtil} 内部处理或向上抛出异常交全局处理器捕获。</li>
     *   <li>当查询结果为空列表时，仍会输出仅包含表头的空 Excel 文件，不会触发空指针异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或兼容管理端导出入口调用 {@code POST /stock/inItem/export} / {@code POST /edu/inItem/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/inItem/export} → {@code StockInItemServiceImpl#selectEduStockInItemList} → {@code StockInItemMapper#selectEduStockInItemList} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：方法返回 {@code void}，生成的 {@code .xlsx} 二进制文件流直接写入 {@link HttpServletResponse} 下发给客户端浏览器下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于输出 Excel 二进制文件流与下载响应头
     * @param stockInItem 入库单明细导出筛选条件实体
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:inItem:export,edu:inItem:export')")
    @Log(title = "入库单明细", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockInItem stockInItem)
    {
        // 导出场景故意不调用 startPage()，以确保导出符合条件的全部明细记录而非单页数据
        List<StockInItem> list = stockInItemService.selectEduStockInItemList(stockInItem);
        ExcelUtil<StockInItem> util = new ExcelUtil<StockInItem>(StockInItem.class);
        util.exportExcel(response, list, "入库单明细数据");
    }

    /**
     * 根据明细主键获取入库单明细详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从 URL 路径提取入库单明细主键 {@code itemId}。</li>
     *   <li>调用 {@link IStockInItemService#selectEduStockInItemByItemId(Long)} 查询明细基础信息及左联 {@code edu_goods} 的物品扩展属性，并通过 {@link BaseController#success(Object)} 包装返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（单条只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:query,edu:inItem:query')")}。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code itemId} 由 {@code @PathVariable("itemId")} 绑定，若传入非数字将触发 Spring 类型转换异常（400）。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；路径参数类型非法时抛出 {@code MethodArgumentTypeMismatchException}。</li>
     *   <li>指定 {@code itemId} 在库中不存在时，Service 返回 {@code null}，最终返回 {@code AjaxResult.success(null)}（{@code data=null}）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或管理端明细查看入口调用 {@code GET /stock/inItem/{itemId}} / {@code GET /edu/inItem/{itemId}}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/inItem/{itemId}} → {@code StockInItemServiceImpl#selectEduStockInItemByItemId} → {@code StockInItemMapper#selectEduStockInItemByItemId} → 联查表 {@code edu_stock_in_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为 {@link StockInItem} 实例或 {@code null}）序列化为 JSON 返回前端。</li>
     * </ul>
     *
     * @param itemId 入库单明细主键 ID（对应 {@code edu_stock_in_item.item_id}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 字段承载 {@link StockInItem} 详情数据
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:inItem:query,edu:inItem:query')")
    @GetMapping(value = "/{itemId}")
    public AjaxResult getInfo(@PathVariable("itemId") Long itemId)
    {
        return success(stockInItemService.selectEduStockInItemByItemId(itemId));
    }

    /**
     * 新增入库单明细（单表写入）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 反序列化 JSON 请求体为 {@link StockInItem} 对象。</li>
     *   <li>调用 {@link IStockInItemService#insertEduStockInItem(StockInItem)} 自动填充服务端 {@code createTime} 并写入 {@code edu_stock_in_item} 表，回填自增主键 {@code itemId}。</li>
     *   <li>调用父类 {@link BaseController#toAjax(int)} 将受影响行数转换为标准成功/失败 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 与 Service 均未标注 {@code @Transactional}（单表 {@code INSERT} 自动提交）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:add,edu:inItem:add')")}；配合 {@code @Log(title = "入库单明细", businessType = BusinessType.INSERT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；需由调用方保证 {@code inId}、{@code goodsId}、{@code quantity} 等表约束字段合法。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>业务边界：本接口仅单表插入明细行，不自动重算小计 {@code amount} 或主单总金额，也不会像整单入库那样累加 {@code edu_goods.stock_num}。</li>
     *   <li>若请求体缺失非空列或 JSON 格式非法，将抛出 {@code HttpMessageNotReadableException} 或数据库 {@code DataIntegrityViolationException}，由全局异常处理器拦截返回错误。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或运维级明细维护入口调用 {@code POST /stock/inItem} / {@code POST /edu/inItem}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/inItem} → {@code StockInItemServiceImpl#insertEduStockInItem} → {@code StockInItemMapper#insertEduStockInItem} → 写入表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：{@link AjaxResult}（影响行数 {@code > 0} 为成功，否则为失败）返回给调用方前端。</li>
     * </ul>
     *
     * @param stockInItem 待新增的入库单明细请求体（需包含 {@code inId}、{@code goodsId}、{@code quantity} 等字段）
     * @return {@link AjaxResult} 操作结果对象（{@code rows > 0} 时返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:inItem:add,edu:inItem:add')")
    @Log(title = "入库单明细", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockInItem stockInItem)
    {
        // 单表明细维护入口，不联动修改主单总金额及 edu_goods 库存数量
        return toAjax(stockInItemService.insertEduStockInItem(stockInItem));
    }

    /**
     * 修改入库单明细（单表更新）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收 JSON 请求体并绑定至 {@link StockInItem}（须包含主键 {@code itemId}）。</li>
     *   <li>调用 {@link IStockInItemService#updateEduStockInItem(StockInItem)} 刷新 {@code updateTime} 并按非空字段动态更新 {@code edu_stock_in_item}。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将更新受影响行数转为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:edit,edu:inItem:edit')")}；配合 {@code @Log(title = "入库单明细", businessType = BusinessType.UPDATE)} 记录更新日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code itemId} 为 {@code null} 或库中无匹配记录，更新影响行数为 {@code 0}，{@code toAjax(0)} 将返回 {@code AjaxResult.error()}。</li>
     *   <li>业务边界：仅更新明细单表记录，不自动回算 {@code edu_goods.stock_num} 库存差额。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或运维级明细维护入口调用 {@code PUT /stock/inItem} / {@code PUT /edu/inItem}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/inItem} → {@code StockInItemServiceImpl#updateEduStockInItem} → {@code StockInItemMapper#updateEduStockInItem} → 更新表 {@code edu_stock_in_item}。</li>
     *   <li>返回流向：{@link AjaxResult} 序列化后响应给调用方前端。</li>
     * </ul>
     *
     * @param stockInItem 待修改的入库单明细对象（必须携带有效 {@code itemId} 及需要修改的非空字段）
     * @return {@link AjaxResult} 操作结果对象（更新行数 {@code > 0} 返回成功，否则返回失败）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:inItem:edit,edu:inItem:edit')")
    @Log(title = "入库单明细", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockInItem stockInItem)
    {
        return toAjax(stockInItemService.updateEduStockInItem(stockInItem));
    }

    /**
     * 批量或单条物理删除入库单明细
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析逗号分隔的明细主键数组 {@code itemIds}。</li>
     *   <li>调用 {@link IStockInItemService#deleteEduStockInItemByItemIds(Long[])} 执行批量物理删除。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 将实际删除行数转换为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 {@code DELETE ... IN (...)} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:inItem:remove,edu:inItem:remove')")}；配合 {@code @Log(title = "入库单明细", businessType = BusinessType.DELETE)} 记录删除审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；路径段 {@code /{itemIds}} 不能为空。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>目标 ID 全部不存在时影响行数为 {@code 0}，{@code toAjax(0)} 返回错误提示；若路径含非数字 ID 则触发 400 类型转换异常。</li>
     *   <li>关键边界：底层为物理 {@code DELETE} 且不回退 {@code edu_goods.stock_num}，若需安全撤销已生效入库应优先走 {@code StockInController#cancel} 作废整张入库单。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或运维级明细清理入口调用 {@code DELETE /stock/inItem/{itemIds}} / {@code DELETE /edu/inItem/{itemIds}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code DELETE /stock/inItem/{itemIds}} → {@code StockInItemServiceImpl#deleteEduStockInItemByItemIds} → {@code StockInItemMapper#deleteEduStockInItemByItemIds} → 物理删除表 {@code edu_stock_in_item} 记录。</li>
     *   <li>返回流向：{@link AjaxResult} 返回至前端告知删除成功或失败。</li>
     * </ul>
     *
     * @param itemIds 待物理删除的入库单明细主键数组（多个 ID 以英文逗号分隔，如 {@code 1,2,3}）
     * @return {@link AjaxResult} 操作结果对象（实际删除行数 {@code > 0} 时返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:inItem:remove,edu:inItem:remove')")
    @Log(title = "入库单明细", businessType = BusinessType.DELETE)
	@DeleteMapping("/{itemIds}")
    public AjaxResult remove(@PathVariable Long[] itemIds)
    {
        return toAjax(stockInItemService.deleteEduStockInItemByItemIds(itemIds));
    }
}
