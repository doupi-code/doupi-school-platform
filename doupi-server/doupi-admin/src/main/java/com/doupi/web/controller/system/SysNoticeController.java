package com.doupi.web.controller.system;

import java.util.List;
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
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.core.text.Convert;
import com.doupi.common.enums.BusinessType;
import com.doupi.system.domain.SysNotice;
import com.doupi.system.service.ISysNoticeReadService;
import com.doupi.system.service.ISysNoticeService;

/**
 * 系统通知公告与已读状态管理控制器
 * <p>
 * 所属分层：Controller（控制器层，位于 {@code doupi-admin} 模块，继承自 {@link BaseController}）
 * <p>
 * 核心职责与业务定位：
 * 1. 为校园办公平台提供通知公告（{@code sys_notice}）的分页查询、详情查看、新增、修改与批量删除能力；
 * 2. 为管理后台首页顶部消息提醒提供最新正常公告列表及当前登录用户的未读标记与未读计数（{@code /listTop}）；
 * 3. 提供单条已读标记（{@code /markRead}）与批量已读标记（{@code /markReadAll}）接口，删除公告时同步清理关联已读记录。
 * <p>
 * 依赖组件与工具：
 * <ul>
 *     <li>{@link ISysNoticeService}：通知公告主表（{@code sys_notice}）的 CRUD 业务操作；</li>
 *     <li>{@link ISysNoticeReadService}：公告已读记录表（{@code sys_notice_read}）的关联查询、幂等标记与级联清理；</li>
 *     <li>{@link BaseController}：提供 PageHelper 分页启动/封装（{@code startPage}/{@code getDataTable}）、统一响应及登录身份获取；</li>
 *     <li>{@link Convert}、{@link PreAuthorize}、{@link Log}、{@link Validated}。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：管理后台「系统管理 - 通知公告」页面调用 CRUD 接口；管理后台首页顶栏/工作台通知组件调用 {@code /system/notice/listTop}、{@code /system/notice/markRead}、{@code /system/notice/markReadAll}。</li>
 *     <li>下游依赖：
 *         {@code ISysNoticeService}（{@code SysNoticeServiceImpl}）→ {@code SysNoticeMapper} → 数据库表 {@code sys_notice}；
 *         {@code ISysNoticeReadService}（{@code SysNoticeReadServiceImpl}）→ {@code SysNoticeReadMapper} → 数据库表 {@code sys_notice_read}（左连接 {@code sys_notice}）。
 *     </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/notice")
public class SysNoticeController extends BaseController
{
    /** 通知公告主业务接口 */
    @Autowired
    private ISysNoticeService noticeService;

    /** 通知公告已读记录业务接口 */
    @Autowired
    private ISysNoticeReadService noticeReadService;

    /**
     * 分页获取通知公告列表
     * <p>
     * 业务流程：
     * 1. 调用 {@link BaseController#startPage()} 从当前 HTTP 请求解析 {@code pageNum}、{@code pageSize} 等分页参数并绑定 PageHelper 线程上下文；
     * 2. 调用 {@link ISysNoticeService#selectNoticeList(SysNotice)} 按条件倒序查询公告列表；
     * 3. 通过 {@link BaseController#getDataTable(List)} 封装包含总条数 {@code total} 与当前页数据 {@code rows} 的 {@link TableDataInfo}。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读分页查询，无 {@code @Transactional}；</li>
     *     <li>权限：需具备 {@code system:notice:list} 权限（{@code @PreAuthorize("@ss.hasPermi('system:notice:list')")}）；</li>
     *     <li>参数校验：无 {@code @Validated}/{@code @Valid}，支持空条件查询全部公告。</li>
     * </ul>
     * <p>
     * 边界与异常：未传分页参数时由 PageHelper 默认/跳过分页处理；注意 {@code startPage()} 须紧邻目标查询调用。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：通知公告管理列表页调用 {@code GET /system/notice/list}；</li>
     *     <li>内部依赖：调用 {@link BaseController#startPage()} 与 {@link BaseController#getDataTable(List)}；</li>
     *     <li>下游交互：Controller {@code GET /system/notice/list} → {@code ISysNoticeService#selectNoticeList} → {@code SysNoticeMapper#selectNoticeList} → 数据库表 {@code sys_notice}；</li>
     *     <li>返回流向：返回 {@link TableDataInfo}（{@code code=200, msg, rows, total}），供前端表格组件渲染列表与分页条。</li>
     * </ul>
     *
     * @param notice 查询条件 {@link SysNotice}（支持 {@code noticeTitle} 模糊、{@code noticeType} 精确、{@code createBy} 模糊过滤）
     * @return {@link TableDataInfo} 分页表格数据对象
     */
    @PreAuthorize("@ss.hasPermi('system:notice:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysNotice notice)
    {
        startPage();
        List<SysNotice> list = noticeService.selectNoticeList(notice);
        return getDataTable(list);
    }

    /**
     * 根据公告编号获取详细信息
     * <p>
     * 业务流程：按主键 {@code noticeId} 查询公告完整内容（包含富文本 {@code noticeContent}）并返回。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读查询，无 {@code @Transactional}；</li>
     *     <li>权限：需具备 {@code system:notice:query} 权限（{@code @PreAuthorize("@ss.hasPermi('system:notice:query')")}）；</li>
     *     <li>参数校验：路径参数 {@code noticeId} 绑定为 {@link Long}。</li>
     * </ul>
     * <p>
     * 边界与异常：记录不存在时 {@code data} 为 {@code null}；权限不足时抛出 {@code AccessDeniedException}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：通知公告修改弹窗或详情查看触发 {@code GET /system/notice/{noticeId}}；</li>
     *     <li>内部依赖：调用 {@link BaseController#success(Object)}；</li>
     *     <li>下游交互：Controller {@code GET /system/notice/{noticeId}} → {@code ISysNoticeService#selectNoticeById} → {@code SysNoticeMapper#selectNoticeById} → 数据库表 {@code sys_notice}；</li>
     *     <li>返回流向：返回携带 {@link SysNotice} 对象的 {@link AjaxResult}。</li>
     * </ul>
     *
     * @param noticeId 公告主键 ID（路径参数，非空长整型）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为公告详情实体
     */
    @PreAuthorize("@ss.hasPermi('system:notice:query')")
    @GetMapping(value = "/{noticeId}")
    public AjaxResult getInfo(@PathVariable Long noticeId)
    {
        return success(noticeService.selectNoticeById(noticeId));
    }

    /**
     * 新增通知公告
     * <p>
     * 业务流程：
     * 1. 通过 {@code @Validated} 校验 {@link SysNotice}（包含标题非空、长度限制及 {@code @Xss} 脚本字符过滤）；
     * 2. 从服务端登录上下文提取当前用户名填充 {@code createBy}；
     * 3. 插入 {@code sys_notice} 表并根据影响行数返回操作结果。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单表写入自动提交；</li>
     *     <li>权限：需具备 {@code system:notice:add} 权限（{@code @PreAuthorize("@ss.hasPermi('system:notice:add')")}），并记录操作日志（{@code BusinessType.INSERT}）；</li>
     *     <li>参数校验：启用 {@code @Validated}，校验失败抛出 {@code MethodArgumentNotValidException}。</li>
     * </ul>
     * <p>
     * 边界与异常：XSS 或标题超长等校验失败由全局异常处理器返回校验错误消息；插入影响行数为 0 时 {@code toAjax(0)} 返回错误响应。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：通知公告管理「新增」表单提交调用 {@code POST /system/notice}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUsername()} 与 {@link BaseController#toAjax(int)}；</li>
     *     <li>下游交互：Controller {@code POST /system/notice} → {@code ISysNoticeService#insertNotice} → {@code SysNoticeMapper#insertNotice} → 数据库表 {@code sys_notice}（审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult} 操作结果，前端刷新公告列表。</li>
     * </ul>
     *
     * @param notice 待新增的公告实体 {@link SysNotice}（JSON 请求体，须符合校验注解要求）
     * @return {@link AjaxResult} 统一响应对象
     */
    @PreAuthorize("@ss.hasPermi('system:notice:add')")
    @Log(title = "通知公告", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysNotice notice)
    {
        // 创建人从服务端会话读取，避免客户端篡改发布人信息
        notice.setCreateBy(getUsername());
        return toAjax(noticeService.insertNotice(notice));
    }

    /**
     * 修改通知公告
     * <p>
     * 业务流程：
     * 1. 通过 {@code @Validated} 校验 {@link SysNotice} 字段及 XSS 安全性；
     * 2. 从当前登录态提取用户名写入 {@code updateBy}；
     * 3. 更新 {@code sys_notice} 中对应记录并返回操作结果。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单表更新自动提交；</li>
     *     <li>权限：需具备 {@code system:notice:edit} 权限（{@code @PreAuthorize("@ss.hasPermi('system:notice:edit')")}），并记录操作日志（{@code BusinessType.UPDATE}）；</li>
     *     <li>参数校验：启用 {@code @Validated} 校验请求体 {@link SysNotice}。</li>
     * </ul>
     * <p>
     * 边界与异常：若 {@code noticeId} 不存在则更新影响行数为 0，{@code toAjax(0)} 返回失败提示。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：通知公告管理「修改」表单提交调用 {@code PUT /system/notice}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUsername()} 与 {@link BaseController#toAjax(int)}；</li>
     *     <li>下游交互：Controller {@code PUT /system/notice} → {@code ISysNoticeService#updateNotice} → {@code SysNoticeMapper#updateNotice} → 数据库表 {@code sys_notice}（审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult} 操作结果。</li>
     * </ul>
     *
     * @param notice 待修改的公告实体 {@link SysNotice}（JSON 请求体，须包含有效 {@code noticeId}）
     * @return {@link AjaxResult} 统一响应对象
     */
    @PreAuthorize("@ss.hasPermi('system:notice:edit')")
    @Log(title = "通知公告", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysNotice notice)
    {
        notice.setUpdateBy(getUsername());
        return toAjax(noticeService.updateNotice(notice));
    }

    /**
     * 首页顶部公告列表（返回全部正常公告，带当前用户已读标记，最多5条）
     * <p>
     * 核心业务逻辑步骤：
     * 1. 从安全上下文推导当前登录用户 ID（{@link BaseController#getUserId()}）；
     * 2. 查询最新最多 5 条正常状态（{@code status = '0'}）公告，并左连接当前用户已读记录计算每条 {@code isRead} 状态；
     * 3. 在内存中统计当前返回列表中的未读条数 {@code unreadCount} 并附加到响应对象中。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：只读联表查询，无 {@code @Transactional}；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受全局认证策略保护（所有已登录教职工/管理员均可查看首页公告），按当前 {@code userId} 隔离个人已读状态；</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界与异常：
     * - 无正常公告时返回空列表且 {@code unreadCount = 0}；
     * - {@code unreadCount} 统计范围为当前返回的最近 5 条公告内的未读数量，与全库未读数可能存在口径差异（顶部弹窗仅展示最新 5 条）。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：管理后台首页顶栏/消息角标组件调用 {@code GET /system/notice/listTop}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUserId()} 与 {@link AjaxResult#success(Object)}；</li>
     *     <li>下游交互：Controller {@code GET /system/notice/listTop} → {@code ISysNoticeReadService#selectNoticeListWithReadStatus(userId, 5)} → {@code SysNoticeReadMapper#selectNoticeListWithReadStatus} → 数据库表 {@code sys_notice} 左连接 {@code sys_notice_read}；</li>
     *     <li>返回流向：返回包含公告列表（{@code data}）及未读数（{@code unreadCount}）的 {@link AjaxResult}，供前端展示消息徽标与下拉列表。</li>
     * </ul>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为最新最多 5 条正常公告列表，附加字段 {@code unreadCount} 为其中未读条数
     */
    @GetMapping("/listTop")
    @ResponseBody
    public AjaxResult listTop()
    {
        Long userId = getUserId();
        // 顶部通知栏仅展示最新 5 条正常状态公告，在 SQL 层直接限流并关联个人已读状态
        List<SysNotice> list = noticeReadService.selectNoticeListWithReadStatus(userId, 5);
        // 统计当前展示列表中的未读条数，用于前端角标提示
        long unreadCount = list.stream().filter(n -> !n.getIsRead()).count();
        AjaxResult result = AjaxResult.success(list);
        result.put("unreadCount", unreadCount);
        return result;
    }

    /**
     * 标记单条公告为当前用户已读
     * <p>
     * 业务流程：获取当前登录用户 ID，向 {@code sys_notice_read} 写入一条（{@code noticeId}, {@code userId}）已读记录（Mapper 层采用 {@code insert ignore} 保证重复点击幂等）。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单条幂等插入自动提交；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受全局认证拦截保护（需已登录），用户 ID 严格取自当前登录态；</li>
     *     <li>参数校验：未加 {@code @Validated}，接收表单/查询参数 {@code noticeId}。</li>
     * </ul>
     * <p>
     * 边界与并发：
     * - 并发重复标记同一条公告时，依赖 {@code sys_notice_read} 唯一约束与 {@code insert ignore} 实现幂等，不会报主键或唯一索引冲突；
     * - 若 {@code noticeId} 为 {@code null} 将导致数据库非空字段报错。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端点击查看公告或手动点击已读时调用 {@code POST /system/notice/markRead}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUserId()} 与 {@link BaseController#success()}；</li>
     *     <li>下游交互：Controller {@code POST /system/notice/markRead} → {@code ISysNoticeReadService#markRead(noticeId, userId)} → {@code SysNoticeReadMapper#insertNoticeRead} → 数据库表 {@code sys_notice_read}；</li>
     *     <li>返回流向：返回 {@link AjaxResult#success()}，前端据此更新该条公告已读样式并扣减未读角标。</li>
     * </ul>
     *
     * @param noticeId 需要标记为已读的公告 ID（请求参数）
     * @return {@link AjaxResult} 统一响应对象，成功返回操作成功
     */
    @PostMapping("/markRead")
    @ResponseBody
    public AjaxResult markRead(Long noticeId)
    {
        // 用户 ID 必须从服务端安全上下文获取，禁止由请求参数指定他人已读状态
        Long userId = getUserId();
        noticeReadService.markRead(noticeId, userId);
        return success();
    }

    /**
     * 批量标记多条公告为当前用户已读
     * <p>
     * 业务流程：
     * 1. 获取当前登录用户 ID；
     * 2. 使用 {@link Convert#toLongArray(String)} 将逗号分隔的公告 ID 字符串解析为 {@code Long[]}；
     * 3. 委托 {@link ISysNoticeReadService#markReadBatch(Long, Long[])} 批量写入已读记录（SQL 使用 {@code insert ignore} 保证幂等）。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：Controller 无 {@code @Transactional}，单条批量 {@code insert ignore} 语句原子执行；</li>
     *     <li>权限：无 {@code @PreAuthorize} 注解，受全局认证拦截保护（需已登录）；</li>
     *     <li>参数校验：未加 {@code @Validated}，约定 {@code ids} 为逗号分隔的整型 ID 字符串。</li>
     * </ul>
     * <p>
     * 边界与异常：当 {@code ids} 为空串或 {@code null} 时，{@link Convert#toLongArray(String)} 返回空数组，{@code SysNoticeReadServiceImpl#markReadBatch} 内部会直接早退返回而不执行 SQL，避免空 {@code VALUES} 语法错误。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端通知弹窗点击「全部已读」调用 {@code POST /system/notice/markReadAll}；</li>
     *     <li>内部依赖：调用 {@link BaseController#getUserId()}、{@link Convert#toLongArray(String)} 与 {@link BaseController#success()}；</li>
     *     <li>下游交互：Controller {@code POST /system/notice/markReadAll} → {@code ISysNoticeReadService#markReadBatch} → {@code SysNoticeReadMapper#insertNoticeReadBatch} → 数据库表 {@code sys_notice_read}；</li>
     *     <li>返回流向：返回 {@link AjaxResult#success()}，前端据此清空未读提示。</li>
     * </ul>
     *
     * @param ids 待标记已读的公告 ID 列表字符串（逗号分隔，例如 {@code "1,2,3"}）
     * @return {@link AjaxResult} 统一响应对象，成功返回操作成功
     */
    @PostMapping("/markReadAll")
    @ResponseBody
    public AjaxResult markReadAll(String ids)
    {
        Long userId = getUserId();
        Long[] noticeIds = Convert.toLongArray(ids);
        noticeReadService.markReadBatch(userId, noticeIds);
        return success();
    }

    /**
     * 批量删除通知公告并级联清理已读记录
     * <p>
     * 核心业务逻辑步骤：
     * 1. 先调用 {@link ISysNoticeReadService#deleteByNoticeIds(Long[])} 删除 {@code sys_notice_read} 中关联的已读记录，防止遗留孤儿数据；
     * 2. 再调用 {@link ISysNoticeService#deleteNoticeByIds(Long[])} 批量删除 {@code sys_notice} 中的公告主记录。
     * <p>
     * 事务/权限/参数校验说明：
     * <ul>
     *     <li>事务：当前 Controller 与下游两个 Service 方法均未标注 {@code @Transactional}，两步删除分属独立 SQL 执行；</li>
     *     <li>权限：需具备 {@code system:notice:remove} 权限（{@code @PreAuthorize("@ss.hasPermi('system:notice:remove')")}），并记录操作日志（{@code BusinessType.DELETE}）；</li>
     *     <li>参数校验：路径参数 {@code noticeIds} 自动按逗号拆分为 {@code Long[]}。</li>
     * </ul>
     * <p>
     * 边界与异常：若传入的 {@code noticeIds} 在主表中均不存在，主表删除影响行数为 0，{@code toAjax(0)} 将返回失败提示；若传入空数组可能触发 Mapper {@code IN ()} 语法错误，调用方需至少传入一个有效 ID。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：通知公告管理列表「删除/批量删除」操作调用 {@code DELETE /system/notice/{noticeIds}}；</li>
     *     <li>内部依赖：调用 {@link BaseController#toAjax(int)}；</li>
     *     <li>下游交互：Controller {@code DELETE /system/notice/{noticeIds}} → {@code ISysNoticeReadService#deleteByNoticeIds}（{@code SysNoticeReadMapper#deleteByNoticeIds} 删 {@code sys_notice_read}）→ {@code ISysNoticeService#deleteNoticeByIds}（{@code SysNoticeMapper#deleteNoticeByIds} 删 {@code sys_notice}，审计日志异步写 {@code sys_oper_log}）；</li>
     *     <li>返回流向：返回 {@link AjaxResult} 删除结果，前端刷新公告列表。</li>
     * </ul>
     *
     * @param noticeIds 待删除的公告 ID 数组（路径参数，逗号分隔）
     * @return {@link AjaxResult} 统一响应对象，主表删除影响行数 {@code > 0} 时返回成功
     */
    @PreAuthorize("@ss.hasPermi('system:notice:remove')")
    @Log(title = "通知公告", businessType = BusinessType.DELETE)
    @DeleteMapping("/{noticeIds}")
    public AjaxResult remove(@PathVariable Long[] noticeIds)
    {
        // 先清理关联已读记录，避免删除主表公告后 sys_notice_read 残留无效引用数据
        noticeReadService.deleteByNoticeIds(noticeIds);
        return toAjax(noticeService.deleteNoticeByIds(noticeIds));
    }
}
