package jcsveditor.query;

import jcsveditor.analytics.DataProfiler;
import jcsveditor.model.ColumnSchema;
import jcsveditor.model.TabularData;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Executes read-only ANSI SQL queries against in-memory {@link TabularData} (Parquet or CSV)
 * using an isolated ephemeral H2 database.
 *
 * <p>The dataset is always exposed as table {@code data} (and optionally an alias matching
 * the file's base name). If the user enters a bare filter predicate such as
 * {@code salary > 120000 AND active = true}, it is automatically expanded to
 * {@code SELECT * FROM data WHERE salary > 120000 AND active = true}.</p>
 */
public final class TabularQueryEngine {
    public static final String DEFAULT_TABLE_NAME = "data";

    private static final String H2_URL =
            "jdbc:h2:mem:;DATABASE_TO_UPPER=false;CASE_INSENSITIVE_IDENTIFIERS=TRUE";

    private static final Pattern FORBIDDEN_FUNCTIONS = Pattern.compile(
            "(?i)\\b(CSVREAD|CSVWRITE|FILE_READ|FILE_WRITE|LINK_SCHEMA|RUNSCRIPT|SCRIPT|BACKUP)\\s*\\(");

    private TabularQueryEngine() {
    }

    public static QueryResult execute(TabularData source, String queryInput) throws QueryException {
        return execute(source, queryInput, null);
    }

    public static QueryResult execute(TabularData source, String queryInput, String tableAlias) throws QueryException {
        Objects.requireNonNull(source, "source must not be null");
        String normalizedSql = normalizeAndValidateSql(queryInput);

        long startNanos = System.nanoTime();
        List<ColumnSchema> schemas = DataProfiler.inferSchemas(source);
        int colCount = source.columnCount();
        List<String> colNames = resolveColumnNames(source, colCount);
        List<SqlColumnKind> colKinds = new ArrayList<>(colCount);
        for (int i = 0; i < colCount; i++) {
            String type = i < schemas.size() ? schemas.get(i).displayType() : "TEXT";
            colKinds.add(mapSqlKind(type));
        }

        try (Connection conn = DriverManager.getConnection(H2_URL, "sa", "")) {
            createAndPopulateTable(conn, source, colNames, colKinds, tableAlias);
            TabularData resultData = runSelect(conn, normalizedSql);
            long elapsedMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            return new QueryResult(resultData, normalizedSql, elapsedMs);
        } catch (SQLException ex) {
            throw new QueryException(cleanSqlError(ex), ex);
        }
    }

    static String normalizeAndValidateSql(String rawInput) throws QueryException {
        if (rawInput == null || rawInput.isBlank()) {
            return "SELECT * FROM " + DEFAULT_TABLE_NAME;
        }
        String trimmed = rawInput.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            return "SELECT * FROM " + DEFAULT_TABLE_NAME;
        }

        // Reject multi-statement batches (ignoring semicolons inside single-quoted string literals)
        if (containsUnquotedSemicolon(trimmed)) {
            throw new QueryException("Only a single read-only SQL statement is allowed.");
        }

        String upper = trimmed.toUpperCase(Locale.ROOT);
        boolean startsWithReadKeyword = upper.startsWith("SELECT ")
                || upper.startsWith("SELECT\n")
                || upper.startsWith("SELECT\t")
                || upper.startsWith("WITH ")
                || upper.startsWith("WITH\n")
                || upper.startsWith("VALUES ")
                || upper.startsWith("EXPLAIN ");

        String sql;
        if (startsWithReadKeyword) {
            sql = trimmed;
        } else if (startsWithForbiddenStatement(upper)) {
            throw new QueryException("Only read-only SELECT queries or WHERE filter expressions are allowed.");
        } else {
            sql = "SELECT * FROM " + DEFAULT_TABLE_NAME + " WHERE " + trimmed;
        }

        if (FORBIDDEN_FUNCTIONS.matcher(sql).find()) {
            throw new QueryException("File-system SQL functions are disabled for safety.");
        }
        return sql;
    }

    private static boolean startsWithForbiddenStatement(String upper) {
        String[] forbidden = {
                "INSERT", "UPDATE", "DELETE", "DROP", "ALTER", "CREATE", "MERGE",
                "TRUNCATE", "CALL", "EXEC", "GRANT", "REVOKE", "SET", "SHUTDOWN", "RUNSCRIPT"
        };
        for (String kw : forbidden) {
            if (upper.equals(kw) || upper.startsWith(kw + " ") || upper.startsWith(kw + "\t") || upper.startsWith(kw + "\n")) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsUnquotedSemicolon(String sql) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            } else if (c == ';' && !inSingle && !inDouble) {
                return true;
            }
        }
        return false;
    }

    private static void createAndPopulateTable(
            Connection conn,
            TabularData source,
            List<String> colNames,
            List<SqlColumnKind> colKinds,
            String tableAlias) throws SQLException {

        int colCount = colNames.size();
        if (colCount == 0) {
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE TABLE " + quoteId(DEFAULT_TABLE_NAME) + " (\"_empty\" VARCHAR)");
            }
            return;
        }

        StringBuilder ddl = new StringBuilder("CREATE TABLE ")
                .append(quoteId(DEFAULT_TABLE_NAME))
                .append(" (");
        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < colCount; i++) {
            if (i > 0) {
                ddl.append(", ");
                placeholders.append(", ");
            }
            ddl.append(quoteId(colNames.get(i))).append(' ').append(colKinds.get(i).h2Type);
            placeholders.append('?');
        }
        ddl.append(')');

        try (Statement st = conn.createStatement()) {
            st.execute(ddl.toString());
            String sanitizedAlias = sanitizeTableAlias(tableAlias);
            if (sanitizedAlias != null && !sanitizedAlias.equalsIgnoreCase(DEFAULT_TABLE_NAME)) {
                st.execute("CREATE VIEW " + quoteId(sanitizedAlias)
                        + " AS SELECT * FROM " + quoteId(DEFAULT_TABLE_NAME));
            }
        }

        if (source.rowCount() == 0) {
            return;
        }

        String insertSql = "INSERT INTO " + quoteId(DEFAULT_TABLE_NAME) + " VALUES (" + placeholders + ")";
        conn.setAutoCommit(false);
        try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
            int batchCount = 0;
            for (List<String> row : source.rows()) {
                for (int c = 0; c < colCount; c++) {
                    String value = c < row.size() ? row.get(c) : "";
                    bindValue(ps, c + 1, value, colKinds.get(c));
                }
                ps.addBatch();
                batchCount++;
                if (batchCount % 1000 == 0) {
                    ps.executeBatch();
                }
            }
            ps.executeBatch();
            conn.commit();
        } finally {
            conn.setAutoCommit(true);
        }
    }

    private static void bindValue(PreparedStatement ps, int paramIndex, String raw, SqlColumnKind kind) throws SQLException {
        if (raw == null || raw.isEmpty()) {
            ps.setNull(paramIndex, kind.jdbcType);
            return;
        }
        String trimmed = raw.trim();
        try {
            switch (kind) {
                case BIGINT -> ps.setLong(paramIndex, Long.parseLong(trimmed));
                case DOUBLE -> ps.setDouble(paramIndex, Double.parseDouble(trimmed));
                case DECIMAL -> ps.setBigDecimal(paramIndex, new BigDecimal(trimmed));
                case BOOLEAN -> ps.setBoolean(paramIndex, Boolean.parseBoolean(trimmed));
                case DATE -> ps.setDate(paramIndex, Date.valueOf(LocalDate.parse(trimmed)));
                case VARCHAR -> ps.setString(paramIndex, raw);
            }
        } catch (RuntimeException ex) {
            // Gracefully fall back to NULL if an unexpected non-conforming cell appears in an inferred column
            ps.setNull(paramIndex, kind.jdbcType);
        }
    }

    private static TabularData runSelect(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();

            List<String> headers = new ArrayList<>(cols);
            List<ColumnSchema> resultSchemas = new ArrayList<>(cols);
            for (int c = 1; c <= cols; c++) {
                String label = meta.getColumnLabel(c);
                String typeName = meta.getColumnTypeName(c);
                headers.add(label);
                resultSchemas.add(ColumnSchema.inferred(label, simplifyH2Type(typeName)));
            }

            List<List<String>> rows = new ArrayList<>();
            while (rs.next()) {
                List<String> row = new ArrayList<>(cols);
                for (int c = 1; c <= cols; c++) {
                    Object obj = rs.getObject(c);
                    row.add(formatSqlValue(obj));
                }
                rows.add(row);
            }
            return new TabularData(headers, rows, true, resultSchemas, null);
        }
    }

    private static String formatSqlValue(Object obj) {
        if (obj == null) {
            return "";
        }
        if (obj instanceof BigDecimal bd) {
            return bd.stripTrailingZeros().scale() <= 0
                    ? bd.toPlainString()
                    : bd.toPlainString();
        }
        return obj.toString();
    }

    private static String simplifyH2Type(String typeName) {
        if (typeName == null || typeName.isBlank()) {
            return "TEXT";
        }
        String upper = typeName.toUpperCase(Locale.ROOT);
        if (upper.contains("CHAR") || upper.contains("CLOB")) {
            return "STRING";
        }
        if (upper.contains("BIGINT") || upper.contains("INT")) {
            return "INT64";
        }
        if (upper.contains("DEC") || upper.contains("NUMERIC")) {
            return "DECIMAL";
        }
        if (upper.contains("DOUBLE") || upper.contains("FLOAT") || upper.contains("REAL")) {
            return "DOUBLE";
        }
        return upper;
    }

    private static List<String> resolveColumnNames(TabularData source, int colCount) {
        List<String> names = new ArrayList<>(colCount);
        for (int c = 0; c < colCount; c++) {
            String candidate = (c < source.columnNames().size() && !source.columnNames().get(c).isBlank())
                    ? source.columnNames().get(c)
                    : spreadsheetColumnName(c);
            names.add(candidate);
        }
        return names;
    }

    private static String spreadsheetColumnName(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return sb.toString();
    }

    public static String sanitizeTableAlias(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return null;
        }
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        String sanitized = base.replaceAll("[^A-Za-z0-9_]", "_");
        if (sanitized.isEmpty() || Character.isDigit(sanitized.charAt(0))) {
            sanitized = "t_" + sanitized;
        }
        return sanitized;
    }

    private static String quoteId(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    private static String cleanSqlError(SQLException ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return "SQL query failed.";
        }
        int sqlStmtIdx = msg.indexOf("SQL statement:");
        if (sqlStmtIdx > 0) {
            msg = msg.substring(0, sqlStmtIdx).trim();
        }
        return msg;
    }

    private static SqlColumnKind mapSqlKind(String displayType) {
        if (displayType == null) {
            return SqlColumnKind.VARCHAR;
        }
        String upper = displayType.toUpperCase(Locale.ROOT);
        if (upper.equals("INTEGER") || upper.equals("INT8") || upper.equals("INT16")
                || upper.equals("INT32") || upper.equals("INT64")
                || upper.equals("UINT8") || upper.equals("UINT16") || upper.equals("UINT32")) {
            return SqlColumnKind.BIGINT;
        }
        if (upper.equals("FLOAT") || upper.equals("DOUBLE")) {
            return SqlColumnKind.DOUBLE;
        }
        if (upper.startsWith("DECIMAL")) {
            return SqlColumnKind.DECIMAL;
        }
        if (upper.equals("BOOLEAN")) {
            return SqlColumnKind.BOOLEAN;
        }
        if (upper.equals("DATE")) {
            return SqlColumnKind.DATE;
        }
        return SqlColumnKind.VARCHAR;
    }

    private enum SqlColumnKind {
        BIGINT("BIGINT", Types.BIGINT),
        DOUBLE("DOUBLE", Types.DOUBLE),
        DECIMAL("DECIMAL(38, 10)", Types.DECIMAL),
        BOOLEAN("BOOLEAN", Types.BOOLEAN),
        DATE("DATE", Types.DATE),
        VARCHAR("VARCHAR", Types.VARCHAR);

        final String h2Type;
        final int jdbcType;

        SqlColumnKind(String h2Type, int jdbcType) {
            this.h2Type = h2Type;
            this.jdbcType = jdbcType;
        }
    }
}
