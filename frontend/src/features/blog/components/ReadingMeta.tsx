import { Typography } from 'antd';

function day(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { dateStyle: 'long' });
}

interface ReadingMetaProps {
  publishedAt: string;
  /** The last edit of the content after publishing; shown only when it is later than `publishedAt`. */
  updatedAt?: string | null;
  readingMinutes: number;
}

/** The published date, the "Updated" date and the Reading time of a Post (CMS-12). */
export function ReadingMeta({ publishedAt, updatedAt, readingMinutes }: ReadingMetaProps) {
  const updated = updatedAt != null && Date.parse(updatedAt) > Date.parse(publishedAt) ? updatedAt : null;
  return (
    <Typography.Text type="secondary">
      <time dateTime={publishedAt}>{day(publishedAt)}</time>
      {updated && (
        <>
          {' · Updated '}
          <time dateTime={updated}>{day(updated)}</time>
        </>
      )}
      {` · ${readingMinutes} min read`}
    </Typography.Text>
  );
}
