package com.lakshya.bms.exception;

public class ScreenNotFoundException extends NotFoundException {
    public ScreenNotFoundException(Long id) {
        super("Screen not found with id " + id);
    }
}