package com.edgefromzero.admin.sitesettings.application;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;

/** The rows of {@code admin.site_settings}: one per key whose value differs from the default. */
public interface SiteSettingStore {

    /** One stored row; {@code value} is the JSON as stored, not yet validated. */
    record StoredSetting(String key, JsonNode value, Instant updatedAt) {}

    List<StoredSetting> findAll();

    /** Blocks other saves (not reads) until the caller's transaction ends, so two saves never mix their checks. */
    void lockForWrite();

    /** Inserts the row of {@code key} or replaces its value. */
    void upsert(String key, JsonNode value, Instant at, String actor);

    void delete(String key);
}
