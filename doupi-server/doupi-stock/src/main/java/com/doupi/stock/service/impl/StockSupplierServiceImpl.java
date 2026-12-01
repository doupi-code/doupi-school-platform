package com.doupi.stock.service.impl;

import java.util.List;
import com.doupi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.stock.mapper.StockSupplierMapper;
import com.doupi.stock.domain.StockSupplier;
import com.doupi.stock.service.IStockSupplierService;

/**
 * 供应商Service业务层处理
 * <p>
 * 所属模块：doupi-stock（校园物资与教务库存模块）<br>
 * 所属分层：ServiceImpl（业务逻辑实现层）
 * </p>
 * <p>
 * 核心职责与业务定位：实现供应商主数据（{@code edu_supplier}）的详情查询、条件列表检索、新增、修改、
 * 供应商名称唯一性校验及逻辑删除等核心业务规则，服务于校园物资采购入库前的供应商档案维护与选择场景。
 * </p>
 * <p>
 * 核心依赖组件：{@link StockSupplierMapper}（供应商持久层接口，绑定 {@code StockSupplierMapper.xml}）、
 * {@link StockSupplier}（供应商领域实体）、{@link IStockSupplierService}（服务接口）、
 * {@link DateUtils}（系统时间工具）、{@code com.doupi.common.exception.ServiceException}（业务异常）。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：{@code com.doupi.web.controller.stock.StockSupplierController}（路由前缀 {@code /stock/supplier}、{@code /edu/supplier}），
 *       包含列表查询（{@code GET .../list}）、导出（{@code POST .../export}）、详情查询（{@code GET .../{supplierId}}）、
 *       新增（{@code POST}）、修改（{@code PUT}）与批量删除（{@code DELETE .../{supplierIds}}）；
 *       单条删除方法 {@link #deleteEduSupplierBySupplierId(Long)} 为接口契约实现，当前 Controller 统一走批量删除入口。</li>
 *   <li>下游依赖：{@link StockSupplierMapper}（映射 {@code StockSupplierMapper.xml}），直接操作 MySQL 数据表 {@code edu_supplier}。</li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class StockSupplierServiceImpl implements IStockSupplierService 
{
    /** 供应商数据访问 Mapper，负责与 MySQL 表 edu_supplier 交互 */
    @Autowired
    private StockSupplierMapper stockSupplierMapper;

    /**
     * 查询供应商
     * <p>
     * 核心逻辑：根据供应商主键 ID 直接透传调用 Mapper 查询单条供应商完整记录（注意对应 XML 未附加 {@code del_flag = '0'} 过滤条件）。
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}（只读单条查询）。<br>
     * 权限校验：无注解（由上游 {@code StockSupplierController#getInfo} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界与异常处理：当 {@code supplierId} 为 {@code null} 或对应记录不存在时返回 {@code null}，不抛出业务异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /stock/supplier/{supplierId}}（或 {@code GET /edu/supplier/{supplierId}}） → {@code StockSupplierController#getInfo} → 本方法</li>
     *   <li>内部依赖：无额外工具或内部子方法调用</li>
     *   <li>下游交互：{@link StockSupplierMapper#selectEduSupplierBySupplierId(Long)} → {@code StockSupplierMapper.xml#selectEduSupplierBySupplierId} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：将查询到的 {@link StockSupplier} 对象返回给 {@code StockSupplierController#getInfo}，经 {@code AjaxResult.success(...)} 序列化响应给前端详情页/编辑弹窗</li>
     * </ul>
     *
     * @param supplierId 供应商主键 ID，用于按主键精确检索
     * @return 匹配的供应商实体 {@link StockSupplier}；未命中时返回 {@code null}
     */
    @Override
    public StockSupplier selectEduSupplierBySupplierId(Long supplierId)
    {
        return stockSupplierMapper.selectEduSupplierBySupplierId(supplierId);
    }

    /**
     * 查询供应商列表
     * <p>
     * 核心逻辑：将前端或业务层传入的筛选条件实体透传给 Mapper，在 XML 中固定附加 {@code del_flag = '0'} 条件，
     * 并对 {@code supplierName} 进行模糊匹配（{@code LIKE}），对 {@code contact}、{@code phone} 进行精确匹配。
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}（只读列表查询）。<br>
     * 权限校验：无注解（由上游 {@code StockSupplierController#list/export} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界与异常处理：若上游在 Controller 调用了 {@code startPage()}，MyBatis 会被 PageHelper 拦截并返回分页列表；
     * 若无匹配数据则返回空集合 {@code List}（非 {@code null}）。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /stock/supplier/list}（{@code /edu/supplier/list}） → {@code StockSupplierController#list} → 本方法</li>
     *       <li>{@code POST /stock/supplier/export}（{@code /edu/supplier/export}） → {@code StockSupplierController#export} → 本方法</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：无额外工具或内部子方法调用</li>
     *   <li>下游交互：{@link StockSupplierMapper#selectEduSupplierList(StockSupplier)} → {@code StockSupplierMapper.xml#selectEduSupplierList} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回供应商集合给 {@code StockSupplierController}，分别用于 {@code getDataTable(list)} 分页表格展示或 {@code ExcelUtil} 导出 Excel 文件</li>
     * </ul>
     *
     * @param stockSupplier 供应商查询条件实体（支持 {@code supplierName} 模糊查、{@code contact}/{@code phone} 精确查；传空对象则查询全部未删除供应商）
     * @return 符合条件的未删除供应商集合 {@code List<StockSupplier>}
     */
    @Override
    public List<StockSupplier> selectEduSupplierList(StockSupplier stockSupplier)
    {
        return stockSupplierMapper.selectEduSupplierList(stockSupplier);
    }

    /**
     * 新增供应商
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link #checkSupplierNameUnique(StockSupplier)} 校验供应商名称在有效记录中是否存在冲突。</li>
     *   <li>强制初始化逻辑删除标志 {@code delFlag = "0"}（正常状态）与创建时间 {@code createTime}。</li>
     *   <li>调用 Mapper 执行动态 INSERT 插入表 {@code edu_supplier}，并由数据库自增回填主键 {@code supplierId}。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}（依赖单条 INSERT 语句自身原子性；前置查重与插入之间无行锁保护）。<br>
     * 权限校验：无注解（由上游 {@code StockSupplierController#add} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解；依赖 {@code checkSupplierNameUnique} 做名称唯一性防重。
     * </p>
     * <p>
     * 边界与异常处理：若名称查重不通过，抛出 {@code ServiceException} 阻断落库；若入参 {@code stockSupplier} 为 {@code null} 将触发 {@code NullPointerException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /stock/supplier}（{@code /edu/supplier}） → {@code StockSupplierController#add} → 本方法</li>
     *   <li>内部依赖：{@link #checkSupplierNameUnique(StockSupplier)}、{@link DateUtils#getNowDate()}</li>
     *   <li>下游交互：{@link StockSupplierMapper#selectEduSupplierList(StockSupplier)}（查重） + {@link StockSupplierMapper#insertEduSupplier(StockSupplier)} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回受影响行数（通常为 {@code 1}）给 {@code StockSupplierController#add}，经 {@code toAjax(...)} 转换为 {@code AjaxResult} 响应给前端</li>
     * </ul>
     *
     * @param stockSupplier 待新增的供应商实体（需包含供应商名称 {@code supplierName}、联系人 {@code contact}、联系电话 {@code phone} 等）
     * @return 数据库插入受影响行数（成功时为 {@code 1}）
     * @throws com.doupi.common.exception.ServiceException 当供应商名称已存在（或模糊命中已有有效供应商名称）时抛出
     */
    @Override
    public int insertEduSupplier(StockSupplier stockSupplier)
    {
        checkSupplierNameUnique(stockSupplier);
        // 新增供应商默认置为未删除有效状态（0-正常，2-删除），防止前端未传或误传删除标志
        stockSupplier.setDelFlag("0");
        stockSupplier.setCreateTime(DateUtils.getNowDate());
        return stockSupplierMapper.insertEduSupplier(stockSupplier);
    }

    /**
     * 修改供应商
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link #checkSupplierNameUnique(StockSupplier)} 校验修改后的供应商名称是否与其他未删除供应商冲突（按 {@code supplierId} 排除自身）。</li>
     *   <li>刷新更新时间 {@code updateTime} 为当前系统时间。</li>
     *   <li>调用 Mapper 按主键 {@code supplierId} 更新非空字段。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}（依赖单条 UPDATE 语句自身原子性）。<br>
     * 权限校验：无注解（由上游 {@code StockSupplierController#edit} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界与异常处理：若名称与其他供应商冲突抛出 {@code ServiceException}；若 {@code supplierId} 不存在则更新行数为 {@code 0}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /stock/supplier}（{@code /edu/supplier}） → {@code StockSupplierController#edit} → 本方法</li>
     *   <li>内部依赖：{@link #checkSupplierNameUnique(StockSupplier)}、{@link DateUtils#getNowDate()}</li>
     *   <li>下游交互：{@link StockSupplierMapper#selectEduSupplierList(StockSupplier)}（查重） + {@link StockSupplierMapper#updateEduSupplier(StockSupplier)} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回受影响行数给 {@code StockSupplierController#edit}，经 {@code toAjax(...)} 转换为 {@code AjaxResult} 返回前端</li>
     * </ul>
     *
     * @param stockSupplier 待修改的供应商实体（必须携带主键 {@code supplierId} 及需要变更的字段）
     * @return 数据库更新受影响行数（命中记录时为 {@code 1}，未命中为 {@code 0}）
     * @throws com.doupi.common.exception.ServiceException 当修改后的供应商名称与其他有效供应商存在冲突时抛出
     */
    @Override
    public int updateEduSupplier(StockSupplier stockSupplier)
    {
        checkSupplierNameUnique(stockSupplier);
        stockSupplier.setUpdateTime(DateUtils.getNowDate());
        return stockSupplierMapper.updateEduSupplier(stockSupplier);
    }

    /**
     * 校验供应商名称唯一性（内部辅助方法）
     * <p>
     * 核心逻辑：构造仅包含 {@code supplierName} 的查询条件对象，复用 {@code selectEduSupplierList} 查询未删除（{@code del_flag='0'}）的供应商列表；
     * 遍历结果集，若当前为新增场景（{@code supplierId == null}）或命中记录的 {@code supplierId} 与待保存记录不一致，则判定名称冲突并抛出业务异常。
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}，随调用方执行。<br>
     * 权限校验：私有方法，无注解。<br>
     * 参数校验：无注解。
     * </p>
     * <p>
     * 边界与注意事项：
     * <ul>
     *   <li>底层 {@code StockSupplierMapper.xml#selectEduSupplierList} 对 {@code supplier_name} 采用 {@code LIKE concat('%', #{supplierName}, '%')} 模糊查询，
     *       因此若库中存在包含当前输入名称的供应商（例如已有“晨光文具”，新增“晨光”），也会进入循环并触发重名异常；</li>
     *   <li>若 {@code stockSupplier.getSupplierName()} 为 {@code null} 或空字符串，XML 不会拼接名称条件，将返回全量未删除记录并在非同 ID 时抛出异常。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #insertEduSupplier(StockSupplier)}、{@link #updateEduSupplier(StockSupplier)}</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：{@link StockSupplierMapper#selectEduSupplierList(StockSupplier)} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：无返回值；校验通过则正常返回继续执行后续写库，校验失败直接抛出 {@code ServiceException} 中断流程</li>
     * </ul>
     *
     * @param stockSupplier 待新增或修改的供应商实体，通过其 {@code supplierName} 与 {@code supplierId} 进行比对
     * @throws com.doupi.common.exception.ServiceException 当存在名称重复（含模糊命中）的非自身有效供应商记录时抛出
     */
    private void checkSupplierNameUnique(StockSupplier stockSupplier)
    {
        // 仅携带 supplierName 构造独立查询条件，避免传入联系人/电话等其他字段缩小查重范围
        StockSupplier query = new StockSupplier();
        query.setSupplierName(stockSupplier.getSupplierName());
        List<StockSupplier> list = stockSupplierMapper.selectEduSupplierList(query);
        for (StockSupplier item : list)
        {
            // 新增时 supplierId 为空，任意命中即冲突；修改时需排除自身主键记录
            if (stockSupplier.getSupplierId() == null || !item.getSupplierId().equals(stockSupplier.getSupplierId()))
            {
                throw new com.doupi.common.exception.ServiceException("供应商名称【" + stockSupplier.getSupplierName() + "】已存在！");
            }
        }
    }

    /**
     * 批量删除供应商
     * <p>
     * 核心逻辑：透传主键数组给 Mapper 执行逻辑批量删除（将对应记录的 {@code del_flag} 更新为 {@code '2'}，不物理清除数据以保留历史入库单关联引用）。
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}（由单条批量 {@code UPDATE ... WHERE supplier_id IN (...)} 保证原子性）。<br>
     * 权限校验：无注解（由上游 {@code StockSupplierController#remove} 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界与异常处理：若传入空数组或 {@code null}，MyBatis {@code <foreach>} 拼接空 {@code IN ()} 子句将引发 SQL 语法异常，调用前需确保数组非空。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /stock/supplier/{supplierIds}}（{@code /edu/supplier/{supplierIds}}） → {@code StockSupplierController#remove} → 本方法</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：{@link StockSupplierMapper#deleteEduSupplierBySupplierIds(Long[])} → {@code StockSupplierMapper.xml#deleteEduSupplierBySupplierIds} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回被更新为逻辑删除状态的记录行数给 {@code StockSupplierController#remove}，经 {@code toAjax(...)} 返回前端</li>
     * </ul>
     *
     * @param supplierIds 需要删除的供应商主键 ID 数组（不可为空数组）
     * @return 数据库逻辑删除受影响行数
     */
    @Override
    public int deleteEduSupplierBySupplierIds(Long[] supplierIds)
    {
        return stockSupplierMapper.deleteEduSupplierBySupplierIds(supplierIds);
    }

    /**
     * 删除供应商信息
     * <p>
     * 核心逻辑：按单个主键 ID 调用 Mapper 执行逻辑删除（更新 {@code del_flag = '2'}）。
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}（单条 UPDATE 原子执行）。<br>
     * 权限校验：无注解。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界与异常处理：当 {@code supplierId} 不存在或为 {@code null} 时返回受影响行数 {@code 0}，不抛出业务异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：实现 {@link IStockSupplierService#deleteEduSupplierBySupplierId(Long)} 接口契约，供业务层或后续扩展单条删除场景调用（当前 {@code StockSupplierController#remove} 统一调用 {@link #deleteEduSupplierBySupplierIds(Long[])}）</li>
     *   <li>内部依赖：无</li>
     *   <li>下游交互：{@link StockSupplierMapper#deleteEduSupplierBySupplierId(Long)} → {@code StockSupplierMapper.xml#deleteEduSupplierBySupplierId} → 表 {@code edu_supplier}</li>
     *   <li>返回流向：返回受影响行数（{@code 0} 或 {@code 1}）给调用方</li>
     * </ul>
     *
     * @param supplierId 需要删除的供应商主键 ID
     * @return 数据库逻辑删除受影响行数（命中为 {@code 1}，未命中为 {@code 0}）
     */
    @Override
    public int deleteEduSupplierBySupplierId(Long supplierId)
    {
        return stockSupplierMapper.deleteEduSupplierBySupplierId(supplierId);
    }
}
