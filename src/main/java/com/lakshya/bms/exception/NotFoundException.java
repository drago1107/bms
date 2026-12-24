package com.lakshya.bms.exception;

// parent of every "this thing does not exist" error, so one handler can turn all of them into 404
public abstract class NotFoundException extends RuntimeException {
    protected NotFoundException(String message) {
        super(message);
    }
}