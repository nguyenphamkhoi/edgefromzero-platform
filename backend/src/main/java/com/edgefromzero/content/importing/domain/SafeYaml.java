package com.edgefromzero.content.importing.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads one YAML mapping of the Import bundle (a frontmatter, a Series file) with SnakeYAML's {@link SafeConstructor}:
 * standard types only (no class tags), no duplicate key, few aliases and a shallow nesting, so untrusted text cannot
 * build objects or blow up in memory (MIG-01 section 5).
 */
public final class SafeYaml {

    private static final int MAX_ALIASES = 10;
    private static final int MAX_DEPTH = 10;
    private static final int MAX_CODE_POINTS = 100_000;

    private SafeYaml() {}

    /** The mapping's keys as text, in their order; {@code what} names the text in a refusal. */
    public static Map<String, Object> mapping(String text, String what) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(MAX_ALIASES);
        options.setNestingDepthLimit(MAX_DEPTH);
        options.setCodePointLimit(MAX_CODE_POINTS);
        Object loaded;
        try {
            loaded = new Yaml(new SafeConstructor(options)).load(text == null ? "" : text);
        } catch (YAMLException broken) {
            throw new ImportRefusedException(what + " is not valid YAML: " + firstLine(broken.getMessage()));
        }
        if (!(loaded instanceof Map<?, ?> map)) {
            throw new ImportRefusedException(what + " must be a YAML mapping of keys to values.");
        }
        var result = new LinkedHashMap<String, Object>();
        map.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    private static String firstLine(String message) {
        if (message == null) {
            return "unreadable";
        }
        var line = message.strip().lines().findFirst().orElse("unreadable");
        return line.length() <= 200 ? line : line.substring(0, 200);
    }
}
