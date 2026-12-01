package com.doupi.edu.domain;

import java.util.List;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 教务物资套装模版主实体对象（映射数据库主表 {@code edu_goods_kit}，并聚合关联子表 {@code edu_goods_kit_item} 明细及统计信息）
 * <p>
 * 所属模块：教务管理模块（{@code doupi-edu}）<br>
 * 所属分层：{@code Entity/Domain/DTO/VO}（领域聚合实体 / 主子表数据承载对象）
 * </p>
 * <p>
 * 核心职责与业务定位：
 * <ul>
 *     <li>定义面向教师办公、学生教材及班级通用物资的标准化“套装配发模版”，支持按适用对象、年级、选科组合分类配置；</li>
 *     <li>同时承载主表持久字段与非持久化扩展展示字段（明细清单 {@link #itemList}、物品总种类数 {@link #itemCount}、总件数 {@link #totalQuantity}）；</li>
 *     <li>支撑后台教务物资套装模版的分页列表查询、带明细的详情回显、主子表事务化新增/修改、逻辑删除及 Excel 导出。</li>
 * </ul>
 * </p>
 * <p>
 * 核心依赖组件与基类：
 * <ul>
 *     <li>继承 {@link BaseEntity}：复用通用审计字段（{@code createBy}/{@code create_by}、{@code createTime}/{@code create_time}、
 *         {@code updateBy}/{@code update_by}、{@code updateTime}/{@code update_time}、{@code remark}/{@code remark}）及扩展查询参数；</li>
 *     <li>组合 {@link EduGoodsKitItem}：通过 {@code List<EduGoodsKitItem>} 维护套装下各物资项的默认配发数量与顺序；</li>
 *     <li>注解 {@link Excel}：配合 {@code ExcelUtil} 实现套装模版主信息的 Excel 导出与枚举字典转换。</li>
 * </ul>
 * </p>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.web.controller.edu.EduGoodsKitController}（套装模版接口 {@code /edu/kit}：列表分页、详情、新增、修改、删除、导出）；</li>
 *             <li>{@code com.doupi.edu.service.IEduGoodsKitService} / {@code com.doupi.edu.service.impl.EduGoodsKitServiceImpl}（主子表联合查询、事务写入/重建明细及逻辑删除）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>{@code com.doupi.edu.mapper.EduGoodsKitMapper} 及 {@code EduGoodsKitMapper.xml}（操作 {@code edu_goods_kit} 表，并通过标量子查询统计 {@code edu_goods_kit_item} 的种类数与总件数）；</li>
 *             <li>{@code com.doupi.edu.domain.EduGoodsKitItem}（套装子表行项目实体，经由 {@code EduGoodsKitItemMapper} 读写 {@code edu_goods_kit_item} 表）；</li>
 *             <li>{@code com.doupi.common.core.domain.BaseEntity} 与 {@code com.doupi.common.annotation.Excel}。</li>
 *         </ul>
 *     </li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
public class EduGoodsKit extends BaseEntity
{
    // 显式固定序列化版本号，确保实体在缓存或跨服务反序列化时保持兼容
    private static final long serialVersionUID = 1L;

    /**
     * 套装模版主键 ID
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.kit_id}（BIGINT，自增主键）<br>
     * 业务说明：唯一标识一套教务物资模版；新增后通过 MyBatis {@code useGeneratedKeys} 回填，
     * 并随即作为外键写入子表 {@code edu_goods_kit_item.kit_id}。
     * </p>
     */
    private Long kitId;

    /**
     * 套装模版名称
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.kit_name}<br>
     * 业务说明：用于后台列表与配发领用选择界面展示的套装名称；列表查询支持模糊匹配。
     * </p>
     */
    @Excel(name = "套装名称")
    private String kitName;

    /**
     * 套装业务编码
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.kit_code}<br>
     * 业务说明：便于教务与仓库快速检索或条码标识的套装编码。
     * </p>
     */
    @Excel(name = "套装编码")
    private String kitCode;

    /**
     * 适用对象类型
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.target_type}<br>
     * 字典值说明：{@code "1"} = 教师教学办公用品，{@code "2"} = 学生教材，{@code "3"} = 班级通用；
     * 列表查询支持精确等值筛选。
     * </p>
     */
    // 导出 Excel 时通过 readConverterExp 将对象类型编码 1/2/3 转换为可读业务名称
    @Excel(name = "适用对象", readConverterExp = "1=教师教学办公用品,2=学生教材,3=班级通用")
    private String targetType;

    /**
     * 适用年级
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.grade}<br>
     * 常用取值：通用 / 高一 / 高二 / 高三 / 复读部；列表查询支持按年级精确筛选。
     * </p>
     */
    @Excel(name = "适用年级")
    private String grade;

    /**
     * 适用选科 / 学科方向
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.subject}<br>
     * 常用取值：通用 / 物理类 / 历史类 / 物化生 / 历政地；列表查询支持模糊筛选以兼容复合选科描述。
     * </p>
     */
    @Excel(name = "适用选科")
    private String subject;

    /**
     * 套装说明 / 适用场景描述
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.description}<br>
     * 业务说明：补充说明该套装的配发时机、使用对象或发放注意事项。
     * </p>
     */
    @Excel(name = "套装说明")
    private String description;

    /**
     * 套装启用状态
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.status}<br>
     * 字典值说明：{@code "0"} = 正常启用（新增时若为 {@code null}，由 {@code EduGoodsKitServiceImpl.insertEduGoodsKit} 默认设为 {@code "0"}），
     * {@code "1"} = 停用（不可再用于新建配发业务）。
     * </p>
     */
    // 导出 Excel 时将状态码 0/1 映射为中文“正常/停用”
    @Excel(name = "状态", readConverterExp = "0=正常,1=停用")
    private String status;

    /**
     * 展示排序号
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.sort_order}<br>
     * 业务说明：数值越小排序越靠前；列表查询按 {@code sort_order ASC, kit_id DESC} 排序。
     * </p>
     */
    private Integer sortOrder;

    /**
     * 逻辑删除标志
     * <p>
     * 对应数据库字段：{@code edu_goods_kit.del_flag}<br>
     * 字典值说明：{@code "0"} = 正常存在（新增时由 Service 强制置为 {@code "0"}，查询固定过滤 {@code del_flag = '0'}），
     * {@code "2"} = 已逻辑删除（由 {@code deleteEduGoodsKitByKitId} / {@code deleteEduGoodsKitByKitIds} 更新为 {@code '2'}）。
     * </p>
     */
    private String delFlag;

    /**
     * 套装明细物品列表（非主表物理字段）
     * <p>
     * 对应关联关系：子表 {@code edu_goods_kit_item}（1 对 N）<br>
     * 业务说明：详情接口查询时由 {@code EduGoodsKitServiceImpl.selectEduGoodsKitByKitId} 额外查子表并填充；
     * 新增与修改提交时随主表一同传入，并在事务内执行全量写入（修改采用先删旧明细再批量插新明细策略）。
     * </p>
     */
    private List<EduGoodsKitItem> itemList;

    /**
     * 套装包含物品总种类数（非主表物理字段，辅助展示）
     * <p>
     * 对应 SQL 计算列别名：{@code item_count}<br>
     * 业务说明：由 {@code EduGoodsKitMapper.xml} 通过标量子查询 {@code count(1)} 实时汇总子表 {@code edu_goods_kit_item} 条目数，不参与写库。
     * </p>
     */
    private Integer itemCount;

    /**
     * 套装包含物品总件数（非主表物理字段，辅助展示）
     * <p>
     * 对应 SQL 计算列别名：{@code total_quantity}<br>
     * 业务说明：由 {@code EduGoodsKitMapper.xml} 通过标量子查询 {@code coalesce(sum(ki.quantity), 0)} 实时累加子表默认配发数量，无明细时为 {@code 0}，不参与写库。
     * </p>
     */
    private Integer totalQuantity;

    /**
     * 获取套装模版主键 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未持久化入库前返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduGoodsKitServiceImpl.updateEduGoodsKit} / {@code insertKitItems}（关联写入或清理子表外键）、MyBatis SQL 参数绑定、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #kitId} 字段）。</li>
     *     <li>下游交互：映射主表 {@code edu_goods_kit.kit_id} 并关联子表 {@code edu_goods_kit_item.kit_id}。</li>
     *     <li>返回流向：传递给子表明细 {@code EduGoodsKitItem.setKitId}、主表更新条件及前端响应 JSON。</li>
     * </ul>
     * </p>
     *
     * @return 套装模版主键 ID；未赋值时为 {@code null}
     */
    public Long getKitId() {
        return kitId;
    }

    /**
     * 设置套装模版主键 ID
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（新增时由数据库自增生成），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化（{@code PUT /edu/kit}）、MyBatis {@code EduGoodsKitResult} 映射与 {@code insertEduGoodsKit} 主键回填。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #kitId} 字段）。</li>
     *     <li>下游交互：回填后的主键将立即用于 {@code insertKitItems} 绑定子表记录。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param kitId 套装模版主键 ID，可为 {@code null}
     */
    public void setKitId(Long kitId) {
        this.kitId = kitId;
    }

    /**
     * 获取套装模版名称
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduGoodsKitMapper.xml} 动态查询与写库参数读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #kitName} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.kit_name}。</li>
     *     <li>返回流向：输出至管理后台表格、详情页及导出 Excel 文件。</li>
     * </ul>
     * </p>
     *
     * @return 套装模版名称；未赋值时为 {@code null}
     */
    public String getKitName() {
        return kitName;
    }

    /**
     * 设置套装模版名称
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时不按名称过滤），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化（{@code /edu/kit} 接口）、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #kitName} 字段）。</li>
     *     <li>下游交互：用于 {@code edu_goods_kit.kit_name} 的写入或模糊检索。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param kitName 套装模版名称，可为 {@code null}
     */
    public void setKitName(String kitName) {
        this.kitName = kitName;
    }

    /**
     * 获取套装业务编码
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code insertEduGoodsKit} / {@code updateEduGoodsKit} 参数绑定、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #kitCode} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.kit_code}。</li>
     *     <li>返回流向：返回至管理后台及 Excel 导出文档。</li>
     * </ul>
     * </p>
     *
     * @return 套装业务编码；未赋值时为 {@code null}
     */
    public String getKitCode() {
        return kitCode;
    }

    /**
     * 设置套装业务编码
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化、MyBatis {@code EduGoodsKitResult} 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #kitCode} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_goods_kit.kit_code}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param kitCode 套装业务编码，可为 {@code null}
     */
    public void setKitCode(String kitCode) {
        this.kitCode = kitCode;
    }

    /**
     * 获取适用对象类型
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduGoodsKitMapper.xml} 动态过滤与写库、{@code ExcelUtil} 导出字典翻译、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #targetType} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.target_type}。</li>
     *     <li>返回流向：返回至前端列表/表单及 Excel 导出列。</li>
     * </ul>
     * </p>
     *
     * @return 适用对象编码（{@code "1"} 教师办公用品，{@code "2"} 学生教材，{@code "3"} 班级通用）；未赋值时为 {@code null}
     */
    public String getTargetType() {
        return targetType;
    }

    /**
     * 设置适用对象类型
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时不限制适用对象），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #targetType} 字段）。</li>
     *     <li>下游交互：写入或等值筛选 {@code edu_goods_kit.target_type}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param targetType 适用对象编码（{@code "1"} / {@code "2"} / {@code "3"}），可为 {@code null}
     */
    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    /**
     * 获取适用年级
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduGoodsKitMapper.xml} 条件筛选与持久化读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #grade} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.grade}。</li>
     *     <li>返回流向：返回至管理后台前端与 Excel 导出数据。</li>
     * </ul>
     * </p>
     *
     * @return 适用年级描述；未赋值时为 {@code null}
     */
    public String getGrade() {
        return grade;
    }

    /**
     * 设置适用年级
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时不过滤年级），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #grade} 字段）。</li>
     *     <li>下游交互：写入或等值过滤 {@code edu_goods_kit.grade}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param grade 适用年级（如“通用”“高一”“高二”“高三”“复读部”），可为 {@code null}
     */
    public void setGrade(String grade) {
        this.grade = grade;
    }

    /**
     * 获取适用选科 / 学科方向
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduGoodsKitMapper.xml} 动态查询与写库读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #subject} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.subject}。</li>
     *     <li>返回流向：输出至管理后台及导出 Excel 表格。</li>
     * </ul>
     * </p>
     *
     * @return 适用选科/方向；未赋值时为 {@code null}
     */
    public String getSubject() {
        return subject;
    }

    /**
     * 设置适用选科 / 学科方向
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空串（查询时不过滤选科），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定与 JSON 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #subject} 字段）。</li>
     *     <li>下游交互：写入或模糊查询 {@code edu_goods_kit.subject}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param subject 适用选科/方向（如“通用”“物理类”“物化生”等），可为 {@code null}
     */
    public void setSubject(String subject) {
        this.subject = subject;
    }

    /**
     * 获取套装说明 / 适用场景描述
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis 持久化参数读取、{@code ExcelUtil} 导出、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #description} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.description}。</li>
     *     <li>返回流向：输出至前端详情页、列表与导出表格。</li>
     * </ul>
     * </p>
     *
     * @return 套装说明文本；未赋值时为 {@code null}
     */
    public String getDescription() {
        return description;
    }

    /**
     * 设置套装说明 / 适用场景描述
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #description} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_goods_kit.description}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param description 套装说明文本，可为 {@code null}
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * 获取套装启用状态
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}（新增逻辑中会被 Service 兜底赋值为 {@code "0"}），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduGoodsKitServiceImpl.insertEduGoodsKit}（判空赋默认值）、MyBatis 条件过滤与写库、{@code ExcelUtil} 导出字典翻译、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #status} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.status}。</li>
     *     <li>返回流向：控制模版展示状态并输出至前端与 Excel。</li>
     * </ul>
     * </p>
     *
     * @return 状态码（{@code "0"} 正常，{@code "1"} 停用）；未赋值时为 {@code null}
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设置套装启用状态
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（查询时表示不限制状态），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduGoodsKitServiceImpl.insertEduGoodsKit}、Spring MVC 参数绑定与反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #status} 字段）。</li>
     *     <li>下游交互：写入或过滤 {@code edu_goods_kit.status}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param status 状态码（{@code "0"} 正常，{@code "1"} 停用），可为 {@code null}
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 获取展示排序号
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code insertEduGoodsKit} / {@code updateEduGoodsKit} 参数绑定、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #sortOrder} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.sort_order}。</li>
     *     <li>返回流向：返回至前端表单与列表响应。</li>
     * </ul>
     * </p>
     *
     * @return 排序号（越小越靠前）；未赋值时为 {@code null}
     */
    public Integer getSortOrder() {
        return sortOrder;
    }

    /**
     * 设置展示排序号
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}（入库时采用数据库默认值），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化、MyBatis 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #sortOrder} 字段）。</li>
     *     <li>下游交互：持久化至 {@code edu_goods_kit.sort_order}，影响列表升序排列顺序。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param sortOrder 排序号，可为 {@code null}
     */
    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    /**
     * 获取逻辑删除标志
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未设置时返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code insertEduGoodsKit} 参数绑定、Jackson 序列化。</li>
     *     <li>内部依赖：无（直接读取 {@link #delFlag} 字段）。</li>
     *     <li>下游交互：映射主表字段 {@code edu_goods_kit.del_flag}。</li>
     *     <li>返回流向：用于数据库持久化写入及状态序列化输出。</li>
     * </ul>
     * </p>
     *
     * @return 逻辑删除标志（{@code "0"} 正常，{@code "2"} 已删除）；未赋值时为 {@code null}
     */
    public String getDelFlag() {
        return delFlag;
    }

    /**
     * 设置逻辑删除标志
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}；新增时由 Service 强制置为 {@code "0"}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduGoodsKitServiceImpl.insertEduGoodsKit}、MyBatis {@code EduGoodsKitResult} 结果映射。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #delFlag} 字段）。</li>
     *     <li>下游交互：写入 {@code edu_goods_kit.del_flag}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param delFlag 逻辑删除标志（{@code "0"} 正常，{@code "2"} 已删除），可为 {@code null}
     */
    public void setDelFlag(String delFlag) {
        this.delFlag = delFlag;
    }

    /**
     * 获取套装明细物品列表
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：列表查询默认不加载明细，此时返回 {@code null}；详情查询若无明细通常为空列表，调用方在遍历前需判空，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduGoodsKitServiceImpl.insertKitItems}（事务内批量落库子表明细）、Jackson 序列化（{@code GET /edu/kit/{kitId}} 详情响应）。</li>
     *     <li>内部依赖：无（直接读取 {@link #itemList} 字段）。</li>
     *     <li>下游交互：元素列表经由 {@code EduGoodsKitItemMapper.batchInsertKitItems} 写入子表 {@code edu_goods_kit_item}。</li>
     *     <li>返回流向：传递给子表批量写入逻辑或返回至前端套装配置详情页。</li>
     * </ul>
     * </p>
     *
     * @return 套装明细物品列表 {@code List<EduGoodsKitItem>}；未加载或未赋值时为 {@code null}
     */
    public List<EduGoodsKitItem> getItemList() {
        return itemList;
    }

    /**
     * 设置套装明细物品列表
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null} 或空集合（修改套装时若传入空集合，Service 会清空原有明细且不再插入新明细），不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code EduGoodsKitServiceImpl.selectEduGoodsKitByKitId}（查询子表后挂载）、Spring MVC JSON 反序列化（{@code POST/PUT /edu/kit}）。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #itemList} 字段）。</li>
     *     <li>下游交互：供事务写入方法将明细持久化至 {@code edu_goods_kit_item}。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param itemList 套装明细物品列表，可为 {@code null} 或空集合
     */
    public void setItemList(List<EduGoodsKitItem> itemList) {
        this.itemList = itemList;
    }

    /**
     * 获取套装包含物品总种类数（辅助展示字段）
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未经查询 SQL 聚合填充前返回 {@code null}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器（{@code GET /edu/kit/list} 与 {@code GET /edu/kit/{kitId}} 响应构建）。</li>
     *     <li>内部依赖：无（直接读取 {@link #itemCount} 字段）。</li>
     *     <li>下游交互：来源于 {@code EduGoodsKitMapper.xml} 对 {@code edu_goods_kit_item} 的 {@code count(1)} 子查询结果（只读展示，不写库）。</li>
     *     <li>返回流向：输出至管理后台套装列表页，用于展示每种套装包含多少类物资。</li>
     * </ul>
     * </p>
     *
     * @return 物品总种类数；未计算填充时为 {@code null}
     */
    public Integer getItemCount() {
        return itemCount;
    }

    /**
     * 设置套装包含物品总种类数（辅助展示字段）
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，写入后不会同步修改数据库物理列，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduGoodsKitResult} 结果映射（将子查询别名 {@code item_count} 注入实体）。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #itemCount} 字段）。</li>
     *     <li>下游交互：无写库交互，仅驻留内存供序列化输出。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param itemCount 物品总种类数，可为 {@code null}
     */
    public void setItemCount(Integer itemCount) {
        this.itemCount = itemCount;
    }

    /**
     * 获取套装包含物品总件数（辅助展示字段）
     * <p>
     * 事务/权限/校验：纯 POJO 属性读取，无事务、权限或参数校验。<br>
     * 异常与边界：未经查询 SQL 聚合填充前返回 {@code null}；经 Mapper 查询时无明细默认返回 {@code 0}，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Jackson JSON 序列化器（{@code GET /edu/kit/list} 与 {@code GET /edu/kit/{kitId}} 响应构建）。</li>
     *     <li>内部依赖：无（直接读取 {@link #totalQuantity} 字段）。</li>
     *     <li>下游交互：来源于 {@code EduGoodsKitMapper.xml} 对 {@code edu_goods_kit_item.quantity} 的 {@code sum} 子查询结果（只读展示，不写库）。</li>
     *     <li>返回流向：输出至管理后台套装列表页，辅助教务快速评估单套物资发件总量。</li>
     * </ul>
     * </p>
     *
     * @return 物品总件数；未计算填充时为 {@code null}
     */
    public Integer getTotalQuantity() {
        return totalQuantity;
    }

    /**
     * 设置套装包含物品总件数（辅助展示字段）
     * <p>
     * 事务/权限/校验：纯 POJO 属性写入，无事务、权限或参数校验。<br>
     * 异常与边界：允许传入 {@code null}，写入后不会同步修改数据库物理列，不抛出异常。
     * </p>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code EduGoodsKitResult} 结果映射（将子查询别名 {@code total_quantity} 注入实体）。</li>
     *     <li>内部依赖：无（直接赋值给 {@link #totalQuantity} 字段）。</li>
     *     <li>下游交互：无写库交互，仅驻留内存供序列化输出。</li>
     *     <li>返回流向：无返回值（{@code void}），变更保留在当前实体实例状态中。</li>
     * </ul>
     * </p>
     *
     * @param totalQuantity 物品总件数，可为 {@code null}
     */
    public void setTotalQuantity(Integer totalQuantity) {
        this.totalQuantity = totalQuantity;
    }
}
