import test from 'node:test';
import assert from 'node:assert/strict';
import {
  analyzeDocxXmlParts,
  countDocxBreakPages,
  detectPaperTypeFromMm,
} from '../src/pages/edu/record/documentAnalyzer.ts';
import { derivePrintFields } from '../src/pages/edu/record/printRules.ts';

const A4_SECT =
  '<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1800" w:bottom="1440" w:left="1800"/></w:sectPr>';

test('stale app.xml <Pages>1</Pages> with 2 lastRenderedPageBreak resolves to 3 A4 pages and converts to 2 8K pages', () => {
  const appXml = '<Properties><Pages>1</Pages></Properties>';
  const docXml = `<w:document><w:body>
    <w:p><w:r><w:t>第一页文言文训练答案</w:t></w:r></w:p>
    <w:p><w:r><w:lastRenderedPageBreak/><w:t>第二页答案解析</w:t></w:r></w:p>
    <w:p><w:r><w:lastRenderedPageBreak/><w:t>第三页译文</w:t></w:r></w:p>
    ${A4_SECT}
  </w:body></w:document>`;

  const res = analyzeDocxXmlParts(appXml, docXml);
  assert.ok(res);
  assert.equal(res.parseable, true);
  assert.equal(res.pageCount, 3);
  assert.equal(res.sourcePaperType, 'A4');
  assert.equal(res.estimated, false);

  const derived = derivePrintFields({
    sourcePageCount: res.pageCount,
    sourcePaperType: res.sourcePaperType,
  });
  assert.deepEqual(derived, { paperType: '8K', pageCount: 2, printSide: '2' });
});

test('deduplicates manual page break immediately followed by lastRenderedPageBreak', () => {
  const docXml = `<w:document><w:body>
    <w:p><w:r><w:t>第一页</w:t><w:br w:type="page"/></w:r></w:p>
    <w:p><w:r><w:lastRenderedPageBreak/><w:t>第二页</w:t></w:r></w:p>
    <w:p><w:r><w:br w:type="page"/></w:r></w:p>
    <w:p><w:r><w:t>第三页</w:t></w:r></w:p>
    ${A4_SECT}
  </w:body></w:document>`;

  assert.equal(countDocxBreakPages(docXml), 3);
});

test('stale app.xml <Pages>1</Pages> without page breaks estimates multi-page Chinese answer sheet and converts to 8K', () => {
  const appXml = '<Properties><Pages>1</Pages></Properties>';
  const paragraphText = '【参考答案与解析】本题主要考查文言实词、虚词及句式翻译，需结合上下文语境准确理解人物形象与作者情感态度。';
  const paragraphs = Array.from({ length: 42 }, (_, idx) =>
    `<w:p><w:r><w:t>${idx + 1}. ${paragraphText}</w:t></w:r></w:p>`
  ).join('');
  const docXml = `<w:document><w:body>${paragraphs}${A4_SECT}</w:body></w:document>`;

  const res = analyzeDocxXmlParts(appXml, docXml);
  assert.ok(res);
  assert.equal(res.estimated, true);
  assert.equal(res.sourcePaperType, 'A4');
  assert.equal(res.pageCount, 3);

  const derived = derivePrintFields({
    sourcePageCount: res.pageCount,
    sourcePaperType: res.sourcePaperType,
  });
  assert.deepEqual(derived, { paperType: '8K', pageCount: 2, printSide: '2' });
});

test('short genuine 1-page A4 document stays 1 page and defaults to 16K single-sided', () => {
  const appXml = '<Properties><Pages>1</Pages></Properties>';
  const docXml = `<w:document><w:body>
    <w:p><w:r><w:t>通知：明天上午八点全校教研会。</w:t></w:r></w:p>
    ${A4_SECT}
  </w:body></w:document>`;

  const res = analyzeDocxXmlParts(appXml, docXml);
  assert.ok(res);
  assert.equal(res.pageCount, 1);
  assert.equal(res.sourcePaperType, 'A4');

  const derived = derivePrintFields({
    sourcePageCount: res.pageCount,
    sourcePaperType: res.sourcePaperType,
  });
  assert.deepEqual(derived, { paperType: '16K', pageCount: 1, printSide: '1' });
});

test('detects Letter and B5 as A4/16K so 3 pages convert to 2 8K pages', () => {
  assert.equal(detectPaperTypeFromMm(215.9, 279.4), 'A4');
  assert.equal(detectPaperTypeFromMm(182, 257), '16K');
  assert.equal(detectPaperTypeFromMm(260, 370), '8K');
  assert.equal(
    derivePrintFields({ sourcePageCount: 3, sourcePaperType: detectPaperTypeFromMm(182, 257) }).pageCount,
    2
  );
});
