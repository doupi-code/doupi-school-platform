package com.doupi.web.controller.edu;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.edu.domain.EduGoodsKit;
import com.doupi.edu.service.IEduGoodsKitService;

/**
 * 教务物资套装模版 REST 接口控制器。
 *
 * <p><b>所属分层：</b>Controller 层（表现层 / Web 接口层），隶属于 {@code doupi-admin} 启动与接口聚合模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 统一暴露校园教务「物资套装模版（套件/教材包/办公用品包）」管理的 RESTful 接口（路由前缀 {@code /edu/kit}），
 * 支持套装分页列表查询（附带子项种类数与总件数聚合统计）、套装详情及关联物资实时库存查询、
 * 主子表事务性新增与全量覆盖式明细编辑、批量逻辑删除以及 Excel 列表导出。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link IEduGoodsKitService}：物资套装业务服务接口（实际实现位于 {@code doupi-edu} 模块 {@code EduGoodsKitServiceImpl}，协调 {@code EduGoodsKitMapper} 与 {@code EduGoodsKitItemMapper} 并在写操作上启用事务）。</li>
 *   <li>{@link BaseController}：通用控制器基类，提供 PageHelper 分页（{@code startPage}/{@code getDataTable}）、响应封装（{@code success}/{@code toAjax}）及当前操作人提取（{@code getUsername}）。</li>
 *   <li>{@link ExcelUtil}：基于 Apache POI 封装的 Excel 导出工具，按 {@link EduGoodsKit} 的 {@code @Excel} 注解输出数据（含适用对象、状态字典转换）。</li>
 *   <li>Spring Security（{@code @PreAuthorize} + {@code @ss.hasPermi}/{@code @ss.hasAnyPermi}）：实现套装管理与教务领料跨模块读权限协同控制。</li>
 *   <li>自定义日志注解 {@link Log}：由操作日志 AOP 切面记录套装新增、修改、删除及导出审计。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 教务与后勤人员预先配置按「适用对象（教师/学生/班级）、年级、选科方向」划分的物资套装模版（如高三物化生教材套装、新入职教师办公套装）；
 * 在日常「教务领料」发起领用单时，可直接按套装模版一键带出明细物品及当前库存，大幅减少逐项挑拣物资的重复操作。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>管理后台前端 API 封装（{@code doupi-web-admin-react/src/api/edu/kit.ts}）：提供 {@code listKit}、{@code getKit}、{@code addKit}、{@code updateKit}、{@code delKit}。</li>
 *       <li>套装模版维护页：{@code doupi-web-admin-react/src/pages/edu/kit/index.tsx}（完整 CRUD 与明细配置）。</li>
 *       <li>教务领料业务页：{@code doupi-web-admin-react/src/pages/edu/material/index.tsx}（调用 {@code listKit} 与 {@code getKit} 实现按套装快捷领料）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>业务层：{@code com.doupi.edu.service.IEduGoodsKitService} → {@code com.doupi.edu.service.impl.EduGoodsKitServiceImpl}（写方法含 {@code @Transactional(rollbackFor = Exception.class)}）。</li>
 *       <li>持久层：{@code com.doupi.edu.mapper.EduGoodsKitMapper}（{@code EduGoodsKitMapper.xml}）与 {@code com.doupi.edu.mapper.EduGoodsKitItemMapper}（{@code EduGoodsKitItemMapper.xml}）。</li>
 *       <li>数据表：主表 {@code edu_goods_kit}、明细表 {@code edu_goods_kit_item}、关联物资主表 {@code edu_goods}（详情查询内联读取物资名称、规格、单位、分类与实时库存 {@code stock_num}）。</li>
 *       <li>框架横切依赖：PageHelper 分页拦截器、Spring Security 权限切面、{@code @Log} 审计切面、{@code GlobalExceptionHandler} 全局异常处理、{@link ExcelUtil}。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/edu/kit")
public class EduGoodsKitController extends BaseController
{
    /** 教务物资套装模版业务服务，协调套装主表与套装明细子表的读写及事务一致性 */
    @Autowired
    private IEduGoodsKitService eduGoodsKitService;

    /**
     * 分页查询物资套装模版列表（附带每套物品种类数与总件数统计）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()} 开启 PageHelper 线程级分页拦截。</li>
     *   <li>调用 {@link IEduGoodsKitService#selectEduGoodsKitList(EduGoodsKit)} 查询未逻辑删除（{@code del_flag = '0'}）的套装记录，SQL 子查询同步计算 {@code itemCount}（物品种类数）与 {@code totalQuantity}（物品总件数），按 {@code sort_order ASC, kit_id DESC} 排序。</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 封装为 {@link TableDataInfo} 分页对象返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:kit:list,edu:material:list')")}，同时放行「套装管理」和「教务领料」两个菜单权限，以便领料员无需套装管理菜单也能在领料单中选择套装。</li>
     *   <li>参数校验：未加 {@code @Validated}/{@code @Valid}，过滤条件均可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>列表接口只返回汇总的 {@code itemCount}/{@code totalQuantity}，不主动加载明细列表 {@code itemList}（为 {@code null}），避免列表查询出现 N+1 或大报文开销；具体明细需按需调用 {@link #getInfo(Long)}。</li>
     *   <li>已逻辑删除（{@code del_flag = '2'}）的套装不会返回；无数据时 {@code rows=[]}、{@code total=0}。</li>
     *   <li>权限不足或数据库异常交由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/list} ← {@code doupi-web-admin-react/src/api/edu/kit.ts#listKit} ← {@code pages/edu/kit/index.tsx} 与 {@code pages/edu/material/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code EduGoodsKitController#list} → {@code EduGoodsKitServiceImpl#selectEduGoodsKitList} → {@code EduGoodsKitMapper#selectEduGoodsKitList} → MySQL 表 {@code edu_goods_kit}（子查询关联 {@code edu_goods_kit_item}）。</li>
     *   <li>返回流向：{@link TableDataInfo} 返回前端渲染套装列表表格或领料页套装下拉选择器。</li>
     * </ul>
     *
     * @param eduGoodsKit 查询过滤条件（Query 参数绑定），支持 {@code kitName}（模糊）、{@code targetType}（{@code 1}教师/{@code 2}学生/{@code 3}班级精确）、{@code grade}（精确）、{@code subject}（模糊）、{@code status}（{@code 0}正常/{@code 1}停用精确）；均可选
     * @return {@link TableDataInfo} 分页响应对象，{@code rows} 为 {@link EduGoodsKit} 列表，{@code total} 为总条数
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:kit:list,edu:material:list')")
    @GetMapping("/list")
    public TableDataInfo list(EduGoodsKit eduGoodsKit)
    {
        // PageHelper 基于 ThreadLocal 仅作用于紧邻的第一条 MyBatis 查询语句
        startPage();
        List<EduGoodsKit> list = eduGoodsKitService.selectEduGoodsKitList(eduGoodsKit);
        return getDataTable(list);
    }

    /**
     * 根据套装主键 ID 获取套装模版完整详情（包含关联明细物品及实时库存）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>提取路径参数 {@code kitId}。</li>
     *   <li>调用 {@link IEduGoodsKitService#selectEduGoodsKitByKitId(Long)}：先查询 {@code edu_goods_kit} 主记录（过滤 {@code del_flag = '0'}）；若主记录存在，再查询 {@code edu_goods_kit_item} 并内联 {@code edu_goods}（过滤 {@code g.del_flag = '0'}）组装每项物资的名称、规格、单位、分类与当前可用库存 {@code stockNum}，写入 {@code kit.itemList}。</li>
     *   <li>通过 {@link BaseController#success(Object)} 包装返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读两步查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:kit:query,edu:material:list')")}，兼顾套装详情查看与教务领料页选择套装后展开明细物品及库存的跨模块场景。</li>
     *   <li>参数校验：通过 {@code @PathVariable} 绑定为 {@code Long}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code kitId} 不存在或已逻辑删除，Service 直接返回 {@code null}，不会触发二次明细查询，接口返回 {@code data=null}。</li>
     *   <li>由于明细查询使用 {@code INNER JOIN edu_goods g ON ... AND g.del_flag = '0'}，套装中若有底层物资已被逻辑删除，对应明细会自动从 {@code itemList} 中过滤掉，防止领料单带出已失效物资。</li>
     *   <li>非法路径 ID 格式或权限不足由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/kit/{kitId}} ← {@code doupi-web-admin-react/src/api/edu/kit.ts#getKit} ← {@code pages/edu/kit/index.tsx} 与 {@code pages/edu/material/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduGoodsKitController#getInfo} → {@code EduGoodsKitServiceImpl#selectEduGoodsKitByKitId} → {@code EduGoodsKitMapper#selectEduGoodsKitByKitId} &amp; {@code EduGoodsKitItemMapper#selectItemsByKitId} → MySQL 表 {@code edu_goods_kit}、{@code edu_goods_kit_item}、{@code edu_goods}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为含 {@code itemList} 的 {@link EduGoodsKit}）返回前端，用于编辑弹窗回显或领料页一键填充领料明细。</li>
     * </ul>
     *
     * @param kitId 物资套装主键 ID（路径参数，非空正整数）
     * @return {@link AjaxResult} 成功响应，{@code data} 为包含明细集合 {@code itemList} 的 {@link EduGoodsKit} 对象（不存在或已删除时为 {@code null}）
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:kit:query,edu:material:list')")
    @GetMapping(value = "/{kitId}")
    public AjaxResult getInfo(@PathVariable("kitId") Long kitId)
    {
        return success(eduGoodsKitService.selectEduGoodsKitByKitId(kitId));
    }

    /**
     * 新增教务物资套装模版及其包含的明细物品列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从服务端当前登录会话读取用户名并写入 {@code createBy}，确保审计人不可被请求体篡改。</li>
     *   <li>调用 {@link IEduGoodsKitService#insertEduGoodsKit(EduGoodsKit)}：在数据库事务内设置创建时间、默认状态 {@code "0"}（若未传）与逻辑删除标记 {@code "0"}，先插入主表 {@code edu_goods_kit} 回填自增 {@code kitId}，再为 {@code itemList} 绑定 {@code kitId} 与递增默认排序号并批量写入 {@code edu_goods_kit_item}。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 按主表插入行数返回成功或失败响应。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：Controller 层无注解，下游 {@code EduGoodsKitServiceImpl#insertEduGoodsKit} 开启 {@code @Transactional(rollbackFor = Exception.class)}，保证套装主表与明细子表同成同败。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:kit:add')")}。</li>
     *   <li>操作日志：{@code @Log(title = "物资套装模版", businessType = BusinessType.INSERT)}，记录新增审计日志。</li>
     *   <li>参数校验：未标注 {@code @Validated}，依赖 JSON 反序列化与数据库字段约束。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当 {@code itemList} 为 {@code null} 或空集合时，允许仅创建空套装主记录而不执行子表批量插入。</li>
     *   <li>若任一明细插入失败（如字段超长或约束异常），事务将整体回滚并连带撤销主表插入；异常由全局异常处理器捕获返回错误提示。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/kit} ← {@code doupi-web-admin-react/src/api/edu/kit.ts#addKit} ← {@code pages/edu/kit/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#getUsername()}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduGoodsKitController#add} → {@code EduGoodsKitServiceImpl#insertEduGoodsKit}（含 {@code insertKitItems}）→ {@code EduGoodsKitMapper#insertEduGoodsKit} &amp; {@code EduGoodsKitItemMapper#batchInsertKitItems} → MySQL 表 {@code edu_goods_kit}、{@code edu_goods_kit_item}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，提示新增成功并刷新套装列表。</li>
     * </ul>
     *
     * @param eduGoodsKit 新增套装模版请求体（JSON），包含套装主属性（{@code kitName}、{@code kitCode}、{@code targetType}、{@code grade}、{@code subject}、{@code status} 等）以及可选的明细列表 {@code itemList}
     * @return {@link AjaxResult} 操作结果，主表插入行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('edu:kit:add')")
    @Log(title = "物资套装模版", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody EduGoodsKit eduGoodsKit)
    {
        // 由服务端登录会话注入创建人，避免信任前端传入的操作人字段
        eduGoodsKit.setCreateBy(getUsername());
        return toAjax(eduGoodsKitService.insertEduGoodsKit(eduGoodsKit));
    }

    /**
     * 修改教务物资套装模版及全量重建其明细物品列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从服务端登录态获取当前操作人写入 {@code updateBy}。</li>
     *   <li>调用 {@link IEduGoodsKitService#updateEduGoodsKit(EduGoodsKit)}：在单一事务内写入 {@code updateTime}，先按 {@code kitId} 物理清空原 {@code edu_goods_kit_item} 明细，再按本次提交的 {@code itemList} 重新批量写入明细，最后动态更新 {@code edu_goods_kit} 主表字段。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 封装主表更新行数并返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：下游 {@code EduGoodsKitServiceImpl#updateEduGoodsKit} 开启 {@code @Transactional(rollbackFor = Exception.class)}，确保「删旧明细 + 插新明细 + 更主表」原子提交，避免明细丢失。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:kit:edit')")}。</li>
     *   <li>操作日志：{@code @Log(title = "物资套装模版", businessType = BusinessType.UPDATE)}，记录修改审计。</li>
     *   <li>参数校验：未标注 {@code @Validated}，调用方必须提供合法的 {@code kitId} 及完整 {@code itemList}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>重要边界语义：</b>明细更新采用「先删后插」的全量覆盖模式，若调用方仅修改主表字段却未传 {@code itemList}（为 {@code null} 或空），会清空该套装原有全部明细；前端提交修改时务必携带完整明细数组。</li>
     *   <li>若 {@code kitId} 不存在，主表更新返回 0，{@code toAjax(0)} 返回失败响应；任一步骤异常则事务自动回滚并交由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/kit} ← {@code doupi-web-admin-react/src/api/edu/kit.ts#updateKit} ← {@code pages/edu/kit/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#getUsername()}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduGoodsKitController#edit} → {@code EduGoodsKitServiceImpl#updateEduGoodsKit} → {@code EduGoodsKitItemMapper#deleteItemsByKitId}、{@code EduGoodsKitItemMapper#batchInsertKitItems}、{@code EduGoodsKitMapper#updateEduGoodsKit} → MySQL 表 {@code edu_goods_kit_item}、{@code edu_goods_kit}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端关闭编辑窗口并刷新套装表格。</li>
     * </ul>
     *
     * @param eduGoodsKit 待修改的套装模版请求体（JSON），必须包含 {@code kitId} 与完整的 {@code itemList} 明细集合
     * @return {@link AjaxResult} 操作结果，主表更新行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('edu:kit:edit')")
    @Log(title = "物资套装模版", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody EduGoodsKit eduGoodsKit)
    {
        // 由服务端安全上下文覆写更新人，保障修改留痕准确可靠
        eduGoodsKit.setUpdateBy(getUsername());
        return toAjax(eduGoodsKitService.updateEduGoodsKit(eduGoodsKit));
    }

    /**
     * 批量逻辑删除物资套装模版。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收路径参数中以逗号分隔的套装主键数组 {@code kitIds}。</li>
     *   <li>调用 {@link IEduGoodsKitService#deleteEduGoodsKitByKitIds(Long[])}，在事务内执行主表 {@code UPDATE edu_goods_kit SET del_flag = '2' WHERE kit_id IN (...)} 逻辑删除。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 返回操作结果。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：下游 {@code EduGoodsKitServiceImpl#deleteEduGoodsKitByKitIds} 声明了 {@code @Transactional(rollbackFor = Exception.class)}。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:kit:remove')")}。</li>
     *   <li>操作日志：{@code @Log(title = "物资套装模版", businessType = BusinessType.DELETE)}，记录删除审计。</li>
     *   <li>参数校验：路径参数通过 Spring MVC 自动转为 {@code Long[]}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>仅对主表 {@code edu_goods_kit} 标记 {@code del_flag = '2'}，保留 {@code edu_goods_kit_item} 子表历史明细记录以便审计追溯；主表已隐藏后列表与详情接口均不再对外返回该套装。</li>
     *   <li>传入 ID 均不存在时返回失败响应；非数字路径参数将触发类型转换异常并由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/kit/{kitIds}} ← {@code doupi-web-admin-react/src/api/edu/kit.ts#delKit} ← {@code pages/edu/kit/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduGoodsKitController#remove} → {@code EduGoodsKitServiceImpl#deleteEduGoodsKitByKitIds} → {@code EduGoodsKitMapper#deleteEduGoodsKitByKitIds} → MySQL 表 {@code edu_goods_kit}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端提示删除成功并刷新套装列表。</li>
     * </ul>
     *
     * @param kitIds 待删除的套装主键 ID 数组（路径参数，多个 ID 以英文逗号分隔）
     * @return {@link AjaxResult} 操作结果，受影响行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('edu:kit:remove')")
    @Log(title = "物资套装模版", businessType = BusinessType.DELETE)
    @DeleteMapping("/{kitIds}")
    public AjaxResult remove(@PathVariable Long[] kitIds)
    {
        return toAjax(eduGoodsKitService.deleteEduGoodsKitByKitIds(kitIds));
    }

    /**
     * 按当前筛选条件导出教务物资套装模版列表为 Excel 文件。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>不开启分页，调用 {@link IEduGoodsKitService#selectEduGoodsKitList(EduGoodsKit)} 获取满足过滤条件的全部有效套装主记录。</li>
     *   <li>基于 {@link EduGoodsKit} 上的 {@code @Excel} 注解配置（含适用对象 {@code 1/2/3} 与状态 {@code 0/1} 字典翻译），通过 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} 将结果写入响应流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询并导出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:kit:export')")}。</li>
     *   <li>操作日志：{@code @Log(title = "物资套装模版", businessType = BusinessType.EXPORT)}，记录导出审计日志。</li>
     *   <li>参数校验：无 {@code @Validated}，过滤条件全部可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>仅导出套装主表信息（不含嵌套明细列表 {@code itemList}），已逻辑删除记录不会导出；无匹配数据时导出仅含表头的空白工作簿。</li>
     *   <li>数据库或输出流异常由全局异常处理机制捕获记录。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/kit/export} ← 管理后台物资套装模版页导出操作。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code EduGoodsKitController#export} → {@code EduGoodsKitServiceImpl#selectEduGoodsKitList} → {@code EduGoodsKitMapper#selectEduGoodsKitList} → MySQL 表 {@code edu_goods_kit}（子查询关联 {@code edu_goods_kit_item}）；结果写入 {@code HttpServletResponse}。</li>
     *   <li>返回流向：Excel 二进制流直接返回浏览器触发「物资套装数据」下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于设置下载响应头并输出 Excel 字节流
     * @param eduGoodsKit 导出筛选条件（字段含义同 {@link #list(EduGoodsKit)}，均可选）
     */
    @PreAuthorize("@ss.hasPermi('edu:kit:export')")
    @Log(title = "物资套装模版", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, EduGoodsKit eduGoodsKit)
    {
        // 导出不调用 startPage()，确保将当前筛选条件下的全部有效套装完整导出
        List<EduGoodsKit> list = eduGoodsKitService.selectEduGoodsKitList(eduGoodsKit);
        ExcelUtil<EduGoodsKit> util = new ExcelUtil<EduGoodsKit>(EduGoodsKit.class);
        util.exportExcel(response, list, "物资套装数据");
    }
}
