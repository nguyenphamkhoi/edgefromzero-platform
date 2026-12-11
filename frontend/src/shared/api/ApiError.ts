/** One field problem of a `VALIDATION_FAILED` answer. */
export interface FieldError {
  field: string;
  message: string;
}

/** A failed API call: the HTTP status and the `code` of the RFC 7807 ProblemDetail (empty when there is none). */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  /** Per-field problems of a `VALIDATION_FAILED` answer (empty for every other error). */
  readonly fieldErrors: readonly FieldError[];

  /** Seconds to wait, from the `Retry-After` header of a `429` (undefined when absent). */
  readonly retryAfter: number | undefined;

  constructor(
    status: number,
    code: string,
    message: string,
    fieldErrors: readonly FieldError[] = [],
    retryAfter?: number,
  ) {
    super(message);
    this.retryAfter = retryAfter;
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
  }
}
