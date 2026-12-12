import { Layout, Menu } from 'antd';
import { Link, Outlet } from 'react-router-dom';

// The router wraps these routes in RequireAuth; menu items grow with the account features.
export function AccountLayout() {
  return (
    <Layout>
      <Layout.Sider theme="light" breakpoint="md" collapsedWidth={0}>
        <Menu
          mode="inline"
          items={[
            { key: 'overview', label: <Link to="/account">Overview</Link> },
            { key: 'notifications', label: <Link to="/account/notifications">Notifications</Link> },
            { key: 'preferences', label: <Link to="/account/preferences">Preferences</Link> },
            { key: 'profile', label: <Link to="/account/profile">Profile</Link> },
            { key: 'security', label: <Link to="/account/security">Security</Link> },
            { key: 'privacy', label: <Link to="/account/privacy">Privacy</Link> },
          ]}
        />
      </Layout.Sider>
      <Layout.Content style={{ padding: 24 }}>
        <Outlet />
      </Layout.Content>
    </Layout>
  );
}
