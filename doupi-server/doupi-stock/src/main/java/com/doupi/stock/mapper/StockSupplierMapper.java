package com.doupi.stock.mapper;

import java.util.List;
import com.doupi.stock.domain.StockSupplier;

/**
 * 供应商档案 Mapper 接口（分层：Mapper 数据访问层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与教务物资库存管理模块）。<br>
 * 核心职责：负责供应商基础信息表 {@code edu_supplier} 的持久层 CRUD 操作，包括按主键查询详情、多条件列表查询（含供应商名称唯一性校验查询）、
 * 新增供应商（回填自增主键）、动态修改供应商信息，以及单条与批量逻辑删除（{@code del_flag = '2'}）。<br>
 * 整体功能定位：作为校园物资采购入库的往来单位主数据访问层，为采购入库单选择供应商、统计报表展示往来单位名称提供基础档案支撑。
 * </p>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>MyBatis 持久层框架：通过命名空间 {@code com.doupi.stock.mapper.StockSupplierMapper} 绑定 {@code StockSupplierMapper.xml} 中的动态 SQL 与结果映射 {@code StockSupplierResult}</li>
 *   <li>领域模型：{@link StockSupplier}（映射 {@code edu_supplier} 表字段）</li>
 *   <li>JDK 集合框架：{@link List}</li>
 * </ul>
 * </p>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *   <li>管理后台供应商档案的新增、编辑、查询、导出与逻辑删除；</li>
 *   <li>新增或修改供应商时配合业务层执行名称查重校验，防止重复建档；</li>
 *   <li>为入库单管理及出入库明细报表提供供应商主数据关联。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code com.doupi.stock.service.impl.StockSupplierServiceImpl}（对接 {@code StockSupplierController} 暴露的 {@code /stock/supplier} 与 {@code /edu/supplier} 接口）</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖关系：
 *     <ul>
 *       <li>XML 映射文件：{@code doupi-stock/src/main/resources/mapper/stock/StockSupplierMapper.xml}</li>
 *       <li>数据库表：{@code edu_supplier}（增改逻辑删查）</li>
 *     </ul>
 *   </li>
 * </ul>
 * </p>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface StockSupplierMapper 
{
    /**
     * 根据供应商主键查询单条供应商信息
     * <p>
     * 核心 SQL 逻辑：复用 XML 片段 {@code selectStockSupplierVo} 查询 {@code edu_supplier} 全量业务及审计字段，按 {@code where supplier_id = #{supplierId}} 精确检索（未追加 {@code del_flag = '0'} 过滤）。
     * </p>
     * <p>
     * 事务控制：无（只读查询）。<br>
     * 权限校验：无（由上游 {@code StockSupplierController#getInfo} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，使用 {@code #{supplierId}} 预编译防注入。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code supplierId} 为 {@code null} 或主键不存在时返回 {@code null}；</li>
     *   <li>因未过滤 {@code del_flag}，已逻辑删除（{@code del_flag = '2'}）的历史供应商记录仍可通过主键查出，以便历史入库单回溯。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockSupplierServiceImpl#selectEduSupplierBySupplierId(Long)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockSupplierMapper.selectEduSupplierBySupplierId} → {@code <sql id="selectStockSupplierVo">} / {@code <resultMap id="StockSupplierResult">}</li>
     *   <li>下游交互：{@code GET /stock/supplier/{supplierId}} 或 {@code GET /edu/supplier/{supplierId}}（{@code StockSupplierController#getInfo}） → {@code StockSupplierServiceImpl#selectEduSupplierBySupplierId} → {@code StockSupplierMapper#selectEduSupplierBySupplierId} → MySQL 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回 {@link StockSupplier} 对象（或 {@code null}）给 Service，最终由 Controller 封装为 {@code AjaxResult} 响应前端</li>
     * </ul>
     * </p>
     * 
     * @param supplierId 供应商主键 ID（{@code edu_supplier.supplier_id}）
     * @return 供应商实体对象；未查到对应记录时返回 {@code null}
     * @throws org.springframework.dao.DataAccessException 当数据库连接失败或 SQL 执行异常时抛出
     */
    public StockSupplier selectEduSupplierBySupplierId(Long supplierId);

    /**
     * 多条件查询未删除的供应商列表（兼容 PageHelper 分页与名称查重检索）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>复用 {@code selectStockSupplierVo} 查询 {@code edu_supplier} 字段；</li>
     *   <li>固定过滤 {@code del_flag = '0'}（仅返回有效在用供应商）；</li>
     *   <li>动态拼接过滤条件：{@code supplier_name} 模糊匹配（{@code like concat('%', #{supplierName}, '%')}）、{@code contact} 精确匹配、{@code phone} 精确匹配。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：无（只读查询）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>所有过滤字段为 {@code null} 或空串时返回全部未删除供应商；无匹配结果时返回空列表；</li>
     *   <li><strong>特别注意</strong>：{@code StockSupplierServiceImpl#checkSupplierNameUnique} 复用本方法进行名称查重，由于 SQL 对 {@code supplier_name} 采用前后模糊 {@code LIKE '%...%'}，若存在名称包含关系（如新建“晨光”而库中已有“晨光文具”），Service 层遍历结果时会判定为重复并抛出 {@code ServiceException}；</li>
     *   <li>若直接传入 {@code stockSupplier == null}，OGNL 解析属性将触发 {@code PersistenceException}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code StockSupplierServiceImpl#selectEduSupplierList(StockSupplier)}（列表分页查询与导出）</li>
     *       <li>{@code StockSupplierServiceImpl#checkSupplierNameUnique(StockSupplier)}（新增/修改供应商前的名称唯一性校验）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockSupplierMapper.selectEduSupplierList} → {@code <sql id="selectStockSupplierVo">} / {@code <resultMap id="StockSupplierResult">}</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code GET /stock/supplier/list}（{@code /edu/supplier/list}）及 {@code POST /stock/supplier/export}（{@code /edu/supplier/export}）（{@code StockSupplierController#list/export}） → {@code StockSupplierServiceImpl#selectEduSupplierList} → {@code StockSupplierMapper#selectEduSupplierList}</li>
     *       <li>{@code POST /stock/supplier} / {@code PUT /stock/supplier}（{@code StockSupplierController#add/edit}） → {@code StockSupplierServiceImpl#insertEduSupplier/updateEduSupplier} → {@code checkSupplierNameUnique} → {@code StockSupplierMapper#selectEduSupplierList}</li>
     *       <li>底层查询 MySQL 表 {@code edu_supplier}</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回 {@code List<StockSupplier>} 给 {@code StockSupplierServiceImpl}，用于前端表格分页渲染、Excel 导出或名称查重比对</li>
     * </ul>
     * </p>
     * 
     * @param stockSupplier 供应商查询条件对象（非 {@code null}），支持 {@code supplierName}（模糊）、{@code contact}（精确）、{@code phone}（精确）
     * @return 符合条件的有效供应商集合；无匹配数据时返回空列表
     * @throws org.springframework.dao.DataAccessException 当入参为 {@code null} 或数据库访问失败时抛出
     */
    public List<StockSupplier> selectEduSupplierList(StockSupplier stockSupplier);

    /**
     * 新增供应商记录（自增主键自动回填）
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>向 {@code edu_supplier} 表执行动态列插入，通过 {@code <trim>} 跳过空字段（{@code supplierName} 额外检查非空串）；</li>
     *   <li>开启 {@code useGeneratedKeys="true" keyProperty="supplierId"}，落库后自动将数据库生成的自增主键回填至 {@code stockSupplier.supplierId}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解（{@code StockSupplierServiceImpl#insertEduSupplier} 亦未标注 {@code @Transactional}，由单条 INSERT 自动提交保证原子性）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解；名称重复拦截由 {@code StockSupplierServiceImpl#checkSupplierNameUnique} 在插入前完成。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>若 {@code supplierName} 为 {@code null} 或空串导致缺失必填列，可能违反数据库非空约束并抛出异常；</li>
     *   <li>高并发下若两请求同时通过前置名称校验并写入同名供应商，且数据库建有唯一索引，后执行者将抛出 {@code DuplicateKeyException}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockSupplierServiceImpl#insertEduSupplier(StockSupplier)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockSupplierMapper.insertEduSupplier}</li>
     *   <li>下游交互：{@code POST /stock/supplier} 或 {@code POST /edu/supplier}（{@code StockSupplierController#add}） → {@code StockSupplierServiceImpl#insertEduSupplier}（校验名称唯一性并注入 {@code delFlag="0"}、{@code createTime}） → {@code StockSupplierMapper#insertEduSupplier} → MySQL 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回受影响行数（成功为 1，并回填 {@code supplierId}）给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回操作结果</li>
     * </ul>
     * </p>
     * 
     * @param stockSupplier 待新增的供应商实体（非 {@code null}），须提供非空 {@code supplierName}
     * @return 数据库受影响的行数（正常插入返回 {@code 1}）
     * @throws org.springframework.dao.DataAccessException 当违反非空/唯一约束、字段超长或 SQL 执行失败时抛出
     */
    public int insertEduSupplier(StockSupplier stockSupplier);

    /**
     * 按主键动态修改供应商信息
     * <p>
     * 核心 SQL 逻辑：
     * <ol>
     *   <li>基于 {@code <trim prefix="SET" suffixOverrides=",">} 动态生成更新列，仅修改入参中非 {@code null} 字段（{@code supplierName} 额外检查非空字符串）；</li>
     *   <li>按 {@code where supplier_id = #{supplierId}} 定位待更新记录。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解（{@code StockSupplierServiceImpl#updateEduSupplier} 未标注 {@code @Transactional}）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解；名称冲突校验由 {@code StockSupplierServiceImpl#checkSupplierNameUnique} 前置执行。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code supplierId} 为 {@code null} 或记录不存在时返回 {@code 0}；</li>
     *   <li>若除 {@code supplierId} 外无任何非空待更新字段，将产生非法 SQL 并抛异常（Service 层会设置 {@code updateTime} 可避免空 SET）。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockSupplierServiceImpl#updateEduSupplier(StockSupplier)}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockSupplierMapper.updateEduSupplier}</li>
     *   <li>下游交互：{@code PUT /stock/supplier} 或 {@code PUT /edu/supplier}（{@code StockSupplierController#edit}） → {@code StockSupplierServiceImpl#updateEduSupplier}（查重校验并注入 {@code updateTime}） → {@code StockSupplierMapper#updateEduSupplier} → MySQL 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回受影响行数（1 表示修改成功，0 表示未命中）给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回前端</li>
     * </ul>
     * </p>
     * 
     * @param stockSupplier 待更新的供应商实体（非 {@code null}），须包含 {@code supplierId}
     * @return 数据库受影响的行数（命中更新返回 {@code 1}，未找到记录返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当无更新字段、唯一约束冲突或数据库访问失败时抛出
     */
    public int updateEduSupplier(StockSupplier stockSupplier);

    /**
     * 根据主键逻辑删除单条供应商记录（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑：执行 {@code update edu_supplier set del_flag = '2' where supplier_id = #{supplierId}}，软删除以保留历史入库单关联的供应商名称展示。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解。<br>
     * 权限校验：无。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>{@code supplierId} 为 {@code null} 或记录不存在时返回 {@code 0}；</li>
     *   <li>重复逻辑删除同一主键仍命中该行并幂等返回 {@code 1}。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockSupplierServiceImpl#deleteEduSupplierBySupplierId(Long)}（当前 {@code StockSupplierController#remove} 走批量删除接口，本单条方法供 Service 内部或扩展调用）</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockSupplierMapper.deleteEduSupplierBySupplierId}</li>
     *   <li>下游交互：{@code StockSupplierServiceImpl#deleteEduSupplierBySupplierId} → {@code StockSupplierMapper#deleteEduSupplierBySupplierId} → MySQL 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回受影响行数（0 或 1）给 {@code StockSupplierServiceImpl}</li>
     * </ul>
     * </p>
     * 
     * @param supplierId 供应商主键 ID
     * @return 数据库受影响的行数（命中返回 {@code 1}，不存在返回 {@code 0}）
     * @throws org.springframework.dao.DataAccessException 当数据库访问异常时抛出
     */
    public int deleteEduSupplierBySupplierId(Long supplierId);

    /**
     * 根据主键数组批量逻辑删除供应商记录（置 {@code del_flag = '2'}）
     * <p>
     * 核心 SQL 逻辑：通过 {@code <foreach collection="array">} 拼接 {@code update edu_supplier set del_flag = '2' where supplier_id in (...)} 执行批量软删除，保障已关联该供应商的历史入库单与明细报表仍可正常联查显示名称。
     * </p>
     * <p>
     * 事务控制：Mapper 层无注解（{@code StockSupplierServiceImpl#deleteEduSupplierBySupplierIds} 亦未标注 {@code @Transactional}，由单条批量 SQL 保证原子性）。<br>
     * 权限校验：无（由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解，XML 未对空数组做保护。
     * </p>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li><strong>关键边界</strong>：若 {@code supplierIds} 为 {@code null} 或长度为 0 的空数组，MyBatis 将生成非法 SQL {@code where supplier_id in ()} 或抛出异常；调用方须确保至少传入一个有效主键；</li>
     *   <li>数组中部分主键不存在时仅更新存在的记录，返回实际受影响行数。</li>
     * </ul>
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code StockSupplierServiceImpl#deleteEduSupplierBySupplierIds(Long[])}</li>
     *   <li>内部依赖：XML Statement {@code com.doupi.stock.mapper.StockSupplierMapper.deleteEduSupplierBySupplierIds}</li>
     *   <li>下游交互：{@code DELETE /stock/supplier/{supplierIds}} 或 {@code DELETE /edu/supplier/{supplierIds}}（{@code StockSupplierController#remove}） → {@code StockSupplierServiceImpl#deleteEduSupplierBySupplierIds} → {@code StockSupplierMapper#deleteEduSupplierBySupplierIds} → MySQL 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回实际更新的记录行数给 Service，最终由 Controller 通过 {@code toAjax(rows)} 返回操作结果</li>
     * </ul>
     * </p>
     * 
     * @param supplierIds 需要逻辑删除的供应商主键数组（必须非 {@code null} 且长度 &gt; 0）
     * @return 数据库实际受影响的行数
     * @throws org.springframework.dao.DataAccessException 当入参为 {@code null}/空数组导致 SQL 语法错误或数据库访问失败时抛出
     */
    public int deleteEduSupplierBySupplierIds(Long[] supplierIds);
}
