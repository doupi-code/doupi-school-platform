package com.doupi.stock.service;

import java.util.List;
import com.doupi.stock.domain.StockSupplier;

/**
 * 供应商 Service 接口
 * <p>
 * 所属分层：Service（业务逻辑接口层）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与物资管理模块）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *     <li>定义校园仓储采购供应商基础档案的增删改查业务契约，包括主键查询、条件列表查询、新增、修改以及单条/批量逻辑删除。</li>
 *     <li>在新增和修改环节通过名称查重保障供应商档案不重复建档，为入库单（{@code edu_stock_in}）关联采购来源提供可靠的基础主数据支持。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *     <li>领域实体：{@link StockSupplier}（对应数据库表 {@code edu_supplier}）。</li>
 *     <li>JDK 标准集合：{@link java.util.List}。</li>
 *     <li>实现层核心依赖（参见 {@code StockSupplierServiceImpl}）：{@code StockSupplierMapper}、{@code DateUtils}、{@code ServiceException}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>服务于管理后台「仓储基础档案 - 供应商管理」页面的分页列表展示、条件检索、Excel 导出与档案维护，以及采购入库开单时的供应商下拉选择。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockSupplierController}（路由前缀 {@code /stock/supplier}、{@code /edu/supplier}）：对外暴露列表、导出、详情、新增、修改与批量删除接口。</li>
 *         </ul>
 *     </li>
 *     <li>下游实现与依赖：
 *         <ul>
 *             <li>默认实现类：{@code com.doupi.stock.service.impl.StockSupplierServiceImpl}。</li>
 *             <li>持久层 Mapper：{@code com.doupi.stock.mapper.StockSupplierMapper}（{@code StockSupplierMapper.xml}）。</li>
 *             <li>底层数据库表：{@code edu_supplier}。</li>
 *         </ul>
 *     </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-09-25
 */
public interface IStockSupplierService 
{
    // ==================== 一、供应商查询接口 ====================

    /**
     * 查询供应商详情
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSupplierServiceImpl#selectEduSupplierBySupplierId}）：
     * <ol>
     *     <li>直接委托 {@code StockSupplierMapper.selectEduSupplierBySupplierId} 按主键精确查询供应商记录。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读主键查询。</li>
     *     <li>权限：Controller 接口 {@code GET /stock/supplier/{supplierId}}（及 {@code /edu/supplier/{supplierId}}）标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:query,edu:supplier:query')")}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>主键查询 SQL 未附加 {@code del_flag = '0'} 过滤，因此已逻辑删除的历史供应商仍可按 ID 查出；若 {@code supplierId} 不存在或为 {@code null} 则返回 {@code null}。</li>
     *     <li>不主动捕获异常，数据库异常由全局异常处理器兜底。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController#getInfo(Long)}（{@code GET /stock/supplier/{supplierId}}、{@code GET /edu/supplier/{supplierId}}）。</li>
     *     <li>内部依赖：无额外逻辑，直接透传持久层。</li>
     *     <li>下游交互：{@code StockSupplierMapper#selectEduSupplierBySupplierId} → 数据库表 {@code edu_supplier}。</li>
     *     <li>返回流向：经 {@code BaseController.success(...)} 包装为 {@code AjaxResult} 返回前端编辑弹窗回显。</li>
     * </ul>
     * 
     * @param supplierId 供应商主键 ID（对应 {@code edu_supplier.supplier_id}）
     * @return 供应商实体 {@link StockSupplier}；记录不存在时返回 {@code null}
     */
    public StockSupplier selectEduSupplierBySupplierId(Long supplierId);

    /**
     * 查询供应商列表
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSupplierServiceImpl#selectEduSupplierList}）：
     * <ol>
     *     <li>调用 {@code StockSupplierMapper.selectEduSupplierList} 查询未删除（{@code del_flag = '0'}）的供应商列表。</li>
     *     <li>SQL 层支持按 {@code supplierName} 模糊检索（{@code LIKE}），以及按 {@code contact}、{@code phone} 精确匹配过滤。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读查询。</li>
     *     <li>权限：Controller 列表接口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:list,edu:supplier:list')")}，导出接口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:export,edu:supplier:export')")}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>经由 {@code StockSupplierController#list} 调用时前置了 {@code startPage()}，受 PageHelper 分页插件拦截；经由 {@code export} 调用时返回全量匹配结果。</li>
     *     <li>当入参 {@code stockSupplier} 全部过滤属性为空时，返回全部有效的供应商记录；无匹配记录时返回空集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController#list(StockSupplier)}（{@code GET /stock/supplier/list}、{@code /edu/supplier/list}）与 {@code StockSupplierController#export(HttpServletResponse, StockSupplier)}（{@code POST /stock/supplier/export}、{@code /edu/supplier/export}）。</li>
     *     <li>内部依赖：无额外加工，直接委托 Mapper。</li>
     *     <li>下游交互：{@code StockSupplierMapper#selectEduSupplierList} → 数据库表 {@code edu_supplier}。</li>
     *     <li>返回流向：在 Controller 中封装为 {@code TableDataInfo} 分页响应，或交由 {@code ExcelUtil<StockSupplier>} 导出为 Excel 文件。</li>
     * </ul>
     * 
     * @param stockSupplier 供应商查询条件实体（支持 {@code supplierName} 模糊匹配及 {@code contact}/{@code phone} 精确匹配）
     * @return 供应商实体集合 {@code List<StockSupplier>}
     */
    public List<StockSupplier> selectEduSupplierList(StockSupplier stockSupplier);

    // ==================== 二、供应商新增、修改与删除接口 ====================

    /**
     * 新增供应商
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSupplierServiceImpl#insertEduSupplier}）：
     * <ol>
     *     <li>调用私有校验方法 {@code checkSupplierNameUnique}：按 {@code supplierName} 查询有效供应商列表，若存在同名（或因底层 SQL 为 {@code LIKE} 匹配而命中的其他记录）则拒绝新增。</li>
     *     <li>强制设置逻辑删除标志 {@code delFlag = "0"} 与创建时间 {@code DateUtils.getNowDate()}。</li>
     *     <li>调用 {@code StockSupplierMapper.insertEduSupplier} 写入数据库并回填自增主键 {@code supplierId}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现类未标注 {@code @Transactional}，为单表写入前附带唯一性查询。</li>
     *     <li>权限：Controller 新增入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:add,edu:supplier:add')")} 与 {@code @Log(BusinessType.INSERT)}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>抛出 {@code com.doupi.common.exception.ServiceException}：当名称校验发现已存在冲突供应商记录时抛出，阻止重复建档。</li>
     *     <li>并发与 SQL 边界：因 {@code checkSupplierNameUnique} 复用了 {@code selectEduSupplierList}（底层对 {@code supplier_name} 使用 {@code LIKE} 匹配），传入的名称若为已有供应商名称的子串也会被判定为冲突；并发同名新增时依赖应用层校验（无分布式锁）。</li>
     *     <li>若 {@code stockSupplier} 为 {@code null} 将在校验阶段抛出 {@code NullPointerException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController#add(StockSupplier)}（{@code POST /stock/supplier}、{@code POST /edu/supplier}）。</li>
     *     <li>内部依赖：实现类调用私有方法 {@code StockSupplierServiceImpl#checkSupplierNameUnique} 与 {@code DateUtils#getNowDate}。</li>
     *     <li>下游交互：{@code StockSupplierMapper#selectEduSupplierList}（查重）→ {@code StockSupplierMapper#insertEduSupplier} → 数据库表 {@code edu_supplier}。</li>
     *     <li>返回流向：返回插入影响行数，Controller 通过 {@code toAjax(rows)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockSupplier 待新增的供应商实体（需包含有效 {@code supplierName}，可选 {@code contact}、{@code phone} 等信息）
     * @return 数据库新增受影响行数（正常成功为 {@code 1}）
     */
    public int insertEduSupplier(StockSupplier stockSupplier);

    /**
     * 修改供应商
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSupplierServiceImpl#updateEduSupplier}）：
     * <ol>
     *     <li>调用私有方法 {@code checkSupplierNameUnique} 检查供应商名称是否与其他非本主键的有效供应商冲突（通过比对 {@code !item.getSupplierId().equals(stockSupplier.getSupplierId())} 排除自身）。</li>
     *     <li>自动刷新 {@code updateTime} 为当前系统时间 {@code DateUtils.getNowDate()}。</li>
     *     <li>调用 {@code StockSupplierMapper.updateEduSupplier} 按 {@code supplierId} 动态更新非空字段。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现类未标注 {@code @Transactional}。</li>
     *     <li>权限：Controller 修改入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:edit,edu:supplier:edit')")} 与 {@code @Log(BusinessType.UPDATE)}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>抛出 {@code com.doupi.common.exception.ServiceException}：当存在除当前 {@code supplierId} 以外的冲突供应商名称时抛出。</li>
     *     <li>若入参 {@code supplierId} 为 {@code null}，查重逻辑会视同新增场景而判定所有匹配记录冲突；若 {@code supplierId} 不存在且名称无冲突，更新返回 {@code 0}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController#edit(StockSupplier)}（{@code PUT /stock/supplier}、{@code PUT /edu/supplier}）。</li>
     *     <li>内部依赖：实现类调用私有方法 {@code StockSupplierServiceImpl#checkSupplierNameUnique} 与 {@code DateUtils#getNowDate}。</li>
     *     <li>下游交互：{@code StockSupplierMapper#selectEduSupplierList}（排除自身查重）→ {@code StockSupplierMapper#updateEduSupplier} → 数据库表 {@code edu_supplier}。</li>
     *     <li>返回流向：返回更新影响行数，Controller 经 {@code toAjax(rows)} 转换为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param stockSupplier 待修改的供应商实体（必须包含有效 {@code supplierId}）
     * @return 数据库更新受影响行数（存在对应主键时通常为 {@code 1}，未匹配时为 {@code 0}）
     */
    public int updateEduSupplier(StockSupplier stockSupplier);

    /**
     * 批量删除供应商（逻辑删除）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSupplierServiceImpl#deleteEduSupplierBySupplierIds}）：
     * <ol>
     *     <li>直接调用 {@code StockSupplierMapper.deleteEduSupplierBySupplierIds} 执行批量更新。</li>
     *     <li>SQL 层将给定主键集合对应的 {@code edu_supplier.del_flag} 批量置为 {@code '2'}，保留历史采购入库单关联外键引用不丢失。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现类未标注 {@code @Transactional}，由单条批量 {@code UPDATE ... WHERE supplier_id IN (...)} SQL 保证自身原子性。</li>
     *     <li>权限：Controller 删除入口标注 {@code @PreAuthorize("@ss.hasAnyPermi('stock:supplier:remove,edu:supplier:remove')")} 与 {@code @Log(BusinessType.DELETE)}。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>实现层未对 {@code supplierIds} 做空数组前置拦截；若传入 {@code null} 或空数组，MyBatis {@code <foreach>} 拼接出空 {@code IN ()} 子句会导致 SQL 语法异常。</li>
     *     <li>正常传入至少 1 个有效 ID 时返回实际被更新的记录行数。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController#remove(Long[])}（{@code DELETE /stock/supplier/{supplierIds}}、{@code DELETE /edu/supplier/{supplierIds}}）。</li>
     *     <li>内部依赖：无额外逻辑，直接透传 Mapper。</li>
     *     <li>下游交互：{@code StockSupplierMapper#deleteEduSupplierBySupplierIds} → 数据库表 {@code edu_supplier}（更新 {@code del_flag = '2'}）。</li>
     *     <li>返回流向：返回批量逻辑删除影响行数，Controller 经 {@code toAjax(rows)} 封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     * 
     * @param supplierIds 需要删除的供应商主键数组（至少包含 1 个有效 {@code supplierId}）
     * @return 数据库逻辑删除受影响行数
     */
    public int deleteEduSupplierBySupplierIds(Long[] supplierIds);

    /**
     * 删除单条供应商信息（逻辑删除）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSupplierServiceImpl#deleteEduSupplierBySupplierId}）：
     * <ol>
     *     <li>调用 {@code StockSupplierMapper.deleteEduSupplierBySupplierId} 按主键更新 {@code del_flag = '2'}，完成逻辑删除。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现类未标注 {@code @Transactional}，为单条 SQL 更新。</li>
     *     <li>权限：当前 Controller 层仅通过 {@code remove(Long[])} 暴露批量删除接口，本单条删除方法暂无直接绑定 Controller 入口，供服务层内部或后续扩展调用。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>若 {@code supplierId} 为 {@code null} 或库中无匹配记录，更新影响行数为 {@code 0}，不抛异常。</li>
     *     <li>逻辑删除不会物理移除数据，历史入库单联表查询 {@code edu_supplier} 仍可正常显示供应商名称。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前仓库代码仅由 {@code StockSupplierServiceImpl} 实现，暂无外部 Controller 或同级 Service 直接调用。</li>
     *     <li>内部依赖：无额外逻辑，直接委托 Mapper。</li>
     *     <li>下游交互：{@code StockSupplierMapper#deleteEduSupplierBySupplierId} → 数据库表 {@code edu_supplier}（更新 {@code del_flag = '2'}）。</li>
     *     <li>返回流向：返回逻辑删除影响行数（存在记录时为 {@code 1}，不存在时为 {@code 0}）给调用方。</li>
     * </ul>
     * 
     * @param supplierId 需要删除的供应商主键 ID
     * @return 数据库逻辑删除受影响行数
     */
    public int deleteEduSupplierBySupplierId(Long supplierId);
}
