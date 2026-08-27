package dev.paylab.mockpg.api;

import dev.paylab.mockpg.domain.PgException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PgExceptionHandler {

    @ExceptionHandler(PgException.class)
    public ResponseEntity<Map<String, String>> handle(PgException e) {
        return ResponseEntity.status(e.code.httpStatus)
                .body(Map.of("code", e.code.name(), "message", e.code.message));
    }
}
