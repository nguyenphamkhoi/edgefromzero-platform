import { Layout, Menu } from 'antd';
import { Link, Outlet } from 'react-router-dom';
import { hasPerm, useAuthStore } from '../../shared/auth/authStore';

// The router wraps these routes in RequirePerm; each menu item shows only with its permission (the rule of <Can>).
const items = [
  { key: 'overview', label: <Link to="/admin">Overview</Link>, perm: 'DASHBOARD_VIEW' },
  { key: 'posts', label: <Link to="/admin/posts">Posts</Link>, perm: 'POST_WRITE' },
  { key: 'series', label: <Link to="/admin/series">Series</Link>, perm: 'POST_WRITE' },
  { key: 'review', label: <Link to="/admin/review">Review</Link>, perm: 'POST_PUBLISH' },
  {
    key: 'forum-categories',
    label: <Link to="/admin/forum/categories">Forum categories</Link>,
    perm: 'CATEGORY_MANAGE',
  },
  { key: 'forum-tags', label: <Link to="/admin/forum/tags">Forum tags</Link>, perm: 'FORUM_MODERATE' },
  { key: 'users', label: <Link to="/admin/users">Users</Link>, perm: 'USER_MANAGE' },
  { key: 'settings', label: <Link to="/admin/settings">Settings</Link>, perm: 'SITE_SETTINGS' },
  { key: 'pages', label: <Link to="/admin/pages">Pages</Link>, perm: 'SITE_SETTINGS' },
  { key: 'import-posts', label: <Link to="/admin/import/posts">Import posts</Link>, perm: 'POST_PUBLISH' },
  { key: 'redirects', label: <Link to="/admin/redirects">Redirects</Link>, perm: 'REDIRECT_MANAGE' },
  { key: 'audit-log', label: <Link to="/admin/audit-log">Audit log</Link>, perm: 'AUDIT_READ' },
  { key: 'email-health', label: <Link to="/admin/email-health">Email and events</Link>, perm: 'EMAIL_HEALTH' },
  {
    key: 'email-templates',
    label: <Link to="/admin/email-templates">Email templates</Link>,
    perm: 'TEMPLATE_EDIT',
  },
  { key: 'newsletter', label: <Link to="/admin/newsletter">Newsletter</Link>, perm: 'NEWSLETTER_SEND' },
  { key: 'moderation', label: <Link to="/admin/moderation">Moderation</Link>, perm: 'MODERATION_QUEUE' },
  // Later features add their items here with the permission that opens them.
];

export function AdminLayout() {
  const user = useAuthStore((s) => s.user);
  const visible = items.filter((i) => hasPerm(user, i.perm)).map(({ key, label }) => ({ key, label }));
  return (
    <Layout>
      <Layout.Sider theme="light" breakpoint="md" collapsedWidth={0}>
        <Menu mode="inline" items={visible} />
      </Layout.Sider>
      <Layout.Content style={{ padding: 24 }}>
        <Outlet />
      </Layout.Content>
    </Layout>
  );
}
