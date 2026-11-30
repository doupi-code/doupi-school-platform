const CHUNK_RELOAD_STORAGE_KEY = '__doupi_chunk_reload_at__';
const CHUNK_RELOAD_COOLDOWN_MS = 15_000;

const CHUNK_ERROR_PATTERNS = [
  /Failed to fetch dynamically imported module/i,
  /Importing a module script failed/i,
  /error loading dynamically imported module/i,
  /Loading chunk [\w-]+ failed/i,
  /Unable to preload CSS/i,
];

/**
 * 判断异常是否属于前端发版后旧页面请求已失效 JS/CSS 分块导致的动态加载失败
 */
export function isChunkLoadError(error: unknown): boolean {
  if (!error) return false;
  const message =
    typeof error === 'string'
      ? error
      : error instanceof Error
        ? `${error.name}: ${error.message}`
        : typeof (error as { message?: unknown }).message === 'string'
          ? String((error as { message?: unknown }).message)
          : '';
  if (!message) return false;
  return CHUNK_ERROR_PATTERNS.some((pattern) => pattern.test(message));
}

export interface ChunkReloadStorage {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

/**
 * 在冷却窗口外允许自动刷新一次以拉取最新 index.html 与分块清单，
 * 防止断网或服务端真故障时陷入无限刷新循环。
 */
export function tryRecoverChunkError(
  error: unknown,
  options?: {
    now?: number;
    storage?: ChunkReloadStorage | null;
    reload?: () => void;
    force?: boolean;
  }
): boolean {
  if (!options?.force && !isChunkLoadError(error)) {
    return false;
  }

  const now = options?.now ?? Date.now();
  const storage =
    options?.storage !== undefined
      ? options.storage
      : typeof window !== 'undefined'
        ? window.sessionStorage
        : null;

  try {
    const lastRaw = storage?.getItem(CHUNK_RELOAD_STORAGE_KEY);
    const lastTs = lastRaw ? Number(lastRaw) : 0;
    if (Number.isFinite(lastTs) && lastTs > 0 && now - lastTs < CHUNK_RELOAD_COOLDOWN_MS) {
      return false;
    }
    storage?.setItem(CHUNK_RELOAD_STORAGE_KEY, String(now));
  } catch {
    // 隐私模式或存储受限时直接放行一次刷新
  }

  if (options?.reload) {
    options.reload();
  } else if (typeof window !== 'undefined') {
    window.location.reload();
  }
  return true;
}
