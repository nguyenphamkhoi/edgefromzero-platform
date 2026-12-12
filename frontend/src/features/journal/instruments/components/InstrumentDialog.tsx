import { Alert, Form, Input, InputNumber, Modal } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateInstrument, useUpdateInstrument } from '../api';
import {
  EMPTY_INSTRUMENT,
  instrumentSchema,
  toFormValues,
  toRequest,
  type InstrumentFormData,
  type InstrumentFormValues,
} from '../schemas';
import type { Instrument } from '../types';

interface InstrumentDialogProps {
  /** The Instrument to edit; `null` to add one. */
  instrument: Instrument | null;
  onClose: () => void;
}

const FIELDS = ['symbol', 'contractSize', 'tickSize', 'tickValue', 'digits', 'quoteCurrency'] as const;
type Field = (typeof FIELDS)[number];
const isField = (name: string): name is Field => (FIELDS as readonly string[]).includes(name);

/** The text fields of the form, each with its label and help. */
const TEXT_FIELDS: { name: Exclude<Field, 'digits'>; label: string; extra?: string }[] = [
  { name: 'symbol', label: 'Symbol', extra: 'As your broker names it, such as XAUUSD or GER40.cash.' },
  { name: 'contractSize', label: 'Contract size', extra: 'Units in one lot.' },
  { name: 'tickSize', label: 'Tick size', extra: 'The smallest price step.' },
  { name: 'tickValue', label: 'Tick value', extra: 'What one tick is worth for one lot, in the account currency.' },
  { name: 'quoteCurrency', label: 'Quote currency' },
];

/** JRN-01: add or edit an Instrument. */
export function InstrumentDialog({ instrument, onClose }: InstrumentDialogProps) {
  const create = useCreateInstrument();
  const update = useUpdateInstrument(instrument?.id ?? '');
  const save = instrument ? update : create;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<InstrumentFormValues, unknown, InstrumentFormData>({
    resolver: zodResolver(instrumentSchema),
    defaultValues: instrument ? toFormValues(instrument) : EMPTY_INSTRUMENT,
  });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: InstrumentFormData) {
    const request = toRequest(values);
    if (instrument) {
      update.mutate({ ...request, version: instrument.version }, { onSuccess: onClose, onError: showFieldErrors });
    } else {
      create.mutate(request, { onSuccess: onClose, onError: showFieldErrors });
    }
  }

  return (
    <Modal
      title={instrument ? 'Edit instrument' : 'New instrument'}
      open
      okText={instrument ? 'Save' : 'Create'}
      cancelText="Cancel"
      okButtonProps={{ loading: save.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {save.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={save.error instanceof ApiError ? save.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        {TEXT_FIELDS.map(({ name, label, extra }) => (
          <Controller
            key={name}
            name={name}
            control={control}
            render={({ field }) => (
              <Form.Item
                label={label}
                htmlFor={`instrument-${name}`}
                validateStatus={errors[name] ? 'error' : ''}
                help={errors[name]?.message}
                extra={extra}
              >
                <Input {...field} id={`instrument-${name}`} aria-invalid={!!errors[name]} />
              </Form.Item>
            )}
          />
        ))}
        <Controller
          name="digits"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Digits"
              htmlFor="instrument-digits"
              validateStatus={errors.digits ? 'error' : ''}
              help={errors.digits?.message}
              extra="Decimals of the price, 0 to 8."
            >
              <InputNumber
                id="instrument-digits"
                value={field.value}
                onChange={(value) => field.onChange(value)}
                onBlur={field.onBlur}
                aria-invalid={!!errors.digits}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
