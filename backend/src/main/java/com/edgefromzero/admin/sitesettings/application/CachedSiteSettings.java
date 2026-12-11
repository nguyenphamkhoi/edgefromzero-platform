package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.admin.sitesettings.domain.SettingCodec;
import com.edgefromzero.admin.sitesettings.domain.SettingRejectedException;
import com.edgefromzero.admin.sitesettings.domain.SettingValues;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@link SiteSettings} with every value in memory (one instance, Phase 2 plan decision 23). The first read loads the
 * table; a save evicts the copy after its commit, and the next read loads it again. A load that started before an
 * eviction is answered but not kept, so a copy older than the last commit is never cached.
 */
@Service
public class CachedSiteSettings implements SiteSettings {

    private static final Logger log = LoggerFactory.getLogger(CachedSiteSettings.class);

    /**
     * The effective values with the time each stored key last changed, and the keys that have a row (also those whose
     * stored value no longer validates).
     */
    public record Snapshot(SettingValues values, Map<String, Instant> updatedAt, Set<String> storedKeys) {}

    private final SiteSettingStore store;
    private final Object lock = new Object();
    private long generation;
    private Snapshot cached;

    public CachedSiteSettings(SiteSettingStore store) {
        this.store = store;
    }

    @Override
    public <T> T get(SettingKey<T> key) {
        return snapshot().values().get(key);
    }

    /** The cached copy, loaded first when there is none. */
    public Snapshot snapshot() {
        long seen;
        synchronized (lock) {
            if (cached != null) {
                return cached;
            }
            seen = generation;
        }
        var loaded = load();
        synchronized (lock) {
            if (generation == seen && cached == null) {
                cached = loaded;
            }
        }
        return loaded;
    }

    /** The table as it is now in the caller's transaction, without touching the cached copy. */
    public Snapshot load() {
        var values = SettingValues.defaults();
        var updatedAt = new HashMap<String, Instant>();
        var storedKeys = new HashSet<String>();
        for (var row : store.findAll()) {
            storedKeys.add(row.key());
            var key = SiteSettingKeys.find(row.key());
            if (key.isEmpty()) {
                log.warn("Stored site setting {} is not a known key; it is ignored", row.key());
                continue;
            }
            try {
                values = values.with(key.get(), SettingCodec.parse(key.get(), row.value()));
                updatedAt.put(row.key(), row.updatedAt());
            } catch (SettingRejectedException invalid) {
                log.warn("Stored site setting {} no longer validates; its default is used", row.key());
            }
        }
        return new Snapshot(values, Map.copyOf(updatedAt), Set.copyOf(storedKeys));
    }

    /** Drops the cached copy once the current transaction commits (at once outside a transaction). */
    public void evictAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            evict();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evict();
            }
        });
    }

    /** Drops the cached copy now. */
    public void evict() {
        synchronized (lock) {
            generation++;
            cached = null;
        }
    }
}
