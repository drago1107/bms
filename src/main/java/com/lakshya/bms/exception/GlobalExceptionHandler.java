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

import com.lakshya.bms.dto.ErrorResponse;

@RestControllerAdvice
public class GlobalExceptionHandler {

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

    // the database refused the change (foreign key, CHECK, NOT NULL): the last safety net
    // a generic message on purpose: never send SQL errors or table names to the client
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(new ErrorResponse(409, "Request conflicts with existing data"));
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