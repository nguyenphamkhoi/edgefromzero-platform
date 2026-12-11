package com.edgefromzero.admin.sitesettings.domain;

import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import java.util.HashMap;
import java.util.Map;

/** The effective value of every setting: the default unless a valid value replaced it. Immutable. */
public final class SettingValues {

    private final Map<String, Object> values;

    private SettingValues(Map<String, Object> values) {
        this.values = Map.copyOf(values);
    }

    /** Every key at its default. */
    public static SettingValues defaults() {
        var values = new HashMap<String, Object>();
        SiteSettingKeys.ALL.forEach(key -> values.put(key.name(), key.defaultValue()));
        return new SettingValues(values);
    }

    /** A copy with {@code key} set to {@code value} (already parsed by {@link SettingCodec}). */
    public SettingValues with(SettingKey<?> key, Object value) {
        var copy = new HashMap<>(values);
        copy.put(key.name(), value);
        return new SettingValues(copy);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey<T> key) {
        var value = values.get(key.name());
        if (value == null) {
            throw new IllegalArgumentException("Not a key of SiteSettingKeys: " + key.name());
        }
        return (T) value;
    }
}
