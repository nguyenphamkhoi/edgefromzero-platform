package com.edgefromzero.identity.signingkey.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The command's {@code run} returns the exit code, so no process exit is needed. */
class GenerateSigningKeyTest {

    @TempDir
    Path dir;

    private PrintStream originalErr;
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    @BeforeEach
    void captureErr() {
        originalErr = System.err;
        System.setErr(new PrintStream(err));
    }

    @AfterEach
    void restoreErr() {
        System.setErr(originalErr);
    }

    private int run(String... args) {
        return GenerateSigningKey.run(args, dir.toString());
    }

    @Test
    void run_newKid_writesTheKeyFile() {
        assertThat(run("prod-2026-12")).isZero();

        assertThat(PemKeyFiles.read(dir, "prod-2026-12")).isPresent();
    }

    @Test
    void run_existingFile_exitsWithOneAndKeepsTheFile() throws Exception {
        PemKeyFiles.generate(dir, "k1");
        var before = Files.readString(dir.resolve("k1.pem"));

        assertThat(run("k1")).isEqualTo(1);

        assertThat(Files.readString(dir.resolve("k1.pem"))).isEqualTo(before);
        assertThat(err.toString()).contains("never overwritten");
    }

    @Test
    void run_unsafeKid_exitsWithOne() {
        assertThat(run("../evil")).isEqualTo(1);
    }

    @Test
    void run_wrongArguments_exitsWithTwo() {
        assertThat(run()).isEqualTo(2);
    }
}
