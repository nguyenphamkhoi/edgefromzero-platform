import { Alert, Button, Modal, Typography } from 'antd';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { GENERIC_ERROR_MESSAGE } from '../../../shared/api/errorMessages';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { TotpSection } from '../../totp/components/TotpSection';
import { useLogoutEverywhere } from '../api';
import { ChangeEmailForm } from '../components/ChangeEmailForm';
import { ChangePasswordForm } from '../components/ChangePasswordForm';
import { LinkedLogins } from '../components/LinkedLogins';
import { SessionsList } from '../components/SessionsList';

export function SecurityPage() {
  usePageTitle('Security');
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const logoutEverywhere = useLogoutEverywhere();

  function confirm() {
    logoutEverywhere.mutate(undefined, {
      onSuccess: () => {
        setOpen(false);
        void navigate('/');
      },
    });
  }

  return (
    <>
      <Typography.Title level={2}>Security</Typography.Title>
      <TotpSection />
      <ChangePasswordForm />
      <ChangeEmailForm />
      <LinkedLogins />
      <SessionsList />
      <Typography.Title level={4}>Log out everywhere</Typography.Title>
      <Typography.Paragraph>
        Log out of this browser and every other browser or device where you are signed in. A device may keep working for
        up to 15 minutes until its short-lived access ends.
      </Typography.Paragraph>
      <Button danger onClick={() => setOpen(true)}>
        Log out everywhere
      </Button>
      <Modal
        title="Log out everywhere?"
        open={open}
        okText="Log out everywhere"
        okButtonProps={{ danger: true, loading: logoutEverywhere.isPending }}
        cancelText="Cancel"
        onOk={confirm}
        onCancel={() => setOpen(false)}
      >
        <Typography.Paragraph>
          Every session of your account ends, including this one. You will need to log in again everywhere.
        </Typography.Paragraph>
        {logoutEverywhere.error && (
          <Alert
            type="error"
            showIcon
            message={
              logoutEverywhere.error instanceof ApiError ? logoutEverywhere.error.message : GENERIC_ERROR_MESSAGE
            }
          />
        )}
      </Modal>
    </>
  );
}
