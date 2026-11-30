import type { FileLike } from './wechatExportImport';

/** 纸张规格容差（毫米） */
const TOLERANCE_MM = 12.0;

function close(a: number, b: number) {
  return Math.abs(a - b) <= TOLERANCE_MM;
}

/**
 * 根据页面宽高（毫米）识别纸张规格：
 * - A4 (210×297) 与美标 Letter (215.9×279.4) 面积接近，统一归为 A4（换算 8K 时 2 合 1）
 * - A3 (297×420)
 * - 8K (260×370 / 270×390 / 260×368)
 * - 16K (184×260 / 195×270) 与 B5 (176×250 / 182×257) 面积接近，统一归为 16K（换算 8K 时 2 合 1）
 */
export function detectPaperTypeFromMm(wmm: number, hmm: number): string | undefined {
  const l = Math.min(wmm, hmm);
  const s = Math.max(wmm, hmm);
  if (close(s, 297) && close(l, 210)) return 'A4';
  if (close(s, 279.4) && close(l, 215.9)) return 'A4';
  if (close(s, 420) && close(l, 297)) return 'A3';
  if ((close(s, 370) || close(s, 390)) && (close(l, 260) || close(l, 270))) return '8K';
  if ((close(s, 270) || close(s, 260) || close(s, 250)) && (close(l, 195) || close(l, 184) || close(l, 176))) return '16K';
  return undefined;
}

export interface FastAnalysisResult {
  parseable: boolean;
  pageCount?: number;
  sourcePaperType?: string;
  source: 'local-docx' | 'local-pdf' | 'server';
  /** 是否为正文版面/行数估算页数（当 Word 保存的元数据缺失或停留在占位值 1 时） */
  estimated?: boolean;
  msg?: string;
}

interface DocxLayoutInfo {
  widthTwips: number;
  heightTwips: number;
  topMarginTwips: number;
  bottomMarginTwips: number;
  leftMarginTwips: number;
  rightMarginTwips: number;
  columns: number;
  sourcePaperType?: string;
}

const DEFAULT_A4_WIDTH_TWIPS = 11906; // 210 mm
const DEFAULT_A4_HEIGHT_TWIPS = 16838; // 297 mm
const DEFAULT_MARGIN_TB_TWIPS = 1440; // 25.4 mm
const DEFAULT_MARGIN_LR_TWIPS = 1800; // 31.75 mm

function extractXmlAttr(tag: string, attrName: string): string | undefined {
  const escaped = attrName.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const re = new RegExp(`(?:^|\\s)${escaped}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, 'i');
  const m = tag.match(re);
  return m ? (m[1] ?? m[2]) : undefined;
}

function parseDocxLayout(docXml: string): DocxLayoutInfo {
  // 优先取最后一个 <w:sectPr>（Word 正文默认节属性位于 body 末尾）
  const sectMatches = docXml.match(/<w:sectPr\b[\s\S]*?<\/w:sectPr>/gi);
  const targetSect = sectMatches && sectMatches.length > 0 ? sectMatches[sectMatches.length - 1] : docXml;

  let widthTwips = DEFAULT_A4_WIDTH_TWIPS;
  let heightTwips = DEFAULT_A4_HEIGHT_TWIPS;
  let sourcePaperType: string | undefined = 'A4';

  const pgSzMatch = targetSect.match(/<w:pgSz\b[^>]*\/?>/i) || docXml.match(/<w:pgSz\b[^>]*\/?>/i);
  if (pgSzMatch) {
    const w = Number(extractXmlAttr(pgSzMatch[0], 'w:w'));
    const h = Number(extractXmlAttr(pgSzMatch[0], 'w:h'));
    if (w > 0 && h > 0) {
      widthTwips = w;
      heightTwips = h;
      const wmm = (w * 25.4) / 1440;
      const hmm = (h * 25.4) / 1440;
      sourcePaperType = detectPaperTypeFromMm(wmm, hmm) || 'A4';
    }
  }

  let topMarginTwips = DEFAULT_MARGIN_TB_TWIPS;
  let bottomMarginTwips = DEFAULT_MARGIN_TB_TWIPS;
  let leftMarginTwips = DEFAULT_MARGIN_LR_TWIPS;
  let rightMarginTwips = DEFAULT_MARGIN_LR_TWIPS;
  const pgMarMatch = targetSect.match(/<w:pgMar\b[^>]*\/?>/i);
  if (pgMarMatch) {
    const t = Number(extractXmlAttr(pgMarMatch[0], 'w:top'));
    const b = Number(extractXmlAttr(pgMarMatch[0], 'w:bottom'));
    const l = Number(extractXmlAttr(pgMarMatch[0], 'w:left'));
    const r = Number(extractXmlAttr(pgMarMatch[0], 'w:right'));
    if (t >= 0 && !Number.isNaN(t)) topMarginTwips = t;
    if (b >= 0 && !Number.isNaN(b)) bottomMarginTwips = b;
    if (l >= 0 && !Number.isNaN(l)) leftMarginTwips = l;
    if (r >= 0 && !Number.isNaN(r)) rightMarginTwips = r;
  }

  let columns = 1;
  const colsMatch = targetSect.match(/<w:cols\b[^>]*\/?>/i);
  if (colsMatch) {
    const num = Number(extractXmlAttr(colsMatch[0], 'w:num'));
    if (num >= 1 && num <= 4) columns = num;
  }

  return {
    widthTwips,
    heightTwips,
    topMarginTwips,
    bottomMarginTwips,
    leftMarginTwips,
    rightMarginTwips,
    columns,
    sourcePaperType,
  };
}

function decodeXmlEntities(text: string): string {
  return text
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'");
}

function measureVisualUnits(text: string): number {
  let units = 0;
  for (let i = 0; i < text.length; i++) {
    const code = text.charCodeAt(i);
    // ASCII 可见字符与空格按半角宽度（0.52）计算，中日韩与全角标点按 1.0 计算
    units += code <= 0x00ff ? 0.52 : 1.0;
  }
  return units;
}

/**
 * 统计 word/document.xml 中的显式/已渲染分页数（去重同一分页点上的重复标记）：
 * - <w:lastRenderedPageBreak/>（Word / WPS 排版渲染写入的真实自动分页符）
 * - <w:br w:type="page"/>（手动分页符）
 * - 非首段 <w:pageBreakBefore/>（段前分页）
 * - 正文段落内的非 continuous <w:sectPr>（分节换页）
 */
export function countDocxBreakPages(docXml: string): number {
  const bodyMatch = docXml.match(/<w:body\b[^>]*>([\s\S]*?)<\/w:body>/i);
  const body = bodyMatch ? bodyMatch[1] : docXml;
  // 移除末尾 body 级 <w:sectPr>（文档最后一节属性，不代表新分页）
  const bodyWithoutTrailingSect = body.replace(/<w:sectPr\b[\s\S]*?<\/w:sectPr>\s*$/i, '');

  const tokenRe =
    /<w:lastRenderedPageBreak\b[^>]*\/?>|<w:br\b[^>]*\bw:type\s*=\s*(?:"page"|'page')[^>]*\/?>|<w:pageBreakBefore\b[^>]*\/?>|<w:sectPr\b[\s\S]*?<\/w:sectPr>|<w:t(?:\s+[^>]*)?>[\s\S]*?<\/w:t>|<w:drawing\b[\s\S]*?<\/w:drawing>/gi;

  let breaks = 0;
  let hasSeenContent = false;
  let justBroke = false;

  let m: RegExpExecArray | null;
  while ((m = tokenRe.exec(bodyWithoutTrailingSect)) !== null) {
    const tok = m[0];
    if (/^<w:t\b/i.test(tok)) {
      const inner = tok.replace(/^<w:t[^>]*>/i, '').replace(/<\/w:t>$/i, '');
      if (inner.length > 0) {
        hasSeenContent = true;
        justBroke = false;
      }
      continue;
    }
    if (/^<w:drawing\b/i.test(tok)) {
      hasSeenContent = true;
      justBroke = false;
      continue;
    }
    if (/^<w:pageBreakBefore\b/i.test(tok)) {
      const val = extractXmlAttr(tok, 'w:val');
      if (val === '0' || val === 'false') continue;
      if (hasSeenContent && !justBroke) {
        breaks += 1;
        justBroke = true;
      }
      continue;
    }
    if (/^<w:sectPr\b/i.test(tok)) {
      const typeMatch = tok.match(/<w:type\b[^>]*\/?>/i);
      const typeVal = typeMatch ? extractXmlAttr(typeMatch[0], 'w:val')?.toLowerCase() : undefined;
      if (typeVal === 'continuous') continue;
      if (hasSeenContent && !justBroke) {
        breaks += 1;
        justBroke = true;
      }
      continue;
    }
    // <w:lastRenderedPageBreak/> 或 <w:br w:type="page"/>
    if (!justBroke) {
      breaks += 1;
      justBroke = true;
    }
  }

  return 1 + breaks;
}

/**
 * 基于 word/document.xml 的真实页面尺寸、页边距、分栏、字号、段落文本、表格行与图片尺寸，
 * 保守估算实际打印页数（仅当 Word 未写入分页标记且 app.xml 缺失/停留在占位值 1 时启用）。
 */
export function estimateDocxPagesFromContent(docXml: string, layout: DocxLayoutInfo): number {
  const bodyMatch = docXml.match(/<w:body\b[^>]*>([\s\S]*?)<\/w:body>/i);
  const body = bodyMatch ? bodyMatch[1] : docXml;

  const contentWidth = Math.max(4000, layout.widthTwips - layout.leftMarginTwips - layout.rightMarginTwips);
  const contentHeight = Math.max(6000, layout.heightTwips - layout.topMarginTwips - layout.bottomMarginTwips);
  const colWidth = contentWidth / Math.max(1, layout.columns);
  const pageCapacityTwips = contentHeight * Math.max(1, layout.columns);

  // 默认中文试卷/答案常用五号字 10.5pt (= 21 half-points = 210 twips)，默认 1.25 倍行距
  const defaultFontTwips = 210;
  let totalHeightTwips = 0;

  // 逐段估算文本与内嵌图片高度（表格内段落也会被统计，配合表格行基础间距做平滑）
  const paraRe = /<w:p\b[^>]*>([\s\S]*?)<\/w:p>/gi;
  let pm: RegExpExecArray | null;
  while ((pm = paraRe.exec(body)) !== null) {
    const pXml = pm[1];

    // 字号（half-points -> twips: 1 half-point = 10 twips）
    const szMatch = pXml.match(/<w:sz\b[^>]*\/?>/i);
    const szHalfPt = szMatch ? Number(extractXmlAttr(szMatch[0], 'w:val')) : 0;
    const fontTwips = szHalfPt >= 12 && szHalfPt <= 72 ? szHalfPt * 10 : defaultFontTwips;

    // 段落前后间距与行距
    let spaceBefore = 0;
    let spaceAfter = 60;
    let lineHeightTwips = Math.round(fontTwips * 1.45);
    const spacingMatch = pXml.match(/<w:spacing\b[^>]*\/?>/i);
    if (spacingMatch) {
      const before = Number(extractXmlAttr(spacingMatch[0], 'w:before'));
      const after = Number(extractXmlAttr(spacingMatch[0], 'w:after'));
      const line = Number(extractXmlAttr(spacingMatch[0], 'w:line'));
      const lineRule = extractXmlAttr(spacingMatch[0], 'w:lineRule')?.toLowerCase();
      if (before > 0 && before < 2000) spaceBefore = before;
      if (after >= 0 && after < 2000) spaceAfter = after;
      if (line > 0) {
        if (lineRule === 'exact' || lineRule === 'atleast') {
          lineHeightTwips = Math.max(fontTwips, Math.min(line, 1200));
        } else {
          // auto 倍数行距，240 = 单倍行距
          lineHeightTwips = Math.max(fontTwips, Math.round(fontTwips * 1.25 * (line / 240)));
        }
      }
    }

    // 缩进
    let indentTwips = 0;
    const indMatch = pXml.match(/<w:ind\b[^>]*\/?>/i);
    if (indMatch) {
      const indL = Number(extractXmlAttr(indMatch[0], 'w:left')) || 0;
      const indR = Number(extractXmlAttr(indMatch[0], 'w:right')) || 0;
      indentTwips = Math.max(0, Math.min(indL + indR, colWidth * 0.4));
    }

    const effectiveWidth = Math.max(2000, colWidth - indentTwips);
    const charsPerLine = Math.max(12, effectiveWidth / fontTwips);

    // 按软换行 <w:br/> / <w:cr/> 切分段落内多行
    const chunks = pXml.split(/<w:(?:br|cr)\b[^>]*\/?>/i);
    let paraLines = 0;
    let hasText = false;
    for (const chunk of chunks) {
      const textParts: string[] = [];
      const tRe = /<w:t(?:\s+[^>]*)?>([\s\S]*?)<\/w:t>/gi;
      let tm: RegExpExecArray | null;
      while ((tm = tRe.exec(chunk)) !== null) {
        textParts.push(decodeXmlEntities(tm[1]));
      }
      const chunkText = textParts.join('');
      if (chunkText.length > 0) {
        hasText = true;
        const units = measureVisualUnits(chunkText);
        paraLines += Math.max(1, Math.ceil(units / charsPerLine));
      } else if (chunks.length > 1) {
        paraLines += 1;
      }
    }

    // 检查段内图片高度（1 twip = 635 EMU）
    let imageHeightTwips = 0;
    const extentRe = /<wp:extent\b[^>]*\/?>/gi;
    let em: RegExpExecArray | null;
    while ((em = extentRe.exec(pXml)) !== null) {
      const cy = Number(extractXmlAttr(em[0], 'cy'));
      if (cy > 0) {
        imageHeightTwips += Math.min(contentHeight, cy / 635);
      }
    }

    if (!hasText && imageHeightTwips === 0) {
      // 空行占位
      totalHeightTwips += Math.round(lineHeightTwips * 0.85);
    } else {
      totalHeightTwips += paraLines * lineHeightTwips + imageHeightTwips + spaceBefore + spaceAfter;
    }
  }

  // 如果估算高度仅略超 1 页（< 1.15 页），保守仍算 1 页，避免单页文档误报成 2 页
  const ratio = totalHeightTwips / pageCapacityTwips;
  if (ratio <= 1.15) return 1;
  return Math.max(1, Math.ceil(ratio));
}

/**
 * 纯前端本地解析 DOCX（从 docProps/app.xml + word/document.xml 综合解析页数与纸张规格）
 * 重点解决 WPS / 题库导出文档中 app.xml <Pages> 停留在占位值 1 的问题。
 */
export function analyzeDocxXmlParts(appXml: string | null, docXml: string | null): FastAnalysisResult | null {
  let appPages = 0;
  let appLines = 0;
  if (appXml) {
    const pagesMatch = appXml.match(/<Pages(?:\s+[^>]*)?>(\d+)<\/Pages>/i);
    if (pagesMatch && Number(pagesMatch[1]) > 0) {
      appPages = Number(pagesMatch[1]);
    }
    const linesMatch = appXml.match(/<Lines(?:\s+[^>]*)?>(\d+)<\/Lines>/i);
    if (linesMatch && Number(linesMatch[1]) > 0) {
      appLines = Number(linesMatch[1]);
    }
  }

  const layout = docXml ? parseDocxLayout(docXml) : null;
  const sourcePaperType = layout?.sourcePaperType || 'A4';
  const breakPages = docXml ? countDocxBreakPages(docXml) : 0;

  // 1. 优先信任 document.xml 中真实渲染/显式分页符（解决 app.xml 过期为 1 的情况）
  if (breakPages > 1) {
    const pageCount = Math.max(appPages, breakPages);
    return {
      parseable: true,
      pageCount,
      sourcePaperType,
      source: 'local-docx',
      estimated: false,
      msg: `原稿 ${pageCount} 页（Word 保存的页数，请核对打印预览）`,
    };
  }

  // 2. 文档无分页符，但 app.xml 记录了多页（> 1），信任 app.xml
  if (appPages > 1) {
    return {
      parseable: true,
      pageCount: appPages,
      sourcePaperType,
      source: 'local-docx',
      estimated: false,
      msg: `原稿 ${appPages} 页（Word 保存的页数，请核对打印预览）`,
    };
  }

  // 3. app.xml 缺失或停留在占位值 1 且 document.xml 无分页符：结合正文版面与 app.xml 行数估算
  let estimatedPages = 0;
  if (docXml && layout) {
    estimatedPages = estimateDocxPagesFromContent(docXml, layout);
  }
  if (appLines > 46) {
    const linesEst = Math.ceil(appLines / 42);
    estimatedPages = Math.max(estimatedPages, linesEst);
  }

  if (estimatedPages > 1) {
    return {
      parseable: true,
      pageCount: estimatedPages,
      sourcePaperType,
      source: 'local-docx',
      estimated: true,
      msg: `原稿约 ${estimatedPages} 页（Word 元数据未更新，按正文版面估算，请核对打印预览）`,
    };
  }

  if (appPages === 1 || docXml) {
    return {
      parseable: true,
      pageCount: 1,
      sourcePaperType,
      source: 'local-docx',
      estimated: appPages !== 1,
      msg: `原稿 1 页（Word 保存的页数，请核对打印预览）`,
    };
  }

  return null;
}

/**
 * 纯前端本地秒级解析 DOCX（免上传服务器，读取 docProps/app.xml 与 word/document.xml）
 */
export async function fastExtractDocxMetadata(file: FileLike | Blob): Promise<FastAnalysisResult | null> {
  try {
    if (typeof (file as any).arrayBuffer !== 'function') return null;
    const arrayBuffer: ArrayBuffer = await (file as any).arrayBuffer();
    const bytes = new Uint8Array(arrayBuffer);
    const view = new DataView(arrayBuffer);
    const len = bytes.length;
    if (len < 30) return null;

    // 寻找 Central Directory End (EOCD): 0x06054b50（从末尾逆向搜索）
    let eocdOffset = -1;
    for (let i = len - 22; i >= Math.max(0, len - 65557); i--) {
      if (view.getUint32(i, true) === 0x06054b50) {
        eocdOffset = i;
        break;
      }
    }
    if (eocdOffset === -1) return null;

    const cdOffset = view.getUint32(eocdOffset + 16, true);
    const cdRecords = view.getUint16(eocdOffset + 10, true);
    let p = cdOffset;
    let appXmlData: { method: number; data: Uint8Array } | null = null;
    let docXmlData: { method: number; data: Uint8Array } | null = null;
    const decoder = new TextDecoder('utf-8');

    for (let i = 0; i < cdRecords && p < len; i++) {
      if (view.getUint32(p, true) !== 0x02014b50) break;
      const method = view.getUint16(p + 10, true);
      const compSize = view.getUint32(p + 20, true);
      const nameLen = view.getUint16(p + 28, true);
      const extraLen = view.getUint16(p + 30, true);
      const commentLen = view.getUint16(p + 32, true);
      const localHeaderOffset = view.getUint32(p + 42, true);
      const name = decoder.decode(bytes.subarray(p + 46, p + 46 + nameLen));

      if (name === 'docProps/app.xml' || name === 'word/document.xml') {
        const localNameLen = view.getUint16(localHeaderOffset + 26, true);
        const localExtraLen = view.getUint16(localHeaderOffset + 28, true);
        const dataOffset = localHeaderOffset + 30 + localNameLen + localExtraLen;
        const compressed = bytes.subarray(dataOffset, dataOffset + compSize);
        if (name === 'docProps/app.xml') appXmlData = { method, data: compressed };
        if (name === 'word/document.xml') docXmlData = { method, data: compressed };
      }
      p += 46 + nameLen + extraLen + commentLen;
    }

    const decompress = async (item: { method: number; data: Uint8Array }) => {
      if (item.method === 0) return decoder.decode(item.data);
      if (item.method === 8 && typeof DecompressionStream !== 'undefined') {
        const ds = new DecompressionStream('deflate-raw');
        const writer = ds.writable.getWriter();
        writer.write(item.data as any);
        writer.close();
        const res = new Response(ds.readable);
        return await res.text();
      }
      return null;
    };

    const appXml = appXmlData ? await decompress(appXmlData) : null;
    const docXml = docXmlData ? await decompress(docXmlData) : null;

    return analyzeDocxXmlParts(appXml, docXml);
  } catch {
    return null;
  }
}

function readOlePropertyIntMap(bytes: Uint8Array, view: DataView, fmtid: number[]): Map<number, number> {
  const map = new Map<number, number>();
  const len = bytes.length;
  let pos = -1;
  for (let i = 0; i <= len - 16; i++) {
    if (bytes[i] === fmtid[0] && bytes[i + 1] === fmtid[1]) {
      let match = true;
      for (let j = 0; j < 16; j++) {
        if (bytes[i + j] !== fmtid[j]) {
          match = false;
          break;
        }
      }
      if (match) {
        pos = i;
        break;
      }
    }
  }
  if (pos < 28) return map;

  const secOffset = view.getUint32(pos + 16, true);
  const streamStart = pos - 28;
  const secStart = streamStart + secOffset;
  if (secStart + 8 > len) return map;

  const propCount = Math.min(view.getUint32(secStart + 4, true), 128);
  for (let i = 0; i < propCount; i++) {
    const entryOffset = secStart + 8 + i * 8;
    if (entryOffset + 8 > len) break;
    const propId = view.getUint32(entryOffset, true);
    const propValueOffset = view.getUint32(entryOffset + 4, true);
    const valPos = secStart + propValueOffset;
    if (valPos + 8 <= len) {
      const valType = view.getUint32(valPos, true);
      if (valType === 3) {
        map.set(propId, view.getInt32(valPos + 4, true));
      } else if (valType === 2) {
        map.set(propId, view.getInt16(valPos + 4, true));
      }
    }
  }
  return map;
}

/**
 * 纯前端本地秒级解析老版 Word .doc（OLE2 / Compound Document 格式）
 * 同时读取 SummaryInformation（页数/字数/字符数）与 DocumentSummaryInformation（行数/段数），
 * 当 PIDSI_PAGE 停留在占位值 1 但行数/字符数明显超过 1 页时自动按版面估算并默认按 A4 参与 8K 换算。
 */
export async function fastExtractDocMetadata(file: FileLike | Blob): Promise<FastAnalysisResult | null> {
  try {
    if (typeof (file as any).arrayBuffer !== 'function') return null;
    const arrayBuffer: ArrayBuffer = await (file as any).arrayBuffer();
    const bytes = new Uint8Array(arrayBuffer);
    const view = new DataView(arrayBuffer);
    const len = bytes.length;
    if (len < 512) return null;

    // 检查 OLE2 魔数：0xe011cfd0 (little-endian for d0 cf 11 e0)
    if (view.getUint32(0, true) !== 0xe011cfd0) return null;

    // SummaryInformation FMTID: e0859ff2-f94f-6810-ab91-08002b27b3d9
    const summaryFmtid = [0xe0, 0x85, 0x9f, 0xf2, 0xf9, 0x4f, 0x68, 0x10, 0xab, 0x91, 0x08, 0x00, 0x2b, 0x27, 0xb3, 0xd9];
    // DocumentSummaryInformation FMTID: d5cdd502-2e9c-101b-9397-08002b2cf9ae
    const docSummaryFmtid = [0x02, 0xd5, 0xcd, 0xd5, 0x9c, 0x2e, 0x1b, 0x10, 0x93, 0x97, 0x08, 0x00, 0x2b, 0x2c, 0xf9, 0xae];

    const summary = readOlePropertyIntMap(bytes, view, summaryFmtid);
    const docSummary = readOlePropertyIntMap(bytes, view, docSummaryFmtid);

    const rawPages = summary.get(14) || 0; // PIDSI_PAGE
    const charCount = summary.get(16) || 0; // PIDSI_CHARCOUNT
    const lineCount = docSummary.get(5) || 0; // PIDDSI_LINECOUNT

    if (rawPages > 1) {
      return {
        parseable: true,
        pageCount: rawPages,
        sourcePaperType: 'A4',
        source: 'local-docx',
        estimated: false,
        msg: `原稿 ${rawPages} 页（Word 保存的页数，请核对打印预览）`,
      };
    }

    // 当 PIDSI_PAGE 停留在 1 或缺失时，利用行数/字符数识别过期占位值
    let estimatedPages = 0;
    if (lineCount > 46) {
      estimatedPages = Math.max(estimatedPages, Math.ceil(lineCount / 42));
    }
    if (charCount > 1500) {
      estimatedPages = Math.max(estimatedPages, Math.ceil(charCount / 1150));
    }
    if (estimatedPages > 1) {
      return {
        parseable: true,
        pageCount: estimatedPages,
        sourcePaperType: 'A4',
        source: 'local-docx',
        estimated: true,
        msg: `原稿约 ${estimatedPages} 页（Word 元数据未更新，按内容量估算，请核对打印预览）`,
      };
    }

    // 若 .doc 仅读到 1 页，返回 null 交由服务端 POI POIFSFileSystem 进一步精准读取（避免 OLE2 扇区碎片误读）
    return null;
  } catch {
    return null;
  }
}

/**
 * 纯前端快速分析文件页数入口（Word docx/doc 本地秒解，不确定时回退服务端精准解析）
 */
export async function fastAnalyzeFile(file: FileLike | Blob): Promise<FastAnalysisResult | null> {
  const fileName = (file as any).name || '';
  const ext = fileName.split('.').pop()?.toLowerCase() || '';

  if (['docx', 'docm'].includes(ext)) {
    const localDocx = await fastExtractDocxMetadata(file);
    if (localDocx) return localDocx;
  }

  if (ext === 'doc') {
    const localDoc = await fastExtractDocMetadata(file);
    if (localDoc) return localDoc;
  }

  return null;
}
