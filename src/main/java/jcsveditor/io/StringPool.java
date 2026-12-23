package jcsveditor.io;

import java.util.HashMap;

/**
 * Bounded per-read string deduplicator used when loading large CSV and Parquet files
 * (up to 1,000,000 rows) to sharply reduce JVM heap consumption for repeated values
 * without polluting the global {@link String#intern()} table.
 */
public final class StringPool {
    private static final int MAX_ENTRIES = 65_536;
    private static final int MAX_STRING_LENGTH = 64;

    private final HashMap<String, String> cache = new HashMap<>(1024);

    public String deduplicate(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        if (value.length() > MAX_STRING_LENGTH) {
            return value;
        }
        String existing = cache.get(value);
        if (existing != null) {
            return existing;
        }
        if (cache.size() < MAX_ENTRIES) {
            cache.put(value, value);
        }
        return value;
    }
}
