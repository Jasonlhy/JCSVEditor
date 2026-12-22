package jcsveditor.view;

import jcsveditor.model.ColumnSchema;
import jcsveditor.query.SqlCompletionEngine;
import jcsveditor.query.SqlCompletionEngine.CompletionContext;
import jcsveditor.query.SqlCompletionEngine.CompletionItem;
import jcsveditor.query.SqlCompletionEngine.Kind;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Collapsible SQL query bar supporting full ANSI SQL {@code SELECT} queries against {@code data},
 * bare {@code WHERE} filter expressions, {@code Ctrl+Enter} execution, and interactive
 * field-name / table / SQL keyword autocompletion ({@code Ctrl+Space} or as you type).
 */
public final class QueryBarPanel extends JPanel {
    private static final Color ERROR_COLOR = new Color(200, 60, 60);
    private static final Color OK_COLOR = new Color(46, 150, 100);

    private final JTextArea queryArea;
    private final JLabel statusLabel;
    private final JComboBox<String> presetsBox;

    private final JPopupMenu completionPopup;
    private final DefaultListModel<CompletionItem> completionListModel;
    private final JList<CompletionItem> completionList;

    private List<ColumnSchema> columnSchemas = List.of();
    private String tableAlias;
    private CompletionContext activeCompletion;
    private boolean updatingPresets = false;
    private boolean applyingCompletion = false;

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
                "Enter a SQL query against 'data' or a bare WHERE filter. Press Ctrl+Space for field autocomplete, Ctrl+Enter to run.");

        // Autocomplete popup setup
        this.completionListModel = new DefaultListModel<>();
        this.completionList = new JList<>(completionListModel);
        this.completionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.completionList.setCellRenderer(new CompletionCellRenderer());
        this.completionList.setFocusable(false);
        this.completionList.setVisibleRowCount(8);

        this.completionList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int idx = completionList.locationToIndex(e.getPoint());
                if (idx >= 0) {
                    completionList.setSelectedIndex(idx);
                    acceptSelectedCompletion();
                }
            }
        });

        JScrollPane popupScroll = new JScrollPane(completionList);
        popupScroll.setBorder(BorderFactory.createEmptyBorder());
        popupScroll.setPreferredSize(new Dimension(320, 180));

        this.completionPopup = new JPopupMenu();
        this.completionPopup.setFocusable(false);
        this.completionPopup.setBorder(BorderFactory.createLineBorder(new Color(140, 140, 140)));
        this.completionPopup.add(popupScroll);

        // Key bindings for Run (Ctrl+Enter) and Autocomplete (Ctrl+Space)
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke runShortcut = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, mask);
        queryArea.getInputMap(JComponent.WHEN_FOCUSED).put(runShortcut, "runSqlQuery");
        queryArea.getActionMap().put("runSqlQuery", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                hideCompletionPopup();
                onRunQuery.accept(queryArea.getText());
            }
        });

        KeyStroke completeShortcut = KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, KeyEvent.CTRL_DOWN_MASK);
        queryArea.getInputMap(JComponent.WHEN_FOCUSED).put(completeShortcut, "triggerSqlComplete");
        queryArea.getActionMap().put("triggerSqlComplete", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                triggerCompletion(true);
            }
        });

        // Handle Up/Down/Tab/Enter/Escape while completion popup is visible
        queryArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (!completionPopup.isVisible()) {
                    return;
                }
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_DOWN) {
                    moveSelection(1);
                    e.consume();
                } else if (code == KeyEvent.VK_UP) {
                    moveSelection(-1);
                    e.consume();
                } else if (code == KeyEvent.VK_TAB || (code == KeyEvent.VK_ENTER && !e.isControlDown() && !e.isMetaDown())) {
                    acceptSelectedCompletion();
                    e.consume();
                } else if (code == KeyEvent.VK_ESCAPE) {
                    hideCompletionPopup();
                    e.consume();
                }
            }
        });

        queryArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                if (!applyingCompletion) {
                    SwingUtilities.invokeLater(() -> triggerCompletion(false));
                }
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                if (!applyingCompletion && completionPopup.isVisible()) {
                    SwingUtilities.invokeLater(() -> triggerCompletion(false));
                }
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                // Plain text area; no style updates.
            }
        });

        queryArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                hideCompletionPopup();
            }
        });

        JButton runBtn = new JButton("Run Query");
        runBtn.setToolTipText("Execute SQL query (Ctrl+Enter)");
        runBtn.addActionListener(e -> {
            hideCompletionPopup();
            onRunQuery.accept(queryArea.getText());
        });

        JButton resetBtn = new JButton("Reset");
        resetBtn.setToolTipText("Restore full original table");
        resetBtn.addActionListener(e -> {
            hideCompletionPopup();
            onReset.run();
        });

        JButton exportBtn = new JButton("Export CSV");
        exportBtn.setToolTipText("Export current table / query result to CSV");
        exportBtn.addActionListener(e -> onExportCsv.run());

        this.presetsBox = new JComboBox<>();
        this.presetsBox.setPrototypeDisplayValue("Templates…    ");
        this.presetsBox.setPreferredSize(new Dimension(125, 26));
        this.presetsBox.setToolTipText("Insert a sample SQL query");
        this.presetsBox.addActionListener(e -> {
            if (updatingPresets) {
                return;
            }
            int idx = presetsBox.getSelectedIndex();
            if (idx > 0) {
                String sql = (String) presetsBox.getSelectedItem();
                if (sql != null) {
                    applyingCompletion = true;
                    try {
                        queryArea.setText(sql);
                    } finally {
                        applyingCompletion = false;
                    }
                    hideCompletionPopup();
                    queryArea.requestFocusInWindow();
                }
                presetsBox.setSelectedIndex(0);
            }
        });

        this.statusLabel = new JLabel("Table: data  (Ctrl+Space: autocomplete · Ctrl+Enter: run)");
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
        applyingCompletion = true;
        try {
            queryArea.setText(sql);
        } finally {
            applyingCompletion = false;
        }
        hideCompletionPopup();
    }

    public JTextArea getQueryArea() {
        return queryArea;
    }

    /**
     * Updates available column schemas and table alias for both SQL templates and live field autocompletion.
     */
    public void setCompletionContext(List<ColumnSchema> schemas, String tableAlias) {
        this.columnSchemas = schemas != null ? List.copyOf(schemas) : List.of();
        this.tableAlias = tableAlias;

        List<String> colNames = new ArrayList<>(this.columnSchemas.size());
        for (ColumnSchema s : this.columnSchemas) {
            colNames.add(s.name());
        }
        updatePresets(colNames, tableAlias);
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

    /**
     * Opens or refreshes the autocompletion popup at the current caret position.
     *
     * @param explicitTrigger {@code true} when invoked via Ctrl+Space; {@code false} when auto-triggered while typing
     */
    public void triggerCompletion(boolean explicitTrigger) {
        if (!queryArea.isShowing()) {
            return;
        }
        int caret = queryArea.getCaretPosition();
        CompletionContext ctx = SqlCompletionEngine.suggest(
                queryArea.getText(), caret, columnSchemas, tableAlias, explicitTrigger);

        if (ctx.isEmpty()) {
            hideCompletionPopup();
            return;
        }

        // On passive typing (not Ctrl+Space and popup not already visible), auto-open only when
        // at least one field/table name matches so plain SQL prose isn't interrupted unnecessarily.
        if (!explicitTrigger && !completionPopup.isVisible()) {
            boolean hasFieldOrTableMatch = ctx.items().stream()
                    .anyMatch(it -> it.kind() == Kind.COLUMN || it.kind() == Kind.TABLE);
            if (!hasFieldOrTableMatch) {
                hideCompletionPopup();
                return;
            }
        }

        activeCompletion = ctx;
        completionListModel.clear();
        for (CompletionItem item : ctx.items()) {
            completionListModel.addElement(item);
        }
        completionList.setSelectedIndex(0);
        completionList.ensureIndexIsVisible(0);

        int visibleRows = Math.min(8, ctx.items().size());
        int popupHeight = Math.max(32, visibleRows * 24 + 8);
        completionPopup.setPopupSize(new Dimension(340, popupHeight));

        try {
            Rectangle2D rect = queryArea.modelToView2D(caret);
            int x = rect != null ? (int) rect.getX() : 8;
            int y = rect != null ? (int) (rect.getY() + rect.getHeight()) + 2 : queryArea.getHeight();
            completionPopup.show(queryArea, x, y);
        } catch (BadLocationException ex) {
            completionPopup.show(queryArea, 8, queryArea.getHeight());
        }
    }

    public boolean isCompletionPopupVisible() {
        return completionPopup.isVisible();
    }

    public void hideCompletionPopup() {
        completionPopup.setVisible(false);
        activeCompletion = null;
    }

    public void acceptSelectedCompletion() {
        if (!completionPopup.isVisible() || activeCompletion == null) {
            return;
        }
        CompletionItem selected = completionList.getSelectedValue();
        if (selected == null) {
            hideCompletionPopup();
            return;
        }

        applyingCompletion = true;
        try {
            queryArea.replaceRange(selected.insertText(), activeCompletion.replaceStart(), activeCompletion.replaceEnd());
            queryArea.setCaretPosition(activeCompletion.replaceStart() + selected.insertText().length());
        } finally {
            applyingCompletion = false;
        }
        hideCompletionPopup();
        queryArea.requestFocusInWindow();
    }

    private void moveSelection(int delta) {
        int size = completionListModel.getSize();
        if (size == 0) {
            return;
        }
        int next = (completionList.getSelectedIndex() + delta + size) % size;
        completionList.setSelectedIndex(next);
        completionList.ensureIndexIsVisible(next);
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

    private static final class CompletionCellRenderer extends JPanel implements ListCellRenderer<CompletionItem> {
        private static final Color COL_COLOR = new Color(59, 130, 214);
        private static final Color TBL_COLOR = new Color(46, 160, 120);
        private static final Color FN_COLOR = new Color(156, 100, 210);
        private static final Color KW_COLOR = new Color(130, 130, 140);

        private final JLabel badgeLabel = new JLabel();
        private final JLabel nameLabel = new JLabel();
        private final JLabel detailLabel = new JLabel();

        CompletionCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 8));
            setOpaque(true);

            badgeLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
            badgeLabel.setPreferredSize(new Dimension(30, 16));
            nameLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
            detailLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));

            add(badgeLabel, BorderLayout.WEST);
            add(nameLabel, BorderLayout.CENTER);
            add(detailLabel, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends CompletionItem> list,
                CompletionItem value,
                int index,
                boolean isSelected,
                boolean cellHasFocus) {

            badgeLabel.setText(value.kind().badge());
            nameLabel.setText(value.label());
            detailLabel.setText(value.detail());

            if (isSelected) {
                setBackground(list.getSelectionBackground());
                badgeLabel.setForeground(list.getSelectionForeground());
                nameLabel.setForeground(list.getSelectionForeground());
                detailLabel.setForeground(list.getSelectionForeground());
            } else {
                setBackground(list.getBackground());
                badgeLabel.setForeground(switch (value.kind()) {
                    case COLUMN -> COL_COLOR;
                    case TABLE -> TBL_COLOR;
                    case FUNCTION -> FN_COLOR;
                    case KEYWORD -> KW_COLOR;
                });
                nameLabel.setForeground(list.getForeground());
                Color muted = UIManager.getColor("Label.disabledForeground");
                detailLabel.setForeground(muted != null ? muted : Color.GRAY);
            }
            return this;
        }
    }
}
