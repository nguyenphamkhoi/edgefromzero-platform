import { Button, Divider } from 'antd';
import { useOAuthProviders } from '../api';
import { rememberNext } from '../oauthNext';

/**
 * IDN-08: one button per provider the server has configured; the safe `?next=` of the page is kept for the way back; nothing at all while loading, on an error or when no
 * provider is configured. A button is a full-page link: the server answers `302` to the provider.
 */
export function OAuthButtons() {
  const providers = useOAuthProviders();
  if (!providers.data || providers.data.length === 0) return null;
  return (
    <section aria-label="Other ways to log in" style={{ marginTop: 16 }}>
      <Divider plain>or</Divider>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
        {providers.data.map((provider) => (
          <Button
            key={provider.id}
            href={`/api/v1/auth/oauth/${encodeURIComponent(provider.id)}/start`}
            onClick={() => rememberNext(new URLSearchParams(window.location.search).get('next'))}
            block
          >
            Continue with {provider.name}
          </Button>
        ))}
      </div>
    </section>
  );
}
