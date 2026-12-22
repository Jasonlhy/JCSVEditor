package jcsveditor.view;

import jcsveditor.model.DocumentStore;

import javax.swing.JTabbedPane;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Left sidebar combining the File Explorer tree and Opened Files list.
 */
public final class SidebarPanel extends JTabbedPane {
    private final OpenFilesPanel openFilesPanel;

    public SidebarPanel(DocumentStore store, Consumer<Path> onFileSelected) {
        super(JTabbedPane.TOP);
        FileExplorerPanel fileExplorerPanel = new FileExplorerPanel(onFileSelected);
        this.openFilesPanel = new OpenFilesPanel(store);

        addTab("File Explorer", fileExplorerPanel);
        addTab("Opened Files", openFilesPanel);
    }

    public OpenFilesPanel getOpenFilesPanel() {
        return openFilesPanel;
    }
}
