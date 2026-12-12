import { Table } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { fixed, money, NONE, percent, rValue } from '../format';
import type { BreakdownRow, MistakeRow } from '../types';

interface BreakdownTableProps {
  caption: string;
  /** The header of the first column, such as `Setup`. */
  labelHeader: string;
  rows: readonly BreakdownRow[];
  currency: string | null | undefined;
  mixedCurrencies: boolean;
}

/** JRN-10: one breakdown (by Setup or Instrument) with trades, wins and losses, win rate, expectancy, R and net. */
export function BreakdownTable({ caption, labelHeader, rows, currency, mixedCurrencies }: BreakdownTableProps) {
  const columns: ColumnsType<BreakdownRow> = [
    { title: labelHeader, dataIndex: 'label' },
    { title: 'Trades', dataIndex: 'tradeCount' },
    { title: 'Won / lost', key: 'wl', render: (_: unknown, row) => `${row.wins} / ${row.losses}` },
    { title: 'Win rate', key: 'winRate', render: (_: unknown, row) => percent(row.winRate) },
    { title: 'Expectancy', key: 'expectancy', render: (_: unknown, row) => rValue(row.expectancyR) },
    { title: 'Total R', key: 'totalR', render: (_: unknown, row) => rValue(row.totalR) },
    {
      title: 'Net result',
      key: 'net',
      render: (_: unknown, row) => (row.tradeCount === 0 ? NONE : money(row.netResult, currency, mixedCurrencies)),
    },
  ];
  return (
    <Table<BreakdownRow>
      rowKey="key"
      size="small"
      title={() => caption}
      columns={columns}
      dataSource={[...rows]}
      pagination={false}
      scroll={{ x: true }}
      locale={{ emptyText: 'No closed trades.' }}
    />
  );
}

/** JRN-10: the Mistakes of the filter's closed Trades, most frequent first, with their estimated cost in R. */
export function MistakeTable({ rows }: { rows: readonly MistakeRow[] }) {
  const columns: ColumnsType<MistakeRow> = [
    { title: 'Mistake', dataIndex: 'name' },
    { title: 'Group', dataIndex: 'group' },
    { title: 'Trades', dataIndex: 'count' },
    {
      title: 'Cost',
      key: 'cost',
      render: (_: unknown, row) => (row.totalCostR ? `${fixed(row.totalCostR)} R` : NONE),
    },
  ];
  return (
    <Table<MistakeRow>
      rowKey="mistakeId"
      size="small"
      title={() => 'By mistake'}
      columns={columns}
      dataSource={[...rows]}
      pagination={false}
      scroll={{ x: true }}
      locale={{ emptyText: 'No mistakes on these trades.' }}
    />
  );
}
