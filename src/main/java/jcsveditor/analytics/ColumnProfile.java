package jcsveditor.analytics;

import java.util.List;

/**
 * Statistical profile for a single column, powering Data Wrangler-style header indicators and summary cards.
 */
public record ColumnProfile(
        int columnIndex,
        String columnName,
        String dataType,
        int totalCount,
        int nonNullCount,
        int missingCount,
        int distinctCount,
        Double numericMin,
        Double numericMax,
        Double numericMean,
        Double numericMedian,
        Double numericStdDev,
        String minValue,
        String maxValue,
        List<ValueCount> topValues,
        List<HistogramBin> histogram
) {
    public record ValueCount(String value, int count, double ratio) {
    }

    public record HistogramBin(double start, double end, int count) {
    }

    public double fillRatio() {
        return totalCount == 0 ? 1.0 : (double) nonNullCount / totalCount;
    }

    public double missingRatio() {
        return totalCount == 0 ? 0.0 : (double) missingCount / totalCount;
    }

    public boolean isNumeric() {
        return numericMin != null;
    }
}
