package com.edgefromzero.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class UniqueConstraintErrorsTest {

    private final UniqueConstraintErrors registry = new UniqueConstraintErrors();
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(registry);

    @Test
    void find_registeredName_ignoresCase() {
        registry.register("UQ_Users_Email", CommonErrorCode.CONFLICT, "Email is taken.");

        assertThat(registry.find("uq_users_email")).isPresent();
        assertThat(registry.find("other")).isEmpty();
        assertThat(registry.find(null)).isEmpty();
    }

    @Test
    void handleDataIntegrity_registeredUniqueConstraint_usesItsErrorCode() {
        registry.register("uq_threads_slug", TestCode.SLUG_TAKEN, "That slug is taken.");

        var response = handler.handleDataIntegrity(uniqueViolation("uq_threads_slug"));

        assertThat(response.getStatusCode().value()).isEqualTo(422);
        var problem = (org.springframework.http.ProblemDetail) response.getBody();
        assertThat(problem.getProperties()).containsEntry("code", "SLUG_TAKEN");
        assertThat(problem.getDetail()).isEqualTo("That slug is taken.");
    }

    @Test
    void handleDataIntegrity_unregisteredUniqueConstraint_isConflict() {
        var response = handler.handleDataIntegrity(uniqueViolation("uq_unknown"));

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        var problem = (org.springframework.http.ProblemDetail) response.getBody();
        assertThat(problem.getProperties()).containsEntry("code", "CONFLICT");
    }

    @Test
    void handleDataIntegrity_otherViolation_isInternalError() {
        var cause = new ConstraintViolationException(
                "x", new SQLException("x", "23503"), "sql", ConstraintKind.OTHER, "fk");

        var response = handler.handleDataIntegrity(new DataIntegrityViolationException("x", cause));

        assertThat(response.getStatusCode().value()).isEqualTo(500);
    }

    private static DataIntegrityViolationException uniqueViolation(String constraint) {
        var cause = new ConstraintViolationException(
                "duplicate", new SQLException("duplicate", "23505"), "sql", ConstraintKind.UNIQUE, constraint);
        return new DataIntegrityViolationException("duplicate", cause);
    }

    private enum TestCode implements ErrorCode {
        SLUG_TAKEN;

        @Override
        public String code() {
            return name();
        }

        @Override
        public org.springframework.http.HttpStatus status() {
            return org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY;
        }
    }
}
