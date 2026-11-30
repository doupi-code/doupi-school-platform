package com.doupi.edu.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

import org.apache.poi.hpsf.DocumentSummaryInformation;
import org.apache.poi.hpsf.PropertySet;
import org.apache.poi.hpsf.PropertySetFactory;
import org.apache.poi.hpsf.SummaryInformation;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.poifs.filesystem.DocumentEntry;
import org.apache.poi.poifs.filesystem.DocumentInputStream;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import org.springframework.web.multipart.MultipartFile;

import com.doupi.edu.domain.dto.DocumentAnalysisResult;

/**
 * 文档文件（PDF/Word/Excel）页数与纸张规格解析工具。
 * 仅用于文印登记自动换算总耗纸数：
 * - PDF：取真实页数 + 首页纸张规格；
 * - docx/docm：综合读取 docProps/app.xml、word/document.xml 真实分页标记与正文版面估算 + 纸张规格；
 * - doc（老二进制）：优先使用 POI POIFSFileSystem 读取 SummaryInformation / DocumentSummaryInformation / FIB 正文字数并默认按 A4 参与换算；
 * - xlsx/xlsm/xls：sheet 数即页数（无纸张概念）。
 */
public final class DocumentPageAnalyzer
{
    private DocumentPageAnalyzer()
    {
    }

    /** 纸张规格识别容差（毫米） */
    private static final double TOLERANCE_MM = 12.0;

    private static final int DEFAULT_A4_WIDTH_TWIPS = 11906;
    private static final int DEFAULT_A4_HEIGHT_TWIPS = 16838;
    private static final int DEFAULT_MARGIN_TB_TWIPS = 1440;
    private static final int DEFAULT_MARGIN_LR_TWIPS = 1800;

    private static final Pattern SECT_PR_PATTERN = Pattern.compile("<w:sectPr\\b[\\s\\S]*?</w:sectPr>", Pattern.CASE_INSENSITIVE);
    private static final Pattern PG_SZ_PATTERN = Pattern.compile("<w:pgSz\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern PG_MAR_PATTERN = Pattern.compile("<w:pgMar\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLS_PATTERN = Pattern.compile("<w:cols\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BODY_PATTERN = Pattern.compile("<w:body\\b[^>]*>([\\s\\S]*?)</w:body>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_SECT_PATTERN = Pattern.compile("<w:sectPr\\b[\\s\\S]*?</w:sectPr>\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern BREAK_TOKEN_PATTERN = Pattern.compile(
        "<w:lastRenderedPageBreak\\b[^>]*?/?>|<w:br\\b[^>]*\\bw:type\\s*=\\s*(?:\"page\"|'page')[^>]*?/?>|<w:pageBreakBefore\\b[^>]*?/?>|<w:sectPr\\b[\\s\\S]*?</w:sectPr>|<w:t(?:\\s+[^>]*)?>[\\s\\S]*?</w:t>|<w:drawing\\b[\\s\\S]*?</w:drawing>",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern TYPE_TAG_PATTERN = Pattern.compile("<w:type\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern PARA_PATTERN = Pattern.compile("<w:p\\b[^>]*>([\\s\\S]*?)</w:p>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SZ_PATTERN = Pattern.compile("<w:sz\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACING_PATTERN = Pattern.compile("<w:spacing\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern IND_PATTERN = Pattern.compile("<w:ind\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SOFT_BREAK_SPLIT_PATTERN = Pattern.compile("<w:(?:br|cr)\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEXT_TAG_PATTERN = Pattern.compile("<w:t(?:\\s+[^>]*)?>([\\s\\S]*?)</w:t>", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXTENT_PATTERN = Pattern.compile("<wp:extent\\b[^>]*?/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern APP_PAGES_PATTERN = Pattern.compile("<Pages(?:\\s+[^>]*)?>(\\d+)</Pages>", Pattern.CASE_INSENSITIVE);
    private static final Pattern APP_LINES_PATTERN = Pattern.compile("<Lines(?:\\s+[^>]*)?>(\\d+)</Lines>", Pattern.CASE_INSENSITIVE);

    public static DocumentAnalysisResult analyze(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            return DocumentAnalysisResult.fail("文件为空");
        }

        String name = file.getOriginalFilename();
        String ext = extension(name);

        try
        {
            switch (ext)
            {
                case "pdf":
                    return analyzePdf(file.getBytes());
                case "docx":
                case "docm":
                    return analyzeDocx(file.getBytes());
                case "xlsx":
                case "xlsm":
                    return analyzeXlsx(file.getInputStream());
                case "xls":
                    return analyzeXls(file.getInputStream());
                case "doc":
                    return analyzeDoc(file.getBytes());
                default:
                    return DocumentAnalysisResult.fail("不支持的文件格式：" + name);
            }
        }
        catch (Exception e)
        {
            return DocumentAnalysisResult.fail("解析失败：" + e.getMessage());
        }
    }

    private static DocumentAnalysisResult analyzePdf(byte[] data) throws Exception
    {
        try (PDDocument pdf = Loader.loadPDF(data))
        {
            DocumentAnalysisResult r = new DocumentAnalysisResult();
            r.setParseable(true);
            r.setPageCount(pdf.getNumberOfPages());

            if (pdf.getNumberOfPages() > 0)
            {
                PDPage first = pdf.getPage(0);
                PDRectangle box = first.getMediaBox();
                r.setSourcePaperType(detectPaperType(box.getWidth() * 25.4 / 72.0, box.getHeight() * 25.4 / 72.0));
            }
            r.setMsg("已识别 PDF 页数");
            return r;
        }
    }

    static DocumentAnalysisResult analyzeDocx(byte[] data) throws Exception
    {
        int poiPages = 0;
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(data)))
        {
            try
            {
                poiPages = doc.getProperties().getExtendedProperties().getUnderlyingProperties().getPages();
            }
            catch (Exception ignore)
            {
                poiPages = 0;
            }
        }
        catch (Exception ignore)
        {
            // 允许直接按 ZIP XML 解析兜底
        }

        String appXml = readZipEntry(data, "docProps/app.xml");
        String docXml = readZipEntry(data, "word/document.xml");
        return analyzeDocxXmlParts(poiPages, appXml, docXml);
    }

    static DocumentAnalysisResult analyzeDocxXmlParts(int poiPages, String appXml, String docXml)
    {
        DocumentAnalysisResult r = new DocumentAnalysisResult();
        r.setParseable(true);

        int appPages = Math.max(poiPages, parseIntByPattern(appXml, APP_PAGES_PATTERN));
        int appLines = parseIntByPattern(appXml, APP_LINES_PATTERN);

        DocxLayout layout = docXml != null ? parseDocxLayout(docXml) : null;
        r.setSourcePaperType(layout != null && layout.sourcePaperType != null ? layout.sourcePaperType : "A4");

        int breakPages = docXml != null ? countDocxBreakPages(docXml) : 0;

        // 1. 优先信任 document.xml 中真实排版/显式分页标记（解决 WPS/题库导出 app.xml <Pages> 停留在 1 的问题）
        if (breakPages > 1)
        {
            int finalPages = Math.max(appPages, breakPages);
            r.setPageCount(finalPages);
            r.setMsg("已识别 Word 页数");
            return r;
        }

        // 2. 文档无分页标记但 app.xml 明确大于 1 页
        if (appPages > 1)
        {
            r.setPageCount(appPages);
            r.setMsg("已识别 Word 页数");
            return r;
        }

        // 3. app.xml 缺失或停留在占位值 1 且 document.xml 无分页标记：按正文版面高度与行数估算
        int estimatedPages = 0;
        if (docXml != null && layout != null)
        {
            estimatedPages = estimateDocxPagesFromContent(docXml, layout);
        }
        if (appLines > 46)
        {
            estimatedPages = Math.max(estimatedPages, (int) Math.ceil(appLines / 42.0));
        }

        if (estimatedPages > 1)
        {
            r.setPageCount(estimatedPages);
            r.setMsg("Word 元数据未更新，已按正文版面估算页数，请核对打印预览");
            return r;
        }

        if (appPages == 1 || docXml != null)
        {
            r.setPageCount(1);
            r.setMsg("已识别 Word 页数");
            return r;
        }

        r.setPageCount(null);
        r.setMsg("未能识别页数，请手动填写");
        return r;
    }

    static int countDocxBreakPages(String docXml)
    {
        Matcher bodyMatcher = BODY_PATTERN.matcher(docXml);
        String body = bodyMatcher.find() ? bodyMatcher.group(1) : docXml;
        String bodyWithoutTrailingSect = TRAILING_SECT_PATTERN.matcher(body).replaceFirst("");

        Matcher m = BREAK_TOKEN_PATTERN.matcher(bodyWithoutTrailingSect);
        int breaks = 0;
        boolean hasSeenContent = false;
        boolean justBroke = false;

        while (m.find())
        {
            String tok = m.group();
            String lower = tok.toLowerCase();
            if (lower.startsWith("<w:t"))
            {
                int gt = tok.indexOf('>');
                int lt = tok.lastIndexOf('<');
                if (gt >= 0 && lt > gt + 1)
                {
                    hasSeenContent = true;
                    justBroke = false;
                }
                continue;
            }
            if (lower.startsWith("<w:drawing"))
            {
                hasSeenContent = true;
                justBroke = false;
                continue;
            }
            if (lower.startsWith("<w:pagebreakbefore"))
            {
                String val = extractXmlAttr(tok, "w:val");
                if ("0".equals(val) || "false".equalsIgnoreCase(val))
                {
                    continue;
                }
                if (hasSeenContent && !justBroke)
                {
                    breaks++;
                    justBroke = true;
                }
                continue;
            }
            if (lower.startsWith("<w:sectpr"))
            {
                Matcher typeM = TYPE_TAG_PATTERN.matcher(tok);
                String typeVal = typeM.find() ? extractXmlAttr(typeM.group(), "w:val") : null;
                if ("continuous".equalsIgnoreCase(typeVal))
                {
                    continue;
                }
                if (hasSeenContent && !justBroke)
                {
                    breaks++;
                    justBroke = true;
                }
                continue;
            }
            if (!justBroke)
            {
                breaks++;
                justBroke = true;
            }
        }
        return 1 + breaks;
    }

    private static int estimateDocxPagesFromContent(String docXml, DocxLayout layout)
    {
        Matcher bodyMatcher = BODY_PATTERN.matcher(docXml);
        String body = bodyMatcher.find() ? bodyMatcher.group(1) : docXml;

        int contentWidth = Math.max(4000, layout.widthTwips - layout.leftMarginTwips - layout.rightMarginTwips);
        int contentHeight = Math.max(6000, layout.heightTwips - layout.topMarginTwips - layout.bottomMarginTwips);
        double colWidth = contentWidth / (double) Math.max(1, layout.columns);
        double pageCapacityTwips = contentHeight * (double) Math.max(1, layout.columns);

        int defaultFontTwips = 210;
        double totalHeightTwips = 0;

        Matcher pm = PARA_PATTERN.matcher(body);
        while (pm.find())
        {
            String pXml = pm.group(1);
            int fontTwips = defaultFontTwips;
            Matcher szM = SZ_PATTERN.matcher(pXml);
            if (szM.find())
            {
                int halfPt = toInt(extractXmlAttr(szM.group(), "w:val"));
                if (halfPt >= 12 && halfPt <= 72)
                {
                    fontTwips = halfPt * 10;
                }
            }

            int spaceBefore = 0;
            int spaceAfter = 60;
            int lineHeightTwips = (int) Math.round(fontTwips * 1.45);
            Matcher spM = SPACING_PATTERN.matcher(pXml);
            if (spM.find())
            {
                String spTag = spM.group();
                int before = toInt(extractXmlAttr(spTag, "w:before"));
                int after = toInt(extractXmlAttr(spTag, "w:after"));
                int line = toInt(extractXmlAttr(spTag, "w:line"));
                String lineRule = extractXmlAttr(spTag, "w:lineRule");
                if (before > 0 && before < 2000) spaceBefore = before;
                if (after >= 0 && after < 2000 && extractXmlAttr(spTag, "w:after") != null) spaceAfter = after;
                if (line > 0)
                {
                    if ("exact".equalsIgnoreCase(lineRule) || "atLeast".equalsIgnoreCase(lineRule))
                    {
                        lineHeightTwips = Math.max(fontTwips, Math.min(line, 1200));
                    }
                    else
                    {
                        lineHeightTwips = Math.max(fontTwips, (int) Math.round(fontTwips * 1.25 * (line / 240.0)));
                    }
                }
            }

            double indentTwips = 0;
            Matcher indM = IND_PATTERN.matcher(pXml);
            if (indM.find())
            {
                String indTag = indM.group();
                int indL = toInt(extractXmlAttr(indTag, "w:left"));
                int indR = toInt(extractXmlAttr(indTag, "w:right"));
                indentTwips = Math.max(0, Math.min(indL + indR, colWidth * 0.4));
            }

            double effectiveWidth = Math.max(2000, colWidth - indentTwips);
            double charsPerLine = Math.max(12.0, effectiveWidth / fontTwips);

            String[] chunks = SOFT_BREAK_SPLIT_PATTERN.split(pXml, -1);
            int paraLines = 0;
            boolean hasText = false;
            for (String chunk : chunks)
            {
                StringBuilder sb = new StringBuilder();
                Matcher tm = TEXT_TAG_PATTERN.matcher(chunk);
                while (tm.find())
                {
                    sb.append(decodeXmlEntities(tm.group(1)));
                }
                if (sb.length() > 0)
                {
                    hasText = true;
                    double units = measureVisualUnits(sb.toString());
                    paraLines += Math.max(1, (int) Math.ceil(units / charsPerLine));
                }
                else if (chunks.length > 1)
                {
                    paraLines += 1;
                }
            }

            double imageHeightTwips = 0;
            Matcher em = EXTENT_PATTERN.matcher(pXml);
            while (em.find())
            {
                long cy = toLong(extractXmlAttr(em.group(), "cy"));
                if (cy > 0)
                {
                    imageHeightTwips += Math.min(contentHeight, cy / 635.0);
                }
            }

            if (!hasText && imageHeightTwips == 0)
            {
                totalHeightTwips += Math.round(lineHeightTwips * 0.85);
            }
            else
            {
                totalHeightTwips += paraLines * (double) lineHeightTwips + imageHeightTwips + spaceBefore + spaceAfter;
            }
        }

        double ratio = totalHeightTwips / pageCapacityTwips;
        if (ratio <= 1.15)
        {
            return 1;
        }
        return Math.max(1, (int) Math.ceil(ratio));
    }

    private static DocxLayout parseDocxLayout(String docXml)
    {
        String targetSect = docXml;
        Matcher sectM = SECT_PR_PATTERN.matcher(docXml);
        while (sectM.find())
        {
            targetSect = sectM.group();
        }

        DocxLayout layout = new DocxLayout();
        layout.widthTwips = DEFAULT_A4_WIDTH_TWIPS;
        layout.heightTwips = DEFAULT_A4_HEIGHT_TWIPS;
        layout.topMarginTwips = DEFAULT_MARGIN_TB_TWIPS;
        layout.bottomMarginTwips = DEFAULT_MARGIN_TB_TWIPS;
        layout.leftMarginTwips = DEFAULT_MARGIN_LR_TWIPS;
        layout.rightMarginTwips = DEFAULT_MARGIN_LR_TWIPS;
        layout.columns = 1;
        layout.sourcePaperType = "A4";

        Matcher pgSzM = PG_SZ_PATTERN.matcher(targetSect);
        if (!pgSzM.find())
        {
            pgSzM = PG_SZ_PATTERN.matcher(docXml);
            if (!pgSzM.find())
            {
                pgSzM = null;
            }
        }
        if (pgSzM != null)
        {
            String tag = pgSzM.group();
            int w = toInt(extractXmlAttr(tag, "w:w"));
            int h = toInt(extractXmlAttr(tag, "w:h"));
            if (w > 0 && h > 0)
            {
                layout.widthTwips = w;
                layout.heightTwips = h;
                String detected = detectPaperType(w * 25.4 / 1440.0, h * 25.4 / 1440.0);
                layout.sourcePaperType = detected != null ? detected : "A4";
            }
        }

        Matcher pgMarM = PG_MAR_PATTERN.matcher(targetSect);
        if (pgMarM.find())
        {
            String tag = pgMarM.group();
            String t = extractXmlAttr(tag, "w:top");
            String b = extractXmlAttr(tag, "w:bottom");
            String l = extractXmlAttr(tag, "w:left");
            String r = extractXmlAttr(tag, "w:right");
            if (t != null) layout.topMarginTwips = Math.max(0, toInt(t));
            if (b != null) layout.bottomMarginTwips = Math.max(0, toInt(b));
            if (l != null) layout.leftMarginTwips = Math.max(0, toInt(l));
            if (r != null) layout.rightMarginTwips = Math.max(0, toInt(r));
        }

        Matcher colsM = COLS_PATTERN.matcher(targetSect);
        if (colsM.find())
        {
            int num = toInt(extractXmlAttr(colsM.group(), "w:num"));
            if (num >= 1 && num <= 4)
            {
                layout.columns = num;
            }
        }

        return layout;
    }

    private static DocumentAnalysisResult analyzeXlsx(InputStream in) throws Exception
    {
        try (XSSFWorkbook wb = new XSSFWorkbook(in))
        {
            DocumentAnalysisResult r = new DocumentAnalysisResult();
            r.setParseable(true);
            r.setPageCount(wb.getNumberOfSheets());
            r.setMsg("已按工作表数量识别页数");
            return r;
        }
    }

    private static DocumentAnalysisResult analyzeXls(InputStream in) throws Exception
    {
        try (HSSFWorkbook wb = new HSSFWorkbook(in))
        {
            DocumentAnalysisResult r = new DocumentAnalysisResult();
            r.setParseable(true);
            r.setPageCount(wb.getNumberOfSheets());
            r.setMsg("已按工作表数量识别页数");
            return r;
        }
    }

    private static String readZipEntry(byte[] zipData, String entryName)
    {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipData)))
        {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null)
            {
                if (entryName.equals(e.getName()))
                {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zin.read(buf)) != -1)
                    {
                        out.write(buf, 0, n);
                    }
                    return out.toString(StandardCharsets.UTF_8.name());
                }
            }
        }
        catch (Exception ignore)
        {
            // 忽略
        }
        return null;
    }

    private static String extractXmlAttr(String tag, String attrName)
    {
        if (tag == null || attrName == null)
        {
            return null;
        }
        Pattern p = Pattern.compile("(?:^|\\s)" + Pattern.quote(attrName) + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(tag);
        if (m.find())
        {
            return m.group(1) != null ? m.group(1) : m.group(2);
        }
        return null;
    }

    private static int parseIntByPattern(String text, Pattern pattern)
    {
        if (text == null)
        {
            return 0;
        }
        Matcher m = pattern.matcher(text);
        if (m.find())
        {
            return toInt(m.group(1));
        }
        return 0;
    }

    private static String decodeXmlEntities(String text)
    {
        return text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'");
    }

    private static double measureVisualUnits(String text)
    {
        double units = 0;
        for (int i = 0; i < text.length(); i++)
        {
            char c = text.charAt(i);
            units += c <= 0x00ff ? 0.52 : 1.0;
        }
        return units;
    }

    private static int toInt(String value)
    {
        if (value == null)
        {
            return 0;
        }
        try
        {
            return Integer.parseInt(value.trim());
        }
        catch (Exception e)
        {
            return 0;
        }
    }

    private static long toLong(String value)
    {
        if (value == null)
        {
            return 0L;
        }
        try
        {
            return Long.parseLong(value.trim());
        }
        catch (Exception e)
        {
            return 0L;
        }
    }

    private static String extension(String name)
    {
        if (name == null)
        {
            return "";
        }
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(i + 1).toLowerCase() : "";
    }

    /**
     * 根据页面宽高（毫米）识别纸张规格（A4/A3/8K/16K），识别不到返回 null。
     * Letter (215.9×279.4) 归为 A4，B5 (176×250 / 182×257) 归为 16K，以便正确参与 8K 2合1换算。
     */
    static String detectPaperType(double wmm, double hmm)
    {
        double l = Math.min(wmm, hmm);
        double s = Math.max(wmm, hmm);

        if (close(s, 297) && close(l, 210))
        {
            return "A4";
        }
        if (close(s, 279.4) && close(l, 215.9))
        {
            return "A4";
        }
        if (close(s, 420) && close(l, 297))
        {
            return "A3";
        }
        if ((close(s, 370) || close(s, 390)) && (close(l, 260) || close(l, 270)))
        {
            return "8K";
        }
        if ((close(s, 270) || close(s, 260) || close(s, 250)) && (close(l, 195) || close(l, 184) || close(l, 176)))
        {
            return "16K";
        }
        return null;
    }

    private static boolean close(double a, double b)
    {
        return Math.abs(a - b) <= TOLERANCE_MM;
    }

    /**
     * 解析老版 Word (.doc) 页数与纸张规格：
     * 1. 优先用 Apache POI POIFSFileSystem 正确按 OLE2 FAT/MiniFAT 扇区链读取 SummaryInformation、
     *    DocumentSummaryInformation 与 WordDocument FIB 正文字数 (ccpText)；
     * 2. 当页数元数据为占位值 1 但行数或字符数明显超过 1 页时，自动估算页数；
     * 3. 默认 sourcePaperType 为 A4，确保换算 8K 时正确按 2 合 1 折算。
     */
    static DocumentAnalysisResult analyzeDoc(byte[] data)
    {
        int rawPages = 0;
        int charCount = 0;
        int lineCount = 0;
        int fibCharCount = 0;

        try (POIFSFileSystem fs = new POIFSFileSystem(new ByteArrayInputStream(data)))
        {
            if (fs.getRoot().hasEntry(SummaryInformation.DEFAULT_STREAM_NAME))
            {
                DocumentEntry de = (DocumentEntry) fs.getRoot().getEntry(SummaryInformation.DEFAULT_STREAM_NAME);
                try (DocumentInputStream dis = new DocumentInputStream(de))
                {
                    PropertySet ps = PropertySetFactory.create(dis);
                    if (ps instanceof SummaryInformation)
                    {
                        SummaryInformation si = (SummaryInformation) ps;
                        rawPages = Math.max(0, si.getPageCount());
                        charCount = Math.max(0, si.getCharCount());
                    }
                }
            }
            if (fs.getRoot().hasEntry(DocumentSummaryInformation.DEFAULT_STREAM_NAME))
            {
                DocumentEntry de = (DocumentEntry) fs.getRoot().getEntry(DocumentSummaryInformation.DEFAULT_STREAM_NAME);
                try (DocumentInputStream dis = new DocumentInputStream(de))
                {
                    PropertySet ps = PropertySetFactory.create(dis);
                    if (ps instanceof DocumentSummaryInformation)
                    {
                        DocumentSummaryInformation dsi = (DocumentSummaryInformation) ps;
                        lineCount = Math.max(0, dsi.getLineCount());
                    }
                }
            }
            if (fs.getRoot().hasEntry("WordDocument"))
            {
                DocumentEntry de = (DocumentEntry) fs.getRoot().getEntry("WordDocument");
                if (de.getSize() >= 80)
                {
                    byte[] fibHeader = new byte[80];
                    try (DocumentInputStream dis = new DocumentInputStream(de))
                    {
                        int read = dis.read(fibHeader);
                        if (read >= 80)
                        {
                            int wIdent = readUInt16LE(fibHeader, 0);
                            int csw = readUInt16LE(fibHeader, 0x20);
                            int cslw = readUInt16LE(fibHeader, 0x3E);
                            if (wIdent == 0xA5EC && csw == 14 && cslw >= 4)
                            {
                                int ccpText = readInt32LE(fibHeader, 0x4C);
                                if (ccpText > 0 && ccpText < 10_000_000)
                                {
                                    fibCharCount = ccpText;
                                }
                            }
                        }
                    }
                }
            }
        }
        catch (Exception ignore)
        {
            // 回退字节扫描
            rawPages = parseDocSummaryPages(data);
        }

        if (rawPages > 1)
        {
            DocumentAnalysisResult r = new DocumentAnalysisResult();
            r.setParseable(true);
            r.setPageCount(rawPages);
            r.setSourcePaperType("A4");
            r.setMsg("已识别 Word (.doc) 保存的页数");
            return r;
        }

        int effectiveChars = Math.max(charCount, fibCharCount);
        int estimatedPages = 0;
        if (lineCount > 46)
        {
            estimatedPages = Math.max(estimatedPages, (int) Math.ceil(lineCount / 42.0));
        }
        if (effectiveChars > 1500)
        {
            estimatedPages = Math.max(estimatedPages, (int) Math.ceil(effectiveChars / 1150.0));
        }

        if (estimatedPages > 1)
        {
            DocumentAnalysisResult r = new DocumentAnalysisResult();
            r.setParseable(true);
            r.setPageCount(estimatedPages);
            r.setSourcePaperType("A4");
            r.setMsg("Word (.doc) 元数据未更新，已按内容量估算页数，请核对打印预览");
            return r;
        }

        if (rawPages == 1 || effectiveChars > 0)
        {
            DocumentAnalysisResult r = new DocumentAnalysisResult();
            r.setParseable(true);
            r.setPageCount(1);
            r.setSourcePaperType("A4");
            r.setMsg("已识别 Word (.doc) 保存的页数");
            return r;
        }

        return DocumentAnalysisResult.fail("未能识别 .doc 页数，请手动填写或打开文件查看");
    }

    private static int parseDocSummaryPages(byte[] data)
    {
        if (data == null || data.length < 512) return 0;
        if ((data[0] & 0xFF) != 0xD0 || (data[1] & 0xFF) != 0xCF || (data[2] & 0xFF) != 0x11 || (data[3] & 0xFF) != 0xE0)
        {
            return 0;
        }
        byte[] fmtid = new byte[] {
            (byte) 0xe0, (byte) 0x85, (byte) 0x9f, (byte) 0xf2,
            (byte) 0xf9, (byte) 0x4f, (byte) 0x68, (byte) 0x10,
            (byte) 0xab, (byte) 0x91, (byte) 0x08, (byte) 0x00,
            (byte) 0x2b, (byte) 0x27, (byte) 0xb3, (byte) 0xd9
        };
        int pos = -1;
        for (int i = 0; i <= data.length - 16; i++)
        {
            if (data[i] == fmtid[0] && data[i + 1] == fmtid[1])
            {
                boolean match = true;
                for (int j = 0; j < 16; j++)
                {
                    if (data[i + j] != fmtid[j]) { match = false; break; }
                }
                if (match) { pos = i; break; }
            }
        }
        if (pos < 28) return 0;

        int secOffset = readInt32LE(data, pos + 16);
        int streamStart = pos - 28;
        int secStart = streamStart + secOffset;
        if (secStart + 8 > data.length) return 0;

        int propCount = Math.min(readInt32LE(data, secStart + 4), 128);
        for (int i = 0; i < propCount; i++)
        {
            int entryOffset = secStart + 8 + i * 8;
            if (entryOffset + 8 > data.length) break;
            int propId = readInt32LE(data, entryOffset);
            int propValueOffset = readInt32LE(data, entryOffset + 4);

            if (propId == 14) // PIDSI_PAGE
            {
                int valPos = secStart + propValueOffset;
                if (valPos + 8 <= data.length)
                {
                    int valType = readInt32LE(data, valPos);
                    if (valType == 3)
                    {
                        return readInt32LE(data, valPos + 4);
                    }
                    else if (valType == 2)
                    {
                        return readInt16LE(data, valPos + 4);
                    }
                }
            }
        }
        return 0;
    }

    private static int readUInt16LE(byte[] data, int offset)
    {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int readInt32LE(byte[] data, int offset)
    {
        return (data[offset] & 0xFF)
            | ((data[offset + 1] & 0xFF) << 8)
            | ((data[offset + 2] & 0xFF) << 16)
            | ((data[offset + 3] & 0xFF) << 24);
    }

    private static int readInt16LE(byte[] data, int offset)
    {
        return (short) ((data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8));
    }

    private static final class DocxLayout
    {
        int widthTwips;
        int heightTwips;
        int topMarginTwips;
        int bottomMarginTwips;
        int leftMarginTwips;
        int rightMarginTwips;
        int columns;
        String sourcePaperType;
    }
}
