package com.edgefromzero.identity.totp.infrastructure;

import com.edgefromzero.identity.login.application.MfaRequirement;
import com.edgefromzero.identity.totp.application.SecretCipher;
import com.edgefromzero.identity.totp.application.TotpStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Beans of the two-factor feature: the secret cipher (key from {@code TOTP_ENCRYPTION_KEY}) and the login's real check. */
@Configuration(proxyBeanMethods = false)
class TotpConfig {

    @Bean
    SecretCipher secretCipher(
            @Value("${platform.totp.encryption-key:}") String configured,
            @Value("${platform.totp.generate-missing-key:false}") boolean generateMissing,
            @Value("${platform.totp.key-file:./.local/totp.key}") Path keyFile) {
        return new AesGcmSecretCipher(resolveKey(configured, generateMissing, keyFile));
    }

    @Bean
    MfaRequirement mfaRequirement(TotpStore store) {
        return store::isEnabled;
    }

    /**
     * The key comes from the variable; with no variable, only the local profile (generate-missing-key) reads or creates
     * {@code keyFile}. Anywhere else a missing or malformed key stops the start.
     */
    static byte[] resolveKey(String configured, boolean generateMissing, Path keyFile) {
        if (configured != null && !configured.isBlank()) {
            return decode(configured, "TOTP_ENCRYPTION_KEY");
        }
        if (!generateMissing) {
            throw new IllegalStateException(
                    "TOTP_ENCRYPTION_KEY is not set: set it to 32 random bytes in Base64 (openssl rand -base64 32).");
        }
        try {
            if (Files.exists(keyFile)) {
                return decode(Files.readString(keyFile).trim(), keyFile.toString());
            }
            var key = new byte[32];
            new SecureRandom().nextBytes(key);
            var parent = keyFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(keyFile, Base64.getEncoder().encodeToString(key) + System.lineSeparator());
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read or write the local TOTP key " + keyFile, e);
        }
    }

    private static byte[] decode(String base64, String source) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(source + " is not valid Base64.", e);
        }
        if (key.length != 32) {
            throw new IllegalStateException(source + " must be 32 bytes in Base64, not " + key.length + ".");
        }
        return key;
    }
}
