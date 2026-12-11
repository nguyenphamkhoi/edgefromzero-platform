import { Alert, Card, Col, Descriptions, Radio, Row, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useTimeZone } from '../../trades/api';
import { SignedValue } from '../../trades/components/SignedValue';
import { DIRECTION_LABELS, STATUS_LABELS, type TradeFilter } from '../../trades/types';
import { useRuleAlerts, useRuleAlertSummary } from '../api';
import { RULE_LABELS, RULES, ruleWithLimit, type Rule, type RuleAlert, type RuleAlertSummary } from '../types';

const NO_FILTER: TradeFilter = {};
const ALL = 'ALL';

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

function netResult(summary: RuleAlertSummary) {
  if (summary.netResult !== null && summary.netResult !== undefined) {
    return <SignedValue value={summary.netResult} suffix={summary.currency ?? undefined} />;
  }
  return summary.closedCount > 0 ? 'Mixed currencies' : '—';
}

function SummaryCard({ summary }: { summary: RuleAlertSummary }) {
  return (
    <Card size="small" title={RULE_LABELS[summary.rule]}>
      <Descriptions size="small" column={1}>
        <Descriptions.Item label="Alerts">{summary.count}</Descriptions.Item>
        <Descriptions.Item label="Closed">{summary.closedCount}</Descriptions.Item>
        <Descriptions.Item label="Won / lost">{`${summary.wins} / ${summary.losses}`}</Descriptions.Item>
        <Descriptions.Item label="Total R">
          <SignedValue value={summary.totalR} suffix="R" />
        </Descriptions.Item>
        <Descriptions.Item label="Net result">{netResult(summary)}</Descriptions.Item>
      </Descriptions>
    </Card>
  );
}

interface RuleAlertsPanelProps {
  /** The Trade filter of the page that mounts the panel (JRN-10's analytics); every Trade when absent. */
  filter?: TradeFilter;
  pageSize?: number;
}

/**
 * JRN-13: the Rule alerts of the Trades of the filter, with a summary per Discipline rule (how many, how those Trades
 * turned out) and the list of alerts with each Trade's current outcome. Mounted on `/journal` until JRN-10 mounts it
 * on `/journal/analytics` with its own filter.
 */
export function RuleAlertsPanel({ filter = NO_FILTER, pageSize = 10 }: RuleAlertsPanelProps) {
  const { timeZone } = useTimeZone();
  const [rule, setRule] = useState<Rule | undefined>(undefined);
  const [page, setPage] = useState(0);
  const summary = useRuleAlertSummary(filter);
  const alerts = useRuleAlerts(filter, rule, page, pageSize);

  const columns: ColumnsType<RuleAlert> = [
    {
      title: 'Entered',
      key: 'entered',
      render: (_: unknown, alert) => formatInZone(alert.trade.openedAt, timeZone),
    },
    {
      title: 'Trade',
      key: 'trade',
      render: (_: unknown, alert) => (
        <Link to={`/journal/trades/${alert.trade.id}`}>
          {alert.trade.symbol} {DIRECTION_LABELS[alert.trade.direction]}
        </Link>
      ),
    },
    { title: 'Rule', key: 'rule', render: (_: unknown, alert) => ruleWithLimit(alert.rule, alert.limit) },
    {
      title: 'Status',
      key: 'status',
      render: (_: unknown, alert) => <Tag>{STATUS_LABELS[alert.trade.status]}</Tag>,
    },
    {
      title: 'Net result',
      key: 'net',
      render: (_: unknown, alert) => <SignedValue value={alert.trade.netResult} suffix={alert.trade.currency} />,
    },
    { title: 'R', key: 'r', render: (_: unknown, alert) => <SignedValue value={alert.trade.rMultiple} suffix="R" /> },
  ];

  const error = summary.error ?? alerts.error;

  return (
    <section aria-labelledby="rule-alerts-title">
      <Typography.Title level={4} id="rule-alerts-title">
        Rule alerts
      </Typography.Title>
      {error && <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginBottom: 16 }} />}
      {summary.data && (
        <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
          {summary.data.map((item) => (
            <Col key={item.rule} xs={24} md={12}>
              <SummaryCard summary={item} />
            </Col>
          ))}
        </Row>
      )}
      <Space style={{ marginBottom: 12 }}>
        <Radio.Group
          aria-label="Rule"
          optionType="button"
          value={rule ?? ALL}
          onChange={(event) => {
            const value = event.target.value as Rule | typeof ALL;
            setRule(value === ALL ? undefined : value);
            setPage(0);
          }}
          options={[
            { value: ALL, label: 'All rules' },
            ...RULES.map((value) => ({ value, label: RULE_LABELS[value] })),
          ]}
        />
      </Space>
      <Table<RuleAlert>
        rowKey="id"
        size="small"
        columns={columns}
        dataSource={alerts.data?.items ?? []}
        loading={alerts.isFetching}
        scroll={{ x: true }}
        locale={{ emptyText: 'No rule alerts. Trades entered within your limits get none.' }}
        pagination={{
          current: page + 1,
          pageSize,
          total: alerts.data?.total ?? 0,
          showSizeChanger: false,
          hideOnSinglePage: true,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </section>
  );
}
