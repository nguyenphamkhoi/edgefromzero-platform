package com.edgefromzero.admin.auditlog.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Locale;
import java.util.Set;

/** The defensive filter of ADM-02: drops keys that name a secret, at any depth. */
public final class SecretKeys {

    private static final Set<String> NAMES =
            Set.of("password", "passwordhash", "token", "secret", "code", "recoverycodes");

    private SecretKeys() {}

    /** A copy of {@code node} without the secret keys; null (or a JSON null) gives null. */
    public static JsonNode strip(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        return copy(node);
    }

    private static JsonNode copy(JsonNode node) {
        if (node instanceof ObjectNode object) {
            var result = object.objectNode();
            object.fields().forEachRemaining(entry -> {
                if (!NAMES.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                    result.set(entry.getKey(), copy(entry.getValue()));
                }
            });
            return result;
        }
        if (node instanceof ArrayNode array) {
            var result = array.arrayNode();
            array.forEach(item -> result.add(copy(item)));
            return result;
        }
        return node;
    }
}
