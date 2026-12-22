package jcsveditor.query;

import jcsveditor.io.ParquetFileIO;
import jcsveditor.model.TabularData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabularQueryEngineTest {

    @Test
    void executesSqlSelectFilterAndAggregationOnParquet() throws IOException, QueryException {
        TabularData parquet = ParquetFileIO.read(Path.of("sample/employees.parquet"));

        QueryResult filtered = TabularQueryEngine.execute(
                parquet,
                "SELECT employee_id, name, salary FROM data WHERE salary > 120000 ORDER BY salary DESC",
                "employees.parquet");

        assertEquals(1, filtered.rowCount());
        assertEquals(List.of("employee_id", "name", "salary"), filtered.data().columnNames());
        assertEquals("00101", filtered.data().rows().get(0).get(0));
        assertEquals("Alice Chen (陳愛麗)", filtered.data().rows().get(0).get(1));

        QueryResult grouped = TabularQueryEngine.execute(
                parquet,
                "SELECT active, COUNT(*) AS cnt, MAX(salary) AS max_sal FROM employees GROUP BY active ORDER BY active DESC",
                "employees.parquet");

        assertEquals(2, grouped.rowCount());
        assertEquals("true", grouped.data().rows().get(0).get(0));
        assertEquals("2", grouped.data().rows().get(0).get(1));
        assertEquals("false", grouped.data().rows().get(1).get(0));
        assertEquals("1", grouped.data().rows().get(1).get(1));
        assertEquals("", grouped.data().rows().get(1).get(2)); // SQL NULL formatted cleanly as empty
    }

    @Test
    void expandsBareWherePredicateShorthand() throws IOException, QueryException {
        TabularData parquet = ParquetFileIO.read(Path.of("sample/employees.parquet"));

        QueryResult result = TabularQueryEngine.execute(
                parquet, "active = true AND hire_date >= DATE '2023-01-01'");

        assertEquals(1, result.rowCount());
        assertEquals("00102", result.data().rows().get(0).get(0));
        assertTrue(result.executedSql().startsWith("SELECT * FROM data WHERE "));
    }

    @Test
    void supportsNullChecksAndCteQueries() throws IOException, QueryException {
        TabularData parquet = ParquetFileIO.read(Path.of("sample/employees.parquet"));

        QueryResult nullDept = TabularQueryEngine.execute(parquet, "department IS NULL");
        assertEquals(1, nullDept.rowCount());
        assertEquals("Carol Wong", nullDept.data().rows().get(0).get(1));

        QueryResult cte = TabularQueryEngine.execute(
                parquet,
                "WITH active_emp AS (SELECT name, salary FROM data WHERE active = true) "
                        + "SELECT name FROM active_emp ORDER BY salary ASC LIMIT 1");
        assertEquals(1, cte.rowCount());
        assertEquals("Bob Lam", cte.data().rows().get(0).get(0));
    }

    @Test
    void queriesHeaderlessCsvUsingSpreadsheetColumnNames() throws QueryException {
        TabularData csv = TabularData.fromCellArray(new String[][]{
                {"apple", "5"},
                {"banana", "12"},
                {"cherry", "3"}
        });

        QueryResult result = TabularQueryEngine.execute(csv, "SELECT A, B FROM data WHERE B >= 5 ORDER BY B DESC");
        assertEquals(2, result.rowCount());
        assertEquals(List.of("banana", "12"), result.data().rows().get(0));
        assertEquals(List.of("apple", "5"), result.data().rows().get(1));
    }

    @Test
    void blocksWriteStatementsMultiStatementsAndFilesystemFunctions() throws IOException {
        TabularData parquet = ParquetFileIO.read(Path.of("sample/employees.parquet"));

        assertThrows(QueryException.class, () -> TabularQueryEngine.execute(parquet, "DROP TABLE data"));
        assertThrows(QueryException.class, () -> TabularQueryEngine.execute(parquet, "DELETE FROM data"));
        assertThrows(QueryException.class, () -> TabularQueryEngine.execute(parquet, "SELECT * FROM data; DROP TABLE data"));
        assertThrows(QueryException.class, () -> TabularQueryEngine.execute(parquet, "SELECT * FROM CSVREAD('/etc/passwd')"));
        assertThrows(QueryException.class, () -> TabularQueryEngine.execute(parquet, "SELECT FILE_READ('/etc/passwd')"));
        assertThrows(QueryException.class, () -> TabularQueryEngine.execute(parquet, "SELECT * FROM nonexistent_table"));
    }
}
