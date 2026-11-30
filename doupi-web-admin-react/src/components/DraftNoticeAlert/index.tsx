import React from 'react';
import { Alert, Button, Popconfirm } from 'antd';
import {
  ClearOutlined,
  HistoryOutlined,
  ReloadOutlined,
  SaveOutlined,
} from '@ant-design/icons';
import type { DraftNoticeMode } from './confirmClose';

export type { DraftNoticeMode, DraftNoticeState } from './confirmClose';

export interface DraftNoticeAlertProps {
  visible: boolean;
  timeText?: string;
  mode?: DraftNoticeMode;
  onDiscard: () => void;
  loading?: boolean;
  style?: React.CSSProperties;
  isEdit?: boolean;
  discardText?: string;
}

export const DraftNoticeAlert: React.FC<DraftNoticeAlertProps> = ({
  visible,
  timeText,
  mode = 'restored',
  onDiscard,
  loading = false,
  style,
  isEdit = false,
  discardText,
}) => {
  if (!visible) return null;

  const isAutosaved = mode === 'autosaved';

  const titleText = isAutosaved
    ? isEdit
      ? '已自动暂存当前修改'
      : '已自动暂存当前填写内容'
    : isEdit
      ? '已恢复上次未保存的修改'
      : '已恢复上次未提交的填写内容';

  const helperText = isAutosaved
    ? '关闭页面不会丢失'
    : isEdit
      ? '可继续编辑，或丢弃并恢复原内容'
      : '可继续填写，或丢弃并清空重填';

  const buttonText =
    discardText ||
    (isAutosaved
      ? isEdit
        ? '放弃修改，恢复原内容'
        : '丢弃并清空'
      : isEdit
        ? '丢弃暂存，恢复原内容'
        : '丢弃暂存，清空重填');

  const confirmTitle = isAutosaved
    ? isEdit
      ? '确认放弃本次修改？'
      : '确认清空当前填写内容？'
    : isEdit
      ? '确认丢弃上次未保存的修改？'
      : '确认丢弃上次填写的内容？';

  const confirmDesc = isEdit
    ? '丢弃后将清除暂存内容，并恢复为修改前的原始信息。'
    : '丢弃后将清除暂存内容，表单恢复为空白状态。';

  return (
    <Alert
      type={isAutosaved ? 'info' : 'warning'}
      showIcon
      icon={
        isAutosaved ? (
          <SaveOutlined style={{ color: '#1677ff', fontSize: 15 }} />
        ) : (
          <HistoryOutlined style={{ color: '#fa8c16', fontSize: 15 }} />
        )
      }
      style={{
        marginBottom: 16,
        borderRadius: 6,
        border: isAutosaved ? '1px solid #bae0ff' : '1px solid #ffe58f',
        backgroundColor: isAutosaved ? '#f0f7ff' : '#fffbe6',
        ...style,
      }}
      title={
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            flexWrap: 'wrap',
            gap: 8,
          }}
        >
          <div style={{ fontSize: 13, color: '#595959' }}>
            <span
              style={{
                fontWeight: 600,
                color: isAutosaved ? '#0958d9' : '#d46b08',
              }}
            >
              {titleText}
            </span>
            {timeText && (
              <span style={{ marginLeft: 6, color: '#8c8c8c' }}>
                （{isAutosaved ? timeText : `暂存于 ${timeText}`}）
              </span>
            )}
            <span style={{ marginLeft: 8, color: '#595959' }}>
              {helperText}
            </span>
          </div>
          <Popconfirm
            title={confirmTitle}
            description={confirmDesc}
            okText="确认丢弃"
            cancelText={isAutosaved ? '继续编辑' : '先保留'}
            okButtonProps={{ danger: true }}
            onConfirm={onDiscard}
          >
            <Button
              size="small"
              danger
              icon={isEdit ? <ReloadOutlined /> : <ClearOutlined />}
              loading={loading}
              style={{ fontWeight: 500 }}
            >
              {buttonText}
            </Button>
          </Popconfirm>
        </div>
      }
    />
  );
};

export default DraftNoticeAlert;
