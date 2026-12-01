import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  hasValidTeacherId,
  hasValidApplicant,
  formatApplicantDisplay,
} from '../src/pages/edu/record/printRules.ts';

test('hasValidTeacherId rejects empty values, zero, negative numbers, and -999 placeholder', () => {
  assert.equal(hasValidTeacherId(undefined), false);
  assert.equal(hasValidTeacherId(null), false);
  assert.equal(hasValidTeacherId(''), false);
  assert.equal(hasValidTeacherId(0), false);
  assert.equal(hasValidTeacherId(-999), false);
  assert.equal(hasValidTeacherId('-999'), false);
  assert.equal(hasValidTeacherId(5), true);
  assert.equal(hasValidTeacherId('12'), true);
});

test('hasValidApplicant requires at least one of teacherId or non-blank studentName', () => {
  assert.equal(hasValidApplicant(undefined, ''), false);
  assert.equal(hasValidApplicant(null, '   '), false);
  assert.equal(hasValidApplicant(-999, ''), false);
  assert.equal(hasValidApplicant(5, ''), true);
  assert.equal(hasValidApplicant(undefined, '王小明'), true);
  assert.equal(hasValidApplicant(null, ' 李华 '), true);
  assert.equal(hasValidApplicant(5, '王小明'), true);
});

test('formatApplicantDisplay formats teacher-only, student-only, both, and empty records', () => {
  assert.equal(formatApplicantDisplay({ teacherName: '张老师', studentName: '' }), '张老师');
  assert.equal(formatApplicantDisplay({ teacherName: '', studentName: '王小明' }), '学生：王小明');
  assert.equal(formatApplicantDisplay({ teacherName: '张老师', studentName: '王小明' }), '张老师 / 学生：王小明');
  assert.equal(formatApplicantDisplay({ teacherName: '', studentName: '   ' }), '-');
  assert.equal(formatApplicantDisplay(null), '-');
});
