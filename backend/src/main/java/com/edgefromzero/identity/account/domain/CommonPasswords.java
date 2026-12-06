package com.edgefromzero.identity.account.domain;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** The list of the most common passwords (plan decision 29), compared lower-cased. Lines starting with # are comments. */
public final class CommonPasswords {

    public static final String RESOURCE = "identity/common-passwords.txt";

    private final Set<String> entries;

    private CommonPasswords(Set<String> entries) {
        this.entries = entries;
    }

    /** Loads the list shipped in the class path. */
    public static CommonPasswords load() {
        try (InputStream in = CommonPasswords.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("Missing resource " + RESOURCE);
            }
            return read(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + RESOURCE, e);
        }
    }

    static CommonPasswords read(BufferedReader reader) throws IOException {
        var entries = new HashSet<String>();
        String line;
        while ((line = reader.readLine()) != null) {
            var entry = line.strip();
            if (!entry.isEmpty() && !entry.startsWith("#")) {
                entries.add(entry.toLowerCase(Locale.ROOT));
            }
        }
        return new CommonPasswords(Set.copyOf(entries));
    }

    public boolean contains(String password) {
        return entries.contains(password.toLowerCase(Locale.ROOT));
    }

    public int size() {
        return entries.size();
    }
}
