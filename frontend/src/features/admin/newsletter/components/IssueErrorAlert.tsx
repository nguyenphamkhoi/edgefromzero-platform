import { Alert, Button } from 'antd';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';

interface IssueErrorAlertProps {
  error: unknown;
  /** Loads the newest version of the issue; offered after `409 CONFLICT` and `409 ISSUE_NOT_EDITABLE`. */
  onReload?: () => void;
}

const RELOAD_CODES = new Set(['CONFLICT', 'ISSUE_NOT_EDITABLE', 'ISSUE_NOT_SENDABLE']);

/** A failed request on an issue, inline, with the English message of its error code. */
export function IssueErrorAlert({ error, onReload }: IssueErrorAlertProps) {
  if (error === null || error === undefined) return null;
  const failure = error instanceof ApiError ? error : undefined;
  return (
    <Alert
      type="error"
      role="alert"
      showIcon
      title={failure ? failure.message : errorMessage(undefined)}
      action={
        failure && RELOAD_CODES.has(failure.code) && onReload ? (
          <Button size="small" onClick={onReload}>
            Load the latest version
          </Button>
        ) : undefined
      }
      style={{ marginBottom: 16 }}
    />
  );
}
