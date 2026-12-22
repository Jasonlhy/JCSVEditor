package jcsveditor.view;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.function.Consumer;

/**
 * Collapsible SQL query bar supporting full ANSI SQL {@code SELECT} queries against {@code data}
 * as well as bare {@code WHERE} filter expressions (with {@code Ctrl+Enter} execution).
 */
public final class QueryBarPanel extends JPanel {
    private static final Color ERROR_COLOR = new Color(200, 60, 60);
    private static final Color OK_COLOR = new Color(46, 150, 100);

    private final JTextArea queryArea;
    private final JLabel statusLabel;
    private final JComboBox<String> presetsBox;

    private boolean updatingPresets = false;

    public QueryBarPanel(Consumer<String> onRunQuery, Runnable onReset, Runnable onExportCsv) {
        setLayout(new BorderLayout(6, 4));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Color.LIGHT_GRAY),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

        this.queryArea = new JTextArea(2, 60);
        this.queryArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        this.queryArea.setLineWrap(true);
        this.queryArea.setWrapStyleWord(true);
        this.queryArea.setText("SELECT * FROM data LIMIT 100");
        this.queryArea.setToolTipText(
                "Enter a SQL query against 'data' (e.g. SELECT * FROM data WHERE ...) or a bare filter predicate. Press Ctrl+Enter to run.");

        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke runShortcut = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, mask);
        queryArea.getInputMap(JComponent.WHEN_FOCUSED).put(runShortcut, "runSqlQuery");
        queryArea.getActionMap().put("runSqlQuery", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onRunQuery.accept(queryArea.getText());
            }
        });

        JButton runBtn = new JButton("Run Query");
        runBtn.setToolTipText("Execute SQL query (Ctrl+Enter)");
        runBtn.addActionListener(e -> onRunQuery.accept(queryArea.getText()));

        JButton resetBtn = new JButton("Reset");
        resetBtn.setToolTipText("Restore full original table");
        resetBtn.addActionListener(e -> onReset.run());

        JButton exportBtn = new JButton("Export CSV");
        exportBtn.setToolTipText("Export current table / query result to CSV");
        exportBtn.addActionListener(e -> onExportCsv.run());

        this.presetsBox = new JComboBox<>();
        this.presetsBox.setToolTipText("Insert a sample SQL query");
        this.presetsBox.addActionListener(e -> {
            if (updatingPresets) {
                return;
            }
            int idx = presetsBox.getSelectedIndex();
            if (idx > 0) {
                String sql = (String) presetsBox.getSelectedItem();
                if (sql != null) {
                    queryArea.setText(sql);
                    queryArea.requestFocusInWindow();
                }
                presetsBox.setSelectedIndex(0);
            }
        });

        this.statusLabel = new JLabel("Table: data  (Ctrl+Enter to run)");
        this.statusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));

        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        JLabel title = new JLabel("SQL Query:");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        topRow.add(title, BorderLayout.WEST);
        topRow.add(statusLabel, BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        controls.add(presetsBox);
        controls.add(runBtn);
        controls.add(resetBtn);
        controls.add(exportBtn);
        topRow.add(controls, BorderLayout.EAST);

        add(topRow, BorderLayout.NORTH);
        add(new JScrollPane(queryArea), BorderLayout.CENTER);
    }

    public String getQueryText() {
        return queryArea.getText();
    }

    public void setQueryText(String sql) {
        queryArea.setText(sql);
    }

    public void updatePresets(List<String> columnNames, String tableAlias) {
        updatingPresets = true;
        try {
            presetsBox.removeAllItems();
            presetsBox.addItem("Templates…");
            String table = (tableAlias != null && !tableAlias.isBlank()) ? tableAlias : "data";
            presetsBox.addItem("SELECT * FROM " + table + " LIMIT 100");
            presetsBox.addItem("SELECT COUNT(*) AS total_rows FROM " + table);
            if (!columnNames.isEmpty()) {
                String firstCol = quoteIfNeeded(columnNames.get(0));
                presetsBox.addItem("SELECT " + firstCol + ", COUNT(*) AS cnt FROM " + table
                        + " GROUP BY " + firstCol + " ORDER BY cnt DESC LIMIT 20");
                presetsBox.addItem("SELECT * FROM " + table + " WHERE " + firstCol + " IS NOT NULL");
            }
            if (columnNames.size() >= 2) {
                String secondCol = quoteIfNeeded(columnNames.get(1));
                presetsBox.addItem("SELECT * FROM " + table + " ORDER BY " + secondCol + " DESC LIMIT 50");
            }
        } finally {
            updatingPresets = false;
        }
    }

    public void showSuccess(String message) {
        statusLabel.setForeground(OK_COLOR);
        statusLabel.setText(message);
    }

    public void showError(String message) {
        statusLabel.setForeground(ERROR_COLOR);
        statusLabel.setText("Error: " + message);
    }

    public void showInfo(String message) {
        statusLabel.setForeground(null);
        statusLabel.setText(message);
    }

    private static String quoteIfNeeded(String name) {
        return name.matches("[A-Za-z_][A-Za-z0-9_]*") ? name : '"' + name.replace("\"", "\"\"") + '"';
    }
}
