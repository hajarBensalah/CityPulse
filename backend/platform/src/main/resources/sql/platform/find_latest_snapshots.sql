-- Per-source data freshness, derived ONLY from what is live in
-- ops.published_run (contract v1.1, Decision 6): a pipeline_run may end
-- SUCCESS without publishing, and only ops.published_run says which data is
-- live. For each source we take the source_snapshot of the most-recently
-- published run across that source's tables. A SUCCESS run that published
-- nothing has no ops.published_run row and is therefore ignored; a source
-- that was never published simply does not appear.
SELECT DISTINCT ON (ss.source)
    ss.source,
    ss.retrieved_at,
    ss.data_as_of
FROM ops.published_run pub
JOIN ops.pipeline_run pr    ON pr.run_id = pub.run_id
JOIN ops.source_snapshot ss ON ss.snapshot_id = pr.snapshot_id
ORDER BY ss.source, pub.published_at DESC, ss.retrieved_at DESC
