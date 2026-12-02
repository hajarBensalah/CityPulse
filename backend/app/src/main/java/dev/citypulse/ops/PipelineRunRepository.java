package dev.citypulse.ops;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Read-only repository for ops.pipeline_run.
 */
@Repository
@Transactional(readOnly = true)
public interface PipelineRunRepository extends JpaRepository<PipelineRun, UUID> {

    List<PipelineRun> findByJobOrderByStartedAtDesc(String job);

    List<PipelineRun> findByStatus(String status);
}
