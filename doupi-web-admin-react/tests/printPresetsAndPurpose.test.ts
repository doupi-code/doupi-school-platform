import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_PRINT_COUNT_PRESETS,
  DEFAULT_PRINT_PURPOSE_OPTIONS,
  mergePurposeAndRemark,
  parsePrintCountPresetsFromDict,
  parsePrintPurposeOptionsFromDict,
  togglePurposeOrRemarkTag,
} from '../src/pages/edu/record/printRules.ts';

test('parsePrintPurposeOptionsFromDict sorts, deduplicates, filters disabled, and falls back to defaults', () => {
  assert.deepEqual(parsePrintPurposeOptionsFromDict([]), DEFAULT_PRINT_PURPOSE_OPTIONS);
  assert.deepEqual(parsePrintPurposeOptionsFromDict(null), DEFAULT_PRINT_PURPOSE_OPTIONS);

  const parsed = parsePrintPurposeOptionsFromDict([
    { dictLabel: '个辅', dictValue: '个辅', dictSort: 20, status: '0' },
    { dictLabel: '课件', dictValue: '课件', dictSort: 10, status: '0' },
    { dictLabel: '停用项', dictValue: '停用项', dictSort: 5, status: '1' },
    { dictLabel: '课件', dictValue: '课件', dictSort: 30, status: '0' },
    { dictLabel: '', dictValue: '教研资料', dictSort: 40, status: '0' },
  ]);
  assert.deepEqual(parsed, ['课件', '个辅', '教研资料']);
});

test('parsePrintCountPresetsFromDict parses numeric counts, sorts, ignores invalid/disabled, and falls back to defaults', () => {
  assert.deepEqual(parsePrintCountPresetsFromDict([]), DEFAULT_PRINT_COUNT_PRESETS);
  assert.deepEqual(parsePrintCountPresetsFromDict(undefined), DEFAULT_PRINT_COUNT_PRESETS);

  const parsed = parsePrintCountPresetsFromDict([
    { dictLabel: '全年级 360份', dictValue: '360', dictSort: 30, status: '0' },
    { dictLabel: '备课 2份', dictValue: '2', dictSort: 10, status: '0' },
    { dictLabel: '停用 50份', dictValue: '50', dictSort: 15, status: '1' },
    { dictLabel: '非法值', dictValue: 'abc', dictSort: 18, status: '0' },
    { dictLabel: '零份', dictValue: '0', dictSort: 19, status: '0' },
    { dictLabel: '', dictValue: 45, dictSort: 20, status: '0' },
  ]);
  assert.deepEqual(parsed, [
    { label: '备课 2份', count: 2 },
    { label: '45份', count: 45 },
    { label: '全年级 360份', count: 360 },
  ]);
});

test('mergePurposeAndRemark merges legacy purpose and remark cleanly without duplication', () => {
  assert.equal(mergePurposeAndRemark('', ''), '');
  assert.equal(mergePurposeAndRemark('课件', ''), '课件');
  assert.equal(mergePurposeAndRemark('', '左上角钉'), '左上角钉');
  assert.equal(mergePurposeAndRemark('课件', '课件'), '课件');
  assert.equal(mergePurposeAndRemark('课件，左上角钉', '左上角钉'), '课件，左上角钉');
  assert.equal(mergePurposeAndRemark('课件', '课件，骑马钉'), '课件，骑马钉');
  assert.equal(mergePurposeAndRemark('个辅', '左上角钉'), '个辅，左上角钉');
});

test('togglePurposeOrRemarkTag appends, toggles off existing tags, and clears', () => {
  assert.equal(togglePurposeOrRemarkTag('', '课件'), '课件');
  assert.equal(togglePurposeOrRemarkTag('课件', '左上角钉'), '课件，左上角钉');
  assert.equal(togglePurposeOrRemarkTag('课件，左上角钉', '课件'), '左上角钉');
  assert.equal(togglePurposeOrRemarkTag('课件，左上角钉', '__CLEAR__'), '');
});
