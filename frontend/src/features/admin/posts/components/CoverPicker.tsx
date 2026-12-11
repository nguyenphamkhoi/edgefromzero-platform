import { Alert, Button, Empty, Form, Input, Modal, Progress, Space, Typography } from 'antd';
import { useRef, useState } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { IMAGE_ALT_MAX, IMAGE_TYPES, imageFileProblem, mediaUrl } from '../../../../shared/richtext/images';
import { useRecentPostImages, useUploadPostImage } from '../api';
import { coverSchema, type CoverData, type CoverValues } from '../schemas';

interface CoverDialogProps {
  postId?: string;
  initial: CoverValues;
  onPick: (cover: CoverData) => void;
  onClose: () => void;
}

/** The dialog: the post's and the author's recent uploads, an upload, and the cover's alt text (CMS-07). */
function CoverDialog({ postId, initial, onPick, onClose }: CoverDialogProps) {
  const images = useRecentPostImages(postId ? { postId, size: 30 } : { size: 30 });
  const upload = useUploadPostImage();
  const [progress, setProgress] = useState<number | undefined>();
  const [problem, setProblem] = useState<string | undefined>();
  const fileInput = useRef<HTMLInputElement>(null);
  const {
    control,
    handleSubmit,
    setValue,
    getValues,
    formState: { errors },
  } = useForm<CoverValues, unknown, CoverData>({ resolver: zodResolver(coverSchema), defaultValues: initial });
  const chosen = useWatch({ control, name: 'key' });

  function choose(key: string, alt: string | null | undefined) {
    setValue('key', key, { shouldValidate: true });
    if (getValues('alt').trim() === '' && alt) setValue('alt', alt);
  }

  function send(file: File) {
    const found = imageFileProblem(file);
    setProblem(found);
    if (found) return;
    setProgress(0);
    upload.mutate(
      { file, onProgress: setProgress },
      {
        onSuccess: (image) => choose(image.key, image.alt),
        onSettled: () => setProgress(undefined),
      },
    );
  }

  const failure = upload.error
    ? upload.error instanceof ApiError
      ? upload.error.message
      : errorMessage(undefined)
    : undefined;

  return (
    <Modal
      title="Cover image"
      open
      okText="Use as cover"
      cancelText="Cancel"
      onOk={() => void handleSubmit(onPick)()}
      onCancel={onClose}
      width={720}
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(onPick)(e)}>
        <Typography.Paragraph type="secondary">
          Images are public: never upload private material. PNG or JPEG, at most 10 MB.
        </Typography.Paragraph>
        <Space direction="vertical" style={{ width: '100%', marginBottom: 16 }}>
          <input
            ref={fileInput}
            type="file"
            accept={IMAGE_TYPES.join(',')}
            hidden
            aria-label="Cover file"
            onChange={(e) => {
              const file = e.target.files?.[0];
              e.target.value = '';
              if (file) send(file);
            }}
          />
          <Button onClick={() => fileInput.current?.click()} loading={upload.isPending}>
            Upload an image
          </Button>
          {progress !== undefined && <Progress percent={progress} size="small" aria-label="Uploading cover" />}
          {(problem ?? failure) && <Alert type="error" role="alert" showIcon title={problem ?? failure} />}
        </Space>
        <Form.Item label="Recent images" validateStatus={errors.key ? 'error' : ''} help={errors.key?.message}>
          {images.isPending ? (
            <PageSpinner />
          ) : images.isError ? (
            <Alert
              type="error"
              role="alert"
              showIcon
              title={images.error instanceof ApiError ? images.error.message : errorMessage(undefined)}
            />
          ) : images.data.length === 0 ? (
            <Empty description="No uploaded images yet." />
          ) : (
            <Space wrap role="group" aria-label="Recent images">
              {images.data.map((image) => (
                <button
                  key={image.id}
                  type="button"
                  aria-pressed={chosen === image.key}
                  aria-label={image.alt ? `Use ${image.alt}` : `Use the image uploaded ${image.createdAt.slice(0, 10)}`}
                  onClick={() => choose(image.key, image.alt)}
                  style={{
                    padding: 2,
                    border: `3px solid ${chosen === image.key ? '#1677ff' : 'transparent'}`,
                    background: 'none',
                    cursor: 'pointer',
                  }}
                >
                  <img
                    src={image.url}
                    alt=""
                    width={120}
                    height={80}
                    style={{ objectFit: 'cover', display: 'block' }}
                  />
                </button>
              ))}
            </Space>
          )}
        </Form.Item>
        <Controller
          name="alt"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Cover alt text"
              htmlFor="cover-dialog-alt"
              validateStatus={errors.alt ? 'error' : ''}
              help={errors.alt?.message ?? 'Describe the image for readers who cannot see it.'}
            >
              <Input
                {...field}
                id="cover-dialog-alt"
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

interface CoverPickerProps {
  /** The saved post's id: its images are offered too. */
  postId?: string;
  coverKey: string;
  coverAlt: string;
  onChange: (key: string, alt: string) => void;
  disabled?: boolean;
}

/** CMS-07: the cover image of the post editor, chosen from uploaded images or a new upload, with its alt text. */
export function CoverPicker({ postId, coverKey, coverAlt, onChange, disabled = false }: CoverPickerProps) {
  const [open, setOpen] = useState(false);

  return (
    <Space direction="vertical">
      {coverKey === '' ? (
        <Typography.Text type="secondary">No cover image.</Typography.Text>
      ) : (
        <img src={mediaUrl(coverKey)} alt={coverAlt} style={{ maxWidth: 320, maxHeight: 180, display: 'block' }} />
      )}
      {!disabled && (
        <Space>
          <Button onClick={() => setOpen(true)}>{coverKey === '' ? 'Choose a cover…' : 'Change the cover…'}</Button>
          {coverKey !== '' && <Button onClick={() => onChange('', '')}>Remove the cover</Button>}
        </Space>
      )}
      {open && (
        <CoverDialog
          postId={postId}
          initial={{ key: coverKey, alt: coverAlt }}
          onPick={(cover) => {
            onChange(cover.key, cover.alt);
            setOpen(false);
          }}
          onClose={() => setOpen(false)}
        />
      )}
    </Space>
  );
}
