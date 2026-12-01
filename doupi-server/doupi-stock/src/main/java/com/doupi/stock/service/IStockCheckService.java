package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockCheck;
import com.doupi.stock.domain.StockCheckItem;

/**
 * 库存盘点 Service 业务接口
 * <p>
 * 所属分层：Service（业务逻辑接口层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义校园物资库存盘点单的全生命周期业务契约，包括盘点单详情查询（含明细）、盘点单条件列表查询、盘点前账面库存快照预载（{@code prepareCheckItems}）、新建盘点单、修改盘点单主表、审核盘点单（强制按实盘数校准实际库存）、作废盘点单及批量逻辑删除。</li>
 *   <li>作为表现层与持久层之间的契约隔离层，屏蔽单号生成、盈亏差异计算、状态机校验与事务原子性等底层实现细节。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>领域模型：依赖 {@link StockCheck}（盘点主表实体）与 {@link StockCheckItem}（盘点明细实体），以及 JDK {@link List} 集合。</li>
 *   <li>标准实现类 {@code com.doupi.stock.service.impl.StockCheckServiceImpl} 进一步依赖 {@code StockCheckMapper}、{@code StockCheckItemMapper}、{@code StockGoodsMapper}、{@code IStockSeqService}（依赖 Redis 序列号缓存）、{@code ServiceException}、{@code DateUtils}、{@code StringUtils} 与 Spring {@code @Transactional}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>服务学校行政与后勤仓库管理人员进行周期性全量盘点（{@code checkType="1"}）或按物资分类盘点（{@code checkType="2"}）。</li>
 *   <li>盘点单采用“制单待审核（{@code status="1"}）→ 审核校准库存（{@code status="2"}）/ 作废（{@code status="3"}）”两段式流程：制单阶段仅记录账面数、实盘数与盈亏差，不立即修改库存；审核通过后才将实盘数强制覆盖到物品档案当前库存。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockCheckController}（路由前缀 {@code /stock/check} 与兼容前缀 {@code /edu/check}）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与实现：
 *     <ol>
 *       <li>唯一实现类：{@code com.doupi.stock.service.impl.StockCheckServiceImpl}</li>
 *       <li>底层 Mapper 与数据表：{@code StockCheckMapper}（表 {@code edu_stock_check}）、{@code StockCheckItemMapper}（表 {@code edu_stock_check_item}）、{@code StockGoodsMapper}（表 {@code edu_goods}，左连接 {@code edu_supplier}）及 {@code IStockSeqService}（Redis 键 {@code seq:edu:PD:yyyyMMdd}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 */
public interface IStockCheckService 
{
    /**
     * 根据盘点单主键查询盘点单详细信息（含关联盘点明细列表）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>调用 {@code StockCheckMapper.selectEduStockCheckByCheckId(checkId)} 查询盘点主表 {@code edu_stock_check} 记录。</li>
     *   <li>若主表记录不为 {@code null}，再调用 {@code StockCheckItemMapper.selectItemsByCheckId(checkId)} 联查 {@code edu_stock_check_item} 与 {@code edu_goods} 获取明细列表，并装配到 {@code check.setItemList(items)}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询，无 {@code @Transactional}）。</li>
     *   <li>权限校验：接口层无注解，由上游 {@code StockCheckController.getInfo} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:query,edu:check:query')")} 控制访问权限。</li>
     *   <li>参数校验：接口参数未使用 {@code @Validated}/{@code @Valid} 注解，直接按主键透传查询。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；底层数据库或 MyBatis 异常会作为运行时异常向上传播至 {@code GlobalExceptionHandler} 统一捕获。</li>
     *   <li>空值与边界：当 {@code checkId} 为 {@code null} 或对应记录不存在时，主表查询返回 {@code null}，实现类跳过明细查询并直接返回 {@code null}；主表存在但无明细行时，{@code itemList} 为空集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.getInfo(Long)}（{@code GET /stock/check/{checkId}} 及兼容路径 {@code GET /edu/check/{checkId}}）。</li>
     *   <li>内部依赖：实现类调用 {@code StockCheckMapper} 与 {@code StockCheckItemMapper}。</li>
     *   <li>下游交互：{@code GET /stock/check/{checkId}} → {@code IStockCheckService.selectEduStockCheckByCheckId} → {@code StockCheckServiceImpl.selectEduStockCheckByCheckId} → {@code StockCheckMapper.selectEduStockCheckByCheckId}（表 {@code edu_stock_check}）+ {@code StockCheckItemMapper.selectItemsByCheckId}（表 {@code edu_stock_check_item} 左联 {@code edu_goods}）。</li>
     *   <li>返回流向：返回的 {@link StockCheck} 经 {@code StockCheckController.getInfo} 包装为 {@code AjaxResult} 序列化 JSON，供管理后台盘点详情弹窗展示。</li>
     * </ul>
     *
     * @param checkId 盘点单主键 ID（对应 {@code edu_stock_check.check_id}，通常为正整数）
     * @return {@link StockCheck} 盘点单详情对象（含 {@code itemList} 明细集合）；记录不存在或入参为空时返回 {@code null}
     */
    public StockCheck selectEduStockCheckByCheckId(Long checkId);

    /**
     * 按条件查询未删除的库存盘点单主表列表
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>直接透传查询条件对象 {@code stockCheck} 至 {@code StockCheckMapper.selectEduStockCheckList(stockCheck)}。</li>
     *   <li>Mapper 固定过滤 {@code del_flag = '0'}，按盘点单号模糊、盘点类型、物资分类、经办人模糊、状态及盘点起止日期（{@code params.beginTime/endTime}）筛选，并按 {@code check_id desc} 倒序返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解，由上游 {@code StockCheckController.list}（{@code stock:check:list,edu:check:list}）与 {@code StockCheckController.export}（{@code stock:check:export,edu:check:export}）通过 {@code @PreAuthorize} 校验。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，过滤条件均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 执行异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：若 {@code stockCheck} 中所有条件字段均为空，则返回全部未删除盘点单；无匹配数据时返回空集合；本方法仅查主表不填充 {@code itemList}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.list(StockCheck)}（{@code GET /stock/check/list}，配合 {@code startPage()} 分页）与 {@code StockCheckController.export(HttpServletResponse, StockCheck)}（{@code POST /stock/check/export}，全量导出），及兼容前缀 {@code /edu/check/*}。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockCheckMapper}。</li>
     *   <li>下游交互：{@code GET /stock/check/list} 或 {@code POST /stock/check/export} → {@code IStockCheckService.selectEduStockCheckList} → {@code StockCheckServiceImpl.selectEduStockCheckList} → {@code StockCheckMapper.selectEduStockCheckList} → 查询表 {@code edu_stock_check}。</li>
     *   <li>返回流向：返回至 {@code StockCheckController}，分别通过 {@code getDataTable(list)} 封装为分页响应或通过 {@code ExcelUtil} 导出为 Excel 文件流。</li>
     * </ul>
     *
     * @param stockCheck 盘点单查询条件对象（支持 {@code checkNo} 模糊、{@code checkType}、{@code category}、{@code operator} 模糊、{@code status}、{@code params.beginTime/endTime}）
     * @return 符合条件的 {@link StockCheck} 集合（按 {@code check_id} 倒序；无记录时为空集合）
     */
    public List<StockCheck> selectEduStockCheckList(StockCheck stockCheck);

    /**
     * 新增库存盘点单（含明细保存与单号生成，不立即变更库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>校验 {@code stockCheck.getItemList()} 非空，若为空则拒绝提交。</li>
     *   <li>遍历盘点明细，兜底 {@code bookNum}/{@code realNum} 为 {@code 0L}，并逐行计算盈亏差异 {@code diffNum = realNum - bookNum}。</li>
     *   <li>调用 {@code IStockSeqService.generateNo("PD")} 生成唯一盘点单号，强制设置单据初始状态为 {@code "1"}（待审核）、删除标记为 {@code "0"}，补全默认盘点时间 {@code checkTime} 与 {@code createTime}。</li>
     *   <li>写入盘点主表 {@code edu_stock_check}，将回填的自增 {@code checkId} 赋给每条明细后批量写入 {@code edu_stock_check_item}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockCheckServiceImpl.insertEduStockCheck} 标注 {@code @Transactional(rollbackFor = Exception.class)}，保证主表与明细表原子提交或回滚。</li>
     *   <li>权限校验：由上游 {@code StockCheckController.add} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")} 鉴权。</li>
     *   <li>参数校验：接口未使用 {@code @Validated}/{@code @Valid}，明细非空校验在实现类内部执行，经办人兜底在 Controller 执行。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：明细列表为 {@code null} 或空集合时，实现类抛出 {@code com.doupi.common.exception.ServiceException("盘点明细列表不能为空！")}，触发事务回滚并由 {@code GlobalExceptionHandler} 返回错误提示。</li>
     *   <li>空值与并发：单号由 {@code StockSeqServiceImpl} 基于 Redis 原子递增并配合数据库最大单号兜底生成，避免并发冲突；明细中的 {@code bookNum} 或 {@code realNum} 为 {@code null} 时按 {@code 0L} 计算，避免空指针。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.add(StockCheck)}（{@code POST /stock/check} 及兼容路径 {@code POST /edu/check}）。</li>
     *   <li>内部依赖：实现类调用 {@code IStockSeqService.generateNo("PD")}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code POST /stock/check} → {@code IStockCheckService.insertEduStockCheck} → {@code StockCheckServiceImpl.insertEduStockCheck} → {@code StockSeqServiceImpl.generateNo("PD")}（Redis 键 {@code seq:edu:PD:yyyyMMdd}）+ {@code StockCheckMapper.insertEduStockCheck}（表 {@code edu_stock_check}）+ {@code StockCheckItemMapper.batchInsertCheckItems}（表 {@code edu_stock_check_item}）。</li>
     *   <li>返回流向：返回主表新增受影响行数至 {@code StockCheckController.add}，经 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param stockCheck 待新增的盘点单实体（须包含非空 {@code itemList}，以及 {@code checkType}、{@code category}、{@code operator} 等信息）
     * @return 数据库插入主表的受影响行数（正常插入成功返回 {@code 1}）
     */
    public int insertEduStockCheck(StockCheck stockCheck);

    /**
     * 修改库存盘点单主表信息
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>自动将 {@code stockCheck.updateTime} 刷新为当前服务器时间。</li>
     *   <li>调用 {@code StockCheckMapper.updateEduStockCheck(stockCheck)} 按非空字段动态更新盘点主表 {@code edu_stock_check}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：由上游 {@code StockCheckController.edit} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:edit,edu:check:edit')")} 鉴权。</li>
     *   <li>参数校验：接口未使用 {@code @Validated}/{@code @Valid}，需保证传入有效的 {@code checkId}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出 {@code ServiceException}；入参对象为 {@code null} 时触发 {@code NullPointerException}，数据库异常由 {@code GlobalExceptionHandler} 拦截。</li>
     *   <li>边界说明：当 {@code checkId} 不存在时 SQL 影响行数为 {@code 0}；本方法仅修改主表非空字段，不级联修改明细表，也不直接变动库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.edit(StockCheck)}（{@code PUT /stock/check} 及兼容路径 {@code PUT /edu/check}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockCheckMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/check} → {@code IStockCheckService.updateEduStockCheck} → {@code StockCheckServiceImpl.updateEduStockCheck} → {@code StockCheckMapper.updateEduStockCheck} → 更新表 {@code edu_stock_check}。</li>
     *   <li>返回流向：返回更新受影响行数至 {@code StockCheckController.edit}，通过 {@code toAjax(int)} 转为 {@code AjaxResult} 返回调用方。</li>
     * </ul>
     *
     * @param stockCheck 待更新的盘点单实体（需携带 {@code checkId} 及需要修改的字段）
     * @return 数据库更新受影响行数（成功更新返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int updateEduStockCheck(StockCheck stockCheck);

    /**
     * 审核库存盘点单（将盘点明细中的实盘数量强制覆盖为物品当前库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>查询指定 {@code checkId} 的盘点单，校验单据存在且状态必须为 {@code "1"}（待审核）。</li>
     *   <li>查询该盘点单下的全部明细 {@code StockCheckItem}，逐项将对应物品的库存数更新为实盘数 {@code realNum}（若为 {@code null} 则按 {@code 0L} 处理）。</li>
     *   <li>构建更新对象将盘点单状态改为 {@code "2"}（已审核）并刷新 {@code updateTime}，更新盘点主表。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockCheckServiceImpl.auditEduStockCheck} 标注 {@code @Transactional(rollbackFor = Exception.class)}，确保多条物品库存校准与主表状态变更为原子操作。</li>
     *   <li>权限校验：由上游 {@code StockCheckController.audit} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:audit,edu:check:audit')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，单据存在性与状态约束在实现类内部校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：盘点单不存在时抛出 {@code ServiceException("盘点单不存在！")}；状态非 {@code "1"} 时抛出 {@code ServiceException("只有待审核状态的盘点单才可以审核！")}，均触发事务回滚并由 {@code GlobalExceptionHandler} 返回错误信息。</li>
     *   <li>空值与边界：任意一条库存更新失败均会整体回滚；审核通过后单据进入终态 {@code "2"}，不可重复审核或再作废。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.audit(Long)}（{@code PUT /stock/check/audit/{checkId}} 及兼容路径 {@code PUT /edu/check/audit/{checkId}}）。</li>
     *   <li>内部依赖：实现类调用 {@code StockCheckMapper}、{@code StockCheckItemMapper}、{@code StockGoodsMapper}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code PUT /stock/check/audit/{checkId}} → {@code IStockCheckService.auditEduStockCheck} → {@code StockCheckServiceImpl.auditEduStockCheck} → {@code StockCheckMapper.selectEduStockCheckByCheckId}（表 {@code edu_stock_check}）+ {@code StockCheckItemMapper.selectItemsByCheckId}（表 {@code edu_stock_check_item}、{@code edu_goods}）+ {@code StockGoodsMapper.updateStockNum}（更新表 {@code edu_goods.stock_num}）+ {@code StockCheckMapper.updateEduStockCheck}（更新表 {@code edu_stock_check.status='2'}）。</li>
     *   <li>返回流向：返回主表状态更新受影响行数至 {@code StockCheckController.audit}，经 {@code toAjax(int)} 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param checkId 待审核的盘点单主键 ID（对应 {@code edu_stock_check.check_id}）
     * @return 主表状态更新的受影响行数（审核成功返回 {@code 1}）
     */
    public int auditEduStockCheck(Long checkId);

    /**
     * 作废库存盘点单（仅允许作废待审核状态的盘点单）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>根据 {@code checkId} 查询盘点单主表记录，校验单据必须存在且当前状态为 {@code "1"}（待审核）。</li>
     *   <li>构造更新对象将盘点单状态变更为 {@code "3"}（已作废）并更新 {@code updateTime}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：接口层无注解，实现类 {@code StockCheckServiceImpl.cancelEduStockCheck} 标注 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限校验：由上游 {@code StockCheckController.cancel} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:cancel,edu:check:cancel')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，单据存在性与待审核状态校验在实现类内部完成。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：盘点单不存在时抛出 {@code ServiceException("盘点单不存在！")}；状态非 {@code "1"}（如已审核或已作废）时抛出 {@code ServiceException("只有待审核状态的盘点单才可以作废！")}，由全局异常处理器捕获。</li>
     *   <li>边界说明：待审核盘点单尚未校准过实际库存，因此作废动作不回退也不改动 {@code edu_goods.stock_num}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.cancel(Long)}（{@code PUT /stock/check/cancel/{checkId}} 及兼容路径 {@code PUT /edu/check/cancel/{checkId}}）。</li>
     *   <li>内部依赖：实现类调用 {@code StockCheckMapper}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code PUT /stock/check/cancel/{checkId}} → {@code IStockCheckService.cancelEduStockCheck} → {@code StockCheckServiceImpl.cancelEduStockCheck} → {@code StockCheckMapper.selectEduStockCheckByCheckId} + {@code StockCheckMapper.updateEduStockCheck} → 操作表 {@code edu_stock_check}。</li>
     *   <li>返回流向：返回更新受影响行数至 {@code StockCheckController.cancel}，通过 {@code toAjax(int)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param checkId 待作废的盘点单主键 ID（对应 {@code edu_stock_check.check_id}）
     * @return 主表状态更新的受影响行数（作废成功返回 {@code 1}）
     */
    public int cancelEduStockCheck(Long checkId);

    /**
     * 批量逻辑删除库存盘点单
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>直接将主键数组 {@code checkIds} 委派给 {@code StockCheckMapper.deleteEduStockCheckByCheckIds(checkIds)}。</li>
     *   <li>Mapper 执行批量逻辑删除（{@code update edu_stock_check set del_flag = '2' where check_id in (...)}），保留明细及历史数据供追溯。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单条批量更新 SQL）。</li>
     *   <li>权限校验：由上游 {@code StockCheckController.remove} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:remove,edu:check:remove')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，由调用方传入非空主键数组。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：若传入 {@code null} 或空数组导致 MyBatis {@code <foreach>} 构造空 {@code IN ()} 子句，数据库会抛出 SQL 语法异常并由 {@code GlobalExceptionHandler} 统一处理。</li>
     *   <li>边界说明：已审核单据被逻辑删除后不会回退曾经覆盖过的物品库存；部分 ID 不存在时仅统计实际命中的更新行数。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.remove(Long[])}（{@code DELETE /stock/check/{checkIds}} 及兼容路径 {@code DELETE /edu/check/{checkIds}}）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockCheckMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/check/{checkIds}} → {@code IStockCheckService.deleteEduStockCheckByCheckIds} → {@code StockCheckServiceImpl.deleteEduStockCheckByCheckIds} → {@code StockCheckMapper.deleteEduStockCheckByCheckIds} → 逻辑删除表 {@code edu_stock_check}（更新 {@code del_flag='2'}）。</li>
     *   <li>返回流向：返回批量逻辑删除受影响行数至 {@code StockCheckController.remove}，经 {@code toAjax(int)} 返回前端。</li>
     * </ul>
     *
     * @param checkIds 需要批量逻辑删除的盘点单主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 数据库逻辑删除受影响的行数
     */
    public int deleteEduStockCheckByCheckIds(Long[] checkIds);

    /**
     * 准备盘点预载明细列表（自动快照物品当前账面库存）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockCheckServiceImpl} 实现）：
     * <ol>
     *   <li>构造 {@code StockGoods} 查询条件：仅当盘点类型 {@code "2".equals(checkType)}（按分类盘点）且 {@code category} 非空时设置分类过滤条件，否则查询全部未删除物品档案。</li>
     *   <li>调用 {@code StockGoodsMapper.selectEduGoodsList(query)} 拉取物品清单。</li>
     *   <li>遍历物品列表生成对应的 {@link StockCheckItem}：填充物品基本信息，将当前 {@code stockNum}（{@code null} 兜底为 {@code 0L}）同时赋给账面数 {@code bookNum} 与默认实盘数 {@code realNum}，并将初始差异 {@code diffNum} 置为 {@code 0L}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读快照查询）。</li>
     *   <li>权限校验：由上游 {@code StockCheckController.prepareItems} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:check:add,edu:check:add')")} 鉴权。</li>
     *   <li>参数校验：接口无校验注解；{@code checkType} 由 Controller 层 {@code @RequestParam("checkType")} 保证必填，{@code category} 可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；数据库查询异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：当 {@code checkType} 为 {@code "1"}（全量盘点）或 {@code "2"} 但 {@code category} 为空时均拉取全量未删除物品；无匹配物品时返回空列表 {@code ArrayList}；物品 {@code stockNum} 为 {@code null} 时按 {@code 0L} 处理；此快照不加锁，仅作新建盘点单初始值。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockCheckController.prepareItems(String, String)}（{@code GET /stock/check/prepare-items} 及兼容路径 {@code GET /edu/check/prepare-items}）。</li>
     *   <li>内部依赖：实现类调用 {@code StringUtils.isNotEmpty(String)} 与 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code GET /stock/check/prepare-items} → {@code IStockCheckService.prepareCheckItems} → {@code StockCheckServiceImpl.prepareCheckItems} → {@code StockGoodsMapper.selectEduGoodsList} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：返回的 {@code List<StockCheckItem>} 经 {@code StockCheckController.prepareItems} 包装为 {@code AjaxResult} 返回前端，用于预填充盘点录入表单。</li>
     * </ul>
     *
     * @param checkType 盘点类型（字典值：{@code "1"}=全量盘点，{@code "2"}=按分类盘点）
     * @param category  物品分类编码（仅在 {@code checkType="2"} 时生效，可为空，如 {@code "1"}=教师办公用品、{@code "2"}=学生教材、{@code "3"}=文印耗材）
     * @return 预填充好当前账面库存的 {@link StockCheckItem} 集合（无匹配物品时返回空集合）
     */
    public List<StockCheckItem> prepareCheckItems(String checkType, String category);
}
