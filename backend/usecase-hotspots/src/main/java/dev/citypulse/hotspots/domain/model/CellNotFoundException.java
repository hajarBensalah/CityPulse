package dev.citypulse.hotspots.domain.model;

public class CellNotFoundException extends RuntimeException {

    public CellNotFoundException(String cellId) {
        super("No data found for cell: " + cellId);
    }
}
