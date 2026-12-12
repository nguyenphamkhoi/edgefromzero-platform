import { Alert, Form, Input, Modal, Typography } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { ReadFromImages } from '../../images/components/ReadFromImages';
import { ReadMark } from '../../images/components/ReadMark';
import { readingFills } from '../../images/reading';
import type { ChartReadingFields } from '../../images/types';
import { useReadMarks } from '../../images/useReadMarks';
import { useOpenTrade } from '../api';
import { openSchema, toOpenFormValues, toOpenRequest, type OpenFormValues } from '../schemas';
import type { Trade } from '../types';

interface OpenTradeDialogProps {
  trade: Trade;
  timeZone: string;
  onClose: () => void;
}

const FIELDS: { name: keyof OpenFormValues; label: string; type?: 'datetime-local' }[] = [
  { name: 'openedAt', label: 'Opened at', type: 'datetime-local' },
  { name: 'entryPrice', label: 'Entry price' },
  { name: 'size', label: 'Size' },
  { name: 'initialSl', label: 'Initial stop loss (optional)' },
  { name: 'initialTp', label: 'Initial take profit (optional)' },
];

/**
 * JRN-02: a planned Trade is taken; the plan's levels are the start of the opening. JRN-07: a screenshot of the Trade can
 * fill the empty fields (the time, often), each marked until confirmed; the Trade is not opened while a mark waits.
 */
export function OpenTradeDialog({ trade, timeZone, onClose }: OpenTradeDialogProps) {
  const open = useOpenTrade(trade.id);
  const {
    control,
    handleSubmit,
    getValues,
    setValue,
    formState: { errors },
  } = useForm<OpenFormValues>({ resolver: zodResolver(openSchema), defaultValues: toOpenFormValues(trade) });
  const reads = useReadMarks<keyof OpenFormValues>();

  function applyReading(fields: ChartReadingFields): number {
    const fills = readingFills<keyof OpenFormValues>(
      fields,
      { time: 'openedAt', entry: 'entryPrice', stopLoss: 'initialSl', takeProfit: 'initialTp' },
      (name) => getValues(name).trim() === '',
      { timeZone, instruments: [] },
    );
    for (const fill of fills) setValue(fill.field, fill.value, { shouldDirty: true });
    reads.add(fills);
    return fills.length;
  }

  function submit(values: OpenFormValues) {
    if (reads.unconfirmed > 0) return;
    open.mutate(toOpenRequest(values, timeZone, trade.version), { onSuccess: onClose });
  }

  return (
    <Modal
      title="Open trade"
      open
      okText="Open"
      cancelText="Cancel"
      okButtonProps={{ loading: open.isPending, disabled: reads.unconfirmed > 0 }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {open.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={open.error instanceof ApiError ? open.error.message : errorMessage(undefined)}
            description={
              open.error instanceof ApiError && open.error.code === 'TRADE_PLAN_REQUIRED' ? (
                <Link to={`/journal/trades/${trade.id}?tab=plan`} onClick={onClose}>
                  Write the plan
                </Link>
              ) : undefined
            }
            style={{ marginBottom: 16 }}
          />
        )}
        <ReadFromImages tradeId={trade.id} onRead={applyReading} />
        {reads.unconfirmed > 0 && (
          <Typography.Paragraph type="secondary">
            Confirm the values read from the image to open the trade.
          </Typography.Paragraph>
        )}
        {FIELDS.map(({ name, label, type }) => (
          <Controller
            key={name}
            name={name}
            control={control}
            render={({ field }) => (
              <Form.Item
                label={label}
                htmlFor={`open-${name}`}
                validateStatus={errors[name] ? 'error' : ''}
                help={errors[name]?.message}
                extra={<ReadMark read={reads.marks[name]} label={label} onConfirm={() => reads.confirm(name)} />}
              >
                <Input
                  {...field}
                  onChange={(event) => {
                    field.onChange(event);
                    reads.confirm(name);
                  }}
                  id={`open-${name}`}
                  type={type}
                  inputMode={type ? undefined : 'decimal'}
                  aria-invalid={!!errors[name]}
                />
              </Form.Item>
            )}
          />
        ))}
      </Form>
    </Modal>
  );
}
