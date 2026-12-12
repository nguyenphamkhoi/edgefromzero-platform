import { Alert, Modal, Typography } from 'antd';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useDismissReportsInBulk } from '../api';
import { targetKey, type BulkDismissal, type DismissTarget } from '../types';

/** A selected queue row: the target to dismiss and the snippet that names it in the summary. */
export interface SelectedTarget extends DismissTarget {
  snippet: string;
}

interface BulkDismissDialogProps {
  open: boolean;
  targets: SelectedTarget[];
  onCancel: () => void;
  onDone: (result: BulkDismissal) => void;
}

function plural(count: number, word: string): string {
  return `${count} ${count === 1 ? word : `${word}s`}`;
}

/** ADM-04: confirms "Dismiss selected" with the count; the server's refusal of the whole call shows inside. */
export function BulkDismissDialog({ open, targets, onCancel, onDone }: BulkDismissDialogProps) {
  const dismiss = useDismissReportsInBulk();
  const cancel = () => {
    dismiss.reset();
    onCancel();
  };
  const confirm = () =>
    dismiss.mutate(
      targets.map(({ targetType, targetId }) => ({ targetType, targetId })),
      {
        onSuccess: (result) => {
          dismiss.reset();
          onDone(result);
        },
      },
    );

  return (
    <Modal
      title="Dismiss the selected reports?"
      open={open}
      okText={`Dismiss ${plural(targets.length, 'item')}`}
      cancelText="Cancel"
      okButtonProps={{ loading: dismiss.isPending }}
      onOk={confirm}
      onCancel={cancel}
      destroyOnHidden
    >
      <Typography.Paragraph>
        The open reports of {plural(targets.length, 'item')} will be closed as dismissed; the content stays as it is.
        Items another Moderator decided meanwhile are skipped.
      </Typography.Paragraph>
      {dismiss.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={dismiss.error instanceof ApiError ? dismiss.error.message : errorMessage(undefined)}
        />
      )}
    </Modal>
  );
}

interface BulkDismissSummaryProps {
  result: BulkDismissal;
  /** The snippets of the targets sent, to name the skipped ones. */
  snippets: Map<string, string>;
  onClose: () => void;
}

/** The result of a bulk dismissal: the count and each skipped target with a readable reason. */
export function BulkDismissSummary({ result, snippets, onClose }: BulkDismissSummaryProps) {
  const title = `${plural(result.dismissed, 'item')} dismissed${
    result.skipped.length > 0 ? `, ${result.skipped.length} skipped` : ''
  }.`;
  return (
    <Alert
      type={result.skipped.length > 0 ? 'warning' : 'success'}
      role="status"
      showIcon
      closable
      onClose={onClose}
      title={title}
      description={
        result.skipped.length > 0 ? (
          <ul aria-label="Skipped items" style={{ margin: 0, paddingInlineStart: 20 }}>
            {result.skipped.map((skipped) => (
              <li key={targetKey(skipped)}>
                {snippets.get(targetKey(skipped)) ?? skipped.targetId}: {errorMessage(skipped.code)}
              </li>
            ))}
          </ul>
        ) : undefined
      }
      style={{ marginBottom: 16 }}
    />
  );
}
