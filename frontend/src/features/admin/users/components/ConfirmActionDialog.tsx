import { Alert, Modal } from 'antd';
import type { ReactNode } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';

interface ConfirmActionDialogProps {
  title: string;
  okText: string;
  danger?: boolean;
  open: boolean;
  pending: boolean;
  error: unknown;
  children: ReactNode;
  onConfirm: () => void;
  onCancel: () => void;
}

/** A confirmation step for one admin action; the server's refusal shows inside the dialog. */
export function ConfirmActionDialog({
  title,
  okText,
  danger,
  open,
  pending,
  error,
  children,
  onConfirm,
  onCancel,
}: ConfirmActionDialogProps) {
  return (
    <Modal
      title={title}
      open={open}
      okText={okText}
      cancelText="Cancel"
      okButtonProps={{ danger, loading: pending }}
      onOk={onConfirm}
      onCancel={onCancel}
      destroyOnHidden
    >
      {children}
      {error !== null && error !== undefined && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginTop: 16 }}
        />
      )}
    </Modal>
  );
}
