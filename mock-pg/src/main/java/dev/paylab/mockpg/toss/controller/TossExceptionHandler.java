package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.toss.error.TossException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class TossExceptionHandler {

    @ExceptionHandler(TossException.class)
    public ResponseEntity<Map<String, String>> handle(TossException e) {
        return ResponseEntity.status(e.code.httpStatus)
                .body(Map.of("code", e.code.name(), "message", e.code.message));
    }
}
