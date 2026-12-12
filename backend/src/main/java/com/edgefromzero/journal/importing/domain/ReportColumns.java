package com.edgefromzero.journal.importing.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Finds the columns of a report by header name, never by position (ADR 0024, decision 13): MT5's English names
 * {@code Time}, {@code Position}, {@code Symbol}, {@code Type}, {@code Volume}, {@code Price}, {@code S / L},
 * {@code T / P}, {@code Time}, {@code Price}, {@code Commission}, {@code Swap}, {@code Profit} (the first {@code Time}
 * and {@code Price} are the open, the second the close), or the aliases {@code Open Time}, {@code Close Time},
 * {@code Open Price}, {@code Close Price}, {@code Position ID}, {@code Stop Loss}, {@code Take Profit}. Names are
 * compared without case and spaces ({@code S/L} is {@code S / L}); other columns are ignored. A missing column is a
 * {@link ReportRejectedException} ({@code LAYOUT_UNKNOWN}) naming it.
 */
public final class ReportColumns {

    private enum Column {
        OPEN_TIME("Time", "time", 0, "opentime"),
        POSITION("Position", "position", 0, "positionid"),
        SYMBOL("Symbol", "symbol", 0, null),
        TYPE("Type", "type", 0, null),
        VOLUME("Volume", "volume", 0, null),
        OPEN_PRICE("Price", "price", 0, "openprice"),
        STOP_LOSS("S / L", "s/l", 0, "stoploss"),
        TAKE_PROFIT("T / P", "t/p", 0, "takeprofit"),
        CLOSE_TIME("Time (the second, close time)", "time", 1, "closetime"),
        CLOSE_PRICE("Price (the second, close price)", "price", 1, "closeprice"),
        COMMISSION("Commission", "commission", 0, null),
        SWAP("Swap", "swap", 0, null),
        PROFIT("Profit", "profit", 0, null);

        private final String label;
        private final String name;
        private final int occurrence;
        private final String alias;

        Column(String label, String name, int occurrence, String alias) {
            this.label = label;
            this.name = name;
            this.occurrence = occurrence;
            this.alias = alias;
        }
    }

    private final Map<Column, Integer> index;

    private ReportColumns(Map<Column, Integer> index) {
        this.index = index;
    }

    /** The columns of {@code headers} (cell texts in order; a cell spanning several columns is given once per column). */
    public static ReportColumns of(List<String> headers) {
        var positions = new HashMap<String, List<Integer>>();
        for (var i = 0; i < headers.size(); i++) {
            var key = key(headers.get(i));
            if (!key.isEmpty()) {
                positions.computeIfAbsent(key, ignored -> new ArrayList<>()).add(i);
            }
        }
        var index = new HashMap<Column, Integer>();
        for (var column : Column.values()) {
            Integer found = null;
            if (column.alias != null && positions.containsKey(column.alias)) {
                found = positions.get(column.alias).get(0);
            } else {
                var named = positions.getOrDefault(column.name, List.of());
                if (named.size() > column.occurrence) {
                    found = named.get(column.occurrence);
                }
            }
            if (found == null) {
                throw new ReportRejectedException(
                        ReportRejectedException.Reason.LAYOUT_UNKNOWN,
                        "The report has no column \"" + column.label + "\"; export the history report in English.");
            }
            index.put(column, found);
        }
        return new ReportColumns(index);
    }

    /** The row of {@code cells} (by column, as the headers were given) found on {@code line}. */
    public ReportRow row(int line, List<String> cells) {
        Function<Column, String> cell = column -> {
            var at = index.get(column);
            return at < cells.size() ? clean(cells.get(at)) : null;
        };
        return new ReportRow(
                line,
                cell.apply(Column.OPEN_TIME),
                cell.apply(Column.POSITION),
                cell.apply(Column.SYMBOL),
                cell.apply(Column.TYPE),
                cell.apply(Column.VOLUME),
                cell.apply(Column.OPEN_PRICE),
                cell.apply(Column.STOP_LOSS),
                cell.apply(Column.TAKE_PROFIT),
                cell.apply(Column.CLOSE_TIME),
                cell.apply(Column.CLOSE_PRICE),
                cell.apply(Column.COMMISSION),
                cell.apply(Column.SWAP),
                cell.apply(Column.PROFIT));
    }

    private static String key(String header) {
        return header == null ? "" : header.replaceAll("[\\s\\u00A0]+", "").toLowerCase(Locale.ROOT);
    }

    private static String clean(String cell) {
        if (cell == null) {
            return null;
        }
        var text = cell.replace(' ', ' ').strip();
        return text.isEmpty() ? null : text;
    }
}
