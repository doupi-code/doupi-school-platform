package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockCheck;

/**
 * 盘点单 Mapper 接口
 * <p>
 * 所属分层：Mapper（数据访问层 / MyBatis 持久层接口，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>负责校园物资库存盘点单主表 {@code edu_stock_check} 的持久层 CRUD、条件筛选查询、最大单号查询与逻辑删除操作，映射文件为 {@code mapper/stock/StockCheckMapper.xml}。</li>
 *   <li>支撑盘点单制单、列表分页与导出检索、详情加载、编辑、审核状态流转、作废以及批量逻辑删除等核心仓储流程。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>MyBatis 3：通过命名空间绑定 {@code StockCheckMapper.xml} 中的动态 SQL（{@code <where>}、{@code <trim>}、{@code <foreach>}）及结果映射 {@code StockCheckResult}。</li>
 *   <li>{@link StockCheck}：盘点单主表实体类，映射单号、盘点类型、分类、盘点时间、经办人、状态及审计/逻辑删除字段。</li>
 *   <li>{@link java.util.List}：承载盘点单列表查询返回值（配合上层 PageHelper 实现分页拦截）。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>对应校园后勤/教务仓库盘点业务的主单据表访问入口，与 {@link StockCheckItemMapper}（明细表）及 {@link StockGoodsMapper}（物资库存校准）协同完成账实盘点闭环。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.stock.service.impl.StockCheckServiceImpl}（调用 {@code selectEduStockCheckByCheckId}、{@code selectEduStockCheckList}、{@code insertEduStockCheck}、{@code updateEduStockCheck}、{@code deleteEduStockCheckByCheckIds}）。</li>
 *       <li>上层入口为 {@code StockCheckController}（路由 {@code /stock/check/**} 与兼容路由 {@code /edu/check/**}）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>MyBatis XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockCheckMapper.xml}</li>
 *       <li>操作数据表：{@code edu_stock_check}（主表增删改查）。</li>
 *     </ol>
 *   </li>
 * </ul>
 */
public interface StockCheckMapper 
{
    /**
     * 根据盘点单主键查询盘点主表信息
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectStockCheckVo} 查询字段列表，执行 {@code where check_id = #{checkId}} 单条检索。</li>
     *   <li>注意该 SQL 未附加 {@code del_flag = '0'} 过滤条件，可查出单据当前最新字段与状态。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层不声明 {@code @Transactional}；在审核和作废流程中运行于 Service 事务内部。</li>
     *   <li>权限校验：Mapper 层无权限注解，由 {@code StockCheckController}（{@code query / audit / cancel}）控制。</li>
     *   <li>参数校验：无，通过 {@code #{checkId}} 预编译参数绑定。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>数据库异常时抛出 {@code DataAccessException}。</li>
     *   <li>当 {@code checkId} 为 {@code null} 或记录不存在时返回 {@code null}；上层在审核/作废时会判空并抛出 {@code ServiceException("盘点单不存在！")}。</li>
     *   <li>并发说明：本方法为普通 {@code SELECT}（未加 {@code FOR UPDATE} 行锁），高并发重复审核/作废控制依赖上层业务状态校验。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/check/{checkId}}（{@code /edu/check/{checkId}}）→ {@code StockCheckController.getInfo} → {@code StockCheckServiceImpl.selectEduStockCheckByCheckId} → 本方法 → 表 {@code edu_stock_check}。</li>
     *       <li>{@code PUT /stock/check/audit/{checkId}}（{@code /edu/check/audit/{checkId}}）→ {@code StockCheckController.audit} → {@code StockCheckServiceImpl.auditEduStockCheck} → 本方法 → 表 {@code edu_stock_check}。</li>
     *       <li>{@code PUT /stock/check/cancel/{checkId}}（{@code /edu/check/cancel/{checkId}}）→ {@code StockCheckController.cancel} → {@code StockCheckServiceImpl.cancelEduStockCheck} → 本方法 → 表 {@code edu_stock_check}。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#selectEduStockCheckByCheckId} 及片段 {@code selectStockCheckVo}、结果映射 {@code StockCheckResult}。</li>
     *   <li>下游交互：只读查询数据表 {@code edu_stock_check}。</li>
     *   <li>返回流向：详情接口中装配明细后返回前端；审核/作废接口中用于校验单据存在性及是否处于 {@code "1"}（待审核）状态。</li>
     * </ul>
     *
     * @param checkId 盘点单主键 ID（对应 {@code edu_stock_check.check_id}）
     * @return 盘点单主表实体（不含明细列表 {@code itemList}；未查到时返回 {@code null}）
     */
    public StockCheck selectEduStockCheckByCheckId(Long checkId);

    /**
     * 条件查询未删除的盘点单主表列表
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>固定过滤 {@code del_flag = '0'}，排除已逻辑删除的盘点单。</li>
     *   <li>按需动态拼接查询条件：{@code checkNo} 模糊匹配、{@code checkType} 精确匹配、{@code category} 精确匹配、{@code operator} 模糊匹配、{@code status} 精确匹配，以及通过 {@code params.beginTime} / {@code params.endTime} 按日格式化比对 {@code check_time} 起止范围。</li>
     *   <li>固定按 {@code check_id desc} 倒序输出最新盘点单。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解，由 {@code StockCheckController.list / export} 校验 {@code stock:check:list / export} 权限。</li>
     *   <li>参数校验：无；当由 {@code StockCheckController.list} 调用时受前置 {@code startPage()} 的 PageHelper 分页拦截，当由 {@code export} 调用时返回全量匹配结果。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界注意：XML 中直接引用 {@code params.beginTime} 与 {@code params.endTime}；由于 {@code BaseEntity#getParams()} 在空时懒初始化为 {@code HashMap}，一般不会空指针，但仍需确保传入的 {@code stockCheck} 参数本身不为 {@code null}。</li>
     *   <li>所有条件为空时返回全部 {@code del_flag = '0'} 的记录；无匹配数据时返回空集合 {@code []}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/check/list}（{@code /edu/check/list}）→ {@code StockCheckController.list} → {@code StockCheckServiceImpl.selectEduStockCheckList} → 本方法 → 表 {@code edu_stock_check}。</li>
     *       <li>{@code POST /stock/check/export}（{@code /edu/check/export}）→ {@code StockCheckController.export} → {@code StockCheckServiceImpl.selectEduStockCheckList} → 本方法 → 表 {@code edu_stock_check}。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#selectEduStockCheckList} 及片段 {@code selectStockCheckVo}、结果映射 {@code StockCheckResult}。</li>
     *   <li>下游交互：只读查询数据表 {@code edu_stock_check}。</li>
     *   <li>返回流向：列表接口交由 PageHelper 包装为 {@code TableDataInfo} 返回前端表格；导出接口交由 {@code ExcelUtil} 写出 Excel 文件流。</li>
     * </ul>
     *
     * @param stockCheck 盘点单查询条件实体（不可为 {@code null}，各筛选属性与 {@code params} 时间区间均可选）
     * @return 符合条件的盘点单主表实体集合（按 {@code check_id} 降序）
     */
    public List<StockCheck> selectEduStockCheckList(StockCheck stockCheck);

    /**
     * 新增盘点单主表记录（自动回填数据库自增主键）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 MyBatis {@code <trim>} 动态插入非空字段（涵盖 {@code checkNo}、{@code checkType}、{@code category}、{@code checkTime}、{@code operator}、{@code status}、{@code remark}、创建/更新审计字段及 {@code delFlag}）。</li>
     *   <li>XML 配置了 {@code useGeneratedKeys="true" keyProperty="checkId"}，插入成功后由 MyBatis 将数据库自增主键值自动回写到入参 {@code stockCheck.checkId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解，由 {@code StockCheckServiceImpl.insertEduStockCheck} 的 {@code @Transactional(rollbackFor = Exception.class)} 统一包裹主表插入与明细批量插入。</li>
     *   <li>权限校验：无（由 {@code StockCheckController.add} 控制）。</li>
     *   <li>参数校验：无；单号生成、默认状态 {@code "1"}、{@code delFlag="0"} 及时间填充均由 Service 层提前完成。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code checkNo} 重复触发唯一索引冲突或必填列为空，将抛出 {@code DataAccessException}（如 {@code DuplicateKeyException}）并导致 Service 事务回滚。</li>
     *   <li>插入后调用方直接读取 {@code stockCheck.getCheckId()} 绑定给明细集合，因此依赖驱动支持 {@code getGeneratedKeys}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/check}（{@code /edu/check}）→ {@code StockCheckController.add} → {@code StockCheckServiceImpl.insertEduStockCheck} → 本方法 → 表 {@code edu_stock_check}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#insertEduStockCheck}。</li>
     *   <li>下游交互：向数据表 {@code edu_stock_check} 插入一行新记录并回填 {@code checkId}。</li>
     *   <li>返回流向：受影响行数返回至 Service 并最终转为 {@code AjaxResult}；回填的 {@code checkId} 立即流向 {@code StockCheckItemMapper.batchInsertCheckItems} 作为明细外键。</li>
     * </ul>
     *
     * @param stockCheck 待插入的盘点单主表实体（执行后其 {@code checkId} 属性将被自增主键填充）
     * @return 插入影响行数（正常成功为 {@code 1}）
     */
    public int insertEduStockCheck(StockCheck stockCheck);

    /**
     * 动态更新盘点单主表信息
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <trim prefix="SET">} 对所有非空字段（字符串核心业务字段额外要求非空串）执行选择性更新。</li>
     *   <li>按 {@code where check_id = #{checkId}} 定位待更新的盘点单记录，常用于编辑主表属性以及审核（置 {@code status="2"}）、作废（置 {@code status="3"}）状态流转。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解；在审核/作废流程中处于 Service 事务内，在普通编辑流程中为单条 SQL 自动提交。</li>
     *   <li>权限校验：无（由 {@code StockCheckController.edit / audit / cancel} 控制）。</li>
     *   <li>参数校验：无；需保证 {@code stockCheck.checkId} 非空有效。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code checkId} 为 {@code null} 或对应记录不存在，SQL 影响行数为 {@code 0}。</li>
     *   <li>若除 {@code checkId} 外全部字段均为空，{@code <trim>} 会生成空 SET 子句引发 SQL 语法异常，因此调用方至少需设置如 {@code updateTime} 或目标状态等非空字段。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code PUT /stock/check}（{@code /edu/check}）→ {@code StockCheckController.edit} → {@code StockCheckServiceImpl.updateEduStockCheck} → 本方法 → 表 {@code edu_stock_check}。</li>
     *       <li>{@code PUT /stock/check/audit/{checkId}} → {@code StockCheckController.audit} → {@code StockCheckServiceImpl.auditEduStockCheck} → 本方法 → 表 {@code edu_stock_check}。</li>
     *       <li>{@code PUT /stock/check/cancel/{checkId}} → {@code StockCheckController.cancel} → {@code StockCheckServiceImpl.cancelEduStockCheck} → 本方法 → 表 {@code edu_stock_check}。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#updateEduStockCheck}。</li>
     *   <li>下游交互：更新数据表 {@code edu_stock_check} 对应主键值记录。</li>
     *   <li>返回流向：更新影响行数返回 Service 后由 Controller 通过 {@code toAjax} 转为操作结果响应前端。</li>
     * </ul>
     *
     * @param stockCheck 待更新的盘点单主表实体（必须携带 {@code checkId} 及至少一个需更新的非空字段）
     * @return 更新影响行数（匹配成功通常为 {@code 1}，未匹配记录为 {@code 0}）
     */
    public int updateEduStockCheck(StockCheck stockCheck);

    /**
     * 根据主键逻辑删除单条盘点单（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code update edu_stock_check set del_flag = '2' where check_id = #{checkId}}，以软删除标志隐藏单据而保留历史审计数据。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：Mapper 层无相关注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>单条逻辑删除不联动修改 {@code edu_stock_check_item} 与 {@code edu_goods} 库存。</li>
     *   <li>{@code checkId} 不存在或为 {@code null} 时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前在 Java 业务层暂无直接调用方（删除主流程统一调用 {@link #deleteEduStockCheckByCheckIds(Long[])}）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#deleteEduStockCheckByCheckId}。</li>
     *   <li>下游交互：更新表 {@code edu_stock_check} 的 {@code del_flag} 字段为 {@code '2'}。</li>
     *   <li>返回流向：返回受影响行数。</li>
     * </ul>
     *
     * @param checkId 盘点单主键 ID
     * @return 更新影响行数
     */
    // XML 实际执行逻辑删除（del_flag = '2'），保留单据与明细供后续库存审计追溯
    public int deleteEduStockCheckByCheckId(Long checkId);

    /**
     * 批量逻辑删除盘点单（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 MyBatis {@code <foreach collection="array">} 拼接主键值列表。</li>
     *   <li>执行 {@code update edu_stock_check set del_flag = '2' where check_id in (...)} 完成批量软删除。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解，由单条批量 {@code UPDATE} 语句保证原子性。</li>
     *   <li>权限校验：无（由 {@code StockCheckController.remove} 校验 {@code stock:check:remove / edu:check:remove}）。</li>
     *   <li>参数校验：无注解；需由调用方保证 {@code checkIds} 非空且长度大于 0。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中 {@code <foreach>} 未判断数组为空，若传入 {@code null} 或空数组会生成非法 SQL（{@code where check_id in}）并抛出 {@code BadSqlGrammarException}。</li>
     *   <li>本操作仅逻辑隐藏盘点单，不会回退已审核盘点单曾经修改过的物品库存。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /stock/check/{checkIds}}（{@code /edu/check/{checkIds}}）→ {@code StockCheckController.remove} → {@code StockCheckServiceImpl.deleteEduStockCheckByCheckIds} → 本方法 → 表 {@code edu_stock_check}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#deleteEduStockCheckByCheckIds}。</li>
     *   <li>下游交互：批量更新数据表 {@code edu_stock_check} 的 {@code del_flag = '2'}。</li>
     *   <li>返回流向：受影响行数经 Service 返回 Controller，再通过 {@code toAjax} 响应前端删除结果。</li>
     * </ul>
     *
     * @param checkIds 待逻辑删除的盘点单主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 受逻辑删除影响的行数
     */
    public int deleteEduStockCheckByCheckIds(Long[] checkIds);

    /**
     * 查询指定前缀下的最大盘点单号
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code select max(check_no) from edu_stock_check where check_no like concat(#{prefix}, '%')}，检索指定前缀（通常为 {@code PD + yyyyMMdd}）下字典序最大的盘点单号。</li>
     *   <li>不过滤 {@code del_flag}，避免因当天某张单据被逻辑删除而产生单号复用冲突。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：Mapper 层无相关注解；若用于单号兜底生成需配合全局唯一性或同步锁策略使用。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当对应前缀当天尚无盘点单记录时，SQL {@code MAX()} 聚合返回 {@code null}。</li>
     *   <li>注意：{@code prefix} 不应为 {@code null}，否则 {@code concat(null, '%')} 在 MySQL 中结果为 {@code null}，导致查询始终返回 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前在 Java 代码中暂无直接调用方（{@code StockSeqServiceImpl.generateNo("PD")} 当前仅基于 Redis 递增，暂未像 {@code RK}/{@code CK} 那样接入本方法作库表兜底，本方法保留供单号序列兜底查询使用）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockCheckMapper.xml#selectMaxCheckNo}。</li>
     *   <li>下游交互：只读聚合查询数据表 {@code edu_stock_check} 的 {@code check_no} 列。</li>
     *   <li>返回流向：返回当前前缀下的最大盘点单号字符串（无记录时为 {@code null}）。</li>
     * </ul>
     *
     * @param prefix 盘点单号前缀（如 {@code "PD20261201"}）
     * @return 匹配前缀的最大盘点单号；若不存在匹配记录则返回 {@code null}
     */
    public String selectMaxCheckNo(String prefix);
}
