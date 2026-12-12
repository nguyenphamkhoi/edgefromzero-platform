package com.edgefromzero.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * B1 and B3: the SQL files and the Java sources of a module never name another module's schema (and so never read or
 * write its tables). A module is found from the path: {@code db/migration/<module>/} or
 * {@code com/edgefromzero/<module>/}.
 */
class ModuleSqlBoundaryTest {

    private static final Path MAIN_RESOURCES = Path.of("src/main/resources");
    private static final Path MAIN_JAVA = Path.of("src/main/java");
    private static final Path FIXTURES = Path.of("src/test/resources/architecture/fixtures/sql");

    @Test
    void productionSqlAndJava_nameOnlyTheirOwnSchema() throws IOException {
        var violations = new ArrayList<String>();
        violations.addAll(scan(MAIN_RESOURCES));
        violations.addAll(scan(MAIN_JAVA));

        assertThat(violations).isEmpty();
    }

    @Test
    void cleanFixture_hasNoViolation() throws IOException {
        assertThat(scan(FIXTURES.resolve("clean"))).isEmpty();
    }

    @Test
    void plantedViolation_migrationNamesAnotherSchema_isReported() throws IOException {
        var violations = scan(FIXTURES.resolve("violating/db"));

        assertThat(violations)
                .singleElement()
                .asString()
                .contains("V1__bad.sql")
                .contains("identity");
    }

    @Test
    void plantedViolation_javaStringNamesAnotherSchema_isReported() throws IOException {
        var violations = scan(FIXTURES.resolve("violating/com"));

        assertThat(violations)
                .singleElement()
                .asString()
                .contains("BadQueries.java")
                .contains("journal");
    }

    @Test
    void plantedViolation_qualifiedColumnAndJoin_areReported() throws IOException {
        var violations = scan(FIXTURES.resolve("violating-column"));

        assertThat(violations)
                .singleElement()
                .asString()
                .contains("BadColumn.java")
                .contains("identity");
    }

    @Test
    void eventTypeLiterals_ofAnotherModule_areNotReported() throws IOException {
        assertThat(scan(FIXTURES.resolve("clean-event"))).isEmpty();
    }

    /** Every file under {@code root} that is SQL or Java and names a schema of a module other than its own. */
    private static List<String> scan(Path root) throws IOException {
        var violations = new ArrayList<String>();
        try (Stream<Path> files = Files.walk(root)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                var name = file.getFileName().toString();
                var module = moduleOf(root.relativize(file));
                if (module == null) {
                    continue;
                }
                String text;
                if (name.endsWith(".sql")) {
                    text = Files.readString(file).replaceAll("--[^\n]*", "");
                } else if (name.endsWith(".java")) {
                    text = stringLiterals(Files.readString(file));
                } else {
                    continue;
                }
                for (var other : Modules.ALL) {
                    if (!other.equals(module) && namesSchema(text, other)) {
                        violations.add(file + ": module " + module + " names schema " + other);
                    }
                }
            }
        }
        return violations;
    }

    private static String moduleOf(Path relative) {
        var parts = new ArrayList<String>();
        relative.forEach(p -> parts.add(p.toString()));
        for (int i = 0; i < parts.size() - 1; i++) {
            if ((parts.get(i).equals("migration") || parts.get(i).equals("edgefromzero"))
                    && Modules.ALL.contains(parts.get(i + 1))) {
                return parts.get(i + 1);
            }
        }
        return null;
    }

    private static String stringLiterals(String java) {
        var literal = Pattern.compile("\"(?:[^\"\\\n]|\\.)*\"");
        var all = new StringBuilder();
        var matcher = literal.matcher(java);
        while (matcher.find()) {
            if (!EVENT_TYPE_LITERAL.matcher(matcher.group()).matches()) {
                all.append(matcher.group()).append('\n');
            }
        }
        return all.toString();
    }

    /**
     * A string literal that is exactly an event type {@code <module>.<aggregate>.<verb>} (CODING_RULES: three lower-case
     * segments of letters and hyphens, the verb in the past tense, so its last hyphen part ends in "ed"; the fixed exceptions are the verb "ready" of {@code identity.export.ready}, IDN-12, and "due" of {@code journal.weekly-review.due}, JRN-11). A qualified
     * column such as {@code identity.users.email} is not one, and neither is any literal that holds more than the type.
     */
    private static final Pattern EVENT_TYPE_LITERAL =
            Pattern.compile("\"[a-z]+\\.[a-z]+(?:-[a-z]+)*\\.(?:[a-z]+-)*(?:[a-z]+ed|ready|due)\"");

    /** {@code other.table} not preceded by a word character or a dot (so not a package name), or {@code schema = "other"}. */
    private static boolean namesSchema(String text, String schema) {
        var qualified = Pattern.compile("(?i)(?<![\\w.])" + schema + "\\.[a-z_]+");
        var attribute = Pattern.compile("(?i)schema\\s*=\\s*\"" + schema + "\"");
        return qualified.matcher(text).find() || attribute.matcher(text).find();
    }
}
