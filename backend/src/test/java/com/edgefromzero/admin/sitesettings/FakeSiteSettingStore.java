package com.edgefromzero.admin.sitesettings;

import com.edgefromzero.admin.sitesettings.application.SiteSettingStore;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The settings table in memory; counts reads and locks. */
public class FakeSiteSettingStore implements SiteSettingStore {

    public final Map<String, StoredSetting> rows = new TreeMap<>();
    public int reads;
    public int locks;

    public void put(String key, JsonNode value, Instant at) {
        rows.put(key, new StoredSetting(key, value, at));
    }

    @Override
    public List<StoredSetting> findAll() {
        reads++;
        return new ArrayList<>(rows.values());
    }

    @Override
    public void lockForWrite() {
        locks++;
    }

    @Override
    public void upsert(String key, JsonNode value, Instant at, String actor) {
        put(key, value, at);
    }

    @Override
    public void delete(String key) {
        rows.remove(key);
    }
}
