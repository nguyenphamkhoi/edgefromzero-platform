import { Alert, Form, Input, Modal, Typography } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useAddTradeImageLink, useUpdateTradeImage, useUploadTradeImage } from '../api';
import {
  captionOrNull,
  imageDetailsSchema,
  imageLinkSchema,
  type ImageDetailsData,
  type ImageDetailsValues,
  type ImageLinkData,
  type ImageLinkValues,
} from '../schemas';
import type { ImageStage, TradeImage } from '../types';
import { StageCaptionFields } from './StageCaptionFields';

function ServerError({ error }: { error: unknown }) {
  if (error === null || error === undefined) return null;
  return (
    <Alert
      type="error"
      role="alert"
      showIcon
      title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      style={{ marginBottom: 16 }}
    />
  );
}

interface AddFileDialogProps {
  tradeId: string;
  file: File;
  /** The stage of the last image added, preselected. */
  stage: ImageStage;
  onDone: (stage: ImageStage) => void;
  onClose: () => void;
}

/** Asks for the stage (and a caption) of a picked, dropped or pasted file, then uploads it. */
export function AddFileDialog({ tradeId, file, stage, onDone, onClose }: AddFileDialogProps) {
  const upload = useUploadTradeImage(tradeId);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<ImageDetailsValues, unknown, ImageDetailsData>({
    resolver: zodResolver(imageDetailsSchema),
    defaultValues: { stage, caption: '' },
  });

  function submit(values: ImageDetailsData) {
    upload.mutate(
      { file, stage: values.stage, caption: captionOrNull(values.caption) },
      { onSuccess: () => onDone(values.stage) },
    );
  }

  return (
    <Modal
      title="Add screenshot"
      open
      okText="Upload"
      cancelText="Cancel"
      okButtonProps={{ loading: upload.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <ServerError error={upload.error} />
        <Typography.Paragraph type="secondary">{file.name || 'Pasted image'}</Typography.Paragraph>
        <StageCaptionFields
          control={control}
          idPrefix="image-file"
          stageError={errors.stage?.message}
          captionError={errors.caption?.message}
        />
      </Form>
    </Modal>
  );
}

interface AddLinkDialogProps {
  tradeId: string;
  stage: ImageStage;
  onDone: (stage: ImageStage) => void;
  onClose: () => void;
}

/** Adds a TradingView snapshot link; it is stored and shown as a link, never loaded. */
export function AddLinkDialog({ tradeId, stage, onDone, onClose }: AddLinkDialogProps) {
  const add = useAddTradeImageLink(tradeId);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<ImageLinkValues, unknown, ImageLinkData>({
    resolver: zodResolver(imageLinkSchema),
    defaultValues: { url: '', stage, caption: '' },
  });

  function submit(values: ImageLinkData) {
    add.mutate(
      { url: values.url, stage: values.stage, caption: captionOrNull(values.caption) },
      { onSuccess: () => onDone(values.stage) },
    );
  }

  return (
    <Modal
      title="Add TradingView link"
      open
      okText="Add link"
      cancelText="Cancel"
      okButtonProps={{ loading: add.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <ServerError error={add.error} />
        <Controller
          name="url"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Snapshot link"
              htmlFor="image-link-url"
              validateStatus={errors.url ? 'error' : ''}
              help={errors.url?.message}
              extra="In TradingView: camera icon → Copy link."
            >
              <Input {...field} id="image-link-url" inputMode="url" aria-invalid={!!errors.url} />
            </Form.Item>
          )}
        />
        <StageCaptionFields
          control={control}
          idPrefix="image-link"
          stageError={errors.stage?.message}
          captionError={errors.caption?.message}
        />
      </Form>
    </Modal>
  );
}

interface EditImageDialogProps {
  tradeId: string;
  image: TradeImage;
  onClose: () => void;
}

/** Moves a screenshot to another stage or changes its caption. */
export function EditImageDialog({ tradeId, image, onClose }: EditImageDialogProps) {
  const update = useUpdateTradeImage(tradeId);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<ImageDetailsValues, unknown, ImageDetailsData>({
    resolver: zodResolver(imageDetailsSchema),
    defaultValues: { stage: image.stage, caption: image.caption ?? '' },
  });

  function submit(values: ImageDetailsData) {
    update.mutate(
      { id: image.id, request: { stage: values.stage, caption: captionOrNull(values.caption) } },
      { onSuccess: onClose },
    );
  }

  return (
    <Modal
      title="Edit screenshot"
      open
      okText="Save"
      cancelText="Cancel"
      okButtonProps={{ loading: update.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <ServerError error={update.error} />
        <StageCaptionFields
          control={control}
          idPrefix="image-edit"
          stageError={errors.stage?.message}
          captionError={errors.caption?.message}
        />
      </Form>
    </Modal>
  );
}
