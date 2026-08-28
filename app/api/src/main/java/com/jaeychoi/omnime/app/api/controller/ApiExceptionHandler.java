package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jaeychoi.omnime.domain.user.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.SocialIdentityAlreadyRegisteredException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler({InvalidSocialIdTokenException.class, InvalidSignupTokenException.class})
    ResponseEntity<ErrorResponse> handleInvalidToken(RuntimeException e) {
        // 토큰 원문은 남기지 않는다. 사유만 기록한다.
        log.info("토큰 검증 실패: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(HttpStatus.UNAUTHORIZED, e.getMessage()));
    }

    @ExceptionHandler(SocialIdentityAlreadyRegisteredException.class)
    ResponseEntity<ErrorResponse> handleAlreadyRegistered(SocialIdentityAlreadyRegisteredException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(HttpStatus.CONFLICT, e.getMessage()));
    }

    public record ErrorResponse(Instant timestamp, int status, String error, String message) {

        static ErrorResponse of(HttpStatus status, String message) {
            return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message);
        }
    }
}
