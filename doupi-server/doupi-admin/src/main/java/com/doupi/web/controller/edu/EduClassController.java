package com.doupi.web.controller.edu;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.enums.BusinessType;
import com.doupi.edu.domain.EduClass;
import com.doupi.edu.service.IEduClassService;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.common.core.page.TableDataInfo;

/**
 * 班级档案 REST 接口控制器。
 *
 * <p><b>所属分层：</b>Controller 层（表现层 / Web 接口层），隶属于 {@code doupi-admin} 启动与接口聚合模块。</p>
 *
 * <p><b>核心职责与功能定位：</b><br>
 * 统一暴露学校「班级基础档案」管理接口（路由前缀 {@code /edu/class}），提供班级分页列表查询、
 * 班级档案 Excel 导出、单条班级详情查询、新增班级（含同年级班级名称唯一性校验）、修改班级信息以及批量逻辑删除能力。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link IEduClassService}：班级档案业务服务接口（实际实现位于 {@code doupi-edu} 模块 {@code EduClassServiceImpl}）。</li>
 *   <li>{@link BaseController}：通用控制器基类，提供 PageHelper 分页控制（{@code startPage}/{@code getDataTable}）与统一响应封装（{@code success}/{@code toAjax}）。</li>
 *   <li>{@link ExcelUtil}：基于 Apache POI 封装的列表导出工具，依据 {@link EduClass} 上的 {@code @Excel} 注解生成工作表。</li>
 *   <li>Spring Security（{@code @PreAuthorize} + {@code @ss.hasPermi}）：按钮级细粒度权限鉴权。</li>
 *   <li>自定义日志注解 {@link Log}：通过 AOP 切面异步采集新增、修改、删除及导出操作审计日志。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 作为校园教务与行政办公的基础主数据接口，除直接支撑「班级档案管理」菜单维护外，还被教材领料、领料报表、
 * 教务记录、教师管理、出库管理与系统用户管理等多个业务模块广泛调用，用于加载全校有效班级列表下拉选项及班级人数/班主任基础信息。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>管理后台前端 API 封装（{@code doupi-web-admin-react/src/api/edu/class.ts}）：提供 {@code listClass}、{@code getClass}、{@code addClass}、{@code updateClass}、{@code delClass}。</li>
 *       <li>完整维护页：{@code doupi-web-admin-react/src/pages/edu/class/index.tsx}（班级档案增删改查及导出）。</li>
 *       <li>跨模块下拉/关联引用页（调用 {@code listClass}）：{@code pages/edu/material/index.tsx}、{@code pages/edu/material/report/index.tsx}、{@code pages/edu/record/index.tsx}、{@code pages/edu/teacher/index.tsx}、{@code pages/stock/out/index.tsx}、{@code pages/system/user/index.tsx}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>业务层：{@code com.doupi.edu.service.IEduClassService} → {@code com.doupi.edu.service.impl.EduClassServiceImpl}。</li>
 *       <li>持久层：{@code com.doupi.edu.mapper.EduClassMapper} 及其 XML 映射 {@code EduClassMapper.xml}。</li>
 *       <li>数据表：{@code edu_class}（查询固定过滤 {@code del_flag = '0'}，删除为将 {@code del_flag} 置为 {@code '2'} 的逻辑删除）。</li>
 *       <li>框架横切依赖：PageHelper 分页插件、Spring Security 权限切面、{@code @Log} 审计切面、{@code GlobalExceptionHandler} 全局异常处理、{@link ExcelUtil} 响应流导出。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@RestController
@RequestMapping("/edu/class")
public class EduClassController extends BaseController
{
    /** 班级档案业务服务，负责班级主数据的增删改查及同年级重名校验 */
    @Autowired
    private IEduClassService eduClassService;

    /**
     * 分页查询有效班级档案列表。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用父类 {@link BaseController#startPage()}，根据请求中的分页与排序参数初始化 PageHelper 线程上下文。</li>
     *   <li>调用 {@link IEduClassService#selectEduClassList(EduClass)} 查询未逻辑删除（{@code del_flag = '0'}）且满足动态过滤条件的班级列表。</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 封装包含总记录数 {@code total} 与当前页集合 {@code rows} 的 {@link TableDataInfo}。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:class:list')")}，要求具备班级列表查询权限。</li>
     *   <li>参数校验：未加 {@code @Validated}/{@code @Valid}，查询条件全部可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当调用方未传分页参数（例如其他业务页拉取班级下拉选项）时，PageHelper 将按框架默认分页配置或全量策略处理，需注意跨模块下拉调用时的 {@code pageSize} 参数传入。</li>
     *   <li>已逻辑删除的班级（{@code del_flag = '2'}）不会出现在结果中；无匹配数据时 {@code rows} 为空集合、{@code total=0}。</li>
     *   <li>权限不足或数据库异常由全局异常处理器捕获并返回规范错误码。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/class/list} ← {@code doupi-web-admin-react/src/api/edu/class.ts#listClass} ← 班级管理页及领料/报表/教务记录/教师/出库/用户管理页。</li>
     *   <li>内部依赖：{@link BaseController#startPage()}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code EduClassController#list} → {@code EduClassServiceImpl#selectEduClassList} → {@code EduClassMapper#selectEduClassList} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 返回前端，用于表格分页渲染或下拉选择框数据源填充。</li>
     * </ul>
     *
     * @param eduClass 查询过滤条件（Query 参数绑定），支持 {@code grade}（年级精确匹配）、{@code className}（班级名称模糊匹配）、{@code studentNum}（班级人数精确匹配）、{@code headTeacher}（班主任姓名模糊匹配）；均可选
     * @return {@link TableDataInfo} 分页结果对象，{@code rows} 为 {@link EduClass} 集合，{@code total} 为总条数
     */
    @PreAuthorize("@ss.hasPermi('edu:class:list')")
    @GetMapping("/list")
    public TableDataInfo list(EduClass eduClass)
    {
        // PageHelper 通过 ThreadLocal 拦截紧邻的第一条查询 SQL，避免影响后续其他查询
        startPage();
        List<EduClass> list = eduClassService.selectEduClassList(eduClass);
        return getDataTable(list);
    }

    /**
     * 按当前筛选条件导出班级档案数据为 Excel 文件。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>不开启分页，直接调用 {@link IEduClassService#selectEduClassList(EduClass)} 拉取满足条件的全部有效班级记录。</li>
     *   <li>通过 {@link ExcelUtil} 解析 {@link EduClass} 上标注 {@code @Excel} 的列（年级、班级名称、班级人数、班主任），生成 Excel 并直接写入 HTTP 响应输出流。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询并导出）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:class:export')")}。</li>
     *   <li>操作日志：{@code @Log(title = "班级档案", businessType = BusinessType.EXPORT)}，记录导出审计日志。</li>
     *   <li>参数校验：无 {@code @Validated}，过滤条件全部可选。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>无匹配记录时正常导出仅含表头的空工作簿；已逻辑删除班级不会导出。</li>
     *   <li>数据库异常或客户端断开导致写流异常时，由框架异常机制记录并处理。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/class/export} ← 管理后台班级档案页导出操作。</li>
     *   <li>内部依赖：{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code EduClassController#export} → {@code EduClassServiceImpl#selectEduClassList} → {@code EduClassMapper#selectEduClassList} → MySQL 表 {@code edu_class}；结果输出至 {@code HttpServletResponse}。</li>
     *   <li>返回流向：Excel 二进制响应流返回浏览器触发「班级档案数据」下载。</li>
     * </ul>
     *
     * @param response HTTP 响应对象，用于写入导出文件头与 Excel 二进制内容
     * @param eduClass 导出筛选条件（字段含义同 {@link #list(EduClass)}，均可选）
     */
    @PreAuthorize("@ss.hasPermi('edu:class:export')")
    @Log(title = "班级档案", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, EduClass eduClass)
    {
        // 导出场景故意不调用 startPage()，确保筛选结果完整导出而非仅导出当前页
        List<EduClass> list = eduClassService.selectEduClassList(eduClass);
        ExcelUtil<EduClass> util = new ExcelUtil<EduClass>(EduClass.class);
        util.exportExcel(response, list, "班级档案数据");
    }

    /**
     * 根据班级主键 ID 获取单个班级档案详细信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>从路径变量提取班级主键 {@code classId}。</li>
     *   <li>调用 {@link IEduClassService#selectEduClassByClassId(Long)} 按主键精确检索班级记录。</li>
     *   <li>使用 {@link BaseController#success(Object)} 包装返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:class:query')")}。</li>
     *   <li>参数校验：依赖 Spring MVC {@code @PathVariable} 将路径段解析为 {@code Long}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>注意底层 {@code selectEduClassByClassId} SQL 仅按 {@code class_id} 主键过滤，未额外限制 {@code del_flag = '0'}，若传入已删除班级 ID 仍可能返回历史快照；ID 不存在时 {@code data} 为 {@code null}。</li>
     *   <li>非数字路径参数会触发 {@code MethodArgumentTypeMismatchException}，由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/class/{classId}} ← {@code doupi-web-admin-react/src/api/edu/class.ts#getClass} ← {@code pages/edu/class/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code EduClassController#getInfo} → {@code EduClassServiceImpl#selectEduClassByClassId} → {@code EduClassMapper#selectEduClassByClassId} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回管理后台编辑弹窗回显班级属性。</li>
     * </ul>
     *
     * @param classId 班级档案主键 ID（路径参数，非空正整数）
     * @return {@link AjaxResult} 成功响应，{@code data} 为对应的 {@link EduClass} 实体（不存在时为 {@code null}）
     */
    @PreAuthorize("@ss.hasPermi('edu:class:query')")
    @GetMapping(value = "/{classId}")
    public AjaxResult getInfo(@PathVariable("classId") Long classId)
    {
        return success(eduClassService.selectEduClassByClassId(classId));
    }

    /**
     * 新增班级档案记录。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>接收前端 JSON 请求体并反序列化为 {@link EduClass}。</li>
     *   <li>调用 {@link IEduClassService#insertEduClass(EduClass)}：先校验同年级下班级名称是否冲突（{@code checkGradeClassNameUnique}），再默认设置 {@code delFlag="0"} 与当前服务器时间 {@code createTime}，最后执行插入并回填自增主键 {@code classId}。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 将受影响行数转换为标准操作结果返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：Controller 与 Service 均未标注 {@code @Transactional}（校验查询 + 单条插入，未开启显式事务）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:class:add')")}。</li>
     *   <li>操作日志：{@code @Log(title = "班级档案", businessType = BusinessType.INSERT)}，记录新增审计。</li>
     *   <li>参数校验：未加 {@code @Validated}，业务层通过 {@code checkGradeClassNameUnique} 进行重名校验。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>当同一 {@code grade} 下已存在同名（模糊匹配结果中存在其他 {@code classId}）有效班级时，Service 抛出 {@code ServiceException}，由全局异常处理器转为业务错误提示返回前端。</li>
     *   <li>注意：由于同年级唯一性检查基于先查后插且未加分布式锁/表级唯一索引，极端并发下可能产生竞态，需配合数据库约束防护。</li>
     *   <li>Controller 未自动填充 {@code createBy}，若调用方未传则该列保持空或默认值。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/class} ← {@code doupi-web-admin-react/src/api/edu/class.ts#addClass} ← {@code pages/edu/class/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduClassController#add} → {@code EduClassServiceImpl#insertEduClass}（内含 {@code checkGradeClassNameUnique}）→ {@code EduClassMapper#selectEduClassList} &amp; {@code EduClassMapper#insertEduClass} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端，提示保存成功或重名失败并刷新班级列表。</li>
     * </ul>
     *
     * @param eduClass 新增班级档案请求体（JSON），主要字段包含 {@code grade}、{@code className}、{@code studentNum}、{@code headTeacherId}、{@code headTeacher}
     * @return {@link AjaxResult} 操作结果，插入行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('edu:class:add')")
    @Log(title = "班级档案", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody EduClass eduClass)
    {
        return toAjax(eduClassService.insertEduClass(eduClass));
    }

    /**
     * 修改班级档案信息。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>反序列化前端提交的班级修改请求体 {@link EduClass}（需包含 {@code classId}）。</li>
     *   <li>调用 {@link IEduClassService#updateEduClass(EduClass)}：校验同年级下是否与其他有效班级重名（排除自身 {@code classId}），写入 {@code updateTime}，并按主键动态更新非空列。</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装更新结果返回。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：Controller 与 Service 均未标注 {@code @Transactional}（重名查询 + 单表更新）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:class:edit')")}。</li>
     *   <li>操作日志：{@code @Log(title = "班级档案", businessType = BusinessType.UPDATE)}，记录修改审计。</li>
     *   <li>参数校验：未加 {@code @Validated}，依赖 Service 重名校验及主键条件。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若修改后的 {@code grade + className} 与同年级其他有效班级冲突，Service 抛出 {@code ServiceException} 阻断更新。</li>
     *   <li>若 {@code classId} 不存在或未传入，数据库影响行数为 0，{@code toAjax(0)} 返回失败响应。</li>
     *   <li>高并发更新无乐观锁版本字段，采用后写覆盖策略；异常交由全局异常处理器统一封装。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/class} ← {@code doupi-web-admin-react/src/api/edu/class.ts#updateClass} ← {@code pages/edu/class/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduClassController#edit} → {@code EduClassServiceImpl#updateEduClass}（内含 {@code checkGradeClassNameUnique}）→ {@code EduClassMapper#selectEduClassList} &amp; {@code EduClassMapper#updateEduClass} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端关闭编辑弹窗并刷新表格数据。</li>
     * </ul>
     *
     * @param eduClass 待修改的班级档案请求体（JSON），必须携带 {@code classId} 及需更新的业务字段
     * @return {@link AjaxResult} 操作结果，更新行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('edu:class:edit')")
    @Log(title = "班级档案", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody EduClass eduClass)
    {
        return toAjax(eduClassService.updateEduClass(eduClass));
    }

    /**
     * 批量逻辑删除班级档案。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>解析路径参数中逗号分隔的班级主键数组 {@code classIds}。</li>
     *   <li>调用 {@link IEduClassService#deleteEduClassByClassIds(Long[])}，底层执行 {@code UPDATE edu_class SET del_flag = '2' WHERE class_id IN (...)} 逻辑删除，保留历史外键/业务记录引用完整性。</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 根据更新行数返回操作结果。</li>
     * </ol>
     *
     * <p><b>横切属性说明：</b></p>
     * <ul>
     *   <li>事务：无 {@code @Transactional}（单条批量 {@code UPDATE} 语句原子执行）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('edu:class:remove')")}。</li>
     *   <li>操作日志：{@code @Log(title = "班级档案", businessType = BusinessType.DELETE)}，记录删除审计。</li>
     *   <li>参数校验：由 Spring MVC 按逗号拆分路径参数绑定为 {@code Long[]}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>采用软删除（{@code del_flag = '2'}）而非物理删除，防止领料、出库或教务记录关联的历史班级 ID 悬空。</li>
     *   <li>若传入的主键均不存在，影响行数为 0，返回失败响应；重复删除同一主键由于 SQL 未限定 {@code and del_flag = '0'}，仍会匹配该行并返回成功。</li>
     *   <li>路径包含非数字字符时触发参数类型转换异常，由全局异常处理器捕获。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/class/{classIds}} ← {@code doupi-web-admin-react/src/api/edu/class.ts#delClass} ← {@code pages/edu/class/index.tsx}。</li>
     *   <li>内部依赖：{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code EduClassController#remove} → {@code EduClassServiceImpl#deleteEduClassByClassIds} → {@code EduClassMapper#deleteEduClassByClassIds} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：{@link AjaxResult} 返回前端提示删除结果并重新加载班级列表。</li>
     * </ul>
     *
     * @param classIds 待删除的班级主键 ID 数组（路径参数，多个以英文逗号分隔）
     * @return {@link AjaxResult} 操作结果，受影响行数大于 0 返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('edu:class:remove')")
    @Log(title = "班级档案", businessType = BusinessType.DELETE)
	@DeleteMapping("/{classIds}")
    public AjaxResult remove(@PathVariable Long[] classIds)
    {
        return toAjax(eduClassService.deleteEduClassByClassIds(classIds));
    }
}
