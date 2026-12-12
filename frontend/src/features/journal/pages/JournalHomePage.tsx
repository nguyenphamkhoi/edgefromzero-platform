import { Button, Empty, List, Space, Spin, Tag, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../shared/time/zonedTime';
import { useTradingAccounts } from '../accounts/api';
import { useTimeZone, useTrades } from '../trades/api';
import { SignedValue } from '../trades/components/SignedValue';
import { DIRECTION_LABELS, STATUS_LABELS, type TradeListItem } from '../trades/types';
import { useWeeklyReviews } from '../weeklyReviews/api';

const NO_FILTER = {};
const TO_REVIEW = { toReview: true };

/** JRN-08: how many closed Trades wait for a Review, and the first five (oldest close first). */
function ToReview() {
  const { timeZone } = useTimeZone();
  const { data } = useTrades(TO_REVIEW, 0, 5);
  if (!data || data.total === 0) return null;
  return (
    <List<TradeListItem>
      header={<Typography.Title level={4}>To review ({data.total})</Typography.Title>}
      footer={<Link to="/journal/trades?toReview=true">All trades to review</Link>}
      dataSource={data.items}
      renderItem={(trade) => (
        <List.Item>
          <Space wrap>
            <Link to={`/journal/trades/${trade.id}?tab=review`}>
              {trade.symbol} {DIRECTION_LABELS[trade.direction]}
            </Link>
            <Typography.Text type="secondary">
              Closed {trade.closedAt ? formatInZone(trade.closedAt, timeZone) : '—'}
            </Typography.Text>
            <SignedValue value={trade.rMultiple} suffix="R" />
          </Space>
        </List.Item>
      )}
    />
  );
}

/** JRN-11: the latest Weekly review while it is still open, with a link to write it. */
function OpenWeeklyReview() {
  const { data } = useWeeklyReviews(0, 1);
  const latest = data?.items[0];
  if (!latest || latest.completed) return null;
  return (
    <Typography.Paragraph>
      <Link to={`/journal/reviews/${latest.isoWeek}`}>Your weekly review for {latest.isoWeek} is ready</Link>{' '}
      <Typography.Text type="secondary">
        ({latest.tradeCount} trade{latest.tradeCount === 1 ? '' : 's'})
      </Typography.Text>
    </Typography.Paragraph>
  );
}

/** JRN-02: the five latest Trades on the home page, each linking to its page. */
function LatestTrades() {
  const { timeZone } = useTimeZone();
  const { data } = useTrades(NO_FILTER, 0, 5);
  if (!data || data.items.length === 0) return null;
  return (
    <List<TradeListItem>
      header={<Typography.Title level={4}>Latest trades</Typography.Title>}
      dataSource={data.items}
      renderItem={(trade) => (
        <List.Item>
          <Space wrap>
            <Link to={`/journal/trades/${trade.id}`}>
              {trade.symbol} {DIRECTION_LABELS[trade.direction]}
            </Link>
            <Tag>{STATUS_LABELS[trade.status]}</Tag>
            <Typography.Text type="secondary">
              {formatInZone(trade.openedAt ?? trade.createdAt, timeZone)}
            </Typography.Text>
            <SignedValue value={trade.netResult} suffix={trade.currency} />
            <SignedValue value={trade.rMultiple} suffix="R" />
          </Space>
        </List.Item>
      )}
    />
  );
}

/**
 * JRN-01: `/journal`, the journal's home. Until the member has an account it offers to add the first one; with one it
 * shows the latest Weekly review while it is open (JRN-11), the Trades to review (JRN-08) and the five latest Trades
 * (JRN-02); the Rule alerts (JRN-13) are on the analytics page (JRN-10).
 */
export function JournalHomePage() {
  usePageTitle('Journal');
  const { data, isPending } = useTradingAccounts('all', 0, 1);

  return (
    <>
      <Typography.Title level={2}>Journal</Typography.Title>
      {isPending ? (
        <Spin />
      ) : data && data.total > 0 ? (
        <Space direction="vertical">
          <Typography.Paragraph>
            You journal {data.total} trading account{data.total === 1 ? '' : 's'}.
          </Typography.Paragraph>
          <Space>
            <Link to="/journal/trades/new">Record a trade</Link>
            <Link to="/journal/accounts">Manage accounts</Link>
            <Link to="/journal/instruments">Check your instruments</Link>
            <Link to="/journal/analytics">See your analytics</Link>
          </Space>
          <OpenWeeklyReview />
          <ToReview />
          <LatestTrades />
        </Space>
      ) : (
        <Empty description="Your journal is empty. Add the broker account you trade on to start.">
          <Link to="/journal/accounts">
            <Button type="primary">Add your first account</Button>
          </Link>
        </Empty>
      )}
    </>
  );
}
