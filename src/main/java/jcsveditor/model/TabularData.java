package jcsveditor.model;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Memory-efficient tabular dataset backed directly by a compact {@code String[][]} grid,
 * designed to hold up to 1,000,000 rows cleanly without redundant collection copies.
 */
public final class TabularData {
    /**
     * Default maximum number of rows loaded into memory for large CSV and Parquet files.
     */
    public static final int DEFAULT_MAX_ROWS = 1_000_000;

    private final List<String> columnNames;
    private final String[][] cells;
    private final int columnCount;
    private final boolean hasExplicitHeader;
    private final List<ColumnSchema> columnSchemas;
    private final ParquetMetadataInfo parquetMetadata;
    private final boolean truncated;
    private final long totalRowCount;

    public TabularData(List<String> columnNames, List<List<String>> rows, boolean hasExplicitHeader) {
        this(columnNames, rows, hasExplicitHeader, List.of(), null);
    }

    public TabularData(
            List<String> columnNames,
            List<List<String>> rows,
            boolean hasExplicitHeader,
            List<ColumnSchema> columnSchemas,
            ParquetMetadataInfo parquetMetadata) {
        Objects.requireNonNull(columnNames, "columnNames must not be null");
        Objects.requireNonNull(rows, "rows must not be null");

        int width = columnNames.size();
        for (List<String> row : rows) {
            if (row != null && row.size() > width) {
                width = row.size();
            }
        }

        String[][] grid = new String[rows.size()][width];
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            int rowSize = (row == null) ? 0 : row.size();
            for (int c = 0; c < width; c++) {
                String value = (c < rowSize && row.get(c) != null) ? row.get(c) : "";
                grid[r][c] = value;
            }
        }

        this.columnNames = List.copyOf(columnNames);
        this.cells = grid;
        this.columnCount = width;
        this.hasExplicitHeader = hasExplicitHeader;
        this.columnSchemas = List.copyOf(Objects.requireNonNullElse(columnSchemas, List.of()));
        this.parquetMetadata = parquetMetadata;
        this.truncated = false;
        this.totalRowCount = grid.length;
    }

    private TabularData(
            List<String> columnNames,
            String[][] ownedCells,
            int columnCount,
            boolean hasExplicitHeader,
            List<ColumnSchema> columnSchemas,
            ParquetMetadataInfo parquetMetadata,
            boolean truncated,
            long totalRowCount) {
        this.columnNames = List.copyOf(Objects.requireNonNullElse(columnNames, List.of()));
        this.cells = ownedCells;
        this.columnCount = columnCount;
        this.hasExplicitHeader = hasExplicitHeader;
        this.columnSchemas = List.copyOf(Objects.requireNonNullElse(columnSchemas, List.of()));
        this.parquetMetadata = parquetMetadata;
        this.truncated = truncated;
        this.totalRowCount = Math.max(ownedCells.length, totalRowCount);
    }

    /**
     * Zero-copy factory adopting a pre-normalized rectangular {@code String[][]} array.
     * Callers must not mutate {@code ownedCells} after passing it here.
     */
    public static TabularData ofOwned(
            List<String> columnNames,
            String[][] ownedCells,
            int columnCount,
            boolean hasExplicitHeader,
            List<ColumnSchema> columnSchemas,
            ParquetMetadataInfo parquetMetadata,
            boolean truncated,
            long totalRowCount) {
        return new TabularData(
                columnNames, ownedCells, columnCount, hasExplicitHeader,
                columnSchemas, parquetMetadata, truncated, totalRowCount);
    }

    public List<String> columnNames() {
        return columnNames;
    }

    /**
     * Lightweight, zero-copy unmodifiable {@link List} view over the backing {@code String[][]}.
     */
    public List<List<String>> rows() {
        return new AbstractList<>() {
            @Override
            public List<String> get(int rowIndex) {
                String[] row = cells[rowIndex];
                return Collections.unmodifiableList(Arrays.asList(row));
            }

            @Override
            public int size() {
                return cells.length;
            }
        };
    }

    public boolean hasExplicitHeader() {
        return hasExplicitHeader;
    }

    public List<ColumnSchema> columnSchemas() {
        return columnSchemas;
    }

    public ParquetMetadataInfo parquetMetadata() {
        return parquetMetadata;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public long totalRowCount() {
        return totalRowCount;
    }

    public int rowCount() {
        return cells.length;
    }

    public int columnCount() {
        return columnCount;
    }

    public String cellAt(int row, int col) {
        String[] r = cells[row];
        return col < r.length ? r[col] : "";
    }

    public String[] columnNameArray() {
        return hasExplicitHeader && !columnNames.isEmpty()
                ? columnNames.toArray(String[]::new)
                : null;
    }

    /**
     * Returns a shallow copy of the row array referencing the normalized row arrays.
     */
    public String[][] toCellArray() {
        String[][] copy = new String[cells.length][];
        for (int i = 0; i < cells.length; i++) {
            copy[i] = Arrays.copyOf(cells[i], columnCount);
        }
        return copy;
    }

    /**
     * Returns the backing cell array directly for zero-copy read-only table models.
     */
    public String[][] rawCells() {
        return cells;
    }

    public static TabularData fromCellArray(String[][] cells) {
        if (cells == null || cells.length == 0) {
            return new TabularData(List.of(), new String[0][0], 0, false, List.of(), null, false, 0);
        }
        int width = 0;
        for (String[] row : cells) {
            if (row != null && row.length > width) {
                width = row.length;
            }
        }
        String[][] normalized = new String[cells.length][width];
        for (int r = 0; r < cells.length; r++) {
            String[] src = cells[r];
            for (int c = 0; c < width; c++) {
                normalized[r][c] = (src != null && c < src.length && src[c] != null) ? src[c] : "";
            }
        }
        return new TabularData(List.of(), normalized, width, false, List.of(), null, false, normalized.length);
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
        String[][] emptyCells = new String[rowCount][columnCount];
        for (int r = 0; r < rowCount; r++) {
            Arrays.fill(emptyCells[r], "");
        }
        return new TabularData(List.of(), emptyCells, columnCount, false, List.of(), null, false, rowCount);
    }

    /**
     * Promotes row 0 into explicit column headers (returns {@code this} if already headered or empty).
     */
    public TabularData promoteFirstRowToHeader() {
        if (hasExplicitHeader || cells.length == 0) {
            return this;
        }
        List<String> headers = new ArrayList<>(columnCount);
        for (int c = 0; c < columnCount; c++) {
            String h = c < cells[0].length ? cells[0][c] : "";
            headers.add(h.isBlank() ? spreadsheetColumnName(c) : h.trim());
        }
        String[][] remaining = Arrays.copyOfRange(cells, 1, cells.length);
        long adjustedTotal = Math.max(remaining.length, totalRowCount - 1);
        return new TabularData(headers, remaining, columnCount, true, List.of(), parquetMetadata, truncated, adjustedTotal);
    }

    /**
     * Demotes explicit column headers back into row 0 (returns {@code this} if not explicitly headered).
     */
    public TabularData demoteHeaderToFirstRow() {
        if (!hasExplicitHeader || columnNames.isEmpty()) {
            return this;
        }
        String[][] expanded = new String[cells.length + 1][columnCount];
        for (int c = 0; c < columnCount; c++) {
            expanded[0][c] = c < columnNames.size() ? columnNames.get(c) : "";
        }
        System.arraycopy(cells, 0, expanded, 1, cells.length);
        return new TabularData(List.of(), expanded, columnCount, false, List.of(), parquetMetadata, truncated, totalRowCount + 1);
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

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TabularData other)) {
            return false;
        }
        return columnCount == other.columnCount
                && hasExplicitHeader == other.hasExplicitHeader
                && truncated == other.truncated
                && totalRowCount == other.totalRowCount
                && columnNames.equals(other.columnNames)
                && columnSchemas.equals(other.columnSchemas)
                && Objects.equals(parquetMetadata, other.parquetMetadata)
                && Arrays.deepEquals(cells, other.cells);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(columnNames, columnCount, hasExplicitHeader, columnSchemas, parquetMetadata, truncated, totalRowCount);
        result = 31 * result + Arrays.deepHashCode(cells);
        return result;
    }

    @Override
    public String toString() {
        return "TabularData[rows=" + cells.length + ", cols=" + columnCount
                + ", hasExplicitHeader=" + hasExplicitHeader + ", truncated=" + truncated + "]";
    }
}
