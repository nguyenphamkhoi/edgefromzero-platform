package com.edgefromzero.identity.account.application;

/** One-way password hashing (BCrypt, cost 12). */
public interface PasswordHasher {

    String hash(String rawPassword);
}
