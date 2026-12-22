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
 * Renders CSV, plain text, and read-only Apache Parquet documents.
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
    private static final int MIN_COLUMN_WIDTH = 60;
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

    public Component getSelectedComponent() {
        int index = getSelectedIndex();
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return null;
        }
        return getComponentAt(index);
    }

    public Component getComponentAt(int index) {
        if (index < 0 || index >= tabbedPane.getTabCount()) {
            return null;
        }
        JScrollPane scrollPane = (JScrollPane) tabbedPane.getComponentAt(index);
        JViewport viewport = scrollPane.getViewport();
        return viewport != null ? viewport.getView() : null;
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
        Component tabComponent;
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
                tabComponent = new JTextPane(styledDoc);
                frameComponent = new JTextPane(styledDoc);
            } else {
                CSVTableModel model = loadTableModel(doc);
                CSVTable tabTable = new CSVTable(model);
                CSVTable frameTable = new CSVTable(model);
                resizeColumnWidths(tabTable);
                resizeColumnWidths(frameTable);
                tabComponent = tabTable;
                frameComponent = frameTable;
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Failed to open " + doc.fileName() + ":\n" + ex.getMessage(),
                    "Open Error",
                    JOptionPane.ERROR_MESSAGE);
            // Fall back to empty read-only/blank placeholder matching type so store and tabs stay aligned
            if (doc.type() == DocumentType.TEXT) {
                DefaultStyledDocument emptyDoc = new DefaultStyledDocument();
                tabComponent = new JTextPane(emptyDoc);
                frameComponent = new JTextPane(emptyDoc);
            } else {
                CSVTableModel emptyModel = new CSVTableModel(TabularData.empty(0, 0), doc.readOnly());
                tabComponent = new CSVTable(emptyModel);
                frameComponent = new CSVTable(emptyModel);
            }
        }

        JInternalFrame internalFrame = new JInternalFrame(doc.displayName(), true, false, true, true);
        internalFrame.add(new JScrollPane(frameComponent));
        internalFrame.setSize(520, 420);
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

        JScrollPane tabScroll = new JScrollPane(
                tabComponent,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tabbedPane.addTab(doc.displayName(), tabScroll);
        tabbedPane.setSelectedIndex(tabbedPane.getTabCount() - 1);
    }

    private CSVTableModel loadTableModel(OpenDocument doc) throws IOException {
        if (!doc.backedByFile() || !Files.exists(doc.path())) {
            int[] dims = promptForGridDimensions();
            return new CSVTableModel(TabularData.empty(dims[0], dims[1]), false);
        }
        TabularData data = DocumentIO.readTabular(doc.path(), doc.type(), doc.charset());
        return new CSVTableModel(data, doc.readOnly());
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
        Component comp = getComponentAt(index);
        try {
            if (doc.type() == DocumentType.TEXT && comp instanceof JTextPane textPane) {
                String text = DocumentIO.readText(doc.path(), doc.charset());
                textPane.setText(text);
            } else if (doc.type().isTabular() && comp instanceof JTable table
                    && table.getModel() instanceof CSVTableModel model) {
                TabularData refreshed = DocumentIO.readTabular(doc.path(), doc.type(), doc.charset());
                model.replaceData(refreshed);
                resizeColumnWidths(table);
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
                width = Math.max(width, headerComp.getPreferredSize().width + 16);
            }

            for (int row = 0; row < sampleRows; row++) {
                TableCellRenderer renderer = table.getCellRenderer(row, col);
                Component comp = table.prepareRenderer(renderer, row, col);
                width = Math.max(width, comp.getPreferredSize().width + 12);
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
