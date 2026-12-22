package jcsveditor.view;

import jcsveditor.analytics.DataProfiler;
import jcsveditor.analytics.DatasetProfile;
import jcsveditor.model.ColumnSchema;
import jcsveditor.model.DocumentType;
import jcsveditor.model.OpenDocument;
import jcsveditor.model.ParquetMetadataInfo;
import jcsveditor.model.TabularData;
import jcsveditor.query.QueryException;
import jcsveditor.query.QueryResult;
import jcsveditor.query.TabularQueryEngine;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.RowFilter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * VS Code Data Wrangler-style workspace panel for tabular documents (CSV and Apache Parquet).
 * Combines:
 * <ul>
 *   <li>Instant search & filter strip with row/column metrics</li>
 *   <li>Collapsible ANSI SQL {@link QueryBarPanel}</li>
 *   <li>{@link CSVTable} with {@link WranglerHeaderRenderer}, {@link RowNumberHeader}, and smart sorting</li>
 *   <li>Collapsible right-hand {@link InspectorPanel} (Summary profiles, Schema, Parquet Metadata)</li>
 * </ul>
 */
public final class TabularWorkspacePanel extends JPanel {
    private static final int DEFAULT_INSPECTOR_WIDTH = 340;

    private final OpenDocument document;
    private final String tableAlias;
    private final CSVTableModel sourceModel;
    private final CSVTable table;
    private final RowNumberHeader rowNumberHeader;
    private final WranglerHeaderRenderer headerRenderer;
    private final InspectorPanel inspectorPanel;
    private final QueryBarPanel queryBarPanel;
    private final JSplitPane mainSplitPane;
    private final JTextField searchField;
    private final JLabel countBadge;
    private final JToggleButton queryToggle;
    private final JToggleButton inspectorToggle;

    private TabularData sourceData;
    private ParquetMetadataInfo parquetMetadata;
    private List<ColumnSchema> sourceSchemas;
    private boolean queryResultActive = false;
    private Runnable onStateChanged = () -> {};

    public TabularWorkspacePanel(OpenDocument document, TabularData initialData, CSVTableModel sharedSourceModel, Runnable onExportCsv) {
        this.document = Objects.requireNonNull(document, "document must not be null");
        this.sourceData = Objects.requireNonNull(initialData, "initialData must not be null");
        this.sourceModel = Objects.requireNonNull(sharedSourceModel, "sharedSourceModel must not be null");
        this.parquetMetadata = initialData.parquetMetadata();
        this.sourceSchemas = DataProfiler.inferSchemas(initialData);
        this.tableAlias = TabularQueryEngine.sanitizeTableAlias(document.fileName());

        setLayout(new BorderLayout());

        this.headerRenderer = new WranglerHeaderRenderer();
        this.table = new CSVTable(sourceModel);
        this.table.getTableHeader().setDefaultRenderer(headerRenderer);
        this.table.getTableHeader().setReorderingAllowed(false);

        installSorter(sourceModel, sourceSchemas);

        this.rowNumberHeader = new RowNumberHeader(table);

        JScrollPane tableScroll = new JScrollPane(
                table,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableScroll.setRowHeaderView(rowNumberHeader);

        this.inspectorPanel = new InspectorPanel();
        this.inspectorPanel.setOnColumnSelected(this::focusColumnInTable);

        // Sync table column clicks (header or cell) with Inspector column profile
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int viewCol = table.columnAtPoint(e.getPoint());
                if (viewCol >= 0) {
                    selectInspectedColumn(table.convertColumnIndexToModel(viewCol));
                }
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int viewCol = table.columnAtPoint(e.getPoint());
                if (viewCol >= 0) {
                    selectInspectedColumn(table.convertColumnIndexToModel(viewCol));
                }
            }
        });

        // Re-profile when user edits the underlying CSV model
        sourceModel.addTableModelListener(e -> {
            if (!queryResultActive) {
                refreshProfilesAndCounts();
            }
        });

        // Query bar
        this.queryBarPanel = new QueryBarPanel(
                this::runSqlQuery,
                this::resetQuery,
                onExportCsv != null ? onExportCsv : () -> {});

        // Top quick-filter strip
        this.searchField = new JTextField(20);
        this.searchField.setToolTipText("Quick filter rows across all columns (case-insensitive)");
        this.searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyQuickFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyQuickFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyQuickFilter();
            }
        });

        this.countBadge = new JLabel();
        this.countBadge.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));

        boolean isParquet = document.type() == DocumentType.PARQUET;

        this.queryToggle = new JToggleButton("SQL Query", isParquet);
        this.queryToggle.setToolTipText("Show or hide the SQL query bar");
        this.queryToggle.addActionListener(e -> setQueryBarVisible(queryToggle.isSelected()));

        this.inspectorToggle = new JToggleButton("Inspector", isParquet);
        this.inspectorToggle.setToolTipText("Show or hide the Data Wrangler Inspector (Summary, Schema, Metadata)");
        this.inspectorToggle.addActionListener(e -> setInspectorVisible(inspectorToggle.isSelected()));

        JButton clearFilterBtn = new JButton("Clear Filter");
        clearFilterBtn.addActionListener(e -> {
            searchField.setText("");
            if (table.getRowSorter() != null) {
                table.getRowSorter().setSortKeys(null);
            }
            updateCountBadge();
        });

        JPanel quickBar = new JPanel(new BorderLayout(8, 0));
        quickBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Color.LIGHT_GRAY),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));

        JPanel leftQuick = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftQuick.add(new JLabel("Filter:"));
        leftQuick.add(searchField);
        leftQuick.add(clearFilterBtn);
        leftQuick.add(countBadge);

        JPanel rightQuick = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        if (isParquet) {
            JButton schemaQuickBtn = new JButton("Schema");
            schemaQuickBtn.setToolTipText("Inspect Parquet schema");
            schemaQuickBtn.addActionListener(e -> openInspectorTabSchema());

            JButton metadataQuickBtn = new JButton("Metadata");
            metadataQuickBtn.setToolTipText("Inspect Parquet file metadata & row groups");
            metadataQuickBtn.addActionListener(e -> openInspectorTabMetadata());

            rightQuick.add(schemaQuickBtn);
            rightQuick.add(metadataQuickBtn);
        }
        rightQuick.add(queryToggle);
        rightQuick.add(inspectorToggle);

        quickBar.add(leftQuick, BorderLayout.WEST);
        quickBar.add(rightQuick, BorderLayout.EAST);

        JPanel northContainer = new JPanel(new BorderLayout());
        northContainer.add(quickBar, BorderLayout.NORTH);
        northContainer.add(queryBarPanel, BorderLayout.CENTER);

        this.mainSplitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tableScroll, inspectorPanel);
        this.mainSplitPane.setResizeWeight(1.0);
        this.mainSplitPane.setOneTouchExpandable(true);

        add(northContainer, BorderLayout.NORTH);
        add(mainSplitPane, BorderLayout.CENTER);

        // Apply initial visibility defaults
        queryBarPanel.setVisible(isParquet);
        inspectorPanel.setVisible(isParquet);
        if (!isParquet) {
            mainSplitPane.setDividerSize(0);
        }

        // Populate profiles, schema, metadata, and SQL templates
        populateMetadataAndTemplates();
        refreshProfilesAndCounts();
        ContentPanel.resizeColumnWidths(table);
    }

    public void setOnStateChanged(Runnable listener) {
        this.onStateChanged = listener != null ? listener : () -> {};
    }

    public CSVTable getTable() {
        return table;
    }

    public CSVTableModel getDisplayedModel() {
        return (CSVTableModel) table.getModel();
    }

    public CSVTableModel getSourceModel() {
        return sourceModel;
    }

    public InspectorPanel getInspectorPanel() {
        return inspectorPanel;
    }

    public QueryBarPanel getQueryBarPanel() {
        return queryBarPanel;
    }

    public boolean isQueryResultActive() {
        return queryResultActive;
    }

    public boolean isQueryBarVisible() {
        return queryBarPanel.isVisible();
    }

    public void setQueryBarVisible(boolean visible) {
        queryBarPanel.setVisible(visible);
        queryToggle.setSelected(visible);
        revalidate();
        repaint();
    }

    public boolean isInspectorVisible() {
        return inspectorPanel.isVisible();
    }

    public void setInspectorVisible(boolean visible) {
        inspectorPanel.setVisible(visible);
        inspectorToggle.setSelected(visible);
        if (visible) {
            mainSplitPane.setDividerSize(8);
            int width = mainSplitPane.getWidth();
            if (width > DEFAULT_INSPECTOR_WIDTH + 100) {
                mainSplitPane.setDividerLocation(width - DEFAULT_INSPECTOR_WIDTH);
            }
        } else {
            mainSplitPane.setDividerSize(0);
        }
        revalidate();
        repaint();
    }

    public void openInspectorTabSummary() {
        setInspectorVisible(true);
        inspectorPanel.selectSummaryTab();
    }

    public void openInspectorTabSchema() {
        setInspectorVisible(true);
        inspectorPanel.selectSchemaTab();
    }

    public void openInspectorTabMetadata() {
        setInspectorVisible(true);
        inspectorPanel.selectMetadataTab();
    }

    public void runSqlQuery(String sql) {
        try {
            TabularData currentSource = snapshotSourceData();
            QueryResult result = TabularQueryEngine.execute(currentSource, sql, tableAlias);
            CSVTableModel queryModel = new CSVTableModel(result.data(), true);
            queryResultActive = true;
            table.setModel(queryModel);
            installSorter(queryModel, result.data().columnSchemas());
            rowNumberHeader.syncWithMainTable(table);
            ContentPanel.resizeColumnWidths(table);
            applyQuickFilter();

            DatasetProfile queryProfile = DataProfiler.profile(result.data());
            headerRenderer.setDatasetProfile(queryProfile);
            headerRenderer.setInspectedColumnModelIndex(queryProfile.columnCount() > 0 ? 0 : -1);
            inspectorPanel.updateProfile(queryProfile);
            table.getTableHeader().repaint();

            queryBarPanel.showSuccess(String.format(
                    Locale.ROOT, "%d row(s) returned in %d ms  (Query Result — Reset to restore full table)",
                    result.rowCount(), result.elapsedMillis()));
            updateCountBadge();
            onStateChanged.run();
        } catch (QueryException ex) {
            queryBarPanel.showError(ex.getMessage());
        }
    }

    public void resetQuery() {
        if (!queryResultActive) {
            queryBarPanel.showInfo("Showing full dataset (Table: data"
                    + (tableAlias != null && !tableAlias.equalsIgnoreCase("data") ? " / " + tableAlias : "") + ")");
            return;
        }
        queryResultActive = false;
        table.setModel(sourceModel);
        installSorter(sourceModel, sourceSchemas);
        rowNumberHeader.syncWithMainTable(table);
        ContentPanel.resizeColumnWidths(table);
        applyQuickFilter();
        refreshProfilesAndCounts();
        queryBarPanel.showInfo("Restored full dataset (Table: data"
                + (tableAlias != null && !tableAlias.equalsIgnoreCase("data") ? " / " + tableAlias : "") + ")");
        onStateChanged.run();
    }

    public void refreshData(TabularData refreshed) {
        this.sourceData = Objects.requireNonNull(refreshed, "refreshed must not be null");
        this.parquetMetadata = refreshed.parquetMetadata();
        this.sourceSchemas = DataProfiler.inferSchemas(refreshed);
        this.queryResultActive = false;

        sourceModel.replaceData(refreshed);
        table.setModel(sourceModel);
        installSorter(sourceModel, sourceSchemas);
        rowNumberHeader.syncWithMainTable(table);
        ContentPanel.resizeColumnWidths(table);
        applyQuickFilter();
        populateMetadataAndTemplates();
        refreshProfilesAndCounts();
        onStateChanged.run();
    }

    private TabularData snapshotSourceData() {
        if (document.type() == DocumentType.PARQUET) {
            return sourceData;
        }
        int rows = sourceModel.getRowCount();
        int cols = sourceModel.getColumnCount();
        List<String> names = new ArrayList<>(cols);
        for (int c = 0; c < cols; c++) {
            names.add(sourceModel.getColumnName(c));
        }
        List<List<String>> rowList = new ArrayList<>(rows);
        for (int r = 0; r < rows; r++) {
            List<String> row = new ArrayList<>(cols);
            for (int c = 0; c < cols; c++) {
                Object val = sourceModel.getValueAt(r, c);
                row.add(val == null ? "" : val.toString());
            }
            rowList.add(row);
        }
        return new TabularData(names, rowList, sourceModel.hasExplicitColumnNames(), sourceSchemas, parquetMetadata);
    }

    private void populateMetadataAndTemplates() {
        List<String> colNames = new ArrayList<>(sourceModel.getColumnCount());
        for (int c = 0; c < sourceModel.getColumnCount(); c++) {
            colNames.add(sourceModel.getColumnName(c));
        }
        queryBarPanel.updatePresets(colNames, tableAlias);
        queryBarPanel.showInfo("Table: data"
                + (tableAlias != null && !tableAlias.equalsIgnoreCase("data") ? " (or " + tableAlias + ")" : "")
                + "  —  Ctrl+Enter to run");

        inspectorPanel.updateSchemaAndMetadata(
                document.type(),
                sourceSchemas,
                parquetMetadata,
                sourceModel.getRowCount(),
                sourceModel.getColumnCount(),
                document.charset().name());
    }

    private void refreshProfilesAndCounts() {
        DatasetProfile profile = DataProfiler.profile(sourceModel, sourceSchemas);
        if (document.type() != DocumentType.PARQUET) {
            List<ColumnSchema> inferred = new ArrayList<>(profile.columns().size());
            for (var col : profile.columns()) {
                inferred.add(ColumnSchema.inferred(col.columnName(), col.dataType()));
            }
            sourceSchemas = List.copyOf(inferred);
            inspectorPanel.updateSchemaAndMetadata(
                    document.type(),
                    sourceSchemas,
                    null,
                    sourceModel.getRowCount(),
                    sourceModel.getColumnCount(),
                    document.charset().name());
        }
        headerRenderer.setDatasetProfile(profile);
        if (profile.columnCount() > 0) {
            headerRenderer.setInspectedColumnModelIndex(0);
        }
        inspectorPanel.updateProfile(profile);
        table.getTableHeader().repaint();
        rowNumberHeader.syncWithMainTable(table);
        updateCountBadge();
    }

    private void installSorter(CSVTableModel model, List<ColumnSchema> schemas) {
        TableRowSorter<CSVTableModel> sorter = new TableRowSorter<>(model);
        for (int c = 0; c < model.getColumnCount(); c++) {
            String type = (schemas != null && c < schemas.size()) ? schemas.get(c).displayType() : "TEXT";
            if (isNumericType(type)) {
                sorter.setComparator(c, NUMERIC_STRING_COMPARATOR);
            } else {
                sorter.setComparator(c, String.CASE_INSENSITIVE_ORDER);
            }
        }
        sorter.addRowSorterListener(e -> {
            rowNumberHeader.syncWithMainTable(table);
            table.getTableHeader().repaint();
            updateCountBadge();
        });
        table.setRowSorter(sorter);
    }

    @SuppressWarnings("unchecked")
    private void applyQuickFilter() {
        if (!(table.getRowSorter() instanceof TableRowSorter<?> rawSorter)) {
            return;
        }
        TableRowSorter<CSVTableModel> sorter = (TableRowSorter<CSVTableModel>) rawSorter;
        String query = searchField.getText();
        if (query == null || query.isBlank()) {
            sorter.setRowFilter(null);
        } else {
            String needle = query.toLowerCase(Locale.ROOT);
            sorter.setRowFilter(new RowFilter<CSVTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends CSVTableModel, ? extends Integer> entry) {
                    int cols = entry.getValueCount();
                    for (int c = 0; c < cols; c++) {
                        String val = entry.getStringValue(c);
                        if (val != null && val.toLowerCase(Locale.ROOT).contains(needle)) {
                            return true;
                        }
                    }
                    return false;
                }
            });
        }
        rowNumberHeader.syncWithMainTable(table);
        updateCountBadge();
    }

    private void selectInspectedColumn(int modelCol) {
        headerRenderer.setInspectedColumnModelIndex(modelCol);
        table.getTableHeader().repaint();
        inspectorPanel.selectColumn(modelCol);
    }

    private void focusColumnInTable(int modelCol) {
        headerRenderer.setInspectedColumnModelIndex(modelCol);
        table.getTableHeader().repaint();
        int viewCol = table.convertColumnIndexToView(modelCol);
        if (viewCol >= 0) {
            Rectangle rect = table.getCellRect(0, viewCol, true);
            table.scrollRectToVisible(rect);
        }
    }

    private void updateCountBadge() {
        int visibleRows = table.getRowCount();
        int totalRows = table.getModel().getRowCount();
        int cols = table.getColumnCount();
        String prefix = queryResultActive ? "[Query] " : "";
        if (visibleRows == totalRows) {
            countBadge.setText(String.format(Locale.ROOT, "%s%d rows · %d cols", prefix, totalRows, cols));
        } else {
            countBadge.setText(String.format(Locale.ROOT, "%sShowing %d of %d rows · %d cols", prefix, visibleRows, totalRows, cols));
        }
    }

    private static boolean isNumericType(String type) {
        if (type == null) {
            return false;
        }
        String upper = type.toUpperCase(Locale.ROOT);
        return upper.startsWith("INT") || upper.startsWith("UINT")
                || upper.equals("FLOAT") || upper.equals("DOUBLE")
                || upper.startsWith("DECIMAL") || upper.equals("INTEGER");
    }

    private static final Comparator<Object> NUMERIC_STRING_COMPARATOR = (a, b) -> {
        String sa = a == null ? "" : a.toString().trim();
        String sb = b == null ? "" : b.toString().trim();
        if (sa.isEmpty() && sb.isEmpty()) {
            return 0;
        }
        if (sa.isEmpty()) {
            return 1; // Blanks sort last
        }
        if (sb.isEmpty()) {
            return -1;
        }
        try {
            return Double.compare(Double.parseDouble(sa), Double.parseDouble(sb));
        } catch (NumberFormatException ex) {
            return sa.compareToIgnoreCase(sb);
        }
    };
}
