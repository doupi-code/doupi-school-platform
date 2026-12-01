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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.stock.domain.StockCheck;
import com.doupi.stock.domain.StockCheckItem;
import com.doupi.stock.service.IStockCheckService;

/**
 * 库存盘点管理控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>对外暴露校园物资库存盘点单的全生命周期 REST API，覆盖分页检索、Excel 导出、详情查看（含明细）、盘点账面库存预载、新增盘点单、修改盘点单、审核生效（强制校准实际库存）、作废及批量逻辑删除。</li>
 *   <li>作为表现层入口，统一承接 HTTP 参数绑定、Spring Security 接口级鉴权（{@code @PreAuthorize}）、操作审计日志采集（{@code @Log}）与统一响应封装（{@link TableDataInfo} / {@link AjaxResult}），核心业务校验与事务控制均下沉至 {@link IStockCheckService}。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping} 及各 HTTP 方法映射注解）：负责请求路由与 JSON/表单参数反序列化。</li>
 *   <li>Spring Security（{@code @PreAuthorize} 配合自定义权限服务 {@code @ss.hasAnyPermi}）：实现细粒度菜单按钮权限控制，同时兼容新旧 {@code stock:check:*} 与 {@code edu:check:*} 双权限标识。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable()}、{@code success()}、{@code toAjax()}、{@code getUsername()} 等通用 Web 能力。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：负责将盘点主表列表导出为 Excel 响应流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）：记录写操作与导出操作的业务审计日志。</li>
 *   <li>{@link IStockCheckService}（业务实现 {@code StockCheckServiceImpl}）：承接库存盘点业务逻辑与数据库事务。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政与后勤仓库管理人员进行周期性全量盘点（{@code checkType=1}）或按物资分类盘点（{@code checkType=2}），核对账面库存与实盘数量并经审核后校准实物库存。</li>
 *   <li>类级别同时映射 {@code /stock/check}（新库存模块标准路径）与 {@code /edu/check}（历史教务库存模块兼容路径），确保前后端平滑迁移过程中旧入口不中断。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台库存盘点模块（{@code doupi-web-admin-react/src/api/stock/check.ts} 及页面 {@code doupi-web-admin-react/src/pages/stock/check/index.tsx}），以及兼容历史路由 {@code /edu/check/**} 的外部或管理端 HTTP 请求（后端 Java 代码内部无直接引用）。</li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockCheckService}（实现类 {@code com.doupi.stock.service.impl.StockCheckServiceImpl}）</li>
 *       <li>进一步通过 {@code StockCheckMapper}、{@code StockCheckItemMapper}、{@code StockGoodsMapper} 及 {@code IStockSeqService}（依赖 Redis 序列号缓存 {@code seq:edu:PD:yyyyMMdd}）交互数据表 {@code edu_stock_check}、{@code edu_stock_check_item}、{@code edu_goods}。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时注册 /stock/check 与历史 /edu/check 双路径前缀，兼容从教务模块拆分独立库存模块前的旧请求地址
@RequestMapping({"/stock/check", "/edu/check"})
public class StockCheckController extends BaseController
{
    /**
     * 库存盘点业务服务接口（运行时由 Spring 注入 {@code StockCheckServiceImpl} 实例）
     */
    @Autowired
    private IStockCheckService stockCheckService;

    /**
     * 查询库存盘点列表（分页）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}、{@code pageSize}、排序字段并开启 PageHelper 线程级分页拦截。</li>
     *   <li>调用 {@link IStockCheckService#selectEduStockCheckList(StockCheck)} 按单号、盘点类型、分类、经办人、状态及起止时间范围查询未删除（{@code del_flag = '0'}）的盘点单列表，按 {@code check_id desc} 倒序排列。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 将查询结果与总记录数包装为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询，Controller 与 Service 均无 {@code @Transactional}）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:list,edu:check:list')")}，需具备新版或旧版盘点列表查看权限之一。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，通过 Spring MVC 查询参数自动绑定至 {@link StockCheck}，所有过滤字段均可选；日期范围通过 {@code BaseEntity.params[beginTime/endTime]} 传递。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时由 Spring Security 抛出 {@code AccessDeniedException}，由 {@code GlobalExceptionHandler} 统一转换为无权限响应。</li>
     *   <li>所有查询条件为空时返回全部未删除盘点单的分页结果；未传分页参数时按 PageHelper 默认配置处理；无匹配数据时返回 {@code rows=[]}、{@code total=0} 的成功分页对象。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#listCheck}（页面 {@code pages/stock/check/index.tsx} 表格加载与筛选）及兼容旧路径 {@code GET /edu/check/list}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/check/list}（或 {@code /edu/check/list}）→ {@code StockCheckServiceImpl.selectEduStockCheckList} → {@code StockCheckMapper.selectEduStockCheckList} → 查询表 {@code edu_stock_check}。</li>
     *   <li>返回流向：返回的 {@link TableDataInfo} 经 Jackson 序列化为 JSON 响应体，供管理后台盘点管理表格渲染分页列表与总条数。</li>
     * </ul>
     *
     * @param stockCheck 盘点单查询条件对象（支持 {@code checkNo} 模糊、{@code checkType}、{@code category}、{@code operator} 模糊、{@code status} 及 {@code params.beginTime/endTime} 筛选，可为空字段）
     * @return {@link TableDataInfo} 分页响应对象，包含 {@code code}（200）、{@code msg}、{@code rows}（当前页 {@link StockCheck} 集合）、{@code total}（总记录数）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:list,edu:check:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockCheck stockCheck)
    {
        // 必须紧贴在第一个待分页的 MyBatis 查询语句前调用，避免 PageHelper ThreadLocal 分页上下文被其它查询误消费
        startPage();
        List<StockCheck> list = stockCheckService.selectEduStockCheckList(stockCheck);
        return getDataTable(list);
    }

    /**
     * 导出库存盘点列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>不开启分页，直接调用 {@link IStockCheckService#selectEduStockCheckList(StockCheck)} 查询满足条件的全部未删除盘点单主表记录。</li>
     *   <li>实例化 {@link ExcelUtil} 并解析 {@link StockCheck} 上的 {@code @Excel} 注解（含字典转换表达式与日期格式）。</li>
     *   <li>调用 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} 生成工作簿并直接写入 HTTP 响应输出流。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询与流式导出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:export,edu:check:export')")}，校验新版或旧版导出权限；同时通过 {@code @Log(title = "库存盘点", businessType = BusinessType.EXPORT)} 记录导出审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，过滤条件通过表单/查询参数绑定至 {@link StockCheck}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；响应流写出异常或 POI 构建失败时由 {@link ExcelUtil} 内部处理或抛出运行时异常交由 {@code GlobalExceptionHandler} 兜底。</li>
     *   <li>查询结果为空集合时仍会输出仅含表头的合法 Excel 文件；注意本接口为全量导出，高数据量场景下前端应通过时间范围等过滤条件收敛结果集。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：支持管理后台导出请求 {@code POST /stock/check/export}（或兼容旧路径 {@code POST /edu/check/export}）。</li>
     *   <li>内部依赖：{@link ExcelUtil}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code POST /stock/check/export}（或 {@code /edu/check/export}）→ {@code StockCheckServiceImpl.selectEduStockCheckList} → {@code StockCheckMapper.selectEduStockCheckList} → 查询表 {@code edu_stock_check}。</li>
     *   <li>返回流向：无方法返回值（{@code void}），Excel 二进制文件流直接通过 {@link HttpServletResponse} 写回浏览器触发文件下载。</li>
     * </ul>
     *
     * @param response   Servlet HTTP 响应对象，用于设置下载响应头并输出 Excel 二进制流
     * @param stockCheck 盘点单导出筛选条件对象，语义与列表查询一致，所有字段均可选
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:export,edu:check:export')")
    @Log(title = "库存盘点", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockCheck stockCheck)
    {
        // 导出场景故意不调用 startPage()，以确保按筛选条件导出完整数据集而非仅当前页
        List<StockCheck> list = stockCheckService.selectEduStockCheckList(stockCheck);
        ExcelUtil<StockCheck> util = new ExcelUtil<StockCheck>(StockCheck.class);
        util.exportExcel(response, list, "库存盘点数据");
    }

    /**
     * 获取库存盘点单详细信息（含关联盘点明细列表）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量提取盘点单主键 {@code checkId}。</li>
     *   <li>调用 {@link IStockCheckService#selectEduStockCheckByCheckId(Long)} 查询盘点主表记录；若主表存在，再关联查询该盘点单下的全部明细行（并关联物品档案补齐名称、规格、单位、分类）装配到 {@code StockCheck.itemList}。</li>
     *   <li>通过 {@link BaseController#success(Object)} 包装为统一响应 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:query,edu:check:query')")}，校验盘点详情查看权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，依赖 Spring MVC {@code @PathVariable} 将路径段转换为 {@link Long}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当路径变量 {@code checkId} 无法解析为 {@link Long} 时，Spring MVC 抛出 {@code MethodArgumentTypeMismatchException}，由 {@code GlobalExceptionHandler} 拦截返回错误提示。</li>
     *   <li>当 {@code checkId} 对应记录不存在时，Service 返回 {@code null}，本接口返回 {@code code=200, data=null} 的 {@link AjaxResult}，由前端详情弹窗判空处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#getCheck}（页面 {@code pages/stock/check/index.tsx} 查看盘点详情弹窗）及兼容旧路径 {@code GET /edu/check/{checkId}}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/check/{checkId}} → {@code StockCheckServiceImpl.selectEduStockCheckByCheckId} → {@code StockCheckMapper.selectEduStockCheckByCheckId}（查表 {@code edu_stock_check}）+ {@code StockCheckItemMapper.selectItemsByCheckId}（联查表 {@code edu_stock_check_item} 与 {@code edu_goods}）。</li>
     *   <li>返回流向：{@link AjaxResult} 序列化为 JSON 返回前端，用于在盘点单详情页/抽屉中渲染主表信息及各物品的账面数、实盘数、盈亏差异。</li>
     * </ul>
     *
     * @param checkId 盘点单主键 ID（路径参数，非空正整数）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为包含 {@code itemList} 明细集合的 {@link StockCheck} 对象（记录不存在时 {@code data} 为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:query,edu:check:query')")
    @GetMapping(value = "/{checkId}")
    public AjaxResult getInfo(@PathVariable("checkId") Long checkId)
    {
        return success(stockCheckService.selectEduStockCheckByCheckId(checkId));
    }

    /**
     * 获取新建盘点单时的预载明细列表（自动快照当前账面库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收盘点类型 {@code checkType}（必填）与可选的物品分类 {@code category}。</li>
     *   <li>调用 {@link IStockCheckService#prepareCheckItems(String, String)}：当 {@code checkType="2"}（按分类盘点）且 {@code category} 非空时按分类过滤，否则查询全量未删除物品档案；将每个物品组装为初始 {@link StockCheckItem}，令账面数 {@code bookNum} 与默认实盘数 {@code realNum} 均等于当前 {@code stockNum}（null 兜底为 0），初始盈亏差 {@code diffNum} 置 0。</li>
     *   <li>调用 {@link BaseController#success(Object)} 返回预载明细列表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读快照查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")}，与新增盘点单保持同一权限粒度。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code @RequestParam("checkType")} 强制必填，{@code category} 显式标注 {@code required = false}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>缺少必填参数 {@code checkType} 时，Spring MVC 抛出 {@code MissingServletRequestParameterException}，由 {@code GlobalExceptionHandler} 统一处理。</li>
     *   <li>当 {@code checkType="1"}（全量盘点）时即使传入 {@code category} 也会被下游忽略；当 {@code checkType="2"} 但未传 {@code category} 时退化为拉取全量物品；库中无匹配物品时返回空列表 {@code []}。</li>
     *   <li>并发说明：本接口仅返回此刻账面库存快照供录入参考，不加锁，提交审核时仍以审核事务内的最终实盘数覆盖库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：HTTP 请求 {@code GET /stock/check/prepare-items} 或兼容旧路径 {@code GET /edu/check/prepare-items}（用于新建盘点单时拉取待盘点物资清单）。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/check/prepare-items} → {@code StockCheckServiceImpl.prepareCheckItems} → {@code StockGoodsMapper.selectEduGoodsList} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为 {@code List<StockCheckItem>}）返回调用方，用于初始化盘点录入表单中的明细行。</li>
     * </ul>
     *
     * @param checkType 盘点类型（必填，字典值：{@code "1"}=全量盘点，{@code "2"}=按分类盘点）
     * @param category  物品分类编码（选填，仅在 {@code checkType="2"} 时生效，如 {@code "1"}=教师办公用品、{@code "2"}=学生教材、{@code "3"}=文印耗材）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为预填充了账面库存的 {@code List<StockCheckItem>}
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")
    @GetMapping("/prepare-items")
    public AjaxResult prepareItems(@RequestParam("checkType") String checkType,
                                   @RequestParam(value = "category", required = false) String category)
    {
        List<StockCheckItem> items = stockCheckService.prepareCheckItems(checkType, category);
        return success(items);
    }

    /**
     * 新增库存盘点单（含盘点明细）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收盘点主表与 {@code itemList} 明细列表。</li>
     *   <li>经办人兜底：若请求体未指定 {@code operator} 或仅包含空白字符，自动填充当前登录账号用户名（{@link BaseController#getUsername()}），避免主表经办人字段落空。</li>
     *   <li>委派 {@link IStockCheckService#insertEduStockCheck(StockCheck)} 在事务内完成：校验明细非空、逐行重算差异 {@code diffNum = realNum - bookNum}、生成 {@code PD+yyyyMMdd+3位流水号} 单号、强制初始化状态为 {@code "1"}（待审核）与 {@code delFlag="0"}、写入盘点主表并批量写入明细表。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将主表影响行数转换为成功/失败响应。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本层无 {@code @Transactional}，但下游 {@code StockCheckServiceImpl.insertEduStockCheck} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保证盘点主表与批量明细原子落库。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")}；配合 {@code @Log(title = "库存盘点", businessType = BusinessType.INSERT)} 记录新增操作日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，业务必填校验（如明细列表非空）由 Service 层执行。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code stockCheck.itemList} 为 {@code null} 或空集合时，下游抛出 {@code ServiceException("盘点明细列表不能为空！")}，由 {@code GlobalExceptionHandler} 返回业务失败提示且事务回滚。</li>
     *   <li>当请求体 JSON 格式非法或缺失时抛出 {@code HttpMessageNotReadableException}，由全局异常处理器捕获。</li>
     *   <li>明细中 {@code bookNum} 或 {@code realNum} 为 {@code null} 时下游自动按 {@code 0L} 参与差异计算；{@code checkTime} 为空时默认取服务器当前时间。</li>
     *   <li>注意：新增盘点单仅生成待审核单据，此时不会改动 {@code edu_goods.stock_num}，实际库存调整在 {@link #audit(Long)} 时生效。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#addCheck}（页面 {@code pages/stock/check/index.tsx} 新建盘点单提交）及兼容旧路径 {@code POST /edu/check}。</li>
     *   <li>内部依赖：{@link BaseController#getUsername()}、{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code POST /stock/check} → {@code StockCheckServiceImpl.insertEduStockCheck} → {@code StockSeqServiceImpl.generateNo("PD")}（读写 Redis 键 {@code seq:edu:PD:yyyyMMdd}）+ {@code StockCheckMapper.insertEduStockCheck}（写入表 {@code edu_stock_check}）+ {@code StockCheckItemMapper.batchInsertCheckItems}（批量写入表 {@code edu_stock_check_item}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端关闭新建弹窗并刷新盘点列表。</li>
     * </ul>
     *
     * @param stockCheck 盘点单新增请求体（必须包含非空 {@code itemList}，支持 {@code checkType}、{@code category}、{@code checkTime}、{@code operator}、{@code remark} 等字段）
     * @return {@link AjaxResult} 统一响应对象，主表插入行数 &gt; 0 时返回成功（{@code code=200}），否则返回失败（{@code code=500}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")
    @Log(title = "库存盘点", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockCheck stockCheck)
    {
        // 前端未手填或传入纯空白经办人时，自动以当前登录用户名兜底，确保盘点责任人可追溯
        if (stockCheck.getOperator() == null || stockCheck.getOperator().trim().isEmpty())
        {
            stockCheck.setOperator(getUsername());
        }
        return toAjax(stockCheckService.insertEduStockCheck(stockCheck));
    }

    /**
     * 修改库存盘点单主表信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收待修改的 {@link StockCheck} 实体（需携带主键 {@code checkId}）。</li>
     *   <li>调用 {@link IStockCheckService#updateEduStockCheck(StockCheck)} 刷新 {@code updateTime} 并按非空字段动态更新盘点主表。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将受影响行数封装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式事务注解（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:edit,edu:check:edit')")}；配合 {@code @Log(title = "库存盘点", businessType = BusinessType.UPDATE)} 记录更新审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，需由调用方保证 {@code checkId} 合法有效。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code checkId} 不存在或为 {@code null} 时，SQL 影响行数为 0，{@code toAjax(0)} 返回失败响应（{@code code=500}）。</li>
     *   <li>本接口仅更新主表 {@code edu_stock_check} 的非空字段，不修改 {@code edu_stock_check_item} 明细表，也不触发库存重算。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#updateCheck} 及兼容旧路径 {@code PUT /edu/check}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/check} → {@code StockCheckServiceImpl.updateEduStockCheck} → {@code StockCheckMapper.updateEduStockCheck} → 更新表 {@code edu_stock_check}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，指示编辑操作是否成功。</li>
     * </ul>
     *
     * @param stockCheck 待更新的盘点单对象（必须包含有效 {@code checkId} 及需要修改的字段）
     * @return {@link AjaxResult} 统一响应对象，更新行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:edit,edu:check:edit')")
    @Log(title = "库存盘点", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockCheck stockCheck)
    {
        return toAjax(stockCheckService.updateEduStockCheck(stockCheck));
    }

    /**
     * 审核库存盘点单（审核通过后按实盘数量强制校准实际库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>提取路径变量 {@code checkId} 并调用 {@link IStockCheckService#auditEduStockCheck(Long)}。</li>
     *   <li>下游在事务中校验盘点单存在且当前状态必须为 {@code "1"}（待审核）。</li>
     *   <li>下游拉取该盘点单全部明细，逐项将对应物品在 {@code edu_goods} 中的 {@code stock_num} 强制更新为实盘数 {@code realNum}（为 {@code null} 时按 0 处理）。</li>
     *   <li>下游将盘点单状态更新为 {@code "2"}（已审核）并记录 {@code updateTime}，最后通过 {@link BaseController#toAjax(int)} 返回审核结果。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本层无 {@code @Transactional}，由下游 {@code StockCheckServiceImpl.auditEduStockCheck} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保证所有物品库存覆盖与盘点单状态流转在同一事务内原子生效。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:audit,edu:check:audit')")}，与普通编辑权限分离，实现制单与审核职责隔离；配合 {@code @Log(title = "审核库存盘点", businessType = BusinessType.UPDATE)} 记录审核审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由下游执行单据存在性与状态机前置校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>单据不存在时下游抛出 {@code ServiceException("盘点单不存在！")}；状态非 {@code "1"}（已审核或已作废）时抛出 {@code ServiceException("只有待审核状态的盘点单才可以审核！")}，均触发事务回滚并由 {@code GlobalExceptionHandler} 返回错误消息。</li>
     *   <li>若审核过程中某条物品库存更新异常，整个事务自动回滚，防止部分物品被改写而单据未置为已审核。</li>
     *   <li>注意：审核属于不可逆库存校准操作，审核后单据不可再次审核或作废。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#auditCheck}（页面 {@code pages/stock/check/index.tsx} 审核按钮触发）及兼容旧路径 {@code PUT /edu/check/audit/{checkId}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/check/audit/{checkId}} → {@code StockCheckServiceImpl.auditEduStockCheck} → {@code StockCheckMapper.selectEduStockCheckByCheckId}（查 {@code edu_stock_check}）+ {@code StockCheckItemMapper.selectItemsByCheckId}（联查 {@code edu_stock_check_item}、{@code edu_goods}）+ {@code StockGoodsMapper.updateStockNum}（更新 {@code edu_goods.stock_num}）+ {@code StockCheckMapper.updateEduStockCheck}（更新 {@code edu_stock_check.status='2'}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，审核成功后前端提示并刷新盘点列表状态与最新库存展示。</li>
     * </ul>
     *
     * @param checkId 待审核的盘点单主键 ID（路径参数）
     * @return {@link AjaxResult} 统一响应对象，状态更新成功返回 {@code code=200}，异常时由全局异常处理器返回业务错误信息
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:audit,edu:check:audit')")
    @Log(title = "审核库存盘点", businessType = BusinessType.UPDATE)
    @PutMapping("/audit/{checkId}")
    public AjaxResult audit(@PathVariable Long checkId)
    {
        return toAjax(stockCheckService.auditEduStockCheck(checkId));
    }

    /**
     * 作废库存盘点单
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收路径变量 {@code checkId} 并调用 {@link IStockCheckService#cancelEduStockCheck(Long)}。</li>
     *   <li>下游校验盘点单存在且处于 {@code "1"}（待审核）状态，将其状态更新为 {@code "3"}（已作废）并记录 {@code updateTime}。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回执行结果。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本层无 {@code @Transactional}，由下游 {@code StockCheckServiceImpl.cancelEduStockCheck} 标注 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:cancel,edu:check:cancel')")}；配合 {@code @Log(title = "作废库存盘点", businessType = BusinessType.UPDATE)} 记录作废审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，状态机合法性由 Service 层校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>盘点单不存在时抛出 {@code ServiceException("盘点单不存在！")}；已审核（{@code status="2"}）或已作废（{@code status="3"}）的盘点单禁止作废，抛出 {@code ServiceException("只有待审核状态的盘点单才可以作废！")}，由 {@code GlobalExceptionHandler} 返回错误提示。</li>
     *   <li>因待审核盘点单尚未改动过实际库存，作废操作不会回退或修改 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#cancelCheck}（页面 {@code pages/stock/check/index.tsx} 作废按钮触发）及兼容旧路径 {@code PUT /edu/check/cancel/{checkId}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/check/cancel/{checkId}} → {@code StockCheckServiceImpl.cancelEduStockCheck} → {@code StockCheckMapper.selectEduStockCheckByCheckId} + {@code StockCheckMapper.updateEduStockCheck} → 操作表 {@code edu_stock_check}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，作废成功后前端刷新盘点单列表并将单据标记为已作废。</li>
     * </ul>
     *
     * @param checkId 待作废的盘点单主键 ID（路径参数）
     * @return {@link AjaxResult} 统一响应对象，作废成功返回 {@code code=200}
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:cancel,edu:check:cancel')")
    @Log(title = "作废库存盘点", businessType = BusinessType.UPDATE)
    @PutMapping("/cancel/{checkId}")
    public AjaxResult cancel(@PathVariable Long checkId)
    {
        return toAjax(stockCheckService.cancelEduStockCheck(checkId));
    }

    /**
     * 批量逻辑删除库存盘点单
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径参数解析逗号分隔的盘点单主键数组 {@code checkIds}（单个或批量）。</li>
     *   <li>调用 {@link IStockCheckService#deleteEduStockCheckByCheckIds(Long[])} 执行批量逻辑删除（将 {@code del_flag} 置为 {@code '2'}，保留历史单据与明细供审计追溯）。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回删除结果。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式事务注解（单条批量 {@code UPDATE ... WHERE check_id IN (...)} 语句本身具备原子性）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:check:remove,edu:check:remove')")}；配合 {@code @Log(title = "库存盘点", businessType = BusinessType.DELETE)} 记录删除审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，依赖 Spring MVC 将路径中的逗号分隔串转换为 {@code Long[]}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>路径中包含非数字 ID 时抛出 {@code MethodArgumentTypeMismatchException}，由 {@code GlobalExceptionHandler} 统一拦截。</li>
     *   <li>当传入 ID 均不存在时，SQL 影响行数为 0，{@code toAjax(0)} 返回失败响应；注意本逻辑删除仅隐藏盘点主表记录，不会回退已审核单据曾经调整过的物品库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/check.ts#delCheck}（页面 {@code pages/stock/check/index.tsx} 删除操作）及兼容旧路径 {@code DELETE /edu/check/{checkIds}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code DELETE /stock/check/{checkIds}} → {@code StockCheckServiceImpl.deleteEduStockCheckByCheckIds} → {@code StockCheckMapper.deleteEduStockCheckByCheckIds} → 逻辑删除表 {@code edu_stock_check}（更新 {@code del_flag = '2'}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端提示并重新拉取盘点列表。</li>
     * </ul>
     *
     * @param checkIds 需要删除的盘点单主键 ID 数组（支持单个如 {@code 10} 或逗号分隔批量如 {@code 10,11}）
     * @return {@link AjaxResult} 统一响应对象，受影响行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:check:remove,edu:check:remove')")
    @Log(title = "库存盘点", businessType = BusinessType.DELETE)
    @DeleteMapping("/{checkIds}")
    public AjaxResult remove(@PathVariable Long[] checkIds)
    {
        return toAjax(stockCheckService.deleteEduStockCheckByCheckIds(checkIds));
    }
}
