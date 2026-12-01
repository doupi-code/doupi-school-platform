package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockOut;

/**
 * 出库单 Service 接口
 * <p>
 * 所属分层：Service（业务逻辑接口层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与物资管理模块）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *     <li>定义校园仓储出库单据的全生命周期业务契约，覆盖出库单详情查询（含明细聚合）、条件列表检索、新增出库扣减库存、单据信息修改、单条/批量级联删除以及作废退库等核心能力。</li>
 *     <li>作为仓储出库业务的统一抽象门面，隔离上层控制器与跨模块业务调用方对底层库存扣减算法（普通整包装扣减 vs 文印耗材按“张”拆零换算扣减）、流水号生成及历史基准数据锁定校验的实现细节。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *     <li>领域实体：{@link StockOut}（出库单主单据及明细集合承载模型）。</li>
 *     <li>JDK 标准集合：{@link java.util.List}。</li>
 *     <li>实现层核心依赖（参见 {@code StockOutServiceImpl}）：{@code StockOutMapper}、{@code StockOutItemMapper}、{@code StockGoodsMapper}、{@code IStockSeqService}、{@code SecurityUtils}、{@code DateUtils}、{@code StringUtils} 及 Spring {@code @Transactional}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于管理后台「出库管理」台账的日常教师领用（{@code outType = "1"}）、学生领书（{@code outType = "2"}）与耗材出库（{@code outType = "3"}）操作。</li>
 *     <li>适用于教务模块「印刷登记」自动触发的纸张耗材出库、印刷损耗出库及联动修改/作废/删除退库场景，以及校园运营数据大屏的实时出库动态拉取。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockOutController}（路由前缀 {@code /stock/out}、{@code /edu/out}）：处理出库单列表、导出、详情、新增、修改、作废与删除 HTTP 请求。</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（大屏接口 {@code GET /screen/data}、{@code GET /screen/stream}）：调用 {@link #selectEduStockOutList(StockOut)} 拉取近期出库动态。</li>
 *             <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（教务印刷登记服务）：在新增印刷登记、修改用纸/数量、作废印刷单、记录印刷错误及删除印刷登记时联动调用 {@link #insertEduStockOut(StockOut)}、{@link #cancelEduStockOut(Long)} 与 {@link #deleteEduStockOutByOutId(Long)}。</li>
 *             <li>{@code com.doupi.edu.EduPrintExtraPaperAndWechatImportTest}（单元测试）：通过 JDK 动态代理或反射注入校验印刷登记对 {@code IStockOutService} 的联动调用行为。</li>
 *         </ul>
 *     </li>
 *     <li>下游实现与依赖：
 *         <ul>
 *             <li>默认实现类：{@code com.doupi.stock.service.impl.StockOutServiceImpl}。</li>
 *             <li>持久层 Mapper：{@code StockOutMapper}（表 {@code edu_stock_out}，联查 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）、{@code StockOutItemMapper}（表 {@code edu_stock_out_item}）、{@code StockGoodsMapper}（表 {@code edu_goods}）。</li>
 *             <li>同模块协同服务：{@link IStockSeqService}（生成 {@code CK + yyyyMMdd + 3位流水号}）。</li>
 *         </ul>
 *     </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IStockOutService 
{
    // ==================== 一、出库单查询接口 ====================

    /**
     * 查询出库单详情（含出库明细列表与总数量聚合）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#selectEduStockOutByOutId}）：
     * <ol>
     *     <li>根据主键 {@code outId} 调用 {@code StockOutMapper.selectEduStockOutByOutId} 查询出库单主表及关联班级、经办人昵称、领用部门、关联印刷单扩展信息。</li>
     *     <li>若主单据存在，调用 {@code StockOutItemMapper.selectItemsByOutId} 查询该出库单下全部物品明细并填充至 {@code stockOut.setItemList(items)}。</li>
     *     <li>遍历明细集合累加非空 {@code item.getQuantity()}，将汇总总量写入 {@code stockOut.setTotalQuantity(total)} 后返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现类未加 {@code @Transactional}，为只读组合查询。</li>
     *     <li>权限：Controller 入口 {@code GET /stock/out/{outId}}（及 {@code /edu/out/{outId}}）标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:query,edu:out:query,edu:record:query')")}。</li>
     *     <li>参数校验：接口与实现均未启用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>若 {@code outId} 为 {@code null} 或数据库不存在对应记录，主查询返回 {@code null}，方法直接返回 {@code null}，不会触发空指针异常。</li>
     *     <li>若主单存在但无明细行或明细数量为 {@code null}，{@code totalQuantity} 安全兜底为 {@code 0L}。</li>
     *     <li>不主动捕获 SQL 异常，底层异常交由全局异常处理器处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutController#getInfo(Long)}（{@code GET /stock/out/{outId}}、{@code GET /edu/out/{outId}}）。</li>
     *     <li>内部依赖：实现类内部装配 {@code itemList} 并循环计算 {@code totalQuantity}。</li>
     *     <li>下游交互：{@code StockOutMapper#selectEduStockOutByOutId}（表 {@code edu_stock_out} 左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）→ {@code StockOutItemMapper#selectItemsByOutId}（表 {@code edu_stock_out_item}）。</li>
     *     <li>返回流向：经 {@code BaseController.success(...)} 封装为 {@code AjaxResult} 返回前端详情抽屉/弹窗。</li>
     * </ul>
     * 
     * @param outId 出库单主键 ID（对应 {@code edu_stock_out.out_id}，正常查询应为非空正整数）
     * @return 出库单实体 {@link StockOut}（已装配 {@code itemList} 与 {@code totalQuantity}）；记录不存在时返回 {@code null}
     */
    public StockOut selectEduStockOutByOutId(Long outId);

    /**
     * 查询出库单列表
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#selectEduStockOutList}）：
     * <ol>
     *     <li>将查询条件实体 {@code stockOut} 直接透传至 {@code StockOutMapper.selectEduStockOutList}。</li>
     *     <li>SQL 层默认过滤 {@code del_flag = '0'} 的未删除记录，并按出库单号、出库类型、领用人、班级、关联印刷单、出库时间区间、经办人、状态动态筛选，结果按 {@code out_id DESC} 倒序排列。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读查询。</li>
     *     <li>权限：Controller 列表接口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:list,edu:out:list')")}，导出接口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:export,edu:out:export')")}；大屏入口 {@code DoupiScreenController} 处于 {@code /screen/** permitAll()} 公开路径下。</li>
     *     <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>当调用方在 Controller 中先调用 {@code startPage()} 时，本查询受 PageHelper 分页插件拦截返回分页结果；用于导出或大屏全量拉取时返回全部匹配集合。</li>
     *     <li>注意：列表查询仅返回主单及联表扩展字段，不自动加载每条单据的 {@code itemList}。</li>
     *     <li>不主动捕获异常，无匹配数据时返回空集合（非 {@code null}）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutController#list(StockOut)}（{@code GET /stock/out/list}、{@code /edu/out/list}）、{@code StockOutController#export(HttpServletResponse, StockOut)}（{@code POST /stock/out/export}、{@code /edu/out/export}）、{@code DoupiScreenController#buildScreenDataMap()}（服务 {@code GET /screen/data} 与 {@code GET /screen/stream}）。</li>
     *     <li>内部依赖：无额外内存加工，直接委托给持久层。</li>
     *     <li>下游交互：{@code StockOutMapper#selectEduStockOutList} → 数据库表 {@code edu_stock_out}（左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）。</li>
     *     <li>返回流向：Controller 包装为 {@code TableDataInfo} 分页表格、由 {@code ExcelUtil} 导出 Excel 文件，或由大屏截取最新 15 条组装 {@code stock.recentOutList}。</li>
     * </ul>
     * 
     * @param stockOut 出库单查询条件载体（支持 {@code outNo}、{@code outType}、{@code receiver}、{@code classId}、{@code printId}、{@code printName}、{@code operator}、{@code status} 及 {@code params.beginTime}/{@code params.endTime}；可传空对象 {@code new StockOut()}）
     * @return 符合条件的出库单集合 {@code List<StockOut>}，按 {@code out_id} 倒序排列
     */
    public List<StockOut> selectEduStockOutList(StockOut stockOut);

    // ==================== 二、出库单创建与变更接口 ====================

    /**
     * 新增出库单并同步校验及扣减物品库存
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#insertEduStockOut}）：
     * <ol>
     *     <li>校验 {@code stockOut.getItemList()} 非空，且逐条校验 {@code goodsId} 非空、{@code quantity > 0} 以及对应物品档案在 {@code edu_goods} 中存在。</li>
     *     <li>依据 {@code outType} 与物品换算率 {@code conversionRate} 分模式核验库存充足性：当 {@code outType = "3"} 且 {@code conversionRate > 1} 时，按基础单位“张”折算总量 {@code stockNum * rate + remainSheets} 校验；否则按整包装 {@code stockNum} 校验。</li>
     *     <li>调用 {@link IStockSeqService#generateNo(String)} 生成 {@code "CK" + yyyyMMdd + 3位流水号}，强制初始化状态 {@code status = "1"}（正常）与 {@code delFlag = "0"}，补全默认出库时间、经办人昵称（{@code operator}）、经办人用户 ID（{@code operatorId}）及创建时间。</li>
     *     <li>调用 {@code StockOutMapper.insertEduStockOut} 写入主表并回填自增主键 {@code outId}。</li>
     *     <li>遍历明细绑定 {@code outId} 并执行扣减：文印拆零模式重算整包数与散张余量后调用 {@code StockGoodsMapper.updateEduGoods}；普通模式调用 {@code StockGoodsMapper.deductStock} 原子扣减，若影响行数为 {@code 0}（并发扣减导致不足）则抛异常回滚。</li>
     *     <li>调用 {@code StockOutItemMapper.batchInsertStockOutItems} 批量落库出库明细。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现方法标注 {@code @Transactional(rollbackFor = Exception.class)}，保障主单插入、库存扣减与明细批量写入原子回滚。</li>
     *     <li>权限：Controller 新增入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:add,edu:out:add')")} 与 {@code @Log(BusinessType.INSERT)}；教务印刷服务在内部事务中直接调用。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}，由实现层代码显式执行业务规则校验。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>抛出 {@code com.doupi.common.exception.ServiceException}：明细列表为空、未选择物品、出库数量 {@code <= 0}、物品不存在、可用库存不足，或并发下 {@code deductStock} 返回 {@code 0}。</li>
     *     <li>若调用方处于外层事务（如 {@code EduPrintRecordServiceImpl}）中，将参与外层事务统一提交或回滚；文印拆零模式需注意与并发写之间的事务隔离。</li>
     *     <li>调用前需确保 {@code stockOut} 非 {@code null}，否则读取 {@code getItemList()} 将触发 {@code NullPointerException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutController#add(StockOut)}（{@code POST /stock/out}、{@code /edu/out}）、{@code EduPrintRecordServiceImpl}（{@code doInsertEduPrintRecord}、{@code updateEduPrintRecord}、{@code recordPrintError}）、{@code EduPrintExtraPaperAndWechatImportTest}。</li>
     *     <li>内部依赖：实现类调用 {@link IStockSeqService#generateNo(String)}、{@code SecurityUtils#getLoginUser}、{@code SecurityUtils#getUserId}、{@code DateUtils#getNowDate}。</li>
     *     <li>下游交互：{@code StockGoodsMapper#selectEduGoodsByGoodsId / updateEduGoods / deductStock}（表 {@code edu_goods}）→ {@code StockOutMapper#insertEduStockOut}（表 {@code edu_stock_out}）→ {@code StockOutItemMapper#batchInsertStockOutItems}（表 {@code edu_stock_out_item}）。</li>
     *     <li>返回流向：返回主表受影响行数（Controller 经 {@code toAjax(rows)} 转为 {@code AjaxResult}），同时通过入参对象的 {@code outId} 属性向教务印刷登记回写关联出库单主键。</li>
     * </ul>
     * 
     * @param stockOut 待新增出库单实体（必须包含非空 {@code itemList}，每项需指定有效 {@code goodsId} 与正数 {@code quantity}；推荐指定 {@code outType}、{@code receiver}、{@code classId}、{@code remark}）
     * @return 主表 {@code edu_stock_out} 新增影响行数（正常成功为 {@code 1}）；校验或扣减失败时抛出异常回滚
     */
    public int insertEduStockOut(StockOut stockOut);

    /**
     * 修改出库单基础信息
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#updateEduStockOut}）：
     * <ol>
     *     <li>为 {@code stockOut} 写入当前更新时间 {@code DateUtils.getNowDate()}。</li>
     *     <li>调用 {@code StockOutMapper.updateEduStockOut} 对传入的非空字段执行动态 SQL 更新（按 {@code outId} 定位）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现类未标注 {@code @Transactional}，为单表更新操作。</li>
     *     <li>权限：Controller 修改入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:edit,edu:out:edit')")} 与 {@code @Log(BusinessType.UPDATE)}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>本方法仅更新出库单主表基础字段，<strong>不会重算或增减物品库存，也不更新子表明细</strong>；若需变更物料数量，业务上应走作废后重开流程。</li>
     *     <li>若 {@code stockOut} 为 {@code null} 将在设置 {@code updateTime} 时抛出 {@code NullPointerException}；若 {@code outId} 不存在则更新影响行数为 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutController#edit(StockOut)}（{@code PUT /stock/out}、{@code PUT /edu/out}）。</li>
     *     <li>内部依赖：{@code DateUtils#getNowDate()}。</li>
     *     <li>下游交互：{@code StockOutMapper#updateEduStockOut} → 数据库表 {@code edu_stock_out}。</li>
     *     <li>返回流向：返回影响行数，Controller 通过 {@code toAjax(rows)} 转换为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param stockOut 待修改的出库单实体（必须包含有效的 {@code outId}，其余非空属性将覆盖更新至数据库）
     * @return 数据库更新受影响行数（存在对应主键时通常为 {@code 1}，未匹配时为 {@code 0}）
     */
    public int updateEduStockOut(StockOut stockOut);

    // ==================== 三、出库单删除与作废退库接口 ====================

    /**
     * 批量删除出库单（未作废单据将先自动作废并回退库存）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#deleteEduStockOutByOutIds}）：
     * <ol>
     *     <li>校验 {@code outIds} 数组非空且长度大于 {@code 0}。</li>
     *     <li>逐个遍历 {@code outId} 并调用 {@link #deleteEduStockOutByOutId(Long)} 执行基准数据保护校验、未作废单据自动退库以及主单逻辑删除。</li>
     *     <li>全部完成后返回传入主键数组的长度。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现方法标注 {@code @Transactional(rollbackFor = Exception.class)}，任一单据触发历史基准锁定异常或数据库异常时，整批全部回滚。</li>
     *     <li>权限：Controller 删除入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:remove,edu:out:remove')")} 与 {@code @Log(BusinessType.DELETE)}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>当 {@code outIds} 为 {@code null} 或空数组时，直接返回 {@code 0}，不执行任何写库操作。</li>
     *     <li>若批量中包含任意一条属于历史基准锁定阈值（{@code outId <= maxBaselineOutId}）的出库单，{@code deleteEduStockOutByOutId} 会抛出 {@code ServiceException} 导致整批删除回滚。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutController#remove(Long[])}（{@code DELETE /stock/out/{outIds}}、{@code DELETE /edu/out/{outIds}}）。</li>
     *     <li>内部依赖：循环调用同类方法 {@link #deleteEduStockOutByOutId(Long)}（进而触发 {@link #cancelEduStockOut(Long)}）。</li>
     *     <li>下游交互：依次操作 {@code StockOutMapper}（表 {@code edu_stock_out}）、{@code StockOutItemMapper}（表 {@code edu_stock_out_item}）、{@code StockGoodsMapper}（表 {@code edu_goods}）。</li>
     *     <li>返回流向：返回批量处理条数（空数组返回 {@code 0}），Controller 经 {@code toAjax(rows)} 返回前端。</li>
     * </ul>
     * 
     * @param outIds 需要删除的出库单主键数组（对应 {@code edu_stock_out.out_id}）
     * @return 实际待删除数组长度（{@code outIds} 为空时返回 {@code 0}）
     */
    public int deleteEduStockOutByOutIds(Long[] outIds);

    /**
     * 删除单条出库单信息（未作废单据将先自动作废并回退库存）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#deleteEduStockOutByOutId}）：
     * <ol>
     *     <li>根据 {@code outId} 查询出库单主记录。</li>
     *     <li>调用私有方法 {@code isHistoricalBaselineStockOut} 检查是否处于历史基准锁定范围（默认 {@code outId <= 1113}），若命中则直接抛出 {@code ServiceException} 阻断删除。</li>
     *     <li>若单据存在且状态不为 {@code "2"}（已作废），先调用 {@link #cancelEduStockOut(Long)} 执行库存回退并将状态置为作废。</li>
     *     <li>调用 {@code StockOutMapper.deleteEduStockOutByOutId} 将 {@code edu_stock_out.del_flag} 置为 {@code '2'} 完成逻辑删除。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现方法标注 {@code @Transactional(rollbackFor = Exception.class)}，保证退库与逻辑删除在同一事务内完成。</li>
     *     <li>权限：由 {@code StockOutController#remove} 经 {@link #deleteEduStockOutByOutIds(Long[])} 间接触发（{@code stock:out:remove,edu:out:remove}），或由教务印刷删除接口联动触发。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>抛出 {@code ServiceException}：命中历史基准锁定单据时提示禁止直接删除。</li>
     *     <li>若 {@code outId} 对应的记录不存在，跳过基准校验与退库逻辑，直接执行逻辑删除更新（影响行数为 {@code 0}）。</li>
     *     <li>若单据已处于 {@code "2"}（已作废）状态，则跳过退库避免重复加回库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutServiceImpl#deleteEduStockOutByOutIds(Long[])}（来自 {@code StockOutController#remove}）、{@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintId(Long)}（删除印刷登记时级联删除关联出库单）。</li>
     *     <li>内部依赖：调用 {@code StockOutServiceImpl#isHistoricalBaselineStockOut} 与 {@link #cancelEduStockOut(Long)}。</li>
     *     <li>下游交互：{@code StockOutMapper#selectEduStockOutByOutId / updateEduStockOut / deleteEduStockOutByOutId}（表 {@code edu_stock_out}），并在未作废分支下交互 {@code StockOutItemMapper}（表 {@code edu_stock_out_item}）与 {@code StockGoodsMapper}（表 {@code edu_goods}）。</li>
     *     <li>返回流向：返回逻辑删除影响行数；异常时触发调用方（如印刷删除）捕获或整体事务回滚。</li>
     * </ul>
     * 
     * @param outId 待删除的出库单主键 ID
     * @return 逻辑删除影响行数（正常为 {@code 1}，记录不存在时为 {@code 0}）
     */
    public int deleteEduStockOutByOutId(Long outId);

    /**
     * 作废出库单（校验状态与历史基准锁后回退对应物品库存）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockOutServiceImpl#cancelEduStockOut}）：
     * <ol>
     *     <li>查询出库单主记录：不存在时抛异常；若 {@code status} 已为 {@code "2"}（已作废）则阻止重复作废。</li>
     *     <li>校验是否属于历史基准锁定数据（{@code outId <= maxBaselineOutId}，默认 1113），若是则禁止日常作废退库。</li>
     *     <li>查询 {@code StockOutItemMapper.selectItemsByOutId(outId)} 获取所有出库明细，按原出库模式逆向回退库存：若 {@code outType = "3"} 且物品 {@code conversionRate > 1}，按基础单位“张”加回至 {@code stockNum * rate + remainSheets} 并重新拆分为整包与余张调用 {@code updateEduGoods}；否则调用 {@code addStock} 按整包装累加库存。</li>
     *     <li>构建更新对象将 {@code status} 设为 {@code "2"}（已作废）并刷新 {@code updateTime}，调用 {@code StockOutMapper.updateEduStockOut} 持久化。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现方法标注 {@code @Transactional(rollbackFor = Exception.class)}，确保库存加回与单据作废状态变更原子一致。</li>
     *     <li>权限：Controller 作废入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:out:edit,edu:out:edit')")} 与 {@code @Log(BusinessType.UPDATE)}；教务印刷服务内部在相应业务事务中调用。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>抛出 {@code ServiceException}：出库单不存在、出库单已作废（防重复退库）、出库单属于历史基准锁定数据。</li>
     *     <li>注意：实现中查出明细物品 {@code goods == null} 时会走 {@code addStock} 分支；无明细行时仅将主单状态置为已作废。</li>
     *     <li>并发说明：若多个请求同时作废同一未加行锁的单据，存在并发状态检查窗口，依赖数据库事务与外层业务锁（如印刷来源锁）配合保障。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockOutController#cancel(Long)}（{@code PUT /stock/out/cancel/{outId}}、{@code PUT /edu/out/cancel/{outId}}）、{@code StockOutServiceImpl#deleteEduStockOutByOutId(Long)}、{@code EduPrintRecordServiceImpl}（{@code updateEduPrintRecord}、{@code cancelEduPrintRecord}、{@code cancelEduPrintRecordByPrintIds}、{@code recordPrintError}）。</li>
     *     <li>内部依赖：调用 {@code StockOutServiceImpl#isHistoricalBaselineStockOut}、{@code DateUtils#getNowDate}。</li>
     *     <li>下游交互：{@code StockOutMapper#selectEduStockOutByOutId / updateEduStockOut}（表 {@code edu_stock_out}）→ {@code StockOutItemMapper#selectItemsByOutId}（表 {@code edu_stock_out_item}）→ {@code StockGoodsMapper#selectEduGoodsByGoodsId / updateEduGoods / addStock}（表 {@code edu_goods}）。</li>
     *     <li>返回流向：返回主表状态更新影响行数（正常为 {@code 1}），Controller 经 {@code toAjax(rows)} 返回前端；在印刷记录修改/作废流程中作为前置库存回退步骤。</li>
     * </ul>
     * 
     * @param outId 待作废的出库单主键 ID
     * @return 主表 {@code edu_stock_out} 状态更新受影响行数（正常为 {@code 1}）
     */
    public int cancelEduStockOut(Long outId);
}
