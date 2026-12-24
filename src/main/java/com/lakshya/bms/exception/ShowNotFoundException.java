package com.lakshya.bms.exception;

public class ShowNotFoundException extends NotFoundException {
    public ShowNotFoundException(Long id) {
        super("Show not found with id " + id);
    }
}