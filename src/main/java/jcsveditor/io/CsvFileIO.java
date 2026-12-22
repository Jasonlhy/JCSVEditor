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
import java.util.Objects;

/**
 * Reads and writes RFC 4180 CSV files with explicit charset handling.
 */
public final class CsvFileIO {
    private static final String LINE_SEPARATOR = System.lineSeparator();

    private CsvFileIO() {
    }

    public static TabularData read(Path path) throws IOException {
        return read(path, StandardCharsets.UTF_8);
    }

    public static TabularData read(Path path, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(charset, "charset must not be null");
        try (CSVParser parser = new CSVParser(path, charset)) {
            return TabularData.fromCellArray(parser.parse());
        }
    }

    public static void write(Path path, TableModel model, boolean includeHeader, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(model, "model must not be null");
        Objects.requireNonNull(charset, "charset must not be null");

        String content = serialize(model, includeHeader);
        try (BufferedWriter writer = Files.newBufferedWriter(path, charset)) {
            writer.write(content);
        }
    }

    public static void write(Path path, TabularData data, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(data, "data must not be null");
        Objects.requireNonNull(charset, "charset must not be null");

        StringBuilder sb = new StringBuilder();
        boolean firstLine = true;
        if (data.hasExplicitHeader() && !data.columnNames().isEmpty()) {
            appendRow(sb, data.columnNames().toArray(String[]::new), data.columnNames().size() - 1);
            firstLine = false;
        }
        String[][] cells = data.toCellArray();
        int maxCol = data.columnCount() - 1;
        for (String[] row : cells) {
            if (!firstLine) {
                sb.append(LINE_SEPARATOR);
            }
            appendRow(sb, row, maxCol);
            firstLine = false;
        }

        try (BufferedWriter writer = Files.newBufferedWriter(path, charset)) {
            writer.write(sb.toString());
        }
    }

    static String serialize(TableModel model, boolean includeHeader) {
        int rowCount = model.getRowCount();
        int colCount = model.getColumnCount();
        if (colCount == 0) {
            return "";
        }

        // Trim completely empty trailing rows and columns (unless headers are exported)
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
            return "";
        }

        StringBuilder sb = new StringBuilder();
        boolean firstLine = true;
        if (includeHeader) {
            String[] headers = new String[maxColIndex + 1];
            for (int c = 0; c <= maxColIndex; c++) {
                headers[c] = cellToString(model.getColumnName(c));
            }
            appendRow(sb, headers, maxColIndex);
            firstLine = false;
        }

        for (int r = 0; r <= maxRowIndex; r++) {
            if (!firstLine) {
                sb.append(LINE_SEPARATOR);
            }
            String[] rowValues = new String[maxColIndex + 1];
            for (int c = 0; c <= maxColIndex; c++) {
                rowValues[c] = cellToString(model.getValueAt(r, c));
            }
            appendRow(sb, rowValues, maxColIndex);
            firstLine = false;
        }
        return sb.toString();
    }

    private static void appendRow(StringBuilder sb, String[] values, int maxColIndex) {
        for (int c = 0; c <= maxColIndex; c++) {
            String cell = (c < values.length && values[c] != null) ? values[c] : "";
            sb.append(escapeCell(cell));
            if (c < maxColIndex) {
                sb.append(',');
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
}
