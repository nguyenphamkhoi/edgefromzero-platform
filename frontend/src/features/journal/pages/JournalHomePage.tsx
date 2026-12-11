import { Button, Empty, Space, Spin, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useTradingAccounts } from '../accounts/api';

/** JRN-01: `/journal`, the journal's home. Until the member has an account it offers to add the first one. */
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
            <Link to="/journal/accounts">Manage accounts</Link>
            <Link to="/journal/instruments">Check your instruments</Link>
          </Space>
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
