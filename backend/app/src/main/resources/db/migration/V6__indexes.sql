-- =============================================================
-- V6: Indexes.
-- GiST on every geometry column; B-tree on the query hot paths
-- identified in hotspots-v1 contract.
-- =============================================================

-- GiST spatial indexes -------------------------------------------
CREATE INDEX idx_nta_geom     ON ref.nta          USING GIST (geom);
CREATE INDEX idx_h3_cell_geom ON ref.h3_cell       USING GIST (geom);
CREATE INDEX idx_cluster_geom ON hotspots.cluster  USING GIST (geom);

-- B-tree: ref.h3_cell lookup by NTA (FK scans, borough dashboards)
CREATE INDEX idx_h3_cell_nta_code ON ref.h3_cell (nta_code);

-- B-tree: fact table time-range queries
CREATE INDEX idx_cell_month_fact_month ON hotspots.cell_month_fact (month);

-- B-tree: Gi* backend queries filtered by window + variable
CREATE INDEX idx_cell_gistar_window_var ON hotspots.cell_gistar (time_window, variable);

-- B-tree: street dashboard queries filtered by borough + month
CREATE INDEX idx_street_month_boro_month ON hotspots.street_month_fact (borough, month);
