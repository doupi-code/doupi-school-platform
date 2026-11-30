import test from 'node:test';
import assert from 'node:assert/strict';
import { FormDraftUtil } from '../src/utils/formDraft.ts';

function createMemoryStorage() {
  const store = new Map<string, string>();
  return {
    get length() {
      return store.size;
    },
    key(index: number) {
      return Array.from(store.keys())[index] ?? null;
    },
    getItem(key: string) {
      return store.has(key) ? store.get(key)! : null;
    },
    setItem(key: string, value: string) {
      store.set(key, String(value));
    },
    removeItem(key: string) {
      store.delete(key);
    },
    clear() {
      store.clear();
    },
  };
}

test('FormDraftUtil saves, lists, isolates, and clears page drafts with labels', () => {
  const storage = createMemoryStorage();
  (globalThis as any).localStorage = storage;

  FormDraftUtil.saveDraft('edu_class', 'create', { grade: '高三' }, undefined, '高三(9)班');
  FormDraftUtil.saveDraft('edu_class', 12, { className: '高三(2)班' }, undefined, '高三(2)班');
  FormDraftUtil.saveDraft('stock_goods', 'create', { goodsName: 'A4复印纸' }, undefined, 'A4复印纸');

  const classDrafts = FormDraftUtil.listDrafts('edu_class');
  assert.equal(classDrafts.length, 2);
  assert.deepEqual(
    new Set(classDrafts.map((item) => item.recordId)),
    new Set(['create', '12'])
  );
  assert.equal(
    classDrafts.find((item) => item.recordId === '12')?.recordLabel,
    '高三(2)班'
  );

  // 清除单条不影响同页另一条与其他页面
  FormDraftUtil.clearDraft('edu_class', 'create');
  assert.equal(FormDraftUtil.getDraft('edu_class', 'create'), null);
  assert.equal(FormDraftUtil.listDrafts('edu_class').length, 1);
  assert.equal(FormDraftUtil.listDrafts('stock_goods').length, 1);

  // 清空整页仅清除目标页面
  FormDraftUtil.clearPageDrafts('edu_class');
  assert.equal(FormDraftUtil.listDrafts('edu_class').length, 0);
  assert.equal(FormDraftUtil.listDrafts('stock_goods').length, 1);
});

test('FormDraftUtil.listDrafts ignores corrupted JSON entries safely', () => {
  const storage = createMemoryStorage();
  (globalThis as any).localStorage = storage;

  storage.setItem('DP_FORM_DRAFT_edu_class_bad', '{not-valid-json');
  FormDraftUtil.saveDraft('edu_class', 'create', { grade: '高二' });

  const drafts = FormDraftUtil.listDrafts('edu_class');
  assert.equal(drafts.length, 1);
  assert.equal(drafts[0].isCreate, true);
});
