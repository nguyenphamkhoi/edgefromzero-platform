package com.edgefromzero.journal.plan.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The limits of JRN-05 §3 and the complete Plan of decision 16. */
class PlanDetailsTest {

    private static PlanDetails plan(String thesis, String invalidation, Integer confidence) {
        return PlanDetails.of(thesis, List.of(), null, null, invalidation, confidence, List.of(), null, List.of());
    }

    private static PlanDetails confluences(List<String> confluences) {
        return PlanDetails.of(null, confluences, null, null, null, null, List.of(), null, List.of());
    }

    private static PlanDetails emotions(List<String> emotions, Integer intensity) {
        return PlanDetails.of(null, List.of(), null, null, null, null, emotions, intensity, List.of());
    }

    private static PlanDetails checklist(List<ChecklistAnswer> answers) {
        return PlanDetails.of(null, List.of(), null, null, null, null, List.of(), null, answers);
    }

    @Test
    void complete_thesisInvalidationAndConfidence_isTrueOnlyWithAllThree() {
        assertThat(plan("Sweep then break", "Close below 1990", 4).complete()).isTrue();
        assertThat(plan(null, "Close below 1990", 4).complete()).isFalse();
        assertThat(plan("Sweep then break", "  ", 4).complete()).isFalse();
        assertThat(plan("Sweep then break", "Close below 1990", null).complete())
                .isFalse();
        assertThat(PlanDetails.EMPTY.complete()).isFalse();
    }

    @Test
    void of_texts_areTrimmedAndBlankIsNone() {
        var details = PlanDetails.of("  Thesis  ", null, "\n HTF up \n", " ", "Below", 1, List.of(), null, List.of());

        assertThat(details.thesis()).isEqualTo("Thesis");
        assertThat(details.htfContext()).isEqualTo("HTF up");
        assertThat(details.rationale()).isNull();
        assertThat(details.confluences()).isEmpty();
        assertThat(details.checklist()).isEmpty();
    }

    @Test
    void of_textOver2000Characters_isRejected() {
        var exact = "a".repeat(2000);

        assertThat(plan(exact, null, null).thesis()).hasSize(2000);
        assertThatThrownBy(() -> plan(exact + "b", null, null)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() ->
                        PlanDetails.of(null, List.of(), null, exact + "b", null, null, List.of(), null, List.of()))
                .hasMessageContaining("rationale");
    }

    @Test
    void of_confidenceOutside1To5_isRejected() {
        assertThat(plan(null, null, 1).confidence()).isEqualTo(1);
        assertThat(plan(null, null, 5).confidence()).isEqualTo(5);
        assertThatThrownBy(() -> plan(null, null, 0)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> plan(null, null, 6)).isInstanceOf(PlanRejectedException.class);
    }

    @Test
    void of_confluences_dropRepeatsCaseInsensitivelyKeepingTheFirstSpelling() {
        var details = confluences(List.of(" Session open ", "Liquidity sweep", "session OPEN", "FVG"));

        assertThat(details.confluences()).containsExactly("Session open", "Liquidity sweep", "FVG");
    }

    @Test
    void of_confluenceItems_mustBe1To100CharactersAndAtMost20() {
        var twenty = new ArrayList<String>();
        for (var i = 0; i < 20; i++) {
            twenty.add("Item " + i);
        }
        assertThat(confluences(twenty).confluences()).hasSize(20);
        var withRepeat = new ArrayList<>(twenty);
        withRepeat.add("item 0");
        assertThat(confluences(withRepeat).confluences()).hasSize(20);
        var tooMany = new ArrayList<>(twenty);
        tooMany.add("Item 20");

        assertThatThrownBy(() -> confluences(tooMany)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> confluences(List.of(" "))).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> confluences(List.of("x".repeat(101)))).isInstanceOf(PlanRejectedException.class);
        assertThat(confluences(null).confluences()).isEmpty();
    }

    @Test
    void of_emotions_fromTheFixedListWithAnIntensity() {
        var details = emotions(List.of("FOMO", "CALM"), 3);

        assertThat(details.emotionsBefore()).containsExactly(Emotion.FOMO, Emotion.CALM);
        assertThat(details.emotionBeforeIntensity()).isEqualTo(3);
        assertThat(emotions(null, null).emotionsBefore()).isEmpty();
    }

    @Test
    void of_emotionWithoutIntensity_orIntensityWithoutEmotion_isRejected() {
        assertThatThrownBy(() -> emotions(List.of("CALM"), null)).hasMessageContaining("emotionBeforeIntensity");
        assertThatThrownBy(() -> emotions(List.of("CALM"), 6)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> emotions(List.of("CALM"), 0)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> emotions(List.of(), 3)).hasMessageContaining("needs at least one emotion");
    }

    @Test
    void of_unknownOrRepeatedEmotion_isRejected() {
        assertThatThrownBy(() -> emotions(List.of("HAPPY"), 2)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> emotions(List.of("calm"), 2)).isInstanceOf(PlanRejectedException.class);
        assertThatThrownBy(() -> emotions(List.of("CALM", "CALM"), 2)).hasMessageContaining("repeat");
    }

    @Test
    void of_checklist_keepsTheOrderAndRefusesARepeatedKeyOrMoreThan40() {
        var details = checklist(List.of(
                ChecklistAnswer.of("rule:a:1", "Trend on H4", "YES"),
                ChecklistAnswer.of("avoid:b", "Avoid: Moving the SL", "NA")));

        assertThat(details.checklist()).extracting(ChecklistAnswer::itemKey).containsExactly("rule:a:1", "avoid:b");
        var repeated = List.of(ChecklistAnswer.of("k", "One", "YES"), ChecklistAnswer.of("k", "Two", "NO"));
        assertThatThrownBy(() -> checklist(repeated)).hasMessageContaining("twice");
        var many = new ArrayList<ChecklistAnswer>();
        for (var i = 0; i < 41; i++) {
            many.add(ChecklistAnswer.of("k" + i, "Item", "NO"));
        }
        assertThatThrownBy(() -> checklist(many)).hasMessageContaining("40");
        assertThat(checklist(null).checklist()).isEmpty();
    }

    @Test
    void checklistAnswer_of_checksKeyTextAndAnswer() {
        var answer = ChecklistAnswer.of(" rule:a:1 ", " Trend ", "NO");

        assertThat(answer).isEqualTo(new ChecklistAnswer("rule:a:1", "Trend", ChecklistAnswer.Answer.NO));
        assertThatThrownBy(() -> ChecklistAnswer.of("", "Trend", "YES")).hasMessageContaining("itemKey");
        assertThatThrownBy(() -> ChecklistAnswer.of("k".repeat(81), "Trend", "YES"))
                .hasMessageContaining("itemKey");
        assertThatThrownBy(() -> ChecklistAnswer.of("k", null, "YES")).hasMessageContaining("itemText");
        assertThatThrownBy(() -> ChecklistAnswer.of("k", "t".repeat(201), "YES"))
                .hasMessageContaining("itemText");
        assertThatThrownBy(() -> ChecklistAnswer.of("k", "Trend", "MAYBE")).hasMessageContaining("YES, NO or NA");
        assertThatThrownBy(() -> ChecklistAnswer.of("k", "Trend", null)).hasMessageContaining("YES, NO or NA");
    }
}
