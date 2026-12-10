import { Alert, Button, Checkbox, Space, Typography } from 'antd';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useTotpConfirm, useTotpSetup, useTotpStatus } from '../api';
import { CodeForm } from '../components/CodeForm';
import { confirmSchema, groupSecret } from '../schemas';
import type { SetupResponse } from '../types';

function download(text: string) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/plain' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = 'edgefromzero-recovery-codes.txt';
  link.click();
  URL.revokeObjectURL(url);
}

function RecoveryCodes({ codes }: { codes: string[] }) {
  const navigate = useNavigate();
  const [saved, setSaved] = useState(false);
  const [copied, setCopied] = useState(false);
  const text = codes.join('\n');

  async function copy() {
    await navigator.clipboard.writeText(text);
    setCopied(true);
  }

  return (
    <>
      <Alert
        type="success"
        showIcon
        title="Two-factor authentication is on."
        description="Save these recovery codes now. Each works once if you lose your phone, and they are not shown again."
        style={{ marginBottom: 16 }}
      />
      <ul aria-label="Recovery codes" style={{ fontFamily: 'monospace', fontSize: 16, listStyle: 'none', padding: 0 }}>
        {codes.map((code) => (
          <li key={code}>{code}</li>
        ))}
      </ul>
      <Space style={{ marginBottom: 16 }}>
        <Button onClick={() => void copy()}>{copied ? 'Copied' : 'Copy'}</Button>
        <Button onClick={() => download(text + '\n')}>Download as text</Button>
      </Space>
      <div style={{ marginBottom: 16 }}>
        <Checkbox checked={saved} onChange={(e) => setSaved(e.target.checked)}>
          I saved them
        </Checkbox>
      </div>
      <Button type="primary" disabled={!saved} onClick={() => void navigate('/account/security', { replace: true })}>
        Done
      </Button>
    </>
  );
}

function SecretStep({ setup }: { setup: SetupResponse }) {
  const confirm = useTotpConfirm();
  const [copied, setCopied] = useState(false);

  if (confirm.isSuccess) return <RecoveryCodes codes={confirm.data.recoveryCodes ?? []} />;

  async function copy() {
    await navigator.clipboard.writeText(setup.secret ?? '');
    setCopied(true);
  }

  return (
    <>
      <Typography.Paragraph>
        Add this account to an authenticator app (any app that supports time-based codes): type the secret, or open the
        link on your phone.
      </Typography.Paragraph>
      <Typography.Paragraph>
        <span style={{ fontFamily: 'monospace', fontSize: 18 }} aria-label="Secret">
          {groupSecret(setup.secret ?? '')}
        </span>{' '}
        <Button size="small" onClick={() => void copy()}>
          {copied ? 'Copied' : 'Copy'}
        </Button>
      </Typography.Paragraph>
      <Typography.Paragraph>
        <a href={setup.otpauthUrl}>Open in authenticator app</a>
      </Typography.Paragraph>
      <CodeForm
        id="totp-confirm-code"
        label="Code from the app"
        submitLabel="Turn on"
        schema={confirmSchema}
        pending={confirm.isPending}
        error={confirm.error}
        onSubmit={(code) => confirm.mutate({ code })}
      />
    </>
  );
}

/** IDN-09: turning two-factor authentication on. A staff account without it is sent here from every other page. */
export function TotpSetupPage() {
  usePageTitle('Set up two-factor authentication');
  const status = useTotpStatus();
  const setup = useTotpSetup();

  let body;
  if (status.isPending) {
    body = <PageSpinner />;
  } else if (status.data?.enabled && !setup.data) {
    body = (
      <Alert
        type="info"
        showIcon
        title="Two-factor authentication is already on."
        description={<Link to="/account/security">Back to security</Link>}
      />
    );
  } else if (setup.data) {
    body = <SecretStep setup={setup.data} />;
  } else {
    body = (
      <>
        <Typography.Paragraph>
          You will need an authenticator app on your phone. You get a secret to add to it, then confirm with one code.
        </Typography.Paragraph>
        {setup.isError && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={setup.error instanceof ApiError ? setup.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Button type="primary" loading={setup.isPending} onClick={() => setup.mutate()}>
          Start setup
        </Button>
      </>
    );
  }

  return (
    <div style={{ maxWidth: 520 }}>
      <Typography.Title level={2}>Set up two-factor authentication</Typography.Title>
      {body}
    </div>
  );
}
