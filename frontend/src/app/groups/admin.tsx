import { Route, Routes } from 'react-router-dom';
import { AuditLogPage } from '../../features/admin/auditlog/pages/AuditLogPage';
import { EmailHealthPage } from '../../features/admin/emailhealth/pages/EmailHealthPage';
import { CategoriesAdminPage } from '../../features/admin/categories/pages/CategoriesAdminPage';
import { UserDetailPage } from '../../features/admin/users/pages/UserDetailPage';
import { UsersPage } from '../../features/admin/users/pages/UsersPage';
import { PostEditorPage } from '../../features/admin/posts/pages/PostEditorPage';
import { PostsPage } from '../../features/admin/posts/pages/PostsPage';
import { ReviewItemPage } from '../../features/admin/review/pages/ReviewItemPage';
import { ReviewQueuePage } from '../../features/admin/review/pages/ReviewQueuePage';
import { SeriesEditorPage } from '../../features/admin/series/pages/SeriesEditorPage';
import { SeriesListPage } from '../../features/admin/series/pages/SeriesListPage';
import { AdminHomePage } from '../../features/admin/pages/AdminHomePage';
import { RedirectsPage } from '../../features/admin/redirects/pages/RedirectsPage';
import { SettingsPage } from '../../features/admin/settings/pages/SettingsPage';
import { SitePageEditorPage } from '../../features/admin/sitepages/pages/SitePageEditorPage';
import { SitePagesPage } from '../../features/admin/sitepages/pages/SitePagesPage';
import { AdminLayout } from '../layouts/AdminLayout';

// Route group `admin`: mounted at /admin/*.
export default function AdminGroup() {
  return (
    <Routes>
      <Route element={<AdminLayout />}>
        <Route index element={<AdminHomePage />} />
        <Route path="users" element={<UsersPage />} />
        <Route path="users/:id" element={<UserDetailPage />} />
        <Route path="posts" element={<PostsPage />} />
        <Route path="posts/new" element={<PostEditorPage />} />
        <Route path="posts/:id" element={<PostEditorPage />} />
        <Route path="series" element={<SeriesListPage />} />
        <Route path="series/:id" element={<SeriesEditorPage />} />
        <Route path="review" element={<ReviewQueuePage />} />
        <Route path="review/:postId" element={<ReviewItemPage />} />
        <Route path="forum/categories" element={<CategoriesAdminPage />} />
        <Route path="settings" element={<SettingsPage />} />
        <Route path="pages" element={<SitePagesPage />} />
        <Route path="pages/:slug" element={<SitePageEditorPage />} />
        <Route path="redirects" element={<RedirectsPage />} />
        <Route path="audit-log" element={<AuditLogPage />} />
        <Route path="email-health" element={<EmailHealthPage />} />
      </Route>
    </Routes>
  );
}
