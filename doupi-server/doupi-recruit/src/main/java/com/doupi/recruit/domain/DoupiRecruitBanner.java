package com.doupi.recruit.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 招生轮播图实体对象（映射数据库表 {@code doupi_recruit_banner}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据模型层 / 持久化映射实体）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>承载招生门户及校园小程序首页展示用的轮播图配置信息，包括标题、图片地址、跳转链接、启用状态及展示顺序。</li>
 *     <li>作为后台配置管理接口、业务服务层及 MyBatis XML 映射层之间的统一数据载体，并支持通过 {@link Excel} 注解进行数据导出。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link BaseEntity}：平台通用实体基类，提供 {@code createTime}、{@code updateTime}、{@code createBy}、{@code updateBy} 等公共审计字段及扩展参数容器 {@code params}。</li>
 *     <li>{@link Excel}：平台自研 POI 表格导入导出注解，用于标记支持 Excel 列映射的业务属性。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于管理后台对招生宣传轮播图的查询、新增、编辑、排序调整与启停管理场景。</li>
 *     <li>{@code doupi_recruit_banner} 表查询默认按 {@code sort_order ASC} 升序返回，前端据此依次渲染首屏展示内容。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code DoupiRecruitConfigController}（{@code GET /recruit/config/banner/list}、{@code POST /recruit/config/banner}、{@code PUT /recruit/config/banner}、{@code DELETE /recruit/config/banner/{bannerId}}）接收或返回本实体。</li>
 *             <li>{@code IDoupiRecruitConfigService} 及其实现类 {@code DoupiRecruitConfigServiceImpl} 负责轮播图列表查询、增删改查编排及时间字段填充。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与映射：
 *         <ul>
 *             <li>{@code DoupiRecruitBannerMapper} 接口及 {@code DoupiRecruitBannerMapper.xml}（resultMap {@code DoupiRecruitBannerResult}）。</li>
 *             <li>底层数据库表：{@code doupi_recruit_banner}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class DoupiRecruitBanner extends BaseEntity
{
    /** Java 序列化版本UID，保证实体在缓存或跨节点传输反序列化时的版本兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 轮播图主键ID
     * <p>
     * 对应数据库字段：{@code doupi_recruit_banner.banner_id}（自增主键，新增入库时由 MyBatis {@code useGeneratedKeys="true"} 回填）
     */
    private Long bannerId;

    /**
     * 轮播图标题
     * <p>
     * 对应数据库字段：{@code doupi_recruit_banner.title}；支持通过 {@link Excel} 导出列“标题”，列表查询时支持模糊匹配。
     */
    @Excel(name = "标题")
    private String title;

    /**
     * 轮播图片访问 URL
     * <p>
     * 对应数据库字段：{@code doupi_recruit_banner.image_url}；用于前端展示轮播图素材资源地址。
     */
    private String imageUrl;

    /**
     * 点击轮播图后的跳转链接
     * <p>
     * 对应数据库字段：{@code doupi_recruit_banner.link_url}；可配置小程序内页路径或外部详情页 URL，允许为空表示仅展示不跳转。
     */
    private String linkUrl;

    /**
     * 轮播图启用状态
     * <p>
     * 对应数据库字段：{@code doupi_recruit_banner.status}；支持通过 {@link Excel} 导出列“状态”，列表查询时支持精确过滤。
     * <br>常用枚举/字典值说明：
     * <ul>
     *     <li>{@code active}：启用（前端可正常展示）</li>
     *     <li>{@code inactive}：禁用（后台保留记录但前端不展示）</li>
     * </ul>
     */
    @Excel(name = "状态")
    private String status;

    /**
     * 展示排序号
     * <p>
     * 对应数据库字段：{@code doupi_recruit_banner.sort_order}；数值越小越靠前，{@code selectDoupiRecruitBannerList} 按该字段升序排列。
     */
    private Integer sortOrder;

    /**
     * 获取轮播图主键ID
     * <p>
     * 业务与字段说明：读取当前实体持有的 {@code bannerId} 属性值；无事务、权限或参数校验注解，不抛出异常；当对象新建且尚未持久化回填时可能返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBannerMapper.xml}（{@code updateDoupiRecruitBanner} 条件判断与 WHERE 参数绑定）及上层控制/服务层。</li>
     *     <li>内部依赖：无（直接返回成员变量 {@code bannerId}）。</li>
     *     <li>下游交互：无直接外部交互，供 MyBatis 构建基于 {@code banner_id} 的更新条件。</li>
     *     <li>返回流向：返回 {@link Long} 类型主键给调用方用于记录定位或前端展示。</li>
     * </ul>
     *
     * @return 轮播图主键ID，未持久化或未赋值时可能为 {@code null}
     */
    public Long getBannerId() { return bannerId; }

    /**
     * 设置轮播图主键ID
     * <p>
     * 业务与字段说明：为当前实体赋值 {@code bannerId}；无事务、权限或参数校验注解，允许传入 {@code null}，不执行空值拦截且不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：MyBatis {@code DoupiRecruitBannerResult} 结果映射及新增自增主键回填、Spring MVC JSON 反序列化（{@code DoupiRecruitConfigController#editBanner}）。</li>
     *     <li>内部依赖：无（直接写入成员变量 {@code bannerId}）。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值（{@code void}），更新实体状态供后续持久化更新使用。</li>
     * </ul>
     *
     * @param bannerId 轮播图主键ID，可为正整数或 {@code null}
     */
    public void setBannerId(Long bannerId) { this.bannerId = bannerId; }

    /**
     * 获取轮播图标题
     * <p>
     * 业务与字段说明：读取 {@code title} 属性值；无事务、权限或参数校验注解，不抛出异常；未赋值时可能返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBannerMapper.xml}（查询条件模糊匹配、新增与更新动态 SQL）、Jackson JSON 序列化及 Excel 导出工具。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：映射至表 {@code doupi_recruit_banner.title} 字段的读写。</li>
     *     <li>返回流向：返回轮播图标题字符串给视图层或持久化层。</li>
     * </ul>
     *
     * @return 轮播图标题，未设置时可能为 {@code null}
     */
    public String getTitle() { return title; }

    /**
     * 设置轮播图标题
     * <p>
     * 业务与字段说明：写入 {@code title} 属性值；无事务、权限或参数校验注解，不抛出异常；传入 {@code null} 或空串时，MyBatis 动态 SQL 将跳过该字段拼接。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求参数绑定（{@code DoupiRecruitConfigController}）及 MyBatis {@code DoupiRecruitBannerResult} 映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游交互。</li>
     *     <li>返回流向：无返回值，供后续查询条件构建或数据库写入使用。</li>
     * </ul>
     *
     * @param title 轮播图标题，允许传入 {@code null} 或非空字符串
     */
    public void setTitle(String title) { this.title = title; }

    /**
     * 获取轮播图片访问 URL
     * <p>
     * 业务与字段说明：读取 {@code imageUrl} 属性值；无事务、权限或参数校验注解，不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBannerMapper.xml}（新增/更新非空拼接）、Jackson JSON 序列化向前端输出展示数据。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_banner.image_url} 字段。</li>
     *     <li>返回流向：返回图片 URL 字符串给接口响应或 SQL 参数绑定。</li>
     * </ul>
     *
     * @return 轮播图片 URL，未设置时可能为 {@code null}
     */
    public String getImageUrl() { return imageUrl; }

    /**
     * 设置轮播图片访问 URL
     * <p>
     * 业务与字段说明：写入 {@code imageUrl} 属性值；无事务、权限或参数校验注解，不抛出异常；传入 {@code null} 或空串时不参与插入/更新动态字段。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化及 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供服务层与持久层读取。</li>
     * </ul>
     *
     * @param imageUrl 轮播图片 URL 字符串
     */
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    /**
     * 获取轮播图跳转链接
     * <p>
     * 业务与字段说明：读取 {@code linkUrl} 属性值；无事务、权限或参数校验注解，不抛出异常；未配置跳转链接时可能返回 {@code null} 或空字符串。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBannerMapper.xml}（新增/更新非 {@code null} 判定）与 Jackson 序列化响应。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_banner.link_url} 字段。</li>
     *     <li>返回流向：返回跳转地址字符串给前端组件或数据库写操作。</li>
     * </ul>
     *
     * @return 跳转链接，未配置时可能为 {@code null}
     */
    public String getLinkUrl() { return linkUrl; }

    /**
     * 设置轮播图跳转链接
     * <p>
     * 业务与字段说明：写入 {@code linkUrl} 属性值；无事务、权限或参数校验注解，不抛出异常；传入空串允许将原跳转链接置空（因 XML 仅判 {@code linkUrl != null}）。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求体反序列化及 MyBatis {@code DoupiRecruitBannerResult} 映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部属性状态。</li>
     * </ul>
     *
     * @param linkUrl 点击轮播图后的跳转目标链接，允许为 {@code null} 或空字符串
     */
    public void setLinkUrl(String linkUrl) { this.linkUrl = linkUrl; }

    /**
     * 获取轮播图启用状态
     * <p>
     * 业务与字段说明：读取 {@code status} 属性值（典型值 {@code active} / {@code inactive}）；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBannerMapper.xml}（列表精确筛选及增改字段绑定）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_banner.status} 字段。</li>
     *     <li>返回流向：返回状态标识字符串给调用方或控制层响应。</li>
     * </ul>
     *
     * @return 状态字符串（{@code active} 启用 / {@code inactive} 禁用），未设置时可能为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置轮播图启用状态
     * <p>
     * 业务与字段说明：写入 {@code status} 属性值；无事务、权限或参数校验注解，不抛出异常；本实体层不做字典合法性校验，直接保存传入值。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 参数绑定（列表查询参数及增改请求体）与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，供服务层和 Mapper 执行 SQL 过滤或落库。</li>
     * </ul>
     *
     * @param status 启用状态字符串（如 {@code active}、{@code inactive}）
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取展示排序号
     * <p>
     * 业务与字段说明：读取 {@code sortOrder} 属性值；无事务、权限或参数校验注解，不抛出异常；未设置时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitBannerMapper.xml}（新增/更新动态字段拼接）与前端列表序列化输出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_banner.sort_order} 字段。</li>
     *     <li>返回流向：返回排序整型值给视图层或持久化层。</li>
     * </ul>
     *
     * @return 展示排序号，未赋值时可能为 {@code null}
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置展示排序号
     * <p>
     * 业务与字段说明：写入 {@code sortOrder} 属性值；无事务、权限或参数校验注解，不抛出异常；允许传入 {@code null}，此时增改 SQL 不主动覆盖该列。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化（{@code DoupiRecruitConfigController}）及 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部排序属性值。</li>
     * </ul>
     *
     * @param sortOrder 展示排序号（升序排列，数值越小越靠前）
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
