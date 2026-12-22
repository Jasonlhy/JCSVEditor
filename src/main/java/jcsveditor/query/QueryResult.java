package jcsveditor.query;

import jcsveditor.model.TabularData;

/**
 * Result of executing a SQL query against a tabular dataset.
 */
public record QueryResult(
        TabularData data,
        String executedSql,
        long elapsedMillis
) {
    public int rowCount() {
        return data.rowCount();
    }

    public int columnCount() {
        return data.columnCount();
    }
}
