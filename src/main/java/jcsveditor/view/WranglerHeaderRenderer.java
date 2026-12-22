package jcsveditor.view;

import jcsveditor.analytics.ColumnProfile;
import jcsveditor.analytics.DatasetProfile;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.UIManager;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.util.List;

/**
 * VS Code Data Wrangler-style table header renderer displaying:
 * <ul>
 *   <li>Column name + sort direction indicator</li>
 *   <li>Data type badge + distinct / missing micro-summary</li>
 *   <li>Thin color-coded completeness bar (valid vs. missing proportion)</li>
 * </ul>
 */
public final class WranglerHeaderRenderer extends JPanel implements TableCellRenderer {
    private static final Color VALID_BAR_COLOR = new Color(46, 160, 120);
    private static final Color MISSING_BAR_COLOR = new Color(214, 96, 77);
    private static final Color TYPE_ACCENT_COLOR = new Color(59, 130, 214);

    private final JLabel nameLabel;
    private final JLabel metaLabel;
    private final FillBar fillBar;

    private DatasetProfile datasetProfile;
    private int inspectedColumnModelIndex = -1;

    public WranglerHeaderRenderer() {
        setLayout(new BorderLayout(0, 2));
        setOpaque(true);

        this.nameLabel = new JLabel();
        this.nameLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));

        this.metaLabel = new JLabel();
        this.metaLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));

        this.fillBar = new FillBar();

        JPanel textPanel = new JPanel(new BorderLayout(0, 1));
        textPanel.setOpaque(false);
        textPanel.setBorder(BorderFactory.createEmptyBorder(4, 6, 3, 6));
        textPanel.add(nameLabel, BorderLayout.NORTH);
        textPanel.add(metaLabel, BorderLayout.SOUTH);

        add(textPanel, BorderLayout.CENTER);
        add(fillBar, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(120, 44));
    }

    public void setDatasetProfile(DatasetProfile profile) {
        this.datasetProfile = profile;
    }

    public void setInspectedColumnModelIndex(int modelIndex) {
        this.inspectedColumnModelIndex = modelIndex;
    }

    @Override
    public Component getTableCellRendererComponent(
            JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
        int modelCol = table.convertColumnIndexToModel(column);
        String colTitle = value == null ? "" : value.toString();

        String sortArrow = resolveSortIndicator(table, modelCol);
        nameLabel.setText(sortArrow.isEmpty() ? colTitle : colTitle + " " + sortArrow);

        Color headerBg = UIManager.getColor("TableHeader.background");
        Color headerFg = UIManager.getColor("TableHeader.foreground");
        Color borderColor = UIManager.getColor("Component.borderColor");
        if (borderColor == null) {
            borderColor = Color.LIGHT_GRAY;
        }
        setBackground(headerBg);
        nameLabel.setForeground(headerFg);

        boolean activeColumn = modelCol == inspectedColumnModelIndex;
        setBorder(BorderFactory.createMatteBorder(
                activeColumn ? 2 : 0, 0, 1, 1,
                activeColumn ? TYPE_ACCENT_COLOR : borderColor));

        ColumnProfile colProfile = datasetProfile != null ? datasetProfile.columnAt(modelCol) : null;
        if (colProfile != null) {
            String summary = colProfile.missingCount() > 0
                    ? colProfile.dataType() + " · " + colProfile.missingCount() + " missing"
                    : colProfile.dataType() + " · " + colProfile.distinctCount() + " distinct";
            metaLabel.setText(summary);
            metaLabel.setForeground(colProfile.missingCount() > 0 ? MISSING_BAR_COLOR : TYPE_ACCENT_COLOR);
            fillBar.setFillRatio(colProfile.fillRatio());
        } else {
            metaLabel.setText("TEXT");
            metaLabel.setForeground(TYPE_ACCENT_COLOR);
            fillBar.setFillRatio(1.0);
        }

        return this;
    }

    private static String resolveSortIndicator(JTable table, int modelCol) {
        RowSorter<?> sorter = table.getRowSorter();
        if (sorter == null) {
            return "";
        }
        List<? extends RowSorter.SortKey> keys = sorter.getSortKeys();
        for (RowSorter.SortKey key : keys) {
            if (key.getColumn() == modelCol) {
                if (key.getSortOrder() == SortOrder.ASCENDING) {
                    return "▲";
                }
                if (key.getSortOrder() == SortOrder.DESCENDING) {
                    return "▼";
                }
            }
        }
        return "";
    }

    private static final class FillBar extends JPanel {
        private double fillRatio = 1.0;

        FillBar() {
            setPreferredSize(new Dimension(10, 4));
            setOpaque(false);
        }

        void setFillRatio(double ratio) {
            this.fillRatio = Math.max(0.0, Math.min(1.0, ratio));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int w = getWidth();
            int h = getHeight();
            int validWidth = (int) Math.round(w * fillRatio);
            g.setColor(VALID_BAR_COLOR);
            g.fillRect(0, 0, validWidth, h);
            if (validWidth < w) {
                g.setColor(MISSING_BAR_COLOR);
                g.fillRect(validWidth, 0, w - validWidth, h);
            }
        }
    }
}
