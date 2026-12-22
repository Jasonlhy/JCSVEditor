package jcsveditor.model;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Observable model tracking all currently open documents.
 * Replaces the legacy {@code java.util.Observable}-based {@code FileRecord}.
 */
public class DocumentStore {
    private final List<OpenDocument> documents = new ArrayList<>();
    private final List<DocumentStoreListener> listeners = new CopyOnWriteArrayList<>();
    private int newFileCounter = 1;

    public void addListener(DocumentStoreListener listener) {
        Objects.requireNonNull(listener, "listener must not be null");
        listeners.add(listener);
    }

    public void removeListener(DocumentStoreListener listener) {
        listeners.remove(listener);
    }

    public OpenDocument addNewDocument(DocumentType type) {
        Objects.requireNonNull(type, "type must not be null");
        String name = "Untitled " + newFileCounter++ + type.dottedExtension();
        OpenDocument document = OpenDocument.newUnsaved(name, type);
        documents.add(document);
        int index = documents.size() - 1;
        fireEvent(new DocumentEvent(DocumentEvent.Type.ADDED, index, document));
        return document;
    }

    public OpenDocument addExistingFile(Path path) {
        return addExistingFile(path, StandardCharsets.UTF_8);
    }

    public OpenDocument addExistingFile(Path path, Charset charset) {
        Objects.requireNonNull(path, "path must not be null");
        DocumentType type = DocumentType.fromPath(path)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported file type: " + path));
        OpenDocument document = OpenDocument.existing(path, type, charset);
        documents.add(document);
        int index = documents.size() - 1;
        fireEvent(new DocumentEvent(DocumentEvent.Type.ADDED, index, document));
        return document;
    }

    public boolean containsPath(Path path) {
        Objects.requireNonNull(path, "path must not be null");
        return indexOfPath(path) >= 0;
    }

    public int indexOfPath(Path path) {
        Objects.requireNonNull(path, "path must not be null");
        Path normalized = path.toAbsolutePath().normalize();
        for (int i = 0; i < documents.size(); i++) {
            OpenDocument doc = documents.get(i);
            if (doc.backedByFile() && doc.path().equals(normalized)) {
                return i;
            }
        }
        return -1;
    }

    public OpenDocument get(int index) {
        return documents.get(index);
    }

    public List<OpenDocument> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(documents));
    }

    public int size() {
        return documents.size();
    }

    public boolean isEmpty() {
        return documents.isEmpty();
    }

    public OpenDocument update(int index, OpenDocument updated) {
        Objects.requireNonNull(updated, "updated must not be null");
        documents.set(index, updated);
        fireEvent(new DocumentEvent(DocumentEvent.Type.UPDATED, index, updated));
        return updated;
    }

    public OpenDocument remove(int index) {
        OpenDocument removed = documents.remove(index);
        fireEvent(new DocumentEvent(DocumentEvent.Type.REMOVED, index, removed));
        return removed;
    }

    public void removeAll() {
        if (documents.isEmpty()) {
            return;
        }
        documents.clear();
        fireEvent(new DocumentEvent(DocumentEvent.Type.CLEARED, -1, null));
    }

    public void refresh(int index) {
        if (index < 0 || index >= documents.size()) {
            return;
        }
        fireEvent(new DocumentEvent(DocumentEvent.Type.REFRESHED, index, documents.get(index)));
    }

    private void fireEvent(DocumentEvent event) {
        for (DocumentStoreListener listener : listeners) {
            listener.onDocumentEvent(event);
        }
    }
}
