import { Alert, Button, Form, Input, Space } from 'antd';
import { Controller, useFieldArray, useFormState, type Control } from 'react-hook-form';
import type { SettingsFormData, SettingsFormValues } from '../schemas';

const MAX_LINKS = 8;

interface SocialLinksFieldProps {
  control: Control<SettingsFormValues, unknown, SettingsFormData>;
}

/** ADM-05: up to 8 social links, each a name and an https address. */
export function SocialLinksField({ control }: SocialLinksFieldProps) {
  const { fields, append, remove } = useFieldArray({ control, name: 'site.socialLinks' });
  const { errors } = useFormState({ control, name: 'site.socialLinks' });
  const listError = errors.site?.socialLinks?.message ?? errors.site?.socialLinks?.root?.message;

  return (
    <div>
      {listError && <Alert type="error" showIcon title={listError} style={{ marginBottom: 8 }} />}
      {fields.map((item, index) => (
        <Space key={item.id} align="start" wrap style={{ display: 'flex', marginBottom: 8 }}>
          <Controller
            name={`site.socialLinks.${index}.name`}
            control={control}
            render={({ field, fieldState }) => (
              <Form.Item
                style={{ marginBottom: 0 }}
                validateStatus={fieldState.error ? 'error' : ''}
                help={fieldState.error?.message}
              >
                <Input
                  {...field}
                  aria-label={`Link ${index + 1} name`}
                  placeholder="Name"
                  aria-invalid={!!fieldState.error}
                />
              </Form.Item>
            )}
          />
          <Controller
            name={`site.socialLinks.${index}.url`}
            control={control}
            render={({ field, fieldState }) => (
              <Form.Item
                style={{ marginBottom: 0 }}
                validateStatus={fieldState.error ? 'error' : ''}
                help={fieldState.error?.message}
              >
                <Input
                  {...field}
                  aria-label={`Link ${index + 1} address`}
                  placeholder="https://"
                  style={{ width: 320 }}
                  aria-invalid={!!fieldState.error}
                />
              </Form.Item>
            )}
          />
          <Button aria-label={`Remove link ${index + 1}`} onClick={() => remove(index)}>
            Remove
          </Button>
        </Space>
      ))}
      <Button disabled={fields.length >= MAX_LINKS} onClick={() => append({ name: '', url: '' })}>
        Add link
      </Button>
    </div>
  );
}
