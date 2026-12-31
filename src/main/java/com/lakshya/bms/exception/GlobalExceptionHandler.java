package com.lakshya.bms.exception;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.hibernate.exception.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.lakshya.bms.dto.ErrorResponse;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // database constraint -> what to tell the client when a request breaks it.
    // These happen when two requests race: both pass the Java check, the database stops the second one
    private static final Map<String, String> CONSTRAINT_MESSAGES = Map.of(
            "uq_booking_seats_show_seat",
            "One or more of these seats were just booked by someone else. Please pick your seats again.",
            "uq_seats_screen_row_number",
            "Another seat layout for this screen was saved at the same moment. Reload the seat map.",
            "uq_theatres_name_city",
            "A theatre with this name was just added in this city.",
            "uq_screens_theatre_name",
            "A screen with this name was just added to this theatre.");

    // any NotFoundException (movie, show, ...) becomes a 404
    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NotFoundException ex) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(404, ex.getMessage()));
    }

    // the request breaks a rule that annotations can't express (e.g. the same row twice in a layout)
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
        return ResponseEntity
                .badRequest()
                .body(new ErrorResponse(400, ex.getMessage()));
    }

    // valid request, but it clashes with existing data (overlapping show, movie still has shows)
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(new ErrorResponse(409, ex.getMessage()));
    }

    // the database refused the change (unique key, foreign key, CHECK, NOT NULL): the last safety net.
    // We look up WHICH constraint by its name and send our own message. Never send the SQL error itself:
    // it shows table and column names, and the client can't do anything with it
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
        String constraint = constraintName(ex);
        String message = (constraint == null) ? null : CONSTRAINT_MESSAGES.get(constraint);
        if (message == null) {
            // a constraint we didn't expect to be hit: keep the details in OUR log, so someone can look at it
            log.warn("Unmapped database constraint violation (constraint: {})", constraint, ex);
            message = "Request conflicts with existing data";
        } else {
            log.info("Constraint {} stopped a conflicting request", constraint);
        }
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(new ErrorResponse(409, message));
    }

    // Spring's exception wraps Hibernate's, which knows the constraint name: walk down the "cause" chain to find it
    private static String constraintName(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {   // test the type AND name it in one step
                return violation.getConstraintName();
            }
        }
        return null;
    }

    // @Valid failed: collect every message for every bad field
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, List<String>> errors = new TreeMap<>();   // fields sorted A-Z
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.computeIfAbsent(fe.getField(), field -> new ArrayList<>())
                  .add(fe.getDefaultMessage());
        }
        errors.values().forEach(messages -> messages.sort(null));   // messages sorted A-Z
        return ResponseEntity
                .badRequest()
                .body(new ErrorResponse(400, "Validation failed", errors));
    }

    // body is not valid JSON, or a value has the wrong type ("abc" for a number)
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity
                .badRequest()
                .body(new ErrorResponse(400, "Request body is missing or is not valid JSON"));
    }
}