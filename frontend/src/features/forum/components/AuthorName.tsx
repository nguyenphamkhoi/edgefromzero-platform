import { Link } from 'react-router-dom';
import type { ThreadAuthor } from '../types';

/** The author of a thread with a link to their profile; a system thread or a deleted account shows as the site. */
export function AuthorName({ author }: { author: ThreadAuthor | null | undefined }) {
  if (!author) return <span>EdgeFromZero</span>;
  return <Link to={`/members/${author.handle}`}>{author.displayName}</Link>;
}
