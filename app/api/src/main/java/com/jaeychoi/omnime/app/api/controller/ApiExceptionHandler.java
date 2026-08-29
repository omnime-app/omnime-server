package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.stream.Collectors;

import jakarta.validation.ConstraintViolationException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetSizeLimitExceededException;
import com.jaeychoi.omnime.domain.asset.UnsupportedAssetMimeTypeException;
import com.jaeychoi.omnime.domain.category.BuiltInCategoryCannotBeDeletedException;
import com.jaeychoi.omnime.domain.category.CategoryLimitExceededException;
import com.jaeychoi.omnime.domain.category.CategoryNameAlreadyExistsException;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.InvalidCategoryColorException;
import com.jaeychoi.omnime.domain.interpretation.InterpretationInputRequiredException;
import com.jaeychoi.omnime.domain.interpretation.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.notice.NoticeNotFoundException;
import com.jaeychoi.omnime.domain.notice.PageRequest;
import com.jaeychoi.omnime.domain.policy.PolicyNotFoundException;
import com.jaeychoi.omnime.domain.schedule.InvalidRecurrenceEndAtException;
import com.jaeychoi.omnime.domain.schedule.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.InvalidScheduleCursorException;
import com.jaeychoi.omnime.domain.schedule.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.domain.schedule.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.user.InvalidMinimumConfidenceException;
import com.jaeychoi.omnime.domain.user.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.RequiredConsentsNotAgreedException;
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

    /**
     * {@code @Validated} 가 붙은 컨트롤러의 쿼리 파라미터 검증 실패. 핸들러가 없으면 500이 된다.
     *
     * <p>Hibernate Validator의 기본 메시지는 요청 로케일을 타므로 그대로 내보내지 않고, 어긋난
     * 파라미터 이름만 영어로 조립한다.
     */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException e) {
        String invalid = e.getConstraintViolations().stream()
                .map(violation -> lastNode(violation.getPropertyPath().toString()))
                .distinct()
                .collect(Collectors.joining(", "));
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(HttpStatus.BAD_REQUEST, "Invalid request parameter: " + invalid));
    }

    private static String lastNode(String propertyPath) {
        int lastDot = propertyPath.lastIndexOf('.');
        return lastDot < 0 ? propertyPath : propertyPath.substring(lastDot + 1);
    }

    /** 페이지·커서 요청이 규칙을 벗어났다. 상한은 컨트롤러가 아니라 도메인이 판단한다. */
    @ExceptionHandler({PageRequest.InvalidPageRequestException.class, InvalidScheduleLimitException.class})
    ResponseEntity<ErrorResponse> handleInvalidPaging(RuntimeException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    @ExceptionHandler(UserNotFoundException.class)
    ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler(InvalidMinimumConfidenceException.class)
    ResponseEntity<ErrorResponse> handleInvalidMinimumConfidence(InvalidMinimumConfidenceException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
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

    /** 다른 사용자의 제안에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(ScheduleProposalNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalNotFound(ScheduleProposalNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler(ScheduleProposalAlreadyResolvedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalAlreadyResolved(ScheduleProposalAlreadyResolvedException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(HttpStatus.CONFLICT, e.getMessage()));
    }

    @ExceptionHandler(InterpretationInputRequiredException.class)
    ResponseEntity<ErrorResponse> handleInterpretationInputRequired(InterpretationInputRequiredException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    /**
     * 요청은 멀쩡한데 입력에 일정이 없었다. 클라이언트가 고칠 것이 없으므로 400이 아니라 422로 구분한다.
     */
    @ExceptionHandler(NoScheduleFoundException.class)
    ResponseEntity<ErrorResponse> handleNoScheduleFound(NoScheduleFoundException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ErrorResponse.of(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage()));
    }

    /** 다른 사용자의 일정에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(ScheduleNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleNotFound(ScheduleNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler({
        ScheduleEndAtRequiredException.class,
        InvalidScheduleTimeRangeException.class,
        InvalidReminderOffsetException.class,
        InvalidRecurrenceEndAtException.class,
        InvalidTimezoneException.class,
        InvalidScheduleCursorException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidSchedule(RuntimeException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    /** 기간 조회({@code GET /v1/schedules/range})의 {@code from}/{@code to} 검증 실패다. */
    @ExceptionHandler({InvalidScheduleRangeException.class, ScheduleRangeTooLargeException.class})
    ResponseEntity<ErrorResponse> handleInvalidScheduleRange(RuntimeException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    /** 다른 사용자의 카테고리에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(CategoryNotFoundException.class)
    ResponseEntity<ErrorResponse> handleCategoryNotFound(CategoryNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler({
        CategoryNameAlreadyExistsException.class,
        CategoryLimitExceededException.class,
        BuiltInCategoryCannotBeDeletedException.class
    })
    ResponseEntity<ErrorResponse> handleCategoryConflict(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(HttpStatus.CONFLICT, e.getMessage()));
    }

    @ExceptionHandler(InvalidCategoryColorException.class)
    ResponseEntity<ErrorResponse> handleInvalidCategoryColor(InvalidCategoryColorException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    @ExceptionHandler(RequiredConsentsNotAgreedException.class)
    ResponseEntity<ErrorResponse> handleRequiredConsentsNotAgreed(RequiredConsentsNotAgreedException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    /** 다른 사용자의 asset에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(AssetNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAssetNotFound(AssetNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage()));
    }

    @ExceptionHandler({UnsupportedAssetMimeTypeException.class, AssetSizeLimitExceededException.class})
    ResponseEntity<ErrorResponse> handleInvalidAssetUploadRequest(RuntimeException e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    public record ErrorResponse(Instant timestamp, int status, String error, String message) {

        static ErrorResponse of(HttpStatus status, String message) {
            return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message);
        }
    }
}
