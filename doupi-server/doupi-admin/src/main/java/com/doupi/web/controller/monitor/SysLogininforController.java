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
import com.doupi.framework.web.service.SysPasswordService;
import com.doupi.system.domain.SysLogininfor;
import com.doupi.system.service.ISysLogininforService;

/**
 * 系统访问记录（登录日志）控制器
 * <p>
 * 所属模块与分层：位于 {@code doupi-admin} 模块的 {@code Controller} 层（表现层），继承通用基类 {@link BaseController}，隶属系统监控（Monitor）与安全审计子域。
 * </p>
 * <p>
 * 核心职责与功能定位：
 * 对外提供系统登录日志的分页查询、Excel 导出、批量删除、全表清空以及账户密码错误锁定解锁等管理接口，用于审计用户登录行为并处理异常锁定账户。
 * </p>
 * <p>
 * 核心依赖：
 * - 业务服务层：{@link ISysLogininforService}（实现类 {@code SysLogininforServiceImpl}，负责 {@code sys_logininfor} 表的查询、批量删除与清空）；
 * - 认证安全服务：{@link SysPasswordService}（位于 {@code doupi-framework}，负责清理 Redis 中的登录密码错误计数缓存以解锁账户）；
 * - 通用控制与分页能力：{@link BaseController}（基于 PageHelper 的 {@code startPage()} / {@code getDataTable()}、{@code toAjax()} / {@code success()} 响应封装）；
 * - 导出与审计组件：{@link ExcelUtil}（Apache POI 导出工具）、{@link Log}（配合 {@code LogAspect} 切面异步记录后台操作日志）、{@link PreAuthorize}（权限校验）。
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 服务于校园办公平台管理后台的“系统管理/日志管理 -> 登录日志”页面，供管理员按登录 IP、账号、状态及时间区间追溯教职工/管理员登录成功与失败记录、导出审计报表、清理历史日志以及手动解除因多次输错密码被锁定的账号。
 * </p>
 * <p>
 * 【调用总览】
 * - 上游调用方：
 *   1. 管理后台前端 API 封装：{@code doupi-web-admin-react/src/api/monitor/logininfor.ts}（{@code listLogininfor}、{@code delLogininfor}、{@code cleanLogininfor}、{@code unlockLogininfor}）；
 *   2. 管理后台前端页面：{@code doupi-web-admin-react/src/pages/monitor/logininfor/index.tsx}（登录日志管理页）；{@code POST /monitor/logininfor/export} 作为后端标准导出端点供后台下载调用；
 *   3. 框架切面：Spring Security {@code @PreAuthorize} 权限切面与 {@code LogAspect}（拦截标注 {@link Log} 的方法，异步写入 {@code sys_oper_log} 表）。
 * - 下游依赖关系：
 *   1. {@link ISysLogininforService} -> {@code SysLogininforServiceImpl} -> {@code SysLogininforMapper} -> MySQL 表 {@code sys_logininfor}；
 *   2. {@link SysPasswordService#clearLoginRecordCache(String)} -> {@code RedisCache} -> Redis 键 {@code pwd_err_cnt:<userName>}；
 *   3. {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} -> 直接向 {@link HttpServletResponse} 输出 XLSX 二进制流。
 * </p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/monitor/logininfor")
public class SysLogininforController extends BaseController
{
    /**
     * 系统登录日志业务服务，负责登录日志的条件查询、批量删除与清空。
     */
    @Autowired
    private ISysLogininforService logininforService;

    /**
     * 登录密码校验与重试限制服务，本控制器中用于清除指定账号的密码错误次数缓存以实现人工解锁。
     */
    @Autowired
    private SysPasswordService passwordService;

    /**
     * 分页条件查询系统登录日志列表（对应接口：{@code GET /monitor/logininfor/list}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 调用父类 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}、{@code pageSize} 及排序参数并写入 PageHelper 线程上下文；
     * 2. 调用 {@link ISysLogininforService#selectLogininforList(SysLogininfor)} 执行条件检索（支持 {@code ipaddr} 模糊匹配、{@code status} 精确匹配、{@code userName} 模糊匹配及 {@code params.beginTime}/{@code params.endTime} 登录时间范围过滤，默认按 {@code info_id desc} 倒序）；
     * 3. 调用父类 {@link BaseController#getDataTable(List)} 从分页结果提取总记录数 {@code total} 与当前页列表 {@code rows}，组装为 {@link TableDataInfo} 返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：纯只读查询，无 {@code @Transactional}；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:logininfor:list')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code logininfor} 通过 Spring MVC 查询参数自动绑定，所有过滤字段均为可选。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 当未传分页参数时，PageHelper 按默认分页策略处理；查询无匹配记录时返回 {@code code=200}、{@code rows=[]}、{@code total=0}；
     * - {@code startPage()} 仅对其后紧邻的第一次 MyBatis 查询生效，调用链中不可在两者之间插入其他 SQL 查询；
     * - 若数据库访问异常将向上抛出 {@code DataAccessException}，由全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/logininfor/index.tsx} -> {@code api/monitor/logininfor.ts#listLogininfor(query)} -> {@code GET /monitor/logininfor/list}；
     * - 内部依赖：{@link BaseController#startPage()}、{@link ISysLogininforService#selectLogininforList(SysLogininfor)}、{@link BaseController#getDataTable(List)}；
     * - 下游交互：{@code SysLogininforController.list} -> {@code SysLogininforServiceImpl.selectLogininforList} -> {@code SysLogininforMapper.selectLogininforList} -> MySQL 表 {@code sys_logininfor}（{@code SELECT}）；
     * - 返回流向：返回 {@link TableDataInfo}（含 {@code code}、{@code msg}、{@code total}、{@code rows}），前端表格组件据此渲染登录日志分页列表。
     * </p>
     *
     * @param logininfor 登录日志查询条件对象（可选过滤字段：{@code ipaddr} 登录 IP、{@code userName} 账号、{@code status} 登录状态 {@code "0"}成功/{@code "1"}失败、以及继承自 {@code BaseEntity} 的 {@code params.beginTime}/{@code params.endTime} 时间区间）
     * @return {@link TableDataInfo} 分页表格响应对象，包含状态码 {@code code=200}、提示 {@code msg="查询成功"}、总条数 {@code total} 及当前页 {@code List<SysLogininfor>} 数据 {@code rows}
     */
    @PreAuthorize("@ss.hasPermi('monitor:logininfor:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysLogininfor logininfor)
    {
        // 开启 PageHelper 线程级分页拦截，仅作用于紧随其后的首条 MyBatis 查询语句
        startPage();
        List<SysLogininfor> list = logininforService.selectLogininforList(logininfor);
        // 结合 PageInfo 封装 total 与 rows，输出管理后台约定的标准分页表格结构
        return getDataTable(list);
    }

    /**
     * 按查询条件导出系统登录日志为 Excel 文件流（对应接口：{@code POST /monitor/logininfor/export}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 不启用分页，直接调用 {@link ISysLogininforService#selectLogininforList(SysLogininfor)} 拉取满足筛选条件的全部登录日志；
     * 2. 创建针对 {@link SysLogininfor} 的 {@link ExcelUtil} 实例（解析实体字段上的 {@code @Excel} 注解，含状态码 {@code "0=成功,1=失败"} 字典转换与时间格式化）；
     * 3. 调用 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)} 设置响应头 {@code application/vnd.openxmlformats-officedocument.spreadsheetml.sheet} 并将工作表名为“登录日志”的 XLSX 字节流写入 {@code response}。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：纯只读查询导出，无 {@code @Transactional}；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:logininfor:export')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，筛选参数通过表单/查询参数绑定至 {@code logininfor}；
     * - 操作审计：标注 {@code @Log(title = "登录日志", businessType = BusinessType.EXPORT)}，由 {@code LogAspect} 切面异步记录本次导出操作到 {@code sys_oper_log} 表。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 导出列表为空时仍会输出包含表头的合法空 Excel 文件；
     * - 当导出数据量极大时未分页全量加载可能带来较高内存占用；
     * - {@link ExcelUtil#exportExcel(HttpServletResponse)} 内部已 {@code try-catch} 捕获写出异常并记录错误日志同时关闭工作簿，不会向 Controller 抛出 IO 异常（数据库查询阶段的异常仍会抛出并被 {@code LogAspect#doAfterThrowing} 及全局异常处理器捕获）。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台导出下载请求 -> {@code POST /monitor/logininfor/export}（由 {@code LogAspect} 环绕记录导出审计日志）；
     * - 内部依赖：{@link ISysLogininforService#selectLogininforList(SysLogininfor)}、{@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}；
     * - 下游交互：{@code SysLogininforController.export} -> {@code SysLogininforServiceImpl.selectLogininforList} -> {@code SysLogininforMapper.selectLogininforList} -> MySQL 表 {@code sys_logininfor}（{@code SELECT}）；同时 {@code LogAspect} 异步写入 {@code sys_oper_log}；
     * - 返回流向：无 Java 返回值（{@code void}），生成的 Excel 文件二进制流直接写入 {@link HttpServletResponse} 输出流供浏览器触发文件下载。
     * </p>
     *
     * @param response   Servlet HTTP 响应对象，用于设置 Excel MIME 类型、字符集及写出 XLSX 二进制输出流
     * @param logininfor 登录日志导出筛选条件对象（字段约束同 {@link #list(SysLogininfor)}，可为空对象表示导出全量）
     */
    @Log(title = "登录日志", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('monitor:logininfor:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysLogininfor logininfor)
    {
        // 导出场景不调用 startPage()，按筛选条件全量查询以便完整写入 Excel
        List<SysLogininfor> list = logininforService.selectLogininforList(logininfor);
        ExcelUtil<SysLogininfor> util = new ExcelUtil<SysLogininfor>(SysLogininfor.class);
        // 直接向 HTTP 响应输出流写出工作表名为“登录日志”的 XLSX 文件
        util.exportExcel(response, list, "登录日志");
    }

    /**
     * 按日志主键数组批量删除系统登录日志（对应接口：{@code DELETE /monitor/logininfor/{infoIds}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 接收路径中以逗号分隔并由 Spring MVC 自动转换为 {@code Long[]} 的日志主键数组 {@code infoIds}；
     * 2. 调用 {@link ISysLogininforService#deleteLogininforByIds(Long[])} 执行物理批量删除；
     * 3. 调用父类 {@link BaseController#toAjax(int)} 根据受影响行数（{@code > 0} 为成功，否则为失败）返回统一响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：Controller 与 Service 均未声明 {@code @Transactional}，单条 {@code DELETE ... WHERE info_id IN (...)} 语句由数据库自身保证语句级原子性；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:logininfor:remove')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code infoIds} 由路径变量转换（若含非数字字符会触发 Spring MVC {@code MethodArgumentTypeMismatchException}）；
     * - 操作审计：标注 {@code @Log(title = "登录日志", businessType = BusinessType.DELETE)}，由 {@code LogAspect} 异步记录删除操作至 {@code sys_oper_log}。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 若传入的 ID 在数据库中均不存在（或并发下已被他人先删除），受影响行数为 {@code 0}，{@link BaseController#toAjax(int)} 将返回失败响应（{@code code=500}）；
     * - 本操作为物理删除，删除后不可恢复；数据库异常时由全局异常处理器捕获并由 {@code LogAspect} 记录失败日志。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/logininfor/index.tsx} -> {@code api/monitor/logininfor.ts#delLogininfor(infoId)} -> {@code DELETE /monitor/logininfor/{infoIds}}；
     * - 内部依赖：{@link ISysLogininforService#deleteLogininforByIds(Long[])}、{@link BaseController#toAjax(int)}；
     * - 下游交互：{@code SysLogininforController.remove} -> {@code SysLogininforServiceImpl.deleteLogininforByIds} -> {@code SysLogininforMapper.deleteLogininforByIds} -> MySQL 表 {@code sys_logininfor}（{@code DELETE}）；同时 {@code LogAspect} 异步写入 {@code sys_oper_log}；
     * - 返回流向：返回 {@link AjaxResult}，前端根据响应状态提示删除结果并刷新登录日志列表。
     * </p>
     *
     * @param infoIds 待删除的登录日志主键 ID 数组（非空正整数数组，URL 路径支持单个 ID 或逗号分隔的多个 ID，如 {@code /101,102}）
     * @return {@link AjaxResult} 统一响应对象，实际删除行数 {@code > 0} 时返回成功，否则返回失败
     */
    @PreAuthorize("@ss.hasPermi('monitor:logininfor:remove')")
    @Log(title = "登录日志", businessType = BusinessType.DELETE)
    @DeleteMapping("/{infoIds}")
    public AjaxResult remove(@PathVariable Long[] infoIds)
    {
        // 将数据库删除影响行数转换为标准 AjaxResult（>0 成功，<=0 失败）
        return toAjax(logininforService.deleteLogininforByIds(infoIds));
    }

    /**
     * 清空系统登录日志全表数据（对应接口：{@code DELETE /monitor/logininfor/clean}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 调用 {@link ISysLogininforService#cleanLogininfor()} 执行全表截断清空；
     * 2. 调用父类 {@link BaseController#success()} 返回操作成功响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：无 {@code @Transactional}；且底层 XML 执行的是 DDL 语句 {@code truncate table sys_logininfor}，在 MySQL 中会隐式提交且不可回滚；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:logininfor:remove')")} 保护；
     * - 参数校验：无入参；
     * - 操作审计：标注 {@code @Log(title = "登录日志", businessType = BusinessType.CLEAN)}，由 {@code LogAspect} 异步记录清空操作至 {@code sys_oper_log}。
     * </p>
     * <p>
     * 边界与高危操作说明：
     * - {@code TRUNCATE TABLE} 会立即清空 {@code sys_logininfor} 全表并重置自增主键，同时在获取元数据锁时可能与并发读写短暂互斥，不可逆，操作前需由前端二次确认；
     * - 表本就为空时执行仍正常返回成功；数据库执行异常则向上抛出由全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/logininfor/index.tsx} -> {@code api/monitor/logininfor.ts#cleanLogininfor()} -> {@code DELETE /monitor/logininfor/clean}；
     * - 内部依赖：{@link ISysLogininforService#cleanLogininfor()}、{@link BaseController#success()}；
     * - 下游交互：{@code SysLogininforController.clean} -> {@code SysLogininforServiceImpl.cleanLogininfor} -> {@code SysLogininforMapper.cleanLogininfor} -> MySQL 表 {@code sys_logininfor}（{@code TRUNCATE TABLE}）；同时 {@code LogAspect} 异步写入 {@code sys_oper_log}；
     * - 返回流向：返回 {@link AjaxResult}，前端收到成功响应后提示清空成功并重新加载空列表。
     * </p>
     *
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}、{@code msg="操作成功"}
     */
    @PreAuthorize("@ss.hasPermi('monitor:logininfor:remove')")
    @Log(title = "登录日志", businessType = BusinessType.CLEAN)
    @DeleteMapping("/clean")
    public AjaxResult clean()
    {
        // 底层采用 TRUNCATE TABLE 快速清空全表日志，无返回行数，执行无异常即视为成功
        logininforService.cleanLogininfor();
        return success();
    }

    /**
     * 解锁因登录密码连续输错而被临时锁定的用户账号（对应接口：{@code GET /monitor/logininfor/unlock/{userName}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 接收路径参数 {@code userName}；
     * 2. 调用 {@link SysPasswordService#clearLoginRecordCache(String)} 检查并删除 Redis 中对应的密码错误次数键（{@code pwd_err_cnt:<userName>}）；
     * 3. 调用父类 {@link BaseController#success()} 返回操作成功响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验 / 审计说明：
     * - 事务：仅操作 Redis 缓存，不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:logininfor:unlock')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code userName} 由路径变量必填绑定；
     * - 操作审计：标注 {@code @Log(title = "账户解锁", businessType = BusinessType.OTHER)}，由 {@code LogAspect} 异步记录解锁审计日志至 {@code sys_oper_log}。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 若该账号当前并未处于锁定状态（Redis 中不存在对应 {@code pwd_err_cnt:<userName>} 键），{@code clearLoginRecordCache} 内部先判断 {@code hasKey} 再删除，因此安全幂等，接口仍返回成功；
     * - 解锁仅清除密码重试计数缓存，不会修改数据库用户表的停用状态（{@code sys_user.status}）；
     * - 若 Redis 不可用会抛出 {@code DataAccessException}，由全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/logininfor/index.tsx} -> {@code api/monitor/logininfor.ts#unlockLogininfor(userName)} -> {@code GET /monitor/logininfor/unlock/{userName}}；
     * - 内部依赖：{@link SysPasswordService#clearLoginRecordCache(String)}、{@link BaseController#success()}；
     * - 下游交互：{@code SysLogininforController.unlock} -> {@code SysPasswordService.clearLoginRecordCache} -> {@code RedisCache.hasKey/deleteObject} -> Redis 键 {@code pwd_err_cnt:<userName>}（不操作 {@code sys_logininfor} 表）；同时 {@code LogAspect} 异步写入 {@code sys_oper_log}；
     * - 返回流向：返回 {@link AjaxResult}，前端收到成功后提示该用户已解锁，被解锁用户即可重新尝试密码登录。
     * </p>
     *
     * @param userName 待解锁的用户登录账号路径参数（非空字符串，对应登录日志中的 {@code userName}）
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}、{@code msg="操作成功"}
     */
    @PreAuthorize("@ss.hasPermi('monitor:logininfor:unlock')")
    @Log(title = "账户解锁", businessType = BusinessType.OTHER)
    @GetMapping("/unlock/{userName}")
    public AjaxResult unlock(@PathVariable("userName") String userName)
    {
        // 删除 Redis 中该账号的密码错误计数缓存（pwd_err_cnt:<userName>），使其无需等待锁定时长即可重新登录
        passwordService.clearLoginRecordCache(userName);
        return success();
    }
}
