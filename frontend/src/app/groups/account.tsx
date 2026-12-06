import { Route, Routes } from 'react-router-dom';
import { AccountHomePage } from '../../features/account/pages/AccountHomePage';
import { AccountLayout } from '../layouts/AccountLayout';

// Route group `account`: mounted at /account/*.
export default function AccountGroup() {
  return (
    <Routes>
      <Route element={<AccountLayout />}>
        <Route index element={<AccountHomePage />} />
      </Route>
    </Routes>
  );
}
