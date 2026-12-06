package com.edgefromzero.common.error;

import com.edgefromzero.common.storage.StorageErrorCode;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns every exception into an RFC 7807 {@code ProblemDetail} with a {@code code}. Business errors keep their own
 * status and code; anything unexpected is a 500 without a message or stack trace.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final UniqueConstraintErrors uniqueConstraintErrors;

    public GlobalExceptionHandler(UniqueConstraintErrors uniqueConstraintErrors) {
        this.uniqueConstraintErrors = uniqueConstraintErrors;
    }

    /** One rejected field of a request. */
    public record FieldProblem(String field, String message) {}

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Object> handleBusiness(BusinessException exception) {
        return respond(Problems.of(exception.errorCode(), exception.getMessage()));
    }

    @ExceptionHandler(RateLimitedException.class)
    ResponseEntity<Object> handleRateLimited(RateLimitedException exception) {
        var problem = Problems.of(exception.errorCode(), exception.getMessage());
        return ResponseEntity.status(problem.getStatus())
                .header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
                .contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Object> handleDataIntegrity(DataIntegrityViolationException exception) {
        var violation = findCause(exception, org.hibernate.exception.ConstraintViolationException.class);
        if (violation != null && violation.getKind() == ConstraintKind.UNIQUE) {
            var registered = uniqueConstraintErrors.find(violation.getConstraintName());
            if (registered.isPresent()) {
                return respond(Problems.of(
                        registered.get().errorCode(), registered.get().message()));
            }
            return respond(Problems.of(CommonErrorCode.CONFLICT, "The request conflicts with existing data."));
        }
        if (violation == null && UNIQUE_VIOLATION_SQL_STATE.equals(sqlState(exception))) {
            return respond(Problems.of(CommonErrorCode.CONFLICT, "The request conflicts with existing data."));
        }
        return handleUnexpected(exception);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException exception) {
        var errors = exception.getConstraintViolations().stream()
                .map(v -> new FieldProblem(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return respond(validationProblem(errors));
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Object> handleAuthentication(AuthenticationException exception) {
        return respond(Problems.of(CommonErrorCode.UNAUTHENTICATED, "Authentication is required."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> handleAccessDenied(AccessDeniedException exception) {
        return respond(Problems.of(CommonErrorCode.FORBIDDEN, "You are not allowed to do this."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception exception) {
        log.error("Unhandled exception", exception);
        return respond(Problems.of(CommonErrorCode.INTERNAL_ERROR, "An unexpected error occurred."));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = ex.getBindingResult().getAllErrors().stream()
                .map(error -> new FieldProblem(
                        error instanceof FieldError field ? field.getField() : error.getObjectName(),
                        String.valueOf(error.getDefaultMessage())))
                .toList();
        return respond(validationProblem(errors));
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldProblem(
                                result.getMethodParameter().getParameterName() == null
                                        ? "parameter"
                                        : result.getMethodParameter().getParameterName(),
                                String.valueOf(error.getDefaultMessage()))))
                .toList();
        return respond(validationProblem(errors));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(Problems.of(CommonErrorCode.MALFORMED_REQUEST, "The request body could not be read."));
    }

    @Override
    protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var response = respond(Problems.of(CommonErrorCode.METHOD_NOT_ALLOWED, "This method is not supported here."));
        var allowed = ex.getSupportedHttpMethods();
        if (allowed == null || allowed.isEmpty()) {
            return response;
        }
        var allowHeaders = new HttpHeaders();
        allowHeaders.setAllow(allowed);
        return ResponseEntity.status(response.getStatusCode())
                .headers(allowHeaders)
                .contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
                .body(response.getBody());
    }

    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(Problems.of(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "This content type is not supported."));
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(Problems.of(StorageErrorCode.IMAGE_TOO_LARGE, "The upload is too large (at most 10 MB)."));
    }

    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(
            NoResourceFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return notFound();
    }

    @Override
    protected ResponseEntity<Object> handleNoHandlerFoundException(
            NoHandlerFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return notFound();
    }

    /** Every other framework exception (missing parameter, type mismatch, ...): a problem document with a code. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        var response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem && !hasCode(problem)) {
            var server = statusCode.is5xxServerError();
            problem.setProperty(
                    Problems.CODE,
                    (server ? CommonErrorCode.INTERNAL_ERROR : CommonErrorCode.MALFORMED_REQUEST).code());
            if (server) {
                problem.setDetail("An unexpected error occurred.");
            }
        }
        return response;
    }

    private static boolean hasCode(ProblemDetail problem) {
        return problem.getProperties() != null && problem.getProperties().containsKey(Problems.CODE);
    }

    private ResponseEntity<Object> notFound() {
        return respond(Problems.of(CommonErrorCode.NOT_FOUND, "The resource was not found."));
    }

    private static ProblemDetail validationProblem(List<FieldProblem> errors) {
        var problem = Problems.of(CommonErrorCode.VALIDATION_FAILED, "The request is not valid.");
        problem.setProperty("errors", errors);
        return problem;
    }

    private static ResponseEntity<Object> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus())
                .contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static <T extends Throwable> T findCause(Throwable throwable, Class<T> type) {
        for (var current = throwable; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return null;
    }

    private static String sqlState(Throwable throwable) {
        var sql = findCause(throwable, java.sql.SQLException.class);
        return sql == null ? null : sql.getSQLState();
    }
}
