import { Alert, Form, Input, Modal } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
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

/** JRN-02: a planned Trade is taken; the plan's levels are the start of the opening. */
export function OpenTradeDialog({ trade, timeZone, onClose }: OpenTradeDialogProps) {
  const open = useOpenTrade(trade.id);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<OpenFormValues>({ resolver: zodResolver(openSchema), defaultValues: toOpenFormValues(trade) });

  function submit(values: OpenFormValues) {
    open.mutate(toOpenRequest(values, timeZone, trade.version), { onSuccess: onClose });
  }

  return (
    <Modal
      title="Open trade"
      open
      okText="Open"
      cancelText="Cancel"
      okButtonProps={{ loading: open.isPending }}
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
              >
                <Input
                  {...field}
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
