package com.edgefromzero.testsupport;

import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SiteSettings;
import java.util.HashMap;
import java.util.Map;

/** The admin facade as a boundary fake: the defaults of every key unless a test sets a value. */
public final class FakeSiteSettings implements SiteSettings {

    private final Map<String, Object> values = new HashMap<>();

    public <T> FakeSiteSettings set(SettingKey<T> key, T value) {
        values.put(key.name(), value);
        return this;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey<T> key) {
        return (T) values.getOrDefault(key.name(), key.defaultValue());
    }
}
