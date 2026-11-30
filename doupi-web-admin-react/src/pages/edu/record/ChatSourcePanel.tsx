import { memo, useEffect, useMemo, useRef } from 'react';
import { Button, Tooltip } from 'antd';
import type { PrefillResult, PrintCandidate } from './chatPrefill';
import { dayKey, messagesForDay } from './chatPrefill';

function ChatSourcePanel({
  result,
  task,
  onOpenFile,
}: {
  result: PrefillResult;
  task: PrintCandidate;
  onOpenFile?: () => void;
}) {
  const panel = useRef<HTMLElement>(null);
  const day = dayKey(task.timeSnippet);
  const messages = useMemo(
    () => messagesForDay(result.messages || [], task),
    [result.messages, task.sourceConversationId, day]
  );
  const related = new Set(task.sourceMessageIds || []);

  const locate = () => {
    const container = panel.current;
    const first = container?.querySelector<HTMLElement>('[data-current-message="true"]');
    if (container && first) {
      container.scrollTo({
        top: container.scrollTop + first.getBoundingClientRect().top - container.getBoundingClientRect().top - 75,
        behavior: 'smooth',
      });
    }
  };

  useEffect(() => {
    locate();
  }, [task.taskId]);

  const headerTitle = `${task.sourceConversationName ? `${task.sourceConversationName} · ` : ''}${
    day ? `${day} · 当天全部聊天` : '日期暂未确定 · 本次聊天原文'
  }`;

  return (
    <aside
      ref={panel}
      style={{
        width: 390,
        flexShrink: 0,
        height: '100%',
        maxHeight: '100%',
        overflowY: 'auto',
        padding: '8px 10px',
        background: '#fafafa',
        border: '1px solid #eee',
        borderRadius: 8,
        boxSizing: 'border-box',
      }}
    >
      <div
        style={{
          position: 'sticky',
          top: -8,
          background: '#fafafa',
          padding: '6px 0',
          zIndex: 1,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 6,
          borderBottom: '1px solid #f0f0f0',
          marginBottom: 6,
        }}
      >
        <Tooltip title={headerTitle} placement="topLeft">
          <strong
            style={{
              fontSize: 12,
              whiteSpace: 'nowrap',
              overflow: 'hidden',
              textOverflow: 'ellipsis',
              minWidth: 0,
              flex: 1,
            }}
          >
            {headerTitle}
          </strong>
        </Tooltip>
        <Button
          size="small"
          disabled={!messages.some((m) => related.has(m.id))}
          onClick={locate}
          style={{ flexShrink: 0, fontSize: 11 }}
        >
          定位当前记录
        </Button>
      </div>
      {messages.map((m) => (
        <div
          key={m.id}
          data-current-message={related.has(m.id)}
          style={{
            whiteSpace: 'pre-wrap',
            overflowWrap: 'anywhere',
            padding: '7px 9px',
            marginTop: 6,
            borderRadius: 6,
            fontSize: 12,
            background: related.has(m.id) ? '#e6f4ff' : 'white',
            border: related.has(m.id) ? '2px solid #1677ff' : '1px solid #eee',
          }}
        >
          <div style={{ fontSize: 11, color: '#666' }}>
            {m.sender} {m.time}
          </div>
          <div>{m.text}</div>
          {related.has(m.id) && m.text.includes('[文件]') && onOpenFile && (
            <Button size="small" type="link" style={{ padding: 0, marginTop: 2, fontSize: 12 }} onClick={onOpenFile}>
              📄 快速打开原稿附件
            </Button>
          )}
        </div>
      ))}
      {!messages.length && (
        <pre style={{ whiteSpace: 'pre-wrap', fontSize: 12 }}>
          {day ? '本次导入中没有该日期的聊天原文。' : result.rawText || '本次仅取得附件，没有聊天原文。'}
        </pre>
      )}
    </aside>
  );
}

export default memo(ChatSourcePanel);
