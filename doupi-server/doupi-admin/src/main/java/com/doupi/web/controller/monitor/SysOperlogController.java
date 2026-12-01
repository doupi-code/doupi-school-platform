package com.doupi.web.controller.monitor;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.system.domain.SysOperLog;
import com.doupi.system.service.ISysOperLogService;

/**
 * 系统操作日志记录控制器
 * <p>
 * 所属模块与分层：位于 {@code doupi-admin} 模块的 {@code Controller} 层（表现层），继承通用基类 {@link BaseController}，隶属系统监控（Monitor）与操作审计子域。
 * </p>
 * <p>
 * 核心职责与功能定位：
 * 对外提供后台操作审计日志的分页条件查询、Excel 导出、批量删除及全表清空接口，用于统一检索与维护由 {@code @Log} 注解配合 {@code LogAspect} 切面自动采集的各业务模块操作记录。
 * </p>
 * <p>
 * 核心依赖：
 * - 业务服务层：{@link ISysOperLogService}（实现类 {@code SysOperLogServiceImpl}，负责 {@code sys_oper_log} 表的查询、批量删除与清空）；
 * - 通用控制与分页能力：{@link BaseController}（提供基于 PageHelper 的 {@code startPage()} / {@code getDataTable()}，以及 {@code toAjax()} / {@code success()} 统一响应构造）；
 * - 导出与审计组件：{@link ExcelUtil}（Apache POI 导出工具）、{@link Log}（配合 {@code LogAspect} 异步记录对操作日志本身的导出/删除/清空审计行为）、{@link PreAuthorize}（Spring Security 权限校验）。
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 服务于校园办公平台管理后台的“系统管理/日志管理 -> 操作日志”页面，供系统管理员与安全审计员按操作模块、操作人员、业务类型、操作 IP、执行状态及时间区间排查后台变更轨迹、导出合规审计台账及维护历史日志容量。
 * </p>
 * <p>
 * 【调用总览】
 * - 上游调用方：
 *   1. 管理后台前端 API 封装：{@code doupi-web-admin-react/src/api/monitor/operlog.ts}（{@code listOperlog}、{@code delOperlog}、{@code cleanOperlog}）；
 *   2. 管理后台前端页面：{@code doupi-web-admin-react/src/pages/monitor/operlog/index.tsx}（操作日志管理页）；{@code POST /monitor/operlog/export} 作为后端标准导出端点供后台下载调用；
 *   3. 框架切面：Spring Security {@code @PreAuthorize} 权限切面与 {@code LogAspect}（拦截标注 {@link Log} 的方法，在方法执行完毕后异步写入新的审计记录至 {@code sys_oper_log}）。
 * - 下游依赖关系：
 *   1. {@link ISysOperLogService} -> {@code SysOperLogServiceImpl} -> {@code SysOperLogMapper} -> MySQL 表 {@code sys_oper_log}；
 *   2. {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} -> 直接向 {@link HttpServletResponse} 输出 XLSX 文件流。
 * </p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/monitor/operlog")
public class SysOperlogController extends BaseController
{
    /**
     * 操作日志业务服务，负责操作日志的条件检索、批量删除与全表清空。
     */
    @Autowired
    private ISysOperLogService operLogService;

    /**
     * 分页条件查询系统操作日志列表（对应接口：{@code GET /monitor/operlog/list}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 调用父类 {@link BaseController#startPage()} 从当前请求上下文解析分页与排序参数并绑定到 PageHelper 线程局部变量；
     * 2. 调用 {@link ISysOperLogService#selectOperLogList(SysOperLog)} 执行多条件检索（支持 {@code operIp}/{@code title}/{@code operName} 模糊匹配、{@code businessType} 精确匹配、{@code businessTypes} 多选 {@code IN} 匹配、{@code status} 状态匹配及 {@code params.beginTime}/{@code params.endTime} 操作时间区间过滤，默认按 {@code oper_id desc} 倒序）；
     * 3. 调用父类 {@link BaseController#getDataTable(List)} 封装总条数与当前页记录为 {@link TableDataInfo} 返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：纯只读查询，无 {@code @Transactional}；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:operlog:list')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code operLog} 由 Spring MVC 查询参数自动绑定，各筛选字段均可选。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - {@code startPage()} 与紧随其后的首条 MyBatis 查询强绑定，避免在两者间插入额外查询以免分页失效；
     * - 查询无匹配数据时返回 {@code code=200}、{@code total=0}、{@code rows=[]}；
     * - 数据库查询异常时抛出 {@code DataAccessException}，由全局异常处理器统一捕获并返回错误响应。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/operlog/index.tsx} -> {@code api/monitor/operlog.ts#listOperlog(query)} -> {@code GET /monitor/operlog/list}；
     * - 内部依赖：{@link BaseController#startPage()}、{@link ISysOperLogService#selectOperLogList(SysOperLog)}、{@link BaseController#getDataTable(List)}；
     * - 下游交互：{@code SysOperlogController.list} -> {@code SysOperLogServiceImpl.selectOperLogList} -> {@code SysOperLogMapper.selectOperLogList} -> MySQL 表 {@code sys_oper_log}（{@code SELECT}）；
     * - 返回流向：返回 {@link TableDataInfo}（含 {@code code}、{@code msg}、{@code total}、{@code rows}），前端表格据此渲染操作日志分页数据及详情弹窗内容。
     * </p>
     *
     * @param operLog 操作日志查询条件对象（可选过滤字段：{@code title} 模块标题、{@code operName} 操作人员、{@code operIp} 操作 IP、{@code businessType} 单一业务类型、{@code businessTypes} 业务类型数组、{@code status} 操作状态 {@code 0}正常/{@code 1}异常、以及 {@code params.beginTime}/{@code params.endTime} 时间区间）
     * @return {@link TableDataInfo} 分页表格响应对象，包含状态码 {@code code=200}、提示 {@code msg="查询成功"}、总记录数 {@code total} 与当前页 {@code List<SysOperLog>} 列表 {@code rows}
     */
    @PreAuthorize("@ss.hasPermi('monitor:operlog:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysOperLog operLog)
    {
        // 开启 PageHelper 线程级分页，紧随其后的 selectOperLogList 查询将被自动改写为分页 SQL 与 COUNT 查询
        startPage();
        List<SysOperLog> list = operLogService.selectOperLogList(operLog);
        // 封装为包含 total 与 rows 的统一表格分页响应对象
        return getDataTable(list);
    }

    /**
     * 按查询条件导出系统操作日志为 Excel 文件流（对应接口：{@code POST /monitor/operlog/export}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 不启用分页，调用 {@link ISysOperLogService#selectOperLogList(SysOperLog)} 拉取满足筛选条件的全量操作日志；
     * 2. 实例化 {@link ExcelUtil}，依据 {@link SysOperLog} 字段上的 {@code @Excel} 注解自动完成列映射（含业务类型、操作类别、执行状态等字典文案转换，消耗时间毫秒后缀及时间格式化）；
     * 3. 调用 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} 将工作表名为“操作日志”的 XLSX 文件二进制流写入 HTTP 响应输出流。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：纯只读查询导出，无 {@code @Transactional}；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:operlog:export')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，过滤条件由请求参数绑定至 {@code operLog}；
     * - 操作审计：标注 {@code @Log(title = "操作日志", businessType = BusinessType.EXPORT)}，由 {@code LogAspect} 异步记录本次导出审计行为至 {@code sys_oper_log}。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 当无匹配记录时仍正常写出仅含表头的合法 Excel 文件；
     * - 全量导出大时间跨度操作日志（单行含请求参数与返回 JSON 文本）时需注意 JVM 堆内存开销；
     * - {@link ExcelUtil#exportExcel(HttpServletResponse)} 内部捕获写出异常并打印错误日志后静默关闭工作簿；数据库查询阶段异常则向上抛出并被 {@code LogAspect} 与全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台导出下载请求 -> {@code POST /monitor/operlog/export}（由 {@code LogAspect} 记录导出审计日志）；
     * - 内部依赖：{@link ISysOperLogService#selectOperLogList(SysOperLog)}、{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}；
     * - 下游交互：{@code SysOperlogController.export} -> {@code SysOperLogServiceImpl.selectOperLogList} -> {@code SysOperLogMapper.selectOperLogList} -> MySQL 表 {@code sys_oper_log}（{@code SELECT}）；同时 {@code LogAspect} 异步写入 {@code sys_oper_log}；
     * - 返回流向：无 Java 返回值（{@code void}），生成的 XLSX 二进制流直接写入 {@link HttpServletResponse} 输出流供浏览器下载保存。
     * </p>
     *
     * @param response Servlet HTTP 响应对象，用于设置 Excel 响应头并写出 XLSX 二进制流
     * @param operLog  操作日志导出筛选条件对象（字段约束同 {@link #list(SysOperLog)}，为空对象时导出全量）
     */
    @Log(title = "操作日志", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('monitor:operlog:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysOperLog operLog)
    {
        // 导出不走分页，按筛选条件全量查询以保证导出的审计记录完整
        List<SysOperLog> list = operLogService.selectOperLogList(operLog);
        ExcelUtil<SysOperLog> util = new ExcelUtil<SysOperLog>(SysOperLog.class);
        // 直接向 HTTP 响应流输出工作表名为“操作日志”的 XLSX 表格文件
        util.exportExcel(response, list, "操作日志");
    }

    /**
     * 按日志主键数组批量删除系统操作日志（对应接口：{@code DELETE /monitor/operlog/{operIds}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 接收路径变量中自动拆分的 {@code Long[]} 操作日志主键数组 {@code operIds}；
     * 2. 调用 {@link ISysOperLogService#deleteOperLogByIds(Long[])} 执行物理批量删除；
     * 3. 通过父类 {@link BaseController#toAjax(int)} 将实际删除行数转换为标准响应返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：Controller 与 Service 均未声明 {@code @Transactional}，单条 {@code DELETE ... WHERE oper_id IN (...)} 语句由数据库保障语句级原子性；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:operlog:remove')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code operIds} 经由路径参数类型转换（非法非数字路径将触发 {@code MethodArgumentTypeMismatchException}）；
     * - 操作审计：标注 {@code @Log(title = "操作日志", businessType = BusinessType.DELETE)}，方法执行完成后 {@code LogAspect} 会向 {@code sys_oper_log} 异步追加一条本次删除操作的审计日志。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 若待删 ID 均不存在或已被并发删除，删除行数为 {@code 0}，{@link BaseController#toAjax(int)} 返回失败响应（{@code code=500}）；
     * - 物理删除不可恢复；若发生数据库异常则向上抛出，由 {@code LogAspect#doAfterThrowing} 记录异常日志并由全局异常处理器响应。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/operlog/index.tsx} -> {@code api/monitor/operlog.ts#delOperlog(operId)} -> {@code DELETE /monitor/operlog/{operIds}}；
     * - 内部依赖：{@link ISysOperLogService#deleteOperLogByIds(Long[])}、{@link BaseController#toAjax(int)}；
     * - 下游交互：{@code SysOperlogController.remove} -> {@code SysOperLogServiceImpl.deleteOperLogByIds} -> {@code SysOperLogMapper.deleteOperLogByIds} -> MySQL 表 {@code sys_oper_log}（{@code DELETE}）；方法返回后 {@code LogAspect} 异步向 {@code sys_oper_log} 写入本次删除审计记录；
     * - 返回流向：返回 {@link AjaxResult}，前端据此提示删除结果并重新拉取操作日志列表。
     * </p>
     *
     * @param operIds 待删除的操作日志主键 ID 数组（非空正整数数组，路径支持单 ID 或逗号分隔多 ID，如 {@code /1001,1002}）
     * @return {@link AjaxResult} 统一响应对象，实际删除行数 {@code > 0} 时返回成功，否则返回失败
     */
    @Log(title = "操作日志", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('monitor:operlog:remove')")
    @DeleteMapping("/{operIds}")
    public AjaxResult remove(@PathVariable Long[] operIds)
    {
        // 根据受影响行数封装返回结果（>0 成功，<=0 失败）
        return toAjax(operLogService.deleteOperLogByIds(operIds));
    }

    /**
     * 清空系统操作日志全表数据（对应接口：{@code DELETE /monitor/operlog/clean}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 调用 {@link ISysOperLogService#cleanOperLog()} 执行全表截断清空；
     * 2. 调用父类 {@link BaseController#success()} 返回操作成功响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：无 {@code @Transactional}；底层 XML 执行 DDL 语句 {@code truncate table sys_oper_log}，在 MySQL 中隐式提交且不可回滚；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:operlog:remove')")} 保护；
     * - 参数校验：无入参；
     * - 操作审计：标注 {@code @Log(title = "操作日志", businessType = BusinessType.CLEAN)}，因 {@code LogAspect#doAfterReturning} 在 {@code clean()} 返回后异步写入审计记录，故清空全表后会保留一条“清空操作日志”本身的新审计记录以留痕。
     * </p>
     * <p>
     * 边界与高危操作说明：
     * - {@code TRUNCATE TABLE} 会立即清除 {@code sys_oper_log} 全部历史记录并重置自增序列，不可逆且可能短暂获取表元数据锁；
     * - 表本就为空时执行仍返回成功；数据库异常则向上抛出由全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/operlog/index.tsx} -> {@code api/monitor/operlog.ts#cleanOperlog()} -> {@code DELETE /monitor/operlog/clean}；
     * - 内部依赖：{@link ISysOperLogService#cleanOperLog()}、{@link BaseController#success()}；
     * - 下游交互：{@code SysOperlogController.clean} -> {@code SysOperLogServiceImpl.cleanOperLog} -> {@code SysOperLogMapper.cleanOperLog} -> MySQL 表 {@code sys_oper_log}（{@code TRUNCATE TABLE}）；返回后 {@code LogAspect} 异步向 {@code sys_oper_log} 插入本次清空留痕记录；
     * - 返回流向：返回 {@link AjaxResult}，前端收到成功后提示清空完成并刷新列表。
     * </p>
     *
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}、{@code msg="操作成功"}
     */
    @Log(title = "操作日志", businessType = BusinessType.CLEAN)
    @PreAuthorize("@ss.hasPermi('monitor:operlog:remove')")
    @DeleteMapping("/clean")
    public AjaxResult clean()
    {
        // 底层执行 TRUNCATE TABLE 清空操作日志表，随后 LogAspect 会在方法返回后异步补记一条本次清空的审计留痕
        operLogService.cleanOperLog();
        return success();
    }
}
