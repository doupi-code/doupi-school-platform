package com.doupi.recruit.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.enums.BusinessType;
import com.doupi.recruit.service.IDoupiSchoolPortalService;

/**
 * 官网 CMS 管理 - 门户配置与内容服务控制器
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与校园门户模块）<br>
 * <b>所属分层：</b>{@code Controller}（Spring MVC REST 控制器层，继承 {@link BaseController}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 面向管理后台 {@code /cms/portal} 路由提供官网门户基础配置（热线、标语、地址及公信力指标）的读取与更新能力，
 * 并提供官网教师名录、校园建筑与设施点位、常见问答（FAQ）的后台检索接口。</p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link IDoupiSchoolPortalService}：官网门户业务服务接口（实际实现为 {@code DoupiSchoolPortalServiceImpl}）。</li>
 *   <li>{@link BaseController} / {@link AjaxResult}：平台基础控制器与旧版后台管理统一响应体（{@code code/msg/data}）。</li>
 *   <li>{@link Log} / {@link BusinessType}：管理端操作日志 AOP 切面注解。</li>
 *   <li>Spring Security {@link PreAuthorize}（配合权限校验 Bean {@code @ss}）与 Spring Web MVC 注解。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 适用于学校行政及招生运营人员在管理后台可视化查看和修改汉外华襄复读中心官网的对外基础展示参数，
 * 区别于面向匿名访客的 {@code DoupiSchoolPublicController}（{@code /api/public/v1}）及新版 {@code doupi-cms} 公共内容服务。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>管理后台客户端经 HTTP 请求调用 {@code /cms/portal/config}、{@code /cms/portal/teachers}、
 *   {@code /cms/portal/facilities}、{@code /cms/portal/faqs}（需携带后台登录态及对应 {@code cms:*} 菜单权限）。</li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link IDoupiSchoolPortalService}（{@code DoupiSchoolPortalServiceImpl}）：读取/过滤内存门户数据集（{@code siteData}、{@code teacherList}、{@code facilityList}、{@code faqList}），
 *       并通过可选注入的 {@code ISysConfigService} 读写数据库表 {@code sys_config} 中的 {@code portal.*} 配置项。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/cms/portal")
public class DoupiSchoolCmsController extends BaseController
{
    /** 官网门户数据与配置服务（按接口注入，运行期由 DoupiSchoolPortalServiceImpl 提供实现） */
    @Autowired
    private IDoupiSchoolPortalService portalService;

    /**
     * 获取官网门户基础配置与公信力指标
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>经 Spring Security 校验当前后台用户具备 {@code cms:config:list} 权限；</li>
     *   <li>调用 {@link IDoupiSchoolPortalService#getSiteInfo()} 获取官网站点配置浅拷贝（若数据库 {@code sys_config} 存在 {@code portal.hotline}/{@code portal.address}/{@code portal.slogan} 则覆盖内存默认值）；</li>
     *   <li>通过 {@link BaseController#success(Object)} 包装为 {@link AjaxResult} 返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，仅只读查询）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('cms:config:list')")}，要求具备官网配置查看权限的后台已登录用户。</li>
     *   <li>参数校验：无请求入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未登录或缺少 {@code cms:config:list} 权限时由 Spring Security 拦截并返回 401/403；</li>
     *   <li>若底层 {@code ISysConfigService} 未装配或查询异常，{@code DoupiSchoolPortalServiceImpl} 内部静默降级返回内存初始配置，不中断接口响应。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：管理后台门户配置页发起 {@code GET /cms/portal/config}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code GET /cms/portal/config} → {@link IDoupiSchoolPortalService#getSiteInfo()} → {@code ISysConfigService#selectConfigByKey} → {@code SysConfigMapper} → 数据表 {@code sys_config}（同时合并内存 {@code siteData}）。</li>
     *   <li>返回流向：返回包含站点名称、热线、地址、标语、成果统计等字段的 {@link AjaxResult} 至管理后台前端展示。</li>
     * </ul></p>
     *
     * @return {@link AjaxResult}（{@code code=200}，{@code data} 为官网门户站点配置与公信力指标 {@link Map}）
     */
    @GetMapping("/config")
    @PreAuthorize("@ss.hasPermi('cms:config:list')")
    public AjaxResult getConfig()
    {
        // 直接复用门户服务的聚合配置视图（已融合内存默认文案与 sys_config 中的覆盖项）
        return success(portalService.getSiteInfo());
    }

    /**
     * 更新官网门户基础配置（热线、标语、地址等）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>经 Spring Security 校验 {@code cms:config:edit} 权限，并通过 {@link Log} 切面记录 {@code BusinessType.UPDATE} 审计日志；</li>
     *   <li>接收 JSON 请求体 {@code data} 并委托 {@link IDoupiSchoolPortalService#updateSiteInfo(Map)} 合并至内存 {@code siteData}；</li>
     *   <li>同步将 {@code hotlines}、{@code address}、{@code slogan}、{@code subtitle} 持久化到 {@code sys_config} 对应键（{@code portal.*}）；</li>
     *   <li>返回固定成功提示语的 {@link AjaxResult}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：Controller 与实现类均未标注 {@code @Transactional}，由底层 {@code ISysConfigService} 各自提交持久化。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")}，限制仅授权运营/管理员可写；配套 {@code @Log} 记录操作审计。</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；{@code @RequestBody} 要求请求体为合法 JSON 对象（不可缺失或语法错误）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>请求体非合法 JSON 时由 Spring MVC 抛出 {@code HttpMessageNotReadableException} 并交由全局异常处理器返回错误；</li>
     *   <li>{@code data} 为空 Map 时 {@code portalService.updateSiteInfo} 正常空操作返回；{@code hotlines} 兼容 {@code List<String>}（逗号拼接）与单值字符串；</li>
     *   <li>注意：若配置表持久化失败，{@code DoupiSchoolPortalServiceImpl} 会静默忽略异常以保留内存更新结果。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：管理后台门户配置保存操作发起 {@code PUT /cms/portal/config}。</li>
     *   <li>内部依赖：{@link BaseController#success(String)}、操作日志切面 {@link Log}（写入 {@code sys_oper_log}）。</li>
     *   <li>下游交互：{@code PUT /cms/portal/config} → {@link IDoupiSchoolPortalService#updateSiteInfo(Map)} → {@code ISysConfigService#selectConfigByKey}/{@code updateConfig}/{@code insertConfig} → {@code SysConfigMapper} → 数据表 {@code sys_config}。</li>
     *   <li>返回流向：返回 {@code AjaxResult.success("官网门户配置更新成功！")} 至后台前端提示保存成功。</li>
     * </ul></p>
     *
     * @param data 待更新的门户配置键值对（如 {@code hotlines}、{@code address}、{@code slogan}、{@code subtitle} 等）
     * @return {@link AjaxResult}（{@code code=200}，{@code msg="官网门户配置更新成功！"}）
     */
    @Log(title = "官网门户配置", businessType = BusinessType.UPDATE)
    @PutMapping("/config")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult updateConfig(@RequestBody Map<String, Object> data)
    {
        // 先委托服务层刷新内存态并按 portal.* 键同步落库 sys_config，再返回成功文案
        portalService.updateSiteInfo(data);
        return success("官网门户配置更新成功！");
    }

    /**
     * 获取官网教师名录
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验后台用户的 {@code cms:teacher:list} 权限；</li>
     *   <li>接收可选筛选条件 {@code group}、{@code category}、{@code subject}；</li>
     *   <li>调用 {@link IDoupiSchoolPortalService#getTeachers(String, String, String)} 对内置名师名录执行内存流式过滤并返回列表。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读过滤）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('cms:teacher:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}；三个查询参数均为 {@code required = false}，可为空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>任一筛选参数为 {@code null} 或空串时表示忽略该维度过滤；无匹配教师时返回空列表 {@code []} 而非 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：管理后台师资管理模块发起 {@code GET /cms/portal/teachers}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code GET /cms/portal/teachers} → {@link IDoupiSchoolPortalService#getTeachers(String, String, String)}（读取内存 {@code teacherList}，不直接访问数据库表）。</li>
     *   <li>返回流向：返回包含教师档案摘要列表的 {@link AjaxResult} 给后台前端表格展示。</li>
     * </ul></p>
     *
     * @param group    师资层级分组过滤条件（可选，如 {@code principal}、{@code special}、{@code backbone}）
     * @param category 岗位类别过滤条件（可选，如 {@code management} 管理层、{@code faculty} 一线教师）
     * @param subject  任教学科过滤条件（可选，如 {@code 语文}、{@code 数学}、{@code 化学} 等）
     * @return {@link AjaxResult}（{@code data} 为符合筛选条件的教师信息 {@code List<Map<String, Object>>}）
     */
    @GetMapping("/teachers")
    @PreAuthorize("@ss.hasPermi('cms:teacher:list')")
    public AjaxResult getTeachers(@RequestParam(required = false) String group,
                                  @RequestParam(required = false) String category,
                                  @RequestParam(required = false) String subject)
    {
        return success(portalService.getTeachers(group, category, subject));
    }

    /**
     * 获取官网建筑与设施列表
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验后台用户的 {@code cms:campus:list} 权限；</li>
     *   <li>将可选区域参数 {@code zone} 传入 {@link IDoupiSchoolPortalService#getFacilities(String)} 过滤校园设施列表并封装返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读过滤）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('cms:campus:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}；{@code zone} 为可选查询参数。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code zone} 为 {@code null}、空串或 {@code "全部"} 时，服务层返回全部校园设施点位；未匹配时返回空列表。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：管理后台校园设施导览模块发起 {@code GET /cms/portal/facilities}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code GET /cms/portal/facilities} → {@link IDoupiSchoolPortalService#getFacilities(String)}（读取内存 {@code facilityList}，不直接访问数据库表）。</li>
     *   <li>返回流向：返回包含设施点位 {@code List<Map<String, Object>>} 的 {@link AjaxResult} 至后台前端。</li>
     * </ul></p>
     *
     * @param zone 校园功能区过滤条件（可选，传入 {@code null}、空串或 {@code "全部"} 时返回全量设施）
     * @return {@link AjaxResult}（{@code data} 为校园设施与导览点位列表）
     */
    @GetMapping("/facilities")
    @PreAuthorize("@ss.hasPermi('cms:campus:list')")
    public AjaxResult getFacilities(@RequestParam(required = false) String zone)
    {
        return success(portalService.getFacilities(zone));
    }

    /**
     * 获取官网常见问答列表
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>校验后台用户的 {@code cms:faq:list} 权限；</li>
     *   <li>调用 {@link IDoupiSchoolPortalService#getFaqs(String)} 按可选 {@code category} 过滤常见问答条目并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（纯内存只读过滤）。</li>
     *   <li>权限校验：{@code @PreAuthorize("@ss.hasPermi('cms:faq:list')")}。</li>
     *   <li>参数校验：无 {@code @Validated}；{@code category} 为可选查询参数。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code category} 为 {@code null}、空串或 {@code "全部"} 时返回全量 FAQ；未命中任何类别时返回空列表。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：管理后台 FAQ 管理页发起 {@code GET /cms/portal/faqs}。</li>
     *   <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code GET /cms/portal/faqs} → {@link IDoupiSchoolPortalService#getFaqs(String)}（读取内存 {@code faqList}，不直接访问数据库表）。</li>
     *   <li>返回流向：返回包含问答列表 {@code List<Map<String, Object>>} 的 {@link AjaxResult} 至后台前端。</li>
     * </ul></p>
     *
     * @param category 问答分类过滤条件（可选，如 {@code 报名}、{@code 费用}、{@code 课程}、{@code 住宿} 等；为 {@code null}/空/{@code "全部"} 时不过滤）
     * @return {@link AjaxResult}（{@code data} 为常见问答条目列表）
     */
    @GetMapping("/faqs")
    @PreAuthorize("@ss.hasPermi('cms:faq:list')")
    public AjaxResult getFaqs(@RequestParam(required = false) String category)
    {
        return success(portalService.getFaqs(category));
    }
}
