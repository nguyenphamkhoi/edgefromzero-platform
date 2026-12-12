import { Alert, Button, Checkbox, Form, Input, Space, Spin, Tag, Typography } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useCreateSetup, useSetup, useUpdateSetup } from '../api';
import { OrderedListEditor } from '../components/OrderedListEditor';
import {
  EMPTY_SETUP,
  LIMITS,
  setupSchema,
  toFormValues,
  toRequest,
  type SetupFormData,
  type SetupFormValues,
} from '../schemas';
import { TIMEFRAMES, type Setup, type Timeframe } from '../types';

const FIELDS = ['name', 'description', 'timeframes', 'rules', 'confluences'] as const;
type Field = (typeof FIELDS)[number];
const isField = (name: string): name is Field => (FIELDS as readonly string[]).includes(name);

const TIMEFRAME_OPTIONS = TIMEFRAMES.map((value) => ({ value, label: value }));

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/** The messages of a list field: one per item (`errors.rules[2]`) and one for the list itself (too many items). */
function listErrors(error: unknown): { items: (string | undefined)[]; list: string | undefined } {
  if (typeof error !== 'object' || error === null) return { items: [], list: undefined };
  const node = error as Record<string, { message?: unknown } | undefined>;
  const items: (string | undefined)[] = [];
  for (const [key, value] of Object.entries(node)) {
    const index = Number(key);
    if (Number.isInteger(index) && typeof value?.message === 'string') items[index] = value.message;
  }
  const own = (error as { message?: unknown }).message;
  return { items, list: typeof own === 'string' ? own : undefined };
}

/** JRN-04: `/journal/setups/new` and `/journal/setups/:id`. */
export function SetupEditorPage() {
  const { id } = useParams<{ id: string }>();
  const editing = id !== undefined && id !== 'new';
  const loaded = useSetup(editing ? id : undefined);
  usePageTitle(editing ? 'Edit setup' : 'New setup');

  return (
    <>
      <Typography.Paragraph>
        <Link to="/journal/setups">Back to setups</Link>
      </Typography.Paragraph>
      {!editing && <SetupForm setup={null} />}
      {editing && loaded.isPending && <Spin />}
      {editing && loaded.isError && <Alert type="error" role="alert" showIcon title={problem(loaded.error)} />}
      {editing && loaded.data && <SetupForm key={`${loaded.data.id}-${loaded.data.version}`} setup={loaded.data} />}
    </>
  );
}

interface SetupFormProps {
  /** The Setup to edit; `null` to create one. */
  setup: Setup | null;
}

/**
 * The editor: name, description, timeframes, the rules as an ordered checklist and the confluences. An edit keeps the
 * Setup's active flag (retire and reactivate are on the list) and sends the loaded version.
 */
function SetupForm({ setup }: SetupFormProps) {
  const navigate = useNavigate();
  const create = useCreateSetup();
  const update = useUpdateSetup();
  const save = setup ? update : create;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<SetupFormValues, unknown, SetupFormData>({
    resolver: zodResolver(setupSchema),
    defaultValues: setup ? toFormValues(setup) : EMPTY_SETUP,
  });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const fieldError of error.fieldErrors) {
      if (isField(fieldError.field)) setError(fieldError.field, { message: fieldError.message });
    }
  }

  function submit(values: SetupFormData) {
    const request = toRequest(values);
    const done = () => void navigate('/journal/setups');
    if (setup) {
      update.mutate(
        { id: setup.id, request: { ...request, active: setup.active, version: setup.version } },
        { onSuccess: done, onError: showFieldErrors },
      );
    } else {
      create.mutate(request, { onSuccess: done, onError: showFieldErrors });
    }
  }

  const rules = listErrors(errors.rules);
  const confluences = listErrors(errors.confluences);

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(event) => void handleSubmit(submit)(event)}>
      <Typography.Title level={2}>
        <Space>
          {setup ? 'Edit setup' : 'New setup'}
          {setup && (setup.active ? <Tag color="green">Active</Tag> : <Tag>Retired</Tag>)}
        </Space>
      </Typography.Title>
      {save.error && (
        <Alert type="error" role="alert" showIcon title={problem(save.error)} style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="name"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Name"
            htmlFor="setup-name"
            validateStatus={errors.name ? 'error' : ''}
            help={errors.name?.message}
          >
            <Input
              {...field}
              id="setup-name"
              count={{ show: true, max: LIMITS.nameMax }}
              aria-invalid={!!errors.name}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="description"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Description (optional)"
            htmlFor="setup-description"
            validateStatus={errors.description ? 'error' : ''}
            help={errors.description?.message}
          >
            <Input.TextArea
              {...field}
              id="setup-description"
              autoSize={{ minRows: 3, maxRows: 8 }}
              count={{ show: true, max: LIMITS.descriptionMax }}
              aria-invalid={!!errors.description}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="timeframes"
        control={control}
        render={({ field }) => (
          <Form.Item
            label={<span id="setup-timeframes-label">Timeframes</span>}
            validateStatus={errors.timeframes ? 'error' : ''}
            help={errors.timeframes?.message}
          >
            <Checkbox.Group
              role="group"
              aria-labelledby="setup-timeframes-label"
              options={TIMEFRAME_OPTIONS}
              value={field.value}
              onChange={(values) => field.onChange(values as Timeframe[])}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="rules"
        control={control}
        render={({ field }) => (
          <OrderedListEditor
            label="Rules"
            itemName="rule"
            hint="Your checklist, in the order you check it before a trade."
            value={field.value}
            onChange={field.onChange}
            maxItems={LIMITS.rulesMax}
            maxLength={LIMITS.ruleMax}
            itemErrors={rules.items}
            listError={rules.list}
          />
        )}
      />
      <Controller
        name="confluences"
        control={control}
        render={({ field }) => (
          <OrderedListEditor
            label="Confluences"
            itemName="confluence"
            hint="Typical confluences a trade plan can pick from."
            value={field.value}
            onChange={field.onChange}
            maxItems={LIMITS.confluencesMax}
            maxLength={LIMITS.confluenceMax}
            itemErrors={confluences.items}
            listError={confluences.list}
          />
        )}
      />
      <Space>
        <Button type="primary" htmlType="submit" loading={save.isPending}>
          {setup ? 'Save' : 'Create'}
        </Button>
        <Button onClick={() => void navigate('/journal/setups')}>Cancel</Button>
      </Space>
    </Form>
  );
}
