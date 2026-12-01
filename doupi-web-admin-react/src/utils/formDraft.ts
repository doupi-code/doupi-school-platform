/**
 * 表单暂存缓存管理工具
 * 支持以页面 Key 与记录 ID 为维度的本地暂存持久化、列表枚举与一键清理
 */
export interface DraftData<T = any> {
  formValues: T;
  extraData?: any;
  recordLabel?: string;
  savedAt: number;
  timeText: string;
}

export interface DraftListItem<T = any> {
  key: string;
  pageKey: string;
  recordId: string;
  isCreate: boolean;
  recordLabel?: string;
  draft: DraftData<T>;
}

const DRAFT_PREFIX = 'DP_FORM_DRAFT_';
export const DRAFT_CHANGE_EVENT = 'dp:form-draft-changed';

const formatDateTime = (date: Date): string => {
  const pad = (n: number) => (n < 10 ? `0${n}` : `${n}`);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
};

const emitDraftChanged = (pageKey: string): void => {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(DRAFT_CHANGE_EVENT, { detail: { pageKey } }));
  }
};

export const FormDraftUtil = {
  /**
   * 生成缓存键
   */
  getKey: (pageKey: string, recordId?: string | number | null): string => {
    return `${DRAFT_PREFIX}${pageKey}_${recordId !== null && recordId !== undefined && recordId !== '' ? recordId : 'create'}`;
  },

  /**
   * 获取指定记录的本地暂存
   */
  getDraft: <T = any>(pageKey: string, recordId?: string | number | null): DraftData<T> | null => {
    try {
      const key = FormDraftUtil.getKey(pageKey, recordId);
      const raw = localStorage.getItem(key);
      if (!raw) return null;
      return JSON.parse(raw) as DraftData<T>;
    } catch (e) {
      console.warn('[FormDraft] 获取暂存异常:', e);
      return null;
    }
  },

  /**
   * 保存本地暂存（返回写入后的暂存对象，避免调用方立即再次读取并反序列化 localStorage）
   */
  saveDraft: <T = any>(
    pageKey: string,
    recordId: string | number | null | undefined,
    formValues: T,
    extraData?: any,
    recordLabel?: string
  ): DraftData<T> | null => {
    try {
      const key = FormDraftUtil.getKey(pageKey, recordId);
      const now = new Date();
      const draft: DraftData<T> = {
        formValues,
        extraData,
        recordLabel: recordLabel?.trim() || undefined,
        savedAt: now.getTime(),
        timeText: formatDateTime(now),
      };
      localStorage.setItem(key, JSON.stringify(draft));
      emitDraftChanged(pageKey);
      return draft;
    } catch (e) {
      console.warn('[FormDraft] 保存暂存失败:', e);
      return null;
    }
  },

  /**
   * 清除指定记录的本地暂存
   */
  clearDraft: (pageKey: string, recordId?: string | number | null): void => {
    try {
      const key = FormDraftUtil.getKey(pageKey, recordId);
      localStorage.removeItem(key);
      emitDraftChanged(pageKey);
    } catch (e) {
      console.warn('[FormDraft] 清除暂存失败:', e);
    }
  },

  /**
   * 列出某个页面的全部本地暂存（按最近保存时间倒序）
   */
  listDrafts: <T = any>(pageKey: string): DraftListItem<T>[] => {
    try {
      const prefix = `${DRAFT_PREFIX}${pageKey}_`;
      const items: DraftListItem<T>[] = [];
      for (let i = 0; i < localStorage.length; i += 1) {
        const key = localStorage.key(i);
        if (!key || !key.startsWith(prefix)) continue;
        const raw = localStorage.getItem(key);
        if (!raw) continue;
        try {
          const draft = JSON.parse(raw) as DraftData<T>;
          const recordId = key.slice(prefix.length);
          items.push({
            key,
            pageKey,
            recordId,
            isCreate: recordId === 'create',
            recordLabel: draft.recordLabel,
            draft,
          });
        } catch {
          // 忽略损坏的单条本地缓存
        }
      }
      return items.sort((a, b) => (b.draft?.savedAt || 0) - (a.draft?.savedAt || 0));
    } catch (e) {
      console.warn('[FormDraft] 列出暂存失败:', e);
      return [];
    }
  },

  /**
   * 清除某个页面的全部本地暂存
   */
  clearPageDrafts: (pageKey: string): void => {
    try {
      const prefix = `${DRAFT_PREFIX}${pageKey}_`;
      const keysToRemove: string[] = [];
      for (let i = 0; i < localStorage.length; i += 1) {
        const key = localStorage.key(i);
        if (key && key.startsWith(prefix)) {
          keysToRemove.push(key);
        }
      }
      keysToRemove.forEach((key) => localStorage.removeItem(key));
      emitDraftChanged(pageKey);
    } catch (e) {
      console.warn('[FormDraft] 清空页面暂存失败:', e);
    }
  },
};
