package com.doupi.web.controller.monitor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.constant.CacheConstants;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.core.redis.RedisCache;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.StringUtils;
import com.doupi.system.domain.SysUserOnline;
import com.doupi.system.service.ISysUserOnlineService;

/**
 * 在线用户监控控制器
 *
 * <p>所属分层：Controller（Web 表现层 / 控制层）
 * <p>所属模块：doupi-admin（系统监控 - 在线用户管理）
 *
 * <p>核心职责与功能定位：
 * 负责对外提供当前已登录在线用户会话的实时查询与强制下线（强退）管理接口。
 * 本平台登录态采用「JWT + Redis 会话缓存」的有状态认证机制，所有在线用户数据均实时读取自
 * Redis 中前缀为 {@code login_tokens:}（{@link CacheConstants#LOGIN_TOKEN_KEY}）的会话键，
 * 强退操作本质上是删除目标会话对应的 Redis 键，从而使目标客户端持有的 JWT 立即失效。
 *
 * <p>核心依赖组件：
 * <ul>
 *   <li>{@link ISysUserOnlineService}：在线用户过滤与会话对象（{@link LoginUser} -> {@link SysUserOnline}）转换服务</li>
 *   <li>{@link RedisCache}：基于 Spring Data Redis {@code RedisTemplate} 封装的缓存操作组件</li>
 *   <li>{@link BaseController}：通用控制层基类，提供 {@code getDataTable} 与 {@code success} 响应封装</li>
 *   <li>Spring Security {@link PreAuthorize} + {@code @ss.hasPermi}：方法级接口权限控制</li>
 *   <li>{@link Log}（配合 {@code LogAspect} 切面）：强退敏感操作的异步审计日志记录</li>
 * </ul>
 *
 * <p>业务定位与适用场景：
 * 服务于校园办公平台管理后台「系统监控 -> 在线用户」页面，供系统管理员实时查看当前活跃登录账号、
 * 所属部门、登录 IP、登录地点、浏览器及登录时间，并在异常登录、账号风险或权限回收场景下立即强制踢出目标会话。
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台页面：{@code doupi-web-admin-react/src/pages/monitor/online/index.tsx}（{@code OnlineUserPage} 列表加载与强退交互）</li>
 *       <li>管理后台 API 封装：{@code doupi-web-admin-react/src/api/monitor/online.ts}（{@code listOnline} -> {@code GET /monitor/online/list}，{@code forceLogout} -> {@code DELETE /monitor/online/{tokenId}}）</li>
 *       <li>会话数据生产方（间接上游）：{@code TokenService.createToken} / {@code TokenService.refreshToken} 负责向 Redis 写入并续期 {@code login_tokens:{tokenId}}</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@link ISysUserOnlineService}（实现类 {@code SysUserOnlineServiceImpl}）：纯内存条件过滤与 VO 装配，无数据库访问</li>
 *       <li>{@link RedisCache} -> {@code RedisTemplate} -> Redis 服务：扫描会话键、反序列化读取 {@link LoginUser}、删除指定会话键</li>
 *       <li>{@code LogAspect} -> {@code AsyncManager} -> {@code AsyncFactory.recordOper} -> {@code ISysOperLogService.insertOperlog} -> {@code SysOperLogMapper} -> {@code sys_oper_log} 表（仅 {@code forceLogout} 触发异步审计落库）</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/monitor/online")
public class SysUserOnlineController extends BaseController
{
    /** 在线用户业务服务，用于按 IP / 用户名过滤并将缓存中的 LoginUser 转换为 SysUserOnline 展示对象 */
    @Autowired
    private ISysUserOnlineService userOnlineService;

    /** Redis 缓存操作工具类，用于扫描在线会话键、读取登录会话对象及强退时删除指定会话键 */
    @Autowired
    private RedisCache redisCache;

    /**
     * 查询当前在线用户会话列表
     *
     * <p>安全与事务说明：
     * <ul>
     *   <li>权限校验：已启用 {@code @PreAuthorize("@ss.hasPermi('monitor:online:list')")}，要求当前登录人拥有在线用户查询权限</li>
     *   <li>事务管理：无 {@code @Transactional}，本方法仅读取 Redis 缓存并在内存中过滤组装，不涉及数据库事务</li>
     *   <li>参数校验：无 {@code @Validated} / {@code @Valid} 注解，{@code ipaddr} 与 {@code userName} 均为可选过滤条件</li>
     * </ul>
     *
     * <p>核心业务流程：
     * <ol>
     *   <li>调用 {@code redisCache.keys("login_tokens:*")} 获取 Redis 中全部未过期的登录会话键集合；</li>
     *   <li>遍历每个会话键并从 Redis 反序列化出对应的 {@link LoginUser}；</li>
     *   <li>根据入参 {@code ipaddr} 与 {@code userName} 的非空组合，委派 {@link ISysUserOnlineService} 执行精确匹配并转换为 {@link SysUserOnline}，未命中或无效会话会产出 {@code null}；</li>
     *   <li>将收集到的结果列表整体反转，并通过 {@code removeAll(Collections.singleton(null))} 清理所有未命中的 {@code null} 占位元素；</li>
     *   <li>调用 {@link BaseController#getDataTable(List)} 封装为标准表格响应返回。</li>
     * </ol>
     *
     * <p>异常处理与边界说明：
     * <ul>
     *   <li>权限不足时由 Spring Security 抛出 {@code AccessDeniedException}，交由 {@code GlobalExceptionHandler.handleAccessDeniedException} 返回 403；</li>
     *   <li>Redis 不可用或反序列化异常时抛出 {@code DataAccessException} / {@code RuntimeException}，交由 {@code GlobalExceptionHandler.handleRuntimeException} 统一返回错误 {@link AjaxResult}；</li>
     *   <li>空值与并发边界：若 {@code keys} 在遍历期间因自然过期或并发强退导致某个键已失效，{@code getCacheObject(key)} 会返回 {@code null}（进入无参 {@code else} 分支时由 {@code loginUserToUserOnline} 判空返回 {@code null} 并被后续剔除；进入带参条件分支时依赖会话对象非空，极端并发过期下可能抛出 {@code NullPointerException}）；仅传 {@code userName} 且 {@code user.getUser()} 为空时会落入 {@code else} 分支，由 {@code loginUserToUserOnline} 返回 {@code null} 后被统一清理；</li>
     *   <li>分页边界：因数据来源于 Redis 而非数据库 SQL，本方法未调用 {@code startPage()}，返回全量匹配结果，{@code total} 等于过滤后的记录条数。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code doupi-web-admin-react/src/pages/monitor/online/index.tsx}（{@code OnlineUserPage} 的 {@code ProTable.request}）
     *       -> {@code doupi-web-admin-react/src/api/monitor/online.ts}（{@code listOnline}）
     *       -> HTTP {@code GET /monitor/online/list} -> Spring Security 鉴权 -> 本方法</li>
     *   <li>内部依赖：{@link RedisCache#keys(String)}、{@link RedisCache#getCacheObject(String)}、{@link StringUtils#isNotEmpty(String)}、{@link StringUtils#isNotNull(Object)}、
     *       {@link ISysUserOnlineService#selectOnlineByInfo} / {@link ISysUserOnlineService#selectOnlineByIpaddr} / {@link ISysUserOnlineService#selectOnlineByUserName} / {@link ISysUserOnlineService#loginUserToUserOnline}（实现类 {@code SysUserOnlineServiceImpl}）、
     *       {@link Collections#reverse(List)}、{@link Collections#singleton(Object)}、{@link BaseController#getDataTable(List)}</li>
     *   <li>下游交互：读取 Redis 中匹配 {@code login_tokens:*} 的会话键值；不调用 Mapper，不访问关系型数据库表</li>
     *   <li>返回流向：返回 {@link TableDataInfo} 序列化为 JSON（{@code code}/{@code msg}/{@code rows}/{@code total}），由前端 {@code OnlineUserPage} 渲染在线会话表格</li>
     * </ul>
     *
     * @param ipaddr   可选，登录主机 IP 地址过滤条件（Query 参数，采用精确相等匹配，{@code null} 或空串表示不按 IP 过滤）
     * @param userName 可选，登录账号名称过滤条件（Query 参数，采用精确相等匹配，{@code null} 或空串表示不按用户名过滤）
     * @return {@link TableDataInfo} 表格响应对象：{@code code=200}、{@code msg="查询成功"}、{@code rows} 为过滤后的 {@link SysUserOnline} 列表（无匹配时为空列表）、{@code total} 为匹配总数；鉴权或运行时异常时由全局异常处理器返回错误 {@link AjaxResult}
     */
    @PreAuthorize("@ss.hasPermi('monitor:online:list')")
    @GetMapping("/list")
    public TableDataInfo list(String ipaddr, String userName)
    {
        // 扫描 Redis 中所有以 login_tokens: 开头的活跃会话键（与 TokenService 写入规则保持一致）
        Collection<String> keys = redisCache.keys(CacheConstants.LOGIN_TOKEN_KEY + "*");
        List<SysUserOnline> userOnlineList = new ArrayList<SysUserOnline>();
        for (String key : keys)
        {
            // 逐个反序列化获取在线会话详情（包含 token、用户信息、IP、UA 及登录时间）
            LoginUser user = redisCache.getCacheObject(key);
            // 按前端传入的组合查询条件分流：同时传 IP 和用户名时要求两项同时精确匹配
            if (StringUtils.isNotEmpty(ipaddr) && StringUtils.isNotEmpty(userName))
            {
                userOnlineList.add(userOnlineService.selectOnlineByInfo(ipaddr, userName, user));
            }
            // 仅传 IP 地址时按登录 IP 精确匹配
            else if (StringUtils.isNotEmpty(ipaddr))
            {
                userOnlineList.add(userOnlineService.selectOnlineByIpaddr(ipaddr, user));
            }
            // 仅传用户名时，需确认关联的 SysUser 主体非空后再按用户名精确匹配（无效会话将落入下方 else 由转换方法统一返回 null）
            else if (StringUtils.isNotEmpty(userName) && StringUtils.isNotNull(user.getUser()))
            {
                userOnlineList.add(userOnlineService.selectOnlineByUserName(userName, user));
            }
            // 未传任何筛选条件（或仅传用户名但会话内 user 为空）时直接执行默认转换
            else
            {
                userOnlineList.add(userOnlineService.loginUserToUserOnline(user));
            }
        }
        // 反转集合顺序以调整 Redis keys 默认遍历次序，便于前台列表展示
        Collections.reverse(userOnlineList);
        // 上述各分支未命中或遇到残缺会话时会向列表追加 null，此处统一剔除所有 null 以防前端渲染空行及 total 失真
        userOnlineList.removeAll(Collections.singleton(null));
        // 数据源自 Redis 而非数据库分页查询，直接将过滤后的完整列表包装为 TableDataInfo 响应
        return getDataTable(userOnlineList);
    }

    /**
     * 强制指定在线用户退出登录（强退会话）
     *
     * <p>安全、审计与事务说明：
     * <ul>
     *   <li>权限校验：已启用 {@code @PreAuthorize("@ss.hasPermi('monitor:online:forceLogout')")}，要求当前登录人拥有在线用户强退权限</li>
     *   <li>操作日志：已启用 {@code @Log(title = "在线用户", businessType = BusinessType.FORCE)}，由 {@code LogAspect} 切面在返回或抛异常后异步记录强制退出审计日志</li>
     *   <li>事务管理：无 {@code @Transactional}，仅执行单次 Redis 键删除，不开启本地数据库事务（审计日志由独立异步线程写入数据库）</li>
     *   <li>参数校验：无 {@code @Validated} / {@code @Valid} 注解，{@code tokenId} 为必传路径变量</li>
     * </ul>
     *
     * <p>核心业务流程：
     * <ol>
     *   <li>将 {@link CacheConstants#LOGIN_TOKEN_KEY}（{@code "login_tokens:"}）与路径参数 {@code tokenId} 拼接为完整的 Redis 会话键；</li>
     *   <li>调用 {@link RedisCache#deleteObject(String)} 删除该会话缓存，使目标用户后续请求在 {@code TokenService.getLoginUser} 中校验失败而被迫重新登录；</li>
     *   <li>调用 {@link BaseController#success()} 返回操作成功响应。</li>
     * </ol>
     *
     * <p>异常处理与边界说明：
     * <ul>
     *   <li>权限不足时抛出 {@code AccessDeniedException}，由 {@code GlobalExceptionHandler.handleAccessDeniedException} 返回 403；</li>
     *   <li>路径变量缺失时由 Spring MVC 抛出 {@code MissingPathVariableException}，由 {@code GlobalExceptionHandler.handleMissingPathVariableException} 处理；</li>
     *   <li>Redis 操作异常时抛出 {@code DataAccessException} / {@code RuntimeException}，由 {@code GlobalExceptionHandler.handleRuntimeException} 返回错误 {@link AjaxResult}，并触发 {@code LogAspect.doAfterThrowing} 记录失败日志；</li>
     *   <li>幂等与并发边界：不校验 {@code deleteObject} 的布尔返回值，即便目标会话在强退前已自然过期或被并发强退，接口仍幂等返回成功；同时与 {@code TokenService.refreshToken} 使用的 {@code setCacheObjectIfPresent} 配合，避免并发续期将已强退的会话重新写回 Redis。</li>
     * </ul>
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code doupi-web-admin-react/src/pages/monitor/online/index.tsx}（{@code OnlineUserPage.handleForceLogout}）
     *       -> {@code doupi-web-admin-react/src/api/monitor/online.ts}（{@code forceLogout}）
     *       -> HTTP {@code DELETE /monitor/online/{tokenId}} -> Spring Security 鉴权 -> {@code LogAspect.doBefore} -> 本方法</li>
     *   <li>内部依赖：{@link CacheConstants#LOGIN_TOKEN_KEY}、{@link RedisCache#deleteObject(String)}、{@link BaseController#success()}；横切依赖 {@code LogAspect.doAfterReturning} / {@code LogAspect.doAfterThrowing}</li>
     *   <li>下游交互：
     *     <ol>
     *       <li>同步操作 Redis：删除键 {@code login_tokens:{tokenId}}，使对应会话即时失效；</li>
     *       <li>异步操作数据库（经 {@code @Log} 切面）：{@code LogAspect} -> {@code AsyncManager} -> {@code AsyncFactory.recordOper} -> {@code ISysOperLogService.insertOperlog} -> {@code SysOperLogMapper.insertOperlog} -> 写入 {@code sys_oper_log} 表</li>
     *     </ol>
     *   </li>
     *   <li>返回流向：返回 {@link AjaxResult} 序列化为 JSON（{@code code=200}、{@code msg="操作成功"}），前端提示「已成功强退该会话」并刷新在线用户列表</li>
     * </ul>
     *
     * @param tokenId 必传，待强退在线会话的唯一标识（PathVariable，对应 {@link SysUserOnline#getTokenId()} 及 {@link LoginUser#getToken()} 中的 UUID）
     * @return {@link AjaxResult} 统一操作响应对象（正常执行恒返回 {@code code=200}、{@code msg="操作成功"}；无权限或系统异常时由全局异常处理器返回对应错误码与提示信息）
     */
    @PreAuthorize("@ss.hasPermi('monitor:online:forceLogout')")
    @Log(title = "在线用户", businessType = BusinessType.FORCE)
    @DeleteMapping("/{tokenId}")
    public AjaxResult forceLogout(@PathVariable String tokenId)
    {
        // 直接删除 Redis 中对应令牌的会话缓存；后续原 JWT 再次请求时因服务端会话缺失将被认证过滤器拒绝，且即使键已过期删除操作也天然幂等
        redisCache.deleteObject(CacheConstants.LOGIN_TOKEN_KEY + tokenId);
        // 只要删除指令正常执行即视为目标会话已离线，无需区分键原本是否存在，直接返回成功
        return success();
    }
}
