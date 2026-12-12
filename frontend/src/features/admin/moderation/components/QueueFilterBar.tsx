import { Button, DatePicker, InputNumber, Select, Space } from 'antd';
import dayjs from 'dayjs';
import { useId } from 'react';
import type { QueueFilters } from '../filters';
import { KIND_LABELS, REASON_LABELS, SORT_LABELS, TARGET_TYPE_LABELS } from '../types';

interface QueueFilterBarProps {
  filters: QueueFilters;
  onChange: (filters: QueueFilters) => void;
}

const ANY = '';

function options<T extends string>(labels: Record<T, string>, anyLabel: string) {
  return [
    { value: ANY, label: anyLabel },
    ...(Object.entries(labels) as [T, string][]).map(([value, label]) => ({ value, label })),
  ];
}

/**
 * ADM-04: the queue's filters (reason, target type, kind, minimum Reports, the first Report's period) and its sort.
 * Every change applies at once; the page keeps them in the URL.
 */
export function QueueFilterBar({ filters, onChange }: QueueFilterBarProps) {
  const id = useId();
  const active = Object.values(filters).some((value) => value !== undefined);
  const set = (next: QueueFilters) => onChange({ ...filters, ...next });

  return (
    <Space wrap align="end" style={{ marginBottom: 16 }} role="group" aria-label="Queue filters">
      <Space orientation="vertical" size={4}>
        <label htmlFor={`${id}-reason`}>Reason</label>
        <Select<string>
          id={`${id}-reason`}
          aria-label="Reason"
          style={{ width: 150 }}
          value={filters.reason ?? ANY}
          onChange={(value) => set({ reason: (value || undefined) as QueueFilters['reason'] })}
          options={options(REASON_LABELS, 'Any reason')}
        />
      </Space>
      <Space orientation="vertical" size={4}>
        <label htmlFor={`${id}-type`}>Target type</label>
        <Select<string>
          id={`${id}-type`}
          aria-label="Target type"
          style={{ width: 150 }}
          value={filters.targetType ?? ANY}
          onChange={(value) => set({ targetType: (value || undefined) as QueueFilters['targetType'] })}
          options={options(TARGET_TYPE_LABELS, 'Any type')}
        />
      </Space>
      <Space orientation="vertical" size={4}>
        <label htmlFor={`${id}-kind`}>Kind</label>
        <Select<string>
          id={`${id}-kind`}
          aria-label="Kind"
          style={{ width: 190 }}
          value={filters.kind ?? ANY}
          onChange={(value) => set({ kind: (value || undefined) as QueueFilters['kind'] })}
          options={options(KIND_LABELS, 'Any kind')}
        />
      </Space>
      <Space orientation="vertical" size={4}>
        <label htmlFor={`${id}-min`}>At least reports</label>
        <InputNumber<number>
          id={`${id}-min`}
          aria-label="At least reports"
          min={1}
          precision={0}
          style={{ width: 120 }}
          value={filters.minReports ?? null}
          onChange={(value) => set({ minReports: value != null && value >= 1 ? value : undefined })}
        />
      </Space>
      <Space orientation="vertical" size={4}>
        <label htmlFor={`${id}-period`}>First reported</label>
        <DatePicker.RangePicker
          id={{ start: `${id}-period` }}
          aria-label="First reported"
          showTime
          allowEmpty={[true, true]}
          value={[filters.from ? dayjs(filters.from) : null, filters.to ? dayjs(filters.to) : null]}
          onChange={(range) =>
            set({ from: range?.[0]?.toISOString() ?? undefined, to: range?.[1]?.toISOString() ?? undefined })
          }
        />
      </Space>
      <Space orientation="vertical" size={4}>
        <label htmlFor={`${id}-sort`}>Sort</label>
        <Select<string>
          id={`${id}-sort`}
          aria-label="Sort"
          style={{ width: 160 }}
          value={filters.sort ?? 'oldest'}
          onChange={(value) => set({ sort: value === 'oldest' ? undefined : (value as QueueFilters['sort']) })}
          options={(Object.entries(SORT_LABELS) as [string, string][]).map(([value, label]) => ({ value, label }))}
        />
      </Space>
      <Button onClick={() => onChange({})} disabled={!active}>
        Clear filters
      </Button>
    </Space>
  );
}
