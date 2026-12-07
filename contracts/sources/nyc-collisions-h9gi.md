# Source Contract — NYC Motor Vehicle Collisions (h9gi-nx95)

**Status:** Active  
**Date:** 2026-12-02 (CROSS/OFF swap added 2026-12-03)  
**Author:** Zac (data platform)  
**Dataset:** [Motor Vehicle Collisions — Crashes](https://data.cityofnewyork.us/Public-Safety/Motor-Vehicle-Collisions-Crashes/h9gi-nx95)  
**Publisher:** NYC Open Data (NYPD)  
**Identifier:** `h9gi-nx95`

---

## Access methods

| Method | URI | Format | Notes |
|--------|-----|--------|-------|
| CSV bulk download | `https://data.cityofnewyork.us/api/views/h9gi-nx95/rows.csv?accessType=DOWNLOAD` | CSV | ~480 MB, unreliable (drops connection) |
| SODA JSON API | `https://data.cityofnewyork.us/resource/h9gi-nx95.json` | JSON | Paginated with `$limit/$offset/$order=:id`, reliable fallback |

**Ingestion order:** CSV first, SODA paging as fallback.

---

## Columns

29 columns total. The CSV export and SODA API use different header conventions:

| # | CSV header | SODA field name | Normalized name | Type | Nullable |
|---|-----------|----------------|----------------|------|----------|
| 1 | CRASH DATE | crash_date | crash_date | DATE | No |
| 2 | CRASH TIME | crash_time | crash_time | TIME (HH:MM) | No |
| 3 | BOROUGH | borough | borough | TEXT | Yes |
| 4 | ZIP CODE | zip_code | zip_code | TEXT | Yes |
| 5 | LATITUDE | latitude | latitude | DOUBLE | Yes |
| 6 | LONGITUDE | longitude | longitude | DOUBLE | Yes |
| 7 | LOCATION | location | location | TEXT | Yes |
| 8 | ON STREET NAME | on_street_name | on_street_name | TEXT | Yes |
| 9 | CROSS STREET NAME | cross_street_name | cross_street_name | TEXT | Yes |
| 10 | OFF STREET NAME | off_street_name | off_street_name | TEXT | Yes |
| 11 | NUMBER OF PERSONS INJURED | number_of_persons_injured | persons_injured | INTEGER | Yes (18 nulls) |
| 12 | NUMBER OF PERSONS KILLED | number_of_persons_killed | persons_killed | INTEGER | Yes (31 nulls) |
| 13 | NUMBER OF PEDESTRIANS INJURED | number_of_pedestrians_injured | pedestrians_injured | INTEGER | No |
| 14 | NUMBER OF PEDESTRIANS KILLED | number_of_pedestrians_killed | pedestrians_killed | INTEGER | No |
| 15 | NUMBER OF CYCLIST INJURED | number_of_cyclist_injured | cyclist_injured | INTEGER | No |
| 16 | NUMBER OF CYCLIST KILLED | number_of_cyclist_killed | cyclist_killed | INTEGER | No |
| 17 | NUMBER OF MOTORIST INJURED | number_of_motorist_injured | motorist_injured | INTEGER | No |
| 18 | NUMBER OF MOTORIST KILLED | number_of_motorist_killed | motorist_killed | INTEGER | No |
| 19 | CONTRIBUTING FACTOR VEHICLE 1 | contributing_factor_vehicle_1 | contributing_factor_vehicle_1 | TEXT | Yes |
| 20 | CONTRIBUTING FACTOR VEHICLE 2 | contributing_factor_vehicle_2 | contributing_factor_vehicle_2 | TEXT | Yes |
| 21 | CONTRIBUTING FACTOR VEHICLE 3 | contributing_factor_vehicle_3 | contributing_factor_vehicle_3 | TEXT | Yes |
| 22 | CONTRIBUTING FACTOR VEHICLE 4 | contributing_factor_vehicle_4 | contributing_factor_vehicle_4 | TEXT | Yes |
| 23 | CONTRIBUTING FACTOR VEHICLE 5 | contributing_factor_vehicle_5 | contributing_factor_vehicle_5 | TEXT | Yes |
| 24 | COLLISION_ID | collision_id | collision_id | TEXT | No |
| 25 | VEHICLE TYPE CODE 1 | vehicle_type_code1 | vehicle_type_code_1 | TEXT | Yes |
| 26 | VEHICLE TYPE CODE 2 | vehicle_type_code2 | vehicle_type_code_2 | TEXT | Yes |
| 27 | VEHICLE TYPE CODE 3 | vehicle_type_code_3 | vehicle_type_code_3 | TEXT | Yes |
| 28 | VEHICLE TYPE CODE 4 | vehicle_type_code_4 | vehicle_type_code_4 | TEXT | Yes |
| 29 | VEHICLE TYPE CODE 5 | vehicle_type_code_5 | vehicle_type_code_5 | TEXT | Yes |

### Vehicle type code naming inconsistency

The SODA API uses **inconsistent** field names for vehicle type codes:
- `vehicle_type_code1` and `vehicle_type_code2` (no underscore before digit)
- `vehicle_type_code_3`, `vehicle_type_code_4`, `vehicle_type_code_5` (underscore before digit)

The CSV export uses consistent headers: `VEHICLE TYPE CODE 1` through `5`, which normalize to `vehicle_type_code_1` through `_5` after snake_case conversion.

**Rule:** The ingestion layer normalizes SODA names to match the CSV convention (`vehicle_type_code_1` through `_5`).

---

## Identity

- **`collision_id`** is the primary key. Stored as `TEXT`.
- Historically numeric (sequential integers). As of the 2026-12-01 download,
  2,309,286 of 2,309,287 IDs are alphanumeric hex hashes; only 1 legacy
  numeric ID remains.
- **Rule:** Never assume numeric. Always treat as opaque text.
- **Profiling result:** 0 duplicates, 0 nulls in the 2026-12-01 download.

---

## Coordinates

| Field | Type | NYC bounding box |
|-------|------|------------------|
| latitude | DOUBLE | 40.49 – 40.92 |
| longitude | DOUBLE | −74.27 – −73.68 |

### Profiling findings (2026-12-01 download, 2,309,287 rows)

| Condition | Count | % | Treatment |
|-----------|-------|---|-----------|
| Null lat or lon | 240,806 | 10.43% | UNLOCATED |
| (0, 0) | 8,589 | 0.37% | UNLOCATED (placeholder, not real) |
| Outside NYC bbox | 150 | 0.01% | UNLOCATED |
| Valid & inside bbox | 2,059,742 | 89.19% | LOCATED |

**Rules:**
- Null, (0,0), and outside-bbox coordinates → `location_status = 'UNLOCATED'`.
- Unlocated rows are **valid rows** (they feed `hotspots.unlocated_month`),
  not rejections.
- Never invent or impute coordinates.

---

## Injury and fatality counts

Eight count columns in three subcategories (pedestrian, cyclist, motorist)
plus two totals (persons_injured, persons_killed).

### Rules

1. **No negative counts.** Any row with a negative injury/death count is
   rejected (`NEGATIVE_COUNT`).
2. **Subcategories are the source of truth.** When
   `persons_injured ≠ pedestrians_injured + cyclist_injured + motorist_injured`
   (227 rows in profiling) or
   `persons_killed ≠ pedestrians_killed + cyclist_killed + motorist_killed`
   (6 rows), derive the total from the subcategories.
3. **Null totals** (18 for injured, 31 for killed) are derived from
   subcategories, not rejected.
4. Corrected rows are recorded as a **quality metric**, not a rejection.

---

## Date and time

- `crash_date`: DATE, format `MM/DD/YYYY` in CSV. Range: 2012-07 to present.
- `crash_time`: TIME, format `H:MM` in CSV (no leading zero, 24-hour).
- **Rule:** Parse `crash_date + crash_time` into a TIMESTAMP in
  `America/New_York`. Rows with unparseable dates are rejected
  (`INVALID_DATE`). The SODA export sends `crash_date` as
  `YYYY-MM-DDT00:00:00.000`; only its first 10 characters are parsed.
- **Month:** Derived as first-of-month from `crash_date`.

---

## Borough

- Five valid values: `MANHATTAN`, `BROOKLYN`, `QUEENS`, `BRONX`, `STATEN ISLAND`.
- Nullable (many rows have no borough).
- **Rule:** `upper(trim(borough))`. Null or empty → `'UNKNOWN'`.

---

## Street names

- `on_street_name`, `cross_street_name`, `off_street_name`: free-text, inconsistent.
- Known messiness: `PKWY`/`PARKWAY`, `EXPWY`/`EXPRESSWAY`, `EXPY`/`EXPRESSWAY`,
  `BLVD`/`BOULEVARD`, numbered avenues as `3 AVENUE` vs `3RD AVENUE`.
- **Rule:** `upper(trim(regexp_replace(street, '\\s+', ' ')))` as minimum
  normalization. Full abbreviation normalization is out of scope for v1.

### CROSS / OFF swap (found 2026-12-03)

In the published export (`rows.csv` and `v3 export.csv`), the values of
**`CROSS STREET NAME` and `OFF STREET NAME` are swapped** relative to their
headers: `CROSS` holds addresses (`2900 SOUTHERN BOULEVARD`, `PARKING LOT OF …`)
and `OFF` holds the intersecting street (`BOLTON AVENUE` × `SOUND VIEW AVENUE`).

| ON | raw CROSS | raw OFF | Rows (2,309,718) |
|----|-----------|---------|------------------|
| set | – | set | 1,420,465 (intersection) |
| set | – | – | 377,071 |
| – | set | – | 419,764 (address only) |
| – | – | set | 346 |
| – | – | – | 92,072 |
| set | set | any | **0** |

- **Rule (`collisions-clean-v2`):** clean swaps them back: raw `OFF` →
  `cross_street_name`, raw `CROSS` → `off_street_name`.
- **Guard:** clean fails the run if any row has both `ON` and raw `CROSS`;
  that would mean the export changed and the swap must be re-checked.

---

## Rejections (dropped rows)

Only these conditions cause a row to be dropped entirely:

| Reason | Description | Expected count |
|--------|-------------|----------------|
| `DUPLICATE_ID` | Same `collision_id` appears more than once (keep first) | 0 (none in profiling) |
| `MISSING_ID` | `collision_id` is null | 0 expected |
| `INVALID_DATE` | `crash_date` cannot be parsed as a valid date | 0 expected |
| `NEGATIVE_COUNT` | Any injury/death count column is negative | 0 (none in profiling) |

Everything else (null coords, mismatched totals, null borough) is handled
without dropping the row.

---

## Monthly volume

- ~2.3M total rows as of 2026-12-01 (July 2012 – November 2026).
- Monthly volume: ~6,200–8,200 crashes/month in 2026.
- Completeness baseline: median of same calendar month in 2023–2025.
  A month below 50% of baseline → `INCOMPLETE_MONTH`.
- **Profiling result:** No 2026 months are flagged as incomplete (all 85–100%
  of baseline).

---

## Cyclist dimension

- Cyclist-involved crashes: 2.19% in 2012, trending to 5.73% in 2026.
- Jump in 2020 (COVID-era cycling increase).
- Confirms `n_cyclist_hurt` as a valuable analysis dimension.
