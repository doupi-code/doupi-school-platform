package com.doupi.edu.service.impl;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduPrintRecord;
import com.doupi.edu.service.IPrintLedgerExportService;

/**
 * 生产文印双 Sheet 台账导出服务实现类（生成「总览 + 明细」专业 Excel 台账）
 * <p>
 * 所属分层：{@code ServiceImpl}（业务服务实现层，实现 {@link IPrintLedgerExportService} 接口，隶属于 {@code doupi-edu} 教务管理模块）
 * <p>
 * 所属模块：教务管理 - 文印台账导出子模块（{@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>基于 Apache POI {@link XSSFWorkbook} 在内存中构建符合财务及教务对账标准的双 Sheet {@code .xlsx} 台账工作簿；</li>
 *   <li>Sheet 0「总览」：按教师/申请主体聚合统计已完成登记次数、待打印登记次数、已完成印刷份数、8K/16K/其他纸张已完成耗纸、已完成总耗纸及待打印预占张数，并输出底部合计行；</li>
 *   <li>Sheet 1「明细」：按 {@code printTime DESC, printId DESC} 倒序展示逐条文印流水，拆解正式/模板/预览/登记/错误损耗/合计耗纸并输出有效记录合计行；</li>
 *   <li>提供安全加固与链路规范化：对文本单元格执行防 Excel 公式注入转义，并将附件路径规范化及百分号编码为可点击的公网下载超链接（拦截未上传的微信本地相对路径防止死链）。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *   <li>Spring 框架：{@link Service}（声明服务组件）、{@link Value}（注入 {@code doupi.public-url} 对外基址配置）；</li>
 *   <li>Apache POI（XSSF / SS）：{@link XSSFWorkbook}、{@link Workbook}、{@link Sheet}、{@link Row}、{@link Cell}、{@link CellStyle}、{@link Font}、{@link DataFormat}、{@link Hyperlink}、{@link CreationHelper}、{@link CellRangeAddress}；</li>
 *   <li>Servlet API：{@link HttpServletResponse}、{@link OutputStream}；</li>
 *   <li>内部工具与领域模型：{@link StringUtils}、{@link EduPrintRecord}、{@link IPrintLedgerExportService}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 替代通用单表注解导出工具，服务于学校文印室月度耗材核算、教师工作量统计与原稿附件归档回溯；同时通过拆分纯 {@link OutputStream} 导出方法，支持无 Servlet 容器下的单元测试直接校验工作簿结构、数值守恒与安全转义规则。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.edu.EduPrintRecordController#export(HttpServletResponse, EduPrintRecord)}（{@code doupi-admin} 模块，{@code POST /edu/record/export} 通过 {@link IPrintLedgerExportService} 接口调用 {@link #exportLedger(HttpServletResponse, List)}）；</li>
 *       <li>{@code com.doupi.edu.PrintLedgerExportServiceTest}（单元测试类直接实例化本类并调用 {@link #exportLedgerToStream(OutputStream, List)} 验证双 Sheet 结构、公式转义、URL 规范化及学生/教师统计逻辑）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系：
 *     <ol>
 *       <li>不依赖任何 Mapper 或数据库查询（待导出 {@link EduPrintRecord} 集合由上游 Controller 查询并传入）；</li>
 *       <li>内部依赖 {@link StringUtils}、{@link EduPrintRecord} 的各属性 Getter 以及 Apache POI {@link XSSFWorkbook} 完成工作簿生成并写入目标流；</li>
 *       <li>依赖配置项 {@code doupi.public-url}（默认 {@code https://doupi.cloud}）生成附件公网下载链接。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-10-14
 */
@Service
public class PrintLedgerExportServiceImpl implements IPrintLedgerExportService
{
    /** 缺失字段统一兜底文案，明确提示人工核实，避免导出为空白或误导为数字 0 */
    private static final String DEFAULT_MISSING_NAME = "名称缺失／待核实";

    /** 默认公网文件访问基址，当未配置 doupi.public-url 或配置为空白时兜底使用 */
    private static final String DEFAULT_PUBLIC_BASE_URL = "https://doupi.cloud";

    /** 对外公网基址（从应用配置 doupi.public-url 读取，默认值 https://doupi.cloud），用于拼接与归一化附件下载超链接 */
    @Value("${doupi.public-url:https://doupi.cloud}")
    private String publicBaseUrl = DEFAULT_PUBLIC_BASE_URL;

    /**
     * 导出文印双 Sheet 台账 Excel 到 HTTP 响应流
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>设置响应 {@code Content-Type} 为标准 {@code .xlsx} MIME 类型并指定 {@code utf-8} 字符集；</li>
     *   <li>基于当前系统时间生成格式为 {@code yyyyMMddHHmmss} 的时间戳，拼接文件名前缀 {@code 文印耗材用量流水明细台账_} 并进行 UTF-8 URL 编码（将 {@code +} 替换为 {@code %20} 以符合浏览器 RFC 5987 文件名空格规范）；</li>
     *   <li>设置 {@code Content-disposition} 响应头触发浏览器附件下载；</li>
     *   <li>获取 {@code response.getOutputStream()} 并委托 {@link #exportLedgerToStream(OutputStream, List)} 完成双 Sheet 工作簿构建与写入。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，纯内存生成与流输出，不涉及数据库写操作；</li>
     *   <li>权限校验：本类无权限注解，由上游 {@code EduPrintRecordController#export} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:export')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code list} 为 {@code null} 或空集合时，下游 {@link #exportLedgerToStream(OutputStream, List)} 会兜底为空列表，仍输出含完整表头及合计行的合法空台账；</li>
     *   <li>若 {@code response} 为 {@code null} 会触发 {@link NullPointerException}；若获取或写入响应输出流失败（如客户端中途取消下载），直接向外抛出 {@link IOException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code com.doupi.web.controller.edu.EduPrintRecordController#export(HttpServletResponse, EduPrintRecord)}（{@code POST /edu/record/export}）；</li>
     *   <li>内部依赖：调用本类 {@link #exportLedgerToStream(OutputStream, List)}；</li>
     *   <li>下游交互：{@code POST /edu/record/export} → {@link #exportLedger} → {@link #exportLedgerToStream} → Apache POI {@link XSSFWorkbook} 写入 {@link HttpServletResponse#getOutputStream()}（无数据库/Mapper 交互）；</li>
     *   <li>返回流向：无返回值（{@code void}），生成的 {@code .xlsx} 字节流直接通过 HTTP 响应体下发至前端浏览器。</li>
     * </ul>
     *
     * @param response HTTP 响应对象（非空，用于设置下载响应头与获取输出流）
     * @param list     待导出的文印记录列表（可为 {@code null} 或空集合，由调用方预先从数据库查询传入）
     * @throws IOException 当调用 {@code response.getOutputStream()} 或写入/刷新 Excel 字节流失败时抛出
     */
    @Override
    public void exportLedger(HttpServletResponse response, List<EduPrintRecord> list) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        // URLEncoder 会把空格编码为 '+'，替换为 '%20' 避免浏览器解析 filename* 时文件名出现加号或空格异常
        String filename = URLEncoder.encode("文印耗材用量流水明细台账_" + new SimpleDateFormat("yyyyMMddHHmmss").format(new Date()), StandardCharsets.UTF_8).replaceAll("\\+", "%20");
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + filename + ".xlsx");

        exportLedgerToStream(response.getOutputStream(), list);
    }

    /**
     * 将文印双 Sheet 台账工作簿构建并写入指定输出流
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>空列表兜底：若 {@code list} 为 {@code null}，初始化为空 {@link ArrayList}，确保后续排序与遍历安全；</li>
     *   <li>初始化 Apache POI {@link XSSFWorkbook}（使用 try-with-resources 确保工作簿资源在结束后自动释放）及统一样式管理对象 {@link Styles}；</li>
     *   <li>调用 {@link #buildOverviewSheet(Workbook, List, Styles)} 构建 Sheet 0「总览」；</li>
     *   <li>调用 {@link #buildDetailsSheet(Workbook, List, Styles)} 构建 Sheet 1「明细」；</li>
     *   <li>将工作簿内容写入 {@code outputStream} 并调用 {@code flush()} 确保缓冲区全部落盘/发送。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}，纯内存构造与流写出；</li>
     *   <li>权限校验：本方法无注解（经 {@link #exportLedger} 调用时受 Controller 权限拦截，单元测试可直接实例化调用）；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code list} 为 {@code null} 或空集合时不会报错，输出带有两个 Sheet 完整表头及全 0 合计行的标准 {@code .xlsx} 文件；</li>
     *   <li>本方法仅关闭内部创建的 {@link XSSFWorkbook}，不会关闭调用方传入的 {@code outputStream}，由调用方自行管理流生命周期；</li>
     *   <li>若 {@code outputStream} 为 {@code null} 将在写出阶段抛出 {@link NullPointerException}；写入或刷新底层流出错时抛出 {@link IOException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #exportLedger(HttpServletResponse, List)}、单元测试 {@code PrintLedgerExportServiceTest}；</li>
     *   <li>内部依赖：实例化 {@link Styles}、调用 {@link #buildOverviewSheet(Workbook, List, Styles)} 与 {@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>下游交互：Apache POI {@link XSSFWorkbook#write(OutputStream)} 与 {@link OutputStream#flush()}（无数据库或外部 HTTP 请求）；</li>
     *   <li>返回流向：无返回值（{@code void}），工作簿二进制数据写入 {@code outputStream} 供 HTTP 响应或单元测试读取解析。</li>
     * </ul>
     *
     * @param outputStream 目标输出流（非空，由调用方负责打开与关闭）
     * @param list         待导出的文印记录列表（可为 {@code null} 或空集合）
     * @throws IOException 当工作簿写入或刷新输出流发生 I/O 异常时抛出
     */
    @Override
    public void exportLedgerToStream(OutputStream outputStream, List<EduPrintRecord> list) throws IOException
    {
        if (list == null)
        {
            list = new ArrayList<>();
        }

        try (Workbook workbook = new XSSFWorkbook())
        {
            // 样式准备
            Styles styles = new Styles(workbook);

            // 1. 构建 Sheet 0: "总览"
            buildOverviewSheet(workbook, list, styles);

            // 2. 构建 Sheet 1: "明细"
            buildDetailsSheet(workbook, list, styles);

            workbook.write(outputStream);
            outputStream.flush();
        }
    }

    /**
     * 构建第一个 Sheet：「总览」（按教师/申请主体聚合文印工作量与纸张耗材汇总表）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>创建名为 {@code "总览"} 的工作表，并冻结第 0 行表头（{@code createFreezePane(0, 1)}），方便长表滚动查阅；</li>
     *   <li>写入 9 列固定表头（教师姓名、已完成登记次数、待打印登记次数、已完成印刷份数、8K/16K/其他纸张已完成耗纸、已完成总耗纸、待打印预占）；</li>
     *   <li>遍历 {@code list}，通过 {@link #resolveTeacherKey(EduPrintRecord)} 生成唯一分组键存入 {@link LinkedHashMap}（保持输入顺序），利用 {@link TeacherStat#accumulate(EduPrintRecord)} 按状态与纸张规格累加各项统计指标；</li>
     *   <li>逐个输出每位教师/申请主体的统计行，同步累计各列全局总和；</li>
     *   <li>在所有统计行末尾写入 {@code "合计"} 汇总行；</li>
     *   <li>若存在至少一条统计数据（{@code rowIdx > 1}），为表头至最后一条数据行配置自动筛选（刻意排除末行合计，防止筛选排序时合计行被当成普通数据参与排序）；</li>
     *   <li>调用 {@link #calculateColumnWidth(String, int)} 按各列标题视觉宽度与最小保底宽度 14 自适应设置列宽。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * <ul>
     *   <li>事务：私有纯内存渲染方法，无 {@code @Transactional}；</li>
     *   <li>权限校验：私有方法无权限注解；</li>
     *   <li>参数校验：无参数校验注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code list} 为空列表时，仅输出第 0 行表头与第 1 行全 0「合计」行，且不启用 {@code setAutoFilter}（避免仅表头无数据时部分表格软件渲染异常）；</li>
     *   <li>缺少教师信息的学生申请或缺失姓名的记录，由 {@link #resolveTeacherKey(EduPrintRecord)} 与 {@link #resolveTeacherDisplayName(EduPrintRecord)} 归入学生分组或 {@code "UNKNOWN"}（展示为 {@link #DEFAULT_MISSING_NAME}）；</li>
     *   <li>已作废记录（{@code status = "2"}）仅在 {@link TeacherStat#cancelledJobs} 内部计数，不计入总览表展示的已完成或待打印指标列。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #exportLedgerToStream(OutputStream, List)}；</li>
     *   <li>内部依赖：{@link #resolveTeacherKey(EduPrintRecord)}、{@link #resolveTeacherDisplayName(EduPrintRecord)}、{@link TeacherStat#accumulate(EduPrintRecord)}、{@link #writeTextCell}、{@link #writeNumericCell}、{@link #calculateColumnWidth(String, int)}；</li>
     *   <li>下游交互：直接操作 Apache POI {@link Workbook} / {@link Sheet} / {@link Row} / {@link Cell} 内存模型；</li>
     *   <li>返回流向：无返回值（{@code void}），构建结果直接挂载于传入的 {@code workbook} 实例的 Sheet 0 中。</li>
     * </ul>
     *
     * @param workbook Apache POI 目标工作簿实例（非空）
     * @param list     待统计的文印记录列表（非空，可为空集合）
     * @param styles   预创建的统一样式集合（非空）
     */
    private void buildOverviewSheet(Workbook workbook, List<EduPrintRecord> list, Styles styles)
    {
        Sheet sheet = workbook.createSheet("总览");
        // 冻结首行表头，上下滚动查看大量教师统计数据时表头始终可见
        sheet.createFreezePane(0, 1);

        String[] headers = {
            "教师姓名",
            "已完成登记次数",
            "待打印登记次数",
            "已完成印刷份数",
            "8K已完成耗纸（张）",
            "16K已完成耗纸（张）",
            "其他纸张已完成耗纸（张）",
            "已完成总耗纸（张）",
            "待打印预占（张）"
        };

        // 表头
        Row headerRow = sheet.createRow(0);
        headerRow.setHeightInPoints(26);
        for (int i = 0; i < headers.length; i++)
        {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(styles.headerStyle);
        }

        // 按教师聚合统计（使用 LinkedHashMap 保留记录首次出现顺序，避免无序 HashMap 导致每次导出行序抖动）
        Map<String, TeacherStat> statMap = new LinkedHashMap<>();
        for (EduPrintRecord r : list)
        {
            String teacherKey = resolveTeacherKey(r);
            TeacherStat stat = statMap.computeIfAbsent(teacherKey, k -> new TeacherStat(resolveTeacherDisplayName(r)));
            stat.accumulate(r);
        }

        int rowIdx = 1;
        long sumCompletedJobs = 0;
        long sumPendingJobs = 0;
        long sumCompletedPrintCount = 0;
        long sum8kSheets = 0;
        long sum16kSheets = 0;
        long sumOtherSheets = 0;
        long sumTotalSheets = 0;
        long sumPendingReserved = 0;

        for (TeacherStat stat : statMap.values())
        {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(20);

            writeTextCell(row, 0, stat.teacherName, styles.textStyle);
            writeNumericCell(row, 1, stat.completedJobs, styles.numberStyle);
            writeNumericCell(row, 2, stat.pendingJobs, styles.numberStyle);
            writeNumericCell(row, 3, stat.completedPrintCount, styles.numberStyle);
            writeNumericCell(row, 4, stat.completed8kSheets, styles.numberStyle);
            writeNumericCell(row, 5, stat.completed16kSheets, styles.numberStyle);
            writeNumericCell(row, 6, stat.completedOtherSheets, styles.numberStyle);
            writeNumericCell(row, 7, stat.completedTotalSheets, styles.numberStyle);
            writeNumericCell(row, 8, stat.pendingReservedSheets, styles.numberStyle);

            sumCompletedJobs += stat.completedJobs;
            sumPendingJobs += stat.pendingJobs;
            sumCompletedPrintCount += stat.completedPrintCount;
            sum8kSheets += stat.completed8kSheets;
            sum16kSheets += stat.completed16kSheets;
            sumOtherSheets += stat.completedOtherSheets;
            sumTotalSheets += stat.completedTotalSheets;
            sumPendingReserved += stat.pendingReservedSheets;
        }

        // 合计行
        Row totalRow = sheet.createRow(rowIdx);
        totalRow.setHeightInPoints(22);
        writeTextCell(totalRow, 0, "合计", styles.totalStyle);
        writeNumericCell(totalRow, 1, sumCompletedJobs, styles.totalNumberStyle);
        writeNumericCell(totalRow, 2, sumPendingJobs, styles.totalNumberStyle);
        writeNumericCell(totalRow, 3, sumCompletedPrintCount, styles.totalNumberStyle);
        writeNumericCell(totalRow, 4, sum8kSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 5, sum16kSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 6, sumOtherSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 7, sumTotalSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 8, sumPendingReserved, styles.totalNumberStyle);

        // 自动筛选（范围截止到 rowIdx - 1，避免底部"合计"行被纳入筛选/排序范围）
        if (rowIdx > 1)
        {
            sheet.setAutoFilter(new CellRangeAddress(0, rowIdx - 1, 0, headers.length - 1));
        }

        // 根据标题名称自适应列宽
        for (int i = 0; i < headers.length; i++)
        {
            sheet.setColumnWidth(i, calculateColumnWidth(headers[i], 14));
        }
    }

    /**
     * 构建第二个 Sheet：「明细」（逐条文印流水、耗纸拆解与附件下载超链接明细表）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>创建名为 {@code "明细"} 的工作表并冻结第 0 行表头（{@code createFreezePane(0, 1)}）；</li>
     *   <li>写入 19 列业务表头（刻意屏蔽内部自增 {@code printId}、技术出库单号及原始 {@code remark} 字段，聚焦业务对账列）；</li>
     *   <li>拷贝原列表并按 {@code printTime DESC, printId DESC} 排序（{@code printTime == null} 的历史/异常记录统一置于列表末尾）；</li>
     *   <li>逐行提取并计算耗纸口径：{@code 正式用纸 = max(0, totalPages - template - preview)}，{@code 合计耗纸 = totalPages + errorCount}；</li>
     *   <li>依次写入时间、申请人、年级、班级、印刷名称、纸张名称/类型、份数、页数、单双面、5 项耗纸指标、状态文本、数据说明及文件下载超链接；</li>
     *   <li>仅将非作废记录（{@code !"2".equals(r.getStatus())}）累加至全局合计变量，确保底部「有效记录合计」不被作废单据虚增；</li>
     *   <li>写入「有效记录合计」行（非可加列如每份页数、单/双面填 {@code "-"}，文本/状态/说明/链接列留空）；</li>
     *   <li>若存在至少一条明细行（{@code rowIdx > 1}），配置自动筛选并按各列标题与预设内容保底宽度计算列宽。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * <ul>
     *   <li>事务：私有纯内存渲染方法，无 {@code @Transactional}；</li>
     *   <li>权限校验：私有方法无权限注解；</li>
     *   <li>参数校验：无参数校验注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>数值空值兜底：{@code printCount}/{@code totalPages}/{@code templatePaperCount}/{@code previewPaperCount}/{@code errorCount} 为 {@code null} 时按 {@code 0L} 处理，{@code pageCount} 为 {@code null} 时按 {@code 1L} 处理；{@code formalSheets} 使用 {@code Math.max(0L, ...)} 防止脏数据出现负数；</li>
     *   <li>文本缺失兜底：年级、班级、印刷名称、纸张名称、纸张类型为空时统一填充 {@link #DEFAULT_MISSING_NAME}；</li>
     *   <li>安全与防死链：所有文本列通过 {@link #writeTextCell} 进行公式注入转义；附件 URL 通过 {@link #writeLinkCell} 统一规范化并编码后生成超链接（未上传本地相对路径以纯文本提示）；</li>
     *   <li>空列表处理：{@code sortedList} 为空时仅输出表头与全 0「有效记录合计」行，不启用自动筛选。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #exportLedgerToStream(OutputStream, List)}；</li>
     *   <li>内部依赖：{@link #compareIdDesc(Long, Long)}、{@link #resolveDetailApplicantName(EduPrintRecord)}、{@link #resolveStatusText(String)}、{@link #resolveDataRemark(EduPrintRecord)}、{@link #resolvePublicBaseUrl()}、{@link #writeTextCell}、{@link #writeNumericCell}、{@link #writeLinkCell}、{@link #calculateColumnWidth(String, int)}；</li>
     *   <li>下游交互：直接操作 Apache POI {@link Workbook} / {@link Sheet} / {@link Row} / {@link Cell} 内存模型；</li>
     *   <li>返回流向：无返回值（{@code void}），构建结果直接挂载于传入的 {@code workbook} 实例的 Sheet 1 中。</li>
     * </ul>
     *
     * @param workbook Apache POI 目标工作簿实例（非空）
     * @param list     待导出的文印记录列表（非空，可为空集合）
     * @param styles   预创建的统一样式集合（非空）
     */
    private void buildDetailsSheet(Workbook workbook, List<EduPrintRecord> list, Styles styles)
    {
        Sheet sheet = workbook.createSheet("明细");
        // 冻结首行表头，保障滚动浏览多条流水时列标题不丢失
        sheet.createFreezePane(0, 1);

        String[] headers = {
            "打印时间",
            "教师姓名",
            "年级",
            "班级",
            "印刷名称",
            "纸张名称",
            "纸张类型",
            "印刷份数",
            "每份页数",
            "单/双面",
            "正式用纸（张）",
            "模板用纸（张）",
            "预览用纸（张）",
            "登记耗纸（张）",
            "错误损耗（张）",
            "合计耗纸（张）",
            "状态",
            "数据说明",
            "文件下载链接"
        };

        // 表头
        Row headerRow = sheet.createRow(0);
        headerRow.setHeightInPoints(26);
        for (int i = 0; i < headers.length; i++)
        {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(styles.headerStyle);
        }

        // 排序规则：print_time DESC, print_id DESC（null时间放最后）
        // 复制新列表后再排序，避免原地修改调用方传入 list 的原有顺序
        List<EduPrintRecord> sortedList = new ArrayList<>(list);
        sortedList.sort((a, b) -> {
            Date t1 = a.getPrintTime();
            Date t2 = b.getPrintTime();
            if (t1 == null && t2 == null)
            {
                return compareIdDesc(a.getPrintId(), b.getPrintId());
            }
            if (t1 == null) return 1;
            if (t2 == null) return -1;
            int c = t2.compareTo(t1);
            if (c != 0) return c;
            return compareIdDesc(a.getPrintId(), b.getPrintId());
        });

        int rowIdx = 1;
        long sumCopies = 0;
        long sumFormalSheets = 0;
        long sumTemplateSheets = 0;
        long sumPreviewSheets = 0;
        long sumRegisteredSheets = 0;
        long sumErrorSheets = 0;
        long sumGrandTotalSheets = 0;

        for (EduPrintRecord r : sortedList)
        {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(20);

            long printCount = r.getPrintCount() != null ? r.getPrintCount() : 0L;
            // 每份页数缺省按 1 页兜底，与登记业务计算口径保持一致
            long pageCount = r.getPageCount() != null ? r.getPageCount() : 1L;
            long totalPages = r.getTotalPages() != null ? r.getTotalPages() : 0L;
            long template = r.getTemplatePaperCount() != null ? r.getTemplatePaperCount() : 0L;
            long preview = r.getPreviewPaperCount() != null ? r.getPreviewPaperCount() : 0L;
            long errorCount = r.getErrorCount() != null ? r.getErrorCount() : 0L;
            // 从登记总用纸中剔除模板与预览用纸得到正式用纸，下限钳制为 0 防止历史脏数据出现负值
            long formalSheets = Math.max(0L, totalPages - template - preview);
            long lineTotalSheets = totalPages + errorCount;

            // 0: 打印时间
            if (r.getPrintTime() != null)
            {
                Cell dateCell = row.createCell(0);
                dateCell.setCellValue(r.getPrintTime());
                dateCell.setCellStyle(styles.dateStyle);
            }
            else
            {
                writeTextCell(row, 0, "", styles.textCenterStyle);
            }

            // 1: 教师/申请人姓名
            writeTextCell(row, 1, resolveDetailApplicantName(r), styles.textStyle);
            // 2: 年级
            writeTextCell(row, 2, StringUtils.isNotEmpty(r.getGrade()) ? r.getGrade() : DEFAULT_MISSING_NAME, styles.textCenterStyle);
            // 3: 班级
            writeTextCell(row, 3, StringUtils.isNotEmpty(r.getClassName()) ? r.getClassName() : DEFAULT_MISSING_NAME, styles.textStyle);
            // 4: 印刷名称
            writeTextCell(row, 4, StringUtils.isNotEmpty(r.getPrintName()) ? r.getPrintName() : DEFAULT_MISSING_NAME, styles.textStyle);
            // 5: 纸张名称
            writeTextCell(row, 5, StringUtils.isNotEmpty(r.getPaperGoodsName()) ? r.getPaperGoodsName() : DEFAULT_MISSING_NAME, styles.textStyle);
            // 6: 纸张类型
            writeTextCell(row, 6, StringUtils.isNotEmpty(r.getPaperType()) ? r.getPaperType() : DEFAULT_MISSING_NAME, styles.textCenterStyle);
            // 7: 印刷份数
            writeNumericCell(row, 7, printCount, styles.numberStyle);
            // 8: 每份页数
            writeNumericCell(row, 8, pageCount, styles.numberStyle);
            // 9: 单/双面
            writeTextCell(row, 9, "2".equals(r.getPrintSide()) ? "双页印刷" : "单页印刷", styles.textCenterStyle);
            // 10: 正式用纸
            writeNumericCell(row, 10, formalSheets, styles.numberStyle);
            // 11: 模板用纸
            writeNumericCell(row, 11, template, styles.numberStyle);
            // 12: 预览用纸
            writeNumericCell(row, 12, preview, styles.numberStyle);
            // 13: 登记耗纸
            writeNumericCell(row, 13, totalPages, styles.numberStyle);
            // 14: 错误损耗
            writeNumericCell(row, 14, errorCount, styles.numberStyle);
            // 15: 合计耗纸
            writeNumericCell(row, 15, lineTotalSheets, styles.numberStyle);
            // 16: 状态
            writeTextCell(row, 16, resolveStatusText(r.getStatus()), styles.textCenterStyle);
            // 17: 数据说明
            writeTextCell(row, 17, resolveDataRemark(r), styles.textStyle);
            // 18: 文件下载链接
            writeLinkCell(row, 18, r.getAttachment(), styles.textStyle, styles.linkStyle, workbook, resolvePublicBaseUrl());

            // 仅对有效记录计入合计行（作废单据 status='2' 保留在明细中留痕追溯，但不计入有效耗材汇总）
            if (!"2".equals(r.getStatus()))
            {
                sumCopies += printCount;
                sumFormalSheets += formalSheets;
                sumTemplateSheets += template;
                sumPreviewSheets += preview;
                sumRegisteredSheets += totalPages;
                sumErrorSheets += errorCount;
                sumGrandTotalSheets += lineTotalSheets;
            }
        }

        // 明细合计行
        Row totalRow = sheet.createRow(rowIdx);
        totalRow.setHeightInPoints(22);
        writeTextCell(totalRow, 0, "有效记录合计", styles.totalStyle);
        for (int i = 1; i <= 6; i++)
        {
            writeTextCell(totalRow, i, "", styles.totalStyle);
        }
        writeNumericCell(totalRow, 7, sumCopies, styles.totalNumberStyle);
        // 每份页数与单/双面属于单据属性维度，跨行求无意义，统一用 "-" 占位
        writeTextCell(totalRow, 8, "-", styles.totalCenterStyle);
        writeTextCell(totalRow, 9, "-", styles.totalCenterStyle);
        writeNumericCell(totalRow, 10, sumFormalSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 11, sumTemplateSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 12, sumPreviewSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 13, sumRegisteredSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 14, sumErrorSheets, styles.totalNumberStyle);
        writeNumericCell(totalRow, 15, sumGrandTotalSheets, styles.totalNumberStyle);
        writeTextCell(totalRow, 16, "", styles.totalStyle);
        writeTextCell(totalRow, 17, "", styles.totalStyle);
        writeTextCell(totalRow, 18, "", styles.totalStyle);

        // 自动筛选（截至 rowIdx - 1，将末行「有效记录合计」排除在筛选区域之外）
        if (rowIdx > 1)
        {
            sheet.setAutoFilter(new CellRangeAddress(0, rowIdx - 1, 0, headers.length - 1));
        }

        // 根据标题名称自适应列宽（兼顾大文本内容保底宽度：第0列日期时间、第4列印刷名称、第18列文件URL需更宽以防 ### 或截断）
        int[] minContentWidths = {21, 14, 12, 14, 30, 18, 14, 14, 14, 13, 20, 20, 20, 20, 20, 20, 12, 14, 38};
        for (int i = 0; i < headers.length; i++)
        {
            int minContent = i < minContentWidths.length ? minContentWidths[i] : 12;
            sheet.setColumnWidth(i, calculateColumnWidth(headers[i], minContent));
        }
    }

    /**
     * 按主键 ID 执行降序比较（用于打印时间相同或均为空时的次级排序）
     * <p>
     * 核心业务逻辑步骤：
     * 将可能为 {@code null} 的主键 ID 兜底转为 {@code 0L}，再调用 {@link Long#compare(long, long)} 反转比较顺序（{@code v2} 与 {@code v1} 比较）实现降序排列。
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 任一或两个入参为 {@code null} 时按 {@code 0L} 参与比较，不抛出 {@link NullPointerException}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildDetailsSheet(Workbook, List, Styles)} 的明细列表排序比较器；</li>
     *   <li>内部依赖：{@link Long#compare(long, long)}；</li>
     *   <li>下游交互：无数据库与外部服务交互；</li>
     *   <li>返回流向：返回比较结果（负数/0/正数）决定明细行排序位置。</li>
     * </ul>
     *
     * @param id1 第一条记录的主键 ID（可为 {@code null}）
     * @param id2 第二条记录的主键 ID（可为 {@code null}）
     * @return 降序比较结果：当 {@code id2 > id1} 返回正数，相等返回 {@code 0}，{@code id2 < id1} 返回负数
     */
    private static int compareIdDesc(Long id1, Long id2)
    {
        long v1 = id1 != null ? id1 : 0L;
        long v2 = id2 != null ? id2 : 0L;
        return Long.compare(v2, v1);
    }

    /**
     * 解析用于「总览」Sheet 聚合分组的申请主体唯一键
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>优先使用 {@code r.getTeacherId()}，生成 {@code "TID_<teacherId>"}，确保同名教师不误合且同 ID 教师稳定归组；</li>
     *   <li>若 {@code teacherId} 为空但 {@code teacherName} 非空，去除首尾空白后生成 {@code "NAME_<teacherName>"}；</li>
     *   <li>若教师信息均为空但 {@code studentName} 非空，去除首尾空白后生成 {@code "STU_<studentName>"}（支持纯学生申请独立汇总）；</li>
     *   <li>以上均缺失时统一归入 {@code "UNKNOWN"} 分组。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>对教师姓名与学生姓名做 {@code trim()} 归一化，防止因前后空格产生重复统计行；</li>
     *   <li>当同时存在 {@code teacherId} 与 {@code studentName} 时，总览按指导/申请教师归口统计（由 {@code teacherId} 决定键）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildOverviewSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：{@link EduPrintRecord#getTeacherId()}、{@link EduPrintRecord#getTeacherName()}、{@link EduPrintRecord#getStudentName()}、{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无外部服务交互；</li>
     *   <li>返回流向：返回分组 Key 字符串用于 {@code statMap} 的键定位。</li>
     * </ul>
     *
     * @param r 单条文印记录实体（非空）
     * @return 非空分组唯一键（前缀分别为 {@code TID_} / {@code NAME_} / {@code STU_} 或固定值 {@code UNKNOWN}）
     */
    private static String resolveTeacherKey(EduPrintRecord r)
    {
        if (r.getTeacherId() != null)
        {
            return "TID_" + r.getTeacherId();
        }
        if (StringUtils.isNotEmpty(r.getTeacherName()))
        {
            return "NAME_" + r.getTeacherName().trim();
        }
        if (StringUtils.isNotEmpty(r.getStudentName()))
        {
            return "STU_" + r.getStudentName().trim();
        }
        return "UNKNOWN";
    }

    /**
     * 解析「总览」Sheet 中展示的教师或申请学生名称
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code r.getTeacherName()} 非空，返回去除首尾空白后的教师姓名；</li>
     *   <li>否则若 {@code r.getStudentName()} 非空，返回 {@code "学生：" + studentName.trim()}，明确区分学生自主申请；</li>
     *   <li>两者均缺失时返回 {@link #DEFAULT_MISSING_NAME}（{@code "名称缺失／待核实"}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 不会返回 {@code null}；姓名两侧空白会被裁剪。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildOverviewSheet(Workbook, List, Styles)} 在首次创建 {@link TeacherStat} 时调用；</li>
     *   <li>内部依赖：{@link EduPrintRecord#getTeacherName()}、{@link EduPrintRecord#getStudentName()}、{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无外部服务交互；</li>
     *   <li>返回流向：赋值给 {@link TeacherStat#teacherName} 并写入总览 Sheet 第 0 列。</li>
     * </ul>
     *
     * @param r 单条文印记录实体（非空）
     * @return 用于「总览」表格展示的姓名字符串（非空）
     */
    private static String resolveTeacherDisplayName(EduPrintRecord r)
    {
        if (StringUtils.isNotEmpty(r.getTeacherName()))
        {
            return r.getTeacherName().trim();
        }
        if (StringUtils.isNotEmpty(r.getStudentName()))
        {
            return "学生：" + r.getStudentName().trim();
        }
        return DEFAULT_MISSING_NAME;
    }

    /**
     * 解析「明细」Sheet 中展示的申请人姓名（支持教师与学生双主体同时呈现）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>分别提取并裁剪 {@code teacherName} 与 {@code studentName}（为空时视为空串）；</li>
     *   <li>若教师与学生均非空，拼接为 {@code "<教师> / 学生：<学生>"} 以便细粒度回溯具体经手学生；</li>
     *   <li>若仅教师非空则返回教师姓名；若仅学生非空则返回 {@code "学生：<学生>"}；</li>
     *   <li>若两者均为空则返回 {@link #DEFAULT_MISSING_NAME}（{@code "名称缺失／待核实"}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 仅含空白字符的姓名经 {@code trim()} 后视为空串处理，最终均能兜底返回非空字符串。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：{@link EduPrintRecord#getTeacherName()}、{@link EduPrintRecord#getStudentName()}、{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无外部服务交互；</li>
     *   <li>返回流向：经 {@link #writeTextCell} 防公式注入转义后写入明细 Sheet 第 1 列（教师姓名）。</li>
     * </ul>
     *
     * @param r 单条文印记录实体（非空）
     * @return 用于「明细」表格展示的申请人描述文本（非空）
     */
    private static String resolveDetailApplicantName(EduPrintRecord r)
    {
        String teacher = StringUtils.isNotEmpty(r.getTeacherName()) ? r.getTeacherName().trim() : "";
        String student = StringUtils.isNotEmpty(r.getStudentName()) ? r.getStudentName().trim() : "";
        if (!teacher.isEmpty() && !student.isEmpty())
        {
            return teacher + " / 学生：" + student;
        }
        if (!teacher.isEmpty())
        {
            return teacher;
        }
        if (!student.isEmpty())
        {
            return "学生：" + student;
        }
        return DEFAULT_MISSING_NAME;
    }

    /**
     * 将数据库状态编码转换为中文业务状态标签
     * <p>
     * 核心业务逻辑步骤：
     * <ul>
     *   <li>{@code "1"} → {@code "已完成"}；</li>
     *   <li>{@code "0"} → {@code "待打印"}；</li>
     *   <li>{@code "2"} → {@code "已作废"}；</li>
     *   <li>其他非空未知编码原样透传便于排查，{@code null} 返回 {@code "未知"}。</li>
     * </ul>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * {@code status} 为 {@code null} 时返回 {@code "未知"}；遇到未来新增状态码时原样输出而非静默吞掉。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：写入明细 Sheet 第 16 列（状态）。</li>
     * </ul>
     *
     * @param status 印刷记录状态编码（{@code "0"}=待打印，{@code "1"}=已完成，{@code "2"}=已作废，可为 {@code null}）
     * @return 对应的中文状态展示文本（非空）
     */
    private static String resolveStatusText(String status)
    {
        if ("1".equals(status)) return "已完成";
        if ("0".equals(status)) return "待打印";
        if ("2".equals(status)) return "已作废";
        return status != null ? status : "未知";
    }

    /**
     * 生成「明细」Sheet 第 17 列「数据说明」展示文本
     * <p>
     * 核心业务逻辑步骤：
     * 当前固定返回 {@code "正常登记"}（保留以 {@link EduPrintRecord} 为入参的扩展口，便于后续按记录数据特征补充异常标注）。
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 当前实现不解引用 {@code r}，传入 {@code null} 亦安全返回 {@code "正常登记"}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：写入明细 Sheet 第 17 列（数据说明）。</li>
     * </ul>
     *
     * @param r 单条文印记录实体（保留扩展入参）
     * @return 数据说明文本（当前恒为 {@code "正常登记"}）
     */
    private static String resolveDataRemark(EduPrintRecord r)
    {
        return "正常登记";
    }

    /**
     * 向指定行和列写入经过防公式注入转义的文本单元格
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>在 {@code row} 的第 {@code col} 列创建单元格；</li>
     *   <li>调用 {@link #sanitizeFormulaText(String)} 对 {@code value} 进行 Excel 公式注入安全处理；</li>
     *   <li>将安全文本写入单元格并应用 {@code style}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 当 {@code value} 为 {@code null} 时自动转为空字符串 {@code ""}；当以 {@code =}、{@code +}、{@code -}、{@code @} 开头时前置单引号 {@code '}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildOverviewSheet(Workbook, List, Styles)}、{@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：{@link #sanitizeFormulaText(String)}；</li>
     *   <li>下游交互：操作 Apache POI {@link Row#createCell(int)} 与 {@link Cell}；</li>
     *   <li>返回流向：无返回值，直接更新目标 {@link Row} 中的单元格内容与样式。</li>
     * </ul>
     *
     * @param row   目标行对象（非空）
     * @param col   目标列索引（从 0 开始）
     * @param value 待写入文本内容（可为 {@code null}）
     * @param style 单元格样式（非空）
     */
    private static void writeTextCell(Row row, int col, String value, CellStyle style)
    {
        Cell cell = row.createCell(col);
        // 防 Excel 公式注入 (=, +, -, @)
        String safeValue = sanitizeFormulaText(value);
        cell.setCellValue(safeValue);
        cell.setCellStyle(style);
    }

    /**
     * 向指定行和列写入长整型数值单元格
     * <p>
     * 核心业务逻辑步骤：
     * 在 {@code row} 的第 {@code col} 列创建单元格，将 {@code long} 数值转换为 {@code double} 写入（确保 Excel 识别为可计算数值而非文本），并应用数字千分位样式 {@code style}。
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 常规业务计数与纸张张数远低于 {@code double} 53 位尾数精度上限（{@code 9e15}），不会产生精度丢失。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildOverviewSheet(Workbook, List, Styles)}、{@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：操作 Apache POI {@link Row#createCell(int)} 与 {@link Cell}；</li>
     *   <li>返回流向：无返回值，直接更新目标 {@link Row} 中的数值单元格。</li>
     * </ul>
     *
     * @param row   目标行对象（非空）
     * @param col   目标列索引（从 0 开始）
     * @param value 待写入的整数值
     * @param style 数值单元格样式（非空，通常为右对齐千分位格式）
     */
    private static void writeNumericCell(Row row, int col, long value, CellStyle style)
    {
        Cell cell = row.createCell(col);
        cell.setCellValue((double) value);
        cell.setCellStyle(style);
    }

    /**
     * 解析并规范化对外公网访问基址（去除末尾多余斜杠）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>读取注入字段 {@link #publicBaseUrl}，若为空则回退至 {@link #DEFAULT_PUBLIC_BASE_URL}（{@code https://doupi.cloud}）；</li>
     *   <li>循环剥离末尾所有 {@code '/'} 字符，保证后续与 {@code "/profile/..."} 拼接时不会出现双斜杠；</li>
     *   <li>若剥离后变成空字符串，兜底返回 {@link #DEFAULT_PUBLIC_BASE_URL}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有实例方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 当配置误设为 {@code "/"} 或纯空白字符串时，通过二次判空兜底确保始终返回合法域名基址。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：作为 {@code baseUrl} 参数传入 {@link #writeLinkCell} 用于附件地址归一化。</li>
     * </ul>
     *
     * @return 末尾不含 {@code '/'} 的公网基址字符串（非空）
     */
    private String resolvePublicBaseUrl()
    {
        String base = StringUtils.isNotEmpty(publicBaseUrl) ? publicBaseUrl.trim() : DEFAULT_PUBLIC_BASE_URL;
        while (base.endsWith("/"))
        {
            base = base.substring(0, base.length() - 1);
        }
        return StringUtils.isNotEmpty(base) ? base : DEFAULT_PUBLIC_BASE_URL;
    }

    /**
     * 将数据库中的附件地址规范化为可直接访问的统一公网链接
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code rawUrl} 为空或去除首尾空白后为空串，直接返回 {@code null}；</li>
     *   <li>对 {@code baseUrl} 做判空兜底（默认 {@link #DEFAULT_PUBLIC_BASE_URL}）并剥离末尾多余斜杠；</li>
     *   <li>若 {@code rawUrl} 以 {@code "/profile/"} 开头（站内相对路径），拼接 {@code normalizedBase + trimmed} 返回；</li>
     *   <li>若 {@code rawUrl} 以 {@code http://} 或 {@code https://} 开头（忽略大小写），解析协议头后的首个路径分隔符 {@code '/'}：若路径部分（忽略大小写）以 {@code "/profile/"} 开头，则丢弃原协议/IP/域名（如历史内网 IP 或 HTTP 域名）并统一替换为 {@code normalizedBase + pathPart}；否则视为合法外部链接原样返回；</li>
     *   <li>其余非 HTTP(S) 且非 {@code /profile/} 的路径（如微信本地导出相对路径 {@code files/file_...}）返回 {@code null}，避免生成点击报错的假超链接。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 公开静态工具方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>大小写兼容：协议前缀与 {@code /profile/} 校验均先转小写再匹配；</li>
     *   <li>无路径的纯域名 URL（{@code pathStart <= 0}）原样保留返回；</li>
     *   <li>未上传的相对路径返回 {@code null} 交由上层渲染提示文本。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #writeLinkCell(Row, int, String, CellStyle, CellStyle, Workbook, String)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无外部服务交互；</li>
     *   <li>返回流向：返回规范化后的公网 URL 或 {@code null}，供 {@link #writeLinkCell} 决定生成超链接还是未上传提示文本。</li>
     * </ul>
     *
     * @param rawUrl  原始附件地址字符串（可为 {@code null}、相对路径或完整 URL）
     * @param baseUrl 目标公网基址（可为 {@code null}，为空时回退 {@link #DEFAULT_PUBLIC_BASE_URL}）
     * @return 规范化后的公网可访问 URL；当入参为空或属于未上传的本地相对路径时返回 {@code null}
     */
    public static String normalizeExportAttachmentUrl(String rawUrl, String baseUrl)
    {
        if (StringUtils.isEmpty(rawUrl))
        {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty())
        {
            return null;
        }
        String normalizedBase = StringUtils.isNotEmpty(baseUrl) ? baseUrl.trim() : DEFAULT_PUBLIC_BASE_URL;
        while (normalizedBase.endsWith("/"))
        {
            normalizedBase = normalizedBase.substring(0, normalizedBase.length() - 1);
        }

        String lower = trimmed.toLowerCase();
        if (trimmed.startsWith("/profile/"))
        {
            return normalizedBase + trimmed;
        }
        if (lower.startsWith("http://") || lower.startsWith("https://"))
        {
            // 定位 "://" 后的第一个 '/'，提取路径部分以识别历史 IP 或 HTTP 站点下的 /profile/ 站内文件
            int schemeEnd = trimmed.indexOf("://") + 3;
            int pathStart = trimmed.indexOf('/', schemeEnd);
            if (pathStart > 0)
            {
                String pathPart = trimmed.substring(pathStart);
                if (pathPart.toLowerCase().startsWith("/profile/"))
                {
                    return normalizedBase + pathPart;
                }
            }
            return trimmed;
        }
        return null;
    }

    /**
     * 对 URL 路径中的空格、中文等特殊字符做安全百分号编码，确保 Apache POI 与 Excel/WPS 超链接始终可点击打开
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>查找 {@code "://"} 与协议主机后的首个 {@code '/'}，将 URL 拆分为 {@code authority}（协议+域名端口）与 {@code rest}（路径+查询+锚点）；若无协议或无路径部分则直接原样返回；</li>
     *   <li>在 {@code rest} 中定位首个 {@code '?'} 与 {@code '#'}，分离出纯 {@code path} 与 {@code suffix}（查询串与片段原样保留）；</li>
     *   <li>逐字符扫描 {@code path}：
     *     <ul>
     *       <li>若为 {@code '/'} 或 RFC 3986 非保留/子分隔符（{@link #isUnreservedOrSubDelim(char)}），原样保留；</li>
     *       <li>若已是以 {@code '%'} 开头且后跟两个合法十六进制字符（{@link #isHexDigit(char)}）的合法百分号编码序列，整段跳过 3 个字符避免二次编码；</li>
     *       <li>其余字符（如空格、中文字符、括号外特殊符号等）按 UTF-8 字节流逐字节转换为大写 {@code %XX} 百分号编码；</li>
     *     </ul>
     *   </li>
     *   <li>拼接 {@code authority + encodedPath + suffix} 返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>避免二次编码：已编码的 {@code %20} 等不会被错误编码为 {@code %2520}；</li>
     *   <li>不依赖 {@link java.net.URLEncoder} 对整串编码，防止把路径分隔符 {@code '/'} 编成 {@code %2F} 或把空格编成 {@code '+'}.</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #writeLinkCell(Row, int, String, CellStyle, CellStyle, Workbook, String)}；</li>
     *   <li>内部依赖：{@link #isUnreservedOrSubDelim(char)}、{@link #isHexDigit(char)}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回符合 URI 规范的地址字符串，赋值给 Apache POI {@link Hyperlink#setAddress(String)}。</li>
     * </ul>
     *
     * @param url 经 {@link #normalizeExportAttachmentUrl(String, String)} 规范化后的 URL 字符串（非空）
     * @return 路径部分已完成 UTF-8 百分号编码、可直接写入 Excel 超链接的 URI 字符串
     */
    private static String encodeUrlForHyperlink(String url)
    {
        int schemeEnd = url.indexOf("://");
        if (schemeEnd < 0)
        {
            return url;
        }
        int pathStart = url.indexOf('/', schemeEnd + 3);
        if (pathStart < 0)
        {
            return url;
        }
        String authority = url.substring(0, pathStart);
        String rest = url.substring(pathStart);
        int queryIdx = rest.indexOf('?');
        int hashIdx = rest.indexOf('#');
        int splitIdx = -1;
        if (queryIdx >= 0 && hashIdx >= 0)
        {
            splitIdx = Math.min(queryIdx, hashIdx);
        }
        else if (queryIdx >= 0)
        {
            splitIdx = queryIdx;
        }
        else if (hashIdx >= 0)
        {
            splitIdx = hashIdx;
        }
        String path = splitIdx >= 0 ? rest.substring(0, splitIdx) : rest;
        String suffix = splitIdx >= 0 ? rest.substring(splitIdx) : "";

        StringBuilder encodedPath = new StringBuilder(path.length() + 16);
        int len = path.length();
        for (int i = 0; i < len; i++)
        {
            char c = path.charAt(i);
            if (c == '/' || isUnreservedOrSubDelim(c))
            {
                encodedPath.append(c);
            }
            else if (c == '%' && i + 2 < len && isHexDigit(path.charAt(i + 1)) && isHexDigit(path.charAt(i + 2)))
            {
                // 已存在的合法 %XX 编码直接透传并推进游标，防止重复编码破坏原文件路径
                encodedPath.append(c).append(path.charAt(i + 1)).append(path.charAt(i + 2));
                i += 2;
            }
            else
            {
                byte[] bytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                for (byte b : bytes)
                {
                    encodedPath.append('%');
                    encodedPath.append(Character.toUpperCase(Character.forDigit((b >> 4) & 0xF, 16)));
                    encodedPath.append(Character.toUpperCase(Character.forDigit(b & 0xF, 16)));
                }
            }
        }
        return authority + encodedPath + suffix;
    }

    /**
     * 判断字符是否属于 RFC 3986 URI 路径允许直接出现的非保留字符（unreserved）或子分隔符/路径合法字符
     * <p>
     * 核心业务逻辑步骤：
     * 检查字符 {@code c} 是否为 ASCII 字母、数字、非保留符号（{@code - . _ ~}）或子分隔符及路径常用安全符号（{@code ! $ & ' ( ) * + , ; = : @}）。
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，无事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 空格、中文字符、{@code %}、{@code ?}、{@code #} 等均返回 {@code false}，由调用方按需编码处理。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #encodeUrlForHyperlink(String)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：布尔判定结果控制字符是否跳过百分号编码。</li>
     * </ul>
     *
     * @param c 待检查的单个字符
     * @return {@code true} 表示无需百分号编码可直接保留；{@code false} 表示需要编码或特殊处理
     */
    private static boolean isUnreservedOrSubDelim(char c)
    {
        return (c >= 'A' && c <= 'Z')
                || (c >= 'a' && c <= 'z')
                || (c >= '0' && c <= '9')
                || c == '-' || c == '.' || c == '_' || c == '~'
                || c == '!' || c == '$' || c == '&' || c == '\''
                || c == '(' || c == ')' || c == '*' || c == '+'
                || c == ',' || c == ';' || c == '=' || c == ':' || c == '@';
    }

    /**
     * 判断字符是否为合法的十六进制数字字符（0-9、a-f、A-F）
     * <p>
     * 核心业务逻辑步骤：
     * 校验字符 {@code c} 是否落在 {@code '0'-'9'}、{@code 'a'-'f'} 或 {@code 'A'-'F'} 区间。
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，无事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * 纯字符区间判断，无异常抛出风险。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #encodeUrlForHyperlink(String)}（用于识别已存在的 {@code %XX} 转义序列）；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回布尔值辅助跳过合法百分号编码片段。</li>
     * </ul>
     *
     * @param c 待检查的单个字符
     * @return {@code true} 表示是合法十六进制字符；否则返回 {@code false}
     */
    private static boolean isHexDigit(char c)
    {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /**
     * 向「明细」Sheet 写入文件下载链接单元格（支持 URL 规范化、超链接绑定与未上传路径提示降级）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code url} 为空，写入空字符串并应用普通文本样式 {@code textStyle} 后直接返回；</li>
     *   <li>调用 {@link #normalizeExportAttachmentUrl(String, String)} 规范化地址：若返回 {@code null}（如微信本地相对路径 {@code files/file_...}），以 {@code "未上传（仅本地路径：<trimmed>）"} 纯文本写入（并做防公式注入转义），不伪造不可达死链；</li>
     *   <li>将规范化后的 URL 做防公式注入转义作为单元格展示文本，同时调用 {@link #encodeUrlForHyperlink(String)} 生成编码后的超链接目标地址；</li>
     *   <li>在 {@code try-catch} 中通过 {@link Workbook#getCreationHelper()} 创建 {@link HyperlinkType#URL} 超链接并绑定到单元格，同时应用蓝色下划线 {@code linkStyle}；若底层创建/设置超链接异常（例如 URL 长度超 Excel 限制或格式异常），降级保留文本内容并应用 {@code textStyle}。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空 URL 与未上传本地路径均安全降级为普通文本，不生成无效超链接；</li>
     *   <li>捕获 {@link Exception} 后回退样式为 {@code textStyle}，确保单行异常超链接不会中断整份台账导出。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}、{@link #normalizeExportAttachmentUrl(String, String)}、{@link #sanitizeFormulaText(String)}、{@link #encodeUrlForHyperlink(String)}；</li>
     *   <li>下游交互：调用 Apache POI {@link CreationHelper#createHyperlink(HyperlinkType)} 与 {@link Cell#setHyperlink(Hyperlink)}；</li>
     *   <li>返回流向：无返回值，直接更新明细 Sheet 第 18 列（文件下载链接）单元格。</li>
     * </ul>
     *
     * @param row       目标明细行（非空）
     * @param col       目标列索引（固定为第 18 列）
     * @param url       数据库存储的原始附件路径（可为 {@code null}）
     * @param textStyle 普通文本单元格样式（非空，用于空白/提示文本或超链接降级）
     * @param linkStyle 超链接单元格样式（非空，蓝色单下划线）
     * @param wb        所属工作簿对象（非空，用于获取 {@link CreationHelper}）
     * @param baseUrl   公网基址（非空）
     */
    private static void writeLinkCell(Row row, int col, String url, CellStyle textStyle, CellStyle linkStyle, Workbook wb, String baseUrl)
    {
        Cell cell = row.createCell(col);
        if (StringUtils.isEmpty(url))
        {
            cell.setCellValue("");
            cell.setCellStyle(textStyle);
            return;
        }
        String trimmed = url.trim();
        String normalizedUrl = normalizeExportAttachmentUrl(trimmed, baseUrl);
        if (normalizedUrl == null)
        {
            // 非法/未上传的本地导出相对路径（如 files/file_...），以纯文本明确提示，不伪造死链
            cell.setCellValue(sanitizeFormulaText("未上传（仅本地路径：" + trimmed + "）"));
            cell.setCellStyle(textStyle);
            return;
        }

        String safeDisplay = sanitizeFormulaText(normalizedUrl);
        String hyperlinkAddress = encodeUrlForHyperlink(normalizedUrl);
        cell.setCellValue(safeDisplay);
        try
        {
            CreationHelper createHelper = wb.getCreationHelper();
            Hyperlink link = createHelper.createHyperlink(HyperlinkType.URL);
            link.setAddress(hyperlinkAddress);
            cell.setHyperlink(link);
            cell.setCellStyle(linkStyle);
        }
        catch (Exception e)
        {
            // 当个别超长或特殊 URL 触发 POI 超链接校验异常时，保留可复制的文本展示并降级样式，保证整表导出不中断
            cell.setCellStyle(textStyle);
        }
    }

    /**
     * 根据标题名称的实际视觉显示宽度计算自适应列宽（充分计算中文双字符宽度与自动筛选箭头余量）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code header} 为空或 {@code null}，直接按 {@code max(minContentWidth, 12) * 256} 返回；</li>
     *   <li>遍历表头字符：非 ASCII 字符（{@code c > 127}，如中文及全角括号）按 2 个半角宽度累加，ASCII 字符按 1 个半角宽度累加；</li>
     *   <li>在表头视觉宽度基础上额外增加 5 个半角字符余量，防止启用 {@code setAutoFilter} 后表头右侧下拉箭头遮挡文字；</li>
     *   <li>与业务传入的 {@code minContentWidth} 取较大值，并限制在 {@code [12, 60]} 个字符区间内（避免极端窄列或超宽列破坏版面），最终换算为 POI 所需的 {@code 1/256} 字符单位。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * {@code header == null} 或空串安全兜底；列宽字符数上下限钳制在 12 到 60 之间。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #buildOverviewSheet(Workbook, List, Styles)}、{@link #buildDetailsSheet(Workbook, List, Styles)}；</li>
     *   <li>内部依赖：{@link Math#ceil(double)}、{@link Math#max(int, int)}、{@link Math#min(int, int)}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回值直接传入 {@link Sheet#setColumnWidth(int, int)}。</li>
     * </ul>
     * 
     * @param header 表头标题名称（可为 {@code null} 或空串）
     * @param minContentWidth 内容保底最小半角字符宽度
     * @return 适合 {@code sheet.setColumnWidth} 的宽度值（单位：{@code 1/256} 字符宽度）
     */
    private static int calculateColumnWidth(String header, int minContentWidth)
    {
        if (header == null || header.isEmpty())
        {
            return Math.max(minContentWidth, 12) * 256;
        }

        double headerDisplayWidth = 0.0;
        for (char c : header.toCharArray())
        {
            if (c > 127)
            {
                headerDisplayWidth += 2.0;
            }
            else
            {
                headerDisplayWidth += 1.0;
            }
        }

        // 预留自动筛选下拉箭头按钮与边距宽度（5个半角字符）
        int requiredWidthByHeader = (int) Math.ceil(headerDisplayWidth) + 5;
        int finalChars = Math.max(requiredWidthByHeader, minContentWidth);
        // 列宽钳制在 [12, 60] 字符范围内，兼顾日期/数字不被截断为 ### 与超长 URL 不致整页过宽
        finalChars = Math.max(12, Math.min(finalChars, 60));

        return finalChars * 256;
    }

    /**
     * 对导出文本执行防 Excel 公式注入（CSV/Spreadsheet Formula Injection）安全转义
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code text} 为 {@code null}，安全返回空字符串 {@code ""}；</li>
     *   <li>检查文本是否以 Excel/WPS 触发公式或命令执行的危险前缀字符开头（{@code =}、{@code +}、{@code -}、{@code @}）；</li>
     *   <li>若命中上述前缀，在文本最前方拼接单引号 {@code '}，强制表格软件将其按纯文本字面量渲染，否则原样返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验标注说明：
     * 私有静态安全辅助方法，不涉及事务、权限或校验注解。
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code text == null} 时返回 {@code ""}，避免 POI 写入空指针或显示不一致；</li>
     *   <li>正常负数通过 {@link #writeNumericCell} 写入，不经过本方法，因此不会误伤纯数值列。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #writeTextCell(Row, int, String, CellStyle)}、{@link #writeLinkCell(Row, int, String, CellStyle, CellStyle, Workbook, String)}；</li>
     *   <li>内部依赖：无；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回转义后的安全文本写入 {@link Cell#setCellValue(String)}。</li>
     * </ul>
     *
     * @param text 待写入单元格的原始文本（可为 {@code null}）
     * @return 经过公式注入防护处理的安全字符串（非空）
     */
    private static String sanitizeFormulaText(String text)
    {
        if (text == null)
        {
            return "";
        }
        if (text.startsWith("=") || text.startsWith("+") || text.startsWith("-") || text.startsWith("@"))
        {
            return "'" + text;
        }
        return text;
    }

    /**
     * 内部样式辅助类（集中创建并复用工作簿级 {@link CellStyle} 与 {@link Font}，避免超出 Excel 样式数量上限）
     * <p>
     * 所属分层：内部静态辅助类（隶属于 {@link PrintLedgerExportServiceImpl}）
     * <p>
     * 所属模块：教务管理 - 文印台账导出子模块（{@code doupi-edu}）
     * <p>
     * 核心职责与整体功能定位：
     * 在单次工作簿导出开始时统一初始化表头、普通文本、居中文本、千分位数字、日期时间、超链接及合计行样式，供「总览」和「明细」两个 Sheet 全局复用。
     * <p>
     * 依赖的核心组件 / 工具 / 第三方库：
     * Apache POI {@link Workbook}、{@link DataFormat}、{@link Font}、{@link CellStyle}、{@link IndexedColors}、{@link BorderStyle}。
     * <p>
     * 业务定位与适用场景：
     * Excel {@code .xlsx} 对同一工作簿内的样式对象数量存在上限，且重复创建样式会显著拖慢导出性能并增大文件体积，故集中预建 9 套复用样式。
     * <p>
     * 【调用总览】
     * <ul>
     *   <li>上游调用方：本类 {@link #exportLedgerToStream(OutputStream, List)} 实例化并传入 {@link #buildOverviewSheet} 与 {@link #buildDetailsSheet}；</li>
     *   <li>下游依赖关系：直接调用 Apache POI {@link Workbook#createDataFormat()}、{@link Workbook#createFont()}、{@link Workbook#createCellStyle()}。</li>
     * </ul>
     */
    private static class Styles
    {
        /** 表头单元格样式（10pt 微软雅黑加粗、水平/垂直居中、25% 浅灰底色、细边框） */
        final CellStyle headerStyle;

        /** 普通左对齐文本单元格样式（10pt 微软雅黑常规、垂直居中、细边框） */
        final CellStyle textStyle;

        /** 居中对齐文本单元格样式（用于年级、纸张类型、单/双面、状态等短编码列） */
        final CellStyle textCenterStyle;

        /** 整数千分位数字样式（右对齐、格式 {@code #,##0}、10pt 微软雅黑常规） */
        final CellStyle numberStyle;

        /** 日期时间单元格样式（水平/垂直居中、格式 {@code yyyy-mm-dd hh:mm:ss}） */
        final CellStyle dateStyle;

        /** 超链接单元格样式（10pt 微软雅黑、蓝色字体、单下划线、垂直居中） */
        final CellStyle linkStyle;

        /** 合计行左对齐文本样式（10pt 微软雅黑加粗、柠檬浅黄底色、细边框） */
        final CellStyle totalStyle;

        /** 合计行居中文本样式（用于明细合计行中的 {@code "-"} 占位单元格） */
        final CellStyle totalCenterStyle;

        /** 合计行数值样式（右对齐、千分位格式 {@code #,##0}、加粗、柠檬浅黄底色） */
        final CellStyle totalNumberStyle;

        /**
         * 初始化工作簿全套复用样式对象
         * <p>
         * 核心业务逻辑步骤：
         * 创建常规字体、加粗字体与蓝色下划线链接字体，随后依次构建表头、文本、超链接、居中文本、数字、日期及三种合计行样式并统一设置细灰色边框。
         * <p>
         * 事务 / 权限 / 参数校验标注说明：
         * 私有构造器，不涉及事务、权限或校验注解。
         * <p>
         * 边界情况与异常处理：
         * {@code wb} 必须非空，否则会抛出 {@link NullPointerException}。
         * <p>
         * 【调用链路】
         * <ul>
         *   <li>上游调用方：{@link PrintLedgerExportServiceImpl#exportLedgerToStream(OutputStream, List)}；</li>
         *   <li>内部依赖：{@link #setBorders(CellStyle)}；</li>
         *   <li>下游交互：Apache POI {@link Workbook} 样式与字体工厂方法；</li>
         *   <li>返回流向：构造完成的 {@link Styles} 实例传递至各 Sheet 构建方法。</li>
         * </ul>
         *
         * @param wb 所属 {@link Workbook} 工作簿实例（非空）
         */
        Styles(Workbook wb)
        {
            DataFormat format = wb.createDataFormat();

            Font regularFont = wb.createFont();
            regularFont.setFontName("Microsoft YaHei");
            regularFont.setFontHeightInPoints((short) 10);

            Font boldFont = wb.createFont();
            boldFont.setFontName("Microsoft YaHei");
            boldFont.setFontHeightInPoints((short) 10);
            boldFont.setBold(true);

            Font linkFont = wb.createFont();
            linkFont.setFontName("Microsoft YaHei");
            linkFont.setFontHeightInPoints((short) 10);
            linkFont.setColor(IndexedColors.BLUE.getIndex());
            linkFont.setUnderline(Font.U_SINGLE);

            // 表头样式
            headerStyle = wb.createCellStyle();
            headerStyle.setFont(boldFont);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setBorders(headerStyle);

            // 文本样式
            textStyle = wb.createCellStyle();
            textStyle.setFont(regularFont);
            textStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            setBorders(textStyle);

            // 超链接样式
            linkStyle = wb.createCellStyle();
            linkStyle.setFont(linkFont);
            linkStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            setBorders(linkStyle);

            textCenterStyle = wb.createCellStyle();
            textCenterStyle.setFont(regularFont);
            textCenterStyle.setAlignment(HorizontalAlignment.CENTER);
            textCenterStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            setBorders(textCenterStyle);

            // 数字样式
            numberStyle = wb.createCellStyle();
            numberStyle.setFont(regularFont);
            numberStyle.setAlignment(HorizontalAlignment.RIGHT);
            numberStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            numberStyle.setDataFormat(format.getFormat("#,##0"));
            setBorders(numberStyle);

            // 日期样式
            dateStyle = wb.createCellStyle();
            dateStyle.setFont(regularFont);
            dateStyle.setAlignment(HorizontalAlignment.CENTER);
            dateStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            dateStyle.setDataFormat(format.getFormat("yyyy-mm-dd hh:mm:ss"));
            setBorders(dateStyle);

            // 合计行样式
            totalStyle = wb.createCellStyle();
            totalStyle.setFont(boldFont);
            totalStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            totalStyle.setFillForegroundColor(IndexedColors.LEMON_CHIFFON.getIndex());
            totalStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setBorders(totalStyle);

            totalCenterStyle = wb.createCellStyle();
            totalCenterStyle.setFont(boldFont);
            totalCenterStyle.setAlignment(HorizontalAlignment.CENTER);
            totalCenterStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            totalCenterStyle.setFillForegroundColor(IndexedColors.LEMON_CHIFFON.getIndex());
            totalCenterStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setBorders(totalCenterStyle);

            totalNumberStyle = wb.createCellStyle();
            totalNumberStyle.setFont(boldFont);
            totalNumberStyle.setAlignment(HorizontalAlignment.RIGHT);
            totalNumberStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            totalNumberStyle.setDataFormat(format.getFormat("#,##0"));
            totalNumberStyle.setFillForegroundColor(IndexedColors.LEMON_CHIFFON.getIndex());
            totalNumberStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setBorders(totalNumberStyle);
        }

        /**
         * 为指定单元格样式统一设置四边浅灰细实线边框
         * <p>
         * 核心业务逻辑步骤：
         * 依次将上、下、左、右边框设为 {@link BorderStyle#THIN}，边框颜色统一设为 {@link IndexedColors#GREY_40_PERCENT}。
         * <p>
         * 事务 / 权限 / 参数校验标注说明：
         * 私有静态辅助方法，无事务、权限或校验注解。
         * <p>
         * 边界情况与异常处理：
         * {@code style} 需为非空样式对象。
         * <p>
         * 【调用链路】
         * <ul>
         *   <li>上游调用方：{@link Styles#Styles(Workbook)}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：Apache POI {@link CellStyle} 边框设置接口；</li>
         *   <li>返回流向：无返回值，直接修改传入 {@code style} 属性。</li>
         * </ul>
         *
         * @param style 待配置边框的单元格样式对象（非空）
         */
        private static void setBorders(CellStyle style)
        {
            style.setBorderBottom(BorderStyle.THIN);
            style.setBottomBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
            style.setBorderTop(BorderStyle.THIN);
            style.setTopBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
            style.setBorderLeft(BorderStyle.THIN);
            style.setLeftBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
            style.setBorderRight(BorderStyle.THIN);
            style.setRightBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
        }
    }

    /**
     * 教师/申请主体维度文印统计聚合实体（用于构建 Sheet 0「总览」每一行聚合数据）
     * <p>
     * 所属分层：内部静态数据聚合类（隶属于 {@link PrintLedgerExportServiceImpl}）
     * <p>
     * 所属模块：教务管理 - 文印台账导出子模块（{@code doupi-edu}）
     * <p>
     * 核心职责与整体功能定位：
     * 按单据状态（已完成 {@code "1"}、待打印 {@code "0"}、已作废 {@code "2"}）和纸张规格（8K、16K、其他）累计单个教师/学生的文印次数、印刷份数与耗纸张数。
     * <p>
     * 依赖的核心组件 / 工具 / 第三方库：
     * 领域实体 {@link EduPrintRecord}。
     * <p>
     * 业务定位与适用场景：
     * 配合 {@link #buildOverviewSheet(Workbook, List, Styles)} 中的 {@code LinkedHashMap} 完成单次内存遍历聚合，避免多次遍历或额外数据库分组查询。
     * <p>
     * 【调用总览】
     * <ul>
     *   <li>上游调用方：{@link PrintLedgerExportServiceImpl#buildOverviewSheet(Workbook, List, Styles)}；</li>
     *   <li>下游依赖关系：读取 {@link EduPrintRecord} 的 {@code status}、{@code totalPages}、{@code errorCount}、{@code printCount}、{@code paperType}、{@code paperGoodsName} 字段。</li>
     * </ul>
     */
    private static class TeacherStat
    {
        /** 总览行展示的教师或申请学生名称（由 {@link #resolveTeacherDisplayName(EduPrintRecord)} 生成） */
        final String teacherName;

        /** 已完成登记次数（对应 {@code status = "1"} 的记录条数） */
        long completedJobs = 0;

        /** 待打印登记次数（对应 {@code status = "0"} 的记录条数） */
        long pendingJobs = 0;

        /** 已作废登记次数（对应 {@code status = "2"} 的记录条数，仅内部记录留档，不输出到总览展示列） */
        long cancelledJobs = 0;

        /** 已完成印刷份数累计（仅统计 {@code status = "1"} 记录的 {@code printCount} 之和） */
        long completedPrintCount = 0;

        /** 8K 纸张已完成耗纸张数（含 {@code totalPages + errorCount}） */
        long completed8kSheets = 0;

        /** 16K 纸张已完成耗纸张数（含 {@code totalPages + errorCount}） */
        long completed16kSheets = 0;

        /** 其他规格纸张已完成耗纸张数（含 {@code totalPages + errorCount}） */
        long completedOtherSheets = 0;

        /** 已完成总耗纸张数（等于 {@code completed8kSheets + completed16kSheets + completedOtherSheets}） */
        long completedTotalSheets = 0;

        /** 待打印预占纸张张数（对应 {@code status = "0"} 记录的 {@code totalPages} 之和，不含错误损耗） */
        long pendingReservedSheets = 0;

        /**
         * 构造指定教师/申请主体的统计累加器
         * <p>
         * 核心业务逻辑步骤：保存标准化后的展示名称并初始化各计数器为 0。
         * <p>
         * 事务 / 权限 / 参数校验标注说明：私有构造器，无注解。
         * <p>
         * 边界情况与异常处理：无。
         * <p>
         * 【调用链路】
         * <ul>
         *   <li>上游调用方：{@link PrintLedgerExportServiceImpl#buildOverviewSheet(Workbook, List, Styles)}；</li>
         *   <li>内部依赖：无；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：返回新创建的 {@link TeacherStat} 实例存入 {@code statMap}。</li>
         * </ul>
         *
         * @param teacherName 展示用教师或学生姓名（非空）
         */
        TeacherStat(String teacherName)
        {
            this.teacherName = teacherName;
        }

        /**
         * 将单条文印记录的用量指标累加到当前教师统计实例中
         * <p>
         * 核心业务逻辑步骤：
         * <ol>
         *   <li>提取 {@code totalPages}、{@code errorCount}、{@code printCount}（{@code null} 均按 {@code 0L} 兜底），计算单条实际耗纸 {@code effectiveSheets = totalPages + errorCount}；</li>
         *   <li>将 {@code paperType} 与 {@code paperGoodsName} 转大写后匹配是否包含 {@code "8K"} 或 {@code "16K"}，以识别纸张规格分类；</li>
         *   <li>若状态为 {@code "1"}（已完成）：累加已完成次数、已完成份数，按 8K / 16K / 其他分桶累加 {@code effectiveSheets}，并累加 {@code completedTotalSheets}；</li>
         *   <li>若状态为 {@code "0"}（待打印）：累加待打印次数，并将登记的 {@code totalPages} 计入 {@code pendingReservedSheets}（预占张数）；</li>
         *   <li>若状态为 {@code "2"}（已作废）：仅递增 {@code cancelledJobs}，不计入任何纸张消耗或预占指标。</li>
         * </ol>
         * <p>
         * 事务 / 权限 / 参数校验标注说明：
         * 包级私有实例方法，不涉及事务、权限或校验注解。
         * <p>
         * 边界情况与异常处理：
         * <ul>
         *   <li>数值字段与纸张字段为 {@code null} 时均安全兜底，不发生空指针；</li>
         *   <li>同时包含 {@code "8K"} 和 {@code "16K"} 的极罕见脏名称会因 {@code if (is8k) ... else if (is16k)} 优先归入 8K，避免重复计数。</li>
         * </ul>
         * <p>
         * 【调用链路】
         * <ul>
         *   <li>上游调用方：{@link PrintLedgerExportServiceImpl#buildOverviewSheet(Workbook, List, Styles)}；</li>
         *   <li>内部依赖：{@link EduPrintRecord} 各 Getter 方法；</li>
         *   <li>下游交互：无；</li>
         *   <li>返回流向：无返回值，直接更新当前 {@link TeacherStat} 对象内部统计字段。</li>
         * </ul>
         *
         * @param r 待累加的文印记录实体（非空）
         */
        void accumulate(EduPrintRecord r)
        {
            String status = r.getStatus();
            long totalPages = r.getTotalPages() != null ? r.getTotalPages() : 0L;
            long errorCount = r.getErrorCount() != null ? r.getErrorCount() : 0L;
            long printCount = r.getPrintCount() != null ? r.getPrintCount() : 0L;
            // 已完成记录的实际总耗纸包含登记用纸与后续登记的印刷错误损耗
            long effectiveSheets = totalPages + errorCount;

            String paperType = r.getPaperType() != null ? r.getPaperType().toUpperCase() : "";
            String paperName = r.getPaperGoodsName() != null ? r.getPaperGoodsName().toUpperCase() : "";

            // 兼容纸张类型或物品名称任一字段标注了 8K / 16K 规格的场景
            boolean is8k = paperType.contains("8K") || paperName.contains("8K");
            boolean is16k = paperType.contains("16K") || paperName.contains("16K");

            if ("1".equals(status))
            {
                completedJobs++;
                completedPrintCount += printCount;
                if (is8k)
                {
                    completed8kSheets += effectiveSheets;
                }
                else if (is16k)
                {
                    completed16kSheets += effectiveSheets;
                }
                else
                {
                    completedOtherSheets += effectiveSheets;
                }
                completedTotalSheets += effectiveSheets;
            }
            else if ("0".equals(status))
            {
                pendingJobs++;
                // 待打印单据尚未完成印制，按登记用纸量计入预占库存，不计入正式消耗
                pendingReservedSheets += totalPages;
            }
            else if ("2".equals(status))
            {
                cancelledJobs++;
            }
        }
    }
}
