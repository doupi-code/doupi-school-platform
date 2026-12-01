package com.doupi.edu.domain.vo;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 教务文印统计报表 VO
 *
 * <p>所属模块：doupi-edu（教务管理模块）
 * <p>所属分层：Entity/Domain/DTO/VO（视图对象层）
 * <p>核心职责：封装教务文印登记业务的多维统计分析结果，涵盖全局概览与折算成本（{@code summary}）、
 * 纸张规格分布（{@code paperTypeStats}）、各年级文印统计（{@code gradeStats}）、
 * 教师/学生申请文印排行（{@code teacherStats}）以及近 6 个月月度走势（{@code monthlyTrends}）。
 * <p>依赖组件：仅依赖 JDK 标准库（{@link Serializable}、{@link List}、{@link Map}），
 * 不直接依赖 Spring 容器、业务 Service 或持久层 Mapper；序列化由 Jackson 自动完成。
 * <p>业务定位与适用场景：
 * <ul>
 *   <li>场景一：管理后台「教务文印统计报表」页面按时间、年级、纸张类型、教师等条件查询时，直接作为响应数据返回渲染；</li>
 *   <li>场景二：数字化校园智能运营数据大屏（HTTP 瞬时拉取与 WebFlux SSE 每 4 秒实时推送）汇总教务文印KPI与图表数据的上游模型。</li>
 * </ul>
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code EduPrintRecordController.report(EduPrintRecord)}（{@code GET /edu/record/report}，需权限 {@code edu:record:list} 或 {@code edu:report:list}）
 *           → {@code IEduPrintRecordService.getPrintReport(EduPrintRecord)} → {@code EduPrintRecordServiceImpl.getPrintReport(EduPrintRecord)}，
 *           直接封装进 {@code AjaxResult} 返回管理后台前端；</li>
 *       <li>{@code DoupiScreenController.streamScreenData()}（{@code GET /screen/stream}，SSE 推送）及
 *           {@code DoupiScreenController.getScreenData()}（{@code GET /screen/data}）
 *           → {@code DoupiScreenController.buildScreenDataMap()} → {@code IEduPrintRecordService.getPrintReport(new EduPrintRecord())}，
 *           读取本 VO 的全部 5 项统计字段并二次裁剪/映射后填入大屏响应的 {@code edu} 与 {@code summary} 节点。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖与数据来源：
 *     本类无直接下游依赖；数据由 {@code EduPrintRecordServiceImpl.getPrintReport(EduPrintRecord)} 调用以下组件装配：
 *     {@code EduPrintRecordMapper.selectPrintSummary}、{@code selectPaperTypeStats}、{@code selectGradePrintStats}、
 *     {@code selectTeacherPrintStats}、{@code selectMonthlyPrintStats}，以及 {@code ISysConfigService.selectConfigByKey}
 *     （读取 {@code edu.print.paperPricePerSheet} 与 {@code edu.print.sheetsPerReam} 配置），底层涉及
 *     {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}、{@code sys_config} 表。
 *   </li>
 * </ul>
 *
 * @author doupi
 */
public class EduPrintReportVo implements Serializable
{
    /** 序列化版本号，保障序列化传输与缓存反序列化兼容 */
    private static final long serialVersionUID = 1L;

    /**
     * 文印概览统计汇总 Map
     * <p>数据来源：{@code EduPrintRecordMapper.selectPrintSummary}（查询 {@code edu_print_record}，过滤 {@code del_flag='0'}）
     * 并由 {@code EduPrintRecordServiceImpl.getPrintReport} 追加成本与折令计算结果（查询返回 {@code null} 时自动初始化默认零值 Map）。
     * <p>核心键值说明（状态字典 {@code status}：{@code '0'}-待印刷、{@code '1'}-已完成、{@code '2'}-已作废）：
     * <ul>
     *   <li>有效单据汇总（{@code status!='2'}）：{@code totalJobs}（任务单数）、{@code totalPrintCount}（总印制份数）、
     *       {@code totalPages}（总耗纸张数）、{@code totalTemplatePages}（模板用纸总张数）、{@code totalPreviewPages}（预览用纸总张数）、
     *       {@code totalErrorCount}（印刷错误损耗总张数）；</li>
     *   <li>分状态指标：{@code completedJobs/completedPrintCount/completedPages/completedTemplatePages/completedPreviewPages}（已完成）、
     *       {@code pendingJobs/pendingPrintCount/pendingPages}（待印刷）、{@code cancelledJobs/cancelledPrintCount/cancelledPages}（已作废）；</li>
     *   <li>Service 层动态追加指标：{@code unitPrice}（单张参考价，配置 {@code edu.print.paperPricePerSheet}，默认 {@code 0.06} 元）、
     *       {@code sheetsPerReam}（每令张数，配置 {@code edu.print.sheetsPerReam}，默认 {@code 500.0}）、
     *       {@code totalReams}（按 {@code completedPages / sheetsPerReam} 保留 1 位小数折算的总令数）、
     *       {@code totalCost}（按 {@code completedPages * unitPrice} 保留 2 位小数折算的总估算费用）。</li>
     * </ul>
     */
    private Map<String, Object> summary;

    /**
     * 纸张类型分布统计列表
     * <p>数据来源：{@code EduPrintRecordMapper.selectPaperTypeStats}（查询 {@code edu_print_record}，未显式传状态时默认排除已作废 {@code status!='2'}，
     * 按纸张类型分组并按 {@code totalPages DESC} 降序排列）。Service 层对 {@code null} 结果兜底为不可变空列表。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code paperType}（String）：纸张类型/规格（如 A4、A3、B5；空值兜底为 {@code "未指定"}）；</li>
     *   <li>{@code jobCount}（Number）：任务单数；</li>
     *   <li>{@code totalPages}（Number）：累计耗纸总张数；</li>
     *   <li>{@code totalPrintCount}（Number）：累计印制总份数；</li>
     *   <li>{@code totalErrorCount}（Number）：累计印刷错误损耗张数。</li>
     * </ul>
     */
    private List<Map<String, Object>> paperTypeStats;

    /**
     * 各年级印刷统计列表
     * <p>数据来源：{@code EduPrintRecordMapper.selectGradePrintStats}（查询 {@code edu_print_record}，默认排除已作废 {@code status!='2'}，
     * 按年级分组并按 {@code totalPages DESC} 降序排列）。Service 层对 {@code null} 结果兜底为不可变空列表。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code grade}（String）：年级名称（空值兜底为 {@code "全校通用"}）；</li>
     *   <li>{@code jobCount}（Number）：任务单数；</li>
     *   <li>{@code totalPages}（Number）：累计耗纸总张数；</li>
     *   <li>{@code totalPrintCount}（Number）：累计印制总份数；</li>
     *   <li>{@code totalErrorCount}（Number）：累计印刷错误损耗张数。</li>
     * </ul>
     */
    private List<Map<String, Object>> gradeStats;

    /**
     * 教师（及学生申请）印刷排行列表（最多返回 100 条）
     * <p>数据来源：{@code EduPrintRecordMapper.selectTeacherPrintStats}（主表 {@code edu_print_record} 左连接 {@code sys_user} 与 {@code edu_teacher}，
     * 默认排除已作废 {@code status!='2'}，按申请人与学科分组，按 {@code totalPages DESC} 降序 {@code LIMIT 100}）。
     * Service 层对 {@code null} 结果兜底为不可变空列表。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code teacherName}（String）：申请人名称（依次取 {@code sys_user.nick_name}、{@code edu_teacher.teacher_name}、{@code "学生：" + student_name}，均为空则兜底 {@code "未知教师"}）；</li>
     *   <li>{@code subject}（String）：所属学科（依次取 {@code sys_user.subject}、{@code edu_teacher.subject}、学生申请记为 {@code "学生申请"}，否则兜底 {@code "学科通用"}）；</li>
     *   <li>{@code jobCount}（Number）：申请文印单数；</li>
     *   <li>{@code totalPages}（Number）：累计耗纸总张数；</li>
     *   <li>{@code totalPrintCount}（Number）：累计印制总份数；</li>
     *   <li>{@code totalErrorCount}（Number）：累计印刷错误损耗张数。</li>
     * </ul>
     */
    private List<Map<String, Object>> teacherStats;

    /**
     * 近 6 个月月度印刷走势列表
     * <p>数据来源：{@code EduPrintRecordMapper.selectMonthlyPrintStats}（查询 {@code edu_print_record}，固定过滤 {@code del_flag='0'}、{@code status!='2'}
     * 且 {@code print_time >= date_sub(curdate(), interval 6 month)}，按月份分组并按 {@code month ASC} 升序排列）。
     * Service 层对 {@code null} 结果兜底为不可变空列表。
     * <p>元素 Map 结构：
     * <ul>
     *   <li>{@code month}（String）：统计月份，格式 {@code yyyy-MM}；</li>
     *   <li>{@code jobCount}（Number）：当月文印任务单数；</li>
     *   <li>{@code totalPages}（Number）：当月累计耗纸总张数；</li>
     *   <li>{@code totalPrintCount}（Number）：当月累计印制总份数。</li>
     * </ul>
     */
    private List<Map<String, Object>> monthlyTrends;

    /**
     * 获取文印概览统计汇总 Map
     * <p>事务/权限/校验：无事务、无方法级权限注解、无参数校验注解。
     * <p>边界处理：未赋值时返回 {@code null}；经由 {@code EduPrintRecordServiceImpl.getPrintReport} 构建时保证返回非空 Map（含零值兜底与折令/成本指标）。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}（读取 {@code totalJobs}、{@code totalPrintCount}、{@code totalPages} 计算大屏文印核心 KPI 与效能雷达图）、
     *       Jackson JSON 序列化器（响应 {@code GET /edu/record/report}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code summary}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入大屏响应 {@code summary} 节点（{@code totalPrintJobs/totalPrintCopies/totalPaperPages/printPaperReams}）或直接返回给管理后台报表页。</li>
     * </ul>
     *
     * @return 文印概览统计键值对（未赋值时为 {@code null}）
     */
    public Map<String, Object> getSummary() { return summary; }

    /**
     * 设置文印概览统计汇总 Map
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：允许传入 {@code null} 或空 Map，直接持有调用方传入的引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController.report} / {@code DoupiScreenController.buildScreenDataMap}
     *       → {@code EduPrintRecordServiceImpl.getPrintReport}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code summary}。</li>
     *   <li>下游交互：数据源自 {@code EduPrintRecordMapper.selectPrintSummary}（{@code edu_print_record}）与 {@code ISysConfigService.selectConfigByKey}（{@code sys_config}）。</li>
     *   <li>返回流向：无返回值，保存在当前 VO 实例中。</li>
     * </ul>
     *
     * @param summary 文印概览统计汇总 Map
     */
    public void setSummary(Map<String, Object> summary) { this.summary = summary; }

    /**
     * 获取纸张类型分布统计列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：经由 Service 装配后无数据时为空列表，未装配时为 {@code null}；大屏调用方读取前已做判空保护。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}（遍历并将 {@code paperType} 拼装为 {@code "xxx用纸"} 供大屏饼图渲染）、
     *       Jackson JSON 序列化器（响应 {@code GET /edu/record/report}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code paperTypeStats}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：转换写入大屏响应 {@code edu.paperDistribution}，或作为报表接口 {@code data.paperTypeStats} 返回前端。</li>
     * </ul>
     *
     * @return 纸张类型分布列表（元素含 {@code paperType}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}、{@code totalErrorCount}）
     */
    public List<Map<String, Object>> getPaperTypeStats() { return paperTypeStats; }

    /**
     * 设置纸张类型分布统计列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：Service 层对 {@code null} 已兜底为 {@code Collections.emptyList()}；本方法本身接受任意列表或 {@code null}。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController.report} / {@code DoupiScreenController.buildScreenDataMap}
     *       → {@code EduPrintRecordServiceImpl.getPrintReport}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code paperTypeStats}。</li>
     *   <li>下游交互：数据源自 {@code EduPrintRecordMapper.selectPaperTypeStats}（{@code edu_print_record}）。</li>
     *   <li>返回流向：无返回值，保存在当前 VO 实例中。</li>
     * </ul>
     *
     * @param paperTypeStats 纸张类型分布统计列表
     */
    public void setPaperTypeStats(List<Map<String, Object>> paperTypeStats) { this.paperTypeStats = paperTypeStats; }

    /**
     * 获取各年级印刷统计列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：经由 Service 装配后无数据时为空列表，未装配时为 {@code null}；大屏调用方读取时判空兜底 {@code Collections.emptyList()}。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}、Jackson JSON 序列化器（响应 {@code GET /edu/record/report}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code gradeStats}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入大屏响应 {@code edu.gradePrintStats}，或作为报表接口 {@code data.gradeStats} 返回前端。</li>
     * </ul>
     *
     * @return 各年级印刷统计列表（元素含 {@code grade}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}、{@code totalErrorCount}）
     */
    public List<Map<String, Object>> getGradeStats() { return gradeStats; }

    /**
     * 设置各年级印刷统计列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：Service 层对 {@code null} 已兜底为 {@code Collections.emptyList()}；本方法直接保存传入引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController.report} / {@code DoupiScreenController.buildScreenDataMap}
     *       → {@code EduPrintRecordServiceImpl.getPrintReport}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code gradeStats}。</li>
     *   <li>下游交互：数据源自 {@code EduPrintRecordMapper.selectGradePrintStats}（{@code edu_print_record}）。</li>
     *   <li>返回流向：无返回值，保存在当前 VO 实例中。</li>
     * </ul>
     *
     * @param gradeStats 各年级印刷统计列表
     */
    public void setGradeStats(List<Map<String, Object>> gradeStats) { this.gradeStats = gradeStats; }

    /**
     * 获取教师（及学生申请）印刷排行列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：最多返回 100 条记录；大屏调用方会判空兜底并进一步截断为前 10 名（{@code subList(0, 10)}）。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}（取 TOP10 写入大屏）、Jackson JSON 序列化器（响应 {@code GET /edu/record/report}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code teacherStats}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：截断后写入大屏响应 {@code edu.teacherRanking}，或全量（最多 100 条）作为报表接口 {@code data.teacherStats} 返回前端。</li>
     * </ul>
     *
     * @return 教师印刷排行列表（元素含 {@code teacherName}、{@code subject}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}、{@code totalErrorCount}）
     */
    public List<Map<String, Object>> getTeacherStats() { return teacherStats; }

    /**
     * 设置教师（及学生申请）印刷排行列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：Service 层对 {@code null} 已兜底为 {@code Collections.emptyList()}；本方法直接保存传入引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController.report} / {@code DoupiScreenController.buildScreenDataMap}
     *       → {@code EduPrintRecordServiceImpl.getPrintReport}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code teacherStats}。</li>
     *   <li>下游交互：数据源自 {@code EduPrintRecordMapper.selectTeacherPrintStats}（联查 {@code edu_print_record}、{@code sys_user}、{@code edu_teacher}）。</li>
     *   <li>返回流向：无返回值，保存在当前 VO 实例中。</li>
     * </ul>
     *
     * @param teacherStats 教师印刷排行列表
     */
    public void setTeacherStats(List<Map<String, Object>> teacherStats) { this.teacherStats = teacherStats; }

    /**
     * 获取近 6 个月月度印刷走势列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：经由 Service 装配后无数据时为空列表，未装配时为 {@code null}；列表按统计月份升序排列。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DoupiScreenController.buildScreenDataMap}、Jackson JSON 序列化器（响应 {@code GET /edu/record/report}）。</li>
     *   <li>内部依赖：直接返回成员变量 {@code monthlyTrends}。</li>
     *   <li>下游交互：无数据库或外部接口交互。</li>
     *   <li>返回流向：写入大屏响应 {@code edu.monthlyTrends}，或作为报表接口 {@code data.monthlyTrends} 返回前端渲染月度趋势图。</li>
     * </ul>
     *
     * @return 近 6 个月月度印刷走势列表（元素含 {@code month}、{@code jobCount}、{@code totalPages}、{@code totalPrintCount}）
     */
    public List<Map<String, Object>> getMonthlyTrends() { return monthlyTrends; }

    /**
     * 设置近 6 个月月度印刷走势列表
     * <p>事务/权限/校验：无事务、无权限注解、无参数校验注解。
     * <p>边界处理：Service 层对 {@code null} 已兜底为 {@code Collections.emptyList()}；本方法直接保存传入引用。
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController.report} / {@code DoupiScreenController.buildScreenDataMap}
     *       → {@code EduPrintRecordServiceImpl.getPrintReport}。</li>
     *   <li>内部依赖：直接赋值成员变量 {@code monthlyTrends}。</li>
     *   <li>下游交互：数据源自 {@code EduPrintRecordMapper.selectMonthlyPrintStats}（{@code edu_print_record}）。</li>
     *   <li>返回流向：无返回值，保存在当前 VO 实例中。</li>
     * </ul>
     *
     * @param monthlyTrends 近 6 个月月度印刷走势列表
     */
    public void setMonthlyTrends(List<Map<String, Object>> monthlyTrends) { this.monthlyTrends = monthlyTrends; }
}
