package jcsveditor.io;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Bounded per-column string deduplicator used when loading large CSV and Parquet files
 * (up to 3,000,000 rows) to sharply reduce JVM heap consumption for repeated values
 * without polluting the global {@link String#intern()} table.
 *
 * <p>Each column has its own bounded dictionary so high-cardinality columns (e.g. unique IDs
 * or timestamps) saturate independently and short-circuit without evicting or blocking
 * deduplication on low-cardinality categorical columns.</p>
 */
public final class StringPool {
    private static final int MAX_ENTRIES_PER_COLUMN = 65_536;
    private static final int MAX_TOTAL_ENTRIES = 524_288;
    private static final int MAX_STRING_LENGTH = 64;

    private final List<ColumnCache> columns = new ArrayList<>(16);
    private int totalEntries = 0;

    public String deduplicate(String value) {
        return deduplicate(0, value);
    }

    public String deduplicate(int columnIndex, String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        if (value.length() > MAX_STRING_LENGTH) {
            return value;
        }
        int idx = Math.max(0, columnIndex);
        while (columns.size() <= idx) {
            columns.add(new ColumnCache());
        }
        ColumnCache col = columns.get(idx);
        if (col.saturated) {
            return value;
        }
        String existing = col.cache.get(value);
        if (existing != null) {
            return existing;
        }
        if (col.cache.size() >= MAX_ENTRIES_PER_COLUMN || totalEntries >= MAX_TOTAL_ENTRIES) {
            // High-cardinality column: stop hashing and release its map to reclaim heap immediately.
            col.saturated = true;
            totalEntries -= col.cache.size();
            col.cache = null;
            return value;
        }
        col.cache.put(value, value);
        totalEntries++;
        return value;
    }

    private static final class ColumnCache {
        HashMap<String, String> cache = new HashMap<>(256);
        boolean saturated = false;
    }
}
