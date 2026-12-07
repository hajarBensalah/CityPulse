package dev.citypulse.kernel;

/** Thrown when a string does not conform to the H3 cell-id format ^[0-9a-f]{15}$. */
public final class InvalidCellIdException extends RuntimeException {

    public InvalidCellIdException(String message) {
        super(message);
    }
}
