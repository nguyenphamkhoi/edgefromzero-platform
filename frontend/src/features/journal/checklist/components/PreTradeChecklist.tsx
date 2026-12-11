import { Alert, Button, Form, List, Radio, Space, Spin, Tag, Typography } from 'antd';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { ANSWER_LABELS } from '../../plan/types';
import { useChecklist } from '../api';
import { answersForSetup, withAnswer } from '../schemas';
import { ANSWERS, type ChecklistAnswerValue } from '../types';

const OPTIONS = ANSWERS.map((answer) => ({ value: answer, label: ANSWER_LABELS[answer] }));

interface PreTradeChecklistProps {
  /** Prefix of the ids, so two forms on a page do not clash. */
  idPrefix: string;
  /** The chosen Setup (`''`: none, only the "avoid" items). */
  setupId: string;
  value: readonly ChecklistAnswerValue[];
  onChange: (next: ChecklistAnswerValue[]) => void;
  error?: string | undefined;
}

/**
 * JRN-12: the Pre-trade checklist of a Plan, loaded for the chosen Setup and loaded again when it changes: Yes / No / N/A
 * per item (a No blocks nothing). Answers stay for items whose key is still listed; stored answers whose item is gone
 * show with the text they were given and are kept. The Rule answers of another Setup are not shown (nor sent).
 */
export function PreTradeChecklist({ idPrefix, setupId, value, onChange, error }: PreTradeChecklistProps) {
  const checklist = useChecklist(setupId);
  const items = checklist.data?.items ?? [];
  const answers = answersForSetup(value, setupId);
  const byKey = new Map(answers.map((answer) => [answer.itemKey, answer]));
  const listed = new Set(items.map((item) => item.itemKey));
  const earlier = answers.filter((answer) => !listed.has(answer.itemKey));

  let body;
  if (checklist.isPending) {
    body = <Spin />;
  } else if (checklist.error) {
    body = (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={checklist.error instanceof ApiError ? checklist.error.message : errorMessage(undefined)}
      />
    );
  } else if (items.length === 0) {
    body = (
      <Typography.Text type="secondary">
        No items yet: add rules to the setup, or mark mistakes on your closed trades.
      </Typography.Text>
    );
  } else {
    body = (
      <List
        size="small"
        bordered
        dataSource={items}
        renderItem={(item, index) => {
          const stored = byKey.get(item.itemKey);
          return (
            <List.Item key={item.itemKey}>
              <Space orientation="vertical" size={4} style={{ width: '100%' }}>
                <Typography.Text id={`${idPrefix}-checklist-${index}`}>{item.text}</Typography.Text>
                {stored && stored.itemText !== item.text && (
                  <Typography.Text type="secondary">Answered as: {stored.itemText}</Typography.Text>
                )}
                <Space wrap>
                  <Radio.Group
                    aria-labelledby={`${idPrefix}-checklist-${index}`}
                    optionType="button"
                    size="small"
                    options={OPTIONS}
                    value={stored?.answer ?? null}
                    onChange={(e) =>
                      onChange(withAnswer(value, items, item, e.target.value as ChecklistAnswerValue['answer']))
                    }
                  />
                  {stored && (
                    <Button type="link" size="small" onClick={() => onChange(withAnswer(value, items, item, null))}>
                      Clear
                    </Button>
                  )}
                </Space>
              </Space>
            </List.Item>
          );
        }}
      />
    );
  }

  return (
    <Form.Item
      label="Pre-trade checklist"
      validateStatus={error ? 'error' : ''}
      help={error}
      extra="Your setup's rules, then your most frequent mistakes of your last 30 closed trades. A No blocks nothing."
    >
      {body}
      {earlier.length > 0 && (
        <List
          style={{ marginTop: 12 }}
          size="small"
          header={<Typography.Text type="secondary">Earlier answers</Typography.Text>}
          dataSource={earlier}
          renderItem={(answer) => (
            <List.Item key={answer.itemKey} extra={<Tag>{ANSWER_LABELS[answer.answer]}</Tag>}>
              {answer.itemText}
            </List.Item>
          )}
        />
      )}
    </Form.Item>
  );
}
