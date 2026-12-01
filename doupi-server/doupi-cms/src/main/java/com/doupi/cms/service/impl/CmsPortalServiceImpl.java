package com.doupi.cms.service.impl;

import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.cms.domain.*;
import com.doupi.cms.mapper.*;
import com.doupi.cms.service.ICmsPortalService;

/**
 * 官网CMS独立业务实现类 (100% 真实操作 MySQL 数据库)
 * 彻底消除代码硬编码与内存列表，所有数据落库持久化
 *
 * <p><b>所属分层：</b>{@code ServiceImpl}（业务逻辑实现层）<br>
 * <b>所属模块：</b>{@code doupi-cms}（校园官网内容管理模块）<br>
 * <b>实现接口：</b>{@link ICmsPortalService}</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 承担校园官网六大核心运营内容资源的真实 MySQL 持久化与业务编排，涵盖：
 * <ol>
 *   <li>门户基础参数（{@code doupi_cms_config}）：全量键值对加载与事务化批量幂等更新（Upsert）；</li>
 *   <li>公文与资讯库（{@code doupi_cms_article}）：列表检索、详情读取、新增/更新（同一事务内联动公开版本发布元数据同步）与批量物理删除；</li>
 *   <li>名师天团库（{@code doupi_cms_teacher}）：校级管理与骨干师资档案的增删改查；</li>
 *   <li>校园设施库（{@code doupi_cms_facility}）：教学/运动/生活/生态分区设施信息的增删改查；</li>
 *   <li>轮播横幅库（{@code doupi_cms_banner}）：支持多端（{@code all}/{@code pc}/{@code mobile}）首页海报横幅的增删改查；</li>
 *   <li>常见问答库（{@code doupi_cms_faq}）：招生报名、费用、课程等 FAQ 条目的增删改查。</li>
 * </ol></p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b>
 * <ul>
 *   <li>Spring Framework：{@code @Service}（Bean 注册）、{@code @Autowired}（Mapper 依赖注入）、{@code @Transactional}（声明式数据库事务管理，保证多步写操作原子性）。</li>
 *   <li>MyBatis 数据访问层：{@link CmsConfigMapper}、{@link CmsArticleMapper}、{@link CmsTeacherMapper}、{@link CmsFacilityMapper}、{@link CmsBannerMapper}、{@link CmsFaqMapper}、{@link PublicCmsMapper}。</li>
 *   <li>安全上下文工具：{@code com.doupi.common.utils.SecurityUtils#getUserId()}（在资讯新增与更新时提取当前登录操作人 ID，写入公开发布人审计字段 {@code published_by}）。</li>
 *   <li>JDK 集合框架：{@link java.util.Map}、{@link java.util.HashMap}、{@link java.util.List}。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为官网 CMS 内容库的统一持久化服务底座，一方面支撑管理后台（{@code CmsPortalController}）由宣传办/校办行政人员执行的日常内容维护与发布，
 * 另一方面支撑官网游客门户（{@code CmsPublicController}）读取已启用态的名师、设施、轮播横幅与常见问答列表；
 * 其中公文资讯的写入会自动推进公开版本号（{@code revision}/{@code version}）与 UTC 发布时间（{@code published_at}），确保对外公开读接口（{@code PublicCmsService}）可立即感知最新已发布内容或下线草稿。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.cms.controller.CmsPortalController}（管理后台 {@code /cms} 全量 27 个管理端接口，覆盖 6 大内容资源的查/增/改/删与门户参数配置）。</li>
 *       <li>{@code com.doupi.cms.controller.CmsPublicController}（游客公开端 {@code /api/public/v1/cms}，调用 {@code selectTeacherList}、{@code selectFacilityList}、{@code selectBannerList}、{@code selectFaqList} 四个公开列表查询方法，且在入参中强制锁定 {@code status="0"}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>{@link CmsConfigMapper} → 数据表 {@code doupi_cms_config}（{@code selectAllConfigs}、{@code upsertConfig}）。</li>
 *       <li>{@link CmsArticleMapper} → 数据表 {@code doupi_cms_article}（{@code selectArticleList}、{@code selectArticleById}、{@code insertArticle}、{@code updateArticle}、{@code deleteArticleByIds}）。</li>
 *       <li>{@link PublicCmsMapper} → 数据表 {@code doupi_cms_article}（{@code publishArticle}，同步递增 {@code revision}/{@code version}、写入 {@code published_by} 并计算 {@code published_at}）。</li>
 *       <li>{@link CmsTeacherMapper} → 数据表 {@code doupi_cms_teacher}（{@code selectTeacherList}、{@code selectTeacherById}、{@code insertTeacher}、{@code updateTeacher}、{@code deleteTeacherByIds}）。</li>
 *       <li>{@link CmsFacilityMapper} → 数据表 {@code doupi_cms_facility}（{@code selectFacilityList}、{@code selectFacilityById}、{@code insertFacility}、{@code updateFacility}、{@code deleteFacilityByIds}）。</li>
 *       <li>{@link CmsBannerMapper} → 数据表 {@code doupi_cms_banner}（{@code selectBannerList}、{@code selectBannerById}、{@code insertBanner}、{@code updateBanner}、{@code deleteBannerByIds}）。</li>
 *       <li>{@link CmsFaqMapper} → 数据表 {@code doupi_cms_faq}（{@code selectFaqList}、{@code selectFaqById}、{@code insertFaq}、{@code updateFaq}、{@code deleteFaqByIds}）。</li>
 *       <li>{@code com.doupi.common.utils.SecurityUtils#getUserId()} → Spring Security {@code SecurityContextHolder}（提取当前登录用户 ID）。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 * 
 * @author doupi
 */
@Service
public class CmsPortalServiceImpl implements ICmsPortalService
{
    /** 公开内容发布元数据同步 Mapper，用于在资讯新增/更新后刷新 revision、version、published_by 与 published_at */
    @Autowired
    private PublicCmsMapper publications;

    /** 官网门户基础参数 Mapper，操作 doupi_cms_config 表 */
    @Autowired
    private CmsConfigMapper configMapper;

    /** 官网公文与资讯 Mapper，操作 doupi_cms_article 表 */
    @Autowired
    private CmsArticleMapper articleMapper;

    /** 官网名师天团档案 Mapper，操作 doupi_cms_teacher 表 */
    @Autowired
    private CmsTeacherMapper teacherMapper;

    /** 官网校园设施场馆 Mapper，操作 doupi_cms_facility 表 */
    @Autowired
    private CmsFacilityMapper facilityMapper;

    /** 官网多端轮播横幅 Mapper，操作 doupi_cms_banner 表 */
    @Autowired
    private CmsBannerMapper bannerMapper;

    /** 官网招生常见问答 Mapper，操作 doupi_cms_faq 表 */
    @Autowired
    private CmsFaqMapper faqMapper;

    // ==================== 1. 门户参数 (全真实读写 doupi_cms_config) ====================

    /**
     * 获取官网门户全量基础参数配置并组装为扁平键值对 Map
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>初始化空的结果容器 {@link HashMap}。</li>
     *   <li>调用 {@link CmsConfigMapper#selectAllConfigs()} 从 {@code doupi_cms_config} 表全量拉取配置记录列表。</li>
     *   <li>对返回列表判空后顺序遍历，将每条记录的 {@code configKey} 映射为键、{@code configValue} 映射为值写入结果 Map。</li>
     *   <li>返回组装完成的配置映射表。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，单次只读全表查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#getConfig} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:list')")} 校验。</li>
     *   <li>参数校验：无入参，无 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>若配置表为空或 Mapper 返回 {@code null}，安全返回空 Map（{@code {}}），不会抛出 {@link NullPointerException}。</li>
     *   <li>若数据库中存在同名 {@code config_key}（受唯一索引约束正常不会出现），后遍历项会覆盖先遍历项；{@code configValue} 为 {@code null} 时 {@link HashMap} 允许写入 {@code null} 值。</li>
     *   <li>本方法不捕获异常；若数据库连接或 SQL 执行异常，将抛出 Spring {@code DataAccessException} 交由上层全局异常处理器处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#getConfig}（{@code GET /cms/config}）。</li>
     *   <li>内部依赖：{@link CmsConfigMapper#selectAllConfigs()}、{@link CmsConfig#getConfigKey()}、{@link CmsConfig#getConfigValue()}。</li>
     *   <li>下游交互：{@code GET /cms/config} → {@code CmsPortalServiceImpl.getSiteConfig} → {@code CmsConfigMapper.selectAllConfigs} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：返回 {@code Map<String, Object>} 经 {@code CmsPortalController#getConfig} 包装为 {@code AjaxResult.data}，供管理后台门户参数配置页面回显所有站点配置项。</li>
     * </ul></p>
     *
     * @return 全量门户参数键值对映射表（Key 为 {@code config_key} 如 {@code site_name}/{@code slogan}/{@code icp} 等，Value 为对应的 {@code config_value} 字符串；无数据时返回空 Map）
     */
    @Override
    public Map<String, Object> getSiteConfig()
    {
        Map<String, Object> result = new HashMap<>();
        List<CmsConfig> configs = configMapper.selectAllConfigs();
        // 防御 Mapper 异常返回 null 导致增强 for 循环抛出空指针，确保调用方始终获得非空 Map
        if (configs != null)
        {
            for (CmsConfig item : configs)
            {
                // 将行式存储的键值表折叠为扁平对象结构，方便前端表单按字段名直接绑定回显
                result.put(item.getConfigKey(), item.getConfigValue());
            }
        }
        return result;
    }

    /**
     * 事务化批量保存或更新官网门户基础参数配置（Upsert 幂等写入）
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>前置判空：若入参 {@code config} 为 {@code null} 或空 Map，直接短路返回，避免无效数据库交互。</li>
     *   <li>遍历 {@code config} 中的每一对键值项：提取参数键 {@code key}，将非空值通过 {@link String#valueOf(Object)} 转为字符串，{@code null} 值兜底转为空字符串 {@code ""}。</li>
     *   <li>逐项调用 {@link CmsConfigMapper#upsertConfig(String, String, String)} 执行 {@code INSERT ... ON DUPLICATE KEY UPDATE}，键不存在时新建记录、键已存在时覆写 {@code config_value}/{@code config_name} 并刷新 {@code update_time}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}（默认传播级别 {@code REQUIRED}，遇到 {@code RuntimeException}/{@code Error} 自动回滚），确保批量多键写入全部成功或整体回滚。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#updateConfig} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:config:edit')")} 校验。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，仅执行 {@code null}/空集合短路保护。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>入参 {@code config} 为 {@code null} 或 {@code isEmpty()} 时静默返回，不执行任何 SQL，也不抛异常。</li>
     *   <li>某个条目值为 {@code null} 时强制转换为 {@code ""}，避免落库字面量 {@code "null"} 或触发列非空约束。</li>
     *   <li>并发写入同一 {@code config_key} 时依赖 MySQL 唯一索引与 {@code ON DUPLICATE KEY UPDATE} 保证最终一致性；若任意一条 SQL 违反列长度或非空约束（如 {@code key == null}），抛出 {@code DataAccessException} 并触发整批事务回滚。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#updateConfig}（{@code PUT /cms/config}）。</li>
     *   <li>内部依赖：{@link CmsConfigMapper#upsertConfig(String, String, String)}。</li>
     *   <li>下游交互：{@code PUT /cms/config} → {@code CmsPortalServiceImpl.updateSiteConfig} → {@code CmsConfigMapper.upsertConfig} → 数据表 {@code doupi_cms_config}。</li>
     *   <li>返回流向：无返回值（{@code void}）；正常执行完毕后由 {@code CmsPortalController#updateConfig} 向管理后台返回发布成功提示 {@code AjaxResult}。</li>
     * </ul></p>
     *
     * @param config 待批量写入的门户配置键值映射表（Key 对应 {@code doupi_cms_config.config_key}，Value 可为任意标量对象，{@code null} 将被转为空串 {@code ""}）
     */
    @Override
    @Transactional
    public void updateSiteConfig(Map<String, Object> config)
    {
        // 空提交直接短路，避免开启事务后做无意义的循环与空写操作
        if (config == null || config.isEmpty())
        {
            return;
        }

        for (Map.Entry<String, Object> entry : config.entrySet())
        {
            String key = entry.getKey();
            Object val = entry.getValue();
            // 显式将 null 转为 ""，防止 String.valueOf(null) 生成字面量 "null" 污染官网展示配置
            String strVal = val != null ? String.valueOf(val) : "";
            // 后台表单仅提交键值对而不含中文配置名称，此处复用 key 作为 config_name 占位以通过 Upsert 写入
            configMapper.upsertConfig(key, strVal, key);
        }
    }

    // ==================== 2. 公文与资讯 (doupi_cms_article) ====================

    /**
     * 按条件查询官网公文与资讯列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>直接将查询条件实体 {@code article} 委托给 {@link CmsArticleMapper#selectArticleList(CmsArticle)} 执行动态 SQL 检索。</li>
     *   <li>底层 SQL 支持按 {@code title}（模糊）、{@code kind}（精确）、{@code category}（精确）、{@code status}（精确）、{@code author}（模糊）组合筛选，结果按 {@code sort_order DESC, article_id DESC} 排序。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#listArticle} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:article:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，过滤条件字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code article} 所有筛选属性均为空时查询全表记录；无匹配记录时 MyBatis 返回空 {@link List}（非 {@code null}）。</li>
     *   <li>若上游开启了 PageHelper 分页则自动分页；当前管理端调用方未调用 {@code startPage()}，故返回完整列表。</li>
     *   <li>数据库访问异常原样向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#listArticle}（{@code GET /cms/article/list}）。</li>
     *   <li>内部依赖：{@link CmsArticleMapper#selectArticleList(CmsArticle)}。</li>
     *   <li>下游交互：{@code GET /cms/article/list} → {@code CmsPortalServiceImpl.selectArticleList} → {@code CmsArticleMapper.selectArticleList} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回的 {@code List<CmsArticle>} 交由 {@code CmsPortalController#listArticle} 通过 {@code getDataTable(list)} 封装为 {@code TableDataInfo} 返回管理后台资讯列表页。</li>
     * </ul></p>
     *
     * @param article 查询过滤条件对象（可选字段：{@code title}、{@code kind}、{@code category}、{@code status}、{@code author}）
     * @return 符合条件的公文与资讯实体列表（按 {@code sort_order DESC, article_id DESC} 排序；无匹配数据时返回空集合）
     */
    @Override
    public List<CmsArticle> selectArticleList(CmsArticle article)
    {
        return articleMapper.selectArticleList(article);
    }

    /**
     * 根据主键 ID 查询单篇公文或资讯详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsArticleMapper#selectArticleById(Long)} 按 {@code article_id} 精确查询包含富文本正文在内的完整资讯实体并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读主键查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#getArticle} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:article:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code articleId} 为 {@code null} 或数据库中无对应主键记录时，返回 {@code null}。</li>
     *   <li>底层 SQL 执行异常以 {@code DataAccessException} 向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#getArticle}（{@code GET /cms/article/{articleId}}）。</li>
     *   <li>内部依赖：{@link CmsArticleMapper#selectArticleById(Long)}。</li>
     *   <li>下游交互：{@code GET /cms/article/{articleId}} → {@code CmsPortalServiceImpl.selectArticleById} → {@code CmsArticleMapper.selectArticleById} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回的 {@link CmsArticle}（或 {@code null}）由 {@code CmsPortalController#getArticle} 封装为 {@code AjaxResult.data}，用于管理后台编辑弹窗/详情抽屉回显。</li>
     * </ul></p>
     *
     * @param articleId 公文/资讯主键 ID（对应 {@code doupi_cms_article.article_id}）
     * @return 对应的 {@link CmsArticle} 实体对象；记录不存在时返回 {@code null}
     */
    @Override
    public CmsArticle selectArticleById(Long articleId)
    {
        return articleMapper.selectArticleById(articleId);
    }

    /**
     * 新增官网公文或资讯并在同一事务内同步公开发布版本元数据
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsArticleMapper#insertArticle(CmsArticle)} 将资讯写入 {@code doupi_cms_article} 表；MyBatis 通过 {@code useGeneratedKeys="true" keyProperty="articleId"} 回填自增主键至 {@code article.articleId}，未传入的缺省列由 SQL {@code COALESCE} 补齐默认值（发布日期默认当天、作者默认「汉外华襄校办」、状态默认 {@code "0"}、排序默认 {@code 0}）。</li>
     *   <li>通过 {@code SecurityUtils.getUserId()} 从当前 Spring Security 上下文获取服务端登录操作人 ID。</li>
     *   <li>调用 {@link PublicCmsMapper#publishArticle(long, Long)} 推进该记录的 {@code revision} 与 {@code version} 计数器、记录 {@code published_by}，并按 {@code status} 计算 UTC 发布时间戳 {@code published_at}（{@code status='0'} 时取当前 UTC 时间与 {@code published_date} 转 UTC 后的较大值以支持定时发布；非 {@code '0'} 草稿态时置为 {@code NULL}）。</li>
     *   <li>返回插入语句的影响行数 {@code rows}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，确保「主记录插入」与「公开版本元数据同步」同成功同回滚，杜绝插入成功但 {@code published_at} 缺失导致官网不可见的半成品状态。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#addArticle} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:article:add')")} 校验。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，依赖数据库列约束与上层绑定。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>依赖有效登录态调用 {@code SecurityUtils.getUserId()}：若在匿名上下文或未认证线程中调用，{@code SecurityUtils.getUserId()} 将抛出 {@code ServiceException("获取用户ID异常", 401)}，并触发本事务整体回滚（已插入的记录也会被撤销）。</li>
     *   <li>若 {@code article} 为 {@code null} 或缺少数据库必填列，插入阶段即抛出异常并回滚；{@code publishArticle} 依赖回填后的 {@code article.getArticleId()}，拆箱 {@code Long -> long} 时要求自增主键回填成功。</li>
     *   <li>当提交为草稿（{@code status="1"}）时，{@code publishArticle} 仍会推进版本号并将 {@code published_at} 置为 {@code NULL}，对外公开查询自动屏蔽草稿。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#addArticle}（{@code POST /cms/article}）。</li>
     *   <li>内部依赖：{@link CmsArticleMapper#insertArticle(CmsArticle)}、{@link PublicCmsMapper#publishArticle(long, Long)}、{@code com.doupi.common.utils.SecurityUtils#getUserId()}。</li>
     *   <li>下游交互：{@code POST /cms/article} → {@code CmsPortalServiceImpl.insertArticle} → {@code CmsArticleMapper.insertArticle} + {@code PublicCmsMapper.publishArticle} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回插入影响行数 {@code int}，由 {@code CmsPortalController#addArticle} 传入 {@code toAjax(rows)} 转换为成功/失败 {@code AjaxResult} 响应管理后台。</li>
     * </ul></p>
     *
     * @param article 待新增的资讯实体（含 {@code title}、{@code kind}、{@code category}、{@code summary}、{@code content}、{@code coverUrl}、{@code publishedDate}、{@code author}、{@code status}、{@code sortOrder}；方法执行后 {@code articleId} 会被回填）
     * @return 数据库插入影响行数（正常成功时为 {@code 1}）
     */
    @Override
    @Transactional
    public int insertArticle(CmsArticle article)
    {
        // 执行插入并通过 MyBatis useGeneratedKeys 回填自增主键 articleId，供下一步发布元数据同步使用
        int rows=articleMapper.insertArticle(article);
        // 同步写入 revision/version、published_by（服务端登录态推导）及 UTC published_at，驱动对外公开查询可见性
        publications.publishArticle(article.getArticleId(),com.doupi.common.utils.SecurityUtils.getUserId());
        return rows;
    }

    /**
     * 修改官网公文或资讯并在更新生效时同步刷新公开发布版本元数据
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsArticleMapper#updateArticle(CmsArticle)} 按主键 {@code articleId} 动态更新请求体中非空的业务字段，并刷新 {@code update_time}。</li>
     *   <li>判断实际受影响行数 {@code rows > 0}：仅当目标记录存在且更新成功时，提取当前登录用户 ID 并调用 {@link PublicCmsMapper#publishArticle(long, Long)}，同步递增 {@code revision}/{@code version}、更新 {@code published_by} 并根据最新 {@code status} 与 {@code published_date} 重算 {@code published_at}（改为草稿时自动清空 {@code published_at} 实现即时下线）。</li>
     *   <li>返回主更新语句影响行数 {@code rows}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：标注 {@code @Transactional}，保障资讯内容修改与公开发布元数据刷新处于同一原子事务中。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#editArticle} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:article:edit')")} 校验。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，依赖入参提供有效 {@code articleId}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code article.articleId} 不存在导致 {@code rows == 0} 时，跳过 {@code publishArticle}，既避免无意义的二次 SQL，也避免无谓读取安全上下文，最终返回 {@code 0} 供上层识别为修改失败。</li>
     *   <li>当 {@code rows > 0} 但当前线程无认证用户时，{@code SecurityUtils.getUserId()} 抛出 {@code ServiceException(401)} 并回滚主更新操作。</li>
     *   <li>数据库约束冲突或连接故障抛出 {@code DataAccessException} 并自动回滚事务。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#editArticle}（{@code PUT /cms/article}）。</li>
     *   <li>内部依赖：{@link CmsArticleMapper#updateArticle(CmsArticle)}、{@link PublicCmsMapper#publishArticle(long, Long)}、{@code com.doupi.common.utils.SecurityUtils#getUserId()}。</li>
     *   <li>下游交互：{@code PUT /cms/article} → {@code CmsPortalServiceImpl.updateArticle} → {@code CmsArticleMapper.updateArticle} + {@code PublicCmsMapper.publishArticle} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回更新影响行数 {@code int}，由 {@code CmsPortalController#editArticle} 经 {@code toAjax(rows)} 封装为 {@code AjaxResult} 返回管理后台。</li>
     * </ul></p>
     *
     * @param article 待修改的资讯实体（必须携带目标主键 {@code articleId}，其余非空字段按需选择性更新）
     * @return 数据库主更新影响行数（命中并更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    @Override
    @Transactional
    public int updateArticle(CmsArticle article)
    {
        int rows=articleMapper.updateArticle(article);
        // 仅在目标文章真实存在并完成更新后才推进公开版本号与发布时间，避免对不存在的 ID 执行无效二次更新
        if(rows>0) publications.publishArticle(article.getArticleId(),com.doupi.common.utils.SecurityUtils.getUserId());
        return rows;
    }

    /**
     * 按主键 ID 数组批量物理删除官网公文或资讯
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>对入参 {@code ids} 进行空引用及空数组防御检查，为空时直接返回 {@code 0}。</li>
     *   <li>调用 {@link CmsArticleMapper#deleteArticleByIds(Long[])} 执行 {@code DELETE FROM doupi_cms_article WHERE article_id IN (...)} 批量删除并返回删除条数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 MySQL DELETE 语句本身具备语句级原子性）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#removeArticle} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:article:remove')")} 校验。</li>
     *   <li>参数校验：本层无 {@code @Validated}/{@code @Valid}，内置空数组短路校验。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>若 {@code ids == null} 或 {@code ids.length == 0}，直接返回 {@code 0}，避免 MyBatis {@code <foreach>} 生成语法错误的 {@code IN ()} SQL。</li>
     *   <li>若数组中包含不存在的 ID，仅删除存在的记录并返回实际删除行数；全部不存在时返回 {@code 0}。</li>
     *   <li>底层 SQL 执行异常以 {@code DataAccessException} 向上抛出。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#removeArticle}（{@code DELETE /cms/article/{articleIds}}）。</li>
     *   <li>内部依赖：{@link CmsArticleMapper#deleteArticleByIds(Long[])}。</li>
     *   <li>下游交互：{@code DELETE /cms/article/{articleIds}} → {@code CmsPortalServiceImpl.deleteArticleByIds} → {@code CmsArticleMapper.deleteArticleByIds} → 数据表 {@code doupi_cms_article}。</li>
     *   <li>返回流向：返回实际删除行数 {@code int}，由 {@code CmsPortalController#removeArticle} 经 {@code toAjax(rows)} 转为操作结果返回管理后台。</li>
     * </ul></p>
     *
     * @param ids 待批量删除的公文/资讯主键 ID 数组（允许为空，为空时直接返回 {@code 0}）
     * @return 实际删除的记录条数（入参为空或无匹配记录时返回 {@code 0}）
     */
    @Override
    public int deleteArticleByIds(Long[] ids)
    {
        // 防御空数组传入 MyBatis <foreach> 拼接出非法 SQL "article_id in ()"
        if (ids == null || ids.length == 0) return 0;
        return articleMapper.deleteArticleByIds(ids);
    }

    // ==================== 3. 名师天团 (doupi_cms_teacher) ====================

    /**
     * 按条件查询官网名师天团档案列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>委托 {@link CmsTeacherMapper#selectTeacherList(CmsTeacher)} 执行条件检索。</li>
     *   <li>底层 SQL 支持按 {@code name}（模糊）、{@code subject}（精确）、{@code category}（精确）、{@code groupName}（精确）、{@code status}（精确）筛选，结果按 {@code sort_order ASC, teacher_id ASC} 升序排列。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；管理端由 {@code CmsPortalController#listTeacher} 校验 {@code cms:teacher:list}，公开端由 {@code CmsPublicController#getTeachers} 匿名放行并强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，筛选字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空集合 {@code []}，不返回 {@code null}。</li>
     *   <li>本方法不做可见性状态覆写，调用方需按场景决定是否传入 {@code status="0"}（公开端已强制锁定）。</li>
     *   <li>数据库异常以 {@code DataAccessException} 向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code CmsPortalController#listTeacher}（{@code GET /cms/teacher/list}，管理后台查询全部或按状态筛选）；</li>
     *       <li>{@code CmsPublicController#getTeachers}（{@code GET /api/public/v1/cms/teachers}，官网游客端锁定 {@code status="0"} 查询）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link CmsTeacherMapper#selectTeacherList(CmsTeacher)}。</li>
     *   <li>下游交互：{@code GET /cms/teacher/list} 或 {@code GET /api/public/v1/cms/teachers} → {@code CmsPortalServiceImpl.selectTeacherList} → {@code CmsTeacherMapper.selectTeacherList} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：管理端封装为 {@code TableDataInfo} 返回后台名师管理表格；公开端封装为 {@code AjaxResult.data} 供官网师资风采模块展示。</li>
     * </ul></p>
     *
     * @param teacher 查询条件对象（可选字段：{@code name}、{@code subject}、{@code category}、{@code groupName}、{@code status}）
     * @return 符合条件的名师档案列表（按 {@code sort_order ASC, teacher_id ASC} 排序；无数据时返回空列表）
     */
    @Override
    public List<CmsTeacher> selectTeacherList(CmsTeacher teacher)
    {
        return teacherMapper.selectTeacherList(teacher);
    }

    /**
     * 根据主键 ID 查询单个名师档案详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsTeacherMapper#selectTeacherById(Long)} 按 {@code teacher_id} 精确读取完整教师档案并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#getTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code teacherId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     *   <li>数据库访问异常原样抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#getTeacher}（{@code GET /cms/teacher/{teacherId}}）。</li>
     *   <li>内部依赖：{@link CmsTeacherMapper#selectTeacherById(Long)}。</li>
     *   <li>下游交互：{@code GET /cms/teacher/{teacherId}} → {@code CmsPortalServiceImpl.selectTeacherById} → {@code CmsTeacherMapper.selectTeacherById} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：返回的 {@link CmsTeacher}（或 {@code null}）由 {@code CmsPortalController#getTeacher} 包装为 {@code AjaxResult.data} 返回管理后台编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param teacherId 名师主键 ID（对应 {@code doupi_cms_teacher.teacher_id}）
     * @return 对应的 {@link CmsTeacher} 实体；记录不存在时返回 {@code null}
     */
    @Override
    public CmsTeacher selectTeacherById(Long teacherId)
    {
        return teacherMapper.selectTeacherById(teacherId);
    }

    /**
     * 新增官网名师档案记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsTeacherMapper#insertTeacher(CmsTeacher)} 向 {@code doupi_cms_teacher} 表插入记录并回填自增主键 {@code teacherId}。</li>
     *   <li>未传入的缺省字段由 Mapper XML 中 SQL {@code COALESCE} 补齐默认值：{@code slug} 自动生成 {@code t-{uuid_short()}}、{@code category='special'}、{@code groupName='faculty'}、{@code tags=''}、{@code years=10}、{@code status='0'}、{@code sortOrder=0}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 INSERT 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#addTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:add')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，依赖数据库唯一索引及列约束。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>若显式传入重复的 {@code slug} 触发唯一键冲突，或必填列为空，将抛出 Spring {@code DuplicateKeyException}/{@code DataIntegrityViolationException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#addTeacher}（{@code POST /cms/teacher}）。</li>
     *   <li>内部依赖：{@link CmsTeacherMapper#insertTeacher(CmsTeacher)}。</li>
     *   <li>下游交互：{@code POST /cms/teacher} → {@code CmsPortalServiceImpl.insertTeacher} → {@code CmsTeacherMapper.insertTeacher} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：返回插入影响行数 {@code int}，由 {@code CmsPortalController#addTeacher} 经 {@code toAjax(rows)} 封装后响应管理后台。</li>
     * </ul></p>
     *
     * @param teacher 待新增的名师档案实体（含姓名、学科、头衔、分类、履历、头像等；插入后 {@code teacherId} 会被回填）
     * @return 数据库插入影响行数（正常成功时为 {@code 1}）
     */
    @Override
    public int insertTeacher(CmsTeacher teacher)
    {
        return teacherMapper.insertTeacher(teacher);
    }

    /**
     * 修改官网名师档案记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsTeacherMapper#updateTeacher(CmsTeacher)} 按主键 {@code teacherId} 动态更新实体中非空字段，并自动将 {@code update_time} 刷新为当前数据库时间。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 UPDATE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#editTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:edit')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，依赖入参携带有效 {@code teacherId}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code teacherId} 为 {@code null} 或记录不存在时返回 {@code 0}。</li>
     *   <li>若修改后的 {@code slug} 与其他记录冲突，抛出 {@code DuplicateKeyException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#editTeacher}（{@code PUT /cms/teacher}）。</li>
     *   <li>内部依赖：{@link CmsTeacherMapper#updateTeacher(CmsTeacher)}。</li>
     *   <li>下游交互：{@code PUT /cms/teacher} → {@code CmsPortalServiceImpl.updateTeacher} → {@code CmsTeacherMapper.updateTeacher} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：返回更新影响行数 {@code int}，由 {@code CmsPortalController#editTeacher} 经 {@code toAjax(rows)} 返回至管理后台编辑弹窗。</li>
     * </ul></p>
     *
     * @param teacher 待修改的名师档案实体（必须包含有效 {@code teacherId}，其余非空属性选择性更新）
     * @return 数据库更新影响行数（成功命中更新返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    @Override
    public int updateTeacher(CmsTeacher teacher)
    {
        return teacherMapper.updateTeacher(teacher);
    }

    /**
     * 按主键 ID 数组批量物理删除官网名师档案
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>检查 {@code ids} 是否为 {@code null} 或长度为 {@code 0}，为空时直接返回 {@code 0}。</li>
     *   <li>调用 {@link CmsTeacherMapper#deleteTeacherByIds(Long[])} 执行批量 {@code DELETE ... WHERE teacher_id IN (...)} 删除并返回受影响行数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 DELETE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#removeTeacher} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:teacher:remove')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，内置空数组保护。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code ids == null || ids.length == 0} 时短路返回 {@code 0}，避免拼接非法 SQL {@code IN ()}。</li>
     *   <li>部分或全部 ID 不存在时仅删除实际存在行并返回对应行数；数据库异常以 {@code DataAccessException} 向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#removeTeacher}（{@code DELETE /cms/teacher/{teacherIds}}）。</li>
     *   <li>内部依赖：{@link CmsTeacherMapper#deleteTeacherByIds(Long[])}。</li>
     *   <li>下游交互：{@code DELETE /cms/teacher/{teacherIds}} → {@code CmsPortalServiceImpl.deleteTeacherByIds} → {@code CmsTeacherMapper.deleteTeacherByIds} → 数据表 {@code doupi_cms_teacher}。</li>
     *   <li>返回流向：返回实际删除行数 {@code int}，经 {@code CmsPortalController#removeTeacher} 调用 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param ids 待批量删除的名师主键 ID 数组（允许为空，为空时直接返回 {@code 0}）
     * @return 实际删除的记录条数（入参为空或无匹配记录时返回 {@code 0}）
     */
    @Override
    public int deleteTeacherByIds(Long[] ids)
    {
        // 防御空数组传入 MyBatis <foreach> 导致生成非法 SQL "teacher_id in ()"
        if (ids == null || ids.length == 0) return 0;
        return teacherMapper.deleteTeacherByIds(ids);
    }

    // ==================== 4. 校园设施 (doupi_cms_facility) ====================

    /**
     * 按条件查询官网校园环境设施列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>委托 {@link CmsFacilityMapper#selectFacilityList(CmsFacility)} 执行条件检索。</li>
     *   <li>底层 SQL 支持按 {@code name}（模糊）、{@code zone}（精确分区）、{@code status}（精确状态）过滤，结果按 {@code sort_order ASC, facility_id ASC} 排序。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；管理端由 {@code CmsPortalController#listFacility} 校验 {@code cms:facility:list}，公开端由 {@code CmsPublicController#getFacilities} 匿名放行并强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有过滤字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空 {@link List}（非 {@code null}）；本层不覆写 {@code status}，由调用方按业务场景控制可见范围。</li>
     *   <li>数据库异常以 {@code DataAccessException} 向上抛出。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code CmsPortalController#listFacility}（{@code GET /cms/facility/list}，管理后台全量/按条件检索）；</li>
     *       <li>{@code CmsPublicController#getFacilities}（{@code GET /api/public/v1/cms/facilities}，官网游客端锁定 {@code status="0"} 查询）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link CmsFacilityMapper#selectFacilityList(CmsFacility)}。</li>
     *   <li>下游交互：{@code GET /cms/facility/list} 或 {@code GET /api/public/v1/cms/facilities} → {@code CmsPortalServiceImpl.selectFacilityList} → {@code CmsFacilityMapper.selectFacilityList} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：管理端经 {@code getDataTable(list)} 封装为 {@code TableDataInfo} 返回后台设施管理页；公开端封装为 {@code AjaxResult.data} 供官网校园环境导览渲染。</li>
     * </ul></p>
     *
     * @param facility 查询条件对象（可选字段：{@code name}、{@code zone}、{@code status}）
     * @return 符合条件的校园设施列表（按 {@code sort_order ASC, facility_id ASC} 排序；无匹配数据时返回空列表）
     */
    @Override
    public List<CmsFacility> selectFacilityList(CmsFacility facility)
    {
        return facilityMapper.selectFacilityList(facility);
    }

    /**
     * 根据主键 ID 查询单个校园设施详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsFacilityMapper#selectFacilityById(Long)} 按 {@code facility_id} 精确查询场馆详情并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#getFacility} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:facility:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code facilityId} 为 {@code null} 或目标记录不存在时返回 {@code null}。</li>
     *   <li>数据库访问异常原样抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#getFacility}（{@code GET /cms/facility/{facilityId}}）。</li>
     *   <li>内部依赖：{@link CmsFacilityMapper#selectFacilityById(Long)}。</li>
     *   <li>下游交互：{@code GET /cms/facility/{facilityId}} → {@code CmsPortalServiceImpl.selectFacilityById} → {@code CmsFacilityMapper.selectFacilityById} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：返回的 {@link CmsFacility}（或 {@code null}）由 {@code CmsPortalController#getFacility} 封装为 {@code AjaxResult.data} 返回管理后台编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param facilityId 校园设施主键 ID（对应 {@code doupi_cms_facility.facility_id}）
     * @return 对应的 {@link CmsFacility} 实体；记录不存在时返回 {@code null}
     */
    @Override
    public CmsFacility selectFacilityById(Long facilityId)
    {
        return facilityMapper.selectFacilityById(facilityId);
    }

    /**
     * 新增官网校园设施记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsFacilityMapper#insertFacility(CmsFacility)} 写入 {@code doupi_cms_facility} 表并回填自增主键 {@code facilityId}。</li>
     *   <li>缺省属性由 SQL {@code COALESCE} 自动填充：{@code facilityCode} 生成 {@code f-{uuid_short()}}、{@code tag='核心设施'}、{@code zone='教学'}、{@code status='0'}、{@code sortOrder=0}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 INSERT 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#addFacility} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:facility:add')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，依赖数据库列与唯一性约束。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>若显式传入的 {@code facilityCode} 与已有记录重复或必填字段缺失，抛出 {@code DataAccessException} 交由全局异常处理器转换。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#addFacility}（{@code POST /cms/facility}）。</li>
     *   <li>内部依赖：{@link CmsFacilityMapper#insertFacility(CmsFacility)}。</li>
     *   <li>下游交互：{@code POST /cms/facility} → {@code CmsPortalServiceImpl.insertFacility} → {@code CmsFacilityMapper.insertFacility} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：返回插入影响行数 {@code int}，由 {@code CmsPortalController#addFacility} 经 {@code toAjax(rows)} 返回至管理后台新增表单。</li>
     * </ul></p>
     *
     * @param facility 待新增的校园设施实体（含编码、名称、标签、分区、面积、详情、实景图、状态、排序；插入后 {@code facilityId} 会被回填）
     * @return 数据库插入影响行数（正常成功时为 {@code 1}）
     */
    @Override
    public int insertFacility(CmsFacility facility)
    {
        return facilityMapper.insertFacility(facility);
    }

    /**
     * 修改官网校园设施记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsFacilityMapper#updateFacility(CmsFacility)} 按主键 {@code facilityId} 选择性更新非空设施属性，并刷新 {@code update_time} 为当前数据库时间。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 UPDATE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#editFacility} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:facility:edit')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，要求入参携带有效 {@code facilityId}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code facilityId} 为 {@code null} 或记录不存在时返回 {@code 0}；数据库约束冲突时抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#editFacility}（{@code PUT /cms/facility}）。</li>
     *   <li>内部依赖：{@link CmsFacilityMapper#updateFacility(CmsFacility)}。</li>
     *   <li>下游交互：{@code PUT /cms/facility} → {@code CmsPortalServiceImpl.updateFacility} → {@code CmsFacilityMapper.updateFacility} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：返回更新影响行数 {@code int}，由 {@code CmsPortalController#editFacility} 经 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param facility 待修改的校园设施实体（必须包含有效 {@code facilityId}，其余非空属性按需更新）
     * @return 数据库更新影响行数（命中并更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    @Override
    public int updateFacility(CmsFacility facility)
    {
        return facilityMapper.updateFacility(facility);
    }

    /**
     * 按主键 ID 数组批量物理删除官网校园设施记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>对入参 {@code ids} 执行空引用/空数组检查，为空时直接返回 {@code 0}。</li>
     *   <li>调用 {@link CmsFacilityMapper#deleteFacilityByIds(Long[])} 执行批量物理删除并返回删除条数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 DELETE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#removeFacility} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:facility:remove')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，内置空数组防御。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code ids == null || ids.length == 0} 时短路返回 {@code 0}，防止动态 SQL 生成非法 {@code IN ()} 子句。</li>
     *   <li>无匹配主键时返回 {@code 0}；数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#removeFacility}（{@code DELETE /cms/facility/{facilityIds}}）。</li>
     *   <li>内部依赖：{@link CmsFacilityMapper#deleteFacilityByIds(Long[])}。</li>
     *   <li>下游交互：{@code DELETE /cms/facility/{facilityIds}} → {@code CmsPortalServiceImpl.deleteFacilityByIds} → {@code CmsFacilityMapper.deleteFacilityByIds} → 数据表 {@code doupi_cms_facility}。</li>
     *   <li>返回流向：返回实际删除行数 {@code int}，由 {@code CmsPortalController#removeFacility} 经 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param ids 待批量删除的校园设施主键 ID 数组（允许为空，为空时直接返回 {@code 0}）
     * @return 实际删除的记录条数（入参为空或无匹配记录时返回 {@code 0}）
     */
    @Override
    public int deleteFacilityByIds(Long[] ids)
    {
        // 防御空数组传入 MyBatis <foreach> 拼接出非法 SQL "facility_id in ()"
        if (ids == null || ids.length == 0) return 0;
        return facilityMapper.deleteFacilityByIds(ids);
    }

    // ==================== 5. 轮播横幅 (doupi_cms_banner) ====================

    /**
     * 按条件查询官网轮播横幅列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>委托 {@link CmsBannerMapper#selectBannerList(CmsBanner)} 执行多条件查询。</li>
     *   <li>底层 SQL 支持按 {@code title}（模糊）、{@code platform}（非空时匹配 {@code platform = #{platform} OR platform = 'all'}，自动兼顾全端通用横幅）及 {@code status}（精确）筛选，结果按 {@code sort_order ASC, banner_id DESC} 排序。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；管理端由 {@code CmsPortalController#listBanner} 校验 {@code cms:banner:list}，公开端由 {@code CmsPublicController#getBanners} 匿名放行并强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，筛选条件均可选。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当传入 {@code platform}（如 {@code "pc"} 或 {@code "mobile"}）时，配置为 {@code "all"} 的通用轮播图同样会被一并返回。</li>
     *   <li>无匹配数据时返回空集合 {@code []}；数据库访问异常以 {@code DataAccessException} 向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code CmsPortalController#listBanner}（{@code GET /cms/banner/list}，管理后台列表查询）；</li>
     *       <li>{@code CmsPublicController#getBanners}（{@code GET /api/public/v1/cms/banners}，官网游客端锁定 {@code status="0"} 查询）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link CmsBannerMapper#selectBannerList(CmsBanner)}。</li>
     *   <li>下游交互：{@code GET /cms/banner/list} 或 {@code GET /api/public/v1/cms/banners} → {@code CmsPortalServiceImpl.selectBannerList} → {@code CmsBannerMapper.selectBannerList} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：管理端封装为 {@code TableDataInfo} 返回后台轮播图管理页；公开端封装为 {@code AjaxResult.data} 供门户首页轮播组件展示。</li>
     * </ul></p>
     *
     * @param banner 查询条件对象（可选字段：{@code title}、{@code platform}（{@code all}/{@code pc}/{@code mobile}）、{@code status}（{@code 0}=启用，{@code 1}=停用））
     * @return 符合条件的轮播横幅列表（按 {@code sort_order ASC, banner_id DESC} 排序；无数据时返回空列表）
     */
    @Override
    public List<CmsBanner> selectBannerList(CmsBanner banner)
    {
        return bannerMapper.selectBannerList(banner);
    }

    /**
     * 根据主键 ID 查询单个轮播横幅详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsBannerMapper#selectBannerById(Long)} 按 {@code banner_id} 精确读取轮播横幅配置并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#getBanner} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:banner:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code bannerId} 为 {@code null} 或记录不存在时返回 {@code null}；数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#getBanner}（{@code GET /cms/banner/{bannerId}}）。</li>
     *   <li>内部依赖：{@link CmsBannerMapper#selectBannerById(Long)}。</li>
     *   <li>下游交互：{@code GET /cms/banner/{bannerId}} → {@code CmsPortalServiceImpl.selectBannerById} → {@code CmsBannerMapper.selectBannerById} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：返回的 {@link CmsBanner}（或 {@code null}）由 {@code CmsPortalController#getBanner} 包装为 {@code AjaxResult.data} 返回管理后台编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param bannerId 轮播横幅主键 ID（对应 {@code doupi_cms_banner.banner_id}）
     * @return 对应的 {@link CmsBanner} 实体；记录不存在时返回 {@code null}
     */
    @Override
    public CmsBanner selectBannerById(Long bannerId)
    {
        return bannerMapper.selectBannerById(bannerId);
    }

    /**
     * 新增官网轮播横幅记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsBannerMapper#insertBanner(CmsBanner)} 插入 {@code doupi_cms_banner} 表并回填自增主键 {@code bannerId}。</li>
     *   <li>未传入的缺省字段由 SQL {@code COALESCE} 补齐默认值：{@code platform='all'}、{@code status='0'}、{@code sortOrder=0}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 INSERT 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#addBanner} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:banner:add')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，依赖数据库列约束。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>必填字段缺失或超长时由底层 JDBC/MyBatis 抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#addBanner}（{@code POST /cms/banner}）。</li>
     *   <li>内部依赖：{@link CmsBannerMapper#insertBanner(CmsBanner)}。</li>
     *   <li>下游交互：{@code POST /cms/banner} → {@code CmsPortalServiceImpl.insertBanner} → {@code CmsBannerMapper.insertBanner} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：返回插入影响行数 {@code int}，由 {@code CmsPortalController#addBanner} 经 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param banner 待新增的轮播横幅实体（含标题、图片地址、跳转链接、适配端、状态、排序；插入后 {@code bannerId} 会被回填）
     * @return 数据库插入影响行数（正常成功时为 {@code 1}）
     */
    @Override
    public int insertBanner(CmsBanner banner)
    {
        return bannerMapper.insertBanner(banner);
    }

    /**
     * 修改官网轮播横幅记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsBannerMapper#updateBanner(CmsBanner)} 按主键 {@code bannerId} 动态更新实体中非空字段，并刷新 {@code update_time} 为当前数据库时间。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 UPDATE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#editBanner} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:banner:edit')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，要求入参携带有效 {@code bannerId}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code bannerId} 为 {@code null} 或记录不存在时返回 {@code 0}；数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#editBanner}（{@code PUT /cms/banner}）。</li>
     *   <li>内部依赖：{@link CmsBannerMapper#updateBanner(CmsBanner)}。</li>
     *   <li>下游交互：{@code PUT /cms/banner} → {@code CmsPortalServiceImpl.updateBanner} → {@code CmsBannerMapper.updateBanner} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：返回更新影响行数 {@code int}，由 {@code CmsPortalController#editBanner} 经 {@code toAjax(rows)} 返回至管理后台编辑弹窗。</li>
     * </ul></p>
     *
     * @param banner 待修改的轮播横幅实体（必须包含有效 {@code bannerId}，其余非空属性按需选择性更新）
     * @return 数据库更新影响行数（命中并更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    @Override
    public int updateBanner(CmsBanner banner)
    {
        return bannerMapper.updateBanner(banner);
    }

    /**
     * 按主键 ID 数组批量物理删除官网轮播横幅记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>校验 {@code ids} 是否为 {@code null} 或空数组，为空时立即返回 {@code 0}。</li>
     *   <li>调用 {@link CmsBannerMapper#deleteBannerByIds(Long[])} 执行批量物理删除并返回删除条数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 DELETE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#removeBanner} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:banner:remove')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，内置空数组防御。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code ids == null || ids.length == 0} 时直接返回 {@code 0}，避免生成非法 SQL {@code IN ()}。</li>
     *   <li>无匹配记录时返回 {@code 0}；数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#removeBanner}（{@code DELETE /cms/banner/{bannerIds}}）。</li>
     *   <li>内部依赖：{@link CmsBannerMapper#deleteBannerByIds(Long[])}。</li>
     *   <li>下游交互：{@code DELETE /cms/banner/{bannerIds}} → {@code CmsPortalServiceImpl.deleteBannerByIds} → {@code CmsBannerMapper.deleteBannerByIds} → 数据表 {@code doupi_cms_banner}。</li>
     *   <li>返回流向：返回实际删除行数 {@code int}，由 {@code CmsPortalController#removeBanner} 经 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param ids 待批量删除的轮播横幅主键 ID 数组（允许为空，为空时直接返回 {@code 0}）
     * @return 实际删除的记录条数（入参为空或无匹配记录时返回 {@code 0}）
     */
    @Override
    public int deleteBannerByIds(Long[] ids)
    {
        // 防御空数组传入 MyBatis <foreach> 拼接出非法 SQL "banner_id in ()"
        if (ids == null || ids.length == 0) return 0;
        return bannerMapper.deleteBannerByIds(ids);
    }

    // ==================== 6. 常见问答 (doupi_cms_faq) ====================

    /**
     * 按条件查询官网常见问答（FAQ）列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>委托 {@link CmsFaqMapper#selectFaqList(CmsFaq)} 执行条件查询。</li>
     *   <li>底层 SQL 支持按 {@code question}（模糊）、{@code category}（精确分类，如报名/费用/课程/管理/住宿/心理）、{@code status}（精确状态）筛选，结果按 {@code sort_order ASC, faq_id DESC} 排序。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；管理端由 {@code CmsPortalController#listFaq} 校验 {@code cms:faq:list}，公开端由 {@code CmsPublicController#getFaqs} 匿名放行并强制覆写 {@code status="0"}。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，所有过滤字段均可选。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>无匹配数据时返回空集合 {@code []}；本层不强制改写 {@code status}，公开接口可见性由上游控制。</li>
     *   <li>数据库访问异常以 {@code DataAccessException} 向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code CmsPortalController#listFaq}（{@code GET /cms/faq/list}，管理后台问答库查询）；</li>
     *       <li>{@code CmsPublicController#getFaqs}（{@code GET /api/public/v1/cms/faqs}，官网游客端锁定 {@code status="0"} 查询）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link CmsFaqMapper#selectFaqList(CmsFaq)}。</li>
     *   <li>下游交互：{@code GET /cms/faq/list} 或 {@code GET /api/public/v1/cms/faqs} → {@code CmsPortalServiceImpl.selectFaqList} → {@code CmsFaqMapper.selectFaqList} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：管理端经 {@code getDataTable(list)} 封装为 {@code TableDataInfo} 返回后台 FAQ 管理页；公开端封装为 {@code AjaxResult.data} 供官网招生答疑面板渲染。</li>
     * </ul></p>
     *
     * @param faq 查询条件对象（可选字段：{@code question}、{@code category}、{@code status}（{@code 0}=显示，{@code 1}=隐藏））
     * @return 符合条件的常见问答列表（按 {@code sort_order ASC, faq_id DESC} 排序；无数据时返回空列表）
     */
    @Override
    public List<CmsFaq> selectFaqList(CmsFaq faq)
    {
        return faqMapper.selectFaqList(faq);
    }

    /**
     * 根据主键 ID 查询单条常见问答详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsFaqMapper#selectFaqById(Long)} 按 {@code faq_id} 精确读取问答分类、问题、答复及展示配置并返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（无 {@code @Transactional}，只读查询）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#getFaq} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:faq:list')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code faqId} 为 {@code null} 或对应记录不存在时返回 {@code null}；数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#getFaq}（{@code GET /cms/faq/{faqId}}）。</li>
     *   <li>内部依赖：{@link CmsFaqMapper#selectFaqById(Long)}。</li>
     *   <li>下游交互：{@code GET /cms/faq/{faqId}} → {@code CmsPortalServiceImpl.selectFaqById} → {@code CmsFaqMapper.selectFaqById} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回的 {@link CmsFaq}（或 {@code null}）由 {@code CmsPortalController#getFaq} 封装为 {@code AjaxResult.data} 返回管理后台编辑弹窗回显。</li>
     * </ul></p>
     *
     * @param faqId 常见问答主键 ID（对应 {@code doupi_cms_faq.faq_id}）
     * @return 对应的 {@link CmsFaq} 实体；记录不存在时返回 {@code null}
     */
    @Override
    public CmsFaq selectFaqById(Long faqId)
    {
        return faqMapper.selectFaqById(faqId);
    }

    /**
     * 新增官网常见问答记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsFaqMapper#insertFaq(CmsFaq)} 将问答条目写入 {@code doupi_cms_faq} 表并回填自增主键 {@code faqId}。</li>
     *   <li>未显式传入的缺省字段由 SQL {@code COALESCE} 补齐默认值：{@code category='报名'}、{@code status='0'}、{@code sortOrder=0}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 INSERT 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#addFaq} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:faq:add')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，依赖数据库列约束。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>若必填字段（如 {@code question}/{@code answer}）为空或超过列定义长度，抛出 {@code DataAccessException} 交由全局异常处理。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#addFaq}（{@code POST /cms/faq}）。</li>
     *   <li>内部依赖：{@link CmsFaqMapper#insertFaq(CmsFaq)}。</li>
     *   <li>下游交互：{@code POST /cms/faq} → {@code CmsPortalServiceImpl.insertFaq} → {@code CmsFaqMapper.insertFaq} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回插入影响行数 {@code int}，由 {@code CmsPortalController#addFaq} 经 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param faq 待新增的常见问答实体（含分类、问题、答复、状态、排序；插入后 {@code faqId} 会被回填）
     * @return 数据库插入影响行数（正常成功时为 {@code 1}）
     */
    @Override
    public int insertFaq(CmsFaq faq)
    {
        return faqMapper.insertFaq(faq);
    }

    /**
     * 修改官网常见问答记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>调用 {@link CmsFaqMapper#updateFaq(CmsFaq)} 按主键 {@code faqId} 动态更新实体中非空的分类、问题、答复、状态与排序字段，并刷新 {@code update_time}。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 UPDATE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#editFaq} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:faq:edit')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，要求入参携带有效 {@code faqId}。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>当 {@code faqId} 为 {@code null} 或记录不存在时返回 {@code 0}；数据库异常向上抛出 {@code DataAccessException}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#editFaq}（{@code PUT /cms/faq}）。</li>
     *   <li>内部依赖：{@link CmsFaqMapper#updateFaq(CmsFaq)}。</li>
     *   <li>下游交互：{@code PUT /cms/faq} → {@code CmsPortalServiceImpl.updateFaq} → {@code CmsFaqMapper.updateFaq} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回更新影响行数 {@code int}，由 {@code CmsPortalController#editFaq} 经 {@code toAjax(rows)} 返回至管理后台编辑弹窗。</li>
     * </ul></p>
     *
     * @param faq 待修改的常见问答实体（必须包含有效 {@code faqId}，其余非空属性按需选择性更新）
     * @return 数据库更新影响行数（命中并更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    @Override
    public int updateFaq(CmsFaq faq)
    {
        return faqMapper.updateFaq(faq);
    }

    /**
     * 按主键 ID 数组批量物理删除官网常见问答记录
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>检查 {@code ids} 是否为 {@code null} 或空数组，为空时直接返回 {@code 0}。</li>
     *   <li>调用 {@link CmsFaqMapper#deleteFaqByIds(Long[])} 执行批量物理删除并返回删除条数。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 DELETE 语句）。</li>
     *   <li>权限校验：本层无安全注解；由上游 {@code CmsPortalController#removeFaq} 通过 {@code @PreAuthorize("@ss.hasPermi('cms:faq:remove')")} 校验。</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，内置空数组保护。</li>
     * </ul></p>
     *
     * <p><b>边界情况与异常处理：</b>
     * <ul>
     *   <li>{@code ids == null || ids.length == 0} 时短路返回 {@code 0}，避免 MyBatis {@code <foreach>} 拼接出非法 SQL {@code IN ()}。</li>
     *   <li>无匹配主键时返回 {@code 0}；数据库异常以 {@code DataAccessException} 向上传播。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CmsPortalController#removeFaq}（{@code DELETE /cms/faq/{faqIds}}）。</li>
     *   <li>内部依赖：{@link CmsFaqMapper#deleteFaqByIds(Long[])}。</li>
     *   <li>下游交互：{@code DELETE /cms/faq/{faqIds}} → {@code CmsPortalServiceImpl.deleteFaqByIds} → {@code CmsFaqMapper.deleteFaqByIds} → 数据表 {@code doupi_cms_faq}。</li>
     *   <li>返回流向：返回实际删除行数 {@code int}，由 {@code CmsPortalController#removeFaq} 经 {@code toAjax(rows)} 响应管理后台。</li>
     * </ul></p>
     *
     * @param ids 待批量删除的常见问答主键 ID 数组（允许为空，为空时直接返回 {@code 0}）
     * @return 实际删除的记录条数（入参为空或无匹配记录时返回 {@code 0}）
     */
    @Override
    public int deleteFaqByIds(Long[] ids)
    {
        // 防御空数组传入 MyBatis <foreach> 拼接出非法 SQL "faq_id in ()"
        if (ids == null || ids.length == 0) return 0;
        return faqMapper.deleteFaqByIds(ids);
    }
}
