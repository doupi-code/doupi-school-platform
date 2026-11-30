import { useEffect, useState } from 'react';
import { Button, Pagination, Space, Tag, Tooltip } from 'antd';
import type { PrintCandidate } from './chatPrefill';
import { derivePrintFields } from './printRules';

export default function ChatCandidateList({
  tasks,
  selected,
  onSelect,
  onToggleSkip,
  onReprint,
  disabled = false,
  compact = false,
  selectedFields,
}: {
  tasks: PrintCandidate[];
  selected: number;
  onSelect: (index: number) => void;
  onToggleSkip?: (index: number) => void;
  onReprint?: (index: number) => void;
  disabled?: boolean;
  compact?: boolean;
  selectedFields?: Partial<PrintCandidate>;
}) {
  const pageSize = compact ? 4 : 50;
  const [page, setPage] = useState(Math.floor(selected / pageSize) + 1);
  useEffect(() => setPage(Math.floor(selected / pageSize) + 1), [selected, pageSize]);
  const currentPage = Math.max(1, Math.min(page, Math.ceil(tasks.length / pageSize)));
  const start = (currentPage - 1) * pageSize;
  return (
    <div style={{ flexShrink: 0 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: compact ? 3 : 8 }}>
        {compact && (
          <span style={{ fontSize: 11, color: '#595959', fontWeight: 600 }}>
            待登记记录（共 {tasks.length} 条，当前第 {selected + 1} 条）：
          </span>
        )}
        {tasks.length > pageSize && (
          <Pagination
            size="small"
            simple
            current={currentPage}
            pageSize={pageSize}
            total={tasks.length}
            showSizeChanger={false}
            onChange={setPage}
            style={{ margin: 0, lineHeight: '18px', marginLeft: 'auto' }}
          />
        )}
      </div>
      <div
        style={{
          maxHeight: compact ? 54 : 260,
          overflowY: compact ? 'hidden' : 'auto',
          overflowX: compact ? 'hidden' : undefined,
          display: compact ? 'grid' : 'grid',
          gridTemplateColumns: compact ? 'repeat(4, minmax(0, 1fr))' : undefined,
          gap: 6,
          marginBottom: compact ? 6 : 12,
        }}
      >
        {tasks.slice(start, start + pageSize).map((originalTask, offset) => {
          const i = start + offset;
          const task = i === selected && selectedFields ? { ...originalTask, ...selectedFields } : originalTask;
          const fields = derivePrintFields(task);
          const isLocked = Boolean(disabled || task.alreadyRegistered || task.skipped);
          const contactLabel = task.sourceConversationName || task.sender;
          const filteredReasons = (task.reviewReasons || []).filter(
            (reason) =>
              !(reason === '单双面未知' && fields.printSide) &&
              !(reason === '页数未知' && fields.pageCount) &&
              !/^纸张.*未知$/.test(reason)
          );
          const fullHeaderTitle = `#${i + 1} ${task.printName || '材料名称待填写'}${contactLabel ? ` · ${contactLabel}` : ''} · ${task.timeSnippet || '时间未知'}`;
          const reasonsText = filteredReasons.join('；');

          const attachmentTag = task.attachment ? (
            <Tag color="blue" style={{ margin: 0, padding: '0 4px', fontSize: 10, lineHeight: '16px' }}>已有附件</Tag>
          ) : ['ready', 'matched'].includes(task.attachmentStatus || '') && task.attachmentRelativePath ? (
            <Tag color="cyan" style={{ margin: 0, padding: '0 4px', fontSize: 10, lineHeight: '16px' }}>已关联附件</Tag>
          ) : task.attachmentStatus === 'failed' ? (
            <Tag color="error" style={{ margin: 0, padding: '0 4px', fontSize: 10, lineHeight: '16px' }}>上传失败</Tag>
          ) : task.attachmentStatus === 'missing' && (task.exportMediaError || task.sourceConversationId) ? (
            <Tag color="warning" style={{ margin: 0, padding: '0 4px', fontSize: 10, lineHeight: '16px' }}>附件缺失</Tag>
          ) : (
            <Tag style={{ margin: 0, padding: '0 4px', fontSize: 10, lineHeight: '16px' }}>未取附件</Tag>
          );

          return (
            <div
              key={task.taskId || i}
              style={{
                textAlign: 'left',
                padding: compact ? '3px 7px' : 8,
                overflow: compact ? 'hidden' : undefined,
                border: `1px solid ${i === selected ? '#1677ff' : '#ddd'}`,
                borderRadius: 6,
                background: task.skipped ? '#f5f5f5' : i === selected ? '#e6f4ff' : 'white',
                opacity: task.skipped ? 0.65 : 1,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 4 }}>
                <div
                  role="button"
                  tabIndex={isLocked ? -1 : 0}
                  aria-disabled={isLocked}
                  onClick={() => {
                    if (!isLocked) onSelect(i);
                  }}
                  style={{
                    flex: 1,
                    minWidth: 0,
                    cursor: isLocked ? 'default' : 'pointer',
                  }}
                >
                  <Tooltip title={fullHeaderTitle} placement="topLeft">
                    <div style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis', lineHeight: '18px' }}>
                      <strong style={{ fontSize: compact ? 11.5 : 13 }}>
                        #{i + 1} {task.printName || '材料名称待填写'}
                      </strong>{' '}
                      {contactLabel && <Tag style={{ margin: '0 2px', padding: '0 3px', fontSize: 10, lineHeight: '15px' }}>{contactLabel}</Tag>}
                      <span style={{ fontSize: 10.5, color: '#666' }}>{task.timeSnippet || '时间未知'}</span>
                    </div>
                  </Tooltip>
                  <div
                    style={{
                      marginTop: 2,
                      display: 'flex',
                      alignItems: 'center',
                      gap: 4,
                      flexWrap: compact ? 'nowrap' : 'wrap',
                      overflow: compact ? 'hidden' : undefined,
                    }}
                  >
                    <Tag style={{ margin: 0, padding: '0 4px', fontSize: 10, lineHeight: '16px', flexShrink: 0 }}>
                      {task.printCount == null ? '份数未知' : `${task.printCount}份`}
                    </Tag>
                    <span style={{ flexShrink: 0 }}>{attachmentTag}</span>
                    {task.skipped && <Tag color="default" style={{ margin: 0, fontSize: 10, lineHeight: '16px', flexShrink: 0 }}>已跳过</Tag>}
                    {task.alreadyRegistered && (
                      <Tag color="green" style={{ margin: 0, fontSize: 10, lineHeight: '16px', flexShrink: 0 }}>
                        {task.existingPrintId ? `已登记 #${task.existingPrintId}` : '本次已保存'}
                      </Tag>
                    )}
                    {!task.alreadyRegistered && task.reprintConfirmed && task.existingPrintId && (
                      <Tag color="geekblue" style={{ margin: 0, fontSize: 10, lineHeight: '16px', flexShrink: 0 }}>重印 #{task.existingPrintId}</Tag>
                    )}
                    {!task.alreadyRegistered && !task.reprintConfirmed && task.existingPrintId && (
                      <Tag color="orange" style={{ margin: 0, fontSize: 10, lineHeight: '16px', flexShrink: 0 }}>疑似已登记 #{task.existingPrintId}</Tag>
                    )}
                    {reasonsText ? (
                      <Tooltip title={reasonsText} placement="topLeft">
                        <span
                          style={{
                            color: '#ad6800',
                            fontSize: 10.5,
                            whiteSpace: 'nowrap',
                            overflow: 'hidden',
                            textOverflow: 'ellipsis',
                            minWidth: 0,
                          }}
                        >
                          {reasonsText}
                        </span>
                      </Tooltip>
                    ) : null}
                  </div>
                </div>
                <Space size={2} style={{ flexShrink: 0 }}>
                  {task.alreadyRegistered && task.existingPrintId && onReprint && (
                    <Button size="small" type="link" style={{ padding: 0, fontSize: 11, height: 18 }} disabled={disabled} onClick={() => onReprint(i)}>
                      重印
                    </Button>
                  )}
                  {!task.alreadyRegistered && onToggleSkip && (
                    <Button size="small" type="link" style={{ padding: 0, fontSize: 11, height: 18 }} disabled={disabled} onClick={() => onToggleSkip(i)}>
                      {task.skipped ? '恢复登记' : '跳过'}
                    </Button>
                  )}
                </Space>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
