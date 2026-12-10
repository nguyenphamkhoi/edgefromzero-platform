package com.edgefromzero.identity.oauth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HandleSuggestionTest {

    @Test
    void base_dottedLocalPart_becomesUnderscores() {
        assertThat(HandleSuggestion.base("John.Doe+news@example.com")).isEqualTo("john_doe_news");
    }

    @Test
    void base_shortOrEmptyLocalPart_getsPrefixToReachThreeCharacters() {
        assertThat(HandleSuggestion.base("al@example.com")).isEqualTo("user_al");
        assertThat(HandleSuggestion.base("...@example.com")).isEqualTo("user_");
        assertThat(HandleSuggestion.valid("user_")).isTrue();
    }

    @Test
    void base_longLocalPart_isCutToTwentyCharacters() {
        assertThat(HandleSuggestion.base("a".repeat(40) + "@example.com")).hasSize(20);
    }

    @Test
    void candidate_firstIsTheBaseThenNumbered_andNeverExceedsTwentyCharacters() {
        var base = "a".repeat(20);

        assertThat(HandleSuggestion.candidate("alice", 0)).isEqualTo("alice");
        assertThat(HandleSuggestion.candidate("alice", 1)).isEqualTo("alice2");
        assertThat(HandleSuggestion.candidate("alice", 8)).isEqualTo("alice9");
        assertThat(HandleSuggestion.candidate(base, 9)).hasSize(20).endsWith("10");
        assertThat(HandleSuggestion.valid(HandleSuggestion.candidate(base, 99))).isTrue();
    }

    @Test
    void candidate_reservedBase_getsANumberAtOnce() {
        assertThat(HandleSuggestion.candidate("admin", 0)).isEqualTo("admin2");
        assertThat(HandleSuggestion.valid("admin")).isFalse();
    }

    @Test
    void displayName_providerName_isCleanedAndCutToFiftyCharacters() {
        assertThat(HandleSuggestion.displayName("  <b>Ann</b>\n ", "ann")).isEqualTo("bAnn/b");
        assertThat(HandleSuggestion.displayName("x".repeat(80), "ann")).hasSize(50);
    }

    @Test
    void displayName_nothingUsable_fallsBackToTheHandle() {
        assertThat(HandleSuggestion.displayName(null, "ann")).isEqualTo("ann");
        assertThat(HandleSuggestion.displayName("<>", "ann")).isEqualTo("ann");
    }
}
