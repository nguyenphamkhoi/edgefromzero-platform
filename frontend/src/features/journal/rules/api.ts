import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { apiClient } from '../../../shared/api/client';
import type { TradeFilter } from '../trades/types';
import type { Rule, RuleAlertPage, RuleAlertSummary } from './types';

export const ruleAlertsKeys = {
  all: ['journal', 'rule-alerts'] as const,
  list: (filter: TradeFilter, rule: Rule | undefined, page: number, size: number) =>
    [...ruleAlertsKeys.all, 'list', { filter, rule, page, size }] as const,
  summary: (filter: TradeFilter) => [...ruleAlertsKeys.all, 'summary', { filter }] as const,
};

const base = '/api/v1/journal/rule-alerts';

/**
 * `GET /api/v1/journal/rule-alerts` (`listMyRuleAlerts`): the member's alerts of the Trades of the filter, of one rule
 * when chosen, newest first. Errors: `400 VALIDATION_FAILED`.
 */
export function useRuleAlerts(filter: TradeFilter, rule: Rule | undefined, page: number, size: number) {
  return useQuery({
    queryKey: ruleAlertsKeys.list(filter, rule, page, size),
    queryFn: async (): Promise<RuleAlertPage> =>
      (await apiClient.get<RuleAlertPage>(base, { params: { ...filter, rule, page, size } })).data,
    placeholderData: keepPreviousData,
  });
}

/** `GET …/rule-alerts/summary` (`summariseMyRuleAlerts`): one row per rule. Errors: `400 VALIDATION_FAILED`. */
export function useRuleAlertSummary(filter: TradeFilter) {
  return useQuery({
    queryKey: ruleAlertsKeys.summary(filter),
    queryFn: async (): Promise<RuleAlertSummary[]> =>
      (await apiClient.get<RuleAlertSummary[]>(`${base}/summary`, { params: filter })).data,
  });
}
