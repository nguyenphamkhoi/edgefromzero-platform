import { Alert, Spin, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { tokenFromHash } from '../../auth/tokenFromHash';
import { useDownloadExport } from '../api';
import { saveFile } from '../saveFile';

/** `/account/export#token=...`: the emailed link. The token is single-use, so it is posted once and the ZIP saved once. */
export function ExportDownloadPage() {
  usePageTitle('Download your data');
  const { hash } = useLocation();
  const token = tokenFromHash(hash);
  const download = useDownloadExport();
  const { mutate } = download;
  const sent = useRef(false);
  const saved = useRef(false);
  const heading = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    if (!token || sent.current) return;
    sent.current = true;
    mutate({ token });
  }, [token, mutate]);

  useEffect(() => {
    if (!download.data || saved.current) return;
    saved.current = true;
    saveFile(download.data);
  }, [download.data]);

  const failed = !token || download.isError;
  const done = download.isSuccess;
  useEffect(() => {
    if (failed || done) heading.current?.focus();
  }, [failed, done]);

  if (done) {
    return (
      <div role="status" style={{ maxWidth: 480, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          Your download has started
        </h2>
        <Typography.Paragraph>
          The file is a ZIP with everything we hold about you. This link works only once, so keep the file somewhere
          safe.
        </Typography.Paragraph>
        <Link to="/account/privacy">Back to privacy</Link>
      </div>
    );
  }

  if (failed) {
    const detail =
      download.error instanceof ApiError && download.error.code !== 'TOKEN_INVALID'
        ? download.error.message
        : errorMessage('TOKEN_INVALID');
    return (
      <div style={{ maxWidth: 480, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          This link is invalid or expired
        </h2>
        <Alert type="error" role="alert" showIcon title={detail} style={{ marginBottom: 16 }} />
        <Typography.Paragraph>
          Each link works once and for 24 hours. You can ask for a new export on the privacy page.
        </Typography.Paragraph>
        <Link to="/account/privacy">Go to privacy</Link>
      </div>
    );
  }

  return (
    <div role="status" aria-live="polite" style={{ maxWidth: 480, margin: '0 auto' }}>
      <Typography.Title level={2}>Preparing your download</Typography.Title>
      <Spin />
    </div>
  );
}
