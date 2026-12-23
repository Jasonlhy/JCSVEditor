package jcsveditor.parser;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Character-level streaming tokenizer for CSV inputs using a 64 KB buffer for fast large-file reading.
 * Handles Windows ({@code \r\n}), Unix ({@code \n}), and legacy Mac ({@code \r}) line endings
 * and strips a leading UTF-8 Byte Order Mark (BOM) when present.
 */
public class CSVTokenizer implements AutoCloseable {
    private static final int BUFFER_SIZE = 65_536;
    private static final int CARRIAGE_RETURN = '\r';
    private static final int NEW_LINE = '\n';
    private static final int UTF8_BOM = '\uFEFF';

    private final BufferedReader reader;
    private boolean eol;
    private boolean started;
    private int currentChar = 0;

    public CSVTokenizer(BufferedReader reader) {
        this.reader = Objects.requireNonNull(reader, "reader must not be null");
    }

    public CSVTokenizer(Path path) throws IOException {
        this(path, StandardCharsets.UTF_8);
    }

    public CSVTokenizer(Path path, Charset charset) throws IOException {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(charset, "charset must not be null");
        this.reader = new BufferedReader(
                new InputStreamReader(Files.newInputStream(path), charset),
                BUFFER_SIZE);
    }

    public CSVTokenizer(String path) throws IOException {
        this(Path.of(path), StandardCharsets.UTF_8);
    }

    public CSVTokenizer(File file) throws IOException {
        this(Objects.requireNonNull(file, "file must not be null").toPath(), StandardCharsets.UTF_8);
    }

    public boolean isEOF() {
        return currentChar == -1;
    }

    public boolean isEOL() {
        return eol;
    }

    public char peek() {
        return (char) currentChar;
    }

    /**
     * Reads the next character from the stream, collapsing {@code \r\n} into a single EOL transition.
     */
    public int next() throws IOException {
        int previousChar = currentChar;
        currentChar = reader.read();

        if (!started) {
            started = true;
            if (currentChar == UTF8_BOM) {
                currentChar = reader.read();
            }
        }

        if (eol && previousChar == CARRIAGE_RETURN && currentChar == NEW_LINE) {
            currentChar = reader.read();
        }
        eol = (currentChar == CARRIAGE_RETURN) || (currentChar == NEW_LINE);
        return currentChar;
    }

    @Override
    public void close() throws IOException {
        reader.close();
    }
}