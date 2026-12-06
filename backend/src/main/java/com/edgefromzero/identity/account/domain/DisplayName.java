package com.edgefromzero.identity.account.domain;

/** A display name: trimmed, 1 to 50 characters, plain text (no control characters, no angle brackets). */
public record DisplayName(String value) {

    public static final int MAX_LENGTH = 50;

    public DisplayName {
        if (value == null) {
            throw reject();
        }
        value = value.trim();
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > MAX_LENGTH || value.chars().anyMatch(DisplayName::forbidden)) {
            throw reject();
        }
    }

    private static boolean forbidden(int c) {
        return Character.isISOControl(c) || c == '<' || c == '>';
    }

    private static RegistrationRejectedException reject() {
        return new RegistrationRejectedException(
                RegistrationProblem.DISPLAY_NAME_INVALID, "The display name must be 1 to 50 characters of plain text.");
    }
}
