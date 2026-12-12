import { Alert, Avatar, Result, Space, Tag, Typography } from 'antd';
import { Link, useParams } from 'react-router-dom';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { MemberActivityTabs } from '../../forum/activity/components/MemberActivityTabs';
import { ReportButton } from '../../forum/report/components/ReportButton';
import { usePublicMember } from '../api';
import type { SanctionView } from '../types';

/** The title of a sanction notice (staff only): "Banned until 12 December 2026" or "Banned permanently". */
function sanctionTitle(sanction: SanctionView): string {
  const verb = sanction.kind === 'BAN' ? 'Banned' : 'Muted';
  if (!sanction.until) return `${verb} permanently`;
  return `${verb} until ${new Date(sanction.until).toLocaleDateString('en-GB', { dateStyle: 'long' })}`;
}

/** The public profile: every text is rendered as plain text (React escapes it), never as HTML. */
export function MemberPage() {
  const { handle = '' } = useParams();
  const member = usePublicMember(handle);
  usePageTitle(member.data ? member.data.displayName : 'Member');

  if (member.isPending) return <PageSpinner />;
  if (member.isError || !member.data) {
    return (
      <Result
        status="404"
        title="Member not found"
        subTitle="There is no member with this handle."
        extra={<Link to="/">Back to the home page</Link>}
      />
    );
  }
  const profile = member.data;
  return (
    <article style={{ maxWidth: 640 }}>
      <Space align="center" size="large" wrap>
        <Avatar size={96} src={profile.avatarUrl ?? undefined} alt={`${profile.displayName}'s avatar`}>
          {profile.displayName.slice(0, 1).toUpperCase()}
        </Avatar>
        <div>
          <Typography.Title level={2} style={{ marginBottom: 0 }}>
            {profile.displayName}
          </Typography.Title>
          <Typography.Text type="secondary">@{profile.handle}</Typography.Text>
        </div>
        <ReportButton
          targetType="MEMBER"
          targetId={profile.id}
          ownerId={profile.id}
          title={`Report @${profile.handle}`}
        />
      </Space>
      <div style={{ marginTop: 16 }}>
        {profile.roles.map((role) => (
          <Tag key={role}>{role}</Tag>
        ))}
        <Tag color="blue">Trust level {profile.trustLevel}</Tag>
      </div>
      {profile.bio && (
        <Typography.Paragraph style={{ whiteSpace: 'pre-wrap', marginTop: 16 }}>{profile.bio}</Typography.Paragraph>
      )}
      {profile.websiteUrl && (
        <Typography.Paragraph>
          <a href={profile.websiteUrl} rel="nofollow ugc noopener noreferrer" target="_blank">
            {profile.websiteUrl}
          </a>
        </Typography.Paragraph>
      )}
      {profile.sanctions?.map((sanction) => (
        <Alert
          key={sanction.id}
          type={sanction.kind === 'BAN' ? 'error' : 'warning'}
          showIcon
          style={{ marginTop: 16 }}
          message={sanctionTitle(sanction)}
          description={`Reason: ${sanction.reason} (issued by ${sanction.issuedBy})`}
        />
      ))}
      <Typography.Paragraph type="secondary">
        Joined {new Date(profile.joinedAt).toLocaleDateString('en-GB', { dateStyle: 'long' })}
      </Typography.Paragraph>
      <MemberActivityTabs handle={profile.handle} />
    </article>
  );
}
