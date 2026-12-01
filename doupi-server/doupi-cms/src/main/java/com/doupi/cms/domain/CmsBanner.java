package com.doupi.cms.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网轮播横幅实体类，对应数据库表 {@code doupi_cms_banner}。
 *
 * <p><b>所属分层</b>：Entity/Domain/DTO/VO（持久化领域实体类）</p>
 * <p><b>所属模块</b>：{@code doupi-cms} 官网内容管理独立模块</p>
 * <p><b>核心职责与功能定位</b>：
 * 描述校园官网及多端门户的巨幕轮播海报配置模型，涵盖海报标题、图片地址、点击跳转链接、
 * 目标展示终端（全端/PC/移动端）、启停状态及排序值等核心字段；同时充当管理后台 CRUD 数据载体、
 * 公开门户轮播查询过滤参数及 Excel 导出映射模型。
 * </p>
 * <p><b>核心依赖组件</b>：
 * <ul>
 *     <li>{@link BaseEntity}：提供 {@code Serializable} 序列化支持及 {@code createTime}/{@code updateTime} 等公共基类字段；</li>
 *     <li>{@link Excel}：标注管理端导出表格列名与状态字典转换规则；</li>
 *     <li>MyBatis {@code CmsBannerMapper.xml}：通过 {@code CmsBannerResult} 实现表字段与 Java 属性映射；</li>
 *     <li>Spring MVC / Jackson：用于请求参数绑定、JSON 反序列化与接口响应输出。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与适用场景</b>：
 * 适用于管理后台“官网CMS → 轮播横幅”海报维护（新增、编辑、排序、上下架、删除），
 * 以及官网/移动端游客访问公开轮播接口时按终端与启用状态筛选展示海报。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方</b>：
 *         <ul>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}：管理后台接口
 *                 {@code GET /cms/banner/list}、{@code GET /cms/banner/{bannerId}}、{@code POST /cms/banner}、
 *                 {@code PUT /cms/banner}、{@code DELETE /cms/banner/{bannerIds}}；</li>
 *             <li>{@code com.doupi.cms.controller.CmsPublicController}：公共门户免登录接口
 *                 {@code GET /api/public/v1/cms/banners}（强制写入 {@code status="0"} 后查询启用横幅）；</li>
 *             <li>{@code com.doupi.cms.service.ICmsPortalService} 及实现类 {@code com.doupi.cms.service.impl.CmsPortalServiceImpl}；</li>
 *             <li>{@code com.doupi.cms.mapper.CmsBannerMapper}。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与持久化映射</b>：
 *         <ul>
 *             <li>{@code doupi-cms/src/main/resources/mapper/cms/CmsBannerMapper.xml}（{@code resultMap="CmsBannerResult"}）；</li>
 *             <li>MySQL 数据表 {@code doupi_cms_banner}（主键 {@code banner_id}）。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class CmsBanner extends BaseEntity
{
    // 显式声明序列化版本号，保障序列化对象在不同构建版本之间的兼容性
    private static final long serialVersionUID = 1L;

    /**
     * 轮播横幅主键 ID。
     * <p>对应数据库列：{@code doupi_cms_banner.banner_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。</p>
     * <p>说明：新增记录时由数据库自增生成，并经 MyBatis {@code useGeneratedKeys="true" keyProperty="bannerId"} 回填。</p>
     */
    private Long bannerId;

    /**
     * 海报标题。
     * <p>对应数据库列：{@code doupi_cms_banner.title}（{@code VARCHAR(128) NOT NULL}）。</p>
     * <p>Excel 导出：列名为「海报标题」。列表查询支持模糊匹配（{@code title like concat('%', #{title}, '%')}）；
     * 更新时仅在非 {@code null} 且非空字符串时覆盖数据库原值。</p>
     */
    @Excel(name = "海报标题")
    private String title;

    /**
     * 海报图片 URL。
     * <p>对应数据库列：{@code doupi_cms_banner.image_url}（{@code VARCHAR(512) NOT NULL}）。</p>
     * <p>说明：存储轮播海报高清图片的站内路径或完整 URL；更新时仅在非 {@code null} 且非空字符串时写入。</p>
     */
    private String imageUrl;

    /**
     * 海报点击跳转链接。
     * <p>对应数据库列：{@code doupi_cms_banner.link_url}（{@code VARCHAR(512) DEFAULT ''}）。</p>
     * <p>说明：用户点击轮播图后跳转的目标地址（如站内招生咨询路由 {@code /admissions/consultation}），为空表示仅展示不跳转。</p>
     */
    private String linkUrl;

    /**
     * 目标展示终端类型。
     * <p>对应数据库列：{@code doupi_cms_banner.platform}（{@code VARCHAR(32) DEFAULT 'all'}）。</p>
     * <p>字典/枚举取值：
     * <ul>
     *     <li>{@code all}：全端通用（PC 与移动端均展示，新增为空时 SQL 默认兜底为 {@code 'all'}）；</li>
     *     <li>{@code pc}：仅电脑端展示；</li>
     *     <li>{@code mobile}：仅手机端展示。</li>
     * </ul>
     * </p>
     * <p>查询规则：{@code selectBannerList} 指定 {@code platform} 时按 {@code (platform = #{platform} or platform = 'all')} 匹配，确保全端横幅同步生效。</p>
     */
    private String platform;

    /**
     * 轮播横幅启停状态。
     * <p>对应数据库列：{@code doupi_cms_banner.status}（{@code CHAR(1) DEFAULT '0'}）。</p>
     * <p>字典/枚举取值：
     * <ul>
     *     <li>{@code "0"}：启用（对外公开展示，新增为空时 SQL 默认兜底为 {@code '0'}）；</li>
     *     <li>{@code "1"}：停用（仅后台管理可见）。</li>
     * </ul>
     * </p>
     * <p>Excel 导出：列名为「状态」，按 {@code 0=启用,1=停用} 转换。</p>
     */
    @Excel(name = "状态", readConverterExp = "0=启用,1=停用")
    private String status;

    /**
     * 展示排序号。
     * <p>对应数据库列：{@code doupi_cms_banner.sort_order}（{@code INT DEFAULT 0}）。</p>
     * <p>排序规则：{@code selectBannerList} 按 {@code sort_order asc, banner_id desc} 排列，数值越小排序越靠前；
     * 新增为空时 SQL 自动兜底为 {@code 0}。</p>
     */
    private Integer sortOrder;

    /**
     * 获取轮播横幅主键 ID。
     *
     * <p><b>业务逻辑</b>：直接返回当前轮播横幅实体的主键 {@code bannerId}。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解（纯实体访问器）。</p>
     * <p><b>入参</b>：无。</p>
     * <p><b>异常与边界</b>：不抛出异常；新建未持久化时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code updateBanner} 参数绑定（定位更新目标行）与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.banner_id} 主键条件；</li>
     *     <li><b>返回流向</b>：流向管理后台/公开门户接口 JSON 响应或数据库更新语句。</li>
     * </ul>
     *
     * @return 轮播横幅主键 ID，未入库或未赋值时为 {@code null}
     */
    public Long getBannerId() { return bannerId; }

    /**
     * 设置轮播横幅主键 ID。
     *
     * <p><b>业务逻辑</b>：将主键值写入当前实体的 {@code bannerId} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；允许为 {@code null}（新增时由数据库自增回填）。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求体反序列化（{@code PUT /cms/banner}）、MyBatis 结果集封装及 {@code insertBanner} 自增主键回填；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.banner_id}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param bannerId 轮播横幅主键 ID，正整数，新增场景可为 {@code null}
     */
    public void setBannerId(Long bannerId) { this.bannerId = bannerId; }

    /**
     * 获取海报标题。
     *
     * <p><b>业务逻辑</b>：返回轮播海报的标题文案。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 动态 SQL（模糊查询、新增、更新）、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.title}；</li>
     *     <li><b>返回流向</b>：流向管理后台表格、公开门户轮播展示或 Excel 导出列。</li>
     * </ul>
     *
     * @return 海报标题字符串，未设置时为 {@code null}
     */
    public String getTitle() { return title; }

    /**
     * 设置海报标题。
     *
     * <p><b>业务逻辑</b>：写入轮播海报标题。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；查询时为 {@code null}/空串忽略该条件，更新时为 {@code null}/空串不覆盖原标题。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 参数绑定（{@code CmsPortalController}、{@code CmsPublicController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.title}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param title 海报标题，数据库非空且最大长度 128 字符，查询或局部更新时可为 {@code null}
     */
    public void setTitle(String title) { this.title = title; }

    /**
     * 获取海报图片 URL。
     *
     * <p><b>业务逻辑</b>：返回轮播图图片的访问路径。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertBanner}/{@code updateBanner} 参数绑定与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.image_url}；</li>
     *     <li><b>返回流向</b>：输出至官网首页/移动端轮播图组件及管理后台预览列表。</li>
     * </ul>
     *
     * @return 海报图片 URL，未设置时为 {@code null}
     */
    public String getImageUrl() { return imageUrl; }

    /**
     * 设置海报图片 URL。
     *
     * <p><b>业务逻辑</b>：保存海报图片地址至 {@code imageUrl} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入 {@code null} 或空串会跳过该列更新，避免误清空图片。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC JSON 反序列化（{@code POST/PUT /cms/banner}）及 MyBatis 查询结果封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.image_url}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param imageUrl 海报图片 URL，数据库非空且最大长度 512 字符
     */
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    /**
     * 获取点击跳转链接。
     *
     * <p><b>业务逻辑</b>：返回点击轮播海报后的目标跳转地址。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；无跳转行为时返回 {@code null} 或空字符串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 写入参数绑定与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.link_url}；</li>
     *     <li><b>返回流向</b>：输出至门户前端轮播组件供路由跳转，或管理后台表单回显。</li>
     * </ul>
     *
     * @return 点击跳转链接，未配置时为 {@code null} 或空串
     */
    public String getLinkUrl() { return linkUrl; }

    /**
     * 设置点击跳转链接。
     *
     * <p><b>业务逻辑</b>：将点击跳转地址写入 {@code linkUrl} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入空字符串可清空原跳转链接，传入 {@code null} 则保持原值不变。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/banner}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.link_url}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param linkUrl 跳转链接字符串，数据库最大长度 512 字符，可为 {@code null}
     */
    public void setLinkUrl(String linkUrl) { this.linkUrl = linkUrl; }

    /**
     * 获取目标展示终端类型。
     *
     * <p><b>业务逻辑</b>：返回轮播图生效的终端范围标识。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为 {@code null} 时 SQL 自动兜底为 {@code "all"}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code selectBannerList}（按本端或 {@code 'all'} 匹配）、{@code insertBanner}/{@code updateBanner} 及 Jackson 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.platform}；</li>
     *     <li><b>返回流向</b>：用于公开门户端过滤查询条件及管理端展示。</li>
     * </ul>
     *
     * @return 展示端标识（{@code all}/{@code pc}/{@code mobile}），未设置时为 {@code null}
     */
    public String getPlatform() { return platform; }

    /**
     * 设置目标展示终端类型。
     *
     * <p><b>业务逻辑</b>：写入轮播横幅投放的终端类型。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；列表查询传入 {@code null} 或空串时不过滤终端。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求参数/JSON 绑定（{@code CmsPortalController}、{@code CmsPublicController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.platform}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param platform 展示端标识，约定取值 {@code all}（全端）、{@code pc}（电脑端）或 {@code mobile}（手机端），可为 {@code null}
     */
    public void setPlatform(String platform) { this.platform = platform; }

    /**
     * 获取轮播横幅启停状态。
     *
     * <p><b>业务逻辑</b>：返回当前横幅是否处于启用展示状态。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为 {@code null} 时 SQL 兜底为 {@code "0"}（启用）。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 列表筛选/写入参数读取、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.status}；</li>
     *     <li><b>返回流向</b>：用于后台状态展示、导出转换或 SQL 精确过滤。</li>
     * </ul>
     *
     * @return 状态编码（{@code "0"}=启用，{@code "1"}=停用），未设置时为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置轮播横幅启停状态。
     *
     * <p><b>业务逻辑</b>：写入轮播横幅启停状态编码。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；公开接口 {@code CmsPublicController.getBanners} 在调用 Service 前强制调用本方法设为 {@code "0"}，防止客户端越权查询已停用横幅。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：{@code CmsPublicController.getBanners}（{@code GET /api/public/v1/cms/banners} 强制覆盖为 {@code "0"}）、
     *         Spring MVC 参数绑定（{@code CmsPortalController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.status}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param status 状态编码，约定取值 {@code "0"}（启用）或 {@code "1"}（停用），可为 {@code null}
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取轮播展示排序号。
     *
     * <p><b>业务逻辑</b>：返回用于升序排列轮播海报的整数序号。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增未赋值返回 {@code null} 时 SQL 自动兜底为 {@code 0}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertBanner}/{@code updateBanner} 参数绑定及 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_banner.sort_order}（查询按 {@code sort_order asc, banner_id desc} 排序）；</li>
     *     <li><b>返回流向</b>：返回给管理端编辑表单、门户响应或数据库持久化层。</li>
     * </ul>
     *
     * @return 排序整数值（越小越靠前），未设置时为 {@code null}
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置轮播展示排序号。
     *
     * <p><b>业务逻辑</b>：将排序序号赋值到 {@code sortOrder} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；传入 {@code null} 时新增默认为 {@code 0}，更新跳过该列。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/banner}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_banner.sort_order}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param sortOrder 排序整数值，数据库默认 {@code 0}，可为 {@code null}
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
