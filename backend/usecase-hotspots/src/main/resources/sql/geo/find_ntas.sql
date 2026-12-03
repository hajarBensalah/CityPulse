SELECT
    nta_code,
    nta_name,
    borough
FROM ref.nta
WHERE (CAST(:borough AS TEXT) IS NULL OR borough = :borough)
ORDER BY nta_code
