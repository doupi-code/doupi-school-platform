package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockIn;

/**
 * 入库单 Mapper 接口
 * <p>
 * 所属分层：Mapper（数据访问层 / MyBatis 持久层接口，所属模块：{@code doupi-stock}）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *   <li>负责校园物资入库单主表 {@code edu_stock_in} 的持久层操作，绑定同名 XML 映射文件 {@code mapper/stock/StockInMapper.xml}。</li>
 *   <li>涵盖入库单详情查询（联查供应商与经办人昵称）、并发安全行锁查询（{@code FOR UPDATE}）、多条件分页/导出列表检索、流水号前缀最大值兜底查询、新增主表、动态更新及逻辑删除（{@code del_flag = '2'}）。</li>
 * </ul>
 * <p>
 * 依赖的核心组件与第三方库：
 * <ul>
 *   <li>MyBatis 3：通过命名空间映射 {@code StockInMapper.xml} 中的动态 SQL、联表查询与 {@code StockInResult} 结果映射。</li>
 *   <li>{@link StockIn}：入库单主表实体类，映射入库单号、类型、供应商、经办人（姓名/ID/联查昵称）、状态、历史申报包数/金额及审计字段。</li>
 *   <li>{@link java.util.List}：承载入库单列表查询结果。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>作为校园仓储入库主账表的唯一持久层入口，支撑采购/调拨/捐赠/盘盈入库制单、台账检索与导出、入库单号序列 Redis 失效后的数据库兜底恢复，以及作废/删除场景下结合悲观行锁防止库存重复回退。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.stock.service.impl.StockInServiceImpl}（调用 {@code selectEduStockInByInId}、{@code selectEduStockInByInIdForUpdate}、{@code selectEduStockInList}、{@code insertEduStockIn}、{@code updateEduStockIn}、{@code deleteEduStockInByInId}，上层入口为 {@code StockInController}）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockSeqServiceImpl}（通过 {@code selectMaxInNo} 在 Redis 序列号缓存缺失时从数据库查询当日最大 {@code RK} 入库单号兜底）</li>
 *       <li>单元测试：{@code com.doupi.stock.service.impl.StockInDeletionTest}</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖：
 *     <ol>
 *       <li>MyBatis XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockInMapper.xml}</li>
 *       <li>操作数据表：主表 {@code edu_stock_in}（增/改/软删/锁行/查），关联只读表 {@code edu_supplier} 与 {@code sys_user}（在常规列表与详情查询中左连接补全 {@code supplier_name} 与 {@code operator_nick_name}）。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface StockInMapper 
{
    /**
     * 根据入库单主键查询入库单主表详情（联查供应商与经办人昵称）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用公共片段 {@code selectStockInVo}，以 {@code edu_stock_in i} 左连接 {@code edu_supplier s}（{@code i.supplier_id = s.supplier_id}）与 {@code sys_user u}（{@code i.operator_id = u.user_id}）。</li>
     *   <li>按 {@code where i.in_id = #{inId}} 检索单条主表记录（未过滤 {@code i.del_flag}，便于直接按 ID 查阅详情）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解，Web 入口由 {@code StockInController.getInfo} 校验 {@code stock:in:query / edu:in:query}。</li>
     *   <li>参数校验：无注解，通过 {@code #{inId}} 预编译绑定参数。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>数据库异常抛出 {@code DataAccessException}；{@code inId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /stock/in/{inId}}（{@code /edu/in/{inId}}）→ {@code StockInController.getInfo} → {@code StockInServiceImpl.selectEduStockInByInId} → 本方法 → 表 {@code edu_stock_in}、{@code edu_supplier}、{@code sys_user}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#selectEduStockInByInId} 及片段 {@code selectStockInVo}、结果映射 {@code StockInResult}。</li>
     *   <li>下游交互：只读查询主表 {@code edu_stock_in}，左连接只读表 {@code edu_supplier} 与 {@code sys_user}。</li>
     *   <li>返回流向：返回 {@link StockIn} 对象至 Service，继续装配 {@code itemList} 与 {@code totalAmount} 后封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param inId 入库单主键 ID（对应 {@code edu_stock_in.in_id}）
     * @return 入库单主表实体（含 {@code supplierName}、{@code operatorNickName}，不含明细列表）；不存在时返回 {@code null}
     */
    public StockIn selectEduStockInByInId(Long inId);

    /**
     * 查询未删除入库单并加排他行锁（{@code FOR UPDATE}），防止并发作废或删除重复回退库存
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code select * from edu_stock_in where in_id = #{inId} and del_flag = '0' for update}。</li>
     *   <li>在当前数据库事务内对目标入库单行施加 InnoDB 排他行锁（X 锁）并过滤已逻辑删除单据，保证并发作废/删除同一单据时串行化判定最新 {@code status} 与 {@code del_flag}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：<strong>必须在 {@code @Transactional} 事务上下文中调用</strong>（由 {@code StockInServiceImpl.cancelEduStockIn}、{@code deleteEduStockInByInId} 与 {@code deleteEduStockInByInIds} 开启事务），否则 {@code FOR UPDATE} 在自动提交模式下会立即释放锁而失效。</li>
     *   <li>权限校验：Mapper 层无注解，由 {@code StockInController.cancel / remove} 校验编辑或删除权限。</li>
     *   <li>参数校验：无注解，通过 {@code #{inId}} 预编译绑定参数。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>并发与阻塞：当多个事务同时对同一 {@code inId} 调用本方法时，后至事务在行锁处阻塞等待；若等待超时或发生死锁，将抛出 {@code CannotAcquireLockException} / {@code DeadlockLoserDataAccessException} 并回滚事务。</li>
     *   <li>当单据不存在或已被逻辑删除（{@code del_flag != '0'}）时返回 {@code null}：作废流程据此抛出 {@code ServiceException("入库单不存在！")}，删除流程据此直接返回 {@code 0} 实现幂等。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code PUT /stock/in/cancel/{inId}}（{@code /edu/in/cancel/{inId}}）→ {@code StockInController.cancel} → {@code StockInServiceImpl.cancelEduStockIn} → 本方法</li>
     *       <li>{@code DELETE /stock/in/{inIds}}（{@code /edu/in/{inIds}}）→ {@code StockInController.remove} → {@code StockInServiceImpl.deleteEduStockInByInIds} → {@code deleteEduStockInByInId} → 本方法</li>
     *       <li>单元测试：{@code StockInDeletionTest}（验证并发作废/删除场景下不重复扣减库存）</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#selectEduStockInByInIdForUpdate}。</li>
     *   <li>下游交互：对数据表 {@code edu_stock_in} 单行执行加锁只读查询（过滤 {@code del_flag = '0'}）。</li>
     *   <li>返回流向：返回加锁后的 {@link StockIn} 快照供 Service 校验 {@code status}（拦截已作废 {@code "2"} 与历史待核实 {@code "0"}），直至外层事务提交或回滚才释放行锁。</li>
     * </ul>
     *
     * @param inId 入库单主键 ID
     * @return 未被逻辑删除的入库单主表实体；不存在或已逻辑删除时返回 {@code null}
     */
    // 必须配合 Service 层 @Transactional 使用：通过 InnoDB FOR UPDATE 行锁串行化并发作废/删除请求，防止库存被重复扣减回退
    public StockIn selectEduStockInByInIdForUpdate(Long inId);

    /**
     * 条件查询未删除的入库单主表列表（含供应商与经办人昵称）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>复用 {@code selectStockInVo} 左连接 {@code edu_supplier} 与 {@code sys_user}，固定过滤 {@code i.del_flag = '0'}。</li>
     *   <li>按需动态拼接过滤条件：{@code inNo} 模糊、{@code inType} 精确、{@code supplierId} 精确、{@code operator} 模糊、{@code status} 精确，以及 {@code params.beginTime / endTime} 对 {@code i.in_time} 进行按日范围筛选。</li>
     *   <li>固定按 {@code i.in_id desc} 倒序排列，优先展示最新入库单。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：Mapper 层无注解，由 {@code StockInController.list / export} 校验 {@code stock:in:list / export}。</li>
     *   <li>参数校验：无；列表接口紧随 {@code startPage()} 后执行受 PageHelper 分页拦截，导出接口返回全量匹配结果。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>边界约束：XML 中直接读取 {@code params.beginTime} 与 {@code params.endTime}，传入的 {@code stockIn} 对象不可为 {@code null}。</li>
     *   <li>无筛选条件时返回全部未删除入库单；无匹配结果时返回空集合 {@code []}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code GET /stock/in/list}（{@code /edu/in/list}）→ {@code StockInController.list} → {@code StockInServiceImpl.selectEduStockInList} → 本方法</li>
     *       <li>{@code POST /stock/in/export}（{@code /edu/in/export}）→ {@code StockInController.export} → {@code StockInServiceImpl.selectEduStockInList} → 本方法</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#selectEduStockInList} 及片段 {@code selectStockInVo}。</li>
     *   <li>下游交互：只读查询主表 {@code edu_stock_in}，左连接只读表 {@code edu_supplier} 与 {@code sys_user}。</li>
     *   <li>返回流向：分页场景经 {@code getDataTable} 包装为 {@code TableDataInfo} 返回前端；导出场景交由 {@code ExcelUtil} 写出 Excel 文件。</li>
     * </ul>
     * 
     * @param stockIn 入库单查询条件实体（不可为 {@code null}，各筛选属性及 {@code params} 起止日期均可选）
     * @return 符合条件的入库单列表（按 {@code in_id} 降序排列）
     */
    public List<StockIn> selectEduStockInList(StockIn stockIn);

    /**
     * 新增入库单主表记录（自动回填数据库自增主键）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>使用 {@code <trim>} 动态插入非空列（含 {@code inNo}、{@code inType}、{@code supplierId}、{@code inTime}、{@code operator}、{@code operatorId}、{@code remark}、{@code status}、审计字段、{@code delFlag} 及历史申报字段 {@code declaredPackageCount}/{@code declaredAmount}）。</li>
     *   <li>配置 {@code useGeneratedKeys="true" keyProperty="inId"}，插入后将数据库生成的自增主键回写至 {@code stockIn.inId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解，由 {@code StockInServiceImpl.insertEduStockIn} 的 {@code @Transactional(rollbackFor = Exception.class)} 统一包裹主表、加库存及明细批量插入。</li>
     *   <li>权限校验：无（由 {@code StockInController.add} 控制 {@code stock:in:add / edu:in:add}）。</li>
     *   <li>参数校验：无；单号生成、入库类型规范化、默认状态 {@code "1"} 及当前登录经办人补充均在 Service 层前置完成。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>若 {@code inNo} 唯一约束冲突或必填列为空，抛出 {@code DataAccessException}（如 {@code DuplicateKeyException}）并触发 Service 事务回滚。</li>
     *   <li>插入成功后回填的 {@code inId} 直接用于组装明细列表外键。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/in}（{@code /edu/in}）→ {@code StockInController.add} → {@code StockInServiceImpl.insertEduStockIn} → 本方法 → 表 {@code edu_stock_in}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#insertEduStockIn}。</li>
     *   <li>下游交互：向数据表 {@code edu_stock_in} 插入单条主表记录并回填 {@code inId}。</li>
     *   <li>返回流向：受影响行数返回 Service 后由 Controller 转为 {@code AjaxResult}；回填的 {@code inId} 流向 {@code StockInItemMapper.batchInsertStockInItems}。</li>
     * </ul>
     * 
     * @param stockIn 待插入的入库单主表实体（执行后其 {@code inId} 属性被自增主键填充）
     * @return 插入影响行数（正常成功为 {@code 1}）
     */
    public int insertEduStockIn(StockIn stockIn);

    /**
     * 动态修改入库单主表信息
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <trim prefix="SET">} 动态拼接所有非空属性（含主表业务字段、状态 {@code status}、历史申报字段及审计字段）。</li>
     *   <li>按 {@code where in_id = #{inId}} 更新对应入库单记录，同时服务于普通编辑与作废状态置 {@code "2"}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解；在 {@code cancelEduStockIn} 中运行在行锁事务内，在 {@code updateEduStockIn} 中为单条 SQL 更新。</li>
     *   <li>权限校验：无（由 {@code StockInController.edit / cancel} 控制）。</li>
     *   <li>参数校验：无；需保证 {@code stockIn.inId} 有效。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code inId} 为 {@code null} 或无匹配记录时影响行数为 {@code 0}；若除 {@code inId} 外其余字段均为空会生成非法空 SET 子句，调用方至少需填充 {@code updateTime} 等字段。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ol>
     *       <li>{@code PUT /stock/in}（{@code /edu/in}）→ {@code StockInController.edit} → {@code StockInServiceImpl.updateEduStockIn} → 本方法 → 表 {@code edu_stock_in}。</li>
     *       <li>{@code PUT /stock/in/cancel/{inId}}（及删除未作废单据前置调用）→ {@code StockInController.cancel / remove} → {@code StockInServiceImpl.cancelEduStockIn} → 本方法 → 表 {@code edu_stock_in}（置 {@code status='2'}）。</li>
     *     </ol>
     *   </li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#updateEduStockIn}。</li>
     *   <li>下游交互：更新数据表 {@code edu_stock_in} 对应行。</li>
     *   <li>返回流向：更新影响行数经 Service 与 {@code toAjax} 返回前端。</li>
     * </ul>
     * 
     * @param stockIn 待更新的入库单主表实体（必须携带有效 {@code inId} 及至少一个待更新非空字段）
     * @return 更新影响行数（匹配成功为 {@code 1}，未匹配为 {@code 0}）
     */
    public int updateEduStockIn(StockIn stockIn);

    /**
     * 根据主键逻辑删除单条入库单（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code update edu_stock_in set del_flag = '2' where in_id = #{inId}}，将入库单标记为逻辑删除，保留主表及明细表数据以供库存审计追溯。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：Mapper 层无注解，由 {@code StockInServiceImpl.deleteEduStockInByInId / deleteEduStockInByInIds} 的 {@code @Transactional} 事务统一包裹（先作废回退库存，再调用本方法标记删除）。</li>
     *   <li>权限校验：无（由 {@code StockInController.remove} 校验 {@code stock:in:remove / edu:in:remove}）。</li>
     *   <li>参数校验：无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>本 SQL 本身不校验单据状态也不扣减库存；必须经由 {@code StockInServiceImpl.deleteEduStockInByInId} 先加行锁检查并回退未作废单据库存后再调用本方法。</li>
     *   <li>{@code inId} 不存在时返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /stock/in/{inIds}}（{@code /edu/in/{inIds}}）→ {@code StockInController.remove} → {@code StockInServiceImpl.deleteEduStockInByInIds} → {@code deleteEduStockInByInId} → 本方法 → 表 {@code edu_stock_in}（以及单元测试 {@code StockInDeletionTest}）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#deleteEduStockInByInId}。</li>
     *   <li>下游交互：更新数据表 {@code edu_stock_in} 的 {@code del_flag = '2'}。</li>
     *   <li>返回流向：受影响行数累加返回至 Controller 并转为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     * 
     * @param inId 入库单主键 ID
     * @return 逻辑删除影响行数
     */
    // XML 执行逻辑删除（del_flag = '2'），且外层 Service 需先完成行锁校验与未作废单据库存回退后再调用本方法
    public int deleteEduStockInByInId(Long inId);

    /**
     * 批量逻辑删除入库单（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>通过 {@code <foreach collection="array">} 拼接 {@code in_id in (...)} 条件，批量将 {@code del_flag} 更新为 {@code '2'}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务 / 权限 / 参数校验：Mapper 层无注解。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>注意：因批量删除前需逐单加行锁检查状态并在未作废时回退库存，{@code StockInServiceImpl.deleteEduStockInByInIds} 当前采用循环调用 {@code deleteEduStockInByInId}（进而调用单条软删 {@link #deleteEduStockInByInId}），故未直接调用本批量方法，本方法保留作为底层 XML 映射能力。</li>
     *   <li>边界约束：传入 {@code null} 或空数组会导致 {@code <foreach>} 产生非法 SQL 并抛出 {@code BadSqlGrammarException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前在 Java 业务层暂无直接调用方（批量删除经由 {@code StockInServiceImpl.deleteEduStockInByInIds} 逐单安全回退库存后调用 {@link #deleteEduStockInByInId(Long)}）。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#deleteEduStockInByInIds}。</li>
     *   <li>下游交互：批量更新数据表 {@code edu_stock_in} 的 {@code del_flag = '2'}。</li>
     *   <li>返回流向：返回批量更新影响行数。</li>
     * </ul>
     * 
     * @param inIds 待逻辑删除的入库单主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 受影响行数
     */
    public int deleteEduStockInByInIds(Long[] inIds);

    /**
     * 查询指定前缀下的最大入库单号（用于单号序列缓存兜底）
     * <p>
     * 核心 SQL 逻辑步骤：
     * <ol>
     *   <li>执行 {@code select max(in_no) from edu_stock_in where in_no like concat(#{prefix}, '%')}，查询当日指定前缀下字典序最大的入库单号。</li>
     *   <li>故意不附加 {@code del_flag = '0'} 过滤，确保即使当天已有单据被逻辑删除也不会重复生成相同单号。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *   <li>事务：不涉及事务（只读聚合查询）。</li>
     *   <li>权限校验：Mapper 层无注解。</li>
     *   <li>参数校验：无注解；上游 {@code StockSeqServiceImpl.generateNo} 使用 {@code synchronized} 方法级同步锁控制单机并发，并在 Redis 键缺失时调用本方法初始化序号基线。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>当当天尚无该前缀的入库单时，SQL {@code MAX(in_no)} 返回 {@code null}，上游序列号从 {@code 0} 起递增生成 {@code 001}。</li>
     *   <li>{@code prefix} 不可为 {@code null}（否则 {@code concat(null, '%')} 返回 {@code null} 使查询匹配失败）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/in} → {@code StockInController.add} → {@code StockInServiceImpl.insertEduStockIn} → {@code StockSeqServiceImpl.generateNo("RK")}（Redis 键 {@code seq:edu:RK:yyyyMMdd} 缓存失效时）→ 本方法 → 表 {@code edu_stock_in}。</li>
     *   <li>内部依赖：映射 XML 语句 {@code StockInMapper.xml#selectMaxInNo}。</li>
     *   <li>下游交互：只读聚合查询数据表 {@code edu_stock_in} 的 {@code in_no} 列。</li>
     *   <li>返回流向：返回当日最大入库单号（如 {@code RK20261201005}，无记录时为 {@code null}），供 {@code StockSeqServiceImpl} 截取末 3 位流水号并自增回写 Redis。</li>
     * </ul>
     * 
     * @param prefix 入库单号前缀（格式通常为 {@code RK + yyyyMMdd}，如 {@code "RK20261201"}）
     * @return 匹配前缀的最大入库单号字符串；若无匹配记录则返回 {@code null}
     */
    // 不过滤 del_flag，避免当天某张入库单被逻辑删除后新单据复用到同一流水号引发唯一键冲突
    public String selectMaxInNo(String prefix);
}
