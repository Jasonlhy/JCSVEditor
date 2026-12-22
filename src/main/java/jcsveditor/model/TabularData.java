package jcsveditor.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Immutable tabular dataset read from CSV, Parquet, or SQL query results.
 *
 * @param columnNames       optional explicit column header names (empty when columns should use spreadsheet letters A, B, C...)
 * @param rows              table rows, normalized to a uniform column count
 * @param hasExplicitHeader {@code true} when {@code columnNames} came from a schema, query result, or explicit header
 * @param columnSchemas     optional per-column schema metadata (empty if unavailable)
 * @param parquetMetadata   optional Parquet file metadata (non-null for Parquet files)
 */
public record TabularData(
        List<String> columnNames,
        List<List<String>> rows,
        boolean hasExplicitHeader,
        List<ColumnSchema> columnSchemas,
        ParquetMetadataInfo parquetMetadata
) {
    public TabularData {
        Objects.requireNonNull(columnNames, "columnNames must not be null");
        Objects.requireNonNull(rows, "rows must not be null");

        int width = columnNames.size();
        for (List<String> row : rows) {
            if (row != null && row.size() > width) {
                width = row.size();
            }
        }

        List<String> normalizedHeaders = new ArrayList<>(columnNames);
        List<List<String>> normalizedRows = new ArrayList<>(rows.size());
        for (List<String> row : rows) {
            List<String> normalizedRow = new ArrayList<>(width);
            int rowSize = (row == null) ? 0 : row.size();
            for (int col = 0; col < width; col++) {
                String value = (col < rowSize && row.get(col) != null) ? row.get(col) : "";
                normalizedRow.add(value);
            }
            normalizedRows.add(Collections.unmodifiableList(normalizedRow));
        }

        columnNames = Collections.unmodifiableList(normalizedHeaders);
        rows = Collections.unmodifiableList(normalizedRows);
        columnSchemas = List.copyOf(Objects.requireNonNullElse(columnSchemas, List.of()));
    }

    public TabularData(List<String> columnNames, List<List<String>> rows, boolean hasExplicitHeader) {
        this(columnNames, rows, hasExplicitHeader, List.of(), null);
    }

    public int rowCount() {
        return rows.size();
    }

    public int columnCount() {
        if (!columnNames.isEmpty()) {
            return columnNames.size();
        }
        return rows.isEmpty() ? 0 : rows.get(0).size();
    }

    public String[] columnNameArray() {
        return hasExplicitHeader && !columnNames.isEmpty()
                ? columnNames.toArray(String[]::new)
                : null;
    }

    public String[][] toCellArray() {
        int rCount = rowCount();
        int cCount = columnCount();
        String[][] cells = new String[rCount][cCount];
        for (int r = 0; r < rCount; r++) {
            List<String> row = rows.get(r);
            for (int c = 0; c < cCount; c++) {
                cells[r][c] = row.get(c);
            }
        }
        return cells;
    }

    public static TabularData fromCellArray(String[][] cells) {
        if (cells == null || cells.length == 0) {
            return new TabularData(List.of(), List.of(), false);
        }
        List<List<String>> rowList = new ArrayList<>(cells.length);
        for (String[] row : cells) {
            if (row == null) {
                rowList.add(List.of());
            } else {
                List<String> values = new ArrayList<>(row.length);
                for (String value : row) {
                    values.add(value == null ? "" : value);
                }
                rowList.add(values);
            }
        }
        return new TabularData(List.of(), rowList, false);
    }

    public static TabularData withHeaders(List<String> columnNames, List<List<String>> rows) {
        return new TabularData(columnNames, rows, true);
    }

    public static TabularData withParquetMetadata(
            List<String> columnNames,
            List<List<String>> rows,
            ParquetMetadataInfo metadata) {
        return new TabularData(
                columnNames,
                rows,
                true,
                metadata != null ? metadata.columns() : List.of(),
                metadata);
    }

    public static TabularData empty(int rowCount, int columnCount) {
        if (rowCount < 0 || columnCount < 0) {
            throw new IllegalArgumentException("Row and column counts must be non-negative");
        }
        List<List<String>> emptyRows = new ArrayList<>(rowCount);
        for (int r = 0; r < rowCount; r++) {
            emptyRows.add(Collections.nCopies(columnCount, ""));
        }
        return new TabularData(List.of(), emptyRows, false);
    }
}
