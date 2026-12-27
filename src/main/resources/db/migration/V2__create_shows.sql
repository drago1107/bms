-- V2: the shows table. Each show belongs to one movie.
CREATE TABLE shows (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    movie_id   BIGINT       NOT NULL REFERENCES movies (id),   -- foreign key: must be a real movie
    theatre    VARCHAR(100) NOT NULL,
    start_time TIMESTAMP    NOT NULL,                          -- no time zone, like LocalDateTime
    price      NUMERIC(7,2) NOT NULL CHECK (price > 0)         -- up to 99999.99, exact decimals
);

-- Postgres does NOT index foreign key columns by itself; "shows of movie X" needs this
CREATE INDEX idx_shows_movie_id ON shows (movie_id);
-- the clash check asks "shows in theatre T", ordered by time
CREATE INDEX idx_shows_theatre_start_time ON shows (theatre, start_time);