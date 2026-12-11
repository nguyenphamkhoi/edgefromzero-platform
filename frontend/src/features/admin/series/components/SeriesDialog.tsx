import { Alert, Form, Modal } from 'antd';
import { useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateSeries } from '../api';
import { EMPTY_SERIES, seriesSchema, toCreateRequest, type SeriesFormData, type SeriesFormValues } from '../schemas';
import type { SeriesDetail } from '../types';
import { SeriesFields } from './SeriesFields';

const FIELDS = ['title', 'slug', 'description', 'status'] as const;
type Field = (typeof FIELDS)[number];
const isField = (name: string): name is Field => (FIELDS as readonly string[]).includes(name);

interface SeriesDialogProps {
  onCreated: (series: SeriesDetail) => void;
  onClose: () => void;
}

/** CMS-04: create a Series; its Lessons are added on its own page. */
export function SeriesDialog({ onCreated, onClose }: SeriesDialogProps) {
  const create = useCreateSeries();
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<SeriesFormValues, unknown, SeriesFormData>({
    resolver: zodResolver(seriesSchema),
    defaultValues: EMPTY_SERIES,
  });

  function submit(values: SeriesFormData) {
    create.mutate(toCreateRequest(values), {
      onSuccess: onCreated,
      onError: (error) => {
        if (!(error instanceof ApiError)) return;
        for (const problem of error.fieldErrors) {
          if (isField(problem.field)) setError(problem.field, { message: problem.message });
        }
      },
    });
  }

  return (
    <Modal
      title="New series"
      open
      okText="Create"
      cancelText="Cancel"
      okButtonProps={{ loading: create.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {create.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={create.error instanceof ApiError ? create.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <SeriesFields control={control} errors={errors} slugEditable />
      </Form>
    </Modal>
  );
}
