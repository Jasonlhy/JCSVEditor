package jcsveditor.query;

/**
 * Exception thrown when a SQL query fails validation or execution.
 */
public class QueryException extends Exception {
    public QueryException(String message) {
        super(message);
    }

    public QueryException(String message, Throwable cause) {
        super(message, cause);
    }
}
