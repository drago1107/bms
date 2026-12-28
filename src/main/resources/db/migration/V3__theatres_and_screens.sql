-- V3: real theatres and screens. Shows stop using a free-text theatre name and point to a screen.

CREATE TABLE theatres (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    city VARCHAR(50)  NOT NULL
);
-- one "PVR Orion Mall" per city, whatever the letter case: 'pvr orion mall' is the same theatre
CREATE UNIQUE INDEX uq_theatres_name_city ON theatres (lower(name), lower(city));

CREATE TABLE screens (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    theatre_id BIGINT      NOT NULL REFERENCES theatres (id),
    name       VARCHAR(50) NOT NULL                     -- "Audi 1", "IMAX"
);
-- screen names are unique inside one theatre; theatre_id comes first, so this also works as the FK index
CREATE UNIQUE INDEX uq_screens_theatre_name ON screens (theatre_id, lower(name));

-- move the existing shows (keep the data, never just delete it):
-- 1. every distinct theatre name becomes a theatre (city unknown: fix it later with PUT /theatres/{id})
--    'PVR Orion Mall' and 'pvr orion mall ' are ONE theatre; the spelling of the oldest show wins
INSERT INTO theatres (name, city)
SELECT DISTINCT ON (lower(trim(theatre))) trim(theatre), 'Unknown'
FROM shows
ORDER BY lower(trim(theatre)), id;

-- 2. each of those theatres gets one screen
INSERT INTO screens (theatre_id, name)
SELECT id, 'Screen 1' FROM theatres;

-- 3. new column, filled from the old one, then made required
ALTER TABLE shows ADD COLUMN screen_id BIGINT REFERENCES screens (id);

UPDATE shows
SET screen_id = screens.id
FROM screens
JOIN theatres ON theatres.id = screens.theatre_id
WHERE lower(theatres.name) = lower(trim(shows.theatre));

ALTER TABLE shows ALTER COLUMN screen_id SET NOT NULL;

-- 4. the old column goes (its index idx_shows_theatre_start_time is dropped with it)
ALTER TABLE shows DROP COLUMN theatre;

-- the clash check now asks "shows on screen S"
CREATE INDEX idx_shows_screen_id_start_time ON shows (screen_id, start_time);