package com.lakshya.bms.exception;

public class TheatreNotFoundException extends NotFoundException {
    public TheatreNotFoundException(Long id) {
        super("Theatre not found with id " + id);
    }
}