import { Alert, Button, Space, Spin, Typography } from 'antd';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { z } from 'zod';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useMistakes, useReplaceTradeMistakes, useTradeMistakes } from '../api';
import {
  pickerMistakes,
  toChoices,
  toReplaceRequest,
  tradeMistakesSchema,
  type PickerMistake,
  type TradeMistakeChoice,
} from '../schemas';
import { TradeMistakesField } from './TradeMistakesField';

const formSchema = z.object({ mistakes: tradeMistakesSchema });
type FormValues = z.input<typeof formSchema>;
type FormData = z.output<typeof formSchema>;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

function MistakesForm({
  tradeId,
  stored,
  mistakes,
}: {
  tradeId: string;
  stored: TradeMistakeChoice[];
  mistakes: PickerMistake[];
}) {
  const save = useReplaceTradeMistakes(tradeId);
  const [saved, setSaved] = useState(false);
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues, unknown, FormData>({
    resolver: zodResolver(formSchema),
    defaultValues: { mistakes: stored },
  });

  function submit(values: FormData) {
    setSaved(false);
    save.mutate(toReplaceRequest(values.mistakes), {
      onSuccess: (result) => {
        reset({ mistakes: toChoices(result) });
        setSaved(true);
      },
    });
  }

  return (
    <form noValidate aria-label="Mistakes on this trade" onSubmit={(event) => void handleSubmit(submit)(event)}>
      {save.error && (
        <Alert type="error" role="alert" showIcon title={problem(save.error)} style={{ marginBottom: 16 }} />
      )}
      {errors.mistakes?.message && (
        <Alert type="error" role="alert" showIcon title={errors.mistakes.message} style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="mistakes"
        control={control}
        render={({ field }) => {
          const costErrors: Record<string, string | undefined> = {};
          field.value.forEach((choice, index) => {
            costErrors[choice.mistakeId] = errors.mistakes?.[index]?.costR?.message;
          });
          return (
            <TradeMistakesField
              value={field.value}
              onChange={(next) => {
                setSaved(false);
                field.onChange(next);
              }}
              mistakes={mistakes}
              costErrors={costErrors}
              disabled={save.isPending}
            />
          );
        }}
      />
      <Space style={{ marginTop: 16 }}>
        <Button type="primary" htmlType="submit" loading={save.isPending}>
          Save mistakes
        </Button>
        {saved && <Typography.Text type="success">Saved.</Typography.Text>}
      </Space>
    </form>
  );
}

/**
 * JRN-09: the Mistakes made on the Trade, on the trade page until JRN-08 moves `TradeMistakesField` into the review
 * form. Loads the Trade's Mistakes and the active list, then saves the whole set at once.
 */
export function TradeMistakesPanel({ tradeId }: { tradeId: string }) {
  const stored = useTradeMistakes(tradeId);
  const active = useMistakes(false);

  if (stored.error || active.error) {
    return <Alert type="error" role="alert" showIcon title={problem(stored.error ?? active.error)} />;
  }
  if (!stored.data || !active.data) return <Spin />;

  return (
    <>
      <Typography.Paragraph type="secondary">
        Mark what went wrong and, if you can, what it cost in R. Edit the list itself on the{' '}
        <Link to="/journal/mistakes">Mistakes</Link> page.
      </Typography.Paragraph>
      <MistakesForm
        tradeId={tradeId}
        stored={toChoices(stored.data)}
        mistakes={pickerMistakes(active.data, stored.data)}
      />
    </>
  );
}
