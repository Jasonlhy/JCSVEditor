package jcsveditor.parser;

/**
 * Unchecked exception representing CSV parsing or I/O errors.
 */
public class CSVParseException extends RuntimeException {
    public CSVParseException(String message) {
        super(message);
    }

    public CSVParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
