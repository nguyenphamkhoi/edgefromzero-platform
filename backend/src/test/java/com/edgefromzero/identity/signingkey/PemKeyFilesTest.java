package com.edgefromzero.identity.signingkey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PemKeyFilesTest {

    @TempDir
    Path dir;

    @Test
    void generate_thenRead_returnsTheSameKeyPair() throws Exception {
        var generated = PemKeyFiles.generate(dir, "k1");

        var read = PemKeyFiles.read(dir, "k1").orElseThrow();

        assertThat(read.getKeyID()).isEqualTo("k1");
        assertThat(read.toRSAPublicKey()).isEqualTo(generated.toRSAPublicKey());
        assertThat(read.toRSAPublicKey().getModulus().bitLength()).isGreaterThanOrEqualTo(2048);
        assertThat(read.isPrivate()).isTrue();
    }

    @Test
    void generate_createsFileWithMode600() throws Exception {
        PemKeyFiles.generate(dir.resolve("nested"), "k1");

        var file = dir.resolve("nested/k1.pem");
        assertThat(Files.readString(file)).startsWith("-----BEGIN PRIVATE KEY-----");
        assumeTrue(
                FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "the file system has no POSIX modes (Windows)");
        assertThat(Files.getPosixFilePermissions(file)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
    }

    @Test
    void generate_fileExists_refusesToOverwrite() throws Exception {
        PemKeyFiles.generate(dir, "k1");
        var before = Files.readString(dir.resolve("k1.pem"));

        assertThatThrownBy(() -> PemKeyFiles.generate(dir, "k1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("never overwritten");
        assertThat(Files.readString(dir.resolve("k1.pem"))).isEqualTo(before);
    }

    @Test
    void read_noFile_isEmpty() {
        assertThat(PemKeyFiles.read(dir, "absent")).isEmpty();
    }

    @Test
    void read_garbage_failsWithoutLeakingContent() throws Exception {
        Files.writeString(dir.resolve("bad.pem"), "-----BEGIN PRIVATE KEY-----\nc2VjcmV0\n-----END PRIVATE KEY-----\n");

        assertThatThrownBy(() -> PemKeyFiles.read(dir, "bad"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bad.pem")
                .hasMessageNotContaining("c2VjcmV0");
    }

    @Test
    void read_keyTooSmall_isRefused() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        var der = Base64.getEncoder()
                .encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        Files.writeString(
                dir.resolve("small.pem"), "-----BEGIN PRIVATE KEY-----\n" + der + "\n-----END PRIVATE KEY-----\n");

        assertThatThrownBy(() -> PemKeyFiles.read(dir, "small"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("2048");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "../x", "a/b", ".hidden", "has space", "a:b"})
    void kid_unsafeForAFileName_isRefused(String kid) {
        assertThatThrownBy(() -> PemKeyFiles.fileName(kid)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void kid_null_isRefused() {
        assertThatThrownBy(() -> PemKeyFiles.requireValidKid(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
