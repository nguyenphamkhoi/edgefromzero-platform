import { Link } from 'react-router-dom';
import type { ThreadAuthor } from '../types';

/**
 * The author of a post with a link to their profile. Without an author: a thread is a system thread (shown as the
 * site); a reply always has an author, so a missing one is a deleted account (`fallback="Deleted member"`).
 */
export function AuthorName({
  author,
  fallback = 'EdgeFromZero',
}: {
  author: ThreadAuthor | null | undefined;
  fallback?: string;
}) {
  if (!author) return <span>{fallback}</span>;
  return <Link to={`/members/${author.handle}`}>{author.displayName}</Link>;
}
