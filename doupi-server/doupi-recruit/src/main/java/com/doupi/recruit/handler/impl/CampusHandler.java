package com.doupi.recruit.handler.impl;
import java.util.*;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.MiniPublicService;
import org.springframework.stereotype.Component;
/**
 * 校区概览与详情统一网关处理器。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信网关 Action 处理器实现类，继承 {@link AbstractWxActionHandler} 并注册为 Spring {@code @Component}）</p>
 * <p>核心职责与功能定位：统一处理校区公开摘要、公开详情及管理端详情查询动作，
 * 委托 {@link MiniPublicService} 查询已发布校区信息，并通过静态适配方法 {@link #legacy(Map)} 补充旧版前端依赖的驼峰字段别名。</p>
 * <p>依赖组件：
 * <ul>
 *   <li>服务层：{@link MiniPublicService}（执行校区 ID 格式校验、发布态过滤与内容清洗）；</li>
 *   <li>协议基类与容器：{@link AbstractWxActionHandler}、{@link LoginUser}、Spring {@link Component} 及 JDK {@link java.util} 集合工具。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：承接小程序/Web 端校区卡片与校区介绍页数据请求；
 * 其中 {@code campus.summary} 与 {@code campus.detail} 在网关白名单 {@code PUBLIC_ACTIONS} 中支持匿名查询，
 * {@code campus.adminDetail} 则受网关 {@code hasAccess} 限制为仅 {@code wx:admin} / {@code wx:teacher} 可访问。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
 *     经 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#getHandler(String)} 路由分发调用；
 *     {@link ConfigHandler#handle(Map, LoginUser)}（处理 {@code about.summary} 时直接复用静态方法 {@link #legacy(Map)}）。</li>
 *   <li>下游依赖：
 *     {@link MiniPublicService#campus(String)} → {@code MiniPublicMapper#campus(String)} → MySQL 表 {@code doupi_recruit_campus}。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class CampusHandler extends AbstractWxActionHandler {
    /** 公开校区与招生配置只读服务（构造器注入，不可变引用） */
    private final MiniPublicService site;
    /**
     * 构造器注入小程序公开信息服务。
     *
     * <p>核心逻辑：保存 {@link MiniPublicService} 实例引用用于后续校区详情查询。</p>
     * <p>事务与校验说明：无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解（Spring 单构造器自动注入）。</p>
     * <p>边界与异常说明：由 Spring 容器保证传入非空 Bean，不抛出受检异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器初始化 {@code CampusHandler} 单例 Bean 时调用。</li>
     *   <li>内部依赖：赋值成员字段 {@link #site}。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：生成就绪的 {@code CampusHandler} 处理器实例并注册到 {@code WxActionHandlerRegistry}。</li>
     * </ul>
     *
     * @param site 小程序公开校区与规则查询服务
     */
    public CampusHandler(MiniPublicService site) {this.site=site;}
    /**
     * 声明本处理器支持的校区相关 Action 路由标识列表。
     *
     * <p>核心逻辑：返回不可变三元素列表，将摘要、公开详情与管理端详情统一收敛到同一处理器。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：返回固定不可变列表，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（启动期注册路由）。</li>
     *   <li>内部依赖：调用 JDK {@link List#of(Object, Object, Object)}。</li>
     *   <li>下游交互：无数据表或外部服务交互。</li>
     *   <li>返回流向：三个 Action 键写入网关路由表，请求命中时均分发到本类 {@link #handle(Map, LoginUser)}。</li>
     * </ul>
     *
     * @return 包含 {@code campus.summary}、{@code campus.detail}、{@code campus.adminDetail} 的不可变列表
     */
    public List<String> getActions() {return List.of("campus.summary","campus.detail","campus.adminDetail");}
    /**
     * 声明本处理器默认是否要求登录认证。
     *
     * <p>核心逻辑：返回 {@code false} 以配合网关 {@code PUBLIC_ACTIONS} 放行 {@code campus.summary} 与 {@code campus.detail} 匿名查询；
     * 而 {@code campus.adminDetail} 因未在 {@code PUBLIC_ACTIONS} 中，仍会在网关层强制校验证书及 {@code wx:admin}/{@code wx:teacher} 角色。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：恒返回 {@code false}，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（双重门禁鉴权阶段）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据表或外部服务交互。</li>
     *   <li>返回流向：与网关 {@code PUBLIC_ACTIONS} 共同决定请求是否需要经过 {@code MiniSessionService} 登录校验。</li>
     * </ul>
     *
     * @return 固定返回 {@code false}
     */
    public boolean isAuthRequired() {return false;}
    /**
     * 处理校区详情查询请求并返回兼容旧版字段格式的校区数据。
     *
     * <p>核心逻辑：
     * <ol>
     *   <li>从 {@code payload} 提取 {@code campusId}（为 {@code null} 时兜底为 {@code "default"}）；</li>
     *   <li>调用 {@link MiniPublicService#campus(String)} 校验校区编号格式并读取已发布的清洗后校区数据；</li>
     *   <li>调用 {@link #legacy(Map)} 补充旧版驼峰字段别名与 {@code published=true} 标识后返回。</li>
     * </ol>
     * </p>
     * <p>事务与校验说明：本方法未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 入参 {@code campusId} 合法性由 {@link MiniPublicService#campus(String)} 正则 {@code [A-Za-z0-9_-]{1,32}} 校验。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code payload} 中未传 {@code campusId} 或值为 {@code null} 时，{@code Objects.toString(..., "default")} 回退查询默认校区；</li>
     *   <li>{@code campusId} 格式非法或对应已发布校区不存在时，{@link MiniPublicService#campus(String)} 抛出 HTTP 404 {@code ServiceException}，由网关控制器统一捕获返回 404；</li>
     *   <li>{@code user} 在公开接口分支下可能为 {@code null}，本方法不访问 {@code user}。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （承接 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 中 {@code campus.summary}、{@code campus.detail}、{@code campus.adminDetail} 请求）。</li>
     *   <li>内部依赖：调用 {@link Objects#toString(Object, String)} 与本类 {@link #legacy(Map)}。</li>
     *   <li>下游交互：{@link MiniPublicService#campus(String)} → {@code MiniPublicMapper.campus(id)} → 表 {@code doupi_recruit_campus}（仅 {@code published=1}）。</li>
     *   <li>返回流向：返回包含蛇形原字段及驼峰兼容字段的校区 {@link Map} 至网关控制器，最终封装进响应 {@code data} 字段。</li>
     * </ul>
     *
     * @param payload 请求载荷 Map（可选字段 {@code campusId}，为 {@code null} 时按 {@code "default"} 查询）
     * @param user 当前登录会话主体（公开动作访问时为 {@code null}）
     * @return 兼容新旧字段命名的已发布校区详情 {@link Map}
     */
    public Object handle(Map<String,Object> payload,LoginUser user) {return legacy(site.campus(Objects.toString(payload.get("campusId"),"default")));}
    /**
     * 为公开校区投影记录补充旧版小程序/前端契约所需的驼峰字段别名与发布状态标记。
     *
     * <p>核心逻辑：浅拷贝输入的蛇形键名行数据，按固定映射表将 {@code campus_id}→{@code campusId}、{@code campus_name}→{@code name}、
     * {@code contact_phone}→{@code contactPhone}、{@code cover_image}→{@code coverImage} 仅在原键存在时追加写入，最后补充 {@code published=true}。</p>
     * <p>事务与校验说明：纯内存静态转换方法，不涉及事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：要求传入非 {@code null} 的 {@code row}（若为 {@code null} 则 {@code new HashMap<>(row)} 抛出 {@code NullPointerException}）；
     * 原 Map 中的已有字段均保留不变，仅做增量别名兼容。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：本类 {@link #handle(Map, LoginUser)} 及同包 {@link ConfigHandler#handle(Map, LoginUser)}（处理 {@code about.summary} 时转换首校区信息）。</li>
     *   <li>内部依赖：构造 {@link HashMap} 并遍历 {@link Map#of} 映射对。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回同时兼容蛇形与驼峰键名的校区信息 {@link Map} 给上游 Handler 组装响应。</li>
     * </ul>
     *
     * @param row {@link MiniPublicService#campus(String)} 返回的清洗后校区字段集合（不可为 {@code null}）
     * @return 保留原始字段并追加旧版驼峰别名与 {@code published=true} 的新 {@link Map}
     */
    static Map<String,Object> legacy(Map<String,Object> row) {
        Map<String,Object> out=new HashMap<>(row);
        // 保留新接口蛇形键的同时叠加旧端消费的驼峰别名，避免双端并行期字段断档
        for(var pair:Map.of("campus_id","campusId","campus_name","name","contact_phone","contactPhone","cover_image","coverImage").entrySet())
            if(row.containsKey(pair.getKey())) out.put(pair.getValue(),row.get(pair.getKey()));
        // MiniPublicMapper.campus 已固定过滤 published=1，此处补齐旧前端判断字段
        out.put("published",true);return out;
    }
}
