package jcsveditor.io;

import jcsveditor.model.DocumentType;
import jcsveditor.model.TabularData;

import javax.swing.table.TableModel;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Facade dispatching file read/write operations according to {@link DocumentType}.
 */
public final class DocumentIO {
    private DocumentIO() {
    }

    public static TabularData readTabular(Path path, DocumentType type, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(type, "type must not be null");
        return switch (type) {
            case CSV -> CsvFileIO.read(path, charset);
            case PARQUET -> ParquetFileIO.read(path);
            case TEXT -> throw new IllegalArgumentException("TEXT files are not tabular: " + path);
        };
    }

    public static String readText(Path path, Charset charset) throws IOException {
        return TextFileIO.read(path, charset);
    }

    public static void writeCsv(Path path, TableModel model, boolean includeHeader, Charset charset) throws IOException {
        CsvFileIO.write(path, model, includeHeader, charset);
    }

    public static void writeText(Path path, String content, Charset charset) throws IOException {
        TextFileIO.write(path, content, charset);
    }
}
