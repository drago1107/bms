package com.lakshya.bms.exception;

// the request is valid, but it clashes with the current state of the data -> 409
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}