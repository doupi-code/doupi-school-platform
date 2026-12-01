package com.doupi.web.controller.edu;

import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.edu.domain.EduCelebration;
import com.doupi.edu.service.IEduCelebrationService;

/**
 * 提分喜报（提分光荣榜）REST 接口控制器。
 *
 * <p><b>所属分层：</b>Controller 层（表现层 / Web 接口层），隶属于 {@code doupi-admin} 启动与接口聚合模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 统一暴露校园「提分光荣榜 / 提分喜报」业务的 HTTP RESTful 接口（路由前缀 {@code /edu/celebration}），
 * 涵盖管理后台分页检索、校园大屏无分页全量滚动展示、全局及分批次提分统计指标汇总、考试批次列表查询、
 * 单条详情查询、单条新增/编辑（自动触发姓名脱敏、提分差值计算与荣誉标签推导）、批量删除、一键清空表数据、
 * 智能 Excel 成绩单导入、导入模板下载以及筛选结果导出。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link IEduCelebrationService}：教务提分喜报业务服务接口（实际实现位于 {@code doupi-edu} 模块 {@code EduCelebrationServiceImpl}）。</li>
 *   <li>{@link BaseController}：框架通用控制器基类，提供 PageHelper 分页启动（{@code startPage}）、分页表格封装（{@code getDataTable}）、统一响应包装（{@code success}/{@code toAjax}）及当前登录态用户名提取（{@code getUsername}）。</li>
 *   <li>{@link ExcelUtil}：基于 Apache POI 封装的导入模板生成与列表导出工具。</li>
 *   <li>Spring Security（{@code @PreAuthorize} + 权限校验 Bean {@code @ss}）：接口级 RBAC 权限控制。</li>
 *   <li>自定义日志注解 {@link Log}：由 AOP 切面异步记录写操作及导入/导出审计日志到系统操作日志表。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 服务于学校教务及行政人员维护高考/调考/月考提分成绩喜报，同时支撑校园荣誉大屏展示与宣传汇总；
 * 数据存储于 {@code edu_celebration} 表，并支持按考试届别批次（{@code batch_title}）分批管理与切换展示。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>管理后台前端（{@code doupi-web-admin-react/src/api/edu/celebration.ts}）：封装了 {@code listCelebration}、{@code getCelebrationSummary}、{@code getCelebrationBatches}、{@code getCelebration}、{@code addCelebration}、{@code updateCelebration}、{@code delCelebration}、{@code cleanCelebration}，主要由 {@code doupi-web-admin-react/src/pages/edu/celebration/index.tsx} 页面触发。</li>
 *       <li>管理后台导入导出直连（{@code doupi-web-admin-react/src/pages/edu/celebration/index.tsx}）：通过上传组件与浏览器下载直接请求 {@code /edu/celebration/importData}、{@code /edu/celebration/importTemplate}、{@code /edu/celebration/export}。</li>
 *       <li>已登录的大屏/全量查询调用方：可请求 {@code /edu/celebration/all}、{@code /edu/celebration/summary}、{@code /edu/celebration/batches}（注意未配置 {@code @Anonymous}，需携带有效登录认证凭据）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>业务层：{@code com.doupi.edu.service.IEduCelebrationService} → {@code com.doupi.edu.service.impl.EduCelebrationServiceImpl}。</li>
 *       <li>持久层：{@code com.doupi.edu.mapper.EduCelebrationMapper} 及其 XML 映射 {@code EduCelebrationMapper.xml}。</li>
 *       <li>数据表：{@code edu_celebration}（物理增删改查、聚合统计与 {@code truncate table} 清空）。</li>
 *       <li>框架横切依赖：PageHelper 分页拦截器、Spring Security 权限切面、{@code @Log} 操作日志切面、{@code GlobalExceptionHandler} 全局异常处理、{@link ExcelUtil} 响应流输出。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/edu/celebration")
public class EduCelebrationController extends BaseController
{
    /** 提分喜报核心业务服务，负责成绩喜报的 CRUD、聚合统计、批次分组及 Excel 智能解析入库 */
    @Autowired
    private IEduCelebrationService celebrationService;

    /**
     * 分页查询提分喜报列表（供管理后台表格检索使用）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()}，从当前 HTTP 请求参数（{@code pageNum}、{@code pageSize}、{@code orderByColumn}、{@code isAsc}）初始化 PageHelper 线程上下文。</li>
     *   <li>调用 {@link IEduCelebrationService#selectEduCelebrationList(EduCelebration)} 执行带动态条件过滤的列表查询（默认按提分降序、排序权重升序、主键降序排列）。</li>
     *   <li>调用父类 {@link BaseController#getDataTable(List)} 提取 PageInfo 总记录数并封装为标准分页结构 {@link TableDataInfo} 返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:celebration:list')")}，要求具备提分喜报列表查询权限。</li>
     *   <li>参数校验：未声明 {@code @Validated}/{@code @Valid}，通过 Spring MVC 查询参数绑定到实体对象，空字段在 MyBatis 动态 SQL 中自动忽略。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当查询参数全为空时，按默认分页参数返回全部状态记录（含停用记录，供后台管理维护）。</li>
     *   <li>{@code studentName} 条件同时模糊匹配真实姓名（{@code student_name}）与脱敏姓名（{@code masked_name}）。</li>
     *   <li>若权限不足抛出 Spring Security {@code AccessDeniedException}，或数据库异常抛出 {@code DataAccessException}，均由全局异常处理器捕获并转为标准错误响应。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/list} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#listCelebration} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#list} → {@code EduCelebrationServiceImpl#selectEduCelebrationList} → {@code EduCelebrationMapper#selectEduCelebrationList} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link TableDataInfo}（含 {@code code=200}、{@code msg}、{@code rows}、{@code total}）序列化为 JSON 返回前端表格组件渲染分页列表。</li>
     * </ul>
     *
     * @param eduCelebration 查询过滤条件对象（Spring MVC Query 参数绑定），支持 {@code studentName}（姓名/脱敏名模糊匹配）、{@code subject}（选科模糊匹配）、{@code batchTitle}（批次模糊匹配）、{@code status}（{@code "0"}正常/{@code "1"}停用精确匹配）、{@code tag}（荣誉标签精确匹配）；所有字段均可选
     * @return {@link TableDataInfo} 分页表格响应对象，{@code rows} 为当前页 {@link EduCelebration} 列表，{@code total} 为符合条件的总条数；无数据时 {@code rows} 为空列表、{@code total} 为 0
     */
    @PreAuthorize("@ss.hasPermi('edu:celebration:list')")
    @GetMapping("/list")
    public TableDataInfo list(EduCelebration eduCelebration)
    {
        // PageHelper 基于 ThreadLocal 仅拦截紧随其后的第一条 MyBatis 查询，因此必须在 service 查询前立即开启
        startPage();
        List<EduCelebration> list = celebrationService.selectEduCelebrationList(eduCelebration);
        return getDataTable(list);
    }

    /**
     * 查询全量正常状态的提分喜报列表（专供大屏全屏滚动展示，不分页）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>强制覆盖入参中的 {@code status} 字段为 {@code "0"}（正常/启用状态），屏蔽已停用的历史或异常喜报条目。</li>
     *   <li>在不开启 PageHelper 分页的前提下，直接调用 {@link IEduCelebrationService#selectEduCelebrationList(EduCelebration)} 拉取全部符合条件的记录。</li>
     *   <li>通过 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：未添加 {@code @PreAuthorize} 细粒度菜单权限，也未添加 {@code @Anonymous}，因此仍需通过登录认证（JWT），便于所有已登录角色打开展示视图。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 Spring MVC 绑定可选过滤参数。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>即使调用方显式传入 {@code status=1}，服务端也会强制改写为 {@code "0"}，确保展示端不泄露停用记录。</li>
     *   <li>若单批次数据量极大，本接口不做分页截断，直接返回完整列表；数据为空时返回 {@code data=[]}。</li>
     *   <li>未认证访问将被认证入口拦截返回 401；数据库异常交由全局异常处理器兜底。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/all} ← 大屏展示页或需一次性拉取全量启用名单的已认证前端客户端。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#all} → {@code EduCelebrationServiceImpl#selectEduCelebrationList} → {@code EduCelebrationMapper#selectEduCelebrationList} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code data} 为完整 {@code List<EduCelebration>}）返回前端用于全屏滚动渲染。</li>
     * </ul>
     *
     * @param eduCelebration 可选过滤条件（如 {@code batchTitle}、{@code subject}、{@code tag} 等）；其中 {@code status} 会被强制覆写为 {@code "0"}
     * @return {@link AjaxResult} 统一成功响应，{@code code=200}，{@code data} 为启用状态的 {@link EduCelebration} 全量列表（按提分降序排列）
     */
    @GetMapping("/all")
    public AjaxResult all(EduCelebration eduCelebration)
    {
        // 大屏与公开展示仅允许呈现启用状态（"0"=正常）记录，在此强制覆写以防止前端透传停用状态参数
        eduCelebration.setStatus("0");
        List<EduCelebration> list = celebrationService.selectEduCelebrationList(eduCelebration);
        return success(list);
    }

    /**
     * 获取提分喜报全局或指定考试批次的聚合统计指标。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收可选的考试届别批次参数 {@code batchTitle}。</li>
     *   <li>委托 {@link IEduCelebrationService#selectCelebrationSummary(String)} 对 {@code status='0'} 的有效记录执行 SQL 聚合计算，得出总人数、最高提分、平均提分、最高现考分及各高分段/百分子统计人数。</li>
     *   <li>将聚合结果 {@code Map<String, Object>} 包装进 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读聚合查询）。</li>
     *   <li>权限校验：未标注 {@code @PreAuthorize}，要求登录认证即可访问（方便管理页顶部统计卡与展示看板共用）。</li>
     *   <li>参数校验：{@code batchTitle} 通过 {@code @RequestParam(required = false)} 声明为可选，无额外注解校验。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>{@code batchTitle} 为 {@code null} 或空字符串时，统计范围扩展至全表所有正常状态（{@code status='0'}）记录；非空时按 {@code batch_title} 精确匹配。</li>
     *   <li>当无匹配记录时，SQL 使用 {@code coalesce(..., 0)} 兜底，保证数值型指标均返回 {@code 0} 而非 {@code null}，避免前端计算出现 NaN。</li>
     *   <li>数据库异常由全局异常处理器统一捕获并返回错误码。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/summary} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#getCelebrationSummary} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#summary} → {@code EduCelebrationServiceImpl#selectCelebrationSummary} → {@code EduCelebrationMapper#selectCelebrationSummary} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，驱动统计卡片展示（总人数、最高提分、平均提分、600+/550+/500+ 及提分 100+ 人数）。</li>
     * </ul>
     *
     * @param batchTitle 可选的考试届别/批次标题（精确匹配 {@code edu_celebration.batch_title}）；为空时统计全部正常记录
     * @return {@link AjaxResult} 统一成功响应，{@code data} 为包含以下键的统计 Map：{@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code maxAfterScore}、{@code countAbove600}、{@code countAbove550}、{@code countAbove500}、{@code countUpgradeOver100}
     */
    @GetMapping("/summary")
    public AjaxResult summary(@RequestParam(value = "batchTitle", required = false) String batchTitle)
    {
        Map<String, Object> summary = celebrationService.selectCelebrationSummary(batchTitle);
        return success(summary);
    }

    /**
     * 获取所有非空考试批次分组列表及各批次概要统计（用于前端下拉切换考试批次）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link IEduCelebrationService#selectCelebrationBatchList()} 按 {@code batch_title} 分组查询所有非空批次。</li>
     *   <li>每个批次附带人数、最高提分、平均提分与最近创建时间，并按最新创建时间及最大主键倒序排列。</li>
     *   <li>封装为 {@link AjaxResult} 返回前端。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读分组查询）。</li>
     *   <li>权限校验：无 {@code @PreAuthorize}，需登录认证访问。</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>SQL 自动过滤 {@code batch_title} 为 {@code NULL} 或纯空白字符的脏数据记录；若表中暂无有效批次，返回空集合 {@code []}。</li>
     *   <li>注意底层分组 SQL 未限制 {@code status='0'}，以便后台选择含历史/停用数据的全部批次进行维护。</li>
     *   <li>数据库查询异常由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/batches} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#getCelebrationBatches} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#batches} → {@code EduCelebrationServiceImpl#selectCelebrationBatchList} → {@code EduCelebrationMapper#selectCelebrationBatchList} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，填充考试批次筛选器及批次概览标签。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一成功响应，{@code data} 为 {@code List<Map<String, Object>>}，每项包含 {@code batchTitle}、{@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code latestTime}
     */
    @GetMapping("/batches")
    public AjaxResult batches()
    {
        return success(celebrationService.selectCelebrationBatchList());
    }

    /**
     * 根据主键 ID 查询单条提分喜报详细信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>通过路径变量绑定主键 {@code celebrationId}。</li>
     *   <li>调用 {@link IEduCelebrationService#selectEduCelebrationById(Long)} 按主键精确检索完整实体（含未脱敏的真实姓名、原始分、现考分、备注等）。</li>
     *   <li>封装为 {@link AjaxResult} 返回供编辑弹窗回显。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:celebration:list')")}，要求具备列表查看权限。</li>
     *   <li>参数校验：依赖 Spring MVC {@code @PathVariable} 类型转换（非数字路径会触发 {@code MethodArgumentTypeMismatchException}）。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code celebrationId} 对应的记录不存在，{@code data} 为 {@code null}，接口仍返回成功响应（由前端处理空态）。</li>
     *   <li>注意路径参数 {@code /{celebrationId}} 为单段路径匹配，Spring MVC 会优先匹配静态路径 {@code /list}、{@code /all}、{@code /summary}、{@code /batches}，不会发生路由冲突。</li>
     *   <li>路径无法解析为 {@code Long} 或权限不足时，由全局异常处理器捕获返回对应错误。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/celebration/{celebrationId}} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#getCelebration} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#getInfo} → {@code EduCelebrationServiceImpl#selectEduCelebrationById} → {@code EduCelebrationMapper#selectEduCelebrationById} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回管理后台编辑表单回填各字段值。</li>
     * </ul>
     *
     * @param celebrationId 提分喜报主键 ID（路径参数，非空正整数）
     * @return {@link AjaxResult} 统一成功响应，{@code data} 为对应的 {@link EduCelebration} 对象（查无记录时为 {@code null}）
     */
    @PreAuthorize("@ss.hasPermi('edu:celebration:list')")
    @GetMapping(value = "/{celebrationId}")
    public AjaxResult getInfo(@PathVariable("celebrationId") Long celebrationId)
    {
        return success(celebrationService.selectEduCelebrationById(celebrationId));
    }

    /**
     * 新增单条提分光荣榜学子记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从服务端安全上下文读取当前登录用户名并写入 {@code createBy}（防止前端伪造创建人）。</li>
     *   <li>调用 {@link IEduCelebrationService#insertEduCelebration(EduCelebration)}：Service 层在入库前自动补全脱敏姓名（若未显式传入）、自动计算提分差值（{@code afterScore - beforeScore}，若未传入）、按分数段与提分幅自动推导荣誉标签 {@code tag}（若未传入），并填充 {@code createTime}。</li>
     *   <li>执行数据库插入后，通过 {@link BaseController#toAjax(int)} 将影响行数转换为操作结果响应。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：Controller 与当前 Service 实现均未声明 {@code @Transactional}（单表 {@code INSERT} 依赖数据库单语句原子性）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:celebration:add,edu:celebration:list')")}，兼容未单独配置按钮级新增权限、仅授予模块列表权限的旧角色配置。</li>
     *   <li>操作日志：{@code @Log(title = "提分光荣榜", businessType = BusinessType.INSERT)}，由日志切面记录新增操作审计。</li>
     *   <li>参数校验：未加 {@code @Validated}，依赖 JSON 反序列化及数据库字段约束。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>请求体缺失或 JSON 格式非法会抛出 {@code HttpMessageNotReadableException}；未登录时 {@code getUsername()} 抛出 {@code ServiceException}。</li>
     *   <li>影响行数 {@code <= 0} 时 {@code toAjax} 返回错误状态响应；数据库约束违反（如必填列缺失）由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#addCelebration} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#getUsername()}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#add} → {@code EduCelebrationServiceImpl#insertEduCelebration}（内含 {@code maskName}/{@code computeTag}）→ {@code EduCelebrationMapper#insertEduCelebration} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult}（成功/失败状态码及提示）返回前端，触发表单关闭与列表刷新。</li>
     * </ul>
     *
     * @param eduCelebration 新增学子喜报请求体（JSON），核心字段包括 {@code studentName}、{@code subject}、{@code beforeScore}、{@code afterScore}、{@code batchTitle}、{@code status} 等；{@code maskedName}/{@code upgradeScore}/{@code tag} 可缺省由服务端自动推导
     * @return {@link AjaxResult} 操作结果，插入行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:celebration:add,edu:celebration:list')")
    @Log(title = "提分光荣榜", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody EduCelebration eduCelebration)
    {
        // 由服务端安全上下文注入创建人，杜绝客户端请求体篡改审计字段
        eduCelebration.setCreateBy(getUsername());
        return toAjax(celebrationService.insertEduCelebration(eduCelebration));
    }

    /**
     * 修改指定提分光荣榜学子记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从当前登录会话提取操作人用户名并覆盖 {@code updateBy}。</li>
     *   <li>调用 {@link IEduCelebrationService#updateEduCelebration(EduCelebration)}：若传入了 {@code studentName} 则重新生成脱敏姓名 {@code maskedName}；若 {@code upgradeScore} 为空且前后分齐全则自动重算提分值；若 {@code tag} 为空则自动重算荣誉标签；同时写入 {@code updateTime} 并按主键动态更新非空字段。</li>
     *   <li>使用 {@link BaseController#toAjax(int)} 封装更新结果返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（单表 {@code UPDATE} 依赖数据库单语句原子性）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:celebration:edit,edu:celebration:list')")}，兼容仅配置列表权限的管理员角色。</li>
     *   <li>操作日志：{@code @Log(title = "提分光荣榜", businessType = BusinessType.UPDATE)}，记录修改审计日志。</li>
     *   <li>参数校验：未加 {@code @Validated}，需调用方在请求体中携带有效主键 {@code celebrationId}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code celebrationId} 为空或对应记录不存在，数据库影响行数为 0，{@code toAjax(0)} 将返回操作失败响应。</li>
     *   <li>若请求体同时传入 {@code studentName} 与自定义 {@code maskedName}，Service 层会以 {@code maskName(studentName)} 覆写 {@code maskedName}。</li>
     *   <li>并发修改场景下未启用乐观锁版本号，遵循「后提交覆盖先提交」语义；异常由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/celebration} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#updateCelebration} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#getUsername()}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#edit} → {@code EduCelebrationServiceImpl#updateEduCelebration}（内含 {@code maskName}/{@code computeTag}）→ {@code EduCelebrationMapper#updateEduCelebration} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，提示保存结果并刷新表格及顶部汇总指标。</li>
     * </ul>
     *
     * @param eduCelebration 待更新的学子喜报实体（JSON），必须包含主键 {@code celebrationId} 及待修改字段
     * @return {@link AjaxResult} 操作结果，更新行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:celebration:edit,edu:celebration:list')")
    @Log(title = "提分光荣榜", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody EduCelebration eduCelebration)
    {
        // 由服务端登录态强制填充更新人，保证操作审计溯源可信
        eduCelebration.setUpdateBy(getUsername());
        return toAjax(celebrationService.updateEduCelebration(eduCelebration));
    }

    /**
     * 批量物理删除提分光荣榜学子记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收路径中以逗号分隔的主键数组 {@code celebrationIds}（如 {@code /edu/celebration/1,2,3}）。</li>
     *   <li>调用 {@link IEduCelebrationService#deleteEduCelebrationByIds(Long[])} 执行批量 {@code DELETE FROM edu_celebration WHERE celebration_id IN (...)} 物理删除。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 根据实际删除行数返回成功或失败响应。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（单条批量 {@code DELETE} SQL 具备原子性）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasAnyPermi('edu:celebration:remove,edu:celebration:list')")}。</li>
     *   <li>操作日志：{@code @Log(title = "提分光荣榜", businessType = BusinessType.DELETE)}，记录删除审计。</li>
     *   <li>参数校验：路径参数通过 Spring MVC 自动按逗号拆分并转为 {@code Long[]}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>本操作为不可逆物理删除（非软删除），若传入 ID 均不存在则影响行数为 0，返回失败响应。</li>
     *   <li>路径中包含非法非数字字符会抛出参数类型转换异常，由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/celebration/{celebrationIds}} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#delCelebration} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#remove} → {@code EduCelebrationServiceImpl#deleteEduCelebrationByIds} → {@code EduCelebrationMapper#deleteEduCelebrationByIds} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，驱动刷新列表、批次列表及统计指标。</li>
     * </ul>
     *
     * @param celebrationIds 待删除的提分喜报主键 ID 数组（路径参数，逗号分隔，至少 1 个合法 Long 值）
     * @return {@link AjaxResult} 操作结果，实际删除行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasAnyPermi('edu:celebration:remove,edu:celebration:list')")
    @Log(title = "提分光荣榜", businessType = BusinessType.DELETE)
    @DeleteMapping("/{celebrationIds}")
    public AjaxResult remove(@PathVariable Long[] celebrationIds)
    {
        return toAjax(celebrationService.deleteEduCelebrationByIds(celebrationIds));
    }

    /**
     * 一键清空提分光荣榜全表数据。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link IEduCelebrationService#cleanEduCelebration()}，底层执行 {@code truncate table edu_celebration} 高危截断操作，立即清除所有批次记录并重置自增主键。</li>
     *   <li>返回包含明确提示文案的 {@link AjaxResult} 成功响应。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（MySQL 中 {@code TRUNCATE TABLE} 属于 DDL，本身会隐式提交且无法回滚）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:celebration:list')")}。</li>
     *   <li>操作日志：{@code @Log(title = "提分光荣榜", businessType = BusinessType.CLEAN)}，记录清空审计日志。</li>
     *   <li>参数校验：无入参。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>即使表已为空，{@code TRUNCATE TABLE} 仍正常执行并返回成功消息（幂等）；但操作不可逆，前端需执行二次确认。</li>
     *   <li>若存在元数据锁争用或数据库权限不足（缺少 DROP 权限），将抛出数据库异常并由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/celebration/clean} ← {@code doupi-web-admin-react/src/api/edu/celebration.ts#cleanCelebration} ← {@code pages/edu/celebration/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#success(String)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#clean} → {@code EduCelebrationServiceImpl#cleanEduCelebration} → {@code EduCelebrationMapper#cleanEduCelebration} → MySQL 表 {@code edu_celebration}（{@code truncate table}）。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code msg="提分光荣榜数据已全部清空"}）返回前端弹窗提示并重置视图。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 成功响应，提示数据已全部清空
     */
    @PreAuthorize("@ss.hasPermi('edu:celebration:list')")
    @Log(title = "提分光荣榜", businessType = BusinessType.CLEAN)
    @DeleteMapping("/clean")
    public AjaxResult clean()
    {
        // 注意：底层映射执行 TRUNCATE TABLE，属于不可回滚的物理全表清空
        celebrationService.cleanEduCelebration();
        return success("提分光荣榜数据已全部清空");
    }

    /**
     * 上传并智能导入学生提分成绩 Excel 文件。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收前端 {@code multipart/form-data} 上传的 Excel 文件（{@code .xls}/{@code .xlsx}）、覆盖标志 {@code updateSupport} 与考试批次名称 {@code batchTitle}。</li>
     *   <li>获取文件输入流及当前登录用户名 {@code getUsername()}，交由 {@link IEduCelebrationService#importCelebration(java.io.InputStream, boolean, String, String)} 执行解析：自动探测表头列索引（姓名、选科、原始分、现考分、提分值），逐行清洗数值、自动脱敏姓名、计算提分差值、推导荣誉标签，并逐行插入数据库。</li>
     *   <li>将 Service 返回的导入成功统计消息包装为 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：Controller 与 Service 均未开启 {@code @Transactional}；解析阶段逐行独立 {@code INSERT}，若中途部分行报错，此前已成功写入的行不会回滚，最终会汇总失败明细并抛出 {@code ServiceException}。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:celebration:list')")}。</li>
     *   <li>操作日志：{@code @Log(title = "提分光荣榜", businessType = BusinessType.IMPORT)}，记录导入操作审计。</li>
     *   <li>参数校验：通过 {@code @RequestParam} 为 {@code updateSupport} 提供默认值 {@code false}、为 {@code batchTitle} 提供默认值 {@code "2026年高考提分光荣榜"}；未对 {@code file} 加 {@code @NotNull}，空文件将在 {@code file.getInputStream()} 或 POI 解析阶段抛出异常。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>空表、无有效成绩行、文件损坏或非 Excel 格式均会触发 {@code ServiceException} 或 {@code IOException}；部分行解析/写入失败时 Service 抛出包含逐行错误详情的 {@code ServiceException}，由全局异常处理器转换为可读错误提示返回前端。</li>
     *   <li>注意：{@code updateSupport} 参数当前透传至 Service 接口保留扩展兼容，{@code EduCelebrationServiceImpl#importCelebration} 内部目前固定按新增插入处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration/importData} ← {@code doupi-web-admin-react/src/pages/edu/celebration/index.tsx} 上传组件（{@code Upload action}）。</li>
     *   <li>内部依赖：{@link BaseController#getUsername()}、{@link BaseController#success(String)}、{@link MultipartFile#getInputStream()}。</li>
     *   <li>下游交互：{@code EduCelebrationController#importData} → {@code EduCelebrationServiceImpl#importCelebration}（Apache POI {@code WorkbookFactory} 解析）→ {@code EduCelebrationMapper#insertEduCelebration} → MySQL 表 {@code edu_celebration}。</li>
     *   <li>返回流向：{@link AjaxResult}（{@code msg} 含成功导入条数）返回前端导入弹窗提示结果并触发列表重载。</li>
     * </ul>
     *
     * @param file 上传的 Excel 成绩单文件（{@code multipart/form-data} 字段名 {@code file}，支持 {@code .xls}/{@code .xlsx}）
     * @param updateSupport 是否支持覆盖更新已有数据（默认 {@code false}，保留供后续按学生/批次覆盖扩展）
     * @param batchTitle 导入数据归属的考试届别/批次标题（默认 {@code "2026年高考提分光荣榜"}，为空时 Service 也会回退到该默认值）
     * @return {@link AjaxResult} 导入结果响应，成功时 {@code msg} 为导入条数汇总文案
     * @throws Exception 读取上传流 {@code IOException} 或 POI 解析/业务校验抛出的 {@code ServiceException} 等异常，统一交由全局异常处理器捕获
     */
    @Log(title = "提分光荣榜", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('edu:celebration:list')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file, 
                                 @RequestParam(value = "updateSupport", defaultValue = "false") boolean updateSupport,
                                 @RequestParam(value = "batchTitle", defaultValue = "2026年高考提分光荣榜") String batchTitle) throws Exception
    {
        // 直接传递输入流并由 Service 内部 try-with-resources 关闭 Workbook，避免在 Controller 层缓存大文件字节数组
        String message = celebrationService.importCelebration(file.getInputStream(), updateSupport, getUsername(), batchTitle);
        return success(message);
    }

    /**
     * 生成并下载提分成绩单 Excel 导入模板。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>基于 {@link EduCelebration} 实体类上声明的 {@code @Excel} 注解元信息构建 {@link ExcelUtil} 实例。</li>
     *   <li>调用 {@link ExcelUtil#importTemplateExcel(HttpServletResponse, String)} 生成仅含表头样式的空白工作簿并直接写入 HTTP 响应输出流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（纯内存生成模板，不访问数据库）。</li>
     *   <li>权限校验：未添加 {@code @PreAuthorize}，但需已登录认证（无 {@code @Anonymous}），允许具备后台访问权限的用户直接下载模板。</li>
     *   <li>参数校验：无业务入参。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>方法返回值为 {@code void}，二进制流直接通过 {@code HttpServletResponse} 写回，响应头自动设为 {@code application/vnd.openxmlformats-officedocument.spreadsheetml.sheet}。</li>
     *   <li>若客户端在下载过程中断开连接导致输出流写出失败，{@link ExcelUtil} 内部记录日志或抛出运行时异常交由全局异常处理器处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration/importTemplate} ← 管理后台模板下载触发入口。</li>
     *   <li>内部依赖：{@link ExcelUtil#importTemplateExcel(HttpServletResponse, String)}（基于 {@link EduCelebration} 的 {@code @Excel} 注解反射生成列头）。</li>
     *   <li>下游交互：无数据库交互，直接向 {@code HttpServletResponse} 输出 Excel 二进制文件流。</li>
     *   <li>返回流向：浏览器接收二进制流并触发「提分成绩导入模板」Excel 文件下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于设置文件下载响应头并写出 Excel 模板字节流
     */
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<EduCelebration> util = new ExcelUtil<EduCelebration>(EduCelebration.class);
        util.importTemplateExcel(response, "提分成绩导入模板");
    }

    /**
     * 按当前筛选条件导出提分光荣榜名单为 Excel 文件。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>不启用分页，直接调用 {@link IEduCelebrationService#selectEduCelebrationList(EduCelebration)} 查询满足条件的全部提分记录。</li>
     *   <li>利用 {@link ExcelUtil} 读取 {@link EduCelebration} 字段上的 {@code @Excel} 注解（含状态字典翻译 {@code 0=正常,1=停用}），将数据渲染为工作簿写入响应流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询并导出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:celebration:list')")}。</li>
     *   <li>操作日志：{@code @Log(title = "提分光荣榜", businessType = BusinessType.EXPORT)}，记录数据导出审计日志（防止学生成绩数据未留痕外流）。</li>
     *   <li>参数校验：无 {@code @Validated}，所有筛选条件均可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>导出结果包含真实姓名 {@code studentName} 与脱敏姓名 {@code maskedName}，需依托权限校验与导出日志做好数据管控。</li>
     *   <li>无匹配数据时仍正常导出仅含表头的空 Excel 文件；数据库或流写出异常由全局异常处理器兜底。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/celebration/export} ← {@code doupi-web-admin-react/src/pages/edu/celebration/index.tsx} 导出操作。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code EduCelebrationController#export} → {@code EduCelebrationServiceImpl#selectEduCelebrationList} → {@code EduCelebrationMapper#selectEduCelebrationList} → MySQL 表 {@code edu_celebration}；结果写入 {@code HttpServletResponse}。</li>
     *   <li>返回流向：二进制 Excel 文件流直接返回浏览器触发「提分光荣榜名单」下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于输出导出的 Excel 文件流
     * @param eduCelebration 导出过滤条件（与 {@link #list(EduCelebration)} 字段一致，可选）
     */
    @PreAuthorize("@ss.hasPermi('edu:celebration:list')")
    @Log(title = "提分光荣榜", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, EduCelebration eduCelebration)
    {
        // 导出不调用 startPage()，确保将当前筛选条件下的全量记录一次性写出到 Excel
        List<EduCelebration> list = celebrationService.selectEduCelebrationList(eduCelebration);
        ExcelUtil<EduCelebration> util = new ExcelUtil<EduCelebration>(EduCelebration.class);
        util.exportExcel(response, list, "提分光荣榜名单");
    }
}
