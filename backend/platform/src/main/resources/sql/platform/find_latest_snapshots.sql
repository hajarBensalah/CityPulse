SELECT DISTINCT ON (source)
    source,
    retrieved_at,
    data_as_of
FROM ops.source_snapshot
ORDER BY source, retrieved_at DESC
