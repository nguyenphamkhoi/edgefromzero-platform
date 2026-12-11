import { Button, Input, Select, Space } from 'antd';
import { useTradingAccounts } from '../../accounts/api';
import { useInstruments } from '../../instruments/api';
import { useActiveSetups } from '../api';
import { STATUS_LABELS, type TradeStatus } from '../types';

/** The filter as the controls hold it: ids, a status, a tag and two days (`YYYY-MM-DD`) in the profile's zone. */
export interface TradeFilterValues {
  accountId?: string;
  instrumentId?: string;
  setupId?: string;
  status?: TradeStatus;
  tag?: string;
  fromDate?: string;
  toDate?: string;
}

interface TradeFiltersProps {
  value: TradeFilterValues;
  onChange: (value: TradeFilterValues) => void;
}

const optional = (value: string) => (value === '' ? undefined : value);

/** JRN-02: the Trade filter of the list (decision 11): account, instrument, setup, status, tag and a date range. */
export function TradeFilters({ value, onChange }: TradeFiltersProps) {
  const accounts = useTradingAccounts('all', 0, 100);
  const instruments = useInstruments(0, 100);
  const setups = useActiveSetups();
  const set = (patch: TradeFilterValues) => onChange({ ...value, ...patch });

  return (
    <Space wrap style={{ marginBottom: 16 }}>
      <Select
        aria-label="Account"
        allowClear
        placeholder="Any account"
        style={{ minWidth: 160 }}
        value={value.accountId}
        onChange={(accountId?: string) => set({ accountId })}
        options={(accounts.data?.items ?? []).map((account) => ({ value: account.id, label: account.name }))}
      />
      <Select
        aria-label="Instrument"
        allowClear
        showSearch
        optionFilterProp="label"
        placeholder="Any instrument"
        style={{ minWidth: 140 }}
        value={value.instrumentId}
        onChange={(instrumentId?: string) => set({ instrumentId })}
        options={(instruments.data?.items ?? []).map((instrument) => ({
          value: instrument.id,
          label: instrument.symbol,
        }))}
      />
      <Select
        aria-label="Setup"
        allowClear
        placeholder="Any setup"
        style={{ minWidth: 140 }}
        value={value.setupId}
        onChange={(setupId?: string) => set({ setupId })}
        options={(setups.data?.items ?? []).map((setup) => ({ value: setup.id, label: setup.name }))}
      />
      <Select<TradeStatus>
        aria-label="Status"
        allowClear
        placeholder="Any status"
        style={{ minWidth: 120 }}
        value={value.status}
        onChange={(status?: TradeStatus) => set({ status })}
        options={(Object.keys(STATUS_LABELS) as TradeStatus[]).map((status) => ({
          value: status,
          label: STATUS_LABELS[status],
        }))}
      />
      <Input
        aria-label="Tag"
        placeholder="Tag"
        style={{ width: 120 }}
        value={value.tag ?? ''}
        onChange={(e) => set({ tag: optional(e.target.value.trim().toLowerCase()) })}
      />
      <Input
        aria-label="From"
        type="date"
        value={value.fromDate ?? ''}
        onChange={(e) => set({ fromDate: optional(e.target.value) })}
      />
      <Input
        aria-label="To"
        type="date"
        value={value.toDate ?? ''}
        onChange={(e) => set({ toDate: optional(e.target.value) })}
      />
      <Button onClick={() => onChange({})}>Clear</Button>
    </Space>
  );
}
