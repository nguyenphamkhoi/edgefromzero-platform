package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.admin.facade.SettingGroup;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * One setting as the settings page shows it.
 *
 * @param value the effective value as JSON (a string, boolean, integer, {@code ""} for no limit, or a list of links)
 * @param defaultValue the value of the key in code
 * @param updatedAt when the stored value last changed; null while the key is at its default
 */
public record SettingView(
        String key,
        SettingGroup group,
        JsonNode value,
        JsonNode defaultValue,
        @Nullable Instant updatedAt) {}
