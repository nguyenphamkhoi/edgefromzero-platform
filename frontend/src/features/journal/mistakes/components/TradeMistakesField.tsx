import { Checkbox, Col, Input, Row, Space, Tag, Typography } from 'antd';
import { type PickerMistake, type TradeMistakeChoice } from '../schemas';
import { MISTAKE_GROUPS } from '../types';

export interface TradeMistakesFieldProps {
  /** The chosen Mistakes with their costs as typed, in the order chosen. */
  value: TradeMistakeChoice[];
  onChange: (next: TradeMistakeChoice[]) => void;
  /** What the picker offers (`pickerMistakes`): the active Mistakes and the retired ones already on the Trade. */
  mistakes: readonly PickerMistake[];
  /** The cost error of each chosen Mistake, by its id. */
  costErrors?: Readonly<Record<string, string | undefined>>;
  disabled?: boolean;
}

/**
 * JRN-09: the Mistakes made on a Trade, picked by group, each with its estimated cost in R (0–100, at most 4
 * decimals, empty when not estimated). A controlled field for a react-hook-form `Controller`: the trade page uses it
 * now, JRN-08 places it in the review form. A retired Mistake shows only while the Trade has it.
 */
export function TradeMistakesField({ value, onChange, mistakes, costErrors = {}, disabled }: TradeMistakesFieldProps) {
  const chosen = new Map(value.map((choice) => [choice.mistakeId, choice]));

  function toggle(mistakeId: string, checked: boolean) {
    onChange(checked ? [...value, { mistakeId, costR: '' }] : value.filter((choice) => choice.mistakeId !== mistakeId));
  }

  function setCost(mistakeId: string, costR: string) {
    onChange(value.map((choice) => (choice.mistakeId === mistakeId ? { ...choice, costR } : choice)));
  }

  return (
    <Row gutter={[16, 16]}>
      {MISTAKE_GROUPS.map((group) => {
        const offered = mistakes.filter((mistake) => mistake.group === group.value);
        const headingId = `trade-mistakes-${group.value}`;
        return (
          <Col key={group.value} xs={24} md={12} xl={6}>
            <div role="group" aria-labelledby={headingId}>
              <Typography.Title level={5} id={headingId}>
                {group.label}
              </Typography.Title>
              {offered.length === 0 && <Typography.Text type="secondary">No mistakes in this group.</Typography.Text>}
              <Space direction="vertical" style={{ width: '100%' }}>
                {offered.map((mistake) => {
                  const choice = chosen.get(mistake.id);
                  const error = costErrors[mistake.id];
                  const costId = `trade-mistake-cost-${mistake.id}`;
                  return (
                    <div key={mistake.id}>
                      <Checkbox
                        checked={choice !== undefined}
                        disabled={disabled}
                        onChange={(event) => toggle(mistake.id, event.target.checked)}
                      >
                        {mistake.name}
                      </Checkbox>
                      {mistake.retired && <Tag style={{ marginLeft: 4 }}>Retired</Tag>}
                      {choice !== undefined && (
                        <div style={{ marginLeft: 24, marginTop: 4 }}>
                          <Input
                            id={costId}
                            size="small"
                            inputMode="decimal"
                            placeholder="Not estimated"
                            suffix="R"
                            style={{ maxWidth: 160 }}
                            aria-label={`Cost in R of ${mistake.name}`}
                            aria-invalid={error !== undefined}
                            aria-describedby={error ? `${costId}-error` : undefined}
                            status={error ? 'error' : undefined}
                            disabled={disabled}
                            value={choice.costR}
                            onChange={(event) => setCost(mistake.id, event.target.value)}
                          />
                          {error && (
                            <Typography.Text type="danger" id={`${costId}-error`} style={{ display: 'block' }}>
                              {error}
                            </Typography.Text>
                          )}
                        </div>
                      )}
                    </div>
                  );
                })}
              </Space>
            </div>
          </Col>
        );
      })}
    </Row>
  );
}
