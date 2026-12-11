import { Alert, Dropdown, Layout, Space, Tag } from 'antd';
import { Link, Outlet, useNavigate } from 'react-router-dom';
import { useAuthStore } from '../../shared/auth/authStore';
import { logout } from '../../shared/auth/logout';
import { NotificationBell } from '../../features/notifications/components/NotificationBell';
import { useSiteInfo } from '../../features/site/api';

/** The name the header shows until the public site data has loaded (or when it cannot be read). */
const FALLBACK_SITE_NAME = 'EdgeFromZero';

export function PublicLayout() {
  const navigate = useNavigate();
  const user = useAuthStore((s) => s.user);
  const label = user?.handle || user?.displayName || 'Account';
  // ADM-05: the site name, the Announcement banner and the Beta badge come from the site settings.
  const { data: site } = useSiteInfo();

  return (
    <Layout style={{ minHeight: '100vh' }}>
      {site?.banner && <Alert banner type="info" role="status" showIcon={false} title={site.banner} />}
      <Layout.Header style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <Space size="small">
          <Link to="/" style={{ color: '#fff', fontWeight: 600 }}>
            {site?.name ?? FALLBACK_SITE_NAME}
          </Link>
          {site?.beta && site.betaBadge && <Tag color="gold">Beta</Tag>}
        </Space>
        {user ? (
          <Space size="middle" style={{ color: '#fff' }}>
            <NotificationBell />
            <Dropdown
              menu={{
                items: [
                  { key: 'account', label: <Link to="/account">My account</Link> },
                  { key: 'profile', label: <Link to="/account/profile">Profile</Link> },
                  { key: 'security', label: <Link to="/account/security">Security</Link> },
                  { key: 'logout', label: 'Log out', onClick: () => void logout().then(() => navigate('/')) },
                ],
              }}
            >
              <a style={{ color: '#fff' }} href="/account" onClick={(e) => e.preventDefault()}>
                {label}
              </a>
            </Dropdown>
          </Space>
        ) : (
          <Space size="middle">
            <Link to="/login" style={{ color: '#fff' }}>
              Log in
            </Link>
            <Link to="/register" style={{ color: '#fff' }}>
              Register
            </Link>
          </Space>
        )}
      </Layout.Header>
      <Layout.Content style={{ padding: 24 }}>
        <Outlet />
      </Layout.Content>
    </Layout>
  );
}
