package jcsveditor.view;

import jcsveditor.io.TableCopyFormatter;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;

/**
 * {@link JTable} for CSV and Apache Parquet grids featuring:
 * <ul>
 *   <li>Cell, rectangular block, and full-row selection</li>
 *   <li>{@code Ctrl+C} / {@code Cmd+C} copying (raw single-cell value or TSV block) and right-click Copy context menu</li>
 *   <li>Automatic <b>Fast Mode</b> (&gt; 50,000 rows, up to 3,000,000 rows) that disables rich highlighting and
 *       multi-line renderer overhead for smooth scrolling</li>
 * </ul>
 */
public final class CSVTable extends JTable {
    public static final int LARGE_DATASET_THRESHOLD = 50_000;
    private static final long LARGE_COPY_CELL_THRESHOLD = 200_000L;

    private final FastCellRenderer fastRenderer = new FastCellRenderer();
    private final RichCellRenderer richRenderer = new RichCellRenderer();
    private final JPopupMenu contextMenu;

    private boolean fastMode;

    public CSVTable(TableModel tableModel) {
        super(tableModel);

        this.fastMode = tableModel != null && tableModel.getRowCount() > LARGE_DATASET_THRESHOLD;

        setDefaultRenderer(String.class, fastMode ? fastRenderer : richRenderer);
        setDefaultEditor(String.class, new TextAreaEditor());

        setRowHeight(fastMode ? 24 : 30);
        setCellSelectionEnabled(true);
        setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        setDragEnabled(false);
        setShowGrid(true);

        // Sans-serif supports Unicode/UTF-8 glyphs reliably across platforms.
        setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        setAutoResizeMode(JTable.AUTO_RESIZE_OFF);

        // Clean Ctrl+C / Cmd+C clipboard export (raw single cell or TSV block)
        setTransferHandler(new GridCopyTransferHandler());

        // Right-click context menu for cell/row/column copying (works on both CSV and Parquet)
        this.contextMenu = buildContextMenu();
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowPopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowPopup(e);
            }

            private void maybeShowPopup(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                int row = rowAtPoint(e.getPoint());
                int col = columnAtPoint(e.getPoint());
                if (row >= 0 && col >= 0 && !isCellSelected(row, col)) {
                    changeSelection(row, col, false, false);
                }
                contextMenu.show(CSVTable.this, e.getX(), e.getY());
            }
        });
    }

    public boolean isFastMode() {
        return fastMode;
    }

    public void setFastMode(boolean fastMode) {
        if (this.fastMode == fastMode) {
            return;
        }
        this.fastMode = fastMode;
        setDefaultRenderer(String.class, fastMode ? fastRenderer : richRenderer);
        setRowHeight(fastMode ? 24 : 30);
        repaint();
    }

    @Override
    public void setModel(TableModel dataModel) {
        super.setModel(dataModel);
        if (fastRenderer != null && richRenderer != null && dataModel != null) {
            setFastMode(dataModel.getRowCount() > LARGE_DATASET_THRESHOLD);
        }
    }

    /**
     * Jumps directly to a 1-based row number, selects that row, and scrolls it into view.
     */
    public void scrollToRow(int oneBasedRow) {
        int totalRows = getRowCount();
        int totalCols = getColumnCount();
        if (totalRows <= 0 || totalCols <= 0) {
            return;
        }
        int targetRow = Math.max(0, Math.min(totalRows - 1, oneBasedRow - 1));
        int targetCol = Math.max(0, getSelectedColumn());
        setRowSelectionInterval(targetRow, targetRow);
        setColumnSelectionInterval(0, totalCols - 1);
        Rectangle rect = getCellRect(targetRow, targetCol, true);
        scrollRectToVisible(rect);
    }

    public void copySelectionToClipboard() {
        long cellCount = (long) getSelectedRowCount() * getSelectedColumnCount();
        if (!confirmLargeCopy(cellCount)) {
            return;
        }
        copyText(TableCopyFormatter.formatSelection(this));
    }

    public void copyCellToClipboard() {
        int row = getSelectedRow();
        int col = getSelectedColumn();
        if (row >= 0 && col >= 0) {
            copyText(TableCopyFormatter.formatCellFromView(this, row, col));
        }
    }

    public void copySelectedRowsTsv(boolean includeHeaders) {
        int[] rows = getSelectedRows();
        if (rows.length == 0 || !confirmLargeCopy((long) rows.length * getColumnCount())) {
            return;
        }
        copyText(TableCopyFormatter.formatRowsTsv(this, rows, includeHeaders));
    }

    public void copySelectedRowsCsv(boolean includeHeaders) {
        int[] rows = getSelectedRows();
        if (rows.length == 0 || !confirmLargeCopy((long) rows.length * getColumnCount())) {
            return;
        }
        copyText(TableCopyFormatter.formatRowsCsv(this, rows, includeHeaders));
    }

    public void copySelectedColumnToClipboard() {
        int col = getSelectedColumn();
        if (col < 0 || !confirmLargeCopy(getRowCount())) {
            return;
        }
        copyText(TableCopyFormatter.formatColumnValues(this, col));
    }

    public void selectEntireSelectedRows() {
        int[] rows = getSelectedRows();
        int cols = getColumnCount();
        if (rows.length == 0 || cols == 0) {
            return;
        }
        setColumnSelectionInterval(0, cols - 1);
    }

    private boolean confirmLargeCopy(long cellCount) {
        if (cellCount <= LARGE_COPY_CELL_THRESHOLD) {
            return true;
        }
        int choice = JOptionPane.showConfirmDialog(
                this,
                String.format("You are about to copy %,d cells to the clipboard. This may use significant memory.%nContinue?", cellCount),
                "Confirm Large Copy",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        return choice == JOptionPane.YES_OPTION;
    }

    private JPopupMenu buildContextMenu() {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem copyCell = new JMenuItem("Copy Cell Value");
        copyCell.addActionListener(e -> copyCellToClipboard());

        JMenuItem copySelection = new JMenuItem("Copy Selected Cells (TSV)");
        copySelection.addActionListener(e -> copySelectionToClipboard());

        JMenuItem copyRowTsv = new JMenuItem("Copy Row (TSV)");
        copyRowTsv.addActionListener(e -> copySelectedRowsTsv(false));

        JMenuItem copyRowCsv = new JMenuItem("Copy Row (CSV)");
        copyRowCsv.addActionListener(e -> copySelectedRowsCsv(false));

        JMenuItem copyRowCsvHeader = new JMenuItem("Copy Row with Headers (CSV)");
        copyRowCsvHeader.addActionListener(e -> copySelectedRowsCsv(true));

        JMenuItem copyColumn = new JMenuItem("Copy Column Values");
        copyColumn.addActionListener(e -> copySelectedColumnToClipboard());

        JMenuItem selectRow = new JMenuItem("Select Entire Row");
        selectRow.addActionListener(e -> selectEntireSelectedRows());

        JMenuItem selectAll = new JMenuItem("Select All");
        selectAll.addActionListener(e -> selectAll());

        menu.add(copyCell);
        menu.add(copySelection);
        menu.addSeparator();
        menu.add(copyRowTsv);
        menu.add(copyRowCsv);
        menu.add(copyRowCsvHeader);
        menu.add(copyColumn);
        menu.addSeparator();
        menu.add(selectRow);
        menu.add(selectAll);
        return menu;
    }

    private static void copyText(String text) {
        if (text == null) {
            return;
        }
        StringSelection selection = new StringSelection(text);
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(selection, null);
    }

    private static final class GridCopyTransferHandler extends TransferHandler {
        @Override
        public int getSourceActions(JComponent c) {
            return COPY;
        }

        @Override
        protected Transferable createTransferable(JComponent c) {
            if (c instanceof CSVTable csvTable) {
                long cellCount = (long) csvTable.getSelectedRowCount() * csvTable.getSelectedColumnCount();
                if (!csvTable.confirmLargeCopy(cellCount)) {
                    return null;
                }
                return new StringSelection(TableCopyFormatter.formatSelection(csvTable));
            }
            if (c instanceof JTable table) {
                return new StringSelection(TableCopyFormatter.formatSelection(table));
            }
            return null;
        }
    }

    private static final class TextAreaEditor extends DefaultCellEditor {
        private final JScrollPane scrollPane;
        private final JTextArea textArea;

        TextAreaEditor() {
            super(new JCheckBox());
            this.textArea = new JTextArea();
            this.textArea.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
            this.scrollPane = new JScrollPane(textArea);
        }

        @Override
        public Component getTableCellEditorComponent(
                JTable table, Object value, boolean isSelected, int row, int column) {
            textArea.setFont(table.getFont());
            textArea.setText(Objects.toString(value, ""));
            return scrollPane;
        }

        @Override
        public Object getCellEditorValue() {
            return textArea.getText();
        }
    }

    /**
     * Ultra-lightweight renderer for large datasets (&gt; 50,000 rows):
     * plain single-line JLabel with no syntax/null styling or JScrollPane overhead.
     */
    private static final class FastCellRenderer extends DefaultTableCellRenderer {
        FastCellRenderer() {
            setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            String text = Objects.toString(value, "");
            if (text.indexOf('\n') >= 0) {
                text = text.replace("\r\n", " ↵ ").replace('\n', '↵');
            }
            setText(text);
            return this;
        }
    }

    /**
     * Standard Data Wrangler renderer for datasets up to 50,000 rows:
     * uses lightweight JLabel for single-line cells (fast) and JTextArea only when a cell contains line breaks.
     */
    private static final class RichCellRenderer implements TableCellRenderer {
        private final DefaultTableCellRenderer singleLine = new DefaultTableCellRenderer();
        private final JScrollPane multiLineScroll = new JScrollPane();
        private final JTextArea multiLineArea = new JTextArea();

        RichCellRenderer() {
            singleLine.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
            multiLineArea.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            multiLineScroll.getViewport().add(multiLineArea);
            multiLineScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            multiLineScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            multiLineScroll.setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            String text = Objects.toString(value, "");
            boolean isReadOnly = table.getModel() instanceof CSVTableModel model && model.isReadOnly();
            boolean showNullPlaceholder = isReadOnly && text.isEmpty();

            if (!showNullPlaceholder && text.indexOf('\n') >= 0) {
                applyColors(table, multiLineScroll, multiLineArea, isSelected, row, false);
                multiLineArea.setFont(table.getFont());
                multiLineArea.setText(text);
                multiLineArea.setCaretPosition(0);
                return multiLineScroll;
            }

            singleLine.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            applyColors(table, singleLine, singleLine, isSelected, row, showNullPlaceholder);
            singleLine.setFont(showNullPlaceholder
                    ? table.getFont().deriveFont(Font.ITALIC)
                    : table.getFont());
            singleLine.setText(showNullPlaceholder ? "null" : text);
            return singleLine;
        }

        private static void applyColors(
                JTable table, Component outer, Component inner, boolean isSelected, int row, boolean muted) {
            if (isSelected) {
                outer.setForeground(table.getSelectionForeground());
                outer.setBackground(table.getSelectionBackground());
                inner.setForeground(table.getSelectionForeground());
                inner.setBackground(table.getSelectionBackground());
            } else {
                Color bg = table.getBackground();
                if (row % 2 == 1) {
                    Color alt = UIManager.getColor("Table.alternateRowColor");
                    if (alt != null) {
                        bg = alt;
                    } else if (bg != null) {
                        bg = subtleStripe(bg);
                    }
                }
                outer.setBackground(bg);
                inner.setBackground(bg);
                Color fg = muted ? UIManager.getColor("Label.disabledForeground") : table.getForeground();
                if (fg == null) {
                    fg = Color.GRAY;
                }
                outer.setForeground(fg);
                inner.setForeground(fg);
            }
        }

        private static Color subtleStripe(Color base) {
            int delta = (base.getRed() + base.getGreen() + base.getBlue()) / 3 > 128 ? -7 : 8;
            return new Color(
                    clamp(base.getRed() + delta),
                    clamp(base.getGreen() + delta),
                    clamp(base.getBlue() + delta));
        }

        private static int clamp(int v) {
            return Math.max(0, Math.min(255, v));
        }
    }
}
