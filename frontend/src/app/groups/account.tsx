import { Route, Routes } from 'react-router-dom';
import { AccountHomePage } from '../../features/account/pages/AccountHomePage';
import { SecurityPage } from '../../features/account/pages/SecurityPage';
import { TotpSetupPage } from '../../features/totp/pages/TotpSetupPage';
import { ProfilePage } from '../../features/profile/pages/ProfilePage';
import { AccountLayout } from '../layouts/AccountLayout';

// Route group `account`: mounted at /account/*.
export default function AccountGroup() {
  return (
    <Routes>
      <Route element={<AccountLayout />}>
        <Route index element={<AccountHomePage />} />
        <Route path="profile" element={<ProfilePage />} />
        <Route path="security" element={<SecurityPage />} />
        <Route path="totp-setup" element={<TotpSetupPage />} />
      </Route>
    </Routes>
  );
}
