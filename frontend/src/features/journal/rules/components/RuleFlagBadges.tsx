import { Space, Tag } from 'antd';
import { isRule, RULE_HINTS, RULE_LABELS } from '../types';

/**
 * JRN-13: one badge per Discipline rule a Trade's entry broke (`ruleFlags`), for the trade list and the trade page.
 * Nothing when the Trade has no flag; a name the SPA does not know is left out.
 */
export function RuleFlagBadges({ flags }: { flags: readonly string[] }) {
  const rules = flags.filter(isRule);
  if (rules.length === 0) return null;
  return (
    <Space size={4} wrap>
      {rules.map((rule) => (
        <Tag key={rule} color="orange" title={RULE_HINTS[rule]}>
          {RULE_LABELS[rule]}
        </Tag>
      ))}
    </Space>
  );
}
