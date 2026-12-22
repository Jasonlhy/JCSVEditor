package jcsveditor.analytics;

import jcsveditor.io.ParquetFileIO;
import jcsveditor.model.TabularData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataProfilerTest {

    @Test
    void profilesCsvColumnsWithTypeInferenceAndLeadingZeroPreservation() {
        TabularData csv = TabularData.withHeaders(
                List.of("code", "qty", "price", "active", "date", "city"),
                List.of(
                        List.of("00101", "10", "12.50", "true", "2025-01-01", "HK"),
                        List.of("00102", "20", "22.50", "false", "2025-01-02", "HK"),
                        List.of("00103", "30", "", "true", "2025-01-03", "SG")
                )
        );

        DatasetProfile profile = DataProfiler.profile(csv);

        assertEquals(3, profile.rowCount());
        assertEquals(6, profile.columnCount());
        assertEquals(18, profile.totalCells());
        assertEquals(1, profile.missingCells());

        // Leading-zero codes must stay TEXT
        ColumnProfile code = profile.columnAt(0);
        assertEquals("TEXT", code.dataType());
        assertFalse(code.isNumeric());
        assertEquals(3, code.distinctCount());

        // Integer column numeric stats
        ColumnProfile qty = profile.columnAt(1);
        assertEquals("INTEGER", qty.dataType());
        assertTrue(qty.isNumeric());
        assertEquals(10.0, qty.numericMin(), 1e-9);
        assertEquals(30.0, qty.numericMax(), 1e-9);
        assertEquals(20.0, qty.numericMean(), 1e-9);
        assertEquals(20.0, qty.numericMedian(), 1e-9);
        assertFalse(qty.histogram().isEmpty());

        // Decimal with missing value
        ColumnProfile price = profile.columnAt(2);
        assertEquals("DECIMAL", price.dataType());
        assertEquals(1, price.missingCount());
        assertEquals(2, price.nonNullCount());
        assertEquals(17.5, price.numericMean(), 1e-9);

        assertEquals("BOOLEAN", profile.columnAt(3).dataType());
        assertEquals("DATE", profile.columnAt(4).dataType());

        // Top values frequency ordering
        ColumnProfile city = profile.columnAt(5);
        assertEquals("HK", city.topValues().get(0).value());
        assertEquals(2, city.topValues().get(0).count());
        assertEquals("SG", city.topValues().get(1).value());
    }

    @Test
    void profilesBundledSampleParquetWithParquetSchemaTypes() throws IOException {
        TabularData parquet = ParquetFileIO.read(Path.of("sample/employees.parquet"));
        DatasetProfile profile = DataProfiler.profile(parquet);

        assertEquals(3, profile.rowCount());
        assertEquals(6, profile.columnCount());
        assertEquals(2, profile.missingCells()); // department & salary missing for Carol

        ColumnProfile salary = profile.columnAt(4);
        assertEquals("salary", salary.columnName());
        assertEquals("DECIMAL(10,2)", salary.dataType());
        assertTrue(salary.isNumeric());
        assertEquals(1, salary.missingCount());
        assertEquals(118500.0, salary.numericMin(), 1e-6);
        assertEquals(125000.5, salary.numericMax(), 1e-6);
        assertNotNull(salary.numericStdDev());
    }
}
