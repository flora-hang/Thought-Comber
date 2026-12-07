package com.thoughtcomber.api;

import com.thoughtcomber.core.Exceptions.InvalidAnswerException;
import com.thoughtcomber.core.Exceptions.SessionNotFoundException;
import com.thoughtcomber.core.Exceptions.SessionStateException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps domain exceptions to HTTP errors. Messages never echo what the user wrote.
 * Framework errors such as 405 and 415 keep Spring's defaults.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(SessionNotFoundException.class)
    ResponseEntity<ErrorResponse> notFound(SessionNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.code(), e.getMessage()));
    }

    @ExceptionHandler(InvalidAnswerException.class)
    ResponseEntity<ErrorResponse> invalid(InvalidAnswerException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(e.code(), e.getMessage()));
    }

    @ExceptionHandler(SessionStateException.class)
    ResponseEntity<ErrorResponse> conflict(SessionStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.code(), e.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> malformed(HttpMessageNotReadableException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("MALFORMED_REQUEST", "The request body must be JSON like {\"text\": \"...\"}."));
    }
}
