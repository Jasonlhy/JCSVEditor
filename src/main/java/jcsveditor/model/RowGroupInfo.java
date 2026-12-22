package jcsveditor.model;

/**
 * Summary statistics for a single Parquet row group.
 */
public record RowGroupInfo(
        int index,
        long rowCount,
        long compressedBytes,
        long uncompressedBytes,
        String codecs
) {
    public double compressionRatio() {
        return compressedBytes > 0 ? (double) uncompressedBytes / compressedBytes : 1.0;
    }
}
