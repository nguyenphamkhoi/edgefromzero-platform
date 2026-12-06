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

  constructor(status: number, code: string, message: string, fieldErrors: readonly FieldError[] = []) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
  }
}
