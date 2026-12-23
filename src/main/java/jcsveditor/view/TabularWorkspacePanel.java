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
import javax.swing.JCheckBox;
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
 *   <li>Instant search & filter strip (press Enter in Fast Mode for &gt; 50,000 rows) + CSV "First Row is Header" toggle</li>
 *   <li>Collapsible ANSI SQL {@link QueryBarPanel} with live field-name autocompletion</li>
 *   <li>{@link CSVTable} with {@link WranglerHeaderRenderer}, {@link RowNumberHeader}, cell/row copying, and Fast Mode for up to 3,000,000 rows</li>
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
    private final JCheckBox firstRowHeaderCheckBox;

    private TabularData sourceData;
    private ParquetMetadataInfo parquetMetadata;
    private List<ColumnSchema> sourceSchemas;
    private boolean queryResultActive = false;
    private boolean fastFilterActive = false;
    private boolean updatingHeaderCheckbox = false;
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

        installSorterIfSmall(sourceModel, sourceSchemas);

        this.rowNumberHeader = new RowNumberHeader(table);

        JScrollPane tableScroll = new JScrollPane(
                table,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableScroll.setRowHeaderView(rowNumberHeader);

        this.inspectorPanel = new InspectorPanel();
        this.inspectorPanel.setOnColumnSelected(this::focusColumnInTable);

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

        sourceModel.addTableModelListener(e -> {
            if (!queryResultActive && !fastFilterActive && !updatingHeaderCheckbox) {
                refreshProfilesAndCounts();
            }
        });

        this.queryBarPanel = new QueryBarPanel(
                this::runSqlQuery,
                this::resetQuery,
                onExportCsv != null ? onExportCsv : () -> {});

        this.searchField = new JTextField(18);
        this.searchField.setToolTipText(isLargeModel(sourceModel)
                ? "Fast Mode (>50k rows): type filter text and press Enter to filter"
                : "Quick filter rows across all columns (case-insensitive)");
        this.searchField.addActionListener(e -> applyQuickFilter(true));
        this.searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                if (!isLargeModel(sourceModel)) {
                    applyQuickFilter(false);
                }
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                if (!isLargeModel(sourceModel) || searchField.getText().isEmpty()) {
                    applyQuickFilter(false);
                }
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                if (!isLargeModel(sourceModel)) {
                    applyQuickFilter(false);
                }
            }
        });

        this.countBadge = new JLabel();
        this.countBadge.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));

        boolean isParquet = document.type() == DocumentType.PARQUET;

        this.firstRowHeaderCheckBox = new JCheckBox("First Row is Header", sourceModel.hasExplicitColumnNames());
        this.firstRowHeaderCheckBox.setToolTipText("Treat the first row of this CSV as column names");
        this.firstRowHeaderCheckBox.setVisible(!isParquet);
        this.firstRowHeaderCheckBox.addActionListener(e -> toggleFirstRowHeader(firstRowHeaderCheckBox.isSelected()));

        this.queryToggle = new JToggleButton("SQL Query", isParquet);
        this.queryToggle.setToolTipText("Show or hide the SQL query bar");
        this.queryToggle.addActionListener(e -> setQueryBarVisible(queryToggle.isSelected()));

        this.inspectorToggle = new JToggleButton("Inspector", isParquet);
        this.inspectorToggle.setToolTipText("Show or hide the Data Wrangler Inspector (Summary, Schema, Metadata)");
        this.inspectorToggle.addActionListener(e -> setInspectorVisible(inspectorToggle.isSelected()));

        JButton clearFilterBtn = new JButton("Clear Filter");
        clearFilterBtn.addActionListener(e -> {
            searchField.setText("");
            if (fastFilterActive) {
                restoreSourceAfterFastFilter();
            }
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
        if (!isParquet) {
            leftQuick.add(firstRowHeaderCheckBox);
        }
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

        queryBarPanel.setVisible(isParquet);
        inspectorPanel.setVisible(isParquet);
        if (!isParquet) {
            mainSplitPane.setDividerSize(0);
        }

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

    public boolean isFastFilterActive() {
        return fastFilterActive;
    }

    public boolean isTruncated() {
        return sourceData.isTruncated();
    }

    public boolean isFirstRowHeader() {
        return sourceModel.hasExplicitColumnNames();
    }

    public void setFirstRowHeader(boolean useFirstRowAsHeader) {
        if (document.type() == DocumentType.PARQUET) {
            return;
        }
        firstRowHeaderCheckBox.setSelected(useFirstRowAsHeader);
        toggleFirstRowHeader(useFirstRowAsHeader);
    }

    private void toggleFirstRowHeader(boolean useFirstRowAsHeader) {
        if (document.type() == DocumentType.PARQUET || queryResultActive || fastFilterActive) {
            firstRowHeaderCheckBox.setSelected(sourceModel.hasExplicitColumnNames());
            return;
        }
        updatingHeaderCheckbox = true;
        try {
            if (useFirstRowAsHeader && !sourceModel.hasExplicitColumnNames()) {
                sourceModel.promoteFirstRowToHeader();
            } else if (!useFirstRowAsHeader && sourceModel.hasExplicitColumnNames()) {
                sourceModel.demoteHeaderToFirstRow();
            }
        } finally {
            updatingHeaderCheckbox = false;
        }
        sourceSchemas = List.of();
        installSorterIfSmall(sourceModel, sourceSchemas);
        refreshProfilesAndCounts();
        ContentPanel.resizeColumnWidths(table);
        onStateChanged.run();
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
            fastFilterActive = false;
            table.setModel(queryModel);
            installSorterIfSmall(queryModel, result.data().columnSchemas());
            rowNumberHeader.syncWithMainTable(table);
            ContentPanel.resizeColumnWidths(table);
            applyQuickFilter(false);

            DatasetProfile queryProfile = DataProfiler.profile(result.data());
            headerRenderer.setDatasetProfile(queryProfile);
            headerRenderer.setInspectedColumnModelIndex(queryProfile.columnCount() > 0 ? 0 : -1);
            inspectorPanel.updateProfile(queryProfile);
            table.getTableHeader().repaint();

            queryBarPanel.showSuccess(String.format(
                    Locale.ROOT, "%,d row(s) returned in %d ms  (Query Result — Reset to restore full table)",
                    result.rowCount(), result.elapsedMillis()));
            updateCountBadge();
            onStateChanged.run();
        } catch (QueryException ex) {
            queryBarPanel.showError(ex.getMessage());
        }
    }

    public void resetQuery() {
        if (!queryResultActive && !fastFilterActive) {
            queryBarPanel.showInfo("Showing full dataset (Table: data"
                    + (tableAlias != null && !tableAlias.equalsIgnoreCase("data") ? " / " + tableAlias : "") + ")");
            return;
        }
        queryResultActive = false;
        fastFilterActive = false;
        table.setModel(sourceModel);
        installSorterIfSmall(sourceModel, sourceSchemas);
        rowNumberHeader.syncWithMainTable(table);
        ContentPanel.resizeColumnWidths(table);
        applyQuickFilter(false);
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
        this.fastFilterActive = false;

        updatingHeaderCheckbox = true;
        try {
            sourceModel.replaceData(refreshed);
            firstRowHeaderCheckBox.setSelected(sourceModel.hasExplicitColumnNames());
        } finally {
            updatingHeaderCheckbox = false;
        }

        table.setModel(sourceModel);
        installSorterIfSmall(sourceModel, sourceSchemas);
        rowNumberHeader.syncWithMainTable(table);
        ContentPanel.resizeColumnWidths(table);
        applyQuickFilter(false);
        populateMetadataAndTemplates();
        refreshProfilesAndCounts();
        onStateChanged.run();
    }

    private TabularData snapshotSourceData() {
        if (document.type() == DocumentType.PARQUET) {
            return sourceData;
        }
        int cols = sourceModel.getColumnCount();
        List<String> names = new ArrayList<>(cols);
        for (int c = 0; c < cols; c++) {
            names.add(sourceModel.getColumnName(c));
        }
        String[][] cells = sourceModel.getCells();
        return TabularData.ofOwned(
                names, cells, cols, sourceModel.hasExplicitColumnNames(),
                sourceSchemas, parquetMetadata, sourceData.isTruncated(), cells.length);
    }

    private void populateMetadataAndTemplates() {
        queryBarPanel.setCompletionContext(sourceSchemas, tableAlias);
        queryBarPanel.showInfo("Table: data"
                + (tableAlias != null && !tableAlias.equalsIgnoreCase("data") ? " (or " + tableAlias + ")" : "")
                + "  —  Ctrl+Space: autocomplete · Ctrl+Enter: run");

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
            queryBarPanel.setCompletionContext(sourceSchemas, tableAlias);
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

    private static boolean isLargeModel(CSVTableModel model) {
        return model.getRowCount() > CSVTable.LARGE_DATASET_THRESHOLD;
    }

    private void installSorterIfSmall(CSVTableModel model, List<ColumnSchema> schemas) {
        if (isLargeModel(model)) {
            // Avoid 1M-row TableRowSorter overhead on EDT; users filter via Enter or SQL Query.
            table.setRowSorter(null);
            return;
        }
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
    private void applyQuickFilter(boolean explicitEnter) {
        String query = searchField.getText();
        if (table.getRowSorter() instanceof TableRowSorter<?> rawSorter) {
            TableRowSorter<CSVTableModel> sorter = (TableRowSorter<CSVTableModel>) rawSorter;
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
            return;
        }

        // Fast Mode (> 50k rows): filter directly on Enter or restore when cleared
        if (query == null || query.isBlank()) {
            if (fastFilterActive) {
                restoreSourceAfterFastFilter();
            }
            return;
        }
        if (!explicitEnter) {
            return;
        }

        CSVTableModel baseModel = queryResultActive ? getDisplayedModel() : sourceModel;
        String needle = query.toLowerCase(Locale.ROOT);
        String[][] src = baseModel.getCells();
        int cols = baseModel.getColumnCount();
        List<String[]> matched = new ArrayList<>();
        for (String[] row : src) {
            for (int c = 0; c < row.length; c++) {
                String val = row[c];
                if (val != null && val.toLowerCase(Locale.ROOT).contains(needle)) {
                    matched.add(row);
                    break;
                }
            }
        }
        List<String> headers = new ArrayList<>(cols);
        for (int c = 0; c < cols; c++) {
            headers.add(baseModel.getColumnName(c));
        }
        TabularData filteredData = TabularData.ofOwned(
                headers, matched.toArray(String[][]::new), cols,
                baseModel.hasExplicitColumnNames(), sourceSchemas, null, false, matched.size());
        CSVTableModel filteredModel = new CSVTableModel(filteredData, true);
        fastFilterActive = true;
        table.setModel(filteredModel);
        installSorterIfSmall(filteredModel, sourceSchemas);
        rowNumberHeader.syncWithMainTable(table);
        updateCountBadge();
        onStateChanged.run();
    }

    private void restoreSourceAfterFastFilter() {
        fastFilterActive = false;
        if (!queryResultActive) {
            table.setModel(sourceModel);
            installSorterIfSmall(sourceModel, sourceSchemas);
            rowNumberHeader.syncWithMainTable(table);
            updateCountBadge();
            onStateChanged.run();
        }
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
        int totalRows = fastFilterActive ? sourceModel.getRowCount() : table.getModel().getRowCount();
        int cols = table.getColumnCount();
        StringBuilder prefix = new StringBuilder();
        if (queryResultActive) {
            prefix.append("[Query] ");
        } else if (table.isFastMode()) {
            prefix.append("[Fast Mode] ");
        }
        String suffix = sourceData.isTruncated() && !queryResultActive
                ? String.format(Locale.ROOT, " (capped at %,d of %,d)", sourceData.rowCount(), sourceData.totalRowCount())
                : "";
        if (visibleRows == totalRows) {
            countBadge.setText(String.format(Locale.ROOT, "%s%,d rows · %d cols%s", prefix, totalRows, cols, suffix));
        } else {
            countBadge.setText(String.format(Locale.ROOT, "%sShowing %,d of %,d rows · %d cols%s",
                    prefix, visibleRows, totalRows, cols, suffix));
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
            return 1;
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
