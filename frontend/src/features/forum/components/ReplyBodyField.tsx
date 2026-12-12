import { Form } from 'antd';
import { Controller, type Control, type FieldErrors } from 'react-hook-form';
import type { ImageUploader } from '../../../shared/richtext/editor/RichTextEditor';
import { LazyRichTextEditor } from '../../../shared/richtext/LazyRichTextEditor';
import { useMemberSuggestions } from '../../profile/api';
import { linkHint } from '../antiSpam';
import type { ReplyFormData, ReplyFormValues } from '../schemas';

interface ReplyBodyFieldProps {
  control: Control<ReplyFormValues, unknown, ReplyFormData>;
  errors: FieldErrors<ReplyFormValues>;
  /** Prefix of the field ids, unique on the page. */
  idPrefix: string;
  /** Changing it remounts the editor with the field's current value (a quote was added). */
  editorKey?: number;
  /** FRM-14: the image upload, for trust level 1 or more; without it the editor offers no images. */
  uploadImage?: ImageUploader;
  /** FRM-14: shows the remaining links under the reply (trust level 0). */
  showLinkHint?: boolean;
}

/** FRM-04: a reply's body in the forum editor (route group `forum-write`). */
export function ReplyBodyField({
  control,
  errors,
  idPrefix,
  editorKey = 0,
  uploadImage,
  showLinkHint = false,
}: ReplyBodyFieldProps) {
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
          extra={showLinkHint ? linkHint(field.value) : undefined}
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
            uploadImage={uploadImage}
          />
        </Form.Item>
      )}
    />
  );
}
