package jcsveditor.view;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import jcsveditor.io.DocumentIO;
import jcsveditor.model.DocumentStore;
import jcsveditor.model.DocumentType;
import jcsveditor.model.OpenDocument;
import jcsveditor.model.TabularData;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextPane;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.JTextComponent;
import javax.swing.text.StyledEditorKit;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Main application window for JCSVEditor with Data Wrangler workspace controls,
 * Parquet Schema/Metadata/Query shortcuts, and Light/Dark theme switching.
 */
public final class MainFrame extends JFrame {

    private static final String[] COMMON_CHARSETS = {
            "UTF-8", "GBK", "Big5", "ISO-8859-1", "UTF-16"
    };

    private final DocumentStore store = new DocumentStore();
    private final ContentPanel contentPanel;
    private final SidebarPanel sidebarPanel;
    private final TableOperations tableOperations;
    private final AboutDialog aboutDialog;

    private final JFileChooser fileChooser;
    private final FileNameExtensionFilter allSupportedFilter;
    private final FileNameExtensionFilter csvFilter;
    private final FileNameExtensionFilter parquetFilter;
    private final FileNameExtensionFilter textFilter;

    private final JToolBar toolBar;
    private final JCheckBoxMenuItem showToolbarTextMenuItem;
    private final JLabel statusLabel;
    private final JComboBox<String> charsetComboBox;

    private boolean showToolbarText = false;

    public MainFrame() {
        super("JCSVEditor — Data Wrangler");

        this.contentPanel = new ContentPanel(store);
        this.sidebarPanel = new SidebarPanel(store, this::openFile);
        this.tableOperations = new TableOperations(contentPanel);
        this.aboutDialog = new AboutDialog(this);

        this.fileChooser = new JFileChooser();
        this.fileChooser.setAcceptAllFileFilterUsed(true);
        this.allSupportedFilter = new FileNameExtensionFilter(
                "All Supported Files (*.csv, *.parquet, *.txt)", DocumentType.allExtensions());
        this.csvFilter = new FileNameExtensionFilter(DocumentType.CSV.filterDescription(), DocumentType.CSV.extension());
        this.parquetFilter = new FileNameExtensionFilter(DocumentType.PARQUET.filterDescription(), DocumentType.PARQUET.extension());
        this.textFilter = new FileNameExtensionFilter(DocumentType.TEXT.filterDescription(), DocumentType.TEXT.extension());
        fileChooser.addChoosableFileFilter(allSupportedFilter);
        fileChooser.addChoosableFileFilter(csvFilter);
        fileChooser.addChoosableFileFilter(parquetFilter);
        fileChooser.addChoosableFileFilter(textFilter);
        fileChooser.setFileFilter(allSupportedFilter);

        int shortcutMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

        // File actions
        Action newCsvAction = action("New CSV", "csv.png", null, null,
                () -> store.addNewDocument(DocumentType.CSV));
        Action newTxtAction = action("New TXT", "txt.png", null, null,
                () -> store.addNewDocument(DocumentType.TEXT));
        Action openAction = action("Open", "open.gif", KeyEvent.VK_O,
                KeyStroke.getKeyStroke(KeyEvent.VK_O, shortcutMask), this::promptOpenFile);
        Action saveAction = action("Save", "save.gif", KeyEvent.VK_S,
                KeyStroke.getKeyStroke(KeyEvent.VK_S, shortcutMask), this::saveCurrentDocument);
        Action saveAsAction = action("Save As / Export CSV", "saveas.gif", KeyEvent.VK_A, null, this::saveCurrentDocumentAs);
        Action saveAllAction = action("Save All", "save_all.png", null, null, this::saveAllDocuments);
        Action closeAction = action("Close", "close.gif", KeyEvent.VK_W,
                KeyStroke.getKeyStroke(KeyEvent.VK_W, shortcutMask), this::closeCurrentDocument);
        Action closeAllAction = action("Close All", "close_all.png", null, null, this::closeAllDocuments);

        // Table actions
        Action addUpperRowAction = action("Add Upper Row", "upper_row.png", null, null, tableOperations::addUpperRow);
        Action addLowerRowAction = action("Add Lower Row", "lower_row.png", null, null, tableOperations::addLowerRow);
        Action removeRowAction = action("Remove Row", "remove_row.png", null, null, tableOperations::removeRow);
        Action addLeftColAction = action("Add Left Column", "left_column.png", null, null, tableOperations::addLeftColumn);
        Action addRightColAction = action("Add Right Column", "right_column.png", null, null, tableOperations::addRightColumn);
        Action removeColAction = action("Remove Column", "remove_column.png", null, null, tableOperations::removeColumn);
        Action clearCellAction = action("Clear Cell", "clear_cell.png", null, null, tableOperations::clearCells);
        Action newCellAction = action("Reset Table Grid", "new_cell.png", null, null, tableOperations::resetCells);
        Action refreshAction = action("Refresh", null, KeyEvent.VK_R,
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), this::refreshCurrentDocument);

        // View & Data Wrangler actions
        Action toggleQueryBarAction = action("Toggle SQL Query Bar", null, KeyEvent.VK_Q,
                KeyStroke.getKeyStroke(KeyEvent.VK_Q, shortcutMask), this::toggleCurrentQueryBar);
        Action toggleInspectorAction = action("Toggle Inspector Panel", null, KeyEvent.VK_I,
                KeyStroke.getKeyStroke(KeyEvent.VK_I, shortcutMask), this::toggleCurrentInspector);
        Action showSummaryAction = action("Column Summary & Profiles", null, null, null, () -> {
            TabularWorkspacePanel ws = contentPanel.getSelectedWorkspace();
            if (ws != null) {
                ws.openInspectorTabSummary();
            }
        });
        Action showSchemaAction = action("Inspect Schema", null, null, null, () -> {
            TabularWorkspacePanel ws = contentPanel.getSelectedWorkspace();
            if (ws != null) {
                ws.openInspectorTabSchema();
            }
        });
        Action showMetadataAction = action("Inspect Parquet Metadata", null, null, null, () -> {
            TabularWorkspacePanel ws = contentPanel.getSelectedWorkspace();
            if (ws != null) {
                ws.openInspectorTabMetadata();
            }
        });
        Action lightThemeAction = action("Light Theme", null, null, null, () -> applyTheme(false));
        Action darkThemeAction = action("Dark Theme", null, null, null, () -> applyTheme(true));

        // Edit / Copy actions (work on both CSV and Parquet grids)
        Action copySelectionAction = action("Copy Selection", null, KeyEvent.VK_C,
                KeyStroke.getKeyStroke(KeyEvent.VK_C, shortcutMask), this::copyCurrentSelection);
        Action copyCellAction = action("Copy Cell Value", null, null, null, () -> withSelectedTable(CSVTable::copyCellToClipboard));
        Action copyRowTsvAction = action("Copy Row (TSV)", null, null, null, () -> withSelectedTable(t -> t.copySelectedRowsTsv(false)));
        Action copyRowCsvAction = action("Copy Row (CSV)", null, null, null, () -> withSelectedTable(t -> t.copySelectedRowsCsv(false)));
        Action copyRowCsvHeaderAction = action("Copy Row with Headers (CSV)", null, null, null, () -> withSelectedTable(t -> t.copySelectedRowsCsv(true)));
        Action selectRowAction = action("Select Entire Row", null, null, null, () -> withSelectedTable(CSVTable::selectEntireSelectedRows));
        Action selectAllAction = action("Select All", null, KeyEvent.VK_A,
                KeyStroke.getKeyStroke(KeyEvent.VK_A, shortcutMask), this::selectAllInCurrentComponent);
        Action goToRowAction = action("Go to Row...", null, KeyEvent.VK_G,
                KeyStroke.getKeyStroke(KeyEvent.VK_G, shortcutMask), this::promptGoToRow);

        // Help actions
        Action toggleTextAction = action("Show Toolbar Labels", "text.gif", KeyEvent.VK_T, null, this::toggleToolbarLabels);
        Action aboutAction = action("About", "about.gif", KeyEvent.VK_H, null, () -> aboutDialog.setVisible(true));

        this.showToolbarTextMenuItem = new JCheckBoxMenuItem(toggleTextAction);
        this.charsetComboBox = new JComboBox<>(COMMON_CHARSETS);
        this.charsetComboBox.setToolTipText("Character encoding used when opening CSV/TXT files");
        this.charsetComboBox.setMaximumSize(charsetComboBox.getPreferredSize());

        setJMenuBar(buildMenuBar(
                newTxtAction, newCsvAction, openAction, saveAction, saveAsAction, saveAllAction,
                closeAction, closeAllAction,
                copySelectionAction, copyCellAction, copyRowTsvAction, copyRowCsvAction,
                copyRowCsvHeaderAction, selectRowAction, selectAllAction, goToRowAction,
                addUpperRowAction, addLowerRowAction, removeRowAction,
                addLeftColAction, addRightColAction, removeColAction, clearCellAction, newCellAction,
                refreshAction, toggleQueryBarAction, toggleInspectorAction, showSummaryAction,
                showSchemaAction, showMetadataAction, lightThemeAction, darkThemeAction, aboutAction));

        this.toolBar = buildToolBar(
                newCsvAction, newTxtAction, openAction, saveAction, saveAsAction, closeAction,
                addUpperRowAction, addLowerRowAction, removeRowAction,
                addLeftColAction, addRightColAction, removeColAction);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebarPanel, contentPanel);
        splitPane.setOneTouchExpandable(true);
        splitPane.setDividerLocation(230);

        this.statusLabel = new JLabel("Ready — Open a CSV, TXT, or Apache Parquet file.");
        this.statusLabel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        add(toolBar, BorderLayout.NORTH);
        add(splitPane, BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);

        sidebarPanel.getOpenFilesPanel().getFileList().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int index = sidebarPanel.getOpenFilesPanel().getFileList().getSelectedIndex();
                if (index >= 0) {
                    contentPanel.setSelectedIndex(index);
                }
            }
        });
        contentPanel.setOnSelectionChanged(this::updateStatusBar);
        contentPanel.setOnExportCsvRequested(this::saveCurrentDocumentAs);

        updateToolbarLabels();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1240, 780);
        setLocationRelativeTo(null);
    }

    /**
     * Opens a file on disk if supported, or focuses it if already open.
     */
    public void openFile(Path path) {
        if (path == null) {
            return;
        }
        Path normalized = path.toAbsolutePath().normalize();
        if (!Files.isRegularFile(normalized)) {
            JOptionPane.showMessageDialog(this, "File not found:\n" + normalized, "Open Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (!DocumentType.isSupportedFile(normalized)) {
            JOptionPane.showMessageDialog(
                    this,
                    "Unsupported file format: " + normalized.getFileName()
                            + "\nSupported formats: .csv, .txt, .parquet",
                    "Unsupported Format",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        int existingIndex = store.indexOfPath(normalized);
        if (existingIndex >= 0) {
            contentPanel.setSelectedIndex(existingIndex);
            return;
        }

        Charset charset = selectedCharset();
        store.addExistingFile(normalized, charset);
        updateStatusBar();
    }

    private void applyTheme(boolean dark) {
        try {
            UIManager.setLookAndFeel(dark ? new FlatDarkLaf() : new FlatLightLaf());
            SwingUtilities.updateComponentTreeUI(this);
            SwingUtilities.updateComponentTreeUI(aboutDialog);
            SwingUtilities.updateComponentTreeUI(fileChooser);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to switch theme: " + ex.getMessage());
        }
    }

    private void toggleCurrentQueryBar() {
        TabularWorkspacePanel ws = contentPanel.getSelectedWorkspace();
        if (ws != null) {
            ws.setQueryBarVisible(!ws.isQueryBarVisible());
        }
    }

    private void toggleCurrentInspector() {
        TabularWorkspacePanel ws = contentPanel.getSelectedWorkspace();
        if (ws != null) {
            ws.setInspectorVisible(!ws.isInspectorVisible());
        }
    }

    private Charset selectedCharset() {
        String name = (String) charsetComboBox.getSelectedItem();
        return name != null ? Charset.forName(name) : StandardCharsets.UTF_8;
    }

    private void copyCurrentSelection() {
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focusOwner instanceof JTextComponent textComp) {
            textComp.copy();
            return;
        }
        if (focusOwner instanceof CSVTable focusedTable) {
            focusedTable.copySelectionToClipboard();
            return;
        }
        Component selected = contentPanel.getSelectedComponent();
        if (selected instanceof CSVTable table) {
            table.copySelectionToClipboard();
        } else if (selected instanceof JTextComponent textComp) {
            textComp.copy();
        }
    }

    private void selectAllInCurrentComponent() {
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focusOwner instanceof JTextComponent textComp) {
            textComp.selectAll();
            return;
        }
        if (focusOwner instanceof CSVTable focusedTable) {
            focusedTable.selectAll();
            return;
        }
        Component selected = contentPanel.getSelectedComponent();
        if (selected instanceof CSVTable table) {
            table.selectAll();
        } else if (selected instanceof JTextComponent textComp) {
            textComp.selectAll();
        }
    }

    private void withSelectedTable(Consumer<CSVTable> action) {
        Component selected = contentPanel.getSelectedComponent();
        if (selected instanceof CSVTable table) {
            action.accept(table);
        }
    }

    private void promptGoToRow() {
        Component selected = contentPanel.getSelectedComponent();
        if (!(selected instanceof CSVTable table) || table.getRowCount() == 0) {
            return;
        }
        int totalRows = table.getRowCount();
        String input = JOptionPane.showInputDialog(
                this,
                String.format("Enter row number (1 - %,d):", totalRows),
                "Go to Row",
                JOptionPane.PLAIN_MESSAGE);
        if (input == null || input.isBlank()) {
            return;
        }
        try {
            int rowNum = Integer.parseInt(input.trim().replace(",", ""));
            if (rowNum < 1 || rowNum > totalRows) {
                JOptionPane.showMessageDialog(
                        this,
                        String.format("Row number must be between 1 and %,d.", totalRows),
                        "Go to Row",
                        JOptionPane.WARNING_MESSAGE);
                return;
            }
            table.scrollToRow(rowNum);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Please enter a valid integer row number.",
                    "Go to Row",
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    private JMenuBar buildMenuBar(
            Action newTxtAction, Action newCsvAction, Action openAction,
            Action saveAction, Action saveAsAction, Action saveAllAction,
            Action closeAction, Action closeAllAction,
            Action copySelectionAction, Action copyCellAction,
            Action copyRowTsvAction, Action copyRowCsvAction, Action copyRowCsvHeaderAction,
            Action selectRowAction, Action selectAllAction, Action goToRowAction,
            Action addUpperRowAction, Action addLowerRowAction, Action removeRowAction,
            Action addLeftColAction, Action addRightColAction, Action removeColAction,
            Action clearCellAction, Action newCellAction, Action refreshAction,
            Action toggleQueryBarAction, Action toggleInspectorAction,
            Action showSummaryAction, Action showSchemaAction, Action showMetadataAction,
            Action lightThemeAction, Action darkThemeAction, Action aboutAction) {

        JMenuBar menuBar = new JMenuBar();

        JMenu fileMenu = new JMenu("File");
        JMenu newMenu = new JMenu("New");
        newMenu.setIcon(IconLoader.load("new.png"));
        newMenu.add(new JMenuItem(newCsvAction));
        newMenu.add(new JMenuItem(newTxtAction));

        fileMenu.add(newMenu);
        fileMenu.add(new JMenuItem(openAction));
        fileMenu.addSeparator();
        fileMenu.add(new JMenuItem(saveAction));
        fileMenu.add(new JMenuItem(saveAsAction));
        fileMenu.add(new JMenuItem(saveAllAction));
        fileMenu.addSeparator();
        fileMenu.add(new JMenuItem(closeAction));
        fileMenu.add(new JMenuItem(closeAllAction));

        JMenu editMenu = new JMenu("Edit");
        editMenu.add(new JMenuItem(copySelectionAction));
        editMenu.add(new JMenuItem(copyCellAction));
        editMenu.addSeparator();
        editMenu.add(new JMenuItem(copyRowTsvAction));
        editMenu.add(new JMenuItem(copyRowCsvAction));
        editMenu.add(new JMenuItem(copyRowCsvHeaderAction));
        editMenu.addSeparator();
        editMenu.add(new JMenuItem(selectRowAction));
        editMenu.add(new JMenuItem(selectAllAction));
        editMenu.addSeparator();
        editMenu.add(new JMenuItem(goToRowAction));

        JMenu tableMenu = new JMenu("Table");
        JMenu rowMenu = new JMenu("Row");
        rowMenu.setIcon(IconLoader.load("row.jpg"));
        rowMenu.add(new JMenuItem(addUpperRowAction));
        rowMenu.add(new JMenuItem(addLowerRowAction));
        rowMenu.addSeparator();
        rowMenu.add(new JMenuItem(removeRowAction));

        JMenu columnMenu = new JMenu("Column");
        columnMenu.setIcon(IconLoader.load("column.jpg"));
        columnMenu.add(new JMenuItem(addLeftColAction));
        columnMenu.add(new JMenuItem(addRightColAction));
        columnMenu.addSeparator();
        columnMenu.add(new JMenuItem(removeColAction));

        tableMenu.add(rowMenu);
        tableMenu.add(columnMenu);
        tableMenu.addSeparator();
        tableMenu.add(new JMenuItem(clearCellAction));
        tableMenu.add(new JMenuItem(newCellAction));
        tableMenu.add(new JMenuItem(refreshAction));

        JMenu viewMenu = new JMenu("View");
        viewMenu.add(new JMenuItem(toggleQueryBarAction));
        viewMenu.add(new JMenuItem(toggleInspectorAction));
        viewMenu.addSeparator();
        viewMenu.add(new JMenuItem(showSummaryAction));
        viewMenu.add(new JMenuItem(showSchemaAction));
        viewMenu.add(new JMenuItem(showMetadataAction));
        viewMenu.addSeparator();
        viewMenu.add(new JMenuItem(lightThemeAction));
        viewMenu.add(new JMenuItem(darkThemeAction));
        viewMenu.addSeparator();
        viewMenu.add(showToolbarTextMenuItem);

        JMenu helpMenu = new JMenu("Help");
        helpMenu.add(new JMenuItem(aboutAction));

        menuBar.add(fileMenu);
        menuBar.add(editMenu);
        menuBar.add(tableMenu);
        menuBar.add(viewMenu);
        menuBar.add(helpMenu);
        return menuBar;
    }

    private JToolBar buildToolBar(
            Action newCsvAction, Action newTxtAction, Action openAction,
            Action saveAction, Action saveAsAction, Action closeAction,
            Action addUpperRowAction, Action addLowerRowAction, Action removeRowAction,
            Action addLeftColAction, Action addRightColAction, Action removeColAction) {

        JToolBar bar = new JToolBar();

        bar.add(new JButton(newCsvAction));
        bar.add(new JButton(newTxtAction));
        bar.add(new JButton(openAction));
        bar.add(new JButton(saveAction));
        bar.add(new JButton(saveAsAction));
        bar.add(new JButton(closeAction));

        bar.add(Box.createHorizontalStrut(8));

        Integer[] fontSizes = {8, 10, 12, 14, 18, 24, 36, 48};
        JComboBox<Integer> sizeBox = new JComboBox<>(fontSizes);
        sizeBox.setSelectedItem(12);
        sizeBox.setMaximumSize(sizeBox.getPreferredSize());
        sizeBox.addActionListener(e -> {
            Integer size = (Integer) sizeBox.getSelectedItem();
            if (size != null) {
                new StyledEditorKit.FontSizeAction(String.valueOf(size), size).actionPerformed(e);
            }
        });

        JToggleButton boldButton = new JToggleButton(IconLoader.load("bold.png"));
        boldButton.setToolTipText("Bold (TXT)");
        boldButton.addActionListener(new StyledEditorKit.BoldAction());

        JToggleButton italicButton = new JToggleButton(IconLoader.load("italic.png"));
        italicButton.setToolTipText("Italic (TXT)");
        italicButton.addActionListener(new StyledEditorKit.ItalicAction());

        JToggleButton underlineButton = new JToggleButton(IconLoader.load("underline.png"));
        underlineButton.setToolTipText("Underline (TXT)");
        underlineButton.addActionListener(new StyledEditorKit.UnderlineAction());

        bar.add(sizeBox);
        bar.add(boldButton);
        bar.add(italicButton);
        bar.add(underlineButton);

        bar.add(Box.createHorizontalStrut(8));
        bar.add(new JButton(addUpperRowAction));
        bar.add(new JButton(addLowerRowAction));
        bar.add(new JButton(removeRowAction));
        bar.add(new JButton(addLeftColAction));
        bar.add(new JButton(addRightColAction));
        bar.add(new JButton(removeColAction));

        bar.add(Box.createHorizontalStrut(8));
        JComboBox<ContentPanel.ViewMode> viewBox = new JComboBox<>(ContentPanel.ViewMode.values());
        viewBox.setMaximumSize(viewBox.getPreferredSize());
        viewBox.addActionListener(e -> {
            ContentPanel.ViewMode mode = (ContentPanel.ViewMode) viewBox.getSelectedItem();
            if (mode != null) {
                contentPanel.setViewMode(mode);
            }
        });
        bar.add(viewBox);

        bar.add(Box.createHorizontalStrut(8));
        bar.add(new JLabel("Encoding: "));
        bar.add(charsetComboBox);

        return bar;
    }

    private void promptOpenFile() {
        fileChooser.setFileFilter(allSupportedFilter);
        if (fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = fileChooser.getSelectedFile();
            if (selected != null) {
                openFile(selected.toPath());
            }
        }
    }

    private void saveCurrentDocument() {
        int index = contentPanel.getSelectedIndex();
        if (index >= 0) {
            saveDocument(index, false);
        }
    }

    private void saveCurrentDocumentAs() {
        int index = contentPanel.getSelectedIndex();
        if (index >= 0) {
            saveDocument(index, true);
        }
    }

    private void saveAllDocuments() {
        List<OpenDocument> docs = store.getAll();
        for (int i = 0; i < docs.size(); i++) {
            if (!docs.get(i).readOnly()) {
                contentPanel.setSelectedIndex(i);
                saveDocument(i, false);
            }
        }
    }

    private boolean saveDocument(int index, boolean forceSaveAs) {
        OpenDocument doc = store.get(index);
        Component component = contentPanel.getComponentAt(index);
        TabularWorkspacePanel workspace = contentPanel.getWorkspaceAt(index);

        boolean exportingQuery = workspace != null && workspace.isQueryResultActive();
        boolean exportingFiltered = workspace != null && workspace.isFastFilterActive();
        boolean exportFromParquet = doc.type() == DocumentType.PARQUET;
        boolean exportOnly = exportFromParquet || exportingQuery || exportingFiltered;
        boolean mustPromptPath = forceSaveAs || !doc.backedByFile() || exportOnly;

        Path targetPath = doc.path();
        DocumentType targetType = exportOnly ? DocumentType.CSV : doc.type();

        if (mustPromptPath) {
            if (targetType == DocumentType.TEXT) {
                fileChooser.setFileFilter(textFilter);
            } else {
                fileChooser.setFileFilter(csvFilter);
            }

            String suffix = exportingQuery ? "_query.csv" : (exportingFiltered ? "_filtered.csv" : ".csv");
            String suggestedName = exportOnly
                    ? stripExtension(doc.fileName()) + suffix
                    : doc.fileName();
            fileChooser.setSelectedFile(new File(suggestedName));

            if (fileChooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return false;
            }
            targetPath = ensureExtension(fileChooser.getSelectedFile().toPath(), targetType);
        }

        try {
            if (component instanceof JTextPane textPane) {
                DocumentIO.writeText(targetPath, textPane.getText(), doc.charset());
            } else if (component instanceof JTable table && table.getModel() instanceof CSVTableModel model) {
                boolean includeHeader = model.hasExplicitColumnNames();
                DocumentIO.writeCsv(targetPath, model, includeHeader, doc.charset());
            }
            if (!exportOnly) {
                store.update(index, doc.withSavedPath(targetPath, targetType));
            }
            updateStatusBar();
            return true;
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Failed to save file:\n" + ex.getMessage(),
                    "Save Error",
                    JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    private void closeCurrentDocument() {
        int index = contentPanel.getSelectedIndex();
        if (index < 0) {
            return;
        }
        OpenDocument doc = store.get(index);
        if (!doc.readOnly()) {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "Save changes to " + doc.fileName() + " before closing?",
                    "Close Document",
                    JOptionPane.YES_NO_CANCEL_OPTION);
            if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) {
                return;
            }
            if (choice == JOptionPane.YES_OPTION && !saveDocument(index, false)) {
                return;
            }
        }
        store.remove(index);
        updateStatusBar();
    }

    private void closeAllDocuments() {
        if (store.isEmpty()) {
            return;
        }
        boolean hasEditable = store.getAll().stream().anyMatch(d -> !d.readOnly());
        if (hasEditable) {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "Save all editable documents before closing?",
                    "Close All Documents",
                    JOptionPane.YES_NO_CANCEL_OPTION);
            if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) {
                return;
            }
            if (choice == JOptionPane.YES_OPTION) {
                saveAllDocuments();
            }
        }
        store.removeAll();
        updateStatusBar();
    }

    private void refreshCurrentDocument() {
        int index = contentPanel.getSelectedIndex();
        if (index >= 0) {
            store.refresh(index);
            updateStatusBar();
        }
    }

    private void toggleToolbarLabels() {
        showToolbarText = !showToolbarText;
        showToolbarTextMenuItem.setSelected(showToolbarText);
        updateToolbarLabels();
    }

    private void updateToolbarLabels() {
        for (Component comp : toolBar.getComponents()) {
            if (comp instanceof JButton button && button.getAction() != null) {
                String name = (String) button.getAction().getValue(Action.NAME);
                button.setText(showToolbarText ? name : null);
                button.setToolTipText(name);
            }
        }
    }

    private void updateStatusBar() {
        int index = contentPanel.getSelectedIndex();
        if (index < 0 || index >= store.size()) {
            statusLabel.setText("Ready — Open a CSV, TXT, or Apache Parquet file.");
            return;
        }
        OpenDocument doc = store.get(index);
        Component comp = contentPanel.getComponentAt(index);
        TabularWorkspacePanel ws = contentPanel.getWorkspaceAt(index);
        StringBuilder sb = new StringBuilder();
        sb.append(doc.backedByFile() ? doc.path().toString() : doc.fileName());
        sb.append("  |  Format: ").append(doc.type().name());
        if (doc.type() != DocumentType.PARQUET) {
            sb.append(" (").append(doc.charset().name()).append(')');
        }
        if (comp instanceof JTable table) {
            sb.append("  |  Rows: ").append(String.format("%,d", table.getRowCount()))
                    .append(", Columns: ").append(table.getColumnCount());
            if (table instanceof CSVTable csvTable && csvTable.isFastMode()) {
                sb.append("  |  Fast Mode");
            }
        }
        if (ws != null && ws.isTruncated()) {
            sb.append(String.format("  |  Capped at %,d rows", TabularData.DEFAULT_MAX_ROWS));
        }
        if (ws != null && ws.isQueryResultActive()) {
            sb.append("  |  SQL Query Result");
        } else if (ws != null && ws.isFastFilterActive()) {
            sb.append("  |  Filtered View");
        } else if (doc.readOnly()) {
            sb.append("  |  Read-Only (use Save As / Export CSV)");
        }
        statusLabel.setText(sb.toString());
    }

    private static Path ensureExtension(Path path, DocumentType type) {
        String fileName = path.getFileName() != null ? path.getFileName().toString() : "";
        if (!fileName.contains(".")) {
            return path.resolveSibling(fileName + type.dottedExtension());
        }
        return path;
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static Action action(
            String name, String iconFile, Integer mnemonic, KeyStroke accelerator, Runnable handler) {
        ImageIcon icon = iconFile != null ? IconLoader.load(iconFile) : null;
        AbstractAction act = new AbstractAction(name, icon) {
            @Override
            public void actionPerformed(ActionEvent e) {
                handler.run();
            }
        };
        if (mnemonic != null) {
            act.putValue(Action.MNEMONIC_KEY, mnemonic);
        }
        if (accelerator != null) {
            act.putValue(Action.ACCELERATOR_KEY, accelerator);
        }
        return act;
    }
}
