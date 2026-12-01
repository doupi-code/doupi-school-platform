package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockGoods;

/**
 * 物品档案 Mapper 接口
 * <p>
 * 所属分层：Mapper（数据访问层 / MyBatis 持久层接口，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>负责校园物资基础档案及实时库存主表 {@code edu_goods} 的持久层操作，绑定同名 XML 映射文件 {@code mapper/stock/StockGoodsMapper.xml}。</li>
 *   <li>除标准物品档案 CRUD（含左连接供应商名称与低库存预警查询）及逻辑删除外，还提供高并发安全的原子库存累加（{@link #addStock}）、条件原子扣减（{@link #deductStock}）与盘点库存覆盖（{@link #updateStockNum}）能力。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>MyBatis 3：通过命名空间绑定 {@code StockGoodsMapper.xml} 中的 SQL 语句与 {@code StockGoodsResult} 结果映射；多参数方法使用全限定注解 {@code @org.apache.ibatis.annotations.Param} 显式命名参数。</li>
 *   <li>{@link StockGoods}：物品档案实体类，映射物品基本信息、包装换算率（{@code conversionRate}）、散张余量（{@code remainSheets}）、库存下限预警（{@code warnLow}）及联表只读字段 {@code supplierName}。</li>
 *   <li>{@link java.util.List}：承载物品列表查询结果集合。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>作为校园仓储与教务物资体系的核心主数据与库存核心表访问入口，同时服务于物品建档维护、采购入库加库存、物资出库/领用扣库存、文印耗材用纸核验及期末盘点校准库存等跨模块场景。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.stock.service.impl.StockGoodsServiceImpl}（档案 CRUD 与逻辑删除，入口 {@code StockGoodsController}：/stock/goods、/edu/goods）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockInServiceImpl}（入库加库存 {@code addStock}、作废回退扣减 {@code selectEduGoodsByGoodsId}/{@code deductStock}）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockOutServiceImpl}（出库校验与扣减/作废回退 {@code selectEduGoodsByGoodsId}/{@code deductStock}/{@code addStock}/{@code updateEduGoods}）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockCheckServiceImpl}（盘点明细预载 {@code selectEduGoodsList}、盘点审核覆盖库存 {@code updateStockNum}）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（教材/物资发放与回收撤销 {@code selectEduGoodsByGoodsId}/{@code deductStock}/{@code addStock}）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduPrintRecordServiceImpl}（文印用纸匹配与库存校验 {@code selectEduGoodsList}/{@code selectEduGoodsByGoodsId}）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl}（OCR 识别场景获取纸张耗材目录 {@code selectEduGoodsList}）</li>
 *       <li>单元测试：{@code StockInDeletionTest}、{@code EduPrintExtraPaperAndWechatImportTest}、{@code OcrParseTest}</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>MyBatis XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockGoodsMapper.xml}</li>
 *       <li>操作数据表：主表 {@code edu_goods}（增/改/软删/库存原子更新），关联只读表 {@code edu_supplier}（列表与详情查询时左连接补全 {@code supplier_name}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface StockGoodsMapper 
{
    /**
     * 根据物品主键查询物品档案详情（含默认供应商名称）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用公共片段 {@code selectStockGoodsVo}，以 {@code edu_goods g} 左连接 {@code edu_supplier s}（关联条件 {@code g.supplier_id = s.supplier_id}）。</li>
     *   <li>按 {@code where g.goods_id = #{goodsId}} 查询完整档案及当前 {@code stock_num}、{@code conversion_rate}、{@code remain_sheets} 字段。</li>
     *   <li>注意该查询不限制 {@code g.del_flag = '0'}，以便历史单据详情或追溯场景仍可读取已停用物品基础信息。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层不声明 {@code @Transactional}；在入库作废、出库、教材领用等场景中随上层 Service 事务运行。</li>
     *   <li>权限校验：Mapper 层无 {@code @PreAuthorize}，Web 权限由 {@code StockGoodsController.getInfo} 等上层入口控制。</li>
     *   <li>参数校验：无注解，通过 {@code #{goodsId}} 预编译绑定参数。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>数据库异常时抛出 {@code DataAccessException}。</li>
     *   <li>当 {@code goodsId} 为 {@code null} 或库中无记录时返回 {@code null}；上层在编辑、出库、作废等关键路径均会对返回值判空并抛出 {@code ServiceException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/goods/{goodsId}} → {@code StockGoodsController.getInfo} → {@code StockGoodsServiceImpl.selectEduGoodsByGoodsId} → 本方法</li>
     *       <li>{@code PUT /stock/goods} → {@code StockGoodsController.edit} → {@code StockGoodsServiceImpl.updateEduGoods} → 本方法（校验存在性及原库存/换算率）</li>
     *       <li>{@code DELETE /stock/goods/{goodsIds}} → {@code StockGoodsController.remove} → {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsIds} / {@code deleteEduGoodsByGoodsId} → 本方法（校验库存为 0）</li>
     *       <li>{@code StockInServiceImpl.cancelEduStockIn}、{@code StockOutServiceImpl.insertEduStockOut/cancelEduStockOut}、{@code EduMaterialRecordServiceImpl}、{@code EduPrintRecordServiceImpl}、{@code StockInDeletionTest} 等均会调用本方法读取实时库存与换算参数。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#selectEduGoodsByGoodsId} 及片段 {@code selectStockGoodsVo}、结果映射 {@code StockGoodsResult}。</li>
     *   <li>下游交互：只读查询主表 {@code edu_goods}，左连接只读表 {@code edu_supplier}。</li>
     *   <li>返回流向：返回 {@link StockGoods} 实例供前端详情回显，或供各业务 Service 执行库存校验、零库存删除校验及散张拆零计算。</li>
     * </ul>
     * 
     * @param goodsId 物品档案主键 ID（对应 {@code edu_goods.goods_id}）
     * @return 物品档案实体（含 {@code supplierName}）；不存在时返回 {@code null}
     */
    public StockGoods selectEduGoodsByGoodsId(Long goodsId);

    /**
     * 条件查询未逻辑删除的物品档案列表（含低库存预警过滤）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectStockGoodsVo} 左连接 {@code edu_supplier}，固定条件 {@code g.del_flag = '0'} 过滤已删除档案。</li>
     *   <li>按需动态拼接过滤条件：{@code goodsName} 模糊匹配、{@code category}、{@code supplierId}、{@code grade}、{@code spec}、{@code unit}、{@code stockNum}、{@code warnLow}、{@code location} 精确匹配。</li>
     *   <li>当 {@code params.isWarn == 'true'} 时追加条件 {@code g.stock_num < g.warn_low}，筛选低库存预警物资。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解，Web 入口由 {@code StockGoodsController.list / export}、{@code StockCheckController.prepareItems} 等控制。</li>
     *   <li>参数校验：无；当上层调用 {@code startPage()} 时受 PageHelper 分页拦截，其他内部调用返回全量匹配列表。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中直接引用 {@code params.isWarn}，因此调用方传入的 {@code stockGoods} 对象不可为 {@code null}（至少传 {@code new StockGoods()}）。</li>
     *   <li>所有条件为空时返回全部未删除物品；无匹配记录时返回空集合 {@code []}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/goods/list} / {@code POST /stock/goods/export} → {@code StockGoodsController.list / export} → {@code StockGoodsServiceImpl.selectEduGoodsList} → 本方法</li>
     *       <li>{@code GET /stock/check/prepare-items} → {@code StockCheckController.prepareItems} → {@code StockCheckServiceImpl.prepareCheckItems} → 本方法（预载盘点清单）</li>
     *       <li>{@code EduOcrServiceImpl.getPaperGoods}、{@code EduPrintRecordServiceImpl}（未指定纸张 ID 时匹配纸张物资）及测试 {@code EduPrintExtraPaperAndWechatImportTest}、{@code OcrParseTest}。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#selectEduGoodsList} 及片段 {@code selectStockGoodsVo}。</li>
     *   <li>下游交互：只读查询主表 {@code edu_goods}，左连接只读表 {@code edu_supplier}。</li>
     *   <li>返回流向：分页场景包装为 {@code TableDataInfo} 返回前端；盘点/文印/OCR 场景在 Service 层遍历构造明细或匹配目标纸张档案。</li>
     * </ul>
     * 
     * @param stockGoods 物品档案查询条件对象（不可为 {@code null}，各筛选属性及 {@code params.isWarn} 均可选）
     * @return 符合条件的物品档案集合（含供应商名称）
     */
    public List<StockGoods> selectEduGoodsList(StockGoods stockGoods);

    /**
     * 新增物品档案记录（自动回填自增主键）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <trim>} 动态拼接非空属性列（包括名称、分类、供应商、年级、规格、单位、初始库存、换算率、基础单位、散张余量、预警下限、库位、审计字段与删除标记）。</li>
     *   <li>配置 {@code useGeneratedKeys="true" keyProperty="goodsId"}，插入后将自增主键自动回写到 {@code stockGoods.goodsId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层不声明 {@code @Transactional}，由单条 {@code INSERT} 自动提交或跟随外层事务。</li>
     *   <li>权限校验：无（由 {@code StockGoodsController.add} 控制 {@code stock:goods:add / edu:goods:add}）。</li>
     *   <li>参数校验：无；上游 {@code StockGoodsServiceImpl.insertEduGoods} 强制校验教材年级并把初始 {@code stockNum} 覆写为 {@code 0L}、{@code delFlag} 置为 {@code "0"}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>数据库唯一索引冲突或非空列缺失时抛出 {@code DataAccessException}。</li>
     *   <li>要求 {@code stockGoods} 非空且核心必填字段（如 {@code goodsName}、{@code category}、{@code unit}）有效。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/goods}（{@code /edu/goods}）→ {@code StockGoodsController.add} → {@code StockGoodsServiceImpl.insertEduGoods} → 本方法 → 表 {@code edu_goods}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#insertEduGoods}。</li>
     *   <li>下游交互：向数据表 {@code edu_goods} 插入新物品记录。</li>
     *   <li>返回流向：受影响行数经 Service 返回 Controller，转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param stockGoods 新增物品档案实体（执行成功后 {@code goodsId} 字段被回填）
     * @return 插入影响行数（正常成功为 {@code 1}）
     */
    public int insertEduGoods(StockGoods stockGoods);

    /**
     * 动态更新物品档案信息（含拆零场景下的库存及散张余量回写）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 {@code <trim prefix="SET">} 对所有传入的非空字段执行选择性更新，按 {@code where goods_id = #{goodsId}} 定位记录。</li>
     *   <li>除常规档案属性编辑外，在文印耗材按“张”拆零出库/作废回退及换算率按模式 B 重算时，亦通过本方法同步更新 {@code stock_num} 与 {@code remain_sheets}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code StockOutServiceImpl} 中运行于 {@code @Transactional} 事务内，在 {@code StockGoodsServiceImpl} 中为单条 SQL 更新。</li>
     *   <li>权限校验：无（由 {@code StockGoodsController.edit} 或出库控制器控制）。</li>
     *   <li>参数校验：无；档案编辑路径由 {@code StockGoodsServiceImpl.updateEduGoods} 强制以库中当前库存覆写前端值，防止越权篡改库存。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code goodsId} 为 {@code null} 或不存在时影响行数为 {@code 0}。</li>
     *   <li>若除 {@code goodsId} 外其余字段均为 {@code null}，动态 {@code SET} 为空会触发 SQL 语法错误，因此调用前至少需保证 {@code updateTime} 等字段非空。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code PUT /stock/goods}（{@code /edu/goods}）→ {@code StockGoodsController.edit} → {@code StockGoodsServiceImpl.updateEduGoods} → 本方法 → 表 {@code edu_goods}。</li>
     *       <li>{@code StockOutServiceImpl.insertEduStockOut / cancelEduStockOut}（文印耗材按张拆零扣减与作废回退时同步更新 {@code stockNum} 与 {@code remainSheets}）→ 本方法 → 表 {@code edu_goods}。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#updateEduGoods}。</li>
     *   <li>下游交互：更新数据表 {@code edu_goods} 指定主键值记录。</li>
     *   <li>返回流向：受影响行数返回上游 Service，作为操作成功判定或事务提交依据。</li>
     * </ul>
     * 
     * @param stockGoods 待更新的物品档案实体（必须包含有效 {@code goodsId} 及待更新非空字段）
     * @return 更新影响行数（匹配记录通常为 {@code 1}，未匹配为 {@code 0}）
     */
    public int updateEduGoods(StockGoods stockGoods);

    /**
     * 根据主键逻辑删除单条物品档案（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code update edu_goods set del_flag = '2' where goods_id = #{goodsId}}，采用软删除保留历史出入库与盘点单据的关联档案信息。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及显式事务注解（单条 {@code UPDATE} 语句）。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：无；上游 {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsId} 会在调用前检查 {@code stockNum} 必须为 0。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code goodsId} 不存在或为 {@code null} 时返回 {@code 0}。</li>
     *   <li>注意本 SQL 本身不校验库存是否为 0，零库存校验由上层 {@code StockGoodsServiceImpl} 保证。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockGoodsServiceImpl.deleteEduGoodsByGoodsId} → 本方法 → 表 {@code edu_goods}（Controller 层当前路由 {@code DELETE /stock/goods/{goodsIds}} 调用批量删除方法）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#deleteEduGoodsByGoodsId}。</li>
     *   <li>下游交互：更新表 {@code edu_goods} 的 {@code del_flag} 为 {@code '2'}。</li>
     *   <li>返回流向：受影响行数返回 {@code StockGoodsServiceImpl}。</li>
     * </ul>
     * 
     * @param goodsId 物品档案主键 ID
     * @return 逻辑删除影响行数
     */
    // XML 执行逻辑删除（del_flag = '2'）而非物理删除，防止历史出入库、盘点明细关联物品名称失效
    public int deleteEduGoodsByGoodsId(Long goodsId);

    /**
     * 批量逻辑删除物品档案（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <foreach collection="array">} 拼接 {@code goods_id in (...)} 条件。</li>
     *   <li>执行 {@code update edu_goods set del_flag = '2' where goods_id in (...)} 批量标记删除。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解（单条批量 {@code UPDATE} 原子执行）。</li>
     *   <li>权限校验：无（由 {@code StockGoodsController.remove} 校验 {@code stock:goods:remove / edu:goods:remove}）。</li>
     *   <li>参数校验：无；上游 {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsIds} 逐一校验所有物品 {@code stockNum == 0} 后才执行本方法。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中 {@code <foreach>} 未做空数组判断，若传入 {@code null} 或空数组 {@code new Long[0]} 将引发 {@code BadSqlGrammarException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /stock/goods/{goodsIds}}（{@code /edu/goods/{goodsIds}}）→ {@code StockGoodsController.remove} → {@code StockGoodsServiceImpl.deleteEduGoodsByGoodsIds} → 本方法 → 表 {@code edu_goods}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#deleteEduGoodsByGoodsIds}。</li>
     *   <li>下游交互：批量更新数据表 {@code edu_goods} 的 {@code del_flag = '2'}。</li>
     *   <li>返回流向：受影响行数经 Service 返回 Controller，再由 {@code toAjax} 转为 JSON 响应前端。</li>
     * </ul>
     * 
     * @param goodsIds 待逻辑删除的物品档案主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 批量逻辑删除影响的行数
     */
    public int deleteEduGoodsByGoodsIds(Long[] goodsIds);

    /**
     * 数据库原子累加物品库存数量
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>直接执行数据库层增量更新 {@code update edu_goods set stock_num = stock_num + #{num} where goods_id = #{goodsId}}。</li>
     *   <li>利用数据库行锁与相对增量表达式避免并发“先读后写”导致的丢失更新问题。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无 {@code @Transactional}，由调用方 {@code StockInServiceImpl} / {@code StockOutServiceImpl} / {@code EduMaterialRecordServiceImpl} 的事务包裹，确保单据写入或作废与库存变更同成同败。</li>
     *   <li>权限校验 / 参数校验：Mapper 层无注解；使用 {@code @Param} 显式映射 {@code goodsId} 与 {@code num}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code num} 为 {@code null}，在 SQL 中与 {@code stock_num} 相加会使结果变为 {@code NULL}（若列不允许 NULL 则抛出 {@code DataIntegrityViolationException}），因此调用方必须保证 {@code num} 为非空正整数。</li>
     *   <li>当 {@code goodsId} 不存在时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code POST /stock/in} → {@code StockInController.add} → {@code StockInServiceImpl.insertEduStockIn} → 本方法（入库加库存）</li>
     *       <li>{@code PUT /stock/out/cancel/{outId}} / {@code DELETE /stock/out/{outIds}} → {@code StockOutController} → {@code StockOutServiceImpl.cancelEduStockOut} → 本方法（整包出库作废回退库存）</li>
     *       <li>{@code EduMaterialRecordServiceImpl}（教材退还回收完好入库、发放记录撤销回退库存）→ 本方法</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#addStock}。</li>
     *   <li>下游交互：原子更新数据表 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：返回 SQL 影响行数（正常为 {@code 1}），参与外层事务提交。</li>
     * </ul>
     *
     * @param goodsId 物品档案主键 ID（不可为 {@code null}）
     * @param num     需累加的整包装库存数量（调用方应校验为非空正整数）
     * @return 更新影响行数（匹配物品成功更新返回 {@code 1}，未匹配返回 {@code 0}）
     */
    // 使用 stock_num = stock_num + #{num} 数据库原子加法，避免并发入库/退库时内存读改写覆盖丢失
    public int addStock(@org.apache.ibatis.annotations.Param("goodsId") Long goodsId, @org.apache.ibatis.annotations.Param("num") Long num);

    /**
     * 数据库条件原子扣减物品库存（防超卖/防负库存，库存不足时扣减失败返回 0）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行带库存充裕前置条件的原子更新：{@code update edu_goods set stock_num = stock_num - #{num} where goods_id = #{goodsId} and stock_num >= #{num}}。</li>
     *   <li>借助 InnoDB 行锁与 {@code stock_num >= #{num}} 条件一次性完成校验与扣减，杜绝高并发下库存被扣成负数。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无 {@code @Transactional}，各调用方均在 {@code @Transactional(rollbackFor = Exception.class)} 事务中调用，一旦返回 {@code 0} 立即抛出 {@code ServiceException} 触发整单回滚。</li>
     *   <li>权限校验 / 参数校验：Mapper 层无注解；通过 {@code @Param} 绑定 {@code goodsId} 与 {@code num}。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>并发与不足处理：当目标物品不存在，或并发情况下实际 {@code stock_num < num} 时，本方法不抛 SQL 异常而是返回 {@code 0}；上游 {@code StockInServiceImpl.cancelEduStockIn}、{@code StockOutServiceImpl.insertEduStockOut} 与 {@code EduMaterialRecordServiceImpl} 必须检查返回值并在 {@code == 0} 时抛出业务异常中止操作。</li>
     *   <li>{@code num} 不得为 {@code null} 或负数（负数会导致条件扣减语义逆转变为加库存，需由上层校验 {@code quantity > 0}）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code PUT /stock/in/cancel/{inId}} / {@code DELETE /stock/in/{inIds}} → {@code StockInController} → {@code StockInServiceImpl.cancelEduStockIn} → 本方法（入库作废回退扣减）</li>
     *       <li>{@code POST /stock/out} → {@code StockOutController.add} → {@code StockOutServiceImpl.insertEduStockOut} → 本方法（普通整包出库扣减）</li>
     *       <li>{@code EduMaterialRecordServiceImpl}（教材/物资发放扣减、撤销回收单回扣库存）→ 本方法</li>
     *       <li>单元测试：{@code StockInDeletionTest}（并发/回退验证）</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#deductStock}。</li>
     *   <li>下游交互：条件原子更新数据表 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：返回影响行数（{@code 1} 表示扣减成功，{@code 0} 表示物品不存在或库存不足以扣减，由上层决定是否抛 {@code ServiceException} 回滚）。</li>
     * </ul>
     *
     * @param goodsId 物品档案主键 ID
     * @param num     需扣减的整包装库存数量（调用方须保证大于 {@code 0}）
     * @return 更新影响行数（扣减成功返回 {@code 1}；库存不足或物品不存在返回 {@code 0}）
     */
    // 通过 where stock_num >= #{num} 将余额校验与扣减合并为单条原子 SQL，并发下库存不足直接返回 0 行由 Service 抛异常回滚
    public int deductStock(@org.apache.ibatis.annotations.Param("goodsId") Long goodsId, @org.apache.ibatis.annotations.Param("num") Long num);

    /**
     * 盘点审核时直接覆盖设置物品库存数量
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code update edu_goods set stock_num = #{stockNum} where goods_id = #{goodsId}}，将物品当前账面库存直接校准为盘点实盘数量。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解，运行在 {@code StockCheckServiceImpl.auditEduStockCheck} 的 {@code @Transactional(rollbackFor = Exception.class)} 事务内，保证全部明细校准与盘点单置为已审核原子生效。</li>
     *   <li>权限校验：无（由 {@code StockCheckController.audit} 校验 {@code stock:check:audit / edu:check:audit}）。</li>
     *   <li>参数校验：无注解；上游 {@code StockCheckServiceImpl} 将空实盘数兜底为 {@code 0L} 后传入。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>注意：本方法为无条件覆盖更新，仅允许在盘点单审核通过时调用；若 {@code goodsId} 对应物品已被物理删除则返回 {@code 0}。</li>
     *   <li>{@code stockNum} 若为 {@code null} 将导致列被置空或触发数据库非空约束异常，调用前需做空值兜底。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /stock/check/audit/{checkId}}（{@code /edu/check/audit/{checkId}}）→ {@code StockCheckController.audit} → {@code StockCheckServiceImpl.auditEduStockCheck} → 本方法 → 表 {@code edu_goods}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockGoodsMapper.xml#updateStockNum}。</li>
     *   <li>下游交互：覆盖更新数据表 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：受影响行数返回 {@code StockCheckServiceImpl.auditEduStockCheck}（异常时触发整个审核事务回滚）。</li>
     * </ul>
     *
     * @param goodsId  物品档案主键 ID
     * @param stockNum 盘点审核确认后的最新实际库存数量（非空，通常 {@code >= 0}）
     * @return 更新影响行数（匹配记录为 {@code 1}，未匹配为 {@code 0}）
     */
    // 仅限盘点审核校准账实差异时调用，直接以实盘数覆盖 stock_num
    public int updateStockNum(@org.apache.ibatis.annotations.Param("goodsId") Long goodsId, @org.apache.ibatis.annotations.Param("stockNum") Long stockNum);
}
