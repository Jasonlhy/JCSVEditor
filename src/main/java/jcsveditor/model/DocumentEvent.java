package jcsveditor.model;

/**
 * Typed event emitted by {@link DocumentStore} when the set of open documents changes.
 */
public record DocumentEvent(
        Type type,
        int index,
        OpenDocument document
) {
    public enum Type {
        ADDED,
        REMOVED,
        UPDATED,
        CLEARED,
        REFRESHED
    }
}
