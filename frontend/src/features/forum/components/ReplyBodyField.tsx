import { Form } from 'antd';
import { Controller, type Control, type FieldErrors } from 'react-hook-form';
import { LazyRichTextEditor } from '../../../shared/richtext/LazyRichTextEditor';
import { useMemberSuggestions } from '../../profile/api';
import type { ReplyFormData, ReplyFormValues } from '../schemas';

interface ReplyBodyFieldProps {
  control: Control<ReplyFormValues, unknown, ReplyFormData>;
  errors: FieldErrors<ReplyFormValues>;
  /** Prefix of the field ids, unique on the page. */
  idPrefix: string;
  /** Changing it remounts the editor with the field's current value (a quote was added). */
  editorKey?: number;
}

/** FRM-04: a reply's body in the forum editor (route group `forum-write`). */
export function ReplyBodyField({ control, errors, idPrefix, editorKey = 0 }: ReplyBodyFieldProps) {
  const helpId = `${idPrefix}-help`;
  const suggestMembers = useMemberSuggestions();
  return (
    <Controller
      name="bodyHtml"
      control={control}
      render={({ field }) => (
        <Form.Item
          label="Reply"
          validateStatus={errors.bodyHtml ? 'error' : ''}
          help={errors.bodyHtml ? <span id={helpId}>{errors.bodyHtml.message}</span> : undefined}
        >
          <LazyRichTextEditor
            key={editorKey}
            value={field.value}
            onChange={field.onChange}
            variant="forum"
            label="Reply"
            id={`${idPrefix}-body`}
            invalid={!!errors.bodyHtml}
            describedBy={errors.bodyHtml ? helpId : undefined}
            suggestMembers={suggestMembers}
          />
        </Form.Item>
      )}
    />
  );
}
