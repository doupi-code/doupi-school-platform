package com.doupi.edu;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import com.doupi.edu.domain.EduPrintRecord;
import com.doupi.edu.service.impl.PrintLedgerExportServiceImpl;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 文印双Sheet台账导出服务单元测试
 * 
 * @author doupi
 * @date 2026-10-14
 */
public class PrintLedgerExportServiceTest
{
    @Test
    public void testDoubleSheetExportStructureAndFormulas() throws IOException
    {
        PrintLedgerExportServiceImpl exportService = new PrintLedgerExportServiceImpl();

        List<EduPrintRecord> testData = new ArrayList<>();

        // 记录1：正常已完成8K
        EduPrintRecord r1 = new EduPrintRecord();
        r1.setPrintId(101L);
        r1.setPrintName("高三第一次联考数学卷");
        r1.setTeacherId(10L);
        r1.setTeacherName("张三");
        r1.setGrade("高三");
        r1.setClassName("高三(1)班");
        r1.setPaperGoodsName("8K纸");
        r1.setPaperType("8K");
        r1.setPrintCount(100L);
        r1.setPageCount(4L);
        r1.setPrintSide("2"); // 双面: 2张/份 -> 200张
        r1.setTemplatePaperCount(1L);
        r1.setPreviewPaperCount(1L);
        r1.setTotalPages(202L);
        r1.setErrorCount(2L);
        r1.setStatus("1"); // 已完成
        r1.setPrintTime(new Date(1728892800000L));
        r1.setAttachment("http://101.43.58.160/profile/upload/2026/10/08/math.docx");
        testData.add(r1);

        // 记录2：待打印16K
        EduPrintRecord r2 = new EduPrintRecord();
        r2.setPrintId(102L);
        r2.setPrintName("=SUM(A1:A10)"); // 测试防公式注入
        r2.setTeacherId(10L);
        r2.setTeacherName("张三");
        r2.setGrade("高三");
        r2.setClassName("高三(2)班");
        r2.setPaperGoodsName("16K纸");
        r2.setPaperType("16K");
        r2.setPrintCount(50L);
        r2.setPageCount(2L);
        r2.setPrintSide("1");
        r2.setTemplatePaperCount(1L);
        r2.setPreviewPaperCount(1L);
        r2.setTotalPages(102L);
        r2.setErrorCount(0L);
        r2.setStatus("0"); // 待打印
        r2.setPrintTime(new Date(1728896400000L));
        r2.setAttachment(null);
        testData.add(r2);

        // 记录3：缺失教师和班级信息的作废记录
        EduPrintRecord r3 = new EduPrintRecord();
        r3.setPrintId(103L);
        r3.setPrintName(null);
        r3.setTeacherId(null);
        r3.setTeacherName(null);
        r3.setGrade(null);
        r3.setClassName(null);
        r3.setPaperGoodsName("8K纸");
        r3.setPaperType("8K");
        r3.setPrintCount(10L);
        r3.setPageCount(1L);
        r3.setPrintSide("1");
        r3.setTemplatePaperCount(0L);
        r3.setPreviewPaperCount(0L);
        r3.setTotalPages(10L);
        r3.setStatus("2"); // 已作废
        r3.setPrintTime(null);
        testData.add(r3);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exportService.exportLedgerToStream(out, testData);

        assertTrue(out.size() > 0, "导出字节流不应为空");

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray())))
        {
            assertEquals(2, wb.getNumberOfSheets(), "必须包含恰好两个Sheet");
            assertEquals("总览", wb.getSheetName(0));
            assertEquals("明细", wb.getSheetName(1));

            // 断言首行冻结
            Sheet overview = wb.getSheetAt(0);
            Sheet details = wb.getSheetAt(1);

            assertNotNull(overview.getPaneInformation(), "总览Sheet必须配置冻结窗格");
            assertEquals(1, overview.getPaneInformation().getHorizontalSplitPosition(), "总览第一行必须冻结");

            assertNotNull(details.getPaneInformation(), "明细Sheet必须配置冻结窗格");
            assertEquals(1, details.getPaneInformation().getHorizontalSplitPosition(), "明细第一行必须冻结");

            // 检查明细表头
            Row detailHeader = details.getRow(0);
            assertEquals(19, detailHeader.getLastCellNum(), "明细表头应恰好包含19列（包含文件下载链接，不包含备注）");
            assertEquals("文件下载链接", detailHeader.getCell(18).getStringCellValue());
            for (int i = 0; i < detailHeader.getLastCellNum(); i++)
            {
                String header = detailHeader.getCell(i).getStringCellValue();
                assertFalse(header.contains("ID"), "明细表头不应包含任何内部ID: " + header);
                assertFalse(header.contains("出库单号"), "明细表头不应暴露技术出库单号: " + header);
                assertFalse("备注".equals(header), "明细表头不应包含备注字段");
                assertTrue(details.getColumnWidth(i) >= 12 * 256, "明细列宽必须根据标题自适应且不低于保底宽: " + header);
            }

            // 检查明细数据行（按时间倒序排列：第1行对应较晚的r2，第2行对应r1）
            Row r2Row = details.getRow(1);
            assertNotNull(r2Row);
            assertEquals("", r2Row.getCell(18).getStringCellValue(), "无附件记录其文件下载链接单元格应为空白");

            Row r1Row = details.getRow(2);
            assertNotNull(r1Row);
            assertEquals("https://doupi.cloud/profile/upload/2026/10/08/math.docx", r1Row.getCell(18).getStringCellValue());
            assertNotNull(r1Row.getCell(18).getHyperlink(), "带有文件URL的记录必须生成有效超链接");
            assertEquals("https://doupi.cloud/profile/upload/2026/10/08/math.docx", r1Row.getCell(18).getHyperlink().getAddress());

            // 检查防公式注入
            boolean formulaEscapedFound = false;
            for (int r = 1; r <= details.getLastRowNum(); r++)
            {
                Row row = details.getRow(r);
                if (row != null && row.getCell(4) != null)
                {
                    String printNameVal = row.getCell(4).getStringCellValue();
                    if (printNameVal.contains("=SUM"))
                    {
                        assertTrue(printNameVal.startsWith("'="), "以公式开头的文本必须被单引号转义，防止Excel宏/公式注入");
                        formulaEscapedFound = true;
                    }
                }
            }
            assertTrue(formulaEscapedFound, "必须找到被转义的测试公式内容");

            // 检查空值兜底不为数字
            boolean missingFallbackFound = false;
            for (int r = 1; r <= details.getLastRowNum(); r++)
            {
                Row row = details.getRow(r);
                if (row != null && row.getCell(1) != null)
                {
                    String teacherVal = row.getCell(1).getStringCellValue();
                    if ("名称缺失／待核实".equals(teacherVal))
                    {
                        missingFallbackFound = true;
                    }
                }
            }
            assertTrue(missingFallbackFound, "缺失教师姓名的行必须显示'名称缺失／待核实'");

            // 检查总览数值合计守恒
            Row overviewTotalRow = overview.getRow(overview.getLastRowNum());
            assertNotNull(overviewTotalRow);
            assertEquals("合计", overviewTotalRow.getCell(0).getStringCellValue());
            assertEquals(1.0, overviewTotalRow.getCell(1).getNumericCellValue(), "已完成登记次数应为1");
            assertEquals(1.0, overviewTotalRow.getCell(2).getNumericCellValue(), "待打印登记次数应为1");
            assertEquals(100.0, overviewTotalRow.getCell(3).getNumericCellValue(), "已完成印刷份数应为100");
            assertEquals(204.0, overviewTotalRow.getCell(4).getNumericCellValue(), "8K已完成耗纸(含错误损耗)应为204张");
            assertEquals(102.0, overviewTotalRow.getCell(8).getNumericCellValue(), "待打印预占应为102张");
        }
    }

    @Test
    public void testEmptyListExport() throws IOException
    {
        PrintLedgerExportServiceImpl exportService = new PrintLedgerExportServiceImpl();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exportService.exportLedgerToStream(out, new ArrayList<>());

        assertTrue(out.size() > 0);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray())))
        {
            assertEquals(2, wb.getNumberOfSheets());
            assertEquals("总览", wb.getSheetName(0));
            assertEquals("明细", wb.getSheetName(1));
        }
    }

    @Test
    public void testAttachmentUrlNormalizationAndUnuploadedLocalPathHandling() throws IOException
    {
        PrintLedgerExportServiceImpl exportService = new PrintLedgerExportServiceImpl();
        List<EduPrintRecord> rows = new ArrayList<>();

        EduPrintRecord httpDomain = new EduPrintRecord();
        httpDomain.setPrintId(201L);
        httpDomain.setPrintName("HTTP域名附件");
        httpDomain.setPrintTime(new Date(1728896400000L));
        httpDomain.setAttachment("http://doupi.cloud/profile/upload/hash/58d38a7c.pdf");
        rows.add(httpDomain);

        EduPrintRecord chineseSpaces = new EduPrintRecord();
        chineseSpaces.setPrintId(202L);
        chineseSpaces.setPrintName("含空格中文文件名附件");
        chineseSpaces.setPrintTime(new Date(1728892800000L));
        chineseSpaces.setAttachment("http://101.43.58.160/profile/upload/2026/11/29/高三 数学(1).docx");
        rows.add(chineseSpaces);

        EduPrintRecord relativeProfile = new EduPrintRecord();
        relativeProfile.setPrintId(203L);
        relativeProfile.setPrintName("相对路径附件");
        relativeProfile.setPrintTime(new Date(1728889200000L));
        relativeProfile.setAttachment("/profile/upload/hash/abc123.docx");
        rows.add(relativeProfile);

        EduPrintRecord localWechatPath = new EduPrintRecord();
        localWechatPath.setPrintId(204L);
        localWechatPath.setPrintName("未上传微信本地相对路径");
        localWechatPath.setPrintTime(new Date(1728885600000L));
        localWechatPath.setAttachment("files/file_7b46e16e7c23c0e2_衔接点03 形容词.docx");
        rows.add(localWechatPath);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exportService.exportLedgerToStream(out, rows);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray())))
        {
            Sheet details = wb.getSheet("明细");

            Cell c1 = details.getRow(1).getCell(18);
            assertEquals("https://doupi.cloud/profile/upload/hash/58d38a7c.pdf", c1.getStringCellValue());
            assertNotNull(c1.getHyperlink());
            assertEquals("https://doupi.cloud/profile/upload/hash/58d38a7c.pdf", c1.getHyperlink().getAddress());

            Cell c2 = details.getRow(2).getCell(18);
            assertEquals("https://doupi.cloud/profile/upload/2026/11/29/高三 数学(1).docx", c2.getStringCellValue());
            assertNotNull(c2.getHyperlink(), "含中文和空格的URL经编码后必须生成可点击超链接");
            assertTrue(c2.getHyperlink().getAddress().startsWith("https://doupi.cloud/profile/upload/2026/11/29/"));
            assertFalse(c2.getHyperlink().getAddress().contains(" "), "超链接地址不能含未编码空格");

            Cell c3 = details.getRow(3).getCell(18);
            assertEquals("https://doupi.cloud/profile/upload/hash/abc123.docx", c3.getStringCellValue());
            assertNotNull(c3.getHyperlink());
            assertEquals("https://doupi.cloud/profile/upload/hash/abc123.docx", c3.getHyperlink().getAddress());

            Cell c4 = details.getRow(4).getCell(18);
            assertEquals("未上传（仅本地路径：files/file_7b46e16e7c23c0e2_衔接点03 形容词.docx）", c4.getStringCellValue());
            assertNull(c4.getHyperlink(), "未上传的微信本地相对路径不得生成伪造死链");
        }
    }

    @Test
    public void testStudentApplicantExportInOverviewAndDetails() throws IOException
    {
        PrintLedgerExportServiceImpl exportService = new PrintLedgerExportServiceImpl();
        List<EduPrintRecord> rows = new ArrayList<>();

        EduPrintRecord studentOnly = new EduPrintRecord();
        studentOnly.setPrintId(301L);
        studentOnly.setPrintName("社团宣传单");
        studentOnly.setTeacherId(null);
        studentOnly.setTeacherName(null);
        studentOnly.setStudentName("王小明");
        studentOnly.setPaperGoodsName("8K纸");
        studentOnly.setPaperType("8K");
        studentOnly.setPrintCount(20L);
        studentOnly.setPageCount(1L);
        studentOnly.setPrintSide("1");
        studentOnly.setTemplatePaperCount(1L);
        studentOnly.setPreviewPaperCount(1L);
        studentOnly.setTotalPages(22L);
        studentOnly.setStatus("1");
        studentOnly.setPrintTime(new Date(1728896400000L));
        rows.add(studentOnly);

        EduPrintRecord bothApplicants = new EduPrintRecord();
        bothApplicants.setPrintId(302L);
        bothApplicants.setPrintName("竞赛辅导资料");
        bothApplicants.setTeacherId(10L);
        bothApplicants.setTeacherName("李老师");
        bothApplicants.setStudentName("张华");
        bothApplicants.setPaperGoodsName("8K纸");
        bothApplicants.setPaperType("8K");
        bothApplicants.setPrintCount(10L);
        bothApplicants.setPageCount(2L);
        bothApplicants.setPrintSide("2");
        bothApplicants.setTemplatePaperCount(1L);
        bothApplicants.setPreviewPaperCount(1L);
        bothApplicants.setTotalPages(12L);
        bothApplicants.setStatus("1");
        bothApplicants.setPrintTime(new Date(1728892800000L));
        rows.add(bothApplicants);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exportService.exportLedgerToStream(out, rows);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray())))
        {
            Sheet overview = wb.getSheet("总览");
            Sheet details = wb.getSheet("明细");

            assertEquals("学生：王小明", overview.getRow(1).getCell(0).getStringCellValue());
            assertEquals("李老师", overview.getRow(2).getCell(0).getStringCellValue());

            assertEquals("学生：王小明", details.getRow(1).getCell(1).getStringCellValue());
            assertEquals("李老师 / 学生：张华", details.getRow(2).getCell(1).getStringCellValue());
        }
    }
}
