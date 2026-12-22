package jcsveditor.view;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JCheckBox;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableModel;
import java.awt.Component;
import java.awt.Font;
import java.util.Objects;

/**
 * {@link JTable} configured for multi-line raw text rendering and editing of CSV and Parquet cells.
 */
public final class CSVTable extends JTable {

    public CSVTable(TableModel tableModel) {
        super(tableModel);

        setDefaultRenderer(String.class, new TextAreaRenderer());
        setDefaultEditor(String.class, new TextAreaEditor());

        setRowHeight(36);
        setRowSelectionAllowed(true);
        setColumnSelectionAllowed(false);
        setDragEnabled(false);

        // Sans-serif supports Unicode/UTF-8 glyphs reliably across platforms.
        setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
    }

    private static final class TextAreaEditor extends DefaultCellEditor {
        private final JScrollPane scrollPane;
        private final JTextArea textArea;

        TextAreaEditor() {
            super(new JCheckBox());
            this.textArea = new JTextArea();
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

    private static final class TextAreaRenderer extends JScrollPane implements TableCellRenderer {
        private final JTextArea textArea;

        TextAreaRenderer() {
            this.textArea = new JTextArea();
            getViewport().add(textArea);
            setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            if (isSelected) {
                setForeground(table.getSelectionForeground());
                setBackground(table.getSelectionBackground());
                textArea.setForeground(table.getSelectionForeground());
                textArea.setBackground(table.getSelectionBackground());
            } else {
                setForeground(table.getForeground());
                setBackground(table.getBackground());
                textArea.setForeground(table.getForeground());
                textArea.setBackground(table.getBackground());
            }

            textArea.setFont(table.getFont());
            textArea.setText(Objects.toString(value, ""));
            textArea.setCaretPosition(0);
            return this;
        }
    }
}
