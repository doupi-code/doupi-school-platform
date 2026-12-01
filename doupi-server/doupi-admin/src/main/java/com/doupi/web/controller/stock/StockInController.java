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
import com.doupi.stock.domain.StockIn;
import com.doupi.stock.service.IStockInService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 入库单管理控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>对外暴露校园物资入库单的全生命周期 REST 接口，包括分页查询、Excel 导出、详情查看（含入库明细与总金额汇总）、新增入库单（事务联动累加物品库存）、修改主表信息、作废入库单（行锁并发控制并回退扣减库存）及批量逻辑删除（先自动回退未作废单据库存再标记删除）。</li>
 *   <li>承接 HTTP 请求路由、Spring Security 细粒度权限控制（{@code @PreAuthorize}）、操作审计日志采集（{@code @Log}）与统一分页/结果封装，所有强一致性库存变更事务下沉至 {@link IStockInService}。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping} 及各 HTTP 方法映射注解）：负责接口映射与参数绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} 配合 {@code @ss.hasAnyPermi}）：同时兼容 {@code stock:in:*} 与历史 {@code edu:in:*} 双套权限标识。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable()}、{@code success()}、{@code toAjax()} 通用控制层能力。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：负责将 {@link StockIn} 列表导出为 Excel 响应流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）：记录入库单新增、修改、作废、删除与导出审计日志。</li>
 *   <li>{@link IStockInService}（业务实现 {@code StockInServiceImpl}）：承接入库业务规则、单号生成、库存加减与行锁事务控制。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政/后勤仓管人员登记采购入库、调拨入库、捐赠/其他入库及盘盈入库业务，并支持异常录入后的安全作废与删除回退，保障账实一致。</li>
 *   <li>类级别同时映射 {@code /stock/in}（新库存模块标准路径）与 {@code /edu/in}（历史教务模块兼容路径），保障旧调用方无缝兼容。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台入库单 API 封装 {@code doupi-web-admin-react/src/api/stock/in.ts}（供 {@code doupi-web-admin-react/src/pages/stock/in/index.tsx} 调用）及兼容旧路径 {@code /edu/in/**} 的历史请求（后端 Java 代码内部无直接引用）。</li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockInService}（实现类 {@code com.doupi.stock.service.impl.StockInServiceImpl}）</li>
 *       <li>进一步通过 {@code StockInMapper}、{@code StockInItemMapper}、{@code StockGoodsMapper} 及 {@code IStockSeqService}（依赖 Redis 序列号缓存 {@code seq:edu:RK:yyyyMMdd}）交互数据表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_goods}，并在列表/详情查询中左连接 {@code edu_supplier} 与 {@code sys_user}。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时注册新版 /stock/in 与历史 /edu/in 双路由前缀，确保库存模块独立后兼容原有前端或菜单调用
@RequestMapping({"/stock/in", "/edu/in"})
public class StockInController extends BaseController
{
    /**
     * 入库单业务服务接口（运行时由 Spring 注入 {@code StockInServiceImpl}）
     */
    @Autowired
    private IStockInService stockInService;

    /**
     * 查询入库单列表（分页）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从请求参数初始化 PageHelper 线程级分页上下文。</li>
     *   <li>调用 {@link IStockInService#selectEduStockInList(StockIn)} 联查 {@code edu_stock_in}、{@code edu_supplier} 与 {@code sys_user}，过滤 {@code del_flag = '0'}，支持按入库单号模糊、入库类型、供应商、经办人模糊、状态及入库起止日期检索，按 {@code in_id desc} 倒序排列。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 封装分页响应 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读分页查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:list,edu:in:list')")}，校验新版或旧版入库单列表查看权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，筛选条件绑定至 {@link StockIn}，日期范围通过 {@code params.beginTime/endTime} 传入，均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}，由 {@code GlobalExceptionHandler} 统一拦截返回。</li>
     *   <li>无筛选条件时分页返回全部未删除入库单；无匹配结果时返回 {@code rows=[]}、{@code total=0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/in.ts#listIn}（页面 {@code pages/stock/in/index.tsx} 表格分页加载与搜索）及兼容旧路径 {@code GET /edu/in/list}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/in/list}（或 {@code /edu/in/list}）→ {@code StockInServiceImpl.selectEduStockInList} → {@code StockInMapper.selectEduStockInList} → 联查表 {@code edu_stock_in}、{@code edu_supplier}、{@code sys_user}。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端，用于展示入库单台账列表及分页导航。</li>
     * </ul>
     *
     * @param stockIn 入库单查询条件对象（支持 {@code inNo} 模糊、{@code inType}、{@code supplierId}、{@code operator} 模糊、{@code status} 及 {@code params.beginTime/endTime}）
     * @return {@link TableDataInfo} 分页响应对象，包含 {@code code}、{@code msg}、{@code rows}（{@code List<StockIn>}，含联表字段 {@code supplierName}、{@code operatorNickName}）与 {@code total}
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:list,edu:in:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockIn stockIn)
    {
        // 紧贴待分页的列表查询前开启分页上下文，避免被其它查询误消费
        startPage();
        List<StockIn> list = stockInService.selectEduStockInList(stockIn);
        return getDataTable(list);
    }

    /**
     * 导出入库单列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>不开启分页，调用 {@link IStockInService#selectEduStockInList(StockIn)} 获取满足筛选条件的全部未删除入库单主表记录。</li>
     *   <li>实例化 {@link ExcelUtil} 并依据 {@link StockIn} 字段上的 {@code @Excel} 注解配置生成工作表。</li>
     *   <li>调用 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} 将 Excel 文件流直接写回 HTTP 响应。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读全量查询与流式导出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:export,edu:in:export')")}；配合 {@code @Log(title = "入库单", businessType = BusinessType.EXPORT)} 记录导出审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，所有过滤参数均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；响应流写入异常交由 {@code GlobalExceptionHandler} 统一处理。</li>
     *   <li>查询无记录时仍输出仅含列头的合法 Excel 文件；注意本接口导出主表摘要（不含明细子行）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：HTTP 请求 {@code POST /stock/in/export} 或兼容旧路径 {@code POST /edu/in/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code POST /stock/in/export}（或 {@code /edu/in/export}）→ {@code StockInServiceImpl.selectEduStockInList} → {@code StockInMapper.selectEduStockInList} → 联查表 {@code edu_stock_in}、{@code edu_supplier}、{@code sys_user}。</li>
     *   <li>返回流向：无返回值（{@code void}），生成的 Excel 文件流直接写入 {@link HttpServletResponse} 供客户端下载。</li>
     * </ul>
     *
     * @param response Servlet HTTP 响应对象，用于输出下载响应头与 Excel 二进制流
     * @param stockIn  入库单导出筛选条件对象，与列表查询筛选语义一致
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:export,edu:in:export')")
    @Log(title = "入库单", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockIn stockIn)
    {
        // 导出场景不调用 startPage()，保证按条件全量导出而非仅导出当前页
        List<StockIn> list = stockInService.selectEduStockInList(stockIn);
        ExcelUtil<StockIn> util = new ExcelUtil<StockIn>(StockIn.class);
        util.exportExcel(response, list, "入库单数据");
    }

    /**
     * 获取入库单详细信息（含入库明细列表及自动汇总的总金额）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>提取路径参数 {@code inId}。</li>
     *   <li>调用 {@link IStockInService#selectEduStockInByInId(Long)} 查询入库主表（联查供应商名与经办人昵称）；若主表存在，继续查询关联入库明细 {@code itemList}（联查物品名、规格、单位及当前库存），并累加明细金额计算 {@code totalAmount}（若明细为空且存在历史确认总金额 {@code declaredAmount}，则回退使用 {@code declaredAmount}）。</li>
     *   <li>通过 {@link BaseController#success(Object)} 返回统一响应 {@link AjaxResult}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:query,edu:in:query')")}，校验入库单详情查看权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由 Spring MVC 将路径参数转换为 {@link Long}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当路径变量 {@code inId} 非合法数字时抛出 {@code MethodArgumentTypeMismatchException}，由 {@code GlobalExceptionHandler} 统一处理。</li>
     *   <li>当单据不存在时返回 {@code code=200, data=null}；历史待核实单据（无明细行但有 {@code declaredAmount}）也能正确展示汇总金额。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/in.ts#getIn}（页面 {@code pages/stock/in/index.tsx} 查看入库单详情弹窗）及兼容旧路径 {@code GET /edu/in/{inId}}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/in/{inId}} → {@code StockInServiceImpl.selectEduStockInByInId} → {@code StockInMapper.selectEduStockInByInId}（联查 {@code edu_stock_in}、{@code edu_supplier}、{@code sys_user}）+ {@code StockInItemMapper.selectItemsByInId}（联查 {@code edu_stock_in_item}、{@code edu_goods}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，供入库单详情抽屉/弹窗展示单据头、明细清单与总金额。</li>
     * </ul>
     *
     * @param inId 入库单主键 ID（路径参数，非空正整数）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为装配好 {@code itemList} 与 {@code totalAmount} 的 {@link StockIn} 对象（记录不存在时为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:query,edu:in:query')")
    @GetMapping(value = "/{inId}")
    public AjaxResult getInfo(@PathVariable("inId") Long inId)
    {
        return success(stockInService.selectEduStockInByInId(inId));
    }

    /**
     * 新增入库单（事务联动实时累加对应物品库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收包含主表信息与 {@code itemList} 明细的 {@link StockIn} 对象。</li>
     *   <li>委派 {@link IStockInService#insertEduStockIn(StockIn)} 在事务内完成：
     *     <ul>
     *       <li>校验 {@code itemList} 非空、每条明细必选物品且入库数量 {@code quantity > 0}，并计算行金额 {@code amount = price * quantity}（单价为空则置 0）。</li>
     *       <li>将入库类型 {@code inType} 兼容规范化为单字符编码（1-采购、2-调拨、3-其他/捐赠、4-盘盈），若为采购入库（{@code "1"}）则强制校验已选供应商 {@code supplierId}。</li>
     *       <li>调用序列号服务生成 {@code RK+yyyyMMdd+3位流水号} 入库单号，初始化 {@code status="1"}（正常）、{@code delFlag="0"}、默认入库时间及当前登录经办人昵称/用户 ID。</li>
     *       <li>插入入库主表、逐项累加 {@code edu_goods.stock_num} 并批量写入入库明细表。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装结果返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本层无 {@code @Transactional}，由下游 {@code StockInServiceImpl.insertEduStockIn} 标注 {@code @Transactional(rollbackFor = Exception.class)}，确保入库主表、明细表与物品库存累加原子提交或整体回滚。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:add,edu:in:add')")}；配合 {@code @Log(title = "入库单", businessType = BusinessType.INSERT)} 记录新增审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，明细完整性、数量大于 0 及采购供应商必填均由 Service 层校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>明细为空、未选物品、数量 {@code <= 0} 或采购入库未选供应商时，下游均抛出 {@code ServiceException}，事务回滚并由 {@code GlobalExceptionHandler} 返回具体业务提示。</li>
     *   <li>请求体 JSON 格式错误时抛出 {@code HttpMessageNotReadableException}；{@code inType} 为空时默认规范化为 {@code "1"}（采购入库）；{@code operator}/{@code operatorId} 为空时自动取当前登录会话用户。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/in.ts#addIn}（页面 {@code pages/stock/in/index.tsx} 新建入库单提交）及兼容旧路径 {@code POST /edu/in}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code POST /stock/in} → {@code StockInServiceImpl.insertEduStockIn} → {@code StockSeqServiceImpl.generateNo("RK")}（读写 Redis {@code seq:edu:RK:yyyyMMdd}，缓存缺失时查 {@code edu_stock_in} 兜底）+ {@code StockInMapper.insertEduStockIn}（写 {@code edu_stock_in}）+ {@code StockGoodsMapper.addStock}（累加 {@code edu_goods.stock_num}）+ {@code StockInItemMapper.batchInsertStockInItems}（批量写 {@code edu_stock_in_item}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端关闭弹窗并刷新入库单列表与物资库存数据。</li>
     * </ul>
     *
     * @param stockIn 新增入库单请求体（必须包含非空 {@code itemList}，采购入库时需包含 {@code supplierId}，支持 {@code inType}、{@code inTime}、{@code operator}、{@code remark} 等）
     * @return {@link AjaxResult} 统一响应对象，主表插入行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:add,edu:in:add')")
    @Log(title = "入库单", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockIn stockIn)
    {
        return toAjax(stockInService.insertEduStockIn(stockIn));
    }

    /**
     * 修改入库单主表信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收待修改的 {@link StockIn} 实体（需携带 {@code inId}）。</li>
     *   <li>调用 {@link IStockInService#updateEduStockIn(StockIn)} 设置 {@code updateTime} 并按非空字段动态更新入库主表。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回更新结果。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:edit,edu:in:edit')")}；配合 {@code @Log(title = "入库单", businessType = BusinessType.UPDATE)} 记录更新审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，调用方需传入有效主键 {@code inId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code inId} 不存在或为 {@code null} 时，SQL 影响行数为 0，{@code toAjax(0)} 返回失败响应。</li>
     *   <li>注意：本接口仅更新 {@code edu_stock_in} 主表字段（如备注、入库时间等），不修改明细表也不重新计算物品库存；如需修正已入库数量，应执行作废后重新录单。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/in.ts#updateIn} 及兼容旧路径 {@code PUT /edu/in}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/in} → {@code StockInServiceImpl.updateEduStockIn} → {@code StockInMapper.updateEduStockIn} → 更新表 {@code edu_stock_in}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，通知主表更新结果。</li>
     * </ul>
     *
     * @param stockIn 待修改的入库单主表对象（必须携带 {@code inId} 及需要变更的非空字段）
     * @return {@link AjaxResult} 统一响应对象，受影响行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:edit,edu:in:edit')")
    @Log(title = "入库单", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockIn stockIn)
    {
        return toAjax(stockInService.updateEduStockIn(stockIn));
    }

    /**
     * 作废入库单（行锁事务控制，原子回退扣减对应物品库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>提取路径变量 {@code inId} 并调用 {@link IStockInService#cancelEduStockIn(Long)}。</li>
     *   <li>下游在事务中通过 {@code SELECT ... FOR UPDATE} 锁定未删除入库单，拦截不存在、已作废（{@code status="2"}）以及历史进货待核实单据（{@code status="0"}）。</li>
     *   <li>下游查询该单全部明细，逐项校验物品存在且当前库存 {@code stockNum >= item.quantity}，再通过数据库条件原子扣减 {@code stock_num = stock_num - num WHERE stock_num >= num} 回退库存。</li>
     *   <li>所有明细库存安全回退后，将入库单状态更新为 {@code "2"}（已作废）并返回封装结果。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本层无 {@code @Transactional}，由下游 {@code StockInServiceImpl.cancelEduStockIn} 标注 {@code @Transactional(rollbackFor = Exception.class)}，结合悲观行锁与条件扣减防止并发重复作废或库存扣成负数。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:edit,edu:in:edit')")}（复用入库单编辑权限）；配合 {@code @Log(title = "作废入库单", businessType = BusinessType.UPDATE)} 记录作废审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，单据状态机与可扣减库存校验均由 Service 层执行。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>单据不存在、已作废、属于历史待核实单据（{@code status="0"}）、关联物品不存在、当前库存不足以回退或并发条件扣减返回 0 行时，下游均抛出 {@code ServiceException}，触发事务完整回滚并由 {@code GlobalExceptionHandler} 返回详细错误原因。</li>
     *   <li>并发场景：多请求同时作废同一 {@code inId} 时，后到达事务在 {@code FOR UPDATE} 处阻塞等待，待先到达事务提交后读取到 {@code status="2"} 即被安全拦截，避免重复扣减库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/in.ts#cancelIn}（别名 {@code voidIn}，页面 {@code pages/stock/in/index.tsx} 作废按钮触发）及兼容旧路径 {@code PUT /edu/in/cancel/{inId}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/in/cancel/{inId}} → {@code StockInServiceImpl.cancelEduStockIn} → {@code StockInMapper.selectEduStockInByInIdForUpdate}（加行锁查 {@code edu_stock_in}）+ {@code StockInItemMapper.selectItemsByInId}（查 {@code edu_stock_in_item}）+ {@code StockGoodsMapper.selectEduGoodsByGoodsId} / {@code deductStock}（条件扣减 {@code edu_goods.stock_num}）+ {@code StockInMapper.updateEduStockIn}（置 {@code edu_stock_in.status='2'}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，作废成功后前端刷新列表并更新单据状态为已作废。</li>
     * </ul>
     *
     * @param inId 待作废的入库单主键 ID（路径参数）
     * @return {@link AjaxResult} 统一响应对象，作废成功返回 {@code code=200}
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:edit,edu:in:edit')")
    @Log(title = "作废入库单", businessType = BusinessType.UPDATE)
    @PutMapping("/cancel/{inId}")
    public AjaxResult cancel(@PathVariable Long inId)
    {
        return toAjax(stockInService.cancelEduStockIn(inId));
    }

    /**
     * 批量逻辑删除入库单（事务内自动对未作废单据先执行库存回退，再标记删除）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径参数解析逗号分隔的入库单主键数组 {@code inIds}。</li>
     *   <li>委派 {@link IStockInService#deleteEduStockInByInIds(Long[])} 在单一事务中逐单处理：先加行锁查询单据，若单据存在且状态尚未作废（{@code !"2".equals(status)}），先调用 {@code cancelEduStockIn} 安全扣减回退对应物品库存，再对入库单主表执行逻辑删除（{@code del_flag = '2'}）；已作废单据不重复扣减，且原始明细表记录予以保留供审计追溯。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 返回累计逻辑删除行数对应的统一响应。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：本层无 {@code @Transactional}，由下游 {@code StockInServiceImpl.deleteEduStockInByInIds} 标注 {@code @Transactional(rollbackFor = Exception.class)}，确保批量删除中任意一单因库存不足或历史待核实单据报错时，整批库存回退与删除操作全部回滚。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:in:remove,edu:in:remove')")}；配合 {@code @Log(title = "入库单", businessType = BusinessType.DELETE)} 记录删除审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，单据状态及可回退库存合法性由 Service 层校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若批量中某单据为历史待核实单据（{@code status="0"}）或对应物品库存不足以回退，下游抛出 {@code ServiceException}，整个批量删除事务回滚并由 {@code GlobalExceptionHandler} 返回错误详情。</li>
     *   <li>若传入的 {@code inIds} 均不存在或已被逻辑删除，累计删除行数为 0，{@code toAjax(0)} 返回失败响应；路径含非数字 ID 时抛出 {@code MethodArgumentTypeMismatchException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/in.ts#delIn}（页面 {@code pages/stock/in/index.tsx} 删除按钮触发）及兼容旧路径 {@code DELETE /edu/in/{inIds}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code DELETE /stock/in/{inIds}} → {@code StockInServiceImpl.deleteEduStockInByInIds} → {@code deleteEduStockInByInId} → {@code StockInMapper.selectEduStockInByInIdForUpdate} +（未作废时调用 {@code cancelEduStockIn} 扣减 {@code edu_goods.stock_num} 并更新 {@code edu_stock_in.status='2'}）+ {@code StockInMapper.deleteEduStockInByInId}（逻辑删除 {@code edu_stock_in}，置 {@code del_flag='2'}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端提示并刷新入库单列表。</li>
     * </ul>
     *
     * @param inIds 待删除的入库单主键 ID 数组（路径参数，支持单个如 {@code 101} 或逗号分隔多个如 {@code 101,102}）
     * @return {@link AjaxResult} 统一响应对象，累计删除行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:in:remove,edu:in:remove')")
    @Log(title = "入库单", businessType = BusinessType.DELETE)
	@DeleteMapping("/{inIds}")
    public AjaxResult remove(@PathVariable Long[] inIds)
    {
        return toAjax(stockInService.deleteEduStockInByInIds(inIds));
    }
}
