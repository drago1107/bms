package com.lakshya.bms.exception;

// the request itself is wrong in a way annotations can't check (e.g. the same row twice) -> 400
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}