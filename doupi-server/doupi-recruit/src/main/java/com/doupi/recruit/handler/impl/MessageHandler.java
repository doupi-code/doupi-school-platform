package com.doupi.recruit.handler.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 消息通知列表与未读数处理器。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信网关 Action 处理器实现类，继承 {@link AbstractWxActionHandler} 并注册为 Spring {@code @Component}）</p>
 * <p>核心职责与功能定位：基于访校预约单状态实时聚合生成站内通知消息（包括核销完成、审核通过、已取消与待确认提示），
 * 对外提供消息数量统计（{@code message.count}）与通知列表查询（{@code message.list}）两类接口能力。</p>
 * <p>依赖组件：
 * <ul>
 *   <li>业务服务：{@link IDoupiRecruitAppointmentService}（按数据范围与手机号/OpenID 条件查询预约记录）；</li>
 *   <li>领域实体：{@link DoupiRecruitAppointment}；</li>
 *   <li>网关底座与工具：{@link AbstractWxActionHandler}、{@link LoginUser}、{@link StringUtils}、Spring {@link Component} / {@link Autowired}。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：承接个人消息中心红点计数与消息流展示；
 * 在网关控制器 {@code DoupiWxDispatcherController} 中，{@code message.list} 与 {@code message.count} 均不在 {@code PUBLIC_ACTIONS} 中
 * 且位于 {@code PERSONAL_ACTIONS} 集合内，因此网关会强制要求员工登录并从当前已认证账号覆盖注入手机号，防止传入他人手机号或 {@code openid} 越权查单。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
 *     经 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#getHandler(String)} 路由分发调用；
 *     启动阶段由 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)} 采集 {@link #getActions()} 注册路由。</li>
 *   <li>下游依赖：
 *     {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)}
 *     （实现类 {@code DoupiRecruitAppointmentServiceImpl} → {@code RecruitLegacyWriteService.readScope("recruit:appointment:list")} +
 *     {@code DoupiRecruitAppointmentMapper.selectDoupiRecruitAppointmentList} → 表 {@code doupi_recruit_appointment} 与 {@code recruit_campus_scope}）。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class MessageHandler extends AbstractWxActionHandler
{
    /** 访校预约业务服务，用于按手机号或 OpenID 查询关联的预约状态记录 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /**
     * 声明本处理器支持的消息通知相关 Action 路由标识列表。
     *
     * <p>核心逻辑：返回消息列表与消息未读数两个 Action 名称供网关路由注册。</p>
     * <p>事务与校验说明：无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解。</p>
     * <p>边界与异常说明：返回固定长度列表，不为 {@code null}，不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（应用启动自动装配时调用）。</li>
     *   <li>内部依赖：调用 {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：将 {@code message.list} 与 {@code message.count} 注册进网关处理器映射表。</li>
     * </ul>
     *
     * @return 包含 {@code message.list}、{@code message.count} 的列表
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("message.list", "message.count");
    }

    /**
     * 声明本处理器自身是否要求认证。
     *
     * <p>核心逻辑：处理器返回 {@code false}；但在网关 {@code DoupiWxDispatcherController} 中，
     * 由于 {@code message.list} 和 {@code message.count} 均未加入 {@code PUBLIC_ACTIONS} 且属于 {@code PERSONAL_ACTIONS}，
     * 网关层仍会强制要求有效员工会话并覆写核验手机号。</p>
     * <p>事务与校验说明：无事务、权限及参数校验注解。</p>
     * <p>边界与异常说明：恒返回 {@code false}，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：参与网关双层安全门禁判定（因不在 {@code PUBLIC_ACTIONS} 内，最终仍需登录认证）。</li>
     * </ul>
     *
     * @return 固定返回 {@code false}
     */
    @Override
    public boolean isAuthRequired()
    {
        return false;
    }

    /**
     * 根据当前用户手机号或 OpenID 查询访校预约状态并组装消息数或消息通知列表。
     *
     * <p>核心逻辑：
     * <ol>
     *   <li>从 {@code payload} 提取 {@code _current_action}、{@code phone}（为空则回退读取 {@code parentPhone}）及 {@code openid}；</li>
     *   <li>若手机号与 {@code openid} 均为空，且 {@code loginUser} 及其内部用户对象非空，则回退读取登录用户手机号；</li>
     *   <li>构建 {@link DoupiRecruitAppointment} 查询条件对象（仅设置非空的 {@code parentPhone} 与 {@code openid}）；</li>
     *   <li>若为 {@code message.count}（忽略大小写），在存在有效过滤条件时查询预约列表并统计条数，返回 {@code {"unreadCount": count}}；</li>
     *   <li>否则为 {@code message.list}，遍历预约记录按状态（{@code VERIFIED} / {@code APPROVED} / {@code CANCELLED} / 其他）映射标题与文案，
     *       最终返回 {@code {"list": msgs, "unreadCount": msgs.size()}}。</li>
     * </ol>
     * </p>
     * <p>事务与校验说明：本方法未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 下游 {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} 会通过
     * {@code RecruitLegacyWriteService.readScope("recruit:appointment:list")} 校验员工数据范围权限。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>若 {@code phone} 与 {@code openid} 均为空，跳过数据库查询直接返回 0 条结果，避免无条件全表扫描；</li>
     *   <li>在经过网关 {@code DoupiWxDispatcherController} 调度时，{@code openid} 已被剥离且 {@code phone}/{@code parentPhone} 已被登录账号手机号强制覆写；</li>
     *   <li>当预约记录的 {@code verifyTime} 为 {@code null} 时使用 {@code visitDate} 兜底展示核销日期，{@code createTime} 为 {@code null} 时展示 {@code "刚刚"}；</li>
     *   <li>若当前登录员工无 {@code recruit:appointment:list} 权限，下游 {@code readScope} 抛出 403 {@code ServiceException} 并由网关统一映射返回。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （对应 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher} 的 {@code message.list}、{@code message.count}）。</li>
     *   <li>内部依赖：父类 {@link #getSafeString(Map, String)}、{@link StringUtils#isEmpty(String)} / {@link StringUtils#isNotEmpty(String)}。</li>
     *   <li>下游交互：
     *     {@link IDoupiRecruitAppointmentService#selectDoupiRecruitAppointmentList(DoupiRecruitAppointment)} →
     *     {@code DoupiRecruitAppointmentServiceImpl}（调用 {@code RecruitLegacyWriteService.readScope("recruit:appointment:list")} 注入数据范围）→
     *     {@code DoupiRecruitAppointmentMapper.selectDoupiRecruitAppointmentList} → MySQL 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
     *   <li>返回流向：返回包含 {@code unreadCount}（及可选 {@code list}）的 {@link Map} 至网关控制器，封装进响应 {@code data} 字段。</li>
     * </ul>
     *
     * @param payload 请求载荷 Map（经网关处理后包含 {@code _current_action} 及强制覆写的 {@code phone}/{@code parentPhone}）
     * @param loginUser 当前服务端会话认证主体（用于手机号兜底提取，可能为 {@code null}）
     * @return {@code message.count} 返回 {@code {"unreadCount": int}}；{@code message.list} 返回 {@code {"list": List<Map>, "unreadCount": int}}
     * @throws Exception 权限不足抛出 {@code ServiceException} 或底层数据访问异常（由网关控制器统一捕获）
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        String action = getSafeString(payload, "_current_action");
        String phone = getSafeString(payload, "phone");
        // 兼容部分旧客户端传 parentPhone 而非 phone 的字段命名习惯
        if (StringUtils.isEmpty(phone)) { phone = getSafeString(payload, "parentPhone"); }
        String openid = getSafeString(payload, "openid");

        // 兜底逻辑：直调或 payload 未携带手机号和 openid 时，从当前登录用户主体提取绑定手机号
        if (StringUtils.isEmpty(phone) && StringUtils.isEmpty(openid) && loginUser != null && loginUser.getUser() != null)
        {
            phone = loginUser.getUser().getPhonenumber();
        }

        DoupiRecruitAppointment q = new DoupiRecruitAppointment();
        if (StringUtils.isNotEmpty(phone)) { q.setParentPhone(phone); }
        if (StringUtils.isNotEmpty(openid)) { q.setOpenid(openid); }

        if ("message.count".equalsIgnoreCase(action))
        {
            int count = 0;
            // 仅在至少存在手机号或 openid 之一时才查库，防止空条件触发全量预约查询
            if (StringUtils.isNotEmpty(phone) || StringUtils.isNotEmpty(openid))
            {
                List<DoupiRecruitAppointment> apps = appointmentService.selectDoupiRecruitAppointmentList(q);
                count = apps != null ? apps.size() : 0;
            }
            Map<String, Object> res = new HashMap<>();
            res.put("unreadCount", count);
            return res;
        }
        else
        {
            List<Map<String, Object>> msgs = new ArrayList<>();
            // 同样阻断无身份过滤条件时的查库操作，确保消息列表只返回归属当前条件的记录
            if (StringUtils.isNotEmpty(phone) || StringUtils.isNotEmpty(openid))
            {
                List<DoupiRecruitAppointment> apps = appointmentService.selectDoupiRecruitAppointmentList(q);
                if (apps != null)
                {
                    for (DoupiRecruitAppointment a : apps)
                    {
                        Map<String, Object> msg = new HashMap<>();
                        msg.put("id", a.getAppointmentId());
                        if ("VERIFIED".equalsIgnoreCase(a.getStatus()))
                        {
                            msg.put("title", "访校核销完成通知");
                            // 历史数据若缺少核销时间戳，回退使用预约到访日期拼接文案避免输出 "null"
                            msg.put("content", "您预约的学生" + a.getStudentName() + "已于" + (a.getVerifyTime() != null ? a.getVerifyTime().toString() : a.getVisitDate()) + "完成现场到校核销。");
                        }
                        else if ("APPROVED".equalsIgnoreCase(a.getStatus()))
                        {
                            msg.put("title", "访校预约审核通过");
                            msg.put("content", "您为学生" + a.getStudentName() + "提交的" + a.getVisitDate() + "访校预约已通过审核，核销凭证码为：" + a.getCheckInCode());
                        }
                        else if ("CANCELLED".equalsIgnoreCase(a.getStatus()))
                        {
                            msg.put("title", "访校预约已取消");
                            msg.put("content", "学生" + a.getStudentName() + "单号" + a.getAppointmentNo() + "的预约已被取消。");
                        }
                        else
                        {
                            // PENDING 等其余未终结状态统一归类为待确认队列通知
                            msg.put("title", "访校预约提交成功");
                            msg.put("content", "您为学生" + a.getStudentName() + "提交的" + a.getVisitDate() + "访校申请已进入待确认队列。");
                        }
                        msg.put("createTime", a.getCreateTime() != null ? a.getCreateTime().toString() : "刚刚");
                        msgs.add(msg);
                    }
                }
            }
            Map<String, Object> res = new HashMap<>();
            res.put("list", msgs);
            res.put("unreadCount", msgs.size());
            return res;
        }
    }
}
