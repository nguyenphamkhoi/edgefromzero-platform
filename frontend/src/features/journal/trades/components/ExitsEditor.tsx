import { Alert, Button, Form, Input, Space, Typography } from 'antd';
import type { FieldErrors } from 'react-hook-form';
import { EMPTY_EXIT, exitsTotal, formatUnits, LIMITS, sizeUnits, type ExitFormValues } from '../schemas';

const SIZE = /^\d{1,10}(\.\d{1,4})?$/;

interface ExitsEditorProps {
  value: ExitFormValues[];
  onChange: (exits: ExitFormValues[]) => void;
  /** The Trade's size as typed; the exits may not add up to more. */
  size: string;
  errors?: FieldErrors<{ exits: ExitFormValues[] }>['exits'];
}

/**
 * JRN-02: the Exits of a Trade, one row each (time in the profile's zone, price, size, result). "Add partial exit" adds a
 * row for the size still open; the running total shows when the exits go past the Trade's size, which the form refuses.
 * A blank result is computed from the Instrument's tick value.
 */
export function ExitsEditor({ value, onChange, size, errors }: ExitsEditorProps) {
  const sizeKnown = SIZE.test(size.trim()) && sizeUnits(size) > 0n;
  const total = exitsTotal(value);
  const remaining = sizeKnown ? sizeUnits(size) - total : 0n;
  const over = sizeKnown && remaining < 0n;

  function change(index: number, field: keyof ExitFormValues, next: string) {
    onChange(value.map((exit, at) => (at === index ? { ...exit, [field]: next } : exit)));
  }

  function add() {
    onChange([...value, { ...EMPTY_EXIT, size: remaining > 0n ? formatUnits(remaining) : '' }]);
  }

  const rootError = errors?.root?.message ?? errors?.message;

  return (
    <Form.Item label="Exits" extra="Leave a result blank to compute it from the instrument's tick value.">
      <Space direction="vertical" style={{ width: '100%' }}>
        {value.map((exit, index) => {
          const rowErrors = errors?.[index];
          const label = `Exit ${index + 1}`;
          return (
            <Space key={index} align="start" wrap>
              <Form.Item
                label={`${label} time`}
                htmlFor={`exit-${index}-time`}
                validateStatus={rowErrors?.exitedAt ? 'error' : ''}
                help={rowErrors?.exitedAt?.message}
              >
                <Input
                  id={`exit-${index}-time`}
                  type="datetime-local"
                  value={exit.exitedAt}
                  onChange={(e) => change(index, 'exitedAt', e.target.value)}
                  aria-invalid={!!rowErrors?.exitedAt}
                />
              </Form.Item>
              <Form.Item
                label={`${label} price`}
                htmlFor={`exit-${index}-price`}
                validateStatus={rowErrors?.price ? 'error' : ''}
                help={rowErrors?.price?.message}
              >
                <Input
                  id={`exit-${index}-price`}
                  inputMode="decimal"
                  value={exit.price}
                  onChange={(e) => change(index, 'price', e.target.value)}
                  aria-invalid={!!rowErrors?.price}
                />
              </Form.Item>
              <Form.Item
                label={`${label} size`}
                htmlFor={`exit-${index}-size`}
                validateStatus={rowErrors?.size ? 'error' : ''}
                help={rowErrors?.size?.message}
              >
                <Input
                  id={`exit-${index}-size`}
                  inputMode="decimal"
                  value={exit.size}
                  onChange={(e) => change(index, 'size', e.target.value)}
                  aria-invalid={!!rowErrors?.size}
                />
              </Form.Item>
              <Form.Item
                label={`${label} result (optional)`}
                htmlFor={`exit-${index}-result`}
                validateStatus={rowErrors?.result ? 'error' : ''}
                help={rowErrors?.result?.message}
              >
                <Input
                  id={`exit-${index}-result`}
                  inputMode="decimal"
                  value={exit.result}
                  onChange={(e) => change(index, 'result', e.target.value)}
                  aria-invalid={!!rowErrors?.result}
                />
              </Form.Item>
              <Form.Item label=" ">
                <Button
                  aria-label={`Remove exit ${index + 1}`}
                  onClick={() => onChange(value.filter((_, at) => at !== index))}
                >
                  Remove
                </Button>
              </Form.Item>
            </Space>
          );
        })}
        {sizeKnown && value.length > 0 && (
          <Typography.Text type={over ? 'danger' : 'secondary'}>
            Exited {formatUnits(total)} of {size.trim()}.
          </Typography.Text>
        )}
        {rootError && <Alert type="error" role="alert" showIcon title={rootError} />}
        <Button onClick={add} disabled={value.length >= LIMITS.exitsMax}>
          Add partial exit
        </Button>
      </Space>
    </Form.Item>
  );
}
