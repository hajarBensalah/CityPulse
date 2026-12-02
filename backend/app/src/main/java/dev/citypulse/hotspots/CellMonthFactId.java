package dev.citypulse.hotspots;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Composite primary key for hotspots.cell_month_fact: (cell_id, month).
 */
public class CellMonthFactId implements Serializable {

    private String    cellId;
    private LocalDate month;

    public CellMonthFactId() {}

    public CellMonthFactId(String cellId, LocalDate month) {
        this.cellId = cellId;
        this.month  = month;
    }

    public String    getCellId() { return cellId; }
    public LocalDate getMonth()  { return month;  }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CellMonthFactId that)) return false;
        return Objects.equals(cellId, that.cellId) && Objects.equals(month, that.month);
    }

    @Override
    public int hashCode() {
        return Objects.hash(cellId, month);
    }
}
