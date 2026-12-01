import type {PrintCandidate} from './chatPrefill';
const area:Record<string,number>={A4:210*297,A3:297*420,'8K':260*370,'16K':195*270};

/** 新登记固定增加：模板用纸 1 张、印刷预览用纸 1 张 */
export const DEFAULT_TEMPLATE_PAPER_COUNT = 1;
export const DEFAULT_PREVIEW_PAPER_COUNT = 1;
export const DEFAULT_EXTRA_PAPER_COUNT = DEFAULT_TEMPLATE_PAPER_COUNT + DEFAULT_PREVIEW_PAPER_COUNT;

export function convertPages(pages:number|undefined,source:string|undefined,target:string) {
  if(!pages || !source || !area[source] || !area[target]) return pages;
  if(area[target]>=area[source]*1.5) return Math.ceil(pages/2);
  if(area[source]>=area[target]*1.5) return pages*2;
  return pages;
}

export function derivePrintFields(task:PrintCandidate,current:Record<string,unknown>={},manual:ReadonlySet<string>=new Set()) {
  const original=task.sourcePageCount ?? task.pageCount ?? undefined;
  const paperType=manual.has('paperType') ? current.paperType as string : task.paperType || (task.sourcePaperType==='A4' && original===1?'16K':'8K');
  const pageCount=manual.has('pageCount') ? current.pageCount as number|undefined : convertPages(task.pageCount ?? original,task.sourcePaperType,paperType);
  const defaultSide = (Number(pageCount) || 1) <= 1 ? '1' : '2';
  const printSide = manual.has('printSide')
    ? (current.printSide as string || defaultSide)
    : (task.printSide || defaultSide);
  return {paperType,pageCount,printSide};
}

/** 计算正式印刷耗纸张数（不含模板和预览额外用纸） */
export function calculateFormalSheets(count: number, pages: number, side: string): number {
  const p = Math.max(1, Number(pages) || 1);
  const c = Math.max(0, Number(count) || 0);
  if (side === '2') {
    return c * Math.ceil(p / 2);
  }
  return c * p;
}

/** 计算含额外用纸（模板+预览）的单条记录总耗纸张数 */
export function calculateTotalSheetsWithExtra(
  count: number,
  pages: number,
  side: string,
  templatePaperCount: number = DEFAULT_TEMPLATE_PAPER_COUNT,
  previewPaperCount: number = DEFAULT_PREVIEW_PAPER_COUNT
): number {
  const c = Number(count) || 0;
  if (c <= 0) return 0;
  const formal = calculateFormalSheets(c, pages, side);
  const extra = Math.max(0, Number(templatePaperCount) || 0) + Math.max(0, Number(previewPaperCount) || 0);
  return formal + extra;
}

/** 计算试卷与答案拆分时的耗纸明细（拆分为两条登记，每条各加 2 张，合计增加 4 张） */
export function calculateSplitSheetsWithExtra(
  valuesOrExamCount:
    | {
        printCount?: number;
        pageCount?: number;
        printSide?: string;
        answerPageCount?: number;
        answerPrintCount?: number;
        answerPrintSide?: string;
      }
    | number,
  examPageOrTemplateCount: number = DEFAULT_TEMPLATE_PAPER_COUNT,
  examSideOrPreviewCount: string | number = DEFAULT_PREVIEW_PAPER_COUNT,
  ansPrintCountArg?: number,
  ansPageCountArg?: number,
  ansPrintSideArg?: string,
  templatePaperCountArg: number = DEFAULT_TEMPLATE_PAPER_COUNT,
  previewPaperCountArg: number = DEFAULT_PREVIEW_PAPER_COUNT
) {
  let examPage: number;
  let ansPage: number;
  let examCount: number;
  let ansCount: number;
  let examSide: string;
  let ansSide: string;
  let templatePaperCount: number;
  let previewPaperCount: number;

  if (typeof valuesOrExamCount === 'object' && valuesOrExamCount !== null) {
    const totalPageCount = Math.max(2, Number(valuesOrExamCount?.pageCount) || 2);
    ansPage = Math.min(Math.max(1, Number(valuesOrExamCount?.answerPageCount) || 1), Math.max(1, totalPageCount - 1));
    examPage = Math.max(1, totalPageCount - ansPage);
    examCount = Math.max(0, Number(valuesOrExamCount?.printCount) || 0);
    ansCount = Math.max(0, Number(valuesOrExamCount?.answerPrintCount) || 0);
    examSide = String(valuesOrExamCount?.printSide || '1');
    ansSide = String(valuesOrExamCount?.answerPrintSide || '1');
    templatePaperCount = Number(examPageOrTemplateCount ?? DEFAULT_TEMPLATE_PAPER_COUNT);
    previewPaperCount = Number(examSideOrPreviewCount ?? DEFAULT_PREVIEW_PAPER_COUNT);
  } else {
    examCount = Math.max(0, Number(valuesOrExamCount) || 0);
    examPage = Math.max(1, Number(examPageOrTemplateCount) || 1);
    examSide = String(examSideOrPreviewCount || '1');
    ansCount = Math.max(0, Number(ansPrintCountArg) || 0);
    ansPage = Math.max(1, Number(ansPageCountArg) || 1);
    ansSide = String(ansPrintSideArg || '1');
    templatePaperCount = Number(templatePaperCountArg ?? DEFAULT_TEMPLATE_PAPER_COUNT);
    previewPaperCount = Number(previewPaperCountArg ?? DEFAULT_PREVIEW_PAPER_COUNT);
  }

  const singleExtra = Math.max(0, Number(templatePaperCount) || 0) + Math.max(0, Number(previewPaperCount) || 0);

  const examFormalSheets = calculateFormalSheets(examCount, examPage, examSide);
  const examTotalSheets = examCount > 0 ? examFormalSheets + singleExtra : 0;
  const answerFormalSheets = calculateFormalSheets(ansCount, ansPage, ansSide);
  const answerTotalSheets = ansCount > 0 ? answerFormalSheets + singleExtra : 0;

  return {
    examPage,
    ansPage,
    examFormalSheets,
    examTotalSheets,
    examSheets: examTotalSheets,
    answerFormalSheets,
    answerTotalSheets,
    answerSheets: answerTotalSheets,
    extraSheetsPerRecord: singleExtra,
    totalExtraSheets: (examCount > 0 ? singleExtra : 0) + (ansCount > 0 ? singleExtra : 0),
    totalSheets: examTotalSheets + answerTotalSheets,
  };
}

/** 判断记录是否为历史旧规则记录（templatePaperCount=0 且 previewPaperCount=0） */
export function isLegacyExtraPaperRecord(record?: {
  templatePaperCount?: number | null;
  previewPaperCount?: number | null;
} | null): boolean {
  if (!record) return false;
  const t = Number(record.templatePaperCount ?? 0);
  const p = Number(record.previewPaperCount ?? 0);
  return t === 0 && p === 0;
}

/** 关联班级下拉中的特殊选项：全年级 */
export const ALL_GRADE_CLASS_VALUE = '__ALL_GRADE__';
export const ALL_GRADE_CLASS_LABEL = '全年级';
export const PERSONAL_USAGE_LABEL = '个人用途';

export type PrintUsageScope = 'personal' | 'class';
export type ClassSelectionValue = number | string;

export interface ClassOptionLike {
  classId: number | string;
  className: string;
  grade?: string;
}

/**
 * 规范化关联班级多选值：
 * - 新勾选「全年级」时，自动互斥清空零散班级，仅保留「全年级」；
 * - 原本为「全年级」又勾选具体班级时，自动移除「全年级」，仅保留具体班级。
 */
export function normalizeClassSelection(
  nextValues: ClassSelectionValue[] | ClassSelectionValue | null | undefined,
  prevValues?: ClassSelectionValue[] | null
): ClassSelectionValue[] {
  const next = Array.isArray(nextValues)
    ? nextValues.filter((v) => v !== null && v !== undefined && v !== '')
    : nextValues !== null && nextValues !== undefined && nextValues !== ''
      ? [nextValues]
      : [];
  const prev = Array.isArray(prevValues) ? prevValues : [];
  const hadAll = prev.includes(ALL_GRADE_CLASS_VALUE);
  const hasAll = next.includes(ALL_GRADE_CLASS_VALUE);

  if (hasAll && !hadAll) {
    return [ALL_GRADE_CLASS_VALUE];
  }
  if (hasAll && hadAll && next.length > 1) {
    return next.filter((v) => v !== ALL_GRADE_CLASS_VALUE);
  }
  return next;
}

/**
 * 从已有登记记录、微信识别任务或历史草稿还原多选班级数组（兼容旧单选 classId）
 */
export function parseClassSelectionFromRecord(
  record: {
    classIds?: ClassSelectionValue[] | null;
    classId?: number | string | null;
    className?: string | null;
  } | null | undefined,
  classList: ClassOptionLike[] = []
): ClassSelectionValue[] {
  if (!record) return [];

  if (Array.isArray(record.classIds) && record.classIds.length > 0) {
    return normalizeClassSelection(record.classIds, []);
  }

  const rawName = (record.className || '').trim();
  if (rawName === PERSONAL_USAGE_LABEL) {
    return [];
  }
  if (rawName === ALL_GRADE_CLASS_LABEL || rawName.endsWith(ALL_GRADE_CLASS_LABEL)) {
    return [ALL_GRADE_CLASS_VALUE];
  }

  if (rawName) {
    const tokens = rawName
      .split(/[、,，/]+/)
      .map((s) => s.trim())
      .filter(Boolean);
    if (tokens.length > 1) {
      const matchedIds: ClassSelectionValue[] = [];
      for (const token of tokens) {
        const found = classList.find((c) => c.className?.trim() === token);
        if (found && !matchedIds.some((id) => String(id) === String(found.classId))) {
          matchedIds.push(found.classId);
        }
      }
      if (matchedIds.length > 0) {
        return matchedIds;
      }
    }
  }

  if (record.classId !== null && record.classId !== undefined && record.classId !== '' && Number(record.classId) > 0) {
    const matched = classList.find((c) => String(c.classId) === String(record.classId));
    return [matched ? matched.classId : record.classId];
  }

  if (rawName) {
    const found = classList.find((c) => c.className?.trim() === rawName);
    if (found) return [found.classId];
  }

  return [];
}

/**
 * 将表单中的多选班级值转换为后端提交载荷：
 * - 全年级：classId = 0, className = '全年级'
 * - 单班：classId = 该班ID, className = 班名
 * - 多班：classId = 0, className = '高三(1)班、高三(2)班'
 */
export function resolveClassPayload(
  selectedValues: ClassSelectionValue[] | ClassSelectionValue | null | undefined,
  classList: ClassOptionLike[] = [],
  fallbackGrade = ''
): { classId: number | null; className: string; grade: string } {
  const normalized = normalizeClassSelection(selectedValues, []);
  if (normalized.length === 0) {
    return { classId: null, className: '', grade: fallbackGrade || '' };
  }

  if (normalized.includes(ALL_GRADE_CLASS_VALUE)) {
    return {
      classId: 0,
      className: ALL_GRADE_CLASS_LABEL,
      grade: fallbackGrade || '',
    };
  }

  const matched: ClassOptionLike[] = [];
  for (const val of normalized) {
    const found = classList.find((c) => String(c.classId) === String(val));
    if (found && !matched.some((item) => String(item.classId) === String(found.classId))) {
      matched.push(found);
    }
  }

  if (matched.length === 1) {
    const single = matched[0];
    return {
      classId: Number(single.classId),
      className: single.className,
      grade: fallbackGrade || single.grade || '',
    };
  }

  if (matched.length > 1) {
    const inferredGrade = matched.find((c) => c.grade)?.grade || '';
    return {
      classId: 0,
      className: matched.map((c) => c.className).join('、'),
      grade: fallbackGrade || inferredGrade || '',
    };
  }

  const firstNumeric = Number(normalized[0]);
  return {
    classId: Number.isFinite(firstNumeric) && firstNumeric > 0 ? firstNumeric : 0,
    className: '',
    grade: fallbackGrade || '',
  };
}

/**
 * 从已有记录、微信识别任务或草稿推导使用归属：
 * - 显式保存过 usageScope 时优先复用
 * - className === '个人用途' 返回 'personal'
 * - 已包含有效班级/全年级信息返回 'class'
 * - 未识别到任何归属时返回 undefined（表单要求在「个人用途」与「班级用途」中必选其一）
 */
export function inferUsageScopeFromRecord(
  record: {
    usageScope?: PrintUsageScope | string | null;
    classIds?: ClassSelectionValue[] | null;
    classId?: number | string | null;
    className?: string | null;
  } | null | undefined,
  classList: ClassOptionLike[] = []
): PrintUsageScope | undefined {
  if (!record) return undefined;
  if (record.usageScope === 'personal' || record.usageScope === 'class') {
    return record.usageScope;
  }
  if ((record.className || '').trim() === PERSONAL_USAGE_LABEL) {
    return 'personal';
  }
  const selectedClasses = parseClassSelectionFromRecord(record, classList);
  if (selectedClasses.length > 0) {
    return 'class';
  }
  return undefined;
}

/**
 * 根据「个人用途 / 班级用途」与多选班级生成后端提交载荷：
 * - 个人用途：classId = 0, className = '个人用途'（不依赖关联班级，且后端不会自动回填教师默认班）
 * - 班级用途：按所选具体班级或全年级生成载荷
 */
export function resolveUsageClassPayload(
  usageScope: PrintUsageScope | string | null | undefined,
  selectedValues: ClassSelectionValue[] | ClassSelectionValue | null | undefined,
  classList: ClassOptionLike[] = [],
  fallbackGrade = ''
): { classId: number | null; className: string; grade: string } {
  if (usageScope === 'personal') {
    return {
      classId: 0,
      className: PERSONAL_USAGE_LABEL,
      grade: fallbackGrade || '',
    };
  }
  return resolveClassPayload(selectedValues, classList, fallbackGrade);
}

/** 文印用途快捷选项对应的系统字典编码与默认兜底项 */
export const PRINT_PURPOSE_DICT_TYPE = 'edu_print_purpose';
export const DEFAULT_PRINT_PURPOSE_OPTIONS = [
  '课件',
  '个辅',
  '试卷',
  '练习作业',
  '教研资料',
  '班级周报',
  '复习提纲',
  '行政通知',
];

/** 文印常用印刷份数对应的系统字典编码与默认兜底项 */
export const PRINT_COUNT_DICT_TYPE = 'edu_print_count_preset';
export interface PrintCountPreset {
  label: string;
  count: number;
}
export const DEFAULT_PRINT_COUNT_PRESETS: PrintCountPreset[] = [
  { label: '备课 2份', count: 2 },
  { label: '单班 45份', count: 45 },
  { label: '两班 90份', count: 90 },
  { label: '年级 160份', count: 160 },
  { label: '大年级 320份', count: 320 },
];

/** 从系统字典数据解析常用印刷份数（过滤非法非正整数，按 dictSort 排序；空时回退默认项） */
export function parsePrintCountPresetsFromDict(
  rows: Array<{ dictLabel?: string; dictValue?: string | number; dictSort?: number; status?: string }> | null | undefined
): PrintCountPreset[] {
  if (!Array.isArray(rows) || rows.length === 0) {
    return DEFAULT_PRINT_COUNT_PRESETS;
  }
  const parsed = [...rows]
    .filter((r) => r && r.status !== '1')
    .sort((a, b) => Number(a.dictSort ?? 0) - Number(b.dictSort ?? 0))
    .map((r) => {
      const count = Number(r.dictValue);
      const label = (r.dictLabel || '').trim() || (Number.isFinite(count) && count > 0 ? `${count}份` : '');
      return { label, count };
    })
    .filter((item) => Number.isFinite(item.count) && item.count > 0 && item.label.length > 0);
  return parsed.length > 0 ? parsed : DEFAULT_PRINT_COUNT_PRESETS;
}

/** 从系统字典数据解析文印用途快捷选项（按 dictSort 排序；空时回退默认项） */
export function parsePrintPurposeOptionsFromDict(
  rows: Array<{ dictLabel?: string; dictValue?: string; dictSort?: number; status?: string }> | null | undefined
): string[] {
  if (!Array.isArray(rows) || rows.length === 0) {
    return DEFAULT_PRINT_PURPOSE_OPTIONS;
  }
  const parsed = [...rows]
    .filter((r) => r && r.status !== '1')
    .sort((a, b) => Number(a.dictSort ?? 0) - Number(b.dictSort ?? 0))
    .map((r) => (r.dictLabel || r.dictValue || '').trim())
    .filter(Boolean);
  return parsed.length > 0 ? Array.from(new Set(parsed)) : DEFAULT_PRINT_PURPOSE_OPTIONS;
}

/**
 * 合并历史记录中的「文印用途」与「补充备注」，自动去重且保留双方有效信息
 */
export function mergePurposeAndRemark(
  purpose?: string | null,
  remark?: string | null
): string {
  const p = (purpose || '').trim();
  const r = (remark || '').trim();
  if (!p) return r;
  if (!r) return p;
  if (p === r || p.includes(r)) return p;
  if (r.includes(p)) return r;
  return `${p}，${r}`;
}

/**
 * 向「用途与备注」文本中切换/追加快捷标签（若已存在则移除，不存在则追加，传 __CLEAR__ 清空）
 */
export function togglePurposeOrRemarkTag(currentText: string | null | undefined, tagText: string): string {
  if (tagText === '__CLEAR__') return '';
  const cleanTag = tagText.trim();
  if (!cleanTag) return (currentText || '').trim();
  const parts = (currentText || '')
    .split(/[，,；;]+/)
    .map((s) => s.trim())
    .filter(Boolean);
  const existsIdx = parts.indexOf(cleanTag);
  if (existsIdx >= 0) {
    parts.splice(existsIdx, 1);
    return parts.join('，');
  }
  return [...parts, cleanTag].join('，');
}

/** 判断附件值是否为已上传的服务器链接或外部 URL（排除微信导出目录本地相对路径如 files/file_...） */
export function isUploadedAttachmentUrl(value: unknown): value is string {
  if (typeof value !== 'string') return false;
  const trimmed = value.trim();
  if (!trimmed) return false;
  return /^https?:\/\//i.test(trimmed) || trimmed.startsWith('/profile/');
}

/** 判断是否为有效的已选申请教师 ID（排除空值及未建档临时占位 ID -999） */
export function hasValidTeacherId(teacherId: unknown): boolean {
  if (teacherId === undefined || teacherId === null || teacherId === '') return false;
  const num = Number(teacherId);
  return Number.isFinite(num) && num > 0;
}

/** 校验申请教师与申请学生是否至少填写了一项（申请学生直接输入姓名，无需建档） */
export function hasValidApplicant(teacherId: unknown, studentName: unknown): boolean {
  if (hasValidTeacherId(teacherId)) return true;
  return typeof studentName === 'string' && studentName.trim().length > 0;
}

/** 格式化文印申请人展示文案（兼容仅教师、仅学生、教师+学生三种情况） */
export function formatApplicantDisplay(
  record?: { teacherName?: string | null; studentName?: string | null } | null
): string {
  const teacher = (record?.teacherName || '').trim();
  const student = (record?.studentName || '').trim();
  if (teacher && student) return `${teacher} / 学生：${student}`;
  if (teacher) return teacher;
  if (student) return `学生：${student}`;
  return '-';
}

/** 格式化模板与预览额外用纸只读展示文案 */
export function formatExtraPaperLabel(
  record?: { templatePaperCount?: number | null; previewPaperCount?: number | null } | null,
  isNewRecord = false
): string {
  if (!isNewRecord && isLegacyExtraPaperRecord(record)) {
    return '旧规则，未计入';
  }
  const t = isNewRecord ? DEFAULT_TEMPLATE_PAPER_COUNT : Number(record?.templatePaperCount ?? DEFAULT_TEMPLATE_PAPER_COUNT);
  const p = isNewRecord ? DEFAULT_PREVIEW_PAPER_COUNT : Number(record?.previewPaperCount ?? DEFAULT_PREVIEW_PAPER_COUNT);
  return `模板 ${t} 张 + 预览 ${p} 张`;
}
