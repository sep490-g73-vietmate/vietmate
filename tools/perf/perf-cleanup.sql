-- Removes the rows created by perf-seed-1000-trips.sql (titles starting with 'PERF ').
USE vietmate;
DELETE c FROM trip_criteria c JOIN trips t ON t.id = c.trip_id WHERE t.title LIKE 'PERF %';
DELETE m FROM trip_members m JOIN trips t ON t.id = m.trip_id WHERE t.title LIKE 'PERF %';
DELETE FROM trips WHERE title LIKE 'PERF %';
SELECT COUNT(*) AS perf_trips_left FROM trips WHERE title LIKE 'PERF %';
