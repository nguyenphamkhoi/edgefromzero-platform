package com.edgefromzero.forum.category.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CategoryTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(60);

    private static CategoryDetails details(String name, String whoCanStart, boolean qaMode) {
        return CategoryDetails.of(name, "About it", 10, "#AABBCC", whoCanStart, qaMode);
    }

    private static Category system() {
        return new Category(
                UUID.randomUUID(),
                "blog-discussions",
                details("Blog discussions", "STAFF", false),
                SystemKey.BLOG_DISCUSSIONS,
                NOW,
                NOW,
                0);
    }

    // --- CategoryDetails

    @Test
    void of_validFields_areTrimmedAndTheColourLowerCase() {
        var details = CategoryDetails.of("  Strategy  ", "  Systems  ", 9999, "#AaBbCc", "STAFF", true);

        assertThat(details.name()).isEqualTo("Strategy");
        assertThat(details.description()).isEqualTo("Systems");
        assertThat(details.position()).isEqualTo(9999);
        assertThat(details.colour()).isEqualTo("#aabbcc");
        assertThat(details.whoCanStart()).isEqualTo(WhoCanStart.STAFF);
        assertThat(details.qaMode()).isTrue();
    }

    @Test
    void of_blankDescription_isNone() {
        assertThat(CategoryDetails.of("Ab", "   ", 0, "#000000", "EVERYONE", false)
                        .description())
                .isNull();
        assertThat(CategoryDetails.of("Ab", null, 0, "#000000", "EVERYONE", false)
                        .description())
                .isNull();
    }

    @Test
    void of_limits_acceptTheBoundsAndRefuseBeyond() {
        assertThat(CategoryDetails.of("x".repeat(50), "d".repeat(300), 0, "#000000", "EVERYONE", false)
                        .name())
                .hasSize(50);
        assertRejected(() -> CategoryDetails.of("x", null, 0, "#000000", "EVERYONE", false), "name");
        assertRejected(() -> CategoryDetails.of(" x ", null, 0, "#000000", "EVERYONE", false), "name");
        assertRejected(() -> CategoryDetails.of("x".repeat(51), null, 0, "#000000", "EVERYONE", false), "name");
        assertRejected(() -> CategoryDetails.of(null, null, 0, "#000000", "EVERYONE", false), "name");
        assertRejected(() -> CategoryDetails.of("Ab", "d".repeat(301), 0, "#000000", "EVERYONE", false), "description");
        assertRejected(() -> CategoryDetails.of("Ab", null, -1, "#000000", "EVERYONE", false), "position");
        assertRejected(() -> CategoryDetails.of("Ab", null, 10000, "#000000", "EVERYONE", false), "position");
        assertRejected(() -> CategoryDetails.of("Ab", null, null, "#000000", "EVERYONE", false), "position");
        assertRejected(() -> CategoryDetails.of("Ab", null, 0, "#000000", "SOMEONE", false), "whoCanStart");
        assertRejected(() -> CategoryDetails.of("Ab", null, 0, "#000000", null, false), "whoCanStart");
        assertRejected(() -> CategoryDetails.of("Ab", null, 0, "#000000", "EVERYONE", null), "qaMode");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "000000", "#00000", "#0000000", "#gggggg", "red"})
    void of_badColour_isRejected(String colour) {
        assertRejected(() -> CategoryDetails.of("Ab", null, 0, colour, "EVERYONE", false), "colour");
    }

    @Test
    void of_nullColour_isRejected() {
        assertRejected(() -> CategoryDetails.of("Ab", null, 0, null, "EVERYONE", false), "colour");
    }

    // --- CategorySlug

    @ParameterizedTest
    @ValueSource(strings = {"ab", "risk-management", "a1-b2-c3", "0123456789012345678901234567890123456789"})
    void slug_valid_isKept(String slug) {
        assertThat(CategorySlug.of(slug)).isEqualTo(slug);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"a", "Ab", "-ab", "ab-", "a--b", "a b", "a_b", "01234567890123456789012345678901234567890", ""})
    void slug_invalid_isRejected(String slug) {
        assertRejected(() -> CategorySlug.of(slug), "slug");
    }

    @Test
    void slug_null_isRejected() {
        assertRejected(() -> CategorySlug.of(null), "slug");
    }

    // --- Category

    @Test
    void create_newCategory_isNotASystemCategoryAtVersionZero() {
        var category = Category.create(UUID.randomUUID(), "strategy", details("Strategy", "EVERYONE", true), NOW);

        assertThat(category.system()).isFalse();
        assertThat(category.systemKey()).isNull();
        assertThat(category.version()).isZero();
        assertThat(category.createdAt()).isEqualTo(NOW);
        assertThat(category.updatedAt()).isEqualTo(NOW);
        assertThat(category.auditFields())
                .containsEntry("slug", "strategy")
                .containsEntry("name", "Strategy")
                .containsEntry("colour", "#aabbcc")
                .containsEntry("whoCanStart", "EVERYONE")
                .containsEntry("qaMode", true);
    }

    @Test
    void edit_changedFields_answersOnlyThoseAndMovesUpdatedAt() {
        var category = Category.create(UUID.randomUUID(), "strategy", details("Strategy", "EVERYONE", false), NOW);

        var changes = category.edit(CategoryDetails.of("Strategy", null, 10, "#aabbcc", "STAFF", false), LATER);

        assertThat(changes.none()).isFalse();
        assertThat(changes.before()).containsOnlyKeys("description", "whoCanStart");
        assertThat(changes.before()).containsEntry("description", "About it").containsEntry("whoCanStart", "EVERYONE");
        assertThat(changes.after()).containsEntry("description", null).containsEntry("whoCanStart", "STAFF");
        assertThat(category.details().whoCanStart()).isEqualTo(WhoCanStart.STAFF);
        assertThat(category.updatedAt()).isEqualTo(LATER);
    }

    @Test
    void edit_nothingChanged_isNoChangeAndKeepsUpdatedAt() {
        var category = Category.create(UUID.randomUUID(), "strategy", details("Strategy", "EVERYONE", false), NOW);

        var changes = category.edit(details("Strategy", "EVERYONE", false), LATER);

        assertThat(changes.none()).isTrue();
        assertThat(category.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void edit_descriptionAdded_answersNullBefore() {
        var category = Category.create(
                UUID.randomUUID(), "strategy", CategoryDetails.of("Ab", null, 0, "#000000", "EVERYONE", false), NOW);

        var changes = category.edit(CategoryDetails.of("Ab", "New", 0, "#000000", "EVERYONE", false), LATER);

        assertThat(changes.before()).containsEntry("description", null);
        assertThat(changes.after()).containsEntry("description", "New");
    }

    @Test
    void edit_systemCategoryNameColourPosition_isAllowed() {
        var category = system();

        var changes = category.edit(CategoryDetails.of("Post talk", "New", 5, "#123456", "STAFF", false), LATER);

        assertThat(changes.after()).containsOnlyKeys("name", "description", "position", "colour");
        assertThat(category.details().name()).isEqualTo("Post talk");
    }

    @Test
    void edit_systemCategoryWhoCanStartOrQaMode_isProtected() {
        var category = system();

        assertThatThrownBy(() -> category.edit(details("Blog discussions", "EVERYONE", false), LATER))
                .isInstanceOf(SystemCategoryProtectedException.class);
        assertThatThrownBy(() -> category.edit(details("Blog discussions", "STAFF", true), LATER))
                .isInstanceOf(SystemCategoryProtectedException.class);
        assertThat(category.details().whoCanStart()).isEqualTo(WhoCanStart.STAFF);
    }

    @Test
    void checkDeletable_systemCategory_isProtected_andAnOtherIsNot() {
        assertThatThrownBy(() -> system().checkDeletable()).isInstanceOf(SystemCategoryProtectedException.class);
        Category.create(UUID.randomUUID(), "strategy", details("Strategy", "EVERYONE", false), NOW)
                .checkDeletable();
    }

    @Test
    void stored_raisesTheVersion() {
        var category = system();

        category.stored();

        assertThat(category.version()).isEqualTo(1);
    }

    private static void assertRejected(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String field) {
        assertThatThrownBy(call).isInstanceOf(CategoryRejectedException.class).hasMessageContaining(field);
    }
}
