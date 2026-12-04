-- NTA / borough context for one cell. Reference reads are unfiltered (ref.* is
-- upserted, never deleted). nta_name is null when the cell is outside every NTA.
SELECT
    c.cell_id,
    c.nta_code,
    c.borough,
    n.nta_name
FROM ref.h3_cell c
LEFT JOIN ref.nta n ON n.nta_code = c.nta_code
WHERE c.cell_id = :cellId
