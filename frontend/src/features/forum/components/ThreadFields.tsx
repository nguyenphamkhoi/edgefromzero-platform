import { Form, Input } from 'antd';
import { Controller, type Control, type FieldErrors } from 'react-hook-form';
import type { ImageUploader } from '../../../shared/richtext/editor/RichTextEditor';
import { LazyRichTextEditor } from '../../../shared/richtext/LazyRichTextEditor';
import { useMemberSuggestions } from '../../profile/api';
import { linkHint } from '../antiSpam';
import { LIMITS, type ThreadFormData, type ThreadFormValues } from '../schemas';
import { tagHint } from '../threadRules';
import { TagPicker } from './TagPicker';

interface ThreadFieldsProps {
  control: Control<ThreadFormValues, unknown, ThreadFormData>;
  errors: FieldErrors<ThreadFormValues>;
  /** Prefix of the field ids, unique on the page. */
  idPrefix: string;
  /** FRM-14: the image upload, for trust level 1 or more; without it the editor offers no images. */
  uploadImage?: ImageUploader;
  /** FRM-14: shows the remaining links under the post (trust level 0). */
  showLinkHint?: boolean;
}

/**
 * FRM-03: the title (plain text) and the first post (the forum editor; images and the link hint by trust level,
 * FRM-14); FRM-02: the Tags.
 */
export function ThreadFields({ control, errors, idPrefix, uploadImage, showLinkHint = false }: ThreadFieldsProps) {
  const bodyHelpId = `${idPrefix}-body-help`;
  const suggestMembers = useMemberSuggestions();
  const tagsHelpId = `${idPrefix}-tags-help`;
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
            extra={showLinkHint ? linkHint(field.value) : undefined}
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
              uploadImage={uploadImage}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="tags"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Tags"
            htmlFor={`${idPrefix}-tags`}
            validateStatus={errors.tags ? 'error' : ''}
            help={<span id={tagsHelpId}>{errors.tags?.message ?? tagHint(field.value?.length ?? 0)}</span>}
          >
            <TagPicker
              id={`${idPrefix}-tags`}
              value={field.value ?? []}
              onChange={field.onChange}
              onBlur={field.onBlur}
              invalid={!!errors.tags}
              describedBy={tagsHelpId}
            />
          </Form.Item>
        )}
      />
    </>
  );
}
