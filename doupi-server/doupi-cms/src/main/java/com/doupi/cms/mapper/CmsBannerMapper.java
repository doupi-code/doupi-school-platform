package com.doupi.cms.mapper;

import java.util.List;
import com.doupi.cms.domain.CmsBanner;

/**
 * 官网轮播横幅 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-cms}（官网门户内容管理模块）
 * <p><b>所属分层：</b>Mapper（MyBatis 数据访问层）
 * <p><b>核心职责：</b>负责官网首页及各终端展示的轮播横幅表（{@code doupi_cms_banner}）的持久化增删改查操作，
 * 实现实体对象 {@link CmsBanner} 与数据库记录之间的映射。
 * <p><b>核心依赖：</b>
 * <ul>
 *     <li>数据实体：{@link CmsBanner}（承载海报标题、图片 URL、跳转链接、展示端 {@code platform}、启停状态与排序字段）</li>
 *     <li>SQL 映射文件：{@code src/main/resources/mapper/cms/CmsBannerMapper.xml}（提供动态筛选、默认值插入与批量删除 SQL）</li>
 *     <li>基础框架：MyBatis Mapper 代理扫描机制</li>
 * </ul>
 * <p><b>业务定位与适用场景：</b>同时服务于两大业务入口：
 * <ol>
 *     <li>管理后台轮播图运营配置（列表检索、详情编辑、新增上架、启停切换及批量删除）；</li>
 *     <li>官网及移动端免登录公共门户展示（按终端类型 {@code pc}/{@code mobile} 自动合并 {@code all} 全端轮播并仅展示启用状态记录）。</li>
 * </ol>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.cms.service.impl.CmsPortalServiceImpl}（直接注入并调用本接口除 {@code deleteBannerById} 外的全部方法）</li>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}（管理后台 {@code /cms/banner/**} 全量 CRUD 接口）</li>
 *             <li>{@code com.doupi.cms.controller.CmsPublicController}（公共门户 {@code GET /api/public/v1/cms/banners} 仅调用 {@link #selectBannerList(CmsBanner)}）</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖：
 *         <ul>
 *             <li>MyBatis XML 映射：{@code mapper/cms/CmsBannerMapper.xml}（namespace 为 {@code com.doupi.cms.mapper.CmsBannerMapper}）</li>
 *             <li>数据库表：{@code doupi_cms_banner}（MySQL 轮播横幅主表）</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface CmsBannerMapper 
{
    /**
     * 按主键 ID 精确查询单条轮播横幅详情
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>复用 XML 中公共列片段 {@code selectBannerVo}，查询 {@code doupi_cms_banner} 表全部业务字段。</li>
     *     <li>通过 {@code where banner_id = #{bannerId}} 精确检索单条轮播记录并映射为 {@link CmsBanner}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及校验注解；上游 {@code CmsPortalController.getBanner}
     * 使用 {@code @PreAuthorize("@ss.hasPermi('cms:banner:list')")} 执行后台权限校验。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>当 {@code bannerId} 为 {@code null} 或记录不存在时返回 {@code null}。</li>
     *     <li>底层数据库异常由 MyBatis/Spring 封装为 {@code DataAccessException} 向上抛出。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code GET /cms/banner/{bannerId}}（{@code CmsPortalController#getBanner}）
     *         → {@code CmsPortalServiceImpl#selectBannerById(Long)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsBannerMapper.xml#selectBannerById}、{@code selectBannerVo} 与 {@code CmsBannerResult}</li>
     *     <li>下游交互：执行 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_banner}</li>
     *     <li>返回流向：返回 {@link CmsBanner} 至 {@code CmsPortalServiceImpl}，最终封装为 {@code AjaxResult} 供后台编辑弹窗回显</li>
     * </ul>
     *
     * @param bannerId 轮播横幅主键 ID，对应表列 {@code banner_id}
     * @return 匹配的 {@link CmsBanner} 实体对象；不存在时返回 {@code null}
     */
    // 单条详情查询：供管理后台轮播横幅编辑界面加载原始配置
    public CmsBanner selectBannerById(Long bannerId);

    /**
     * 按标题、展示端与启停状态动态查询轮播横幅列表
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>复用 {@code selectBannerVo} 动态构建查询条件：
     *         {@code title} 采用 {@code LIKE concat('%', #{title}, '%')} 模糊匹配；
     *         {@code status} 采用等值匹配（{@code 0}-启用、{@code 1}-停用）。</li>
     *     <li>针对 {@code platform} 做了端适配兼容：当传入具体终端（如 {@code pc} 或 {@code mobile}）时，
     *         SQL 执行 {@code (platform = #{platform} or platform = 'all')}，自动包含全端通用轮播海报。</li>
     *     <li>结果集固定按 {@code sort_order asc, banner_id desc} 排序（排序值越小越靠前，同序按最新创建优先）。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游存在两类不同鉴权入口：
     * 后台 {@code CmsPortalController.listBanner} 校验 {@code cms:banner:list} 权限；
     * 公开门户 {@code CmsPublicController.getBanners} 免登录访问，并在调用前强制写入 {@code banner.setStatus("0")} 防止泄露停用海报。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>入参 {@code banner} 应为非空实体对象（所有筛选属性允许为 {@code null} 或空串，表示不限制对应条件）；传入 {@code null} 会导致 OGNL 属性解析异常。</li>
     *     <li>无匹配数据时返回空集合（非 {@code null}）；数据库访问异常时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：
     *         <br>1) 后台管理：{@code GET /cms/banner/list}（{@code CmsPortalController#listBanner}）→ {@code CmsPortalServiceImpl#selectBannerList(CmsBanner)} → 本方法
     *         <br>2) 官网公开：{@code GET /api/public/v1/cms/banners}（{@code CmsPublicController#getBanners}）→ {@code CmsPortalServiceImpl#selectBannerList(CmsBanner)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsBannerMapper.xml#selectBannerList}、{@code selectBannerVo} 与 {@code CmsBannerResult}</li>
     *     <li>下游交互：执行动态 {@code SELECT} 查询 MySQL 表 {@code doupi_cms_banner}</li>
     *     <li>返回流向：后台链路经 {@code getDataTable} 转为 {@code TableDataInfo}；公开门户链路直接经 {@code AjaxResult} 返回给官网/移动端轮播组件渲染</li>
     * </ul>
     *
     * @param banner 查询条件实体，支持按 {@code title}（模糊）、{@code platform}（含 {@code all} 兜底）、{@code status}（精确）筛选
     * @return 按 {@code sort_order ASC, banner_id DESC} 排序的轮播横幅列表；无数据时返回空列表
     */
    // 多端共用的条件检索：后台按需筛查全状态，公开接口强制限定 status=0 并借助 platform 兜底合并 all 端海报
    public List<CmsBanner> selectBannerList(CmsBanner banner);

    /**
     * 新增一条轮播横幅记录并回填自增主键
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>向 {@code doupi_cms_banner} 表写入标题、图片 URL、跳转链接及展示配置，并将 {@code create_time} 置为 {@code sysdate()}。</li>
     *     <li>对可选字段执行数据库侧 {@code coalesce} 默认值兜底：
     *         {@code platform} 默认 {@code 'all'}（全端展示）；
     *         {@code status} 默认 {@code '0'}（启用）；
     *         {@code sortOrder} 默认 {@code 0}。</li>
     *     <li>XML 声明 {@code useGeneratedKeys="true" keyProperty="bannerId"}，插入后将自增主键回填到 {@code banner.bannerId}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及校验注解；上游 {@code CmsPortalController.addBanner}
     * 标注了 {@code @PreAuthorize("@ss.hasPermi('cms:banner:add')")} 与 {@code @Log} 审计日志注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>{@code banner} 不可为 {@code null}，且需满足数据库表字段的非空与长度约束，否则抛出 {@code DataIntegrityViolationException} 等 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code POST /cms/banner}（{@code CmsPortalController#addBanner}）
     *         → {@code CmsPortalServiceImpl#insertBanner(CmsBanner)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsBannerMapper.xml#insertBanner}（启用自增主键回填）</li>
     *     <li>下游交互：执行 {@code INSERT} 写入 MySQL 表 {@code doupi_cms_banner}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl}，最终由 {@code CmsPortalController#toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param banner 待新增的轮播横幅实体，执行成功后自增主键将回填至 {@code bannerId}
     * @return 数据库受影响行数（成功插入返回 {@code 1}）
     */
    // 插入并自动兜底默认端型/状态/排序：避免调用方缺省配置时写入空值破坏官网前端渲染逻辑
    public int insertBanner(CmsBanner banner);

    /**
     * 按主键动态更新轮播横幅记录
     *
     * <p><b>核心逻辑：</b>
     * <ol>
     *     <li>通过 XML 中 {@code <set>} 动态拼接待更新列：
     *         {@code title}、{@code imageUrl} 仅在非 {@code null} 且非空串时更新（防止误清空关键展示字段）；
     *         {@code linkUrl}、{@code platform}、{@code status}、{@code sortOrder} 在非 {@code null} 时更新（允许传入空串清除跳转链接）。</li>
     *     <li>强制刷新 {@code update_time = sysdate()}，并按 {@code where banner_id = #{bannerId}} 更新目标行。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无注解；上游 {@code CmsPortalController.editBanner}
     * 标注了 {@code @PreAuthorize("@ss.hasPermi('cms:banner:edit')")} 与 {@code @Log} 注解。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>若 {@code banner.bannerId} 为 {@code null} 或记录不存在，返回 {@code 0}；并发更新遵循最后提交覆盖原则。</li>
     *     <li>违反字段长度等约束时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code PUT /cms/banner}（{@code CmsPortalController#editBanner}）
     *         → {@code CmsPortalServiceImpl#updateBanner(CmsBanner)} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsBannerMapper.xml#updateBanner}</li>
     *     <li>下游交互：执行动态 {@code UPDATE} 更新 MySQL 表 {@code doupi_cms_banner}</li>
     *     <li>返回流向：受影响行数返回至 {@code CmsPortalServiceImpl}，最终经 {@code toAjax} 响应给后台前端</li>
     * </ul>
     *
     * @param banner 待更新的轮播横幅实体，必须携带有效 {@code bannerId}，其余非空字段按需更新
     * @return 数据库受影响行数（命中更新返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    // 局部动态更新：支持单独切换启停状态、调整排序或替换海报图片，不影响未传字段
    public int updateBanner(CmsBanner banner);

    /**
     * 按主键 ID 物理删除单条轮播横幅记录
     *
     * <p><b>核心逻辑：</b>执行 {@code delete from doupi_cms_banner where banner_id = #{bannerId}}，物理删除单条横幅配置。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及权限注解；若未来启用需在上游补齐权限与审计控制。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li>{@code bannerId} 为 {@code null} 或不存在时返回 {@code 0}；数据库异常时向上抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：当前项目代码中暂无直接调用方（管理后台统一通过 {@link #deleteBannerByIds(Long[])} 执行删除，本方法预留作单条删除扩展）</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsBannerMapper.xml#deleteBannerById}</li>
     *     <li>下游交互：执行 {@code DELETE} 物理删除 MySQL 表 {@code doupi_cms_banner} 指定行</li>
     *     <li>返回流向：返回受影响行数（{@code 0} 或 {@code 1}）给未来调用方</li>
     * </ul>
     *
     * @param bannerId 待删除的轮播横幅主键 ID，对应表列 {@code banner_id}
     * @return 数据库受影响行数（删除成功返回 {@code 1}，未命中返回 {@code 0}）
     */
    // 预留单条物理删除入口：保持 CMS 模块所有业务 Mapper 统一的 CRUD 方法签名风格
    public int deleteBannerById(Long bannerId);

    /**
     * 按主键 ID 数组批量物理删除轮播横幅记录
     *
     * <p><b>核心逻辑：</b>使用 XML {@code <foreach collection="array">} 展开主键列表，
     * 执行 {@code delete from doupi_cms_banner where banner_id in (...)} 批量物理删除记录。
     *
     * <p><b>事务 / 权限 / 校验说明：</b>本方法无事务及权限注解；上游 {@code CmsPortalController.removeBanner}
     * 标注了 {@code @PreAuthorize("@ss.hasPermi('cms:banner:remove')")} 与 {@code @Log} 注解，
     * {@code CmsPortalServiceImpl.deleteBannerByIds} 负责前置空数组拦截。
     *
     * <p><b>边界与异常说明：</b>
     * <ul>
     *     <li><b>重要防御要求：</b>XML 未对空数组做条件包裹，直接传入 {@code null} 或空数组会导致 SQL 语法错误（{@code in ()}）并抛出 {@code BadSqlGrammarException}；
     *         上游 {@code CmsPortalServiceImpl#deleteBannerByIds} 会在空数组时短路返回 {@code 0}。</li>
     *     <li>部分 ID 不存在时仅删除实际匹配的行并返回真实删除计数；数据库异常时抛出 {@code DataAccessException}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *     <li>上游调用方：{@code DELETE /cms/banner/{bannerIds}}（{@code CmsPortalController#removeBanner}）
     *         → {@code CmsPortalServiceImpl#deleteBannerByIds(Long[])} → 本方法</li>
     *     <li>内部依赖：MyBatis 代理绑定 {@code CmsBannerMapper.xml#deleteBannerByIds}</li>
     *     <li>下游交互：执行批量 {@code DELETE} 物理删除 MySQL 表 {@code doupi_cms_banner} 匹配行</li>
     *     <li>返回流向：实际删除行数返回至 {@code CmsPortalServiceImpl}，最终经 {@code toAjax} 转为 {@code AjaxResult}</li>
     * </ul>
     *
     * @param bannerIds 待删除的轮播横幅主键 ID 数组，必须非空且长度大于 0
     * @return 数据库实际删除的记录总数
     */
    // 批量删除签名采用 Long[] 数组，与 Controller 路径参数绑定及 MyBatis array 集合名直接匹配
    public int deleteBannerByIds(Long[] bannerIds);
}
