import { Button } from 'antd';
import { useState, type ReactNode } from 'react';
import { ConfirmActionDialog } from './ConfirmActionDialog';

interface ActionMutation {
  isPending: boolean;
  error: unknown;
  mutate: (variables: void, options?: { onSuccess?: () => void }) => void;
  reset: () => void;
}

interface ConfirmButtonProps {
  label: string;
  title: string;
  danger?: boolean;
  disabled?: boolean;
  mutation: ActionMutation;
  children: ReactNode;
}

/** A button that opens the confirmation dialog of one admin action and runs it on confirm. */
export function ConfirmButton({ label, title, danger, disabled, mutation, children }: ConfirmButtonProps) {
  const [open, setOpen] = useState(false);

  function cancel() {
    mutation.reset();
    setOpen(false);
  }

  return (
    <>
      <Button danger={danger} disabled={disabled} onClick={() => setOpen(true)}>
        {label}
      </Button>
      <ConfirmActionDialog
        title={title}
        okText={label}
        danger={danger}
        open={open}
        pending={mutation.isPending}
        error={mutation.error}
        onConfirm={() => mutation.mutate(undefined, { onSuccess: () => setOpen(false) })}
        onCancel={cancel}
      >
        {children}
      </ConfirmActionDialog>
    </>
  );
}
