package com.edgefromzero.identity.account.application;

/** What a guest sent to register. The password and the email never reach a log through {@code toString()}. */
public record RegisterCommand(
        String email, String password, String displayName, String handle, String website, String captchaToken) {

    @Override
    public String toString() {
        return "RegisterCommand[***]";
    }
}
