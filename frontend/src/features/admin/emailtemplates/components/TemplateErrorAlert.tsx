import { Alert, Button } from 'antd';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';

interface TemplateErrorAlertProps {
  error: unknown;
  /** Loads the newest version into a fresh form; offered after `409 TEMPLATE_VERSION_CONFLICT`. */
  onReload?: () => void;
}

/** A failed save or preview, inline: the server's `detail` names the refused construct of `TEMPLATE_INVALID`. */
export function TemplateErrorAlert({ error, onReload }: TemplateErrorAlertProps) {
  const failure = error instanceof ApiError ? error : undefined;
  const showDetail =
    failure?.detail !== undefined &&
    (failure.code === 'TEMPLATE_INVALID' || failure.code === 'TEMPLATE_VERSION_CONFLICT');
  return (
    <Alert
      type="error"
      role="alert"
      showIcon
      title={failure ? failure.message : errorMessage(undefined)}
      description={showDetail ? failure.detail : undefined}
      action={
        failure?.code === 'TEMPLATE_VERSION_CONFLICT' && onReload ? (
          <Button size="small" onClick={onReload}>
            Load the latest version
          </Button>
        ) : undefined
      }
      style={{ marginBottom: 16 }}
    />
  );
}
