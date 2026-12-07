package com.edgefromzero.identity.totp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SecretCipherTest {

    private static final byte[] KEY =
            "0123456789abcdef0123456789abcdef".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    @TempDir
    Path dir;

    @Test
    void encrypt_thenDecrypt_returnsTheSecretAndStoresNoPlainText() {
        var cipher = new AesGcmSecretCipher(KEY);
        var secret = "12345678901234567890".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        var stored = cipher.encrypt(secret);

        assertThat(stored).hasSize(12 + secret.length + 16);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain(new String(secret, java.nio.charset.StandardCharsets.ISO_8859_1));
        assertThat(cipher.decrypt(stored)).isEqualTo(secret);
        assertThat(cipher.encrypt(secret)).isNotEqualTo(stored); // a fresh IV every time
    }

    @Test
    void decrypt_wrongKeyOrTamperedBytes_isRefused() {
        var stored = new AesGcmSecretCipher(KEY).encrypt(new byte[20]);
        var otherKey = "ABCDEFGHIJKLMNOPQRSTUVWXYZ012345".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        var tampered = stored.clone();
        tampered[15] ^= 1;

        assertThatThrownBy(() -> new AesGcmSecretCipher(otherKey).decrypt(stored))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AesGcmSecretCipher(KEY).decrypt(tampered))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void constructor_keyNot32Bytes_isRefused() {
        assertThatThrownBy(() -> new AesGcmSecretCipher(new byte[16])).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resolveKey_variableSet_isUsed() {
        var base64 = Base64.getEncoder().encodeToString(KEY);

        assertThat(TotpConfig.resolveKey(base64, false, dir.resolve("none.key")))
                .isEqualTo(KEY);
    }

    @Test
    void resolveKey_missingOutsideLocal_stopsTheStart() {
        assertThatThrownBy(() -> TotpConfig.resolveKey("", false, dir.resolve("totp.key")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TOTP_ENCRYPTION_KEY");
        assertThat(dir.resolve("totp.key")).doesNotExist();
    }

    @Test
    void resolveKey_malformedKey_stopsTheStart() {
        assertThatThrownBy(() -> TotpConfig.resolveKey("not base64!", false, dir.resolve("k")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> TotpConfig.resolveKey(
                        Base64.getEncoder().encodeToString(new byte[16]), false, dir.resolve("k")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void resolveKey_localWithoutVariable_generatesOnceAndReusesTheFile() throws Exception {
        var file = dir.resolve("sub/totp.key");

        var first = TotpConfig.resolveKey("", true, file);

        assertThat(first).hasSize(32);
        assertThat(Base64.getDecoder().decode(Files.readString(file).trim())).isEqualTo(first);
        assertThat(TotpConfig.resolveKey("", true, file)).isEqualTo(first);
    }
}
