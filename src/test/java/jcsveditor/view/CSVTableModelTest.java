package jcsveditor.view;

import jcsveditor.model.TabularData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CSVTableModelTest {
    private CSVTableModel model;

    @BeforeEach
    void setUp() {
        String[][] data = {
                {"aaa1", "bbb1", "ccc1"},
                {"aaa2", "bbb2", "ccc2"},
                {"aaa3", "bbb3", "ccc3"}
        };
        model = new CSVTableModel(data);
    }

    @Test
    void addRowBeforeFirstRow() {
        model.addRowBefore(0, 1);

        String[][] expected = {
                {"", "", ""},
                {"aaa1", "bbb1", "ccc1"},
                {"aaa2", "bbb2", "ccc2"},
                {"aaa3", "bbb3", "ccc3"}
        };
        assertArrayEquals(expected, model.getCells());
    }

    @Test
    void addMultipleRowsBeforeMiddleRow() {
        model.addRowBefore(1, 2);

        String[][] expected = {
                {"aaa1", "bbb1", "ccc1"},
                {"", "", ""},
                {"", "", ""},
                {"aaa2", "bbb2", "ccc2"},
                {"aaa3", "bbb3", "ccc3"}
        };
        assertArrayEquals(expected, model.getCells());
    }

    @Test
    void addRowAfterLastRow() {
        model.addRowAfter(2, 1);

        assertEquals(4, model.getRowCount());
        assertArrayEquals(new String[]{"", "", ""}, model.getCells()[3]);
    }

    @Test
    void addColumnAtStart() {
        model.addColumn(0, 1);

        String[][] expected = {
                {"", "aaa1", "bbb1", "ccc1"},
                {"", "aaa2", "bbb2", "ccc2"},
                {"", "aaa3", "bbb3", "ccc3"}
        };
        assertArrayEquals(expected, model.getCells());
    }

    @Test
    void removeRowAndColumn() {
        model.removeRow(1, 1);
        assertEquals(2, model.getRowCount());
        assertArrayEquals(new String[]{"aaa3", "bbb3", "ccc3"}, model.getCells()[1]);

        model.removeColumn(1, 1);
        assertEquals(2, model.getColumnCount());
        assertArrayEquals(new String[]{"aaa1", "ccc1"}, model.getCells()[0]);
    }

    @Test
    void clearCellRange() {
        model.clearCell(0, 1, 1, 2);

        assertEquals("aaa1", model.getValueAt(0, 0));
        assertEquals("", model.getValueAt(0, 1));
        assertEquals("", model.getValueAt(1, 2));
        assertEquals("ccc3", model.getValueAt(2, 2));
    }

    @Test
    void readOnlyTabularModelPreservesExplicitHeadersAndBlocksEdits() {
        TabularData parquetData = TabularData.withHeaders(
                List.of("id", "name"),
                List.of()
        );
        CSVTableModel readOnlyModel = new CSVTableModel(parquetData, true);

        assertTrue(readOnlyModel.isReadOnly());
        assertTrue(readOnlyModel.hasExplicitColumnNames());
        assertEquals(0, readOnlyModel.getRowCount());
        assertEquals(2, readOnlyModel.getColumnCount());
        assertEquals("id", readOnlyModel.getColumnName(0));
        assertEquals("name", readOnlyModel.getColumnName(1));
        assertFalse(readOnlyModel.isCellEditable(0, 0));
        assertThrows(UnsupportedOperationException.class, () -> readOnlyModel.addColumn(0, 1));
    }
}
