INSERT INTO restaurant_tables (zone_id, name, type, status, capacity, qr_token, qr_enabled, created_at, updated_at)
SELECT
    (SELECT MIN(id) FROM zones WHERE name = 'Sân ngoài'),
    new_table.name,
    'DRINK',
    'EMPTY',
    4,
    LOWER(REPLACE(UUID(), '-', '')),
    TRUE,
    CURRENT_TIMESTAMP(6),
    CURRENT_TIMESTAMP(6)
FROM (
    SELECT 'Bàn 8' AS name
    UNION ALL SELECT 'Bàn 9'
    UNION ALL SELECT 'Bàn 10'
    UNION ALL SELECT 'Bàn 11'
    UNION ALL SELECT 'Bàn 12'
) AS new_table
WHERE NOT EXISTS (
    SELECT 1
    FROM restaurant_tables AS existing
    WHERE LOWER(existing.name) = LOWER(new_table.name)
);
