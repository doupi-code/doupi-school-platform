package com.doupi.recruit.handler.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.alibaba.fastjson2.JSON;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitConfig;
import com.doupi.recruit.domain.DoupiRecruitTeacherBinding;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.IDoupiRecruitConfigService;
import com.doupi.recruit.service.IDoupiRecruitTeacherBindingService;

/**
 * 教师微信绑定业务处理器。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（微信网关 Action 处理器实现类，继承 {@link AbstractWxActionHandler} 并以 {@code @Component} 注册至 Spring 容器）</p>
 * <p>核心职责与功能定位：承接教师端“招生主管列表查询”“绑定申请提交”“绑定状态查询”四类网关指令，
 * 负责读取招生主管配置列表及教师-招生主管绑定关系记录的写入与查询。</p>
 * <p>依赖组件：
 * <ul>
 *   <li>父类与协议底座：{@link AbstractWxActionHandler}（提供 {@code getSafeString} 弱类型载荷读取）、{@link LoginUser}；</li>
 *   <li>业务服务：{@link IDoupiRecruitConfigService}（读取 {@code directors_list} 配置）、{@link IDoupiRecruitTeacherBindingService}（读写教师绑定记录）；</li>
 *   <li>第三方/公共工具：Fastjson2 {@link JSON}、{@link StringUtils}、Spring {@link Component} / {@link Autowired}。</li>
 * </ul>
 * </p>
 * <p>业务定位与适用场景：服务招生小程序旧版教师绑定流程（当前在网关控制器 {@code DoupiWxDispatcherController} 中，
 * {@code binding.submitBindRequest}、{@code binding.getMyBindRequestStatus}、{@code binding.status} 已被列入
 * {@code DISABLED_ACTIONS} 拦截返回 {@code 503} 等待新版微信身份验证服务接入，{@code binding.listDirectors} 需登录后调用）。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>上游调用方：
 *     {@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
 *     经 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#getHandler(String)} 路由分发调用；
 *     启动阶段由 {@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)} 采集 {@link #getActions()} 注册路由。</li>
 *   <li>下游依赖：
 *     {@link IDoupiRecruitConfigService#selectConfigByKey(String)}（实现类 {@code DoupiRecruitConfigServiceImpl} → {@code DoupiRecruitConfigMapper} → {@code doupi_recruit_config}）、
 *     {@link IDoupiRecruitTeacherBindingService#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)} 与
 *     {@link IDoupiRecruitTeacherBindingService#selectDoupiRecruitTeacherBindingByTeacherId(String)}
 *     （实现类 {@code DoupiRecruitTeacherBindingServiceImpl} → {@code DoupiRecruitTeacherBindingMapper} → {@code doupi_recruit_teacher_binding}）。</li>
 * </ul>
 *
 * @author doupi
 */
@Component
public class BindingHandler extends AbstractWxActionHandler
{
    /** 招生配置服务，用于查询键为 {@code directors_list} 的招生主管 JSON 配置 */
    @Autowired
    private IDoupiRecruitConfigService configService;

    /** 教师招生绑定关系服务，用于落库绑定记录及按教师编号查询最新绑定状态 */
    @Autowired
    private IDoupiRecruitTeacherBindingService bindingService;

    /**
     * 声明本处理器支持的网关 Action 路由标识列表。
     *
     * <p>核心逻辑：按固定列表返回教师绑定域的 4 个指令名，供网关注册表建立路由索引。</p>
     * <p>事务与校验说明：无 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated} 注解，纯元数据声明。</p>
     * <p>边界与异常说明：返回固定长度的 {@link List}，不为 {@code null}，不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.handler.WxActionHandlerRegistry#registerHandlers(List)}（应用启动注入所有 {@code WxActionHandler} 时调用）。</li>
     *   <li>内部依赖：调用 {@link Arrays#asList(Object[])}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：各指令字符串作为 Key 存入网关路由映射表，指向当前 {@code BindingHandler} 单例。</li>
     * </ul>
     *
     * @return 包含 {@code binding.listDirectors}、{@code binding.submitBindRequest}、{@code binding.getMyBindRequestStatus}、{@code binding.status} 的列表
     */
    @Override
    public List<String> getActions()
    {
        return Arrays.asList("binding.listDirectors", "binding.submitBindRequest", "binding.getMyBindRequestStatus", "binding.status");
    }

    /**
     * 声明本处理器自身是否强制要求登录鉴权。
     *
     * <p>核心逻辑：处理器层面返回 {@code false}；但在实际 HTTP 网关入口 {@code DoupiWxDispatcherController} 中，
     * 因本处理器声明的 Action 均不在 {@code PUBLIC_ACTIONS} 白名单内，网关仍会强制拦截未登录访问或命中 {@code DISABLED_ACTIONS} 返回 503。</p>
     * <p>事务与校验说明：无事务、权限或参数校验注解。</p>
     * <p>边界与异常说明：恒返回 {@code false}，无入参、不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}（仅当动作未提前被下线/停用集合拦截且位于 {@code PUBLIC_ACTIONS} 时参考此值）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：无数据表或外部接口交互。</li>
     *   <li>返回流向：返回 {@code false} 参与网关鉴权门禁判定。</li>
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
     * 分发执行教师绑定相关的业务指令。
     *
     * <p>核心逻辑：
     * <ol>
     *   <li>读取网关注入的 {@code _current_action} 确定分支指令；</li>
     *   <li>当为 {@code binding.listDirectors}（忽略大小写）时，查询配置键 {@code directors_list} 并反序列化为列表，封装 {@code {"list": directors}}；</li>
     *   <li>当为 {@code binding.submitBindRequest}（忽略大小写）时，从载荷提取教师及主管信息（缺失时填充默认占位值），将状态置为 {@code APPROVED} 后插入绑定表并返回 {@code {"success": true}}；</li>
     *   <li>其余分支（{@code binding.getMyBindRequestStatus} / {@code binding.status}）按 {@code teacherId} 查询最新一条绑定记录，返回 {@code {"binding": b, "isBound": boolean}}。</li>
     * </ol>
     * </p>
     * <p>事务与校验说明：本方法未标注 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}；
     * 认证、停用拦截与异常捕获由上游 {@code DoupiWxDispatcherController} 统一处理。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code cfg} 为空或 {@code configValue} 非合法 JSON 数组时，捕获解析异常并静默降级返回空列表，避免配置格式异常导致接口 500；</li>
     *   <li>{@code payload} 缺失字段时通过 {@code getSafeString} 兜底默认值，{@code loginUser} 在本方法中未被直接读取（允许为 {@code null}）；</li>
     *   <li>若底层数据库写入或查询失败，将抛出 {@code DataAccessException} 由网关控制器统一转为 503。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@link com.doupi.recruit.controller.DoupiWxDispatcherController#execute(Map, String)}
     *     （对应 {@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher}，其中提交与状态查询动作在网关现已被 {@code DISABLED_ACTIONS} 拦截）。</li>
     *   <li>内部依赖：父类 {@link #getSafeString(Map, String)} / {@link #getSafeString(Map, String, String)}、{@link StringUtils#isNotEmpty(String)}、{@link JSON#parseObject(String, Class)}。</li>
     *   <li>下游交互：
     *     <ul>
     *       <li>{@link IDoupiRecruitConfigService#selectConfigByKey(String)} → {@code DoupiRecruitConfigMapper.selectDoupiRecruitConfigByKey} → 表 {@code doupi_recruit_config}；</li>
     *       <li>{@link IDoupiRecruitTeacherBindingService#insertDoupiRecruitTeacherBinding(DoupiRecruitTeacherBinding)} → {@code DoupiRecruitTeacherBindingMapper.insertDoupiRecruitTeacherBinding} → 表 {@code doupi_recruit_teacher_binding}；</li>
     *       <li>{@link IDoupiRecruitTeacherBindingService#selectDoupiRecruitTeacherBindingByTeacherId(String)} → {@code DoupiRecruitTeacherBindingMapper.selectDoupiRecruitTeacherBindingByTeacherId} → 表 {@code doupi_recruit_teacher_binding}。</li>
     *     </ul>
     *   </li>
     *   <li>返回流向：返回结果 {@link Map} 交由网关控制器封装进响应 {@code data} 字段返回给客户端。</li>
     * </ul>
     *
     * @param payload 网关清洗并注入 {@code _current_action} 后的请求参数 Map（可能包含 {@code teacherId}、{@code teacherName}、{@code teacherPhone}、{@code directorId}、{@code directorName}）
     * @param loginUser 当前服务端会话主体（公开或免鉴权直调场景可能为 {@code null}，本方法内部不依赖该参数）
     * @return 对应 Action 的业务响应 {@link Map}（列表包装、提交成功标识或绑定详情与 {@code isBound} 布尔标识）
     * @throws Exception 下游数据库访问异常或运行时异常（统一交由网关异常处理器收口）
     */
    @Override
    public Object handle(Map<String, Object> payload, LoginUser loginUser) throws Exception
    {
        // 读取网关注入的可信指令名（客户端原始 _* 字段已被控制器剥离），用于多动作分发
        String action = getSafeString(payload, "_current_action");

        if ("binding.listDirectors".equalsIgnoreCase(action))
        {
            DoupiRecruitConfig cfg = configService.selectConfigByKey("directors_list");
            List<Map<String, Object>> directors = new ArrayList<>();
            if (cfg != null && StringUtils.isNotEmpty(cfg.getConfigValue()))
            {
                try
                {
                    directors = JSON.parseObject(cfg.getConfigValue(), List.class);
                }
                // 配置值若在后台被误填为非 JSON 数组，静默回退为空列表以保证前端页面可降级渲染
                catch (Exception ignored) {}
            }
            Map<String, Object> res = new HashMap<>();
            res.put("list", directors);
            return res;
        }
        else if ("binding.submitBindRequest".equalsIgnoreCase(action))
        {
            DoupiRecruitTeacherBinding b = new DoupiRecruitTeacherBinding();
            // 兼容旧版前端演示/缺省入参，缺失时使用固定占位默认值防止非空约束报错
            b.setTeacherId(getSafeString(payload, "teacherId", "T001"));
            b.setTeacherName(getSafeString(payload, "teacherName", "教师"));
            b.setTeacherPhone(getSafeString(payload, "teacherPhone", "13800000000"));
            b.setDirectorId(getSafeString(payload, "directorId", "DIR01"));
            b.setDirectorName(getSafeString(payload, "directorName", "招生主管"));
            // 旧版绑定申请流程默认直接置为已通过状态（该 Action 现已由网关 DISABLED_ACTIONS 拦截待新认证接入）
            b.setStatus("APPROVED");
            bindingService.insertDoupiRecruitTeacherBinding(b);
            Map<String, Object> res = new HashMap<>();
            res.put("success", true);
            return res;
        }
        else // binding.getMyBindRequestStatus / binding.status
        {
            // 未传 teacherId 时沿用与提交分支一致的默认教师编码进行兜底查询
            String teacherId = getSafeString(payload, "teacherId", "T001");
            DoupiRecruitTeacherBinding b = bindingService.selectDoupiRecruitTeacherBindingByTeacherId(teacherId);
            Map<String, Object> res = new HashMap<>();
            res.put("binding", b);
            // 仅当存在绑定记录且审批状态明确为 APPROVED 时才认定为已绑定生效
            res.put("isBound", b != null && "APPROVED".equalsIgnoreCase(b.getStatus()));
            return res;
        }
    }
}
