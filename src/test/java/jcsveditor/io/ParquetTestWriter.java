package jcsveditor.io;

import org.apache.parquet.bytes.HeapByteBufferAllocator;
import org.apache.parquet.column.ColumnWriteStore;
import org.apache.parquet.column.ParquetProperties;
import org.apache.parquet.compression.CompressionCodecFactory;
import org.apache.parquet.example.data.Group;
import org.apache.parquet.example.data.GroupWriter;
import org.apache.parquet.hadoop.ColumnChunkPageWriteStore;
import org.apache.parquet.hadoop.ParquetFileWriter;
import org.apache.parquet.hadoop.ParquetWriter;
import org.apache.parquet.hadoop.metadata.CompressionCodecName;
import org.apache.parquet.io.ColumnIOFactory;
import org.apache.parquet.io.LocalOutputFile;
import org.apache.parquet.io.MessageColumnIO;
import org.apache.parquet.schema.MessageType;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Lightweight test utility that writes valid Parquet files using {@link LocalOutputFile}
 * and {@link LocalCompressionCodecFactory} without requiring Hadoop runtime configuration.
 */
final class ParquetTestWriter {
    private ParquetTestWriter() {
    }

    static void write(Path path, MessageType schema, List<Group> records, CompressionCodecName codec) throws IOException {
        ParquetProperties props = ParquetProperties.builder().build();
        CompressionCodecFactory codecFactory = new LocalCompressionCodecFactory();
        CompressionCodecFactory.BytesInputCompressor compressor = codecFactory.getCompressor(codec);

        try (ParquetFileWriter fileWriter = new ParquetFileWriter(
                new LocalOutputFile(path),
                schema,
                ParquetFileWriter.Mode.OVERWRITE,
                ParquetWriter.DEFAULT_BLOCK_SIZE,
                0,
                null,
                props)) {
            fileWriter.start();

            if (!records.isEmpty()) {
                ColumnChunkPageWriteStore pageStore = new ColumnChunkPageWriteStore(
                        compressor,
                        schema,
                        HeapByteBufferAllocator.getInstance(),
                        ParquetProperties.DEFAULT_COLUMN_INDEX_TRUNCATE_LENGTH);
                ColumnWriteStore columnStore = props.newColumnWriteStore(schema, pageStore);
                MessageColumnIO columnIO = new ColumnIOFactory().getColumnIO(schema);
                GroupWriter groupWriter = new GroupWriter(columnIO.getRecordWriter(columnStore), schema);

                for (Group record : records) {
                    groupWriter.write(record);
                }

                columnStore.flush();
                fileWriter.startBlock(records.size());
                pageStore.flushToFileWriter(fileWriter);
                fileWriter.endBlock();
                pageStore.close();
            }

            fileWriter.end(Map.of("created_by", "JCSVEditor-Test"));
        } finally {
            compressor.release();
            codecFactory.release();
        }
    }

    static void writeStreamed(
            Path path,
            MessageType schema,
            int totalRows,
            int rowsPerGroup,
            CompressionCodecName codec,
            java.util.function.IntFunction<Group> recordSupplier) throws IOException {
        ParquetProperties props = ParquetProperties.builder().build();
        CompressionCodecFactory codecFactory = new LocalCompressionCodecFactory();
        CompressionCodecFactory.BytesInputCompressor compressor = codecFactory.getCompressor(codec);
        MessageColumnIO columnIO = new ColumnIOFactory().getColumnIO(schema);

        try (ParquetFileWriter fileWriter = new ParquetFileWriter(
                new LocalOutputFile(path),
                schema,
                ParquetFileWriter.Mode.OVERWRITE,
                ParquetWriter.DEFAULT_BLOCK_SIZE,
                0,
                null,
                props)) {
            fileWriter.start();

            int written = 0;
            while (written < totalRows) {
                int batchSize = Math.min(rowsPerGroup, totalRows - written);
                ColumnChunkPageWriteStore pageStore = new ColumnChunkPageWriteStore(
                        compressor,
                        schema,
                        HeapByteBufferAllocator.getInstance(),
                        ParquetProperties.DEFAULT_COLUMN_INDEX_TRUNCATE_LENGTH);
                ColumnWriteStore columnStore = props.newColumnWriteStore(schema, pageStore);
                GroupWriter groupWriter = new GroupWriter(columnIO.getRecordWriter(columnStore), schema);

                for (int i = 0; i < batchSize; i++) {
                    groupWriter.write(recordSupplier.apply(written + i));
                }

                columnStore.flush();
                fileWriter.startBlock(batchSize);
                pageStore.flushToFileWriter(fileWriter);
                fileWriter.endBlock();
                pageStore.close();
                written += batchSize;
            }

            fileWriter.end(Map.of("created_by", "JCSVEditor-LargeTest"));
        } finally {
            compressor.release();
            codecFactory.release();
        }
    }
}
