package jcsveditor.io;

import jcsveditor.model.TabularData;
import jcsveditor.view.CSVTableModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvFileIOTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsSpecialCharactersAndLeadingZeros() throws IOException {
        Path file = tempDir.resolve("roundtrip.csv");
        Object[][] data = {
                {"00123", "Hello, \"World\"", "Line1\nLine2"},
                {"00456", "", null}
        };
        CSVTableModel model = new CSVTableModel(data);

        CsvFileIO.write(file, model, false, StandardCharsets.UTF_8);
        TabularData readBack = CsvFileIO.read(file, StandardCharsets.UTF_8);

        assertEquals(2, readBack.rowCount());
        assertEquals(3, readBack.columnCount());
        assertArrayEquals(new String[]{"00123", "Hello, \"World\"", "Line1\nLine2"}, readBack.toCellArray()[0]);
        assertArrayEquals(new String[]{"00456", "", ""}, readBack.toCellArray()[1]);
    }

    @Test
    void exportsExplicitHeadersWhenRequested() throws IOException {
        Path file = tempDir.resolve("export.csv");
        TabularData parquetLike = TabularData.withHeaders(
                List.of("id", "name", "note"),
                List.of(
                        List.of("1", "Alice", "hello, world"),
                        List.of("2", "Bob", "")
                )
        );
        CSVTableModel model = new CSVTableModel(parquetLike, true);

        CsvFileIO.write(file, model, model.hasExplicitColumnNames(), StandardCharsets.UTF_8);

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertEquals(List.of("id,name,note", "1,Alice,\"hello, world\"", "2,Bob,"), lines);
    }

    @Test
    void escapesCommasQuotesAndNewlines() {
        assertEquals("plain", CsvFileIO.escapeCell("plain"));
        assertEquals("\"a,b\"", CsvFileIO.escapeCell("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", CsvFileIO.escapeCell("say \"hi\""));
        assertEquals("\"line1\nline2\"", CsvFileIO.escapeCell("line1\nline2"));
        assertEquals("", CsvFileIO.escapeCell(null));
    }
}
