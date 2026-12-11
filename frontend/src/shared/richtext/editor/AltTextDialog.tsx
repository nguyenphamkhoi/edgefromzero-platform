import { Form, Input, Modal } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { z } from 'zod';
import { zodResolver } from '../../forms/zodResolver';
import { IMAGE_ALT_MAX } from '../images';

const altSchema = z.object({
  alt: z
    .string()
    .trim()
    .min(1, 'Describe the image for readers who cannot see it.')
    .max(IMAGE_ALT_MAX, `Use at most ${IMAGE_ALT_MAX} characters.`),
});
type AltValues = z.input<typeof altSchema>;
type AltData = z.output<typeof altSchema>;

interface AltTextDialogProps {
  /** The alt text the image has now (empty for a new image). */
  initial: string;
  onSave: (alt: string) => void;
  onCancel: () => void;
}

/** CMS-07: asks for an image's alt text at once after an upload, or when the Alt text tool is pressed. */
export function AltTextDialog({ initial, onSave, onCancel }: AltTextDialogProps) {
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<AltValues, unknown, AltData>({ resolver: zodResolver(altSchema), defaultValues: { alt: initial } });
  const save = (values: AltData) => onSave(values.alt);

  return (
    <Modal
      title="Image alt text"
      open
      okText="Save"
      cancelText="Later"
      onOk={() => void handleSubmit(save)()}
      onCancel={onCancel}
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(save)(e)}>
        <Controller
          name="alt"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Alt text"
              htmlFor="image-alt"
              validateStatus={errors.alt ? 'error' : ''}
              help={errors.alt?.message ?? 'Required before the post is submitted. Shown when the image cannot be.'}
            >
              <Input
                {...field}
                id="image-alt"
                autoFocus
                count={{ show: true, max: IMAGE_ALT_MAX }}
                aria-invalid={!!errors.alt}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
