package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.admin.AdminModuleConfig;
import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.sitesettings.domain.SettingCodec;
import com.edgefromzero.admin.sitesettings.domain.SettingRejectedException;
import com.edgefromzero.admin.sitesettings.domain.SettingRules;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-05: an Administrator ({@code SITE_SETTINGS}, which needs {@code mfa: true}) reads and changes the site settings. A
 * save checks every value and every rule over several keys before it writes any, in one transaction; each key whose
 * effective value changes writes its row (or deletes it when the value is the default again) and one audit entry
 * {@code setting.changed} through the admin outbox. The cached copy is evicted after the commit.
 */
@Service
public class ManageSiteSettings {

    /** The most keys one save takes. */
    public static final int MAX_KEYS = 60;

    static final String CHANGED = "setting.changed";
    static final String TARGET = "setting";

    private final SiteSettingStore store;
    private final CachedSiteSettings settings;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Clock clock;

    public ManageSiteSettings(
            SiteSettingStore store,
            CachedSiteSettings settings,
            MemberDirectory members,
            AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.settings = settings;
        this.members = members;
        this.audit = audit;
        this.clock = clock;
    }

    /** Every known key with its effective value, in the order of {@link SiteSettingKeys#ALL}. */
    @PreAuthorize("hasAuthority('SITE_SETTINGS')")
    @Transactional(readOnly = true)
    public List<SettingView> readSettings() {
        return views(settings.snapshot());
    }

    /**
     * Applies {@code values} (key → JSON value; a JSON null or null resets the key to its default) and answers every key
     * as {@link #readSettings()} does. {@code 400 SETTING_INVALID} names the first rejected key and writes nothing.
     */
    @PreAuthorize("hasAuthority('SITE_SETTINGS')")
    @Transactional
    public List<SettingView> updateSettings(StaffActor actor, Map<String, JsonNode> values) {
        if (values == null || values.isEmpty() || values.size() > MAX_KEYS) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "Send 1 to " + MAX_KEYS + " settings in one save.");
        }
        store.lockForWrite();
        var current = settings.load();
        var next = current.values();
        var requested = new HashSet<String>();
        try {
            for (var entry : values.entrySet()) {
                var key = SiteSettingKeys.find(entry.getKey())
                        .orElseThrow(() -> new SettingRejectedException(
                                entry.getKey(), "Unknown setting: " + entry.getKey() + "."));
                next = next.with(key, parsed(key, entry.getValue()));
                requested.add(key.name());
            }
            SettingRules.check(next, requested);
        } catch (SettingRejectedException rejected) {
            throw new SettingInvalidException(rejected.key(), rejected.getMessage());
        }
        var now = clock.instant();
        String label = null;
        for (var key : SiteSettingKeys.ALL) {
            if (!requested.contains(key.name())) {
                continue;
            }
            var before = SettingCodec.toJson(key, current.values().get(key));
            var after = SettingCodec.toJson(key, next.get(key));
            var atDefault = after.equals(SettingCodec.toJson(key, key.defaultValue()));
            if (before.equals(after)) {
                if (atDefault && current.storedKeys().contains(key.name())) {
                    store.delete(key.name()); // a stored value that no longer validated; the default stays
                }
                continue;
            }
            if (atDefault) {
                store.delete(key.name());
            } else {
                store.upsert(key.name(), after, now, actor.id().toString());
            }
            if (label == null) {
                label = label(actor);
            }
            record(actor, label, key, before, after, now);
        }
        settings.evictAfterCommit();
        return views(settings.load());
    }

    private static Object parsed(SettingKey<?> key, JsonNode json) {
        if (json == null || json.isNull()) {
            return key.defaultValue();
        }
        return SettingCodec.parse(key, json);
    }

    private void record(
            StaffActor actor, String label, SettingKey<?> key, JsonNode before, JsonNode after, Instant at) {
        audit.record(
                AdminModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label,
                        CHANGED,
                        TARGET,
                        key.name(),
                        actor.ip(),
                        Map.of("value", before),
                        Map.of("value", after),
                        at));
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(StaffActor actor) {
        var member = members.find(Set.of(actor.id())).get(actor.id());
        return member == null ? actor.id().toString() : member.handle();
    }

    private static List<SettingView> views(CachedSiteSettings.Snapshot snapshot) {
        return SiteSettingKeys.ALL.stream()
                .map(key -> new SettingView(
                        key.name(),
                        key.group(),
                        SettingCodec.toJson(key, snapshot.values().get(key)),
                        SettingCodec.toJson(key, key.defaultValue()),
                        snapshot.updatedAt().get(key.name())))
                .toList();
    }
}
