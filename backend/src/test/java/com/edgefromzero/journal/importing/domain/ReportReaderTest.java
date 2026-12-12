package com.edgefromzero.journal.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/** Reading the hand-made MT5 HTML and CSV fixtures (W16: no real report yet), the formats and the refusals. */
class ReportReaderTest {

    static byte[] fixture(String name) {
        try (var in =
                Objects.requireNonNull(ReportReaderTest.class.getResourceAsStream("/journal/import/" + name), name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The text as MT5 saves its HTML reports: UTF-16LE with a byte-order mark. */
    static byte[] utf16Le(byte[] utf8) {
        var body = new String(utf8, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_16LE);
        var bytes = new byte[body.length + 2];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xFE;
        System.arraycopy(body, 0, bytes, 2, body.length);
        return bytes;
    }

    private static ReportRejectedException.Reason refusal(String text) {
        try {
            ReportReader.read(text.getBytes(StandardCharsets.UTF_8));
        } catch (ReportRejectedException e) {
            return e.reason();
        }
        throw new AssertionError("not refused");
    }

    @Test
    void read_mt5HtmlUtf16_readsThePositionsTableByHeaderNameAndTheLogin() {
        var report = ReportReader.read(utf16Le(fixture("mt5-report.html")));

        assertThat(report.format()).isEqualTo(ImportFormat.MT5_HTML);
        assertThat(report.login()).isEqualTo("51234567");
        assertThat(report.rows())
                .extracting(ReportRow::positionId)
                .containsExactly("1001", "1002", "1003", "1004", "1005", "1006");
        var first = report.rows().get(0);
        assertThat(first.openTime()).isEqualTo("2026.12.01 10:00:00");
        assertThat(first.symbol()).isEqualTo("XAUUSD");
        assertThat(first.type()).isEqualTo("buy");
        assertThat(first.volume()).isEqualTo("0.10");
        assertThat(first.openPrice()).isEqualTo("2000.00");
        assertThat(first.stopLoss()).isEqualTo("1990.00");
        assertThat(first.takeProfit()).isEqualTo("2030.00");
        assertThat(first.closeTime()).isEqualTo("2026.12.01 12:30:00");
        assertThat(first.closePrice()).isEqualTo("2010.00");
        assertThat(first.commission()).isEqualTo("-0.70");
        assertThat(first.swap()).isEqualTo("0.00");
        assertThat(first.profit()).isEqualTo("100.00");
        assertThat(first.line()).isGreaterThan(40);
        assertThat(report.rows().get(1).takeProfit()).isNull();
        assertThat(report.rows().get(4).profit()).isEqualTo("1 200.00");
        assertThat(report.toString()).doesNotContain("51234567");
    }

    @Test
    void read_mt5HtmlUtf8_readsTheSameRows() {
        var report = ReportReader.read(fixture("mt5-report.html"));

        assertThat(report.format()).isEqualTo(ImportFormat.MT5_HTML);
        assertThat(report.rows()).hasSize(6);
    }

    @Test
    void read_htmlWithoutLoginLine_hasNoLogin() {
        var html = "<html><table><tr><td>Positions</td></tr>"
                + "<tr><td>Time</td><td>Position</td><td>Symbol</td><td>Type</td><td>Volume</td><td>Price</td>"
                + "<td>S/L</td><td>T/P</td><td>Time</td><td>Price</td><td>Commission</td><td>Swap</td><td>Profit</td>"
                + "</tr><tr><td>2026.12.01 10:00</td><td>7</td><td>XAUUSD</td><td>buy</td><td>1</td><td>1</td><td></td>"
                + "<td></td><td>2026.12.01 11:00</td><td>2</td><td>0</td><td>0</td><td>1</td></tr></table></html>";

        var report = ReportReader.read(html.getBytes(StandardCharsets.UTF_8));

        assertThat(report.login()).isNull();
        assertThat(report.rows())
                .singleElement()
                .satisfies(row -> assertThat(row.positionId()).isEqualTo("7"));
    }

    @Test
    void read_htmlWithAMissingColumn_isLayoutUnknownNamingIt() {
        var html = "<html><table><tr><th>Positions</th></tr>"
                + "<tr><td>Time</td><td>Position</td><td>Symbol</td><td>Type</td><td>Volume</td><td>Price</td>"
                + "<td>S / L</td><td>T / P</td><td>Time</td><td>Price</td><td>Commission</td><td>Profit</td></tr>"
                + "</table></html>";

        assertThatThrownBy(() -> ReportReader.read(html.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOfSatisfying(
                        ReportRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(ReportRejectedException.Reason.LAYOUT_UNKNOWN))
                .hasMessageContaining("\"Swap\"");
    }

    @Test
    void read_htmlWithoutPositions_isFormatUnknown() {
        assertThat(refusal("<html><body><table><tr><td>Deals</td></tr></table></body></html>"))
                .isEqualTo(ReportRejectedException.Reason.FORMAT_UNKNOWN);
    }

    @Test
    void read_positionsWithoutHeader_isLayoutUnknown() {
        assertThat(refusal("<html><table><tr><td>Positions</td></tr></table></html>"))
                .isEqualTo(ReportRejectedException.Reason.LAYOUT_UNKNOWN);
    }

    @Test
    void read_csvWithAliasesAndQuotes_readsTheRowsWithTheirLines() {
        var report = ReportReader.read(fixture("positions.csv"));

        assertThat(report.format()).isEqualTo(ImportFormat.CSV);
        assertThat(report.login()).isNull();
        assertThat(report.rows()).extracting(ReportRow::positionId).containsExactly("2001", "2002", "2003");
        assertThat(report.rows()).extracting(ReportRow::line).containsExactly(2, 3, 5);
        var first = report.rows().get(0);
        assertThat(first.symbol()).isEqualTo("xauusd");
        assertThat(first.openTime()).isEqualTo("2026.12.01 10:00:00");
        assertThat(first.closeTime()).isEqualTo("2026.12.01 11:00");
        assertThat(first.takeProfit()).isNull();
        assertThat(first.profit()).isEqualTo("275.00");
    }

    @Test
    void read_csvWithMtNamesAndCommas_readsTheFirstTimeAsOpenAndTheSecondAsClose() {
        var csv = "Time,Position,Symbol,Type,Volume,Price,S / L,T / P,Time,Price,Commission,Swap,Profit\r\n"
                + "2026.12.01 10:00,9,XAUUSD,buy,1,2000,0,0,2026.12.01 11:00,2001,0,0,100\r\n";

        var row = ReportReader.read(csv.getBytes(StandardCharsets.UTF_8)).rows().get(0);

        assertThat(row.openTime()).isEqualTo("2026.12.01 10:00");
        assertThat(row.closeTime()).isEqualTo("2026.12.01 11:00");
        assertThat(row.openPrice()).isEqualTo("2000");
        assertThat(row.closePrice()).isEqualTo("2001");
    }

    @Test
    void read_csvWithTabsAndAUtf8Mark_readsIt() {
        var csv = "﻿Time\tPosition\tSymbol\tType\tVolume\tPrice\tS / L\tT / P\tTime\tPrice\tCommission\tSwap\tProfit\n"
                + "\n"
                + "2026.12.01 10:00\t9\tXAUUSD\tsell\t1\t2000\t\t\t2026.12.01 11:00\t1999\t0\t0\t100\n";
        var bytes = csv.substring(1).getBytes(StandardCharsets.UTF_8);
        var marked = new byte[bytes.length + 3];
        marked[0] = (byte) 0xEF;
        marked[1] = (byte) 0xBB;
        marked[2] = (byte) 0xBF;
        System.arraycopy(bytes, 0, marked, 3, bytes.length);

        var report = ReportReader.read(marked);

        assertThat(report.rows()).singleElement().satisfies(row -> {
            assertThat(row.type()).isEqualTo("sell");
            assertThat(row.line()).isEqualTo(3);
        });
    }

    @Test
    void read_csvMissingAColumn_isLayoutUnknownNamingIt() {
        assertThatThrownBy(() ->
                        ReportReader.read("Position;Symbol;Type\n1;XAUUSD;buy\n".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ReportRejectedException.class)
                .hasMessageContaining("\"Time\"");
    }

    @Test
    void read_textWithoutDelimiter_isFormatUnknown() {
        assertThat(refusal("just some text\nmore")).isEqualTo(ReportRejectedException.Reason.FORMAT_UNKNOWN);
    }

    @Test
    void read_binaryOrEmpty_isFormatUnknown() {
        assertThat(refusal("a,b\u0000c")).isEqualTo(ReportRejectedException.Reason.FORMAT_UNKNOWN);
        assertThat(refusal("   \n  ")).isEqualTo(ReportRejectedException.Reason.FORMAT_UNKNOWN);
        assertThatThrownBy(() -> ReportReader.read(new byte[] {(byte) 0xC3, (byte) 0x28, ',', 'a'}))
                .isInstanceOfSatisfying(
                        ReportRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(ReportRejectedException.Reason.FORMAT_UNKNOWN));
    }

    @Test
    void read_unterminatedQuote_isFormatUnknown() {
        assertThat(refusal("a,b\n\"open,1\n")).isEqualTo(ReportRejectedException.Reason.FORMAT_UNKNOWN);
    }

    @Test
    void read_moreThan5MegaBytes_isTooLarge() {
        assertThatThrownBy(() -> ReportReader.read(new byte[ReportReader.MAX_BYTES + 1]))
                .isInstanceOfSatisfying(
                        ReportRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(ReportRejectedException.Reason.TOO_LARGE));
    }

    @Test
    void read_moreThan5000Rows_isTooLarge() {
        var csv = new StringBuilder(
                "Time,Position,Symbol,Type,Volume,Price,S / L,T / P,Time,Price,Commission,Swap,Profit\n");
        for (var i = 0; i <= ReportReader.MAX_ROWS; i++) {
            csv.append("2026.12.01 10:00,").append(i).append(",X,buy,1,1,,,2026.12.01 11:00,1,0,0,0\n");
        }

        assertThat(refusal(csv.toString())).isEqualTo(ReportRejectedException.Reason.TOO_LARGE);
    }

    @Test
    void read_moreThan5000HtmlRows_isTooLarge() {
        var html = new StringBuilder("<html><table><tr><td>Positions</td></tr><tr><td>Time</td><td>Position</td>"
                + "<td>Symbol</td><td>Type</td><td>Volume</td><td>Price</td><td>S / L</td><td>T / P</td><td>Time</td>"
                + "<td>Price</td><td>Commission</td><td>Swap</td><td>Profit</td></tr>");
        for (var i = 0; i <= ReportReader.MAX_ROWS; i++) {
            html.append("<tr><td>2026.12.01 10:00</td><td>").append(i).append("</td></tr>");
        }

        assertThat(refusal(html.toString())).isEqualTo(ReportRejectedException.Reason.TOO_LARGE);
    }

    @Test
    void decode_utf16WithoutMarkAndBigEndian_readsTheText() {
        assertThat(ReportReader.decode("<html>".getBytes(StandardCharsets.UTF_16LE)))
                .isEqualTo("<html>");
        var be = "<html>".getBytes(StandardCharsets.UTF_16BE);
        var marked = new byte[be.length + 2];
        marked[0] = (byte) 0xFE;
        marked[1] = (byte) 0xFF;
        System.arraycopy(be, 0, marked, 2, be.length);
        assertThat(ReportReader.decode(marked)).isEqualTo("<html>");
    }
}
