package jcsveditor.model;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Supported document formats in JCSVEditor.
 */
public enum DocumentType {
    CSV("csv", "CSV Files (*.csv)", true, true),
    TEXT("txt", "Plain Text Files (*.txt)", false, true),
    PARQUET("parquet", "Apache Parquet Files (*.parquet)", true, false);

    private final String extension;
    private final String filterDescription;
    private final boolean tabular;
    private final boolean editable;

    DocumentType(String extension, String filterDescription, boolean tabular, boolean editable) {
        this.extension = extension;
        this.filterDescription = filterDescription;
        this.tabular = tabular;
        this.editable = editable;
    }

    public String extension() {
        return extension;
    }

    public String dottedExtension() {
        return "." + extension;
    }

    public String filterDescription() {
        return filterDescription;
    }

    /**
     * Returns {@code true} if the format is displayed in a table view.
     */
    public boolean isTabular() {
        return tabular;
    }

    /**
     * Returns {@code true} if the format can be edited and saved back directly.
     */
    public boolean isEditable() {
        return editable;
    }

    public static Optional<DocumentType> fromPath(Path path) {
        if (path == null || path.getFileName() == null) {
            return Optional.empty();
        }
        return fromFileName(path.getFileName().toString());
    }

    public static Optional<DocumentType> fromFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return Optional.empty();
        }
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            return Optional.empty();
        }
        String ext = fileName.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
        for (DocumentType type : values()) {
            if (type.extension.equals(ext)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }

    public static boolean isSupportedFile(Path path) {
        return fromPath(path).isPresent();
    }

    public static String[] allExtensions() {
        DocumentType[] types = values();
        String[] extensions = new String[types.length];
        for (int i = 0; i < types.length; i++) {
            extensions[i] = types[i].extension;
        }
        return extensions;
    }
}
