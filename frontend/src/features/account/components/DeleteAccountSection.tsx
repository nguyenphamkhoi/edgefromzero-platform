import { Alert, Button, Form, Input, Modal, Typography } from 'antd';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { forgetSession } from '../../../shared/auth/logout';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useRequestDeletion } from '../api';
import { deleteAccountSchema, type DeleteAccountFormData, type DeleteAccountFormValues } from '../schemas';

/** The "Delete my account" section of the privacy page (IDN-13). */
export function DeleteAccountSection() {
  const navigate = useNavigate();
  const deletion = useRequestDeletion();
  const [confirming, setConfirming] = useState(false);
  const [password, setPassword] = useState('');
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<DeleteAccountFormValues, unknown, DeleteAccountFormData>({
    resolver: zodResolver(deleteAccountSchema),
    defaultValues: { password: '' },
  });

  function ask(values: DeleteAccountFormData) {
    setPassword(values.password);
    deletion.reset();
    setConfirming(true);
  }

  function confirm() {
    deletion.mutate(password === '' ? {} : { password }, {
      onSuccess: (scheduled) => {
        setConfirming(false);
        void navigate('/login', { replace: true, state: { deletionDueAt: scheduled.deletionDueAt } });
        forgetSession();
      },
      onError: () => setConfirming(false),
    });
  }

  const failure = deletion.error;

  return (
    <section aria-labelledby="delete-account-heading" style={{ marginTop: 32 }}>
      <Typography.Title level={4} id="delete-account-heading">
        Delete my account
      </Typography.Title>
      <Typography.Paragraph>
        Your account is deleted 7 days after you confirm. Log in at any time before then and the deletion is cancelled.
      </Typography.Paragraph>
      <Typography.Paragraph>
        <strong>What is deleted:</strong> your profile, your login and sessions, your emails and your data export files;
        the email address becomes free to register again. <strong>What is kept:</strong> your forum posts stay under
        &quot;Deleted member&quot; without your profile.
      </Typography.Paragraph>
      {failure && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={failure instanceof ApiError ? failure.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(ask)(e)} style={{ maxWidth: 420 }}>
        <Controller
          name="password"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Current password"
              htmlFor="delete-account-password"
              extra="Leave empty if you sign in only with Google or GitHub."
              validateStatus={errors.password ? 'error' : ''}
              help={errors.password?.message}
            >
              <Input.Password
                {...field}
                id="delete-account-password"
                autoComplete="current-password"
                aria-invalid={!!errors.password}
              />
            </Form.Item>
          )}
        />
        <Button danger htmlType="submit">
          Delete my account
        </Button>
      </Form>
      <Modal
        title="Delete your account?"
        open={confirming}
        okText="Yes, delete my account"
        okButtonProps={{ danger: true, loading: deletion.isPending }}
        cancelText="Keep my account"
        onOk={confirm}
        onCancel={() => setConfirming(false)}
      >
        <Typography.Paragraph>
          You will be logged out everywhere now. Your account and personal data are deleted in 7 days unless you log in
          before then.
        </Typography.Paragraph>
      </Modal>
    </section>
  );
}
