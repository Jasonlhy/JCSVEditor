package jcsveditor.query;

import jcsveditor.model.ColumnSchema;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure, Swing-free SQL completion engine providing context-aware suggestions
 * for dataset field/column names, table aliases, SQL keywords, and aggregate functions.
 */
public final class SqlCompletionEngine {

    public enum Kind {
        COLUMN("COL"),
        TABLE("TBL"),
        FUNCTION("FN"),
        KEYWORD("KW");

        private final String badge;

        Kind(String badge) {
            this.badge = badge;
        }

        public String badge() {
            return badge;
        }
    }

    public record CompletionItem(
            String label,
            String insertText,
            Kind kind,
            String detail
    ) {
    }

    public record CompletionContext(
            int replaceStart,
            int replaceEnd,
            String prefix,
            List<CompletionItem> items
    ) {
        public boolean isEmpty() {
            return items.isEmpty();
        }
    }

    private static final List<String> SQL_FUNCTIONS = List.of(
            "COUNT(*)", "COUNT(", "SUM(", "AVG(", "MIN(", "MAX(",
            "COALESCE(", "LOWER(", "UPPER(", "LENGTH(", "CAST("
    );

    private static final List<String> SQL_KEYWORDS = List.of(
            "SELECT", "FROM", "WHERE", "AND", "OR", "NOT",
            "ORDER BY", "GROUP BY", "HAVING", "LIMIT", "OFFSET",
            "DISTINCT", "AS", "IN", "BETWEEN", "LIKE", "ILIKE",
            "IS NULL", "IS NOT NULL", "ASC", "DESC", "CASE", "WHEN", "THEN", "ELSE", "END", "WITH"
    );

    private SqlCompletionEngine() {
    }

    /**
     * Computes ranked completion items at {@code caretPosition} within {@code text}.
     *
     * @param text          full text in the SQL query editor
     * @param caretPosition current caret offset (0..text.length())
     * @param columns       available column schemas (names + display types)
     * @param tableAlias    optional sanitized file table alias (in addition to {@code data})
     * @param includeAllOnEmptyPrefix when {@code true} (e.g. explicit Ctrl+Space), returns suggestions even when prefix is empty
     */
    public static CompletionContext suggest(
            String text,
            int caretPosition,
            List<ColumnSchema> columns,
            String tableAlias,
            boolean includeAllOnEmptyPrefix) {

        String safeText = text == null ? "" : text;
        int pos = Math.max(0, Math.min(caretPosition, safeText.length()));

        // Do not autocomplete inside single-quoted string literals
        if (isInsideSingleQuotes(safeText, pos)) {
            return new CompletionContext(pos, pos, "", List.of());
        }

        int tokenStart = pos;
        while (tokenStart > 0 && isIdentifierChar(safeText.charAt(tokenStart - 1))) {
            tokenStart--;
        }
        // Include an opening double quote in the replacement range if the user started typing `"col`
        boolean openedWithQuote = tokenStart > 0 && safeText.charAt(tokenStart - 1) == '"';
        int replaceStart = openedWithQuote ? tokenStart - 1 : tokenStart;
        String prefix = safeText.substring(tokenStart, pos);

        if (prefix.isEmpty() && !includeAllOnEmptyPrefix) {
            return new CompletionContext(replaceStart, pos, "", List.of());
        }

        boolean expectTable = isAfterFromOrJoin(safeText, replaceStart);
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);

        List<CompletionItem> columnsMatched = new ArrayList<>();
        List<CompletionItem> tablesMatched = new ArrayList<>();
        List<CompletionItem> functionsMatched = new ArrayList<>();
        List<CompletionItem> keywordsMatched = new ArrayList<>();

        // 1. Columns (field names)
        if (columns != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (ColumnSchema col : columns) {
                String name = col.name();
                if (name == null || name.isBlank() || !seen.add(name)) {
                    continue;
                }
                if (matches(name, lowerPrefix)) {
                    String insert = (openedWithQuote || needsQuoting(name)) ? quoteId(name) : name;
                    columnsMatched.add(new CompletionItem(name, insert, Kind.COLUMN, col.displayType()));
                }
            }
            sortMatches(columnsMatched, lowerPrefix);
        }

        // 2. Table names (data + sanitized file alias)
        List<String> tables = new ArrayList<>();
        tables.add(TabularQueryEngine.DEFAULT_TABLE_NAME);
        if (tableAlias != null && !tableAlias.isBlank()
                && !tableAlias.equalsIgnoreCase(TabularQueryEngine.DEFAULT_TABLE_NAME)) {
            tables.add(tableAlias);
        }
        for (String tbl : tables) {
            if (matches(tbl, lowerPrefix)) {
                tablesMatched.add(new CompletionItem(tbl, tbl, Kind.TABLE, "table"));
            }
        }
        sortMatches(tablesMatched, lowerPrefix);

        // 3. Functions & Keywords (skip when user explicitly typed opening double quote for a field name)
        if (!openedWithQuote && !expectTable) {
            for (String fn : SQL_FUNCTIONS) {
                if (matches(fn, lowerPrefix)) {
                    functionsMatched.add(new CompletionItem(fn, fn, Kind.FUNCTION, "function"));
                }
            }
            sortMatches(functionsMatched, lowerPrefix);

            for (String kw : SQL_KEYWORDS) {
                if (matches(kw, lowerPrefix)) {
                    keywordsMatched.add(new CompletionItem(kw, kw, Kind.KEYWORD, "keyword"));
                }
            }
            sortMatches(keywordsMatched, lowerPrefix);
        }

        List<CompletionItem> combined = new ArrayList<>();
        if (expectTable) {
            combined.addAll(tablesMatched);
            combined.addAll(columnsMatched);
        } else {
            // Prioritize field/column names first for effortless field autocompletion
            combined.addAll(columnsMatched);
            combined.addAll(tablesMatched);
            combined.addAll(functionsMatched);
            combined.addAll(keywordsMatched);
        }

        return new CompletionContext(replaceStart, pos, prefix, List.copyOf(combined));
    }

    private static boolean matches(String candidate, String lowerPrefix) {
        if (lowerPrefix.isEmpty()) {
            return true;
        }
        return candidate.toLowerCase(Locale.ROOT).contains(lowerPrefix);
    }

    private static void sortMatches(List<CompletionItem> items, String lowerPrefix) {
        if (lowerPrefix.isEmpty()) {
            return;
        }
        items.sort(Comparator
                .comparing((CompletionItem item) -> !item.label().toLowerCase(Locale.ROOT).startsWith(lowerPrefix))
                .thenComparing(CompletionItem::label, String.CASE_INSENSITIVE_ORDER));
    }

    private static boolean isIdentifierChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static boolean needsQuoting(String name) {
        return !name.matches("[A-Za-z_][A-Za-z0-9_]*");
    }

    private static String quoteId(String name) {
        return '"' + name.replace("\"", "\"\"") + '"';
    }

    private static boolean isInsideSingleQuotes(String text, int caretPos) {
        boolean inSingle = false;
        for (int i = 0; i < caretPos; i++) {
            if (text.charAt(i) == '\'') {
                if (inSingle && i + 1 < caretPos && text.charAt(i + 1) == '\'') {
                    i++; // Escaped quote ''
                } else {
                    inSingle = !inSingle;
                }
            }
        }
        return inSingle;
    }

    private static boolean isAfterFromOrJoin(String text, int tokenStart) {
        String before = text.substring(0, tokenStart).trim();
        if (before.isEmpty()) {
            return false;
        }
        int lastWordEnd = before.length();
        int lastWordStart = lastWordEnd;
        while (lastWordStart > 0 && Character.isLetter(before.charAt(lastWordStart - 1))) {
            lastWordStart--;
        }
        String lastWord = before.substring(lastWordStart, lastWordEnd).toUpperCase(Locale.ROOT);
        return "FROM".equals(lastWord) || "JOIN".equals(lastWord);
    }
}
