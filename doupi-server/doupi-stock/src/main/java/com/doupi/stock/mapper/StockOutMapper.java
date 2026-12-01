package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockOut;

/**
 * 出库单主表 Mapper 接口（分层：Mapper 数据访问层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与教务物资库存管理模块）。<br>
 * 核心职责：负责出库单主表 {@code edu_stock_out} 的持久层操作，提供出库单详情与列表联表查询（关联班级、经办用户、部门与文印登记信息）、
 * 出库单新增（自动回填自增主键）、动态修改、单条与批量逻辑删除（{@code del_flag = '2'}），以及单号生成所需的当日最大出库单号查询。<br>
 * 整体功能定位：作为全校教师领用、学生领书及文印耗材出库的核心单据数据访问接口，既支撑仓储独立出库业务，也为教务日常物资发放和文印管理提供统一出库主单落库与流水号兜底查询。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 持久层框架：通过命名空间 {@code com.doupi.stock.mapper.StockOutMapper} 绑定 {@code StockOutMapper.xml} 中的动态 SQL 与结果映射 {@code StockOutResult}</li>
 *   <li>领域模型：{@link StockOut}（映射 {@code edu_stock_out} 主表及联表扩展展示字段）</li>
 *   <li>JDK 集合框架：{@link List}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>管理后台/大屏查看出库单台账及多条件检索（按单号、类型、领用人、班级、关联文印任务、出库时间区间、经办人、状态筛选）；</li>
 *   <li>仓储手动开具出库单、文印登记自动触发耗材出库单、教务日常领用同步生成全校出库流水单；</li>
 *   <li>出库单作废状态更新、删除前历史基准校验与逻辑删除；</li>
 *   <li>Redis 单号缓存失效时通过 {@link #selectMaxOutNo(String)} 从数据库兜底读取当日最大 {@code CK} 单号以保证单号连续不冲突。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.stock.service.impl.StockOutServiceImpl}（对接 {@code StockOutController} 暴露的 {@code /stock/out}、{@code /edu/out} 接口，以及 {@code DoupiScreenController} 大屏数据聚合与 {@code EduPrintRecordServiceImpl} 文印联动）</li>
 *       <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code grantMaterial} 方法同步写入全校出库主单，对接 {@code EduMaterialController} 的 {@code POST /edu/material/grant} 接口）</li>
 *       <li>{@code com.doupi.stock.service.impl.StockSeqServiceImpl}（{@code generateNo("CK")} 在 Redis 缓存未命中时查询最大出库单号兜底）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockOutMapper.xml}</li>
 *       <li>数据库表：主操作表 {@code edu_stock_out}（增改逻辑删查）；列表/详情联查表 {@code edu_class}（班级与年级）、{@code sys_user}（经办人昵称与领用人部门推导）、{@code sys_dept}（领用部门）、{@code edu_print_record}（关联文印任务ID与名称）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface StockOutMapper 
{
    /**
     * 根据出库单主键查询单条出库单详情（多表左联扩展信息）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>复用 XML 片段 {@code selectStockOutVo}，以 {@code edu_stock_out o} 左联 {@code edu_class c}、{@code sys_user op}、聚合子查询 {@code edu_print_record p}（过滤 {@code del_flag = '0' and out_id is not null}）及用户部门子查询 {@code u_dept}（按 {@code receiver = u_dept.nick_name} 匹配）；</li>
     *   <li>按 {@code where o.out_id = #{outId}} 精确查询主单记录（注意单条查询未追加 {@code o.del_flag = '0'} 过滤）。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解（只读查询）；在 {@code StockOutServiceImpl#cancelEduStockOut} 与 {@code deleteEduStockOutByOutId} 事务内调用时加入当前事务。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code #{outId}} 预编译防 SQL 注入。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null} 或记录不存在时返回 {@code null}；</li>
     *   <li>本查询不限制 {@code del_flag}，即便记录已逻辑删除也能按主键查出，用于删除前基准数据校验等场景；</li>
     *   <li>本方法仅查询主表及关联展示字段，不自动加载 {@code StockOut.itemList}（由 {@code StockOutServiceImpl#selectEduStockOutByOutId} 二次调用 {@code StockOutItemMapper#selectItemsByOutId} 组装）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockOutServiceImpl#selectEduStockOutByOutId(Long)}</li>
     *       <li>{@code StockOutServiceImpl#cancelEduStockOut(Long)}（校验单据是否存在、是否已作废、是否属于历史基准数据）</li>
     *       <li>{@code StockOutServiceImpl#deleteEduStockOutByOutId(Long)}（删除前校验历史基准锁定与作废状态）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.selectEduStockOutByOutId} → {@code <sql id="selectStockOutVo">} / {@code <resultMap id="StockOutResult">}</li>
     *   <li>下游交互：{@code GET /stock/out/{outId}} / {@code PUT /stock/out/cancel/{outId}} / {@code DELETE /stock/out/{outIds}}（{@code StockOutController}）及 {@code EduPrintRecordServiceImpl} → {@code StockOutServiceImpl} → {@code StockOutMapper#selectEduStockOutByOutId} → MySQL 表 {@code edu_stock_out} 左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}</li>
     *   <li>返回流向：返回 {@link StockOut} 对象（或 {@code null}）给 {@code StockOutServiceImpl}，用于详情组装响应前端或作为作废/删除状态机校验依据</li>
     * </ul>
     * </p>
     * 
     * @param outId 出库单主键 ID（{@code edu_stock_out.out_id}）
     * @return 出库单对象（含班级、年级、部门、经办人昵称及关联文印信息）；不存在时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当字符集/校对规则不兼容或数据库访问异常时抛出
     */
    public StockOut selectEduStockOutByOutId(Long outId);

    /**
     * 多条件查询未删除的出库单列表（支持时间范围与关联文印/部门筛选，兼容 PageHelper 分页）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>复用 {@code selectStockOutVo} 查询出库主单及关联班级、部门、经办人昵称、文印记录字段；</li>
     *   <li>固定过滤 {@code o.del_flag = '0'}，并动态支持 {@code outNo}（模糊）、{@code outType}（精确）、{@code receiver}（模糊）、{@code classId}（精确）、{@code printId}（精确）、{@code printName}（模糊）、{@code operator}（模糊）、{@code status}（精确）；</li>
     *   <li>通过 {@code params.beginTime} 与 {@code params.endTime} 使用 {@code date_format(..., '%y%m%d')} 按天闭区间过滤出库时间；</li>
     *   <li>固定按 {@code o.out_id desc} 倒序排列，最新出库单优先展示。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读查询）。<br>
     * 权限校验：无（由上游 {@code StockOutController} 的 {@code @PreAuthorize} 控制；大屏 {@code DoupiScreenController} 作为公开看板免鉴权只读调用）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li><strong>关键边界</strong>：XML 中直接引用了 {@code params.beginTime} 与 {@code params.endTime}，虽然 {@code StockOut} 继承的 {@code BaseEntity#getParams()} 在首次调用时会自动初始化空 {@code HashMap}，但若直接传入 {@code stockOut == null} 将引发 OGNL 解析异常；</li>
     *   <li>{@code receiver} 关联部门子查询使用 {@code COLLATE utf8mb4_unicode_ci} 避免跨表字符集校对冲突；若多用户同名（{@code nick_name}），部门取 {@code min(d.dept_name)}；</li>
     *   <li>无匹配记录时返回空集合 {@code List}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutServiceImpl#selectEduStockOutList(StockOut)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.selectEduStockOutList} → {@code <sql id="selectStockOutVo">} / {@code <resultMap id="StockOutResult">}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/out/list}（{@code /edu/out/list}）及 {@code POST /stock/out/export}（{@code /edu/out/export}）（{@code StockOutController#list/export}） → {@code StockOutServiceImpl#selectEduStockOutList} → {@code StockOutMapper#selectEduStockOutList}</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController}） → {@code StockOutServiceImpl#selectEduStockOutList} → {@code StockOutMapper#selectEduStockOutList}</li>
     *       <li>底层查询 MySQL 表 {@code edu_stock_out} 左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code List<StockOut>} 给 {@code StockOutServiceImpl}，最终用于后台列表分页展示、Excel 台账导出或校园运营大屏实时出库动态渲染</li>
     * </ul>
     * </p>
     * 
     * @param stockOut 出库单查询条件对象（非 {@code null}），可设置单号、类型、领用人、班级、文印信息、状态及 {@code params.beginTime}/{@code params.endTime}
     * @return 符合条件的未删除出库单集合（按 {@code out_id} 倒序）；无匹配数据时返回空集合
     * @throws org.springframework.dao.DataAccessException 当入参为 {@code null} 或数据库查询失败时抛出
     */
    public List<StockOut> selectEduStockOutList(StockOut stockOut);

    /**
     * 新增出库单主表记录（自增主键自动回填）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>向 {@code edu_stock_out} 表执行动态列插入，通过 {@code <trim>} 忽略空字符串或 {@code null} 属性（其中 {@code outNo}、{@code outType}、{@code operator}、{@code status} 要求非空串）；</li>
     *   <li>开启 {@code useGeneratedKeys="true" keyProperty="outId"}，落库后自动将数据库自增主键回填至 {@code stockOut.outId}，供后续批量插入出库明细及关联文印回写使用。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解，但上游 {@code StockOutServiceImpl#insertEduStockOut} 与 {@code EduMaterialRecordServiceImpl#grantMaterial} 均标注了 {@code @Transactional(rollbackFor = Exception.class)}。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若 {@code outNo} 在数据库存在唯一索引且并发下产生重复单号，将抛出 {@code DuplicateKeyException}（已由上游 {@code StockSeqServiceImpl#generateNo} 的 {@code synchronized} 锁与 Redis 序列号避免）；</li>
     *   <li>若 {@code stockOut} 关键非空列缺失，可能触发数据库非空约束异常或空插入 SQL 语法错误。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockOutServiceImpl#insertEduStockOut(StockOut)}（标准出库及文印耗材出库）</li>
     *       <li>{@code EduMaterialRecordServiceImpl#grantMaterial(EduMaterialRecord)}（教务物资发放同步生成出库主单，位于 try/catch 块内）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.insertEduStockOut}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code POST /stock/out} / {@code POST /edu/out}（{@code StockOutController#add}） → {@code StockOutServiceImpl#insertEduStockOut} → {@code StockOutMapper#insertEduStockOut} → MySQL 表 {@code edu_stock_out}</li>
     *       <li>{@code POST /edu/record} / {@code POST /edu/record/batch} / {@code PUT /edu/record/recordPrintError}（{@code EduPrintRecordController}） → {@code EduPrintRecordServiceImpl} → {@code StockOutServiceImpl#insertEduStockOut} → {@code StockOutMapper#insertEduStockOut} → MySQL 表 {@code edu_stock_out}</li>
     *       <li>{@code POST /edu/material/grant}（{@code EduMaterialController#grant}） → {@code EduMaterialRecordServiceImpl#grantMaterial} → {@code StockOutMapper#insertEduStockOut} → MySQL 表 {@code edu_stock_out}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回受影响行数（成功为 1，并回填 {@code stockOut.outId}）给上游 Service，随后使用该 {@code outId} 批量插入 {@code edu_stock_out_item} 或回写 {@code edu_print_record.out_id}/{@code error_out_id}</li>
     * </ul>
     * </p>
     * 
     * @param stockOut 待新增的出库单主实体（非 {@code null}），须包含 {@code outNo}、{@code outType}、{@code operator}、{@code status} 等核心属性
     * @return 数据库受影响的行数（正常插入返回 {@code 1}）
     * @throws org.springframework.dao.DataAccessException 当单号重复、违反非空/唯一约束或 SQL 执行异常时抛出
     */
    public int insertEduStockOut(StockOut stockOut);

    /**
     * 按主键动态修改出库单主表记录（常用于字段修改或状态置为作废）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>基于 {@code <trim prefix="SET" suffixOverrides=",">} 动态更新入参中的非空字段（其中 {@code outNo}、{@code outType}、{@code operator}、{@code status} 额外校验非空字符串）；</li>
     *   <li>按 {@code where out_id = #{outId}} 定位待更新的出库单记录。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解；在 {@code StockOutServiceImpl#cancelEduStockOut} 中于 {@code @Transactional} 事务内执行（库存回退完成后将 {@code status} 更新为 {@code "2"} 已作废）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null} 或记录不存在时，不影响任何数据行，返回 {@code 0}；</li>
     *   <li>若除 {@code outId} 外所有可更新属性均为 {@code null} 或空串，将生成非法 SQL 并抛出异常（上游 Service 均会填充 {@code updateTime} 防止空 SET）；</li>
     *   <li>常规编辑（{@code StockOutServiceImpl#updateEduStockOut}）仅更新主单元数据，不自动变更明细及商品库存。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockOutServiceImpl#updateEduStockOut(StockOut)}（修改出库单主表信息）</li>
     *       <li>{@code StockOutServiceImpl#cancelEduStockOut(Long)}（将出库单状态更新为 {@code "2"} 已作废）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.updateEduStockOut}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code PUT /stock/out} / {@code PUT /edu/out}（{@code StockOutController#edit}） → {@code StockOutServiceImpl#updateEduStockOut} → {@code StockOutMapper#updateEduStockOut} → MySQL 表 {@code edu_stock_out}</li>
     *       <li>{@code PUT /stock/out/cancel/{outId}} / {@code DELETE /stock/out/{outIds}}（{@code StockOutController#cancel/remove}）及 {@code EduPrintRecordServiceImpl} → {@code StockOutServiceImpl#cancelEduStockOut} → {@code StockOutMapper#updateEduStockOut} → MySQL 表 {@code edu_stock_out}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回受影响行数（1 表示成功，0 表示未命中）给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回前端</li>
     * </ul>
     * </p>
     * 
     * @param stockOut 待更新的出库单对象（非 {@code null}），须包含 {@code outId} 及至少一个待更新字段
     * @return 数据库受影响的行数（命中更新返回 {@code 1}，未找到记录返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当无有效更新字段或数据库执行异常时抛出
     */
    public int updateEduStockOut(StockOut stockOut);

    /**
     * 根据主键逻辑删除单条出库单（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑：执行 {@code update edu_stock_out set del_flag = '2' where out_id = #{outId}}，采用软删除保留历史审计记录，不删除关联明细表行。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解；上游 {@code StockOutServiceImpl#deleteEduStockOutByOutId} 启用了 {@code @Transactional(rollbackFor = Exception.class)}，先校验历史基准锁定并在未作废时级联作废回退库存，再调用本方法。<br>
     * 权限校验：无（由上游 Controller 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code outId} 为 {@code null} 或记录不存在时返回 {@code 0}；</li>
     *   <li>对已逻辑删除（{@code del_flag = '2'}）的记录重复调用仍会命中主键行并幂等返回 {@code 1}；</li>
     *   <li>本 Mapper 方法仅负责改写 {@code del_flag}，库存回退与基准数据保护完全由 {@code StockOutServiceImpl#deleteEduStockOutByOutId} 负责。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockOutServiceImpl#deleteEduStockOutByOutId(Long)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.deleteEduStockOutByOutId}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code DELETE /stock/out/{outIds}} / {@code DELETE /edu/out/{outIds}}（{@code StockOutController#remove}） → {@code StockOutServiceImpl#deleteEduStockOutByOutIds} → {@code StockOutServiceImpl#deleteEduStockOutByOutId} → {@code StockOutMapper#deleteEduStockOutByOutId}</li>
     *       <li>{@code DELETE /edu/record/{printIds}}（{@code EduPrintRecordController#remove}） → {@code EduPrintRecordServiceImpl#deleteEduPrintRecordByPrintId} → {@code StockOutServiceImpl#deleteEduStockOutByOutId} → {@code StockOutMapper#deleteEduStockOutByOutId}</li>
     *       <li>底层更新 MySQL 表 {@code edu_stock_out}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回受影响行数给 {@code StockOutServiceImpl}，完成单条（及批量循环）删除操作反馈</li>
     * </ul>
     * </p>
     * 
     * @param outId 待逻辑删除的出库单主键 ID
     * @return 数据库受影响的行数（命中记录返回 {@code 1}，未命中返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当数据库访问异常时抛出
     */
    public int deleteEduStockOutByOutId(Long outId);

    /**
     * 根据主键数组批量逻辑删除出库单（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑：使用 {@code <foreach collection="array">} 拼接 {@code update edu_stock_out set del_flag = '2' where out_id in (...)} 执行批量软删除。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解。<br>
     * 权限校验：无。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，XML 未对空数组做保护。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li><strong>关键边界</strong>：若 {@code outIds} 为 {@code null} 或空数组，MyBatis 会生成非法 SQL {@code where out_id in ()} 或抛出异常；</li>
     *   <li>直接调用本方法<strong>不会</strong>检查历史基准数据锁定，也<strong>不会</strong>作废并回退商品库存！因此当前业务层 {@code StockOutServiceImpl#deleteEduStockOutByOutIds} 改用循环调用 {@code deleteEduStockOutByOutId} 逐条校验并回退库存，而未直接调用本方法。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前代码库暂无直接调用方（{@code StockOutServiceImpl#deleteEduStockOutByOutIds} 已改为逐条调用 {@code deleteEduStockOutByOutId} 以确保基准校验与库存回退）</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.deleteEduStockOutByOutIds}</li>
     *   <li>下游交互：{@code StockOutMapper#deleteEduStockOutByOutIds} → MySQL 表 {@code edu_stock_out}</li>
     *   <li>返回流向：返回实际更新的记录行数给调用方</li>
     * </ul>
     * </p>
     * 
     * @param outIds 需要逻辑删除的出库单主键数组（必须非 {@code null} 且长度 &gt; 0）
     * @return 数据库受影响的行数
     * @throws org.springframework.dao.DataAccessException 当入参为 {@code null}/空数组导致 SQL 语法错误或数据库访问失败时抛出
     */
    public int deleteEduStockOutByOutIds(Long[] outIds);

    /**
     * 查询指定单号前缀下的最大出库单号（用于单号序列兜底生成）
     * <p>
     * 核心 SQL 逻辑：执行 {@code select max(out_no) from edu_stock_out where out_no like concat(#{prefix}, '%')}，按字典序检索匹配前缀的最大出库单号（包含已作废或已逻辑删除的历史单号，防止单号复用冲突）。
     * </p>
     * <p>
     * 事务控制：无（只读查询）。<br>
     * 权限校验：无（由内部序列号服务在业务开单时调用）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code #{prefix}} 预编译参数。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>当日尚无对应前缀的出库单时，聚合函数 {@code max(out_no)} 返回 {@code null}，上游 {@code StockSeqServiceImpl} 将从序号 {@code 1}（即 {@code 001}）开始生成；</li>
     *   <li>注意 {@code max(out_no)} 为字符串字典序最大值，要求同前缀下流水号固定定长补零（如 3 位 {@code %03d}）；</li>
     *   <li>若 {@code prefix} 为 {@code null}，{@code concat(null, '%')} 结果为 {@code null}，查询返回 {@code null}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockSeqServiceImpl#generateNo(String)}（当传入前缀为 {@code "CK"} 且 Redis 序列键 {@code seq:edu:CK:yyyyMMdd} 缓存未命中时触发）</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockOutMapper.selectMaxOutNo}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code POST /stock/out} / {@code POST /edu/out}（{@code StockOutController#add}） → {@code StockOutServiceImpl#insertEduStockOut} → {@code StockSeqServiceImpl#generateNo("CK")} → {@code StockOutMapper#selectMaxOutNo}</li>
     *       <li>{@code POST /edu/record} / {@code POST /edu/record/batch} / {@code PUT /edu/record/recordPrintError}（{@code EduPrintRecordController}） → {@code EduPrintRecordServiceImpl} → {@code StockOutServiceImpl#insertEduStockOut} → {@code StockSeqServiceImpl#generateNo("CK")} → {@code StockOutMapper#selectMaxOutNo}</li>
     *       <li>{@code POST /edu/material/grant}（{@code EduMaterialController#grant}） → {@code EduMaterialRecordServiceImpl#grantMaterial} → {@code StockSeqServiceImpl#generateNo("CK")} → {@code StockOutMapper#selectMaxOutNo}</li>
     *       <li>底层查询 MySQL 表 {@code edu_stock_out}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回最大单号字符串（如 {@code CK20260925012} 或 {@code null}）给 {@code StockSeqServiceImpl#generateNo}，截取末 3 位数字递增后写入 Redis 并返回新单号</li>
     * </ul>
     * </p>
     * 
     * @param prefix 出库单号前缀（通常为 {@code "CK" + yyyyMMdd} 格式，如 {@code "CK20260925"}）
     * @return 匹配该前缀的最大出库单号；无历史记录时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public String selectMaxOutNo(String prefix);
}
