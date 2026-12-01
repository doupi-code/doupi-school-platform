package com.doupi.cms.controller;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.cms.domain.*;
import com.doupi.cms.service.ICmsPortalService;

/**
 * 官网CMS管理后台服务控制器 (doupi-cms独立模块)
 * <p>
 * 所属分层：Controller（Web 接入层 / REST 接口控制器）
 * 所属模块：doupi-cms（校园官网内容管理模块）
 * 路由前缀：/cms
 * <p>
 * 核心职责与功能定位：
 * 统一对外暴露校园官网六大核心运营内容资源的后台管理 RESTful 接口，覆盖：
 * 1. 门户参数配置（/cms/config）：站点名称、联系方式、ICP 备案与协议文案等键值对的整体读取与批量 Upsert；
 * 2. 公文与资讯库（/cms/article/**）：高招资讯与校园公告的列表、详情、新增、编辑（自动绑定服务端操作人并同步公开版本）及批量删除；
 * 3. 名师天团库（/cms/teacher/**）：校级领导与学科名师档案的增删改查；
 * 4. 校园设施库（/cms/facility/**）：教学/运动/生活/生态场馆实景与介绍的增删改查；
 * 5. 轮播横幅库（/cms/banner/**）：多端（all/pc/mobile）首页海报横幅的增删改查；
 * 6. 常见问答库（/cms/faq/**）：报名/费用/课程等招生常见问答的增删改查。
 * <p>
 * 核心依赖组件与第三方库：
 * - Spring Web MVC（@RestController、@RequestMapping、@GetMapping/@PostMapping/@PutMapping/@DeleteMapping）：请求路由、Query 参数绑定与 JSON 请求体反序列化。
 * - Spring Security（@PreAuthorize）：基于细粒度菜单权限串（cms:{resource}:list|add|edit|remove）进行方法级鉴权。
 * - 公共基础组件：BaseController（{@code getDataTable}、{@code success}、{@code toAjax}、{@code getUsername}）、AjaxResult、TableDataInfo、@Log（AOP 操作审计日志切面）。
 * - 业务服务层：ICmsPortalService（负责六类 CMS 资源的 MySQL 持久化及公文发布版本同步）。
 * <p>
 * 业务定位与适用场景：
 * 面向学校宣传办、校办及教务行政人员，由 React 管理后台「官网内容管理」各子模块调用，
 * 所有写入结果实时落库 MySQL，供对外官网公开接口（PublicCmsV1Controller / CmsPublicController）读取展示。
 * <p>
 * 【调用总览】
 * - 上游调用方：
 *   1. 管理后台前端 API 封装：doupi-web-admin-react/src/api/cms/ 目录下的 config.ts、article.ts、teacher.ts、facility.ts、banner.ts、faq.ts
 *   2. 管理后台前端页面：doupi-web-admin-react/src/pages/cms/ 目录下的 config、article、teacher、facility、banner、faq 页面组件
 * - 下游依赖：
 *   1. 业务服务层：ICmsPortalService -> CmsPortalServiceImpl
 *   2. 数据访问层：CmsConfigMapper、CmsArticleMapper、CmsTeacherMapper、CmsFacilityMapper、CmsBannerMapper、CmsFaqMapper、PublicCmsMapper
 *   3. 持久化数据表：doupi_cms_config、doupi_cms_article、doupi_cms_teacher、doupi_cms_facility、doupi_cms_banner、doupi_cms_faq
 *
 * @author doupi
 */
@RestController
@RequestMapping("/cms")
public class CmsPortalController extends BaseController
{
    /** 官网门户内容管理业务服务，封装站点配置、公文资讯、名师、设施、轮播与 FAQ 的全量持久化操作 */
    @Autowired
    private ICmsPortalService portalService;

    // ==================== 1. 门户参数 ====================

    /**
     * 查询官网门户全量基础参数配置
     * <p>
     * 核心业务逻辑：
     * 从数据库读取 {@code doupi_cms_config} 表中的全部配置项，由服务层按 {@code configKey -> configValue} 组装为扁平键值对 Map 后返回，
     * 供后台站点参数表单一次性回显。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:config:list} 权限（@PreAuthorize("@ss.hasPermi('cms:config:list')")）。
     * 参数校验：无入参。
     * <p>
     * 边界与异常处理：
     * - 当配置表为空时返回空 Map（{@code {}}），不会返回 {@code null}。
     * - 无权限访问由 Spring Security 抛出 AccessDeniedException，经全局异常处理器返回 403。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/config.ts -> GET /cms/config
     * - 内部依赖：BaseController.success(Object) -> ICmsPortalService.getSiteConfig()
     * - 下游交互：GET /cms/config -> CmsPortalServiceImpl.getSiteConfig -> CmsConfigMapper.selectAllConfigs -> doupi_cms_config
     * - 返回流向：AjaxResult(data=Map&lt;String, Object&gt;) 返回至管理后台门户参数配置页（pages/cms/config/index.tsx）
     *
     * @return AjaxResult 统一响应对象，{@code data} 为以 {@code config_key} 为键、{@code config_value} 为值的配置映射表
     */
    @GetMapping("/config")
    @PreAuthorize("@ss.hasPermi('cms:config:list')")
    public AjaxResult getConfig()
    {
        return success(portalService.getSiteConfig());
    }

    /**
     * 批量保存并更新官网门户基础参数配置
     * <p>
     * 核心业务逻辑：
     * 遍历前端提交的键值对 Map，将非空值转为字符串（{@code null} 转为空字符串 {@code ""}），
     * 在服务层事务内逐项执行 {@code INSERT ... ON DUPLICATE KEY UPDATE} 幂等落库，保存后返回统一发布提示语。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPortalServiceImpl.updateSiteConfig} 标注了 @Transactional 保障多键批量更新的原子性。
     * 权限校验：需具备 {@code cms:config:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:config:edit')")）。
     * 操作日志：标注 @Log(title = "官网门户参数", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，依赖 JSON 反序列化为 Map。
     * <p>
     * 边界与异常处理：
     * - 当请求体 {@code data} 为空 Map 或 {@code null} 时，服务层直接短路返回且不执行 SQL，接口返回成功提示。
     * - 当某个键值对应为 {@code null} 时，服务层将其转为 {@code ""} 覆盖，避免触发非空约束或字面量 "null"。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/config.ts -> PUT /cms/config
     * - 内部依赖：ICmsPortalService.updateSiteConfig(Map) -> BaseController.success(String)
     * - 下游交互：PUT /cms/config -> CmsPortalServiceImpl.updateSiteConfig -> CmsConfigMapper.upsertConfig -> doupi_cms_config
     * - 返回流向：AjaxResult(msg="官网门户参数已成功同步并发布！") 返回至管理后台门户参数页触发成功通知
     *
     * @param data 待更新的门户参数键值对集合（如 {@code site_name}、{@code slogan}、{@code address}、{@code hotlines}、{@code icp} 等）
     * @return AjaxResult 统一响应对象，携带同步发布的成功提示文案
     */
    @Log(title = "官网门户参数", businessType = BusinessType.UPDATE)
    @PutMapping("/config")
    @PreAuthorize("@ss.hasPermi('cms:config:edit')")
    public AjaxResult updateConfig(@RequestBody Map<String, Object> data)
    {
        portalService.updateSiteConfig(data);
        return success("官网门户参数已成功同步并发布！");
    }

    // ==================== 2. 公文与资讯 ====================

    /**
     * 查询官网公文与资讯列表
     * <p>
     * 核心业务逻辑：
     * 按标题（模糊）、类型（{@code updates}/{@code notices}）、栏目分类、发布状态、作者（模糊）条件查询资讯列表，
     * 数据库默认按 {@code sort_order DESC, article_id DESC} 排序，最后通过 {@link BaseController#getDataTable(List)} 封装为标准表格数据结构。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:article:list} 权限（@PreAuthorize("@ss.hasPermi('cms:article:list')")）。
     * 参数校验：未标注 @Validated/@Valid，过滤条件字段均可选。
     * <p>
     * 边界与异常处理：
     * - 注意：本方法未调用 {@code startPage()}，返回符合条件的全部记录，{@code TableDataInfo.total} 等于当前返回列表长度。
     * - 无匹配数据时返回空集合 {@code []} 与 {@code total = 0}。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/article.ts -> GET /cms/article/list
     * - 内部依赖：ICmsPortalService.selectArticleList(CmsArticle)、BaseController.getDataTable(List)
     * - 下游交互：GET /cms/article/list -> CmsPortalServiceImpl.selectArticleList -> CmsArticleMapper.selectArticleList -> doupi_cms_article
     * - 返回流向：TableDataInfo(code=200, rows=List&lt;CmsArticle&gt;, total=记录数) 返回至管理后台公文与资讯库列表页（pages/cms/article/index.tsx）
     *
     * @param article 查询条件对象（Query 参数绑定），支持 {@code title}、{@code kind}、{@code category}、{@code status}、{@code author}
     * @return TableDataInfo 表格响应对象，包含 {@code rows}（资讯列表）与 {@code total}（总条数）
     */
    @GetMapping("/article/list")
    @PreAuthorize("@ss.hasPermi('cms:article:list')")
    public TableDataInfo listArticle(CmsArticle article)
    {
        // 未启用 PageHelper startPage()，直接拉取匹配全集并沿用统一 TableDataInfo 响应协议以兼容前端表格组件
        List<CmsArticle> list = portalService.selectArticleList(article);
        return getDataTable(list);
    }

    /**
     * 根据主键 ID 查询单篇公文或资讯详情
     * <p>
     * 核心业务逻辑：
     * 按 {@code articleId} 精确查询含富文本正文在内的完整资讯实体，封装为 {@link AjaxResult} 返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:article:list} 权限（@PreAuthorize("@ss.hasPermi('cms:article:list')")）。
     * 参数校验：未标注 @Validated/@Valid，路径参数类型不匹配时由 Spring MVC 抛出 MethodArgumentTypeMismatchException。
     * <p>
     * 边界与异常处理：
     * - 指定 {@code articleId} 不存在时，{@code data} 为 {@code null}，响应码仍为 200。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/article.ts -> GET /cms/article/{articleId}
     * - 内部依赖：BaseController.success(Object) -> ICmsPortalService.selectArticleById(Long)
     * - 下游交互：GET /cms/article/{articleId} -> CmsPortalServiceImpl.selectArticleById -> CmsArticleMapper.selectArticleById -> doupi_cms_article
     * - 返回流向：AjaxResult(data=CmsArticle) 返回至管理后台资讯编辑弹窗或详情抽屉回显正文内容
     *
     * @param articleId 公文/资讯主键 ID
     * @return AjaxResult 统一响应对象，{@code data} 为 {@link CmsArticle} 实例（不存在时为 {@code null}）
     */
    @GetMapping("/article/{articleId}")
    @PreAuthorize("@ss.hasPermi('cms:article:list')")
    public AjaxResult getArticle(@PathVariable Long articleId)
    {
        return success(portalService.selectArticleById(articleId));
    }

    /**
     * 新增官网公文或资讯并同步公开版本元数据
     * <p>
     * 核心业务逻辑：
     * 1. 从服务端认证会话提取当前登录用户名并写入 {@code createBy}，防止前端伪造创建人。
     * 2. 下游服务在事务内插入 {@code doupi_cms_article}（缺省字段由 SQL COALESCE 补齐：发布日期默认当天、署名默认「汉外华襄校办」、状态默认 {@code "0"}、排序默认 0），回填自增主键 {@code articleId}。
     * 3. 紧接着调用 {@code PublicCmsMapper.publishArticle} 递增 {@code revision}/{@code version}、记录 {@code published_by}，并在 {@code status="0"} 时计算 UTC 发布时间 {@code published_at}（若为草稿则置 NULL）。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPortalServiceImpl.insertArticle} 标注了 @Transactional 保障插入与发布元数据更新的原子性。
     * 权限校验：需具备 {@code cms:article:add} 权限（@PreAuthorize("@ss.hasPermi('cms:article:add')")）。
     * 操作日志：标注 @Log(title = "官网公文资讯", businessType = BusinessType.INSERT)。
     * 参数校验：未标注 @Validated/@Valid，依赖请求体反序列化及数据库列约束。
     * <p>
     * 边界与异常处理：
     * - 依赖已登录会话上下文获取 {@code getUsername()} 与 {@code SecurityUtils.getUserId()}，未认证请求会被认证过滤器拦截。
     * - 当 {@code status = "1"}（草稿）时，{@code publishArticle} 会将 {@code published_at} 置为 NULL，对外公开接口自动过滤不展示。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/article.ts -> POST /cms/article
     * - 内部依赖：BaseController.getUsername()、ICmsPortalService.insertArticle(CmsArticle)、BaseController.toAjax(int)
     * - 下游交互：POST /cms/article -> CmsPortalServiceImpl.insertArticle -> CmsArticleMapper.insertArticle + PublicCmsMapper.publishArticle -> doupi_cms_article
     * - 返回流向：AjaxResult 操作结果返回至管理后台资讯新增表单，触发列表刷新
     *
     * @param article 新增资讯请求体，包含 {@code title}、{@code kind}（updates/notices）、{@code category}、{@code summary}、{@code content}、{@code coverUrl}、{@code publishedDate}、{@code author}、{@code status}（0=正常发布，1=草稿）、{@code sortOrder}
     * @return AjaxResult 统一响应对象，影响行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网公文资讯", businessType = BusinessType.INSERT)
    @PostMapping("/article")
    @PreAuthorize("@ss.hasPermi('cms:article:add')")
    public AjaxResult addArticle(@RequestBody CmsArticle article)
    {
        // 创建人必须由服务端当前登录态推导，避免信任前端提交的审计字段
        article.setCreateBy(getUsername());
        return toAjax(portalService.insertArticle(article));
    }

    /**
     * 修改官网公文或资讯并刷新公开版本元数据
     * <p>
     * 核心业务逻辑：
     * 1. 从服务端会话写入 {@code updateBy} 操作人。
     * 2. 下游服务在事务内动态更新非空字段；当更新影响行数 > 0 时，同步调用 {@code PublicCmsMapper.publishArticle}
     *    推进 {@code revision}/{@code version} 并按当前 {@code status} 重新计算 {@code published_at}（下线改为草稿时自动清空 {@code published_at}）。
     * <p>
     * 事务说明：Controller 层未标注 @Transactional，下游 {@code CmsPortalServiceImpl.updateArticle} 标注了 @Transactional。
     * 权限校验：需具备 {@code cms:article:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:article:edit')")）。
     * 操作日志：标注 @Log(title = "官网公文资讯", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，要求请求体提供有效 {@code articleId}。
     * <p>
     * 边界与异常处理：
     * - 若 {@code articleId} 对应记录不存在，数据库影响行数为 0，服务层跳过 {@code publishArticle}，本接口返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/article.ts -> PUT /cms/article
     * - 内部依赖：BaseController.getUsername()、ICmsPortalService.updateArticle(CmsArticle)、BaseController.toAjax(int)
     * - 下游交互：PUT /cms/article -> CmsPortalServiceImpl.updateArticle -> CmsArticleMapper.updateArticle + PublicCmsMapper.publishArticle -> doupi_cms_article
     * - 返回流向：AjaxResult 操作结果返回至管理后台资讯编辑页，用于关闭弹窗并刷新数据
     *
     * @param article 修改资讯请求体，必须携带 {@code articleId}，其余字段按非空选择性更新
     * @return AjaxResult 统一响应对象，影响行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网公文资讯", businessType = BusinessType.UPDATE)
    @PutMapping("/article")
    @PreAuthorize("@ss.hasPermi('cms:article:edit')")
    public AjaxResult editArticle(@RequestBody CmsArticle article)
    {
        // 更新人由服务端会话注入，确保操作留痕真实可信
        article.setUpdateBy(getUsername());
        return toAjax(portalService.updateArticle(article));
    }

    /**
     * 批量物理删除官网公文或资讯
     * <p>
     * 核心业务逻辑：
     * 接收路径中逗号分隔的资讯主键 ID 数组，交由服务层判空后通过 {@code DELETE ... WHERE article_id IN (...)} 批量删除记录。
     * <p>
     * 事务说明：无显式事务（单条 SQL 批量删除，Controller 及下游 Service 未标注 @Transactional）。
     * 权限校验：需具备 {@code cms:article:remove} 权限（@PreAuthorize("@ss.hasPermi('cms:article:remove')")）。
     * 操作日志：标注 @Log(title = "官网公文资讯", businessType = BusinessType.DELETE)。
     * 参数校验：未标注 @Validated/@Valid，非数字路径段将触发参数类型转换异常。
     * <p>
     * 边界与异常处理：
     * - 若 {@code articleIds} 为空数组或均不存在，服务层返回 0，{@code toAjax(0)} 返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/article.ts -> DELETE /cms/article/{articleIds}
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.deleteArticleByIds(Long[])
     * - 下游交互：DELETE /cms/article/{articleIds} -> CmsPortalServiceImpl.deleteArticleByIds -> CmsArticleMapper.deleteArticleByIds -> doupi_cms_article
     * - 返回流向：AjaxResult 操作结果返回至管理后台资讯列表页，提示删除成功与否并重新加载表格
     *
     * @param articleIds 待删除的资讯主键 ID 数组（URL 路径支持单值或逗号分隔多值，如 {@code 1,2,3}）
     * @return AjaxResult 统一响应对象，删除行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网公文资讯", businessType = BusinessType.DELETE)
    @DeleteMapping("/article/{articleIds}")
    @PreAuthorize("@ss.hasPermi('cms:article:remove')")
    public AjaxResult removeArticle(@PathVariable Long[] articleIds)
    {
        return toAjax(portalService.deleteArticleByIds(articleIds));
    }

    // ==================== 3. 名师天团 ====================

    /**
     * 查询官网名师天团列表
     * <p>
     * 核心业务逻辑：
     * 按教师姓名（模糊）、任教学科、教师类别（{@code principal}/{@code special}/{@code backbone}）、群组（{@code management}/{@code faculty}）及显示状态查询名师记录，
     * 按 {@code sort_order ASC, teacher_id ASC} 排序，并包装为 {@link TableDataInfo} 返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:teacher:list} 权限（@PreAuthorize("@ss.hasPermi('cms:teacher:list')")）。
     * 参数校验：未标注 @Validated/@Valid，过滤字段均可选。
     * <p>
     * 边界与异常处理：
     * - 未调用 {@code startPage()}，返回全部匹配行，{@code total} 为返回列表元素总数；无记录时返回空列表与 {@code total = 0}。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/teacher.ts -> GET /cms/teacher/list
     * - 内部依赖：ICmsPortalService.selectTeacherList(CmsTeacher)、BaseController.getDataTable(List)
     * - 下游交互：GET /cms/teacher/list -> CmsPortalServiceImpl.selectTeacherList -> CmsTeacherMapper.selectTeacherList -> doupi_cms_teacher
     * - 返回流向：TableDataInfo(code=200, rows=List&lt;CmsTeacher&gt;, total=记录数) 返回至管理后台名师天团库页面（pages/cms/teacher/index.tsx）
     *
     * @param teacher 查询条件对象（Query 参数绑定），支持 {@code name}、{@code subject}、{@code category}、{@code groupName}、{@code status}
     * @return TableDataInfo 表格响应对象，包含 {@code rows}（名师列表）与 {@code total}（总条数）
     */
    @GetMapping("/teacher/list")
    @PreAuthorize("@ss.hasPermi('cms:teacher:list')")
    public TableDataInfo listTeacher(CmsTeacher teacher)
    {
        // 全量查询后沿用 TableDataInfo 结构返回，保持各资源管理列表接口协议一致
        List<CmsTeacher> list = portalService.selectTeacherList(teacher);
        return getDataTable(list);
    }

    /**
     * 根据主键 ID 查询单个名师档案详情
     * <p>
     * 核心业务逻辑：
     * 按 {@code teacherId} 查询名师完整履历、教龄、格言、荣誉与肖像信息并封装为 {@link AjaxResult} 返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:teacher:list} 权限（@PreAuthorize("@ss.hasPermi('cms:teacher:list')")）。
     * 参数校验：未标注 @Validated/@Valid，依赖路径变量 Long 类型绑定。
     * <p>
     * 边界与异常处理：
     * - {@code teacherId} 不存在时 {@code data} 为 {@code null}，状态码仍为 200。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/teacher.ts -> GET /cms/teacher/{teacherId}
     * - 内部依赖：BaseController.success(Object) -> ICmsPortalService.selectTeacherById(Long)
     * - 下游交互：GET /cms/teacher/{teacherId} -> CmsPortalServiceImpl.selectTeacherById -> CmsTeacherMapper.selectTeacherById -> doupi_cms_teacher
     * - 返回流向：AjaxResult(data=CmsTeacher) 返回至管理后台名师编辑表单用于回显
     *
     * @param teacherId 名师主键 ID
     * @return AjaxResult 统一响应对象，{@code data} 为 {@link CmsTeacher} 实例（不存在时为 {@code null}）
     */
    @GetMapping("/teacher/{teacherId}")
    @PreAuthorize("@ss.hasPermi('cms:teacher:list')")
    public AjaxResult getTeacher(@PathVariable Long teacherId)
    {
        return success(portalService.selectTeacherById(teacherId));
    }

    /**
     * 新增官网名师档案
     * <p>
     * 核心业务逻辑：
     * 将名师信息插入 {@code doupi_cms_teacher} 表并回填自增主键 {@code teacherId}；
     * 未显式传入的缺省属性由 Mapper SQL COALESCE 填充默认值（{@code slug} 自动生成 {@code t-{uuid_short()}}、{@code category='special'}、{@code groupName='faculty'}、{@code tags=''}、{@code years=10}、{@code status='0'}、{@code sortOrder=0}）。
     * <p>
     * 事务说明：无显式事务（单条 INSERT，Controller 及下游 Service 未标注 @Transactional）。
     * 权限校验：需具备 {@code cms:teacher:add} 权限（@PreAuthorize("@ss.hasPermi('cms:teacher:add')")）。
     * 操作日志：标注 @Log(title = "官网名师天团", businessType = BusinessType.INSERT)。
     * 参数校验：未标注 @Validated/@Valid，{@code slug} 唯一键冲突或必填列为空时由数据库抛出异常并经全局异常处理。
     * <p>
     * 边界与异常处理：
     * - 插入影响行数 <= 0 时返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/teacher.ts -> POST /cms/teacher
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.insertTeacher(CmsTeacher)
     * - 下游交互：POST /cms/teacher -> CmsPortalServiceImpl.insertTeacher -> CmsTeacherMapper.insertTeacher -> doupi_cms_teacher
     * - 返回流向：AjaxResult 操作结果返回至管理后台名师新增弹窗，触发列表重新拉取
     *
     * @param teacher 新增名师请求体，包含姓名 {@code name}、学科 {@code subject}、头衔 {@code title}、类别 {@code category}、群组 {@code groupName}、履历 {@code bio}、头像 {@code avatarUrl}、状态 {@code status}（0=显示，1=隐藏）等
     * @return AjaxResult 统一响应对象，插入行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网名师天团", businessType = BusinessType.INSERT)
    @PostMapping("/teacher")
    @PreAuthorize("@ss.hasPermi('cms:teacher:add')")
    public AjaxResult addTeacher(@RequestBody CmsTeacher teacher)
    {
        return toAjax(portalService.insertTeacher(teacher));
    }

    /**
     * 修改官网名师档案
     * <p>
     * 核心业务逻辑：
     * 按主键 {@code teacherId} 动态更新请求体中非空的名师字段，同时刷新 {@code update_time} 为当前数据库时间。
     * <p>
     * 事务说明：无显式事务（单条 UPDATE，Controller 及下游 Service 未标注 @Transactional）。
     * 权限校验：需具备 {@code cms:teacher:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:teacher:edit')")）。
     * 操作日志：标注 @Log(title = "官网名师天团", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，要求请求体提供有效 {@code teacherId}。
     * <p>
     * 边界与异常处理：
     * - {@code teacherId} 缺失或记录不存在时影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/teacher.ts -> PUT /cms/teacher
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.updateTeacher(CmsTeacher)
     * - 下游交互：PUT /cms/teacher -> CmsPortalServiceImpl.updateTeacher -> CmsTeacherMapper.updateTeacher -> doupi_cms_teacher
     * - 返回流向：AjaxResult 操作结果返回至管理后台名师编辑弹窗
     *
     * @param teacher 修改名师请求体，必须包含 {@code teacherId}，其余字段按非空选择性更新
     * @return AjaxResult 统一响应对象，更新行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网名师天团", businessType = BusinessType.UPDATE)
    @PutMapping("/teacher")
    @PreAuthorize("@ss.hasPermi('cms:teacher:edit')")
    public AjaxResult editTeacher(@RequestBody CmsTeacher teacher)
    {
        return toAjax(portalService.updateTeacher(teacher));
    }

    /**
     * 批量物理删除官网名师档案
     * <p>
     * 核心业务逻辑：
     * 根据路径参数传入的教师 ID 数组，经服务层空数组校验后执行批量删除。
     * <p>
     * 事务说明：无显式事务（单条批量 DELETE）。
     * 权限校验：需具备 {@code cms:teacher:remove} 权限（@PreAuthorize("@ss.hasPermi('cms:teacher:remove')")）。
     * 操作日志：标注 @Log(title = "官网名师天团", businessType = BusinessType.DELETE)。
     * 参数校验：未标注 @Validated/@Valid，路径数组元素需为合法长整型。
     * <p>
     * 边界与异常处理：
     * - 若 {@code teacherIds} 为空或无匹配记录，影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/teacher.ts -> DELETE /cms/teacher/{teacherIds}
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.deleteTeacherByIds(Long[])
     * - 下游交互：DELETE /cms/teacher/{teacherIds} -> CmsPortalServiceImpl.deleteTeacherByIds -> CmsTeacherMapper.deleteTeacherByIds -> doupi_cms_teacher
     * - 返回流向：AjaxResult 操作结果返回至管理后台名师列表页，驱动表格刷新
     *
     * @param teacherIds 待删除的名师主键 ID 数组（支持单个或逗号分隔多个）
     * @return AjaxResult 统一响应对象，删除行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网名师天团", businessType = BusinessType.DELETE)
    @DeleteMapping("/teacher/{teacherIds}")
    @PreAuthorize("@ss.hasPermi('cms:teacher:remove')")
    public AjaxResult removeTeacher(@PathVariable Long[] teacherIds)
    {
        return toAjax(portalService.deleteTeacherByIds(teacherIds));
    }

    // ==================== 4. 校园设施 ====================

    /**
     * 查询官网校园环境设施列表
     * <p>
     * 核心业务逻辑：
     * 按建筑/场馆名称（模糊）、所属分区（教学/运动/生活/生态）及展示状态过滤校园设施记录，
     * 按 {@code sort_order ASC, facility_id ASC} 排序后封装为 {@link TableDataInfo} 返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:facility:list} 权限（@PreAuthorize("@ss.hasPermi('cms:facility:list')")）。
     * 参数校验：未标注 @Validated/@Valid，过滤字段均可选。
     * <p>
     * 边界与异常处理：
     * - 未调用 {@code startPage()}，返回全部匹配记录，{@code total} 等于返回集合大小；无数据时返回空列表与 {@code total = 0}。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/facility.ts -> GET /cms/facility/list
     * - 内部依赖：ICmsPortalService.selectFacilityList(CmsFacility)、BaseController.getDataTable(List)
     * - 下游交互：GET /cms/facility/list -> CmsPortalServiceImpl.selectFacilityList -> CmsFacilityMapper.selectFacilityList -> doupi_cms_facility
     * - 返回流向：TableDataInfo(code=200, rows=List&lt;CmsFacility&gt;, total=记录数) 返回至管理后台校园环境设施页（pages/cms/facility/index.tsx）
     *
     * @param facility 查询条件对象（Query 参数绑定），支持 {@code name}、{@code zone}、{@code status}
     * @return TableDataInfo 表格响应对象，包含 {@code rows}（设施列表）与 {@code total}（总条数）
     */
    @GetMapping("/facility/list")
    @PreAuthorize("@ss.hasPermi('cms:facility:list')")
    public TableDataInfo listFacility(CmsFacility facility)
    {
        // 全量查询并用 TableDataInfo 封装，与后台其余 CMS 列表页保持一致的响应结构
        List<CmsFacility> list = portalService.selectFacilityList(facility);
        return getDataTable(list);
    }

    /**
     * 根据主键 ID 查询单个校园设施详情
     * <p>
     * 核心业务逻辑：
     * 按 {@code facilityId} 精确读取场馆编码、占地面积、硬件介绍与实景照片等信息并封装返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:facility:list} 权限（@PreAuthorize("@ss.hasPermi('cms:facility:list')")）。
     * 参数校验：未标注 @Validated/@Valid，路径参数需为合法 Long 值。
     * <p>
     * 边界与异常处理：
     * - 记录不存在时 {@code data} 为 {@code null}，接口仍返回成功状态码（200）。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/facility.ts -> GET /cms/facility/{facilityId}
     * - 内部依赖：BaseController.success(Object) -> ICmsPortalService.selectFacilityById(Long)
     * - 下游交互：GET /cms/facility/{facilityId} -> CmsPortalServiceImpl.selectFacilityById -> CmsFacilityMapper.selectFacilityById -> doupi_cms_facility
     * - 返回流向：AjaxResult(data=CmsFacility) 返回至管理后台校园设施编辑弹窗回显
     *
     * @param facilityId 校园设施主键 ID
     * @return AjaxResult 统一响应对象，{@code data} 为 {@link CmsFacility} 实例（不存在时为 {@code null}）
     */
    @GetMapping("/facility/{facilityId}")
    @PreAuthorize("@ss.hasPermi('cms:facility:list')")
    public AjaxResult getFacility(@PathVariable Long facilityId)
    {
        return success(portalService.selectFacilityById(facilityId));
    }

    /**
     * 新增官网校园设施记录
     * <p>
     * 核心业务逻辑：
     * 将设施元数据与高清照片地址写入 {@code doupi_cms_facility} 表并回填自增主键 {@code facilityId}；
     * 缺省字段由 Mapper SQL COALESCE 补齐默认值（{@code facilityCode} 自动生成 {@code f-{uuid_short()}}、{@code tag='核心设施'}、{@code zone='教学'}、{@code status='0'}、{@code sortOrder=0}）。
     * <p>
     * 事务说明：无显式事务（单条 INSERT）。
     * 权限校验：需具备 {@code cms:facility:add} 权限（@PreAuthorize("@ss.hasPermi('cms:facility:add')")）。
     * 操作日志：标注 @Log(title = "官网校园设施", businessType = BusinessType.INSERT)。
     * 参数校验：未标注 @Validated/@Valid，依赖 JSON 反序列化与数据库字段约束。
     * <p>
     * 边界与异常处理：
     * - 影响行数 <= 0 时返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/facility.ts -> POST /cms/facility
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.insertFacility(CmsFacility)
     * - 下游交互：POST /cms/facility -> CmsPortalServiceImpl.insertFacility -> CmsFacilityMapper.insertFacility -> doupi_cms_facility
     * - 返回流向：AjaxResult 操作结果返回至管理后台校园设施新增表单，触发列表刷新
     *
     * @param facility 新增校园设施请求体，包含 {@code facilityCode}、{@code name}、{@code tag}、{@code zone}、{@code area}、{@code detail}、{@code imageUrl}、{@code status}（0=正常，1=隐藏）、{@code sortOrder}
     * @return AjaxResult 统一响应对象，插入行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网校园设施", businessType = BusinessType.INSERT)
    @PostMapping("/facility")
    @PreAuthorize("@ss.hasPermi('cms:facility:add')")
    public AjaxResult addFacility(@RequestBody CmsFacility facility)
    {
        return toAjax(portalService.insertFacility(facility));
    }

    /**
     * 修改官网校园设施记录
     * <p>
     * 核心业务逻辑：
     * 按主键 {@code facilityId} 选择性更新非空设施属性，并将 {@code update_time} 更新为当前系统时间。
     * <p>
     * 事务说明：无显式事务（单条 UPDATE）。
     * 权限校验：需具备 {@code cms:facility:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:facility:edit')")）。
     * 操作日志：标注 @Log(title = "官网校园设施", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，要求请求体包含有效 {@code facilityId}。
     * <p>
     * 边界与异常处理：
     * - 目标记录不存在时更新影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/facility.ts -> PUT /cms/facility
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.updateFacility(CmsFacility)
     * - 下游交互：PUT /cms/facility -> CmsPortalServiceImpl.updateFacility -> CmsFacilityMapper.updateFacility -> doupi_cms_facility
     * - 返回流向：AjaxResult 操作结果返回至管理后台校园设施编辑弹窗
     *
     * @param facility 修改校园设施请求体，必须包含 {@code facilityId}，其余字段按非空选择性更新
     * @return AjaxResult 统一响应对象，更新行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网校园设施", businessType = BusinessType.UPDATE)
    @PutMapping("/facility")
    @PreAuthorize("@ss.hasPermi('cms:facility:edit')")
    public AjaxResult editFacility(@RequestBody CmsFacility facility)
    {
        return toAjax(portalService.updateFacility(facility));
    }

    /**
     * 批量物理删除官网校园设施记录
     * <p>
     * 核心业务逻辑：
     * 根据路径中的设施 ID 数组，由服务层判空后执行 {@code DELETE ... WHERE facility_id IN (...)} 批量删除。
     * <p>
     * 事务说明：无显式事务（单条批量 DELETE）。
     * 权限校验：需具备 {@code cms:facility:remove} 权限（@PreAuthorize("@ss.hasPermi('cms:facility:remove')")）。
     * 操作日志：标注 @Log(title = "官网校园设施", businessType = BusinessType.DELETE)。
     * 参数校验：未标注 @Validated/@Valid，路径数组元素需为合法长整型。
     * <p>
     * 边界与异常处理：
     * - {@code facilityIds} 为空或未匹配到任何行时返回 0，{@code toAjax(0)} 返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/facility.ts -> DELETE /cms/facility/{facilityIds}
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.deleteFacilityByIds(Long[])
     * - 下游交互：DELETE /cms/facility/{facilityIds} -> CmsPortalServiceImpl.deleteFacilityByIds -> CmsFacilityMapper.deleteFacilityByIds -> doupi_cms_facility
     * - 返回流向：AjaxResult 操作结果返回至管理后台校园设施列表页，驱动数据刷新
     *
     * @param facilityIds 待删除的设施主键 ID 数组（支持单个或逗号分隔多个）
     * @return AjaxResult 统一响应对象，删除行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网校园设施", businessType = BusinessType.DELETE)
    @DeleteMapping("/facility/{facilityIds}")
    @PreAuthorize("@ss.hasPermi('cms:facility:remove')")
    public AjaxResult removeFacility(@PathVariable Long[] facilityIds)
    {
        return toAjax(portalService.deleteFacilityByIds(facilityIds));
    }

    // ==================== 5. 轮播横幅 ====================

    /**
     * 查询官网轮播横幅列表
     * <p>
     * 核心业务逻辑：
     * 按海报标题（模糊）、展示端（传入非空 {@code platform} 时匹配指定端或 {@code 'all'} 全端通用横幅）及启用状态查询轮播横幅，
     * 按 {@code sort_order ASC, banner_id DESC} 排序后封装为 {@link TableDataInfo} 返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:banner:list} 权限（@PreAuthorize("@ss.hasPermi('cms:banner:list')")）。
     * 参数校验：未标注 @Validated/@Valid，过滤条件均可选。
     * <p>
     * 边界与异常处理：
     * - 未调用 {@code startPage()}，返回全部匹配行，{@code total} 等于列表长度；无数据时返回空列表与 {@code total = 0}。
     * - 过滤 {@code platform} 时 SQL 条件为 {@code (platform = #{platform} or platform = 'all')}，全端横幅始终会被命中。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/banner.ts -> GET /cms/banner/list
     * - 内部依赖：ICmsPortalService.selectBannerList(CmsBanner)、BaseController.getDataTable(List)
     * - 下游交互：GET /cms/banner/list -> CmsPortalServiceImpl.selectBannerList -> CmsBannerMapper.selectBannerList -> doupi_cms_banner
     * - 返回流向：TableDataInfo(code=200, rows=List&lt;CmsBanner&gt;, total=记录数) 返回至管理后台轮播横幅管理页（pages/cms/banner/index.tsx）
     *
     * @param banner 查询条件对象（Query 参数绑定），支持 {@code title}、{@code platform}（all/pc/mobile）、{@code status}（0=启用，1=停用）
     * @return TableDataInfo 表格响应对象，包含 {@code rows}（轮播列表）与 {@code total}（总条数）
     */
    @GetMapping("/banner/list")
    @PreAuthorize("@ss.hasPermi('cms:banner:list')")
    public TableDataInfo listBanner(CmsBanner banner)
    {
        // 全量查询并封装为 TableDataInfo，适配后台管理端表格数据源协议
        List<CmsBanner> list = portalService.selectBannerList(banner);
        return getDataTable(list);
    }

    /**
     * 根据主键 ID 查询单个轮播横幅详情
     * <p>
     * 核心业务逻辑：
     * 按 {@code bannerId} 精确读取横幅标题、图片地址、点击跳转链接、适配端与排序配置并返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:banner:list} 权限（@PreAuthorize("@ss.hasPermi('cms:banner:list')")）。
     * 参数校验：未标注 @Validated/@Valid，路径变量需为合法 Long 类型。
     * <p>
     * 边界与异常处理：
     * - 指定 {@code bannerId} 不存在时 {@code data} 为 {@code null}，状态码仍为 200。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/banner.ts -> GET /cms/banner/{bannerId}
     * - 内部依赖：BaseController.success(Object) -> ICmsPortalService.selectBannerById(Long)
     * - 下游交互：GET /cms/banner/{bannerId} -> CmsPortalServiceImpl.selectBannerById -> CmsBannerMapper.selectBannerById -> doupi_cms_banner
     * - 返回流向：AjaxResult(data=CmsBanner) 返回至管理后台轮播横幅编辑弹窗回显
     *
     * @param bannerId 轮播横幅主键 ID
     * @return AjaxResult 统一响应对象，{@code data} 为 {@link CmsBanner} 实例（不存在时为 {@code null}）
     */
    @GetMapping("/banner/{bannerId}")
    @PreAuthorize("@ss.hasPermi('cms:banner:list')")
    public AjaxResult getBanner(@PathVariable Long bannerId)
    {
        return success(portalService.selectBannerById(bannerId));
    }

    /**
     * 新增官网轮播横幅
     * <p>
     * 核心业务逻辑：
     * 插入轮播海报记录至 {@code doupi_cms_banner} 表并回填自增主键 {@code bannerId}；
     * 未显式传入的缺省字段由 Mapper SQL COALESCE 填充默认值（{@code platform='all'}、{@code status='0'}、{@code sortOrder=0}）。
     * <p>
     * 事务说明：无显式事务（单条 INSERT）。
     * 权限校验：需具备 {@code cms:banner:add} 权限（@PreAuthorize("@ss.hasPermi('cms:banner:add')")）。
     * 操作日志：标注 @Log(title = "官网轮播横幅", businessType = BusinessType.INSERT)。
     * 参数校验：未标注 @Validated/@Valid，依赖请求体反序列化与数据库列约束。
     * <p>
     * 边界与异常处理：
     * - 插入影响行数 <= 0 时返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/banner.ts -> POST /cms/banner
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.insertBanner(CmsBanner)
     * - 下游交互：POST /cms/banner -> CmsPortalServiceImpl.insertBanner -> CmsBannerMapper.insertBanner -> doupi_cms_banner
     * - 返回流向：AjaxResult 操作结果返回至管理后台轮播新增弹窗，驱动列表刷新
     *
     * @param banner 新增轮播请求体，包含 {@code title}、{@code imageUrl}、{@code linkUrl}、{@code platform}（all/pc/mobile）、{@code status}（0=启用，1=停用）、{@code sortOrder}
     * @return AjaxResult 统一响应对象，插入行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网轮播横幅", businessType = BusinessType.INSERT)
    @PostMapping("/banner")
    @PreAuthorize("@ss.hasPermi('cms:banner:add')")
    public AjaxResult addBanner(@RequestBody CmsBanner banner)
    {
        return toAjax(portalService.insertBanner(banner));
    }

    /**
     * 修改官网轮播横幅
     * <p>
     * 核心业务逻辑：
     * 按主键 {@code bannerId} 动态更新请求体中非空的横幅属性，并刷新 {@code update_time} 为当前时间。
     * <p>
     * 事务说明：无显式事务（单条 UPDATE）。
     * 权限校验：需具备 {@code cms:banner:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:banner:edit')")）。
     * 操作日志：标注 @Log(title = "官网轮播横幅", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，要求请求体携带有效 {@code bannerId}。
     * <p>
     * 边界与异常处理：
     * - 记录不存在或 {@code bannerId} 缺失时影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/banner.ts -> PUT /cms/banner
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.updateBanner(CmsBanner)
     * - 下游交互：PUT /cms/banner -> CmsPortalServiceImpl.updateBanner -> CmsBannerMapper.updateBanner -> doupi_cms_banner
     * - 返回流向：AjaxResult 操作结果返回至管理后台轮播编辑弹窗
     *
     * @param banner 修改轮播请求体，必须包含 {@code bannerId}，其余字段按非空选择性更新
     * @return AjaxResult 统一响应对象，更新行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网轮播横幅", businessType = BusinessType.UPDATE)
    @PutMapping("/banner")
    @PreAuthorize("@ss.hasPermi('cms:banner:edit')")
    public AjaxResult editBanner(@RequestBody CmsBanner banner)
    {
        return toAjax(portalService.updateBanner(banner));
    }

    /**
     * 批量物理删除官网轮播横幅
     * <p>
     * 核心业务逻辑：
     * 根据路径参数传入的轮播主键 ID 数组，由服务层判空后执行批量删除。
     * <p>
     * 事务说明：无显式事务（单条批量 DELETE）。
     * 权限校验：需具备 {@code cms:banner:remove} 权限（@PreAuthorize("@ss.hasPermi('cms:banner:remove')")）。
     * 操作日志：标注 @Log(title = "官网轮播横幅", businessType = BusinessType.DELETE)。
     * 参数校验：未标注 @Validated/@Valid，路径数组元素需为合法长整型。
     * <p>
     * 边界与异常处理：
     * - 若 {@code bannerIds} 为空数组或无匹配记录，影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/banner.ts -> DELETE /cms/banner/{bannerIds}
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.deleteBannerByIds(Long[])
     * - 下游交互：DELETE /cms/banner/{bannerIds} -> CmsPortalServiceImpl.deleteBannerByIds -> CmsBannerMapper.deleteBannerByIds -> doupi_cms_banner
     * - 返回流向：AjaxResult 操作结果返回至管理后台轮播列表页，驱动表格刷新
     *
     * @param bannerIds 待删除的轮播主键 ID 数组（支持单个或逗号分隔多个）
     * @return AjaxResult 统一响应对象，删除行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网轮播横幅", businessType = BusinessType.DELETE)
    @DeleteMapping("/banner/{bannerIds}")
    @PreAuthorize("@ss.hasPermi('cms:banner:remove')")
    public AjaxResult removeBanner(@PathVariable Long[] bannerIds)
    {
        return toAjax(portalService.deleteBannerByIds(bannerIds));
    }

    // ==================== 6. 常见问答 ====================

    /**
     * 查询官网常见问答（FAQ）列表
     * <p>
     * 核心业务逻辑：
     * 按咨询问题关键字（模糊）、问答分类（报名/费用/课程/管理/住宿/心理）及展示状态过滤 FAQ 记录，
     * 按 {@code sort_order ASC, faq_id DESC} 排序后封装为 {@link TableDataInfo} 返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:faq:list} 权限（@PreAuthorize("@ss.hasPermi('cms:faq:list')")）。
     * 参数校验：未标注 @Validated/@Valid，查询过滤字段均可选。
     * <p>
     * 边界与异常处理：
     * - 未调用 {@code startPage()}，返回全部匹配记录，{@code total} 等于返回列表元素数；无匹配数据时返回空集合与 {@code total = 0}。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/faq.ts -> GET /cms/faq/list
     * - 内部依赖：ICmsPortalService.selectFaqList(CmsFaq)、BaseController.getDataTable(List)
     * - 下游交互：GET /cms/faq/list -> CmsPortalServiceImpl.selectFaqList -> CmsFaqMapper.selectFaqList -> doupi_cms_faq
     * - 返回流向：TableDataInfo(code=200, rows=List&lt;CmsFaq&gt;, total=记录数) 返回至管理后台常见问答页（pages/cms/faq/index.tsx）
     *
     * @param faq 查询条件对象（Query 参数绑定），支持 {@code question}、{@code category}、{@code status}（0=显示，1=隐藏）
     * @return TableDataInfo 表格响应对象，包含 {@code rows}（问答列表）与 {@code total}（总条数）
     */
    @GetMapping("/faq/list")
    @PreAuthorize("@ss.hasPermi('cms:faq:list')")
    public TableDataInfo listFaq(CmsFaq faq)
    {
        // 全量查询并用 TableDataInfo 封装，保持后台内容库列表响应结构统一
        List<CmsFaq> list = portalService.selectFaqList(faq);
        return getDataTable(list);
    }

    /**
     * 根据主键 ID 查询单条常见问答详情
     * <p>
     * 核心业务逻辑：
     * 按 {@code faqId} 精确读取问答分类、问题标题、官方答复及排序状态并封装返回。
     * <p>
     * 事务说明：无事务（只读查询）。
     * 权限校验：需具备 {@code cms:faq:list} 权限（@PreAuthorize("@ss.hasPermi('cms:faq:list')")）。
     * 参数校验：未标注 @Validated/@Valid，路径参数需为合法 Long 类型。
     * <p>
     * 边界与异常处理：
     * - 当 {@code faqId} 对应记录不存在时，{@code data} 为 {@code null}，响应码仍为 200。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/faq.ts -> GET /cms/faq/{faqId}
     * - 内部依赖：BaseController.success(Object) -> ICmsPortalService.selectFaqById(Long)
     * - 下游交互：GET /cms/faq/{faqId} -> CmsPortalServiceImpl.selectFaqById -> CmsFaqMapper.selectFaqById -> doupi_cms_faq
     * - 返回流向：AjaxResult(data=CmsFaq) 返回至管理后台 FAQ 编辑弹窗用于表单回显
     *
     * @param faqId 常见问答主键 ID
     * @return AjaxResult 统一响应对象，{@code data} 为 {@link CmsFaq} 实例（不存在时为 {@code null}）
     */
    @GetMapping("/faq/{faqId}")
    @PreAuthorize("@ss.hasPermi('cms:faq:list')")
    public AjaxResult getFaq(@PathVariable Long faqId)
    {
        return success(portalService.selectFaqById(faqId));
    }

    /**
     * 新增官网常见问答记录
     * <p>
     * 核心业务逻辑：
     * 将问题与官方答复写入 {@code doupi_cms_faq} 表并回填自增主键 {@code faqId}；
     * 缺省字段由 Mapper SQL COALESCE 补齐默认值（{@code category='报名'}、{@code status='0'}、{@code sortOrder=0}）。
     * <p>
     * 事务说明：无显式事务（单条 INSERT）。
     * 权限校验：需具备 {@code cms:faq:add} 权限（@PreAuthorize("@ss.hasPermi('cms:faq:add')")）。
     * 操作日志：标注 @Log(title = "官网常见问答", businessType = BusinessType.INSERT)。
     * 参数校验：未标注 @Validated/@Valid，依赖请求体反序列化与数据库列约束。
     * <p>
     * 边界与异常处理：
     * - 插入影响行数 <= 0 时返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/faq.ts -> POST /cms/faq
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.insertFaq(CmsFaq)
     * - 下游交互：POST /cms/faq -> CmsPortalServiceImpl.insertFaq -> CmsFaqMapper.insertFaq -> doupi_cms_faq
     * - 返回流向：AjaxResult 操作结果返回至管理后台 FAQ 新增弹窗，触发列表刷新
     *
     * @param faq 新增问答请求体，包含 {@code category}（报名/费用/课程/管理/住宿/心理）、{@code question}、{@code answer}、{@code status}（0=显示，1=隐藏）、{@code sortOrder}
     * @return AjaxResult 统一响应对象，插入行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网常见问答", businessType = BusinessType.INSERT)
    @PostMapping("/faq")
    @PreAuthorize("@ss.hasPermi('cms:faq:add')")
    public AjaxResult addFaq(@RequestBody CmsFaq faq)
    {
        return toAjax(portalService.insertFaq(faq));
    }

    /**
     * 修改官网常见问答记录
     * <p>
     * 核心业务逻辑：
     * 按主键 {@code faqId} 选择性更新非空的分类、问题、答复、状态与排序字段，并刷新 {@code update_time}。
     * <p>
     * 事务说明：无显式事务（单条 UPDATE）。
     * 权限校验：需具备 {@code cms:faq:edit} 权限（@PreAuthorize("@ss.hasPermi('cms:faq:edit')")）。
     * 操作日志：标注 @Log(title = "官网常见问答", businessType = BusinessType.UPDATE)。
     * 参数校验：未标注 @Validated/@Valid，要求请求体提供有效 {@code faqId}。
     * <p>
     * 边界与异常处理：
     * - {@code faqId} 不存在或未命中行时返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/faq.ts -> PUT /cms/faq
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.updateFaq(CmsFaq)
     * - 下游交互：PUT /cms/faq -> CmsPortalServiceImpl.updateFaq -> CmsFaqMapper.updateFaq -> doupi_cms_faq
     * - 返回流向：AjaxResult 操作结果返回至管理后台 FAQ 编辑弹窗
     *
     * @param faq 修改问答请求体，必须包含 {@code faqId}，其余字段按非空选择性更新
     * @return AjaxResult 统一响应对象，更新行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网常见问答", businessType = BusinessType.UPDATE)
    @PutMapping("/faq")
    @PreAuthorize("@ss.hasPermi('cms:faq:edit')")
    public AjaxResult editFaq(@RequestBody CmsFaq faq)
    {
        return toAjax(portalService.updateFaq(faq));
    }

    /**
     * 批量物理删除官网常见问答记录
     * <p>
     * 核心业务逻辑：
     * 接收路径参数中的问答 ID 数组，经服务层判空后执行批量物理删除。
     * <p>
     * 事务说明：无显式事务（单条批量 DELETE）。
     * 权限校验：需具备 {@code cms:faq:remove} 权限（@PreAuthorize("@ss.hasPermi('cms:faq:remove')")）。
     * 操作日志：标注 @Log(title = "官网常见问答", businessType = BusinessType.DELETE)。
     * 参数校验：未标注 @Validated/@Valid，路径数组元素需为合法长整型。
     * <p>
     * 边界与异常处理：
     * - {@code faqIds} 为空数组或无对应记录时影响行数为 0，返回失败 AjaxResult。
     * <p>
     * 【调用链路】
     * - 上游调用方：doupi-web-admin-react/src/api/cms/faq.ts -> DELETE /cms/faq/{faqIds}
     * - 内部依赖：BaseController.toAjax(int) -> ICmsPortalService.deleteFaqByIds(Long[])
     * - 下游交互：DELETE /cms/faq/{faqIds} -> CmsPortalServiceImpl.deleteFaqByIds -> CmsFaqMapper.deleteFaqByIds -> doupi_cms_faq
     * - 返回流向：AjaxResult 操作结果返回至管理后台 FAQ 列表页，驱动表格刷新
     *
     * @param faqIds 待删除的问答主键 ID 数组（支持单个或逗号分隔多个）
     * @return AjaxResult 统一响应对象，删除行数 > 0 时返回成功，否则返回失败
     */
    @Log(title = "官网常见问答", businessType = BusinessType.DELETE)
    @DeleteMapping("/faq/{faqIds}")
    @PreAuthorize("@ss.hasPermi('cms:faq:remove')")
    public AjaxResult removeFaq(@PathVariable Long[] faqIds)
    {
        return toAjax(portalService.deleteFaqByIds(faqIds));
    }
}
