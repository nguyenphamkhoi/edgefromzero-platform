import type { components } from '../../../shared/types/api';

/** One Rule alert with how its Trade turned out so far (`listMyRuleAlerts`). */
export type RuleAlert = components['schemas']['RuleAlertView'];
export type RuleAlertPage = components['schemas']['RuleAlertPage'];
/** The outcomes of the Trades that broke one rule (`summariseMyRuleAlerts`). */
export type RuleAlertSummary = components['schemas']['RuleAlertSummary'];
/** A Discipline rule: `AFTER_LOSS` or `MAX_PER_DAY`. */
export type Rule = RuleAlert['rule'];

export const RULES: readonly Rule[] = ['AFTER_LOSS', 'MAX_PER_DAY'];

/** The short name of a rule, as the flag badges show it (the flag holds no limit). */
export const RULE_LABELS: Record<Rule, string> = {
  AFTER_LOSS: 'After a loss',
  MAX_PER_DAY: 'Over the daily limit',
};

/** What the rule says, for the badge's title. */
export const RULE_HINTS: Record<Rule, string> = {
  AFTER_LOSS: 'Entered within your pause after a losing trade',
  MAX_PER_DAY: 'Entered after your maximum number of trades that day',
};

/** The rule with the limit it had when the Trade was entered. */
export function ruleWithLimit(rule: Rule, limit: number): string {
  return rule === 'AFTER_LOSS' ? `Within ${limit} min after a loss` : `More than ${limit} trades that day`;
}

/** A flag name of `trades.rule_flags` that the SPA knows. */
export function isRule(value: string): value is Rule {
  return (RULES as readonly string[]).includes(value);
}
