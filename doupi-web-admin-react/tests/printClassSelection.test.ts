import test from 'node:test';
import assert from 'node:assert/strict';
import {
  ALL_GRADE_CLASS_LABEL,
  ALL_GRADE_CLASS_VALUE,
  normalizeClassSelection,
  parseClassSelectionFromRecord,
  resolveClassPayload,
} from '../src/pages/edu/record/printRules.ts';

const CLASS_LIST = [
  { classId: 101, className: '高三(1)班', grade: '复读部' },
  { classId: 102, className: '高三(2)班', grade: '复读部' },
  { classId: 103, className: '高三(3)班', grade: '复读部' },
];

test('normalizeClassSelection keeps 全年级 mutually exclusive with specific classes', () => {
  // 原本选了两个班，再勾选全年级 → 只保留全年级
  assert.deepEqual(
    normalizeClassSelection([101, 102, ALL_GRADE_CLASS_VALUE], [101, 102]),
    [ALL_GRADE_CLASS_VALUE]
  );
  // 原本是全年级，再勾选具体班级 → 自动移除全年级
  assert.deepEqual(
    normalizeClassSelection([ALL_GRADE_CLASS_VALUE, 101], [ALL_GRADE_CLASS_VALUE]),
    [101]
  );
  // 正常多选多个具体班级
  assert.deepEqual(normalizeClassSelection([101, 102, 103], [101, 102]), [101, 102, 103]);
});

test('resolveClassPayload formats single class, multiple classes, and 全年级 properly', () => {
  assert.deepEqual(resolveClassPayload([101], CLASS_LIST, ''), {
    classId: 101,
    className: '高三(1)班',
    grade: '复读部',
  });
  assert.deepEqual(resolveClassPayload([101, 103], CLASS_LIST, ''), {
    classId: 0,
    className: '高三(1)班、高三(3)班',
    grade: '复读部',
  });
  assert.deepEqual(resolveClassPayload([ALL_GRADE_CLASS_VALUE], CLASS_LIST, '复读部'), {
    classId: 0,
    className: ALL_GRADE_CLASS_LABEL,
    grade: '复读部',
  });
});

test('parseClassSelectionFromRecord restores legacy single class, multi-class, and 全年级', () => {
  assert.deepEqual(
    parseClassSelectionFromRecord({ classId: 102, className: '高三(2)班' }, CLASS_LIST),
    [102]
  );
  assert.deepEqual(
    parseClassSelectionFromRecord({ classId: 0, className: '高三(1)班、高三(3)班' }, CLASS_LIST),
    [101, 103]
  );
  assert.deepEqual(
    parseClassSelectionFromRecord({ classId: 0, className: '全年级' }, CLASS_LIST),
    [ALL_GRADE_CLASS_VALUE]
  );
  assert.deepEqual(
    parseClassSelectionFromRecord({ classIds: [101, 102] }, CLASS_LIST),
    [101, 102]
  );
});
