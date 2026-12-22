package jcsveditor.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Complete file-level, schema-level, key-value, and row-group metadata read from a Parquet footer.
 */
public record ParquetMetadataInfo(
        long fileSizeBytes,
        long totalRows,
        int rowGroupCount,
        String createdBy,
        long totalCompressedBytes,
        long totalUncompressedBytes,
        String rawSchemaText,
        List<ColumnSchema> columns,
        Map<String, String> keyValueMetadata,
        List<RowGroupInfo> rowGroups
) {
    public ParquetMetadataInfo {
        createdBy = Objects.requireNonNullElse(createdBy, "");
        rawSchemaText = Objects.requireNonNullElse(rawSchemaText, "");
        columns = List.copyOf(Objects.requireNonNullElse(columns, List.of()));
        keyValueMetadata = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNullElse(keyValueMetadata, Map.of())));
        rowGroups = List.copyOf(Objects.requireNonNullElse(rowGroups, List.of()));
    }

    public double compressionRatio() {
        return totalCompressedBytes > 0 ? (double) totalUncompressedBytes / totalCompressedBytes : 1.0;
    }
}
