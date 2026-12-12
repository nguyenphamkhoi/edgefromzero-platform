import { Button, Col, Form, Input, Radio, Row, Select, Space } from 'antd';
import type { ReactNode } from 'react';
import { PLAN_LIMITS, withoutRepeats, type PlanErrors, type PlanFormValues } from '../schemas';
import { EMOTION_LABELS, EMOTIONS, type Emotion } from '../types';

type TextField = 'thesis' | 'htfContext' | 'rationale' | 'invalidation';

const TEXTS: { name: TextField; label: string; extra?: string }[] = [
  { name: 'thesis', label: 'Thesis', extra: 'Why you take this trade, in a sentence or two.' },
  { name: 'htfContext', label: 'Higher-timeframe context' },
  { name: 'rationale', label: 'Entry, stop loss and take profit rationale' },
  { name: 'invalidation', label: 'Invalidation', extra: 'What would prove the thesis wrong.' },
];

const SCALE = [1, 2, 3, 4, 5].map((value) => ({ value, label: String(value) }));

interface PlanFieldsProps {
  /** Prefix of the inputs' ids, so two forms on a page do not clash. */
  idPrefix: string;
  value: PlanFormValues;
  onChange: (next: PlanFormValues) => void;
  errors: PlanErrors;
  /** The chosen Setup's confluences, offered first in the confluence picker. */
  suggestions: readonly string[];
  /** The Pre-trade checklist (JRN-12) goes here. */
  checklistSlot?: ReactNode;
}

/**
 * JRN-05: the fields of a Plan (the reason for a Trade), as plain text. Used by the Plan tab of a Trade and by the
 * optional Plan section of a new open Trade. A complete Plan has a thesis, an invalidation and a confidence.
 */
export function PlanFields({ idPrefix, value, onChange, errors, suggestions, checklistSlot }: PlanFieldsProps) {
  const set = <K extends keyof PlanFormValues>(name: K, next: PlanFormValues[K]) =>
    onChange({ ...value, [name]: next });
  const status = (name: keyof PlanFormValues) => (errors[name] ? 'error' : '');

  function toggleEmotion(emotion: Emotion) {
    const emotions = value.emotionsBefore.includes(emotion)
      ? value.emotionsBefore.filter((item) => item !== emotion)
      : [...value.emotionsBefore, emotion];
    onChange({
      ...value,
      emotionsBefore: emotions,
      emotionBeforeIntensity: emotions.length === 0 ? null : value.emotionBeforeIntensity,
    });
  }

  return (
    <>
      <Form.Item
        label="Confluences"
        htmlFor={`${idPrefix}-confluences`}
        validateStatus={status('confluences')}
        help={errors.confluences}
        extra={`Pick from the setup's list or type your own (at most ${PLAN_LIMITS.confluencesMax}).`}
      >
        <Select
          id={`${idPrefix}-confluences`}
          mode="tags"
          value={value.confluences}
          onChange={(items: string[]) => set('confluences', withoutRepeats(items))}
          options={suggestions.map((item) => ({ value: item, label: item }))}
          maxCount={PLAN_LIMITS.confluencesMax}
          placeholder="Pick or type a confluence"
          aria-invalid={!!errors.confluences}
          notFoundContent={null}
        />
      </Form.Item>
      {TEXTS.map(({ name, label, extra }) => (
        <Form.Item
          key={name}
          label={label}
          htmlFor={`${idPrefix}-${name}`}
          validateStatus={status(name)}
          help={errors[name]}
          extra={extra}
        >
          <Input.TextArea
            id={`${idPrefix}-${name}`}
            value={value[name]}
            onChange={(e) => set(name, e.target.value)}
            autoSize={{ minRows: 2, maxRows: 8 }}
            maxLength={PLAN_LIMITS.textMax}
            aria-invalid={!!errors[name]}
          />
        </Form.Item>
      ))}
      <Row gutter={16}>
        <Col xs={24} md={12}>
          <Form.Item
            label="Confidence"
            validateStatus={status('confidence')}
            help={errors.confidence}
            extra="1 is a guess, 5 is a textbook trade."
          >
            <Space wrap>
              <Radio.Group
                aria-label="Confidence"
                optionType="button"
                options={SCALE}
                value={value.confidence}
                onChange={(e) => set('confidence', e.target.value as number)}
              />
              {value.confidence !== null && (
                <Button type="link" onClick={() => set('confidence', null)}>
                  Clear
                </Button>
              )}
            </Space>
          </Form.Item>
        </Col>
      </Row>
      <Form.Item
        label="Emotions before the trade"
        validateStatus={status('emotionsBefore')}
        help={errors.emotionsBefore}
      >
        <Space wrap role="group" aria-label="Emotions before the trade">
          {EMOTIONS.map((emotion) => {
            const selected = value.emotionsBefore.includes(emotion);
            return (
              <Button
                key={emotion}
                size="small"
                shape="round"
                type={selected ? 'primary' : 'default'}
                aria-pressed={selected}
                onClick={() => toggleEmotion(emotion)}
              >
                {EMOTION_LABELS[emotion]}
              </Button>
            );
          })}
        </Space>
      </Form.Item>
      <Form.Item
        label="Intensity"
        validateStatus={status('emotionBeforeIntensity')}
        help={errors.emotionBeforeIntensity}
        extra={value.emotionsBefore.length === 0 ? 'Choose an emotion first.' : '1 is faint, 5 is overwhelming.'}
      >
        <Radio.Group
          aria-label="Intensity"
          optionType="button"
          options={SCALE}
          disabled={value.emotionsBefore.length === 0}
          value={value.emotionBeforeIntensity}
          onChange={(e) => set('emotionBeforeIntensity', e.target.value as number)}
        />
      </Form.Item>
      {checklistSlot}
    </>
  );
}
