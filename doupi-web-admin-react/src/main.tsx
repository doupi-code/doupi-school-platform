import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { ConfigProvider } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import 'dayjs/locale/zh-cn';
import App from './App.tsx';
import { doupiTheme } from './styles/theme';
import './styles/global.css';
import { tryRecoverChunkError } from './utils/chunkRecovery';

// Vite 预加载分块失败（常见于刚发布新版本时旧标签页切换菜单）：自动静默刷新一次获取最新资源
window.addEventListener('vite:preloadError', (event) => {
  event.preventDefault();
  tryRecoverChunkError(event.payload, { force: true });
});

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ConfigProvider locale={zhCN} theme={doupiTheme}>
      <App />
    </ConfigProvider>
  </StrictMode>
);
