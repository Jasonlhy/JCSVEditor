package jcsveditor.io;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Reads and writes plain text files using {@link Files} with explicit charset handling.
 */
public final class TextFileIO {
    private TextFileIO() {
    }

    public static String read(Path path) throws IOException {
        return read(path, StandardCharsets.UTF_8);
    }

    public static String read(Path path, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(charset, "charset must not be null");
        if (!Files.exists(path)) {
            return "";
        }
        return Files.readString(path, charset);
    }

    public static void write(Path path, String content, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(charset, "charset must not be null");
        Files.writeString(path, content == null ? "" : content, charset);
    }
}
