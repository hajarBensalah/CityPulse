SELECT EXISTS (
    SELECT 1 FROM ref.h3_cell WHERE cell_id = :cellId
)
