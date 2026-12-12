import { Alert, Col, Progress, Row, Spin, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useMyProfile } from '../../../profile/api';
import { useDashboard } from '../api';
import { DashboardCard, Stat, StatList } from '../components/DashboardCard';
import { JobStatusCard } from '../components/JobStatusCard';
import type { DashboardDeadLetterCount, DashboardEmail } from '../types';

const deadLetterColumns: ColumnsType<DashboardDeadLetterCount> = [
  { title: 'Module', dataIndex: 'module' },
  {
    title: 'Dead letters',
    dataIndex: 'count',
    align: 'right',
    render: (count: number, row) =>
      count > 0 ? (
        <Link to="/admin/email-health" aria-label={`Dead letters in ${row.module}: ${count}`}>
          {count}
        </Link>
      ) : (
        count
      ),
  },
];

function EmailCard({ email }: { email: DashboardEmail }) {
  const percent = email.dailyLimit > 0 ? Math.min(100, Math.round((email.sentToday / email.dailyLimit) * 100)) : 0;
  return (
    <DashboardCard title="Email">
      <Typography.Paragraph style={{ marginBottom: 4 }}>
        {email.sentToday.toLocaleString()} of {email.dailyLimit.toLocaleString()} sent today
      </Typography.Paragraph>
      <Progress
        percent={percent}
        status={email.sentToday >= email.dailyLimit ? 'exception' : 'normal'}
        aria-label="Emails sent today against the daily cap"
      />
      <StatList>
        <Stat label="Failed" value={email.failed} to="/admin/email-health" />
      </StatList>
    </DashboardCard>
  );
}

/** ADM-03: the counts of the site, the email cap, Dead letters and the last backup and restore test. */
export function DashboardPage() {
  const { data, dataUpdatedAt, isPending, isError, error } = useDashboard();
  const profile = useMyProfile();
  const timeZone = profile.data?.timeZone;
  // The browser's time of the last fetch (refetched every 60 s), not the server's `generatedAt`.
  const now = dataUpdatedAt;

  return (
    <>
      <Typography.Title level={2}>Overview</Typography.Title>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {isPending && !isError && <Spin />}
      {data && (
        <>
          <Typography.Paragraph type="secondary">
            Updated {formatInZone(data.generatedAt, timeZone)}
          </Typography.Paragraph>
          <Row gutter={[16, 16]}>
            <Col xs={24} md={12} xl={8}>
              <DashboardCard title="Members">
                <StatList>
                  <Stat label="Total" value={data.members.total} />
                  <Stat label="New this week" value={data.members.newThisWeek} />
                </StatList>
              </DashboardCard>
            </Col>
            <Col xs={24} md={12} xl={8}>
              <DashboardCard title="Posts">
                <StatList>
                  <Stat label="Published" value={data.posts.published} />
                  <Stat label="In review" value={data.posts.inReview} to="/admin/review" perm="POST_PUBLISH" />
                  <Stat label="Scheduled" value={data.posts.scheduled} />
                  <Stat
                    label="Views, last 7 days"
                    value={data.posts.viewsLast7Days}
                    to="/admin/posts"
                    perm="POST_WRITE"
                  />
                </StatList>
              </DashboardCard>
            </Col>
            <Col xs={24} md={12} xl={8}>
              <DashboardCard title="Forum">
                <StatList>
                  <Stat label="Threads, last 7 days" value={data.forum.threadsLast7Days} />
                  <Stat label="Replies, last 7 days" value={data.forum.repliesLast7Days} />
                  {data.forum.openReports != null && (
                    <Stat
                      label="Open reports"
                      value={data.forum.openReports}
                      to="/admin/moderation"
                      perm="MODERATION_QUEUE"
                    />
                  )}
                </StatList>
              </DashboardCard>
            </Col>
            {data.email && (
              <Col xs={24} md={12} xl={8}>
                <EmailCard email={data.email} />
              </Col>
            )}
            {data.deadLetters && (
              <Col xs={24} md={12} xl={8}>
                <DashboardCard title="Dead letters">
                  <Table<DashboardDeadLetterCount>
                    rowKey="module"
                    size="small"
                    pagination={false}
                    caption="Dead letters per module"
                    columns={deadLetterColumns}
                    dataSource={data.deadLetters}
                  />
                </DashboardCard>
              </Col>
            )}
            {data.backup && (
              <Col xs={24} md={12} xl={8}>
                <JobStatusCard title="Backup" job={data.backup} now={now} timeZone={timeZone} />
              </Col>
            )}
            {data.restoreTest && (
              <Col xs={24} md={12} xl={8}>
                <JobStatusCard title="Restore test" job={data.restoreTest} now={now} timeZone={timeZone} />
              </Col>
            )}
          </Row>
        </>
      )}
    </>
  );
}
