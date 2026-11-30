import React, { type ComponentType } from 'react';
import { tryRecoverChunkError } from './chunkRecovery';

/**
 * 带发版分块失效自动刷新恢复的 React.lazy 包装：
 * 当新版本刚部署导致旧标签页动态加载旧哈希 JS 失败时，自动静默刷新一次拉取最新资源。
 */
export function lazyWithRetry<T extends ComponentType<any>>(
  importer: () => Promise<{ default: T }>
): React.LazyExoticComponent<T> {
  return React.lazy(() =>
    importer().catch((error) => {
      if (tryRecoverChunkError(error)) {
        // 页面即将刷新，挂起 Promise 避免在跳转瞬间闪出红叉错误页
        return new Promise<{ default: T }>(() => {});
      }
      throw error;
    })
  );
}
