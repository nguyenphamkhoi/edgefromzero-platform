import { Form, Input, Radio } from 'antd';
import { Controller, type Control, type FieldErrors } from 'react-hook-form';
import { LIMITS, type SeriesFormData, type SeriesFormValues } from '../schemas';
import { SERIES_STATUS_LABELS, type SeriesStatus } from '../types';

interface SeriesFieldsProps {
  control: Control<SeriesFormValues, unknown, SeriesFormData>;
  errors: FieldErrors<SeriesFormValues>;
  /** The slug is given only at creation; afterwards it is shown and never changes. */
  slugEditable: boolean;
}

/** CMS-04: the title, slug, description and status fields of a Series, with labels and the API's limits. */
export function SeriesFields({ control, errors, slugEditable }: SeriesFieldsProps) {
  return (
    <>
      <Controller
        name="title"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Title"
            htmlFor="series-title"
            validateStatus={errors.title ? 'error' : ''}
            help={errors.title?.message}
          >
            <Input
              {...field}
              id="series-title"
              count={{ show: true, max: LIMITS.title }}
              aria-invalid={!!errors.title}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="slug"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Slug"
            htmlFor="series-slug"
            validateStatus={errors.slug ? 'error' : ''}
            help={errors.slug?.message}
            extra={
              slugEditable
                ? 'Leave empty to make it from the title. The address /series/<slug>/ never changes later.'
                : 'The slug never changes, so links keep working.'
            }
          >
            <Input {...field} id="series-slug" disabled={!slugEditable} aria-invalid={!!errors.slug} />
          </Form.Item>
        )}
      />
      <Controller
        name="description"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Description"
            htmlFor="series-description"
            validateStatus={errors.description ? 'error' : ''}
            help={errors.description?.message}
          >
            <Input.TextArea
              {...field}
              id="series-description"
              rows={3}
              count={{ show: true, max: LIMITS.description }}
              aria-invalid={!!errors.description}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="status"
        control={control}
        render={({ field }) => (
          <Form.Item label="Status">
            <Radio.Group
              aria-label="Status"
              value={field.value}
              onChange={(e) => field.onChange(e.target.value as SeriesStatus)}
              options={(Object.keys(SERIES_STATUS_LABELS) as SeriesStatus[]).map((value) => ({
                value,
                label: SERIES_STATUS_LABELS[value],
              }))}
            />
          </Form.Item>
        )}
      />
    </>
  );
}
