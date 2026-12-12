package com.edgefromzero.admin.sitesettings.application;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.sitesettings.FakeSiteSettingStore;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class CachedSiteSettingsTest {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Instant AT = Instant.parse("2026-12-11T10:00:00Z");

    private FakeSiteSettingStore store;
    private CachedSiteSettings settings;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void setUp() {
        store = new FakeSiteSettingStore();
        settings = new CachedSiteSettings(store);
        logs = new ListAppender<>();
        logs.start();
        ((Logger) LoggerFactory.getLogger(CachedSiteSettings.class)).addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(CachedSiteSettings.class)).detachAppender(logs);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void get_emptyTable_answersEveryDefault() {
        for (var key : SiteSettingKeys.ALL) {
            assertThat((Object) settings.get(key)).as(key.name()).isEqualTo(key.defaultValue());
        }
        assertThat(settings.snapshot().updatedAt()).isEmpty();
    }

    @Test
    void get_storedValue_isTypedAndCachedUntilEvicted() {
        store.put("site.name", JSON.textNode("Edge"), AT);
        store.put("forum.limits.level3.linksPerPost", JSON.numberNode(40), AT);

        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Edge");
        assertThat(settings.get(SiteSettingKeys.linksPerPost(3))).isEqualTo(OptionalInt.of(40));
        assertThat(settings.snapshot().updatedAt()).containsEntry("site.name", AT);
        store.put("site.name", JSON.textNode("Changed"), AT);
        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Edge");
        assertThat(store.reads).isEqualTo(1);

        settings.evict();

        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Changed");
        assertThat(store.reads).isEqualTo(2);
    }

    @Test
    void get_storedValueThatNoLongerValidates_fallsBackAndLogsTheKeyWithoutTheValue() {
        store.put("quota.forumImageMb", JSON.numberNode(999_999), AT);
        store.put("site.tagline", JSON.textNode("secret-ish value"), AT);
        store.put("site.tagline", JSON.booleanNode(true), AT);
        store.put("old.key", JSON.textNode("gone"), AT);

        assertThat(settings.get(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB)).isEqualTo(50);
        assertThat(settings.get(SiteSettingKeys.SITE_TAGLINE)).isEmpty();
        assertThat(settings.snapshot().storedKeys()).contains("quota.forumImageMb", "site.tagline", "old.key");
        assertThat(settings.snapshot().updatedAt()).doesNotContainKey("quota.forumImageMb");
        var messages =
                logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(messages)
                .anyMatch(m -> m.contains("quota.forumImageMb") && m.contains("no longer validates"))
                .anyMatch(m -> m.contains("old.key") && m.contains("not a known key"))
                .noneMatch(m -> m.contains("999999") || m.contains("true"));
    }

    @Test
    void evictAfterCommit_inATransaction_evictsOnlyOnCommit() {
        store.put("site.name", JSON.textNode("Before"), AT);
        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Before");
        TransactionSynchronizationManager.initSynchronization();

        settings.evictAfterCommit();
        store.put("site.name", JSON.textNode("After"), AT);

        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Before");
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("After");
    }

    @Test
    void evictAfterCommit_outsideATransaction_evictsAtOnce() {
        store.put("site.name", JSON.textNode("Before"), AT);
        settings.get(SiteSettingKeys.SITE_NAME);
        store.put("site.name", JSON.textNode("After"), AT);

        settings.evictAfterCommit();

        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("After");
    }

    @Test
    void snapshot_loadOverlappingAnEviction_isAnsweredButNotKept() {
        var racing = new FakeSiteSettingStore() {
            @Override
            public java.util.List<StoredSetting> findAll() {
                var rows = super.findAll();
                if (reads == 1) {
                    settings.evict(); // a save commits while this load runs
                }
                return rows;
            }
        };
        racing.put("site.name", JSON.textNode("Old"), AT);
        settings = new CachedSiteSettings(racing);

        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Old");
        racing.put("site.name", JSON.textNode("New"), AT);

        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("New");
        assertThat(racing.reads).isEqualTo(2);
    }
}
