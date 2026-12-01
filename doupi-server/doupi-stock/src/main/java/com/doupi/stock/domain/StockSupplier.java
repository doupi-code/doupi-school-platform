package com.doupi.stock.domain;

import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 供应商实体类（对应数据库表 {@code edu_supplier}）。
 *
 * <p><b>所属分层：</b>Entity/Domain/DTO/VO（仓储模块 {@code doupi-stock} 基础档案领域实体，兼作供应商查询条件入参、详情响应视图与 Excel 导出模型）。</p>
 *
 * <p><b>核心职责与业务定位：</b></p>
 * <ul>
 *     <li>维护校园仓储物资采购入库（{@code edu_stock_in}）所关联的供应商主数据，记录供应商名称、联系人及联系电话；</li>
 *     <li>在新增与修改供应商时配合 {@code StockSupplierServiceImpl.checkSupplierNameUnique} 执行名称唯一性校验，防止重复建档；</li>
 *     <li>支持逻辑删除（{@code delFlag = "2"}），保障历史入库单联表查询 {@code edu_supplier} 时关联数据不断链。</li>
 * </ul>
 *
 * <p><b>依赖核心组件与第三方库：</b></p>
 * <ul>
 *     <li>{@link BaseEntity}：继承平台通用基类，复用 {@code createBy}、{@code createTime}、{@code updateBy}、{@code updateTime} 等审计字段；</li>
 *     <li>{@link Excel}：自定义 Excel 导出注解，用于 {@code StockSupplierController.export} 一键导出供应商名录；</li>
 *     <li>{@link ToStringBuilder} / {@link ToStringStyle}（Apache Commons Lang3）：提供多行格式化对象字符串输出。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方：</b>
 *         <ul>
 *             <li>{@code com.doupi.web.controller.stock.StockSupplierController}（{@code /stock/supplier}、{@code /edu/supplier} 接口参数绑定、分页列表、详情返回与 Excel 导出）；</li>
 *             <li>{@code com.doupi.stock.service.IStockSupplierService} 及其实现类 {@code StockSupplierServiceImpl}（供应商增删改查及 {@code checkSupplierNameUnique} 唯一性校验）。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与数据交互：</b>
 *         <ul>
 *             <li>内部实体依赖：{@link BaseEntity}；</li>
 *             <li>持久层映射：{@code com.doupi.stock.mapper.StockSupplierMapper}（{@code StockSupplierMapper.xml}）操作数据库表 {@code edu_supplier}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
public class StockSupplier extends BaseEntity
{
    // 显式固定序列化版本号，防止实体后续新增扩展字段时导致序列化兼容异常
    private static final long serialVersionUID = 1L;

    /**
     * 供应商主键 ID（自增主键）。
     * <p>对应数据库字段：{@code edu_supplier.supplier_id}</p>
     * <p>业务约束：修改时用于 {@code checkSupplierNameUnique} 排除自身主键冲突；新增由数据库自增回填。</p>
     */
    private Long supplierId;

    /**
     * 供应商名称。
     * <p>对应数据库字段：{@code edu_supplier.supplier_name}</p>
     * <p>业务约束：新增和修改时均须在未删除供应商中保持唯一，否则由 {@code StockSupplierServiceImpl} 抛出 {@code ServiceException}；列表查询支持模糊匹配。</p>
     */
    @Excel(name = "供应商名称")
    private String supplierName;

    /**
     * 供应商联系人姓名。
     * <p>对应数据库字段：{@code edu_supplier.contact}</p>
     * <p>查询行为：列表检索时在 {@code StockSupplierMapper.xml} 中按精确等值（{@code =}）过滤。</p>
     */
    @Excel(name = "联系人")
    private String contact;

    /**
     * 供应商联系电话。
     * <p>对应数据库字段：{@code edu_supplier.phone}</p>
     * <p>查询行为：列表检索时在 {@code StockSupplierMapper.xml} 中按精确等值（{@code =}）过滤。</p>
     */
    @Excel(name = "联系电话")
    private String phone;

    /**
     * 逻辑删除标志。
     * <p>对应数据库字段：{@code edu_supplier.del_flag}</p>
     * <p>字典/枚举值说明：{@code "0"} 代表正常存在（新增默认写入 {@code "0"}，列表查询默认过滤 {@code del_flag = '0'}）；{@code "2"} 代表已删除（执行逻辑删除后更新为 {@code "2"}）。</p>
     */
    private String delFlag;

    /**
     * 设置供应商主键 ID。
     *
     * <p><b>业务逻辑：</b>写入供应商主键；新增插库时由 MyBatis {@code useGeneratedKeys="true"} 自动回填。</p>
     * <p><b>入参说明：</b>{@code supplierId} - 供应商主键 ID，修改场景必传。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierMapper.xml}（主键回填、查询映射）、{@code StockSupplierController.edit}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_supplier.supplier_id}。</li>
     *     <li>返回流向：供 {@link #getSupplierId()} 读取。</li>
     * </ul>
     *
     * @param supplierId 供应商主键 ID
     */
    public void setSupplierId(Long supplierId) 
    {
        this.supplierId = supplierId;
    }

    /**
     * 获取供应商主键 ID。
     *
     * <p><b>业务逻辑：</b>返回供应商主键，用于更新定位与名称唯一性查重时的排除自身校验。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>新增未落库前返回 {@code null}；{@code StockSupplierServiceImpl.checkSupplierNameUnique} 通过判空区分新增与修改场景，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierServiceImpl.checkSupplierNameUnique}、{@code StockSupplierMapper.xml}（{@code WHERE supplier_id = #{supplierId}}）、{@code StockSupplierController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_supplier.supplier_id}。</li>
     *     <li>返回流向：用于查重排除判断、数据库更新定位及前端详情展示。</li>
     * </ul>
     *
     * @return 供应商主键 ID，新增落库前可为 {@code null}
     */
    public Long getSupplierId() 
    {
        return supplierId;
    }

    /**
     * 设置供应商名称。
     *
     * <p><b>业务逻辑：</b>写入供应商名称，同时用于构建名称唯一性校验查询对象。</p>
     * <p><b>入参说明：</b>{@code supplierName} - 供应商名称，新增/修改时需非空且在有效供应商内唯一，查询时支持模糊匹配。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController.add/edit/list}、{@code StockSupplierServiceImpl.checkSupplierNameUnique}、{@code StockSupplierMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_supplier.supplier_name}。</li>
     *     <li>返回流向：供 {@link #getSupplierName()} 读取。</li>
     * </ul>
     *
     * @param supplierName 供应商名称
     */
    public void setSupplierName(String supplierName) 
    {
        this.supplierName = supplierName;
    }

    /**
     * 获取供应商名称。
     *
     * <p><b>业务逻辑：</b>返回供应商名称，供列表模糊检索、名称唯一性校验及 Excel 导出使用。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未赋值时返回 {@code null}；在 {@code StockSupplierMapper.xml} 中仅当非空字符串才拼接 {@code LIKE} 或更新列，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierServiceImpl.checkSupplierNameUnique}、{@code StockSupplierMapper.xml}、{@code StockSupplierController}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_supplier.supplier_name}。</li>
     *     <li>返回流向：流向重复校验异常提示、前端下拉选项及导出表格。</li>
     * </ul>
     *
     * @return 供应商名称，未设置时为 {@code null}
     */
    public String getSupplierName() 
    {
        return supplierName;
    }

    /**
     * 设置供应商联系人。
     *
     * <p><b>业务逻辑：</b>写入供应商业务对接联系人姓名。</p>
     * <p><b>入参说明：</b>{@code contact} - 联系人姓名，允许为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController.add/edit/list}、{@code StockSupplierMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_supplier.contact}。</li>
     *     <li>返回流向：供 {@link #getContact()} 读取。</li>
     * </ul>
     *
     * @param contact 联系人姓名
     */
    public void setContact(String contact) 
    {
        this.contact = contact;
    }

    /**
     * 获取供应商联系人。
     *
     * <p><b>业务逻辑：</b>返回供应商联系人姓名，兼作列表精确检索条件。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未填写时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController.list/export/getInfo}、{@code StockSupplierMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_supplier.contact}。</li>
     *     <li>返回流向：输出至前端展示与 Excel 导出文件。</li>
     * </ul>
     *
     * @return 联系人姓名，可为 {@code null}
     */
    public String getContact() 
    {
        return contact;
    }

    /**
     * 设置联系电话。
     *
     * <p><b>业务逻辑：</b>写入供应商联系手机号或固定电话。</p>
     * <p><b>入参说明：</b>{@code phone} - 联系电话字符串，允许为 {@code null}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController.add/edit/list}、{@code StockSupplierMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_supplier.phone}。</li>
     *     <li>返回流向：供 {@link #getPhone()} 读取。</li>
     * </ul>
     *
     * @param phone 联系电话
     */
    public void setPhone(String phone) 
    {
        this.phone = phone;
    }

    /**
     * 获取联系电话。
     *
     * <p><b>业务逻辑：</b>返回供应商联系电话，兼作列表精确检索条件。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未填写时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierController.list/export/getInfo}、{@code StockSupplierMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_supplier.phone}。</li>
     *     <li>返回流向：输出至前端展示与 Excel 导出文件。</li>
     * </ul>
     *
     * @return 联系电话，可为 {@code null}
     */
    public String getPhone() 
    {
        return phone;
    }

    /**
     * 设置逻辑删除标志。
     *
     * <p><b>业务逻辑：</b>写入供应商逻辑删除状态（{@code "0"}-正常，{@code "2"}-已删除）。</p>
     * <p><b>入参说明：</b>{@code delFlag} - 删除标志编码，新增时由 {@code StockSupplierServiceImpl.insertEduSupplier} 强制设为 {@code "0"}。</p>
     * <p><b>返回值与异常：</b>无返回值，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierServiceImpl.insertEduSupplier}、{@code StockSupplierMapper.xml}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：持久化至 {@code edu_supplier.del_flag}。</li>
     *     <li>返回流向：供 {@link #getDelFlag()} 读取。</li>
     * </ul>
     *
     * @param delFlag 逻辑删除标志（{@code "0"}-正常，{@code "2"}-已删除）
     */
    public void setDelFlag(String delFlag) 
    {
        this.delFlag = delFlag;
    }

    /**
     * 获取逻辑删除标志。
     *
     * <p><b>业务逻辑：</b>返回供应商逻辑删除标志。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>异常与边界：</b>未赋值时返回 {@code null}，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：{@code StockSupplierMapper.xml}（插入/更新语句读取）、{@link #toString()}。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code edu_supplier.del_flag}。</li>
     *     <li>返回流向：用于持久化写入及日志格式化输出。</li>
     * </ul>
     *
     * @return 逻辑删除标志，可为 {@code null}
     */
    public String getDelFlag() 
    {
        return delFlag;
    }

    /**
     * 生成供应商实体多行格式化字符串表示（用于日志与调试）。
     *
     * <p><b>业务逻辑：</b>基于 {@link ToStringBuilder} 与 {@link ToStringStyle#MULTI_LINE_STYLE}，拼接 {@code edu_supplier} 业务字段及继承自 {@link BaseEntity} 的审计字段。</p>
     * <p><b>入参说明：</b>无。</p>
     * <p><b>返回值与异常：</b>返回包含全部表字段的多行字符串；空值字段由 {@link ToStringBuilder} 安全格式化，不抛出异常。</p>
     * <p><b>事务与权限：</b>不涉及 {@code @Transactional}、{@code @PreAuthorize}、{@code @Validated}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li>上游调用方：日志框架、测试断言与调试视图隐式调用。</li>
     *     <li>内部依赖：调用本类全部属性 getter 与父类 {@link BaseEntity} 审计属性 getter，委托 {@link ToStringBuilder} 格式化。</li>
     *     <li>下游交互：纯内存字符串拼接，无数据库或外部接口调用。</li>
     *     <li>返回流向：输出至控制台或日志文件。</li>
     * </ul>
     *
     * @return 供应商对象多行格式化字符串
     */
    @Override
    public String toString() {
        // 按 edu_supplier 表字段与基类审计字段顺序输出多行调试信息，便于异常排查
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
            .append("supplierId", getSupplierId())
            .append("supplierName", getSupplierName())
            .append("contact", getContact())
            .append("phone", getPhone())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("delFlag", getDelFlag())
            .toString();
    }
}
