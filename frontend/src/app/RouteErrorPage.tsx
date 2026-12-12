import { Button, Result } from 'antd';
import { Link } from 'react-router-dom';
import { usePageTitle } from '../shared/hooks/usePageTitle';

/**
 * The 500 page (MIG-05, Phase 4 decision 21): the route `errorElement` for a render error of any route group, a failed
 * lazy chunk included. It never shows the error itself (no message, no stack trace).
 */
export function RouteErrorPage() {
  usePageTitle('Something went wrong');
  return (
    <Result
      status="500"
      title="Something went wrong"
      subTitle="This page could not be shown. Reload it in a moment, or go back to the home page."
      extra={
        <Link to="/">
          <Button type="primary">Back to the home page</Button>
        </Link>
      }
    />
  );
}
