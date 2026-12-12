package com.edgefromzero.journal.share.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.trade.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SharedTradePostTest {

    private static final LocalDate ENTRY = LocalDate.of(2026, 12, 1);
    private static final LocalDate EXIT = LocalDate.of(2026, 12, 2);

    private static SharedTradePost.Facts facts(String symbol, String setup, BigDecimal r) {
        return new SharedTradePost.Facts(symbol, Direction.LONG, Timeframe.H1, setup, ENTRY, EXIT, r);
    }

    @Test
    void title_withSetupAndR_joinsThemWithDots_andSignsTheR() {
        assertThat(SharedTradePost.title(facts("EURUSD", "Breakout", new BigDecimal("1.5049"))))
                .isEqualTo("EURUSD long · Breakout · +1.50R");
        assertThat(SharedTradePost.title(new SharedTradePost.Facts(
                        "GBPJPY", Direction.SHORT, null, null, ENTRY, EXIT, new BigDecimal("-0.755"))))
                .isEqualTo("GBPJPY short · -0.76R");
        assertThat(SharedTradePost.r(new BigDecimal("-0.0040"))).isEqualTo("+0.00R");
    }

    @Test
    void title_shorterThanTen_isPadded_andLongerThan120_isCut() {
        assertThat(SharedTradePost.title(facts("DAX", null, null))).isEqualTo("DAX long trade review");
        var long60 = "S".repeat(60);
        var title = SharedTradePost.title(facts("X".repeat(20), long60 + " " + long60, BigDecimal.ONE));
        assertThat(title.length()).isLessThanOrEqualTo(SharedTradePost.TITLE_MAX);
        assertThat(title).startsWith("XXXXXXXXXXXXXXXXXXXX long · S");
    }

    @Test
    void body_escapesEveryText_keepsLineBreaks_andShowsTickedTextsInOrder() {
        var texts = Map.of(
                ShareField.LESSON, List.of("Wait\nfor the <close>"),
                ShareField.CONFLUENCES, List.of("Session open", "  ", "A & B"),
                ShareField.THESIS, List.of("Sweep \"then\" break"));

        var html = SharedTradePost.body(facts("XAUUSD", "Sweep", new BigDecimal("2")), texts);

        assertThat(html)
                .startsWith("<ul><li><strong>Instrument:</strong> XAUUSD</li><li><strong>Direction:</strong> Long</li>"
                        + "<li><strong>Timeframe:</strong> H1</li><li><strong>Setup:</strong> Sweep</li>"
                        + "<li><strong>Entry day:</strong> 2026-12-01</li><li><strong>Exit day:</strong> 2026-12-02"
                        + "</li><li><strong>Result:</strong> +2.00R</li></ul>")
                .contains("<h3>Thesis</h3><p>Sweep &quot;then&quot; break</p>")
                .contains("<h3>Confluences</h3><ul><li>Session open</li><li>A &amp; B</li></ul>")
                .endsWith("<h3>Lesson</h3><p>Wait<br>for the &lt;close&gt;</p>");
        assertThat(html.indexOf("Thesis")).isLessThan(html.indexOf("Confluences"));
    }

    @Test
    void body_withoutOptionalFacts_leavesThemOut_andSkipsEmptyTexts() {
        var facts = new SharedTradePost.Facts("EURUSD", Direction.SHORT, null, null, ENTRY, EXIT, null);

        var html = SharedTradePost.body(facts, Map.of(ShareField.WENT_WELL, List.of(" ")));

        assertThat(html)
                .doesNotContain("Timeframe", "Setup", "Result", "What went well")
                .contains("Short");
    }

    @Test
    void images_areParagraphsWithEscapedAlt() {
        assertThat(SharedTradePost.images(
                        List.of(new SharedTradePost.Image("/media/journal/2026/a.png", "At \"entry\""))))
                .isEqualTo("<p><img src=\"/media/journal/2026/a.png\" alt=\"At &quot;entry&quot;\"></p>");
        assertThat(SharedTradePost.escape("it's")).isEqualTo("it&#39;s");
    }

    @Test
    void shareField_of_parsesValues_andRefusesUnknownOrRepeated() {
        assertThat(ShareField.of(List.of("LESSON", "THESIS"))).containsExactly(ShareField.THESIS, ShareField.LESSON);
        assertThat(ShareField.of(null)).isEmpty();
        assertThatThrownBy(() -> ShareField.of(List.of("NET_RESULT"))).isInstanceOf(ShareRejectedException.class);
        assertThatThrownBy(() -> ShareField.of(List.of("LESSON", "LESSON")))
                .isInstanceOf(ShareRejectedException.class)
                .hasMessageContaining("repeat");
    }

    @Test
    void sharedTrade_unshared_movesOnce() {
        var now = Instant.parse("2026-12-12T10:00:00Z");
        var share = SharedTrade.shared(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new SharedTrade.Projection("EURUSD long trade review", "<p>x</p>", List.of()),
                now);

        var unshared = share.unshared(now.plusSeconds(60));

        assertThat(unshared.status()).isEqualTo(ShareStatus.UNSHARED);
        assertThat(unshared.unsharedAt()).isEqualTo(now.plusSeconds(60));
        assertThat(unshared.sharedAt()).isEqualTo(now);
        assertThatThrownBy(() -> unshared.unshared(now)).isInstanceOf(ShareTransitionException.class);
    }
}
