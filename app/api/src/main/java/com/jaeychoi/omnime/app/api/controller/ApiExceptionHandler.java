package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jaeychoi.omnime.domain.notice.NoticeNotFoundException;
import com.jaeychoi.omnime.domain.policy.PolicyNotFoundException;
import com.jaeychoi.omnime.domain.user.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.UserNotFoundException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler({
        InvalidSocialIdTokenException.class,
        InvalidSignupTokenException.class,
        InvalidRefreshTokenException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidToken(RuntimeException e) {
        // 토큰 원문은 남기지 않는다. 사유만 기록한다.
        log.info("Token validation failed: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(HttpStatus.UNAUTHORIZED, e.getMessage()));
    }

    /** 재사용은 단순 무효와 구분해서 남긴다. 세션 하나가 통째로 폐기됐다는 뜻이다. */
    @ExceptionHandler(RefreshTokenReusedException.class)
    ResponseEntity<ErrorResponse> handleRefreshTokenReuse(RefreshTokenReusedException e) {
        log.warn("Refresh token reuse detected; the session family was revoked");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(HttpStatus.UNAUTHORIZED, e.getMessage()));
    }

    @ExceptionHandler(UserNotFoundException.class)
    ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler(PolicyNotFoundException.class)
    ResponseEntity<ErrorResponse> handlePolicyNotFound(PolicyNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler(SocialIdentityAlreadyRegisteredException.class)
    ResponseEntity<ErrorResponse> handleAlreadyRegistered(SocialIdentityAlreadyRegisteredException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(HttpStatus.CONFLICT, e.getMessage()));
    }

    @ExceptionHandler(NoticeNotFoundException.class)
    ResponseEntity<ErrorResponse> handleNoticeNotFound(NoticeNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    public record ErrorResponse(Instant timestamp, int status, String error, String message) {

        static ErrorResponse of(HttpStatus status, String message) {
            return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message);
        }
    }
}
