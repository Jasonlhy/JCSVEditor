package jcsveditor.io;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Heuristic detector that determines whether the first row of a CSV file is a column header row.
 */
public final class CsvHeaderDetector {
    private static final int MAX_HEADER_LENGTH = 80;
    private static final int SAMPLE_DATA_ROWS = 50;
    private static final Pattern ASCII_HEADER_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9 _\\-/.#()]*$");

    private static final Set<String> COMMON_HEADER_WORDS = Set.of(
            "id", "code", "key", "name", "title", "label", "type", "kind", "category", "status", "state",
            "date", "time", "timestamp", "created", "updated", "year", "month", "day",
            "email", "phone", "address", "city", "country", "region", "zip", "postal",
            "user", "username", "first", "last", "full", "author", "owner", "customer", "employee", "company",
            "dept", "department", "role", "team", "org", "organization",
            "price", "cost", "amount", "total", "sum", "count", "qty", "quantity", "salary", "score", "rate",
            "value", "val", "metric", "age", "active", "enabled", "flag",
            "desc", "description", "note", "notes", "comment", "comments", "message", "text", "url", "path",
            "product", "item", "order", "sku", "currency", "version", "source", "target"
    );

    private CsvHeaderDetector() {
    }

    /**
     * Returns {@code true} if row 0 looks like a header row describing the columns below it.
     */
    public static boolean hasHeaderRow(String[][] rows) {
        if (rows == null || rows.length < 2 || rows[0] == null || rows[0].length == 0) {
            return false;
        }

        String[] firstRow = rows[0];
        int cols = firstRow.length;
        Set<String> seenHeaders = new HashSet<>(cols * 2);

        boolean allAsciiIdentifiers = true;
        boolean hasKnownHeaderToken = false;

        for (int c = 0; c < cols; c++) {
            String raw = firstRow[c];
            if (raw == null) {
                return false;
            }
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.length() > MAX_HEADER_LENGTH) {
                return false;
            }
            if (trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) {
                return false;
            }
            if (isNumeric(trimmed) || isBoolean(trimmed) || isIsoDate(trimmed)) {
                return false;
            }
            if (!seenHeaders.add(trimmed.toLowerCase(Locale.ROOT))) {
                return false; // Duplicate values in row 0 strongly indicate data, not column headers
            }

            if (!ASCII_HEADER_PATTERN.matcher(trimmed).matches()) {
                allAsciiIdentifiers = false;
            } else if (!hasKnownHeaderToken && matchesHeaderNamingStyle(trimmed)) {
                hasKnownHeaderToken = true;
            }
        }

        // Signal 1 (strongest): Type contrast — row 0 is text while at least one column in data rows
        // contains typed values (numbers, booleans, or ISO dates).
        int sampleEnd = Math.min(rows.length, 1 + SAMPLE_DATA_ROWS);
        int typedColumns = 0;
        boolean dataHasNonHeaderValues = false;

        for (int c = 0; c < cols; c++) {
            int nonEmpty = 0;
            int typed = 0;
            for (int r = 1; r < sampleEnd; r++) {
                String[] row = rows[r];
                if (row == null || c >= row.length || row[c] == null) {
                    continue;
                }
                String v = row[c].trim();
                if (v.isEmpty()) {
                    continue;
                }
                nonEmpty++;
                if (isNumeric(v) || isBoolean(v) || isIsoDate(v)) {
                    typed++;
                }
                if (!ASCII_HEADER_PATTERN.matcher(v).matches() || v.contains("@") || v.contains(",")) {
                    dataHasNonHeaderValues = true;
                }
            }
            if (nonEmpty > 0 && typed * 2 >= nonEmpty) {
                typedColumns++;
            }
        }

        if (typedColumns > 0) {
            return true;
        }

        // Signal 2: All-text CSV where row 0 uses clean identifier / header naming style
        return allAsciiIdentifiers && (hasKnownHeaderToken || dataHasNonHeaderValues);
    }

    private static boolean matchesHeaderNamingStyle(String header) {
        if (header.contains("_")) {
            return true;
        }
        String[] parts = header.toLowerCase(Locale.ROOT).split("[\\s_\\-]+");
        for (String part : parts) {
            if (COMMON_HEADER_WORDS.contains(part)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNumeric(String s) {
        try {
            double d = Double.parseDouble(s);
            return Double.isFinite(d);
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static boolean isBoolean(String s) {
        return "true".equalsIgnoreCase(s) || "false".equalsIgnoreCase(s);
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
}
