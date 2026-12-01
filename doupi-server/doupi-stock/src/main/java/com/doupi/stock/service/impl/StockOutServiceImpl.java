package com.doupi.stock.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.SecurityUtils;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockOut;
import com.doupi.stock.domain.StockOutItem;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.mapper.StockOutItemMapper;
import com.doupi.stock.mapper.StockOutMapper;
import com.doupi.stock.service.IStockSeqService;
import com.doupi.stock.service.IStockOutService;

/**
 * 出库单 Service 业务层实现类
 *
 * <p><b>所属分层：</b>ServiceImpl（业务逻辑实现层，所属模块：{@code doupi-stock}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b></p>
 * <ul>
 *     <li>实现 {@link IStockOutService} 接口，统筹校园物资出库单的查询、详情明细装配、事务性出库扣减、单据修改、作废退库及级联删除全流程；</li>
 *     <li>封装双口径库存核算机制：支持普通领用（教师领用 {@code outType="1"}、学生领书 {@code outType="2"}）的整包装原子扣减，以及文印耗材出库（{@code outType="3"} 且 {@code conversionRate > 1}）按基础单位“张”进行的整包拆零精确扣减与回退；</li>
 *     <li>内置历史基准盘点数据（{@code outId <= maxBaselineOutId}，默认 {@code 1113}）只读保护锁，防止误作废或误删已盘点锁定的历史账目。</li>
 * </ul>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *     <li>Spring Framework：{@link Service}、{@link Autowired}、{@link Transactional}（强制异常全回滚保障单据与库存一致性）、{@link org.springframework.beans.factory.annotation.Value}（注入历史基准阈值配置）；</li>
 *     <li>持久层 Mapper：{@link StockOutMapper}、{@link StockOutItemMapper}、{@link StockGoodsMapper}；</li>
 *     <li>内部业务服务：{@link IStockSeqService}（生成 {@code CK + yyyyMMdd + 3位流水号} 业务单号）；</li>
 *     <li>平台通用工具与异常：{@link ServiceException}、{@link DateUtils}、{@link StringUtils}、{@link SecurityUtils}。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b></p>
 * <ul>
 *     <li>既作为后台「出库管理」功能的核心业务引擎，也作为教务印刷模块（{@code doupi-edu}）的底层库存联动服务，支撑印刷用纸自动出库、改单重扣、撤单退库与印刷错误损耗出库；</li>
 *     <li>同时为校园运营数据大屏提供出库流水数据。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方：</b>
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockOutController}（接口前缀 {@code /stock/out}、{@code /edu/out}：{@code list}、{@code export}、{@code getInfo}、{@code add}、{@code edit}、{@code cancel}、{@code remove}）；</li>
 *             <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（接口 {@code /screen/data}、{@code /screen/stream} 调用 {@code selectEduStockOutList} 展示大屏出库动态）；</li>
 *             <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（印刷记录新增、批量新增、修改、作废、批量作废、错误登记与删除时联动调用 {@code insertEduStockOut}、{@code cancelEduStockOut}、{@code deleteEduStockOutByOutId}）。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与数据交互：</b>
 *         <ul>
 *             <li>{@link IStockSeqService#generateNo(String)}：通过 Redis（{@code seq:edu:CK:yyyyMMdd}）与 {@code StockOutMapper#selectMaxOutNo} 生成唯一出库单号；</li>
 *             <li>{@link StockOutMapper}：读写主表 {@code edu_stock_out}（查询时左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）；</li>
 *             <li>{@link StockOutItemMapper}：读写明细表 {@code edu_stock_out_item}（查询时左联 {@code edu_goods}）；</li>
 *             <li>{@link StockGoodsMapper}：读写物品库存表 {@code edu_goods}（查询时左联 {@code edu_supplier}）。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class StockOutServiceImpl implements IStockOutService 
{
    /** 出库单主表数据访问 Mapper，负责 {@code edu_stock_out} 的联表查询、写入、状态更新与逻辑删除 */
    @Autowired
    private StockOutMapper stockOutMapper;

    /** 出库单明细数据访问 Mapper，负责 {@code edu_stock_out_item} 的明细查询与批量落库 */
    @Autowired
    private StockOutItemMapper stockOutItemMapper;

    /** 物品档案与库存数据访问 Mapper，负责 {@code edu_goods} 的库存核验、整包扣减/加回及散张拆零更新 */
    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    /** 教务单号生成服务，用于生成格式为 {@code CK + yyyyMMdd + 3位流水号} 的出库单编号 */
    @Autowired
    private IStockSeqService stockSeqService;

    /** 历史盘点基准锁定出库单主键上限阈值（读取配置 {@code edu.stock.baseline.maxOutId}，未配置时默认 {@code 1113}，{@code outId <= 该阈值} 的单据禁止作废或删除） */
    @org.springframework.beans.factory.annotation.Value("${edu.stock.baseline.maxOutId:1113}")
    private Long maxBaselineOutId = 1113L;

    /**
     * 查询出库单详情（含关联明细列表及出库总数量聚合）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>根据主键 {@code outId} 调用 {@code stockOutMapper.selectEduStockOutByOutId} 查询出库主单信息（含关联班级、经办人昵称、部门及印刷关联信息）；</li>
     *     <li>若主单存在，调用 {@code stockOutItemMapper.selectItemsByOutId} 拉取该单据下所有出库明细行并挂载到 {@code itemList}；</li>
     *     <li>遍历明细列表累加非空的 {@code item.getQuantity()}，汇总写入主单扩展属性 {@code totalQuantity}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}（只读查询）；权限由上游 Controller 的 {@code @PreAuthorize} 控制；本层无注解式参数校验。</p>
     *
     * <p><b>入参说明：</b>{@code outId} - 出库单主键 ID（{@code Long}，对应 {@code edu_stock_out.out_id}），可为 {@code null}（此时 Mapper 返回 {@code null}）。</p>
     *
     * <p><b>返回值说明：</b>返回装配好 {@code itemList} 与 {@code totalQuantity} 的 {@link StockOut} 实例；若指定 {@code outId} 无记录则返回 {@code null}。</p>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *     <li>无显式业务异常抛出，底层仅透传 MyBatis/Spring 数据访问异常；</li>
     *     <li>当主单不存在时跳过明细查询直接返回 {@code null}；当 {@code items} 为 {@code null} 或某明细 {@code quantity} 为 {@code null} 时安全跳过，{@code totalQuantity} 最低为 {@code 0L}，防止空指针。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockOutController#getInfo(Long)}（{@code GET /stock/out/{outId}}、{@code GET /edu/out/{outId}}）。</li>
     *     <li><b>内部依赖：</b>无内部私有方法调用。</li>
     *     <li><b>下游交互：</b>{@code StockOutMapper#selectEduStockOutByOutId}（主表 {@code edu_stock_out} 左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）→ {@code StockOutItemMapper#selectItemsByOutId}（明细表 {@code edu_stock_out_item} 左联 {@code edu_goods}）。</li>
     *     <li><b>返回流向：</b>返回给 {@code StockOutController#getInfo} 包装为 {@code AjaxResult} 响应前端单据详情弹窗。</li>
     * </ul>
     *
     * @param outId 出库单主键
     * @return 出库单详情对象（含明细集合与总数量），不存在时返回 {@code null}
     */
    @Override
    public StockOut selectEduStockOutByOutId(Long outId)
    {
        StockOut stockOut = stockOutMapper.selectEduStockOutByOutId(outId);
        if (stockOut != null)
        {
            List<StockOutItem> items = stockOutItemMapper.selectItemsByOutId(outId);
            stockOut.setItemList(items);
            // 累加明细数量作为主单展示用总数量，跳过空数量条目避免拆箱空指针
            long total = 0L;
            if (items != null)
            {
                for (StockOutItem item : items)
                {
                    if (item.getQuantity() != null)
                    {
                        total += item.getQuantity();
                    }
                }
            }
            stockOut.setTotalQuantity(total);
        }
        return stockOut;
    }

    /**
     * 按条件查询出库单列表
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>直接委托持久层按单号、出库类型、领用人、班级、印刷记录、时间区间、经办人及状态等条件过滤未删除（{@code del_flag = '0'}）的出库单，并按 {@code out_id DESC} 倒序返回。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}（只读查询）；后台接口受 Controller 层 {@code @PreAuthorize} 权限控制，大屏接口 {@code /screen/data}、{@code /screen/stream} 直接聚合调用；本方法无参数校验注解。</p>
     *
     * <p><b>入参说明：</b>{@code stockOut} - 查询条件封装对象（{@link StockOut}，可为新建空对象以查询全部有效单据），支持 {@code outNo}、{@code outType}、{@code receiver}、{@code classId}、{@code printId}、{@code printName}、{@code operator}、{@code status} 及 {@code params.beginTime}/{@code params.endTime}。</p>
     *
     * <p><b>返回值说明：</b>返回符合条件的 {@link StockOut} 列表（列表视图不含 {@code itemList} 明细）；无数据时返回空集合。</p>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *     <li>不主动抛出业务异常；</li>
     *     <li>若调用方在 Controller 层先执行了 {@code startPage()}，MyBatis 会自动由 PageHelper 拦截并重写为分页查询。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockOutController#list(StockOut)}（{@code GET /stock/out/list}、{@code /edu/out/list}）、{@code StockOutController#export}（{@code POST /stock/out/export}、{@code /edu/out/export}）、{@code DoupiScreenController#buildScreenDataMap()}（{@code GET /screen/data}、{@code /screen/stream}）。</li>
     *     <li><b>内部依赖：</b>无。</li>
     *     <li><b>下游交互：</b>{@code StockOutMapper#selectEduStockOutList(StockOut)} → MySQL 表 {@code edu_stock_out}（左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）。</li>
     *     <li><b>返回流向：</b>返回至 Controller 包装分页结果 {@code TableDataInfo}、导出 Excel 文件或提取最近出库动态推送至校园大屏。</li>
     * </ul>
     *
     * @param stockOut 出库单查询条件
     * @return 出库单集合
     */
    @Override
    public List<StockOut> selectEduStockOutList(StockOut stockOut)
    {
        return stockOutMapper.selectEduStockOutList(stockOut);
    }

    /**
     * 新增出库单（强制事务控制，严格校验库存并扣减）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li><b>前置合法性与库存预校验：</b>校验出库明细集合 {@code itemList} 非空，逐行校验 {@code goodsId} 非空、{@code quantity > 0} 及物品档案存在性；</li>
     *     <li><b>双口径库存充足性核验：</b>
     *         <ul>
     *             <li>若为文印耗材出库（{@code "3".equals(outType)}）且物品换算率 {@code conversionRate > 1}，按基础单位“张”汇总可用总量（{@code stockNum * rate + remainSheets}）与需求量比对；</li>
     *             <li>其余场景（普通领用或换算率为 1）直接核验整包装库存 {@code stockNum} 是否满足需求；</li>
     *         </ul>
     *     </li>
     *     <li><b>主单属性装配与落库：</b>生成 {@code CK + yyyyMMdd + 3位流水号} 单号，强制初始状态为 {@code "1"}（正常）及未删除标志 {@code "0"}；若出库时间为空则填充当前时间；经办人昵称与用户 ID 为空时从当前登录会话（{@code SecurityUtils}）自动补全（依次兜底 {@code nickName -> createBy -> "管理员"}），随后插入 {@code edu_stock_out} 获取自增 {@code outId}；</li>
     *     <li><b>库存精确扣减与明细批量写入：</b>遍历明细回填 {@code outId} 与创建时间：文印拆零模式重新计算整包数 {@code newStock = newTotal / rate} 与散张余量 {@code newRemain = (int)(newTotal % rate)} 后更新 {@code edu_goods}；普通模式调用条件原子扣减 SQL（{@code stock_num >= quantity}），受影响行数为 0 则抛异常触发全事务回滚；最后批量插入 {@code edu_stock_out_item}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>标注 {@code @Transactional(rollbackFor = Exception.class)}（任何异常均回滚主单、明细与库存变更）；接口权限由 {@code StockOutController#add} 的 {@code @PreAuthorize} 或上层教务接口控制；参数采用手写业务断言校验而非 Bean Validation 注解。</p>
     *
     * <p><b>入参说明：</b>{@code stockOut} - 待创建的出库单实体（{@link StockOut}），要求包含非空 {@code itemList}（每项需含合法 {@code goodsId} 与正整数 {@code quantity}），{@code outType}（{@code "1"}教师领用/{@code "2"}学生领书/{@code "3"}文印耗材出库）等字段。</p>
     *
     * <p><b>返回值说明：</b>返回主表 {@code edu_stock_out} 插入影响行数（正常为 {@code 1}）；异常时不返回直接抛出异常并回滚事务。</p>
     *
     * <p><b>异常类型与触发条件：</b></p>
     * <ul>
     *     <li>{@link ServiceException}：明细列表为空、未选择物品、出库数量 {@code <= 0}、物品不存在、预校验库存不足，或普通扣减阶段并发竞争导致 {@code deductStock} 返回 0 行时抛出（不捕获，直接触发 Spring 事务回滚）。</li>
     * </ul>
     *
     * <p><b>边界与并发处理：</b></p>
     * <ul>
     *     <li>{@code conversionRate} 为 {@code null} 或 {@code <= 0} 时安全兜底按 {@code 1} 处理，避免除零异常；{@code stockNum}/{@code remainSheets} 为 {@code null} 时按 0 参与运算；</li>
     *     <li>普通整包装扣减依赖 SQL {@code WHERE stock_num >= #{num}} 防止并发超扣；单号生成依赖 {@code synchronized} + Redis 缓存与库表最大值兜底；</li>
     *     <li>注意：外部直接调用时若 {@code SecurityUtils.getLoginUser()} 为空（如后台定时任务/无会话测试），需调用方预先填充 {@code operator}/{@code operatorId} 或在无登录上下文下注意 {@code SecurityUtils.getUserId()} 可能抛异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>
     *         <ul>
     *             <li>{@code StockOutController#add(StockOut)}（{@code POST /stock/out}、{@code POST /edu/out}）；</li>
     *             <li>{@code EduPrintRecordServiceImpl#insertEduPrintRecord}（{@code POST /edu/record}）、{@code insertEduPrintRecordBatch}（{@code POST /edu/record/batch}）、{@code updateEduPrintRecord}（{@code PUT /edu/record}）、{@code recordPrintError}（{@code PUT /edu/record/recordPrintError}）。</li>
     *         </ul>
     *     </li>
     *     <li><b>内部依赖：</b>{@link IStockSeqService#generateNo(String)}、{@link SecurityUtils#getLoginUser()}、{@link SecurityUtils#getUserId()}、{@link DateUtils#getNowDate()}、{@link StringUtils#isEmpty(String)}。</li>
     *     <li><b>下游交互：</b>{@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code updateEduGoods} / {@code deductStock}（表 {@code edu_goods}）→ {@code StockOutMapper#insertEduStockOut}（表 {@code edu_stock_out}）→ {@code StockOutItemMapper#batchInsertStockOutItems}（表 {@code edu_stock_out_item}）。</li>
     *     <li><b>返回流向：</b>返回插入行数给 Controller 转 {@code AjaxResult} 响应前端，或返回给 {@code EduPrintRecordServiceImpl} 并通过回填的 {@code stockOut.getOutId()} 关联保存至 {@code edu_print_record.out_id} / {@code error_out_id}。</li>
     * </ul>
     *
     * @param stockOut 出库单（含出库明细集合 {@code itemList}）
     * @return 主表新增受影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduStockOut(StockOut stockOut)
    {
        List<StockOutItem> items = stockOut.getItemList();
        if (items == null || items.isEmpty())
        {
            throw new ServiceException("出库明细列表不能为空！");
        }
        // 第一阶段：在写库前预先遍历全部明细做完整校验，尽量早失败减少无效锁竞争与回滚开销
        for (StockOutItem item : items)
        {
            if (item.getGoodsId() == null)
            {
                throw new ServiceException("出库明细中必须选择物品！");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0)
            {
                throw new ServiceException("出库数量必须大于0！");
            }
            // 校验库存充足性
            StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(item.getGoodsId());
            if (goods == null)
            {
                throw new ServiceException("出库物品不存在！");
            }
            // 换算率未配置或非正数时兜底为 1，防止后续取余/整除出现异常或误走拆零分支
            int rate = goods.getConversionRate() != null && goods.getConversionRate() > 0 ? goods.getConversionRate() : 1;
            // 仅当出库类型为文印耗材出库("3")且单包换算张数大于 1 时，才启用按“张”拆零核验与扣减
            boolean isSheetDeduct = "3".equals(stockOut.getOutType()) && rate > 1;

            if (isSheetDeduct)
            {
                // 文印耗材出库按基础单位（张）进行换算核验
                long totalAvailableSheets = (goods.getStockNum() != null ? goods.getStockNum() : 0L) * rate + (goods.getRemainSheets() != null ? goods.getRemainSheets() : 0);
                if (totalAvailableSheets < item.getQuantity())
                {
                    throw new ServiceException("物品【" + goods.getGoodsName() + "】库存不足，当前库存折合为 " + totalAvailableSheets
                            + " " + (goods.getBaseUnit() != null ? goods.getBaseUnit() : "张") + "（" + goods.getStockNum() + " " + goods.getUnit()
                            + (goods.getRemainSheets() != null && goods.getRemainSheets() > 0 ? "又" + goods.getRemainSheets() + "张" : "") + "），本次出库需求为 " + item.getQuantity() + " 张！");
                }
            }
            else
            {
                // 普通领用按整包装扣减
                long currentStock = goods.getStockNum() == null ? 0L : goods.getStockNum();
                if (currentStock < item.getQuantity())
                {
                    throw new ServiceException("物品【" + goods.getGoodsName() + "】库存不足，当前库存为 " + currentStock
                            + " " + goods.getUnit() + "，出库需求为 " + item.getQuantity() + " " + goods.getUnit() + "！");
                }
            }
        }

        // 生成自动流水单号 CK + yyyyMMdd + 3位流水号
        String outNo = stockSeqService.generateNo("CK");
        stockOut.setOutNo(outNo);
        stockOut.setStatus("1"); // 1-正常
        stockOut.setDelFlag("0");
        if (stockOut.getOutTime() == null)
        {
            stockOut.setOutTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(stockOut.getOperator()))
        {
            // 经办人统一记录当前登录用户：operator 存昵称、operator_id 存用户ID
            String nickName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                    ? SecurityUtils.getLoginUser().getUser().getNickName() : null;
            stockOut.setOperator(StringUtils.isNotEmpty(nickName) ? nickName
                    : (StringUtils.isNotEmpty(stockOut.getCreateBy()) ? stockOut.getCreateBy() : "管理员"));
        }
        if (stockOut.getOperatorId() == null)
        {
            stockOut.setOperatorId(SecurityUtils.getUserId());
        }
        stockOut.setCreateTime(DateUtils.getNowDate());

        int rows = stockOutMapper.insertEduStockOut(stockOut);

        // 扣减库存并插入明细
        for (StockOutItem item : items)
        {
            item.setOutId(stockOut.getOutId());
            item.setCreateTime(DateUtils.getNowDate());

            // 重新查询物品记录，使拆零扣减基于当前事务内最新状态计算
            StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(item.getGoodsId());
            int rate = goods != null && goods.getConversionRate() != null && goods.getConversionRate() > 0 ? goods.getConversionRate() : 1;
            boolean isSheetDeduct = "3".equals(stockOut.getOutType()) && rate > 1;

            if (isSheetDeduct && goods != null)
            {
                // 文印出库按基础单位（张）执行整包拆零精确扣减
                long oldStock = goods.getStockNum() != null ? goods.getStockNum() : 0L;
                int oldRemain = goods.getRemainSheets() != null ? goods.getRemainSheets() : 0;
                long totalSheets = oldStock * rate + oldRemain;
                long newTotal = totalSheets - item.getQuantity();

                // 将扣减后的总张数重新折算为“整包数 + 不足一包的散张余量”
                long newStock = newTotal / rate;
                int newRemain = (int) (newTotal % rate);

                goods.setStockNum(newStock);
                goods.setRemainSheets(newRemain);
                goods.setUpdateTime(DateUtils.getNowDate());
                stockGoodsMapper.updateEduGoods(goods);
            }
            else
            {
                // 普通领用按整包装扣减
                int deductRows = stockGoodsMapper.deductStock(item.getGoodsId(), item.getQuantity());
                // 若返回 0 说明在预校验与扣减之间发生了并发出库导致库存不足，必须抛异常回滚整笔事务
                if (deductRows == 0)
                {
                    throw new ServiceException("物品【" + (goods != null ? goods.getGoodsName() : item.getGoodsId())
                            + "】扣减库存失败，可能库存已被其他操作扣减！");
                }
            }
        }
        // 所有明细均校验并扣减成功后，一次性批量写入出库明细表提升数据库写入效率
        stockOutItemMapper.batchInsertStockOutItems(items);

        return rows;
    }

    /**
     * 修改出库单主单基础信息（不调整明细及库存数量）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>自动将 {@code updateTime} 刷新为当前系统时间；</li>
     *     <li>调用 {@code stockOutMapper.updateEduStockOut} 对 {@code edu_stock_out} 中非空字段执行动态更新。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}；权限由 {@code StockOutController#edit} 的 {@code @PreAuthorize} 控制；无注解式参数校验。</p>
     *
     * <p><b>入参说明：</b>{@code stockOut} - 待更新的出库单对象（{@link StockOut}），必须包含有效的 {@code outId}，仅修改传值非空的字段（如备注、领用人等基础信息）。</p>
     *
     * <p><b>返回值说明：</b>返回数据库更新受影响行数（通常为 {@code 1}，未匹配到主键时为 {@code 0}）。</p>
     *
     * <p><b>异常与边界处理：</b>不主动抛出业务异常；本方法不会重算或回滚库存，若需调整出库数量应走“作废原单 + 新增新单”流程。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockOutController#edit(StockOut)}（{@code PUT /stock/out}、{@code PUT /edu/out}）。</li>
     *     <li><b>内部依赖：</b>{@link DateUtils#getNowDate()}。</li>
     *     <li><b>下游交互：</b>{@code StockOutMapper#updateEduStockOut(StockOut)} → MySQL 表 {@code edu_stock_out}。</li>
     *     <li><b>返回流向：</b>返回受影响行数给 {@code StockOutController#edit} 转换为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     *
     * @param stockOut 出库单
     * @return 更新受影响行数
     */
    @Override
    public int updateEduStockOut(StockOut stockOut)
    {
        stockOut.setUpdateTime(DateUtils.getNowDate());
        return stockOutMapper.updateEduStockOut(stockOut);
    }

    /**
     * 作废出库单（强制事务控制，校验证据状态并按原扣减口径回退物品库存）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li><b>单据状态与历史基准校验：</b>查询主单 {@code stockOut}，若不存在则抛异常；若状态已为 {@code "2"}（已作废）则拒绝重复作废；若命中 {@link #isHistoricalBaselineStockOut} 历史基准锁（{@code outId <= maxBaselineOutId}），直接拦截并提示走专项运维核查流程；</li>
     *     <li><b>按原扣减模式逆向回退库存：</b>拉取该单据所有出库明细 {@code items} 并逐行读取物品最新档案：
     *         <ul>
     *             <li>若为文印耗材拆零出库（{@code "3".equals(outType)} 且 {@code conversionRate > 1}），将当前库存折算为总张数后加上退回张数 {@code item.getQuantity()}，再重新整除与取余还原为整包数 {@code stockNum} 与散张余量 {@code remainSheets} 更新至 {@code edu_goods}；</li>
     *             <li>其余场景直接调用 {@code stockGoodsMapper.addStock} 按整包装原子加回库存；</li>
     *         </ul>
     *     </li>
     *     <li><b>更新出库单状态：</b>仅更新 {@code status = "2"}（已作废）及 {@code updateTime}，保留原单据与明细记录以备审计追踪。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>标注 {@code @Transactional(rollbackFor = Exception.class)}（库存回退与单据作废状态变更在同一事务内原子提交/回滚）；接口权限由 {@code StockOutController#cancel} 或教务模块接口的 {@code @PreAuthorize} 控制；无参数校验注解。</p>
     *
     * <p><b>入参说明：</b>{@code outId} - 待作废的出库单主键 ID（{@code Long}，对应 {@code edu_stock_out.out_id}）。</p>
     *
     * <p><b>返回值说明：</b>返回主表状态更新受影响行数（正常为 {@code 1}）。</p>
     *
     * <p><b>异常类型与触发条件：</b></p>
     * <ul>
     *     <li>{@link ServiceException}：出库单不存在、出库单状态已为 {@code "2"}（重复作废），或属于历史盘点基准锁定单据时抛出并触发回滚。</li>
     * </ul>
     *
     * <p><b>边界与并发处理：</b></p>
     * <ul>
     *     <li>当明细列表为空时跳过库存回退直接将主单置为已作废；当文印物品已被删除或找不到物品记录（{@code goods == null}）时降级进入 {@code addStock} 分支，不会引发空指针；</li>
     *     <li>注意：{@code deleteEduStockOutByOutId} 会在内部直接调用本方法，由于 Spring AOP 同类自调用不会重新开启代理事务，依赖外层 {@code deleteEduStockOutByOutId} 或 {@code deleteEduStockOutByOutIds} 上的 {@code @Transactional} 保障事务一致性。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>
     *         <ul>
     *             <li>{@code StockOutController#cancel(Long)}（{@code PUT /stock/out/cancel/{outId}}、{@code PUT /edu/out/cancel/{outId}}）；</li>
     *             <li>本类 {@link #deleteEduStockOutByOutId(Long)}（删除未作废单据前自动触发退库）；</li>
     *             <li>{@code EduPrintRecordServiceImpl}（修改印刷记录重新扣减前作废旧单 {@code updateEduPrintRecord}、作废/批量作废印刷记录 {@code cancelEduPrintRecord} / {@code cancelEduPrintRecordByPrintIds}、记录印刷错误重算出库 {@code recordPrintError}）。</li>
     *         </ul>
     *     </li>
     *     <li><b>内部依赖：</b>{@link #isHistoricalBaselineStockOut(StockOut)}、{@link DateUtils#getNowDate()}。</li>
     *     <li><b>下游交互：</b>{@code StockOutMapper#selectEduStockOutByOutId} / {@code updateEduStockOut}（表 {@code edu_stock_out}）←→ {@code StockOutItemMapper#selectItemsByOutId}（表 {@code edu_stock_out_item}）←→ {@code StockGoodsMapper#selectEduGoodsByGoodsId} / {@code updateEduGoods} / {@code addStock}（表 {@code edu_goods}）。</li>
     *     <li><b>返回流向：</b>返回更新行数给 Controller 转为 {@code AjaxResult} 响应前端，或返回给 {@code EduPrintRecordServiceImpl} 继续后续印刷状态更新。</li>
     * </ul>
     *
     * @param outId 出库单主键
     * @return 主表状态更新受影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduStockOut(Long outId)
    {
        StockOut stockOut = stockOutMapper.selectEduStockOutByOutId(outId);
        if (stockOut == null)
        {
            throw new ServiceException("出库单不存在！");
        }
        if ("2".equals(stockOut.getStatus()))
        {
            throw new ServiceException("该出库单已作废，请勿重复操作！");
        }
        // 历史盘点基准数据已通过人工盘点锁定初始实物库存，禁止线上直接作废退库破坏账实平衡
        if (isHistoricalBaselineStockOut(stockOut))
        {
            throw new ServiceException("该出库单属于2026-10-14历史基准数据，实物库存已重新盘点锁定，禁止直接作废退库！如需调整请走专项运维核查流程。");
        }
        List<StockOutItem> items = stockOutItemMapper.selectItemsByOutId(outId);
        if (items != null)
        {
            for (StockOutItem item : items)
            {
                StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(item.getGoodsId());
                int rate = goods != null && goods.getConversionRate() != null && goods.getConversionRate() > 0 ? goods.getConversionRate() : 1;
                boolean isSheetDeduct = "3".equals(stockOut.getOutType()) && rate > 1;

                if (isSheetDeduct && goods != null)
                {
                    // 文印出库按基础单位（张）执行整包拆零加回回退
                    long oldStock = goods.getStockNum() != null ? goods.getStockNum() : 0L;
                    int oldRemain = goods.getRemainSheets() != null ? goods.getRemainSheets() : 0;
                    long totalSheets = oldStock * rate + oldRemain + item.getQuantity();

                    // 加回后若散张累计超过整包换算率，自动向整包数量进位
                    long newStock = totalSheets / rate;
                    int newRemain = (int) (totalSheets % rate);

                    goods.setStockNum(newStock);
                    goods.setRemainSheets(newRemain);
                    goods.setUpdateTime(DateUtils.getNowDate());
                    stockGoodsMapper.updateEduGoods(goods);
                }
                else
                {
                    stockGoodsMapper.addStock(item.getGoodsId(), item.getQuantity());
                }
            }
        }
        // 构造局部更新对象，仅修改 status 与 updateTime，避免覆盖主单其他业务字段
        StockOut updateObj = new StockOut();
        updateObj.setOutId(outId);
        updateObj.setStatus("2"); // 2-已作废
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return stockOutMapper.updateEduStockOut(updateObj);
    }

    /**
     * 批量删除出库单（强制事务，删除前若单据未作废则自动先作废回退库存）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>校验主键数组 {@code outIds} 非空且长度大于 0；</li>
     *     <li>逐个委托给 {@link #deleteEduStockOutByOutId(Long)} 执行历史基准检查、未作废自动退库及逻辑删除；</li>
     *     <li>全部成功后返回处理的数组长度 {@code outIds.length}，若数组为空则返回 {@code 0}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>标注 {@code @Transactional(rollbackFor = Exception.class)}（批量删除期间任一单据触发历史基准拦截或数据库异常时，整批全部回滚，避免部分删除部分失败）；权限由 {@code StockOutController#remove} 的 {@code @PreAuthorize} 控制；无参数校验注解。</p>
     *
     * <p><b>入参说明：</b>{@code outIds} - 需要删除的出库单主键数组（{@code Long[]}），可为 {@code null} 或空数组。</p>
     *
     * <p><b>返回值说明：</b>返回实际处理的出库单数量（非空数组返回 {@code outIds.length}，空/null 返回 {@code 0}）。</p>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *     <li>{@link ServiceException}：当任一待删单据命中历史基准锁或作废校验失败时，由内层 {@link #deleteEduStockOutByOutId(Long)} 抛出并触发整个批量事务回滚；</li>
     *     <li>{@code outIds} 为 {@code null} 或长度为 0 时安全返回 {@code 0}，不触发任何数据库写入。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>{@code StockOutController#remove(Long[])}（{@code DELETE /stock/out/{outIds}}、{@code DELETE /edu/out/{outIds}}）。</li>
     *     <li><b>内部依赖：</b>循环调用本类 {@link #deleteEduStockOutByOutId(Long)}（进而可能触发 {@link #cancelEduStockOut(Long)}）。</li>
     *     <li><b>下游交互：</b>经由单条删除与作废逻辑间接操作 {@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}。</li>
     *     <li><b>返回流向：</b>返回处理条数给 {@code StockOutController#remove} 包装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     *
     * @param outIds 需要删除的出库单主键集合
     * @return 处理的记录条数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduStockOutByOutIds(Long[] outIds)
    {
        if (outIds != null && outIds.length > 0)
        {
            for (Long outId : outIds)
            {
                deleteEduStockOutByOutId(outId);
            }
            return outIds.length;
        }
        return 0;
    }

    /**
     * 删除单条出库单信息（强制事务，若未作废则自动先作废回退库存）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>根据 {@code outId} 查询出库单主记录；</li>
     *     <li>若单据存在且命中 {@link #isHistoricalBaselineStockOut} 历史基准锁定范围，抛出异常禁止删除；</li>
     *     <li>若单据存在且当前状态非 {@code "2"}（尚未作废），先调用 {@link #cancelEduStockOut(Long)} 回退库存并将状态置为已作废，避免直接删除生效单据导致库存永久账实不符；</li>
     *     <li>调用 {@code stockOutMapper.deleteEduStockOutByOutId} 执行逻辑删除（将 {@code del_flag} 更新为 {@code '2'}）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>标注 {@code @Transactional(rollbackFor = Exception.class)}；权限由上游 {@code StockOutController#remove} 或教务删除接口控制；无注解式参数校验。</p>
     *
     * <p><b>入参说明：</b>{@code outId} - 出库单主键 ID（{@code Long}，对应 {@code edu_stock_out.out_id}）。</p>
     *
     * <p><b>返回值说明：</b>返回 {@code edu_stock_out} 逻辑删除受影响行数（正常为 {@code 1}，单据不存在时为 {@code 0}）。</p>
     *
     * <p><b>异常与边界处理：</b></p>
     * <ul>
     *     <li>{@link ServiceException}：若出库单属于历史基准锁定单据，抛出异常提示禁止直接删除并回滚事务；</li>
     *     <li>若单据已不存在（{@code stockOut == null}），跳过基准校验与退库步骤，直接执行逻辑删除并返回 {@code 0}；若单据已处于作废状态（{@code status == "2"}），跳过重复退库，直接执行逻辑删除。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>本类 {@link #deleteEduStockOutByOutIds(Long[])}（来自 {@code StockOutController#remove}），以及 {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintIds}（删除印刷记录时级联清理关联出库单）。</li>
     *     <li><b>内部依赖：</b>{@link #isHistoricalBaselineStockOut(StockOut)}、{@link #cancelEduStockOut(Long)}。</li>
     *     <li><b>下游交互：</b>{@code StockOutMapper#selectEduStockOutByOutId} / {@code deleteEduStockOutByOutId}（逻辑删除表 {@code edu_stock_out}）+ 未作废时联动 {@code edu_stock_out_item} 与 {@code edu_goods} 库存回退。</li>
     *     <li><b>返回流向：</b>返回删除影响行数给 {@link #deleteEduStockOutByOutIds} 或 {@code EduPrintRecordServiceImpl}。</li>
     * </ul>
     *
     * @param outId 出库单主键
     * @return 逻辑删除受影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduStockOutByOutId(Long outId)
    {
        StockOut stockOut = stockOutMapper.selectEduStockOutByOutId(outId);
        if (stockOut != null && isHistoricalBaselineStockOut(stockOut))
        {
            throw new ServiceException("该出库单【" + stockOut.getOutNo() + "】属于历史基准锁定数据，禁止直接删除！");
        }
        // 删除前必须确保已扣减的库存被退回：仅对尚未作废（status != "2"）的单据补执行作废退库
        if (stockOut != null && !"2".equals(stockOut.getStatus()))
        {
            cancelEduStockOut(outId);
        }
        return stockOutMapper.deleteEduStockOutByOutId(outId);
    }

    /**
     * 判断出库单是否属于盘点基准锁定范围内的历史单据
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *     <li>空值防御：若 {@code stockOut} 或 {@code stockOut.getOutId()} 为 {@code null}，返回 {@code false}；</li>
     *     <li>阈值比对：读取配置注入的 {@link #maxBaselineOutId}（为空时默认兜底 {@code 1113L}），判断 {@code outId <= threshold} 是否成立。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>私有纯内存辅助方法，不涉及事务、权限或参数校验注解。</p>
     *
     * <p><b>入参说明：</b>{@code stockOut} - 待判定的出库单实体对象（{@link StockOut}），可为 {@code null}。</p>
     *
     * <p><b>返回值说明：</b>{@code true} 表示属于历史基准锁定单据（禁止线上作废与删除）；{@code false} 表示非基准历史单据或入参为空。</p>
     *
     * <p><b>异常与边界处理：</b>不抛出任何异常；入参为空或主键为空时安全返回 {@code false}，配置未注入时兜底阈值 {@code 1113L}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方：</b>本类 {@link #cancelEduStockOut(Long)} 与 {@link #deleteEduStockOutByOutId(Long)}。</li>
     *     <li><b>内部依赖：</b>读取成员变量 {@link #maxBaselineOutId}。</li>
     *     <li><b>下游交互：</b>无外部与数据库交互。</li>
     *     <li><b>返回流向：</b>布尔结果返回至作废与删除方法，用于决定是否抛出历史基准锁定拦截异常。</li>
     * </ul>
     *
     * @param stockOut 待检查的出库单实体
     * @return 是否处于历史盘点基准锁定范围内
     */
    private boolean isHistoricalBaselineStockOut(StockOut stockOut)
    {
        if (stockOut == null || stockOut.getOutId() == null)
        {
            return false;
        }
        long threshold = maxBaselineOutId != null ? maxBaselineOutId : 1113L;
        return stockOut.getOutId() <= threshold;
    }
}
