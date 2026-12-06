package com.edgefromzero.identity.signingkey.infrastructure;

import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import java.nio.file.Path;

/**
 * The {@code generate-signing-key <kid>} command (DEPLOYMENT 7.3): writes a new RSA 2048 key as
 * {@code <JWT_SIGNING_KEYS_DIR>/<kid>.pem} (default {@code /keys}) with mode 600 and refuses to overwrite a file. Prints the
 * file name only, never key material. OPS-07 wires it into the image's entrypoint.
 */
public final class GenerateSigningKey {

    private GenerateSigningKey() {}

    public static void main(String[] args) {
        System.exit(run(args, System.getenv().getOrDefault("JWT_SIGNING_KEYS_DIR", "/keys")));
    }

    /** Runs the command and returns the exit code: 0 created, 1 refused or failed, 2 wrong usage. */
    static int run(String[] args, String dir) {
        if (args.length != 1) {
            System.err.println("Usage: generate-signing-key <kid>");
            return 2;
        }
        try {
            PemKeyFiles.generate(Path.of(dir), args[0]);
            System.out.println("Created " + Path.of(dir).resolve(PemKeyFiles.fileName(args[0])));
            return 0;
        } catch (RuntimeException e) {
            System.err.println(e.getMessage());
            return 1;
        }
    }
}
