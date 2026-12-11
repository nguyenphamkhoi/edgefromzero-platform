import { HomePage } from '../../features/blog/pages/HomePage';
import { NotFoundPage } from '../../features/blog/pages/NotFoundPage';
import { ForumHomePage } from '../../features/forum/pages/ForumHomePage';
import { MemberPage } from '../../features/profile/pages/MemberPage';

// Route group `public`: blog, series and forum reading pages join here. Never import admin or journal code.
export default function PublicGroup({ page }: { page: 'home' | 'member' | 'forum' | 'notFound' }) {
  switch (page) {
    case 'home':
      return <HomePage />;
    case 'member':
      return <MemberPage />;
    case 'forum':
      return <ForumHomePage />;
    case 'notFound':
      return <NotFoundPage />;
  }
}
