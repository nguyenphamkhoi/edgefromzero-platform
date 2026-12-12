package com.edgefromzero.journal.export.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void cell_formula_isPrefixedWithAQuote() {
        assertThat(CsvWriter.cell("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(CsvWriter.cell("+1")).isEqualTo("'+1");
        assertThat(CsvWriter.cell("@cmd")).isEqualTo("'@cmd");
        assertThat(CsvWriter.cell("\tx")).isEqualTo("'\tx");
    }

    @Test
    void cell_negativeNumber_isGuardedLikeAnyCell() {
        assertThat(CsvWriter.cell("-12.5")).isEqualTo("'-12.5");
    }

    @Test
    void cell_plainValue_isWrittenAsItIs() {
        assertThat(CsvWriter.cell("XAUUSD")).isEqualTo("XAUUSD");
        assertThat(CsvWriter.cell("12.5")).isEqualTo("12.5");
        assertThat(CsvWriter.cell("a=b")).isEqualTo("a=b");
    }

    @Test
    void cell_nullOrEmpty_isEmpty() {
        assertThat(CsvWriter.cell(null)).isEmpty();
        assertThat(CsvWriter.cell("")).isEmpty();
    }

    @Test
    void cell_commaQuoteOrLineBreak_isQuotedWithQuotesDoubled() {
        assertThat(CsvWriter.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvWriter.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvWriter.cell("one\ntwo")).isEqualTo("\"one\ntwo\"");
        assertThat(CsvWriter.cell("one\r\ntwo")).isEqualTo("\"one\r\ntwo\"");
    }

    @Test
    void cell_formulaWithComma_isGuardedThenQuoted() {
        assertThat(CsvWriter.cell("=1,2")).isEqualTo("\"'=1,2\"");
        assertThat(CsvWriter.cell("\rx")).isEqualTo("\"'\rx\"");
    }

    @Test
    void row_cells_areSeparatedByCommasAndEndWithCrlf() throws IOException {
        var out = new StringWriter();
        var csv = new CsvWriter(out);

        csv.bom();
        csv.row(List.of("a", "b,c"));
        csv.row(Arrays.asList(null, "", "d"));
        csv.flush();

        assertThat(out.toString()).isEqualTo("﻿a,\"b,c\"\r\n,,d\r\n");
    }
}
