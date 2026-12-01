package com.doupi.recruit.handler.impl;
import java.util.*;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.MiniPublicService;
import org.springframework.stereotype.Component;
/**
 * 访校预约元数据处理器
 * <p>
 * 所属模块：doupi-recruit（招生与访校预约模块）<br>
 * 所属分层：Handler（微信/Web 网关动作处理器组件，实现 {@link com.doupi.recruit.handler.WxActionHandler}）<br>
 * 核心职责：响应公开网关指令 {@code appointment.meta}，聚合返回学校访校预约规则（可提前预约天数、是否需要审核、可预约时段及配额）与已发布的校区列表。<br>
 * 依赖组件：{@link AbstractWxActionHandler}（动作处理器基类）、{@link MiniPublicService}（小程序公开配置与校区聚合服务）、{@link LoginUser}（登录用户模型，公开接口允许为 {@code null}）、Spring {@code @Component} 构造器注入。<br>
 * 业务定位与适用场景：面向微信小程序及公开访校预约表单初始化场景，在用户未登录状态下即可一次性获取预约表单所需的全部公共基础配置与可选校区清单。
 * </p>
 * <p>
 * <b>【调用总览】</b>
 * <ul>
 *   <li>上游调用方：Spring 启动时由 {@code WxActionHandlerRegistry#registerHandlers} 注册 {@code "appointment.meta"}；运行时由 {@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}）与 {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}）在 {@code PUBLIC_ACTIONS} 公开白名单放行下直接调用 {@code handle}。</li>
 *   <li>下游依赖：{@link MiniPublicService#rules()}（经 {@code AppointmentRules.parse} 校验配置）与 {@link MiniPublicService#campuses()} &rarr; {@code MiniPublicMapper#config}、{@code MiniPublicMapper#campuses} &rarr; 数据库表 {@code doupi_recruit_config}、{@code doupi_recruit_campus}。</li>
 * </ul>
 * </p>
 *
 * @author doupi
 */
@Component
public class AppointmentMetaHandler extends AbstractWxActionHandler {
    /** 小程序公开内容服务，用于读取预约规则配置与已发布校区列表 */
    private final MiniPublicService site;
    /**
     * 构造访校预约元数据处理器
     * <p>
     * 业务步骤：通过 Spring 构造器注入 {@link MiniPublicService} 实例并保存至不可变成员变量。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无；参数校验：无注解校验（由 Spring 容器保证 Bean 非空）。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：Spring IoC 容器实例化 {@link AppointmentMetaHandler} Bean 时调用。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：完成 Bean 初始化并注入 {@code WxActionHandlerRegistry}。</li>
     * </ul>
     * </p>
     *
     * @param site 小程序公开服务 Bean，不能为 {@code null}
     */
    public AppointmentMetaHandler(MiniPublicService site) {this.site=site;}
    /**
     * 获取当前处理器支持的网关 Action 名称列表
     * <p>
     * 业务步骤：返回不可变单元素列表 {@code ["appointment.meta"]}。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code WxActionHandlerRegistry#registerHandlers(List)}。</li>
     *   <li>内部依赖：{@link List#of(Object)}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：注册至 {@code WxActionHandlerRegistry#handlerMap}。</li>
     * </ul>
     * </p>
     *
     * @return 包含 {@code "appointment.meta"} 的不可变列表
     */
    public List<String> getActions() {return List.of("appointment.meta");}
    /**
     * 声明该处理器是否要求登录认证
     * <p>
     * 业务步骤：返回 {@code false}，配合网关 {@code PUBLIC_ACTIONS} 允许未登录访客或家长拉取预约元数据。
     * </p>
     * <p>
     * 事务：不涉及事务；权限校验：无（公开只读接口）；参数校验：无入参。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#execute} 在认证判断分支中调用。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回 {@code false}，网关跳过登录态与角色检查直接放行。</li>
     * </ul>
     * </p>
     *
     * @return {@code false} 表示公开接口无需登录
     */
    public boolean isAuthRequired() {return false;}
    /**
     * 聚合查询访校预约规则与已发布校区元数据
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link MiniPublicService#rules()} 解析预约基础规则与时段配额，并通过 {@code AppointmentRules#publicView()} 生成公开视图 Map（含 {@code openDaysAhead}、{@code needAudit}、{@code timeSlots}），包装为可变的 {@link HashMap}。</li>
     *   <li>调用 {@link MiniPublicService#campuses()} 获取已发布且经过字段脱敏/媒体 URL 转换的校区数据，从中取出 {@code "items"} 列表写入结果 Map 的 {@code "campusList"} 键。</li>
     *   <li>返回合并后的元数据 Map。</li>
     * </ol>
     * 边界与异常说明：
     * <ul>
     *   <li>{@code payload} 与 {@code user} 在本方法中均未使用，传 {@code null} 也可正常执行。</li>
     *   <li>若数据库中 {@code basic_config} 或 {@code time_slots} 配置缺失、格式错误或时段为空，{@code MiniPublicService#rules()} 内部调用 {@code AppointmentRules.parse} 会直接抛出 HTTP 503 {@code ServiceException}（{@code "学校预约规则尚未正确配置，请联系学校"}），绝不伪造默认名额，异常由 {@code DoupiWxDispatcherController#execute} 捕获并返回 503。</li>
     *   <li>若没有任何已发布校区，{@code campusList} 为空列表而非 {@code null}。</li>
     * </ul>
     * 事务：本方法无 {@code @Transactional}；权限校验：公开只读接口（网关 {@code PUBLIC_ACTIONS} 放行且 {@code isAuthRequired() == false}）；参数校验：无入参依赖（下游 {@code AppointmentRules.parse} 对库内规则配置执行严格校验）。
     * </p>
     * <p>
     * <b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController#dispatch}（{@code POST /api/wx/dispatcher}） / {@code dispatchV1}（{@code POST /api/v1/wx/dispatcher}） &rarr; {@code DoupiWxDispatcherController#execute}。</li>
     *   <li>内部依赖：{@link MiniPublicService#rules()}、{@code AppointmentRules#publicView()}、{@link MiniPublicService#campuses()}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@code MiniPublicService#rules()} &rarr; {@code MiniPublicMapper#config("basic_config")}、{@code MiniPublicMapper#config("time_slots")} &rarr; MySQL 表 {@code doupi_recruit_config} &rarr; {@code AppointmentRules.parse}。</li>
     *       <li>{@code MiniPublicService#campuses()} &rarr; {@code MiniPublicMapper#campuses()} &rarr; MySQL 表 {@code doupi_recruit_campus}（过滤 {@code published = 1}） &rarr; {@code PublicContent.media}/{@code text} 清洗。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回合并后的元数据 Map 给 {@code DoupiWxDispatcherController#execute}，最终封装为小程序网关或 {@code ApiV1Response} JSON 响应。</li>
     * </ul>
     * </p>
     *
     * @param payload 请求载荷 Map（本接口无需业务入参，网关会注入 {@code _current_action}）
     * @param user    当前登录用户信息（公开接口允许为 {@code null}，本方法不使用）
     * @return 包含 {@code openDaysAhead}（Integer）、{@code needAudit}（Boolean）、{@code timeSlots}（List&lt;Map&gt;）及 {@code campusList}（List&lt;Map&gt;）的元数据 Map
     * @throws com.doupi.common.exception.ServiceException 当学校预约规则配置缺失或非法时，由下游 {@code AppointmentRules.parse} 抛出 503 异常
     */
    public Object handle(Map<String,Object> payload,LoginUser user) {
        // 先将不可变的规则视图拷贝为可变 HashMap，再补充已发布校区列表；若规则配置异常会在此处直接抛出 503
        Map<String,Object> result=new HashMap<>(site.rules().publicView());result.put("campusList",site.campuses().get("items"));return result;
    }
}
