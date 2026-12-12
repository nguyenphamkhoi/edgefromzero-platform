package com.edgefromzero.journal.image.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TradeImageTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");
    private static final UUID ADA = UUID.randomUUID();
    private static final UUID TRADE = UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://www.tradingview.com/x/AbC123/",
                "https://tradingview.com/x/AbC123",
                "  https://www.tradingview.com/x/z9/  "
            })
    void link_snapshotLink_isStoredTrimmed(String url) {
        var image = TradeImage.link(UUID.randomUUID(), ADA, TRADE, ImageStage.AT_ENTRY, url, null, NOW);

        assertThat(image.kind()).isEqualTo(ImageKind.LINK);
        assertThat(image.externalUrl()).isEqualTo(url.strip());
        assertThat(image.fileKey()).isNull();
        assertThat(image.bytes()).isZero();
        assertThat(image.width()).isNull();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://www.tradingview.com/x/AbC123/",
                "https://www.tradingview.com/chart/AbC123/",
                "https://evil.example/x/AbC123/",
                "https://www.tradingview.com.evil.example/x/AbC123/",
                "https://www.tradingview.com/x/AbC123/extra",
                "https://www.tradingview.com/x/Ab-C/",
                "https://www.tradingview.com/x//",
                "javascript:alert(1)",
                ""
            })
    void link_otherUrl_isRefused(String url) {
        assertThatThrownBy(() -> TradeImage.link(UUID.randomUUID(), ADA, TRADE, ImageStage.AT_ENTRY, url, null, NOW))
                .isInstanceOf(TradingViewLinkInvalidException.class);
    }

    @Test
    void link_null_isRefused() {
        assertThat(TradingViewLink.of(null)).isEmpty();
    }

    @Test
    void file_withCaption_keepsItTrimmed() {
        var image = file("  Entry on the retest  ");

        assertThat(image.kind()).isEqualTo(ImageKind.FILE);
        assertThat(image.caption()).isEqualTo("Entry on the retest");
        assertThat(image.createdAt()).isEqualTo(NOW);
    }

    @Test
    void caption_blank_isNone_andTooLongOrMultiLine_isRefused() {
        assertThat(file("   ").caption()).isNull();
        assertThat(Caption.of("é".repeat(200))).hasSize(200);
        assertThatThrownBy(() -> Caption.of("a".repeat(201))).isInstanceOf(ImageRejectedException.class);
        assertThatThrownBy(() -> Caption.of("two\nlines")).isInstanceOf(ImageRejectedException.class);
    }

    @Test
    void stage_of_knownAndUnknown() {
        assertThat(ImageStage.of("REVIEW")).isEqualTo(ImageStage.REVIEW);
        assertThatThrownBy(() -> ImageStage.of("review")).isInstanceOf(ImageRejectedException.class);
        assertThatThrownBy(() -> ImageStage.of(null)).isInstanceOf(ImageRejectedException.class);
    }

    @Test
    void edited_changesStageAndCaptionOnly() {
        var image = file("Before");
        var later = NOW.plusSeconds(60);

        var edited = image.edited(ImageStage.REVIEW, "After", later);

        assertThat(edited.stage()).isEqualTo(ImageStage.REVIEW);
        assertThat(edited.caption()).isEqualTo("After");
        assertThat(edited.updatedAt()).isEqualTo(later);
        assertThat(edited.createdAt()).isEqualTo(NOW);
        assertThat(edited.fileKey()).isEqualTo(image.fileKey());
        assertThat(edited.bytes()).isEqualTo(image.bytes());
    }

    @Test
    void constructor_sourceAndSize_mustFit() {
        var id = UUID.randomUUID();
        var key = "private/journal/2026/a.png";
        var url = "https://www.tradingview.com/x/a/";
        assertThatThrownBy(() -> new TradeImage(id, ADA, TRADE, ImageStage.AT_ENTRY, key, url, 1, 1, 1, null, NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new TradeImage(id, ADA, TRADE, ImageStage.AT_ENTRY, null, null, 0, null, null, null, NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () -> new TradeImage(id, ADA, TRADE, ImageStage.AT_ENTRY, key, null, 0, 1, 1, null, NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new TradeImage(id, ADA, TRADE, ImageStage.AT_ENTRY, key, null, 10, null, 1, null, NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new TradeImage(id, ADA, TRADE, ImageStage.AT_ENTRY, null, url, 10, null, null, null, NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new TradeImage(id, ADA, TRADE, ImageStage.AT_ENTRY, null, url, 0, 5, null, null, NOW, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static TradeImage file(String caption) {
        return TradeImage.file(
                UUID.randomUUID(),
                ADA,
                TRADE,
                ImageStage.BEFORE_ENTRY,
                "private/journal/2026/" + UUID.randomUUID() + ".png",
                1234,
                40,
                30,
                caption,
                NOW);
    }
}
