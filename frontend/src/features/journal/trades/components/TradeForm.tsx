import { Alert, Button, Col, Divider, Form, Input, Radio, Row, Segmented, Select, Space, Typography } from 'antd';
import { useEffect, type ReactNode } from 'react';
import { Controller, useForm, useWatch, type Control, type FieldErrors } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useTradingAccounts } from '../../accounts/api';
import { ReadMark } from '../../images/components/ReadMark';
import { readingFills } from '../../images/reading';
import { useRegisterReadingTarget } from '../../images/readingTarget';
import type { ChartReadingFields } from '../../images/types';
import { useReadMarks, type ReadMarks } from '../../images/useReadMarks';
import { useInstruments } from '../../instruments/api';
import { useActiveSetups } from '../api';
import { tradeSchema, type TradeFormValues } from '../schemas';
import { DIRECTION_LABELS, STAGE_LABELS, TIMEFRAMES, type Direction, type Stage, type Timeframe } from '../types';
import { ExitsEditor } from './ExitsEditor';

type TextField =
  | 'plannedEntry'
  | 'plannedSl'
  | 'plannedTp'
  | 'plannedSize'
  | 'openedAt'
  | 'entryPrice'
  | 'size'
  | 'initialSl'
  | 'initialTp'
  | 'finalSl'
  | 'finalTp'
  | 'commission'
  | 'swap'
  | 'tags';

/** The fields a chart reading may fill (JRN-07). */
type ReadableField = TextField | 'instrumentId' | 'direction' | 'timeframe';

/** The API's field names (`planned.entry`) as the form's. */
const SERVER_FIELDS: Record<string, keyof TradeFormValues> = {
  accountId: 'accountId',
  instrumentId: 'instrumentId',
  setupId: 'setupId',
  'planned.entry': 'plannedEntry',
  'planned.sl': 'plannedSl',
  'planned.tp': 'plannedTp',
  'planned.size': 'plannedSize',
  openedAt: 'openedAt',
  entryPrice: 'entryPrice',
  size: 'size',
  initialSl: 'initialSl',
  initialTp: 'initialTp',
  finalSl: 'finalSl',
  finalTp: 'finalTp',
  commission: 'commission',
  swap: 'swap',
  tags: 'tags',
};

interface FieldProps {
  name: TextField;
  label: string;
  control: Control<TradeFormValues>;
  errors: FieldErrors<TradeFormValues>;
  reads: ReadMarks<ReadableField>;
  type?: 'datetime-local';
  placeholder?: string;
  extra?: string;
}

function TextInput({ name, label, control, errors, reads, type, placeholder, extra }: FieldProps) {
  const id = `trade-${name}`;
  const error = errors[name];
  const read = reads.marks[name];
  return (
    <Controller
      name={name}
      control={control}
      render={({ field }) => (
        <Form.Item
          label={label}
          htmlFor={id}
          validateStatus={error ? 'error' : ''}
          help={error?.message}
          extra={<ReadMark read={read} label={label} onConfirm={() => reads.confirm(name)} extra={extra} />}
        >
          <Input
            {...field}
            onChange={(event) => {
              field.onChange(event);
              if (read) reads.confirm(name);
            }}
            id={id}
            type={type}
            inputMode={type ? undefined : 'decimal'}
            placeholder={placeholder}
            aria-invalid={!!error}
          />
        </Form.Item>
      )}
    />
  );
}

interface TradeFormProps {
  defaultValues: TradeFormValues;
  /** `create` offers the stage selector and the exits editor; `edit` keeps the Trade's stage, and its exits change apart. */
  mode: 'create' | 'edit';
  /** The Trade's Setup when it is retired (no longer in the picker) but still chosen. */
  currentSetup?: { id: string; name: string } | null;
  submitText: string;
  pending: boolean;
  error: unknown;
  onSubmit: (values: TradeFormValues) => void;
  onCancel: () => void;
  /** A section shown above the tags for the chosen stage and Setup (JRN-05: the optional Plan of a new open Trade). */
  planSection?: (stage: Stage, setupId: string) => ReactNode;
  /**
   * JRN-07: the saved Trade whose screenshots may fill this form ("Read from image" on its panel) and the profile's time
   * zone; only empty fields are filled, each marked until confirmed, and the form is not saved while a mark waits.
   */
  reading?: { tradeId: string; timeZone: string };
}

/**
 * JRN-02: a Trade by hand. The stage selector shows the fields of the stage: Planned asks for the planned entry, stop
 * loss and size; Open and Closed ask for the opening (time in the profile's zone, entry price, size) with the plan
 * optional, and Closed asks for exits that add up to the size.
 */
export function TradeForm({
  defaultValues,
  mode,
  currentSetup,
  submitText,
  pending,
  error,
  onSubmit,
  onCancel,
  planSection,
  reading,
}: TradeFormProps) {
  const {
    control,
    handleSubmit,
    setError,
    getValues,
    setValue,
    formState: { errors, dirtyFields },
  } = useForm<TradeFormValues>({ resolver: zodResolver(tradeSchema), defaultValues });
  const stage = useWatch({ control, name: 'stage' });
  const size = useWatch({ control, name: 'size' });
  const accountId = useWatch({ control, name: 'accountId' });
  const setupId = useWatch({ control, name: 'setupId' });

  const accounts = useTradingAccounts('all', 0, 100);
  const instruments = useInstruments(0, 100);
  const setups = useActiveSetups();
  const reads = useReadMarks<ReadableField>();

  /** Fills the empty fields from a reading (a direction counts as empty only on a new Trade not yet touched). */
  function applyReading(fields: ChartReadingFields): number {
    if (!reading) return 0;
    const values = getValues();
    const planned = values.stage === 'PLANNED';
    const fills = readingFills<ReadableField>(
      fields,
      {
        symbol: 'instrumentId',
        direction: 'direction',
        timeframe: 'timeframe',
        entry: planned ? 'plannedEntry' : 'entryPrice',
        stopLoss: planned ? 'plannedSl' : 'initialSl',
        takeProfit: planned ? 'plannedTp' : 'initialTp',
        ...(planned ? {} : { time: 'openedAt' as const }),
      },
      (name) => (name === 'direction' ? mode === 'create' && !dirtyFields.direction : values[name] === ''),
      { timeZone: reading.timeZone, instruments: instruments.data?.items ?? [] },
    );
    for (const fill of fills) setValue(fill.field, fill.value as never, { shouldDirty: true });
    reads.add(fills);
    return fills.length;
  }
  useRegisterReadingTarget(reading?.tradeId, applyReading);

  function submit(values: TradeFormValues) {
    if (reads.unconfirmed === 0) onSubmit(values);
  }

  useEffect(() => {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      const name = SERVER_FIELDS[problem.field];
      if (name) setError(name, { message: problem.message });
    }
  }, [error, setError]);

  const accountOptions = (accounts.data?.items ?? [])
    .filter((account) => !account.archived || account.id === accountId)
    .map((account) => ({ value: account.id, label: `${account.name} (${account.currency})` }));
  const instrumentOptions = (instruments.data?.items ?? []).map((instrument) => ({
    value: instrument.id,
    label: instrument.symbol,
  }));
  const setupOptions = [
    { value: '', label: 'No setup' },
    ...(setups.data?.items ?? []).map((setup) => ({ value: setup.id, label: setup.name })),
    ...(currentSetup && !setups.data?.items.some((setup) => setup.id === currentSetup.id)
      ? [{ value: currentSetup.id, label: `${currentSetup.name} (retired)` }]
      : []),
  ];
  const planned = stage === 'PLANNED';
  const field = { control, errors, reads };
  const mark = (name: ReadableField, label: string) => (
    <ReadMark read={reads.marks[name]} label={label} onConfirm={() => reads.confirm(name)} />
  );

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
      {error !== null && error !== undefined && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {mode === 'create' && (
        <Controller
          name="stage"
          control={control}
          render={({ field: stageField }) => (
            <Form.Item label="Stage" extra="Plan a trade before you take it, or record one you opened or closed.">
              <Segmented<Stage>
                aria-label="Stage"
                value={stageField.value}
                onChange={(value) => stageField.onChange(value)}
                options={(Object.keys(STAGE_LABELS) as Stage[]).map((value) => ({
                  value,
                  label: STAGE_LABELS[value],
                }))}
              />
            </Form.Item>
          )}
        />
      )}
      <Row gutter={16}>
        <Col xs={24} md={12}>
          <Controller
            name="accountId"
            control={control}
            render={({ field: select }) => (
              <Form.Item
                label="Account"
                htmlFor="trade-account"
                validateStatus={errors.accountId ? 'error' : ''}
                help={errors.accountId?.message}
              >
                <Select
                  id="trade-account"
                  value={select.value || undefined}
                  onChange={(value: string) => select.onChange(value)}
                  onBlur={select.onBlur}
                  options={accountOptions}
                  loading={accounts.isPending}
                  placeholder="Choose an account"
                  aria-invalid={!!errors.accountId}
                />
              </Form.Item>
            )}
          />
        </Col>
        <Col xs={24} md={12}>
          <Controller
            name="instrumentId"
            control={control}
            render={({ field: select }) => (
              <Form.Item
                label="Instrument"
                htmlFor="trade-instrument"
                validateStatus={errors.instrumentId ? 'error' : ''}
                help={errors.instrumentId?.message}
                extra={mark('instrumentId', 'Instrument')}
              >
                <Select
                  id="trade-instrument"
                  showSearch
                  optionFilterProp="label"
                  value={select.value || undefined}
                  onChange={(value: string) => {
                    select.onChange(value);
                    reads.confirm('instrumentId');
                  }}
                  onBlur={select.onBlur}
                  options={instrumentOptions}
                  loading={instruments.isPending}
                  placeholder="Choose an instrument"
                  aria-invalid={!!errors.instrumentId}
                />
              </Form.Item>
            )}
          />
        </Col>
        <Col xs={24} md={8}>
          <Controller
            name="direction"
            control={control}
            render={({ field: radio }) => (
              <Form.Item label="Direction" extra={mark('direction', 'Direction')}>
                <Radio.Group
                  aria-label="Direction"
                  value={radio.value}
                  onChange={(e) => {
                    radio.onChange(e.target.value as Direction);
                    reads.confirm('direction');
                  }}
                  options={(Object.keys(DIRECTION_LABELS) as Direction[]).map((value) => ({
                    value,
                    label: DIRECTION_LABELS[value],
                  }))}
                />
              </Form.Item>
            )}
          />
        </Col>
        <Col xs={24} md={8}>
          <Controller
            name="setupId"
            control={control}
            render={({ field: select }) => (
              <Form.Item label="Setup" htmlFor="trade-setup">
                <Select
                  id="trade-setup"
                  value={select.value}
                  onChange={(value: string) => select.onChange(value)}
                  onBlur={select.onBlur}
                  options={setupOptions}
                  loading={setups.isPending}
                />
              </Form.Item>
            )}
          />
        </Col>
        <Col xs={24} md={8}>
          <Controller
            name="timeframe"
            control={control}
            render={({ field: select }) => (
              <Form.Item label="Timeframe" htmlFor="trade-timeframe" extra={mark('timeframe', 'Timeframe')}>
                <Select
                  id="trade-timeframe"
                  value={select.value}
                  onChange={(value: Timeframe | '') => {
                    select.onChange(value);
                    reads.confirm('timeframe');
                  }}
                  onBlur={select.onBlur}
                  options={[{ value: '', label: 'None' }, ...TIMEFRAMES.map((value) => ({ value, label: value }))]}
                />
              </Form.Item>
            )}
          />
        </Col>
      </Row>

      <Divider titlePlacement="start">{planned ? 'Plan' : 'Plan (optional)'}</Divider>
      <Row gutter={16}>
        <Col xs={12} md={6}>
          <TextInput name="plannedEntry" label="Planned entry" {...field} />
        </Col>
        <Col xs={12} md={6}>
          <TextInput name="plannedSl" label="Planned stop loss" {...field} />
        </Col>
        <Col xs={12} md={6}>
          <TextInput name="plannedTp" label="Planned take profit (optional)" {...field} />
        </Col>
        <Col xs={12} md={6}>
          <TextInput name="plannedSize" label="Planned size" {...field} />
        </Col>
      </Row>

      {!planned && (
        <>
          <Divider titlePlacement="start">Execution</Divider>
          <Row gutter={16}>
            <Col xs={24} md={8}>
              <TextInput name="openedAt" label="Opened at" type="datetime-local" {...field} />
            </Col>
            <Col xs={12} md={8}>
              <TextInput name="entryPrice" label="Entry price" {...field} />
            </Col>
            <Col xs={12} md={8}>
              <TextInput name="size" label="Size" placeholder="Lots" {...field} />
            </Col>
            <Col xs={12} md={6}>
              <TextInput name="initialSl" label="Initial stop loss (optional)" {...field} />
            </Col>
            <Col xs={12} md={6}>
              <TextInput name="initialTp" label="Initial take profit (optional)" {...field} />
            </Col>
            <Col xs={12} md={6}>
              <TextInput name="finalSl" label="Final stop loss (optional)" {...field} />
            </Col>
            <Col xs={12} md={6}>
              <TextInput name="finalTp" label="Final take profit (optional)" {...field} />
            </Col>
            <Col xs={12} md={6}>
              <TextInput name="commission" label="Commission" extra="Negative for a cost." {...field} />
            </Col>
            <Col xs={12} md={6}>
              <TextInput name="swap" label="Swap" {...field} />
            </Col>
          </Row>
          {mode === 'create' && (
            <Controller
              name="exits"
              control={control}
              render={({ field: exits }) => (
                <ExitsEditor value={exits.value} onChange={exits.onChange} size={size} errors={errors.exits} />
              )}
            />
          )}
        </>
      )}

      {planSection?.(stage, setupId)}
      <TextInput
        name="tags"
        label="Tags (optional)"
        extra="Separated by commas, such as breakout, london."
        {...field}
      />
      <Space wrap>
        <Button type="primary" htmlType="submit" loading={pending} disabled={reads.unconfirmed > 0}>
          {submitText}
        </Button>
        <Button onClick={onCancel}>Cancel</Button>
        {reads.unconfirmed > 0 && (
          <Typography.Text type="secondary">Confirm the values read from the image to save.</Typography.Text>
        )}
      </Space>
    </Form>
  );
}
