package jcsveditor.model;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentStoreTest {

    @Test
    void detectsSupportedDocumentTypesCaseInsensitively() {
        assertEquals(Optional.of(DocumentType.CSV), DocumentType.fromFileName("data.CSV"));
        assertEquals(Optional.of(DocumentType.TEXT), DocumentType.fromFileName("notes.txt"));
        assertEquals(Optional.of(DocumentType.PARQUET), DocumentType.fromFileName("events.PARQUET"));
        assertEquals(Optional.empty(), DocumentType.fromFileName("image.png"));
        assertEquals(Optional.empty(), DocumentType.fromFileName("noextension"));

        assertTrue(DocumentType.CSV.isEditable());
        assertTrue(DocumentType.CSV.isTabular());
        assertTrue(DocumentType.TEXT.isEditable());
        assertFalse(DocumentType.TEXT.isTabular());
        assertFalse(DocumentType.PARQUET.isEditable());
        assertTrue(DocumentType.PARQUET.isTabular());
    }

    @Test
    void notifiesListenersAndTracksDocuments() {
        DocumentStore store = new DocumentStore();
        List<DocumentEvent> events = new ArrayList<>();
        store.addListener(events::add);

        OpenDocument unsavedCsv = store.addNewDocument(DocumentType.CSV);
        assertFalse(unsavedCsv.backedByFile());
        assertFalse(unsavedCsv.readOnly());

        Path parquetPath = Path.of("sample/employees.parquet");
        OpenDocument parquetDoc = store.addExistingFile(parquetPath);
        assertTrue(parquetDoc.backedByFile());
        assertTrue(parquetDoc.readOnly());
        assertTrue(parquetDoc.displayName().contains("[Read-Only]"));
        assertTrue(store.containsPath(parquetPath));
        assertEquals(1, store.indexOfPath(parquetPath));

        store.refresh(1);
        store.remove(0);
        assertEquals(1, store.size());

        store.removeAll();
        assertTrue(store.isEmpty());

        assertEquals(
                List.of(
                        DocumentEvent.Type.ADDED,
                        DocumentEvent.Type.ADDED,
                        DocumentEvent.Type.REFRESHED,
                        DocumentEvent.Type.REMOVED,
                        DocumentEvent.Type.CLEARED),
                events.stream().map(DocumentEvent::type).toList());
    }

    @Test
    void rejectsUnsupportedFileTypesAndReadOnlyNewDocuments() {
        DocumentStore store = new DocumentStore();
        assertThrows(IllegalArgumentException.class, () -> store.addExistingFile(Path.of("archive.zip")));
        assertThrows(IllegalArgumentException.class, () -> store.addNewDocument(DocumentType.PARQUET));
    }
}
