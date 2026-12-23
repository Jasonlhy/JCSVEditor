package jcsveditor.analytics;

import java.util.List;

/**
 * Dataset-wide summary metrics and per-column statistical profiles.
 */
public record DatasetProfile(
        int rowCount,
        int columnCount,
        long totalCells,
        long missingCells,
        List<ColumnProfile> columns,
        boolean sampled,
        int sampledRowCount
) {
    public DatasetProfile(int rowCount, int columnCount, long totalCells, long missingCells, List<ColumnProfile> columns) {
        this(rowCount, columnCount, totalCells, missingCells, columns, false, rowCount);
    }

    public double missingCellRatio() {
        return totalCells == 0 ? 0.0 : (double) missingCells / totalCells;
    }

    public ColumnProfile columnAt(int index) {
        if (index < 0 || index >= columns.size()) {
            return null;
        }
        return columns.get(index);
    }
}
