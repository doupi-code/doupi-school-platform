import React, { useCallback, useEffect, useState } from 'react';
import { Alert, Button, message, Popconfirm, Space, Tag } from 'antd';
import { DeleteOutlined, EditOutlined, HistoryOutlined } from '@ant-design/icons';
import {
  DRAFT_CHANGE_EVENT,
  FormDraftUtil,
  type DraftListItem,
} from '@/utils/formDraft';

export interface PageDraftBannerProps {
  pageKey: string;
  /** 当编辑弹窗已打开时自动隐藏，避免重复提示 */
  hidden?: boolean;
  /** 用于拼接友好标题，如 "新增班级" / "新增物资" */
  createLabel?: string;
  /** 业务对象名称，用于兜底显示，如 "班级" / "教职工" */
  itemLabel?: string;
  /** 点击「继续编辑」时的回调 */
  onResume: (item: DraftListItem) => void;
  style?: React.CSSProperties;
}

const getDisplayLabel = (
  item: DraftListItem,
  createLabel: string,
  itemLabel: string
): string => {
  if (item.recordLabel) {
    return item.isCreate ? `${createLabel}：${item.recordLabel}` : `修改「${item.recordLabel}」`;
  }
  if (item.isCreate) {
    return createLabel;
  }
  return `修改${itemLabel}（编号 ${item.recordId}）`;
};

/**
 * 列表页顶部统一暂存提示横幅：
 * 自动感知当前页面的所有未提交暂存内容，支持一键「继续编辑」或直接「丢弃暂存」。
 */
export const PageDraftBanner: React.FC<PageDraftBannerProps> = ({
  pageKey,
  hidden = false,
  createLabel = '新增内容',
  itemLabel = '记录',
  onResume,
  style,
}) => {
  const [drafts, setDrafts] = useState<DraftListItem[]>(() =>
    FormDraftUtil.listDrafts(pageKey)
  );

  const refreshDrafts = useCallback(() => {
    setDrafts(FormDraftUtil.listDrafts(pageKey));
  }, [pageKey]);

  useEffect(() => {
    // 弹窗打开（横幅隐藏）时暂停监听与扫描 localStorage，避免表单输入时后台反复解析缓存造成卡顿
    if (hidden) return;
    refreshDrafts();
    const handleDraftChange = (event: Event) => {
      const detail = (event as CustomEvent<{ pageKey?: string }>).detail;
      if (!detail?.pageKey || detail.pageKey === pageKey) {
        refreshDrafts();
      }
    };
    const handleStorage = () => refreshDrafts();
    window.addEventListener(DRAFT_CHANGE_EVENT, handleDraftChange);
    window.addEventListener('storage', handleStorage);
    return () => {
      window.removeEventListener(DRAFT_CHANGE_EVENT, handleDraftChange);
      window.removeEventListener('storage', handleStorage);
    };
  }, [pageKey, hidden, refreshDrafts]);

  if (hidden || drafts.length === 0) return null;

  const handleDiscardSingle = (item: DraftListItem) => {
    FormDraftUtil.clearDraft(pageKey, item.isCreate ? 'create' : item.recordId);
    message.success('已丢弃该条暂存内容');
  };

  const handleDiscardAll = () => {
    FormDraftUtil.clearPageDrafts(pageKey);
    message.success('已丢弃本页全部暂存内容');
  };

  if (drafts.length === 1) {
    const single = drafts[0];
    const displayLabel = getDisplayLabel(single, createLabel, itemLabel);
    return (
      <Alert
        type="warning"
        showIcon
        icon={<HistoryOutlined style={{ color: '#fa8c16', fontSize: 15 }} />}
        style={{
          marginBottom: 16,
          borderRadius: 6,
          border: '1px solid #ffe58f',
          backgroundColor: '#fffbe6',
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
              <span style={{ fontWeight: 600, color: '#d46b08' }}>
                有 1 条未提交的暂存内容：
              </span>
              <span style={{ color: '#262626', fontWeight: 500 }}>
                {displayLabel}
              </span>
              {single.draft?.timeText && (
                <span style={{ marginLeft: 6, color: '#8c8c8c' }}>
                  （暂存于 {single.draft.timeText}）
                </span>
              )}
            </div>
            <Space size={8}>
              <Button
                type="primary"
                size="small"
                icon={<EditOutlined />}
                onClick={() => onResume(single)}
              >
                继续编辑
              </Button>
              <Popconfirm
                title="确认丢弃这条暂存内容？"
                description="丢弃后将清除暂存内容，已提交保存的数据不受影响。"
                okText="确认丢弃"
                cancelText="先保留"
                okButtonProps={{ danger: true }}
                onConfirm={() => handleDiscardSingle(single)}
              >
                <Button size="small" danger icon={<DeleteOutlined />}>
                  丢弃暂存
                </Button>
              </Popconfirm>
            </Space>
          </div>
        }
      />
    );
  }

  const latestTime = drafts[0]?.draft?.timeText;

  return (
    <Alert
      type="warning"
      showIcon
      icon={<HistoryOutlined style={{ color: '#fa8c16', fontSize: 15 }} />}
      style={{
        marginBottom: 16,
        borderRadius: 6,
        border: '1px solid #ffe58f',
        backgroundColor: '#fffbe6',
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
          <div style={{ display: 'flex', alignItems: 'center', flexWrap: 'wrap', gap: 6, fontSize: 13 }}>
            <span style={{ fontWeight: 600, color: '#d46b08' }}>
              有 {drafts.length} 条未提交的暂存内容
            </span>
            {latestTime && (
              <span style={{ color: '#8c8c8c' }}>（最近暂存于 {latestTime}）：</span>
            )}
            {drafts.map((item) => {
              const label = getDisplayLabel(item, createLabel, itemLabel);
              return (
                <Tag
                  key={item.key}
                  color="orange"
                  style={{
                    marginInlineEnd: 0,
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 6,
                    padding: '2px 8px',
                  }}
                >
                  <a
                    onClick={() => onResume(item)}
                    style={{ color: '#ad4e00', fontWeight: 500 }}
                  >
                    {label}（继续）
                  </a>
                  <Popconfirm
                    title={`确认丢弃「${label}」的暂存内容？`}
                    description="丢弃后将清除该条暂存，已保存的数据不受影响。"
                    okText="确认丢弃"
                    cancelText="先保留"
                    okButtonProps={{ danger: true }}
                    onConfirm={() => handleDiscardSingle(item)}
                  >
                    <a style={{ color: '#cf1322' }}>丢弃</a>
                  </Popconfirm>
                </Tag>
              );
            })}
          </div>
          <Popconfirm
            title={`确认丢弃本页全部 ${drafts.length} 条暂存内容？`}
            description="丢弃后将清除本页所有未提交的暂存内容，已提交保存的数据不受影响。"
            okText="全部丢弃"
            cancelText="先保留"
            okButtonProps={{ danger: true }}
            onConfirm={handleDiscardAll}
          >
            <Button size="small" danger icon={<DeleteOutlined />}>
              全部丢弃
            </Button>
          </Popconfirm>
        </div>
      }
    />
  );
};

export default PageDraftBanner;
