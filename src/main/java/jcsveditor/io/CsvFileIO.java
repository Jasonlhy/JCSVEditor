package jcsveditor.io;

import jcsveditor.model.TabularData;
import jcsveditor.parser.CSVParser;

import javax.swing.table.TableModel;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Reads and writes RFC 4180 CSV files with explicit charset handling,
 * automatic first-row header detection, and support for up to 1,000,000 rows.
 */
public final class CsvFileIO {
    private static final String LINE_SEPARATOR = System.lineSeparator();

    private CsvFileIO() {
    }

    public static TabularData read(Path path) throws IOException {
        return read(path, StandardCharsets.UTF_8);
    }

    public static TabularData read(Path path, Charset charset) throws IOException {
        return read(path, charset, TabularData.DEFAULT_MAX_ROWS, true);
    }

    public static TabularData read(Path path, Charset charset, int maxRows, boolean autoDetectHeader) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(charset, "charset must not be null");

        int parseLimit = autoDetectHeader && maxRows < Integer.MAX_VALUE ? maxRows + 1 : maxRows;
        String[][] rawRows;
        boolean truncated;
        try (CSVParser parser = new CSVParser(path, charset)) {
            rawRows = parser.parse(parseLimit);
            truncated = parser.isTruncated();
        }

        if (rawRows.length == 0) {
            return TabularData.ofOwned(List.of(), rawRows, 0, false, List.of(), null, false, 0);
        }

        int colCount = rawRows[0].length;
        if (autoDetectHeader && CsvHeaderDetector.hasHeaderRow(rawRows)) {
            List<String> headers = new ArrayList<>(colCount);
            for (int c = 0; c < colCount; c++) {
                String h = rawRows[0][c];
                headers.add(h == null || h.isBlank() ? spreadsheetColumnName(c) : h.trim());
            }
            String[][] dataRows = Arrays.copyOfRange(rawRows, 1, rawRows.length);
            return TabularData.ofOwned(
                    headers, dataRows, colCount, true, List.of(), null, truncated, dataRows.length);
        }

        // If we parsed maxRows + 1 rows expecting a header that wasn't one, trim to maxRows
        if (rawRows.length > maxRows) {
            rawRows = Arrays.copyOf(rawRows, maxRows);
            truncated = true;
        }
        return TabularData.ofOwned(
                List.of(), rawRows, colCount, false, List.of(), null, truncated, rawRows.length);
    }

    public static void write(Path path, TableModel model, boolean includeHeader, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(model, "model must not be null");
        Objects.requireNonNull(charset, "charset must not be null");

        try (BufferedWriter writer = Files.newBufferedWriter(path, charset)) {
            writeStreaming(writer, model, includeHeader);
        }
    }

    public static void write(Path path, TabularData data, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(data, "data must not be null");
        Objects.requireNonNull(charset, "charset must not be null");

        try (BufferedWriter writer = Files.newBufferedWriter(path, charset)) {
            boolean firstLine = true;
            int maxCol = data.columnCount() - 1;
            if (data.hasExplicitHeader() && !data.columnNames().isEmpty()) {
                writeRow(writer, data.columnNames().toArray(String[]::new), data.columnNames().size() - 1);
                firstLine = false;
            }
            String[][] cells = data.rawCells();
            for (String[] row : cells) {
                if (!firstLine) {
                    writer.write(LINE_SEPARATOR);
                }
                writeRow(writer, row, maxCol);
                firstLine = false;
            }
        }
    }

    private static void writeStreaming(BufferedWriter writer, TableModel model, boolean includeHeader) throws IOException {
        int rowCount = model.getRowCount();
        int colCount = model.getColumnCount();
        if (colCount == 0) {
            return;
        }

        int maxRowIndex = -1;
        int maxColIndex = includeHeader ? colCount - 1 : -1;
        for (int r = 0; r < rowCount; r++) {
            for (int c = 0; c < colCount; c++) {
                String value = cellToString(model.getValueAt(r, c));
                if (!value.isEmpty()) {
                    if (r > maxRowIndex) {
                        maxRowIndex = r;
                    }
                    if (c > maxColIndex) {
                        maxColIndex = c;
                    }
                }
            }
        }

        if (maxColIndex < 0) {
            return;
        }

        boolean firstLine = true;
        if (includeHeader) {
            String[] headers = new String[maxColIndex + 1];
            for (int c = 0; c <= maxColIndex; c++) {
                headers[c] = cellToString(model.getColumnName(c));
            }
            writeRow(writer, headers, maxColIndex);
            firstLine = false;
        }

        String[] rowBuf = new String[maxColIndex + 1];
        for (int r = 0; r <= maxRowIndex; r++) {
            if (!firstLine) {
                writer.write(LINE_SEPARATOR);
            }
            for (int c = 0; c <= maxColIndex; c++) {
                rowBuf[c] = cellToString(model.getValueAt(r, c));
            }
            writeRow(writer, rowBuf, maxColIndex);
            firstLine = false;
        }
    }

    private static void writeRow(BufferedWriter writer, String[] values, int maxColIndex) throws IOException {
        for (int c = 0; c <= maxColIndex; c++) {
            String cell = (c < values.length && values[c] != null) ? values[c] : "";
            writer.write(escapeCell(cell));
            if (c < maxColIndex) {
                writer.write(',');
            }
        }
    }

    public static String escapeCell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean mustQuote = value.indexOf('"') >= 0
                || value.indexOf(',') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!mustQuote) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static String cellToString(Object value) {
        return value == null ? "" : value.toString();
    }

    private static String spreadsheetColumnName(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return sb.toString();
    }
}
