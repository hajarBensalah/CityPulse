-- The run_id currently live for one published table (ops.published_run has one
-- row per table_name). Used as the cache key for published Gi*/cluster reads so
-- that a new ops.publish() — which rewrites this run_id — invalidates the cache.
SELECT run_id FROM ops.published_run WHERE table_name = :tableName
