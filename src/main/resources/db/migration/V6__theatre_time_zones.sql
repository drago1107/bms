-- V6: each theatre's time zone, as an IANA name like 'Asia/Kolkata' or 'America/New_York'.
-- A show's start_time stays the theatre's LOCAL time ("21:30 at PVR"); the zone turns it into an exact moment.

-- all existing theatres are in India: the DEFAULT fills them in.
-- Postgres 11+ adds a column with a constant default instantly (no rewrite of the table)
ALTER TABLE theatres ADD COLUMN zone_id VARCHAR(50) NOT NULL DEFAULT 'Asia/Kolkata';

-- then drop the default, so every new theatre must say its zone
ALTER TABLE theatres ALTER COLUMN zone_id DROP DEFAULT;