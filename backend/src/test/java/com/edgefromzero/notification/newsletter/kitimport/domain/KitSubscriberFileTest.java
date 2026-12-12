package com.edgefromzero.notification.newsletter.kitimport.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.edgefromzero.notification.newsletter.kitimport.domain.KitImportRejectedException.Reason;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitSubscriberFile.KitSubscriber;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitSubscriberFile.RefusedRow;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class KitSubscriberFileTest {

    private static KitSubscriberFile read(String text, boolean assumeConfirmed) {
        return KitSubscriberFile.read(text.getBytes(StandardCharsets.UTF_8), assumeConfirmed);
    }

    private static KitSubscriberFile read(String text) {
        return read(text, false);
    }

    private static Reason rejection(String text, boolean assumeConfirmed) {
        try {
            read(text, assumeConfirmed);
        } catch (KitImportRejectedException e) {
            return e.reason();
        }
        throw new AssertionError("not rejected");
    }

    @Test
    void read_everyStatus_countsAndSubscribersInFileOrder() {
        var file = read("first_name,email,status,created_at\n"
                + "Al,a@example.test,active,2021-03-04T10:00:00Z\n"
                + "Bo,B@Example.test ,unsubscribed,2021-03-05\n"
                + "Cy,c@example.test,cold,\n"
                + "Di,d@example.test,unconfirmed,2021-03-06\n"
                + "Ed,e@example.test,bounced,\n");

        assertThat(file.rows()).isEqualTo(5);
        assertThat(file.skippedUnconfirmed()).isEqualTo(1);
        assertThat(file.duplicatesMerged()).isZero();
        assertThat(file.refusedCount()).isZero();
        assertThat(file.subscribers())
                .extracting(s -> s.address().value(), KitSubscriber::status, KitSubscriber::kitDate)
                .containsExactly(
                        tuple("a@example.test", KitStatus.CONFIRMED, Instant.parse("2021-03-04T10:00:00Z")),
                        tuple("b@example.test", KitStatus.UNSUBSCRIBED, Instant.parse("2021-03-05T00:00:00Z")),
                        tuple("c@example.test", KitStatus.CONFIRMED, null),
                        tuple("e@example.test", KitStatus.UNSUBSCRIBED, null));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Email,Status,Created At",
                " EMAIL_ADDRESS ; state ; subscribed_at ",
                "email-address,STATE,Subscribed At"
            })
    void read_headerAliasesCaseAndSpaces_found(String header) {
        var delimiter = header.contains(";") ? ";" : ",";
        var file = read(header + "\na@example.test" + delimiter + "active" + delimiter + "2022-01-02\n");

        assertThat(file.subscribers()).hasSize(1);
        assertThat(file.subscribers().get(0).kitDate()).isEqualTo(Instant.parse("2022-01-02T00:00:00Z"));
    }

    @Test
    void read_noEmailColumn_rejectedInvalid() {
        assertThat(rejection("name,status\nAl,active\n", true)).isEqualTo(Reason.INVALID);
    }

    @Test
    void read_noStatusColumn_rejectedUnlessAssumeConfirmed() {
        var text = "email,first_name\na@example.test,Al\nb@example.test,Bo\n";

        assertThat(rejection(text, false)).isEqualTo(Reason.INVALID);
        var file = read(text, true);
        assertThat(file.subscribers()).extracting(KitSubscriber::status).containsOnly(KitStatus.CONFIRMED);
    }

    @Test
    void read_assumeConfirmedWithStatusColumn_statusStillRead() {
        var file = read("email,status\na@example.test,unsubscribed\nb@example.test,pending\n", true);

        assertThat(file.subscribers()).extracting(KitSubscriber::status).containsExactly(KitStatus.UNSUBSCRIBED);
        assertThat(file.skippedUnconfirmed()).isEqualTo(1);
    }

    @Test
    void read_invalidAddressMissingOrUnknownStatus_refusedRowsWithLineAndNoAddress() {
        var file = read("email,status\n"
                + "not-an-address,active\n"
                + ",active\n"
                + "c@example.test,\n"
                + "d@example.test,subscribed\n"
                + "e@example.test,f@example.test\n"
                + "g@example.test\n");

        assertThat(file.rows()).isEqualTo(6);
        assertThat(file.refusedCount()).isEqualTo(6);
        assertThat(file.subscribers()).isEmpty();
        assertThat(file.refused())
                .containsExactly(
                        new RefusedRow(2, "The email address is not valid."),
                        new RefusedRow(3, "The email address is missing."),
                        new RefusedRow(4, "The status is missing."),
                        new RefusedRow(5, "The status \"subscribed\" is not one the import knows."),
                        new RefusedRow(6, "The status is not one the import knows."),
                        new RefusedRow(7, "The status is missing."));
        assertThat(file.refused()).noneMatch(r -> r.reason().contains("@"));
    }

    @Test
    void read_moreThan200Refused_listsTheFirst200AndCountsAll() {
        var text = new StringBuilder("email,status\n");
        for (var i = 0; i < 250; i++) {
            text.append("bad").append(i).append(",active\n");
        }

        var file = read(text.toString());

        assertThat(file.refusedCount()).isEqualTo(250);
        assertThat(file.refused()).hasSize(KitSubscriberFile.MAX_REFUSED);
        assertThat(file.refused().get(199).line()).isEqualTo(201);
    }

    @Test
    void read_duplicates_mergedUnsubscribedWinsEarliestDateKept() {
        var file = read("email,status,created_at\n"
                + "a@example.test,active,2021-05-01\n"
                + "A@EXAMPLE.TEST,unsubscribed,2021-04-01\n"
                + "a@example.test,cold,\n"
                + "b@example.test,active,\n"
                + "b@example.test,confirmed,2020-01-01\n"
                + "b@example.test,pending,\n");

        assertThat(file.rows()).isEqualTo(6);
        assertThat(file.duplicatesMerged()).isEqualTo(3);
        assertThat(file.skippedUnconfirmed()).isEqualTo(1);
        assertThat(file.subscribers())
                .extracting(KitSubscriber::status, KitSubscriber::kitDate)
                .containsExactly(
                        tuple(KitStatus.UNSUBSCRIBED, Instant.parse("2021-04-01T00:00:00Z")),
                        tuple(KitStatus.CONFIRMED, Instant.parse("2020-01-01T00:00:00Z")));
    }

    @Test
    void read_moreThan50000Rows_rejectedTooLarge() {
        var text = new StringBuilder("email\n");
        for (var i = 0; i <= KitSubscriberFile.MAX_ROWS; i++) {
            text.append('a').append(i).append("@example.test\n");
        }

        assertThat(rejection(text.toString(), true)).isEqualTo(Reason.TOO_LARGE);
    }

    @Test
    void read_exactly50000Rows_read() {
        var text = new StringBuilder("email\n");
        for (var i = 0; i < KitSubscriberFile.MAX_ROWS; i++) {
            text.append('a').append(i).append("@example.test\n");
        }

        assertThat(read(text.toString(), true).subscribers()).hasSize(KitSubscriberFile.MAX_ROWS);
    }

    @ParameterizedTest
    @CsvSource({
        "2021-03-04T10:15:30Z, 2021-03-04T10:15:30Z",
        "2021-03-04T10:15:30.5+02:00, 2021-03-04T08:15:30.500Z",
        "2021-03-04T10:15:30, 2021-03-04T10:15:30Z",
        "2021-03-04 10:15:30 UTC, 2021-03-04T10:15:30Z",
        "2021-03-04 10:15:30, 2021-03-04T10:15:30Z",
        "2021-03-04, 2021-03-04T00:00:00Z"
    })
    void parseDate_isoForms_instant(String value, Instant expected) {
        assertThat(KitSubscriberFile.parseDate(value)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "04/03/2021", "yesterday", "2021-13-01"})
    void parseDate_otherText_empty(String value) {
        assertThat(KitSubscriberFile.parseDate(value)).isEmpty();
    }

    @Test
    void toString_subscriber_hidesTheAddress() {
        var file = read("email\nsecret@example.test\n", true);

        assertThat(file.subscribers().get(0).toString()).doesNotContain("secret");
    }
}
