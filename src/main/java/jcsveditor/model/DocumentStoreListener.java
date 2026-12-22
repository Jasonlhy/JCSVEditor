package jcsveditor.model;

/**
 * Listener notified whenever {@link DocumentStore} state changes.
 */
@FunctionalInterface
public interface DocumentStoreListener {
    void onDocumentEvent(DocumentEvent event);
}
