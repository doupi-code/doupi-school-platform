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
 * 生产文印双Sheet台账导出服务实现
 * 
 * @author doupi
 * @date 2026-10-14
 */
@Service
public class PrintLedgerExportServiceImpl implements IPrintLedgerExportService
{
    private static final String DEFAULT_MISSING_NAME = "名称缺失／待核实";
    private static final String DEFAULT_PUBLIC_BASE_URL = "https://doupi.cloud";

    @Value("${doupi.public-url:https://doupi.cloud}")
    private String publicBaseUrl = DEFAULT_PUBLIC_BASE_URL;

    @Override
    public void exportLedger(HttpServletResponse response, List<EduPrintRecord> list) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String filename = URLEncoder.encode("文印耗材用量流水明细台账_" + new SimpleDateFormat("yyyyMMddHHmmss").format(new Date()), StandardCharsets.UTF_8).replaceAll("\\+", "%20");
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + filename + ".xlsx");

        exportLedgerToStream(response.getOutputStream(), list);
    }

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
     * 构建第一个Sheet: "总览"
     */
    private void buildOverviewSheet(Workbook workbook, List<EduPrintRecord> list, Styles styles)
    {
        Sheet sheet = workbook.createSheet("总览");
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

        // 按教师聚合统计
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

        // 自动筛选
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
     * 构建第二个Sheet: "明细"
     */
    private void buildDetailsSheet(Workbook workbook, List<EduPrintRecord> list, Styles styles)
    {
        Sheet sheet = workbook.createSheet("明细");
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
            long pageCount = r.getPageCount() != null ? r.getPageCount() : 1L;
            long totalPages = r.getTotalPages() != null ? r.getTotalPages() : 0L;
            long template = r.getTemplatePaperCount() != null ? r.getTemplatePaperCount() : 0L;
            long preview = r.getPreviewPaperCount() != null ? r.getPreviewPaperCount() : 0L;
            long errorCount = r.getErrorCount() != null ? r.getErrorCount() : 0L;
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

            // 仅对有效记录计入合计行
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

        // 自动筛选
        if (rowIdx > 1)
        {
            sheet.setAutoFilter(new CellRangeAddress(0, rowIdx - 1, 0, headers.length - 1));
        }

        // 根据标题名称自适应列宽（兼顾大文本内容保底宽度）
        int[] minContentWidths = {21, 14, 12, 14, 30, 18, 14, 14, 14, 13, 20, 20, 20, 20, 20, 20, 12, 14, 38};
        for (int i = 0; i < headers.length; i++)
        {
            int minContent = i < minContentWidths.length ? minContentWidths[i] : 12;
            sheet.setColumnWidth(i, calculateColumnWidth(headers[i], minContent));
        }
    }

    private static int compareIdDesc(Long id1, Long id2)
    {
        long v1 = id1 != null ? id1 : 0L;
        long v2 = id2 != null ? id2 : 0L;
        return Long.compare(v2, v1);
    }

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

    private static String resolveStatusText(String status)
    {
        if ("1".equals(status)) return "已完成";
        if ("0".equals(status)) return "待打印";
        if ("2".equals(status)) return "已作废";
        return status != null ? status : "未知";
    }

    private static String resolveDataRemark(EduPrintRecord r)
    {
        return "正常登记";
    }

    private static void writeTextCell(Row row, int col, String value, CellStyle style)
    {
        Cell cell = row.createCell(col);
        // 防 Excel 公式注入 (=, +, -, @)
        String safeValue = sanitizeFormulaText(value);
        cell.setCellValue(safeValue);
        cell.setCellStyle(style);
    }

    private static void writeNumericCell(Row row, int col, long value, CellStyle style)
    {
        Cell cell = row.createCell(col);
        cell.setCellValue((double) value);
        cell.setCellStyle(style);
    }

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
     * 将数据库中的附件地址规范化为可直接访问的统一链接：
     * - 所有包含 /profile/ 的本站文件（含历史 IP、HTTP 或相对路径）统一规范为 https://doupi.cloud/profile/...
     * - 合法外部 http(s) 链接保留原样
     * - 非 URL 的微信本地导出相对路径（如 files/file_...）返回 null，避免生成点击报错的假超链接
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

    private static boolean isHexDigit(char c)
    {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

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
            cell.setCellStyle(textStyle);
        }
    }

    /**
     * 根据标题名称的实际视觉显示宽度计算自适应列宽（充分计算中文双字符宽度与自动筛选箭头余量）
     * 
     * @param header 表头标题名称
     * @param minContentWidth 内容保底最小半角字符宽度
     * @return 适合 sheet.setColumnWidth 的宽度值（单位：1/256 字符宽度）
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
        finalChars = Math.max(12, Math.min(finalChars, 60));

        return finalChars * 256;
    }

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
     * 内部样式辅助类
     */
    private static class Styles
    {
        final CellStyle headerStyle;
        final CellStyle textStyle;
        final CellStyle textCenterStyle;
        final CellStyle numberStyle;
        final CellStyle dateStyle;
        final CellStyle linkStyle;
        final CellStyle totalStyle;
        final CellStyle totalCenterStyle;
        final CellStyle totalNumberStyle;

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
     * 教师统计聚合实体
     */
    private static class TeacherStat
    {
        final String teacherName;
        long completedJobs = 0;
        long pendingJobs = 0;
        long cancelledJobs = 0;
        long completedPrintCount = 0;
        long completed8kSheets = 0;
        long completed16kSheets = 0;
        long completedOtherSheets = 0;
        long completedTotalSheets = 0;
        long pendingReservedSheets = 0;

        TeacherStat(String teacherName)
        {
            this.teacherName = teacherName;
        }

        void accumulate(EduPrintRecord r)
        {
            String status = r.getStatus();
            long totalPages = r.getTotalPages() != null ? r.getTotalPages() : 0L;
            long errorCount = r.getErrorCount() != null ? r.getErrorCount() : 0L;
            long printCount = r.getPrintCount() != null ? r.getPrintCount() : 0L;
            long effectiveSheets = totalPages + errorCount;

            String paperType = r.getPaperType() != null ? r.getPaperType().toUpperCase() : "";
            String paperName = r.getPaperGoodsName() != null ? r.getPaperGoodsName().toUpperCase() : "";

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
                pendingReservedSheets += totalPages;
            }
            else if ("2".equals(status))
            {
                cancelledJobs++;
            }
        }
    }
}
