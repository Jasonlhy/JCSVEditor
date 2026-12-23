package jcsveditor.parser;

import jcsveditor.io.StringPool;
import jcsveditor.model.TabularData;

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
 * Streaming RFC 4180-compatible CSV parser supporting quoted fields, escaped quotes ({@code ""}),
 * embedded line breaks, CRLF/LF/CR line endings, and up to 3,000,000 rows with low heap overhead.
 */
public class CSVParser implements AutoCloseable {
    private final CSVTokenizer token;
    private String[][] results = new String[0][0];
    private boolean truncated = false;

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

    public boolean isTruncated() {
        return truncated;
    }

    /**
     * Parses up to {@link TabularData#DEFAULT_MAX_ROWS} rows into a rectangular 2D string array.
     */
    public String[][] parse() throws IOException {
        return parse(TabularData.DEFAULT_MAX_ROWS);
    }

    /**
     * Parses up to {@code maxRows} rows into a rectangular 2D string array.
     * Shorter rows are padded with empty strings ({@code ""}) so no cell is {@code null}.
     */
    public String[][] parse(int maxRows) throws IOException {
        if (maxRows < 0) {
            throw new IllegalArgumentException("maxRows must be non-negative: " + maxRows);
        }
        List<String[]> rows = new ArrayList<>(1024);
        List<String> rowBuffer = new ArrayList<>(32);
        StringBuilder cellBuilder = new StringBuilder(64);
        StringPool stringPool = new StringPool();

        int maxCols = 0;
        boolean hasMoreRows = false;

        while (true) {
            rowBuffer.clear();
            boolean hasRow = parseLine(rowBuffer, cellBuilder, stringPool);
            if (!hasRow) {
                break;
            }
            if (rows.size() >= maxRows) {
                hasMoreRows = true;
                break;
            }
            String[] rowArr = rowBuffer.toArray(String[]::new);
            rows.add(rowArr);
            if (rowArr.length > maxCols) {
                maxCols = rowArr.length;
            }
            if (token.isEOF()) {
                break;
            }
        }

        truncated = hasMoreRows;
        int rowCount = rows.size();
        results = new String[rowCount][];
        for (int i = 0; i < rowCount; i++) {
            String[] row = rows.get(i);
            if (row.length == maxCols) {
                results[i] = row;
            } else {
                String[] padded = Arrays.copyOf(row, maxCols);
                Arrays.fill(padded, row.length, maxCols, "");
                results[i] = padded;
            }
        }
        return results;
    }

    private boolean parseLine(List<String> cellValues, StringBuilder builder, StringPool pool) throws IOException {
        int first = token.next();
        if (first == -1) {
            return false;
        }
        if (token.isEOL()) {
            cellValues.add("");
            return true;
        }

        if (token.peek() == ',') {
            cellValues.add("");
        }

        do {
            builder.setLength(0);
            char current = token.peek();

            if (current == '"') {
                token.next();
                readEscapedValue(builder);
                cellValues.add(pool.deduplicate(cellValues.size(), builder.toString()));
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
                cellValues.add(pool.deduplicate(cellValues.size(), builder.toString()));
            }
        } while (!token.isEOL() && !token.isEOF());

        return true;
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