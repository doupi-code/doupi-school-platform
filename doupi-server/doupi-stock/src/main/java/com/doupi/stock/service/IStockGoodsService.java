package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockGoods;

/**
 * 物品档案 Service 业务接口
 * <p>
 * 所属分层：Service（业务逻辑接口层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>定义校园物资基础档案（教师办公用品、学生教材、文印耗材等）的业务操作契约，涵盖单条档案详情查询、多条件组合列表查询（含低库存预警过滤）、新增物品档案、修改物品档案（含包装换算率重算策略）及单个/批量逻辑删除。</li>
 *   <li>作为仓储物资主数据业务规则的核心入口，保证“教材必须关联年级”、“库存只能通过出入库/盘点单变更”、“非零库存物品禁止删除”等约束在所有调用入口统一生效。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>领域模型：依赖 {@link StockGoods}（物资档案实体）及 JDK {@link List} 集合。</li>
 *   <li>标准实现类 {@code com.doupi.stock.service.impl.StockGoodsServiceImpl} 进一步依赖 {@code StockGoodsMapper}、{@code DateUtils}、{@code StringUtils} 与 {@code com.doupi.common.exception.ServiceException}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>作为校园后勤仓储体系（入库、出库、盘点、统计报表）、教务教材发放及文印纸张耗材管理的基础主数据服务接口。</li>
 *   <li>同时支撑管理后台物资档案增删改查以及校园运营数据大屏的低库存预警扫描。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockGoodsController}（路由前缀 {@code /stock/goods} 与兼容前缀 {@code /edu/goods}）</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（方法 {@code buildScreenDataMap()} 扫描全量物资计算低库存预警明细及库存总数，供 {@code GET /screen/data} 与 SSE {@code GET /screen/stream} 使用）</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与实现：
 *     <ol>
 *       <li>唯一实现类：{@code com.doupi.stock.service.impl.StockGoodsServiceImpl}</li>
 *       <li>底层 Mapper 与数据表：{@code StockGoodsMapper}（主表 {@code edu_goods}，查询时左连接供应商表 {@code edu_supplier} 获取 {@code supplierName}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IStockGoodsService 
{
    /**
     * 查询物品档案详细信息
     * <p>
     * 核心业务逻辑步骤（由 {@code StockGoodsServiceImpl} 实现）：
     * <ol>
     *   <li>直接调用 {@code StockGoodsMapper.selectEduGoodsByGoodsId(goodsId)}。</li>
     *   <li>Mapper 按主键查询 {@code edu_goods} 并左连接 {@code edu_supplier} 补全供应商名称 {@code supplierName}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读单条查询）。</li>
     *   <li>权限校验：接口层无注解，由上游 {@code StockGoodsController.getInfo} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:query,edu:goods:query')")} 鉴权。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，直接按主键透传查询。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；数据库或 MyBatis 异常向上抛出交由 {@code GlobalExceptionHandler} 处理。</li>
     *   <li>空值与边界：当 {@code goodsId} 为 {@code null} 或库中无匹配记录时返回 {@code null}；注意按主键查询 SQL 本身未额外过滤 {@code del_flag}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController.getInfo(Long)}（{@code GET /stock/goods/{goodsId}} 及兼容路径 {@code GET /edu/goods/{goodsId}}）。</li>
     *   <li>内部依赖：实现类直接委派 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code GET /stock/goods/{goodsId}} → {@code IStockGoodsService.selectEduGoodsByGoodsId} → {@code StockGoodsServiceImpl.selectEduGoodsByGoodsId} → {@code StockGoodsMapper.selectEduGoodsByGoodsId} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：返回的 {@link StockGoods} 经 {@code StockGoodsController.getInfo} 包装为 {@code AjaxResult}，供管理后台编辑弹窗与详情查看回显。</li>
     * </ul>
     * 
     * @param goodsId 物品档案主键（对应 {@code edu_goods.goods_id}）
     * @return 物品档案详情 {@link StockGoods}（包含联表 {@code supplierName}）；不存在时返回 {@code null}
     */
    public StockGoods selectEduGoodsByGoodsId(Long goodsId);

    /**
     * 查询未删除的物品档案列表
     * <p>
     * 核心业务逻辑步骤（由 {@code StockGoodsServiceImpl} 实现）：
     * <ol>
     *   <li>直接委派 {@code StockGoodsMapper.selectEduGoodsList(stockGoods)} 执行多条件动态查询。</li>
     *   <li>Mapper 固定过滤 {@code g.del_flag = '0'} 并左连接 {@code edu_supplier}，支持按名称模糊、分类、供应商、年级、规格、单位、库存数、预警下限、库位及低库存预警参数 {@code params.isWarn='true'}（筛选 {@code stock_num < warn_low}）筛选。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：接口层无注解；由 {@code StockGoodsController.list}（{@code stock:goods:list,edu:goods:list}）与 {@code StockGoodsController.export}（{@code stock:goods:export,edu:goods:export}）控制后台权限；{@code DoupiScreenController.buildScreenDataMap} 挂载在免鉴权大屏端点下直接调用。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，所有过滤条件均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：不主动抛出业务异常；SQL 异常由全局异常处理器捕获。</li>
     *   <li>空值与边界：传入空条件实体 {@code new StockGoods()} 时返回全部未删除物资（供大屏预警聚合及下拉选择器使用）；无匹配数据时返回空集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code StockGoodsController.list(StockGoods)}（{@code GET /stock/goods/list}，分页查询）及 {@code StockGoodsController.export(HttpServletResponse, StockGoods)}（{@code POST /stock/goods/export}，全量导出），含兼容路径 {@code /edu/goods/*}。</li>
     *       <li>{@code DoupiScreenController.buildScreenDataMap()}（{@code GET /screen/data} 与 SSE {@code GET /screen/stream} 内部调用，用于计算低库存预警名单 {@code warnLowList} 与物资总数）。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：实现类直接委派 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code GET /stock/goods/list} 或 {@code /screen/data} → {@code IStockGoodsService.selectEduGoodsList} → {@code StockGoodsServiceImpl.selectEduGoodsList} → {@code StockGoodsMapper.selectEduGoodsList} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：在 {@code StockGoodsController} 中包装为 {@code TableDataInfo} 或导出为 Excel；在 {@code DoupiScreenController} 中参与计算低库存预警缺口并输出到大屏 JSON 的 {@code stock.warnLowList} 与 {@code summary}。</li>
     * </ul>
     * 
     * @param stockGoods 物品档案查询条件对象（支持 {@code goodsName} 模糊、{@code category}、{@code supplierId}、{@code grade}、{@code location}、{@code params.isWarn} 等筛选）
     * @return 符合条件的 {@link StockGoods} 集合（无记录时返回空集合）
     */
    public List<StockGoods> selectEduGoodsList(StockGoods stockGoods);

    /**
     * 新增物品档案
     * <p>
     * 核心业务逻辑步骤（由 {@code StockGoodsServiceImpl} 实现）：
     * <ol>
     *   <li>校验业务约束：当物品分类为学生教材（{@code "2".equals(stockGoods.getCategory())}）时，强制检查适用年级 {@code grade} 不得为空或纯空白字符。</li>
     *   <li>防篡改初始化：强制设置初始库存 {@code stockNum = 0L}（库存数量仅能通过入库、出库或盘点流程变更）、删除标志 {@code delFlag = "0"} 与创建时间 {@code createTime}。</li>
     *   <li>调用 {@code StockGoodsMapper.insertEduGoods(stockGoods)} 持久化记录并回填自增主键。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单表 {@code INSERT} 操作）。</li>
     *   <li>权限校验：由上游 {@code StockGoodsController.add} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:add,edu:goods:add')")} 鉴权。</li>
     *   <li>参数校验：接口无校验注解，教材年级必填约束在实现类手工校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：学生教材未选适用年级时，实现类抛出 {@code ServiceException("学生教材类物品必须选择适用年级！")}，由 {@code GlobalExceptionHandler} 返回业务失败响应。</li>
     *   <li>空值与边界：入参为 {@code null} 时触发 {@code NullPointerException}；无论调用方传入何值，{@code stockNum} 均被重置为 {@code 0L}，杜绝建档时虚设初始库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController.add(StockGoods)}（{@code POST /stock/goods} 及兼容路径 {@code POST /edu/goods}）。</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils.getNowDate()} 与 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code POST /stock/goods} → {@code IStockGoodsService.insertEduGoods} → {@code StockGoodsServiceImpl.insertEduGoods} → {@code StockGoodsMapper.insertEduGoods} → 写入表 {@code edu_goods}。</li>
     *   <li>返回流向：返回主表插入受影响行数至 {@code StockGoodsController.add}，经 {@code toAjax(int)} 转为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockGoods 待新增的物品档案实体（{@code category="2"} 时 {@code grade} 必填）
     * @return 数据库插入受影响行数（成功返回 {@code 1}）
     */
    public int insertEduGoods(StockGoods stockGoods);

    /**
     * 修改物品档案（保留受控库存并在换算率变化时按指定模式重算）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockGoodsServiceImpl} 实现）：
     * <ol>
     *   <li>若分类为学生教材（{@code "2"}），校验适用年级 {@code grade} 非空。</li>
     *   <li>按 {@code stockGoods.getGoodsId()} 查询数据库原档案记录 {@code oldGoods}，不存在则拦截报错。</li>
     *   <li>规范化包装换算率（原值非法默认 {@code 500}，新值非法沿用原值）与最小基础单位 {@code baseUnit}（默认沿用原值或兜底为 {@code "张"}）。</li>
     *   <li>严格忽略前端传入的库存数，取库中原 {@code stockNum} 与 {@code remainSheets}；仅当新旧换算率不等时，按重算模式 {@code recalcMode}（默认 {@code "A"}）处理：模式 {@code "B"} 保持总张数 {@code oldStock * oldRate + oldRemain} 不变并重新折算包数与散张余量；模式 {@code "A"} 保持实物包装数与余张不变。</li>
     *   <li>刷新 {@code updateTime} 并调用 {@code StockGoodsMapper.updateEduGoods(stockGoods)} 落库。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（读取原记录后执行单表 {@code UPDATE}）。</li>
     *   <li>权限校验：由上游 {@code StockGoodsController.edit} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:edit,edu:goods:edit')")} 鉴权。</li>
     *   <li>参数校验：接口无校验注解，教材年级与档案存在性校验在实现类内部执行。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：教材未填年级时抛出 {@code ServiceException("学生教材类物品必须选择适用年级！")}；待修改档案不存在时抛出 {@code ServiceException("待修改的物资档案不存在！")}，由 {@code GlobalExceptionHandler} 捕获返回。</li>
     *   <li>空值与并发：当传入 {@code conversionRate <= 0} 或为 {@code null} 时沿用原换算率以避免除零；{@code recalcMode} 为空时默认走模式 {@code "A"}；高并发下若与出入库并发更新同一商品，未加行锁时后提交的档案更新可能覆盖并发库存，需在业务上避免在出库高峰变更换算率。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController.edit(StockGoods)}（{@code PUT /stock/goods} 及兼容路径 {@code PUT /edu/goods}）。</li>
     *   <li>内部依赖：实现类调用 {@code StringUtils}、{@code DateUtils.getNowDate()} 与 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/goods} → {@code IStockGoodsService.updateEduGoods} → {@code StockGoodsServiceImpl.updateEduGoods} → {@code StockGoodsMapper.selectEduGoodsByGoodsId} + {@code StockGoodsMapper.updateEduGoods} → 读写表 {@code edu_goods}。</li>
     *   <li>返回流向：返回更新受影响行数至 {@code StockGoodsController.edit}，经 {@code toAjax(int)} 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockGoods 待修改的物品档案实体（须包含有效 {@code goodsId}，变更换算率时可通过 {@code recalcMode} 指定 {@code "A"} 或 {@code "B"}）
     * @return 数据库更新受影响行数（成功返回 {@code 1}）
     */
    public int updateEduGoods(StockGoods stockGoods);

    /**
     * 批量逻辑删除物品档案（仅允许删除库存为 0 的物品）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockGoodsServiceImpl} 实现）：
     * <ol>
     *   <li>遍历 {@code goodsIds} 数组，逐一查询物品档案并校验当前库存 {@code stockNum}。</li>
     *   <li>若任一物品存在且 {@code stockNum > 0}，立即抛出业务异常中止整批删除。</li>
     *   <li>全部校验通过后，调用 {@code StockGoodsMapper.deleteEduGoodsByGoodsIds(goodsIds)} 批量将 {@code del_flag} 更新为 {@code '2'}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（前置全量校验通过后执行单条批量更新 SQL）。</li>
     *   <li>权限校验：由上游 {@code StockGoodsController.remove} 的 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:remove,edu:goods:remove')")} 鉴权。</li>
     *   <li>参数校验：接口无校验注解，零库存约束在实现类内部校验。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：任一物品库存大于 0 时，实现类抛出 {@code ServiceException("物品【...】当前库存为 X，必须为0才可删除！")}，由 {@code GlobalExceptionHandler} 拦截返回；若 {@code goodsIds} 为 {@code null} 会抛出 {@code NullPointerException}，若为空数组则会触发 SQL 空 {@code IN ()} 语法异常。</li>
     *   <li>边界说明：已不存在的 ID 会被跳过库存检查，但全部 ID 都不存在时 SQL 影响行数为 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController.remove(Long[])}（{@code DELETE /stock/goods/{goodsIds}} 及兼容路径 {@code DELETE /edu/goods/{goodsIds}}）。</li>
     *   <li>内部依赖：实现类调用 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/goods/{goodsIds}} → {@code IStockGoodsService.deleteEduGoodsByGoodsIds} → {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsIds} → {@code StockGoodsMapper.selectEduGoodsByGoodsId} + {@code StockGoodsMapper.deleteEduGoodsByGoodsIds} → 读写表 {@code edu_goods}（置 {@code del_flag='2'}）。</li>
     *   <li>返回流向：返回逻辑删除受影响行数至 {@code StockGoodsController.remove}，经 {@code toAjax(int)} 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param goodsIds 需要批量删除的物品档案主键数组（不可为 {@code null} 或空数组）
     * @return 数据库逻辑删除受影响的行数
     */
    public int deleteEduGoodsByGoodsIds(Long[] goodsIds);

    /**
     * 逻辑删除单条物品档案信息（仅允许删除库存为 0 的物品）
     * <p>
     * 核心业务逻辑步骤（由 {@code StockGoodsServiceImpl} 实现）：
     * <ol>
     *   <li>根据 {@code goodsId} 查询当前物品档案记录。</li>
     *   <li>校验若物品存在且 {@code stockNum > 0}，拒绝删除并抛出业务异常。</li>
     *   <li>调用 {@code StockGoodsMapper.deleteEduGoodsByGoodsId(goodsId)} 将对应记录 {@code del_flag} 置为 {@code '2'}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（前置校验后执行单表逻辑删除更新）。</li>
     *   <li>权限校验：接口层无注解；当前仓库中暂无外部 Controller 直接调用本单条删除方法（前端统一走批量接口 {@link #deleteEduGoodsByGoodsIds(Long[])}）。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>异常类型：当前库存大于 0 时，实现类抛出 {@code ServiceException("物品【...】当前库存为 X，必须为0才可删除！")}。</li>
     *   <li>空值与边界：{@code goodsId} 不存在或为 {@code null} 时查询结果为 {@code null}，校验放行后 Mapper 更新返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前仓库无外部 Controller 直接调用（保留作单条档案删除服务能力）。</li>
     *   <li>内部依赖：实现类调用 {@code StockGoodsMapper}。</li>
     *   <li>下游交互：{@code IStockGoodsService.deleteEduGoodsByGoodsId} → {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsId} → {@code StockGoodsMapper.selectEduGoodsByGoodsId} + {@code StockGoodsMapper.deleteEduGoodsByGoodsId} → 读写表 {@code edu_goods}（置 {@code del_flag='2'}）。</li>
     *   <li>返回流向：返回逻辑删除受影响行数（成功为 {@code 1}，记录不存在为 {@code 0}）给调用方。</li>
     * </ul>
     * 
     * @param goodsId 物品档案主键（对应 {@code edu_goods.goods_id}）
     * @return 数据库逻辑删除受影响的行数
     */
    public int deleteEduGoodsByGoodsId(Long goodsId);
}
