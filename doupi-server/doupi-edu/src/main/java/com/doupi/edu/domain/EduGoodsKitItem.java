package com.doupi.edu.domain;

import com.doupi.common.core.domain.BaseEntity;

/**
 * 物资套装明细实体对象，对应数据库表 {@code edu_goods_kit_item}。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务物资管理模块）</p>
 * <p><b>所属分层：</b>Entity/Domain/DTO/VO（业务域实体层）</p>
 * <p><b>核心职责与功能定位：</b>
 * 承载物资套装模版（{@link EduGoodsKit}）下属的单项物资配置明细，描述某个标准套装包含哪些物资、
 * 默认配发数量、展示顺序及配发说明；同时在联表查询场景下承载来自物资主表（{@code edu_goods}）的名称、
 * 规格型号、计量单位、当前库存及物资分类等只读展示字段，供套装详情页展示与一键领用表单回填使用。
 * </p>
 * <p><b>依赖核心组件/库：</b>
 * 继承 {@link BaseEntity}（提供 {@link java.io.Serializable} 序列化支持及通用审计/参数扩展字段）；
 * 由 MyBatis {@code EduGoodsKitItemResult} ResultMap 完成数据库列与属性映射，
 * 并经由 Jackson 完成前后端 JSON 序列化与反序列化。
 * </p>
 * <p><b>业务定位与适用场景：</b>
 * 适用于教务物资套装模版维护（新增/编辑/查看套装明细）及物资发放工作台按套装快速加载默认配发清单并实时校验库存的场景。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@link EduGoodsKit}：通过 {@code itemList} 属性聚合持有当前套装的全部明细项，并在
 *           {@code EduGoodsKitController}（{@code GET /edu/kit/{kitId}}、{@code POST /edu/kit}、{@code PUT /edu/kit}）
 *           接口中随主对象整体收发。</li>
 *       <li>{@code EduGoodsKitServiceImpl}：
 *           {@code selectEduGoodsKitByKitId(Long)} 查询明细并装配至主对象；
 *           {@code insertEduGoodsKit(EduGoodsKit)} / {@code updateEduGoodsKit(EduGoodsKit)} 经内部方法
 *           {@code insertKitItems(EduGoodsKit)} 补全 {@code kitId} 与默认 {@code sortOrder} 后批量落库。</li>
 *       <li>{@code EduGoodsKitItemMapper}：定义按套装 ID 联表查询明细及批量新增明细的数据访问契约。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>父类 {@link BaseEntity}：复用通用实体基类能力（本类对 {@code remark} 字段进行了显式重定义与覆写）。</li>
 *       <li>数据表 {@code edu_goods_kit_item}（主表，读写）与 {@code edu_goods}（物资主表，{@code selectItemsByKitId} 联表只读）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public class EduGoodsKitItem extends BaseEntity
{
    /** 序列化版本唯一标识，保障分布式缓存或远程传输反序列化兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 套装明细主键 ID。
     * <p>对应数据库字段：{@code edu_goods_kit_item.item_id}（BIGINT，自增主键）</p>
     * <p>业务约束：新增批量插入时无需传入，由数据库自动生成；查询时用于明细行唯一标识及排序兜底。</p>
     */
    private Long itemId;

    /**
     * 所属物资套装主表 ID。
     * <p>对应数据库字段：{@code edu_goods_kit_item.kit_id}（BIGINT，逻辑外键关联 {@code edu_goods_kit.kit_id}）</p>
     * <p>业务约束：提交新增/修改套装时可由前端省略，服务端在 {@code EduGoodsKitServiceImpl.insertKitItems} 中统一回填为主表 {@code kitId}。</p>
     */
    private Long kitId;

    /**
     * 关联的物资主表 ID。
     * <p>对应数据库字段：{@code edu_goods_kit_item.goods_id}（BIGINT，逻辑外键关联 {@code edu_goods.goods_id}）</p>
     * <p>业务约束：必填，用于联表查询有效物资（{@code edu_goods.del_flag = '0'}）及后续领用发放时扣减对应物资库存。</p>
     */
    private Long goodsId;

    /**
     * 套装内该物资的默认配发数量。
     * <p>对应数据库字段：{@code edu_goods_kit_item.quantity}（INT）</p>
     * <p>业务约束：应为正整数；前端按套装一键领用时以此值作为初始领用件数，允许经办人在实际发放前微调。</p>
     */
    private Integer quantity;

    /**
     * 明细条目展示排序号。
     * <p>对应数据库字段：{@code edu_goods_kit_item.sort_order}（INT）</p>
     * <p>业务约束：数值越小展示越靠前（查询按 {@code sort_order ASC, item_id ASC} 排序）；
     * 若保存时传入 {@code null}，服务端按列表顺序从 {@code 1} 开始自动递增赋值。</p>
     */
    private Integer sortOrder;

    /**
     * 单项物资的配发说明/备注。
     * <p>对应数据库字段：{@code edu_goods_kit_item.remark}（VARCHAR）</p>
     * <p>说明：本字段显式重定义并配合覆写的 {@link #getRemark()} / {@link #setRemark(String)}，
     * 用于明确承载套装明细级别的配发说明语义（区别于父类 {@link BaseEntity} 通用备注）。</p>
     */
    // 显式声明同名字段以在本实体内独立承载明细表 remark 列映射，避免与基类通用 remark 语义混淆
    private String remark;

    /**
     * 物资名称（非 {@code edu_goods_kit_item} 表字段，关联查询只读扩展字段）。
     * <p>数据来源：{@code EduGoodsKitItemMapper.xml#selectItemsByKitId} 联表读取 {@code edu_goods.goods_name}。</p>
     * <p>业务用途：用于套装详情列表展示及领用表单回显物资名称，批量入库时不写入明细表。</p>
     */
    private String goodsName;

    /**
     * 物资规格型号（非 {@code edu_goods_kit_item} 表字段，关联查询只读扩展字段）。
     * <p>数据来源：{@code EduGoodsKitItemMapper.xml#selectItemsByKitId} 联表读取 {@code edu_goods.spec}。</p>
     * <p>业务用途：辅助区分同名不同规格的教材、文具或办公用品，批量入库时不写入明细表。</p>
     */
    private String spec;

    /**
     * 物资计量单位（非 {@code edu_goods_kit_item} 表字段，关联查询只读扩展字段）。
     * <p>数据来源：{@code EduGoodsKitItemMapper.xml#selectItemsByKitId} 联表读取 {@code edu_goods.unit}（如“本”“支”“盒”“套”）。</p>
     * <p>业务用途：配合 {@code quantity} 与 {@code stockNum} 进行前端单位展示。</p>
     */
    private String unit;

    /**
     * 物资当前可用库存数量（非 {@code edu_goods_kit_item} 表字段，关联查询只读扩展字段）。
     * <p>数据来源：{@code EduGoodsKitItemMapper.xml#selectItemsByKitId} 联表读取 {@code edu_goods.stock_num}。</p>
     * <p>业务用途：前端选择套装发起领用时用于实时提示库存是否充足（实际强校验仍以发放事务中的数据库库存为准）。</p>
     */
    private Long stockNum;

    /**
     * 物资品类编码（非 {@code edu_goods_kit_item} 表字段，关联查询只读扩展字段）。
     * <p>数据来源：{@code EduGoodsKitItemMapper.xml#selectItemsByKitId} 联表读取 {@code edu_goods.category}。</p>
     * <p>字典值说明：
     * {@code "1"} = 教师办公品；
     * {@code "2"} = 学生教材；
     * {@code "3"} = 文印耗材；
     * 其他值 = 其他物资。
     * </p>
     */
    private String category;

    /**
     * 获取套装明细主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>新增未落库前返回 {@code null}；不抛出受检或运行时异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 序列化器在 {@code GET /edu/kit/{kitId}} 响应中读取 {@code EduGoodsKit.itemList} 各元素主键。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.itemId}。</li>
     *   <li>下游交互：映射自数据库表 {@code edu_goods_kit_item.item_id}。</li>
     *   <li>返回流向：随 {@code AjaxResult} JSON 返回前端，用于套装明细行唯一键标识。</li>
     * </ul>
     *
     * @return 明细主键 ID（数据库自增 BIGINT），未持久化时可能为 {@code null}
     */
    public Long getItemId() {
        return itemId;
    }

    /**
     * 设置套装明细主键 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}（新增场景下由数据库自增生成）；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 结果映射时通过反射注入；
     *       Jackson 在 {@code POST /edu/kit}、{@code PUT /edu/kit} 反序列化请求体时按需注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.itemId}。</li>
     *   <li>下游交互：对应数据库列 {@code edu_goods_kit_item.item_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新当前对象状态供后续展示或业务读取。</li>
     * </ul>
     *
     * @param itemId 明细主键 ID，可为 {@code null}
     */
    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    /**
     * 获取所属物资套装主表 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>在服务端执行 {@code insertKitItems} 回填前可能为 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.batchInsertKitItems} 读取 {@code #{item.kitId}}；
     *       Jackson 在 {@code GET /edu/kit/{kitId}} 序列化明细列表时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.kitId}。</li>
     *   <li>下游交互：写入或读取自数据库表 {@code edu_goods_kit_item.kit_id}。</li>
     *   <li>返回流向：用于绑定明细与 {@code edu_goods_kit} 主记录的归属关系，并随详情接口返回前端。</li>
     * </ul>
     *
     * @return 所属套装主表 ID，未绑定时可能为 {@code null}
     */
    public Long getKitId() {
        return kitId;
    }

    /**
     * 设置所属物资套装主表 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解（写事务由上层 {@code EduGoodsKitServiceImpl} 控制）。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}，但在批量落库前须由业务层确保已赋有效主表 ID；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduGoodsKitController#add} / {@code #edit} → {@code EduGoodsKitServiceImpl#insertEduGoodsKit} /
     *       {@code #updateEduGoodsKit} → {@code insertKitItems} 显式调用 {@code item.setKitId(kitId)}；
     *       MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射时反射调用。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.kitId}。</li>
     *   <li>下游交互：最终通过 {@code EduGoodsKitItemMapper.batchInsertKitItems} 写入 {@code edu_goods_kit_item.kit_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），确保明细对象具备正确的外键归属。</li>
     * </ul>
     *
     * @param kitId 所属物资套装主表 ID（关联 {@code edu_goods_kit.kit_id}）
     */
    public void setKitId(Long kitId) {
        this.kitId = kitId;
    }

    /**
     * 获取关联的物资主表 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未设置时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.batchInsertKitItems} 读取 {@code #{item.goodsId}}；
     *       Jackson 在 {@code GET /edu/kit/{kitId}} 序列化明细项时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.goodsId}。</li>
     *   <li>下游交互：写入或读取自数据库表 {@code edu_goods_kit_item.goods_id}（并关联 {@code edu_goods.goods_id}）。</li>
     *   <li>返回流向：落库保存套装与物资的映射关系，或在前端一键套用套装时作为发放物资 ID 传回领用接口。</li>
     * </ul>
     *
     * @return 关联物资 ID（{@code edu_goods.goods_id}），未赋值时为 {@code null}
     */
    public Long getGoodsId() {
        return goodsId;
    }

    /**
     * 设置关联的物资主表 ID。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>业务上应为有效的未删除物资 ID，方法本身不做空值拦截、不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /edu/kit} / {@code PUT /edu/kit} 反序列化 {@code EduGoodsKit.itemList} 时注入；
     *       MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射查询结果时注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.goodsId}。</li>
     *   <li>下游交互：经 {@code EduGoodsKitServiceImpl.insertKitItems} → {@code EduGoodsKitItemMapper.batchInsertKitItems}
     *       写入 {@code edu_goods_kit_item.goods_id}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新对象关联物资标识。</li>
     * </ul>
     *
     * @param goodsId 关联物资 ID（对应 {@code edu_goods.goods_id}）
     */
    public void setGoodsId(Long goodsId) {
        this.goodsId = goodsId;
    }

    /**
     * 获取该物资在套装中的默认配发数量。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未赋值时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.batchInsertKitItems} 读取 {@code #{item.quantity}}；
     *       Jackson 在 {@code GET /edu/kit/{kitId}} 序列化明细项时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.quantity}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_goods_kit_item.quantity}。</li>
     *   <li>返回流向：落库存储或返回前端用于填充套装默认发放数量。</li>
     * </ul>
     *
     * @return 默认配发数量（正整数），未设置时为 {@code null}
     */
    public Integer getQuantity() {
        return quantity;
    }

    /**
     * 设置该物资在套装中的默认配发数量。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>业务约定应为大于 0 的整数，方法本身允许 {@code null} 且不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /edu/kit} / {@code PUT /edu/kit} 反序列化套装表单明细时注入；
     *       MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射时注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.quantity}。</li>
     *   <li>下游交互：经 {@code EduGoodsKitItemMapper.batchInsertKitItems} 写入 {@code edu_goods_kit_item.quantity}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新当前明细的默认配发数量。</li>
     * </ul>
     *
     * @param quantity 默认配发数量
     */
    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    /**
     * 获取套装明细展示排序号。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>若前端未显式指定则返回 {@code null}，由 {@code EduGoodsKitServiceImpl.insertKitItems}
     * 判断为空后自动赋顺序号；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduGoodsKitServiceImpl.insertKitItems} 显式判空调用；
     *       MyBatis 在 {@code EduGoodsKitItemMapper.batchInsertKitItems} 读取 {@code #{item.sortOrder}}；
     *       Jackson 在 {@code GET /edu/kit/{kitId}} 序列化时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.sortOrder}。</li>
     *   <li>下游交互：映射数据库表 {@code edu_goods_kit_item.sort_order}。</li>
     *   <li>返回流向：用于判断是否需要补齐默认排序号，以及决定详情查询的展示先后顺序。</li>
     * </ul>
     *
     * @return 明细排序号（升序），未设置时为 {@code null}
     */
    public Integer getSortOrder() {
        return sortOrder;
    }

    /**
     * 设置套装明细展示排序号。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}（保存前会由 Service 层自动补齐从 1 开始的递增序号）；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code EduGoodsKitServiceImpl.insertKitItems} 在 {@code sortOrder == null} 时调用补齐递增序号；
     *       Jackson 在新增/编辑反序列化时注入；MyBatis 在 {@code selectItemsByKitId} 映射时注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.sortOrder}。</li>
     *   <li>下游交互：经 {@code EduGoodsKitItemMapper.batchInsertKitItems} 写入 {@code edu_goods_kit_item.sort_order}。</li>
     *   <li>返回流向：无返回值（{@code void}），确定明细条目在套装中的落库与展示顺序。</li>
     * </ul>
     *
     * @param sortOrder 排序号（数值越小越靠前）
     */
    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    /**
     * 获取单项物资的配发说明（覆写 {@link BaseEntity#getRemark()}）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许返回 {@code null} 或空字符串；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.batchInsertKitItems} 读取 {@code #{item.remark}}；
     *       Jackson 在 {@code GET /edu/kit/{kitId}} 序列化明细项时读取。</li>
     *   <li>内部依赖：读取本类重定义的 {@code this.remark} 字段（而非父类隐藏字段）。</li>
     *   <li>下游交互：映射数据库表 {@code edu_goods_kit_item.remark}。</li>
     *   <li>返回流向：写入明细表或返回前端供教务人员查看配发注意事项。</li>
     * </ul>
     *
     * @return 配发说明文本，未填写时为 {@code null}
     */
    // 覆写基类方法确保 Jackson 与 MyBatis 统一读写本类声明的 remark 字段，避免字段遮蔽导致取值不一致
    @Override
    public String getRemark() {
        return remark;
    }

    /**
     * 设置单项物资的配发说明（覆写 {@link BaseEntity#setRemark(String)}）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null} 或空字符串；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code POST /edu/kit} / {@code PUT /edu/kit} 反序列化明细项时注入；
     *       MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 结果映射时注入。</li>
     *   <li>内部依赖：直接赋值本类重定义的 {@code this.remark} 字段。</li>
     *   <li>下游交互：经 {@code EduGoodsKitItemMapper.batchInsertKitItems} 写入 {@code edu_goods_kit_item.remark}。</li>
     *   <li>返回流向：无返回值（{@code void}），更新明细配发说明状态。</li>
     * </ul>
     *
     * @param remark 配发说明文本，可为 {@code null}
     */
    @Override
    public void setRemark(String remark) {
        this.remark = remark;
    }

    /**
     * 获取联表带出的物资名称（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>仅在联表查询后有值，直接构造对象时可能为 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code GET /edu/kit/{kitId}} 序列化套装明细列表时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.goodsName}。</li>
     *   <li>下游交互：只读映射自联表 {@code edu_goods.goods_name}，不参与 {@code edu_goods_kit_item} 写入。</li>
     *   <li>返回流向：输出至前端展示套装内各物品名称。</li>
     * </ul>
     *
     * @return 物资名称，未联表查询时可能为 {@code null}
     */
    public String getGoodsName() {
        return goodsName;
    }

    /**
     * 设置联表带出的物资名称（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 联表查询后反射注入；
     *       Jackson 在前端回传明细 JSON 时可能透传赋值（但入库 SQL 不会使用该字段）。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.goodsName}。</li>
     *   <li>下游交互：数据源自 {@code edu_goods.goods_name}。</li>
     *   <li>返回流向：无返回值（{@code void}），供响应序列化使用。</li>
     * </ul>
     *
     * @param goodsName 物资名称
     */
    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    /**
     * 获取联表带出的物资规格型号（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>物资未维护规格或未联表查询时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code GET /edu/kit/{kitId}} 序列化套装明细列表时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.spec}。</li>
     *   <li>下游交互：只读映射自联表 {@code edu_goods.spec}。</li>
     *   <li>返回流向：返回前端用于辅助核对物资规格型号。</li>
     * </ul>
     *
     * @return 物资规格型号，可为 {@code null}
     */
    public String getSpec() {
        return spec;
    }

    /**
     * 设置联表带出的物资规格型号（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射联表结果时反射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.spec}。</li>
     *   <li>下游交互：数据源自 {@code edu_goods.spec}，不写入明细表。</li>
     *   <li>返回流向：无返回值（{@code void}），供响应序列化使用。</li>
     * </ul>
     *
     * @param spec 物资规格型号
     */
    public void setSpec(String spec) {
        this.spec = spec;
    }

    /**
     * 获取联表带出的物资计量单位（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未联表查询或物资未设单位时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code GET /edu/kit/{kitId}} 序列化套装明细列表时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.unit}。</li>
     *   <li>下游交互：只读映射自联表 {@code edu_goods.unit}。</li>
     *   <li>返回流向：返回前端与配发数量、库存余量组合展示。</li>
     * </ul>
     *
     * @return 物资计量单位（如“本”“盒”“支”），可为 {@code null}
     */
    public String getUnit() {
        return unit;
    }

    /**
     * 设置联表带出的物资计量单位（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射联表结果时反射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.unit}。</li>
     *   <li>下游交互：数据源自 {@code edu_goods.unit}，不写入明细表。</li>
     *   <li>返回流向：无返回值（{@code void}），供响应序列化使用。</li>
     * </ul>
     *
     * @param unit 物资计量单位
     */
    public void setUnit(String unit) {
        this.unit = unit;
    }

    /**
     * 获取联表带出的物资当前可用库存（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未联表查询或库存列为空时返回 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code GET /edu/kit/{kitId}} 序列化套装明细列表时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.stockNum}。</li>
     *   <li>下游交互：只读映射自联表 {@code edu_goods.stock_num}。</li>
     *   <li>返回流向：传递至前端领用工作台，用于直观预警缺货物资并限制默认发料数量。</li>
     * </ul>
     *
     * @return 当前实时库存数量，可为 {@code null}
     */
    public Long getStockNum() {
        return stockNum;
    }

    /**
     * 设置联表带出的物资当前可用库存（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射联表结果时反射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.stockNum}。</li>
     *   <li>下游交互：数据源自 {@code edu_goods.stock_num}，不写入明细表。</li>
     *   <li>返回流向：无返回值（{@code void}），供响应序列化使用。</li>
     * </ul>
     *
     * @param stockNum 当前实时库存数量
     */
    public void setStockNum(Long stockNum) {
        this.stockNum = stockNum;
    }

    /**
     * 获取联表带出的物资品类编码（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性读取方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>未联表查询时返回 {@code null}；字典值见字段说明（{@code 1}教师办公品/{@code 2}学生教材/{@code 3}文印耗材）；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：Jackson 在 {@code GET /edu/kit/{kitId}} 序列化套装明细列表时读取。</li>
     *   <li>内部依赖：直接读取实例字段 {@code this.category}。</li>
     *   <li>下游交互：只读映射自联表 {@code edu_goods.category}。</li>
     *   <li>返回流向：传递至前端用于品类标签渲染或分组展示。</li>
     * </ul>
     *
     * @return 物资品类编码，可为 {@code null}
     */
    public String getCategory() {
        return category;
    }

    /**
     * 设置联表带出的物资品类编码（非表字段）。
     * <p><b>事务/权限/参数校验：</b>纯实体属性写入方法，无事务、权限及参数校验注解。</p>
     * <p><b>边界与异常：</b>允许传入 {@code null}；不抛出异常。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：MyBatis 在 {@code EduGoodsKitItemMapper.selectItemsByKitId} 映射联表结果时反射注入。</li>
     *   <li>内部依赖：直接赋值实例字段 {@code this.category}。</li>
     *   <li>下游交互：数据源自 {@code edu_goods.category}，不写入明细表。</li>
     *   <li>返回流向：无返回值（{@code void}），供响应序列化使用。</li>
     * </ul>
     *
     * @param category 物资品类编码（{@code 1}=教师办公品、{@code 2}=学生教材、{@code 3}=文印耗材）
     */
    public void setCategory(String category) {
        this.category = category;
    }
}
