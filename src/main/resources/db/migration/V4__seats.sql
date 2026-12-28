-- V4: the seat layout of each screen.

-- ids come from a SEQUENCE (not IDENTITY) so Hibernate can insert hundreds of seats in batches.
-- INCREMENT BY 50 must match allocationSize = 50 in Seat.java: Hibernate reserves 50 ids per call.
CREATE SEQUENCE seats_id_seq INCREMENT BY 50;

CREATE TABLE seats (
    id          BIGINT      PRIMARY KEY DEFAULT nextval('seats_id_seq'),
    screen_id   BIGINT      NOT NULL REFERENCES screens (id),
    row_label   VARCHAR(2)  NOT NULL CHECK (row_label ~ '^[A-Z]{1,2}$'),   -- "row" is a reserved word in SQL
    seat_number INTEGER     NOT NULL CHECK (seat_number BETWEEN 1 AND 100),
    seat_type   VARCHAR(20) NOT NULL CHECK (seat_type IN ('CLASSIC', 'PRIME', 'RECLINER')),
    -- one seat A-7 per screen; screen_id comes first, so this also works as the FK index
    CONSTRAINT uq_seats_screen_row_number UNIQUE (screen_id, row_label, seat_number)
);

-- if the table is dropped, its sequence goes with it
ALTER SEQUENCE seats_id_seq OWNED BY seats.id;