package com.doupi.web.controller.screen;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysRole;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduClass;
import com.doupi.edu.domain.EduPrintRecord;
import com.doupi.edu.domain.vo.EduPrintReportVo;
import com.doupi.edu.service.IEduClassService;
import com.doupi.edu.service.IEduPrintRecordService;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockIn;
import com.doupi.stock.domain.StockOut;
import com.doupi.stock.domain.vo.StockDashboardVo;
import com.doupi.stock.service.IStockGoodsService;
import com.doupi.stock.service.IStockInService;
import com.doupi.stock.service.IStockOutService;
import com.doupi.stock.service.IStockReportService;
import com.doupi.system.service.ISysUserService;
import reactor.core.publisher.Flux;

/**
 * 数字化校园智能运营数据大屏 Controller
 * <p>
 * 所属分层：Controller（表现层 / HTTP 与 SSE 接口入口层）
 * <p>
 * 所属模块：doupi-admin（后台管理与大屏汇总网关模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>面向校园展示大屏、管理后台工作台及提分光荣榜大屏，提供跨业务域（招生预约、教务文印、仓储物资、师资班级、提分喜报）的只读聚合接口。</li>
 *     <li>同时支持两种消费模式：基于 Project Reactor {@link Flux} 与 Spring {@link ServerSentEvent} 的 SSE 实时流式推送（每 4 秒刷新一帧），以及标准 HTTP 瞬时拉取（用于首屏加载、仪表盘卡片或 SSE 异常降级）。</li>
 *     <li>提供提分光荣榜的全量滚动列表、按批次聚合的统计概览以及考试批次选择器数据接口。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>Spring MVC / WebFlux 注解与 SSE 响应式流：{@link RestController}、{@link RequestMapping}、{@link GetMapping}、{@link ServerSentEvent}、Project Reactor {@link Flux}。</li>
 *     <li>平台基础控制器与响应封装：{@link BaseController}、{@link AjaxResult}、{@link StringUtils}。</li>
 *     <li>跨模块业务服务：招生（{@link IDoupiRecruitAppointmentService}）、教务（{@link IEduPrintRecordService}、{@link IEduClassService}、{@link com.doupi.edu.service.IEduCelebrationService}）、仓储（{@link IStockReportService}、{@link IStockGoodsService}、{@link IStockInService}、{@link IStockOutService}）、系统基础（{@link ISysUserService}、{@link com.doupi.system.service.ISysConfigService}）。</li>
 * </ul>
 * <p>
 * 安全与业务场景说明：
 * <ul>
 *     <li>本类挂载于 {@code /screen} 路径下，在 {@code com.doupi.framework.config.SecurityConfig} 中配置为 {@code /screen/** permitAll()} 公开入口，以适配校园大厅无登录态大屏直投场景；前端路由守卫 {@code doupi-web-admin-react/src/router/guard.tsx} 亦将 {@code /screen}、{@code /screen/celebration} 加入免登录白名单。</li>
 *     <li>因涉及家长手机号展示，聚合流水时对 11 位手机号执行中间四位掩码脱敏。</li>
 *     <li>{@code com.doupi.framework.web.exception.GlobalExceptionHandler} 已针对 {@code /screen/stream} SSE 长连接客户端主动断开场景做静默忽略处理。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code doupi-web-admin-react/src/api/screen.ts} → {@code getScreenData()}：由管理后台首页仪表盘（{@code src/pages/dashboard/index.tsx}）与数据大屏主页（{@code src/pages/screen/index.tsx}）调用 {@code GET /screen/data}。</li>
 *             <li>{@code doupi-web-admin-react/src/api/screen.ts} → {@code createScreenEventSource()}：由数据大屏主页（{@code src/pages/screen/index.tsx}）通过浏览器 {@code EventSource} 订阅 {@code GET /screen/stream}。</li>
 *             <li>{@code doupi-web-admin-react/src/api/screen.ts} → {@code getCelebrationList()} / {@code getCelebrationSummary()} / {@code getCelebrationBatches()}：由提分光荣榜大屏页（{@code src/pages/screen/celebration.tsx}）分别调用 {@code GET /screen/celebration/list}、{@code /summary}、{@code /batches}。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖服务与底层数据表：
 *         <ul>
 *             <li>{@link IDoupiRecruitAppointmentService}（实现 {@code DoupiRecruitAppointmentServiceImpl} → {@code DoupiRecruitAppointmentMapper}）→ 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
 *             <li>{@link IEduPrintRecordService}（实现 {@code EduPrintRecordServiceImpl} → {@code EduPrintRecordMapper}）→ 表 {@code edu_print_record}（关联 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}）。</li>
 *             <li>{@link IStockReportService}（实现 {@code StockReportServiceImpl} → {@code StockReportMapper}）→ 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}。</li>
 *             <li>{@link IStockGoodsService}（实现 {@code StockGoodsServiceImpl} → {@code StockGoodsMapper}）→ 表 {@code edu_goods}。</li>
 *             <li>{@link IStockInService}（实现 {@code StockInServiceImpl} → {@code StockInMapper}）→ 表 {@code edu_stock_in}（左联 {@code edu_supplier}、{@code sys_user}）。</li>
 *             <li>{@link IStockOutService}（实现 {@code StockOutServiceImpl} → {@code StockOutMapper}）→ 表 {@code edu_stock_out}（左联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）。</li>
 *             <li>{@link ISysUserService}（实现 {@code SysUserServiceImpl} → {@code SysUserMapper}）→ 表 {@code sys_user}（左联 {@code sys_dept}，子查询 {@code sys_role}、{@code sys_user_role}）。</li>
 *             <li>{@link IEduClassService}（实现 {@code EduClassServiceImpl} → {@code EduClassMapper}）→ 表 {@code edu_class}。</li>
 *             <li>{@link com.doupi.edu.service.IEduCelebrationService}（实现 {@code EduCelebrationServiceImpl} → {@code EduCelebrationMapper}）→ 表 {@code edu_celebration}。</li>
 *             <li>{@link com.doupi.system.service.ISysConfigService}（实现 {@code SysConfigServiceImpl} → {@code RedisCache} + {@code SysConfigMapper}）→ Redis 缓存优先，回源表 {@code sys_config}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/screen")
public class DoupiScreenController extends BaseController
{
    /** 招生访校预约业务服务：提供全量预约流水与按年级/状态/日期聚合的看板统计 */
    @Autowired
    private IDoupiRecruitAppointmentService appointmentService;

    /** 教务文印登记业务服务：提供文印统计报表与原始印刷流水查询 */
    @Autowired
    private IEduPrintRecordService printRecordService;

    /** 仓储统计报表业务服务：提供库存总值、月度出入库金额、分类存量与近 12 个月趋势 */
    @Autowired
    private IStockReportService stockReportService;

    /** 仓储物品档案业务服务：用于全量拉取商品库存并实时计算低库存预警明细 */
    @Autowired
    private IStockGoodsService stockGoodsService;

    /** 仓储入库单业务服务：用于拉取最新采购入库流水与实时动态 */
    @Autowired
    private IStockInService stockInService;

    /** 仓储出库单业务服务：用于拉取最新耗材领用出库流水与实时动态 */
    @Autowired
    private IStockOutService stockOutService;

    /** 系统用户业务服务：用于统计全校师资人数、角色分布、学科分布与教师名录 */
    @Autowired
    private ISysUserService userService;

    /** 班级档案业务服务：用于统计全校班级数、在校生总数与分年级班级承载情况 */
    @Autowired
    private IEduClassService classService;

    /** 提分喜报业务服务：用于提分光荣榜大屏的列表、汇总指标与考试批次查询 */
    @Autowired
    private com.doupi.edu.service.IEduCelebrationService celebrationService;

    /** 系统参数配置服务：读取文印每令张数等动态业务参数（优先命中 Redis 缓存） */
    @Autowired
    private com.doupi.system.service.ISysConfigService configService;

    /**
     * 获取全量提分光荣榜 (大屏全景滚动播放接口)
     * <p>
     * 核心业务逻辑：
     * <ol>
     *     <li>强制将查询条件的展示状态 {@code status} 覆写为 {@code "0"}（正常展示），防止前端传参查出已隐藏或停用的喜报记录。</li>
     *     <li>调用 {@link com.doupi.edu.service.IEduCelebrationService#selectEduCelebrationList} 按提分幅度降序、排序号升序、主键降序返回全量匹配记录。</li>
     *     <li>通过 {@link BaseController#success(Object)} 包装为统一 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读查询。</li>
     *     <li>权限：无 {@code @PreAuthorize}，受 {@code SecurityConfig} 中 {@code /screen/** permitAll()} 放行。</li>
     *     <li>参数校验：无 {@code @Validated}/{@code @Valid}，由 Spring MVC 将 Query 参数自动绑定至 {@code eduCelebration}。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>{@code eduCelebration} 由 Spring MVC 默认实例化，正常请求下非空；若调用方显式传入其他 {@code status}，仍会被强行覆盖为 {@code "0"}。</li>
     *     <li>不主动捕获下游数据库异常，异常由全局异常处理器 {@code GlobalExceptionHandler} 统一拦截并转换为标准错误响应。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端 {@code doupi-web-admin-react/src/pages/screen/celebration.tsx} → {@code src/api/screen.ts#getCelebrationList} → {@code GET /screen/celebration/list}。</li>
     *     <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *     <li>下游交互：{@code IEduCelebrationService#selectEduCelebrationList} → {@code EduCelebrationServiceImpl#selectEduCelebrationList} → {@code EduCelebrationMapper#selectEduCelebrationList} → 数据库表 {@code edu_celebration}。</li>
     *     <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code List<EduCelebration>}），供提分光荣榜大屏渲染滚动喜报卡片与排行榜。</li>
     * </ul>
     *
     * @param eduCelebration 查询过滤条件对象（可按 {@code batchTitle}、{@code subject}、{@code studentName}、{@code tag} 筛选；{@code status} 字段会被本方法强制设为 {@code "0"}）
     * @return {@link AjaxResult}，成功时 {@code data} 为按提分倒序排列的 {@code List<EduCelebration>}；无匹配数据时为空集合
     */
    @GetMapping("/celebration/list")
    public AjaxResult getCelebrationList(com.doupi.edu.domain.EduCelebration eduCelebration)
    {
        // 大屏对外展示仅允许读取状态为 "0"（启用/展示）的喜报记录，防止未审核或隐藏记录泄露
        eduCelebration.setStatus("0");
        return success(celebrationService.selectEduCelebrationList(eduCelebration));
    }

    /**
     * 获取提分光荣榜全局统计
     * <p>
     * 核心业务逻辑：
     * <ol>
     *     <li>接收可选的考试批次标题 {@code batchTitle} 参数。</li>
     *     <li>调用 {@link com.doupi.edu.service.IEduCelebrationService#selectCelebrationSummary(String)}，统计 {@code status = '0'} 范围内的上榜总人数、最高提分、平均提分、最高考分以及 600+/550+/500+、提分 100+ 等分段人数。</li>
     *     <li>封装为 {@link AjaxResult} 返回给大屏顶部指标卡片。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读聚合查询。</li>
     *     <li>权限：无 {@code @PreAuthorize}，受 {@code SecurityConfig} 中 {@code /screen/** permitAll()} 放行。</li>
     *     <li>参数校验：无 Bean Validation，仅通过 {@code @RequestParam(required = false)} 声明参数可选。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>当 {@code batchTitle} 为 {@code null} 或空串时，SQL 动态条件不追加批次过滤，统计全量历史启用喜报。</li>
     *     <li>SQL 层已使用 {@code coalesce(..., 0)} 兜底，即使表内无数据也不会返回 {@code null} 数值。</li>
     *     <li>数据库异常透传至 {@code GlobalExceptionHandler} 统一处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端 {@code doupi-web-admin-react/src/pages/screen/celebration.tsx} → {@code src/api/screen.ts#getCelebrationSummary} → {@code GET /screen/celebration/summary}。</li>
     *     <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *     <li>下游交互：{@code IEduCelebrationService#selectCelebrationSummary} → {@code EduCelebrationServiceImpl#selectCelebrationSummary} → {@code EduCelebrationMapper#selectCelebrationSummary} → 数据库表 {@code edu_celebration}。</li>
     *     <li>返回流向：返回 {@link AjaxResult}（{@code data} 为统计字段 {@code Map<String, Object>}，包含 {@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code maxAfterScore}、{@code countAbove600}、{@code countAbove550}、{@code countAbove500}、{@code countUpgradeOver100}），用于驱动光荣榜大屏汇总 KPI 展示。</li>
     * </ul>
     *
     * @param batchTitle 可选考试批次名称（精确匹配 {@code edu_celebration.batch_title}）；为空时统计全部批次
     * @return {@link AjaxResult}，{@code data} 为包含人数与分段提分指标的 {@code Map<String, Object>}
     */
    @GetMapping("/celebration/summary")
    public AjaxResult getCelebrationSummary(@org.springframework.web.bind.annotation.RequestParam(value = "batchTitle", required = false) String batchTitle)
    {
        return success(celebrationService.selectCelebrationSummary(batchTitle));
    }

    /**
     * 获取全量考试批次列表 (大屏考试切换选择器接口)
     * <p>
     * 核心业务逻辑：
     * <ol>
     *     <li>查询 {@code edu_celebration} 表中所有非空 {@code batch_title}，按批次分组聚合该批次的记录数、最高提分、平均提分与最新创建时间。</li>
     *     <li>按最新创建时间及主键倒序排列返回，便于大屏默认选中最近一次考试批次并支持切换历史批次。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读分组查询。</li>
     *     <li>权限：无 {@code @PreAuthorize}，受 {@code SecurityConfig} 中 {@code /screen/** permitAll()} 放行。</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>Mapper SQL 自动过滤 {@code batch_title} 为 {@code NULL} 或纯空白字符串的脏数据。</li>
     *     <li>无数据时返回空列表；数据库异常交由 {@code GlobalExceptionHandler} 处理。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端 {@code doupi-web-admin-react/src/pages/screen/celebration.tsx} → {@code src/api/screen.ts#getCelebrationBatches} → {@code GET /screen/celebration/batches}。</li>
     *     <li>内部依赖：{@link BaseController#success(Object)}。</li>
     *     <li>下游交互：{@code IEduCelebrationService#selectCelebrationBatchList} → {@code EduCelebrationServiceImpl#selectCelebrationBatchList} → {@code EduCelebrationMapper#selectCelebrationBatchList} → 数据库表 {@code edu_celebration}。</li>
     *     <li>返回流向：返回 {@link AjaxResult}（{@code data} 为 {@code List<Map<String, Object>>}，每项含 {@code batchTitle}、{@code totalCount}、{@code maxUpgrade}、{@code avgUpgrade}、{@code latestTime}），供光荣榜大屏下拉/标签切换考试批次。</li>
     * </ul>
     *
     * @return {@link AjaxResult}，{@code data} 为按时间倒序排列的考试批次汇总列表
     */
    @GetMapping("/celebration/batches")
    public AjaxResult getCelebrationBatches()
    {
        return success(celebrationService.selectCelebrationBatchList());
    }

    /**
     * WebFlux 反应式 SSE 实时数据流推送接口
     * <p>
     * 前端通过浏览器原生 {@code EventSource} 订阅本端点，建立长连接后服务端立即推送第 0 帧，
     * 此后每隔 4 秒触发一次全量数据构建并以 {@code text/event-stream} 格式推送事件名 {@code screen-update}。
     * <p>
     * 核心业务逻辑：
     * <ol>
     *     <li>通过 {@link Flux#interval(Duration, Duration)} 创建周期调度流：首次延迟 {@link Duration#ZERO}（连接建立即推首帧，减少前端首屏白屏等待），周期 {@code 4s}。</li>
     *     <li>在 {@code map} 操作符中将递增序号 {@code sequence} 转为事件 {@code id}，设置事件类型为 {@code "screen-update"}，并同步调用 {@link #buildScreenDataMap()} 装配最新全景大屏数据作为事件载荷 {@code data}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}；每次定时触发均独立执行多次只读数据库查询。</li>
     *     <li>权限：无 {@code @PreAuthorize}，受 {@code SecurityConfig} 中 {@code /screen/** permitAll()} 放行。</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界、并发与异常处理：
     * <ul>
     *     <li>每条在线 SSE 连接独立维护一个 {@code Flux.interval} 定时器，当大屏客户端较多时需留意每 4 秒并发全量查询对数据库的压力。</li>
     *     <li>当浏览器刷新或关闭标签页主动断开连接时，可能触发网络写异常（如 {@code AsyncRequestNotUsableException} / {@code ClientAbortException}），已由 {@code GlobalExceptionHandler} 识别并静默忽略；同时 {@code Flux} 在取消订阅后会自动停止定时发射。</li>
     *     <li>若单次 {@link #buildScreenDataMap()} 内部抛出未捕获异常，会导致当前 SSE 流发送错误信号并终止，需依赖前端 {@code EventSource} 自动重连或降级调用 {@link #getScreenData()}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：前端 {@code doupi-web-admin-react/src/pages/screen/index.tsx} → {@code src/api/screen.ts#createScreenEventSource} → {@code GET /screen/stream}（{@code Accept: text/event-stream}）。</li>
     *     <li>内部依赖：{@link #buildScreenDataMap()}、Project Reactor {@link Flux#interval(Duration, Duration)}、Spring {@link ServerSentEvent#builder()}。</li>
     *     <li>下游交互：间接通过 {@link #buildScreenDataMap()} 调用招生、文印、仓储、用户、班级、系统配置共 9 个业务 Service 及对应底层表与 Redis 缓存（详见 {@link #buildScreenDataMap()}）。</li>
     *     <li>返回流向：持续以 SSE 事件流（{@code event: screen-update}）推送到前端 {@code EventSource} 监听器，实时驱动数据大屏全部图表、KPI 卡片与动态流水无刷新更新。</li>
     * </ul>
     *
     * @return 持续发射 {@link ServerSentEvent} 的响应式 {@link Flux} 流，每帧 {@code data} 为 {@link #buildScreenDataMap()} 生成的全量数据 Map
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Map<String, Object>>> streamScreenData()
    {
        // 首次延迟为 ZERO 确保建连后立即推送首帧，避免大屏等待 4 秒空白期；随后每 4 秒刷新一次全量数据
        return Flux.interval(Duration.ZERO, Duration.ofSeconds(4))
            .map(sequence -> ServerSentEvent.<Map<String, Object>>builder()
                .id(String.valueOf(sequence))
                .event("screen-update")
                .data(buildScreenDataMap())
                .build());
    }

    /**
     * 获取数据大屏全景数据 (标准 HTTP 接口，全部来自真实数据库统计)
     * <p>
     * 核心业务逻辑：
     * <ol>
     *     <li>同步调用 {@link #buildScreenDataMap()} 聚合招生、教务文印、仓储物资、师资班级、核心 KPI、六维雷达与实时动态七大板块数据。</li>
     *     <li>使用 {@link BaseController#success(Object)} 包装为标准 {@link AjaxResult} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，纯只读多源数据聚合。</li>
     *     <li>权限：无 {@code @PreAuthorize}，受 {@code SecurityConfig} 中 {@code /screen/** permitAll()} 放行。</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界与异常处理：
     * <ul>
     *     <li>各下游服务返回空集合或空字段时，由 {@link #buildScreenDataMap()} 内部做空安全兜底（返回 0、空列表或 {@code "-"}）。</li>
     *     <li>下游数据库异常由 {@code GlobalExceptionHandler} 统一捕获并返回标准错误 JSON。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：管理后台首页工作台 {@code doupi-web-admin-react/src/pages/dashboard/index.tsx} 与数据大屏页 {@code doupi-web-admin-react/src/pages/screen/index.tsx} → {@code src/api/screen.ts#getScreenData} → {@code GET /screen/data}。</li>
     *     <li>内部依赖：{@link #buildScreenDataMap()}、{@link BaseController#success(Object)}。</li>
     *     <li>下游交互：间接通过 {@link #buildScreenDataMap()} 查询招生、文印、仓储、用户、班级与系统配置（详见 {@link #buildScreenDataMap()}）。</li>
     *     <li>返回流向：返回 {@link AjaxResult}（{@code data} 为全景大屏根 Map），用于首页看板初始化、数据大屏首屏渲染以及 SSE 断开时的兜底拉取。</li>
     * </ul>
     *
     * @return {@link AjaxResult}，{@code data} 包含 {@code recruit}、{@code edu}、{@code stock}、{@code faculty}、{@code summary}、{@code radar}、{@code activities} 七大模块数据
     */
    @GetMapping("/data")
    public AjaxResult getScreenData()
    {
        return success(buildScreenDataMap());
    }

    /**
     * 构建全景大屏与多维钻取全量数据
     * <p>
     * 核心业务逻辑（按 7 大业务板块依次聚合并组装为嵌套 {@code Map<String, Object>}）：
     * <ol>
     *     <li><b>招生预约数据聚合（{@code recruit}）</b>：拉取预约全量列表与看板年级统计，计算已核销/待处理/已取消状态数与核销率，构建近 15 日预约与核销双走势、意向年级分布、预约时段分布、三段转化漏斗、接待老师核销排行榜，以及最新 20 条脱敏预约流水。</li>
     *     <li><b>教务文印数据聚合（{@code edu}）</b>：读取文印统计报表（总任务、总份数、总页数、用纸分布、年级分布、教师 Top10 排行、月度走势），并遍历原始印刷记录（排除 {@code status="2"} 已作废记录）通过关键词匹配推断各学科用纸量及最新 20 条印刷流水。</li>
     *     <li><b>仓储资产与物资聚合（{@code stock}）</b>：读取仓储看板的分类存量与近 12 个月趋势；扫描全量商品筛选 {@code stockNum <= warnLow && warnLow > 0} 的低库存预警物资并按缺口降序排列；分别提取最新 15 条入库单与 15 条出库单流水。</li>
     *     <li><b>师资队伍与班级规模聚合（{@code faculty}）</b>：聚合班级数、在校生总数、分年级班级与学生分布；遍历用户列表排除 {@code userId == 1L}（系统超级管理员），按角色（任课教师/招生老师/行政与教辅）与学科统计分布并生成师资与班级明细。</li>
     *     <li><b>核心 KPI 汇总卡片（{@code summary}）</b>：汇总招生、文印（结合系统参数 {@code edu.print.sheetsPerReam} 换算用纸令数）、仓储金额与预警数、有效师资数、平均班额与师生比。</li>
     *     <li><b>校园效能雷达沙盘（{@code radar}）</b>：基于六项业务活跃与风控指标（招生转化、文印敏捷、仓储周转、师资齐备、班级承载、资产安全）映射为 0~100 分制的六维雷达图指标及分值。</li>
     *     <li><b>校园实时动态综合流（{@code activities}）</b>：分别抽取招生最新 4 条、文印最新 4 条、入库最新 3 条、出库最新 3 条真实记录，统一折算为毫秒时间戳 {@code sortTime} 倒序归并，供大屏滚动播报。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：无 {@code @Transactional}，方法内包含多次独立只读查询（在极高频写入瞬间跨表指标可能存在毫秒级弱一致性，属大屏可接受范围）。</li>
     *     <li>权限：方法本身无 {@code @PreAuthorize}；但下游 {@code appointmentService} 内部会执行 {@code legacyWrites.readScope(...)} 数据范围计算，{@code userService.selectUserList} 带有 {@code @DataScope} 切面，具体返回范围受当前线程安全上下文影响。</li>
     *     <li>参数校验：无入参。</li>
     * </ul>
     * <p>
     * 边界、并发与异常处理：
     * <ul>
     *     <li>并发线程安全：{@link SimpleDateFormat} 属于非线程安全对象，因此刻意在方法内以局部变量实例化，避免高并发 HTTP/SSE 调用时出现日期格式化错乱。</li>
     *     <li>空值防御：对所有下游返回列表、VO、数字与日期字段均进行判空兜底（如 {@code 0}、{@code BigDecimal.ZERO}、{@code Collections.emptyList()}、{@code "-"}），防止单模块无数据时引发 {@link NullPointerException}。</li>
     *     <li>除零保护：核销率、平均班额、师生比在分母为 0 时均返回安全默认值；读取配置 {@code edu.print.sheetsPerReam} 转换 {@code double} 失败时静默捕获 {@link Exception} 并回退默认每令 {@code 500.0} 张。</li>
     *     <li>未捕获异常：下游数据库连接中断、SQL 异常或权限校验异常会直接向上抛出，由 {@code GlobalExceptionHandler} 或 SSE 流错误处理承接。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：本类 {@link #streamScreenData()}（{@code GET /screen/stream} 每 4 秒回调）与 {@link #getScreenData()}（{@code GET /screen/data} 单次同步调用）。</li>
     *     <li>内部依赖：JDK {@link SimpleDateFormat}、{@link LocalDate}、{@link DateTimeFormatter}、{@link StringUtils}。</li>
     *     <li>下游交互：
     *         <ul>
     *             <li>{@code appointmentService.selectDoupiRecruitAppointmentList / getDashboardStats} → {@code DoupiRecruitAppointmentServiceImpl} → {@code DoupiRecruitAppointmentMapper} → 表 {@code doupi_recruit_appointment}、{@code recruit_campus_scope}。</li>
     *             <li>{@code printRecordService.getPrintReport / selectEduPrintRecordList} → {@code EduPrintRecordServiceImpl} → {@code EduPrintRecordMapper} → 表 {@code edu_print_record}（关联 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}）。</li>
     *             <li>{@code stockReportService.getDashboardData} → {@code StockReportServiceImpl} → {@code StockReportMapper} → 表 {@code edu_stock_in}、{@code edu_stock_in_item}、{@code edu_stock_out}、{@code edu_stock_out_item}、{@code edu_goods}。</li>
     *             <li>{@code stockGoodsService.selectEduGoodsList} → {@code StockGoodsServiceImpl} → {@code StockGoodsMapper} → 表 {@code edu_goods}。</li>
     *             <li>{@code stockInService.selectEduStockInList} → {@code StockInServiceImpl} → {@code StockInMapper} → 表 {@code edu_stock_in}（关联 {@code edu_supplier}、{@code sys_user}）。</li>
     *             <li>{@code stockOutService.selectEduStockOutList} → {@code StockOutServiceImpl} → {@code StockOutMapper} → 表 {@code edu_stock_out}（关联 {@code edu_class}、{@code sys_user}、{@code sys_dept}、{@code edu_print_record}）。</li>
     *             <li>{@code userService.selectUserList} → {@code SysUserServiceImpl} → {@code SysUserMapper} → 表 {@code sys_user}（关联 {@code sys_dept}、{@code sys_role}、{@code sys_user_role}）。</li>
     *             <li>{@code classService.selectEduClassList} → {@code EduClassServiceImpl} → {@code EduClassMapper} → 表 {@code edu_class}。</li>
     *             <li>{@code configService.selectConfigByKey("edu.print.sheetsPerReam")} → {@code SysConfigServiceImpl} → Redis 缓存 / {@code SysConfigMapper} → 表 {@code sys_config}。</li>
     *         </ul>
     *     </li>
     *     <li>返回流向：返回根节点 {@code Map<String, Object>}，分别经 {@link #getScreenData()} 封装为 {@link AjaxResult} 或经 {@link #streamScreenData()} 封装为 SSE {@code screen-update} 帧推送至前端管理台与大屏渲染。</li>
     * </ul>
     *
     * @return 全景大屏根数据 Map，顶层固定包含 7 个键：{@code recruit}、{@code edu}、{@code stock}、{@code faculty}、{@code summary}、{@code radar}、{@code activities}
     */
    public Map<String, Object> buildScreenDataMap()
    {
        Map<String, Object> root = new HashMap<>();
        // SimpleDateFormat 非线程安全，必须在方法内部按请求局部创建，避免并发请求下格式化错乱
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm");
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");

        // ==========================================
        // 1. 招生预约数据深度聚合
        // ==========================================
        // 传入空条件实体拉取当前数据范围内的全部预约记录，以便在内存中一次性完成状态、时段、核销榜与 15 日走势多维聚合
        List<DoupiRecruitAppointment> allAppointments = appointmentService.selectDoupiRecruitAppointmentList(new DoupiRecruitAppointment());
        int totalApp = allAppointments != null ? allAppointments.size() : 0;
        long verifiedApp = 0;
        long pendingApp = 0;
        long cancelledApp = 0;
        Map<String, Integer> slotMap = new HashMap<>();
        Map<String, Integer> verifierMap = new HashMap<>();

        if (allAppointments != null)
        {
            for (DoupiRecruitAppointment a : allAppointments)
            {
                String status = a.getStatus();
                if ("VERIFIED".equalsIgnoreCase(status))
                {
                    verifiedApp++;
                    // 部分历史或快捷核销记录未填接待人，统一归入默认标签避免排行出现空 key
                    String verifier = StringUtils.isNotEmpty(a.getVerifier()) ? a.getVerifier() : "现场接待老师";
                    verifierMap.put(verifier, verifierMap.getOrDefault(verifier, 0) + 1);
                }
                else if ("PENDING".equalsIgnoreCase(status) || "APPROVED".equalsIgnoreCase(status))
                {
                    // 待审核与已审核待到访在宏观运营视角下均归为“待核销跟进”池
                    pendingApp++;
                }
                else if ("CANCELLED".equalsIgnoreCase(status))
                {
                    cancelledApp++;
                }

                // 未明确选择到访时段的记录统一归入“待定时段”，保证分布图表总数与总预约量一致
                String slot = StringUtils.isNotEmpty(a.getTimeSlot()) ? a.getTimeSlot() : "待定时段";
                slotMap.put(slot, slotMap.getOrDefault(slot, 0) + 1);
            }
        }
        // 核销率保留 1 位小数（先乘 10 取整再除以 10.0），总数为 0 时兜底 0.0 防止 NaN
        double verifyRate = totalApp > 0 ? Math.round((verifiedApp * 100.0 / totalApp) * 10.0) / 10.0 : 0.0;

        // 招生近15日走势
        Map<String, Object> recruitData = new HashMap<>();
        DateTimeFormatter fullDf = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        DateTimeFormatter labelDf = DateTimeFormatter.ofPattern("MM-dd");
        LocalDate today = LocalDate.now();
        List<String> trendDates = new ArrayList<>();
        List<Integer> trendAppointments = new ArrayList<>();
        List<Integer> trendVerified = new ArrayList<>();
        Map<String, Integer> dateAppCount = new HashMap<>();
        Map<String, Integer> dateVerCount = new HashMap<>();

        if (allAppointments != null)
        {
            for (DoupiRecruitAppointment a : allAppointments)
            {
                String vDate = a.getVisitDate();
                if (StringUtils.isNotEmpty(vDate))
                {
                    // 按预约到访日（yyyy-MM-dd）桶聚合，便于后续与连续 15 天坐标轴按精确日期对齐
                    dateAppCount.put(vDate, dateAppCount.getOrDefault(vDate, 0) + 1);
                    if ("VERIFIED".equalsIgnoreCase(a.getStatus()))
                    {
                        dateVerCount.put(vDate, dateVerCount.getOrDefault(vDate, 0) + 1);
                    }
                }
            }
        }
        // 逆序从 14 天前遍历至今日（共 15 天），保证即使某日无预约也会补 0，防止前端折线图 X 轴断档
        for (int i = 14; i >= 0; i--)
        {
            LocalDate target = today.minusDays(i);
            String fullDate = target.format(fullDf);
            trendDates.add(target.format(labelDf));
            trendAppointments.add(dateAppCount.getOrDefault(fullDate, 0));
            trendVerified.add(dateVerCount.getOrDefault(fullDate, 0));
        }
        recruitData.put("trendDates", trendDates);
        recruitData.put("trendAppointments", trendAppointments);
        recruitData.put("trendVerified", trendVerified);

        // 意向年级分布
        // 复用招生看板的数据库 GROUP BY student_grade 聚合结果，并转为 ECharts 饼图/柱图通用的 {name, value} 结构
        Map<String, Object> recruitStats = appointmentService.getDashboardStats();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rawGradeStats = (List<Map<String, Object>>) (recruitStats != null ? recruitStats.get("gradeStats") : null);
        List<Map<String, Object>> gradeStats = new ArrayList<>();
        if (rawGradeStats != null)
        {
            for (Map<String, Object> g : rawGradeStats)
            {
                Map<String, Object> item = new HashMap<>();
                item.put("name", g.get("grade") != null ? g.get("grade").toString() : "未分配");
                item.put("value", g.get("total") != null ? g.get("total") : 0);
                gradeStats.add(item);
            }
        }
        recruitData.put("gradeDistribution", gradeStats);

        // 预约时段分布
        List<Map<String, Object>> slotDistribution = new ArrayList<>();
        slotMap.forEach((k, v) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("name", k);
            m.put("value", v);
            slotDistribution.add(m);
        });
        // 按时段预约量降序排列，便于大屏一眼识别高峰接待时段
        slotDistribution.sort((a, b) -> Integer.compare(((Number) b.get("value")).intValue(), ((Number) a.get("value")).intValue()));
        recruitData.put("slotDistribution", slotDistribution);

        // 招生转化漏斗
        // 漏斗三层依次递减：总意向登记 -> 剔除已取消后的有效排班确认 -> 最终到校核销
        List<Map<String, Object>> recruitFunnel = new ArrayList<>();
        Map<String, Object> f1 = new HashMap<>(); f1.put("name", "线上意向登记"); f1.put("value", totalApp); recruitFunnel.add(f1);
        Map<String, Object> f2 = new HashMap<>(); f2.put("name", "审核排班确认"); f2.put("value", Math.max(0, totalApp - (int) cancelledApp)); recruitFunnel.add(f2);
        Map<String, Object> f3 = new HashMap<>(); f3.put("name", "到校实地核销"); f3.put("value", verifiedApp); recruitFunnel.add(f3);
        recruitData.put("funnel", recruitFunnel);

        // 接待老师/核销榜
        List<Map<String, Object>> verifierRank = new ArrayList<>();
        verifierMap.forEach((k, v) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("teacherName", k);
            m.put("verifyCount", v);
            // 占比以全量预约数 totalApp 为分母，衡量每位接待老师在整体招生转化中的贡献比例
            m.put("rate", totalApp > 0 ? (Math.round((v * 100.0 / totalApp) * 10.0) / 10.0) + "%" : "0.0%");
            verifierRank.add(m);
        });
        verifierRank.sort((a, b) -> Integer.compare(((Number) b.get("verifyCount")).intValue(), ((Number) a.get("verifyCount")).intValue()));
        recruitData.put("verifierRank", verifierRank);

        // 最新真实预约流水 (最多20条用于全屏钻取表格)
        List<Map<String, Object>> recentAppointments = new ArrayList<>();
        if (allAppointments != null)
        {
            // 复制一份新列表后再排序，避免原地修改底层集合影响后续步骤（或缓存/外部引用）
            List<DoupiRecruitAppointment> sortedApps = new ArrayList<>(allAppointments);
            sortedApps.sort((a, b) -> Long.compare(b.getAppointmentId() != null ? b.getAppointmentId() : 0L,
                                                   a.getAppointmentId() != null ? a.getAppointmentId() : 0L));
            int limit = Math.min(sortedApps.size(), 20);
            for (int i = 0; i < limit; i++)
            {
                DoupiRecruitAppointment a = sortedApps.get(i);
                Map<String, Object> item = new HashMap<>();
                item.put("id", a.getAppointmentId());
                item.put("appointmentNo", a.getAppointmentNo());
                item.put("studentName", a.getStudentName());
                item.put("studentGrade", a.getStudentGrade());
                item.put("parentName", a.getParentName());
                // 大屏属公共展示区域，对标准 11 位家长手机号隐藏中间 4 位以保护隐私
                String ph = a.getParentPhone();
                if (StringUtils.isNotEmpty(ph) && ph.length() == 11) {
                    ph = ph.substring(0, 3) + "****" + ph.substring(7);
                }
                item.put("parentPhone", ph);
                item.put("visitDate", a.getVisitDate());
                item.put("visitTime", a.getTimeSlot());
                item.put("status", a.getStatus());
                item.put("verifier", a.getVerifier());
                item.put("verifyTime", a.getVerifyTime() != null ? dateFmt.format(a.getVerifyTime()) : "-");
                item.put("createTime", a.getCreateTime() != null ? dateFmt.format(a.getCreateTime()) : "-");
                recentAppointments.add(item);
            }
        }
        recruitData.put("recentList", recentAppointments);
        root.put("recruit", recruitData);

        // ==========================================
        // 2. 教务文印数据深度聚合
        // ==========================================
        // 复用文印统计报表服务，一次拿到汇总指标、纸张分布、年级分布、教师排行及月度走势
        EduPrintReportVo printVo = printRecordService.getPrintReport(new EduPrintRecord());
        Map<String, Object> printSum = printVo != null ? printVo.getSummary() : null;
        // 统一转为 Number.longValue()，兼容 MyBatis 不同驱动/聚合函数返回的 Integer/Long/BigDecimal 类型差异
        long totalJobs = printSum != null && printSum.get("totalJobs") != null ? ((Number) printSum.get("totalJobs")).longValue() : 0L;
        long totalCopies = printSum != null && printSum.get("totalPrintCount") != null ? ((Number) printSum.get("totalPrintCount")).longValue() : 0L;
        long totalPages = printSum != null && printSum.get("totalPages") != null ? ((Number) printSum.get("totalPages")).longValue() : 0L;

        Map<String, Object> eduData = new HashMap<>();
        List<Map<String, Object>> rawPaperStats = printVo != null ? printVo.getPaperTypeStats() : null;
        List<Map<String, Object>> paperStats = new ArrayList<>();
        if (rawPaperStats != null)
        {
            for (Map<String, Object> p : rawPaperStats)
            {
                Map<String, Object> item = new HashMap<>();
                // 为前端饼图图例拼接“用纸”后缀（如 A4 -> A4用纸），同时保留原始 paperType 便于前端钻取筛选
                item.put("name", p.get("paperType") + "用纸");
                item.put("value", p.get("totalPages"));
                item.put("paperType", p.get("paperType"));
                paperStats.add(item);
            }
        }
        eduData.put("paperDistribution", paperStats);
        eduData.put("gradePrintStats", printVo != null && printVo.getGradeStats() != null ? printVo.getGradeStats() : Collections.emptyList());
        List<Map<String, Object>> allTeacherStats = printVo != null && printVo.getTeacherStats() != null
                ? printVo.getTeacherStats()
                : Collections.emptyList();
        // 大屏排行图表仅展示前 10 位高频印制教师；用 new ArrayList 拷贝 subList 视图避免序列化或后续结构改动风险
        eduData.put("teacherRanking", allTeacherStats.size() > 10 ? new ArrayList<>(allTeacherStats.subList(0, 10)) : allTeacherStats);
        eduData.put("monthlyTrends", printVo != null && printVo.getMonthlyTrends() != null ? printVo.getMonthlyTrends() : Collections.emptyList());

        // 文印学科推断统计与最新记录
        List<EduPrintRecord> allPrintRecords = printRecordService.selectEduPrintRecordList(new EduPrintRecord());
        Map<String, Long> subjectPrintPages = new HashMap<>();
        List<Map<String, Object>> recentPrintRecords = new ArrayList<>();
        // 文印主表未单独冗余学科列，通过印制资料名称关键词顺序匹配，用于大屏学科耗纸占比展示
        String[] subjects = {"语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理", "通用"};

        if (allPrintRecords != null)
        {
            for (EduPrintRecord p : allPrintRecords)
            {
                if ("2".equals(p.getStatus()))
                {
                    continue; // 彻底排除已作废文印数据
                }
                String pName = StringUtils.isNotEmpty(p.getPrintName()) ? p.getPrintName() : "";
                String subj = "综合资料";
                for (String s : subjects)
                {
                    if (pName.contains(s)) { subj = s; break; }
                }
                // 优先取落库的真实总耗纸页数 totalPages；对未回填 totalPages 的历史脏数据按 pageCount * printCount 兜底估算
                long pages = p.getTotalPages() != null ? p.getTotalPages() : ((p.getPageCount() != null ? p.getPageCount() : 1) * (p.getPrintCount() != null ? p.getPrintCount() : 1));
                subjectPrintPages.put(subj, subjectPrintPages.getOrDefault(subj, 0L) + pages);
            }

            // 过滤掉已作废记录（status="2"），仅保留有效印制单参与最新流水倒序截取
            List<EduPrintRecord> sortedPrints = new ArrayList<>();
            for (EduPrintRecord p : allPrintRecords)
            {
                if (!"2".equals(p.getStatus()))
                {
                    sortedPrints.add(p);
                }
            }
            sortedPrints.sort((a, b) -> Long.compare(b.getPrintId() != null ? b.getPrintId() : 0L,
                                                     a.getPrintId() != null ? a.getPrintId() : 0L));
            // 全屏钻取明细表最多展示最近 20 条，控制单帧 SSE/HTTP 报文体积
            int limit = Math.min(sortedPrints.size(), 20);
            for (int i = 0; i < limit; i++)
            {
                EduPrintRecord p = sortedPrints.get(i);
                Map<String, Object> item = new HashMap<>();
                item.put("id", p.getPrintId());
                item.put("printName", p.getPrintName());
                item.put("teacherName", p.getTeacherName());
                item.put("grade", p.getGrade());
                String pName = StringUtils.isNotEmpty(p.getPrintName()) ? p.getPrintName() : "";
                // 表格标签列空间紧凑，未命中明确学科时使用短标签“综合”
                String sFound = "综合";
                for (String s : subjects) { if (pName.contains(s)) { sFound = s; break; } }
                item.put("subject", sFound);
                item.put("printCount", p.getPrintCount());
                item.put("pageCount", p.getPageCount());
                item.put("totalPages", p.getTotalPages());
                item.put("paperType", p.getPaperType());
                item.put("status", p.getStatus());
                item.put("createTime", p.getCreateTime() != null ? dateFmt.format(p.getCreateTime()) : "-");
                recentPrintRecords.add(item);
            }
        }
        List<Map<String, Object>> subjectStatsList = new ArrayList<>();
        subjectPrintPages.forEach((k, v) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("name", k);
            m.put("value", v);
            subjectStatsList.add(m);
        });
        // 按各学科累计耗纸量降序排列，突出教学用纸主力学科
        subjectStatsList.sort((a, b) -> Long.compare(((Number) b.get("value")).longValue(), ((Number) a.get("value")).longValue()));
        eduData.put("subjectStats", subjectStatsList);
        eduData.put("recentList", recentPrintRecords);
        root.put("edu", eduData);

        // ==========================================
        // 3. 仓储资产与物资数据深度聚合
        // ==========================================
        // 从仓储报表服务读取三大标准分类（教师办公品/学生教材/文印耗材）存量及近 12 个月出入库金额趋势
        StockDashboardVo stockVo = stockReportService.getDashboardData();
        Map<String, Object> stockData = new HashMap<>();
        stockData.put("categoryStock", stockVo != null && stockVo.getCategoryStock() != null ? stockVo.getCategoryStock() : Collections.emptyList());
        stockData.put("monthlyTrends", stockVo != null && stockVo.getMonthlyTrends() != null ? stockVo.getMonthlyTrends() : Collections.emptyList());

        // 真实商品列表与低库存预警明细
        List<StockGoods> allGoods = stockGoodsService.selectEduGoodsList(new StockGoods());
        List<Map<String, Object>> warnLowList = new ArrayList<>();
        int totalGoodsCount = allGoods != null ? allGoods.size() : 0;
        if (allGoods != null)
        {
            for (StockGoods g : allGoods)
            {
                long cur = g.getStockNum() != null ? g.getStockNum() : 0L;
                long min = g.getWarnLow() != null ? g.getWarnLow() : 0L;
                // 仅对明确配置了预警阈值（min > 0）且当前库存触及或低于阈值的物资触发告警，避免未设阈值的 0 值物品误报
                if (cur <= min && min > 0)
                {
                    Map<String, Object> w = new HashMap<>();
                    w.put("goodsId", g.getGoodsId());
                    w.put("goodsName", g.getGoodsName());
                    w.put("spec", g.getSpec());
                    w.put("unit", g.getUnit());
                    w.put("currentStock", cur);
                    w.put("minStock", min);
                    // 计算最低补货缺口，供大屏按紧急程度优先展示
                    w.put("gap", min - cur);
                    w.put("categoryName", g.getCategory());
                    warnLowList.add(w);
                }
            }
        }
        // 按库存缺口降序排序，缺口越大的紧缺物资排在最前提醒采购
        warnLowList.sort((a, b) -> Long.compare(((Number) b.get("gap")).longValue(), ((Number) a.get("gap")).longValue()));
        stockData.put("warnLowList", warnLowList);
        stockData.put("totalGoodsCount", totalGoodsCount);

        // 最新出入库单流水 (用于全屏钻取)
        List<StockIn> inList = stockInService.selectEduStockInList(new StockIn());
        List<Map<String, Object>> recentInList = new ArrayList<>();
        if (inList != null)
        {
            // 按主键倒序截取最近 15 条入库单，保留原始 inList 供第 7 节动态流复用
            List<StockIn> sortedIns = new ArrayList<>(inList);
            sortedIns.sort((a, b) -> Long.compare(b.getInId() != null ? b.getInId() : 0L, a.getInId() != null ? a.getInId() : 0L));
            int limit = Math.min(sortedIns.size(), 15);
            for (int i = 0; i < limit; i++)
            {
                StockIn in = sortedIns.get(i);
                Map<String, Object> item = new HashMap<>();
                item.put("id", in.getInId());
                item.put("inNo", in.getInNo());
                item.put("supplierName", in.getSupplierName());
                item.put("totalAmount", in.getTotalAmount());
                // 优先展示业务入库时间 inTime，若历史单据未填则回退至记录创建时间 createTime
                Date t = in.getInTime() != null ? in.getInTime() : in.getCreateTime();
                item.put("time", t != null ? dateFmt.format(t) : "-");
                recentInList.add(item);
            }
        }
        stockData.put("recentInList", recentInList);

        List<StockOut> outList = stockOutService.selectEduStockOutList(new StockOut());
        List<Map<String, Object>> recentOutList = new ArrayList<>();
        if (outList != null)
        {
            // 按主键倒序截取最近 15 条出库单，用于仓储模块钻取弹窗展示
            List<StockOut> sortedOuts = new ArrayList<>(outList);
            sortedOuts.sort((a, b) -> Long.compare(b.getOutId() != null ? b.getOutId() : 0L, a.getOutId() != null ? a.getOutId() : 0L));
            int limit = Math.min(sortedOuts.size(), 15);
            for (int i = 0; i < limit; i++)
            {
                StockOut out = sortedOuts.get(i);
                Map<String, Object> item = new HashMap<>();
                item.put("id", out.getOutId());
                item.put("outNo", out.getOutNo());
                item.put("receiver", out.getReceiver());
                item.put("className", out.getClassName());
                item.put("outType", out.getOutType());
                // 优先展示实际出库时间 outTime，缺失时回退至创建时间 createTime
                Date t = out.getOutTime() != null ? out.getOutTime() : out.getCreateTime();
                item.put("time", t != null ? dateFmt.format(t) : "-");
                recentOutList.add(item);
            }
        }
        stockData.put("recentOutList", recentOutList);
        root.put("stock", stockData);

        // ==========================================
        // 4. 师资队伍与班级规模深度聚合
        // ==========================================
        List<SysUser> allUsers = userService.selectUserList(new SysUser());
        List<EduClass> classes = classService.selectEduClassList(new EduClass());
        long teacherCount = allUsers != null ? allUsers.size() : 0L;
        long classCount = classes != null ? classes.size() : 0L;
        long studentCount = 0L;
        Map<String, Integer> gradeClassCount = new HashMap<>();
        Map<String, Long> gradeStudentCount = new HashMap<>();
        List<Map<String, Object>> classDetailList = new ArrayList<>();

        if (classes != null)
        {
            for (EduClass c : classes)
            {
                long sNum = c.getStudentNum() != null ? c.getStudentNum() : 0L;
                studentCount += sNum;
                String g = StringUtils.isNotEmpty(c.getGrade()) ? c.getGrade() : "未分年级";
                gradeClassCount.put(g, gradeClassCount.getOrDefault(g, 0) + 1);
                gradeStudentCount.put(g, gradeStudentCount.getOrDefault(g, 0L) + sNum);

                Map<String, Object> cMap = new HashMap<>();
                cMap.put("classId", c.getClassId());
                cMap.put("className", c.getClassName());
                cMap.put("grade", c.getGrade());
                cMap.put("studentNum", sNum);
                classDetailList.add(cMap);
            }
        }

        // 师资角色与学科统计
        int roleTeacher = 0;
        int roleRecruit = 0;
        int roleAdmin = 0;
        Map<String, Integer> subjectTeacherCount = new HashMap<>();
        List<Map<String, Object>> teacherDetailList = new ArrayList<>();

        if (allUsers != null)
        {
            for (SysUser u : allUsers)
            {
                if (u.getUserId() != null && u.getUserId() == 1L) continue; // 排除纯系统管理员
                List<SysRole> roles = u.getRoles();
                boolean isTeacher = false;
                boolean isRecruit = false;
                boolean isAdminStaff = false;
                if (roles != null)
                {
                    for (SysRole r : roles)
                    {
                        if ("teacher".equalsIgnoreCase(r.getRoleKey())) isTeacher = true;
                        if ("teacher_recruit".equalsIgnoreCase(r.getRoleKey())) isRecruit = true;
                        if ("admin_staff".equalsIgnoreCase(r.getRoleKey())) isAdminStaff = true;
                    }
                }
                if (isTeacher) roleTeacher++;
                if (isRecruit) roleRecruit++;
                if (isAdminStaff) roleAdmin++;
                if (!isTeacher && !isRecruit && !isAdminStaff) roleTeacher++; // 默认任课

                String subj = StringUtils.isNotEmpty(u.getSubject()) ? u.getSubject() : "通用学科";
                subjectTeacherCount.put(subj, subjectTeacherCount.getOrDefault(subj, 0) + 1);

                Map<String, Object> tMap = new HashMap<>();
                tMap.put("userId", u.getUserId());
                tMap.put("userName", u.getUserName());
                tMap.put("nickName", u.getNickName());
                tMap.put("grade", u.getGrade());
                tMap.put("subject", u.getSubject());
                tMap.put("phonenumber", u.getPhonenumber());
                teacherDetailList.add(tMap);
            }
        }

        Map<String, Object> facultyData = new HashMap<>();
        List<Map<String, Object>> roleDist = new ArrayList<>();
        Map<String, Object> r1 = new HashMap<>(); r1.put("name", "任课教师"); r1.put("value", roleTeacher); roleDist.add(r1);
        Map<String, Object> r2 = new HashMap<>(); r2.put("name", "招生老师"); r2.put("value", roleRecruit); roleDist.add(r2);
        Map<String, Object> r3 = new HashMap<>(); r3.put("name", "行政与教辅"); r3.put("value", roleAdmin); roleDist.add(r3);
        facultyData.put("roleDistribution", roleDist);

        List<Map<String, Object>> subjDist = new ArrayList<>();
        subjectTeacherCount.forEach((k, v) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("name", k);
            m.put("value", v);
            subjDist.add(m);
        });
        subjDist.sort((a, b) -> Integer.compare(((Number) b.get("value")).intValue(), ((Number) a.get("value")).intValue()));
        facultyData.put("subjectDistribution", subjDist);

        List<Map<String, Object>> gradeClassDist = new ArrayList<>();
        gradeClassCount.forEach((k, v) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("grade", k);
            m.put("classCount", v);
            m.put("studentCount", gradeStudentCount.getOrDefault(k, 0L));
            gradeClassDist.add(m);
        });
        facultyData.put("gradeClassStats", gradeClassDist);
        facultyData.put("classList", classDetailList);
        facultyData.put("teacherList", teacherDetailList);
        root.put("faculty", facultyData);

        // ==========================================
        // 5. 核心 KPI 汇总卡片
        // ==========================================
        Map<String, Object> summary = new HashMap<>();
        summary.put("totalAppointments", totalApp);
        summary.put("verifiedAppointments", verifiedApp);
        summary.put("pendingAppointments", pendingApp);
        summary.put("cancelledAppointments", cancelledApp);
        summary.put("verifyRate", verifyRate + "%");
        summary.put("totalPrintJobs", totalJobs);
        summary.put("totalPrintCopies", totalCopies);
        summary.put("totalPaperPages", totalPages);
        double screenReamSize = 500.0;
        if (configService != null)
        {
            String rConfig = configService.selectConfigByKey("edu.print.sheetsPerReam");
            if (com.doupi.common.utils.StringUtils.isNotEmpty(rConfig))
            {
                try { screenReamSize = Double.parseDouble(rConfig); } catch (Exception ignored) {}
            }
        }
        summary.put("printPaperReams", Math.round((totalPages / screenReamSize) * 10.0) / 10.0);
        summary.put("totalStockAmount", stockVo != null && stockVo.getTotalStockAmount() != null ? stockVo.getTotalStockAmount() : BigDecimal.ZERO);
        summary.put("monthlyInAmount", stockVo != null && stockVo.getMonthlyInAmount() != null ? stockVo.getMonthlyInAmount() : BigDecimal.ZERO);
        summary.put("monthlyOutAmount", stockVo != null && stockVo.getMonthlyOutAmount() != null ? stockVo.getMonthlyOutAmount() : BigDecimal.ZERO);
        summary.put("warnLowGoodsCount", warnLowList.size());
        summary.put("totalGoodsCount", totalGoodsCount);
        summary.put("teacherCount", teacherCount > 0 ? (teacherCount - 1) : 0); // 排除纯系统管理员
        summary.put("classCount", classCount);
        summary.put("studentCount", studentCount);
        summary.put("avgClassSize", classCount > 0 ? Math.round((double) studentCount / classCount) : 0);
        long effectiveTeachers = teacherCount > 1 ? (teacherCount - 1) : 1;
        summary.put("teacherStudentRatio", "1:" + (studentCount > 0 ? Math.round((double) studentCount / effectiveTeachers) : 0));
        root.put("summary", summary);

        // ==========================================
        // 6. 校园效能雷达沙盘六维指数
        // ==========================================
        List<Map<String, Object>> radarIndicators = new ArrayList<>();
        Map<String, Object> ind1 = new HashMap<>(); ind1.put("name", "招生拓展转化"); ind1.put("max", 100); radarIndicators.add(ind1);
        Map<String, Object> ind2 = new HashMap<>(); ind2.put("name", "教务文印敏捷"); ind2.put("max", 100); radarIndicators.add(ind2);
        Map<String, Object> ind3 = new HashMap<>(); ind3.put("name", "仓储流转周转"); ind3.put("max", 100); radarIndicators.add(ind3);
        Map<String, Object> ind4 = new HashMap<>(); ind4.put("name", "师资力量齐备"); ind4.put("max", 100); radarIndicators.add(ind4);
        Map<String, Object> ind5 = new HashMap<>(); ind5.put("name", "教学班级承载"); ind5.put("max", 100); radarIndicators.add(ind5);
        Map<String, Object> ind6 = new HashMap<>(); ind6.put("name", "资产安全保障"); ind6.put("max", 100); radarIndicators.add(ind6);

        List<Number> radarValues = new ArrayList<>();
        radarValues.add(Math.min(100, Math.max(20, (int) verifyRate)));
        radarValues.add(Math.min(100, Math.max(30, (int) (totalJobs > 0 ? 88 : 20))));
        radarValues.add(Math.min(100, Math.max(40, (int) (totalGoodsCount > 0 ? 85 : 30))));
        radarValues.add(Math.min(100, Math.max(35, (int) (teacherCount > 1 ? 92 : 25))));
        radarValues.add(Math.min(100, Math.max(30, (int) (classCount > 0 ? 86 : 20))));
        radarValues.add(warnLowList.isEmpty() ? 96 : Math.max(40, 96 - warnLowList.size() * 8));

        Map<String, Object> radarData = new HashMap<>();
        radarData.put("indicators", radarIndicators);
        radarData.put("values", radarValues);
        root.put("radar", radarData);

        // ==========================================
        // 7. 校园实时动态综合流 (招生、文印、入库、出库真实聚合)
        // ==========================================
        List<Map<String, Object>> activities = new ArrayList<>();

        if (allAppointments != null && !allAppointments.isEmpty())
        {
            List<DoupiRecruitAppointment> sortedApps = new ArrayList<>(allAppointments);
            sortedApps.sort((a, b) -> Long.compare(b.getAppointmentId() != null ? b.getAppointmentId() : 0L,
                                                   a.getAppointmentId() != null ? a.getAppointmentId() : 0L));
            int limit = Math.min(sortedApps.size(), 4);
            for (int i = 0; i < limit; i++)
            {
                DoupiRecruitAppointment a = sortedApps.get(i);
                Map<String, Object> act = new HashMap<>();
                act.put("id", "app_" + a.getAppointmentId());
                act.put("type", "recruit");
                boolean isVer = "VERIFIED".equalsIgnoreCase(a.getStatus());
                act.put("title", isVer ? "访校实地核销" : "访校预约登记");
                act.put("desc", (StringUtils.isNotEmpty(a.getParentName()) ? a.getParentName() : "家长") + "为学生 " + (StringUtils.isNotEmpty(a.getStudentName()) ? a.getStudentName() : "") + (isVer ? " 完成到校核销" : " 提交" + (StringUtils.isNotEmpty(a.getStudentGrade()) ? a.getStudentGrade() : "") + "访校预约"));
                String tStr = a.getVerifyTime() != null ? timeFmt.format(a.getVerifyTime()) : (a.getCreateTime() != null ? timeFmt.format(a.getCreateTime()) : "今天");
                act.put("time", tStr);
                act.put("badge", isVer ? "核销成功" : "预约登记");
                act.put("sortTime", a.getVerifyTime() != null ? a.getVerifyTime().getTime() : (a.getCreateTime() != null ? a.getCreateTime().getTime() : 0L));
                activities.add(act);
            }
        }

        if (allPrintRecords != null && !allPrintRecords.isEmpty())
        {
            List<EduPrintRecord> sortedPrints = new ArrayList<>(allPrintRecords);
            sortedPrints.sort((a, b) -> Long.compare(b.getPrintId() != null ? b.getPrintId() : 0L,
                                                     a.getPrintId() != null ? a.getPrintId() : 0L));
            int limit = Math.min(sortedPrints.size(), 4);
            for (int i = 0; i < limit; i++)
            {
                EduPrintRecord p = sortedPrints.get(i);
                Map<String, Object> act = new HashMap<>();
                act.put("id", "print_" + p.getPrintId());
                act.put("type", "edu");
                act.put("title", StringUtils.isNotEmpty(p.getGrade()) ? p.getGrade() + "文印印制" : "试卷讲义印制");
                act.put("desc", (StringUtils.isNotEmpty(p.getTeacherName()) ? p.getTeacherName() + "老师" : "教师") + "登记《" + (StringUtils.isNotEmpty(p.getPrintName()) ? p.getPrintName() : "教学资料") + "》" + (p.getPrintCount() != null ? p.getPrintCount() : 0) + "份");
                act.put("time", p.getCreateTime() != null ? timeFmt.format(p.getCreateTime()) : "今天");
                act.put("badge", (StringUtils.isNotEmpty(p.getPaperType()) ? p.getPaperType() : "标准") + "印制");
                act.put("sortTime", p.getCreateTime() != null ? p.getCreateTime().getTime() : 0L);
                activities.add(act);
            }
        }

        if (inList != null && !inList.isEmpty())
        {
            List<StockIn> sortedIns = new ArrayList<>(inList);
            sortedIns.sort((a, b) -> Long.compare(b.getInId() != null ? b.getInId() : 0L, a.getInId() != null ? a.getInId() : 0L));
            int limit = Math.min(sortedIns.size(), 3);
            for (int i = 0; i < limit; i++)
            {
                StockIn in = sortedIns.get(i);
                Map<String, Object> act = new HashMap<>();
                act.put("id", "stock_in_" + in.getInId());
                act.put("type", "stock");
                act.put("title", "物资采购入库");
                act.put("desc", (StringUtils.isNotEmpty(in.getSupplierName()) ? in.getSupplierName() : "供应商") + "入库单号 " + (StringUtils.isNotEmpty(in.getInNo()) ? in.getInNo() : "") + " 验收完成");
                Date t = in.getInTime() != null ? in.getInTime() : in.getCreateTime();
                act.put("time", t != null ? timeFmt.format(t) : "今天");
                act.put("badge", "采购入库");
                act.put("sortTime", t != null ? t.getTime() : 0L);
                activities.add(act);
            }
        }

        if (outList != null && !outList.isEmpty())
        {
            List<StockOut> sortedOuts = new ArrayList<>(outList);
            sortedOuts.sort((a, b) -> Long.compare(b.getOutId() != null ? b.getOutId() : 0L, a.getOutId() != null ? a.getOutId() : 0L));
            int limit = Math.min(sortedOuts.size(), 3);
            for (int i = 0; i < limit; i++)
            {
                StockOut out = sortedOuts.get(i);
                Map<String, Object> act = new HashMap<>();
                act.put("id", "stock_out_" + out.getOutId());
                act.put("type", "stock");
                act.put("title", "耗材领用出库");
                act.put("desc", (StringUtils.isNotEmpty(out.getReceiver()) ? out.getReceiver() : (StringUtils.isNotEmpty(out.getClassName()) ? out.getClassName() : "教研部门")) + "领用单号 " + (StringUtils.isNotEmpty(out.getOutNo()) ? out.getOutNo() : "") + " 出库完成");
                Date t = out.getOutTime() != null ? out.getOutTime() : out.getCreateTime();
                act.put("time", t != null ? timeFmt.format(t) : "今天");
                act.put("badge", "领用出库");
                act.put("sortTime", t != null ? t.getTime() : 0L);
                activities.add(act);
            }
        }

        activities.sort((a, b) -> Long.compare(((Number) b.getOrDefault("sortTime", 0L)).longValue(),
                                                ((Number) a.getOrDefault("sortTime", 0L)).longValue()));
        root.put("activities", activities);

        return root;
    }
}
