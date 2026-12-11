package com.edgefromzero.identity.totp.application;

/** Encrypts the TOTP secret at rest (AES-256-GCM, ADR 0008). */
public interface SecretCipher {

    byte[] encrypt(byte[] plain);

    byte[] decrypt(byte[] stored);
}
