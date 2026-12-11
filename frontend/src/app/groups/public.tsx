import { HomePage } from '../../features/blog/pages/HomePage';
import { NotFoundPage } from '../../features/blog/pages/NotFoundPage';
import { SitePage } from '../../features/blog/pages/SitePage';
import type { SitePageSlug } from '../../features/blog/types';
import { ForumHomePage } from '../../features/forum/pages/ForumHomePage';
import { MemberPage } from '../../features/profile/pages/MemberPage';

type PublicPage = { page: 'home' | 'member' | 'forum' | 'notFound' } | { page: 'sitePage'; slug: SitePageSlug };

// Route group `public`: blog, series and forum reading pages join here. Never import admin or journal code.
export default function PublicGroup(props: PublicPage) {
  switch (props.page) {
    case 'home':
      return <HomePage />;
    case 'member':
      return <MemberPage />;
    case 'forum':
      return <ForumHomePage />;
    case 'sitePage':
      return <SitePage slug={props.slug} />;
    case 'notFound':
      return <NotFoundPage />;
  }
}
