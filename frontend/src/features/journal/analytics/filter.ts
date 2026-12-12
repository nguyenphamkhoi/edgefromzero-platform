import type { TradeFilterValues } from '../trades/components/TradeFilters';
import { endOfDay, startOfDay } from '../trades/schemas';
import type { TradeFilter } from '../trades/types';

/** The controls' values as the Trade filter (decision 11): several accounts, days turned into instants in `timeZone`. */
export function toAnalyticsFilter(values: TradeFilterValues, timeZone: string): TradeFilter {
  const filter: TradeFilter = {};
  if (values.accountIds && values.accountIds.length > 0) filter.accountId = values.accountIds;
  if (values.instrumentId) filter.instrumentId = values.instrumentId;
  if (values.setupId) filter.setupId = values.setupId;
  if (values.tag) filter.tag = values.tag;
  if (values.fromDate) filter.from = startOfDay(values.fromDate, timeZone);
  if (values.toDate) filter.to = endOfDay(values.toDate, timeZone);
  return filter;
}
