package com.doupi.cms.domain;

import com.doupi.common.annotation.Excel;
import com.doupi.common.core.domain.BaseEntity;

/**
 * 官网校园建筑与设施实体类，对应数据库表 {@code doupi_cms_facility}。
 *
 * <p><b>所属分层</b>：Entity/Domain/DTO/VO（持久化领域实体类）</p>
 * <p><b>所属模块</b>：{@code doupi-cms} 官网内容管理独立模块</p>
 * <p><b>核心职责与功能定位</b>：
 * 封装校园建筑、场馆与配套设施的展示档案，包含唯一设施编码、场馆名称、核心亮点标签、
 * 所属校园功能分区（教学/运动/生活/生态）、占地面积、硬件功能详情、实景高清照片、展示状态及排序号；
 * 同时作为管理端 CRUD 表单对象、条件查询过滤模型、公开门户实景导览返回模型及 Excel 导出模型。
 * </p>
 * <p><b>核心依赖组件</b>：
 * <ul>
 *     <li>{@link BaseEntity}：提供 {@code Serializable} 序列化能力及 {@code createTime}/{@code updateTime} 等公共基类字段；</li>
 *     <li>{@link Excel}：声明管理端数据导出列名称与状态字典值转换规则；</li>
 *     <li>MyBatis {@code CmsFacilityMapper.xml}：通过 {@code CmsFacilityResult} 实现数据库列与实体属性映射；</li>
 *     <li>Spring MVC / Jackson：负责 HTTP 请求参数绑定与 JSON 响应序列化。</li>
 * </ul>
 * </p>
 * <p><b>业务定位与适用场景</b>：
 * 适用于管理后台“官网CMS → 校园设施”的设施建档、实景图维护、分区分类管理与显隐控制，
 * 以及官网“走进校园”等公开页面按功能分区拉取校园建筑实景导览列表。
 * </p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *     <li><b>上游调用方</b>：
 *         <ul>
 *             <li>{@code com.doupi.cms.controller.CmsPortalController}：管理后台接口
 *                 {@code GET /cms/facility/list}、{@code GET /cms/facility/{facilityId}}、{@code POST /cms/facility}、
 *                 {@code PUT /cms/facility}、{@code DELETE /cms/facility/{facilityIds}}；</li>
 *             <li>{@code com.doupi.cms.controller.CmsPublicController}：公共门户免登录接口
 *                 {@code GET /api/public/v1/cms/facilities}（强制写入 {@code status="0"} 后查询正常展示的设施）；</li>
 *             <li>{@code com.doupi.cms.service.ICmsPortalService} 及实现类 {@code com.doupi.cms.service.impl.CmsPortalServiceImpl}；</li>
 *             <li>{@code com.doupi.cms.mapper.CmsFacilityMapper}。</li>
 *         </ul>
 *     </li>
 *     <li><b>下游依赖与持久化映射</b>：
 *         <ul>
 *             <li>{@code doupi-cms/src/main/resources/mapper/cms/CmsFacilityMapper.xml}（{@code resultMap="CmsFacilityResult"}）；</li>
 *             <li>MySQL 数据表 {@code doupi_cms_facility}（主键 {@code facility_id}，唯一索引 {@code uk_facility_code(facility_code)}）。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public class CmsFacility extends BaseEntity
{
    // 显式固定序列化版本号，避免类演进引发反序列化版本冲突
    private static final long serialVersionUID = 1L;

    /**
     * 设施主键 ID。
     * <p>对应数据库列：{@code doupi_cms_facility.facility_id}（{@code BIGINT NOT NULL AUTO_INCREMENT}，主键）。</p>
     * <p>说明：新增时由数据库自增并经 MyBatis {@code useGeneratedKeys="true" keyProperty="facilityId"} 自动回填。</p>
     */
    private Long facilityId;

    /**
     * 设施唯一编码（如 {@code c1}、{@code c2} 等）。
     * <p>对应数据库列：{@code doupi_cms_facility.facility_code}（{@code VARCHAR(32) NOT NULL}，唯一索引 {@code uk_facility_code}）。</p>
     * <p>兜底与更新规则：新增时若为 {@code null}，SQL 通过 {@code coalesce(#{facilityCode}, concat('f-', uuid_short()))} 自动生成唯一编码；
     * 更新时仅当非 {@code null} 且非空字符串时写入。</p>
     */
    private String facilityCode;

    /**
     * 建筑或场馆名称。
     * <p>对应数据库列：{@code doupi_cms_facility.name}（{@code VARCHAR(64) NOT NULL}）。</p>
     * <p>Excel 导出：列名为「建筑/场馆名称」。列表查询支持模糊匹配（{@code name like concat('%', #{name}, '%')}）；
     * 更新时仅在非 {@code null} 且非空字符串时更新。</p>
     */
    @Excel(name = "建筑/场馆名称")
    private String name;

    /**
     * 设施核心亮点标签。
     * <p>对应数据库列：{@code doupi_cms_facility.tag}（{@code VARCHAR(64) NOT NULL}）。</p>
     * <p>说明：用于展示场馆卖点摘要（如「静音新风 · 智慧黑板 · 专属自习位」「4人间 · 独立双卫 · 24h中央热水」）；
     * 新增为空时 SQL 自动兜底为「核心设施」。</p>
     * <p>Excel 导出：列名为「设施标签」。</p>
     */
    @Excel(name = "设施标签")
    private String tag;

    /**
     * 所属校园功能分区。
     * <p>对应数据库列：{@code doupi_cms_facility.zone}（{@code VARCHAR(32) NOT NULL DEFAULT '教学'}）。</p>
     * <p>字典/枚举取值：
     * <ul>
     *     <li>{@code 教学}：教学区（新增为空时 SQL 默认兜底为「教学」）；</li>
     *     <li>{@code 运动}：运动区；</li>
     *     <li>{@code 生活}：生活区；</li>
     *     <li>{@code 生态}：生态区。</li>
     * </ul>
     * </p>
     * <p>查询与导出：列表查询按精确相等匹配；Excel 导出列名为「所属分区」。</p>
     */
    @Excel(name = "所属分区")
    private String zone;

    /**
     * 建筑占地面积描述文本。
     * <p>对应数据库列：{@code doupi_cms_facility.area}（{@code VARCHAR(64) DEFAULT ''}）。</p>
     * <p>说明：带单位的展示型面积文本（如 {@code "28,000 ㎡"}），用于官网设施详情卡片展示。</p>
     */
    private String area;

    /**
     * 详细硬件配置与功能介绍。
     * <p>对应数据库列：{@code doupi_cms_facility.detail}（{@code TEXT}）。</p>
     * <p>说明：完整描述该建筑或场馆的硬件标准、服务能力与使用场景。</p>
     */
    private String detail;

    /**
     * 实景高清照片 URL。
     * <p>对应数据库列：{@code doupi_cms_facility.image_url}（{@code VARCHAR(512) DEFAULT ''}）。</p>
     * <p>说明：存储设施实景图的站内资源路径或完整图片地址，为空时前端可展示默认占位图。</p>
     */
    private String imageUrl;

    /**
     * 设施展示状态标识。
     * <p>对应数据库列：{@code doupi_cms_facility.status}（{@code CHAR(1) DEFAULT '0'}）。</p>
     * <p>字典/枚举取值：
     * <ul>
     *     <li>{@code "0"}：正常（在官网公开展示，新增为空时 SQL 兜底为 {@code '0'}）；</li>
     *     <li>{@code "1"}：隐藏（仅管理后台可见）。</li>
     * </ul>
     * </p>
     * <p>Excel 导出：列名为「状态」，按 {@code 0=正常,1=隐藏} 转换。</p>
     */
    @Excel(name = "状态", readConverterExp = "0=正常,1=隐藏")
    private String status;

    /**
     * 展示排序号。
     * <p>对应数据库列：{@code doupi_cms_facility.sort_order}（{@code INT DEFAULT 0}）。</p>
     * <p>排序规则：{@code selectFacilityList} 按 {@code sort_order asc, facility_id asc} 升序排列，数值越小排序越靠前；
     * 新增为空时 SQL 自动兜底为 {@code 0}。</p>
     */
    private Integer sortOrder;

    /**
     * 获取设施主键 ID。
     *
     * <p><b>业务逻辑</b>：返回当前校园设施实体的主键 {@code facilityId}。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解（纯实体属性访问器）。</p>
     * <p><b>入参</b>：无。</p>
     * <p><b>异常与边界</b>：不抛出异常；新建未持久化时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code updateFacility} 参数绑定与 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：作为 {@code doupi_cms_facility.facility_id} 主键定位条件；</li>
     *     <li><b>返回流向</b>：返回给管理后台/公开门户接口 JSON 响应或数据库更新语句。</li>
     * </ul>
     *
     * @return 设施主键 ID，未入库或未赋值时为 {@code null}
     */
    public Long getFacilityId() { return facilityId; }

    /**
     * 设置设施主键 ID。
     *
     * <p><b>业务逻辑</b>：将设施主键值写入 {@code facilityId} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增场景可传入 {@code null}，由数据库自增回填。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求体反序列化（{@code PUT /cms/facility}）、MyBatis 结果集封装及 {@code insertFacility} 主键回填；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.facility_id}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param facilityId 设施主键 ID，正整数，新增前可为 {@code null}
     */
    public void setFacilityId(Long facilityId) { this.facilityId = facilityId; }

    /**
     * 获取设施唯一编码。
     *
     * <p><b>业务逻辑</b>：返回用于外部引用或前端锚点定位的设施短编码。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为 {@code null} 时 SQL 自动生成 {@code f-<uuid_short>} 格式编码。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertFacility}/{@code updateFacility} 参数取值与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.facility_code}（唯一索引 {@code uk_facility_code}）；</li>
     *     <li><b>返回流向</b>：输出至官网前端设施卡片/锚点或管理后台详情。</li>
     * </ul>
     *
     * @return 设施唯一编码字符串，未设置时为 {@code null}
     */
    public String getFacilityCode() { return facilityCode; }

    /**
     * 设置设施唯一编码。
     *
     * <p><b>业务逻辑</b>：将设施编码赋值到 {@code facilityCode} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时为 {@code null} 或空串会跳过该列更新；若设置重复编码将在落库时触发唯一键冲突。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/facility}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.facility_code}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param facilityCode 设施唯一编码，最大长度 32 字符，新增时可为 {@code null}（由 SQL 自动生成）
     */
    public void setFacilityCode(String facilityCode) { this.facilityCode = facilityCode; }

    /**
     * 获取建筑/场馆名称。
     *
     * <p><b>业务逻辑</b>：返回设施的展示名称。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未赋值时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 动态 SQL（名称模糊查询、新增、更新）、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.name}；</li>
     *     <li><b>返回流向</b>：流向管理端列表、公开门户实景展示或 Excel 导出列。</li>
     * </ul>
     *
     * @return 建筑/场馆名称，未设置时为 {@code null}
     */
    public String getName() { return name; }

    /**
     * 设置建筑/场馆名称。
     *
     * <p><b>业务逻辑</b>：写入建筑或场馆名称到 {@code name} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；查询时为 {@code null}/空串忽略名称过滤，更新时为 {@code null}/空串不覆盖原名称。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 参数绑定（{@code CmsPortalController}、{@code CmsPublicController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.name}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param name 建筑/场馆名称，数据库非空且最大长度 64 字符，筛选或局部更新时可为 {@code null}
     */
    public void setName(String name) { this.name = name; }

    /**
     * 获取设施核心亮点标签。
     *
     * <p><b>业务逻辑</b>：返回设施卡片上展示的亮点特色标签文案。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为 {@code null} 时 SQL 自动兜底为「核心设施」。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 写入参数绑定、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.tag}；</li>
     *     <li><b>返回流向</b>：输出至官网前端亮点徽标、后台表格及导出文件。</li>
     * </ul>
     *
     * @return 设施标签文案，未设置时为 {@code null}
     */
    public String getTag() { return tag; }

    /**
     * 设置设施核心亮点标签。
     *
     * <p><b>业务逻辑</b>：将设施标签文案写入 {@code tag} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时为 {@code null} 跳过该列，新增为 {@code null} 走 SQL 兜底值。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/facility}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.tag}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param tag 设施标签文案，数据库非空且最大长度 64 字符，新增时可为 {@code null}
     */
    public void setTag(String tag) { this.tag = tag; }

    /**
     * 获取所属校园功能分区。
     *
     * <p><b>业务逻辑</b>：返回设施所属的校园功能分区名称。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为 {@code null} 时 SQL 自动兜底为「教学」。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 列表精确过滤/写入参数绑定、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.zone}；</li>
     *     <li><b>返回流向</b>：流向官网校园导览分区筛选结果、管理端表格与导出列。</li>
     * </ul>
     *
     * @return 所属功能分区（{@code 教学}/{@code 运动}/{@code 生活}/{@code 生态}），未设置时为 {@code null}
     */
    public String getZone() { return zone; }

    /**
     * 设置所属校园功能分区。
     *
     * <p><b>业务逻辑</b>：将校园功能分区写入 {@code zone} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；查询时传入 {@code null} 或空串表示返回全部分区数据。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求参数/JSON 绑定（{@code CmsPortalController}、{@code CmsPublicController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.zone}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param zone 所属分区，约定取值「教学」「运动」「生活」「生态」，最大长度 32 字符，可为 {@code null}
     */
    public void setZone(String zone) { this.zone = zone; }

    /**
     * 获取建筑占地面积描述。
     *
     * <p><b>业务逻辑</b>：返回带面积单位的建筑规模展示文案。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未填写时返回 {@code null} 或空串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 写入参数绑定与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.area}；</li>
     *     <li><b>返回流向</b>：输出至官网设施展示卡片与管理后台详情表单。</li>
     * </ul>
     *
     * @return 建筑占地面积文本，未设置时为 {@code null}
     */
    public String getArea() { return area; }

    /**
     * 设置建筑占地面积描述。
     *
     * <p><b>业务逻辑</b>：将面积展示文本写入 {@code area} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时为 {@code null} 则保持原值不变。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/facility}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.area}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param area 建筑占地面积文本（如 {@code "28,000 ㎡"}），数据库最大长度 64 字符，可为 {@code null}
     */
    public void setArea(String area) { this.area = area; }

    /**
     * 获取详细硬件与功能介绍。
     *
     * <p><b>业务逻辑</b>：返回设施的详细图文说明文本。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未填写时返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertFacility}/{@code updateFacility} 参数绑定与 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.detail}（{@code TEXT}）；</li>
     *     <li><b>返回流向</b>：输出至官网设施介绍区域与管理后台编辑表单。</li>
     * </ul>
     *
     * @return 详细硬件与功能介绍字符串，未设置时为 {@code null}
     */
    public String getDetail() { return detail; }

    /**
     * 设置详细硬件与功能介绍。
     *
     * <p><b>业务逻辑</b>：将设施详细说明写入 {@code detail} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入 {@code null} 跳过该列更新。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/facility}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.detail}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param detail 详细硬件与功能介绍文本，对应数据库 {@code TEXT} 列，可为 {@code null}
     */
    public void setDetail(String detail) { this.detail = detail; }

    /**
     * 获取实景高清照片 URL。
     *
     * <p><b>业务逻辑</b>：返回校园设施实景图片的访问地址。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；未上传图片时返回 {@code null} 或空串。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 写入参数绑定与 Jackson JSON 序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.image_url}；</li>
     *     <li><b>返回流向</b>：输出至官网实景导览组件及管理后台预览列表。</li>
     * </ul>
     *
     * @return 实景照片 URL，未设置时为 {@code null}
     */
    public String getImageUrl() { return imageUrl; }

    /**
     * 设置实景高清照片 URL。
     *
     * <p><b>业务逻辑</b>：将实景图片地址写入 {@code imageUrl} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；更新时传入 {@code null} 保持原图不变，传入空串可清除原图地址。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/facility}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.image_url}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param imageUrl 实景照片 URL，数据库最大长度 512 字符，可为 {@code null}
     */
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    /**
     * 获取设施展示状态。
     *
     * <p><b>业务逻辑</b>：返回当前设施的显隐状态编码。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增为 {@code null} 时 SQL 自动兜底为 {@code "0"}（正常）。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis 列表过滤/写入参数绑定、Jackson 序列化及 Excel 导出工具；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.status}；</li>
     *     <li><b>返回流向</b>：流向后台状态展示、导出转换或 SQL 精确过滤条件。</li>
     * </ul>
     *
     * @return 状态编码（{@code "0"}=正常，{@code "1"}=隐藏），未设置时为 {@code null}
     */
    public String getStatus() { return status; }

    /**
     * 设置设施展示状态。
     *
     * <p><b>业务逻辑</b>：更新设施的显隐状态编码。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；公开接口 {@code CmsPublicController.getFacilities} 在查询前强制调用本方法设为 {@code "0"}，确保隐藏设施不会暴露给游客。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：{@code CmsPublicController.getFacilities}（{@code GET /api/public/v1/cms/facilities} 强制覆盖为 {@code "0"}）、
     *         Spring MVC 参数绑定（{@code CmsPortalController}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.status}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param status 状态编码，约定取值 {@code "0"}（正常）或 {@code "1"}（隐藏），可为 {@code null}
     */
    public void setStatus(String status) { this.status = status; }

    /**
     * 获取展示排序号。
     *
     * <p><b>业务逻辑</b>：返回用于升序排列校园设施的整数序号。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；新增未赋值返回 {@code null} 时 SQL 自动兜底为 {@code 0}。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：MyBatis {@code insertFacility}/{@code updateFacility} 参数绑定及 Jackson 响应序列化；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：映射 {@code doupi_cms_facility.sort_order}（查询按 {@code sort_order asc, facility_id asc} 排列）；</li>
     *     <li><b>返回流向</b>：返回给管理端编辑表单、公开门户响应或数据库持久化层。</li>
     * </ul>
     *
     * @return 排序整数值（越小越靠前），未设置时为 {@code null}
     */
    public Integer getSortOrder() { return sortOrder; }

    /**
     * 设置展示排序号。
     *
     * <p><b>业务逻辑</b>：将排序号写入 {@code sortOrder} 字段。</p>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务注解、无权限注解、无参数校验注解。</p>
     * <p><b>异常与边界</b>：不抛出异常；传入 {@code null} 时新增默认为 {@code 0}，更新跳过该列。</p>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *     <li><b>上游调用方</b>：Spring MVC 请求反序列化（{@code POST/PUT /cms/facility}）及 MyBatis 结果集封装；</li>
     *     <li><b>内部依赖</b>：无；</li>
     *     <li><b>下游交互</b>：对应 {@code doupi_cms_facility.sort_order}；</li>
     *     <li><b>返回流向</b>：无返回值。</li>
     * </ul>
     *
     * @param sortOrder 排序整数值，数据库默认 {@code 0}，可为 {@code null}
     */
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
