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
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.service.IStockGoodsService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 物品档案管理控制器
 * <p>
 * 所属分层：Controller（表现层 / REST 接口控制器，所属模块：{@code doupi-admin}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>对外提供校园物资基础档案（办公用品、学生教材、文印耗材等）的 REST 维护接口，覆盖分页列表检索（含低库存预警筛选）、Excel 导出、单条详情查询、新增档案、编辑档案（含包装换算率重算策略）及批量逻辑删除。</li>
 *   <li>承接 HTTP 请求路由、Spring Security 接口级鉴权（{@code @PreAuthorize}）、操作审计日志采集（{@code @Log}）以及分页/统一响应封装，确保所有档案规则（如教材必选年级、编辑禁改库存、非零库存禁删）均经由 {@link IStockGoodsService} 统一执行。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>Spring MVC（{@code @RestController}、{@code @RequestMapping} 及各 HTTP 动词注解）：完成 REST 路由分发与参数绑定。</li>
 *   <li>Spring Security（{@code @PreAuthorize} + {@code @ss.hasAnyPermi}）：同时兼容 {@code stock:goods:*} 与历史 {@code edu:goods:*} 两套权限标识。</li>
 *   <li>{@link BaseController} &amp; PageHelper：提供 {@code startPage()}、{@code getDataTable()}、{@code success()}、{@code toAjax()} 通用控制层能力。</li>
 *   <li>{@link ExcelUtil}（基于 Apache POI）：将 {@link StockGoods} 列表导出为 Excel 流。</li>
 *   <li>{@link Log}（AOP 操作日志切面）：采集增删改及导出操作日志。</li>
 *   <li>{@link IStockGoodsService}（业务实现 {@code StockGoodsServiceImpl}）：承接物品档案校验、换算率重算与持久化逻辑。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>作为校园后勤物资、入库、出库、盘点、教材套件与文印耗材管理的基础主数据入口，为多端提供物资目录及实时库存查询。</li>
 *   <li>类级别同时映射 {@code /stock/goods}（标准库存路径）与 {@code /edu/goods}（历史教务路径），平滑兼容旧调用方。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>管理后台 API 封装 {@code doupi-web-admin-react/src/api/stock/goods.ts}，被物资档案页（{@code pages/stock/goods/index.tsx}）、入库单页（{@code pages/stock/in/index.tsx}）、出库单页（{@code pages/stock/out/index.tsx}）及教务套件/教材/发放记录页（{@code pages/edu/kit/index.tsx}、{@code pages/edu/material/index.tsx}、{@code pages/edu/record/index.tsx}）调用。</li>
 *       <li>移动端 App API {@code doupi-app/api/stock.uts#listStockGoods}（调用 {@code GET /stock/goods/list}）。</li>
 *       <li>兼容旧路径 {@code /edu/goods/**} 的历史请求（后端 Java 代码无直接类级调用）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link IStockGoodsService}（实现类 {@code com.doupi.stock.service.impl.StockGoodsServiceImpl}）</li>
 *       <li>通过 {@code StockGoodsMapper} 操作数据库主表 {@code edu_goods}，并在列表/详情查询中左连接供应商表 {@code edu_supplier} 补全 {@code supplierName}。</li>
 *     </ol>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@RestController
// 同时映射新版 /stock/goods 与历史 /edu/goods 路径前缀，保持历史调用方与菜单配置向后兼容
@RequestMapping({"/stock/goods", "/edu/goods"})
public class StockGoodsController extends BaseController
{
    /**
     * 物品档案业务服务接口（运行时由 Spring 注入 {@code StockGoodsServiceImpl}）
     */
    @Autowired
    private IStockGoodsService stockGoodsService;

    /**
     * 查询物品档案列表（分页）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 开启 PageHelper 线程级分页参数拦截。</li>
     *   <li>调用 {@link IStockGoodsService#selectEduGoodsList(StockGoods)} 联查 {@code edu_goods} 与 {@code edu_supplier}，过滤 {@code del_flag = '0'}，支持按名称模糊、分类、供应商、年级、规格、单位、库存量、预警下限、库位及低库存预警标记（{@code params.isWarn='true'} 时筛选 {@code stock_num < warn_low}）组合检索。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 封装分页结果 {@link TableDataInfo} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读分页查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:list,edu:goods:list')")}，校验新版或旧版物品列表权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，查询条件自动绑定至 {@link StockGoods}，所有字段均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限访问时由 Spring Security 抛出 {@code AccessDeniedException}，由 {@code GlobalExceptionHandler} 统一返回权限不足提示。</li>
     *   <li>无任何筛选条件时返回全部未删除物品分页数据；无匹配记录时返回 {@code rows=[]}、{@code total=0} 的正常响应。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/goods.ts#listGoods}（物资档案、出入库、教务教材/套件多处选择器与主表）、移动端 {@code doupi-app/api/stock.uts#listStockGoods}，以及兼容旧路径 {@code GET /edu/goods/list}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/goods/list}（或 {@code /edu/goods/list}）→ {@code StockGoodsServiceImpl.selectEduGoodsList} → {@code StockGoodsMapper.selectEduGoodsList} → 联查表 {@code edu_goods}（左连接 {@code edu_supplier}）。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON，供管理后台物资列表、低库存预警筛选、出入库物品下拉选择器及移动端物资查询页面渲染。</li>
     * </ul>
     *
     * @param stockGoods 物品档案查询条件对象（支持 {@code goodsName} 模糊、{@code category}、{@code supplierId}、{@code grade}、{@code spec}、{@code unit}、{@code stockNum}、{@code warnLow}、{@code location} 及 {@code params.isWarn}）
     * @return {@link TableDataInfo} 分页响应对象，包含 {@code code}、{@code msg}、{@code rows}（{@code List<StockGoods>}，含联表字段 {@code supplierName}）与 {@code total}
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:goods:list,edu:goods:list')")
    @GetMapping("/list")
    public TableDataInfo list(StockGoods stockGoods)
    {
        // 紧贴目标列表查询调用 startPage()，确保 PageHelper 仅对下一条 MyBatis 查询生效
        startPage();
        List<StockGoods> list = stockGoodsService.selectEduGoodsList(stockGoods);
        return getDataTable(list);
    }

    /**
     * 导出物品档案列表为 Excel 文件
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>不开启分页，调用 {@link IStockGoodsService#selectEduGoodsList(StockGoods)} 查询满足筛选条件的全部未删除物品档案。</li>
     *   <li>构造 {@link ExcelUtil} 解析 {@link StockGoods} 类中的 {@code @Excel} 列定义。</li>
     *   <li>调用 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} 将数据写入 HTTP 响应流输出 Excel 文件。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询与流式写出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:export,edu:goods:export')")}；配合 {@code @Log(title = "物品档案", businessType = BusinessType.EXPORT)} 记录导出审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，查询条件全部可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>无权限时抛出 {@code AccessDeniedException}；流写出异常由 {@code GlobalExceptionHandler} 兜底。</li>
     *   <li>匹配结果为空时仍会生成包含表头的空 Excel 文件；全量导出不受分页限制。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：HTTP 请求 {@code POST /stock/goods/export} 或兼容旧路径 {@code POST /edu/goods/export}。</li>
     *   <li>内部依赖：{@link ExcelUtil}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code POST /stock/goods/export}（或 {@code /edu/goods/export}）→ {@code StockGoodsServiceImpl.selectEduGoodsList} → {@code StockGoodsMapper.selectEduGoodsList} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：无返回值（{@code void}），Excel 二进制内容直接通过 {@link HttpServletResponse} 输出至客户端下载。</li>
     * </ul>
     *
     * @param response   Servlet HTTP 响应对象，承载导出文件的响应头与二进制流
     * @param stockGoods 物品档案导出筛选条件对象，与列表查询筛选字段一致
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:goods:export,edu:goods:export')")
    @Log(title = "物品档案", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, StockGoods stockGoods)
    {
        // 导出不调用 startPage()，以便导出满足条件的全部物资档案
        List<StockGoods> list = stockGoodsService.selectEduGoodsList(stockGoods);
        ExcelUtil<StockGoods> util = new ExcelUtil<StockGoods>(StockGoods.class);
        util.exportExcel(response, list, "物品档案数据");
    }

    /**
     * 获取物品档案详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从请求路径提取物品主键 {@code goodsId}。</li>
     *   <li>调用 {@link IStockGoodsService#selectEduGoodsByGoodsId(Long)} 按主键查询物品详情（同时左连接 {@code edu_supplier} 带出默认供应商名称）。</li>
     *   <li>通过 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:query,edu:goods:query')")}，校验新版或旧版详情查询权限。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由 Spring MVC 完成路径参数 {@link Long} 类型转换。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code goodsId} 非法（无法解析为长整型）时，抛出 {@code MethodArgumentTypeMismatchException} 并由 {@code GlobalExceptionHandler} 统一返回错误。</li>
     *   <li>当对应主键不存在时返回 {@code code=200, data=null}，由前端编辑弹窗或详情抽屉判空处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/goods.ts#getGoods}（页面 {@code pages/stock/goods/index.tsx} 打开编辑弹窗与详情查看时调用）及兼容旧路径 {@code GET /edu/goods/{goodsId}}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}、{@code @PreAuthorize} 权限切面。</li>
     *   <li>下游交互：{@code GET /stock/goods/{goodsId}} → {@code StockGoodsServiceImpl.selectEduGoodsByGoodsId} → {@code StockGoodsMapper.selectEduGoodsByGoodsId} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：{@link AjaxResult} 序列化后返回前端，用于回显物资编辑表单及库存/换算率配置详情。</li>
     * </ul>
     *
     * @param goodsId 物品档案主键 ID（路径参数，非空正整数）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link StockGoods} 实例（未查到时为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:goods:query,edu:goods:query')")
    @GetMapping(value = "/{goodsId}")
    public AjaxResult getInfo(@PathVariable("goodsId") Long goodsId)
    {
        return success(stockGoodsService.selectEduGoodsByGoodsId(goodsId));
    }

    /**
     * 新增物品档案
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收新建物品档案对象 {@link StockGoods}。</li>
     *   <li>委派 {@link IStockGoodsService#insertEduGoods(StockGoods)} 执行业务校验与初始化：若分类为学生教材（{@code category="2"}）则强制校验 {@code grade} 非空；无论前端是否传入库存数，均强制初始化 {@code stockNum=0L}（库存只允许由出入库/盘点单据变动）、{@code delFlag="0"} 及 {@code createTime}，随后插入数据库。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将受影响行数转为标准响应。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code INSERT} 操作）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:add,edu:goods:add')")}；配合 {@code @Log(title = "物品档案", businessType = BusinessType.INSERT)} 记录新增操作日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，核心业务约束（教材必须选择适用年级）在 Service 层校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当 {@code category="2"} 且 {@code grade} 为空或纯空格时，下游抛出 {@code ServiceException("学生教材类物品必须选择适用年级！")}，由 {@code GlobalExceptionHandler} 返回业务失败信息。</li>
     *   <li>请求体 JSON 格式错误时抛出 {@code HttpMessageNotReadableException}；数据库唯一性或非空约束异常由全局异常处理器捕获转换。</li>
     *   <li>防篡改边界：新建时传入的任何 {@code stockNum} 均会被下游覆写为 {@code 0L}，确保库存账实来源唯一。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/goods.ts#addGoods}（页面 {@code pages/stock/goods/index.tsx} 新建物资提交）及兼容旧路径 {@code POST /edu/goods}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code POST /stock/goods} → {@code StockGoodsServiceImpl.insertEduGoods} → {@code StockGoodsMapper.insertEduGoods} → 写入表 {@code edu_goods}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端关闭弹窗并刷新物品档案列表。</li>
     * </ul>
     *
     * @param stockGoods 新增物品档案请求体（包含 {@code goodsName}、{@code category}、{@code grade}、{@code supplierId}、{@code spec}、{@code unit}、{@code warnLow}、{@code location}、{@code conversionRate}、{@code baseUnit} 等）
     * @return {@link AjaxResult} 统一响应对象，插入行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:goods:add,edu:goods:add')")
    @Log(title = "物品档案", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody StockGoods stockGoods)
    {
        return toAjax(stockGoodsService.insertEduGoods(stockGoods));
    }

    /**
     * 修改物品档案（受控保留库存并支持包装换算率变更重算）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestBody} 接收待修改的 {@link StockGoods}（含主键 {@code goodsId} 及可选换算率重算模式 {@code recalcMode}）。</li>
     *   <li>委派 {@link IStockGoodsService#updateEduGoods(StockGoods)} 执行以下规则：
     *     <ul>
     *       <li>若分类为学生教材（{@code category="2"}），校验 {@code grade} 不能为空。</li>
     *       <li>按 {@code goodsId} 查询数据库原档案，不存在则拦截报错。</li>
     *       <li>规范化包装换算率 {@code conversionRate}（原值非法默认 500）及最小基础单位 {@code baseUnit}（默认“张”）。</li>
     *       <li>严禁档案编辑直接篡改库存：忽略前端传入的 {@code stockNum}/{@code remainSheets}，始终以库中当前值为准；仅当 {@code conversionRate} 变更且 {@code recalcMode="B"}（总张数不变模式）时，按总张数 {@code oldStock * oldRate + oldRemain} 重新折算新包装数与散张余量；默认模式 {@code "A"} 保持原包装数与散张余量不变。</li>
     *     </ul>
     *   </li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装更新结果返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（查询原值后执行单表 {@code UPDATE}）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:edit,edu:goods:edit')")}；配合 {@code @Log(title = "物品档案", businessType = BusinessType.UPDATE)} 记录修改审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由 Service 层完成教材年级与记录存在性校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>教材未填年级时抛出 {@code ServiceException("学生教材类物品必须选择适用年级！")}；待修改档案不存在时抛出 {@code ServiceException("待修改的物资档案不存在！")}，均由 {@code GlobalExceptionHandler} 返回错误提示。</li>
     *   <li>边界说明：{@code conversionRate <= 0} 或为 {@code null} 时自动沿用原换算率（避免除零异常）；{@code recalcMode} 为空时默认按模式 {@code "A"} 处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/goods.ts#updateGoods}（页面 {@code pages/stock/goods/index.tsx} 编辑物资提交）及兼容旧路径 {@code PUT /edu/goods}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code PUT /stock/goods} → {@code StockGoodsServiceImpl.updateEduGoods} → {@code StockGoodsMapper.selectEduGoodsByGoodsId}（查原记录）+ {@code StockGoodsMapper.updateEduGoods} → 操作表 {@code edu_goods}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端关闭编辑弹窗并刷新物品档案列表。</li>
     * </ul>
     *
     * @param stockGoods 待更新物品档案对象（需携带有效 {@code goodsId}，变更换算率时可通过 {@code recalcMode} 指定 {@code "A"} 或 {@code "B"} 重算模式）
     * @return {@link AjaxResult} 统一响应对象，更新行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:goods:edit,edu:goods:edit')")
    @Log(title = "物品档案", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody StockGoods stockGoods)
    {
        return toAjax(stockGoodsService.updateEduGoods(stockGoods));
    }

    /**
     * 批量逻辑删除物品档案（仅允许删除当前库存为 0 的物品）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>从路径变量解析待删除的物品主键数组 {@code goodsIds}。</li>
     *   <li>委派 {@link IStockGoodsService#deleteEduGoodsByGoodsIds(Long[])}：逐一检查每个物品的当前库存 {@code stockNum}，若任一物品库存大于 0 则直接中断并抛出业务异常；全部校验通过后执行批量逻辑删除（{@code del_flag = '2'}）。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将删除行数转为统一响应返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（前置全量校验全部通过后才执行单条批量 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:remove,edu:goods:remove')")}；配合 {@code @Log(title = "物品档案", businessType = BusinessType.DELETE)} 记录删除审计日志。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，零库存删除保护在 Service 层强制执行。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>任一物品 {@code stockNum > 0} 时，下游抛出 {@code ServiceException("物品【...】当前库存为 X，必须为0才可删除！")}，整批删除中止且不改动任何记录，由 {@code GlobalExceptionHandler} 返回具体提示。</li>
     *   <li>路径包含非数字 ID 时抛出 {@code MethodArgumentTypeMismatchException}；传入的所有 ID 均不存在时 SQL 影响行数为 0，返回失败响应。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code doupi-web-admin-react/src/api/stock/goods.ts#delGoods}（页面 {@code pages/stock/goods/index.tsx} 删除操作）及兼容旧路径 {@code DELETE /edu/goods/{goodsIds}}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}、{@code @PreAuthorize} 权限切面、{@code @Log} 操作日志切面。</li>
     *   <li>下游交互：{@code DELETE /stock/goods/{goodsIds}} → {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsIds} → {@code StockGoodsMapper.selectEduGoodsByGoodsId}（校验库存为 0）+ {@code StockGoodsMapper.deleteEduGoodsByGoodsIds}（逻辑删除表 {@code edu_goods}，更新 {@code del_flag = '2'}）。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，成功后前端提示并重新加载物品列表。</li>
     * </ul>
     *
     * @param goodsIds 待删除的物品档案主键 ID 数组（路径参数，支持单个如 {@code 5} 或逗号分隔多个如 {@code 5,6}）
     * @return {@link AjaxResult} 统一响应对象，逻辑删除行数 &gt; 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('stock:goods:remove,edu:goods:remove')")
    @Log(title = "物品档案", businessType = BusinessType.DELETE)
	@DeleteMapping("/{goodsIds}")
    public AjaxResult remove(@PathVariable Long[] goodsIds)
    {
        return toAjax(stockGoodsService.deleteEduGoodsByGoodsIds(goodsIds));
    }
}
