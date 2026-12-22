package jcsveditor.io;

import jcsveditor.model.TabularData;
import org.apache.parquet.example.data.Group;
import org.apache.parquet.example.data.simple.SimpleGroupFactory;
import org.apache.parquet.hadoop.metadata.CompressionCodecName;
import org.apache.parquet.io.api.Binary;
import org.apache.parquet.schema.LogicalTypeAnnotation;
import org.apache.parquet.schema.MessageType;
import org.apache.parquet.schema.PrimitiveType.PrimitiveTypeName;
import org.apache.parquet.schema.Types;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParquetFileIOTest {

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @EnumSource(value = CompressionCodecName.class, names = {"UNCOMPRESSED", "SNAPPY", "GZIP", "ZSTD", "LZ4_RAW"})
    void readsAllSupportedCompressionCodecs(CompressionCodecName codec) throws IOException {
        MessageType schema = Types.buildMessage()
                .required(PrimitiveTypeName.INT32).named("id")
                .optional(PrimitiveTypeName.BINARY).as(LogicalTypeAnnotation.stringType()).named("name")
                .optional(PrimitiveTypeName.DOUBLE).named("score")
                .optional(PrimitiveTypeName.BOOLEAN).named("active")
                .named("user");

        SimpleGroupFactory factory = new SimpleGroupFactory(schema);
        Group row1 = factory.newGroup()
                .append("id", 1)
                .append("name", "Alice")
                .append("score", 98.5)
                .append("active", true);
        Group row2 = factory.newGroup()
                .append("id", 2)
                .append("active", false); // name & score intentionally null

        Path file = tempDir.resolve("users_" + codec.name().toLowerCase() + ".parquet");
        ParquetTestWriter.write(file, schema, List.of(row1, row2), codec);

        TabularData data = ParquetFileIO.read(file);

        assertTrue(data.hasExplicitHeader());
        assertEquals(List.of("id", "name", "score", "active"), data.columnNames());
        assertEquals(2, data.rowCount());
        assertEquals(List.of("1", "Alice", "98.5", "true"), data.rows().get(0));
        assertEquals(List.of("2", "", "", "false"), data.rows().get(1));
    }

    @Test
    void formatsLogicalTypesAndLegacyInt96Timestamps() throws IOException {
        MessageType schema = Types.buildMessage()
                .required(PrimitiveTypeName.INT32).as(LogicalTypeAnnotation.dateType()).named("hire_date")
                .required(PrimitiveTypeName.INT64)
                    .as(LogicalTypeAnnotation.timestampType(true, LogicalTypeAnnotation.TimeUnit.MILLIS))
                    .named("created_at")
                .required(PrimitiveTypeName.INT64)
                    .as(LogicalTypeAnnotation.decimalType(2, 10))
                    .named("salary")
                .required(PrimitiveTypeName.FIXED_LEN_BYTE_ARRAY).length(16)
                    .as(LogicalTypeAnnotation.uuidType())
                    .named("uuid")
                .required(PrimitiveTypeName.INT96).named("legacy_ts")
                .required(PrimitiveTypeName.BINARY).named("raw_bytes")
                .named("typed_record");

        LocalDate date = LocalDate.of(2025, 6, 15);
        Instant createdAt = Instant.parse("2025-06-15T12:30:45.123Z");
        UUID uuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

        ByteBuffer uuidBuf = ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits());

        // Encode 2025-06-15T00:00:01Z as INT96 (nanosOfDay little-endian long + julianDay little-endian int)
        int julianDay = (int) (date.toEpochDay() + 2_440_588L);
        ByteBuffer int96Buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(1_000_000_000L)
                .putInt(julianDay);

        SimpleGroupFactory factory = new SimpleGroupFactory(schema);
        Group row = factory.newGroup()
                .append("hire_date", (int) date.toEpochDay())
                .append("created_at", createdAt.toEpochMilli())
                .append("salary", new BigDecimal("12345.67").unscaledValue().longValue())
                .append("uuid", Binary.fromConstantByteArray(uuidBuf.array()))
                .append("legacy_ts", Binary.fromConstantByteArray(int96Buf.array()))
                .append("raw_bytes", Binary.fromConstantByteArray(new byte[]{0x0A, (byte) 0xFF}));

        Path file = tempDir.resolve("logical_types.parquet");
        ParquetTestWriter.write(file, schema, List.of(row), CompressionCodecName.SNAPPY);

        TabularData data = ParquetFileIO.read(file);

        assertEquals(1, data.rowCount());
        assertEquals("2025-06-15", data.rows().get(0).get(0));
        assertEquals("2025-06-15T12:30:45.123Z", data.rows().get(0).get(1));
        assertEquals("12345.67", data.rows().get(0).get(2));
        assertEquals(uuid.toString(), data.rows().get(0).get(3));
        assertEquals("2025-06-15T00:00:01Z", data.rows().get(0).get(4));
        assertEquals("0x0aff", data.rows().get(0).get(5));
    }

    @Test
    void formatsNestedStructAndListColumns() throws IOException {
        MessageType schema = Types.buildMessage()
                .required(PrimitiveTypeName.INT32).named("id")
                .optionalGroup()
                    .required(PrimitiveTypeName.BINARY).as(LogicalTypeAnnotation.stringType()).named("city")
                    .optional(PrimitiveTypeName.INT32).named("zip")
                .named("address")
                .optionalList()
                    .optionalElement(PrimitiveTypeName.BINARY).as(LogicalTypeAnnotation.stringType())
                .named("tags")
                .named("nested");

        SimpleGroupFactory factory = new SimpleGroupFactory(schema);
        Group row = factory.newGroup().append("id", 7);
        row.addGroup("address").append("city", "Hong Kong").append("zip", 999077);
        Group tags = row.addGroup("tags");
        tags.addGroup("list").append("element", "java");
        tags.addGroup("list").append("element", "parquet");

        Path file = tempDir.resolve("nested.parquet");
        ParquetTestWriter.write(file, schema, List.of(row), CompressionCodecName.UNCOMPRESSED);

        TabularData data = ParquetFileIO.read(file);

        assertEquals(List.of("id", "address", "tags"), data.columnNames());
        assertEquals("7", data.rows().get(0).get(0));
        assertEquals("{city: Hong Kong, zip: 999077}", data.rows().get(0).get(1));
        assertEquals("[java, parquet]", data.rows().get(0).get(2));
    }

    @Test
    void readsEmptyParquetFileWithSchemaHeaders() throws IOException {
        MessageType schema = Types.buildMessage()
                .required(PrimitiveTypeName.INT32).named("col_a")
                .optional(PrimitiveTypeName.BINARY).as(LogicalTypeAnnotation.stringType()).named("col_b")
                .named("empty_table");

        Path file = tempDir.resolve("empty.parquet");
        ParquetTestWriter.write(file, schema, List.of(), CompressionCodecName.UNCOMPRESSED);

        TabularData data = ParquetFileIO.read(file);

        assertEquals(List.of("col_a", "col_b"), data.columnNames());
        assertEquals(0, data.rowCount());
        assertEquals(2, data.columnCount());
    }

    @Test
    void respectsMaxRowsLimit() throws IOException {
        MessageType schema = Types.buildMessage()
                .required(PrimitiveTypeName.INT32).named("n")
                .named("numbers");

        SimpleGroupFactory factory = new SimpleGroupFactory(schema);
        List<Group> rows = List.of(
                factory.newGroup().append("n", 1),
                factory.newGroup().append("n", 2),
                factory.newGroup().append("n", 3)
        );
        Path file = tempDir.resolve("limit.parquet");
        ParquetTestWriter.write(file, schema, rows, CompressionCodecName.SNAPPY);

        TabularData limited = ParquetFileIO.read(file, 2);
        assertEquals(2, limited.rowCount());
        assertEquals("1", limited.rows().get(0).get(0));
        assertEquals("2", limited.rows().get(1).get(0));
    }

    @Test
    void throwsIOExceptionOnInvalidOrMissingFile() throws IOException {
        Path missing = tempDir.resolve("does_not_exist.parquet");
        assertThrows(IOException.class, () -> ParquetFileIO.read(missing));

        Path corrupt = tempDir.resolve("not_a_parquet.parquet");
        Files.writeString(corrupt, "this is plain text, not parquet");
        assertThrows(IOException.class, () -> ParquetFileIO.read(corrupt));
    }

    @Test
    void readsBundledSampleParquetFile() throws IOException {
        TabularData data = ParquetFileIO.read(Path.of("sample/employees.parquet"));

        assertTrue(data.hasExplicitHeader());
        assertEquals(List.of("employee_id", "name", "department", "hire_date", "salary", "active"), data.columnNames());
        assertEquals(3, data.rowCount());
        assertEquals(List.of("00101", "Alice Chen (陳愛麗)", "Engineering", "2022-03-15", "125000.50", "true"), data.rows().get(0));
        assertEquals(List.of("00103", "Carol Wong", "", "2024-01-10", "", "false"), data.rows().get(2));
    }

    @Test
    void extractsFullParquetMetadataSchemaAndRowGroups() throws IOException {
        Path sample = Path.of("sample/employees.parquet");
        var meta = ParquetFileIO.readMetadata(sample);

        assertTrue(meta.fileSizeBytes() > 0);
        assertEquals(3L, meta.totalRows());
        assertEquals(1, meta.rowGroupCount());
        assertEquals(6, meta.columns().size());
        assertEquals("JCSVEditor", meta.keyValueMetadata().get("created_by"));
        assertTrue(meta.rawSchemaText().contains("message employees"));

        var salaryCol = meta.columns().get(4);
        assertEquals("salary", salaryCol.name());
        assertEquals("DECIMAL(10,2)", salaryCol.displayType());
        assertEquals("INT64", salaryCol.physicalType());
        assertEquals("OPTIONAL", salaryCol.repetition());
        assertEquals("SNAPPY", salaryCol.compression());

        var rg0 = meta.rowGroups().get(0);
        assertEquals(0, rg0.index());
        assertEquals(3L, rg0.rowCount());
        assertTrue(rg0.compressedBytes() > 0);
        assertTrue(rg0.codecs().contains("SNAPPY"));

        // Also verify ParquetFileIO.read attaches identical metadata
        TabularData full = ParquetFileIO.read(sample);
        assertEquals(meta, full.parquetMetadata());
        assertEquals(meta.columns(), full.columnSchemas());
    }
}
