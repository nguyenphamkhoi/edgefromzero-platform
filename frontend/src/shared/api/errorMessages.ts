/** The one place that maps API error codes to English messages. Features add their codes here. */
const messages: Record<string, string> = {
  VALIDATION_FAILED: 'Please check the highlighted fields.',
  UNAUTHENTICATED: 'Please log in to continue.',
  REFRESH_TOKEN_INVALID: 'Your session has expired. Please log in again.',
  TOKEN_REUSED: 'Your session was closed for safety. Please log in again.',
  FORBIDDEN: 'You do not have permission to do that.',
  NOT_FOUND: 'We could not find what you asked for.',
  TOO_MANY_REQUESTS: 'Too many attempts. Please wait a moment and try again.',
};

export const GENERIC_ERROR_MESSAGE = 'Something went wrong. Please try again.';

export function errorMessage(code: string | undefined): string {
  return (code && messages[code]) || GENERIC_ERROR_MESSAGE;
}
