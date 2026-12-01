package com.doupi.web.controller.edu;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.doupi.edu.domain.EduMaterialRecord;
import com.doupi.edu.service.IEduMaterialRecordService;

/**
 * 教务日常物资领退工作台控制器（分层：Controller）
 * <p>
 * 所属模块：doupi-admin（管理后台 Web 接入层，对接 doupi-edu 教务业务模块与 doupi-stock 库存模块）。<br>
 * 核心职责：对外暴露教务日常物资领用发放、离职/退学回收、领退单撤销、看板统计、
 * 多维度穿透分析（概览大屏、单品明细、按班级透视、按个人透视）及各类 Excel 审计报表导出接口。<br>
 * 整体功能定位：作为校园教务物资日常流转的统一 HTTP 入口，负责接收前端查询与登记请求、执行基于 RBAC 的方法级鉴权、
 * 记录关键写操作与导出审计日志、注入当前登录操作人身份并编排分页与响应封装，将核心库存校验、事务控制及报表生成委托给业务层。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring Web MVC：提供 {@code @RestController}、{@code @RequestMapping} 等 REST 路由与参数绑定能力</li>
 *   <li>Spring Security：通过 {@code @PreAuthorize("@ss.hasPermi(...)")} 实现按钮级权限校验</li>
 *   <li>自定义日志切面 {@link Log}（{@link BusinessType}）：记录物资发放、回收、撤销及报表导出操作审计日志</li>
 *   <li>基类 {@link BaseController}：提供 PageHelper 分页启动（{@code startPage}）、分页封装（{@code getDataTable}）、
 *       标准响应构造（{@code success}/{@code toAjax}）及登录态用户名提取（{@code getUsername}）</li>
 *   <li>{@link ExcelUtil} / Apache POI：负责单表台账与多工作表综合审计 Excel 的生成与响应流输出</li>
 *   <li>{@link IEduMaterialRecordService}：教务物资领退核心业务服务接口</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 适用于学校教务处日常办公品发放、教师入职教学套件领取、学生选科发书、日常零星文具申领、
 * 教师离职交接回收、学生退学退书、误操作单据作废回滚库存，以及教务/财务对班级和个人物资消耗进行穿透核对与审计归档。
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台 React 前端 API 封装：{@code doupi-web-admin-react/src/api/edu/material.ts}
 *           （供工作台页 {@code pages/edu/material/index.tsx} 与统计分析页 {@code pages/edu/material/report/index.tsx} 调用）</li>
 *       <li>管理后台前端报表下载：{@code doupi-web-admin-react/src/pages/edu/material/report/index.tsx}
 *           通过 {@code downloadExcel} 直接触发 {@code /edu/material/report/export/*} 下载接口</li>
 *       <li>移动端 App（uni-app x）：{@code doupi-app/api/edu.uts} 中的 {@code listEduMaterial} 调用 {@code GET /edu/material/list}</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>业务服务层：{@link IEduMaterialRecordService} → {@code EduMaterialRecordServiceImpl}</li>
 *       <li>数据访问与跨模块依赖：{@code EduMaterialRecordMapper}、{@code EduMaterialRecordItemMapper}、
 *           {@code StockGoodsMapper}、{@code StockOutMapper}、{@code StockOutItemMapper}、{@code IStockSeqService}（{@code StockSeqServiceImpl}）</li>
 *       <li>底层数据存储：MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、
 *           {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_stock_in_item}、{@code edu_class}，
 *           以及 Redis 单号自增序号缓存（key 前缀 {@code seq:edu:}）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/edu/material")
public class EduMaterialController extends BaseController
{
    /**
     * 教务日常物资领退业务服务，承担领退流水增查、库存事务扣减/回补、单据撤销及多维报表统计与 Excel 导出逻辑
     */
    @Autowired
    private IEduMaterialRecordService eduMaterialRecordService;

    /**
     * 查询教务日常领退流水列表（分页）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@code startPage()} 从当前 HTTP 请求解析 {@code pageNum}、{@code pageSize}、排序字段并绑定到 PageHelper 线程上下文；</li>
     *   <li>调用业务层按过滤条件查询未删除（{@code del_flag = '0'}）的领退主记录列表，按经办时间与主键倒序返回；</li>
     *   <li>调用父类 {@code getDataTable(list)} 将查询结果与 PageHelper 统计的总条数封装为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读查询，Controller 与 Service 均未标注 {@code @Transactional}）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有查询条件均为可选过滤参数。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code record} 字段为空或未传查询参数时，返回全部未逻辑删除的流水记录分页数据；</li>
     *   <li>未传分页参数时由 PageHelper 使用默认分页行为；无匹配数据时 {@code rows} 为空集合且 {@code total} 为 0；</li>
     *   <li>时间范围过滤通过 {@link EduMaterialRecord} 继承自 {@code BaseEntity} 的 {@code params.beginTime} / {@code params.endTime} 传入。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#listMaterialRecord}、App 端 {@code doupi-app/api/edu.uts#listEduMaterial}</li>
     *   <li>内部依赖：{@code BaseController#startPage()}、{@code BaseController#getDataTable(List)}、{@code IEduMaterialRecordService#selectEduMaterialRecordList(EduMaterialRecord)}</li>
     *   <li>下游交互：{@code GET /edu/material/list} → {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordList} → {@code EduMaterialRecordMapper#selectEduMaterialRecordList} → MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（JSON 含 {@code code}、{@code msg}、{@code rows}、{@code total}），渲染前端领退流水主表格与分页器</li>
     * </ul>
     * </p>
     *
     * @param record 查询条件对象（Query 参数绑定），支持 {@code recordNo}（流水号模糊）、{@code recordType}（1发放领取/2退还回收）、
     *               {@code businessCategory}（业务场景模糊）、{@code targetType}（1教师/2学生/3班级）、{@code targetName}（领用/归还人模糊）、
     *               {@code className}（班级名模糊）、{@code grade}（年级精确）、{@code subject}（学科模糊）、{@code operator}（经办人模糊）
     *               及 {@code params.beginTime}/{@code params.endTime}（经办日期起止）
     * @return {@link TableDataInfo} 分页表格数据对象，{@code rows} 为 {@link EduMaterialRecord} 列表，{@code total} 为总记录数；
     *         鉴权失败或数据库异常时交由全局异常处理器转换为错误 JSON 响应
     */
    @PreAuthorize("@ss.hasPermi('edu:material:list')")
    @GetMapping("/list")
    public TableDataInfo list(EduMaterialRecord record)
    {
        // 开启 PageHelper 线程级分页拦截，必须紧邻目标查询调用以避免误拦截其他 SQL
        startPage();
        List<EduMaterialRecord> list = eduMaterialRecordService.selectEduMaterialRecordList(record);
        // 提取 PageInfo 总数并包装为管理后台统一的分页数据结构
        return getDataTable(list);
    }

    /**
     * 获取领退记录详细信息（含关联明细物品及当前可用库存）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收路径参数 {@code recordId} 并交由业务层查询领退主记录（过滤 {@code del_flag = '0'}）；</li>
     *   <li>若主记录存在，业务层继续关联查询该单据下的物品明细列表（含各物资当前实时库存 {@code stock_num}）并挂载至 {@code itemList}；</li>
     *   <li>使用父类 {@code success(...)} 封装为标准 {@link AjaxResult} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读查询，Controller 与 Service 均未标注 {@code @Transactional}）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:query')")}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，由 Spring MVC {@code @PathVariable} 校验路径参数类型（非数字将抛出类型转换异常）。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>当 {@code recordId} 对应的记录不存在或已被逻辑删除时，业务层直接返回 {@code null}，不执行明细查询，响应中 {@code data} 为 {@code null}；</li>
     *   <li>当路径参数无法解析为 {@code Long} 时，Spring MVC 抛出 {@code MethodArgumentTypeMismatchException} 并由全局异常处理器拦截。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#getMaterialRecord}（点击领退单“查看详情”弹窗时触发）</li>
     *   <li>内部依赖：{@code BaseController#success(Object)}、{@code IEduMaterialRecordService#selectEduMaterialRecordById(Long)}</li>
     *   <li>下游交互：{@code GET /edu/material/{recordId}} → {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordById} →
     *       {@code EduMaterialRecordMapper#selectEduMaterialRecordById}（查 {@code edu_material_record}）及
     *       {@code EduMaterialRecordItemMapper#selectItemsByRecordId}（联表查 {@code edu_material_record_item} LEFT JOIN {@code edu_goods}）</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为含 {@code itemList} 的 {@link EduMaterialRecord}），用于详情抽屉/弹窗展示单据及明细</li>
     * </ul>
     * </p>
     *
     * @param recordId 领退记录主键 ID（路径参数，必填正整数）
     * @return {@link AjaxResult} 标准响应对象，成功时 {@code code=200}、{@code data} 为 {@link EduMaterialRecord}（含 {@code itemList}）；
     *         记录不存在时 {@code data} 为 {@code null}
     */
    @PreAuthorize("@ss.hasPermi('edu:material:query')")
    @GetMapping(value = "/{recordId}")
    public AjaxResult getInfo(@PathVariable("recordId") Long recordId)
    {
        return success(eduMaterialRecordService.selectEduMaterialRecordById(recordId));
    }

    /**
     * 教务物资发放登记（教师办公品 / 日常零星文具 / 学生发书，严格事务扣减库存并生成流水）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从服务端登录上下文提取当前操作人用户名并强制覆盖写入 {@code record.createBy}，防止前端篡改创建人身份；</li>
     *   <li>调用业务层 {@code grantMaterial(record)} 在单一数据库事务中执行：
     *       校验明细非空、领用人非空、物资存在且库存充足 → 生成 {@code LY} 前缀业务单号并插入主流水 →
     *       条件原子扣减各物资库存（{@code stock_num >= quantity}）并批量写入明细 →
     *       尽力同步写入全校出库单主从表（{@code CK} 单号，异常捕获不阻断主发放事务）；</li>
     *   <li>调用父类 {@code toAjax(rows)} 将影响行数转换为标准成功/失败 {@link AjaxResult}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Controller 层无事务注解；下游 {@code EduMaterialRecordServiceImpl#grantMaterial} 标注
     * {@code @Transactional(rollbackFor = Exception.class)}，任一校验失败或并发扣减失败均触发整体回滚。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:grant')")}。<br>
     * 操作日志：{@code @Log(title = "教务物资发放", businessType = BusinessType.INSERT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，由下游 Service 层进行必填项与库存数量业务校验。
     * </p>
     * <p>
     * 异常说明：
     * <ul>
     *   <li>抛出 {@code ServiceException}：明细列表为空、领用人姓名为空、明细未选物资、领用数量 {@code <= 0}、
     *       物资不存在、当前库存不足、或并发扣减返回 0 行时抛出，事务回滚并由全局异常处理器返回可读业务错误消息。</li>
     * </ul>
     * </p>
     * <p>
     * 边界与并发处理：
     * <ul>
     *   <li>并发超卖防护：底层 {@code StockGoodsMapper#deductStock} 使用 {@code where goods_id = #{goodsId} and stock_num >= #{num}}
     *       原子条件更新，若并发竞争导致受影响行数为 0 则立即抛异常回滚；</li>
     *   <li>缺省值兜底：未传 {@code operateTime} 时默认取当前时间，未传 {@code operator} 时回退取 {@code createBy} 或 {@code "教务处"}；</li>
     *   <li>下游同步容错：同步生成 {@code edu_stock_out} / {@code edu_stock_out_item} 时采用 {@code try-catch} 吞掉非关键异常，避免影响教务主发放流程。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#grantMaterial}（教务物资工作台“物资发放登记”表单提交）</li>
     *   <li>内部依赖：{@code BaseController#getUsername()}、{@code BaseController#toAjax(int)}、{@code IEduMaterialRecordService#grantMaterial(EduMaterialRecord)}</li>
     *   <li>下游交互：{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl#grantMaterial} →
     *       {@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code deductStock}（表 {@code edu_goods}）、
     *       {@code IStockSeqService#generateNo("LY"/"CK")}（Redis 缓存 {@code seq:edu:*} 及表 {@code edu_stock_out}）、
     *       {@code EduMaterialRecordMapper#insertEduMaterialRecord}（表 {@code edu_material_record}）、
     *       {@code EduMaterialRecordItemMapper#batchInsertRecordItems}（表 {@code edu_material_record_item}）、
     *       {@code StockOutMapper#insertEduStockOut}（表 {@code edu_stock_out}）、
     *       {@code StockOutItemMapper#batchInsertStockOutItems}（表 {@code edu_stock_out_item}）</li>
     *   <li>返回流向：返回 {@link AjaxResult}（成功 {@code code=200}，失败 {@code code=500} 含错误原因），前端据此刷新台账列表与看板统计</li>
     * </ul>
     * </p>
     *
     * @param record 发放登记请求体（JSON），核心字段包括 {@code targetName}（领用人姓名，必填）、{@code targetType}（1教师/2学生/3班级）、
     *               {@code businessCategory}（业务场景）、{@code classId}/{@code className}/{@code grade}/{@code subject}、
     *               {@code kitId}/{@code kitName}（可选套装信息）、{@code imageUrl}（签领凭证图，可选）、
     *               {@code itemList}（发放物资明细列表，非空，每项需含 {@code goodsId} 及大于 0 的 {@code quantity}）
     * @return {@link AjaxResult} 操作结果，受影响行数 {@code > 0} 时返回成功，否则返回失败；业务校验不通过时抛出 {@code ServiceException}
     */
    @PreAuthorize("@ss.hasPermi('edu:material:grant')")
    @Log(title = "教务物资发放", businessType = BusinessType.INSERT)
    @PostMapping("/grant")
    public AjaxResult grant(@RequestBody EduMaterialRecord record)
    {
        // 从 Spring Security 会话推导创建人，避免信任前端传入的 createBy 字段
        record.setCreateBy(getUsername());
        // 将主记录写入影响行数映射为统一的 AjaxResult 响应
        return toAjax(eduMaterialRecordService.grantMaterial(record));
    }

    /**
     * 教务物资退还回收登记（教师离职收回 / 学生退学退书，完好品自动累加回仓）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从当前服务端会话获取登录用户名写入 {@code record.createBy}；</li>
     *   <li>调用业务层 {@code returnMaterial(record)} 在事务中校验归还明细与归还人、补全物资快照信息、
     *       生成 {@code HS} 前缀单号并写入回收主流水（{@code recordType = "2"}）；</li>
     *   <li>业务层遍历明细：仅当物品状态为空、{@code "完好"} 或 {@code "可再用"} 时自动累加库存回仓，磨损/损坏品仅记流水不回补可用库存；</li>
     *   <li>批量保存明细并通过 {@code toAjax(rows)} 封装响应返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Controller 层无事务注解；下游 {@code EduMaterialRecordServiceImpl#returnMaterial} 标注
     * {@code @Transactional(rollbackFor = Exception.class)}。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:recovery')")}。<br>
     * 操作日志：{@code @Log(title = "教务物资回收", businessType = BusinessType.INSERT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，由下游 Service 层执行非空与数量合法性校验。
     * </p>
     * <p>
     * 异常说明：
     * <ul>
     *   <li>抛出 {@code ServiceException}：退还明细为空、归还人姓名为空、明细缺少 {@code goodsId} 或退还数量 {@code <= 0} 时抛出并回滚事务。</li>
     * </ul>
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若明细中某 {@code goodsId} 在物资主表查不到记录，Service 不抛错（保留前端传入的品名/规格），但仍计入总数量与明细；</li>
     *   <li>损坏或报损物品（{@code itemStatus} 非空且不为 {@code "完好"}/{@code "可再用"}）跳过库存回补，防止脏库存污染可发放数量。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#returnMaterial}（教务物资工作台“退还回收登记”表单提交）</li>
     *   <li>内部依赖：{@code BaseController#getUsername()}、{@code BaseController#toAjax(int)}、{@code IEduMaterialRecordService#returnMaterial(EduMaterialRecord)}</li>
     *   <li>下游交互：{@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl#returnMaterial} →
     *       {@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code addStock}（表 {@code edu_goods}）、
     *       {@code IStockSeqService#generateNo("HS")}（Redis 缓存 {@code seq:edu:HS:*}）、
     *       {@code EduMaterialRecordMapper#insertEduMaterialRecord}（表 {@code edu_material_record}）、
     *       {@code EduMaterialRecordItemMapper#batchInsertRecordItems}（表 {@code edu_material_record_item}）</li>
     *   <li>返回流向：返回 {@link AjaxResult}，通知前端回收登记成功并刷新领退流水与实时看板</li>
     * </ul>
     * </p>
     *
     * @param record 退还回收登记请求体（JSON），需包含 {@code targetName}（归还人姓名，必填）与非空 {@code itemList}
     *               （每项包含 {@code goodsId}、正整数 {@code quantity} 及可选 {@code itemStatus} 如“完好/可再用/轻微磨损/损坏报损”）
     * @return {@link AjaxResult} 标准响应对象，成功返回 {@code code=200}；业务校验不通过时抛出 {@code ServiceException}
     */
    @PreAuthorize("@ss.hasPermi('edu:material:recovery')")
    @Log(title = "教务物资回收", businessType = BusinessType.INSERT)
    @PostMapping("/recovery")
    public AjaxResult recovery(@RequestBody EduMaterialRecord record)
    {
        // 统一由服务端注入当前登录操作人，确保回收审计留痕真实可靠
        record.setCreateBy(getUsername());
        return toAjax(eduMaterialRecordService.returnMaterial(record));
    }

    /**
     * 撤销领退单（作废单据并自动反向回滚库存）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>按 {@code recordId} 交由业务层在事务内加载领退主记录，校验记录存在且当前非已撤销状态（{@code status != "1"}）；</li>
     *   <li>查询单据全部物品明细，按原单据类型执行库存逆操作：
     *       原为发放单（{@code recordType = "1"}）则累加加回库存；原为回收单（{@code recordType = "2"}）则对原完好/可再用回仓明细重新扣减库存；</li>
     *   <li>将主记录状态更新为 {@code "1"}（已撤销）并刷新 {@code updateTime}，通过 {@code toAjax(rows)} 返回执行结果。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Controller 层无事务注解；下游 {@code EduMaterialRecordServiceImpl#cancelRecord} 标注
     * {@code @Transactional(rollbackFor = Exception.class)}，保证库存回滚与单据状态更新的原子性。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:edit')")}。<br>
     * 操作日志：{@code @Log(title = "撤销领退单", businessType = BusinessType.UPDATE)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，由 {@code @PathVariable} 保证 {@code recordId} 合法数值类型。
     * </p>
     * <p>
     * 异常说明：
     * <ul>
     *   <li>抛出 {@code ServiceException}：目标领退记录不存在或已处于撤销状态（{@code status = "1"}）时抛出，防止重复撤销导致库存翻倍/错乱。</li>
     * </ul>
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>幂等防重：通过检查 {@code "1".equals(record.getStatus())} 拦截重复撤销请求；</li>
     *   <li>撤销回收单时，仅对当时触发过 {@code addStock} 的“空状态/完好/可再用”明细执行 {@code deductStock}，损坏品不误扣库存；</li>
     *   <li>撤销后单据保留在流水表中供审计追溯，但所有看板与统计报表 SQL 均通过 {@code status = '0'} 自动排除已撤销单据。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#cancelMaterialRecord}（流水列表行操作“撤销”确认后触发）</li>
     *   <li>内部依赖：{@code BaseController#toAjax(int)}、{@code IEduMaterialRecordService#cancelRecord(Long)}</li>
     *   <li>下游交互：{@code PUT /edu/material/cancel/{recordId}} → {@code EduMaterialRecordServiceImpl#cancelRecord} →
     *       {@code EduMaterialRecordMapper#selectEduMaterialRecordById} / {@code updateEduMaterialRecord}（表 {@code edu_material_record}）、
     *       {@code EduMaterialRecordItemMapper#selectItemsByRecordId}（表 {@code edu_material_record_item} LEFT JOIN {@code edu_goods}）、
     *       {@code StockGoodsMapper#addStock} / {@code deductStock}（表 {@code edu_goods}）</li>
     *   <li>返回流向：返回 {@link AjaxResult}，前端提示撤销结果并重新拉取流水列表与看板统计</li>
     * </ul>
     * </p>
     *
     * @param recordId 待撤销的领退记录主键 ID（路径参数，必填）
     * @return {@link AjaxResult} 操作结果，更新成功返回 {@code code=200}；记录不存在或已撤销时抛出 {@code ServiceException}
     */
    @PreAuthorize("@ss.hasPermi('edu:material:edit')")
    @Log(title = "撤销领退单", businessType = BusinessType.UPDATE)
    @PutMapping("/cancel/{recordId}")
    public AjaxResult cancel(@PathVariable("recordId") Long recordId)
    {
        return toAjax(eduMaterialRecordService.cancelRecord(recordId));
    }

    /**
     * 获取日常领退工作台看板统计数据
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用业务层聚合查询所有未删除且状态正常（{@code del_flag = '0' and status = '0'}）的领退记录；</li>
     *   <li>一次性统计今日发放笔数/件数、今日回收笔数/件数、累计领用教师人数/学生人数、历史累计发放/回收总件数；</li>
     *   <li>通过 {@code success(...)} 封装为标准 {@link AjaxResult} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读聚合查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。<br>
     * 参数校验：无入参。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>当业务表尚无任何正常单据时，SQL 全部统计字段均使用 {@code coalesce(..., 0)} 兜底返回 0，避免前端卡片出现 {@code null} 或 {@code NaN}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#getMaterialStats}（工作台顶部统计卡片加载及每次发放/回收/撤销后刷新）</li>
     *   <li>内部依赖：{@code BaseController#success(Object)}、{@code IEduMaterialRecordService#selectMaterialDashboardStats()}</li>
     *   <li>下游交互：{@code GET /edu/material/stats} → {@code EduMaterialRecordServiceImpl#selectMaterialDashboardStats} →
     *       {@code EduMaterialRecordMapper#selectMaterialDashboardStats} → MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：返回 {@link AjaxResult}，{@code data} 为 {@code Map<String, Object>}，包含 {@code todayGrantCount}、{@code todayGrantQuantity}、
     *       {@code todayReturnCount}、{@code todayReturnQuantity}、{@code totalTeacherCount}、{@code totalStudentCount}、
     *       {@code grandTotalGrantQty}、{@code grandTotalReturnQty}，供工作台顶部 KPI 卡片展示</li>
     * </ul>
     * </p>
     *
     * @return {@link AjaxResult} 标准响应对象，{@code data} 为上述 8 个看板聚合指标组成的键值映射
     */
    @PreAuthorize("@ss.hasPermi('edu:material:list')")
    @GetMapping("/stats")
    public AjaxResult getStats()
    {
        return success(eduMaterialRecordService.selectMaterialDashboardStats());
    }

    /**
     * 导出教务日常物资领退主流水台账（Excel）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>按筛选条件查询全部符合条件的领退主记录列表（不调用 {@code startPage()}，确保导出全量匹配数据而非当前单页）；</li>
     *   <li>基于 {@link EduMaterialRecord} 上的 {@code @Excel} 注解配置构造 {@link ExcelUtil} 实例；</li>
     *   <li>将工作表命名为“教务日常物资领退台账”并直接以二进制文件流写入 {@link HttpServletResponse}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读查询并输出文件流）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。<br>
     * 操作日志：{@code @Log(title = "教务物资领退台账", businessType = BusinessType.EXPORT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤参数可选。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当查询结果为空集合时，仍正常生成含表头的空 Excel 文件流供下载；</li>
     *   <li>流写出异常由 {@link ExcelUtil#exportExcel} 内部捕获记录日志，接口返回类型为 {@code void}，不额外返回 JSON 体。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：教务物资领退流水台账导出入口（HTTP POST 文件流下载请求）</li>
     *   <li>内部依赖：{@code IEduMaterialRecordService#selectEduMaterialRecordList(EduMaterialRecord)}、{@code ExcelUtil#exportExcel(HttpServletResponse, List, String)}</li>
     *   <li>下游交互：{@code POST /edu/material/export} → {@code EduMaterialRecordServiceImpl#selectEduMaterialRecordList} →
     *       {@code EduMaterialRecordMapper#selectEduMaterialRecordList} → MySQL 表 {@code edu_material_record}</li>
     *   <li>返回流向：直接向 {@link HttpServletResponse} 输出 Excel 二进制流，浏览器触发附件下载</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于设置下载响应头并输出 Excel 字节流
     * @param record   导出过滤条件对象（表单/查询参数绑定），筛选口径与 {@link #list(EduMaterialRecord)} 完全一致
     */
    @PreAuthorize("@ss.hasPermi('edu:material:export')")
    @Log(title = "教务物资领退台账", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, EduMaterialRecord record)
    {
        // 此处刻意不调用 startPage()，以导出当前筛选条件下的全量台账记录
        List<EduMaterialRecord> list = eduMaterialRecordService.selectEduMaterialRecordList(record);
        // 复用实体类 @Excel 注解自动完成字典值转换（如 1=发放领取、0=正常）与列宽格式化
        ExcelUtil<EduMaterialRecord> util = new ExcelUtil<EduMaterialRecord>(EduMaterialRecord.class);
        util.exportExcel(response, list, "教务日常物资领退台账");
    }

    /**
     * 获取物资领退统计大屏概览与多维图表数据
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>通过 {@code @RequestParam Map<String, Object>} 动态接收统计分析页的筛选条件（时间范围、年级、班级、对象类型、物资品类等）；</li>
     *   <li>调用业务层 {@code selectReportSummary(params)} 依次聚合 5 组分析数据并组装为 {@code EduMaterialReportSummaryVo}：
     *       KPI 核心指标卡（发放/回收/净领用件数、参与人次、覆盖班级数、单据数、按最近入库单价折算的估算总金额）、
     *       物资品类分布环形图数据、各班级净领用排行 TOP10 柱状图数据、近 12 个月领退走势折线图数据及高频领用物资 TOP8 榜单；</li>
     *   <li>使用 {@code success(...)} 封装为标准 {@link AjaxResult} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读多维度聚合查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，动态过滤参数均为可选。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code params} 为空 Map 时默认统计全量有效单据（{@code del_flag = '0' AND status = '0'}）；</li>
     *   <li>当区间内无任何数据时，KPI 数值由 SQL {@code COALESCE} 与 Service 默认值兜底为 {@code 0} / {@code BigDecimal.ZERO}，图表列表返回空集合；</li>
     *   <li>使用 {@code Map<String, Object>} 接收参数是为了与多张统计 SQL 的灵活筛选字段保持统一透传，避免为不同报表重复定义查询 DTO。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#getMaterialReportSummary}（统计分析大屏页 {@code pages/edu/material/report/index.tsx} 初始化及筛选条件变化时调用）</li>
     *   <li>内部依赖：{@code BaseController#success(Object)}、{@code IEduMaterialRecordService#selectReportSummary(Map)}</li>
     *   <li>下游交互：{@code GET /edu/material/report/summary} → {@code EduMaterialRecordServiceImpl#selectReportSummary} →
     *       {@code EduMaterialRecordMapper} 的 {@code selectReportSummaryKpi}、{@code selectReportCategoryPie}、{@code selectReportClassRank}、
     *       {@code selectReportMonthlyTrend}、{@code selectReportTopGoods} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_stock_in_item}、{@code edu_class}</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code EduMaterialReportSummaryVo}），驱动统计分析页顶部 KPI 卡片及 4 组可视化图表渲染</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（Query 参数），支持 {@code recordType}、{@code businessCategory}、{@code targetType}、
     *               {@code targetName}、{@code grade}、{@code classId}、{@code className}、{@code goodsId}、{@code goodsName}、
     *               {@code category}、{@code beginTime}、{@code endTime}、{@code beginMonth} 等可选条件
     * @return {@link AjaxResult} 标准响应对象，{@code data} 为 {@code EduMaterialReportSummaryVo} 统计大屏聚合视图对象
     */
    @PreAuthorize("@ss.hasPermi('edu:material:list')")
    @GetMapping("/report/summary")
    public AjaxResult getReportSummary(@org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        return success(eduMaterialRecordService.selectReportSummary(params));
    }

    /**
     * 查询最细化领退台账列表（分页，单品粒度穿透至各班、个人及各个物资）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@code startPage()} 绑定当前请求的 PageHelper 分页参数；</li>
     *   <li>调用业务层将主流水与物品明细、物资主档、班级表及最近入库单价关联展开，按经办时间与明细主键倒序返回单品级记录；</li>
     *   <li>调用 {@code getDataTable(list)} 封装分页总数与当前页列表为 {@link TableDataInfo} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读联表分页查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，过滤条件通过 {@code Map} 动态透传且全部可选。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>仅统计正常有效单据（{@code r.del_flag = '0' AND r.status = '0'}），已撤销单据自动剔除；</li>
     *   <li>若单据未记录班级名称则子查询 {@code edu_class} 补全，仍为空时默认展示“通用公用”；无历史入库单价时单价与金额兜底为 {@code 0.00}；</li>
     *   <li>注意分页参数 {@code pageNum}/{@code pageSize} 也会进入 {@code params}，但 Mapper XML 仅读取显式声明的业务筛选键，不受影响。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#listMaterialReportDetail}（统计分析页“最细化穿透台账”Tab 表格）</li>
     *   <li>内部依赖：{@code BaseController#startPage()}、{@code BaseController#getDataTable(List)}、{@code IEduMaterialRecordService#selectDetailReportList(Map)}</li>
     *   <li>下游交互：{@code GET /edu/material/report/detail} → {@code EduMaterialRecordServiceImpl#selectDetailReportList} →
     *       {@code EduMaterialRecordMapper#selectDetailReportList} →
     *       MySQL 表 {@code edu_material_record} JOIN {@code edu_material_record_item} LEFT JOIN {@code edu_goods}，并子查询 {@code edu_class} 与 {@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（{@code rows} 为 {@code EduMaterialDetailReportVo} 列表），用于前端单品级明细表格与下钻核查</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（Query 参数），支持 {@code recordType}、{@code businessCategory}、{@code targetType}、
     *               {@code targetName}、{@code grade}、{@code classId}、{@code className}、{@code goodsId}、{@code goodsName}、
     *               {@code category}、{@code beginTime}、{@code endTime} 等条件及分页参数
     * @return {@link TableDataInfo} 分页结果对象，{@code rows} 为最细化单品台账 {@code EduMaterialDetailReportVo} 集合，{@code total} 为明细总条数
     */
    @PreAuthorize("@ss.hasPermi('edu:material:list')")
    @GetMapping("/report/detail")
    public TableDataInfo getReportDetailList(@org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 紧邻查询前启用 PageHelper，确保只对单品明细查询生效
        startPage();
        List<com.doupi.edu.domain.vo.EduMaterialDetailReportVo> list = eduMaterialRecordService.selectDetailReportList(params);
        return getDataTable(list);
    }

    /**
     * 导出最细化领退台账（各班、个人、各个物资单品穿透 Excel）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectDetailReportList(params)} 全量查询符合条件的单品明细台账（不启用分页）；</li>
     *   <li>基于 {@code EduMaterialDetailReportVo} 的 {@code @Excel} 注解配置创建 {@link ExcelUtil}；</li>
     *   <li>生成工作表“物资领用最细化穿透台账”并将 Excel 文件流写入 {@link HttpServletResponse}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读查询并输出文件流）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。<br>
     * 操作日志：{@code @Log(title = "物资领用最细化穿透台账", businessType = BusinessType.EXPORT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤参数可选。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>筛选条件为空或无匹配明细时导出仅含表头的空工作表；</li>
     *   <li>由于最细化明细为平铺单表结构，无需合并单元格，因此直接使用通用 {@link ExcelUtil} 导出，区别于下方需要合并单元格的班级/个人透视报表。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/pages/edu/material/report/index.tsx} 通过 {@code downloadExcel('/edu/material/report/export/detail', ...)} 触发</li>
     *   <li>内部依赖：{@code IEduMaterialRecordService#selectDetailReportList(Map)}、{@code ExcelUtil#exportExcel(HttpServletResponse, List, String)}</li>
     *   <li>下游交互：{@code POST /edu/material/report/export/detail} → {@code EduMaterialRecordServiceImpl#selectDetailReportList} →
     *       {@code EduMaterialRecordMapper#selectDetailReportList} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：直接向 {@link HttpServletResponse} 写出 {@code .xlsx} 二进制流，由前端下载工具保存为“物资领用最细化穿透台账.xlsx”</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于输出 Excel 附件流
     * @param params   动态导出过滤参数集合（与 {@link #getReportDetailList(Map)} 口径一致）
     */
    @PreAuthorize("@ss.hasPermi('edu:material:export')")
    @Log(title = "物资领用最细化穿透台账", businessType = BusinessType.EXPORT)
    @PostMapping("/report/export/detail")
    public void exportReportDetail(HttpServletResponse response, @org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 不开启分页，导出满足过滤条件的全部单品明细流水
        List<com.doupi.edu.domain.vo.EduMaterialDetailReportVo> list = eduMaterialRecordService.selectDetailReportList(params);
        // 平铺明细表无需复杂跨行合并，直接使用框架通用 ExcelUtil 按 VO 注解导出
        ExcelUtil<com.doupi.edu.domain.vo.EduMaterialDetailReportVo> util = new ExcelUtil<>(com.doupi.edu.domain.vo.EduMaterialDetailReportVo.class);
        util.exportExcel(response, list, "物资领用最细化穿透台账");
    }

    /**
     * 查询各班级物资领用汇总透视列表（分页）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@code startPage()} 绑定 PageHelper 分页参数；</li>
     *   <li>调用业务层按 {@code (class_id, grade)} 分组聚合有效单据，统计各班级的领用单据数、净领用总件数（发放加、回收减）、
     *       涉及物资品类数、领用人次、按最近入库单价估算的总估值及主要物资摘要，按净领用总件数倒序返回；</li>
     *   <li>使用 {@code getDataTable(list)} 封装分页总数与列表数据返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读分组聚合分页查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤参数可选。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>无关联班级的公用/个人单据以 {@code classId = 0}、{@code grade = "全校通用"}、{@code className = "通用公用"} 归集，避免漏算；</li>
     *   <li>若某班级仅有回收单或回收量大于发放量，{@code totalQuantity} 与 {@code totalAmount} 允许为负值以真实反映净变动。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#listMaterialReportByClass}（统计分析页“按班级透视”Tab 表格）</li>
     *   <li>内部依赖：{@code BaseController#startPage()}、{@code BaseController#getDataTable(List)}、{@code IEduMaterialRecordService#selectClassStatList(Map)}</li>
     *   <li>下游交互：{@code GET /edu/material/report/by-class} → {@code EduMaterialRecordServiceImpl#selectClassStatList} →
     *       {@code EduMaterialRecordMapper#selectClassStatList} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（{@code rows} 为 {@code EduMaterialClassStatVo} 列表），用于前端班级维度透视表展示</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（Query 参数），支持 {@code recordType}、{@code businessCategory}、{@code targetType}、
     *               {@code targetName}、{@code grade}、{@code classId}、{@code className}、{@code goodsId}、{@code goodsName}、
     *               {@code category}、{@code beginTime}、{@code endTime} 等条件及分页参数
     * @return {@link TableDataInfo} 分页结果对象，{@code rows} 为 {@code EduMaterialClassStatVo} 集合，{@code total} 为班级分组总数
     */
    @PreAuthorize("@ss.hasPermi('edu:material:list')")
    @GetMapping("/report/by-class")
    public TableDataInfo getReportByClass(@org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 启用分页，仅作用于接下来的班级汇总分组查询
        startPage();
        List<com.doupi.edu.domain.vo.EduMaterialClassStatVo> list = eduMaterialRecordService.selectClassStatList(params);
        return getDataTable(list);
    }

    /**
     * 导出各班级物资领用汇总透视表（定制合并单元格 Excel）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>将 {@link HttpServletResponse} 与筛选参数 {@code params} 直接委托给业务层 {@code exportClassReport}；</li>
     *   <li>业务层使用 Apache POI {@code XSSFWorkbook} 构建“各班级物资领用透视表”工作表：
     *       分别查询班级汇总数据与班级单品明细，按 {@code classId + "_" + grade} 聚合，每个物资占独立一行，
     *       当单个班级领用多种物资时纵向合并左侧第 0~5 列（所属年级、班级名称、单据数、总件数、总估值、领用人次）；</li>
     *   <li>设置标准 {@code .xlsx} MIME 类型与 UTF-8 编码下载头并将工作簿直接写入响应输出流。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读查询并生成 POI 工作簿流）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。<br>
     * 操作日志：{@code @Log(title = "各班级物资领用透视表", businessType = BusinessType.EXPORT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤参数可选。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@code ServiceException}：当 POI 构建工作簿或向响应流写入失败时，业务层捕获异常并包装为 {@code ServiceException} 抛出；</li>
     *   <li>某班级存在汇总行但无单品明细时，业务层输出单行并用占位符 {@code "-"} / {@code 0} 填充右侧物资列，确保表格结构完整不越界。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/pages/edu/material/report/index.tsx} 通过 {@code downloadExcel('/edu/material/report/export/by-class', ...)} 触发</li>
     *   <li>内部依赖：{@code IEduMaterialRecordService#exportClassReport(HttpServletResponse, Map)}</li>
     *   <li>下游交互：{@code POST /edu/material/report/export/by-class} → {@code EduMaterialRecordServiceImpl#exportClassReport} →
     *       {@code EduMaterialRecordMapper#selectClassStatList} 与 {@code selectClassGoodsItemsList} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：由业务层直接向 {@link HttpServletResponse} 写出定制样式与合并单元格的 {@code .xlsx} 附件流</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于设置附件头并输出 {@code .xlsx} 二进制流
     * @param params   动态导出过滤参数集合（与 {@link #getReportByClass(Map)} 口径一致）
     */
    @PreAuthorize("@ss.hasPermi('edu:material:export')")
    @Log(title = "各班级物资领用透视表", businessType = BusinessType.EXPORT)
    @PostMapping("/report/export/by-class")
    public void exportReportByClass(HttpServletResponse response, @org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 该报表需要按班级对多行单品明细进行左侧列纵向合并单元格，超出通用 ExcelUtil 能力，故委托 Service 直接用 POI 构建
        eduMaterialRecordService.exportClassReport(response, params);
    }

    /**
     * 查询个人（教师 / 学生 / 班级公用）物资领用汇总透视列表（分页）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>调用父类 {@code startPage()} 绑定当前请求的 PageHelper 分页参数；</li>
     *   <li>调用业务层按 {@code (target_type, target_name)} 分组聚合有效领退单据，汇总每位人员（或班级公用）的领用次数、
     *       净领用件数、领用品类数、估算总金额及主要领用清单，按净领用件数倒序返回；</li>
     *   <li>调用 {@code getDataTable(list)} 封装分页响应 {@link TableDataInfo} 返回。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读分组聚合分页查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:list')")}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，过滤条件通过 {@code Map} 动态透传且全部可选。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>同一人员多次领用跨班级或无班级时，SQL 通过 {@code MAX(r.class_name)} 与 {@code edu_class} 子查询兜底展示，无班级时返回 {@code "-"}；</li>
     *   <li>已撤销单据（{@code status = '1'}）及逻辑删除单据（{@code del_flag != '0'}）均不计入个人统计。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/api/edu/material.ts#listMaterialReportByPerson}（统计分析页“按个人透视”Tab 表格）</li>
     *   <li>内部依赖：{@code BaseController#startPage()}、{@code BaseController#getDataTable(List)}、{@code IEduMaterialRecordService#selectPersonStatList(Map)}</li>
     *   <li>下游交互：{@code GET /edu/material/report/by-person} → {@code EduMaterialRecordServiceImpl#selectPersonStatList} →
     *       {@code EduMaterialRecordMapper#selectPersonStatList} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：返回 {@link TableDataInfo}（{@code rows} 为 {@code EduMaterialPersonStatVo} 列表），供前端个人领用对账表格展示</li>
     * </ul>
     * </p>
     *
     * @param params 动态查询过滤参数集合（Query 参数），支持 {@code recordType}、{@code businessCategory}、{@code targetType}、
     *               {@code targetName}、{@code grade}、{@code classId}、{@code className}、{@code goodsId}、{@code goodsName}、
     *               {@code category}、{@code beginTime}、{@code endTime} 等条件及分页参数
     * @return {@link TableDataInfo} 分页结果对象，{@code rows} 为 {@code EduMaterialPersonStatVo} 集合，{@code total} 为人员分组总数
     */
    @PreAuthorize("@ss.hasPermi('edu:material:list')")
    @GetMapping("/report/by-person")
    public TableDataInfo getReportByPerson(@org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 启用分页拦截，仅作用于接下来的个人维度汇总查询
        startPage();
        List<com.doupi.edu.domain.vo.EduMaterialPersonStatVo> list = eduMaterialRecordService.selectPersonStatList(params);
        return getDataTable(list);
    }

    /**
     * 导出个人（教师 / 学生）物资领用汇总对账单（定制合并单元格 Excel）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>将 {@link HttpServletResponse} 与筛选参数 {@code params} 委托给业务层 {@code exportPersonReport}；</li>
     *   <li>业务层使用 Apache POI 构建“个人物资领用对账单”工作表：分别查询个人汇总列表与个人单品明细，
     *       按 {@code targetType + "_" + targetName} 聚合，每个物资占独立一行，多品领用时纵向合并左侧第 0~7 列人员及汇总信息；</li>
     *   <li>将生成的 {@code .xlsx} 文件流直接写入响应输出流供浏览器下载。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读查询并生成 POI 工作簿流）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。<br>
     * 操作日志：{@code @Log(title = "个人物资领用汇总表", businessType = BusinessType.EXPORT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤参数可选。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@code ServiceException}：POI 生成或写流发生异常时，业务层封装并抛出 {@code ServiceException}；</li>
     *   <li>若人员汇总行无对应单品明细，右侧物资列自动填充占位符与 0 值，避免空指针或单元格缺失。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/pages/edu/material/report/index.tsx} 通过 {@code downloadExcel('/edu/material/report/export/by-person', ...)} 触发</li>
     *   <li>内部依赖：{@code IEduMaterialRecordService#exportPersonReport(HttpServletResponse, Map)}</li>
     *   <li>下游交互：{@code POST /edu/material/report/export/by-person} → {@code EduMaterialRecordServiceImpl#exportPersonReport} →
     *       {@code EduMaterialRecordMapper#selectPersonStatList} 与 {@code selectPersonGoodsItemsList} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：由业务层直接向 {@link HttpServletResponse} 写出 {@code .xlsx} 对账单文件流</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于输出 Excel 附件流
     * @param params   动态导出过滤参数集合（与 {@link #getReportByPerson(Map)} 口径一致）
     */
    @PreAuthorize("@ss.hasPermi('edu:material:export')")
    @Log(title = "个人物资领用汇总表", businessType = BusinessType.EXPORT)
    @PostMapping("/report/export/by-person")
    public void exportReportByPerson(HttpServletResponse response, @org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 同班级透视表，因需按人员合并左侧 0~7 列单元格并定制金额/整数样式，直接委托 Service 层使用 POI 输出
        eduMaterialRecordService.exportPersonReport(response, params);
    }

    /**
     * 导出多工作表（Workbook）全维度综合审计报表（Excel）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>将 {@link HttpServletResponse} 与筛选参数 {@code params} 委托给业务层 {@code exportComprehensiveReport}；</li>
     *   <li>业务层在同一个 {@code XSSFWorkbook} 内按统一视觉样式依次构建 4 个审计工作表：
     *       Sheet 1「全校概览与指标」（7 项核心 KPI 指标汇总）、
     *       Sheet 2「各班级领用透视」（按班级合并左侧 6 列、单品分行展开）、
     *       Sheet 3「个人领用对账单」（按人员合并左侧 8 列、单品分行展开）、
     *       Sheet 4「最细化穿透流水清单」（20 列全字段单品级明细流水）；</li>
     *   <li>冻结表头行并设置 UTF-8 附件响应头，将完整多 Sheet 工作簿写出至 HTTP 响应流。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无事务（只读多维度聚合查询并生成多 Sheet 工作簿流）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:material:export')")}。<br>
     * 操作日志：{@code @Log(title = "物资领用综合审计报表", businessType = BusinessType.EXPORT)}。<br>
     * 参数校验：未标注 {@code @Validated}/{@code @Valid}，所有过滤参数可选。
     * </p>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出 {@code ServiceException}：任一 Sheet 构建或输出流写入失败时，业务层捕获异常并抛出 {@code ServiceException}（{@code try-with-resources} 确保 {@code XSSFWorkbook} 句柄安全释放）；</li>
     *   <li>当时间跨度大、单品流水条数较多时，该接口会执行多组全量聚合查询并在内存中构建 {@code XSSFWorkbook}，前端导出前应尽量搭配时间或年级条件筛选以控制单次导出体量。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：React 管理后台 {@code src/pages/edu/material/report/index.tsx} 通过 {@code downloadExcel('/edu/material/report/export/comprehensive', ...)} 触发</li>
     *   <li>内部依赖：{@code IEduMaterialRecordService#exportComprehensiveReport(HttpServletResponse, Map)}</li>
     *   <li>下游交互：{@code POST /edu/material/report/export/comprehensive} → {@code EduMaterialRecordServiceImpl#exportComprehensiveReport} →
     *       依次调用 {@code selectReportSummary}、{@code selectClassStatList}、{@code selectClassGoodsItemsList}、
     *       {@code selectPersonStatList}、{@code selectPersonGoodsItemsList}、{@code selectDetailReportList} →
     *       MySQL 表 {@code edu_material_record}、{@code edu_material_record_item}、{@code edu_goods}、{@code edu_class}、{@code edu_stock_in_item}</li>
     *   <li>返回流向：由业务层直接向 {@link HttpServletResponse} 输出含 4 个工作表的 {@code .xlsx} 综合审计报表文件流</li>
     * </ul>
     * </p>
     *
     * @param response HTTP 响应对象，用于设置下载响应头并输出多工作表 Excel 字节流
     * @param params   动态导出过滤参数集合（作用于全部 4 个工作表，确保各维度审计数据统计口径一致）
     */
    @PreAuthorize("@ss.hasPermi('edu:material:export')")
    @Log(title = "物资领用综合审计报表", businessType = BusinessType.EXPORT)
    @PostMapping("/report/export/comprehensive")
    public void exportReportComprehensive(HttpServletResponse response, @org.springframework.web.bind.annotation.RequestParam Map<String, Object> params)
    {
        // 统一透传同一份过滤参数给 Service，确保 4 个审计 Sheet 间的数据口径严格对齐
        eduMaterialRecordService.exportComprehensiveReport(response, params);
    }
}
