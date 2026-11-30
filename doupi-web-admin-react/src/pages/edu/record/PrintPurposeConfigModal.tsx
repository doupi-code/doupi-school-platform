import React, { useCallback, useEffect, useState } from 'react';
import { Button, Input, InputNumber, Modal, Popconfirm, Space, Table, Tabs, Tag, Typography, message } from 'antd';
import { DeleteOutlined, PlusOutlined, ReloadOutlined } from '@ant-design/icons';
import {
  addData,
  addType,
  delData,
  listData,
  listType,
  refreshTableCache,
  updateData,
} from '@/api/system/dict';
import {
  DEFAULT_PRINT_COUNT_PRESETS,
  DEFAULT_PRINT_PURPOSE_OPTIONS,
  PRINT_COUNT_DICT_TYPE,
  PRINT_PURPOSE_DICT_TYPE,
} from './printRules';

const { Text } = Typography;

export type PrintPresetTab = 'purpose' | 'count';

export interface PrintPresetDictItem {
  dictCode?: number;
  dictLabel: string;
  dictValue: string;
  dictSort: number;
  status?: string;
}

interface PrintPurposeConfigModalProps {
  open: boolean;
  initialTab?: PrintPresetTab;
  onClose: () => void;
  onUpdated: () => void;
}

const DICT_META: Record<PrintPresetTab, { dictType: string; dictName: string; remark: string }> = {
  purpose: {
    dictType: PRINT_PURPOSE_DICT_TYPE,
    dictName: '文印用途快捷选项',
    remark: '文印登记「用途与备注」快捷选择标签',
  },
  count: {
    dictType: PRINT_COUNT_DICT_TYPE,
    dictName: '文印常用印刷份数',
    remark: '文印登记「印刷份数」快捷选项（标签为展示名称，键值为份数正整数）',
  },
};

export const PrintPurposeConfigModal: React.FC<PrintPurposeConfigModalProps> = ({
  open,
  initialTab = 'purpose',
  onClose,
  onUpdated,
}) => {
  const [selectedTab, setSelectedTab] = useState<PrintPresetTab | null>(null);
  const activeTab: PrintPresetTab = selectedTab ?? initialTab;
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [items, setItems] = useState<PrintPresetDictItem[]>([]);

  // 新增表单状态
  const [newLabel, setNewLabel] = useState('');
  const [newCountValue, setNewCountValue] = useState<number>(45);
  const [newSort, setNewSort] = useState<number>(10);

  const currentMeta = DICT_META[activeTab];

  const loadDictItems = useCallback(async (tab: PrintPresetTab) => {
    setLoading(true);
    try {
      const res: any = await listData({
        dictType: DICT_META[tab].dictType,
        pageNum: 1,
        pageSize: 100,
      });
      const rows = (res?.rows || res?.data || []) as PrintPresetDictItem[];
      const sorted = [...rows].sort((a, b) => Number(a.dictSort ?? 0) - Number(b.dictSort ?? 0));
      setItems(sorted);
      setNewSort(sorted.length > 0 ? Math.max(...sorted.map((r) => Number(r.dictSort || 0))) + 10 : 10);
    } catch {
      setItems([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    const dictType = DICT_META[activeTab].dictType;
    Promise.resolve()
      .then(() => {
        if (!cancelled) setLoading(true);
        return listData({ dictType, pageNum: 1, pageSize: 100 });
      })
      .then((res: any) => {
        if (cancelled) return;
        const rows = (res?.rows || res?.data || []) as PrintPresetDictItem[];
        const sorted = [...rows].sort((a, b) => Number(a.dictSort ?? 0) - Number(b.dictSort ?? 0));
        setItems(sorted);
        setNewSort(sorted.length > 0 ? Math.max(...sorted.map((r) => Number(r.dictSort || 0))) + 10 : 10);
      })
      .catch(() => {
        if (!cancelled) setItems([]);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [open, activeTab]);

  const ensureDictTypeExists = async (tab: PrintPresetTab) => {
    const meta = DICT_META[tab];
    const res: any = await listType({ dictType: meta.dictType, pageNum: 1, pageSize: 10 });
    const rows = res?.rows || res?.data || [];
    const exists = rows.some((t: any) => t.dictType === meta.dictType);
    if (!exists) {
      await addType({
        dictName: meta.dictName,
        dictType: meta.dictType,
        status: '0',
        remark: meta.remark,
      });
    }
  };

  const syncAfterMutation = async (tab: PrintPresetTab) => {
    try {
      await refreshTableCache();
    } catch {
      // 忽略缓存刷新权限不足
    }
    await loadDictItems(tab);
    onUpdated();
  };

  const handleAdd = async () => {
    const trimmedLabel = newLabel.trim();
    if (activeTab === 'purpose') {
      if (!trimmedLabel) {
        message.warning('请输入用途名称（如：课件、个辅）');
        return;
      }
      if (items.some((item) => item.dictLabel === trimmedLabel)) {
        message.warning(`「${trimmedLabel}」已存在`);
        return;
      }
      setSaving(true);
      try {
        await ensureDictTypeExists('purpose');
        await addData({
          dictType: PRINT_PURPOSE_DICT_TYPE,
          dictLabel: trimmedLabel,
          dictValue: trimmedLabel,
          dictSort: newSort || 10,
          status: '0',
        });
        setNewLabel('');
        message.success(`已添加用途选项「${trimmedLabel}」`);
        await syncAfterMutation('purpose');
      } catch (err: any) {
        message.error(err?.message || '添加失败，请确认当前账号具备字典管理权限');
      } finally {
        setSaving(false);
      }
      return;
    }

    // 常用印刷份数模式
    const countNum = Math.floor(Number(newCountValue));
    if (!Number.isFinite(countNum) || countNum <= 0) {
      message.warning('请输入大于 0 的印刷份数');
      return;
    }
    const finalLabel = trimmedLabel || `${countNum}份`;
    if (items.some((item) => Number(item.dictValue) === countNum && item.dictLabel === finalLabel)) {
      message.warning(`「${finalLabel}」已存在`);
      return;
    }
    setSaving(true);
    try {
      await ensureDictTypeExists('count');
      await addData({
        dictType: PRINT_COUNT_DICT_TYPE,
        dictLabel: finalLabel,
        dictValue: String(countNum),
        dictSort: newSort || 10,
        status: '0',
      });
      setNewLabel('');
      message.success(`已添加常用份数「${finalLabel}」`);
      await syncAfterMutation('count');
    } catch (err: any) {
      message.error(err?.message || '添加失败，请确认当前账号具备字典管理权限');
    } finally {
      setSaving(false);
    }
  };

  const handleInitDefaults = async () => {
    setSaving(true);
    try {
      await ensureDictTypeExists(activeTab);
      let sort = items.length > 0 ? Math.max(...items.map((r) => Number(r.dictSort || 0))) + 10 : 10;

      if (activeTab === 'purpose') {
        const existing = new Set(items.map((item) => item.dictLabel));
        for (const label of DEFAULT_PRINT_PURPOSE_OPTIONS) {
          if (existing.has(label)) continue;
          await addData({
            dictType: PRINT_PURPOSE_DICT_TYPE,
            dictLabel: label,
            dictValue: label,
            dictSort: sort,
            status: '0',
          });
          sort += 10;
        }
        message.success('已写入默认文印用途选项');
      } else {
        const existing = new Set(items.map((item) => String(item.dictValue)));
        for (const preset of DEFAULT_PRINT_COUNT_PRESETS) {
          if (existing.has(String(preset.count))) continue;
          await addData({
            dictType: PRINT_COUNT_DICT_TYPE,
            dictLabel: preset.label,
            dictValue: String(preset.count),
            dictSort: sort,
            status: '0',
          });
          sort += 10;
        }
        message.success('已写入默认常用印刷份数');
      }
      await syncAfterMutation(activeTab);
    } catch (err: any) {
      message.error(err?.message || '初始化失败，请确认当前账号具备字典管理权限');
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async (record: PrintPresetDictItem) => {
    if (!record.dictCode) return;
    setSaving(true);
    try {
      await delData(record.dictCode);
      message.success(`已删除「${record.dictLabel}」`);
      await syncAfterMutation(activeTab);
    } catch (err: any) {
      message.error(err?.message || '删除失败');
    } finally {
      setSaving(false);
    }
  };

  const handleSortChange = async (record: PrintPresetDictItem, nextSort: number) => {
    if (!record.dictCode || Number(record.dictSort) === nextSort) return;
    setSaving(true);
    try {
      await updateData({
        ...record,
        dictSort: nextSort,
      });
      await syncAfterMutation(activeTab);
    } catch (err: any) {
      message.error(err?.message || '更新排序失败');
    } finally {
      setSaving(false);
    }
  };

  const handleClose = () => {
    setSelectedTab(null);
    setNewLabel('');
    onClose();
  };

  return (
    <Modal
      title="配置文印快捷选项（同步系统字典）"
      open={open}
      onCancel={handleClose}
      footer={
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
          <Text type="secondary" style={{ fontSize: 12 }}>
            字典编码：{currentMeta.dictType}（也可在「系统管理 → 字典管理」中维护）
          </Text>
          <Button type="primary" onClick={handleClose}>
            完成
          </Button>
        </div>
      }
      width={600}
      destroyOnHidden
    >
      <Tabs
        activeKey={activeTab}
        onChange={(key) => {
          setNewLabel('');
          setSelectedTab(key as PrintPresetTab);
        }}
        style={{ marginTop: -8, marginBottom: 8 }}
        items={[
          { key: 'purpose', label: '常用用途（课件/个辅等）' },
          { key: 'count', label: '常用印刷份数' },
        ]}
      />

      <div style={{ marginBottom: 12, display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
        {activeTab === 'purpose' ? (
          <Input
            placeholder="输入新用途（如：课件、个辅、晚自习资料）"
            value={newLabel}
            maxLength={30}
            onChange={(e) => setNewLabel(e.target.value)}
            onPressEnter={handleAdd}
            style={{ flex: 1, minWidth: 220 }}
          />
        ) : (
          <>
            <Input
              placeholder="展示名称（如：单班 45份，留空则显示份数）"
              value={newLabel}
              maxLength={24}
              onChange={(e) => setNewLabel(e.target.value)}
              onPressEnter={handleAdd}
              style={{ flex: 1, minWidth: 180 }}
            />
            <InputNumber
              min={1}
              max={50000}
              value={newCountValue}
              onChange={(val) => setNewCountValue(Number(val) || 1)}
              addonAfter="份"
              style={{ width: 115 }}
            />
          </>
        )}
        <InputNumber
          min={1}
          max={999}
          value={newSort}
          onChange={(val) => setNewSort(Number(val) || 10)}
          addonBefore="排序"
          style={{ width: 105 }}
        />
        <Button type="primary" icon={<PlusOutlined />} loading={saving} onClick={handleAdd}>
          添加
        </Button>
      </div>

      {items.length === 0 && !loading && (
        <div
          style={{
            marginBottom: 12,
            padding: '8px 12px',
            background: '#fffbe6',
            border: '1px solid #ffe58f',
            borderRadius: 6,
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            gap: 8,
          }}
        >
          <span style={{ fontSize: 12, color: '#ad6800' }}>
            {activeTab === 'purpose'
              ? `当前使用内置默认用途（${DEFAULT_PRINT_PURPOSE_OPTIONS.slice(0, 5).join('、')}等），可一键导入到字典后再编辑`
              : `当前使用内置默认份数（${DEFAULT_PRINT_COUNT_PRESETS.map((p) => p.label).join('、')}），可一键导入到字典后再编辑`}
          </span>
          <Button size="small" type="primary" icon={<ReloadOutlined />} loading={saving} onClick={handleInitDefaults}>
            一键导入默认项
          </Button>
        </div>
      )}

      <Table<PrintPresetDictItem>
        rowKey={(r) => String(r.dictCode ?? `${r.dictLabel}_${r.dictValue}`)}
        size="small"
        loading={loading}
        pagination={false}
        scroll={{ y: 250 }}
        dataSource={items}
        locale={{ emptyText: '暂无自定义配置项，可点击上方「添加」或「一键导入默认项」' }}
        columns={[
          {
            title: activeTab === 'purpose' ? '用途标签' : '展示名称',
            dataIndex: 'dictLabel',
            render: (text: string) => <Tag color={activeTab === 'purpose' ? 'geekblue' : 'blue'}>{text}</Tag>,
          },
          ...(activeTab === 'count'
            ? [
                {
                  title: '份数',
                  dataIndex: 'dictValue',
                  width: 90,
                  render: (val: string) => <span>{val} 份</span>,
                },
              ]
            : []),
          {
            title: '排序',
            dataIndex: 'dictSort',
            width: 100,
            render: (val: number, record: PrintPresetDictItem) => (
              <InputNumber
                size="small"
                min={1}
                max={999}
                defaultValue={val}
                style={{ width: 76 }}
                onBlur={(e) => {
                  const next = Number(e.target.value);
                  if (Number.isFinite(next) && next > 0) {
                    void handleSortChange(record, next);
                  }
                }}
              />
            ),
          },
          {
            title: '状态',
            dataIndex: 'status',
            width: 72,
            render: (status: string) =>
              status === '1' ? <Tag color="default">停用</Tag> : <Tag color="success">启用</Tag>,
          },
          {
            title: '操作',
            width: 72,
            align: 'center',
            render: (_: any, record: PrintPresetDictItem) => (
              <Space size={4}>
                <Popconfirm
                  title={`确认删除「${record.dictLabel}」？`}
                  okText="确认删除"
                  cancelText="取消"
                  okButtonProps={{ danger: true }}
                  onConfirm={() => handleDelete(record)}
                >
                  <Button type="link" size="small" danger icon={<DeleteOutlined />}>
                    删除
                  </Button>
                </Popconfirm>
              </Space>
            ),
          },
        ]}
      />
    </Modal>
  );
};

export default PrintPurposeConfigModal;
