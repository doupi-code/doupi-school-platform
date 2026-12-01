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
import com.doupi.stock.domain.StockOutItem;
import com.doupi.stock.service.IStockOutItemService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 出库单明细管理控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>对外暴露校园物资出库单明细实体 {@link StockOutItem} 的独立 REST 接口，支持出库明细分页列表检索、Excel 导出、按主键查看详情、单条新增、单条修改及单条/批量物理删除。</li>
 *   <li>负责 HTTP 请求路由匹配、Spring Security 细粒度权限校验（{@code @PreAuthorize}）、操作审计日志采集（{@code @Log}）与统一分页/结果响应封装，底层数据操作委派给 {@link IStockOutItemService}。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping} 及各 HTTP 动词映射注解）：承担 REST 路由映射与请求参数绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} 配合 {@code @ss.hasAnyPermi}）：同时兼容新版 {@code stock:outItem:*} 与历史 {@code edu:outItem:*} 权限字符。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable(List)}、{@code success(Object)}、{@code toAjax(int)} 通用控制层基础设施。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：负责将 {@link StockOutItem} 集合导出为 Excel 下载流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）与 {@link BusinessType}：采集导出、新增、修改与删除审计日志。</li>
 *   <li>{@link IStockOutItemService}（业务实现 {@code StockOutItemServiceImpl}）：承接出库明细单表 CRUD 与审计时间自动填充。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务管理后台「出库明细」独立查询页面（前端主要调用 {@code /stock/outItem/list}），以及按需的明细详情查看、Excel 导出和运维级单表明细维护。</li>
 *   <li>需要特别注意：标准的整单出库库存扣减与作废回退由 {@code StockOutController} → {@code StockOutServiceImpl} 在事务中统一完成；本控制器仅直接维护 {@code edu_stock_out_item} 表，不会联动扣减或回退 {@code edu_goods.stock_num}。</li>
 *   <li>类级别同时映射 {@code /stock/outItem} 与 {@code /edu/outItem}，保障仓储模块拆分前后的历史路径平稳过渡。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台出库明细 API {@code doupi-web-admin-react/src/api/stock/outItem.ts#listOutItem}（供 {@code doupi-web-admin-react/src/pages/stock/outItem/index.tsx} 分页检索出库明细，调用 {@code GET /stock/outItem/list}）。</li>
 *       <li>兼容旧路径 {@code /edu/outItem/**} 或平台标准菜单授权发起的导出、详情与增删改请求（后端 Java 代码内部无直接引用本 Controller 的类）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockOutItemService}（实现类 {@code com.doupi.stock.service.impl.StockOutItemServiceImpl}）。</li>
 *       <li>进一步通过 {@code com.doupi.stock.mapper.StockOutItemMapper}（{@code StockOutItemMapper.xml}）操作 MySQL 表 {@code edu_stock_out_item}，并在查询时左联 {@code edu_goods} 补充物品名称、规格、单位和当前库存。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时映射新版 /stock/outItem 与历史 /edu/outItem 双路由前缀，保持旧前端及权限菜单兼容
@RequestMapping({"/stock/outItem", "/edu/outItem"})
public class StockOutItemController extends BaseController
{
    /** 出库单明细业务服务接口（运行时由 Spring 注入 {@code StockOutItemServiceImpl}） */
    @Autowired
    private IStockOutItemService stockOutItemService;

    /**
     * 分页查询出库单明细列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从 HTTP 请求中解析分页与排序参数并初始化 PageHelper 线程上下文。</li>
     *   <li>调用 {@link IStockOutItemService#selectEduStockOutItemList(StockOutItem)} 按出库单 ID、物品 ID 与数量精确条件检索 {@code edu_stock_out_item}，并左联 {@code edu_goods} 补充物品展示字段。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 封装分页总数与列表数据为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读分页查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:list,edu:outItem:list')")}。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；筛选条件绑定至 {@link StockOutItem}，所有过滤字段均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>权限不足时抛出 {@code AccessDeniedException} 由全局异常处理器统一拦截。</li>
     *   <li>所有条件均空时分页返回全部出库明细；无匹配数据时返回 {@code rows=[]}、{@code total=0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/outItem.ts#listOutItem}（页面 {@code pages/stock/outItem/index.tsx} 表格分页加载）及历史路径 {@code GET /edu/outItem/list}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/outItem/list}（或 {@code /edu/outItem/list}）→ {@code StockOutItemServiceImpl#selectEduStockOutItemList} → {@code StockOutItemMapper#selectEduStockOutItemList} → 联查表 {@code edu_stock_out_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端渲染出库明细列表。</li>
     * </ul>
     *
     * @param stockOutItem 出库单明细查询条件实体（支持按 {@code outId}、{@code goodsId}、{@code quantity} 过滤）
     * @return {@link TableDataInfo} 分页结果对象（含 {@code rows} 出库明细集合与 {@code total} 总记录数）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:outItem:list,edu:outItem:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockOutItem stockOutItem)
    {
        // 紧贴查询前开启分页上下文，确保 PageHelper 只作用于当前明细列表 SQL
        startPage();
        List<StockOutItem> list = stockOutItemService.selectEduStockOutItemList(stockOutItem);
        return getDataTable(list);
    }

    /**
     * 导出出库单明细列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link IStockOutItemService#selectEduStockOutItemList(StockOutItem)} 查询符合条件的全部出库明细记录（不分页）。</li>
     *   <li>通过 {@link ExcelUtil} 读取 {@link StockOutItem} 的 {@code @Excel} 注解配置并写出 Excel 流至 {@link HttpServletResponse}，工作表名为「出库单明细数据」。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读导出查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:export,edu:outItem:export')")}；配合 {@code @Log(title = "出库单明细", businessType = BusinessType.EXPORT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；导出流写出异常由全局处理器捕获。</li>
     *   <li>当明细列表为空时，会正常输出仅含列头的空 Excel 表格，不抛出空指针异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或兼容管理端导出入口调用 {@code POST /stock/outItem/export} / {@code POST /edu/outItem/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/outItem/export} → {@code StockOutItemServiceImpl#selectEduStockOutItemList} → {@code StockOutItemMapper#selectEduStockOutItemList} → 联查表 {@code edu_stock_out_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：方法返回 {@code void}，Excel 二进制数据直接写入 {@link HttpServletResponse} 下发下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于输出 Excel 文件流与下载响应头
     * @param stockOutItem 出库单明细导出筛选条件实体
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:outItem:export,edu:outItem:export')")
    @Log(title = "出库单明细", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockOutItem stockOutItem)
    {
        // 导出全量明细时不调用 startPage()，避免结果被截断为当前分页大小
        List<StockOutItem> list = stockOutItemService.selectEduStockOutItemList(stockOutItem);
        ExcelUtil<StockOutItem> util = new ExcelUtil<StockOutItem>(StockOutItem.class);
        util.exportExcel(response, list, "出库单明细数据");
    }

    /**
     * 根据明细主键获取出库单明细详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析出库单明细主键 {@code itemId}。</li>
     *   <li>调用 {@link IStockOutItemService#selectEduStockOutItemByItemId(Long)} 查询明细与关联物品信息，并通过 {@link BaseController#success(Object)} 包装返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（单条只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:query,edu:outItem:query')")}。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code itemId} 由 {@code @PathVariable("itemId")} 绑定。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；非数字路径参数将触发 400 类型转换异常。</li>
     *   <li>指定 {@code itemId} 不存在时，Service 返回 {@code null}，控制器返回 {@code AjaxResult.success(null)}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或明细详情入口调用 {@code GET /stock/outItem/{itemId}} / {@code GET /edu/outItem/{itemId}}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/outItem/{itemId}} → {@code StockOutItemServiceImpl#selectEduStockOutItemByItemId} → {@code StockOutItemMapper#selectEduStockOutItemByItemId} → 联查表 {@code edu_stock_out_item} 与 {@code edu_goods}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为 {@link StockOutItem} 对象或 {@code null}）返回调用方。</li>
     * </ul>
     *
     * @param itemId 出库单明细主键 ID（对应 {@code edu_stock_out_item.item_id}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 字段携带 {@link StockOutItem} 详情数据
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:outItem:query,edu:outItem:query')")
    @GetMapping(value = "/{itemId}")
    public AjaxResult getInfo(@PathVariable("itemId") Long itemId)
    {
        return success(stockOutItemService.selectEduStockOutItemByItemId(itemId));
    }

    /**
     * 新增出库单明细（单表写入）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>反序列化 JSON 请求体为 {@link StockOutItem} 实体。</li>
     *   <li>调用 {@link IStockOutItemService#insertEduStockOutItem(StockOutItem)} 自动写入 {@code createTime} 并持久化至 {@code edu_stock_out_item} 表（回填自增 {@code itemId}）。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将受影响行数转换为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code INSERT} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:add,edu:outItem:add')")}；配合 {@code @Log(title = "出库单明细", businessType = BusinessType.INSERT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；需保证 {@code outId}、{@code goodsId}、{@code quantity} 满足数据库约束。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>业务边界：本方法仅写入明细行，不会校验或扣减 {@code edu_goods} 库存，常规业务出库应统一调用 {@code StockOutController#add}。</li>
     *   <li>缺失必填列或数据类型不匹配时抛出数据库或反序列化异常，交由全局异常处理器响应。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或运维级明细维护入口调用 {@code POST /stock/outItem} / {@code POST /edu/outItem}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/outItem} → {@code StockOutItemServiceImpl#insertEduStockOutItem} → {@code StockOutItemMapper#insertEduStockOutItem} → 写入表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端表示新增是否成功。</li>
     * </ul>
     *
     * @param stockOutItem 待新增的出库单明细对象（需携带 {@code outId}、{@code goodsId}、{@code quantity} 等字段）
     * @return {@link AjaxResult} 操作结果对象（插入行数 {@code > 0} 返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:outItem:add,edu:outItem:add')")
    @Log(title = "出库单明细", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockOutItem stockOutItem)
    {
        // 单表明细新增入口，不触发 edu_goods 库存校验与扣减
        return toAjax(stockOutItemService.insertEduStockOutItem(stockOutItem));
    }

    /**
     * 修改出库单明细（单表更新）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收 JSON 请求体并绑定为 {@link StockOutItem} 对象（须携带主键 {@code itemId}）。</li>
     *   <li>调用 {@link IStockOutItemService#updateEduStockOutItem(StockOutItem)} 刷新 {@code updateTime} 并按非空字段更新 {@code edu_stock_out_item}。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 封装更新结果为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:edit,edu:outItem:edit')")}；配合 {@code @Log(title = "出库单明细", businessType = BusinessType.UPDATE)} 记录更新日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>业务边界：仅更新明细行本身字段，不会联动回补或重扣 {@code edu_goods} 库存差额。</li>
     *   <li>当 {@code itemId} 为 {@code null} 或记录不存在时影响行数为 {@code 0}，{@code toAjax(0)} 返回错误响应。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或运维级明细维护入口调用 {@code PUT /stock/outItem} / {@code PUT /edu/outItem}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/outItem} → {@code StockOutItemServiceImpl#updateEduStockOutItem} → {@code StockOutItemMapper#updateEduStockOutItem} → 更新表 {@code edu_stock_out_item}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回至调用方。</li>
     * </ul>
     *
     * @param stockOutItem 待修改的出库单明细实体（必须指定有效 {@code itemId} 及待变更非空字段）
     * @return {@link AjaxResult} 操作结果对象（更新行数 {@code > 0} 返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:outItem:edit,edu:outItem:edit')")
    @Log(title = "出库单明细", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockOutItem stockOutItem)
    {
        return toAjax(stockOutItemService.updateEduStockOutItem(stockOutItem));
    }

    /**
     * 批量或单条物理删除出库单明细
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析出库单明细主键数组 {@code itemIds}。</li>
     *   <li>调用 {@link IStockOutItemService#deleteEduStockOutItemByItemIds(Long[])} 执行批量物理删除。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将实际删除行数转为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 {@code DELETE ... IN (...)} SQL）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:outItem:remove,edu:outItem:remove')")}；配合 {@code @Log(title = "出库单明细", businessType = BusinessType.DELETE)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；路径段 {@code /{itemIds}} 不能为空。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>所有目标 ID 均不存在时影响行数为 {@code 0}，{@code toAjax(0)} 返回失败响应；传入非数字 ID 将触发 400 参数转换异常。</li>
     *   <li>关键边界：底层执行物理 {@code DELETE} 且不联动回退 {@code edu_goods.stock_num} 库存；如需规范退库，应调用 {@code StockOutController#cancel} 作废整张出库单。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：外部 HTTP 客户端或运维级明细清理入口调用 {@code DELETE /stock/outItem/{itemIds}} / {@code DELETE /edu/outItem/{itemIds}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code DELETE /stock/outItem/{itemIds}} → {@code StockOutItemServiceImpl#deleteEduStockOutItemByItemIds} → {@code StockOutItemMapper#deleteEduStockOutItemByItemIds} → 物理删除表 {@code edu_stock_out_item} 记录。</li>
     *   <li>返回流向：{@link AjaxResult} 序列化后返回前端告知删除结果。</li>
     * </ul>
     *
     * @param itemIds 待物理删除的出库单明细主键 ID 数组（多个 ID 以英文逗号分隔）
     * @return {@link AjaxResult} 操作结果对象（实际删除行数 {@code > 0} 时返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:outItem:remove,edu:outItem:remove')")
    @Log(title = "出库单明细", businessType = BusinessType.DELETE)
	@DeleteMapping("/{itemIds}")
    public AjaxResult remove(@PathVariable Long[] itemIds)
    {
        return toAjax(stockOutItemService.deleteEduStockOutItemByItemIds(itemIds));
    }
}
