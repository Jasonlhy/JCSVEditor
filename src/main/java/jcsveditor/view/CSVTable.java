package jcsveditor.view;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JCheckBox;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.util.Objects;

/**
 * {@link JTable} configured for Data Wrangler-style multi-line raw text rendering,
 * subtle alternating row shading, muted null/empty indicators, and raw cell editing.
 */
public final class CSVTable extends JTable {

    public CSVTable(TableModel tableModel) {
        super(tableModel);

        setDefaultRenderer(String.class, new TextAreaRenderer());
        setDefaultEditor(String.class, new TextAreaEditor());

        setRowHeight(30);
        setRowSelectionAllowed(true);
        setColumnSelectionAllowed(false);
        setDragEnabled(false);
        setShowGrid(true);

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

    private static final class TextAreaRenderer extends JScrollPane implements TableCellRenderer {
        private final JTextArea textArea;

        TextAreaRenderer() {
            this.textArea = new JTextArea();
            this.textArea.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            getViewport().add(textArea);
            setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            String text = Objects.toString(value, "");
            boolean isReadOnly = table.getModel() instanceof CSVTableModel model && model.isReadOnly();
            boolean showNullPlaceholder = isReadOnly && text.isEmpty();

            if (isSelected) {
                setForeground(table.getSelectionForeground());
                setBackground(table.getSelectionBackground());
                textArea.setForeground(table.getSelectionForeground());
                textArea.setBackground(table.getSelectionBackground());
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
                setBackground(bg);
                textArea.setBackground(bg);
                Color fg = showNullPlaceholder
                        ? UIManager.getColor("Label.disabledForeground")
                        : table.getForeground();
                if (fg == null) {
                    fg = Color.GRAY;
                }
                setForeground(fg);
                textArea.setForeground(fg);
            }

            textArea.setFont(showNullPlaceholder
                    ? table.getFont().deriveFont(Font.ITALIC)
                    : table.getFont());
            textArea.setText(showNullPlaceholder ? "null" : text);
            textArea.setCaretPosition(0);
            return this;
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
