SELECT
    table_name,
    run_id,
    published_at
FROM ops.published_run
ORDER BY published_at DESC
