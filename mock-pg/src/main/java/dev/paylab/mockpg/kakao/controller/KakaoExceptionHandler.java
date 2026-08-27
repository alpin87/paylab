package dev.paylab.mockpg.kakao.controller;

import dev.paylab.mockpg.kakao.error.KakaoException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class KakaoExceptionHandler {

    @ExceptionHandler(KakaoException.class)
    public ResponseEntity<Map<String, Object>> handle(KakaoException e) {
        return ResponseEntity.status(e.code.httpStatus)
                .body(Map.of("error_code", e.code.errorCode, "error_message", e.code.errorMessage));
    }
}
