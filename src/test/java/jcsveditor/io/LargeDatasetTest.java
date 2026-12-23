package jcsveditor.io;

import jcsveditor.analytics.DataProfiler;
import jcsveditor.analytics.DatasetProfile;
import jcsveditor.model.TabularData;
import jcsveditor.view.CSVTable;
import jcsveditor.view.CSVTableModel;
import org.apache.parquet.example.data.simple.SimpleGroup;
import org.apache.parquet.hadoop.metadata.CompressionCodecName;
import org.apache.parquet.schema.MessageType;
import org.apache.parquet.schema.MessageTypeParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies end-to-end loading, per-column string pooling, sampled profiling,
 * truncation, row jumping, and Fast Mode rendering for 3,000,000-row CSV and Apache Parquet datasets.
 */
class LargeDatasetTest {

    private static final int THREE_MILLION = 3_000_000;

    @Test
    void loadsAndProfilesThreeMillionRowCsvInFastMode(@TempDir Path tempDir) throws IOException {
        Path csvFile = tempDir.resolve("three_million.csv");
        String[] departments = {"Engineering", "Data", "Product", "Finance", "Operations"};
        try (BufferedWriter writer = Files.newBufferedWriter(csvFile, StandardCharsets.UTF_8)) {
            writer.write("id,department,score,active\n");
            for (int i = 0; i < THREE_MILLION; i++) {
                writer.write(Integer.toString(i));
                writer.write(',');
                writer.write(departments[i % departments.length]);
                writer.write(',');
                writer.write(Integer.toString((i * 17) % 1000));
                writer.write(',');
                writer.write((i & 1) == 0 ? "true\n" : "false\n");
            }
        }

        TabularData data = CsvFileIO.read(csvFile, StandardCharsets.UTF_8);
        assertTrue(data.hasExplicitHeader());
        assertEquals(List.of("id", "department", "score", "active"), data.columnNames());
        assertEquals(THREE_MILLION, data.rowCount());
        assertFalse(data.isTruncated());
        assertEquals("0", data.cellAt(0, 0));
        assertEquals("Engineering", data.cellAt(0, 1));
        assertEquals("2999999", data.cellAt(THREE_MILLION - 1, 0));
        assertEquals("Operations", data.cellAt(THREE_MILLION - 1, 1));
        // Per-column StringPool keeps categorical column deduplicated even after unique ID column saturates
        assertSame(data.cellAt(4, 1), data.cellAt(THREE_MILLION - 1, 1));

        DatasetProfile profile = DataProfiler.profile(data);
        assertEquals(THREE_MILLION, profile.rowCount());
        assertTrue(profile.sampled());
        assertEquals(DataProfiler.MAX_EXACT_PROFILE_ROWS, profile.sampledRowCount());
        assertEquals(4, profile.columns().size());

        CSVTableModel model = new CSVTableModel(data);
        CSVTable table = new CSVTable(model);
        assertTrue(table.isFastMode());
        assertEquals(THREE_MILLION, table.getRowCount());
        assertEquals("2999999", table.getValueAt(THREE_MILLION - 1, 0));

        // Verify Go to Row selects the requested 1-based row
        table.scrollToRow(2_500_000);
        assertEquals(2_499_999, table.getSelectedRow());

        // Verify maxRows cap truncation tracking
        TabularData capped = CsvFileIO.read(csvFile, StandardCharsets.UTF_8, 10_000, true);
        assertEquals(10_000, capped.rowCount());
        assertTrue(capped.isTruncated());
    }

    @Test
    void loadsAndProfilesThreeMillionRowParquetInFastMode(@TempDir Path tempDir) throws IOException {
        Path parquetFile = tempDir.resolve("three_million.parquet");
        MessageType schema = MessageTypeParser.parseMessageType("""
                message big_events {
                  required int64 event_id;
                  required binary category (STRING);
                  required double amount;
                  required boolean ok;
                }
                """);
        String[] categories = {"A", "B", "C", "D"};

        ParquetTestWriter.writeStreamed(
                parquetFile,
                schema,
                THREE_MILLION,
                250_000,
                CompressionCodecName.SNAPPY,
                i -> {
                    SimpleGroup group = new SimpleGroup(schema);
                    group.add("event_id", (long) i);
                    group.add("category", categories[i & 3]);
                    group.add("amount", (i % 500) + 0.25d);
                    group.add("ok", (i & 1) == 0);
                    return group;
                });

        TabularData data = ParquetFileIO.read(parquetFile);
        assertEquals(THREE_MILLION, data.rowCount());
        assertFalse(data.isTruncated());
        assertEquals(List.of("event_id", "category", "amount", "ok"), data.columnNames());
        assertNotNull(data.parquetMetadata());
        assertEquals(THREE_MILLION, data.parquetMetadata().totalRows());
        assertEquals(12, data.parquetMetadata().rowGroups().size());
        assertEquals("0", data.cellAt(0, 0));
        assertEquals("A", data.cellAt(0, 1));
        assertEquals("2999999", data.cellAt(THREE_MILLION - 1, 0));
        assertEquals("D", data.cellAt(THREE_MILLION - 1, 1));
        assertSame(data.cellAt(3, 1), data.cellAt(THREE_MILLION - 1, 1));

        DatasetProfile profile = DataProfiler.profile(data);
        assertEquals(THREE_MILLION, profile.rowCount());
        assertTrue(profile.sampled());
        assertEquals(DataProfiler.MAX_EXACT_PROFILE_ROWS, profile.sampledRowCount());

        CSVTableModel model = new CSVTableModel(data, true);
        CSVTable table = new CSVTable(model);
        assertTrue(table.isFastMode());
        assertEquals(THREE_MILLION, table.getRowCount());

        // Verify maxRows truncation flag
        TabularData capped = ParquetFileIO.read(parquetFile, 5_000);
        assertEquals(5_000, capped.rowCount());
        assertTrue(capped.isTruncated());
        assertEquals(THREE_MILLION, capped.totalRowCount());
    }
}
