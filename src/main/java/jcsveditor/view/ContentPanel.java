package jcsveditor.view;

import jcsveditor.io.DocumentIO;
import jcsveditor.model.DocumentEvent;
import jcsveditor.model.DocumentStore;
import jcsveditor.model.DocumentStoreListener;
import jcsveditor.model.DocumentType;
import jcsveditor.model.OpenDocument;
import jcsveditor.model.TabularData;

import javax.swing.JDesktopPane;
import javax.swing.JInternalFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextPane;
import javax.swing.JViewport;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultStyledDocument;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.beans.PropertyVetoException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Main document workspace supporting both Tab View and Internal Frame View.
 * Tabular documents (CSV and Apache Parquet) are hosted inside a Data Wrangler-style
 * {@link TabularWorkspacePanel}; plain text documents open in a {@link JTextPane}.
 */
public final class ContentPanel extends JPanel implements DocumentStoreListener {

    public enum ViewMode {
        TAB_VIEW("Tab View"),
        INTERNAL_FRAME_VIEW("InternalFrame View");

        private final String label;

        ViewMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final int MAX_AUTO_WIDTH_SAMPLE_ROWS = 200;
    private static final int MIN_COLUMN_WIDTH = 96;
    private static final int MAX_COLUMN_WIDTH = 400;

    private final JPanel cardPanel;
    private final JTabbedPane tabbedPane;
    private final JDesktopPane desktopPane;
    private final List<JInternalFrame> internalFrames = new ArrayList<>();
    private final DocumentStore store;

    private ViewMode viewMode = ViewMode.TAB_VIEW;
    private int cascadeX = 0;
    private int cascadeY = 0;
    private Runnable onSelectionChanged = () -> {};
    private Runnable onExportCsvRequested = () -> {};

    public ContentPanel(DocumentStore store) {
        this.store = store;
        this.cardPanel = new JPanel(new CardLayout());
        this.tabbedPane = new JTabbedPane();
        this.desktopPane = new JDesktopPane();

        tabbedPane.addChangeListener(e -> onSelectionChanged.run());

        cardPanel.add(tabbedPane, ViewMode.TAB_VIEW.name());
        cardPanel.add(desktopPane, ViewMode.INTERNAL_FRAME_VIEW.name());

        setLayout(new BorderLayout());
        add(cardPanel, BorderLayout.CENTER);

        store.addListener(this);
    }

    public void setOnSelectionChanged(Runnable listener) {
        this.onSelectionChanged = listener != null ? listener : () -> {};
    }

    public void setOnExportCsvRequested(Runnable listener) {
        this.onExportCsvRequested = listener != null ? listener : () -> {};
    }

    public JTabbedPane getTabbedPane() {
        return tabbedPane;
    }

    public ViewMode getViewMode() {
        return viewMode;
    }

    public void setViewMode(ViewMode newMode) {
        int selectedIndex = getSelectedIndex();
        this.viewMode = newMode;
        CardLayout layout = (CardLayout) cardPanel.getLayout();
        layout.show(cardPanel, newMode.name());
        if (selectedIndex >= 0 && selectedIndex < tabbedPane.getTabCount()) {
            setSelectedIndex(selectedIndex);
        }
        onSelectionChanged.run();
    }

    public int getSelectedIndex() {
        if (viewMode == ViewMode.TAB_VIEW) {
            return tabbedPane.getSelectedIndex();
        }
        JInternalFrame frame = desktopPane.getSelectedFrame();
        return internalFrames.indexOf(frame);
    }

    public void setSelectedIndex(int index) {
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return;
        }
        tabbedPane.setSelectedIndex(index);
        JInternalFrame frame = internalFrames.get(index);
        try {
            frame.setSelected(true);
        } catch (PropertyVetoException ignored) {
            // Best-effort selection synchronization
        }
        desktopPane.moveToFront(frame);
        onSelectionChanged.run();
    }

    /**
     * Returns the primary editor/viewer component at {@code index}:
     * {@link CSVTable} for tabular documents or {@link JTextPane} for plain text.
     */
    public Component getComponentAt(int index) {
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return null;
        }
        Component tab = tabbedPane.getComponentAt(index);
        if (tab instanceof TabularWorkspacePanel workspace) {
            return workspace.getTable();
        }
        if (tab instanceof JScrollPane scrollPane) {
            JViewport viewport = scrollPane.getViewport();
            return viewport != null ? viewport.getView() : null;
        }
        return tab;
    }

    public Component getSelectedComponent() {
        int index = getSelectedIndex();
        return index >= 0 ? getComponentAt(index) : null;
    }

    public TabularWorkspacePanel getWorkspaceAt(int index) {
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return null;
        }
        Component tab = tabbedPane.getComponentAt(index);
        return tab instanceof TabularWorkspacePanel workspace ? workspace : null;
    }

    public TabularWorkspacePanel getSelectedWorkspace() {
        int index = getSelectedIndex();
        return index >= 0 ? getWorkspaceAt(index) : null;
    }

    public List<Component> getAllComponents() {
        int count = tabbedPane.getTabCount();
        List<Component> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            result.add(getComponentAt(i));
        }
        return result;
    }

    @Override
    public void onDocumentEvent(DocumentEvent event) {
        switch (event.type()) {
            case ADDED -> addDocumentView(event.document());
            case REMOVED -> removeDocumentView(event.index());
            case UPDATED -> updateDocumentTitle(event.index(), event.document());
            case CLEARED -> clearAllViews();
            case REFRESHED -> refreshDocumentView(event.index(), event.document());
        }
        onSelectionChanged.run();
    }

    private void addDocumentView(OpenDocument doc) {
        Component tabRoot;
        Component frameComponent;

        try {
            if (doc.type() == DocumentType.TEXT) {
                String text = doc.backedByFile() && Files.exists(doc.path())
                        ? DocumentIO.readText(doc.path(), doc.charset())
                        : "";
                DefaultStyledDocument styledDoc = new DefaultStyledDocument();
                try {
                    styledDoc.insertString(0, text, null);
                } catch (BadLocationException ex) {
                    throw new IOException("Failed to populate text view", ex);
                }
                tabRoot = new JScrollPane(
                        new JTextPane(styledDoc),
                        JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                        JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
                frameComponent = new JScrollPane(new JTextPane(styledDoc));
            } else {
                TabularData data = loadTabularData(doc);
                CSVTableModel model = new CSVTableModel(data, doc.readOnly());
                TabularWorkspacePanel workspace = new TabularWorkspacePanel(
                        doc, data, model, () -> onExportCsvRequested.run());
                workspace.setOnStateChanged(() -> onSelectionChanged.run());
                tabRoot = workspace;

                CSVTable frameTable = new CSVTable(model);
                resizeColumnWidths(frameTable);
                frameComponent = new JScrollPane(frameTable);
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Failed to open " + doc.fileName() + ":\n" + ex.getMessage(),
                    "Open Error",
                    JOptionPane.ERROR_MESSAGE);
            if (doc.type() == DocumentType.TEXT) {
                DefaultStyledDocument emptyDoc = new DefaultStyledDocument();
                tabRoot = new JScrollPane(new JTextPane(emptyDoc));
                frameComponent = new JScrollPane(new JTextPane(emptyDoc));
            } else {
                TabularData emptyData = TabularData.empty(0, 0);
                CSVTableModel emptyModel = new CSVTableModel(emptyData, doc.readOnly());
                tabRoot = new TabularWorkspacePanel(doc, emptyData, emptyModel, () -> onExportCsvRequested.run());
                frameComponent = new JScrollPane(new CSVTable(emptyModel));
            }
        }

        JInternalFrame internalFrame = new JInternalFrame(doc.displayName(), true, false, true, true);
        internalFrame.add(frameComponent);
        internalFrame.setSize(600, 440);
        internalFrame.setLocation(cascadeX, cascadeY);
        cascadeX += 24;
        cascadeY += 24;
        if (desktopPane.getWidth() > 0 && cascadeX > desktopPane.getWidth() - 100) {
            cascadeX = 0;
        }
        if (desktopPane.getHeight() > 0 && cascadeY > desktopPane.getHeight() - 100) {
            cascadeY = 0;
        }
        desktopPane.add(internalFrame);
        internalFrame.setVisible(true);
        internalFrames.add(internalFrame);

        tabbedPane.addTab(doc.displayName(), tabRoot);
        tabbedPane.setSelectedIndex(tabbedPane.getTabCount() - 1);
    }

    private TabularData loadTabularData(OpenDocument doc) throws IOException {
        if (!doc.backedByFile() || !Files.exists(doc.path())) {
            int[] dims = promptForGridDimensions();
            return TabularData.empty(dims[0], dims[1]);
        }
        return DocumentIO.readTabular(doc.path(), doc.type(), doc.charset());
    }

    public int[] promptForGridDimensions() {
        String rowsInput = JOptionPane.showInputDialog(
                this, "How many rows do you want?", "New Table Size", JOptionPane.QUESTION_MESSAGE);
        if (rowsInput == null) {
            return new int[]{4, 4};
        }
        String colsInput = JOptionPane.showInputDialog(
                this, "How many columns do you want?", "New Table Size", JOptionPane.QUESTION_MESSAGE);
        if (colsInput == null) {
            return new int[]{4, 4};
        }
        try {
            int rows = Integer.parseInt(rowsInput.trim());
            int cols = Integer.parseInt(colsInput.trim());
            if (rows > 0 && cols > 0) {
                return new int[]{rows, cols};
            }
        } catch (NumberFormatException ignored) {
            // Fall through to default
        }
        JOptionPane.showMessageDialog(this, "Invalid dimensions; defaulting to 4x4.");
        return new int[]{4, 4};
    }

    private void removeDocumentView(int index) {
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return;
        }
        tabbedPane.removeTabAt(index);
        JInternalFrame frame = internalFrames.remove(index);
        desktopPane.remove(frame);
        desktopPane.revalidate();
        desktopPane.repaint();
    }

    private void updateDocumentTitle(int index, OpenDocument doc) {
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return;
        }
        String title = doc.displayName();
        tabbedPane.setTitleAt(index, title);
        internalFrames.get(index).setTitle(title);
        desktopPane.repaint();
    }

    private void clearAllViews() {
        tabbedPane.removeAll();
        desktopPane.removeAll();
        internalFrames.clear();
        cascadeX = 0;
        cascadeY = 0;
        desktopPane.revalidate();
        desktopPane.repaint();
    }

    private void refreshDocumentView(int index, OpenDocument doc) {
        if (index < 0 || index >= tabbedPane.getTabCount() || !doc.backedByFile()) {
            return;
        }
        try {
            if (doc.type() == DocumentType.TEXT && getComponentAt(index) instanceof JTextPane textPane) {
                String text = DocumentIO.readText(doc.path(), doc.charset());
                textPane.setText(text);
            } else if (doc.type().isTabular()) {
                TabularWorkspacePanel workspace = getWorkspaceAt(index);
                if (workspace != null) {
                    TabularData refreshed = DocumentIO.readTabular(doc.path(), doc.type(), doc.charset());
                    workspace.refreshData(refreshed);
                }
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Failed to refresh " + doc.fileName() + ":\n" + ex.getMessage(),
                    "Refresh Error",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    public static void resizeColumnWidths(JTable table) {
        TableColumnModel columnModel = table.getColumnModel();
        int sampleRows = Math.min(table.getRowCount(), MAX_AUTO_WIDTH_SAMPLE_ROWS);
        TableCellRenderer headerRenderer = table.getTableHeader() != null
                ? table.getTableHeader().getDefaultRenderer()
                : null;

        for (int col = 0; col < table.getColumnCount(); col++) {
            int width = MIN_COLUMN_WIDTH;
            TableColumn column = columnModel.getColumn(col);

            if (headerRenderer != null) {
                Component headerComp = headerRenderer.getTableCellRendererComponent(
                        table, column.getHeaderValue(), false, false, -1, col);
                width = Math.max(width, headerComp.getPreferredSize().width + 20);
            }

            for (int row = 0; row < sampleRows; row++) {
                TableCellRenderer renderer = table.getCellRenderer(row, col);
                Component comp = table.prepareRenderer(renderer, row, col);
                width = Math.max(width, comp.getPreferredSize().width + 16);
                if (width >= MAX_COLUMN_WIDTH) {
                    width = MAX_COLUMN_WIDTH;
                    break;
                }
            }
            column.setPreferredWidth(Math.min(width, MAX_COLUMN_WIDTH));
        }
    }

    public DocumentStore getStore() {
        return store;
    }
}
