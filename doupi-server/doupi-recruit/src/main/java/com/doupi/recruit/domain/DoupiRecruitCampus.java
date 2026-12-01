package com.doupi.recruit.domain;

import java.math.BigDecimal;
import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 校区信息实体对象（映射数据库表 {@code doupi_recruit_campus}）
 * <p>
 * 所属分层：Entity/Domain/DTO/VO（数据模型层 / 持久化映射实体）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>承载学校各招生校区的基础档案、宣传介绍、地理位置坐标（经纬度）、联系方式、办学性质、开设学段、封面图、发布状态与展示排序信息。</li>
 *     <li>同时服务于管理后台校区资料维护（列表/详情/编辑）以及前端门户与小程序读取已发布校区的介绍与导航坐标。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>{@link BaseEntity}：平台通用实体基类，提供 {@code createTime}、{@code updateTime} 等公共审计属性。</li>
 *     <li>{@link Excel}：平台 POI 表格导出注解，标注校区名称、展示标题、地址、联系电话、性质、学段与发布状态等导出列。</li>
 *     <li>{@link BigDecimal}：高精度十进制数值类型，用于精确存储校区地理经纬度坐标，避免浮点精度丢失。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>适用于管理后台对主校区及分校区对外宣传信息的维护与发布控制，以及访校预约前家长查看校区位置、学段与联系电话。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code DoupiRecruitCampusController}（{@code GET /recruit/campus/list}、{@code GET /recruit/campus}、{@code GET /recruit/campus/{campusId}}、{@code PUT /recruit/campus}）。</li>
 *             <li>{@code IDoupiRecruitCampusService} 及其实现类 {@code DoupiRecruitCampusServiceImpl}（负责校区 CRUD 及 {@code createTime}/{@code updateTime} 赋值）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与映射：
 *         <ul>
 *             <li>{@code DoupiRecruitCampusMapper} 接口及 {@code DoupiRecruitCampusMapper.xml}（resultMap {@code DoupiRecruitCampusResult}）。</li>
 *             <li>底层数据库表：{@code doupi_recruit_campus}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class DoupiRecruitCampus extends BaseEntity
{
    /** Java 序列化版本UID，保障实体在跨节点通信或缓存序列化时的结构一致性 */
    private static final long serialVersionUID = 1L;

    /**
     * 校区主键ID（字符串标识）
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.campus_id}；采用业务字符串主键而非自增整型，默认主校区常用标识为 {@code "default"}（参见 {@code DoupiRecruitCampusController#getInfo}）。
     */
    private String campusId;

    /**
     * 校区名称
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.campus_name}；支持通过 {@link Excel} 导出列“校区名称”，列表查询时支持模糊匹配。
     */
    @Excel(name = "校区名称")
    private String campusName;

    /**
     * 对外展示标题
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.title}；支持通过 {@link Excel} 导出列“展示标题”，用于前端校区介绍页头部展示。
     */
    @Excel(name = "展示标题")
    private String title;

    /**
     * 校区简介概览
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.summary}；用于列表卡片或摘要区域展示简短描述。
     */
    private String summary;

    /**
     * 校区详细图文/富文本介绍
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.intro}；承载校区详情页的长篇图文简介。
     */
    private String intro;

    /**
     * 校区详细地址
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.address}；支持通过 {@link Excel} 导出列“地址”，用于展示与导航定位说明。
     */
    @Excel(name = "地址")
    private String address;

    /**
     * 校区地理位置纬度
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.latitude}；使用 {@link BigDecimal} 精确表示地理坐标，供地图标点与一键导航使用。
     */
    private BigDecimal latitude;

    /**
     * 校区地理位置经度
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.longitude}；使用 {@link BigDecimal} 精确表示地理坐标，供地图标点与一键导航使用。
     */
    private BigDecimal longitude;

    /**
     * 校区招生联系电话
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.contact_phone}；支持通过 {@link Excel} 导出列“联系电话”。
     */
    @Excel(name = "联系电话")
    private String contactPhone;

    /**
     * 办学性质
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.nature}；支持通过 {@link Excel} 导出列“性质”（如公办、民办、复读中心等）。
     */
    @Excel(name = "性质")
    private String nature;

    /**
     * 开设学段
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.section}；支持通过 {@link Excel} 导出列“学段”（如高中、初中、小学等）。
     */
    @Excel(name = "学段")
    private String section;

    /**
     * 校区封面图片 URL
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.cover_image}；用于前端校区卡片与详情页头图展示。
     */
    private String coverImage;

    /**
     * 是否对外发布标识
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.published}；支持通过 {@link Excel} 导出列“发布状态”，列表查询支持精确过滤。
     * <br>字典/枚举值说明：
     * <ul>
     *     <li>{@code 1}：是（已发布，对外可见）</li>
     *     <li>{@code 0}：否（未发布，仅后台维护可见）</li>
     * </ul>
     */
    @Excel(name = "发布状态")
    private Integer published;

    /**
     * 展示排序号
     * <p>
     * 对应数据库字段：{@code doupi_recruit_campus.sort_order}；{@code selectDoupiRecruitCampusList} 按该字段升序（{@code ASC}）返回。
     */
    private Integer sortOrder;

    /**
     * 获取校区主键ID
     * <p>
     * 业务与字段说明：读取 {@code campusId} 属性值；无事务、权限或参数校验注解，不抛出异常；未赋值时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（新增插入及 {@code updateDoupiRecruitCampus} WHERE 条件定位）与 Jackson 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.campus_id} 字段。</li>
     *     <li>返回流向：返回校区字符串 ID 给持久层或接口响应。</li>
     * </ul>
     *
     * @return 校区ID（如 {@code "default"}），未设置时可能为 {@code null}
     */
    public String getCampusId() { return campusId; }

    /**
     * 设置校区主键ID
     * <p>
     * 业务与字段说明：写入 {@code campusId} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化（{@code DoupiRecruitCampusController#edit}）与 MyBatis {@code DoupiRecruitCampusResult} 映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中作为更新或新增主键。</li>
     * </ul>
     *
     * @param campusId 校区主键字符串ID
     */
    public void setCampusId(String campusId) { this.campusId = campusId; }

    /**
     * 获取校区名称
     * <p>
     * 业务与字段说明：读取 {@code campusName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（列表模糊过滤、新增与更新动态列）及 Excel 导出、前端序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.campus_name} 字段。</li>
     *     <li>返回流向：返回校区名称字符串给持久层或视图响应。</li>
     * </ul>
     *
     * @return 校区名称，未设置时可能为 {@code null}
     */
    public String getCampusName() { return campusName; }

    /**
     * 设置校区名称
     * <p>
     * 业务与字段说明：写入 {@code campusName} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求绑定及 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，用于列表筛选或持久化落库。</li>
     * </ul>
     *
     * @param campusName 校区名称
     */
    public void setCampusName(String campusName) { this.campusName = campusName; }

    /**
     * 获取对外展示标题
     * <p>
     * 业务与字段说明：读取 {@code title} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改非 {@code null} 拼接）与前端接口序列化、Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.title} 字段。</li>
     *     <li>返回流向：返回展示标题字符串给前端页面或持久化层。</li>
     * </ul>
     *
     * @return 展示标题，未设置时可能为 {@code null}
     */
    public String getTitle() { return title; }

    /**
     * 设置对外展示标题
     * <p>
     * 业务与字段说明：写入 {@code title} 属性值；无事务、权限或参数校验注解，允许传入空串或 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化与 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部标题属性。</li>
     * </ul>
     *
     * @param title 对外展示标题
     */
    public void setTitle(String title) { this.title = title; }

    /**
     * 获取校区简介概览
     * <p>
     * 业务与字段说明：读取 {@code summary} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（新增/更新动态字段）及 Jackson JSON 序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.summary} 字段。</li>
     *     <li>返回流向：返回简介概览文本给接口调用方或持久层。</li>
     * </ul>
     *
     * @return 校区简介概览，未设置时可能为 {@code null}
     */
    public String getSummary() { return summary; }

    /**
     * 设置校区简介概览
     * <p>
     * 业务与字段说明：写入 {@code summary} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中待写入数据库。</li>
     * </ul>
     *
     * @param summary 校区简介概览文本
     */
    public void setSummary(String summary) { this.summary = summary; }

    /**
     * 获取校区详细图文/富文本介绍
     * <p>
     * 业务与字段说明：读取 {@code intro} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改 SQL 动态拼接）与前端详情页响应序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.intro} 字段。</li>
     *     <li>返回流向：返回详细介绍文本/富文本内容给前端展示或数据库持久化。</li>
     * </ul>
     *
     * @return 校区详细图文介绍，未设置时可能为 {@code null}
     */
    public String getIntro() { return intro; }

    /**
     * 设置校区详细图文/富文本介绍
     * <p>
     * 业务与字段说明：写入 {@code intro} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部详情介绍属性。</li>
     * </ul>
     *
     * @param intro 校区详细图文/富文本内容
     */
    public void setIntro(String intro) { this.intro = intro; }

    /**
     * 获取校区详细地址
     * <p>
     * 业务与字段说明：读取 {@code address} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改 SQL 拼接）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.address} 字段。</li>
     *     <li>返回流向：返回地址字符串给展示层或持久化层。</li>
     * </ul>
     *
     * @return 校区地址，未设置时可能为 {@code null}
     */
    public String getAddress() { return address; }

    /**
     * 设置校区详细地址
     * <p>
     * 业务与字段说明：写入 {@code address} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求反序列化与 MyBatis 结果映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存至实体供数据库更新或插入。</li>
     * </ul>
     *
     * @param address 校区详细地址字符串
     */
    public void setAddress(String address) { this.address = address; }

    /**
     * 获取校区纬度坐标
     * <p>
     * 业务与字段说明：读取 {@code latitude} 属性值；无事务、权限或参数校验注解，不抛出异常；未维护坐标时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改 SQL 拼接）与前端地图导航数据序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.latitude} 字段。</li>
     *     <li>返回流向：返回 {@link BigDecimal} 类型纬度值给前端或持久化层。</li>
     * </ul>
     *
     * @return 校区纬度，未配置时可能为 {@code null}
     */
    public BigDecimal getLatitude() { return latitude; }

    /**
     * 设置校区纬度坐标
     * <p>
     * 业务与字段说明：写入 {@code latitude} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体纬度属性。</li>
     * </ul>
     *
     * @param latitude 校区纬度（高精度 {@link BigDecimal}）
     */
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }

    /**
     * 获取校区经度坐标
     * <p>
     * 业务与字段说明：读取 {@code longitude} 属性值；无事务、权限或参数校验注解，不抛出异常；未维护坐标时返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改 SQL 拼接）与前端地图导航数据序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.longitude} 字段。</li>
     *     <li>返回流向：返回 {@link BigDecimal} 类型经度值给前端或持久化层。</li>
     * </ul>
     *
     * @return 校区经度，未配置时可能为 {@code null}
     */
    public BigDecimal getLongitude() { return longitude; }

    /**
     * 设置校区经度坐标
     * <p>
     * 业务与字段说明：写入 {@code longitude} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体经度属性。</li>
     * </ul>
     *
     * @param longitude 校区经度（高精度 {@link BigDecimal}）
     */
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }

    /**
     * 获取校区联系电话
     * <p>
     * 业务与字段说明：读取 {@code contactPhone} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改字段绑定）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.contact_phone} 字段。</li>
     *     <li>返回流向：返回联系电话字符串给前端展示或持久化层。</li>
     * </ul>
     *
     * @return 校区联系电话，未设置时可能为 {@code null}
     */
    public String getContactPhone() { return contactPhone; }

    /**
     * 设置校区联系电话
     * <p>
     * 业务与字段说明：写入 {@code contactPhone} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存至实体供数据库写入。</li>
     * </ul>
     *
     * @param contactPhone 校区招生联系电话
     */
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }

    /**
     * 获取办学性质
     * <p>
     * 业务与字段说明：读取 {@code nature} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改字段绑定）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.nature} 字段。</li>
     *     <li>返回流向：返回办学性质描述字符串给调用方或视图响应。</li>
     * </ul>
     *
     * @return 办学性质，未设置时可能为 {@code null}
     */
    public String getNature() { return nature; }

    /**
     * 设置办学性质
     * <p>
     * 业务与字段说明：写入 {@code nature} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求体反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中待持久化。</li>
     * </ul>
     *
     * @param nature 办学性质（如公办、民办等）
     */
    public void setNature(String nature) { this.nature = nature; }

    /**
     * 获取开设学段
     * <p>
     * 业务与字段说明：读取 {@code section} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改字段绑定）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.section} 字段。</li>
     *     <li>返回流向：返回开设学段字符串给展示层或持久化层。</li>
     * </ul>
     *
     * @return 开设学段，未设置时可能为 {@code null}
     */
    public String getSection() { return section; }

    /**
     * 设置开设学段
     * <p>
     * 业务与字段说明：写入 {@code section} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求体反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供更新或新增。</li>
     * </ul>
     *
     * @param section 开设学段描述字符串
     */
    public void setSection(String section) { this.section = section; }

    /**
     * 获取校区封面图片 URL
     * <p>
     * 业务与字段说明：读取 {@code coverImage} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改 SQL 动态拼接）与 Jackson 序列化输出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.cover_image} 字段。</li>
     *     <li>返回流向：返回封面图片 URL 字符串给前端渲染或持久层。</li>
     * </ul>
     *
     * @return 封面图片 URL，未配置时可能为 {@code null}
     */
    public String getCoverImage() { return coverImage; }

    /**
     * 设置校区封面图片 URL
     * <p>
     * 业务与字段说明：写入 {@code coverImage} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体封面图属性。</li>
     * </ul>
     *
     * @param coverImage 封面图片访问 URL
     */
    public void setCoverImage(String coverImage) { this.coverImage = coverImage; }

    /**
     * 获取是否对外发布状态
     * <p>
     * 业务与字段说明：读取 {@code published} 属性值（{@code 1}-是/已发布，{@code 0}-否/未发布）；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（列表精确过滤及增改 SQL）、Jackson 序列化及 Excel 导出。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.published} 字段。</li>
     *     <li>返回流向：返回整型发布标识给控制层或持久层。</li>
     * </ul>
     *
     * @return 发布状态（{@code 1}-是 {@code 0}-否），未设置时可能为 {@code null}
     */
    public Integer getPublished() { return published; }

    /**
     * 设置是否对外发布状态
     * <p>
     * 业务与字段说明：写入 {@code published} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}（作查询条件时表示不过滤发布状态），不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC 请求参数绑定与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，保存在实体中供查询或更新使用。</li>
     * </ul>
     *
     * @param published 发布状态标识（{@code 1}-是，{@code 0}-否）
     */
    public void setPublished(Integer published) { this.published = published; }

    /**
     * 获取展示排序号
     * <p>
     * 业务与字段说明：读取 {@code sortOrder} 属性值；无事务、权限或参数校验注解，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusMapper.xml}（增改 SQL 动态拼接）与前端接口序列化。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：对应 {@code doupi_recruit_campus.sort_order} 字段。</li>
     *     <li>返回流向：返回排序整型值给视图层或持久层。</li>
     * </ul>
     *
     * @return 展示排序号，未设置时可能为 {@code null}
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置展示排序号
     * <p>
     * 业务与字段说明：写入 {@code sortOrder} 属性值；无事务、权限或参数校验注解，允许传入 {@code null}，不抛出异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：Spring MVC JSON 反序列化与 MyBatis 结果集映射。</li>
     *     <li>内部依赖：无。</li>
     *     <li>下游交互：无直接下游调用。</li>
     *     <li>返回流向：无返回值，更新实体内部排序属性。</li>
     * </ul>
     *
     * @param sortOrder 展示排序号（升序排列）
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
