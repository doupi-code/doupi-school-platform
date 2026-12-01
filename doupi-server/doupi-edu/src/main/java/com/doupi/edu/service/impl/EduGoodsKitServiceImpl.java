package com.doupi.edu.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.utils.DateUtils;
import com.doupi.edu.domain.EduGoodsKit;
import com.doupi.edu.domain.EduGoodsKitItem;
import com.doupi.edu.mapper.EduGoodsKitItemMapper;
import com.doupi.edu.mapper.EduGoodsKitMapper;
import com.doupi.edu.service.IEduGoodsKitService;

/**
 * 教务物资套装模版 Service 业务层实现类。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务物资管理模块）</p>
 * <p><b>所属分层：</b>ServiceImpl（业务逻辑实现层），实现 {@link IEduGoodsKitService} 接口。</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 负责校园教务「物资套装模版（教材包/教师办公包/班级配发包）」主子表业务编排，涵盖套装详情及关联实时库存的组合装配、
 * 套装模版列表查询（含子项汇总指标）、主子表事务性新增、采用「全量删插重建」策略的事务性编辑以及批量逻辑删除。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link EduGoodsKitMapper}：套装主表（{@code edu_goods_kit}）持久层接口，负责主表 CRUD 与汇总子查询。</li>
 *   <li>{@link EduGoodsKitItemMapper}：套装明细子表（{@code edu_goods_kit_item}）持久层接口，负责关联 {@code edu_goods} 查询实时库存、批量插入及按套装删除明细。</li>
 *   <li>{@link DateUtils}：公共日期工具类，填充服务端 {@code createTime} 与 {@code updateTime}。</li>
 *   <li>Spring Framework：{@link Service} 注册业务 Bean，{@link Autowired} 注入持久层依赖，{@link Transactional} 保障主从表写操作的 ACID 一致性。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 一方面服务于教务/后勤管理员在「物资套装模版」页面配置不同适用对象（教师/学生/班级）、年级和选科的标准化配发套件；
 * 另一方面在「教务领料」发起领用流程时，提供按套装一键带出有效物资明细与当前可用库存的能力。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduGoodsKitController}（{@code /edu/kit/**}）：暴露列表查询、详情查询、新增、修改、批量删除与 Excel 导出全部接口（其中列表与详情同时放行 {@code edu:material:list} 权限，供教务领料页复用）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>持久层接口：{@link EduGoodsKitMapper}（{@code EduGoodsKitMapper.xml}）与 {@link EduGoodsKitItemMapper}（{@code EduGoodsKitItemMapper.xml}）。</li>
 *       <li>领域实体：{@link EduGoodsKit}、{@link EduGoodsKitItem}。</li>
 *       <li>数据库表：主表 {@code edu_goods_kit}、明细子表 {@code edu_goods_kit_item}、关联物资表 {@code edu_goods}（详情查询内联读取物资属性及实时库存 {@code stock_num}）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@Service
public class EduGoodsKitServiceImpl implements IEduGoodsKitService 
{
    /** 物资套装主表 Mapper 数据访问接口，操作 edu_goods_kit 表 */
    @Autowired
    private EduGoodsKitMapper eduGoodsKitMapper;

    /** 物资套装明细子表 Mapper 数据访问接口，操作 edu_goods_kit_item 表并关联 edu_goods 表 */
    @Autowired
    private EduGoodsKitItemMapper eduGoodsKitItemMapper;

    /**
     * 根据套装主键 ID 查询套装模版完整详情（自动装配明细物品及实时库存）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduGoodsKitMapper#selectEduGoodsKitByKitId(Long)} 查询未逻辑删除（{@code del_flag = '0'}）的套装主信息及汇总件数。</li>
     *   <li>若主记录存在，继续调用 {@link EduGoodsKitItemMapper#selectItemsByKitId(Long)} 内联未删除物资表 {@code edu_goods}，拉取按 {@code sort_order} 排序的明细及实时库存 {@code stockNum} 并装配至 {@code kit.itemList}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（两次只读查询）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduGoodsKitController#getInfo} 校验 {@code edu:kit:query} 或 {@code edu:material:list}。</li>
     *   <li>参数校验：无 {@code @Validated} 注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code kitId} 为 {@code null}、记录不存在或已被逻辑删除，主查询返回 {@code null} 后直接短路返回 {@code null}，不会触发冗余的明细表查询。</li>
     *   <li>明细 SQL 通过 {@code INNER JOIN edu_goods g ON ... AND g.del_flag = '0'} 自动过滤已被删除的底层物资，避免领料界面带出失效物品。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/{kitId}}（{@code EduGoodsKitController#getInfo}，涵盖套装维护页与教务领料页）→ 本方法。</li>
     *   <li>内部依赖：无额外工具方法调用。</li>
     *   <li>下游交互：{@link EduGoodsKitMapper#selectEduGoodsKitByKitId(Long)} &amp; {@link EduGoodsKitItemMapper#selectItemsByKitId(Long)} → MySQL 表 {@code edu_goods_kit}、{@code edu_goods_kit_item}、{@code edu_goods}。</li>
     *   <li>返回流向：返回装配好 {@code itemList} 的 {@link EduGoodsKit} 至 Controller 包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param kitId 物资套装主键 ID（对应 {@code edu_goods_kit.kit_id}）
     * @return 包含有效明细集合 {@code itemList} 的 {@link EduGoodsKit}；套装不存在或已逻辑删除时返回 {@code null}
     */
    @Override
    public EduGoodsKit selectEduGoodsKitByKitId(Long kitId)
    {
        EduGoodsKit kit = eduGoodsKitMapper.selectEduGoodsKitByKitId(kitId);
        // 仅当套装主记录存在且未软删时才查询子表明细，避免无效 SQL 往返
        if (kit != null)
        {
            List<EduGoodsKitItem> items = eduGoodsKitItemMapper.selectItemsByKitId(kitId);
            kit.setItemList(items);
        }
        return kit;
    }

    /**
     * 按条件查询有效物资套装模版列表（附带每套物品种类数与总件数，不加载明细集合）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>透传过滤条件实体至 {@link EduGoodsKitMapper#selectEduGoodsKitList(EduGoodsKit)}，按 {@code del_flag = '0'} 过滤，并通过子查询汇总 {@code itemCount} 与 {@code totalQuantity}，按排序号升序、主键降序返回。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读列表查询）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduGoodsKitController#list}（{@code edu:kit:list,edu:material:list}）与 {@code export}（{@code edu:kit:export}）控制。</li>
     *   <li>参数校验：无 {@code @Validated} 注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>列表项中的 {@code itemList} 保持为 {@code null}，如需明细需再调用 {@link #selectEduGoodsKitByKitId(Long)}。</li>
     *   <li>入参应为非空 {@link EduGoodsKit} 实例（避免 XML 动态条件属性访问报错）；无数据时返回空列表。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/list}（{@code EduGoodsKitController#list}）与 {@code POST /edu/kit/export}（{@code EduGoodsKitController#export}）→ 本方法。</li>
     *   <li>内部依赖：无额外处理逻辑。</li>
     *   <li>下游交互：{@link EduGoodsKitMapper#selectEduGoodsKitList(EduGoodsKit)} → MySQL 表 {@code edu_goods_kit}（子查询关联 {@code edu_goods_kit_item}）。</li>
     *   <li>返回流向：返回 {@code List<EduGoodsKit>} 至 Controller，用于表格分页渲染、领料套装选择或 Excel 导出。</li>
     * </ul>
     *
     * @param eduGoodsKit 套装查询过滤条件（不可为 {@code null}），支持 {@code kitName}、{@code targetType}、{@code grade}、{@code subject}、{@code status}
     * @return 符合条件的有效 {@link EduGoodsKit} 集合；无匹配数据时返回空集合
     */
    @Override
    public List<EduGoodsKit> selectEduGoodsKitList(EduGoodsKit eduGoodsKit)
    {
        return eduGoodsKitMapper.selectEduGoodsKitList(eduGoodsKit);
    }

    /**
     * 新增物资套装模版及关联明细列表（主子表统一事务控制）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>填充 {@code createTime}；若未传状态 {@code status} 则默认置为 {@code "0"}（正常启用）；统一设置逻辑删除标记 {@code delFlag = "0"}。</li>
     *   <li>调用 {@link EduGoodsKitMapper#insertEduGoodsKit(EduGoodsKit)} 插入主表并由 MyBatis 回填自增主键 {@code kitId}。</li>
     *   <li>调用 {@link #insertKitItems(EduGoodsKit)} 为全部明细项绑定 {@code kitId} 与默认排序号并批量写入子表。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：已标注 {@code @Transactional(rollbackFor = Exception.class)}，任一检查异常或运行时异常均触发主从表整体回滚，防止产生孤立主表或残缺明细。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduGoodsKitController#add} 校验 {@code edu:kit:add}。</li>
     *   <li>参数校验：无 {@code @Validated} 注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当 {@code itemList} 为 {@code null} 或空集合时，{@code insertKitItems} 安全跳过子表写入，允许先建空套装主记录。</li>
     *   <li>若主表或子表写入违反数据库约束（如非空/长度超限），抛出 {@code DataAccessException} 并自动回滚整个事务。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/kit}（{@code EduGoodsKitController#add}，Controller 预先注入 {@code createBy}）→ 本方法。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link #insertKitItems(EduGoodsKit)}。</li>
     *   <li>下游交互：{@link EduGoodsKitMapper#insertEduGoodsKit(EduGoodsKit)} &amp; {@link EduGoodsKitItemMapper#batchInsertKitItems(List)} → MySQL 表 {@code edu_goods_kit}、{@code edu_goods_kit_item}。</li>
     *   <li>返回流向：返回主表插入影响行数给 Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param eduGoodsKit 待新增的套装模版主实体（不可为 {@code null}，可携带 {@code itemList} 明细）
     * @return 主表受影响行数（成功为 {@code 1}）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduGoodsKit(EduGoodsKit eduGoodsKit)
    {
        eduGoodsKit.setCreateTime(DateUtils.getNowDate());
        // 未指定启停状态时默认置为启用("0")，保证新建套装立即可在领料页面被选择
        if (eduGoodsKit.getStatus() == null)
        {
            eduGoodsKit.setStatus("0");
        }
        // 初始化为有效未删除状态("0")
        eduGoodsKit.setDelFlag("0");
        int rows = eduGoodsKitMapper.insertEduGoodsKit(eduGoodsKit);
        insertKitItems(eduGoodsKit);
        return rows;
    }

    /**
     * 修改物资套装模版主信息并全量重建明细物品列表（主子表统一事务控制）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>更新服务端 {@code updateTime}。</li>
     *   <li>先调用 {@link EduGoodsKitItemMapper#deleteItemsByKitId(Long)} 物理清除该套装原保存的全部明细记录。</li>
     *   <li>再调用 {@link #insertKitItems(EduGoodsKit)} 按入参 {@code itemList} 批量插入新明细。</li>
     *   <li>最后调用 {@link EduGoodsKitMapper#updateEduGoodsKit(EduGoodsKit)} 动态更新套装主表字段。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：已标注 {@code @Transactional(rollbackFor = Exception.class)}，保证「清旧明细 + 插新明细 + 更主表」原子提交；若插入新明细或主表更新失败，已删除的旧明细将一并回滚恢复。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduGoodsKitController#edit} 校验 {@code edu:kit:edit}。</li>
     *   <li>参数校验：无 {@code @Validated} 注解，调用方需传入有效 {@code kitId}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要业务边界：</b>本方法对子表明细采用「先删后插」全量覆写策略，如果仅更新主表却传入 {@code itemList = null} 或空集合，会将原套装的所有明细清空；前端编辑提交必须携带完整明细数组。</li>
     *   <li>若 {@code kitId} 不存在，主表更新返回 {@code 0}；并发编辑未设乐观锁版本字段，遵循后提交覆盖原则。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/kit}（{@code EduGoodsKitController#edit}，Controller 预先注入 {@code updateBy}）→ 本方法。</li>
     *   <li>内部依赖：{@link DateUtils#getNowDate()}、{@link #insertKitItems(EduGoodsKit)}。</li>
     *   <li>下游交互：{@link EduGoodsKitItemMapper#deleteItemsByKitId(Long)}、{@link EduGoodsKitItemMapper#batchInsertKitItems(List)}、{@link EduGoodsKitMapper#updateEduGoodsKit(EduGoodsKit)} → MySQL 表 {@code edu_goods_kit_item}、{@code edu_goods_kit}。</li>
     *   <li>返回流向：返回主表更新受影响行数至 Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param eduGoodsKit 待更新的套装模版实体（不可为 {@code null}，必须携带有效 {@code kitId} 与完整 {@code itemList}）
     * @return 主表受影响行数（命中更新返回 {@code 1}，未匹配返回 {@code 0}）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateEduGoodsKit(EduGoodsKit eduGoodsKit)
    {
        eduGoodsKit.setUpdateTime(DateUtils.getNowDate());
        // 采用先全量删除旧明细再批量写入新明细的重建策略，避免逐行比对增删改的复杂度
        eduGoodsKitItemMapper.deleteItemsByKitId(eduGoodsKit.getKitId());
        insertKitItems(eduGoodsKit);
        return eduGoodsKitMapper.updateEduGoodsKit(eduGoodsKit);
    }

    /**
     * 批量逻辑删除物资套装模版（仅软删主表，保留明细历史记录）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>在事务内调用 {@link EduGoodsKitMapper#deleteEduGoodsKitByKitIds(Long[])}，将目标套装的 {@code del_flag} 批量置为 {@code '2'}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：已标注 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduGoodsKitController#remove} 校验 {@code edu:kit:remove}。</li>
     *   <li>参数校验：无注解校验，依赖路径绑定确保至少包含一个 ID。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>刻意不级联物理删除 {@code edu_goods_kit_item} 明细，以便留存历史套装构成数据；主表软删后列表和详情接口均自动屏蔽该套装。</li>
     *   <li>若传入 {@code null} 或空数组，XML {@code <foreach>} 将触发 SQL 语法异常并回滚。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/kit/{kitIds}}（{@code EduGoodsKitController#remove}）→ 本方法。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduGoodsKitMapper#deleteEduGoodsKitByKitIds(Long[])} → MySQL 表 {@code edu_goods_kit}。</li>
     *   <li>返回流向：返回主表逻辑删除行数至 Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param kitIds 待逻辑删除的套装主键 ID 数组（不可为 {@code null} 或空数组）
     * @return 主表受影响行数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduGoodsKitByKitIds(Long[] kitIds)
    {
        return eduGoodsKitMapper.deleteEduGoodsKitByKitIds(kitIds);
    }

    /**
     * 批量写入套装明细物品列表（自动回填所属 {@code kitId} 并生成缺省递增排序号）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>提取 {@code eduGoodsKit.getItemList()} 与主表主键 {@code kitId}，判空确认集合非空后进入组装。</li>
     *   <li>遍历所有明细项，统一赋值主表外键 {@code item.setKitId(kitId)}；若明细未显式指定 {@code sortOrder}，按列表顺序从 {@code 1} 开始自增赋默认值。</li>
     *   <li>调用 {@link EduGoodsKitItemMapper#batchInsertKitItems(List)} 一次性执行批量多值插入。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：私有辅助方法，直接复用调用方 {@link #insertEduGoodsKit} 或 {@link #updateEduGoodsKit} 的事务上下文。</li>
     *   <li>权限与参数校验：由外层公有方法及 Controller 控制。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>关键防护：</b>{@code batchInsertKitItems} 的 XML 语句未判空，若直接传空集合会拼接出语法错误的 {@code VALUES} 语句，因此此处的 {@code itemList != null && !itemList.isEmpty()} 是必需防线。</li>
     *   <li>当部分明细指定了 {@code sortOrder} 而部分为 {@code null} 时，缺失项从 1 开始按缺失次序依次补齐。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #insertEduGoodsKit(EduGoodsKit)} 与 {@link #updateEduGoodsKit(EduGoodsKit)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduGoodsKitItemMapper#batchInsertKitItems(List)} → MySQL 表 {@code edu_goods_kit_item}。</li>
     *   <li>返回流向：无返回值（{@code void}），写库异常直接向上抛出以触发外层声明式事务回滚。</li>
     * </ul>
     *
     * @param eduGoodsKit 携带 {@code kitId} 与待保存 {@code itemList} 的套装主实体（不可为 {@code null}）
     */
    private void insertKitItems(EduGoodsKit eduGoodsKit)
    {
        List<EduGoodsKitItem> itemList = eduGoodsKit.getItemList();
        Long kitId = eduGoodsKit.getKitId();
        // batchInsertKitItems XML 未做空集合保护，必须先判空非空后再执行批量 INSERT
        if (itemList != null && !itemList.isEmpty())
        {
            int order = 1;
            for (EduGoodsKitItem item : itemList)
            {
                // 统一绑定主表回填或传入的 kitId，避免前端明细对象遗漏外键导致孤立或失败
                item.setKitId(kitId);
                if (item.getSortOrder() == null)
                {
                    item.setSortOrder(order++);
                }
            }
            eduGoodsKitItemMapper.batchInsertKitItems(itemList);
        }
    }
}
