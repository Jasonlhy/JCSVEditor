package jcsveditor.model;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Metadata for an open document tab/window in the editor.
 */
public record OpenDocument(
        Path path,
        DocumentType type,
        boolean backedByFile,
        boolean readOnly,
        Charset charset
) {
    public OpenDocument {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(charset, "charset must not be null");
    }

    public static OpenDocument newUnsaved(String displayFileName, DocumentType type) {
        if (!type.isEditable()) {
            throw new IllegalArgumentException("Cannot create an unsaved document for read-only format: " + type);
        }
        return new OpenDocument(Path.of(displayFileName), type, false, false, StandardCharsets.UTF_8);
    }

    public static OpenDocument existing(Path path, DocumentType type) {
        return existing(path, type, StandardCharsets.UTF_8);
    }

    public static OpenDocument existing(Path path, DocumentType type, Charset charset) {
        Path normalized = path.toAbsolutePath().normalize();
        return new OpenDocument(normalized, type, true, !type.isEditable(), charset);
    }

    public String displayName() {
        Path fileName = path.getFileName();
        String baseName = fileName != null ? fileName.toString() : path.toString();
        return readOnly ? baseName + " [Read-Only]" : baseName;
    }

    public String fileName() {
        Path fileName = path.getFileName();
        return fileName != null ? fileName.toString() : path.toString();
    }

    public OpenDocument withSavedPath(Path newPath, DocumentType newType) {
        Path normalized = newPath.toAbsolutePath().normalize();
        return new OpenDocument(normalized, newType, true, !newType.isEditable(), charset);
    }

    public OpenDocument withCharset(Charset newCharset) {
        return new OpenDocument(path, type, backedByFile, readOnly, newCharset);
    }
}
