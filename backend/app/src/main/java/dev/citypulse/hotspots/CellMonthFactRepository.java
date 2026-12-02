package dev.citypulse.hotspots;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Read-only repository for hotspots.cell_month_fact.
 */
@Repository
@Transactional(readOnly = true)
public interface CellMonthFactRepository extends JpaRepository<CellMonthFact, CellMonthFactId> {

    List<CellMonthFact> findByCellId(String cellId);

    List<CellMonthFact> findByMonthBetween(LocalDate from, LocalDate to);

    List<CellMonthFact> findByCellIdAndMonthBetween(String cellId, LocalDate from, LocalDate to);
}
