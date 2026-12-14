package com.learning.jpalab.controller;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class LibraryExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail constraintViolation() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Database constraint violated");
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail staleUpdate() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Concurrent update; reload and retry");
    }
}
