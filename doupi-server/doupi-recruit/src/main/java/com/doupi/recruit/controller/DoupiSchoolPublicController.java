package com.doupi.recruit.controller;

import java.text.SimpleDateFormat;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.doupi.common.annotation.Anonymous;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;
import com.doupi.recruit.service.IDoupiSchoolPortalService;

/**
 * 汉外华襄复读中心 - 官方网站公共门户网关控制器
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与校园门户模块）<br>
 * <b>所属分层：</b>{@code Controller}（Spring MVC REST 控制器层，继承 {@link BaseController}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 挂载路由前缀 {@code /api/public/v1} 并标注 {@link Anonymous} 与 {@link CrossOrigin}，
 * 作为官方网站（Web 客户端）免登录公开访问入口，统一提供：
 * <ol>
 *   <li>站点头图与基础公开配置查询（经 {@code PublicCmsService} 白名单清洗）；</li>
 *   <li>校园资讯与通知公告列表及正文详情查询（经 {@code PublicCmsService} 已发布快照门禁投影）；</li>
 *   <li>师资名录、班型规划、校园设施导览与常见问答（FAQ）检索；</li>
 *   <li>对已下线的匿名预约提交与手机号查单旧接口执行显式 {@code 410 Gone} 拦截，强制引导至小程序实名微信预约体系。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link com.doupi.cms.service.PublicCmsService}（来自 {@code doupi-cms} 模块）：公开内容投影与安全清洗服务，负责白名单过滤、XSS 清洗及已发布快照查询。</li>
 *   <li>{@link IDoupiSchoolPortalService}：官网门户师资、班型、设施与 FAQ 数据服务（实现类 {@code DoupiSchoolPortalServiceImpl}）。</li>
 *   <li>{@link IDoupiRecruitAppointmentService}：旧版预约服务引用（当前控制器中已停用旧版匿名预约写/查通道，保留字段以维持历史 Bean 依赖兼容）。</li>
 *   <li>{@link Anonymous} / {@link BaseController} / {@link AjaxResult}：平台匿名放行注解与通用响应封装。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 服务于 React 官方网站前台（{@code doupi-web-client-react/src/api/portal.ts}），向未登录访客展示学校办学成果、名师介绍、招生公告与校园环境；
 * 涉及访客个人隐私与名额并发的“预约/查单”业务已收敛至 {@code MiniPublicController}（{@code /api/v1/public/appointments*}），本控制器不再受理此类请求。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Web 官网前端 {@code doupi-web-client-react/src/api/portal.ts}（{@code baseURL: '/api/public/v1'}）发起的公开浏览与历史兼容请求。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@code PublicCmsService} → {@code PublicCmsMapper} → MySQL 表 {@code doupi_cms_config}、{@code doupi_cms_article}；</li>
 *       <li>{@link IDoupiSchoolPortalService}（{@code DoupiSchoolPortalServiceImpl}）→ 读取内存门户目录数据集（{@code teacherList}、{@code classPlanList}、{@code facilityList}、{@code faqList}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
@Anonymous
@RestController
@RequestMapping("/api/public/v1")
@CrossOrigin(origins = "*")
public class DoupiSchoolPublicController extends BaseController
{
    /** 控制器运行日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(DoupiSchoolPublicController.class);

    /** 跨模块注入的公开 CMS 安全投影服务（负责站点白名单配置与已发布资讯/公告查询） */
    @Autowired
    private com.doupi.cms.service.PublicCmsService publicContent;

    /** 官网门户基础目录服务（负责师资、班型、校园设施与常见问答数据查询） */
    @Autowired
    private IDoupiSchoolPortalService portalService;

    /** 历史预约业务服务依赖（旧预约接口已返回 410 下线，保留注入以维持既有装配兼容） */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 1. 获取站点设置、公信力数字、联系方式
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link com.doupi.cms.service.PublicCmsService#site()} 读取经过 SQL 与 Java 双层白名单过滤及纯文本清洗的站点配置；</li>
     *   <li>解包外层结构中的 {@code "config"} 节点并包装为 {@link AjaxResult} 返回，保持与官网前端旧数据结构兼容。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：类级别标注 {@code @Anonymous}，允许未登录匿名访客访问。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>敏感配置键已被 {@code PublicCmsService} 白名单剔除，仅返回允许公开字段；配置为空时返回空 Map；底层数据库异常由全局异常处理器兜底。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getSiteInfo()} 发起 {@code GET /api/public/v1/site}。</li>
     *   <li>内部依赖：{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/site} → {@code PublicCmsService#site()} → {@code PublicCmsMapper#config()} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：返回 {@code AjaxResult}（{@code data} 为站点公开配置键值对 Map）给 Web 官网页头、页脚及联系模块渲染。</li>
     * </ul></p>
     *
     * @return {@link AjaxResult}（{@code code=200}，{@code data} 为脱敏清洗后的站点公开配置 Map）
     */
    @GetMapping("/site")
    public AjaxResult getSite()
    {
        // 解包 PublicCmsService.site() 的 {"config": ...} 外壳，兼容旧版 /api/public/v1/site 扁平返回契约
        return AjaxResult.success(publicContent.site().get("config"));
    }

    /**
     * 2. 提交访校/咨询预约（已下线拦截入口）
     *
     * <p><b>核心业务逻辑：</b>
     * 直接拒绝 Web 匿名表单提交，抛出状态码 {@code 410} 的 {@link com.doupi.common.exception.ServiceException}，
     * 提示访客跳转学校微信小程序使用本人微信实名及招生邀请码体系完成预约。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}（因方法直接返回 410 下线提示，不执行任何业务读写）。</li>
     *   <li>参数校验：仅接收 JSON 请求体保证路由签名兼容，不做业务写入。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>固定抛出 {@code ServiceException("预约入口已升级，请使用学校小程序本人预约", 410)}；</li>
     *   <li>若请求体不是合法 JSON 对象，Spring MVC 会在进入方法前抛出 {@code HttpMessageNotReadableException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：旧版官网 {@code portalApi.submitBooking()} 或历史书签发起 {@code POST /api/public/v1/bookings}。</li>
     *   <li>内部依赖：构造并抛出 {@link com.doupi.common.exception.ServiceException}（状态码 {@code 410}）。</li>
     *   <li>下游交互：无 Service/Mapper/数据库表交互（已彻底阻断旧匿名写库路径，防止伪造预约与刷单）。</li>
     *   <li>返回流向：异常由全局异常处理器转换为 {@code code=410} 失败响应返回前端引导升级。</li>
     * </ul></p>
     *
     * @param req 历史兼容的预约表单请求体（本方法不再消费其内容）
     * @return 正常路径不会返回，固定抛出 410 {@code ServiceException}
     * @throws com.doupi.common.exception.ServiceException 固定抛出状态码 {@code 410}（Gone）提示入口已升级
     */
    @PostMapping("/bookings")
    public AjaxResult submitBooking(@RequestBody Map<String, Object> req)
    {
        // 禁止无身份认证的 Web 匿名预约写库，统一收口到小程序本人微信+邀请码体系（410 表示旧入口永久下线）
        throw new com.doupi.common.exception.ServiceException("预约入口已升级，请使用学校小程序本人预约", 410);
    }

    /**
     * 3. 手机号查询预约进度与核销凭证（已下线拦截入口）
     *
     * <p><b>核心业务逻辑：</b>
     * 直接拒绝仅凭手机号的匿名查单请求，抛出状态码 {@code 410} 的 {@link com.doupi.common.exception.ServiceException}，
     * 阻断通过手机号枚举或越权查看他人预约信息与核销码的安全风险。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}（入口直接返回 410 阻断）。</li>
     *   <li>参数校验：要求查询参数 {@code phone} 存在以维持旧路由参数契约，实际不读取或落库。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>缺少 {@code phone} 查询参数时 Spring MVC 返回 400（{@code MissingServletRequestParameterException}）；</li>
     *   <li>传入 {@code phone} 后固定抛出 {@code ServiceException("手机号不能作为查单凭证，请使用本人预约", 410)}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：旧版官网 {@code portalApi.queryBookings()} 发起 {@code GET /api/public/v1/bookings/query?phone=xxx}。</li>
     *   <li>内部依赖：构造并抛出 {@link com.doupi.common.exception.ServiceException}（状态码 {@code 410}）。</li>
     *   <li>下游交互：无 Service/Mapper/数据库表交互（防手机号撞库越权）。</li>
     *   <li>返回流向：异常由全局异常处理器转换为 {@code code=410} 提示响应返回调用方。</li>
     * </ul></p>
     *
     * @param phone 历史查询使用的手机号参数（已禁用作为查单凭证）
     * @return 正常路径不会返回，固定抛出 410 {@code ServiceException}
     * @throws com.doupi.common.exception.ServiceException 固定抛出状态码 {@code 410}（Gone）拒绝手机号查单
     */
    @GetMapping("/bookings/query")
    public AjaxResult queryBookings(@RequestParam("phone") String phone)
    {
        // 严格禁止凭手机号匿名反查预约与核销码，防止撞库泄露家长与学生敏感数据
        throw new com.doupi.common.exception.ServiceException("手机号不能作为查单凭证，请使用本人预约", 410);
    }

    /**
     * 4. 师资名录与团队列表
     *
     * <p><b>核心业务逻辑：</b>
     * 接收可选筛选参数 {@code group}、{@code category}、{@code subject}，委托 {@link IDoupiSchoolPortalService#getTeachers(String, String, String)}
     * 过滤并返回官网公开教师团队列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（内存只读列表）。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：三个参数均非必填，无注解校验。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>筛选参数为空或 {@code null} 时代表不过滤该条件；无匹配师资时返回空列表 {@code []}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getTeachers()} 发起 {@code GET /api/public/v1/teachers}。</li>
     *   <li>内部依赖：{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/teachers} → {@link IDoupiSchoolPortalService#getTeachers(String, String, String)}（读取内存 {@code teacherList}，无数据库表访问）。</li>
     *   <li>返回流向：返回包含教师卡片列表的 {@link AjaxResult} 至官网师资页面展示。</li>
     * </ul></p>
     *
     * @param group    师资分组（可选，如 {@code principal}/{@code special}/{@code backbone}）
     * @param category 岗位分类（可选，如 {@code management}/{@code faculty}）
     * @param subject  学科名称（可选，如 {@code 数学}、{@code 语文} 等）
     * @return {@link AjaxResult}（{@code data} 为师资列表 {@code List<Map<String, Object>>}）
     */
    @GetMapping("/teachers")
    public AjaxResult getTeachers(@RequestParam(value = "group", required = false) String group,
                                  @RequestParam(value = "category", required = false) String category,
                                  @RequestParam(value = "subject", required = false) String subject)
    {
        return AjaxResult.success(portalService.getTeachers(group, category, subject));
    }

    /**
     * 5. 教师档案详情
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>根据路径标识 {@code id}（支持教师主键或 {@code slug}）调用 {@link IDoupiSchoolPortalService#getTeacherById(String)}；</li>
     *   <li>若返回 {@code null}，返回业务错误码 {@code 40401} 与提示语“未找到该教师档案”；</li>
     *   <li>命中则返回完整教师履历、教学成果统计与寄语详情。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：路径变量 {@code id} 必填，无 {@code @Validated} 注解。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>教师不存在时通过 {@code AjaxResult.error(40401, "未找到该教师档案")} 返回 HTTP 200 + 业务码 40401（兼容官网前端拦截器逻辑）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getTeacherDetail(id)} 发起 {@code GET /api/public/v1/teachers/{id}}。</li>
     *   <li>内部依赖：{@link AjaxResult#error(int, String)}、{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/teachers/{id}} → {@link IDoupiSchoolPortalService#getTeacherById(String)}（检索内存 {@code teacherList}，无数据库表访问）。</li>
     *   <li>返回流向：返回教师档案详情或 {@code 40401} 错误响应至官网教师详情页。</li>
     * </ul></p>
     *
     * @param id 教师唯一标识或 URL slug（如 {@code wang-zhong}）
     * @return {@link AjaxResult}（命中时 {@code data} 为教师详情 Map；未命中时返回 {@code code=40401}）
     */
    @GetMapping("/teachers/{id}")
    public AjaxResult getTeacherDetail(@PathVariable("id") String id)
    {
        Map<String, Object> teacher = portalService.getTeacherById(id);
        if (teacher == null)
        {
            // 沿用旧门户约定的 40401 业务错误码，供官网详情页区分“资源不存在”状态
            return AjaxResult.error(40401, "未找到该教师档案");
        }
        return AjaxResult.success(teacher);
    }

    /**
     * 6. 校园资讯/公告列表
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>对缺省栏目 {@code kind} 兜底为 {@code "updates"}，对 {@code pageSize} 兜底为 {@code 20} 并限制上限不超过 {@code 50}；</li>
     *   <li>委托 {@link com.doupi.cms.service.PublicCmsService#articles(String, long, int)} 从最新游标（{@code after=0}）拉取已发布且已生效的公开资讯；</li>
     *   <li>从结果 Map 中提取 {@code "items"} 列表封装为 {@link AjaxResult} 返回，以兼容旧版列表接口直接返回数组的契约。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：无 Bean Validation；下游 {@code PublicCmsService#articles} 会校验 {@code kind} 仅允许 {@code "updates"}/{@code "notices"} 且 {@code limit} 在 {@code [1, 50]}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code pageSize} 超过 50 时被 {@code Math.min(..., 50)} 截断为 50，防止大页拉取；若传入 {@code <= 0} 或非法 {@code kind}，下游服务抛出 422 {@code ServiceException}；</li>
     *   <li>{@code category} 与 {@code page} 参数保留在方法签名上用于兼容前端历史传参，当前查询统一交由 {@code PublicCmsService} 基于游标 {@code 0} 返回首页已发布数据。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getArticles()} 发起 {@code GET /api/public/v1/articles}。</li>
     *   <li>内部依赖：{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/articles} → {@code PublicCmsService#articles(String, long, int)} → {@code PublicCmsMapper#articles} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回仅含已发布摘要的 {@code items} 数组给官网动态/公告列表页渲染。</li>
     * </ul></p>
     *
     * @param kind     资讯栏目类型（可选，默认 {@code "updates"}，支持 {@code "updates"} 与 {@code "notices"}）
     * @param category 历史兼容的子分类筛选参数（当前由底层 CMS 服务按 {@code kind} 统一投影，未单独传参）
     * @param page     历史兼容的页码参数（默认值 {@code "1"}，当前统一按游标 {@code 0} 查询最新列表）
     * @param pageSize 单页返回条数（默认值 {@code "20"}，最大限制 {@code 50}）
     * @return {@link AjaxResult}（{@code data} 为公开资讯摘要列表）
     */
    @GetMapping("/articles")
    public AjaxResult getArticles(@RequestParam(value = "kind", required = false) String kind,
                                  @RequestParam(value = "category", required = false) String category,
                                  @RequestParam(value = "page", defaultValue = "1") Integer page,
                                  @RequestParam(value = "pageSize", defaultValue = "20") Integer pageSize)
    {
        // kind 缺省回退 "updates"，pageSize 硬上限截断为 50 以匹配 PublicCmsService 的防刷约束，并提取 items 维持旧版数组结构
        return AjaxResult.success(publicContent.articles(kind == null ? "updates" : kind, 0, Math.min(pageSize == null ? 20 : pageSize, 50)).get("items"));
    }

    /**
     * 7. 资讯/公告正文详情
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>将路径中的字符串 {@code id} 解析为 {@code long} 并调用 {@link com.doupi.cms.service.PublicCmsService#article(long)} 获取已发布文章详情；</li>
     *   <li>若返回 {@code null}，按旧版约定返回 {@code 40401} 错误；否则返回经 HTML 清洗后的详情对象。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：无 Bean Validation；依赖 {@code Long.parseLong(id)} 解析数字主键。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code id} 非纯数字格式时会抛出 {@code NumberFormatException}；</li>
     *   <li>文章不存在、处于草稿态或未到发布时间时，{@code publicContent.article} 会直接抛出 404 {@code ServiceException}，防止侧信道探测未发布内容；{@code article == null} 分支作为防御性兜底保留；</li>
     *   <li>路径变量 {@code kind} 仅用于兼容旧版 {@code /articles/{kind}/{id}} REST 路由结构。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getArticleDetail(kind, id)} 发起 {@code GET /api/public/v1/articles/{kind}/{id}}。</li>
     *   <li>内部依赖：{@link Long#parseLong(String)}、{@link AjaxResult#error(int, String)}、{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/articles/{kind}/{id}} → {@code PublicCmsService#article(long)} → {@code PublicCmsMapper#article} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回包含标题、发布日期及纯文本清洗正文的 {@link AjaxResult} 至官网文章详情页。</li>
     * </ul></p>
     *
     * @param kind 历史路径兼容字段（如 {@code updates} 或 {@code notices"}）
     * @param id   资讯主键 ID 字符串（须可解析为长整型）
     * @return {@link AjaxResult}（成功时 {@code data} 为单篇资讯详情 Map；不存在时抛出 404 或返回 40401）
     */
    @GetMapping("/articles/{kind}/{id}")
    public AjaxResult getArticleDetail(@PathVariable("kind") String kind,
                                       @PathVariable("id") String id)
    {
        Map<String, Object> article = publicContent.article(Long.parseLong(id));
        if (article == null)
        {
            return AjaxResult.error(40401, "未找到该资讯或公告");
        }
        return AjaxResult.success(article);
    }

    /**
     * 8. 班型设置与名额查询
     *
     * <p><b>核心业务逻辑：</b>
     * 调用 {@link IDoupiSchoolPortalService#getClassPlans()} 返回复读中心预设班型及招生名额概览列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>数据源为服务内存初始化的 {@code classPlanList}，不会返回 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getClassPlans()} 发起 {@code GET /api/public/v1/class-plans}。</li>
     *   <li>内部依赖：{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/class-plans} → {@link IDoupiSchoolPortalService#getClassPlans()}（读取内存 {@code classPlanList}，无数据库表访问）。</li>
     *   <li>返回流向：返回班型设置列表至官网招生课程/班型页面。</li>
     * </ul></p>
     *
     * @return {@link AjaxResult}（{@code data} 为班型列表 {@code List<Map<String, Object>>}）
     */
    @GetMapping("/class-plans")
    public AjaxResult getClassPlans()
    {
        return AjaxResult.success(portalService.getClassPlans());
    }

    /**
     * 9. 校园设施建筑与点位
     *
     * <p><b>核心业务逻辑：</b>
     * 接收可选区域参数 {@code zone}，委托 {@link IDoupiSchoolPortalService#getFacilities(String)} 过滤并返回校园环境与建筑点位列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：无 Bean Validation；{@code zone} 为可选查询参数。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code zone} 为 {@code null}、空串或 {@code "全部"} 时返回全量设施点位；无匹配区域时返回空列表。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getFacilities(zone)} 发起 {@code GET /api/public/v1/facilities}。</li>
     *   <li>内部依赖：{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/facilities} → {@link IDoupiSchoolPortalService#getFacilities(String)}（读取内存 {@code facilityList}，无数据库表访问）。</li>
     *   <li>返回流向：返回设施点位列表至官网校园风貌/导览页。</li>
     * </ul></p>
     *
     * @param zone 校园功能区筛选参数（可选，如 {@code 教学区}、{@code 生活区}、{@code 全部}）
     * @return {@link AjaxResult}（{@code data} 为校园设施列表）
     */
    @GetMapping("/facilities")
    public AjaxResult getFacilities(@RequestParam(value = "zone", required = false) String zone)
    {
        return AjaxResult.success(portalService.getFacilities(zone));
    }

    /**
     * 10. 常见问题 FAQ
     *
     * <p><b>核心业务逻辑：</b>
     * 接收可选问答类别参数 {@code category}，委托 {@link IDoupiSchoolPortalService#getFaqs(String)} 筛选并返回招生及在校常见问题列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务。</li>
     *   <li>权限校验：类级别 {@code @Anonymous}，匿名可访问。</li>
     *   <li>参数校验：无 Bean Validation；{@code category} 为可选查询参数。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>{@code category} 为 {@code null}、空串或 {@code "全部"} 时返回全部 FAQ；未命中时返回空列表。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Web 官网 {@code portalApi.getFaqs(category)} 发起 {@code GET /api/public/v1/faqs}。</li>
     *   <li>内部依赖：{@link AjaxResult#success(Object)}。</li>
     *   <li>下游交互：{@code GET /api/public/v1/faqs} → {@link IDoupiSchoolPortalService#getFaqs(String)}（读取内存 {@code faqList}，无数据库表访问）。</li>
     *   <li>返回流向：返回 FAQ 问答条目列表至官网答疑页面。</li>
     * </ul></p>
     *
     * @param category 问答分类筛选参数（可选，如 {@code 报名}、{@code 费用}、{@code 课程}、{@code 住宿}、{@code 全部}）
     * @return {@link AjaxResult}（{@code data} 为 FAQ 条目列表）
     */
    @GetMapping("/faqs")
    public AjaxResult getFaqs(@RequestParam(value = "category", required = false) String category)
    {
        return AjaxResult.success(portalService.getFaqs(category));
    }
}
