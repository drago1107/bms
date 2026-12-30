-- V5: a price per seat type for each show (replaces the single shows.price).

CREATE TABLE show_prices (
    -- ON DELETE CASCADE: prices are part of a show; delete the show and its prices go too
    show_id   BIGINT       NOT NULL REFERENCES shows (id) ON DELETE CASCADE,
    seat_type VARCHAR(20)  NOT NULL CHECK (seat_type IN ('CLASSIC', 'PRIME', 'RECLINER')),
    price     NUMERIC(7,2) NOT NULL CHECK (price > 0),
    -- one price per seat type per show; show_id comes first, so this is also the FK index
    PRIMARY KEY (show_id, seat_type)
);

-- move the old data: each show's single price becomes the price of every seat type its screen has
INSERT INTO show_prices (show_id, seat_type, price)
SELECT DISTINCT sh.id, se.seat_type, sh.price
FROM shows sh
JOIN seats se ON se.screen_id = sh.screen_id;

-- safety check: a show on a screen with no seats got no rows above, so dropping the column would lose its price.
-- Stop instead (Flyway rolls the whole migration back).
DO $$
DECLARE
    missing TEXT;
BEGIN
    SELECT string_agg(sh.id::text, ', ' ORDER BY sh.id) INTO missing
    FROM shows sh
    WHERE NOT EXISTS (SELECT 1 FROM show_prices p WHERE p.show_id = sh.id);

    IF missing IS NOT NULL THEN
        RAISE EXCEPTION 'V5 stopped: shows % are on screens with no seat layout, so their price has nowhere to go. Add seat layouts to those screens first.', missing;
    END IF;
END $$;

ALTER TABLE shows DROP COLUMN price;