import { Route, Routes } from 'react-router-dom';
import { AuditLogPage } from '../../features/admin/auditlog/pages/AuditLogPage';
import { EmailHealthPage } from '../../features/admin/emailhealth/pages/EmailHealthPage';
import { EmailTemplateEditorPage } from '../../features/admin/emailtemplates/pages/EmailTemplateEditorPage';
import { EmailTemplatesPage } from '../../features/admin/emailtemplates/pages/EmailTemplatesPage';
import { CategoriesAdminPage } from '../../features/admin/categories/pages/CategoriesAdminPage';
import { TagsAdminPage } from '../../features/admin/tags/pages/TagsAdminPage';
import { UserDetailPage } from '../../features/admin/users/pages/UserDetailPage';
import { UsersPage } from '../../features/admin/users/pages/UsersPage';
import { PostEditorPage } from '../../features/admin/posts/pages/PostEditorPage';
import { PostsPage } from '../../features/admin/posts/pages/PostsPage';
import { NewsletterImportPage } from '../../features/admin/newsletter/pages/NewsletterImportPage';
import { NewsletterIssueNewPage } from '../../features/admin/newsletter/pages/NewsletterIssueNewPage';
import { NewsletterIssuePage } from '../../features/admin/newsletter/pages/NewsletterIssuePage';
import { NewsletterIssuesPage } from '../../features/admin/newsletter/pages/NewsletterIssuesPage';
import { ReviewItemPage } from '../../features/admin/review/pages/ReviewItemPage';
import { ReviewQueuePage } from '../../features/admin/review/pages/ReviewQueuePage';
import { SeriesEditorPage } from '../../features/admin/series/pages/SeriesEditorPage';
import { SeriesListPage } from '../../features/admin/series/pages/SeriesListPage';
import { AdminHomePage } from '../../features/admin/pages/AdminHomePage';
import { ImportPostsPage } from '../../features/admin/importposts/pages/ImportPostsPage';
import { ModerationQueuePage } from '../../features/admin/moderation/pages/ModerationQueuePage';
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
        <Route path="forum/tags" element={<TagsAdminPage />} />
        <Route path="settings" element={<SettingsPage />} />
        <Route path="pages" element={<SitePagesPage />} />
        <Route path="pages/:slug" element={<SitePageEditorPage />} />
        <Route path="redirects" element={<RedirectsPage />} />
        <Route path="audit-log" element={<AuditLogPage />} />
        <Route path="email-health" element={<EmailHealthPage />} />
        <Route path="email-templates" element={<EmailTemplatesPage />} />
        <Route path="email-templates/:code" element={<EmailTemplateEditorPage />} />
        <Route path="newsletter" element={<NewsletterIssuesPage />} />
        <Route path="newsletter/new" element={<NewsletterIssueNewPage />} />
        <Route path="newsletter/import" element={<NewsletterImportPage />} />
        <Route path="newsletter/:id" element={<NewsletterIssuePage />} />
        <Route path="moderation" element={<ModerationQueuePage />} />
        <Route path="import/posts" element={<ImportPostsPage />} />
      </Route>
    </Routes>
  );
}
