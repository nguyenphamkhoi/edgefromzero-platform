import { Route, Routes } from 'react-router-dom';
import { AccountsPage } from '../../features/journal/accounts/pages/AccountsPage';
import { AnalyticsPage } from '../../features/journal/analytics/pages/AnalyticsPage';
import { ImportsPage } from '../../features/journal/imports/pages/ImportsPage';
import { InstrumentsPage } from '../../features/journal/instruments/pages/InstrumentsPage';
import { MistakesPage } from '../../features/journal/mistakes/pages/MistakesPage';
import { JournalHomePage } from '../../features/journal/pages/JournalHomePage';
import { JournalSettingsPage } from '../../features/journal/settings/pages/JournalSettingsPage';
import { SetupEditorPage } from '../../features/journal/setups/pages/SetupEditorPage';
import { SetupsPage } from '../../features/journal/setups/pages/SetupsPage';
import { SharesPage } from '../../features/journal/shares/pages/SharesPage';
import { EditTradePage } from '../../features/journal/trades/pages/EditTradePage';
import { NewTradePage } from '../../features/journal/trades/pages/NewTradePage';
import { TradePage } from '../../features/journal/trades/pages/TradePage';
import { TradesPage } from '../../features/journal/trades/pages/TradesPage';
import { WeeklyReviewPage } from '../../features/journal/weeklyReviews/pages/WeeklyReviewPage';
import { WeeklyReviewsPage } from '../../features/journal/weeklyReviews/pages/WeeklyReviewsPage';
import { JournalLayout } from '../layouts/JournalLayout';

// Route group `journal` (decision 33): mounted at /journal/* behind RequireAuth. A later journal feature adds its route
// here and its menu entry in JOURNAL_MENU (app/layouts/journalMenu.ts).
export default function JournalGroup() {
  return (
    <Routes>
      <Route element={<JournalLayout />}>
        <Route index element={<JournalHomePage />} />
        <Route path="accounts" element={<AccountsPage />} />
        <Route path="analytics" element={<AnalyticsPage />} />
        <Route path="imports" element={<ImportsPage />} />
        <Route path="instruments" element={<InstrumentsPage />} />
        <Route path="setups" element={<SetupsPage />} />
        <Route path="setups/:id" element={<SetupEditorPage />} />
        <Route path="trades" element={<TradesPage />} />
        <Route path="trades/new" element={<NewTradePage />} />
        <Route path="trades/:id" element={<TradePage />} />
        <Route path="trades/:id/edit" element={<EditTradePage />} />
        <Route path="settings" element={<JournalSettingsPage />} />
        <Route path="mistakes" element={<MistakesPage />} />
        <Route path="shares" element={<SharesPage />} />
        <Route path="reviews" element={<WeeklyReviewsPage />} />
        <Route path="reviews/:isoWeek" element={<WeeklyReviewPage />} />
      </Route>
    </Routes>
  );
}
