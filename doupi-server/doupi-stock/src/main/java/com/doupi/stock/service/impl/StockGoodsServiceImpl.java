package com.doupi.stock.service.impl;

import java.util.List;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.service.IStockGoodsService;

/**
 * 物品档案核心业务逻辑实现类
 * <p>
 * 所属分层：ServiceImpl（业务逻辑实现层，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>实现 {@link IStockGoodsService} 接口，承接校园物资基础档案的全生命周期管理，涵盖单条档案详情查询、条件列表检索（含低库存预警过滤）、档案新增、档案编辑（含包装换算率变更重算）、批量删除及单条逻辑删除。</li>
 *   <li>强制执行三大核心资产约束：学生教材类物品（{@code category="2"}）必须指定适用年级；物品档案新建与编辑均禁止直接篡改账面库存（库存变动统一收口至入库、出库、盘点审核等单据流程）；当前库存大于 0 的物品禁止删除。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>Spring Framework（{@code @Service}、{@code @Autowired}）：负责业务 Bean 托管与依赖注入。</li>
 *   <li>{@link StockGoodsMapper}：MyBatis 持久化映射器，负责 {@code edu_goods} 的增删改查（查询时左连接 {@code edu_supplier} 带出供应商名称）。</li>
 *   <li>{@link DateUtils}、{@link StringUtils}、{@link com.doupi.common.exception.ServiceException}：提供当前时间获取、空字符串安全判断及业务规则阻断异常抛出。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>校园仓储与教务物资体系的基础主数据服务，支撑行政办公用品、学生教材、文印耗材（支持整包与散张多级换算）档案的统一维护与大屏预警统计读取。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.stock.StockGoodsController}（映射 REST 路由 {@code /stock/goods} 与兼容历史路由 {@code /edu/goods} 下的 {@code list}、{@code export}、{@code getInfo}、{@code add}、{@code edit}、{@code remove}）。</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（在 {@code buildScreenDataMap()} 中调用 {@code selectEduGoodsList} 拉取全量物资统计低库存预警，服务 {@code GET /screen/data} 与 {@code GET /screen/stream}）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>{@link StockGoodsMapper}（{@code StockGoodsMapper.xml} → 主表 {@code edu_goods}，列表与详情查询左连接供应商表 {@code edu_supplier}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class StockGoodsServiceImpl implements IStockGoodsService 
{
    /** 物品档案 MyBatis Mapper（负责 edu_goods 表的读写与 edu_supplier 联表查询） */
    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    /**
     * 根据主键查询物品档案详细信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link StockGoodsMapper#selectEduGoodsByGoodsId(Long)} 按主键查询 {@code edu_goods}，并左连接 {@code edu_supplier} 带出 {@code supplierName}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，纯只读查询）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockGoodsController.getInfo} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:query,edu:goods:query')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；数据库异常直接向上透传。</li>
     *   <li>空值边界：当 {@code goodsId} 为 {@code null} 或库中无匹配记录时返回 {@code null}；注意详情 SQL 未过滤 {@code del_flag}，传入已删除主键仍可查出历史档案。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController#getInfo(Long)}（接口 {@code GET /stock/goods/{goodsId}} 或兼容路径 {@code GET /edu/goods/{goodsId}}）。</li>
     *   <li>内部依赖：{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code GET /stock/goods/{goodsId}} → {@code StockGoodsServiceImpl#selectEduGoodsByGoodsId} → {@code StockGoodsMapper#selectEduGoodsByGoodsId} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：返回的 {@link StockGoods} 经 {@code StockGoodsController.getInfo} 包装为 {@code AjaxResult} 返回前端编辑表单与详情展示。</li>
     * </ul>
     * 
     * @param goodsId 物品档案主键 ID（对应 {@code edu_goods.goods_id}）
     * @return 包含供应商名称的 {@link StockGoods} 详情对象；不存在时返回 {@code null}
     */
    @Override
    public StockGoods selectEduGoodsByGoodsId(Long goodsId)
    {
        return stockGoodsMapper.selectEduGoodsByGoodsId(goodsId);
    }

    /**
     * 条件查询物品档案列表
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link StockGoodsMapper#selectEduGoodsList(StockGoods)} 联查 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>固定过滤未删除记录（{@code g.del_flag = '0'}），并按名称模糊、分类、供应商、年级、规格、单位、库存量、预警下限、库位及 {@code params.isWarn='true'}（筛选 {@code stock_num < warn_low}）等可选条件动态检索。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，纯只读列表查询）。</li>
     *   <li>权限校验：本层无注解；管理后台与移动端经 {@code StockGoodsController.list}/{@code export}（{@code @PreAuthorize}）访问，运营大屏经 {@code DoupiScreenController}（{@code /screen/**} 公开放行）调用。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，过滤字段均可选。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>不主动捕获异常；SQL 异常直接向上传播。</li>
     *   <li>空值边界：若 {@code stockGoods} 携带空条件实体，则返回全量未删除物资档案；若上游开启了 PageHelper 分页则返回当前页集合；无匹配数据时返回空列表 {@code []}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController#list(StockGoods)}（{@code GET /stock/goods/list}）、{@code StockGoodsController#export}（{@code POST /stock/goods/export}）以及 {@code DoupiScreenController#buildScreenDataMap()}（服务 {@code GET /screen/data} 与 {@code GET /screen/stream}）。</li>
     *   <li>内部依赖：{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code GET /stock/goods/list} → {@code StockGoodsServiceImpl#selectEduGoodsList} → {@code StockGoodsMapper#selectEduGoodsList} → 联查表 {@code edu_goods} 与 {@code edu_supplier}。</li>
     *   <li>返回流向：流向分页表格（{@code TableDataInfo}）、Excel 导出文件流，或大屏低库存预警计算逻辑。</li>
     * </ul>
     * 
     * @param stockGoods 物品档案查询条件对象（支持多字段筛选及 {@code params.isWarn} 低库存筛选，不可为 {@code null} 以避免 XML 中 {@code params.isWarn} 表达式空指针）
     * @return 符合条件的物品档案集合 {@code List<StockGoods>}（无记录时为空集合）
     */
    @Override
    public List<StockGoods> selectEduGoodsList(StockGoods stockGoods)
    {
        return stockGoodsMapper.selectEduGoodsList(stockGoods);
    }

    /**
     * 新增物品档案
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>业务规则校验：若物品分类为学生教材（{@code "2".equals(stockGoods.getCategory())}），强制要求 {@code grade} 非 {@code null} 且去除首尾空格后非空，否则阻断并抛出 {@link com.doupi.common.exception.ServiceException}。</li>
     *   <li>安全初始化固定字段：强制将初始库存 {@code stockNum} 置为 {@code 0L}（保证库存变动只能来源于入库/出库/盘点审核单据），设置逻辑删除标志 {@code delFlag = "0"}，并填充服务器当前时间 {@code createTime}。</li>
     *   <li>调用 {@link StockGoodsMapper#insertEduGoods(StockGoods)} 执行插入并回填自增主键 {@code goodsId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（单表 {@code INSERT} 操作本身原子）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockGoodsController.add} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:add,edu:goods:add')")} 控制。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过代码显式校验教材适用年级必填约束。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：教材分类未选择适用年级或仅传空白字符时抛出 {@code ServiceException("学生教材类物品必须选择适用年级！")}。</li>
     *   <li>防篡改边界：即使调用方在新增参数中传入了非零 {@code stockNum} 或非 {@code "0"} 的 {@code delFlag}，均会被本方法无条件覆写为 {@code 0L} 与 {@code "0"}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController#add(StockGoods)}（接口 {@code POST /stock/goods} 或兼容路径 {@code POST /edu/goods}）。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code POST /stock/goods} → {@code StockGoodsServiceImpl#insertEduGoods} → {@code StockGoodsMapper#insertEduGoods} → 写入表 {@code edu_goods}。</li>
     *   <li>返回流向：返回插入影响行数给 {@code StockGoodsController.add}，经 {@code toAjax()} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockGoods 待新增的物品档案实体（当 {@code category="2"} 时要求 {@code grade} 非空白；{@code stockNum} 与 {@code delFlag} 将被服务端覆写）
     * @return 数据库插入受影响行数（正常为 {@code 1}）
     * @throws com.doupi.common.exception.ServiceException 当物品分类为学生教材（{@code "2"}）但未填写有效适用年级时抛出
     */
     @Override
    public int insertEduGoods(StockGoods stockGoods)
    {
        // 学生教材必须绑定具体适用年级，以便后续按年级分班发放与统计消耗
        if ("2".equals(stockGoods.getCategory()) && (stockGoods.getGrade() == null || stockGoods.getGrade().trim().isEmpty()))
        {
            throw new com.doupi.common.exception.ServiceException("学生教材类物品必须选择适用年级！");
        }
        // 新建档案一律从零库存起步，杜绝绕过入库审批直接凭空建账
        stockGoods.setStockNum(0L);
        stockGoods.setDelFlag("0");
        stockGoods.setCreateTime(DateUtils.getNowDate());
        return stockGoodsMapper.insertEduGoods(stockGoods);
    }

    /**
     * 修改物品档案（含库存防篡改保护与包装换算率变更重算策略）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>教材年级合规校验：若修改后分类为学生教材（{@code "2"}），校验 {@code grade} 非空且非纯空白字符。</li>
     *   <li>查询原档案校验：按 {@code stockGoods.getGoodsId()} 从数据库查询 {@code oldGoods}，若不存在则抛出 {@link com.doupi.common.exception.ServiceException}。</li>
     *   <li>规范化换算率与基础单位：原换算率 {@code oldRate} 非空且大于 0 时取原值，否则默认 {@code 500}；新换算率 {@code newRate} 非空且大于 0 时取入参，否则沿用 {@code oldRate}；若 {@code baseUnit} 为空则依次沿用原值或兜底为 {@code "张"}。</li>
     *   <li>读取重算模式 {@code recalcMode}（为空默认取 {@code "A"}）及数据库当前的实际包装库存 {@code curStockNum} 与散张余量 {@code curRemainSheets}（空值均兜底 0）。</li>
     *   <li>库存保护与换算重算：严禁前端通过编辑档案直接篡改库存。若换算率发生变更且 {@code mode} 为 {@code "B"}（忽略大小写），则保持总基础数量 {@code oldStock * oldRate + oldRemain} 不变，按 {@code newRate} 重新整除与取模折算 {@code stockNum} 和 {@code remainSheets}；其余情况（模式 {@code "A"} 或换算率未变）一律回填原库值 {@code curStockNum} 与 {@code curRemainSheets}。</li>
     *   <li>刷新 {@code updateTime} 并调用 {@link StockGoodsMapper#updateEduGoods(StockGoods)} 持久化。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（先查原记录后执行单表 {@code UPDATE}）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockGoodsController.edit} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:edit,edu:goods:edit')")} 鉴权。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，由业务代码校验教材年级与记录存在性。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：教材未填年级抛出 {@code ServiceException("学生教材类物品必须选择适用年级！")}；{@code goodsId} 无效或记录不存在抛出 {@code ServiceException("待修改的物资档案不存在！")}。</li>
     *   <li>边界与并发说明：通过 {@code newRate > 0} 校验避免模式 B 下 {@code / newRate} 与 {@code % newRate} 发生除零异常；若编辑期间恰好发生并发出入库，因本方法先读旧值再全字段覆盖 {@code stockNum}/{@code remainSheets}，在模式 B/常规编辑时业务上应避免与大批量出入库同时更改换算率。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController#edit(StockGoods)}（接口 {@code PUT /stock/goods} 或兼容路径 {@code PUT /edu/goods}）。</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}、{@link DateUtils#getNowDate()}、{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code PUT /stock/goods} → {@code StockGoodsServiceImpl#updateEduGoods} → {@code StockGoodsMapper#selectEduGoodsByGoodsId}（查原档案）+ {@code StockGoodsMapper#updateEduGoods}（更新表 {@code edu_goods}）。</li>
     *   <li>返回流向：返回更新受影响行数给 {@code StockGoodsController.edit}，经 {@code toAjax()} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockGoods 待更新的物品档案实体（必须携带有效 {@code goodsId}；传入的 {@code stockNum}/{@code remainSheets} 会被忽略，换算率变更时通过 {@code recalcMode} 指定 {@code "A"} 或 {@code "B"}）
     * @return 数据库更新受影响行数（正常为 {@code 1}）
     * @throws com.doupi.common.exception.ServiceException 当分类为教材且未选年级，或 {@code goodsId} 对应的物资档案不存在时抛出
     */
    @Override
    public int updateEduGoods(StockGoods stockGoods)
    {
        if ("2".equals(stockGoods.getCategory()) && (stockGoods.getGrade() == null || stockGoods.getGrade().trim().isEmpty()))
        {
            throw new com.doupi.common.exception.ServiceException("学生教材类物品必须选择适用年级！");
        }

        StockGoods oldGoods = stockGoodsMapper.selectEduGoodsByGoodsId(stockGoods.getGoodsId());
        if (oldGoods == null)
        {
            throw new com.doupi.common.exception.ServiceException("待修改的物资档案不存在！");
        }

        // 历史未配置或非法换算率默认按标准 500 张/包兜底，确保新换算率始终为正整数避免除零风险
        Integer oldRate = oldGoods.getConversionRate() != null && oldGoods.getConversionRate() > 0 ? oldGoods.getConversionRate() : 500;
        Integer newRate = stockGoods.getConversionRate() != null && stockGoods.getConversionRate() > 0 ? stockGoods.getConversionRate() : oldRate;
        stockGoods.setConversionRate(newRate);

        if (StringUtils.isEmpty(stockGoods.getBaseUnit()))
        {
            // 未传基础单位时优先继承原档案设定，仍为空则默认“张”（适配学校文印纸张主流耗材场景）
            stockGoods.setBaseUnit(StringUtils.isNotEmpty(oldGoods.getBaseUnit()) ? oldGoods.getBaseUnit() : "张");
        }

        // 默认重算模式为模式 A（实物包装数保持不变）
        String mode = stockGoods.getRecalcMode();
        if (StringUtils.isEmpty(mode))
        {
            mode = "A";
        }

        // 库存数必须由出入库单唯一变更，物资档案编辑一律忽略前端传入的库存字段，
        // 始终以数据库当前值为准（仅当换算率变化时按所选模式重算）。
        Long curStockNum = oldGoods.getStockNum() != null ? oldGoods.getStockNum() : 0L;
        Integer curRemainSheets = oldGoods.getRemainSheets() != null ? oldGoods.getRemainSheets() : 0;

        // 当换算率发生变化时执行重算
        if (!oldRate.equals(newRate))
        {
            if ("B".equalsIgnoreCase(mode))
            {
                // 模式 B：纸张实际总张数不变，重算折合包装数（包数折半）
                // 先还原旧换算率下的总基础单位数量，再按新换算率整除得整包数、取余得散张余量
                long oldStock = oldGoods.getStockNum() != null ? oldGoods.getStockNum() : 0L;
                int oldRemain = oldGoods.getRemainSheets() != null ? oldGoods.getRemainSheets() : 0;
                long oldTotalSheets = oldStock * oldRate + oldRemain;

                long newStock = oldTotalSheets / newRate;
                int newRemain = (int) (oldTotalSheets % newRate);

                stockGoods.setStockNum(newStock);
                stockGoods.setRemainSheets(newRemain);
            }
            else
            {
                // 模式 A（默认）：实物包装数保持不变，重算折合总张数
                stockGoods.setStockNum(curStockNum);
                stockGoods.setRemainSheets(curRemainSheets);
            }
        }
        else
        {
            // 换算率未变更时强制回填原库库存与散张余量，彻底屏蔽前端可能误传或篡改的库存值
            stockGoods.setStockNum(curStockNum);
            stockGoods.setRemainSheets(curRemainSheets);
        }

        stockGoods.setUpdateTime(DateUtils.getNowDate());
        return stockGoodsMapper.updateEduGoods(stockGoods);
    }

    /**
     * 批量逻辑删除物品档案（零库存删除保护）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>遍历待删除主键数组 {@code goodsIds}，逐一调用 {@link StockGoodsMapper#selectEduGoodsByGoodsId(Long)} 查询档案当前库存。</li>
     *   <li>若任一物品存在且 {@code stockNum > 0}，立即抛出 {@link com.doupi.common.exception.ServiceException} 中止整批删除，保证任何一条记录都不会被部分删除。</li>
     *   <li>全部通过前置校验后，调用 {@link StockGoodsMapper#deleteEduGoodsByGoodsIds(Long[])} 执行批量逻辑删除（置 {@code del_flag = '2'}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（前置逐条只读校验全通过后，再执行单条批量 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：本层无注解，由上游 {@code StockGoodsController.remove} 通过 {@code @PreAuthorize("@ss.hasAnyPermi('stock:goods:remove,edu:goods:remove')")} 控制。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过业务逻辑强制校验零库存限制。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：当任一待删物品 {@code stockNum != null && stockNum > 0} 时，抛出 {@code ServiceException("物品【...】当前库存为 X，必须为0才可删除！")}。</li>
     *   <li>空值边界：若某个 ID 对应物品不存在（{@code goods == null}）或库存为 {@code null}/{@code <= 0}，则视为允许删除继续校验下一项；若 {@code goodsIds} 为 {@code null} 或空数组将在循环或 MyBatis {@code <foreach>} 处触发异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsController#remove(Long[])}（接口 {@code DELETE /stock/goods/{goodsIds}} 或兼容路径 {@code DELETE /edu/goods/{goodsIds}}）。</li>
     *   <li>内部依赖：{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code DELETE /stock/goods/{goodsIds}} → {@code StockGoodsServiceImpl#deleteEduGoodsByGoodsIds} → {@code StockGoodsMapper#selectEduGoodsByGoodsId}（校验库存）+ {@code StockGoodsMapper#deleteEduGoodsByGoodsIds}（逻辑删除表 {@code edu_goods}，置 {@code del_flag = '2'}）。</li>
     *   <li>返回流向：返回批量逻辑删除受影响行数给 {@code StockGoodsController.remove}，经 {@code toAjax()} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param goodsIds 需要删除的物品档案主键 ID 数组（非空且至少包含一个 ID）
     * @return 逻辑删除受影响行数（未匹配到记录时返回 {@code 0}）
     * @throws com.doupi.common.exception.ServiceException 当待删物品中存在当前库存大于 0 的记录时抛出
     */
    @Override
    public int deleteEduGoodsByGoodsIds(Long[] goodsIds)
    {
        // 先全量逐条检查库存，保证任一物品仍有库存时整批删除直接中止，不留部分删除脏状态
        for (Long goodsId : goodsIds)
        {
            StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(goodsId);
            if (goods != null && goods.getStockNum() != null && goods.getStockNum() > 0)
            {
                throw new com.doupi.common.exception.ServiceException("物品【" + goods.getGoodsName() + "】当前库存为 " + goods.getStockNum() + "，必须为0才可删除！");
            }
        }
        return stockGoodsMapper.deleteEduGoodsByGoodsIds(goodsIds);
    }

    /**
     * 逻辑删除单条物品档案信息（零库存删除保护）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link StockGoodsMapper#selectEduGoodsByGoodsId(Long)} 查询待删物品档案。</li>
     *   <li>校验该物品若存在且当前库存 {@code stockNum > 0}，则抛出 {@link com.doupi.common.exception.ServiceException} 拒绝删除。</li>
     *   <li>校验通过后，调用 {@link StockGoodsMapper#deleteEduGoodsByGoodsId(Long)} 执行单条逻辑删除（置 {@code del_flag = '2'}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式 {@code @Transactional}（前置校验后执行单条 {@code UPDATE}）。</li>
     *   <li>权限校验：本层无注解（实现 {@link IStockGoodsService#deleteEduGoodsByGoodsId(Long)} 接口契约，当前项目 Controller 统一调用批量删除方法 {@link #deleteEduGoodsByGoodsIds(Long[])}）。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，通过业务代码校验零库存约束。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>抛出异常：当 {@code goods != null && goods.getStockNum() != null && goods.getStockNum() > 0} 时，抛出 {@code ServiceException("物品【...】当前库存为 X，必须为0才可删除！")}。</li>
     *   <li>空值边界：当 {@code goodsId} 为 {@code null} 或记录不存在时，{@code goods} 为 {@code null} 跳过阻断，最终 SQL 影响行数为 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：实现 {@link IStockGoodsService#deleteEduGoodsByGoodsId(Long)} 接口（当前仓库内无 Controller 直接调用本单条方法，保留供服务内部或后续扩展调用）。</li>
     *   <li>内部依赖：{@link StockGoodsMapper}。</li>
     *   <li>下游交互：{@code StockGoodsServiceImpl#deleteEduGoodsByGoodsId} → {@code StockGoodsMapper#selectEduGoodsByGoodsId}（校验库存）+ {@code StockGoodsMapper#deleteEduGoodsByGoodsId}（逻辑删除表 {@code edu_goods}，置 {@code del_flag = '2'}）。</li>
     *   <li>返回流向：返回逻辑删除受影响行数（{@code 1} 表示成功，{@code 0} 表示主键不存在）给接口调用方。</li>
     * </ul>
     * 
     * @param goodsId 物品档案主键 ID（对应 {@code edu_goods.goods_id}）
     * @return 逻辑删除受影响行数（正常为 {@code 1}，未找到记录为 {@code 0}）
     * @throws com.doupi.common.exception.ServiceException 当物品当前库存大于 0 时抛出
     */
    @Override
    public int deleteEduGoodsByGoodsId(Long goodsId)
    {
        // 与批量删除保持完全一致的零库存守卫，防止有库存的物资被误删导致账实脱节
        StockGoods goods = stockGoodsMapper.selectEduGoodsByGoodsId(goodsId);
        if (goods != null && goods.getStockNum() != null && goods.getStockNum() > 0)
        {
            throw new com.doupi.common.exception.ServiceException("物品【" + goods.getGoodsName() + "】当前库存为 " + goods.getStockNum() + "，必须为0才可删除！");
        }
        return stockGoodsMapper.deleteEduGoodsByGoodsId(goodsId);
    }
}
