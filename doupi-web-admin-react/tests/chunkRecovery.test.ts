import test from 'node:test';
import assert from 'node:assert/strict';
import { isChunkLoadError, tryRecoverChunkError } from '../src/utils/chunkRecovery.ts';

test('isChunkLoadError identifies dynamic import and Vite preload failures accurately', () => {
  assert.equal(
    isChunkLoadError(new TypeError('Failed to fetch dynamically imported module: https://doupi.cloud/admin/assets/record-jb7VyEYj.js')),
    true
  );
  assert.equal(isChunkLoadError(new Error('Importing a module script failed.')), true);
  assert.equal(isChunkLoadError(new Error('Unable to preload CSS for /admin/assets/index.css')), true);
  assert.equal(isChunkLoadError(new Error('Normal business error')), false);
  assert.equal(isChunkLoadError(null), false);
});

test('tryRecoverChunkError reloads once and enforces cooldown to prevent infinite reload loops', () => {
  const store = new Map<string, string>();
  const storage = {
    getItem: (k: string) => store.get(k) ?? null,
    setItem: (k: string, v: string) => {
      store.set(k, v);
    },
  };
  let reloads = 0;
  const err = new TypeError('Failed to fetch dynamically imported module: https://doupi.cloud/admin/assets/record-abc.js');

  assert.equal(tryRecoverChunkError(err, { now: 1000, storage, reload: () => { reloads += 1; } }), true);
  assert.equal(reloads, 1);

  // 15秒冷却期内不再重复刷新
  assert.equal(tryRecoverChunkError(err, { now: 5000, storage, reload: () => { reloads += 1; } }), false);
  assert.equal(reloads, 1);

  // 超过冷却期后允许再次恢复
  assert.equal(tryRecoverChunkError(err, { now: 20000, storage, reload: () => { reloads += 1; } }), true);
  assert.equal(reloads, 2);

  // 非分块错误不触发自动刷新
  assert.equal(tryRecoverChunkError(new Error('Other'), { now: 50000, storage, reload: () => { reloads += 1; } }), false);
  assert.equal(reloads, 2);
});
