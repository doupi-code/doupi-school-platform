package com.doupi.edu.mapper;

import java.util.List;
import com.doupi.edu.domain.EduGoodsKit;

/**
 * 教务物资套装模版 Mapper 数据访问接口（主操作数据库表 {@code edu_goods_kit}，查询子查询关联 {@code edu_goods_kit_item}）。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务物资管理模块）</p>
 * <p><b>所属分层：</b>Mapper（数据访问层 / DAO 接口）</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 定义教务物资套装模版主表的持久化操作契约，具体 SQL 由 {@code mapper/edu/EduGoodsKitMapper.xml} 实现，
 * 涵盖单条有效套装查询、分页/导出列表查询（内含子表物品种类数 {@code item_count} 与总件数 {@code total_quantity} 实时统计）、
 * 主表新增（自增主键回填）、动态修改以及基于 {@code del_flag = '2'} 的单条/批量逻辑删除。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>MyBatis 持久化框架：将接口方法映射至 {@code EduGoodsKitMapper.xml} 中的动态 SQL，并通过 {@code EduGoodsKitResult} 完成主表列与衍生统计列映射。</li>
 *   <li>领域实体 {@link EduGoodsKit}：承载套装名称、编码、适用对象、年级、选科、状态、排序号、逻辑删除标志及统计扩展字段。</li>
 *   <li>JDK 集合 {@link List}：承载套装模版列表查询结果。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 支撑后台教务管理员维护面向教师、学生和班级的标准化配发套装模版，并在教务日常物资领料工作台提供快速检索与套装选择，
 * 与 {@link EduGoodsKitItemMapper} 配合实现主从表事务化落库与详情装配。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduGoodsKitServiceImpl}：注入本接口并调用 {@link #selectEduGoodsKitByKitId(Long)}、{@link #selectEduGoodsKitList(EduGoodsKit)}、{@link #insertEduGoodsKit(EduGoodsKit)}、{@link #updateEduGoodsKit(EduGoodsKit)}、{@link #deleteEduGoodsKitByKitIds(Long[])}。</li>
 *       <li>Web 控制层入口（经 {@code IEduGoodsKitService} 间接触发）：{@code com.doupi.web.controller.edu.EduGoodsKitController}（{@code /edu/kit/**} 全系列接口，含套装维护与领料选套跨模块查询）。</li>
 *       <li>注：{@link #deleteEduGoodsKitByKitId(Long)} 为 XML 配套的单条逻辑删除方法，当前 Service 统一经由批量删除方法处理。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>MyBatis XML 映射：{@code doupi-edu/src/main/resources/mapper/edu/EduGoodsKitMapper.xml}（namespace 为 {@code com.doupi.edu.mapper.EduGoodsKitMapper}）。</li>
 *       <li>持久化实体：{@link com.doupi.edu.domain.EduGoodsKit}。</li>
 *       <li>数据库表：主表 {@code edu_goods_kit}（读写，过滤 {@code del_flag = '0'}），子表 {@code edu_goods_kit_item}（查询时通过标量子查询汇总明细数与总件数）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface EduGoodsKitMapper 
{
    /**
     * 根据套装主键 ID 查询有效套装模版主信息（含子项种类数与总件数统计）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>复用 {@code selectEduGoodsKitVo} 查询 {@code edu_goods_kit} 主表列，并内嵌标量子查询计算 {@code item_count}（子表条目数）与 {@code total_quantity}（子表数量之和，默认 0）。</li>
     *   <li>限定 {@code k.kit_id = #{kitId} and k.del_flag = '0'}，确保已逻辑删除的套装不可被查出。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解（纯只读查询）；注意本方法仅查主表与统计数，具体 {@code itemList} 明细由 {@code EduGoodsKitServiceImpl#selectEduGoodsKitByKitId} 后续调用 {@code EduGoodsKitItemMapper#selectItemsByKitId} 装配。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当 {@code kitId} 为 {@code null}、记录不存在或已被逻辑删除（{@code del_flag = '2'}）时，返回 {@code null}。</li>
     *   <li>数据库访问异常抛出 {@code DataAccessException} 由全局异常处理器统一处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/{kitId}}（{@code EduGoodsKitController#getInfo}）→ {@code EduGoodsKitServiceImpl#selectEduGoodsKitByKitId} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectEduGoodsKitByKitId}、公共 SQL 片段 {@code selectEduGoodsKitVo} 与 {@code EduGoodsKitResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_goods_kit} 及标量子查询关联 {@code edu_goods_kit_item}。</li>
     *   <li>返回流向：返回 {@link EduGoodsKit} 至 {@code EduGoodsKitServiceImpl#selectEduGoodsKitByKitId}，若非空则继续挂载 {@code itemList} 后返回前端。</li>
     * </ul>
     *
     * @param kitId 物资套装主键 ID（对应 {@code edu_goods_kit.kit_id}）
     * @return 有效的 {@link EduGoodsKit} 主信息（不含 {@code itemList}）；不存在或已逻辑删除时返回 {@code null}
     */
    public EduGoodsKit selectEduGoodsKitByKitId(Long kitId);

    /**
     * 按动态条件查询有效物资套装模版列表（自动排除已逻辑删除记录）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>展开 {@code selectEduGoodsKitVo}（含每套物品种类数 {@code item_count} 与总件数 {@code total_quantity} 标量子查询），并固定过滤 {@code k.del_flag = '0'}。</li>
     *   <li>根据非空入参动态拼接条件：{@code kitName} 与 {@code subject} 模糊匹配，{@code targetType}、{@code grade} 与 {@code status} 精确等值匹配。</li>
     *   <li>固定按 {@code k.sort_order ASC, k.kit_id DESC} 排序输出。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；分页由 {@code EduGoodsKitController#list} 的 {@code startPage()} 控制，导出接口 {@code export} 则全量拉取。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>本列表查询刻意不加载 {@code itemList} 明细列表，仅通过标量子查询回显汇总数字，以控制列表接口报文体积。</li>
     *   <li>若入参 {@code eduGoodsKit} 为 {@code null}，XML 中的动态条件访问 {@code kitName} 等属性会触发 OGNL/MyBatis 异常，调用方须传入非空对象；无匹配记录时返回空集合。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/list}（{@code EduGoodsKitController#list}）与 {@code POST /edu/kit/export}（{@code EduGoodsKitController#export}）→ {@code EduGoodsKitServiceImpl#selectEduGoodsKitList} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code selectEduGoodsKitList}、{@code selectEduGoodsKitVo} 与 {@code EduGoodsKitResult}。</li>
     *   <li>下游交互：只读查询 MySQL 表 {@code edu_goods_kit}（子查询关联 {@code edu_goods_kit_item}）。</li>
     *   <li>返回流向：返回 {@code List<EduGoodsKit>} 至 Controller，用于前端套装管理表格、领料套装选择器及 Excel 导出。</li>
     * </ul>
     *
     * @param eduGoodsKit 套装查询过滤条件对象（不可为 {@code null}），支持 {@code kitName}、{@code targetType}、{@code grade}、{@code subject}、{@code status} 筛选
     * @return 符合条件的有效 {@link EduGoodsKit} 集合；无数据时返回空列表
     */
    public List<EduGoodsKit> selectEduGoodsKitList(EduGoodsKit eduGoodsKit);

    /**
     * 新增物资套装模版主记录并回填自增主键。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 动态 {@code <trim>} 仅插入非空字段（其中 {@code kitName}、{@code kitCode}、{@code targetType}、{@code grade}、{@code subject}、{@code description}、{@code status}、{@code remark} 额外校验非空串）。</li>
     *   <li>利用 {@code useGeneratedKeys="true"}、{@code keyProperty="kitId"} 将数据库自增主键值自动回填到 {@code eduGoodsKit.kitId}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；上游 {@code EduGoodsKitServiceImpl#insertEduGoodsKit} 开启了 {@code @Transactional(rollbackFor = Exception.class)}，并在插入前填充 {@code createTime}、默认状态 {@code "0"} 与 {@code delFlag="0"}，插入成功后立即读取回填的 {@code kitId} 批量写子表。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若必填列缺失或编码唯一约束冲突，数据库抛出 {@code DataAccessException} 并触发 Service 事务回滚。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/kit}（{@code EduGoodsKitController#add}）→ {@code EduGoodsKitServiceImpl#insertEduGoodsKit} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code insertEduGoodsKit}，回填 {@code eduGoodsKit.kitId} 供后续 {@code insertKitItems} 使用。</li>
     *   <li>下游交互：向 MySQL 表 {@code edu_goods_kit} 插入主记录。</li>
     *   <li>返回流向：返回主表插入行数（成功为 {@code 1}）给 {@code EduGoodsKitServiceImpl#insertEduGoodsKit}，最终经 {@code toAjax} 返回前端。</li>
     * </ul>
     *
     * @param eduGoodsKit 待新增的物资套装主实体（不可为 {@code null}）
     * @return 数据库受影响行数（插入成功返回 {@code 1}）
     */
    public int insertEduGoodsKit(EduGoodsKit eduGoodsKit);

    /**
     * 根据主键 ID 动态更新物资套装模版主信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 中 {@code <trim prefix="SET">} 动态更新非空属性（{@code kitName}、{@code targetType}、{@code status} 要求非空串；{@code kitCode}、{@code grade}、{@code subject}、{@code description}、{@code remark} 允许空串覆写）。</li>
     *   <li>按 {@code where kit_id = #{kitId}} 执行更新。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；上游 {@code EduGoodsKitServiceImpl#updateEduGoodsKit} 开启了 {@code @Transactional(rollbackFor = Exception.class)}，先重建 {@code edu_goods_kit_item} 明细，再调用本方法更新主表。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code kitId} 为 {@code null} 或记录不存在，主表更新返回 {@code 0}（但此前若已执行删插子表操作且未抛异常，需依赖前端传入有效 {@code kitId} 避免误操作）。</li>
     *   <li>未启用乐观锁版本号，并发编辑时按最后提交为准。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/kit}（{@code EduGoodsKitController#edit}）→ {@code EduGoodsKitServiceImpl#updateEduGoodsKit} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code updateEduGoodsKit}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code edu_goods_kit} 指定主键记录。</li>
     *   <li>返回流向：返回主表更新行数至 Service → Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param eduGoodsKit 待修改的物资套装主实体（必须携带有效 {@code kitId}，不可为 {@code null}）
     * @return 数据库受影响行数（命中更新返回 {@code 1}，未找到返回 {@code 0}）
     */
    public int updateEduGoodsKit(EduGoodsKit eduGoodsKit);

    /**
     * 根据套装主键 ID 逻辑删除单条物资套装模版（将 {@code del_flag} 置为 {@code '2'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>执行 {@code update edu_goods_kit set del_flag = '2' where kit_id = #{kitId}} 软删除语句。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无 {@code @Transactional}、权限及参数校验注解；当前业务层未直接调用本单删方法，由 {@link #deleteEduGoodsKitByKitIds(Long[])} 统一承担删除。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>仅修改主表 {@code del_flag = '2'}，保留子表明细供历史追溯；入参为 {@code null} 或不存在时返回 {@code 0}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：当前工程 Service 与 Controller 暂未直接调用（保留作为 XML 配套的单条软删除接口）。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteEduGoodsKitByKitId}。</li>
     *   <li>下游交互：更新 MySQL 表 {@code edu_goods_kit} 指定行的 {@code del_flag} 为 {@code '2'}。</li>
     *   <li>返回流向：返回更新行数至潜在调用方。</li>
     * </ul>
     *
     * @param kitId 待逻辑删除的物资套装主键 ID
     * @return 数据库受影响行数（命中返回 {@code 1}，不存在返回 {@code 0}）
     */
    public int deleteEduGoodsKitByKitId(Long kitId);

    /**
     * 根据套装主键 ID 数组批量逻辑删除物资套装模版（将 {@code del_flag} 批量置为 {@code '2'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过 XML 中 {@code <foreach collection="array">} 拼接 {@code IN (...)} 条件，将目标套装的 {@code del_flag} 统一更新为 {@code '2'}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b><br>
     * 本 Mapper 方法无注解；上游 {@code EduGoodsKitServiceImpl#deleteEduGoodsKitByKitIds} 开启了 {@code @Transactional(rollbackFor = Exception.class)}，接口鉴权与操作审计由 {@code EduGoodsKitController#remove} 负责。</p>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>只软删主表 {@code edu_goods_kit}，不级联删除 {@code edu_goods_kit_item} 子表以保留审计依据；主表置 {@code '2'} 后列表和详情接口均会过滤隐藏该套装。</li>
     *   <li><b>重要边界：</b>XML 未对空数组做判空保护，传入 {@code null} 或空数组会导致 SQL 语法异常，需由路径参数解析保证至少存在 1 个 ID。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/kit/{kitIds}}（{@code EduGoodsKitController#remove}）→ {@code EduGoodsKitServiceImpl#deleteEduGoodsKitByKitIds} → 本方法。</li>
     *   <li>内部依赖：关联 XML 语句 {@code deleteEduGoodsKitByKitIds}。</li>
     *   <li>下游交互：批量更新 MySQL 表 {@code edu_goods_kit} 的 {@code del_flag = '2'}。</li>
     *   <li>返回流向：返回实际受影响行数至 Service → Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param kitIds 待逻辑删除的套装主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 数据库受影响行数（成功软删除的套装数量）
     */
    public int deleteEduGoodsKitByKitIds(Long[] kitIds);
}
