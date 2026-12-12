import { Button, Form, Input, InputNumber, Space, Switch } from 'antd';
import { Controller, type Control } from 'react-hook-form';
import { describeDefault, type SettingMeta, type SettingsFormData, type SettingsFormValues } from '../schemas';
import type { SettingView } from '../types';
import { SocialLinksField } from './SocialLinksField';

interface SettingFieldProps {
  meta: SettingMeta;
  setting: SettingView | undefined;
  control: Control<SettingsFormValues, unknown, SettingsFormData>;
  resetting: boolean;
  onReset: (meta: SettingMeta) => void;
}

const fieldId = (key: string) => `setting-${key.replaceAll('.', '-')}`;

/** ADM-05: one setting with its default and, when it differs from the default, a "Reset to default" button. */
export function SettingField({ meta, setting, control, resetting, onReset }: SettingFieldProps) {
  const id = fieldId(meta.key);
  const stored = setting?.updatedAt !== null && setting?.updatedAt !== undefined;
  const extra = (
    <Space wrap size={4}>
      {meta.help && <span>{meta.help}</span>}
      {meta.kind === 'limit' && <span>Empty: no limit.</span>}
      {setting && <span>Default: {describeDefault(meta.kind, setting.defaultValue)}.</span>}
      {stored && (
        <Button
          type="link"
          size="small"
          loading={resetting}
          aria-label={`Reset ${meta.label} to default`}
          onClick={() => onReset(meta)}
        >
          Reset to default
        </Button>
      )}
    </Space>
  );

  if (meta.kind === 'links') {
    return (
      <Form.Item label={meta.label} extra={extra}>
        <SocialLinksField control={control} />
      </Form.Item>
    );
  }

  return (
    <Controller
      name={meta.key}
      control={control}
      render={({ field, fieldState }) => (
        <Form.Item
          label={meta.label}
          htmlFor={id}
          validateStatus={fieldState.error ? 'error' : ''}
          help={fieldState.error?.message}
          extra={extra}
        >
          {meta.kind === 'text' && (
            <Input
              id={id}
              name={field.name}
              ref={field.ref}
              value={field.value as string}
              onChange={field.onChange}
              onBlur={field.onBlur}
              count={meta.max ? { show: true, max: meta.max } : undefined}
              aria-invalid={!!fieldState.error}
            />
          )}
          {meta.kind === 'flag' && (
            <Switch id={id} checked={field.value as boolean} onChange={(checked) => field.onChange(checked)} />
          )}
          {(meta.kind === 'count' || meta.kind === 'limit') && (
            <InputNumber
              id={id}
              value={field.value as number | null}
              onChange={(value) => field.onChange(value)}
              onBlur={field.onBlur}
              placeholder={meta.kind === 'limit' ? 'No limit' : undefined}
              style={{ width: 200 }}
              aria-invalid={!!fieldState.error}
            />
          )}
        </Form.Item>
      )}
    />
  );
}
