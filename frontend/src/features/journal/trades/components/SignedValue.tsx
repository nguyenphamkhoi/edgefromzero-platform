import { Typography } from 'antd';
import { sign } from '../format';

interface SignedValueProps {
  value: string | null | undefined;
  /** Shown after the value, such as the account's currency or `R`. */
  suffix?: string;
}

/** A result or R-multiple, green above zero and red below; a dash while the Trade has none. */
export function SignedValue({ value, suffix }: SignedValueProps) {
  if (value === null || value === undefined) return <>—</>;
  const tone = sign(value);
  const text = `${tone === 'positive' ? '+' : ''}${value}${suffix ? ` ${suffix}` : ''}`;
  return (
    <Typography.Text type={tone === 'positive' ? 'success' : tone === 'negative' ? 'danger' : undefined}>
      {text}
    </Typography.Text>
  );
}
