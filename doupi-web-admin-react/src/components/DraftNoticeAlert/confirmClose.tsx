import { Button, message, Modal } from 'antd';

export type DraftNoticeMode = 'restored' | 'autosaved';

export interface DraftNoticeState {
  visible: boolean;
  timeText: string;
  mode?: DraftNoticeMode;
}

export interface ConfirmCloseWithDraftOptions {
  hasDraft: boolean;
  isEdit?: boolean;
  onKeepAndClose: () => void;
  onDiscardAndClose: () => void;
}

/**
 * 关闭带本地暂存功能的表单弹窗时，若存在未保存的暂存内容，弹出清晰的三选一确认框：
 * 继续编辑 / 丢弃并关闭 / 暂存并关闭。无暂存时直接关闭，不打扰用户。
 */
export const confirmCloseWithDraft = ({
  hasDraft,
  isEdit = false,
  onKeepAndClose,
  onDiscardAndClose,
}: ConfirmCloseWithDraftOptions): void => {
  if (!hasDraft) {
    onKeepAndClose();
    return;
  }

  let modalRef: ReturnType<typeof Modal.confirm> | null = null;
  modalRef = Modal.confirm({
    title: '退出前要保留未保存的内容吗？',
    content: (
      <div style={{ lineHeight: 1.7 }}>
        <div>
          {isEdit
            ? '当前有尚未提交的修改，请选择后续处理方式：'
            : '当前有尚未提交的填写内容，请选择后续处理方式：'}
        </div>
        <div style={{ marginTop: 6, color: '#595959', fontSize: 13 }}>
          <div>• 暂存并关闭：保留已填内容，下次打开可继续编辑。</div>
          <div>
            • 丢弃并关闭：
            {isEdit
              ? '清除本次修改，下次打开恢复为修改前的原信息。'
              : '直接清除已填内容，下次打开重新填写。'}
          </div>
        </div>
      </div>
    ),
    okText: '暂存并关闭',
    cancelText: '继续编辑',
    onOk: () => {
      onKeepAndClose();
      message.info('已暂存未保存的内容，下次打开可继续编辑');
    },
    footer: (_, { OkBtn, CancelBtn }) => (
      <div
        style={{
          display: 'flex',
          justifyContent: 'flex-end',
          gap: 8,
          marginTop: 16,
        }}
      >
        <CancelBtn />
        <Button
          danger
          onClick={() => {
            modalRef?.destroy();
            onDiscardAndClose();
            message.info(isEdit ? '已丢弃未保存的修改' : '已丢弃未保存的内容');
          }}
        >
          丢弃并关闭
        </Button>
        <OkBtn />
      </div>
    ),
  });
};
