import { Alert, Button, Form, List, Select, Space, Spin, Tag, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useSetup } from '../../setups/api';
import { useActiveSetups } from '../../trades/api';
import type { Trade } from '../../trades/types';
import { useSaveTradePlan, useTradePlan } from '../api';
import {
  planFieldOf,
  planSchema,
  toPlanFormValues,
  toSaveRequest,
  type PlanErrors,
  type PlanField,
  type PlanFormValues,
} from '../schemas';
import { ANSWER_LABELS, type TradePlan } from '../types';
import { PlanFields } from './PlanFields';

const formSchema = z.object({ setupId: z.string(), plan: planSchema });
type FormValues = z.input<typeof formSchema>;

const PLAN_FIELDS: readonly PlanField[] = [
  'thesis',
  'confluences',
  'htfContext',
  'rationale',
  'invalidation',
  'confidence',
  'emotionsBefore',
  'emotionBeforeIntensity',
  'checklist',
];

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/** The stored Pre-trade checklist answers with the items' texts at the time (JRN-12 makes them editable here). */
function StoredChecklist({ answers }: { answers: PlanFormValues['checklist'] }) {
  if (answers.length === 0) return null;
  return (
    <Form.Item label="Pre-trade checklist">
      <List
        size="small"
        bordered
        dataSource={answers}
        renderItem={(answer) => (
          <List.Item key={answer.itemKey} extra={<Tag>{ANSWER_LABELS[answer.answer]}</Tag>}>
            {answer.itemText}
          </List.Item>
        )}
      />
    </Form.Item>
  );
}

function PlanEditor({ trade, plan }: { trade: Trade; plan: TradePlan }) {
  const save = useSaveTradePlan(trade.id);
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(formSchema),
    defaultValues: { setupId: plan.setupId ?? '', plan: toPlanFormValues(plan) },
  });
  const setupId = useWatch({ control, name: 'setupId' });
  const active = useActiveSetups();
  const chosen = useSetup(setupId === '' ? undefined : setupId);

  useEffect(() => {
    if (!(save.error instanceof ApiError)) return;
    for (const issue of save.error.fieldErrors) {
      const field = planFieldOf(issue.field);
      if (field) setError(`plan.${field}`, { message: issue.message });
    }
  }, [save.error, setError]);

  const planErrors: PlanErrors = {};
  for (const field of PLAN_FIELDS) {
    const message = errors.plan?.[field]?.message;
    if (message) planErrors[field] = message;
  }
  const activeItems = active.data?.items ?? [];
  const setupOptions = [
    { value: '', label: 'No setup' },
    ...activeItems.map((setup) => ({ value: setup.id, label: setup.name })),
    ...(chosen.data && !activeItems.some((setup) => setup.id === chosen.data.id)
      ? [{ value: chosen.data.id, label: `${chosen.data.name} (retired)` }]
      : []),
  ];

  function submit(values: FormValues) {
    save.mutate(toSaveRequest(values.plan, values.setupId));
  }

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)} style={{ maxWidth: 760 }}>
      <Space style={{ marginBottom: 16 }} wrap>
        {plan.complete ? <Tag color="green">Complete plan</Tag> : <Tag>Incomplete plan</Tag>}
        <Typography.Text type="secondary">
          A complete plan has a thesis, an invalidation and a confidence.
        </Typography.Text>
      </Space>
      {save.error !== null && (
        <Alert type="error" role="alert" showIcon title={problem(save.error)} style={{ marginBottom: 16 }} />
      )}
      {save.isSuccess && (
        <Alert type="success" role="status" showIcon title="Plan saved." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="setupId"
        control={control}
        render={({ field }) => (
          <Form.Item label="Setup" htmlFor="plan-setup" extra="The plan's setup is the trade's setup.">
            <Select
              id="plan-setup"
              value={field.value}
              onChange={(value: string) => field.onChange(value)}
              onBlur={field.onBlur}
              options={setupOptions}
              loading={active.isPending}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="plan"
        control={control}
        render={({ field }) => (
          <PlanFields
            idPrefix="plan"
            value={field.value}
            onChange={field.onChange}
            errors={planErrors}
            suggestions={setupId === '' ? [] : (chosen.data?.confluences ?? [])}
            checklistSlot={<StoredChecklist answers={field.value.checklist} />}
          />
        )}
      />
      <Button type="primary" htmlType="submit" loading={save.isPending}>
        Save plan
      </Button>
    </Form>
  );
}

/** JRN-05: the Plan tab of a Trade, written in every status (also after the fact). */
export function PlanForm({ trade }: { trade: Trade }) {
  const plan = useTradePlan(trade.id);
  if (plan.error) return <Alert type="error" role="alert" showIcon title={problem(plan.error)} />;
  if (plan.isPending) return <Spin />;
  return <PlanEditor trade={trade} plan={plan.data} />;
}
