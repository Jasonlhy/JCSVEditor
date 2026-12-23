package jcsveditor.io;

import javax.swing.JTable;
import javax.swing.table.TableModel;
import java.util.Objects;

/**
 * Formats selected cells, full rows, or columns from a {@link JTable} / {@link TableModel}
 * into clipboard-ready plain text, TSV (spreadsheet-compatible), or RFC 4180 CSV.
 */
public final class TableCopyFormatter {
    private static final String LINE_SEP = System.lineSeparator();

    private TableCopyFormatter() {
    }

    /**
     * Formats the exact raw value of a single cell (no extra quotes or trailing newline).
     */
    public static String formatSingleCell(TableModel model, int modelRow, int modelCol) {
        if (modelRow < 0 || modelRow >= model.getRowCount() || modelCol < 0 || modelCol >= model.getColumnCount()) {
            return "";
        }
        return Objects.toString(model.getValueAt(modelRow, modelCol), "");
    }

    /**
     * Formats the currently selected cells in a {@link JTable}:
     * <ul>
     *   <li>Single cell selected -> exact raw cell value</li>
     *   <li>Multiple cells selected -> TSV grid suitable for pasting into Excel / Google Sheets / text editors</li>
     * </ul>
     */
    public static String formatSelection(JTable table) {
        int[] viewRows = table.getSelectedRows();
        int[] viewCols = table.getSelectedColumns();
        if (viewRows.length == 0 || viewCols.length == 0) {
            return "";
        }
        if (viewRows.length == 1 && viewCols.length == 1) {
            return formatCellFromView(table, viewRows[0], viewCols[0]);
        }
        return formatCellBlockTsv(table, viewRows, viewCols);
    }

    public static String formatCellFromView(JTable table, int viewRow, int viewCol) {
        if (viewRow < 0 || viewRow >= table.getRowCount() || viewCol < 0 || viewCol >= table.getColumnCount()) {
            return "";
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        int modelCol = table.convertColumnIndexToModel(viewCol);
        return formatSingleCell(table.getModel(), modelRow, modelCol);
    }

    public static String formatCellBlockTsv(JTable table, int[] viewRows, int[] viewCols) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < viewRows.length; r++) {
            if (r > 0) {
                sb.append(LINE_SEP);
            }
            for (int c = 0; c < viewCols.length; c++) {
                if (c > 0) {
                    sb.append('\t');
                }
                sb.append(escapeTsvCell(formatCellFromView(table, viewRows[r], viewCols[c])));
            }
        }
        return sb.toString();
    }

    public static String formatRowsTsv(JTable table, int[] viewRows, boolean includeHeaders) {
        int colCount = table.getColumnCount();
        if (viewRows.length == 0 || colCount == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        boolean firstLine = true;
        if (includeHeaders) {
            for (int c = 0; c < colCount; c++) {
                if (c > 0) {
                    sb.append('\t');
                }
                sb.append(escapeTsvCell(table.getColumnName(c)));
            }
            firstLine = false;
        }
        for (int viewRow : viewRows) {
            if (!firstLine) {
                sb.append(LINE_SEP);
            }
            for (int c = 0; c < colCount; c++) {
                if (c > 0) {
                    sb.append('\t');
                }
                sb.append(escapeTsvCell(formatCellFromView(table, viewRow, c)));
            }
            firstLine = false;
        }
        return sb.toString();
    }

    public static String formatRowsCsv(JTable table, int[] viewRows, boolean includeHeaders) {
        int colCount = table.getColumnCount();
        if (viewRows.length == 0 || colCount == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        boolean firstLine = true;
        if (includeHeaders) {
            for (int c = 0; c < colCount; c++) {
                if (c > 0) {
                    sb.append(',');
                }
                sb.append(CsvFileIO.escapeCell(table.getColumnName(c)));
            }
            firstLine = false;
        }
        for (int viewRow : viewRows) {
            if (!firstLine) {
                sb.append(LINE_SEP);
            }
            for (int c = 0; c < colCount; c++) {
                if (c > 0) {
                    sb.append(',');
                }
                sb.append(CsvFileIO.escapeCell(formatCellFromView(table, viewRow, c)));
            }
            firstLine = false;
        }
        return sb.toString();
    }

    public static String formatColumnValues(JTable table, int viewCol) {
        if (viewCol < 0 || viewCol >= table.getColumnCount()) {
            return "";
        }
        int rowCount = table.getRowCount();
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < rowCount; r++) {
            if (r > 0) {
                sb.append(LINE_SEP);
            }
            sb.append(formatCellFromView(table, r, viewCol));
        }
        return sb.toString();
    }

    private static String escapeTsvCell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean needsQuote = value.indexOf('\t') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        if (!needsQuote) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
