import { Form, Input, Select } from 'antd';
import { Controller, type Control, type FieldValues, type Path } from 'react-hook-form';
import { LIMITS } from '../schemas';
import { STAGE_LABELS, STAGES, type ImageStage } from '../types';

interface StageCaptionFieldsProps<T extends FieldValues & { stage: ImageStage; caption: string }> {
  control: Control<T>;
  stageError?: string;
  captionError?: string;
  idPrefix: string;
}

const STAGE_OPTIONS = STAGES.map((value) => ({ value, label: STAGE_LABELS[value] }));

/** The stage picker and the optional caption, shared by the add, link and edit dialogs. */
export function StageCaptionFields<T extends FieldValues & { stage: ImageStage; caption: string }>({
  control,
  stageError,
  captionError,
  idPrefix,
}: StageCaptionFieldsProps<T>) {
  return (
    <>
      <Controller
        name={'stage' as Path<T>}
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Stage"
            htmlFor={`${idPrefix}-stage`}
            validateStatus={stageError ? 'error' : ''}
            help={stageError}
          >
            <Select
              id={`${idPrefix}-stage`}
              value={field.value as ImageStage}
              onChange={(value: ImageStage) => field.onChange(value)}
              onBlur={field.onBlur}
              options={STAGE_OPTIONS}
            />
          </Form.Item>
        )}
      />
      <Controller
        name={'caption' as Path<T>}
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Caption (optional)"
            htmlFor={`${idPrefix}-caption`}
            validateStatus={captionError ? 'error' : ''}
            help={captionError}
          >
            <Input
              id={`${idPrefix}-caption`}
              name={field.name}
              ref={field.ref}
              value={field.value as string}
              onChange={field.onChange}
              onBlur={field.onBlur}
              count={{ show: true, max: LIMITS.captionMax }}
              aria-invalid={!!captionError}
            />
          </Form.Item>
        )}
      />
    </>
  );
}
