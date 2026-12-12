import { Divider, Spin, Typography } from 'antd';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { PreTradeChecklist } from '../../checklist/components/PreTradeChecklist';
import { answersForSetup } from '../../checklist/schemas';
import { PlanFields } from '../../plan/components/PlanFields';
import {
  emptyPlan,
  isEmptyPlan,
  planErrorsOf,
  planFieldOf,
  toPlanFields,
  type PlanErrors,
  type PlanFormValues,
} from '../../plan/schemas';
import { useSetup } from '../../setups/api';
import { useCreateTrade, useTimeZone } from '../api';
import { TradeForm } from '../components/TradeForm';
import { emptyTrade, toCreateRequest, type TradeFormValues } from '../schemas';

interface NewTradePlanProps {
  setupId: string;
  value: PlanFormValues;
  onChange: (next: PlanFormValues) => void;
  errors: PlanErrors;
}

/** JRN-05: the optional Plan of a Trade created as open, sent with it (needed when "Require plan" is on). */
function NewTradePlan({ setupId, value, onChange, errors }: NewTradePlanProps) {
  const setup = useSetup(setupId === '' ? undefined : setupId);
  return (
    <>
      <Divider titlePlacement="start">Reason for the trade (optional)</Divider>
      <Typography.Paragraph type="secondary">
        The trade&apos;s plan. If your settings require a plan, an open trade needs a thesis, an invalidation and a
        confidence.
      </Typography.Paragraph>
      <PlanFields
        idPrefix="new-plan"
        value={value}
        onChange={onChange}
        errors={errors}
        suggestions={setupId === '' ? [] : (setup.data?.confluences ?? [])}
        checklistSlot={
          <PreTradeChecklist
            idPrefix="new-plan"
            setupId={setupId}
            value={value.checklist}
            onChange={(checklist) => onChange({ ...value, checklist })}
            error={errors.checklist}
          />
        }
      />
    </>
  );
}

/** The `plan.*` field errors of a refused Trade, as the plan's fields show them. */
function serverPlanErrors(error: unknown): PlanErrors {
  const errors: PlanErrors = {};
  if (!(error instanceof ApiError)) return errors;
  for (const issue of error.fieldErrors) {
    const field = issue.field.startsWith('plan.') ? planFieldOf(issue.field) : undefined;
    if (field && errors[field] === undefined) errors[field] = issue.message;
  }
  return errors;
}

/** JRN-02: `/journal/trades/new`, a Trade by hand at the stage the member picks; times in the profile's zone. */
export function NewTradePage() {
  usePageTitle('New trade');
  const navigate = useNavigate();
  const { timeZone, loading } = useTimeZone();
  const create = useCreateTrade();
  const [plan, setPlan] = useState<PlanFormValues>(emptyPlan);
  const [planErrors, setPlanErrors] = useState<PlanErrors>({});

  function submit(values: TradeFormValues) {
    const sent = { ...plan, checklist: answersForSetup(plan.checklist, values.setupId) };
    const withPlan = values.stage === 'OPEN' && !isEmptyPlan(sent);
    const errors = withPlan ? planErrorsOf(sent) : {};
    setPlanErrors(errors);
    if (Object.keys(errors).length > 0) return;
    create.mutate(
      { ...toCreateRequest(values, timeZone), plan: withPlan ? toPlanFields(sent) : null },
      {
        onSuccess: (trade) => navigate(`/journal/trades/${trade.id}`),
        onError: (error) => setPlanErrors(serverPlanErrors(error)),
      },
    );
  }

  return (
    <>
      <Typography.Title level={2}>New trade</Typography.Title>
      {loading ? (
        <Spin />
      ) : (
        <TradeForm
          mode="create"
          defaultValues={emptyTrade()}
          submitText="Save trade"
          pending={create.isPending}
          error={create.error}
          onSubmit={submit}
          onCancel={() => navigate('/journal/trades')}
          planSection={(stage, setupId) =>
            stage === 'OPEN' ? (
              <NewTradePlan setupId={setupId} value={plan} onChange={setPlan} errors={planErrors} />
            ) : null
          }
        />
      )}
    </>
  );
}
