package jcsveditor.io;

import jcsveditor.model.ColumnSchema;
import jcsveditor.model.ParquetMetadataInfo;
import jcsveditor.model.RowGroupInfo;
import jcsveditor.model.TabularData;
import org.apache.parquet.ParquetReadOptions;
import org.apache.parquet.column.ColumnDescriptor;
import org.apache.parquet.column.Encoding;
import org.apache.parquet.column.page.PageReadStore;
import org.apache.parquet.conf.PlainParquetConfiguration;
import org.apache.parquet.example.data.Group;
import org.apache.parquet.example.data.simple.convert.GroupRecordConverter;
import org.apache.parquet.hadoop.ParquetFileReader;
import org.apache.parquet.hadoop.metadata.BlockMetaData;
import org.apache.parquet.hadoop.metadata.ColumnChunkMetaData;
import org.apache.parquet.hadoop.metadata.FileMetaData;
import org.apache.parquet.hadoop.metadata.ParquetMetadata;
import org.apache.parquet.io.ColumnIOFactory;
import org.apache.parquet.io.LocalInputFile;
import org.apache.parquet.io.MessageColumnIO;
import org.apache.parquet.io.RecordReader;
import org.apache.parquet.schema.GroupType;
import org.apache.parquet.schema.LogicalTypeAnnotation;
import org.apache.parquet.schema.MessageType;
import org.apache.parquet.schema.PrimitiveType;
import org.apache.parquet.schema.Type;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Reads Apache Parquet files (up to 3,000,000 rows by default) and their full footer metadata/schema
 * into {@link TabularData} using {@link LocalInputFile}, {@link PlainParquetConfiguration},
 * and {@link LocalCompressionCodecFactory} so no Hadoop cluster configuration or native Hadoop binaries are required.
 */
public final class ParquetFileIO {
    private ParquetFileIO() {
    }

    /**
     * Reads only the Parquet footer metadata and schema without scanning row data.
     */
    public static ParquetMetadataInfo readMetadata(Path path) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        if (!Files.isRegularFile(path)) {
            throw new IOException("Parquet file does not exist: " + path);
        }
        ParquetReadOptions options = buildReadOptions();
        try (ParquetFileReader reader = ParquetFileReader.open(new LocalInputFile(path), options)) {
            return extractMetadata(path, reader.getFooter());
        } catch (RuntimeException ex) {
            throw new IOException("Failed to read Parquet metadata: " + path + " (" + ex.getMessage() + ")", ex);
        }
    }

    /**
     * Reads up to {@link TabularData#DEFAULT_MAX_ROWS} (3,000,000) rows and full footer metadata/schema from a Parquet file.
     */
    public static TabularData read(Path path) throws IOException {
        return read(path, TabularData.DEFAULT_MAX_ROWS);
    }

    /**
     * Reads up to {@code maxRows} rows and full footer metadata/schema from a Parquet file.
     */
    public static TabularData read(Path path, int maxRows) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        if (maxRows < 0) {
            throw new IllegalArgumentException("maxRows must be non-negative: " + maxRows);
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("Parquet file does not exist: " + path);
        }

        ParquetReadOptions options = buildReadOptions();

        try (ParquetFileReader reader = ParquetFileReader.open(new LocalInputFile(path), options)) {
            ParquetMetadata footer = reader.getFooter();
            ParquetMetadataInfo metadata = extractMetadata(path, footer);
            MessageType schema = footer.getFileMetaData().getSchema();
            int fieldCount = schema.getFieldCount();

            List<String> headers = new ArrayList<>(fieldCount);
            Type[] fieldTypes = new Type[fieldCount];
            for (int i = 0; i < fieldCount; i++) {
                Type fieldType = schema.getType(i);
                headers.add(fieldType.getName());
                fieldTypes[i] = fieldType;
            }

            int expectedRows = (int) Math.min(metadata.totalRows(), maxRows);
            List<String[]> rows = new ArrayList<>(Math.max(16, expectedRows));
            StringPool pool = new StringPool();

            if (maxRows > 0 && fieldCount > 0) {
                MessageColumnIO columnIO = new ColumnIOFactory().getColumnIO(schema);
                PageReadStore pages;
                while (rows.size() < maxRows && (pages = reader.readNextRowGroup()) != null) {
                    long rowCount = pages.getRowCount();
                    RecordReader<Group> recordReader =
                            columnIO.getRecordReader(pages, new GroupRecordConverter(schema));
                    for (long r = 0; r < rowCount && rows.size() < maxRows; r++) {
                        Group group = recordReader.read();
                        String[] row = new String[fieldCount];
                        for (int col = 0; col < fieldCount; col++) {
                            row[col] = pool.deduplicate(col,
                                    ParquetValueFormatter.formatField(group, col, fieldTypes[col]));
                        }
                        rows.add(row);
                    }
                }
            }

            String[][] cellArray = rows.toArray(String[][]::new);
            boolean truncated = metadata.totalRows() > cellArray.length;
            return TabularData.ofOwned(
                    headers,
                    cellArray,
                    fieldCount,
                    true,
                    metadata.columns(),
                    metadata,
                    truncated,
                    metadata.totalRows());
        } catch (RuntimeException ex) {
            throw new IOException("Failed to read Parquet file: " + path + " (" + ex.getMessage() + ")", ex);
        }
    }

    private static ParquetReadOptions buildReadOptions() {
        return ParquetReadOptions.builder(new PlainParquetConfiguration())
                .withCodecFactory(new LocalCompressionCodecFactory())
                .withUseHadoopVectoredIo(false)
                .build();
    }

    private static ParquetMetadataInfo extractMetadata(Path path, ParquetMetadata footer) throws IOException {
        FileMetaData fileMeta = footer.getFileMetaData();
        MessageType schema = fileMeta.getSchema();
        List<BlockMetaData> blocks = footer.getBlocks();

        long fileSize = Files.size(path);
        long totalRows = 0L;
        long totalCompressed = 0L;
        long totalUncompressed = 0L;

        Map<String, Set<String>> columnCodecs = new LinkedHashMap<>();
        Map<String, Set<String>> columnEncodings = new LinkedHashMap<>();
        List<RowGroupInfo> rowGroups = new ArrayList<>(blocks.size());

        for (int i = 0; i < blocks.size(); i++) {
            BlockMetaData block = blocks.get(i);
            long blockRows = block.getRowCount();
            long blockCompressed = block.getCompressedSize();
            long blockUncompressed = block.getTotalByteSize();
            totalRows += blockRows;
            totalCompressed += blockCompressed;
            totalUncompressed += blockUncompressed;

            Set<String> blockCodecs = new LinkedHashSet<>();
            for (ColumnChunkMetaData chunk : block.getColumns()) {
                String codecName = chunk.getCodec().name();
                blockCodecs.add(codecName);
                String topLevelCol = chunk.getPath().iterator().next();
                columnCodecs.computeIfAbsent(topLevelCol, k -> new LinkedHashSet<>()).add(codecName);
                Set<String> encSet = columnEncodings.computeIfAbsent(topLevelCol, k -> new LinkedHashSet<>());
                for (Encoding encoding : chunk.getEncodings()) {
                    encSet.add(encoding.name());
                }
            }

            rowGroups.add(new RowGroupInfo(
                    i,
                    blockRows,
                    blockCompressed,
                    blockUncompressed,
                    String.join(", ", blockCodecs)));
        }

        Map<String, Integer> maxDefByTopCol = new LinkedHashMap<>();
        Map<String, Integer> maxRepByTopCol = new LinkedHashMap<>();
        for (ColumnDescriptor desc : schema.getColumns()) {
            String topCol = desc.getPath()[0];
            maxDefByTopCol.merge(topCol, desc.getMaxDefinitionLevel(), Math::max);
            maxRepByTopCol.merge(topCol, desc.getMaxRepetitionLevel(), Math::max);
        }

        List<ColumnSchema> columnSchemas = new ArrayList<>(schema.getFieldCount());
        for (int i = 0; i < schema.getFieldCount(); i++) {
            Type field = schema.getType(i);
            String name = field.getName();
            String physicalType = field.isPrimitive()
                    ? formatPhysicalType(field.asPrimitiveType())
                    : "GROUP";
            String logicalType = formatLogicalType(field.getLogicalTypeAnnotation());
            String displayType = formatDisplayType(field);
            String repetition = field.getRepetition().name();
            int maxDef = maxDefByTopCol.getOrDefault(name, 0);
            int maxRep = maxRepByTopCol.getOrDefault(name, 0);
            String compression = columnCodecs.getOrDefault(name, Set.of()).stream()
                    .collect(Collectors.joining(", "));
            String encodings = columnEncodings.getOrDefault(name, Set.of()).stream()
                    .collect(Collectors.joining(", "));

            columnSchemas.add(new ColumnSchema(
                    name, displayType, physicalType, logicalType, repetition,
                    maxDef, maxRep, compression, encodings));
        }

        Map<String, String> kvMeta = fileMeta.getKeyValueMetaData() != null
                ? fileMeta.getKeyValueMetaData()
                : Map.of();

        return new ParquetMetadataInfo(
                fileSize,
                totalRows,
                blocks.size(),
                fileMeta.getCreatedBy() != null ? fileMeta.getCreatedBy() : "",
                totalCompressed,
                totalUncompressed,
                schema.toString(),
                columnSchemas,
                kvMeta,
                rowGroups);
    }

    private static String formatPhysicalType(PrimitiveType primitive) {
        if (primitive.getPrimitiveTypeName() == PrimitiveType.PrimitiveTypeName.FIXED_LEN_BYTE_ARRAY) {
            return "FIXED_LEN_BYTE_ARRAY(" + primitive.getTypeLength() + ")";
        }
        return primitive.getPrimitiveTypeName().name();
    }

    private static String formatLogicalType(LogicalTypeAnnotation logical) {
        if (logical == null) {
            return "";
        }
        if (logical instanceof LogicalTypeAnnotation.StringLogicalTypeAnnotation) {
            return "STRING";
        }
        if (logical instanceof LogicalTypeAnnotation.DateLogicalTypeAnnotation) {
            return "DATE";
        }
        if (logical instanceof LogicalTypeAnnotation.DecimalLogicalTypeAnnotation dec) {
            return "DECIMAL(" + dec.getPrecision() + "," + dec.getScale() + ")";
        }
        if (logical instanceof LogicalTypeAnnotation.TimestampLogicalTypeAnnotation ts) {
            return "TIMESTAMP(" + ts.getUnit() + (ts.isAdjustedToUTC() ? ", UTC" : "") + ")";
        }
        if (logical instanceof LogicalTypeAnnotation.TimeLogicalTypeAnnotation time) {
            return "TIME(" + time.getUnit() + ")";
        }
        if (logical instanceof LogicalTypeAnnotation.UUIDLogicalTypeAnnotation) {
            return "UUID";
        }
        if (logical instanceof LogicalTypeAnnotation.IntLogicalTypeAnnotation intType) {
            return (intType.isSigned() ? "INT" : "UINT") + intType.getBitWidth();
        }
        if (logical instanceof LogicalTypeAnnotation.ListLogicalTypeAnnotation) {
            return "LIST";
        }
        if (logical instanceof LogicalTypeAnnotation.MapLogicalTypeAnnotation) {
            return "MAP";
        }
        return logical.toString();
    }

    private static String formatDisplayType(Type field) {
        LogicalTypeAnnotation logical = field.getLogicalTypeAnnotation();
        if (logical != null) {
            return formatLogicalType(logical);
        }
        if (field.isPrimitive()) {
            return formatPhysicalType(field.asPrimitiveType());
        }
        GroupType group = field.asGroupType();
        return "STRUCT<" + group.getFieldCount() + ">";
    }
}
