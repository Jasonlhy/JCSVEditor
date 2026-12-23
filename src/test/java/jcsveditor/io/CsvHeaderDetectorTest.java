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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvHeaderDetectorTest {

    @Test
    void detectsStandardHeaderWithNumericAndTextColumns(@TempDir Path tempDir) throws IOException {
        Path csv = tempDir.resolve("employees.csv");
        Files.writeString(csv,
                "id,name,department,salary,active\n"
                        + "1,Alice,Engineering,125000.50,true\n"
                        + "2,Bob,Data,110000.00,false\n",
                StandardCharsets.UTF_8);

        TabularData data = CsvFileIO.read(csv, StandardCharsets.UTF_8);
        assertTrue(data.hasExplicitHeader());
        assertEquals(List.of("id", "name", "department", "salary", "active"), data.columnNames());
        assertEquals(2, data.rowCount());
        assertEquals("1", data.cellAt(0, 0));
        assertEquals("Alice", data.cellAt(0, 1));
    }

    @Test
    void detectsAllTextHeaderWithIdentifierNamingStyle(@TempDir Path tempDir) throws IOException {
        Path csv = tempDir.resolve("countries.csv");
        Files.writeString(csv,
                "country_code,country_name,region\n"
                        + "US,United States,North America\n"
                        + "JP,Japan,East Asia\n",
                StandardCharsets.UTF_8);

        TabularData data = CsvFileIO.read(csv, StandardCharsets.UTF_8);
        assertTrue(data.hasExplicitHeader());
        assertEquals(List.of("country_code", "country_name", "region"), data.columnNames());
        assertEquals(2, data.rowCount());
        assertEquals("US", data.cellAt(0, 0));
    }

    @Test
    void detectsUnicodeHeaderWhenDataRowsHaveTypedValues(@TempDir Path tempDir) throws IOException {
        Path csv = tempDir.resolve("sales_cn.csv");
        Files.writeString(csv,
                "编号,姓名,金额,日期\n"
                        + "101,张三,2500.50,2026-01-15\n"
                        + "102,李四,3100.00,2026-01-16\n",
                StandardCharsets.UTF_8);

        TabularData data = CsvFileIO.read(csv, StandardCharsets.UTF_8);
        assertTrue(data.hasExplicitHeader());
        assertEquals(List.of("编号", "姓名", "金额", "日期"), data.columnNames());
        assertEquals(2, data.rowCount());
        assertEquals("101", data.cellAt(0, 0));
    }

    @Test
    void treatsHeaderlessDataRowsAsDataNotHeader(@TempDir Path tempDir) throws IOException {
        Path csv = tempDir.resolve("headerless.csv");
        Files.writeString(csv,
                "00123,Alice,100\n"
                        + "00456,Bob,200\n",
                StandardCharsets.UTF_8);

        TabularData data = CsvFileIO.read(csv, StandardCharsets.UTF_8);
        assertFalse(data.hasExplicitHeader());
        assertEquals(2, data.rowCount());
        assertEquals("00123", data.cellAt(0, 0));
    }

    @Test
    void treatsDuplicateFirstRowValuesAsHeaderless() {
        String[][] rows = {
                {"foo", "foo", "bar"},
                {"1", "2", "3"}
        };
        assertFalse(CsvHeaderDetector.hasHeaderRow(rows));
    }

    @Test
    void sampleHeaderlessFixturesStayHeaderless() throws IOException {
        TabularData bom = CsvFileIO.read(Path.of("sample/utf8_bom.csv"), StandardCharsets.UTF_8);
        assertFalse(bom.hasExplicitHeader());

        TabularData multi = CsvFileIO.read(Path.of("sample/utf8_multiple_line.csv"), StandardCharsets.UTF_8);
        assertFalse(multi.hasExplicitHeader());
    }

    @Test
    void promotesAndDemotesFirstRowInTableModelRoundTrip() {
        TabularData raw = new TabularData(
                List.of(),
                List.of(
                        List.of("emp_id", "emp_name"),
                        List.of("1", "Alice"),
                        List.of("2", "Bob")),
                false);
        CSVTableModel model = new CSVTableModel(raw);
        assertFalse(model.hasExplicitColumnNames());
        assertEquals(3, model.getRowCount());
        assertEquals("A", model.getColumnName(0));

        model.promoteFirstRowToHeader();
        assertTrue(model.hasExplicitColumnNames());
        assertEquals(2, model.getRowCount());
        assertEquals("emp_id", model.getColumnName(0));
        assertEquals("emp_name", model.getColumnName(1));
        assertEquals("1", model.getValueAt(0, 0));

        model.demoteHeaderToFirstRow();
        assertFalse(model.hasExplicitColumnNames());
        assertEquals(3, model.getRowCount());
        assertEquals("A", model.getColumnName(0));
        assertEquals("emp_id", model.getValueAt(0, 0));
        assertEquals("1", model.getValueAt(1, 0));
    }
}
