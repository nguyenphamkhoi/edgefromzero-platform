/** The one place that maps API error codes to English messages. Features add their codes here. */
const messages: Record<string, string> = {
  VALIDATION_FAILED: 'Please check the highlighted fields.',
  UNAUTHENTICATED: 'Please log in to continue.',
  REFRESH_TOKEN_INVALID: 'Your session has expired. Please log in again.',
  TOKEN_REUSED: 'Your session ended; log in again.',
  FORBIDDEN: 'You do not have permission to do that.',
  NOT_FOUND: 'We could not find what you asked for.',
  MALFORMED_REQUEST: 'We could not read that request. Please try again.',
  METHOD_NOT_ALLOWED: 'That action is not available.',
  UNSUPPORTED_MEDIA_TYPE: 'That kind of content is not supported.',
  CONFLICT: 'That conflicts with the current state. Please refresh and try again.',
  RATE_LIMITED: 'Too many requests. Please wait a moment and try again.',
  INTERNAL_ERROR: 'Something went wrong on our side. Please try again.',
  IMAGE_INVALID: 'That file is not a valid image.',
  IMAGE_TOO_LARGE: 'That image is too large (at most 10 MB).',
  QUOTA_EXCEEDED: 'You have used all your storage space.',
  STORAGE_KEY_INVALID: 'That file location is not valid.',
  HANDLE_INVALID: 'Use 3 to 20 lowercase letters, digits or underscores.',
  HANDLE_RESERVED: 'That handle is reserved. Please choose another.',
  HANDLE_TAKEN: 'That handle is already taken. Please choose another.',
  HANDLE_CHANGE_TOO_SOON: 'You changed your handle recently. You can change it again 30 days after the last change.',
  PASSWORD_TOO_WEAK: 'That password is too common or too weak. Please choose another.',
  INVALID_CREDENTIALS: 'The email or password is not correct.',
  TOKEN_INVALID: 'This link is invalid or expired.',
  TOO_MANY_REQUESTS: 'Too many attempts. Please wait a moment and try again.',
};

export const GENERIC_ERROR_MESSAGE = 'Something went wrong. Please try again.';

/** `retryAfterSeconds` (the `Retry-After` of a 429) makes the rate-limit message name the wait. */
export function errorMessage(code: string | undefined, retryAfterSeconds?: number): string {
  if (code === 'RATE_LIMITED' && retryAfterSeconds) {
    const minutes = Math.ceil(retryAfterSeconds / 60);
    const wait =
      retryAfterSeconds < 60 ? `${retryAfterSeconds} seconds` : `${minutes} minute${minutes === 1 ? '' : 's'}`;
    return `Too many attempts. Please wait ${wait} and try again.`;
  }
  return (code && messages[code]) || GENERIC_ERROR_MESSAGE;
}
