package jcsveditor.view;

import jcsveditor.model.DocumentEvent;
import jcsveditor.model.DocumentStore;
import jcsveditor.model.DocumentStoreListener;

import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;

/**
 * Displays the list of currently open documents, synchronized with {@link DocumentStore}.
 */
public final class OpenFilesPanel extends JPanel implements DocumentStoreListener {
    private final DefaultListModel<String> listModel;
    private final JList<String> fileList;

    public OpenFilesPanel(DocumentStore store) {
        setLayout(new BorderLayout());
        this.listModel = new DefaultListModel<>();
        this.fileList = new JList<>(listModel);
        add(new JScrollPane(fileList), BorderLayout.CENTER);
        store.addListener(this);
    }

    public JList<String> getFileList() {
        return fileList;
    }

    @Override
    public void onDocumentEvent(DocumentEvent event) {
        switch (event.type()) {
            case ADDED -> listModel.addElement(event.document().displayName());
            case REMOVED -> {
                if (event.index() >= 0 && event.index() < listModel.size()) {
                    listModel.remove(event.index());
                }
            }
            case UPDATED -> {
                if (event.index() >= 0 && event.index() < listModel.size()) {
                    listModel.set(event.index(), event.document().displayName());
                }
            }
            case CLEARED -> listModel.clear();
            case REFRESHED -> {
                // No change to list labels.
            }
        }
    }
}
