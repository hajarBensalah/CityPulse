SELECT
    run_id,
    job,
    git_sha,
    spark_version,
    sedona_version,
    method_version,
    grid_version,
    h3_resolution,
    snapshot_id,
    rows_read,
    rows_valid,
    rows_rejected,
    status,
    error_message,
    started_at,
    finished_at
FROM ops.pipeline_run
WHERE (:job::text IS NULL OR job = :job)
ORDER BY started_at DESC
LIMIT :limit
