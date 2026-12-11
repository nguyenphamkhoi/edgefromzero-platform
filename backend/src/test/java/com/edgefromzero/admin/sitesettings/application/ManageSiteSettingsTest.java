package com.edgefromzero.admin.sitesettings.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SocialLink;
import com.edgefromzero.admin.sitesettings.FakeSiteSettingStore;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** ADM-05 rules without Spring or a database; the store, the identity facade and the audit recorder are boundaries. */
class ManageSiteSettingsTest {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeSiteSettingStore store;
    private CachedSiteSettings cache;
    private AuditRecorder audit;
    private ManageSiteSettings settings;
    private StaffActor admin;

    @BeforeEach
    void setUp() {
        store = new FakeSiteSettingStore();
        cache = new CachedSiteSettings(store);
        audit = mock(AuditRecorder.class);
        admin = new StaffActor(UUID.randomUUID(), "203.0.113.7");
        var boss = new MemberDirectory.Member(admin.id(), "boss", "Boss", null, 0, Set.of("MEMBER", "ADMIN"), null);
        MemberDirectory members = new MemberDirectory() {
            @Override
            public Map<UUID, Member> find(Set<UUID> ids) {
                return ids.contains(boss.id()) ? Map.of(boss.id(), boss) : Map.of();
            }

            @Override
            public Map<String, Member> findByHandles(Set<String> handles) {
                return handles.contains(boss.handle()) ? Map.of(boss.handle(), boss) : Map.of();
            }

            @Override
            public Set<UUID> staffWith(String role) {
                return Set.of();
            }
        };
        settings = new ManageSiteSettings(store, cache, members, audit, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Map<String, JsonNode> values(Object... pairs) {
        var map = new LinkedHashMap<String, JsonNode>();
        for (var i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (JsonNode) pairs[i + 1]);
        }
        return map;
    }

    private static SettingView view(List<SettingView> views, String key) {
        return views.stream().filter(v -> v.key().equals(key)).findFirst().orElseThrow();
    }

    private void assertInvalid(Map<String, JsonNode> values, String key) {
        assertThatThrownBy(() -> settings.updateSettings(admin, values))
                .isInstanceOfSatisfying(SettingInvalidException.class, e -> {
                    assertThat(e.key()).isEqualTo(key);
                    assertThat(e.errorCode()).isEqualTo(SiteSettingErrorCode.SETTING_INVALID);
                });
        assertThat(store.rows).isEmpty();
        verifyNoInteractions(audit);
    }

    @Test
    void readSettings_emptyTable_listsEveryKeyAtItsDefault() {
        var views = settings.readSettings();

        assertThat(views).hasSize(SiteSettingKeys.ALL.size());
        assertThat(views).allMatch(v -> v.value().equals(v.defaultValue()) && v.updatedAt() == null);
        assertThat(view(views, "forum.limits.level3.threadsPerDay").value()).isEqualTo(JSON.textNode(""));
        assertThat(view(views, "site.name").group()).isEqualTo(com.edgefromzero.admin.facade.SettingGroup.SITE);
    }

    @Test
    void updateSettings_changedKeys_storeAuditAndEvictTheCache() {
        assertThat(cache.get(SiteSettingKeys.SITE_NAME)).isEqualTo("EdgeFromZero");

        var views = settings.updateSettings(
                admin,
                values(
                        "site.name", JSON.textNode(" Edge "),
                        "registration.open", JSON.booleanNode(false),
                        "forum.limits.level2.linksPerPost", JSON.numberNode(9)));

        assertThat(store.locks).isEqualTo(1);
        assertThat(store.rows).containsOnlyKeys("site.name", "registration.open", "forum.limits.level2.linksPerPost");
        assertThat(store.rows.get("site.name").value()).isEqualTo(JSON.textNode("Edge"));
        assertThat(view(views, "site.name").value()).isEqualTo(JSON.textNode("Edge"));
        assertThat(view(views, "site.name").updatedAt()).isEqualTo(NOW);
        assertThat(cache.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Edge");
        assertThat(cache.get(SiteSettingKeys.REGISTRATION_OPEN)).isFalse();
        assertThat(cache.get(SiteSettingKeys.linksPerPost(2))).isEqualTo(OptionalInt.of(9));

        var entries = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, times(3)).record(eq("admin"), entries.capture());
        var byKey = new HashMap<String, AuditEntry>();
        entries.getAllValues().forEach(e -> byKey.put(e.targetId(), e));
        var open = byKey.get("registration.open");
        assertThat(open.action()).isEqualTo("setting.changed");
        assertThat(open.targetType()).isEqualTo("setting");
        assertThat(open.actorId()).isEqualTo(admin.id());
        assertThat(open.actorLabel()).isEqualTo("boss");
        assertThat(open.ip()).isEqualTo("203.0.113.7");
        assertThat(open.before()).isEqualTo(Map.of("value", JSON.booleanNode(true)));
        assertThat(open.after()).isEqualTo(Map.of("value", JSON.booleanNode(false)));
        assertThat(open.occurredAt()).isEqualTo(NOW);
        assertThat(byKey.get("forum.limits.level2.linksPerPost").before())
                .isEqualTo(Map.of("value", JSON.textNode("")));
    }

    @Test
    void updateSettings_unchangedValue_writesAndAuditsNothing() {
        settings.updateSettings(admin, values("site.name", JSON.textNode("EdgeFromZero"), "site.tagline", null));

        assertThat(store.rows).isEmpty();
        verifyNoInteractions(audit);
    }

    @Test
    void updateSettings_nullOrDefault_resetsTheKeyAndDeletesItsRow() {
        store.put("quota.forumImageMb", JSON.numberNode(80), NOW);
        store.put("site.tagline", JSON.textNode("Trading"), NOW);

        var views = settings.updateSettings(
                admin, values("quota.forumImageMb", JSON.nullNode(), "site.tagline", JSON.textNode("")));

        assertThat(store.rows).isEmpty();
        assertThat(view(views, "quota.forumImageMb").value()).isEqualTo(JSON.numberNode(50));
        assertThat(view(views, "quota.forumImageMb").updatedAt()).isNull();
        verify(audit, times(2)).record(eq("admin"), any());
    }

    @Test
    void updateSettings_resetOfAStoredValueThatNoLongerValidates_deletesTheRowWithoutAudit() {
        store.put("quota.forumImageMb", JSON.numberNode(999_999), NOW);

        settings.updateSettings(admin, values("quota.forumImageMb", null));

        assertThat(store.rows).isEmpty();
        verifyNoInteractions(audit);
    }

    @Test
    void updateSettings_socialLinks_areStoredTrimmed() {
        settings.updateSettings(
                admin,
                values(
                        "site.socialLinks",
                        JSON.arrayNode()
                                .add(JSON.objectNode().put("name", " X ").put("url", "https://x.test/me"))));

        assertThat(cache.get(SiteSettingKeys.SITE_SOCIAL_LINKS))
                .containsExactly(new SocialLink("X", "https://x.test/me"));
    }

    @Test
    void updateSettings_unknownKey_isInvalidAndWritesNothing() {
        assertInvalid(values("site.name", JSON.textNode("Edge"), "site.colour", JSON.textNode("red")), "site.colour");
    }

    @Test
    void updateSettings_oneValueOutOfRange_writesNoneOfTheOthers() {
        assertInvalid(
                values("site.name", JSON.textNode("Edge"), "quota.journalImageMb", JSON.numberNode(0)),
                "quota.journalImageMb");
    }

    @Test
    void updateSettings_wrongType_isInvalid() {
        assertInvalid(values("registration.open", JSON.textNode("no")), "registration.open");
    }

    @Test
    void updateSettings_brokenCrossKeyRule_isInvalidAndNamesTheKey() {
        assertInvalid(values("trust.level2.accountDays", JSON.numberNode(1)), "trust.level2.accountDays");
        assertInvalid(
                values("forum.limits.level0.repliesPerDay", JSON.numberNode(60)), "forum.limits.level0.repliesPerDay");
    }

    @Test
    void updateSettings_crossKeyRuleKeptByChangingBothKeys_isSaved() {
        settings.updateSettings(
                admin,
                values("trust.level1.replies", JSON.numberNode(40), "trust.level2.replies", JSON.numberNode(40)));

        assertThat(cache.get(SiteSettingKeys.TRUST_LEVEL1_REPLIES)).isEqualTo(40);
        assertThat(cache.get(SiteSettingKeys.TRUST_LEVEL2_REPLIES)).isEqualTo(40);
    }

    @Test
    void updateSettings_noneOrTooManyKeys_isValidationFailed() {
        var tooMany = new HashMap<String, JsonNode>();
        for (var i = 0; i < 61; i++) {
            tooMany.put("k" + i, JSON.numberNode(i));
        }
        for (var values : List.<Map<String, JsonNode>>of(Map.of(), tooMany)) {
            assertThatThrownBy(() -> settings.updateSettings(admin, values))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
        assertThatThrownBy(() -> settings.updateSettings(admin, null)).isInstanceOf(BusinessException.class);
    }

    @Test
    void updateSettings_actorWithoutAccount_isLabelledWithItsId() {
        var gone = new StaffActor(UUID.randomUUID(), null);

        settings.updateSettings(gone, values("site.betaBadge", JSON.booleanNode(false)));

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("admin"), entry.capture());
        assertThat(entry.getValue().actorLabel()).isEqualTo(gone.id().toString());
        assertThat(entry.getValue().ip()).isNull();
    }
}
