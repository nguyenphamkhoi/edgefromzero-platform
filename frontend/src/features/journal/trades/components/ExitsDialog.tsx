import { Alert, Form, Modal, Typography } from 'antd';
import { useMemo } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useReplaceTradeExits } from '../api';
import { exitsFormSchema, toExitFormValues, toExitRequests, type ExitFormValues } from '../schemas';
import type { Trade } from '../types';
import { ExitsEditor } from './ExitsEditor';

interface ExitsDialogProps {
  trade: Trade;
  timeZone: string;
  onClose: () => void;
}

type ExitsFormValues = { exits: ExitFormValues[] };

/**
 * JRN-02: the Exits of an open or closed Trade, replaced as a whole. Exits that add up to the size close it; fewer
 * leave it open.
 */
export function ExitsDialog({ trade, timeZone, onClose }: ExitsDialogProps) {
  const size = trade.size ?? '0';
  const replace = useReplaceTradeExits(trade.id);
  const schema = useMemo(() => exitsFormSchema(size), [size]);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<ExitsFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { exits: toExitFormValues(trade, timeZone) },
  });

  function submit(values: ExitsFormValues) {
    replace.mutate({ exits: toExitRequests(values.exits, timeZone), version: trade.version }, { onSuccess: onClose });
  }

  return (
    <Modal
      title="Edit exits"
      open
      width={900}
      okText="Save exits"
      cancelText="Cancel"
      okButtonProps={{ loading: replace.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {replace.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={replace.error instanceof ApiError ? replace.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Typography.Paragraph type="secondary">
          Exits that add up to the size of {size} close the trade; fewer leave it open.
        </Typography.Paragraph>
        <Controller
          name="exits"
          control={control}
          render={({ field }) => (
            <ExitsEditor value={field.value} onChange={field.onChange} size={size} errors={errors.exits} />
          )}
        />
      </Form>
    </Modal>
  );
}
