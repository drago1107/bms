package com.lakshya.bms.exception;

import java.util.Collection;

public class SeatNotFoundException extends NotFoundException {
    public SeatNotFoundException(Collection<Long> ids) {
        super("Seats not found with ids " + ids);
    }
}