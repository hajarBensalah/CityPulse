package dev.citypulse.hotspots;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Read-only view of hotspots.cell_month_fact.
 * Raw crash counts per H3 cell per month — no business weights.
 * Sparse: a row exists only if the cell had ≥ 1 crash that month.
 */
@Entity
@Immutable
@Table(name = "cell_month_fact", schema = "hotspots")
@IdClass(CellMonthFactId.class)
public class CellMonthFact {

    @Id
    @Column(name = "cell_id")
    private String cellId;

    @Id
    @Column(name = "month")
    private LocalDate month;

    @Column(name = "n_fatal", nullable = false)
    private Integer nFatal;

    @Column(name = "n_injury", nullable = false)
    private Integer nInjury;

    @Column(name = "n_no_injury", nullable = false)
    private Integer nNoInjury;

    @Column(name = "n_cyclist_hurt", nullable = false)
    private Integer nCyclistHurt;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    protected CellMonthFact() {}

    public String    getCellId()       { return cellId;       }
    public LocalDate getMonth()        { return month;        }
    public Integer   getNFatal()       { return nFatal;       }
    public Integer   getNInjury()      { return nInjury;      }
    public Integer   getNNoInjury()    { return nNoInjury;    }
    public Integer   getNCyclistHurt() { return nCyclistHurt; }
    public UUID      getRunId()        { return runId;        }
}
