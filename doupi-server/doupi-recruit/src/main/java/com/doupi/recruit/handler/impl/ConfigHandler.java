package com.doupi.recruit.handler.impl;
import java.util.*;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.MiniPublicService;
import com.doupi.cms.service.PublicCmsService;
import org.springframework.stereotype.Component;
/**
 * 招生小程序/Web 公开配置、轮播图、时段与关于学校聚合处理器。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信网关 Action 处理器实现类，继承 {@link AbstractWxActionHandler} 并注册为 Spring {@code @Component}）</p>
 * <p>核心职责与功能定位：统一聚合公开站点基础配置、预约规则与可用时段、轮播图列表、已发布校区列表以及“关于我们”概览数据，
 * 将多套底层公开只读服务（{@link MiniPublicService} 与 {@link PublicCmsService}）按旧版网关 Action 协议适配输出。</p>
 * <p>依赖组件：
 * <ul>
 *   <li>招生公开服务：{@link MiniPublicService}（轮播图、预约规则/时段、公开校区列表与详情）；</li>
 *   <li>官网 CMS 服务：{@link PublicCmsService}（经过白名单过滤与纯文本清洗的站点基础配置）；</li>
 *   <li>同包协作组件：{@link CampusHandler#legacy(Map)}（将首校区投影补齐旧版驼峰字段）；</li>
 *   <li>网关底座与容器：{@link AbstractWxActionHandler}、{@link LoginUser}、Spring {@link Component}。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：承接微信小程序首页、预约表单初始化、校区选择页及“关于我们”页的全部免登录公开读请求；
 * 本处理器声明的 6 个 Action 均已加入网关 {@code PUBLIC_ACTIONS} 白名单且 {@link #isAuthRequired()} 返回 {@code false}。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
 *     经 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#getHandler(String)} 路由分发调用；
 *     启动阶段由 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)} 读取 {@link #getActions()} 注册路由。</li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@link MiniPublicService#banners()} → {@code MiniPublicMapper.banners()} → 表 {@code doupi_recruit_banner}；</li>
 *       <li>{@link MiniPublicService#rules()} → {@code MiniPublicMapper.config("basic_config" / "time_slots")} → 表 {@code doupi_recruit_config}；</li>
 *       <li>{@link MiniPublicService#campuses()} / {@link MiniPublicService#campus(String)} → {@code MiniPublicMapper} → 表 {@code doupi_recruit_campus}；</li>
 *       <li>{@link PublicCmsService#site()} → {@code PublicCmsMapper.config()} → 表 {@code doupi_cms_config}；</li>
 *       <li>{@link CampusHandler#legacy(Map)}（校区字段旧版兼容转换）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class ConfigHandler extends AbstractWxActionHandler {
    /** 小程序公开招生配置、轮播图与校区只读服务（构造器注入） */
    private final MiniPublicService site;
    /** 官网公开站点配置只读服务（构造器注入） */
    private final PublicCmsService cms;
    /**
     * 构造器注入招生公开服务与 CMS 公开站点服务。
     *
     * <p>核心逻辑：初始化不可变的 {@link #site} 与 {@link #cms} 依赖引用。</p>
     * <p>事务与校验说明：无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解（Spring 单构造器自动注入）。</p>
     * <p>边界与异常说明：由 Spring IoC 容器保证依赖非空注入，不抛出受检异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：Spring 容器初始化 {@code ConfigHandler} 单例 Bean 时调用。</li>
     *   <li>内部依赖：赋值只读成员 {@link #site} 与 {@link #cms}。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：生成就绪的 {@code ConfigHandler} 实例并注册进网关路由表。</li>
     * </ul>
     *
     * @param site 小程序公开招生配置与校区只读服务
     * @param cms 官网公开 CMS 配置只读服务
     */
    public ConfigHandler(MiniPublicService site,PublicCmsService cms) {this.site=site;this.cms=cms;}
    /**
     * 声明本处理器支持的公开配置与概览 Action 路由标识列表。
     *
     * <p>核心逻辑：返回不可变列表，注册轮播图、预约时段、校区列表、基础配置、配置摘要与关于我们摘要 6 个公开 Action。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：返回固定不可变集合，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（启动期注册路由）。</li>
     *   <li>内部依赖：调用 JDK {@link List#of}。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：6 个指令名写入网关路由索引，统一分发至本类 {@link #handle(Map, LoginUser)}。</li>
     * </ul>
     *
     * @return 包含 6 个配置与概览类 Action 标识的不可变列表
     */
    public List<String> getActions() {return List.of("config.listBanner","config.getTimeSlots","config.getCampusList","config.getBasicConfig","config.summary","about.summary");}
    /**
     * 声明本处理器是否需要登录会话认证。
     *
     * <p>核心逻辑：固定返回 {@code false}，配合网关白名单 {@code PUBLIC_ACTIONS} 允许未登录访客拉取学校公开配置与展示信息。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：恒返回 {@code false}，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（执行匿名放行判定）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：返回 {@code false} 使白名单内的 6 个公开动作免登录直达 {@link #handle(Map, LoginUser)}。</li>
     * </ul>
     *
     * @return 固定返回 {@code false}
     */
    public boolean isAuthRequired() {return false;}
    /**
     * 根据 {@code _current_action} 分发查询对应的公开配置、轮播图、时段或关于页聚合数据。
     *
     * <p>核心逻辑：
     * <ol>
     *   <li>读取网关注入的 {@code _current_action}（缺失时兜底空串）；</li>
     *   <li>{@code config.listBanner}：直接返回 {@link MiniPublicService#banners()} 轮播图列表；</li>
     *   <li>{@code config.getTimeSlots}：解析预约规则后仅提取 {@code timeSlots} 封装为 {@code {"timeSlots": ...}}；</li>
     *   <li>{@code config.getCampusList}：从 {@link MiniPublicService#campuses()} 提取 {@code items} 封装为 {@code {"campusList": ...}}；</li>
     *   <li>其余分支先读取 {@link PublicCmsService#site()} 中的 {@code config} 白名单配置 Map：
     *     <ul>
     *       <li>{@code about.summary}：若存在已发布校区则取首校区并调用 {@link CampusHandler#legacy(Map)} 兼容字段，与 {@code appName}、{@code aboutConfig} 一并封装返回；</li>
     *       <li>{@code config.summary} / {@code config.getBasicConfig}：拷贝站点配置并补充驼峰键 {@code privacyPolicy} 与 {@code userAgreement}；若为 {@code config.getBasicConfig}，再合并 {@code site.rules().publicView()} 的预约规则（{@code openDaysAhead}、{@code needAudit}、{@code timeSlots}）。</li>
     *     </ul>
     *   </li>
     * </ol>
     * </p>
     * <p>事务与校验说明：本方法未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 内部配置规则合法性由 {@code AppointmentRules.parse} 校验。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code user} 在公开匿名请求中为 {@code null}，本方法不依赖该参数；</li>
     *   <li>{@code about.summary} 下若学校暂无已发布校区（{@code items.isEmpty()}），安全降级返回空 {@code Map.of()} 作为 {@code campus}，不发生越界异常；</li>
     *   <li>当 {@code basic_config} 或 {@code time_slots} 尚未正确配置时，{@link MiniPublicService#rules()} 会抛出 HTTP 503 {@code ServiceException}（"学校预约规则尚未正确配置，请联系学校"），由网关控制器统一转为 503 响应。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （服务 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 的 6 个公开动作）。</li>
     *   <li>内部依赖：调用 {@link MiniPublicService#banners()}、{@link MiniPublicService#rules()}、{@link MiniPublicService#campuses()}、
     *     {@link MiniPublicService#campus(String)}、{@link PublicCmsService#site()} 及 {@link CampusHandler#legacy(Map)}。</li>
     *   <li>下游交互：
     *     {@code MiniPublicMapper}（表 {@code doupi_recruit_banner}、{@code doupi_recruit_config}、{@code doupi_recruit_campus}）与
     *     {@code PublicCmsMapper}（表 {@code doupi_cms_config}）。</li>
     *   <li>返回流向：返回配置结果（{@link List} 或 {@link Map}）给网关控制器封装进响应 {@code data} 字段返回客户端。</li>
     * </ul>
     *
     * @param payload 请求载荷 Map（已由网关注入可信字段 {@code _current_action}）
     * @param user 当前登录会话主体（公开动作访问时通常为 {@code null}）
     * @return 对应 Action 的轮播图列表、时段配置、校区列表、关于页聚合数据或站点基础配置 {@link Map}
     */
    @SuppressWarnings("unchecked")
    public Object handle(Map<String,Object> payload,LoginUser user) {
        String action=Objects.toString(payload.get("_current_action"),"");
        if("config.listBanner".equals(action)) return site.banners();
        if("config.getTimeSlots".equals(action)) return Map.of("timeSlots",site.rules().publicView().get("timeSlots"));
        if("config.getCampusList".equals(action)) return Map.of("campusList",site.campuses().get("items"));
        // 统一从白名单清洗后的 CMS site 投影获取站点信息，避免直接暴露库中内部配置项
        Map<String,Object> config=(Map<String,Object>)cms.site().get("config");
        if("about.summary".equals(action)) {
            var items=(List<Map<String,Object>>)site.campuses().get("items");
            // 无已发布校区时返回空 Map 兜底，有校区时取排序首条并经 CampusHandler.legacy 补全驼峰兼容字段
            Map<String,Object> campus=items.isEmpty()?Map.of():CampusHandler.legacy(site.campus(items.get(0).get("campus_id").toString()));
            return Map.of("campus",campus,"appName",config.getOrDefault("site_name",""),"aboutConfig",Map.of());
        }
        Map<String,Object> result=new HashMap<>(config);
        // 同步输出驼峰版隐私协议与用户协议键名，兼容旧小程序端直接读取 config.privacyPolicy / userAgreement
        result.put("privacyPolicy",config.getOrDefault("privacy_policy",""));result.put("userAgreement",config.getOrDefault("user_agreement",""));
        // 仅 getBasicConfig 额外合入预约开放天数、审核开关与时段配置，减少 summary 场景对预约规则配置的强依赖
        if("config.getBasicConfig".equals(action)) result.putAll(site.rules().publicView());
        return result;
    }
}
