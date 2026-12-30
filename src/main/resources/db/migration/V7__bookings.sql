-- V7: bookings. A booking is one customer's seats for one show.

CREATE TABLE bookings (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    show_id       BIGINT       NOT NULL REFERENCES shows (id),   -- no cascade: a show with bookings can't be deleted
    customer_name VARCHAR(100) NOT NULL,
    total_amount  NUMERIC(9,2) NOT NULL CHECK (total_amount > 0),   -- 10 seats x 99999.99 fits in 9 digits
    booked_at     TIMESTAMPTZ  NOT NULL,   -- an exact moment (stored as UTC), unlike shows.start_time
    -- (id, show_id) is unique anyway because id is; this lets booking_seats point to both together (see below)
    CONSTRAINT uq_bookings_id_show UNIQUE (id, show_id)
);
CREATE INDEX idx_bookings_show_id ON bookings (show_id);   -- "does show X have bookings?"

CREATE TABLE booking_seats (
    id         BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id BIGINT       NOT NULL,
    show_id    BIGINT       NOT NULL,   -- copied from the booking, so the UNIQUE rule below can use it
    seat_id    BIGINT       NOT NULL REFERENCES seats (id),
    price      NUMERIC(7,2) NOT NULL CHECK (price > 0),   -- the price at booking time, copied from show_prices
    -- composite foreign key: this row's (booking, show) must match a real booking AND that booking's show
    CONSTRAINT fk_booking_seats_booking FOREIGN KEY (booking_id, show_id)
        REFERENCES bookings (id, show_id) ON DELETE CASCADE,
    -- THE rule: a seat can be booked only once per show. Postgres enforces it even when two requests race
    CONSTRAINT uq_booking_seats_show_seat UNIQUE (show_id, seat_id)
);
CREATE INDEX idx_booking_seats_booking_id ON booking_seats (booking_id);   -- "the seats of booking X"