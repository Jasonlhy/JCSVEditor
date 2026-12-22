package jcsveditor.model;

import java.util.Objects;

/**
 * Schema metadata for a single column (populated from Parquet footer schema or inferred for CSV).
 */
public record ColumnSchema(
        String name,
        String displayType,
        String physicalType,
        String logicalType,
        String repetition,
        int maxDefinitionLevel,
        int maxRepetitionLevel,
        String compression,
        String encodings
) {
    public ColumnSchema {
        name = Objects.requireNonNullElse(name, "");
        displayType = Objects.requireNonNullElse(displayType, "TEXT");
        physicalType = Objects.requireNonNullElse(physicalType, "");
        logicalType = Objects.requireNonNullElse(logicalType, "");
        repetition = Objects.requireNonNullElse(repetition, "");
        compression = Objects.requireNonNullElse(compression, "");
        encodings = Objects.requireNonNullElse(encodings, "");
    }

    public static ColumnSchema inferred(String name, String inferredType) {
        return new ColumnSchema(name, inferredType, "TEXT", inferredType, "OPTIONAL", 0, 0, "", "");
    }
}
