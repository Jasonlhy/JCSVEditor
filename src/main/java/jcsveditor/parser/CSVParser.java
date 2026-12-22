package jcsveditor.parser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * RFC 4180-compatible CSV parser supporting quoted fields, escaped quotes ({@code ""}),
 * embedded line breaks, and CRLF/LF/CR line endings.
 */
public class CSVParser implements AutoCloseable {
    private final CSVTokenizer token;
    private String[][] results = new String[0][0];

    public CSVParser(CSVTokenizer token) {
        this.token = Objects.requireNonNull(token, "token must not be null");
    }

    public CSVParser(Path path) throws IOException {
        this(path, StandardCharsets.UTF_8);
    }

    public CSVParser(Path path, Charset charset) throws IOException {
        this.token = new CSVTokenizer(path, charset);
    }

    public CSVParser(String path) throws IOException {
        this(Path.of(path), StandardCharsets.UTF_8);
    }

    public CSVParser(File file) throws IOException {
        this(Objects.requireNonNull(file, "file must not be null").toPath(), StandardCharsets.UTF_8);
    }

    public String[][] getResults() {
        return results;
    }

    /**
     * Parses the entire CSV stream into a rectangular 2D string array.
     * Shorter rows are padded with empty strings ({@code ""}) so no cell is {@code null}.
     */
    public String[][] parse() throws IOException {
        List<List<String>> rowValues = new ArrayList<>();
        int maxCols = 0;

        while (true) {
            List<String> cellValues = parseLine();
            if (cellValues == null) {
                break;
            }
            rowValues.add(cellValues);
            if (cellValues.size() > maxCols) {
                maxCols = cellValues.size();
            }
            if (token.isEOF()) {
                break;
            }
        }

        results = new String[rowValues.size()][maxCols];
        for (int i = 0; i < rowValues.size(); i++) {
            Arrays.fill(results[i], "");
            List<String> row = rowValues.get(i);
            for (int j = 0; j < row.size(); j++) {
                results[i][j] = row.get(j);
            }
        }
        return results;
    }

    private List<String> parseLine() throws IOException {
        int first = token.next();
        if (first == -1) {
            // EOF immediately (empty file or trailing newline at EOF)
            return null;
        }
        if (token.isEOL()) {
            // Blank line
            return List.of("");
        }

        StringBuilder builder = new StringBuilder();
        List<String> cellValues = new ArrayList<>();

        if (token.peek() == ',') {
            cellValues.add("");
        }

        do {
            builder.setLength(0);
            char current = token.peek();

            if (current == '"') {
                token.next();
                readEscapedValue(builder);
                cellValues.add(builder.toString());
            } else if (current == ',') {
                token.next();
                while (!token.isEOL() && !token.isEOF() && token.peek() == ',') {
                    cellValues.add("");
                    token.next();
                }
                if (token.isEOL() || token.isEOF()) {
                    cellValues.add("");
                }
            } else {
                readNonEscapedValue(builder);
                cellValues.add(builder.toString());
            }
        } while (!token.isEOL() && !token.isEOF());

        return cellValues;
    }

    private void readNonEscapedValue(StringBuilder builder) throws IOException {
        boolean foundComma = false;
        while (!token.isEOL() && !token.isEOF() && !foundComma) {
            char c = token.peek();
            if (c == ',') {
                foundComma = true;
            } else {
                builder.append(c);
                token.next();
            }
        }
    }

    private void readEscapedValue(StringBuilder builder) throws IOException {
        boolean foundClosingQuote = false;
        while (!token.isEOF() && !foundClosingQuote) {
            char c = token.peek();
            if (c == '"') {
                token.next();
                if (!token.isEOL() && !token.isEOF() && token.peek() == '"') {
                    builder.append('"');
                    token.next();
                } else {
                    foundClosingQuote = true;
                }
            } else {
                if (token.isEOL()) {
                    builder.append('\n');
                } else {
                    builder.append(c);
                }
                token.next();
            }
        }
    }

    @Override
    public void close() throws IOException {
        token.close();
    }
}