package com.lakshya.bms.exception;

public class MovieNotFoundException extends NotFoundException {
    public MovieNotFoundException(Long id) {
        super("Movie not found with id " + id);
    }
}