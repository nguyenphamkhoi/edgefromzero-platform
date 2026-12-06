import { HomePage } from '../../features/blog/pages/HomePage';
import { NotFoundPage } from '../../features/blog/pages/NotFoundPage';

// Route group `public`: blog, series and forum reading pages join here. Never import admin or journal code.
export default function PublicGroup({ page }: { page: 'home' | 'notFound' }) {
  return page === 'home' ? <HomePage /> : <NotFoundPage />;
}
