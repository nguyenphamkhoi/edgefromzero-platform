import { GENERIC_ERROR_MESSAGE, errorMessage } from './errorMessages';

describe('errorMessage', () => {
  it('gives the English message when the code is an API error code', () => {
    expect(errorMessage('TEMPLATE_INVALID')).toBe('That template is not valid. Check its placeholders and try again.');
  });

  it('gives the message when the code comes from outside a problem document', () => {
    expect(errorMessage('OAUTH_FAILED')).toBe(
      'We could not sign you in with that provider. Try again or use another way to log in.',
    );
  });

  it('gives the generic message when the code is unknown or missing', () => {
    expect(errorMessage('NO_SUCH_CODE')).toBe(GENERIC_ERROR_MESSAGE);
    expect(errorMessage('toString')).toBe(GENERIC_ERROR_MESSAGE);
    expect(errorMessage(undefined)).toBe(GENERIC_ERROR_MESSAGE);
  });

  it('names the wait when the code is RATE_LIMITED with a Retry-After', () => {
    expect(errorMessage('RATE_LIMITED', 30)).toBe('Too many attempts. Please wait 30 seconds and try again.');
    expect(errorMessage('RATE_LIMITED', 120)).toBe('Too many attempts. Please wait 2 minutes and try again.');
  });
});
