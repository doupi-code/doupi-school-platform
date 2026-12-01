package com.doupi.web.controller.monitor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.constant.CacheConstants;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.utils.StringUtils;
import com.doupi.system.domain.SysCache;

/**
 * 缓存监控控制器
 * <p>
 * 所属模块与分层：位于 {@code doupi-admin} 模块的 {@code Controller} 层（表现层），隶属系统监控（Monitor）子域。
 * </p>
 * <p>
 * 核心职责与功能定位：
 * 对外提供 Redis 缓存运行态监控与缓存运维管理 RESTful 接口，涵盖以下两大场景：
 * 1. 缓存监控大盘：采集 Redis 服务器基础信息（{@code INFO}）、命令执行统计（{@code INFO commandstats}）以及当前逻辑库键总数（{@code DBSIZE}），支撑前端 ECharts 饼图与状态面板展示；
 * 2. 缓存列表维护：按业务命名空间列出内置缓存分组、检索指定前缀下的缓存键、查看单个缓存值，以及按命名空间/单键/全库清理缓存。
 * </p>
 * <p>
 * 核心依赖：
 * - Spring Data Redis：{@link RedisTemplate}、{@link RedisCallback}（直连底层 {@code RedisConnection} 执行服务器级命令与键操作）；
 * - Spring Security：{@link PreAuthorize} 配合权限表达式 {@code @ss.hasPermi('monitor:cache:list')} 进行接口鉴权；
 * - 公共模块组件：{@link CacheConstants}（缓存键前缀常量）、{@link AjaxResult}（统一响应封装）、{@link StringUtils}（字符串解析工具）、{@link SysCache}（缓存信息传输对象）。
 * </p>
 * <p>
 * 业务定位与适用场景：
 * 服务于校园办公平台管理后台的“系统监控 -> 缓存监控”与“系统监控 -> 缓存列表”页面，供具备监控权限的系统管理员排查会话、字典、系统参数、防重、限流与密码错误计数等 Redis 缓存状态，并在配置刷新或故障应急时手动清理缓存。
 * </p>
 * <p>
 * 【调用总览】
 * - 上游调用方：
 *   1. 管理后台前端 API 封装：{@code doupi-web-admin-react/src/api/monitor/cache.ts}（{@code getCache}、{@code listCacheName}、{@code listCacheKey}、{@code getCacheValue}、{@code clearCacheName}、{@code clearCacheKey}、{@code clearCacheAll}）；
 *   2. 管理后台前端页面：{@code doupi-web-admin-react/src/pages/monitor/cache/index.tsx}（缓存监控页）、{@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx}（缓存列表页）；
 *   3. 框架入口：Spring MVC {@code DispatcherServlet} 路由分发，并经由 Spring Security 过滤器链与 {@code @PreAuthorize} 方法安全切面拦截鉴权。
 * - 下游依赖关系：
 *   1. 直接依赖 {@link RedisTemplate} 操作 Redis 实例（本控制器无 Service/Mapper 层，不操作 MySQL 业务表）；
 *   2. 依赖 {@link CacheConstants} 定义的 7 类平台级 Redis Key 前缀常量；
 *   3. 依赖 {@link SysCache} 构造缓存分组与缓存明细响应对象，依赖 {@link StringUtils} 截断与解析 Redis {@code commandstats} 属性字符串。
 * </p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/monitor/cache")
public class CacheController
{
    /**
     * Redis 字符串模板实例，用于执行底层 {@code INFO} / {@code DBSIZE} 回调命令以及按模式查询、读取、删除缓存键。
     */
    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    /**
     * 平台内置的受管缓存命名空间静态元数据列表，供“缓存列表”页面左侧分组导航展示。
     */
    private final static List<SysCache> caches = new ArrayList<SysCache>();
    // 实例初始化块：因本类为 Spring 默认单例 Bean，容器初始化时执行一次，将平台 7 类核心缓存前缀及其业务中文说明注册到 caches 列表中。
    {
        // 登录会话令牌缓存（login_tokens:）
        caches.add(new SysCache(CacheConstants.LOGIN_TOKEN_KEY, "用户信息"));
        // 系统参数配置缓存（sys_config:）
        caches.add(new SysCache(CacheConstants.SYS_CONFIG_KEY, "配置信息"));
        // 数据字典缓存（sys_dict:）
        caches.add(new SysCache(CacheConstants.SYS_DICT_KEY, "数据字典"));
        // 图形/登录验证码缓存（captcha_codes:）
        caches.add(new SysCache(CacheConstants.CAPTCHA_CODE_KEY, "验证码"));
        // 接口防重复提交幂等标记缓存（repeat_submit:）
        caches.add(new SysCache(CacheConstants.REPEAT_SUBMIT_KEY, "防重提交"));
        // 接口限流计数缓存（rate_limit:）
        caches.add(new SysCache(CacheConstants.RATE_LIMIT_KEY, "限流处理"));
        // 登录密码连续错误计数缓存（pwd_err_cnt:）
        caches.add(new SysCache(CacheConstants.PWD_ERR_CNT_KEY, "密码错误次数"));
    }

    /**
     * 获取 Redis 缓存监控大盘统计信息（对应接口：{@code GET /monitor/cache}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@link RedisTemplate#execute(RedisCallback)} 获取底层 Redis 连接，依次调用 {@code connection.info()} 获取服务器基础状态信息、{@code connection.info("commandstats")} 获取各 Redis 命令调用统计、{@code connection.dbSize()} 获取当前数据库键总数；
     * 2. 初始化结果 {@code Map} 并装入 {@code info} 与 {@code dbSize}；
     * 3. 遍历 {@code commandStats} 的全部属性名，剥离 {@code "cmdstat_"} 前缀作为命令名称，截取 {@code "calls="} 与 {@code ",usec"} 之间的调用次数作为数值，组装为前端饼图所需的数据列表 {@code pieList}；
     * 4. 将 {@code commandStats} 放入结果 {@code Map} 并通过 {@link AjaxResult#success(Object)} 返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护，需具备缓存监控查看权限；
     * - 参数校验：无入参，不涉及 {@code @Validated}/{@code @Valid} 校验。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 若 Redis 连接异常或网络超时，{@code redisTemplate.execute} 会抛出 {@code DataAccessException}（如 {@code RedisConnectionFailureException}），由全局异常处理器捕获并返回错误响应；
     * - 若 {@code commandStats} 返回 {@code null}（例如极端环境下命令受限或回调返回空），调用 {@code commandStats.stringPropertyNames()} 会触发 {@link NullPointerException}；
     * - 若某条 {@code commandStats} 属性格式不包含 {@code "calls="} 或 {@code ",usec"}，{@link StringUtils#substringBetween} 将返回 {@code null} 作为对应项的 {@code value}。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cache/index.tsx} -> {@code api/monitor/cache.ts#getCache()} -> {@code GET /monitor/cache}；
     * - 内部依赖：{@link RedisTemplate#execute(RedisCallback)}、{@link StringUtils#removeStart(String, String)}、{@link StringUtils#substringBetween(String, String, String)}、{@link AjaxResult#success(Object)}；
     * - 下游交互：直连 Redis 服务器执行 {@code INFO}、{@code INFO commandstats}、{@code DBSIZE} 命令（不涉及 Service/Mapper/MySQL 表）；
     * - 返回流向：返回 {@link AjaxResult}，经 Spring MVC 序列化为 JSON 返回前端，用于渲染 Redis 基本信息表格、内存/键统计及命令调用统计饼图。
     * </p>
     *
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}，{@code data} 为包含以下 3 个键的 {@code Map<String, Object>}：
     *         {@code info}（{@link Properties}，Redis 服务器运行信息）、{@code dbSize}（{@code Long}，当前库 Key 总数）、
     *         {@code commandStats}（{@code List<Map<String, String>>}，每项含 {@code name} 命令名与 {@code value} 调用次数）；
     *         鉴权失败或 Redis 异常时由全局异常处理器返回对应错误码的 {@link AjaxResult}
     * @throws Exception 当 Redis 命令执行失败、底层连接异常或响应解析出现未受检异常时向上抛出，由全局异常处理器统一捕获
     */
    // Spring Data Redis 高版本已将 connection.info()/dbSize() 标记为过时（推荐 serverCommands()），此处保留旧写法并抑制编译期过时警告以保持兼容性
    @SuppressWarnings("deprecation")
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @GetMapping()
    public AjaxResult getInfo() throws Exception
    {
        // 通过底层 RedisCallback 执行 Redis INFO 命令，获取版本号、运行模式、内存占用、客户端连接数等全量监控指标
        Properties info = (Properties) redisTemplate.execute((RedisCallback<Object>) connection -> connection.info());
        // 执行 Redis INFO commandstats 命令，获取各命令累计执行次数与耗时统计
        Properties commandStats = (Properties) redisTemplate.execute((RedisCallback<Object>) connection -> connection.info("commandstats"));
        // 执行 Redis DBSIZE 命令，获取当前所选逻辑数据库中的 Key 总数量
        Object dbSize = redisTemplate.execute((RedisCallback<Object>) connection -> connection.dbSize());

        // 明确只存放 info、dbSize、commandStats 三个键值对，预设初始容量为 3 以减少不必要的扩容开销
        Map<String, Object> result = new HashMap<>(3);
        result.put("info", info);
        result.put("dbSize", dbSize);

        // 将 commandStats 的键值对格式（如 cmdstat_get=calls=10,usec=50,...）转换为前端图表所需的 {name, value} 对象列表
        List<Map<String, String>> pieList = new ArrayList<>();
        commandStats.stringPropertyNames().forEach(key -> {
            // 每条图表记录仅包含 name 和 value 两个字段，预设容量为 2
            Map<String, String> data = new HashMap<>(2);
            String property = commandStats.getProperty(key);
            // 去除 Redis 返回键名固定的 "cmdstat_" 前缀，得到可读命令名（如 get、set、del）
            data.put("name", StringUtils.removeStart(key, "cmdstat_"));
            // 截取 "calls=" 与 ",usec" 之间的子串，提取该命令的累计调用次数
            data.put("value", StringUtils.substringBetween(property, "calls=", ",usec"));
            pieList.add(data);
        });
        result.put("commandStats", pieList);
        return AjaxResult.success(result);
    }

    /**
     * 获取系统预置的缓存分组名称列表（对应接口：{@code GET /monitor/cache/getNames}）。
     * <p>
     * 核心业务逻辑步骤：
     * 直接返回类初始化时构建好的静态缓存命名空间列表 {@link #caches}，无需访问 Redis 或数据库。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护；
     * - 参数校验：无入参，不涉及 {@code @Validated}/{@code @Valid} 校验。
     * </p>
     * <p>
     * 边界与并发说明：
     * - {@link #caches} 为静态只读用途列表（仅初始化期写入），高并发只读访问线程安全，返回后序列化为 JSON 数组。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx} -> {@code api/monitor/cache.ts#listCacheName()} -> {@code GET /monitor/cache/getNames}；
     * - 内部依赖：静态集合 {@link #caches}、{@link AjaxResult#success(Object)}；
     * - 下游交互：无外部 I/O 交互（纯内存返回，不访问 Redis 或 MySQL）；
     * - 返回流向：返回 {@link AjaxResult}，前端用于渲染“缓存列表”第一栏的缓存名称及中文备注表格。
     * </p>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@code List<SysCache>}，每项包含 {@code cacheName}（缓存键前缀，如 {@code "login_tokens:"}）与 {@code remark}（业务中文说明）
     */
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @GetMapping("/getNames")
    public AjaxResult cache()
    {
        return AjaxResult.success(caches);
    }

    /**
     * 根据缓存名称前缀查询匹配的 Redis 缓存键名集合（对应接口：{@code GET /monitor/cache/getKeys/{cacheName}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 将路径参数 {@code cacheName} 拼接通配符 {@code "*"} 组成 Redis 模式串，调用 {@link RedisTemplate#keys(Object)} 查询全部匹配的 Key；
     * 2. 使用 {@link TreeSet} 对无序的 {@code Set<String>} 进行自然字典序排序后封装为成功响应返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code cacheName} 由路径变量 {@link PathVariable} 必填绑定。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - Redis {@code KEYS} 命令在大键空间下会阻塞单线程事件循环，仅适用于后台管理员低频运维场景；
     * - 若 {@code redisTemplate.keys(...)} 在极端异常下返回 {@code null}，{@code new TreeSet<>(cacheKeys)} 会抛出 {@link NullPointerException}，由全局异常处理器捕获；
     * - 当该命名空间下无匹配缓存时返回空集合 {@code []}。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx} -> {@code api/monitor/cache.ts#listCacheKey(cacheName)} -> {@code GET /monitor/cache/getKeys/{cacheName}}；
     * - 内部依赖：{@link RedisTemplate#keys(Object)}、{@link TreeSet}、{@link AjaxResult#success(Object)}；
     * - 下游交互：直连 Redis 服务器执行 {@code KEYS <cacheName>*} 命令（不涉及 Service/Mapper/MySQL 表）；
     * - 返回流向：返回 {@link AjaxResult}，前端用于渲染“缓存列表”第二栏的缓存键名清单，供管理员进一步查看值或按单键清理。
     * </p>
     *
     * @param cacheName 缓存名称前缀路径参数（非空字符串，通常对应 {@link CacheConstants} 中定义的带冒号前缀，如 {@code "sys_config:"}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为按字典序升序排列的 {@code Set<String>}（实际类型为 {@link TreeSet}）缓存完整键名集合
     */
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @GetMapping("/getKeys/{cacheName}")
    public AjaxResult getCacheKeys(@PathVariable String cacheName)
    {
        // 按前缀通配检索该缓存分组下的所有 Redis Key
        Set<String> cacheKeys = redisTemplate.keys(cacheName + "*");
        // Redis KEYS 返回的集合顺序不固定，包装为 TreeSet 保证前端展示顺序稳定且按字典序排列
        return AjaxResult.success(new TreeSet<>(cacheKeys));
    }

    /**
     * 查询指定缓存键对应的缓存内容详情（对应接口：{@code GET /monitor/cache/getValue/{cacheName}/{cacheKey}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@code redisTemplate.opsForValue().get(cacheKey)} 读取 Redis 中该 Key 的字符串值；
     * 2. 调用 {@link SysCache#SysCache(String, String, String)} 构造展示对象（其内部会自动移除 {@code cacheName} 中的冒号，并从 {@code cacheKey} 中剥离 {@code cacheName} 前缀以便前端简洁展示）；
     * 3. 封装为 {@link AjaxResult} 返回。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code cacheName} 与 {@code cacheKey} 均通过路径变量必填绑定。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 若 {@code cacheKey} 在查询瞬间已过期或被删除，{@code cacheValue} 为 {@code null}，接口仍正常返回 {@code SysCache}（其 {@code cacheValue} 为 {@code null}）；
     * - 若目标 Key 在 Redis 中存储的并非 String 类型（如 Hash/List/Set/ZSet），执行 {@code GET} 命令会抛出 Redis {@code WRONGTYPE} 对应的 {@code RedisSystemException}，交由全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx} -> {@code api/monitor/cache.ts#getCacheValue(cacheName, cacheKey)} -> {@code GET /monitor/cache/getValue/{cacheName}/{cacheKey}}；
     * - 内部依赖：{@link RedisTemplate#opsForValue()}、{@link SysCache#SysCache(String, String, String)}、{@link AjaxResult#success(Object)}；
     * - 下游交互：直连 Redis 服务器执行 {@code GET <cacheKey>} 命令（不涉及 Service/Mapper/MySQL 表）；
     * - 返回流向：返回 {@link AjaxResult}，前端将其中的 {@code cacheName}、{@code cacheKey}、{@code cacheValue} 渲染在“缓存列表”第三栏的缓存内容详情表单中。
     * </p>
     *
     * @param cacheName 缓存分组前缀路径参数（非空字符串，用于前端归类及 {@link SysCache} 构造时剔除键名前缀）
     * @param cacheKey  Redis 中存储的完整缓存键名路径参数（非空字符串，如 {@code "sys_config:sys.index.skinName"}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link SysCache} 对象，包含去冒号后的 {@code cacheName}、去前缀后的 {@code cacheKey} 以及原始字符串内容 {@code cacheValue}
     */
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @GetMapping("/getValue/{cacheName}/{cacheKey}")
    public AjaxResult getCacheValue(@PathVariable String cacheName, @PathVariable String cacheKey)
    {
        // 从 Redis String 结构中读取完整键对应的原始缓存内容
        String cacheValue = redisTemplate.opsForValue().get(cacheKey);
        // SysCache 三参构造会格式化 cacheName（去除冒号）与 cacheKey（去除分组前缀），便于前端详情区可读展示
        SysCache sysCache = new SysCache(cacheName, cacheKey, cacheValue);
        return AjaxResult.success(sysCache);
    }

    /**
     * 按缓存名称前缀批量清理该分组下的全部缓存（对应接口：{@code DELETE /monitor/cache/clearCacheName/{cacheName}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@code redisTemplate.keys(cacheName + "*")} 检索该缓存命名空间下的所有键集合；
     * 2. 调用 {@link RedisTemplate#delete(Collection)} 批量删除命中的所有 Key；
     * 3. 返回操作成功响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code cacheName} 通过路径变量必填绑定。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 若该前缀下已无任何 Key（{@code cacheKeys} 为空集合），{@code redisTemplate.delete(cacheKeys)} 直接返回 {@code 0} 且不会报错，接口仍按幂等语义返回成功；
     * - 清理 {@code login_tokens:} 前缀会导致所有在线用户登录态失效；清理 {@code sys_config:} 或 {@code sys_dict:} 后需注意相关业务会在下次访问或手动刷新时重新回源加载；
     * - 若 Redis 异常将抛出 {@code DataAccessException} 由全局异常处理器统一处理。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx} -> {@code api/monitor/cache.ts#clearCacheName(cacheName)} -> {@code DELETE /monitor/cache/clearCacheName/{cacheName}}；
     * - 内部依赖：{@link RedisTemplate#keys(Object)}、{@link RedisTemplate#delete(Collection)}、{@link AjaxResult#success()}；
     * - 下游交互：直连 Redis 服务器依次执行 {@code KEYS <cacheName>*} 与 {@code DEL key1 key2 ...} 命令（不涉及 Service/Mapper/MySQL 表）；
     * - 返回流向：返回 {@link AjaxResult}，前端收到成功响应后弹出提示并刷新该分组的键名列表。
     * </p>
     *
     * @param cacheName 待清理的缓存分组名称前缀（非空字符串，如 {@code "sys_dict:"}）
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}、{@code msg="操作成功"}
     */
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @DeleteMapping("/clearCacheName/{cacheName}")
    public AjaxResult clearCacheName(@PathVariable String cacheName)
    {
        // 先匹配出指定缓存分组前缀下的所有完整 Key，再批量执行删除
        Collection<String> cacheKeys = redisTemplate.keys(cacheName + "*");
        redisTemplate.delete(cacheKeys);
        return AjaxResult.success();
    }

    /**
     * 精准删除单个指定键名的缓存（对应接口：{@code DELETE /monitor/cache/clearCacheKey/{cacheKey}}）。
     * <p>
     * 核心业务逻辑步骤：
     * 直接调用 {@link RedisTemplate#delete(Object)} 删除指定 {@code cacheKey}，并返回操作成功响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护；
     * - 参数校验：无 {@code @Validated}/{@code @Valid} 注解，{@code cacheKey} 通过路径变量必填绑定。
     * </p>
     * <p>
     * 边界与异常场景说明：
     * - 删除不存在或已过期的 Key 时 Redis {@code DEL} 返回 {@code 0}，本方法忽略删除返回值并按幂等语义返回成功；
     * - 若 Redis 连接失败将抛出 {@code DataAccessException} 由全局异常处理器统一捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx} -> {@code api/monitor/cache.ts#clearCacheKey(cacheKey)} -> {@code DELETE /monitor/cache/clearCacheKey/{cacheKey}}；
     * - 内部依赖：{@link RedisTemplate#delete(Object)}、{@link AjaxResult#success()}；
     * - 下游交互：直连 Redis 服务器执行 {@code DEL <cacheKey>} 命令（不涉及 Service/Mapper/MySQL 表）；
     * - 返回流向：返回 {@link AjaxResult}，前端收到成功响应后提示清理成功并刷新当前缓存键列表与详情区域。
     * </p>
     *
     * @param cacheKey 待删除的完整 Redis 缓存键名路径参数（非空字符串）
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}、{@code msg="操作成功"}
     */
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @DeleteMapping("/clearCacheKey/{cacheKey}")
    public AjaxResult clearCacheKey(@PathVariable String cacheKey)
    {
        // 直接向 Redis 下发单键删除指令，不影响同分组下的其他缓存项
        redisTemplate.delete(cacheKey);
        return AjaxResult.success();
    }

    /**
     * 清理当前 Redis 逻辑数据库中的全部缓存键（对应接口：{@code DELETE /monitor/cache/clearCacheAll}）。
     * <p>
     * 核心业务逻辑步骤：
     * 1. 通过 {@code redisTemplate.keys("*")} 查出当前库中的所有缓存键；
     * 2. 调用 {@link RedisTemplate#delete(Collection)} 一次性删除所有键；
     * 3. 返回操作成功响应。
     * </p>
     * <p>
     * 事务 / 权限 / 校验说明：
     * - 事务：不涉及数据库事务（无 {@code @Transactional}）；
     * - 权限校验：受 {@code @PreAuthorize("@ss.hasPermi('monitor:cache:list')")} 保护；
     * - 参数校验：无入参，不涉及 {@code @Validated}/{@code @Valid} 校验。
     * </p>
     * <p>
     * 边界与高危操作说明：
     * - 该接口会清除当前 Redis 库内的全部 Key（包括所有用户的登录 Token，会导致包含操作者在内的所有在线用户立即掉线需重新登录）；
     * - 使用全量通配查询而非 {@code FLUSHDB}，可在受限权限环境中以普通 {@code KEYS}/{@code DEL} 指令完成清空，但当键数量极大时存在阻塞 Redis 主线程的风险；
     * - 当库内无任何 Key 时删除空集合直接返回成功；若 Redis 异常则交由全局异常处理器捕获。
     * </p>
     * <p>
     * 【调用链路】
     * - 上游调用方：管理后台前端 {@code doupi-web-admin-react/src/pages/monitor/cacheList/index.tsx} -> {@code api/monitor/cache.ts#clearCacheAll()} -> {@code DELETE /monitor/cache/clearCacheAll}；
     * - 内部依赖：{@link RedisTemplate#keys(Object)}、{@link RedisTemplate#delete(Collection)}、{@link AjaxResult#success()}；
     * - 下游交互：直连 Redis 服务器执行全量键匹配与批量 {@code DEL} 命令（不涉及 Service/Mapper/MySQL 表）；
     * - 返回流向：返回 {@link AjaxResult}，前端收到成功响应后提示清理完成并清空界面缓存列表展示。
     * </p>
     *
     * @return {@link AjaxResult} 统一响应对象，成功时 {@code code=200}、{@code msg="操作成功"}
     */
    @PreAuthorize("@ss.hasPermi('monitor:cache:list')")
    @DeleteMapping("/clearCacheAll")
    public AjaxResult clearCacheAll()
    {
        // 全量匹配当前 Redis 逻辑库中的所有键并批量删除（高危运维操作，会同时使在线登录会话失效）
        Collection<String> cacheKeys = redisTemplate.keys("*");
        redisTemplate.delete(cacheKeys);
        return AjaxResult.success();
    }
}
