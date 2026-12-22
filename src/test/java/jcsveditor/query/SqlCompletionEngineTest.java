package jcsveditor.query;

import jcsveditor.model.ColumnSchema;
import jcsveditor.query.SqlCompletionEngine.CompletionContext;
import jcsveditor.query.SqlCompletionEngine.CompletionItem;
import jcsveditor.query.SqlCompletionEngine.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlCompletionEngineTest {

    private static final List<ColumnSchema> SAMPLE_COLUMNS = List.of(
            ColumnSchema.inferred("employee_id", "STRING"),
            ColumnSchema.inferred("name", "STRING"),
            ColumnSchema.inferred("department", "STRING"),
            ColumnSchema.inferred("hire_date", "DATE"),
            ColumnSchema.inferred("salary", "DECIMAL(10,2)"),
            ColumnSchema.inferred("active", "BOOLEAN"),
            ColumnSchema.inferred("first name", "STRING")
    );

    @Test
    void prioritizesMatchingFieldNamesWithTypes() {
        String sql = "SELECT emp";
        CompletionContext ctx = SqlCompletionEngine.suggest(sql, sql.length(), SAMPLE_COLUMNS, "employees", false);

        assertFalse(ctx.isEmpty());
        assertEquals(7, ctx.replaceStart());
        assertEquals(10, ctx.replaceEnd());

        CompletionItem first = ctx.items().get(0);
        assertEquals("employee_id", first.label());
        assertEquals("employee_id", first.insertText());
        assertEquals(Kind.COLUMN, first.kind());
        assertEquals("STRING", first.detail());
    }

    @Test
    void prioritizesTablesImmediatelyAfterFrom() {
        String sql = "SELECT * FROM ";
        CompletionContext ctx = SqlCompletionEngine.suggest(sql, sql.length(), SAMPLE_COLUMNS, "employees", true);

        assertFalse(ctx.isEmpty());
        assertEquals(Kind.TABLE, ctx.items().get(0).kind());
        assertEquals("data", ctx.items().get(0).label());
        assertEquals(Kind.TABLE, ctx.items().get(1).kind());
        assertEquals("employees", ctx.items().get(1).label());
    }

    @Test
    void quotesFieldNamesContainingSpaces() {
        String sql = "SELECT fir";
        CompletionContext ctx = SqlCompletionEngine.suggest(sql, sql.length(), SAMPLE_COLUMNS, "employees", false);

        CompletionItem match = ctx.items().stream()
                .filter(i -> i.label().equals("first name"))
                .findFirst()
                .orElseThrow();
        assertEquals("\"first name\"", match.insertText());

        String quotedSql = "SELECT \"sal";
        CompletionContext quotedCtx = SqlCompletionEngine.suggest(quotedSql, quotedSql.length(), SAMPLE_COLUMNS, "employees", false);
        assertEquals(7, quotedCtx.replaceStart()); // includes opening quote
        assertEquals("\"salary\"", quotedCtx.items().get(0).insertText());
    }

    @Test
    void listsAllFieldsOnExplicitCtrlSpaceWithEmptyPrefix() {
        String sql = "SELECT * FROM data WHERE ";
        CompletionContext passive = SqlCompletionEngine.suggest(sql, sql.length(), SAMPLE_COLUMNS, "employees", false);
        assertTrue(passive.isEmpty());

        CompletionContext explicit = SqlCompletionEngine.suggest(sql, sql.length(), SAMPLE_COLUMNS, "employees", true);
        assertFalse(explicit.isEmpty());
        assertEquals(Kind.COLUMN, explicit.items().get(0).kind());
        assertEquals("employee_id", explicit.items().get(0).label());
    }

    @Test
    void suppressesCompletionInsideSingleQuotedStringLiterals() {
        String sql = "SELECT * FROM data WHERE department = 'Eng";
        CompletionContext ctx = SqlCompletionEngine.suggest(sql, sql.length(), SAMPLE_COLUMNS, "employees", true);
        assertTrue(ctx.isEmpty());
    }
}
