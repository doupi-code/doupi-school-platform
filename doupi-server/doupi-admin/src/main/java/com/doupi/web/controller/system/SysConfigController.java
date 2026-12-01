package com.doupi.web.controller.system;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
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
import com.doupi.system.domain.SysConfig;
import com.doupi.system.service.ISysConfigService;

/**
 * 参数配置信息操作处理控制器
 *
 * <p>所属模块：doupi-admin（后台管理接口模块）<br>
 * 所属分层：Controller（控制层）<br>
 * 核心职责：对外暴露系统参数配置（{@code sys_config}）的 RESTful 接口，承担分页查询、Excel 导出、
 * 详情及按键查询、新增、修改、批量删除以及 Redis 参数缓存刷新等请求分发、权限校验与响应封装工作。</p>
 *
 * <p>依赖组件：
 * <ul>
 *   <li>{@link ISysConfigService}：系统参数核心业务逻辑与缓存维护服务（实现类 {@code SysConfigServiceImpl}）。</li>
 *   <li>{@link BaseController}：Web 控制层基类，提供分页参数初始化、分页响应组装、统一 {@link AjaxResult} 返回及登录态用户名获取能力。</li>
 *   <li>{@link ExcelUtil}：系统参数清单 Excel 导出工具。</li>
 *   <li>Spring Security {@link PreAuthorize}、自定义 {@link Log} 切面与 Jakarta {@link Validated} 参数校验框架。</li>
 * </ul>
 * 业务定位与适用场景：支撑校园办公平台管理后台「系统管理 - 参数设置」功能模块，并为各业务端提供按参数键名读取动态配置值的统一入口。</p>
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端（通过 HTTP 请求访问 {@code /system/config/**} 路径）；经代码索引核实，服务端暂无其他 Java 类直接引用本控制器。</li>
 *   <li>下游依赖：{@link ISysConfigService}（{@code SysConfigServiceImpl}） → {@code SysConfigMapper}（{@code SysConfigMapper.xml}） → 数据库表 {@code sys_config} 及缓存组件 {@code RedisCache}。</li>
 * </ul></p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/config")
public class SysConfigController extends BaseController
{
    /** 参数配置业务服务接口 */
    @Autowired
    private ISysConfigService configService;

    /**
     * 获取参数配置列表（分页）
     *
     * <p>业务步骤：
     * <ol>
     *   <li>调用 {@link #startPage()} 从当前请求上下文提取分页与排序参数并绑定到 PageHelper 线程变量。</li>
     *   <li>调用业务层按条件模糊/精确查询参数配置集合。</li>
     *   <li>调用 {@link #getDataTable(List)} 将查询结果与总记录数封装为标准表格分页对象返回。</li>
     * </ol>
     * 事务说明：无事务注解（{@code @Transactional}），为只读查询。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:list')")}，要求当前登录用户拥有 {@code system:config:list} 权限。<br>
     * 参数校验：未启用 {@code @Validated}，允许各查询条件为空以查询全部。</p>
     *
     * @param config 参数配置查询条件对象（支持 {@code configName} 模糊、{@code configType} 精确、{@code configKey} 模糊及 {@code params.beginTime/endTime} 创建时间区间过滤）
     * @return {@link TableDataInfo} 分页响应对象（包含状态码 {@code code}、消息 {@code msg}、当前页数据列表 {@code rows} 及总记录数 {@code total}）；无匹配数据时 {@code rows} 为空列表
     * @throws RuntimeException 当分页参数非法或底层数据库查询异常时由全局异常处理器捕获处理
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台参数配置列表页发起 {@code GET /system/config/list}。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()}、{@link ISysConfigService#selectConfigList(SysConfig)}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code SysConfigServiceImpl.selectConfigList} → {@code SysConfigMapper.selectConfigList} → 查询 {@code sys_config} 表。</li>
     *   <li>返回流向：{@link TableDataInfo} 序列化为 JSON 直接响应给前端表格组件渲染分页列表。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:config:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysConfig config)
    {
        // 在查询前开启 PageHelper 线程级分页拦截，确保紧随其后的一条 SQL 自动附加分页与 count 查询
        startPage();
        List<SysConfig> list = configService.selectConfigList(config);
        // 由基类统一通过 PageInfo 提取真实总数并组装标准表格响应结构
        return getDataTable(list);
    }

    /**
     * 导出参数配置列表为 Excel 文件
     *
     * <p>业务步骤：
     * <ol>
     *   <li>根据传入的过滤条件全量查询匹配的参数配置列表（不分页）。</li>
     *   <li>基于 {@link SysConfig} 上的 {@code @Excel} 注解元数据初始化 {@link ExcelUtil}。</li>
     *   <li>将查询结果写入 {@link HttpServletResponse} 输出流生成工作表名为「参数数据」的 Excel 文件。</li>
     * </ol>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:export')")}；并通过 {@code @Log} 记录导出操作审计日志。<br>
     * 参数校验：未启用 {@code @Validated}，查询条件可为空。</p>
     *
     * @param response HTTP 响应对象，用于写入 Excel 文件下载流（不能为空）
     * @param config   参数配置筛选条件对象，字段含义同列表查询
     * @throws RuntimeException 当查询或 Excel 流写出失败时抛出并由框架异常处理
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台参数配置页面点击导出触发 {@code POST /system/config/export}。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#selectConfigList(SysConfig)} 与 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code SysConfigServiceImpl.selectConfigList} → {@code SysConfigMapper.selectConfigList} → 查询 {@code sys_config} 表；通过响应输出流向客户端写出文件。</li>
     *   <li>返回流向：无方法返回值（{@code void}），文件二进制流直接通过 HTTP 响应体下载至调用方浏览器。</li>
     * </ul></p>
     */
    @Log(title = "参数管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:config:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysConfig config)
    {
        // 导出场景需要全量符合条件的数据，因此不调用 startPage() 进行分页截断
        List<SysConfig> list = configService.selectConfigList(config);
        ExcelUtil<SysConfig> util = new ExcelUtil<SysConfig>(SysConfig.class);
        util.exportExcel(response, list, "参数数据");
    }

    /**
     * 根据参数编号获取参数配置详细信息
     *
     * <p>业务步骤：按主键 {@code configId} 调用业务层查询单条参数配置详情，并包装为 {@link AjaxResult} 成功响应返回。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:query')")}。<br>
     * 参数校验：依赖 Spring MVC {@code @PathVariable} 将路径变量绑定为 {@link Long}，格式不合法时框架抛出类型转换异常；若对应主键不存在则 {@code data} 为 {@code null}。</p>
     *
     * @param configId 参数配置主键 ID，必传且为合法数字
     * @return {@link AjaxResult} 统一响应对象，{@code data} 字段承载查询到的 {@link SysConfig} 实体（不存在时为 {@code null}）
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台点击编辑参数弹窗加载详情时请求 {@code GET /system/config/{configId}}。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#selectConfigById(Long)} 与 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysConfigServiceImpl.selectConfigById} → {@code SysConfigMapper.selectConfig} → 查询 {@code sys_config} 表。</li>
     *   <li>返回流向：封装为 {@link AjaxResult} 返回至前端编辑表单进行数据回填。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:config:query')")
    @GetMapping(value = "/{configId}")
    public AjaxResult getInfo(@PathVariable Long configId)
    {
        return success(configService.selectConfigById(configId));
    }

    /**
     * 根据参数键名查询参数值
     *
     * <p>业务步骤：调用业务层按键名查询参数值（业务层优先读取 Redis 缓存，未命中时回源查询数据库并回填缓存，仍不存在时返回空字符串），再通过 {@link #success(Object)} 包装返回。<br>
     * 事务说明：无事务注解。<br>
     * 权限校验：未标注 {@code @PreAuthorize}，已通过安全认证的客户端均可按参数键名获取配置值。<br>
     * 参数校验：依赖路径变量 {@code configKey} 非空匹配路由；键名不存在时返回空字符串而非 {@code null}，避免前端判空异常。</p>
     *
     * @param configKey 参数键名（如 {@code sys.user.initPassword} 等），非空字符串
     * @return {@link AjaxResult} 统一响应对象，{@code msg} 为操作提示，{@code data} 为对应的参数键值字符串（未配置时为空字符串）
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：前端业务页面或组件通过 {@code GET /system/config/configKey/{configKey}} 读取系统配置值。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#selectConfigByKey(String)} 与 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysConfigServiceImpl.selectConfigByKey} → 优先读取 {@code RedisCache}，未命中则调用 {@code SysConfigMapper.selectConfig} 查询 {@code sys_config} 表并回写 Redis 缓存。</li>
     *   <li>返回流向：参数键值经 {@link AjaxResult} 返回调用方用于前端功能开关或默认参数控制。</li>
     * </ul></p>
     */
    @GetMapping(value = "/configKey/{configKey}")
    public AjaxResult getConfigKey(@PathVariable String configKey)
    {
        return success(configService.selectConfigByKey(configKey));
    }

    /**
     * 新增参数配置
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验请求体中 {@code configName}、{@code configKey}、{@code configValue} 的非空及长度约束。</li>
     *   <li>调用 {@link ISysConfigService#checkConfigKeyUnique(SysConfig)} 检查参数键名是否已存在，若冲突则直接返回失败提示。</li>
     *   <li>从当前服务端登录上下文提取用户名写入 {@code createBy}。</li>
     *   <li>调用业务层写入数据库并同步写入 Redis 缓存，按影响行数封装为 {@link AjaxResult}。</li>
     * </ol>
     * 事务说明：Controller 层未声明 {@code @Transactional}，由单条数据库插入及缓存写入构成。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:add')")}；并通过 {@code @Log} 记录新增操作日志。<br>
     * 参数校验：启用 {@code @Validated} 校验 {@link SysConfig}（名称、键名非空且不超过 100 字符；键值非空且不超过 500 字符）。</p>
     *
     * @param config 新增的参数配置请求体对象，必传且需满足 Bean Validation 约束
     * @return {@link AjaxResult} 统一响应对象；键名重复或受影响行数小于等于 0 时返回错误响应，成功时返回成功响应
     * @throws org.springframework.web.bind.MethodArgumentNotValidException 当请求体参数校验不通过时由 Spring MVC 抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台新增参数弹窗提交 {@code POST /system/config}。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#checkConfigKeyUnique(SysConfig)}、{@link BaseController#getUsername()}、{@link ISysConfigService#insertConfig(SysConfig)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysConfigMapper.checkConfigKeyUnique} / {@code insertConfig} 操作 {@code sys_config} 表，成功后写入 {@code RedisCache}。</li>
     *   <li>返回流向：操作结果 {@link AjaxResult} 返回至管理端表单提示新增成败。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:config:add')")
    @Log(title = "参数管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysConfig config)
    {
        // 参数键名在全局配置及 Redis 缓存中作为唯一索引使用，入库前必须拦截重复键名
        if (!configService.checkConfigKeyUnique(config))
        {
            return error("新增参数'" + config.getConfigName() + "'失败，参数键名已存在");
        }
        // 创建人必须由服务端当前登录会话推导，避免信任前端传入的伪造操作人
        config.setCreateBy(getUsername());
        return toAjax(configService.insertConfig(config));
    }

    /**
     * 修改参数配置
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验请求体参数合法性。</li>
     *   <li>校验参数键名在排除自身 {@code configId} 后是否唯一，若与其他记录冲突则返回错误消息。</li>
     *   <li>从登录态获取当前操作用户名写入 {@code updateBy}。</li>
     *   <li>调用业务层更新记录（若键名发生变更会清理旧键缓存，随后更新数据库并写入最新缓存），返回影响行数映射结果。</li>
     * </ol>
     * 事务说明：Controller 层未声明 {@code @Transactional}。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:edit')")}；并通过 {@code @Log} 记录更新操作日志。<br>
     * 参数校验：启用 {@code @Validated} 校验 {@link SysConfig} 必填字段与长度限制；若 {@code config.getConfigId()} 为空或对应记录不存在，业务层清理旧缓存时可能产生空指针或更新 0 行。</p>
     *
     * @param config 修改后的参数配置对象，需包含待修改的主键 {@code configId} 及通过校验的字段
     * @return {@link AjaxResult} 统一响应对象；键名冲突或更新受影响行数为 0 时返回错误提示，否则返回成功响应
     * @throws org.springframework.web.bind.MethodArgumentNotValidException 当入参校验失败时抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台编辑参数弹窗提交 {@code PUT /system/config}。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#checkConfigKeyUnique(SysConfig)}、{@link BaseController#getUsername()}、{@link ISysConfigService#updateConfig(SysConfig)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysConfigMapper.checkConfigKeyUnique} / {@code selectConfigById} / {@code updateConfig} 操作 {@code sys_config} 表，并同步删除旧键或更新 {@code RedisCache}。</li>
     *   <li>返回流向：操作结果 {@link AjaxResult} 返回至前端通知修改状态。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:config:edit')")
    @Log(title = "参数管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysConfig config)
    {
        // 修改时仍需校验键名唯一性（Service 层会排除当前 configId 自身），防止改成其他已有参数键名导致缓存覆盖
        if (!configService.checkConfigKeyUnique(config))
        {
            return error("修改参数'" + config.getConfigName() + "'失败，参数键名已存在");
        }
        // 更新人由服务端会话获取，确保审计字段可信
        config.setUpdateBy(getUsername());
        return toAjax(configService.updateConfig(config));
    }

    /**
     * 批量删除参数配置
     *
     * <p>业务步骤：
     * <ol>
     *   <li>接收路径中的参数 ID 数组并委派业务层逐条处理。</li>
     *   <li>业务层逐个查询对应参数，若发现系统内置参数（{@code configType = "Y"}）则直接抛出 {@link com.doupi.common.exception.ServiceException} 拒绝删除；否则删除数据库记录并清理对应 Redis 缓存。</li>
     *   <li>全部处理完成后返回成功响应。</li>
     * </ol>
     * 事务说明：未声明 {@code @Transactional}；若批量数组中前几项删除成功而后项为内置参数触发异常，已执行的单条删除不会回滚。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:remove')")}；并通过 {@code @Log} 记录删除操作日志。<br>
     * 参数校验：依赖路径变量绑定 {@code Long[]}；若数组中包含不存在的 ID，业务层 {@code selectConfigById} 返回 {@code null} 时后续调用可能触发空指针异常。</p>
     *
     * @param configIds 待删除的参数配置主键 ID 数组，多个 ID 以逗号分隔传入路径
     * @return {@link AjaxResult} 统一成功响应对象
     * @throws com.doupi.common.exception.ServiceException 当待删除列表中包含系统内置参数（{@code configType = "Y"}）时由业务层抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台参数列表勾选删除或行内删除发起 {@code DELETE /system/config/{configIds}}。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#deleteConfigByIds(Long[])} 与 {@link BaseController#success()}。</li>
     *   <li>下游交互：{@code SysConfigServiceImpl.deleteConfigByIds} → {@code SysConfigMapper.selectConfig} / {@code deleteConfigById} 操作 {@code sys_config} 表，并从 {@code RedisCache} 删除对应键。</li>
     *   <li>返回流向：删除成功或异常提示经全局异常处理后返回前端列表刷新视图。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:config:remove')")
    @Log(title = "参数管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{configIds}")
    public AjaxResult remove(@PathVariable Long[] configIds)
    {
        configService.deleteConfigByIds(configIds);
        return success();
    }

    /**
     * 刷新系统参数缓存
     *
     * <p>业务步骤：调用业务层 {@link ISysConfigService#resetConfigCache()}，先清空 Redis 中所有系统参数前缀的缓存键，再从数据库全量查询最新参数重新写入缓存。<br>
     * 事务说明：无事务注解（缓存重置与全量只读加载）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:config:remove')")}（复用参数删除权限标识）；并通过 {@code @Log} 记录缓存清理日志。<br>
     * 参数校验：无入参；高并发下清空与重建之间存在极短缓存空窗期，此时并发读请求会通过 {@code selectConfigByKey} 回源数据库兜底。</p>
     *
     * @return {@link AjaxResult} 统一成功响应对象
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台参数管理页点击「刷新缓存」按钮发起 {@code DELETE /system/config/refreshCache}。</li>
     *   <li>内部依赖：调用 {@link ISysConfigService#resetConfigCache()} 与 {@link BaseController#success()}。</li>
     *   <li>下游交互：{@code SysConfigServiceImpl.resetConfigCache} → {@code clearConfigCache}（清理 {@code RedisCache}）→ {@code loadingConfigCache}（{@code SysConfigMapper.selectConfigList} 查询 {@code sys_config} 表并批量写入 {@code RedisCache}）。</li>
     *   <li>返回流向：统一成功响应返回前端提示缓存刷新完成。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:config:remove')")
    @Log(title = "参数管理", businessType = BusinessType.CLEAN)
    @DeleteMapping("/refreshCache")
    public AjaxResult refreshCache()
    {
        configService.resetConfigCache();
        return success();
    }
}
