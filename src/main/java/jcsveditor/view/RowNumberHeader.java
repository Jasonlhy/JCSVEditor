package jcsveditor.view;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.event.TableModelEvent;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * 1-based row index gutter displayed alongside tabular views (Data Wrangler / spreadsheet style).
 * Clicking or dragging row numbers selects full rows across all columns so users can easily copy rows.
 */
public final class RowNumberHeader extends JTable {
    private int dragAnchorRow = -1;

    public RowNumberHeader(JTable mainTable) {
        super(new RowNumberModel(mainTable));

        setFocusable(false);
        setAutoCreateColumnsFromModel(false);
        setSelectionModel(mainTable.getSelectionModel());
        setRowHeight(mainTable.getRowHeight());
        setShowGrid(true);
        setIntercellSpacing(new Dimension(0, 1));
        setRowSelectionAllowed(false);
        setColumnSelectionAllowed(false);
        setCellSelectionEnabled(false);

        getColumnModel().getColumn(0).setResizable(false);
        getColumnModel().getColumn(0).setPreferredWidth(48);
        getColumnModel().getColumn(0).setCellRenderer(new RowNumberRenderer());

        setPreferredScrollableViewportSize(new Dimension(48, 0));

        // Clicking or dragging row numbers selects the entire row(s) across all columns in the main grid
        MouseAdapter rowSelectHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = rowAtPoint(e.getPoint());
                if (row < 0 || mainTable.getColumnCount() == 0) {
                    return;
                }
                if (e.isShiftDown() && dragAnchorRow >= 0 && dragAnchorRow < mainTable.getRowCount()) {
                    mainTable.setRowSelectionInterval(dragAnchorRow, row);
                } else {
                    dragAnchorRow = row;
                    mainTable.setRowSelectionInterval(row, row);
                }
                mainTable.setColumnSelectionInterval(0, mainTable.getColumnCount() - 1);
                mainTable.requestFocusInWindow();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                int row = rowAtPoint(e.getPoint());
                if (row < 0 || dragAnchorRow < 0 || mainTable.getColumnCount() == 0) {
                    return;
                }
                mainTable.setRowSelectionInterval(dragAnchorRow, row);
                mainTable.setColumnSelectionInterval(0, mainTable.getColumnCount() - 1);
            }
        };
        addMouseListener(rowSelectHandler);
        addMouseMotionListener(rowSelectHandler);

        mainTable.getModel().addTableModelListener(this::onMainTableChanged);
        mainTable.addPropertyChangeListener("rowHeight", e -> setRowHeight(mainTable.getRowHeight()));
        mainTable.addPropertyChangeListener("model", e -> {
            setModel(new RowNumberModel(mainTable));
            mainTable.getModel().addTableModelListener(this::onMainTableChanged);
            updateWidth(mainTable);
        });
        if (mainTable.getRowSorter() != null) {
            mainTable.getRowSorter().addRowSorterListener(e -> {
                ((AbstractTableModel) getModel()).fireTableDataChanged();
                updateWidth(mainTable);
            });
        }
        updateWidth(mainTable);
    }

    public void syncWithMainTable(JTable mainTable) {
        setRowHeight(mainTable.getRowHeight());
        ((AbstractTableModel) getModel()).fireTableDataChanged();
        updateWidth(mainTable);
    }

    private void onMainTableChanged(TableModelEvent e) {
        ((AbstractTableModel) getModel()).fireTableDataChanged();
    }

    private void updateWidth(JTable mainTable) {
        int digits = Math.max(2, String.valueOf(Math.max(1, mainTable.getRowCount())).length());
        int width = Math.max(46, digits * 9 + 20);
        getColumnModel().getColumn(0).setPreferredWidth(width);
        setPreferredScrollableViewportSize(new Dimension(width, 0));
    }

    private static final class RowNumberModel extends AbstractTableModel {
        private final JTable mainTable;

        RowNumberModel(JTable mainTable) {
            this.mainTable = mainTable;
        }

        @Override
        public int getRowCount() {
            return mainTable.getRowCount();
        }

        @Override
        public int getColumnCount() {
            return 1;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            return rowIndex + 1;
        }
    }

    private static final class RowNumberRenderer extends DefaultTableCellRenderer {
        RowNumberRenderer() {
            setHorizontalAlignment(SwingConstants.RIGHT);
            setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, false, false, row, column);
            label.setText(value + " ");
            label.setBackground(UIManager.getColor("TableHeader.background"));
            label.setForeground(UIManager.getColor("Label.disabledForeground"));
            return label;
        }
    }
}
