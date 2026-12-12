package com.edgefromzero.admin.facade;

import java.util.Objects;

/**
 * One site setting: its name (for example {@code site.name}), the group the settings page shows it in, its type with the
 * limits a value must keep, and the default used while no row holds a value. Every key is a constant of
 * {@link SiteSettingKeys}.
 */
public record SettingKey<T>(String name, SettingGroup group, SettingType<T> type, T defaultValue) {

    public SettingKey {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(defaultValue, "defaultValue");
    }
}
