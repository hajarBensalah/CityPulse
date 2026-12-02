package dev.citypulse.ref;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Read-only repository for ref.h3_cell.
 * All operations are wrapped in read-only transactions.
 */
@Repository
@Transactional(readOnly = true)
public interface H3CellRepository extends JpaRepository<H3Cell, String> {

    List<H3Cell> findByBorough(String borough);

    List<H3Cell> findByNtaCode(String ntaCode);
}
