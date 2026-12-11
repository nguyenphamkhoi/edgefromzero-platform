import { Form, Input } from 'antd';
import { Controller, type Control, type FieldErrors } from 'react-hook-form';
import { LazyRichTextEditor } from '../../../shared/richtext/LazyRichTextEditor';
import { useMemberSuggestions } from '../../profile/api';
import { LIMITS, type ThreadFormData, type ThreadFormValues } from '../schemas';

interface ThreadFieldsProps {
  control: Control<ThreadFormValues, unknown, ThreadFormData>;
  errors: FieldErrors<ThreadFormValues>;
  /** Prefix of the field ids, unique on the page. */
  idPrefix: string;
}

/** FRM-03: the title (plain text) and the first post (the forum editor, no images before FRM-14). */
export function ThreadFields({ control, errors, idPrefix }: ThreadFieldsProps) {
  const bodyHelpId = `${idPrefix}-body-help`;
  const suggestMembers = useMemberSuggestions();
  return (
    <>
      <Controller
        name="title"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Title"
            htmlFor={`${idPrefix}-title`}
            validateStatus={errors.title ? 'error' : ''}
            help={errors.title?.message}
          >
            <Input
              id={`${idPrefix}-title`}
              value={field.value}
              onChange={field.onChange}
              onBlur={field.onBlur}
              ref={field.ref}
              count={{ show: true, max: LIMITS.titleMax }}
              aria-invalid={!!errors.title}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="bodyHtml"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Post"
            validateStatus={errors.bodyHtml ? 'error' : ''}
            help={errors.bodyHtml ? <span id={bodyHelpId}>{errors.bodyHtml.message}</span> : undefined}
          >
            <LazyRichTextEditor
              value={field.value}
              onChange={field.onChange}
              variant="forum"
              label="Post"
              id={`${idPrefix}-body`}
              invalid={!!errors.bodyHtml}
              describedBy={errors.bodyHtml ? bodyHelpId : undefined}
              suggestMembers={suggestMembers}
            />
          </Form.Item>
        )}
      />
    </>
  );
}
