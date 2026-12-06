package com.edgefromzero.common.error;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Registry of unique constraint names and the business error each one means. A module registers its constraints at
 * start-up; a violation of an unregistered constraint is answered as {@code 409 CONFLICT}.
 */
@Component
public class UniqueConstraintErrors {

    private final Map<String, BusinessError> errors = new ConcurrentHashMap<>();

    /** A registered answer: the code and the message shown to the client. */
    public record BusinessError(ErrorCode errorCode, String message) {}

    public void register(String constraintName, ErrorCode errorCode, String message) {
        errors.put(constraintName.toLowerCase(java.util.Locale.ROOT), new BusinessError(errorCode, message));
    }

    public Optional<BusinessError> find(String constraintName) {
        if (constraintName == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(errors.get(constraintName.toLowerCase(java.util.Locale.ROOT)));
    }
}
