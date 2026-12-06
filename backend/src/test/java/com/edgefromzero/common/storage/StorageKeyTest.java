package com.edgefromzero.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StorageKeyTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void newKey_publicArea_hasAreaPrefixYearAndUuid() {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);

        assertThat(key.value()).matches("public/avatars/2026/[0-9a-f-]{36}\\.png");
        assertThat(key.area()).isEqualTo(Area.PUBLIC);
        assertThat(key.modulePrefix()).isEqualTo("avatars");
        assertThat(key.publicUrl()).startsWith("/media/avatars/2026/").doesNotContain("public/");
    }

    @Test
    void newKey_calledTwice_givesDifferentKeys() {
        assertThat(StorageKey.newKey(Area.PRIVATE, "journal", "jpg", CLOCK))
                .isNotEqualTo(StorageKey.newKey(Area.PRIVATE, "journal", "jpg", CLOCK));
    }

    @Test
    void publicUrl_privateKey_isRefused() {
        var key = StorageKey.newKey(Area.PRIVATE, "journal", "png", CLOCK);

        assertThatThrownBy(key::publicUrl).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void parse_ownPrefix_returnsTheKey() {
        assertThat(StorageKey.parse("private/journal/2026/abc.png", "journal").value())
                .isEqualTo("private/journal/2026/abc.png");
    }

    @Test
    void parse_anotherModulesPrefix_isRefused() {
        assertThatThrownBy(() -> StorageKey.parse("private/forum/2026/abc.png", "journal"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.STORAGE_KEY_INVALID));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "public/../../etc/passwd.png",
                "public/avatars/../../x.png",
                "/etc/passwd.png",
                "/public/avatars/2026/a.png",
                "public/avatars/%2e%2e%2fx.png",
                "public/avatars/2026/a%2fb.png",
                "public\\avatars\\2026\\a.png",
                "public/avatars/2026/a.exe",
                "public/avatars/2026/A.png",
                "other/avatars/2026/a.png",
                "public/avatars//a.png",
                "public/avatars/2026/a.png/",
                "",
            })
    void constructor_unsafeOrMalformedValue_isRefused(String value) {
        assertThatThrownBy(() -> new StorageKey(value)).isInstanceOf(BusinessException.class);
    }

    @Test
    void newKey_badPrefix_isRefused() {
        assertThatThrownBy(() -> StorageKey.newKey(Area.PUBLIC, "../x", "png", CLOCK))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
