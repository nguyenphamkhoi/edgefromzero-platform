package com.edgefromzero.identity.totp.domain;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Recovery codes: ten per member, {@code xxxxx-xxxxx} in the Base32 alphabet (50 random bits each). */
public final class RecoveryCodes {

    public static final int COUNT = 10;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final Pattern FORMAT = Pattern.compile("[A-Z2-7]{5}-[A-Z2-7]{5}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {}

    public static List<String> generate() {
        var codes = new ArrayList<String>(COUNT);
        for (var i = 0; i < COUNT; i++) {
            var code = new StringBuilder(11);
            for (var j = 0; j < 10; j++) {
                if (j == 5) {
                    code.append('-');
                }
                code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            codes.add(code.toString());
        }
        return codes;
    }

    /** The canonical form of what a member typed (trimmed, upper case), or null when it is not a recovery code. */
    public static String normalise(String submitted) {
        if (submitted == null) {
            return null;
        }
        var text = submitted.trim().toUpperCase(Locale.ROOT);
        return FORMAT.matcher(text).matches() ? text : null;
    }
}
