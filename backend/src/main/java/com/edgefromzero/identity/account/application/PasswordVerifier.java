package com.edgefromzero.identity.account.application;

/** One BCrypt comparison of a typed password with a stored hash. */
public interface PasswordVerifier {

    boolean matches(String rawPassword, String passwordHash);
}
