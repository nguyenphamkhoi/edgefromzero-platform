import { Route, Routes } from 'react-router-dom';
import { AuditLogPage } from '../../features/admin/auditlog/pages/AuditLogPage';
import { AdminHomePage } from '../../features/admin/pages/AdminHomePage';
import { AdminLayout } from '../layouts/AdminLayout';

// Route group `admin`: mounted at /admin/*.
export default function AdminGroup() {
  return (
    <Routes>
      <Route element={<AdminLayout />}>
        <Route index element={<AdminHomePage />} />
        <Route path="audit-log" element={<AuditLogPage />} />
      </Route>
    </Routes>
  );
}
