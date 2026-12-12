package com.edgefromzero.notification.newsletter.kitimport.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.notification.newsletter.kitimport.domain.KitCsvReader.Record;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitImportRejectedException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class KitCsvReaderTest {

    private static List<Record> read(String text) {
        return KitCsvReader.read(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void read_plainCommaFile_recordsWithTheirLines() {
        var records = read("email,status\na@example.test,active\nb@example.test,unsubscribed\n");

        assertThat(records)
                .containsExactly(
                        new Record(1, List.of("email", "status")),
                        new Record(2, List.of("a@example.test", "active")),
                        new Record(3, List.of("b@example.test", "unsubscribed")));
    }

    @Test
    void read_quotedFields_delimiterDoubledQuoteAndLineBreakKept() {
        var records = read("email,first_name,status\r\n"
                + "\"a@example.test\",\"Smith, \"\"Al\"\"\",active\r\n"
                + "b@example.test,\"two\r\nlines\",cold\r\n");

        assertThat(records.get(1)).isEqualTo(new Record(2, List.of("a@example.test", "Smith, \"Al\"", "active")));
        assertThat(records.get(2)).isEqualTo(new Record(3, List.of("b@example.test", "two\r\nlines", "cold")));
    }

    @Test
    void read_lineAfterAQuotedLineBreak_countsTheExtraLine() {
        var records = read("email,note\na@example.test,\"x\ny\"\nb@example.test,z\n");

        assertThat(records.get(2).line()).isEqualTo(4);
    }

    @Test
    void read_semicolonHeader_splitsOnSemicolonOnly() {
        var records = read("Email Address;State;Note\na@example.test;active;\"a, b\"\n");

        assertThat(records.get(0).fields()).containsExactly("Email Address", "State", "Note");
        assertThat(records.get(1).fields()).containsExactly("a@example.test", "active", "a, b");
    }

    @Test
    void read_commaInsideQuotedHeaderName_doesNotCountAsDelimiter() {
        assertThat(KitCsvReader.delimiter("\"a,b,c\";email;status")).isEqualTo(';');
        assertThat(KitCsvReader.delimiter("email")).isEqualTo(',');
        assertThat(KitCsvReader.delimiter("email;status,x,y")).isEqualTo(',');
    }

    @Test
    void read_byteOrderMarkAndBlankLines_ignored() {
        var records = read("﻿email,status\n\n   \na@example.test,active\n\n");

        assertThat(records).hasSize(2);
        assertThat(records.get(0).fields().get(0)).isEqualTo("email");
        assertThat(records.get(1).line()).isEqualTo(4);
    }

    @Test
    void read_lastLineWithoutLineBreak_read() {
        assertThat(read("email\na@example.test")).hasSize(2);
    }

    @Test
    void read_unterminatedQuote_refusedInvalid() {
        assertThatThrownBy(() -> read("email,status\n\"a@example.test,active\n"))
                .isInstanceOf(KitImportRejectedException.class)
                .hasMessageContaining("line 2")
                .extracting(e -> ((KitImportRejectedException) e).reason())
                .isEqualTo(Reason.INVALID);
    }

    @Test
    void read_notUtf8OrBinaryOrEmpty_refusedInvalid() {
        var latin1 = "email\nmüller@example.test\n".getBytes(StandardCharsets.ISO_8859_1);
        var binary = new byte[] {'P', 'K', 3, 4, 0, 0, 1};

        for (var content : List.of(latin1, binary, new byte[0], "\n\n".getBytes(StandardCharsets.UTF_8))) {
            assertThatThrownBy(() -> KitCsvReader.read(content))
                    .isInstanceOf(KitImportRejectedException.class)
                    .extracting(e -> ((KitImportRejectedException) e).reason())
                    .isEqualTo(Reason.INVALID);
        }
    }
}
