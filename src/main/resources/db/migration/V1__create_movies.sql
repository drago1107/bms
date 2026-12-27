-- V1: the movies table. Never edit this file after it has run; add V2, V3, ... instead.
CREATE TABLE movies (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title            VARCHAR(200) NOT NULL,
    language         VARCHAR(50)  NOT NULL,
    duration_minutes INTEGER      NOT NULL CHECK (duration_minutes BETWEEN 1 AND 600),
    genre            VARCHAR(50)  NOT NULL
);