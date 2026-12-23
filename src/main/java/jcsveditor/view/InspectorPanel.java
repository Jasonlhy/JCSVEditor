package jcsveditor.view;

import jcsveditor.analytics.ColumnProfile;
import jcsveditor.analytics.DatasetProfile;
import jcsveditor.model.ColumnSchema;
import jcsveditor.model.DocumentType;
import jcsveditor.model.ParquetMetadataInfo;
import jcsveditor.model.RowGroupInfo;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * VS Code Data Wrangler-style right-hand inspector providing three tabs:
 * <ul>
 *   <li><b>Summary</b>: dataset stats, column selector, missing/distinct metrics, numeric stats & distribution chart</li>
 *   <li><b>Schema</b>: structured column schema table + raw Parquet schema definition</li>
 *   <li><b>Metadata</b>: Parquet file metadata, key-value metadata pairs, and row-group breakdown</li>
 * </ul>
 */
public final class InspectorPanel extends JPanel {
    private static final int TAB_SUMMARY = 0;
    private static final int TAB_SCHEMA = 1;
    private static final int TAB_METADATA = 2;

    private final JTabbedPane tabs;

    // Summary tab components
    private final JLabel datasetStatsLabel;
    private final DefaultListModel<String> columnListModel;
    private final JList<String> columnList;
    private final JLabel selectedColHeader;
    private final JProgressBar fillRateBar;
    private final JTextArea metricsArea;
    private final DistributionChartPanel chartPanel;

    // Schema tab components
    private final DefaultTableModel schemaTableModel;
    private final JTextArea rawSchemaArea;

    // Metadata tab components
    private final DefaultTableModel fileMetaTableModel;
    private final DefaultTableModel kvMetaTableModel;
    private final DefaultTableModel rowGroupTableModel;

    private DatasetProfile currentProfile;
    private boolean updatingSelection = false;
    private IntConsumer onColumnSelected = idx -> {};

    public InspectorPanel() {
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(340, 400));

        this.tabs = new JTabbedPane(JTabbedPane.TOP);

        // --- Summary Tab ---
        this.datasetStatsLabel = new JLabel("No dataset loaded");
        this.datasetStatsLabel.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        this.datasetStatsLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));

        this.columnListModel = new DefaultListModel<>();
        this.columnList = new JList<>(columnListModel);
        this.columnList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.columnList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !updatingSelection) {
                int idx = columnList.getSelectedIndex();
                if (idx >= 0) {
                    showColumnProfile(idx);
                    onColumnSelected.accept(idx);
                }
            }
        });

        this.selectedColHeader = new JLabel("Select a column");
        this.selectedColHeader.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));

        this.fillRateBar = new JProgressBar(0, 100);
        this.fillRateBar.setStringPainted(true);

        this.metricsArea = new JTextArea(6, 20);
        this.metricsArea.setEditable(false);
        this.metricsArea.setOpaque(false);
        this.metricsArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        this.chartPanel = new DistributionChartPanel();

        JPanel detailContent = new JPanel();
        detailContent.setLayout(new BoxLayout(detailContent, BoxLayout.Y_AXIS));
        detailContent.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        selectedColHeader.setAlignmentX(LEFT_ALIGNMENT);
        fillRateBar.setAlignmentX(LEFT_ALIGNMENT);
        metricsArea.setAlignmentX(LEFT_ALIGNMENT);
        chartPanel.setAlignmentX(LEFT_ALIGNMENT);

        detailContent.add(selectedColHeader);
        detailContent.add(Box.createVerticalStrut(6));
        detailContent.add(fillRateBar);
        detailContent.add(Box.createVerticalStrut(8));
        detailContent.add(metricsArea);
        detailContent.add(Box.createVerticalStrut(6));
        detailContent.add(chartPanel);

        JSplitPane summarySplit = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(columnList),
                new JScrollPane(detailContent));
        summarySplit.setResizeWeight(0.32);
        summarySplit.setDividerLocation(150);

        JPanel summaryTab = new JPanel(new BorderLayout());
        summaryTab.add(datasetStatsLabel, BorderLayout.NORTH);
        summaryTab.add(summarySplit, BorderLayout.CENTER);

        // --- Schema Tab ---
        this.schemaTableModel = readOnlyModel(
                "#", "Column", "Type", "Physical", "Logical", "Repetition", "Def/Rep", "Compression", "Encodings");
        JTable schemaTable = new JTable(schemaTableModel);
        schemaTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        schemaTable.setRowHeight(22);

        this.rawSchemaArea = new JTextArea();
        this.rawSchemaArea.setEditable(false);
        this.rawSchemaArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        JButton copySchemaBtn = new JButton("Copy Schema");
        copySchemaBtn.addActionListener(e -> {
            StringSelection sel = new StringSelection(rawSchemaArea.getText());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
        });
        JPanel rawSchemaHeader = new JPanel(new BorderLayout());
        rawSchemaHeader.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        rawSchemaHeader.add(new JLabel("Raw Schema Definition"), BorderLayout.WEST);
        rawSchemaHeader.add(copySchemaBtn, BorderLayout.EAST);

        JPanel rawSchemaPanel = new JPanel(new BorderLayout());
        rawSchemaPanel.add(rawSchemaHeader, BorderLayout.NORTH);
        rawSchemaPanel.add(new JScrollPane(rawSchemaArea), BorderLayout.CENTER);

        JSplitPane schemaSplit = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(schemaTable),
                rawSchemaPanel);
        schemaSplit.setResizeWeight(0.6);
        schemaSplit.setDividerLocation(240);

        // --- Metadata Tab ---
        this.fileMetaTableModel = readOnlyModel("Property", "Value");
        this.kvMetaTableModel = readOnlyModel("Key", "Value");
        this.rowGroupTableModel = readOnlyModel("Group #", "Rows", "Compressed", "Uncompressed", "Ratio", "Codecs");

        JPanel metaTab = new JPanel(new GridLayout(3, 1, 0, 6));
        metaTab.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        metaTab.add(titledTable("File Metadata", fileMetaTableModel));
        metaTab.add(titledTable("Key-Value Metadata", kvMetaTableModel));
        metaTab.add(titledTable("Row Groups", rowGroupTableModel));

        tabs.addTab("Summary", summaryTab);
        tabs.addTab("Schema", schemaSplit);
        tabs.addTab("Metadata", metaTab);

        add(tabs, BorderLayout.CENTER);
    }

    public void setOnColumnSelected(IntConsumer listener) {
        this.onColumnSelected = listener != null ? listener : idx -> {};
    }

    public void selectSummaryTab() {
        tabs.setSelectedIndex(TAB_SUMMARY);
    }

    public void selectSchemaTab() {
        tabs.setSelectedIndex(TAB_SCHEMA);
    }

    public void selectMetadataTab() {
        tabs.setSelectedIndex(TAB_METADATA);
    }

    public void updateProfile(DatasetProfile profile) {
        this.currentProfile = profile;
        if (profile == null) {
            datasetStatsLabel.setText("No dataset loaded");
            columnListModel.clear();
            return;
        }

        if (profile.sampled()) {
            datasetStatsLabel.setText(String.format(
                    Locale.ROOT,
                    "%,d rows · %d cols · %.1f%% missing (%,d sampled)",
                    profile.rowCount(), profile.columnCount(),
                    profile.missingCellRatio() * 100.0, profile.sampledRowCount()));
        } else {
            datasetStatsLabel.setText(String.format(
                    Locale.ROOT,
                    "%,d rows · %d cols · %.1f%% missing",
                    profile.rowCount(), profile.columnCount(), profile.missingCellRatio() * 100.0));
        }

        int prevSelection = columnList.getSelectedIndex();
        updatingSelection = true;
        try {
            columnListModel.clear();
            for (ColumnProfile col : profile.columns()) {
                String item = col.missingCount() > 0
                        ? String.format(Locale.ROOT, "%s  [%s] (%d missing)", col.columnName(), col.dataType(), col.missingCount())
                        : String.format(Locale.ROOT, "%s  [%s]", col.columnName(), col.dataType());
                columnListModel.addElement(item);
            }
            if (!profile.columns().isEmpty()) {
                int target = (prevSelection >= 0 && prevSelection < profile.columns().size()) ? prevSelection : 0;
                columnList.setSelectedIndex(target);
                showColumnProfile(target);
            } else {
                selectedColHeader.setText("No columns");
                metricsArea.setText("");
                chartPanel.setProfile(null);
            }
        } finally {
            updatingSelection = false;
        }
    }

    public void selectColumn(int columnIndex) {
        if (currentProfile == null || columnIndex < 0 || columnIndex >= currentProfile.columnCount()) {
            return;
        }
        updatingSelection = true;
        try {
            columnList.setSelectedIndex(columnIndex);
            columnList.ensureIndexIsVisible(columnIndex);
            showColumnProfile(columnIndex);
        } finally {
            updatingSelection = false;
        }
    }

    public void updateSchemaAndMetadata(
            DocumentType docType,
            List<ColumnSchema> schemas,
            ParquetMetadataInfo parquetMetadata,
            int rowCount,
            int colCount,
            String charsetName) {

        schemaTableModel.setRowCount(0);
        for (int i = 0; i < schemas.size(); i++) {
            ColumnSchema s = schemas.get(i);
            schemaTableModel.addRow(new Object[]{
                    i + 1,
                    s.name(),
                    s.displayType(),
                    s.physicalType(),
                    s.logicalType(),
                    s.repetition(),
                    s.maxDefinitionLevel() + " / " + s.maxRepetitionLevel(),
                    s.compression(),
                    s.encodings()
            });
        }

        if (parquetMetadata != null) {
            rawSchemaArea.setText(parquetMetadata.rawSchemaText());
            rawSchemaArea.setCaretPosition(0);
            populateParquetMetadata(parquetMetadata);
        } else {
            StringBuilder inferredSchema = new StringBuilder("inferred_schema {\n");
            for (ColumnSchema s : schemas) {
                inferredSchema.append("  optional ").append(s.displayType()).append(' ').append(s.name()).append(";\n");
            }
            inferredSchema.append('}');
            rawSchemaArea.setText(inferredSchema.toString());
            rawSchemaArea.setCaretPosition(0);

            fileMetaTableModel.setRowCount(0);
            fileMetaTableModel.addRow(new Object[]{"Format", docType.name()});
            fileMetaTableModel.addRow(new Object[]{"Encoding", charsetName != null ? charsetName : "UTF-8"});
            fileMetaTableModel.addRow(new Object[]{"Rows", rowCount});
            fileMetaTableModel.addRow(new Object[]{"Columns", colCount});

            kvMetaTableModel.setRowCount(0);
            kvMetaTableModel.addRow(new Object[]{"(info)", "Key-value footer metadata applies to Parquet files"});

            rowGroupTableModel.setRowCount(0);
        }
    }

    private void populateParquetMetadata(ParquetMetadataInfo meta) {
        fileMetaTableModel.setRowCount(0);
        fileMetaTableModel.addRow(new Object[]{"Format", "Apache Parquet"});
        fileMetaTableModel.addRow(new Object[]{"File Size", formatBytes(meta.fileSizeBytes())});
        fileMetaTableModel.addRow(new Object[]{"Total Rows", String.format(Locale.ROOT, "%,d", meta.totalRows())});
        fileMetaTableModel.addRow(new Object[]{"Columns", meta.columns().size()});
        fileMetaTableModel.addRow(new Object[]{"Row Groups", meta.rowGroupCount()});
        fileMetaTableModel.addRow(new Object[]{"Created By", meta.createdBy().isEmpty() ? "(unspecified)" : meta.createdBy()});
        fileMetaTableModel.addRow(new Object[]{"Compressed Size", formatBytes(meta.totalCompressedBytes())});
        fileMetaTableModel.addRow(new Object[]{"Uncompressed Size", formatBytes(meta.totalUncompressedBytes())});
        fileMetaTableModel.addRow(new Object[]{"Compression Ratio", String.format(Locale.ROOT, "%.2fx", meta.compressionRatio())});

        kvMetaTableModel.setRowCount(0);
        if (meta.keyValueMetadata().isEmpty()) {
            kvMetaTableModel.addRow(new Object[]{"(none)", ""});
        } else {
            for (Map.Entry<String, String> entry : meta.keyValueMetadata().entrySet()) {
                kvMetaTableModel.addRow(new Object[]{entry.getKey(), entry.getValue()});
            }
        }

        rowGroupTableModel.setRowCount(0);
        for (RowGroupInfo rg : meta.rowGroups()) {
            rowGroupTableModel.addRow(new Object[]{
                    rg.index(),
                    String.format(Locale.ROOT, "%,d", rg.rowCount()),
                    formatBytes(rg.compressedBytes()),
                    formatBytes(rg.uncompressedBytes()),
                    String.format(Locale.ROOT, "%.2fx", rg.compressionRatio()),
                    rg.codecs()
            });
        }
    }

    private void showColumnProfile(int index) {
        ColumnProfile col = currentProfile != null ? currentProfile.columnAt(index) : null;
        if (col == null) {
            return;
        }
        selectedColHeader.setText(col.columnName() + "  (" + col.dataType() + ")");

        int fillPct = (int) Math.round(col.fillRatio() * 100.0);
        fillRateBar.setValue(fillPct);
        fillRateBar.setString(String.format(
                Locale.ROOT, "Valid: %d / %d (%d%%) · Missing: %d",
                col.nonNullCount(), col.totalCount(), fillPct, col.missingCount()));

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "Distinct : %d%n", col.distinctCount()));
        sb.append(String.format(Locale.ROOT, "Non-Null : %d (%.1f%%)%n", col.nonNullCount(), col.fillRatio() * 100.0));
        sb.append(String.format(Locale.ROOT, "Missing  : %d (%.1f%%)%n", col.missingCount(), col.missingRatio() * 100.0));
        if (col.isNumeric()) {
            sb.append(String.format(Locale.ROOT, "Min      : %s%n", formatNumber(col.numericMin())));
            sb.append(String.format(Locale.ROOT, "Max      : %s%n", formatNumber(col.numericMax())));
            sb.append(String.format(Locale.ROOT, "Mean     : %s%n", formatNumber(col.numericMean())));
            sb.append(String.format(Locale.ROOT, "Median   : %s%n", formatNumber(col.numericMedian())));
            sb.append(String.format(Locale.ROOT, "Std Dev  : %s", formatNumber(col.numericStdDev())));
        } else if (!col.minValue().isEmpty()) {
            sb.append(String.format(Locale.ROOT, "Min      : %s%n", abbreviate(col.minValue(), 28)));
            sb.append(String.format(Locale.ROOT, "Max      : %s", abbreviate(col.maxValue(), 28)));
        }
        metricsArea.setText(sb.toString());
        chartPanel.setProfile(col);
    }

    private static JPanel titledTable(String title, DefaultTableModel model) {
        JPanel panel = new JPanel(new BorderLayout(0, 3));
        JLabel label = new JLabel(title);
        label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        JTable table = new JTable(model);
        table.setRowHeight(22);
        panel.add(label, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        return panel;
    }

    private static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.ROOT, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format(Locale.ROOT, "%.2f MB", mb);
        }
        return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0);
    }

    private static String formatNumber(Double value) {
        if (value == null) {
            return "";
        }
        if (Math.abs(value - Math.rint(value)) < 1e-9 && Math.abs(value) < 1e12) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static String abbreviate(String s, int maxLen) {
        String clean = s.replace('\n', ' ');
        return clean.length() <= maxLen ? clean : clean.substring(0, maxLen - 1) + "…";
    }
}
