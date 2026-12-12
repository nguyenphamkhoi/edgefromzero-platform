import type { components } from '../../../shared/types/api';

/** A Trading account as its owner sees it (`listMyTradingAccounts`); money is a decimal string. */
export type TradingAccount = components['schemas']['TradingAccountView'];
export type TradingAccountPage = components['schemas']['TradingAccountPage'];
export type CreateTradingAccountRequest = components['schemas']['CreateTradingAccountRequest'];
export type UpdateTradingAccountRequest = components['schemas']['UpdateTradingAccountRequest'];
export type Platform = TradingAccount['platform'];
export type AccountKind = TradingAccount['kind'];

/** The `archived` query value of the list: the active accounts (default), the archived ones, or every account. */
export type ArchivedFilter = 'false' | 'true' | 'all';

export const PLATFORM_LABELS: Record<Platform, string> = { MT5: 'MetaTrader 5', OTHER: 'Other' };
export const KIND_LABELS: Record<AccountKind, string> = { DEMO: 'Demo', LIVE: 'Live' };

/** `120` → `UTC+02:00`, `-345` → `UTC-05:45`. */
export function formatOffset(minutes: number): string {
  const sign = minutes < 0 ? '-' : '+';
  const absolute = Math.abs(minutes);
  const hours = String(Math.floor(absolute / 60)).padStart(2, '0');
  const rest = String(absolute % 60).padStart(2, '0');
  return `UTC${sign}${hours}:${rest}`;
}
