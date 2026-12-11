package com.edgefromzero.journal.trade.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TradeFilterTest {

    @Test
    void of_everyPart_isRead() {
        var account = UUID.randomUUID();

        var filter = TradeFilter.of(
                List.of(account, account),
                null,
                null,
                "CLOSED",
                " London ",
                "2026-12-01T00:00:00Z",
                "2026-12-08T00:00:00Z");

        assertThat(filter.accountIds()).containsExactly(account);
        assertThat(filter.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(filter.tag()).isEqualTo("london");
        assertThat(filter.from()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(filter.to()).isEqualTo(Instant.parse("2026-12-08T00:00:00Z"));
    }

    @Test
    void of_nothing_isEveryTrade() {
        assertThat(TradeFilter.of(null, null, null, null, "", null, " ")).isEqualTo(TradeFilter.ALL);
        assertThat(TradeFilter.ALL.toReview()).isFalse();
    }

    @Test
    void toReviewOnly_keepsEveryOtherPart() {
        var filter = TradeFilter.of(null, null, null, "CLOSED", "london", null, null);

        var toReview = filter.toReviewOnly();

        assertThat(toReview.toReview()).isTrue();
        assertThat(toReview.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(toReview.tag()).isEqualTo("london");
    }

    @Test
    void of_brokenParts_isValidationFailed() {
        assertThatThrownBy(() -> TradeFilter.of(null, null, null, "closed", null, null, null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> TradeFilter.of(null, null, null, null, "no spaces", null, null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> TradeFilter.of(null, null, null, null, null, "2026-12-01", null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() ->
                        TradeFilter.of(null, null, null, null, null, "2026-12-02T00:00:00Z", "2026-12-01T00:00:00Z"))
                .isInstanceOf(BusinessException.class);
        var many = new ArrayList<UUID>();
        for (var i = 0; i <= TradeFilter.MAX_ACCOUNTS; i++) {
            many.add(UUID.randomUUID());
        }
        assertThatThrownBy(() -> TradeFilter.of(many, null, null, null, null, null, null))
                .isInstanceOf(BusinessException.class);
    }
}
