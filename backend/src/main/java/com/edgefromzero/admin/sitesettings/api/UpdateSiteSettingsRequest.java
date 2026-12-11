package com.edgefromzero.admin.sitesettings.api;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * The settings to change: key → JSON value, or {@code null} to reset the key to its default.
 *
 * @param values 1 to 60 keys
 */
record UpdateSiteSettingsRequest(
        @NotNull @Size(min = 1, max = 60) Map<String, JsonNode> values) {}
