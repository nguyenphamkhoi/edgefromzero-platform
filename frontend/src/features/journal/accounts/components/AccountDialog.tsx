import { Alert, Form, Input, Modal, Radio, Select } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateTradingAccount, useUpdateTradingAccount } from '../api';
import {
  accountSchema,
  EMPTY_ACCOUNT,
  LIMITS,
  offsetValues,
  toFormValues,
  toRequest,
  type AccountFormData,
  type AccountFormValues,
} from '../schemas';
import {
  formatOffset,
  KIND_LABELS,
  PLATFORM_LABELS,
  type AccountKind,
  type Platform,
  type TradingAccount,
} from '../types';

interface AccountDialogProps {
  /** The account to edit; `null` to create one. */
  account: TradingAccount | null;
  onClose: () => void;
}

const FIELDS = ['name', 'broker', 'platform', 'kind', 'currency', 'serverUtcOffsetMinutes', 'startingBalance'] as const;
type Field = (typeof FIELDS)[number];
const isField = (name: string): name is Field => (FIELDS as readonly string[]).includes(name);

const OFFSET_OPTIONS = offsetValues().map((value) => ({ value, label: formatOffset(value) }));

/** JRN-01: create or edit a Trading account. An edit keeps the account's archived flag. */
export function AccountDialog({ account, onClose }: AccountDialogProps) {
  const create = useCreateTradingAccount();
  const update = useUpdateTradingAccount();
  const save = account ? update : create;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<AccountFormValues, unknown, AccountFormData>({
    resolver: zodResolver(accountSchema),
    defaultValues: account ? toFormValues(account) : EMPTY_ACCOUNT,
  });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: AccountFormData) {
    const request = toRequest(values);
    if (account) {
      update.mutate(
        { id: account.id, request: { ...request, archived: account.archived, version: account.version } },
        { onSuccess: onClose, onError: showFieldErrors },
      );
    } else {
      create.mutate(request, { onSuccess: onClose, onError: showFieldErrors });
    }
  }

  return (
    <Modal
      title={account ? 'Edit account' : 'New account'}
      open
      okText={account ? 'Save' : 'Create'}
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
        <Controller
          name="name"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Name"
              htmlFor="account-name"
              validateStatus={errors.name ? 'error' : ''}
              help={errors.name?.message}
            >
              <Input
                {...field}
                id="account-name"
                count={{ show: true, max: LIMITS.nameMax }}
                aria-invalid={!!errors.name}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="broker"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Broker (optional)"
              htmlFor="account-broker"
              validateStatus={errors.broker ? 'error' : ''}
              help={errors.broker?.message}
            >
              <Input {...field} id="account-broker" aria-invalid={!!errors.broker} />
            </Form.Item>
          )}
        />
        <Controller
          name="platform"
          control={control}
          render={({ field }) => (
            <Form.Item label="Platform">
              <Radio.Group
                aria-label="Platform"
                value={field.value}
                onChange={(e) => field.onChange(e.target.value as Platform)}
                options={(Object.keys(PLATFORM_LABELS) as Platform[]).map((value) => ({
                  value,
                  label: PLATFORM_LABELS[value],
                }))}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="kind"
          control={control}
          render={({ field }) => (
            <Form.Item label="Kind">
              <Radio.Group
                aria-label="Kind"
                value={field.value}
                onChange={(e) => field.onChange(e.target.value as AccountKind)}
                options={(Object.keys(KIND_LABELS) as AccountKind[]).map((value) => ({
                  value,
                  label: KIND_LABELS[value],
                }))}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="currency"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Currency"
              htmlFor="account-currency"
              validateStatus={errors.currency ? 'error' : ''}
              help={errors.currency?.message}
              extra="The currency of the account's balance, such as USD or EUR."
            >
              <Input {...field} id="account-currency" maxLength={3} aria-invalid={!!errors.currency} />
            </Form.Item>
          )}
        />
        <Controller
          name="serverUtcOffsetMinutes"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Server UTC offset"
              htmlFor="account-offset"
              validateStatus={errors.serverUtcOffsetMinutes ? 'error' : ''}
              help={errors.serverUtcOffsetMinutes?.message}
              extra="How far the broker server's clock is from UTC; an import uses it to convert the report's times."
            >
              <Select
                id="account-offset"
                value={field.value}
                onChange={(value: number) => field.onChange(value)}
                onBlur={field.onBlur}
                options={OFFSET_OPTIONS}
                aria-invalid={!!errors.serverUtcOffsetMinutes}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="startingBalance"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Starting balance"
              htmlFor="account-balance"
              validateStatus={errors.startingBalance ? 'error' : ''}
              help={errors.startingBalance?.message}
            >
              <Input
                {...field}
                id="account-balance"
                inputMode="decimal"
                placeholder="10000.00"
                aria-invalid={!!errors.startingBalance}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
