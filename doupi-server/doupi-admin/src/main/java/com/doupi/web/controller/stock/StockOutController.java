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
import com.doupi.stock.domain.StockOut;
import com.doupi.stock.service.IStockOutService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 出库单管理控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>对外暴露校园物资出库单的全生命周期 REST 接口，包括分页检索、Excel 导出、单据详情（含出库明细与总数量聚合）、新增出库单（强事务校验并扣减库存）、修改主表信息、作废出库单（退库）及批量逻辑删除（先自动退库再逻辑删除）。</li>
 *   <li>负责 HTTP 请求路由与参数绑定、Spring Security 细粒度权限校验（{@code @PreAuthorize}）、操作审计日志采集（{@code @Log}）与统一响应包装，强一致性库存扣减/回退及历史基准锁定校验统一下沉至 {@link IStockOutService}。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping} 及各 HTTP 动词映射注解）：完成接口路由注册与 JSON/Query 参数绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} 配合 {@code @ss.hasAnyPermi}）：同时兼容新版 {@code stock:out:*} 与历史 {@code edu:out:*} 权限字符，详情接口另放行印刷记录查看权限 {@code edu:record:query}。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable(List)}、{@code success(Object)}、{@code toAjax(int)} 通用控制层封装。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：负责将 {@link StockOut} 列表导出为 Excel 响应流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）与 {@link BusinessType}：采集新增、修改、作废、删除及导出操作审计日志。</li>
 *   <li>{@link IStockOutService}（业务实现 {@code StockOutServiceImpl}）：承接单号生成（{@code CK + yyyyMMdd + 3位流水号}）、普通整包与文印拆零双口径库存扣减/回退及历史基准保护锁逻辑。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政/后勤仓管人员及移动 App 端办理教师领用（{@code outType="1"}）、学生领书（{@code outType="2"}）和文印耗材出库（{@code outType="3"}），并支持误操作后的整单作废退库与记录追溯。</li>
 *   <li>类级别同时映射 {@code /stock/out}（新仓储模块标准路由）与 {@code /edu/out}（历史教务兼容路由），保障原有菜单、客户端与印刷关联跳转无缝运行。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台出库单 API {@code doupi-web-admin-react/src/api/stock/out.ts}（{@code listOut}、{@code getOut}、{@code addOut}、{@code updateOut}、{@code delOut}、{@code cancelOut}，供 {@code pages/stock/out/index.tsx} 领用出库管理页以及 {@code pages/edu/record/index.tsx} 查看关联出库单使用）。</li>
 *       <li>App 端（uni-app x）仓储 API {@code doupi-app/api/stock.uts}（{@code listStockOut} 调用 {@code GET /stock/out/list}、{@code addStockOut} 调用 {@code POST /stock/out}）。</li>
 *       <li>兼容旧路径 {@code /edu/out/**} 的历史请求（后端 Java 代码内部无直接调用本 Controller 的类）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockOutService}（实现类 {@code com.doupi.stock.service.impl.StockOutServiceImpl}）。</li>
 *       <li>进一步依赖 {@code StockOutMapper}、{@code StockOutItemMapper}、{@code StockGoodsMapper} 及 {@code IStockSeqService}（使用 Redis 序列号缓存 {@code seq:edu:CK:yyyyMMdd}），交互 MySQL 表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}，并在列表/详情查询中左联 {@code edu_class}、{@code sys_user}、{@code sys_dept} 与 {@code edu_print_record}。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时注册 /stock/out 与兼容历史路由 /edu/out，保证库存独立重构后原有请求方正常访问
@RequestMapping({"/stock/out", "/edu/out"})
public class StockOutController extends BaseController
{
    /** 出库单业务服务接口（运行时由 Spring 注入 {@code StockOutServiceImpl}） */
    @Autowired
    private IStockOutService stockOutService;

    /**
     * 分页查询出库单列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 从请求中解析分页参数并初始化 PageHelper 线程级分页上下文。</li>
     *   <li>调用 {@link IStockOutService#selectEduStockOutList(StockOut)} 按单号模糊、出库类型、领用人模糊、班级、关联印刷单、经办人模糊、状态及出库日期区间检索未逻辑删除（{@code del_flag = '0'}）的出库单，并按 {@code out_id desc} 倒序排列。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 封装分页总数与当前页列表为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读分页查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:list,edu:out:list')")}，校验新版或旧版出库单列表权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；查询条件绑定至 {@link StockOut}（时间范围通过 {@code params.beginTime} 与 {@code params.endTime} 传入），全部可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时由 Spring Security 抛出 {@code AccessDeniedException}。</li>
     *   <li>未传筛选条件时分页返回全部有效出库单（不含 {@code itemList} 明细集合）；无匹配结果时返回 {@code rows=[]}、{@code total=0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/out.ts#listOut}（{@code pages/stock/out/index.tsx}）、App 端 {@code doupi-app/api/stock.uts#listStockOut} 及兼容旧路径 {@code GET /edu/out/list}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/out/list}（或 {@code /edu/out/list}）→ {@code StockOutServiceImpl#selectEduStockOutList} → {@code StockOutMapper#selectEduStockOutList} → 联查表 {@code edu_stock_out}、{@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端渲染出库单列表及分页控件。</li>
     * </ul>
     *
     * @param stockOut 出库单查询条件实体（支持 {@code outNo}、{@code outType}、{@code receiver}、{@code classId}、{@code printId}、{@code printName}、{@code operator}、{@code status} 及 {@code params.beginTime/endTime}）
     * @return {@link TableDataInfo} 分页响应对象（含 {@code rows} 出库单列表与 {@code total} 总记录数）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:out:list,edu:out:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockOut stockOut)
    {
        // 紧贴目标列表查询前开启分页上下文，防止被其他 SQL 拦截消费
        startPage();
        List<StockOut> list = stockOutService.selectEduStockOutList(stockOut);
        return getDataTable(list);
    }

    /**
     * 导出出库单列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link IStockOutService#selectEduStockOutList(StockOut)} 按当前筛选条件拉取全部未删除出库单主表记录（不启用分页）。</li>
     *   <li>使用 {@link ExcelUtil} 基于 {@link StockOut} 的 {@code @Excel} 注解配置生成 Excel 并将文件流写入 {@link HttpServletResponse}，工作表名称为「出库单数据」。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读导出查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:export,edu:out:export')")}；配合 {@code @Log(title = "出库单", businessType = BusinessType.EXPORT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；筛选参数绑定至 {@link StockOut}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；响应流写入异常交由全局异常处理器捕获。</li>
     *   <li>若查询结果为空列表，将输出仅有表头的空 Excel 工作簿，不抛异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台导出请求或兼容路径 {@code POST /stock/out/export} / {@code POST /edu/out/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/out/export} → {@code StockOutServiceImpl#selectEduStockOutList} → {@code StockOutMapper#selectEduStockOutList} → 联查表 {@code edu_stock_out}、{@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}。</li>
     *   <li>返回流向：方法无返回值，Excel 二进制流直接通过 {@link HttpServletResponse} 响应给前端触发文件下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于写入 Excel 下载流与响应头
     * @param stockOut 出库单导出筛选条件实体
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:out:export,edu:out:export')")
    @Log(title = "出库单", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockOut stockOut)
    {
        // 导出场景不调用 startPage()，确保按筛选条件输出全量出库单台账
        List<StockOut> list = stockOutService.selectEduStockOutList(stockOut);
        ExcelUtil<StockOut> util = new ExcelUtil<StockOut>(StockOut.class);
        util.exportExcel(response, list, "出库单数据");
    }

    /**
     * 获取出库单详细信息（含出库明细与总数量聚合）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析出库单主键 {@code outId}。</li>
     *   <li>调用 {@link IStockOutService#selectEduStockOutByOutId(Long)} 查询主单信息、联查班级/经办人/部门/印刷关联字段，并自动挂载明细列表 {@code itemList} 与汇总总数量 {@code totalQuantity}。</li>
     *   <li>通过 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及 {@code @Transactional}（只读聚合查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:query,edu:out:query,edu:record:query')")}；除仓储出库查询权限外额外兼容 {@code edu:record:query}，以支撑教务印刷记录页穿透查看关联用纸出库单详情。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code outId} 经 {@code @PathVariable("outId")} 绑定。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；{@code outId} 非数字时抛出参数类型不匹配异常（400）。</li>
     *   <li>若对应出库单不存在，Service 返回 {@code null}，接口返回 {@code AjaxResult.success(null)}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/out.ts#getOut}（{@code pages/stock/out/index.tsx} 详情弹窗及 {@code pages/edu/record/index.tsx} 关联单据查看）及兼容路径 {@code GET /edu/out/{outId}}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/out/{outId}} → {@code StockOutServiceImpl#selectEduStockOutByOutId} → {@code StockOutMapper#selectEduStockOutByOutId} + {@code StockOutItemMapper#selectItemsByOutId} → 联查表 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}、{@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为装配完明细的 {@link StockOut} 对象或 {@code null}）返回前端展示。</li>
     * </ul>
     *
     * @param outId 出库单主键 ID（对应 {@code edu_stock_out.out_id}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 携带出库单主表及 {@code itemList}、{@code totalQuantity}
     */
    // 除 stock:out:query / edu:out:query 外额外放行 edu:record:query，方便印刷记录页面直接查看关联出库单详情
    @PreAuthorize("@ss.hasAnyPermi('stock:out:query,edu:out:query,edu:record:query')")
    @GetMapping(value = "/{outId}")
    public AjaxResult getInfo(@PathVariable("outId") Long outId)
    {
        return success(stockOutService.selectEduStockOutByOutId(outId));
    }

    /**
     * 新增出库单并事务性扣减物品库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收前端 JSON 请求体反序列化为 {@link StockOut}（包含主单属性及明细集合 {@code itemList}）。</li>
     *   <li>调用 {@link IStockOutService#insertEduStockOut(StockOut)}：在事务内完成明细与库存充足性预校验（普通领用按整包核验，文印耗材 {@code outType="3"} 且 {@code conversionRate > 1} 按“张”拆零核验）、生成 {@code CK + yyyyMMdd + 3位流水号} 单号、补全经办人/出库时间、写入主单、扣减库存（普通模式条件原子扣减，文印模式整包拆零重算）以及批量插入出库明细。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将主表新增行数转换为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 无注解，业务层 {@code StockOutServiceImpl#insertEduStockOut} 标注 {@code @Transactional(rollbackFor = Exception.class)}，任一校验或扣减失败整体回滚。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:add,edu:out:add')")}；配合 {@code @Log(title = "出库单", businessType = BusinessType.INSERT)} 记录审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；明细非空、物品必选、数量 {@code > 0} 与库存充足性均在 Service 层通过显式断言校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当明细列表为空、物品未选或不存在、出库数量 {@code <= 0}、库存不足或并发竞争扣减影响行数为 0 时，Service 抛出 {@link com.doupi.common.exception.ServiceException}，由全局异常处理器捕获并返回错误提示同时回滚事务。</li>
     *   <li>经办人与出库时间未传时，Service 自动按当前登录用户与服务端时间兜底填充。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/out.ts#addOut}（{@code pages/stock/out/index.tsx}）、App 端 {@code doupi-app/api/stock.uts#addStockOut} 及兼容路径 {@code POST /edu/out}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code POST /stock/out} → {@code StockOutServiceImpl#insertEduStockOut} → {@code IStockSeqService#generateNo}（Redis {@code seq:edu:CK:yyyyMMdd} / {@code edu_stock_out}）+ {@code StockGoodsMapper}（表 {@code edu_goods} 核验并扣减库存）+ {@code StockOutMapper#insertEduStockOut}（表 {@code edu_stock_out}）+ {@code StockOutItemMapper#batchInsertStockOutItems}（表 {@code edu_stock_out_item}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端提示出库开单结果并刷新库存台账。</li>
     * </ul>
     *
     * @param stockOut 待创建的出库单实体（须包含非空 {@code itemList}，每项须含有效 {@code goodsId} 与正整数 {@code quantity}）
     * @return {@link AjaxResult} 操作结果对象（主表插入影响行数 {@code > 0} 时返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:out:add,edu:out:add')")
    @Log(title = "出库单", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockOut stockOut)
    {
        return toAjax(stockOutService.insertEduStockOut(stockOut));
    }

    /**
     * 修改出库单主单基础信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>接收 JSON 请求体绑定至 {@link StockOut}（须携带主单 ID {@code outId}）。</li>
     *   <li>调用 {@link IStockOutService#updateEduStockOut(StockOut)} 自动刷新 {@code updateTime} 并按非空字段更新 {@code edu_stock_out} 主表。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将更新行数转为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:edit,edu:out:edit')")}；配合 {@code @Log(title = "出库单", businessType = BusinessType.UPDATE)} 记录更新日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>业务边界：本接口仅更新出库单主单基础字段（如备注、领用人等），不会修改明细行或重算库存；若需更正出库数量需走「作废原单 + 重新出库」。</li>
     *   <li>若 {@code outId} 为空或记录不存在，更新影响行数为 {@code 0}，返回失败 {@link AjaxResult}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/out.ts#updateOut} 及兼容路径 {@code PUT /edu/out}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/out} → {@code StockOutServiceImpl#updateEduStockOut} → {@code StockOutMapper#updateEduStockOut} → 更新表 {@code edu_stock_out}。</li>
     *   <li>返回流向：{@link AjaxResult} 响应给前端确认主表信息更新状态。</li>
     * </ul>
     *
     * @param stockOut 待修改的出库单实体（须包含有效 {@code outId} 及需修改的非空字段）
     * @return {@link AjaxResult} 操作结果对象（影响行数 {@code > 0} 时返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:out:edit,edu:out:edit')")
    @Log(title = "出库单", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockOut stockOut)
    {
        // 仅更新主单基础信息，不重算明细数量或物品库存
        return toAjax(stockOutService.updateEduStockOut(stockOut));
    }

    /**
     * 作废出库单并按原扣减口径回退物品库存
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析待作废的出库单主键 {@code outId}。</li>
     *   <li>调用 {@link IStockOutService#cancelEduStockOut(Long)}：校验单据存在、未被重复作废且未命中历史盘点基准锁定（{@code outId <= maxBaselineOutId}），按原出库口径（文印拆零按张加回并向整包进位，其余按整包加回）回退明细对应物品库存，并将主单状态置为 {@code "2"}（已作废）。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装主单更新结果为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 无注解，业务层 {@code StockOutServiceImpl#cancelEduStockOut} 标注 {@code @Transactional(rollbackFor = Exception.class)} 保障退库与状态变更原子性。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:edit,edu:out:edit')")}；配合 {@code @Log(title = "作废出库单", businessType = BusinessType.UPDATE)} 记录作废审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code outId} 经路径参数绑定。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>单据不存在、已作废或属于历史盘点基准锁定范围时，Service 抛出 {@link com.doupi.common.exception.ServiceException} 阻止作废并回滚事务，由全局异常处理器转为错误提示。</li>
     *   <li>保留原始主单与明细记录仅变更 {@code status="2"}，确保后续财务与仓库审计可追溯。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/out.ts#cancelOut} / {@code voidOut}（{@code pages/stock/out/index.tsx} 作废按钮）及兼容路径 {@code PUT /edu/out/cancel/{outId}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/out/cancel/{outId}} → {@code StockOutServiceImpl#cancelEduStockOut} → {@code StockOutMapper#selectEduStockOutByOutId} / {@code updateEduStockOut}（表 {@code edu_stock_out}）+ {@code StockOutItemMapper#selectItemsByOutId}（表 {@code edu_stock_out_item}）+ {@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code updateEduGoods} / {@code addStock}（表 {@code edu_goods}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端刷新单据作废状态与物品最新库存。</li>
     * </ul>
     *
     * @param outId 待作废的出库单主键 ID（对应 {@code edu_stock_out.out_id}）
     * @return {@link AjaxResult} 操作结果对象（主表状态更新成功返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:out:edit,edu:out:edit')")
    @Log(title = "作废出库单", businessType = BusinessType.UPDATE)
    @PutMapping("/cancel/{outId}")
    public AjaxResult cancel(@PathVariable Long outId)
    {
        return toAjax(stockOutService.cancelEduStockOut(outId));
    }

    /**
     * 批量或单条逻辑删除出库单（删除前自动回退未作废单据库存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析逗号分隔的出库单主键数组 {@code outIds}。</li>
     *   <li>调用 {@link IStockOutService#deleteEduStockOutByOutIds(Long[])}：在事务内逐单校验是否命中历史基准锁定（命中则拦截回滚）；对尚未作废（{@code status != "2"}）的单据先自动执行作废退库，再将主单 {@code del_flag} 更新为 {@code '2'}（逻辑删除）。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将实际处理条数转为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Controller 无注解，业务层 {@code StockOutServiceImpl#deleteEduStockOutByOutIds} 与 {@code deleteEduStockOutByOutId} 均标注 {@code @Transactional(rollbackFor = Exception.class)}，任一单据校验失败整批回滚。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:out:remove,edu:out:remove')")}；配合 {@code @Log(title = "出库单", businessType = BusinessType.DELETE)} 记录删除审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；路径段 {@code /{outIds}} 不能为空。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若任一待删单据属于历史盘点基准锁定范围（{@code outId <= maxBaselineOutId}），Service 抛出 {@link com.doupi.common.exception.ServiceException} 并整体回滚整批删除操作。</li>
     *   <li>已作废单据（{@code status="2"}）删除时不会重复加回库存，避免库存虚增。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/out.ts#delOut}（{@code pages/stock/out/index.tsx} 删除操作）及兼容路径 {@code DELETE /edu/out/{outIds}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} AOP 日志切面。</li>
     *   <li>下游交互：{@code DELETE /stock/out/{outIds}} → {@code StockOutServiceImpl#deleteEduStockOutByOutIds} → {@code deleteEduStockOutByOutId}（未作废时先调用 {@code cancelEduStockOut} 回退 {@code edu_goods} 库存）→ {@code StockOutMapper#deleteEduStockOutByOutId}（逻辑删除表 {@code edu_stock_out}）。</li>
     *   <li>返回流向：{@link AjaxResult} 序列化后返回前端更新出库单列表。</li>
     * </ul>
     *
     * @param outIds 待删除的出库单主键 ID 数组（多个 ID 以英文逗号分隔）
     * @return {@link AjaxResult} 操作结果对象（处理条数 {@code > 0} 时返回成功）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:out:remove,edu:out:remove')")
    @Log(title = "出库单", businessType = BusinessType.DELETE)
	@DeleteMapping("/{outIds}")
    public AjaxResult remove(@PathVariable Long[] outIds)
    {
        return toAjax(stockOutService.deleteEduStockOutByOutIds(outIds));
    }
}
