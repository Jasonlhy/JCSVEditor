package jcsveditor.view;

import javax.swing.JOptionPane;
import javax.swing.JTable;
import java.awt.Component;

/**
 * Encapsulates table editing operations with consistent validation, read-only checks,
 * and active SQL query result guards.
 */
final class TableOperations {
    private final ContentPanel contentPanel;

    TableOperations(ContentPanel contentPanel) {
        this.contentPanel = contentPanel;
    }

    void addLeftColumn() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        int firstSelected = ctx.table().getSelectedColumn();
        if (firstSelected == -1) {
            ctx.model().addColumn(0, 1);
        } else {
            int[] cols = ctx.table().getSelectedColumns();
            ctx.model().addColumn(firstSelected, cols.length);
        }
    }

    void addRightColumn() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        int firstSelected = ctx.table().getSelectedColumn();
        if (firstSelected == -1) {
            ctx.model().addColumn(ctx.table().getColumnCount(), 1);
        } else {
            int[] cols = ctx.table().getSelectedColumns();
            int insertIndex = cols[cols.length - 1] + 1;
            ctx.model().addColumn(insertIndex, cols.length);
        }
    }

    void addUpperRow() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        if (ctx.model().getRowCount() == 0) {
            ctx.model().setCells(CSVTableModel.createBlankGrid(1, Math.max(1, ctx.model().getColumnCount())));
            return;
        }
        int[] rows = ctx.table().getSelectedRows();
        int idx = rows.length > 0 ? ctx.table().convertRowIndexToModel(rows[0]) : 0;
        int count = rows.length > 0 ? rows.length : 1;
        ctx.model().addRowBefore(idx, count);
    }

    void addLowerRow() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        if (ctx.model().getRowCount() == 0) {
            ctx.model().setCells(CSVTableModel.createBlankGrid(1, Math.max(1, ctx.model().getColumnCount())));
            return;
        }
        int[] rows = ctx.table().getSelectedRows();
        int idx = rows.length > 0
                ? ctx.table().convertRowIndexToModel(rows[rows.length - 1])
                : ctx.model().getRowCount() - 1;
        int count = rows.length > 0 ? rows.length : 1;
        ctx.model().addRowAfter(idx, count);
    }

    void removeRow() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        int[] rows = ctx.table().getSelectedRows();
        if (rows.length == 0) {
            JOptionPane.showMessageDialog(contentPanel, "Please select at least one row to remove.");
            return;
        }
        if (rows.length >= ctx.model().getRowCount()) {
            JOptionPane.showMessageDialog(contentPanel, "Cannot remove all rows.");
            return;
        }
        int modelRow = ctx.table().convertRowIndexToModel(rows[0]);
        ctx.model().removeRow(modelRow, rows.length);
    }

    void removeColumn() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        int[] cols = ctx.table().getSelectedColumns();
        if (cols.length == 0) {
            JOptionPane.showMessageDialog(contentPanel, "Please select at least one column to remove.");
            return;
        }
        if (cols.length >= ctx.model().getColumnCount()) {
            JOptionPane.showMessageDialog(contentPanel, "Cannot remove all columns.");
            return;
        }
        ctx.model().removeColumn(cols[0], cols.length);
    }

    void clearCells() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        int[] rows = ctx.table().getSelectedRows();
        int[] cols = ctx.table().getSelectedColumns();
        if (rows.length == 0 || cols.length == 0) {
            JOptionPane.showMessageDialog(contentPanel, "Please select some cells to clear.");
            return;
        }
        for (int viewRow : rows) {
            int modelRow = ctx.table().convertRowIndexToModel(viewRow);
            for (int viewCol : cols) {
                int modelCol = ctx.table().convertColumnIndexToModel(viewCol);
                ctx.model().setValueAt("", modelRow, modelCol);
            }
        }
    }

    void resetCells() {
        EditableTable ctx = requireEditableTable();
        if (ctx == null) {
            return;
        }
        int[] dims = contentPanel.promptForGridDimensions();
        ctx.model().setCells(CSVTableModel.createBlankGrid(dims[0], dims[1]));
    }

    private EditableTable requireEditableTable() {
        TabularWorkspacePanel workspace = contentPanel.getSelectedWorkspace();
        if (workspace != null && workspace.isQueryResultActive()) {
            JOptionPane.showMessageDialog(
                    contentPanel,
                    "Editing is disabled while viewing a SQL query result. Click Reset in the query bar first.",
                    "Query Result View",
                    JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        if (workspace != null && workspace.isFastFilterActive()) {
            JOptionPane.showMessageDialog(
                    contentPanel,
                    "Editing is disabled while viewing a Fast Mode filtered view. Click Clear Filter first.",
                    "Filtered View",
                    JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        Component selected = contentPanel.getSelectedComponent();
        if (!(selected instanceof JTable table) || !(table.getModel() instanceof CSVTableModel model)) {
            JOptionPane.showMessageDialog(contentPanel, "This action is only available for tabular files.");
            return null;
        }
        if (model.isReadOnly()) {
            JOptionPane.showMessageDialog(
                    contentPanel,
                    "This file is read-only (e.g. Parquet). Use File -> Save As... or Export CSV to save as CSV.",
                    "Read-Only File",
                    JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        return new EditableTable(table, model);
    }

    private record EditableTable(JTable table, CSVTableModel model) {
    }
}
