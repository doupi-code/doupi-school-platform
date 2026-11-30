package com.doupi.edu.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import org.apache.poi.hpsf.PropertySetFactory;
import org.apache.poi.hpsf.SummaryInformation;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.junit.jupiter.api.Test;

import com.doupi.edu.domain.dto.DocumentAnalysisResult;

class DocumentPageAnalyzerTest
{
    private static final String A4_SECT =
        "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1800\" w:bottom=\"1440\" w:left=\"1800\"/></w:sectPr>";

    @Test
    void docxStaleAppPagesUsesLastRenderedPageBreaks()
    {
        String appXml = "<Properties><Pages>1</Pages></Properties>";
        String docXml = "<w:document><w:body>"
            + "<w:p><w:r><w:t>第一页内容</w:t></w:r></w:p>"
            + "<w:p><w:r><w:lastRenderedPageBreak/><w:t>第二页内容</w:t></w:r></w:p>"
            + "<w:p><w:r><w:lastRenderedPageBreak/><w:t>第三页内容</w:t></w:r></w:p>"
            + A4_SECT + "</w:body></w:document>";

        DocumentAnalysisResult res = DocumentPageAnalyzer.analyzeDocxXmlParts(1, appXml, docXml);
        assertTrue(Boolean.TRUE.equals(res.getParseable()));
        assertEquals(3, res.getPageCount());
        assertEquals("A4", res.getSourcePaperType());
    }

    @Test
    void docxDeduplicatesManualAndRenderedBreakAtSameBoundary()
    {
        String docXml = "<w:document><w:body>"
            + "<w:p><w:r><w:t>第一页</w:t><w:br w:type=\"page\"/></w:r></w:p>"
            + "<w:p><w:r><w:lastRenderedPageBreak/><w:t>第二页</w:t></w:r></w:p>"
            + "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>"
            + "<w:p><w:r><w:t>第三页</w:t></w:r></w:p>"
            + A4_SECT + "</w:body></w:document>";

        assertEquals(3, DocumentPageAnalyzer.countDocxBreakPages(docXml));
    }

    @Test
    void docxStaleAppPagesWithoutBreaksEstimatesFromBodyContent()
    {
        String appXml = "<Properties><Pages>1</Pages></Properties>";
        StringBuilder paragraphs = new StringBuilder();
        String text = "【参考答案与解析】本题主要考查文言实词、虚词及句式翻译，需结合上下文语境准确理解人物形象与作者情感态度。";
        for (int i = 1; i <= 42; i++)
        {
            paragraphs.append("<w:p><w:r><w:t>").append(i).append(". ").append(text).append("</w:t></w:r></w:p>");
        }
        String docXml = "<w:document><w:body>" + paragraphs + A4_SECT + "</w:body></w:document>";

        DocumentAnalysisResult res = DocumentPageAnalyzer.analyzeDocxXmlParts(1, appXml, docXml);
        assertTrue(Boolean.TRUE.equals(res.getParseable()));
        assertEquals(3, res.getPageCount());
        assertEquals("A4", res.getSourcePaperType());
    }

    @Test
    void docStaleSummaryPageUsesFibCharCountAndDefaultsToA4() throws Exception
    {
        byte[] docBytes = buildMinimalDoc(1, 0, 3200);
        DocumentAnalysisResult res = DocumentPageAnalyzer.analyzeDoc(docBytes);

        assertTrue(Boolean.TRUE.equals(res.getParseable()));
        assertEquals(3, res.getPageCount());
        assertEquals("A4", res.getSourcePaperType());
    }

    @Test
    void docValidSummaryPagesPreservedWithA4PaperType() throws Exception
    {
        byte[] docBytes = buildMinimalDoc(3, 2800, 2800);
        DocumentAnalysisResult res = DocumentPageAnalyzer.analyzeDoc(docBytes);

        assertTrue(Boolean.TRUE.equals(res.getParseable()));
        assertEquals(3, res.getPageCount());
        assertEquals("A4", res.getSourcePaperType());
    }

    @Test
    void detectPaperTypeSupportsLetterAndB5()
    {
        assertEquals("A4", DocumentPageAnalyzer.detectPaperType(215.9, 279.4));
        assertEquals("16K", DocumentPageAnalyzer.detectPaperType(182.0, 257.0));
        assertEquals("8K", DocumentPageAnalyzer.detectPaperType(260.0, 370.0));
    }

    private static byte[] buildMinimalDoc(int pageCount, int summaryCharCount, int fibCcpText) throws Exception
    {
        try (POIFSFileSystem fs = new POIFSFileSystem();
             ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            SummaryInformation si = PropertySetFactory.newSummaryInformation();
            si.setPageCount(pageCount);
            if (summaryCharCount > 0)
            {
                si.setCharCount(summaryCharCount);
            }
            si.write(fs.getRoot(), SummaryInformation.DEFAULT_STREAM_NAME);

            byte[] fib = new byte[80];
            // wIdent = 0xA5EC
            fib[0] = (byte) 0xEC;
            fib[1] = (byte) 0xA5;
            // csw = 14 at 0x20
            fib[0x20] = 14;
            // cslw = 22 at 0x3E
            fib[0x3E] = 22;
            // ccpText at 0x4C (little-endian int32)
            fib[0x4C] = (byte) (fibCcpText & 0xFF);
            fib[0x4D] = (byte) ((fibCcpText >> 8) & 0xFF);
            fib[0x4E] = (byte) ((fibCcpText >> 16) & 0xFF);
            fib[0x4F] = (byte) ((fibCcpText >> 24) & 0xFF);
            fs.createDocument(new ByteArrayInputStream(fib), "WordDocument");

            fs.writeFilesystem(out);
            return out.toByteArray();
        }
    }
}
