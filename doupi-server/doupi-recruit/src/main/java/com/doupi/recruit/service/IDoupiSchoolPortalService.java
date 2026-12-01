package com.doupi.recruit.service;

import java.util.List;
import java.util.Map;

/**
 * 汉外华襄复读中心 - 官网门户数据与业务接口
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与校园门户模块）<br>
 * <b>所属分层：</b>{@code Service}（门户业务服务接口层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 定义汉外华襄复读中心官网门户及管理后台配置端所需的核心数据查询与配置更新契约，涵盖：
 * <ol>
 *   <li>站点基础配置与公信力成果指标读取及更新；</li>
 *   <li>师资名录筛选查询与教师档案详情查询；</li>
 *   <li>校园资讯/公告列表与详情查询（含数据库公告表与兜底静态数据双通道契约）；</li>
 *   <li>班型设置与学位名额、校园建筑设施导览、常见问答（FAQ）检索。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>仅依赖 JDK 标准集合类型 {@link java.util.List} 与 {@link java.util.Map} 传递非强类型门户视图数据，保持与旧版官网前端 JSON 结构的向后兼容；</li>
 *   <li>默认实现类 {@code com.doupi.recruit.service.impl.DoupiSchoolPortalServiceImpl} 可选注入 {@code ISysConfigService}（读写 {@code sys_config} 表）
 *   与 {@code ISysNoticeService}（读取 {@code sys_notice} 表），并结合内存初始化目录数据完成服务。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 统一服务于管理后台官网配置/内容浏览入口（{@code /cms/portal/*}）与 Web 官网公开展示入口（{@code /api/public/v1/*}）；
 * 其中官网公开端点的站点配置与资讯正文已逐步切换至 {@code doupi-cms} 模块的 {@code PublicCmsService}，师资、班型、设施、FAQ 及后台 {@code /cms/portal/config} 仍由本接口承接。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code DoupiSchoolCmsController}：调用 {@link #getSiteInfo()}、{@link #updateSiteInfo(Map)}、{@link #getTeachers(String, String, String)}、{@link #getFacilities(String)}、{@link #getFaqs(String)}；</li>
 *       <li>{@code DoupiSchoolPublicController}：调用 {@link #getTeachers(String, String, String)}、{@link #getTeacherById(String)}、{@link #getClassPlans()}、{@link #getFacilities(String)}、{@link #getFaqs(String)}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>实现类 {@code DoupiSchoolPortalServiceImpl} → 内存门户数据集（{@code siteData}、{@code teacherList}、{@code articleList}、{@code classPlanList}、{@code facilityList}、{@code faqList}）；</li>
 *       <li>实现类可选依赖 {@code ISysConfigService}（表 {@code sys_config}）与 {@code ISysNoticeService}（表 {@code sys_notice}）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 *
 * @author doupi
 */
public interface IDoupiSchoolPortalService
{
    /**
     * 获取站点配置与公信力统计
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>从门户默认站点配置快照（名称、标语、地址、热线、成果指标、校园参数、办学特色、优秀学子案例等）构建浅拷贝视图；</li>
     *   <li>若底层配置服务可用，优先读取持久化键 {@code portal.hotline}、{@code portal.address}、{@code portal.slogan} 覆盖对应默认值。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读接口）。</li>
     *   <li>权限校验：接口层无安全注解；由上游 {@code DoupiSchoolCmsController#getConfig()} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 控制管理端访问权限。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 返回浅拷贝 {@link Map}，防止调用方直接修改内部共享状态；当数据库配置服务未装配或查询异常时，实现类静默降级为内存默认配置，不抛出异常。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getConfig()}（{@code GET /cms/portal/config}）。</li>
     *   <li>内部依赖：无（接口契约方法，由 {@code DoupiSchoolPortalServiceImpl#getSiteInfo()} 实现）。</li>
     *   <li>下游交互：{@code GET /cms/portal/config} → {@code DoupiSchoolPortalServiceImpl#getSiteInfo()} → {@code ISysConfigService#selectConfigByKey} → {@code SysConfigMapper} → 数据表 {@code sys_config}（并合并内存 {@code siteData}）。</li>
     *   <li>返回流向：返回包含站点基础信息与公信力统计的 {@link Map} 给控制器包装为 {@code AjaxResult} 响应。</li>
     * </ul></p>
     *
     * @return 站点配置与公信力统计键值对（包含 {@code siteName}、{@code hotlines}、{@code address}、{@code slogan}、{@code results}、{@code campusStats}、{@code reasons}、{@code successStories} 等字段）
     */
    Map<String, Object> getSiteInfo();

    /**
     * 获取教师名录（支持 group, category, subject 筛选）
     *
     * <p><b>核心业务逻辑：</b>
     * 按传入的可选分组、岗位类别与学科条件对教师名录集合执行多维度等值过滤，返回匹配的教师摘要与履历列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解；管理端由 {@code DoupiSchoolCmsController#getTeachers} 校验 {@code cms:teacher:list} 权限，官网公开端由 {@code DoupiSchoolPublicController} 标注 {@code @Anonymous} 放行。</li>
     *   <li>参数校验：无 Bean Validation；三个筛选参数均允许为 {@code null} 或空字符串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 任一参数为 {@code null} 或空串时不参与过滤（即全量放行该维度）；无匹配教师时返回空列表 {@code []} 而非 {@code null}；不抛出业务异常。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getTeachers}（{@code GET /cms/portal/teachers}）与 {@code DoupiSchoolPublicController#getTeachers}（{@code GET /api/public/v1/teachers}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#getTeachers} 实现）。</li>
     *   <li>下游交互：读取实现类内存初始化集合 {@code teacherList}，不访问数据库表。</li>
     *   <li>返回流向：返回教师卡片 {@code List<Map<String, Object>>} 给对应控制器封装响应。</li>
     * </ul></p>
     *
     * @param group    师资层级分组（可选，如 {@code principal}、{@code special}、{@code backbone}；{@code null} 或空串表示不限）
     * @param category 岗位分类（可选，如 {@code management}、{@code faculty}；{@code null} 或空串表示不限）
     * @param subject  任教学科（可选，如 {@code 语文}、{@code 数学}、{@code 化学}；{@code null} 或空串表示不限）
     * @return 符合筛选条件的教师信息列表（无匹配时返回空集合）
     */
    List<Map<String, Object>> getTeachers(String group, String category, String subject);

    /**
     * 获取单个教师档案详情
     *
     * <p><b>核心业务逻辑：</b>
     * 根据教师唯一标识 {@code id}（兼容主键 ID 或 URL {@code slug}）匹配教师名录并返回完整教师档案。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解；由上游 {@code DoupiSchoolPublicController#getTeacherDetail} 在 {@code @Anonymous} 下对外公开。</li>
     *   <li>参数校验：无 Bean Validation；注意实现类直接调用 {@code id.equals(...)}，调用前须确保 {@code id} 非 {@code null}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>未找到匹配教师时返回 {@code null}，由上游控制器返回 {@code 40401} 错误码；</li>
     *   <li>若传入 {@code id == null}，默认实现会触发 {@link NullPointerException}（实际由 Spring MVC {@code @PathVariable} 保证非空）。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolPublicController#getTeacherDetail}（{@code GET /api/public/v1/teachers/{id}}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#getTeacherById} 实现）。</li>
     *   <li>下游交互：遍历实现类内存集合 {@code teacherList}，不访问数据库表。</li>
     *   <li>返回流向：返回教师档案 {@link Map}（或 {@code null}）至公开门户控制器用于详情页渲染或 40401 提示。</li>
     * </ul></p>
     *
     * @param id 教师唯一标识或 URL slug（非空字符串，如 {@code wang-zhong}）
     * @return 教师档案详情 {@link Map}，未命中时返回 {@code null}
     */
    Map<String, Object> getTeacherById(String id);

    /**
     * 获取校园资讯与公告列表（支持 kind, category 筛选）
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>优先尝试从系统通知公告服务检索状态正常的已发布公告并转换为门户资讯结构；</li>
     *   <li>若系统公告服务未装配、无有效动态记录或查询异常，则回退至内置静态资讯列表并按 {@code kind} 与 {@code category} 过滤。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解（由具体调用控制器决定）。</li>
     *   <li>参数校验：无注解校验；所有过滤及分页参数均允许为空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 实现类对 {@code ISysNoticeService} 查询异常采取静默兜底回退内存列表的策略；当前实现中 {@code page} 与 {@code pageSize} 保留为兼容签名参数；无匹配记录时返回空列表。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：本接口方法当前在同模块 {@code DoupiSchoolPortalServiceImpl#getArticles} 实现（注：{@code DoupiSchoolPublicController#getArticles} 已切换至 {@code PublicCmsService#articles}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#getArticles} 实现）。</li>
     *   <li>下游交互：{@code DoupiSchoolPortalServiceImpl#getArticles} → {@code ISysNoticeService#selectNoticeList} → {@code SysNoticeMapper} → 数据表 {@code sys_notice}（降级时读取内存 {@code articleList}）。</li>
     *   <li>返回流向：返回格式化后的资讯/公告条目列表（含 {@code id}、{@code title}、{@code date}、{@code category}、{@code kind}、{@code summary}、{@code content}）。</li>
     * </ul></p>
     *
     * @param kind     资讯栏目类型（可选，如 {@code notices} 通知公告、{@code updates} 高招资讯）
     * @param category 资讯分类名称（可选，如 {@code 通知公告}、{@code 高招资讯}）
     * @param page     预留分页页码（可选，用于接口签名兼容）
     * @param pageSize 预留每页条数（可选，用于接口签名兼容）
     * @return 资讯与公告条目 {@code List<Map<String, Object>>}
     */
    List<Map<String, Object>> getArticles(String kind, String category, Integer page, Integer pageSize);

    /**
     * 获取资讯详情
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>优先尝试将 {@code id} 解析为长整型并从系统公告表查询对应公告详情；</li>
     *   <li>若查询未命中、{@code id} 非数字或公告服务不可用，则回退至内置静态资讯列表按 {@code id} 与可选 {@code kind} 查找。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解。</li>
     *   <li>参数校验：无注解校验；{@code kind} 允许为空，{@code id} 建议非空字符串。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 当 {@code id} 无法转为 {@code Long}（如静态文章 ID）或数据库查询异常时，实现类内部捕获异常并降级匹配内存 {@code articleList}；均未命中时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：接口契约方法，由 {@code DoupiSchoolPortalServiceImpl#getArticleDetail} 实现（注：{@code DoupiSchoolPublicController#getArticleDetail} 已切换至 {@code PublicCmsService#article}）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@code DoupiSchoolPortalServiceImpl#getArticleDetail} → {@code ISysNoticeService#selectNoticeById} → {@code SysNoticeMapper} → 数据表 {@code sys_notice}（降级时读取内存 {@code articleList}）。</li>
     *   <li>返回流向：返回单篇资讯详情 {@link Map}，未找到时返回 {@code null}。</li>
     * </ul></p>
     *
     * @param kind 栏目类型（可选，为 {@code null} 或空串时不限制静态列表的 {@code kind} 匹配）
     * @param id   资讯或公告主键标识
     * @return 单篇资讯详情 {@link Map}，未找到时返回 {@code null}
     */
    Map<String, Object> getArticleDetail(String kind, String id);

    /**
     * 获取班型设置与学位名额
     *
     * <p><b>核心业务逻辑：</b>
     * 返回复读中心各招生班型（名称、招生规模、教学定位、名额配置等）的展示目录列表。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解；由 {@code DoupiSchoolPublicController#getClassPlans} 匿名公开。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 返回应用启动时初始化完成的内存目录列表，正常情况下非 {@code null}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolPublicController#getClassPlans()}（{@code GET /api/public/v1/class-plans}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#getClassPlans} 实现）。</li>
     *   <li>下游交互：读取内存集合 {@code classPlanList}，无数据库交互。</li>
     *   <li>返回流向：返回班型设置列表至官网控制器包装为 {@code AjaxResult} 返回前端。</li>
     * </ul></p>
     *
     * @return 班型与招生名额配置列表
     */
    List<Map<String, Object>> getClassPlans();

    /**
     * 获取校园设施与导览点位（支持 zone 区域筛选）
     *
     * <p><b>核心业务逻辑：</b>
     * 按校园功能区域 {@code zone} 筛选校园建筑与教学/生活设施导览点位，若未指定特定区域则返回全部点位。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解；管理端由 {@code DoupiSchoolCmsController#getFacilities} 校验 {@code cms:campus:list}，官网端由 {@code DoupiSchoolPublicController#getFacilities} 匿名公开。</li>
     *   <li>参数校验：无 Bean Validation；{@code zone} 允许为空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code zone} 为 {@code null}、空字符串或 {@code "全部"} 时视为不过滤并返回全量设施；无匹配区域时返回空列表。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getFacilities}（{@code GET /cms/portal/facilities}）与 {@code DoupiSchoolPublicController#getFacilities}（{@code GET /api/public/v1/facilities}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#getFacilities} 实现）。</li>
     *   <li>下游交互：读取内存集合 {@code facilityList}，无数据库交互。</li>
     *   <li>返回流向：返回校园设施导览点位列表给对应控制器响应前端。</li>
     * </ul></p>
     *
     * @param zone 校园功能区筛选条件（可选，传入 {@code null}、空串或 {@code "全部"} 返回全量）
     * @return 符合区域条件的校园设施点位列表
     */
    List<Map<String, Object>> getFacilities(String zone);

    /**
     * 获取常见问答（支持 category 类别筛选）
     *
     * <p><b>核心业务逻辑：</b>
     * 按问答类别 {@code category} 过滤招生政策、收费、课程与住宿等常见问答条目。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：接口层无注解；管理端由 {@code DoupiSchoolCmsController#getFaqs} 校验 {@code cms:faq:list}，官网端由 {@code DoupiSchoolPublicController#getFaqs} 匿名公开。</li>
     *   <li>参数校验：无 Bean Validation；{@code category} 允许为空。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code category} 为 {@code null}、空串或 {@code "全部"} 时返回全部 FAQ；未匹配任何类别时返回空列表。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#getFaqs}（{@code GET /cms/portal/faqs}）与 {@code DoupiSchoolPublicController#getFaqs}（{@code GET /api/public/v1/faqs}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#getFaqs} 实现）。</li>
     *   <li>下游交互：读取内存集合 {@code faqList}，无数据库交互。</li>
     *   <li>返回流向：返回常见问答条目列表给控制器输出至前端展示。</li>
     * </ul></p>
     *
     * @param category 问答分类筛选条件（可选，传入 {@code null}、空串或 {@code "全部"} 返回全量）
     * @return 符合分类条件的 FAQ 列表
     */
    List<Map<String, Object>> getFaqs(String category);

    /**
     * 更新站点配置与门户参数
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>将请求中的门户键值批量合并写入内存站点配置；</li>
     *   <li>若包含 {@code hotlines}、{@code address}、{@code slogan}、{@code subtitle} 且系统配置服务可用，同步按 {@code portal.*} 键新增或更新至系统配置表。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：接口与实现均未标注 {@code @Transactional}，由底层 {@code ISysConfigService} 逐条写入配置。</li>
     *   <li>权限校验：接口层无注解；由上游 {@code DoupiSchoolCmsController#updateConfig} 校验 {@code cms:config:edit} 权限并记录 {@code @Log} 审计日志。</li>
     *   <li>参数校验：无 Bean Validation；{@code data} 为 {@code null} 时安全返回。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code data} 为 {@code null} 时直接忽略返回；{@code hotlines} 支持列表（逗号拼接持久化）和单值；底层持久化异常会被实现类捕获忽略，不中断调用。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiSchoolCmsController#updateConfig}（{@code PUT /cms/portal/config}）。</li>
     *   <li>内部依赖：无（由 {@code DoupiSchoolPortalServiceImpl#updateSiteInfo} 及其私有方法 {@code saveOrUpdateConfig} 实现）。</li>
     *   <li>下游交互：{@code PUT /cms/portal/config} → {@code DoupiSchoolPortalServiceImpl#updateSiteInfo} → {@code ISysConfigService#selectConfigByKey}/{@code updateConfig}/{@code insertConfig} → {@code SysConfigMapper} → 数据表 {@code sys_config}（同时更新内存 {@code siteData}）。</li>
     *   <li>返回流向：无返回值（{@code void}），更新结果直接生效于内存视图与配置表并由控制器返回成功消息。</li>
     * </ul></p>
     *
     * @param data 待更新的站点配置键值对（允许为 {@code null} 或仅含部分变更字段）
     */
    void updateSiteInfo(Map<String, Object> data);
}
