package jcsveditor.io;

import jcsveditor.model.TabularData;
import jcsveditor.view.CSVTable;
import jcsveditor.view.CSVTableModel;
import org.junit.jupiter.api.Test;

import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.table.TableRowSorter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableCopyFormatterTest {

    private static final String NL = System.lineSeparator();

    @Test
    void formatsSingleCellAndMultiCellBlockOnCsvTable() {
        TabularData data = new TabularData(
                List.of("id", "name", "note"),
                List.of(
                        List.of("1", "Alice", "hello, \"world\""),
                        List.of("2", "Bob", "line1\nline2"),
                        List.of("3", "Carol", "plain")),
                true);
        CSVTable table = new CSVTable(new CSVTableModel(data));

        // Single cell raw copy (no extra quotes)
        table.setRowSelectionInterval(0, 0);
        table.setColumnSelectionInterval(2, 2);
        assertEquals("hello, \"world\"", TableCopyFormatter.formatSelection(table));

        // Multi-cell rectangular block (TSV)
        table.setRowSelectionInterval(0, 1);
        table.setColumnSelectionInterval(0, 1);
        assertEquals("1\tAlice" + NL + "2\tBob", TableCopyFormatter.formatSelection(table));

        // Full row TSV & CSV with headers
        assertEquals(
                "1\tAlice\thello, \"world\"",
                TableCopyFormatter.formatRowsTsv(table, new int[]{0}, false));
        assertEquals(
                "id,name,note" + NL + "1,Alice,\"hello, \"\"world\"\"\"",
                TableCopyFormatter.formatRowsCsv(table, new int[]{0}, true));

        // Column values copy
        assertEquals("Alice" + NL + "Bob" + NL + "Carol", TableCopyFormatter.formatColumnValues(table, 1));
    }

    @Test
    void respectsSortedViewOrderWhenCopying() {
        TabularData data = new TabularData(
                List.of("id", "name"),
                List.of(
                        List.of("1", "Charlie"),
                        List.of("2", "Alice"),
                        List.of("3", "Bob")),
                true);
        CSVTableModel model = new CSVTableModel(data);
        CSVTable table = new CSVTable(model);
        TableRowSorter<CSVTableModel> sorter = new TableRowSorter<>(model);
        sorter.setSortKeys(List.of(new RowSorter.SortKey(1, SortOrder.ASCENDING)));
        table.setRowSorter(sorter);

        // View row 0 is now Alice (model row 1)
        table.setRowSelectionInterval(0, 0);
        table.setColumnSelectionInterval(1, 1);
        assertEquals("Alice", TableCopyFormatter.formatSelection(table));
        assertEquals("2,Alice", TableCopyFormatter.formatRowsCsv(table, new int[]{0}, false));
    }

    @Test
    void supportsSelectingAndCopyingFromReadOnlyParquetGrid() throws IOException {
        TabularData parquetData = ParquetFileIO.read(Path.of("sample/employees.parquet"));
        CSVTableModel readOnlyModel = new CSVTableModel(parquetData, true);
        CSVTable table = new CSVTable(readOnlyModel);
        assertTrue(table.getCellSelectionEnabled());

        // Single cell copy
        table.setRowSelectionInterval(0, 0);
        table.setColumnSelectionInterval(1, 1);
        assertEquals(parquetData.cellAt(0, 1), TableCopyFormatter.formatSelection(table));

        // Select entire row and copy as TSV
        table.selectEntireSelectedRows();
        assertEquals(table.getColumnCount(), table.getSelectedColumnCount());
        String expectedRow = TableCopyFormatter.formatRowsTsv(table, new int[]{0}, false);
        assertEquals(expectedRow, TableCopyFormatter.formatSelection(table));
    }
}
