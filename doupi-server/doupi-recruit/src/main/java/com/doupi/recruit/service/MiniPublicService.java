package com.doupi.recruit.service;
import java.util.*;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.PublicContent;
import com.doupi.recruit.mapper.MiniPublicMapper;
import org.springframework.stereotype.Service;
/**
 * 小程序与招生公开内容聚合服务。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与访校预约模块）<br>
 * <b>所属分层：</b>{@code Service}（Spring {@code @Service} 业务服务层）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 负责读取并安全清洗小程序与招生公开场景所需的基础公开数据，包括：
 * <ol>
 *   <li>首页已启用轮播图列表及其图片 URL 白名单规范化；</li>
 *   <li>访校预约开放规则（可提前天数、是否需要审核、时段及名额配额）解析与强校验；</li>
 *   <li>已发布校区列表与单校区详情查询，包含主键转字符串、媒体地址校验及富文本 XSS 标签剥离。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>{@link MiniPublicMapper}：MyBatis 公开内容只读数据访问接口；</li>
 *   <li>{@link AppointmentRules}：招生预约规则解析与校验值对象（基于 FastJSON2 解析 JSON 配置）；</li>
 *   <li>{@link PublicContent}：公共媒体 URL（限 {@code https://doupi.cloud/public-assets/*}）与 HTML 标签清洗工具类；</li>
 *   <li>{@link ServiceException}：平台统一业务异常（如校区不存在时抛出 HTTP 404，规则未正确配置时抛出 HTTP 503）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为招生访校与小程序公开配置的统一只读投影服务，供微信动作处理器（如 {@code ConfigHandler}、{@code CampusHandler}、
 * {@code AppointmentMetaHandler}）与业务服务（如 {@code VisitorAppointmentService}、{@code RecruitInvitationService}）复用，
 * 确保外露媒体资源均归属学校自有域名且预约规则在缺失或畸形时不臆造可用名额。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code AppointmentMetaHandler}（动作 {@code appointment.meta}）：调用 {@link #rules()}、{@link #campuses()}；</li>
 *       <li>{@code CampusHandler}（动作 {@code campus.summary}/{@code campus.detail}/{@code campus.adminDetail}）：调用 {@link #campus(String)}；</li>
 *       <li>{@code ConfigHandler}（动作 {@code config.listBanner}/{@code config.getTimeSlots}/{@code config.getCampusList}/{@code config.getBasicConfig}/{@code config.summary}/{@code about.summary}）：调用 {@link #banners()}、{@link #rules()}、{@link #campuses()}、{@link #campus(String)}；</li>
 *       <li>{@code VisitorAppointmentService}（提交预约校验规则与配额）：调用 {@link #rules()}；</li>
 *       <li>{@code RecruitInvitationService}（招生老师轮换校区邀请码时校验校区有效性）：调用 {@link #campus(String)}；</li>
 *       <li>单元测试：{@code LegacyPublicProjectionTest}、{@code VisitorAppointmentServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>{@link MiniPublicMapper}（{@code MiniPublicMapper.xml}）→ 查询 MySQL 表 {@code doupi_recruit_banner}、{@code doupi_recruit_config}、{@code doupi_recruit_campus}；</li>
 *       <li>{@link AppointmentRules#parse(String, String)} → 解析并校验预约配置 JSON；</li>
 *       <li>{@link PublicContent#media(Object)} / {@link PublicContent#text(Object)} → 清洗外链图片与文本内容。</li>
 *     </ul>
 *   </li>
 * </ul></p>
 */
@Service
public class MiniPublicService {
    /** 小程序公开内容只读 Mapper，负责查询轮播图、配置键值与已发布校区 */
    private final MiniPublicMapper mapper;
    /**
     * 构造小程序公开内容服务实例。
     *
     * <p><b>核心业务逻辑：</b>通过 Spring 构造器注入 {@link MiniPublicMapper} 持久层接口。</p>
     * <p><b>事务 / 权限 / 参数校验：</b>无事务；无权限注解；无 Bean Validation 注解。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器装配 Bean 或单元测试直接构造。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：持有 {@link MiniPublicMapper} 引用。</li>
     *   <li>返回流向：初始化完成的 {@link MiniPublicService} 实例注入各 Handler 与 Service。</li>
     * </ul></p>
     *
     * @param mapper 公开内容数据访问 Mapper，不可为 {@code null}
     */
    public MiniPublicService(MiniPublicMapper mapper) { this.mapper=mapper; }
    /**
     * 获取当前启用的公开轮播图列表。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link MiniPublicMapper#banners()} 查询状态为 {@code active} 的轮播图并按排序号升序返回；</li>
     *   <li>将每条记录复制为新 {@link HashMap}，将 BIGINT 主键 {@code banner_id} 转为字符串以防前端 JS 精度丢失；</li>
     *   <li>通过 {@link PublicContent#media(Object)} 校验并补全 {@code image_url}，拦截外域或非法路径资源。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：无注解（公开只读配置投影）。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 无有效轮播图时返回空列表；若 {@code image_url} 不符合 {@code /public-assets/*} 白名单规则则清洗为空字符串 {@code ""}；注意若数据库异常返出 {@code banner_id == null} 会抛出 {@link NullPointerException}（表主键非空约束保障不会发生）。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code ConfigHandler#handle}（{@code POST /api/wx/dispatcher} 或 {@code /api/v1/wx/dispatcher}，action={@code config.listBanner}）；单元测试 {@code LegacyPublicProjectionTest}。</li>
     *   <li>内部依赖：{@link PublicContent#media(Object)}。</li>
     *   <li>下游交互：{@link MiniPublicMapper#banners()} → {@code MiniPublicMapper.xml#banners} → 数据表 {@code doupi_recruit_banner}。</li>
     *   <li>返回流向：返回包含 {@code banner_id}（字符串）、{@code title}、{@code image_url} 的不可变列表至调用方展示。</li>
     * </ul></p>
     *
     * @return 清洗后的轮播图记录列表（不可变 {@code List<Map<String, Object>>}）
     */
    public List<Map<String,Object>> banners() {
        // 复制为可变 Map 以统一将 BIGINT banner_id 字符串化并过滤非法外部图片链接
        return mapper.banners().stream().map(row -> {Map<String,Object> out=new HashMap<>(row);out.put("banner_id",row.get("banner_id").toString());out.put("image_url",PublicContent.media(row.get("image_url")));return out;}).toList();
    }
    /**
     * 解析并获取学校访校预约规则配置。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>分别从 {@code doupi_recruit_config} 读取 {@code basic_config} 与 {@code time_slots} 两条 JSON 配置；</li>
     *   <li>委托 {@link AppointmentRules#parse(String, String)} 校验 {@code openDaysAhead}（1..60）、{@code needAudit} 及各时段名额（1..50 个时段、名额 1..100000）。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：无注解。</li>
     *   <li>参数校验：无入参；强结构校验由 {@link AppointmentRules#parse(String, String)} 承担。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 配置缺失、JSON 格式非法、时段列表为空或字段越界时，{@code AppointmentRules.parse} 捕获运行时异常并统一抛出 HTTP 503 {@link ServiceException}（“学校预约规则尚未正确配置，请联系学校”），绝不回退硬编码默认名额。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code AppointmentMetaHandler#handle}、{@code ConfigHandler#handle}（{@code config.getTimeSlots}/{@code config.getBasicConfig}）、{@code VisitorAppointmentService#create}。</li>
     *   <li>内部依赖：{@link AppointmentRules#parse(String, String)}。</li>
     *   <li>下游交互：{@link MiniPublicMapper#config(String)} → {@code MiniPublicMapper.xml#config} → 数据表 {@code doupi_recruit_config}。</li>
     *   <li>返回流向：返回不可变 {@link AppointmentRules} 记录给预约表单元接口或预约名额校验逻辑。</li>
     * </ul></p>
     *
     * @return 经过严格校验的 {@link AppointmentRules} 预约规则对象
     * @throws ServiceException 当规则缺失或配置不合法时抛出状态码 {@code 503} 的业务异常
     */
    public AppointmentRules rules() { return AppointmentRules.parse(mapper.config("basic_config"),mapper.config("time_slots")); }
    /**
     * 获取所有已发布校区的公开列表。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>调用 {@link MiniPublicMapper#campuses()} 查询 {@code published = 1} 的校区基础字段；</li>
     *   <li>逐条调用 {@link #clean(Map)} 对主键、封面图与摘要文案做安全清洗；</li>
     *   <li>包装为 {@code {"items": [...]}} 结构返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：无注解。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * 无已发布校区时返回 {@code {"items": []}}，不返回 {@code null}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code AppointmentMetaHandler#handle}、{@code ConfigHandler#handle}（{@code config.getCampusList}/{@code about.summary}）。</li>
     *   <li>内部依赖：本类私有方法 {@link #clean(Map)}。</li>
     *   <li>下游交互：{@link MiniPublicMapper#campuses()} → {@code MiniPublicMapper.xml#campuses} → 数据表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回 {@code {"items": List<Map<String, Object>>}} 至网关处理器组装对外数据。</li>
     * </ul></p>
     *
     * @return 包含 {@code items} 键的不可变 Map，值为清洗后的已发布校区列表
     */
    public Map<String,Object> campuses() { return Map.of("items",mapper.campuses().stream().map(this::clean).toList()); }
    /**
     * 根据校区标识查询单个已发布校区的公开详情。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>前置正则校验 {@code id} 必须非空且匹配 {@code [A-Za-z0-9_-]{1,32}}，阻断畸形或超长标识探测；</li>
     *   <li>调用 {@link MiniPublicMapper#campus(String)} 查询 {@code published = 1} 的对应校区记录；</li>
     *   <li>若查询结果为空则抛出 HTTP 404 {@link ServiceException}，否则经 {@link #clean(Map)} 清洗后返回。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读查询）。</li>
     *   <li>权限校验：无注解（未发布校区在 SQL 层过滤，对外统一表现为 404 不存在）。</li>
     *   <li>参数校验：方法内部手动正则校验 {@code id} 格式（1~32 位字母/数字/下划线/连字符）。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code id} 为 {@code null}、不符合格式、校区不存在或尚未发布（{@code published != 1}）时，统一抛出 {@code ServiceException("校区不存在", 404)}，避免区分存在性与发布状态导致信息泄露。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code CampusHandler#handle}、{@code ConfigHandler#handle}（{@code about.summary}）、{@code RecruitInvitationService#rotate}。</li>
     *   <li>内部依赖：本类私有方法 {@link #clean(Map)}。</li>
     *   <li>下游交互：{@link MiniPublicMapper#campus(String)} → {@code MiniPublicMapper.xml#campus} → 数据表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回包含校区详情（含 {@code intro}、{@code latitude}、{@code longitude}）的有序 Map 至调用方。</li>
     * </ul></p>
     *
     * @param id 校区唯一标识（1~32 位字母、数字、下划线或连字符，如 {@code "default"}）
     * @return 清洗后的单校区详情 {@link Map}
     * @throws ServiceException 当 {@code id} 非法、校区不存在或未发布时抛出状态码 {@code 404} 的业务异常
     */
    public Map<String,Object> campus(String id) {
        // 先行过滤非法格式 ID，避免无效参数穿透到数据库并统一对外 404 语义
        if(id==null || !id.matches("[A-Za-z0-9_-]{1,32}")) throw new ServiceException("校区不存在",404);
        Map<String,Object> row=mapper.campus(id); if(row==null||row.isEmpty()) throw new ServiceException("校区不存在",404); return clean(row);
    }
    /**
     * 对单条校区数据库记录执行字段安全投影与清洗。
     *
     * <p><b>核心业务逻辑：</b>
     * <ol>
     *   <li>复制为 {@link LinkedHashMap} 保留查询列顺序；</li>
     *   <li>将 {@code campus_id} 统一转为字符串；</li>
     *   <li>通过 {@link PublicContent#media(Object)} 规范化 {@code cover_image}，拦截非法外链；</li>
     *   <li>若存在 {@code summary} 或 {@code intro} 字段，通过 {@link PublicContent#text(Object)} 剥离脚本、样式及 HTML 标签。</li>
     * </ol></p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>无事务、无权限注解、无 Bean Validation（内部私有工具方法）。</p>
     *
     * <p><b>边界与异常处理：</b>
     * {@code cover_image} 非法或为空时被置为 {@code ""}；{@code summary}/{@code intro} 仅当键存在时处理，为 {@code null} 时由 {@code PublicContent.text} 兜底转为空串；入参 {@code row} 须非空。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@link #campuses()}、{@link #campus(String)}。</li>
     *   <li>内部依赖：{@link PublicContent#media(Object)}、{@link PublicContent#text(Object)}。</li>
     *   <li>下游交互：无直接数据库交互（纯内存 Map 投影转换）。</li>
     *   <li>返回流向：返回安全清洗后的校区 {@link LinkedHashMap} 给 {@link #campuses()} 与 {@link #campus(String)}。</li>
     * </ul></p>
     *
     * @param row 来自 {@code MiniPublicMapper} 的原始校区行记录（不可为 {@code null}）
     * @return 清洗后的有序校区数据 Map
     */
    private Map<String,Object> clean(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>(row);
        // 统一将主键转为字符串以兼容 BIGINT/字符串双形态，并对封面图与简介文本执行 XSS 及白名单清洗
        out.put("campus_id",String.valueOf(row.get("campus_id")));
        out.put("cover_image",PublicContent.media(row.get("cover_image")));
        for(String k:List.of("summary","intro")) if(out.containsKey(k)) out.put(k,PublicContent.text(out.get(k)));
        return out;
    }
}
