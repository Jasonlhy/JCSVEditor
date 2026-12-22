package jcsveditor.io;

import jcsveditor.model.TabularData;
import org.apache.parquet.ParquetReadOptions;
import org.apache.parquet.column.page.PageReadStore;
import org.apache.parquet.conf.PlainParquetConfiguration;
import org.apache.parquet.example.data.Group;
import org.apache.parquet.example.data.simple.convert.GroupRecordConverter;
import org.apache.parquet.hadoop.ParquetFileReader;
import org.apache.parquet.io.ColumnIOFactory;
import org.apache.parquet.io.LocalInputFile;
import org.apache.parquet.io.MessageColumnIO;
import org.apache.parquet.io.RecordReader;
import org.apache.parquet.schema.MessageType;
import org.apache.parquet.schema.Type;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Reads Apache Parquet files into {@link TabularData} using {@link LocalInputFile},
 * {@link PlainParquetConfiguration}, and {@link LocalCompressionCodecFactory} so no Hadoop
 * cluster configuration or native Hadoop binaries are required.
 */
public final class ParquetFileIO {
    private ParquetFileIO() {
    }

    /**
     * Reads all rows from a Parquet file.
     *
     * @param path path to the {@code .parquet} file
     * @return tabular data with column names populated from the Parquet schema
     * @throws IOException if the file cannot be opened or is not a valid Parquet file
     */
    public static TabularData read(Path path) throws IOException {
        return read(path, Integer.MAX_VALUE);
    }

    /**
     * Reads up to {@code maxRows} rows from a Parquet file.
     *
     * @param path    path to the {@code .parquet} file
     * @param maxRows maximum number of rows to read (must be {@code >= 0})
     * @return tabular data with column names populated from the Parquet schema
     * @throws IOException if the file cannot be opened or is not a valid Parquet file
     */
    public static TabularData read(Path path, int maxRows) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        if (maxRows < 0) {
            throw new IllegalArgumentException("maxRows must be non-negative: " + maxRows);
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("Parquet file does not exist: " + path);
        }

        ParquetReadOptions options = ParquetReadOptions.builder(new PlainParquetConfiguration())
                .withCodecFactory(new LocalCompressionCodecFactory())
                .withUseHadoopVectoredIo(false)
                .build();

        try (ParquetFileReader reader = ParquetFileReader.open(new LocalInputFile(path), options)) {
            MessageType schema = reader.getFooter().getFileMetaData().getSchema();
            int fieldCount = schema.getFieldCount();

            List<String> headers = new ArrayList<>(fieldCount);
            List<Type> fieldTypes = new ArrayList<>(fieldCount);
            for (int i = 0; i < fieldCount; i++) {
                Type fieldType = schema.getType(i);
                headers.add(fieldType.getName());
                fieldTypes.add(fieldType);
            }

            List<List<String>> rows = new ArrayList<>();
            if (maxRows > 0 && fieldCount > 0) {
                MessageColumnIO columnIO = new ColumnIOFactory().getColumnIO(schema);
                PageReadStore pages;
                while (rows.size() < maxRows && (pages = reader.readNextRowGroup()) != null) {
                    long rowCount = pages.getRowCount();
                    RecordReader<Group> recordReader =
                            columnIO.getRecordReader(pages, new GroupRecordConverter(schema));
                    for (long r = 0; r < rowCount && rows.size() < maxRows; r++) {
                        Group group = recordReader.read();
                        List<String> row = new ArrayList<>(fieldCount);
                        for (int col = 0; col < fieldCount; col++) {
                            row.add(ParquetValueFormatter.formatField(group, col, fieldTypes.get(col)));
                        }
                        rows.add(row);
                    }
                }
            }

            return TabularData.withHeaders(headers, rows);
        } catch (RuntimeException ex) {
            throw new IOException("Failed to read Parquet file: " + path + " (" + ex.getMessage() + ")", ex);
        }
    }
}
