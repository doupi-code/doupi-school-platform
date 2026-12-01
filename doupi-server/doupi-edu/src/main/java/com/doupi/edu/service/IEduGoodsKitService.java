package com.doupi.edu.service;

import java.util.List;
import com.doupi.edu.domain.EduGoodsKit;

/**
 * 物资套装模版业务服务接口。
 *
 * <p><b>所属分层：</b>Service 接口层（业务契约层），隶属于 {@code doupi-edu} 教务业务模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 定义校园教务「物资套装模版（教师办公套装 / 学生教材套装 / 班级公用套装）」的读写与主子表事务一致性契约，
 * 包括套装详情及关联物资实时库存查询、套装列表与子项统计查询、主子表原子性新增与覆盖式编辑以及批量逻辑删除。</p>
 *
 * <p><b>依赖的核心组件 / 模型 / 下游实现：</b></p>
 * <ul>
 *   <li>领域实体：{@link EduGoodsKit}（主表 {@code edu_goods_kit}）及其嵌套明细集合 {@code EduGoodsKitItem}（子表 {@code edu_goods_kit_item}）。</li>
 *   <li>默认实现类：{@code com.doupi.edu.service.impl.EduGoodsKitServiceImpl}（协调 {@code EduGoodsKitMapper} 与 {@code EduGoodsKitItemMapper}，并在写方法上使用 Spring {@code @Transactional}）。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 服务于「物资套装模版管理」后台配置与「教务日常领料」快速申领场景：行政人员预设常用物资组合与默认数量，
 * 领料登记时可直接选择套装一键展开明细并校验底层物资实时库存。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduGoodsKitController}：暴露 {@code /edu/kit/list}、{@code /edu/kit/{kitId}}、{@code /edu/kit}（POST/PUT）、{@code /edu/kit/{kitIds}}（DELETE）及 {@code /edu/kit/export}，同时为 {@code edu:kit:*} 与 {@code edu:material:list} 权限放行读接口。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>实现类：{@code com.doupi.edu.service.impl.EduGoodsKitServiceImpl}。</li>
 *       <li>持久层：{@code com.doupi.edu.mapper.EduGoodsKitMapper}（{@code EduGoodsKitMapper.xml}）与 {@code com.doupi.edu.mapper.EduGoodsKitItemMapper}（{@code EduGoodsKitItemMapper.xml}）。</li>
 *       <li>数据表：主表 {@code edu_goods_kit}、子表 {@code edu_goods_kit_item}、关联查询物资表 {@code edu_goods}。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public interface IEduGoodsKitService 
{
    /**
     * 查询套装详情（包含明细物品列表及底层物资实时库存）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>按 {@code kitId} 查询未逻辑删除（{@code del_flag = '0'}）的套装主记录。</li>
     *   <li>若主记录存在，继续按 {@code kitId} 查询 {@code edu_goods_kit_item} 并内联 {@code edu_goods}（过滤 {@code g.del_flag = '0'}），补齐各物资的名称、规格、单位、分类及实时可用库存 {@code stockNum} 后装配到 {@code itemList}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读两步查询，无 {@code @Transactional}）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduGoodsKitController#getInfo} 校验 {@code @PreAuthorize("@ss.hasAnyPermi('edu:kit:query,edu:material:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code kitId} 不存在或已逻辑删除，直接返回 {@code null}，不执行明细子查询。</li>
     *   <li>底层明细 SQL 使用 {@code INNER JOIN edu_goods g ON ... AND g.del_flag = '0'}，已被逻辑删除的物资不会出现在返回的 {@code itemList} 中，防止领料引用失效物资。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/{kitId}} → {@code EduGoodsKitController#getInfo}（套装维护页编辑回显、教务领料页选择套装带出明细）。</li>
     *   <li>内部依赖：实现类 {@code EduGoodsKitServiceImpl#selectEduGoodsKitByKitId}。</li>
     *   <li>下游交互：{@code EduGoodsKitMapper#selectEduGoodsKitByKitId} &amp; {@code EduGoodsKitItemMapper#selectItemsByKitId} → MySQL 表 {@code edu_goods_kit}、{@code edu_goods_kit_item}、{@code edu_goods}。</li>
     *   <li>返回流向：返回包含 {@code itemList} 的 {@link EduGoodsKit} 至 Controller 包装为 {@code AjaxResult} 响应前端。</li>
     * </ul>
     *
     * @param kitId 物资套装主键 ID
     * @return 包含明细物品及实时库存的 {@link EduGoodsKit} 实体；不存在或已删除时返回 {@code null}
     */
    public EduGoodsKit selectEduGoodsKitByKitId(Long kitId);

    /**
     * 按条件查询物资套装列表（附带每套物品种类数与总件数汇总）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>固定过滤 {@code del_flag = '0'} 的有效套装记录。</li>
     *   <li>按 {@code kitName}（模糊）、{@code targetType}（精确）、{@code grade}（精确）、{@code subject}（模糊）、{@code status}（精确）动态过滤，并通过子查询聚合每套的 {@code itemCount} 与 {@code totalQuantity}。</li>
     *   <li>按 {@code sort_order asc, kit_id desc} 排序返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：接口层无注解；上游 {@code /edu/kit/list} 校验 {@code edu:kit:list,edu:material:list}，{@code /edu/kit/export} 校验 {@code edu:kit:export}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，支持上游 {@code startPage()} 自动分页。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>列表查询仅通过子查询统计件数，不加载嵌套的 {@code itemList} 明细集合以节省带宽。</li>
     *   <li>无匹配数据时返回空集合而非 {@code null}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/list}（{@code EduGoodsKitController#list}）与 {@code POST /edu/kit/export}（{@code EduGoodsKitController#export}）。</li>
     *   <li>内部依赖：实现类 {@code EduGoodsKitServiceImpl#selectEduGoodsKitList}。</li>
     *   <li>下游交互：{@code EduGoodsKitMapper#selectEduGoodsKitList} → MySQL 表 {@code edu_goods_kit}（子查询关联 {@code edu_goods_kit_item}）。</li>
     *   <li>返回流向：返回 {@code List<EduGoodsKit>} 至 Controller，用于后台表格分页展示、领料下拉选择器或 Excel 导出。</li>
     * </ul>
     *
     * @param eduGoodsKit 查询过滤条件对象，各筛选字段均可选
     * @return 有效 {@link EduGoodsKit} 列表，无数据时返回空列表
     */
    public List<EduGoodsKit> selectEduGoodsKitList(EduGoodsKit eduGoodsKit);

    /**
     * 新增物资套装及其明细物品（事务控制主子表同步写入）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>补全创建时间 {@code createTime}、默认启用状态 {@code status = "0"}（若为空）及逻辑删除标记 {@code delFlag = "0"}。</li>
     *   <li>插入套装主表 {@code edu_goods_kit} 并回填自增主键 {@code kitId}。</li>
     *   <li>遍历 {@code itemList}，为各明细绑定 {@code kitId} 与递增默认 {@code sortOrder}（若为空），批量插入 {@code edu_goods_kit_item}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，保障主表与子表要么全部提交、要么整体回滚。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduGoodsKitController#add} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:kit:add')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；{@code createBy} 由 Controller 从登录会话注入。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code itemList} 为 {@code null} 或空集合，仅写入主表记录而不执行明细批量插入。</li>
     *   <li>主表或任一明细写入抛出异常时，事务整体回滚并交由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/kit} → {@code EduGoodsKitController#add}。</li>
     *   <li>内部依赖：实现类 {@code EduGoodsKitServiceImpl#insertEduGoodsKit} → {@code insertKitItems}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code EduGoodsKitMapper#insertEduGoodsKit} &amp; {@code EduGoodsKitItemMapper#batchInsertKitItems} → MySQL 表 {@code edu_goods_kit}、{@code edu_goods_kit_item}。</li>
     *   <li>返回流向：返回主表插入影响行数至 Controller 经 {@code toAjax} 返回前端。</li>
     * </ul>
     *
     * @param eduGoodsKit 新增套装模版实体，包含套装主信息及可选的明细列表 {@code itemList}
     * @return 主表插入影响行数（成功通常为 {@code 1}）
     */
    public int insertEduGoodsKit(EduGoodsKit eduGoodsKit);

    /**
     * 修改物资套装及全量重建其明细物品（事务控制主子表同步更新）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>刷新主表 {@code updateTime} 为当前系统时间。</li>
     *   <li>根据 {@code kitId} 物理删除 {@code edu_goods_kit_item} 中该套装原有的全部明细记录。</li>
     *   <li>将本次提交的 {@code itemList} 重新绑定 {@code kitId} 与默认排序号并批量写入子表。</li>
     *   <li>按主键动态更新 {@code edu_goods_kit} 主表字段。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}，保证「删旧明细 + 插新明细 + 更主表」在同一事务内原子提交。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduGoodsKitController#edit} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:kit:edit')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，必须包含有效 {@code kitId} 与完整 {@code itemList}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要契约边界：</b>子表更新采用全量先删后插策略，若传入 {@code itemList} 为 {@code null} 或空集合会清空原套装全部明细；调用方修改套装时须传入完整明细列表。</li>
     *   <li>若 {@code kitId} 不存在，主表更新返回 {@code 0}；若明细插入异常，已删除的旧明细随事务自动回滚恢复。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/kit} → {@code EduGoodsKitController#edit}。</li>
     *   <li>内部依赖：实现类 {@code EduGoodsKitServiceImpl#updateEduGoodsKit} → {@code insertKitItems}、{@code DateUtils.getNowDate()}。</li>
     *   <li>下游交互：{@code EduGoodsKitItemMapper#deleteItemsByKitId}、{@code EduGoodsKitItemMapper#batchInsertKitItems}、{@code EduGoodsKitMapper#updateEduGoodsKit} → MySQL 表 {@code edu_goods_kit_item}、{@code edu_goods_kit}。</li>
     *   <li>返回流向：返回主表更新影响行数至 Controller 经 {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param eduGoodsKit 待更新的套装模版实体，必须包含主键 {@code kitId} 及完整 {@code itemList}
     * @return 主表更新影响行数（成功为 {@code 1}，未匹配为 {@code 0}）
     */
    // 注意：明细采用先全删再全插的全量覆盖语义，提交修改时需携带完整 itemList
    public int updateEduGoodsKit(EduGoodsKit eduGoodsKit);

    /**
     * 批量逻辑删除物资套装。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收待删除的套装主键数组 {@code kitIds}。</li>
     *   <li>委托 Mapper 执行批量软删除 {@code UPDATE edu_goods_kit SET del_flag = '2' WHERE kit_id IN (...)}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：实现类标注 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限校验：接口层无注解；上游 {@code EduGoodsKitController#remove} 校验 {@code @PreAuthorize("@ss.hasPermi('edu:kit:remove')")}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>仅对主表标记 {@code del_flag = '2'}，保留 {@code edu_goods_kit_item} 明细数据用于历史溯源；空数组会引发动态 {@code IN ()} SQL 异常。</li>
     *   <li>目标主键均不存在时返回 {@code 0}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/kit/{kitIds}} → {@code EduGoodsKitController#remove}。</li>
     *   <li>内部依赖：实现类 {@code EduGoodsKitServiceImpl#deleteEduGoodsKitByKitIds}。</li>
     *   <li>下游交互：{@code EduGoodsKitMapper#deleteEduGoodsKitByKitIds} → MySQL 表 {@code edu_goods_kit}。</li>
     *   <li>返回流向：返回主表更新行数至 Controller 经 {@code toAjax} 返回前端刷新列表。</li>
     * </ul>
     *
     * @param kitIds 需要逻辑删除的套装主键 ID 数组，非空且至少包含 1 个有效主键
     * @return 数据库受影响行数
     */
    public int deleteEduGoodsKitByKitIds(Long[] kitIds);
}
