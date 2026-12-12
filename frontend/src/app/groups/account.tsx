import { Route, Routes } from 'react-router-dom';
import { AccountHomePage } from '../../features/account/pages/AccountHomePage';
import { PrivacyPage } from '../../features/account/pages/PrivacyPage';
import { SecurityPage } from '../../features/account/pages/SecurityPage';
import { TotpSetupPage } from '../../features/totp/pages/TotpSetupPage';
import { ExportDownloadPage } from '../../features/dataexport/pages/ExportDownloadPage';
import { NotificationsPage } from '../../features/notifications/pages/NotificationsPage';
import { PreferencesPage } from '../../features/notifications/pages/PreferencesPage';
import { ProfilePage } from '../../features/profile/pages/ProfilePage';
import { AccountLayout } from '../layouts/AccountLayout';

// Route group `account`: mounted at /account/*. `page="export"` is the emailed download link, which the single-use
// token authorises on its own: the router mounts it outside RequireAuth (a login redirect would drop the #token).
export default function AccountGroup({ page }: { page?: 'export' }) {
  if (page === 'export') return <ExportDownloadPage />;
  return (
    <Routes>
      <Route element={<AccountLayout />}>
        <Route index element={<AccountHomePage />} />
        <Route path="profile" element={<ProfilePage />} />
        <Route path="security" element={<SecurityPage />} />
        <Route path="totp-setup" element={<TotpSetupPage />} />
        <Route path="privacy" element={<PrivacyPage />} />
        <Route path="notifications" element={<NotificationsPage />} />
        <Route path="preferences" element={<PreferencesPage />} />
      </Route>
    </Routes>
  );
}
