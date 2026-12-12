import type { components } from '../../../shared/types/api';

/** A Trade with every field and its computed figures (`getMyTrade`); prices, sizes and money are decimal strings. */
export type Trade = components['schemas']['TradeView'];
export type TradeListItem = components['schemas']['TradeListItem'];
export type TradePage = components['schemas']['TradePage'];
export type TradeExit = components['schemas']['TradeExitView'];
export type CreateTradeRequest = components['schemas']['CreateTradeRequest'];
export type UpdateTradeRequest = components['schemas']['UpdateTradeRequest'];
export type OpenTradeRequest = components['schemas']['OpenTradeRequest'];
export type ReplaceTradeExitsRequest = components['schemas']['ReplaceTradeExitsRequest'];
export type TradeExitRequest = components['schemas']['TradeExitRequest'];
export type TradeStatus = Trade['status'];
export type Direction = Trade['direction'];
export type Timeframe = NonNullable<Trade['timeframe']>;
/** The stage a new Trade is created at. */
export type Stage = CreateTradeRequest['status'];

/** An active Setup as the pickers show it (JRN-04's `listMySetups`). */
export type SetupOption = components['schemas']['SetupView'];
export type SetupPage = components['schemas']['SetupPage'];

/** The Trade filter (decision 11) as the list sends it; `from` and `to` are ISO instants. */
export interface TradeFilter {
  /** One account, or several (JRN-10's analytics): the parameter repeats. */
  accountId?: string | string[];
  instrumentId?: string;
  setupId?: string;
  status?: TradeStatus;
  tag?: string;
  from?: string;
  to?: string;
  /** JRN-08: only the closed Trades without a Review, oldest close first. */
  toReview?: boolean;
}

export const STATUS_LABELS: Record<TradeStatus, string> = {
  PLANNED: 'Planned',
  OPEN: 'Open',
  CLOSED: 'Closed',
  CANCELLED: 'Cancelled',
};

export const STAGE_LABELS: Record<Stage, string> = { PLANNED: 'Planned', OPEN: 'Open', CLOSED: 'Closed' };

export const DIRECTION_LABELS: Record<Direction, string> = { LONG: 'Long', SHORT: 'Short' };

export const TIMEFRAMES: readonly Timeframe[] = ['M1', 'M5', 'M15', 'M30', 'H1', 'H4', 'D1', 'W1', 'MN1'];
