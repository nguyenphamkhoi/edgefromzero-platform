import { Alert, Button, Form, Input, Modal, Radio, Typography } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useReportContent } from '../api';
import { REPORT_TEXT_MAX, reportSchema, type ReportFormData, type ReportFormValues } from '../schemas';
import { REPORT_REASONS, type ReportTargetType } from '../types';

export interface ReportDialogProps {
  targetType: ReportTargetType;
  targetId: string;
  /** "Report this thread", "Report reply #3" or "Report @bob". */
  title: string;
  onClose: () => void;
}

/** The success text of a filed Report (FRM-12 §6). */
export const REPORT_THANKS = 'Thanks, a Moderator will look at it.';

/**
 * FRM-12: report a thread, a reply or a member with a reason and an optional text (required for "Other"). The modal
 * keeps the focus inside while open and gives it back to the button that opened it; Escape and Cancel close it.
 */
export function ReportDialog({ targetType, targetId, title, onClose }: ReportDialogProps) {
  const report = useReportContent();
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<ReportFormValues, unknown, ReportFormData>({
    resolver: zodResolver(reportSchema),
    defaultValues: { text: '' },
  });

  const submit = (values: ReportFormData) =>
    report.mutate({ targetType, targetId, reason: values.reason, text: values.text || undefined });

  return (
    <Modal
      title={title}
      open
      onCancel={onClose}
      footer={
        report.isSuccess ? (
          <Button type="primary" onClick={onClose}>
            Close
          </Button>
        ) : (
          <>
            <Button onClick={onClose}>Cancel</Button>
            <Button type="primary" loading={report.isPending} onClick={() => void handleSubmit(submit)()}>
              Send report
            </Button>
          </>
        )
      }
      destroyOnHidden
    >
      {report.isSuccess ? (
        <Typography.Paragraph role="status">{REPORT_THANKS}</Typography.Paragraph>
      ) : (
        <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
          {report.error && (
            <Alert
              type="error"
              role="alert"
              showIcon
              title={report.error instanceof ApiError ? report.error.message : errorMessage(undefined)}
              style={{ marginBottom: 16 }}
            />
          )}
          <Typography.Paragraph type="secondary">
            Moderators see your report; the author is never told who reported.
          </Typography.Paragraph>
          <Controller
            name="reason"
            control={control}
            render={({ field }) => (
              <Form.Item
                label={<span id="report-reason-label">Reason</span>}
                validateStatus={errors.reason ? 'error' : ''}
                help={errors.reason?.message}
              >
                <Radio.Group
                  aria-labelledby="report-reason-label"
                  aria-invalid={!!errors.reason}
                  value={field.value}
                  onChange={(e) => field.onChange(e.target.value)}
                  options={REPORT_REASONS.map(({ value, label }) => ({ value, label }))}
                />
              </Form.Item>
            )}
          />
          <Controller
            name="text"
            control={control}
            render={({ field }) => (
              <Form.Item
                label="Details (required for Other)"
                htmlFor="report-text"
                validateStatus={errors.text ? 'error' : ''}
                help={errors.text?.message}
              >
                <Input.TextArea
                  id="report-text"
                  value={field.value}
                  onChange={field.onChange}
                  onBlur={field.onBlur}
                  ref={field.ref}
                  rows={3}
                  count={{ show: true, max: REPORT_TEXT_MAX }}
                  aria-invalid={!!errors.text}
                />
              </Form.Item>
            )}
          />
        </Form>
      )}
    </Modal>
  );
}
