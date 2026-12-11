import { Typography } from 'antd';

/** The Repo tag of a Post as a link to that tag in the trading repository (CMS-12); nothing without one. */
export function RepoTagLink({ repoRef, repoUrl }: { repoRef?: string | null; repoUrl?: string | null }) {
  if (!repoRef || !repoUrl) return null;
  return (
    <Typography.Paragraph>
      Code for this post:{' '}
      <a href={repoUrl} target="_blank" rel="noopener noreferrer">
        <code>{repoRef}</code>
      </a>
    </Typography.Paragraph>
  );
}
