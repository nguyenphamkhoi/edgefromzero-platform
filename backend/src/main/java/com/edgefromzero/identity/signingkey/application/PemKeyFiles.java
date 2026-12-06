package com.edgefromzero.identity.signingkey.application;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/** Reads and writes the private signing keys: one PKCS#8 PEM file {@code <dir>/<kid>.pem} per kid, RSA 2048 bits or more. */
public final class PemKeyFiles {

    public static final int KEY_BITS = 2048;
    private static final Pattern KID = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]{0,63}");
    private static final String BEGIN = "-----BEGIN PRIVATE KEY-----";
    private static final String END = "-----END PRIVATE KEY-----";

    private PemKeyFiles() {}

    /** A kid becomes a file name, so it is limited to letters, digits, dot, underscore and dash, and does not start with a dot. */
    public static void requireValidKid(String kid) {
        if (kid == null || !KID.matcher(kid).matches()) {
            throw new IllegalArgumentException(
                    "A key id has 1 to 64 characters: letters, digits, '.', '_' or '-', and does not start with '.'.");
        }
    }

    public static String fileName(String kid) {
        requireValidKid(kid);
        return kid + ".pem";
    }

    /** The key pair of the kid, or empty when its file does not exist; a file that cannot be parsed is an error. */
    public static Optional<RSAKey> read(Path dir, String kid) {
        var file = dir.resolve(fileName(kid));
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        String pem;
        try {
            pem = Files.readString(file, StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new IllegalStateException("The signing key file " + file + " cannot be read.", e);
        }
        try {
            return Optional.of(parse(pem, kid));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // The message names the file only; nothing of the file's content is logged.
            throw new IllegalStateException("The signing key file " + file + " is not a PKCS#8 RSA private key of "
                    + KEY_BITS + " bits or more.");
        }
    }

    /** Creates a new key pair file with mode 600 (where the file system has modes); never overwrites a file. */
    public static RSAKey generate(Path dir, String kid) {
        var file = dir.resolve(fileName(kid));
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_BITS);
            var pair = generator.generateKeyPair();
            var body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                    .encodeToString(pair.getPrivate().getEncoded());
            Files.createDirectories(dir);
            createPrivateFile(file);
            Files.writeString(
                    file, BEGIN + "\n" + body + "\n" + END + "\n", StandardCharsets.US_ASCII, StandardOpenOption.WRITE);
            return toRsaKey((RSAPrivateCrtKey) pair.getPrivate(), kid);
        } catch (FileAlreadyExistsException e) {
            throw new IllegalStateException(
                    "The signing key file " + file + " already exists; it is never overwritten.");
        } catch (IOException e) {
            throw new UncheckedIOException("The signing key file " + file + " cannot be written.", e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("RSA key generation is not available.", e);
        }
    }

    private static void createPrivateFile(Path file) throws IOException {
        try {
            Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException e) {
            Files.createFile(file); // a file system without POSIX modes
        }
    }

    private static RSAKey parse(String pem, String kid) throws GeneralSecurityException {
        var start = pem.indexOf(BEGIN);
        var end = pem.indexOf(END);
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("not a PKCS#8 PEM");
        }
        var der = Base64.getMimeDecoder().decode(pem.substring(start + BEGIN.length(), end));
        var key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        if (!(key instanceof RSAPrivateCrtKey crt) || crt.getModulus().bitLength() < KEY_BITS) {
            throw new IllegalArgumentException("not an RSA key of enough bits");
        }
        return toRsaKey(crt, kid);
    }

    private static RSAKey toRsaKey(RSAPrivateCrtKey key, String kid) throws GeneralSecurityException {
        var publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent()));
        return new RSAKey.Builder(publicKey)
                .privateKey(key)
                .keyID(kid)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }
}
