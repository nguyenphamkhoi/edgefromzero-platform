import { Alert, Button, Descriptions, Space, Spin, Table, Tabs, Tag, Typography } from 'antd';
import { useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { PlanForm } from '../../plan/components/PlanForm';
import { RuleFlagBadges } from '../../rules/components/RuleFlagBadges';
import { ShareTradeDialog } from '../../shares/components/ShareTradeDialog';
import { TradeImagesPanel } from '../../images/components/TradeImagesPanel';
import { TradeReviewPanel } from '../../review/components/TradeReviewPanel';
import { useCancelTrade, useDeleteTrade, useTimeZone, useTrade } from '../api';
import { ExitsDialog } from '../components/ExitsDialog';
import { OpenTradeDialog } from '../components/OpenTradeDialog';
import { SignedValue } from '../components/SignedValue';
import { formatDuration } from '../format';
import { DIRECTION_LABELS, STATUS_LABELS, type Trade, type TradeExit } from '../types';

type Dialog = 'open' | 'exits' | 'cancel' | 'delete' | 'share' | null;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

const dash = (value: string | null | undefined) => value ?? '—';

function Overview({ trade, timeZone }: { trade: Trade; timeZone: string }) {
  const comparison = trade.planVsExecution;
  const rows = [
    { key: 'entry', level: 'Entry', ...comparison.entry },
    { key: 'sl', level: 'Stop loss', ...comparison.sl },
    { key: 'tp', level: 'Take profit', ...comparison.tp },
    { key: 'size', level: 'Size', ...comparison.size },
  ];
  return (
    <Space direction="vertical" size="large" style={{ width: '100%' }}>
      <Descriptions size="small" column={{ xs: 1, md: 2 }}>
        <Descriptions.Item label="Account">{trade.accountName}</Descriptions.Item>
        <Descriptions.Item label="Setup">{dash(trade.setupName)}</Descriptions.Item>
        <Descriptions.Item label="Timeframe">{dash(trade.timeframe)}</Descriptions.Item>
        <Descriptions.Item label="Opened at">
          {trade.openedAt ? formatInZone(trade.openedAt, timeZone) : '—'}
        </Descriptions.Item>
        <Descriptions.Item label="Closed at">
          {trade.closedAt ? formatInZone(trade.closedAt, timeZone) : '—'}
        </Descriptions.Item>
        <Descriptions.Item label="Duration">
          {trade.durationSeconds !== null && trade.durationSeconds !== undefined
            ? formatDuration(trade.durationSeconds)
            : '—'}
        </Descriptions.Item>
        <Descriptions.Item label="Tags">
          {trade.tags.length ? trade.tags.map((tag) => <Tag key={tag}>{tag}</Tag>) : '—'}
        </Descriptions.Item>
      </Descriptions>

      <Descriptions title="Figures" size="small" column={{ xs: 1, md: 3 }}>
        <Descriptions.Item label="Gross result">
          <SignedValue value={trade.grossResult} suffix={trade.currency} />
        </Descriptions.Item>
        <Descriptions.Item label="Commission">{`${trade.commission} ${trade.currency}`}</Descriptions.Item>
        <Descriptions.Item label="Swap">{`${trade.swap} ${trade.currency}`}</Descriptions.Item>
        <Descriptions.Item label="Net result">
          <SignedValue value={trade.netResult} suffix={trade.currency} />
        </Descriptions.Item>
        <Descriptions.Item label="Initial risk">
          {trade.initialRisk ? `${trade.initialRisk} ${trade.currency}` : '—'}
        </Descriptions.Item>
        <Descriptions.Item label="R-multiple">
          <SignedValue value={trade.rMultiple} suffix="R" />
        </Descriptions.Item>
      </Descriptions>

      <div>
        <Typography.Title level={5}>Plan and execution</Typography.Title>
        <Table
          size="small"
          pagination={false}
          rowKey="key"
          dataSource={rows}
          columns={[
            { title: 'Level', dataIndex: 'level' },
            { title: 'Planned', dataIndex: 'planned', render: dash },
            { title: 'Actual', dataIndex: 'actual', render: dash },
          ]}
        />
      </div>

      <div>
        <Typography.Title level={5}>Exits</Typography.Title>
        <Table<TradeExit>
          size="small"
          pagination={false}
          rowKey={(exit) => `${exit.exitedAt}-${exit.price}-${exit.size}`}
          dataSource={trade.exits}
          locale={{ emptyText: 'No exits yet.' }}
          columns={[
            { title: 'Time', dataIndex: 'exitedAt', render: (at: string) => formatInZone(at, timeZone) },
            { title: 'Price', dataIndex: 'price' },
            { title: 'Size', dataIndex: 'size' },
            {
              title: 'Result',
              dataIndex: 'result',
              render: (result: string, exit) => (
                <Space size={4}>
                  <SignedValue value={result} suffix={trade.currency} />
                  {!exit.resultEntered && <Typography.Text type="secondary">(computed)</Typography.Text>}
                </Space>
              ),
            },
          ]}
        />
      </div>
    </Space>
  );
}

/**
 * JRN-02: `/journal/trades/:id`, one Trade with its status, the plan-vs-execution table and the computed figures.
 * A planned Trade can be opened or cancelled; an open or closed one has its exits edited; any can be deleted.
 */
export function TradePage() {
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const { timeZone } = useTimeZone();
  const { data: trade, isPending, error } = useTrade(id);
  usePageTitle(trade ? `${trade.symbol} ${DIRECTION_LABELS[trade.direction].toLowerCase()}` : 'Trade');
  const cancel = useCancelTrade(id);
  const remove = useDeleteTrade(id);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = searchParams.get('tab') ?? 'overview';

  function close() {
    cancel.reset();
    remove.reset();
    setDialog(null);
  }

  if (error) return <Alert type="error" role="alert" showIcon title={problem(error)} />;
  if (isPending || !trade) return <Spin />;

  const entered = trade.status === 'OPEN' || trade.status === 'CLOSED';

  return (
    <>
      <Space align="center" wrap style={{ marginBottom: 8 }}>
        <Typography.Title level={2} style={{ margin: 0 }}>
          {trade.symbol} {DIRECTION_LABELS[trade.direction]}
        </Typography.Title>
        <Tag>{STATUS_LABELS[trade.status]}</Tag>
        <RuleFlagBadges flags={trade.ruleFlags} />
      </Space>
      <Space wrap style={{ marginBottom: 16 }}>
        <Link to={`/journal/trades/${trade.id}/edit`}>
          <Button>Edit</Button>
        </Link>
        {trade.status === 'PLANNED' && (
          <Button type="primary" onClick={() => setDialog('open')}>
            Open
          </Button>
        )}
        {entered && <Button onClick={() => setDialog('exits')}>Edit exits</Button>}
        {trade.status === 'PLANNED' && <Button onClick={() => setDialog('cancel')}>Cancel trade</Button>}
        {trade.status === 'CLOSED' && (
          <Can perm="FORUM_PARTICIPATE">
            <Button onClick={() => setDialog('share')}>Share to the forum</Button>
          </Can>
        )}
        <Button danger onClick={() => setDialog('delete')}>
          Delete
        </Button>
        <Link to="/journal/trades">Back to trades</Link>
      </Space>
      <Tabs
        activeKey={tab}
        onChange={(key) => setSearchParams(key === 'overview' ? {} : { tab: key }, { replace: true })}
        items={[
          { key: 'overview', label: 'Overview', children: <Overview trade={trade} timeZone={timeZone} /> },
          { key: 'plan', label: 'Plan', children: <PlanForm trade={trade} /> },
          { key: 'images', label: 'Screenshots', children: <TradeImagesPanel tradeId={trade.id} /> },
          ...(trade.status === 'CLOSED'
            ? [{ key: 'review', label: 'Review', children: <TradeReviewPanel tradeId={trade.id} /> }]
            : []),
        ]}
      />

      {dialog === 'open' && <OpenTradeDialog trade={trade} timeZone={timeZone} onClose={close} />}
      {dialog === 'exits' && <ExitsDialog trade={trade} timeZone={timeZone} onClose={close} />}
      {dialog === 'share' && <ShareTradeDialog trade={trade} onClose={close} />}
      <ConfirmDialog
        title="Cancel trade"
        okText="Cancel trade"
        open={dialog === 'cancel'}
        pending={cancel.isPending}
        error={cancel.error}
        onConfirm={() => cancel.mutate(trade.version, { onSuccess: close })}
        onCancel={close}
      >
        <Typography.Paragraph>Cancel this planned trade? It stays in your journal as not taken.</Typography.Paragraph>
      </ConfirmDialog>
      <ConfirmDialog
        title="Delete trade"
        okText="Delete"
        open={dialog === 'delete'}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => remove.mutate(undefined, { onSuccess: () => navigate('/journal/trades') })}
        onCancel={close}
      >
        <Typography.Paragraph>
          Delete this trade with its exits, tags and screenshots? This cannot be undone.
        </Typography.Paragraph>
      </ConfirmDialog>
    </>
  );
}
