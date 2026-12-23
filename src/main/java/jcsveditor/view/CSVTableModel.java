package jcsveditor.view;

import jcsveditor.model.TabularData;

import javax.swing.table.AbstractTableModel;
import java.util.Arrays;
import java.util.Objects;

/**
 * Swing {@link javax.swing.table.TableModel} backing CSV and Parquet table views.
 * Decoupled from UI dialogs, memory-efficient for up to 3,000,000 rows,
 * and supports toggling whether the first row is treated as column headers.
 */
public class CSVTableModel extends AbstractTableModel {

    private String[][] cells;
    private String[] columnNames;
    private final boolean readOnly;

    public CSVTableModel(TabularData data) {
        this(data, false);
    }

    public CSVTableModel(TabularData data, boolean readOnly) {
        Objects.requireNonNull(data, "data must not be null");
        // Adopt backing array directly for read-only views (zero extra copy on 1M-row Parquet);
        // for mutable CSV views, use the already-owned array when large or copy safely for small tests.
        this.cells = readOnly || data.rowCount() > 50_000 ? data.rawCells() : data.toCellArray();
        this.columnNames = data.columnNameArray();
        this.readOnly = readOnly;
    }

    public CSVTableModel(Object[][] cells) {
        this(cells, null, false);
    }

    public CSVTableModel(Object[][] cells, String[] columnNames) {
        this(cells, columnNames, false);
    }

    public CSVTableModel(Object[][] cells, String[] columnNames, boolean readOnly) {
        this.readOnly = readOnly;
        this.columnNames = columnNames != null ? Arrays.copyOf(columnNames, columnNames.length) : null;
        if (cells == null) {
            this.cells = createBlankGrid(4, 4);
        } else {
            this.cells = copyAsStrings(cells);
        }
    }

    public static String[][] createBlankGrid(int rows, int columns) {
        if (rows < 0 || columns < 0) {
            throw new IllegalArgumentException("Rows and columns must be non-negative");
        }
        String[][] grid = new String[rows][columns];
        for (int i = 0; i < rows; i++) {
            Arrays.fill(grid[i], "");
        }
        return grid;
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    public boolean hasExplicitColumnNames() {
        return columnNames != null && columnNames.length > 0;
    }

    public String[][] getCells() {
        return cells;
    }

    /**
     * Promotes row 0 of the grid into explicit column headers.
     */
    public void promoteFirstRowToHeader() {
        ensureMutable();
        if (hasExplicitColumnNames() || cells.length == 0) {
            return;
        }
        int colCount = getColumnCount();
        String[] headers = new String[colCount];
        for (int c = 0; c < colCount; c++) {
            String raw = c < cells[0].length ? cells[0][c] : "";
            headers[c] = (raw == null || raw.isBlank()) ? super.getColumnName(c) : raw.trim();
        }
        this.columnNames = headers;
        this.cells = Arrays.copyOfRange(cells, 1, cells.length);
        fireTableStructureChanged();
    }

    /**
     * Demotes explicit column headers back into row 0 and reverts headers to spreadsheet letters (A, B, C...).
     */
    public void demoteHeaderToFirstRow() {
        ensureMutable();
        if (!hasExplicitColumnNames()) {
            return;
        }
        int colCount = getColumnCount();
        String[][] expanded = new String[cells.length + 1][colCount];
        for (int c = 0; c < colCount; c++) {
            expanded[0][c] = c < columnNames.length && columnNames[c] != null ? columnNames[c] : "";
        }
        System.arraycopy(cells, 0, expanded, 1, cells.length);
        this.cells = expanded;
        this.columnNames = null;
        fireTableStructureChanged();
    }

    @Override
    public String getColumnName(int c) {
        if (columnNames != null && c >= 0 && c < columnNames.length) {
            return columnNames[c];
        }
        return super.getColumnName(c);
    }

    @Override
    public Class<?> getColumnClass(int c) {
        return String.class;
    }

    @Override
    public int getColumnCount() {
        if (columnNames != null) {
            return columnNames.length;
        }
        return cells.length == 0 ? 0 : cells[0].length;
    }

    @Override
    public int getRowCount() {
        return cells.length;
    }

    @Override
    public Object getValueAt(int r, int c) {
        return cells[r][c];
    }

    @Override
    public void setValueAt(Object obj, int r, int c) {
        if (readOnly) {
            return;
        }
        cells[r][c] = obj == null ? "" : obj.toString();
        fireTableCellUpdated(r, c);
    }

    @Override
    public boolean isCellEditable(int r, int c) {
        return !readOnly;
    }

    public void addColumn(int firstNewIndex, int addCount) {
        ensureMutable();
        if (addCount <= 0) {
            throw new IllegalArgumentException("addCount must be positive");
        }
        int noOfRow = getRowCount();
        int noOfColumn = getColumnCount();
        if (firstNewIndex < 0 || firstNewIndex > noOfColumn) {
            throw new IllegalArgumentException("Invalid column insertion index: " + firstNewIndex);
        }

        String[][] newCells = new String[noOfRow][noOfColumn + addCount];
        for (int i = 0; i < noOfRow; i++) {
            for (int j = 0; j < noOfColumn; j++) {
                int targetCol = (j >= firstNewIndex) ? j + addCount : j;
                newCells[i][targetCol] = cells[i][j];
            }
            for (int j = 0; j < addCount; j++) {
                newCells[i][firstNewIndex + j] = "";
            }
        }

        if (columnNames != null) {
            String[] newHeaders = new String[noOfColumn + addCount];
            for (int j = 0; j < noOfColumn; j++) {
                int targetCol = (j >= firstNewIndex) ? j + addCount : j;
                newHeaders[targetCol] = columnNames[j];
            }
            for (int j = 0; j < addCount; j++) {
                newHeaders[firstNewIndex + j] = super.getColumnName(firstNewIndex + j);
            }
            this.columnNames = newHeaders;
        }

        this.cells = newCells;
        fireTableStructureChanged();
    }

    public void addRowBefore(int idx, int count) {
        ensureMutable();
        if (count <= 0) {
            throw new IllegalArgumentException("count must be positive");
        }
        if (idx < 0 || idx >= getRowCount()) {
            throw new IllegalArgumentException("Invalid row index to insert before: " + idx);
        }
        addRow(idx, count);
    }

    public void addRowAfter(int idx, int count) {
        ensureMutable();
        if (count <= 0) {
            throw new IllegalArgumentException("count must be positive");
        }
        if (idx < 0 || idx >= getRowCount()) {
            throw new IllegalArgumentException("Invalid row index to insert after: " + idx);
        }
        addRow(idx + 1, count);
    }

    private void addRow(int beforeRow, int addCount) {
        int noRow = getRowCount();
        int noCol = getColumnCount();
        String[][] newCells = new String[noRow + addCount][noCol];

        for (int i = 0; i < noRow; i++) {
            int targetRow = (i >= beforeRow) ? (i + addCount) : i;
            System.arraycopy(cells[i], 0, newCells[targetRow], 0, noCol);
        }
        for (int j = 0; j < addCount; j++) {
            Arrays.fill(newCells[beforeRow + j], "");
        }

        this.cells = newCells;
        fireTableRowsInserted(beforeRow, beforeRow + addCount - 1);
    }

    public void removeRow(int firstDelIndex, int delCount) {
        ensureMutable();
        int noOfRow = getRowCount();
        int noOfColumn = getColumnCount();
        if (delCount <= 0 || firstDelIndex < 0 || firstDelIndex + delCount > noOfRow) {
            throw new IllegalArgumentException("Invalid row removal range");
        }

        String[][] newCells = new String[noOfRow - delCount][noOfColumn];
        for (int i = 0; i < newCells.length; i++) {
            int srcRow = (i >= firstDelIndex) ? i + delCount : i;
            System.arraycopy(cells[srcRow], 0, newCells[i], 0, noOfColumn);
        }

        this.cells = newCells;
        fireTableRowsDeleted(firstDelIndex, firstDelIndex + delCount - 1);
    }

    public void removeColumn(int firstDelIndex, int delCount) {
        ensureMutable();
        int noOfRow = getRowCount();
        int noOfColumn = getColumnCount();
        if (delCount <= 0 || firstDelIndex < 0 || firstDelIndex + delCount > noOfColumn) {
            throw new IllegalArgumentException("Invalid column removal range");
        }

        String[][] newCells = new String[noOfRow][noOfColumn - delCount];
        for (int i = 0; i < noOfRow; i++) {
            for (int j = 0; j < newCells[i].length; j++) {
                int srcCol = (j >= firstDelIndex) ? j + delCount : j;
                newCells[i][j] = cells[i][srcCol];
            }
        }

        if (columnNames != null) {
            String[] newHeaders = new String[noOfColumn - delCount];
            for (int j = 0; j < newHeaders.length; j++) {
                int srcCol = (j >= firstDelIndex) ? j + delCount : j;
                newHeaders[j] = columnNames[srcCol];
            }
            this.columnNames = newHeaders;
        }

        this.cells = newCells;
        fireTableStructureChanged();
    }

    public void clearCell(int topLeftRow, int topLeftColumn, int bottomRightRow, int bottomRightColumn) {
        ensureMutable();
        for (int i = topLeftRow; i <= bottomRightRow; i++) {
            for (int j = topLeftColumn; j <= bottomRightColumn; j++) {
                cells[i][j] = "";
            }
        }
        fireTableDataChanged();
    }

    public void setCells(Object[][] newCells) {
        ensureMutable();
        this.cells = newCells == null ? createBlankGrid(4, 4) : copyAsStrings(newCells);
        this.columnNames = null;
        fireTableStructureChanged();
    }

    public void replaceData(TabularData data) {
        Objects.requireNonNull(data, "data must not be null");
        this.cells = readOnly || data.rowCount() > 50_000 ? data.rawCells() : data.toCellArray();
        this.columnNames = data.columnNameArray();
        fireTableStructureChanged();
    }

    private void ensureMutable() {
        if (readOnly) {
            throw new UnsupportedOperationException("This table is read-only");
        }
    }

    private static String[][] copyAsStrings(Object[][] raw) {
        int rows = raw.length;
        int cols = 0;
        for (Object[] row : raw) {
            if (row != null && row.length > cols) {
                cols = row.length;
            }
        }
        String[][] result = new String[rows][cols];
        for (int r = 0; r < rows; r++) {
            Arrays.fill(result[r], "");
            if (raw[r] != null) {
                for (int c = 0; c < raw[r].length; c++) {
                    result[r][c] = raw[r][c] == null ? "" : raw[r][c].toString();
                }
            }
        }
        return result;
    }
}
