-- One status rule for every provider: UP (green), WARNING (yellow), DOWN (red). SLEEPING and PRESENT are gone: a
-- product Ward has no state of its own for is UP while it exists and nothing stops it. Old history rows follow.
UPDATE status_event SET status = 'UP' WHERE status IN ('SLEEPING', 'PRESENT');
