import { Modal, Typography } from 'antd';
import { useStartNewsletterSend } from '../api';
import type { NewsletterIssueView } from '../types';
import { IssueErrorAlert } from './IssueErrorAlert';

interface SendConfirmDialogProps {
  issue: NewsletterIssueView;
  open: boolean;
  onClose: () => void;
  /** Called with the issue the server answered (`SENDING`, with its `recipientCount`). */
  onSent: (issue: NewsletterIssueView) => void;
}

/**
 * "Send to subscribers?": the number of recipients is fixed by the server when the send starts, so the dialog says who
 * gets the issue and that the send cannot be undone; nothing is sent before the confirm button.
 */
export function SendConfirmDialog({ issue, open, onClose, onSent }: SendConfirmDialogProps) {
  const send = useStartNewsletterSend(issue.id);

  function close() {
    send.reset();
    onClose();
  }

  return (
    <Modal
      title="Send this issue to the subscribers?"
      open={open}
      okText="Send to subscribers"
      cancelText="Cancel"
      okButtonProps={{ loading: send.isPending }}
      onOk={() =>
        send.mutate(undefined, {
          onSuccess: (sent) => {
            onSent(sent);
            close();
          },
        })
      }
      onCancel={close}
      destroyOnHidden
    >
      <Typography.Paragraph>
        <Typography.Text strong>{issue.subject}</Typography.Text> goes to every confirmed subscriber. The number of
        recipients is fixed when the send starts, and the send cannot be undone.
      </Typography.Paragraph>
      <IssueErrorAlert error={send.error} />
    </Modal>
  );
}
