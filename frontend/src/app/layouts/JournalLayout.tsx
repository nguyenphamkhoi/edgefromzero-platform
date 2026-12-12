import { Alert, Layout, Menu } from 'antd';
import { Link, Outlet, useLocation } from 'react-router-dom';
import { Can } from '../../shared/auth/Can';
import { JOURNAL_MENU, selectedJournalPath } from './journalMenu';

/**
 * JRN-01: the layout of `/journal/**`. The router puts it behind RequireAuth; the pages need `JOURNAL_USE`, which a
 * member gets with a verified email address. The backend is the real check.
 */
export function JournalLayout() {
  const { pathname } = useLocation();
  return (
    <Layout>
      <Layout.Sider theme="light" breakpoint="md" collapsedWidth={0}>
        <Menu
          mode="inline"
          aria-label="Journal"
          selectedKeys={[selectedJournalPath(pathname)]}
          items={JOURNAL_MENU.map((entry) => ({ key: entry.path, label: <Link to={entry.path}>{entry.label}</Link> }))}
        />
      </Layout.Sider>
      <Layout.Content style={{ padding: 24 }}>
        <Can
          perm="JOURNAL_USE"
          fallback={
            <Alert
              type="info"
              role="status"
              showIcon
              title="The journal needs a verified email address."
              description={
                <>
                  Verify your email address to use the journal.{' '}
                  <Link to="/verify-email/resend">Send the link again</Link>
                </>
              }
            />
          }
        >
          <Outlet />
        </Can>
      </Layout.Content>
    </Layout>
  );
}
