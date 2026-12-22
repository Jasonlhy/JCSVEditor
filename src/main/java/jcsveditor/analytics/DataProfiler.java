package jcsveditor.analytics;

import jcsveditor.model.ColumnSchema;
import jcsveditor.model.TabularData;

import javax.swing.table.TableModel;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Computes Data Wrangler-style dataset summaries, column profiles, type inference,
 * numeric statistics, top value frequencies, and distribution histograms.
 */
public final class DataProfiler {
    private static final int TOP_VALUES_LIMIT = 8;
    private static final int HISTOGRAM_BINS = 8;

    private DataProfiler() {
    }

    public static DatasetProfile profile(TabularData data) {
        int rows = data.rowCount();
        int cols = data.columnCount();
        List<String> colNames = new ArrayList<>(cols);
        for (int c = 0; c < cols; c++) {
            colNames.add(c < data.columnNames().size() ? data.columnNames().get(c) : spreadsheetColumnName(c));
        }

        List<ColumnProfile> profiles = new ArrayList<>(cols);
        long missingTotal = 0;
        for (int c = 0; c < cols; c++) {
            List<String> values = new ArrayList<>(rows);
            for (int r = 0; r < rows; r++) {
                values.add(data.rows().get(r).get(c));
            }
            ColumnSchema schema = c < data.columnSchemas().size() ? data.columnSchemas().get(c) : null;
            ColumnProfile cp = profileColumn(c, colNames.get(c), schema, values);
            missingTotal += cp.missingCount();
            profiles.add(cp);
        }

        return new DatasetProfile(rows, cols, (long) rows * cols, missingTotal, List.copyOf(profiles));
    }

    public static DatasetProfile profile(TableModel model, List<ColumnSchema> schemas) {
        int rows = model.getRowCount();
        int cols = model.getColumnCount();
        List<ColumnProfile> profiles = new ArrayList<>(cols);
        long missingTotal = 0;

        for (int c = 0; c < cols; c++) {
            List<String> values = new ArrayList<>(rows);
            for (int r = 0; r < rows; r++) {
                Object val = model.getValueAt(r, c);
                values.add(val == null ? "" : val.toString());
            }
            ColumnSchema schema = (schemas != null && c < schemas.size()) ? schemas.get(c) : null;
            ColumnProfile cp = profileColumn(c, model.getColumnName(c), schema, values);
            missingTotal += cp.missingCount();
            profiles.add(cp);
        }

        return new DatasetProfile(rows, cols, (long) rows * cols, missingTotal, List.copyOf(profiles));
    }

    public static List<ColumnSchema> inferSchemas(TabularData data) {
        if (!data.columnSchemas().isEmpty()) {
            return data.columnSchemas();
        }
        DatasetProfile profile = profile(data);
        List<ColumnSchema> inferred = new ArrayList<>(profile.columns().size());
        for (ColumnProfile col : profile.columns()) {
            inferred.add(ColumnSchema.inferred(col.columnName(), col.dataType()));
        }
        return List.copyOf(inferred);
    }

    private static ColumnProfile profileColumn(int index, String name, ColumnSchema schema, List<String> values) {
        int total = values.size();
        int missing = 0;
        Map<String, Integer> freq = new HashMap<>();
        List<Double> numbers = new ArrayList<>();
        boolean allNumeric = true;
        boolean allInteger = true;
        boolean allBoolean = true;
        boolean allDate = true;
        String minStr = null;
        String maxStr = null;

        for (String raw : values) {
            if (raw == null || raw.isEmpty()) {
                missing++;
                continue;
            }
            freq.merge(raw, 1, Integer::sum);

            if (minStr == null || raw.compareTo(minStr) < 0) {
                minStr = raw;
            }
            if (maxStr == null || raw.compareTo(maxStr) > 0) {
                maxStr = raw;
            }

            String trimmed = raw.trim();
            if (allBoolean && !isBooleanLiteral(trimmed)) {
                allBoolean = false;
            }
            if (allDate && !isIsoDate(trimmed)) {
                allDate = false;
            }
            if (allNumeric) {
                // Treat leading-zero identifiers like "00101" as text unless schema explicitly marks numeric
                if (schema == null && hasLeadingZeroCode(trimmed)) {
                    allNumeric = false;
                    allInteger = false;
                } else {
                    try {
                        double d = Double.parseDouble(trimmed);
                        if (Double.isFinite(d)) {
                            numbers.add(d);
                            if (allInteger && !isIntegerLiteral(trimmed)) {
                                allInteger = false;
                            }
                        } else {
                            allNumeric = false;
                            allInteger = false;
                        }
                    } catch (NumberFormatException ex) {
                        allNumeric = false;
                        allInteger = false;
                    }
                }
            }
        }

        int nonNull = total - missing;
        String dataType;
        if (schema != null && !schema.displayType().isBlank()) {
            dataType = schema.displayType();
        } else if (nonNull == 0) {
            dataType = "TEXT";
        } else if (allBoolean) {
            dataType = "BOOLEAN";
        } else if (allInteger) {
            dataType = "INTEGER";
        } else if (allNumeric) {
            dataType = "DECIMAL";
        } else if (allDate) {
            dataType = "DATE";
        } else {
            dataType = "TEXT";
        }

        // Compute numeric stats only if column is numeric (either by schema or inferred) and has numeric values
        boolean schemaIsNumeric = schema != null && isNumericSchemaType(schema.displayType());
        boolean computeNumeric = nonNull > 0 && allNumeric && !numbers.isEmpty()
                && (schema == null || schemaIsNumeric);

        Double numMin = null;
        Double numMax = null;
        Double numMean = null;
        Double numMedian = null;
        Double numStdDev = null;
        List<ColumnProfile.HistogramBin> histogram = List.of();

        if (computeNumeric) {
            Collections.sort(numbers);
            int n = numbers.size();
            numMin = numbers.get(0);
            numMax = numbers.get(n - 1);
            double sum = 0.0;
            for (double v : numbers) {
                sum += v;
            }
            numMean = sum / n;
            numMedian = (n % 2 == 1)
                    ? numbers.get(n / 2)
                    : (numbers.get(n / 2 - 1) + numbers.get(n / 2)) / 2.0;

            double sumSqDiff = 0.0;
            for (double v : numbers) {
                double diff = v - numMean;
                sumSqDiff += diff * diff;
            }
            numStdDev = Math.sqrt(sumSqDiff / n);
            histogram = buildHistogram(numbers, numMin, numMax);
        }

        List<ColumnProfile.ValueCount> topValues = freq.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(TOP_VALUES_LIMIT)
                .map(e -> new ColumnProfile.ValueCount(
                        e.getKey(),
                        e.getValue(),
                        nonNull > 0 ? (double) e.getValue() / nonNull : 0.0))
                .toList();

        return new ColumnProfile(
                index, name, dataType, total, nonNull, missing, freq.size(),
                numMin, numMax, numMean, numMedian, numStdDev,
                minStr != null ? minStr : "", maxStr != null ? maxStr : "",
                topValues, histogram);
    }

    private static List<ColumnProfile.HistogramBin> buildHistogram(List<Double> sorted, double min, double max) {
        if (sorted.isEmpty()) {
            return List.of();
        }
        if (Double.compare(min, max) == 0) {
            return List.of(new ColumnProfile.HistogramBin(min, max, sorted.size()));
        }
        int bins = Math.min(HISTOGRAM_BINS, Math.max(2, sorted.size()));
        double width = (max - min) / bins;
        int[] counts = new int[bins];
        for (double v : sorted) {
            int bucket = (int) ((v - min) / width);
            if (bucket >= bins) {
                bucket = bins - 1;
            }
            counts[bucket]++;
        }
        List<ColumnProfile.HistogramBin> result = new ArrayList<>(bins);
        for (int i = 0; i < bins; i++) {
            result.add(new ColumnProfile.HistogramBin(min + i * width, min + (i + 1) * width, counts[i]));
        }
        return List.copyOf(result);
    }

    private static boolean isNumericSchemaType(String displayType) {
        String upper = displayType.toUpperCase(Locale.ROOT);
        return upper.startsWith("INT") || upper.startsWith("UINT")
                || upper.equals("FLOAT") || upper.equals("DOUBLE")
                || upper.startsWith("DECIMAL") || upper.equals("INTEGER");
    }

    private static boolean isBooleanLiteral(String s) {
        return "true".equalsIgnoreCase(s) || "false".equalsIgnoreCase(s);
    }

    private static boolean isIntegerLiteral(String s) {
        if (s.isEmpty()) {
            return false;
        }
        int start = (s.charAt(0) == '-' || s.charAt(0) == '+') ? 1 : 0;
        if (start == s.length()) {
            return false;
        }
        for (int i = start; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasLeadingZeroCode(String s) {
        if (s.length() < 2) {
            return false;
        }
        return s.charAt(0) == '0' && Character.isDigit(s.charAt(1));
    }

    private static boolean isIsoDate(String s) {
        if (s.length() != 10 || s.charAt(4) != '-' || s.charAt(7) != '-') {
            return false;
        }
        try {
            LocalDate.parse(s);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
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
