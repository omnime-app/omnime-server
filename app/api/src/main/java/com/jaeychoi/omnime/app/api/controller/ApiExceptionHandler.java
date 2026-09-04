package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jaeychoi.omnime.app.api.config.UnknownInputSourceKeyException;
import com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException;
import com.jaeychoi.omnime.domain.admin.InvalidAdminCredentialsException;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetSizeLimitExceededException;
import com.jaeychoi.omnime.domain.asset.UnsupportedAssetMimeTypeException;
import com.jaeychoi.omnime.domain.category.CategoryLimitExceededException;
import com.jaeychoi.omnime.domain.category.CategoryNameAlreadyExistsException;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.InvalidCategoryColorException;
import com.jaeychoi.omnime.domain.holiday.InvalidHolidayYearException;
import com.jaeychoi.omnime.domain.integration.authorization.InvalidAuthorizationStateException;
import com.jaeychoi.omnime.domain.integration.calendar.TooManyCalendarSyncLinksException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomsUnavailableException;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputRequiredException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotRetryableException;
import com.jaeychoi.omnime.domain.interpretation.job.InvalidInterpretationHistoryCursorException;
import com.jaeychoi.omnime.domain.interpretation.proposal.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalTargetAlreadyChosenException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalTargetNotOfferedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalTargetUnknownException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.notice.NoticeNotFoundException;
import com.jaeychoi.omnime.domain.notice.PageRequest;
import com.jaeychoi.omnime.domain.policy.PolicyNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceEndAtException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.user.account.InvalidNicknameException;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidAccessTokenSubjectException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.automation.InvalidInputSourceKeyException;
import com.jaeychoi.omnime.domain.user.automation.InvalidMinimumConfidenceException;
import com.jaeychoi.omnime.domain.user.consent.RequiredConsentsNotAgreedException;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    /** 정상 동작 중에도 나올 수 있는 결과라 INFO로 남긴다. 나머지 처리된 예외는 WARN이다. */
    private static final Set<HttpStatus> EXPECTED_CLIENT_OUTCOMES = EnumSet.of(
            HttpStatus.UNAUTHORIZED,
            HttpStatus.PAYMENT_REQUIRED,
            HttpStatus.NOT_FOUND,
            HttpStatus.CONFLICT,
            HttpStatus.UNPROCESSABLE_ENTITY);

    @ExceptionHandler({
        InvalidSocialIdTokenException.class,
        InvalidSignupTokenException.class,
        InvalidRefreshTokenException.class,
        InvalidAccessTokenSubjectException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidToken(RuntimeException e, HttpServletRequest request) {
        // 토큰 원문은 남기지 않는다. 사유만 기록한다.
        return respond(HttpStatus.UNAUTHORIZED, e, request);
    }

    /** 재사용은 단순 무효와 구분해서 남긴다. 세션 하나가 통째로 폐기됐다는 뜻이라 WARN이다. */
    @ExceptionHandler(RefreshTokenReusedException.class)
    ResponseEntity<ErrorResponse> handleRefreshTokenReuse(RefreshTokenReusedException e, HttpServletRequest request) {
        log.warn(
                "{} {} -> 401 refresh token reuse detected; the session family was revoked",
                request.getMethod(),
                request.getRequestURI());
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
    ResponseEntity<ErrorResponse> handleConstraintViolation(
            ConstraintViolationException e, HttpServletRequest request) {
        String invalid = e.getConstraintViolations().stream()
                .map(violation -> lastNode(violation.getPropertyPath().toString()))
                .distinct()
                .collect(Collectors.joining(", "));
        return respond(HttpStatus.BAD_REQUEST, e, "Invalid request parameter: " + invalid, request);
    }

    /**
     * 필수 쿼리 파라미터 누락({@code GET /v1/schedules/range}의 {@code from}/{@code to}). 핸들러가 없으면
     * Spring 기본 오류 본문이 나가는데, 클라이언트는 {@link ErrorResponse} 하나만 디코딩한다.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ErrorResponse> handleMissingRequestParameter(
            MissingServletRequestParameterException e, HttpServletRequest request) {
        return respond(
                HttpStatus.BAD_REQUEST, e, "Missing required request parameter: " + e.getParameterName(), request);
    }

    /** 파라미터 타입 변환 실패. 어긋난 값 자체는 사용자 입력이라 남기지 않고 이름만 알린다. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "Invalid request parameter: " + e.getName(), request);
    }

    /** {@code @Valid @RequestBody} 검증 실패. 어긋난 필드 이름만 알리고 값은 알리지 않는다. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleInvalidRequestBody(
            MethodArgumentNotValidException e, HttpServletRequest request) {
        String invalid = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getField)
                .distinct()
                .collect(Collectors.joining(", "));
        return respond(HttpStatus.BAD_REQUEST, e, "Invalid request body: " + invalid, request);
    }

    /** 컨트롤러 파라미터에 직접 붙은 제약의 검증 실패(Spring 6.1+). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> handleHandlerMethodValidation(
            HandlerMethodValidationException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "Invalid request parameter", request);
    }

    /**
     * 본문 파싱 실패(잘린 JSON, 빈 본문, 타입이 맞지 않는 값). 예외 메시지가 본문 일부를 인용하므로
     * 그대로 쓰지 않는다.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadableRequestBody(
            HttpMessageNotReadableException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "Malformed request body", request);
    }

    private static String lastNode(String propertyPath) {
        int lastDot = propertyPath.lastIndexOf('.');
        return lastDot < 0 ? propertyPath : propertyPath.substring(lastDot + 1);
    }

    /** 페이지·커서 요청이 규칙을 벗어났다. 상한은 컨트롤러가 아니라 도메인이 판단한다. */
    /** 지표 조회 기간이 규칙을 벗어났다. 상한은 컨트롤러가 아니라 도메인이 판단한다. */
    @ExceptionHandler(MetricWindow.InvalidMetricWindowException.class)
    ResponseEntity<ErrorResponse> handleInvalidMetricWindow(
            MetricWindow.InvalidMetricWindowException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler({PageRequest.InvalidPageRequestException.class, InvalidScheduleLimitException.class})
    ResponseEntity<ErrorResponse> handleInvalidPaging(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 관리자 로그인 실패. 이메일이 없는 것, 비밀번호가 틀린 것, 정지된 계정이 모두 여기로 온다 —
     * 도메인이 이미 하나로 묶었고 여기서도 가르지 않는다.
     */
    @ExceptionHandler(InvalidAdminCredentialsException.class)
    ResponseEntity<ErrorResponse> handleInvalidAdminCredentials(
            InvalidAdminCredentialsException e, HttpServletRequest request) {
        return respond(HttpStatus.UNAUTHORIZED, e, request);
    }

    /**
     * 로그인은 됐지만 이 등급으로는 할 수 없다. <b>401과 갈라야 한다</b> — 콘솔은 401이면 로그인
     * 화면으로 보내고 403이면 "이 계정으로는 할 수 없다"고 말한다. 섞으면 정지된 관리자가 로그인
     * 화면과 콘솔 사이를 오간다.
     */
    @ExceptionHandler(AdminAccessDeniedException.class)
    ResponseEntity<ErrorResponse> handleAdminAccessDenied(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, e, request);
    }

    /** 탈퇴한 회원도 여기로 온다. 행이 통째로 지워지므로 "나갔다"와 "없었다"가 구분되지 않는다. */
    @ExceptionHandler(AdminUserNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAdminUserNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /**
     * 무료 상한에 걸렸다. <b>429가 아닌 이유</b>는 막힌 것이 속도가 아니라 자격이기 때문이다 —
     * 연동 개수는 기다린다고 풀리지 않고, 변환 횟수도 다음 달까지는 그대로다. 429는 앞으로 진짜 속도
     * 제한이 생길 때를 위해 비워 둔다.
     *
     * <p>둘을 {@code code}로 가른다. 사용자가 할 일이 다르기 때문이다 — 연동은 하나를 빼는 것이고
     * 변환은 다음 달을 기다리는 것이다.
     */
    @ExceptionHandler(PlanLimitExceededException.class)
    ResponseEntity<ErrorResponse> handlePlanLimit(PlanLimitExceededException e, HttpServletRequest request) {
        return respond(
                HttpStatus.PAYMENT_REQUIRED,
                e,
                e.getMessage(),
                request,
                e.limit().name());
    }

    @ExceptionHandler(UserNotFoundException.class)
    ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler(InvalidMinimumConfidenceException.class)
    ResponseEntity<ErrorResponse> handleInvalidMinimumConfidence(
            InvalidMinimumConfidenceException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 자동화 설정의 출처 키가 비었거나 실재하지 않는다. 키가 열려 있다고 아무 문자열이나 되는 것은
     * 아니다 — 연동 카탈로그에 있거나 직접 입력이어야 한다. 값을 고치면 통과하므로 400이다.
     */
    @ExceptionHandler({InvalidInputSourceKeyException.class, UnknownInputSourceKeyException.class})
    ResponseEntity<ErrorResponse> handleInvalidInputSourceKey(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 정규화하고 나면 빈 이름이거나 컬럼 길이를 넘는다. 클라이언트가 고칠 수 있으므로 400이다. */
    @ExceptionHandler(InvalidNicknameException.class)
    ResponseEntity<ErrorResponse> handleInvalidNickname(InvalidNicknameException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 요청 자체는 올바른데 지금 다른 사용자가 그 이름을 쓰고 있다. 값을 고치면 통과하지만 무엇이
     * 잘못됐는지가 아니라 무엇과 부딪혔는지가 원인이므로 400이 아니라 409다 — 카테고리 이름 중복과
     * 같은 선이다.
     */
    @ExceptionHandler(NicknameAlreadyTakenException.class)
    ResponseEntity<ErrorResponse> handleNicknameAlreadyTaken(
            NicknameAlreadyTakenException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /**
     * 달력이 다루는 범위 밖의 연도다. 빈 목록으로 답하지 않는 이유는, 오타 난 연도에 200을 돌려주면
     * 클라이언트가 "그 해에는 공휴일이 없다"로 읽고 조용히 잘못된 달력을 그리기 때문이다.
     */
    @ExceptionHandler(InvalidHolidayYearException.class)
    ResponseEntity<ErrorResponse> handleInvalidHolidayYear(InvalidHolidayYearException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler(PolicyNotFoundException.class)
    ResponseEntity<ErrorResponse> handlePolicyNotFound(PolicyNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler(SocialIdentityAlreadyRegisteredException.class)
    ResponseEntity<ErrorResponse> handleAlreadyRegistered(
            SocialIdentityAlreadyRegisteredException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    @ExceptionHandler(NoticeNotFoundException.class)
    ResponseEntity<ErrorResponse> handleNoticeNotFound(NoticeNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 다른 사용자의 해석 잡에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(InterpretationJobNotFoundException.class)
    ResponseEntity<ErrorResponse> handleInterpretationJobNotFound(
            InterpretationJobNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 이미 성공했거나 아직 끝나지 않았거나, 사용자가 직접 보낸 요청이 아니다. */
    @ExceptionHandler(InterpretationJobNotRetryableException.class)
    ResponseEntity<ErrorResponse> handleInterpretationJobNotRetryable(
            InterpretationJobNotRetryableException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    @ExceptionHandler(InvalidInterpretationHistoryCursorException.class)
    ResponseEntity<ErrorResponse> handleInvalidInterpretationHistoryCursor(
            InvalidInterpretationHistoryCursorException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 다른 사용자의 제안에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(ScheduleProposalNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalNotFound(
            ScheduleProposalNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler(ScheduleProposalAlreadyResolvedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalAlreadyResolved(
            ScheduleProposalAlreadyResolvedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /** 제안은 멀쩡한데 그것이 가리키는 일정을 아직 정하지 못했다. 이미 처리된 제안과 같은 상태 충돌이다. */
    @ExceptionHandler(ScheduleProposalTargetUnknownException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetUnknown(
            ScheduleProposalTargetUnknownException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /** 제안이 내놓지 않은 일정을 대상으로 골라 보냈다. 후보 목록이 바뀐 뒤에 눌렀을 때 난다. */
    @ExceptionHandler({
        ScheduleProposalTargetNotOfferedException.class,
        ScheduleProposalTargetAlreadyChosenException.class
    })
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetChoice(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /**
     * 반영하려는 대상 일정이 하나도 남아 있지 않다. 없는 일정에 손대려 한 것이라 일정을 직접 조회한
     * 것과 같은 404다 — 일부만 사라진 수락은 여기까지 오지 않고 200에 실패 목록으로 나간다.
     */
    @ExceptionHandler(ScheduleTargetGoneException.class)
    ResponseEntity<ErrorResponse> handleScheduleTargetGone(ScheduleTargetGoneException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler(InterpretationInputRequiredException.class)
    ResponseEntity<ErrorResponse> handleInterpretationInputRequired(
            InterpretationInputRequiredException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 요청은 멀쩡한데 입력에 일정이 없었다. 클라이언트가 고칠 것이 없으므로 400이 아니라 422로 구분한다.
     */
    @ExceptionHandler(NoScheduleFoundException.class)
    ResponseEntity<ErrorResponse> handleNoScheduleFound(NoScheduleFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, request);
    }

    /** 다른 사용자의 일정에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(ScheduleNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleNotFound(ScheduleNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler({
        ScheduleEndAtRequiredException.class,
        InvalidScheduleTimeRangeException.class,
        InvalidReminderOffsetException.class,
        InvalidRecurrenceEndAtException.class,
        InvalidTimezoneException.class,
        InvalidScheduleCursorException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidSchedule(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 기간 조회({@code GET /v1/schedules/range})의 {@code from}/{@code to} 검증 실패다. */
    @ExceptionHandler({InvalidScheduleRangeException.class, ScheduleRangeTooLargeException.class})
    ResponseEntity<ErrorResponse> handleInvalidScheduleRange(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 다른 사용자의 카테고리에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(CategoryNotFoundException.class)
    ResponseEntity<ErrorResponse> handleCategoryNotFound(CategoryNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler({CategoryNameAlreadyExistsException.class, CategoryLimitExceededException.class})
    ResponseEntity<ErrorResponse> handleCategoryConflict(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    @ExceptionHandler(InvalidCategoryColorException.class)
    ResponseEntity<ErrorResponse> handleInvalidCategoryColor(
            InvalidCategoryColorException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler(RequiredConsentsNotAgreedException.class)
    ResponseEntity<ErrorResponse> handleRequiredConsentsNotAgreed(
            RequiredConsentsNotAgreedException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 다른 사용자의 asset에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(AssetNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAssetNotFound(AssetNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler({UnsupportedAssetMimeTypeException.class, AssetSizeLimitExceededException.class})
    ResponseEntity<ErrorResponse> handleInvalidAssetUploadRequest(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler({IntegrationProviderNotFoundException.class, IntegrationConnectionNotFoundException.class})
    ResponseEntity<ErrorResponse> handleIntegrationNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /**
     * 제공자 키를 엉뚱한 엔드포인트에 보냈거나(캘린더 동기화에 메신저 키), 한 번에 다룰 수 있는 링크
     * 수를 넘었다. 둘 다 요청을 고치면 통과하므로 400이다 — 없는 키(404)와 나누어야 앱이 "오타"와
     * "잘못된 자리"를 구분한다.
     */
    @ExceptionHandler({IntegrationProviderKindMismatchException.class, TooManyCalendarSyncLinksException.class})
    ResponseEntity<ErrorResponse> handleInvalidCalendarSyncRequest(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 요청은 올바른데 지금은 할 수 없다. 아직 열지 않은 제공자이거나, 다시 동의를 받아야 하는 연동이다.
     * 둘 다 클라이언트가 값을 고쳐서 해결할 일이 아니므로 400이 아니다.
     */
    @ExceptionHandler({IntegrationProviderNotAvailableException.class, IntegrationNeedsReconsentException.class})
    ResponseEntity<ErrorResponse> handleIntegrationConflict(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /**
     * 웹훅 요청이 제공자가 보낸 것임을 확인하지 못했다. 이 엔드포인트는 인증 없이 열려 있어 아무나
     * 두드릴 수 있으므로, 사유는 로그에만 남기고 응답에는 싣지 않는다 — 무엇이 어긋났는지 되돌려 주면
     * 서명을 맞춰 보는 실마리가 된다. 정상 동작 중에는 나오지 않을 결과라 WARN이다.
     */
    @ExceptionHandler(InboundEventVerificationFailedException.class)
    ResponseEntity<ErrorResponse> handleInboundEventVerificationFailure(
            InboundEventVerificationFailedException e, HttpServletRequest request) {
        log.warn(
                "{} {} -> 401 inbound event verification failed: {}",
                request.getMethod(),
                request.getRequestURI(),
                e.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(HttpStatus.UNAUTHORIZED, "Inbound event could not be verified"));
    }

    /** state 원문은 응답에도 로그에도 남기지 않는다. 어느 이유로 막혔는지 알려 주지 않는다. */
    @ExceptionHandler(InvalidAuthorizationStateException.class)
    ResponseEntity<ErrorResponse> handleInvalidAuthorizationState(
            InvalidAuthorizationStateException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 우리 잘못도 클라이언트 잘못도 아니고 제공자가 쓸 수 있는 답을 주지 않았다. 502로 구분해야 앱이
     * "잠시 후 다시" 와 "설정을 고치세요"를 섞지 않는다.
     */
    @ExceptionHandler({IntegrationTokenExchangeFailedException.class, IntegrationRoomsUnavailableException.class})
    ResponseEntity<ErrorResponse> handleIntegrationUpstreamFailure(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_GATEWAY, e, request);
    }

    private static ResponseEntity<ErrorResponse> respond(HttpStatus status, Exception e, HttpServletRequest request) {
        return respond(status, e, e.getMessage(), request);
    }

    /**
     * 처리된 예외를 한 곳에서 기록하고 응답으로 바꾼다. 요청 본문·토큰·개인정보는 남기지 않고 메서드,
     * 경로, 상태, 예외 타입, 응답 메시지만 남긴다 — 응답으로 나가는 메시지는 이미 사용자에게 보이는
     * 값이라 새로 새는 정보가 없다.
     */
    private static ResponseEntity<ErrorResponse> respond(
            HttpStatus status, Exception e, String message, HttpServletRequest request) {
        return respond(status, e, message, request, null);
    }

    private static ResponseEntity<ErrorResponse> respond(
            HttpStatus status, Exception e, String message, HttpServletRequest request, String code) {
        if (EXPECTED_CLIENT_OUTCOMES.contains(status)) {
            log.info(
                    "{} {} -> {} {}: {}",
                    request.getMethod(),
                    request.getRequestURI(),
                    status.value(),
                    e.getClass().getSimpleName(),
                    message);
        } else {
            log.warn(
                    "{} {} -> {} {}: {}",
                    request.getMethod(),
                    request.getRequestURI(),
                    status.value(),
                    e.getClass().getSimpleName(),
                    message);
        }
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message, code));
    }

    /**
     * {@code code}는 무료 상한처럼 <b>같은 상태 코드가 두 가지를 뜻할 때</b>만 채운다. 그 밖의 오류는
     * 상태 코드 하나로 갈리므로 비어 있고, 비면 응답에서 아예 빠진다 — 늘 {@code null}로 나가는 칸이
     * 있으면 클라이언트가 그것을 채워질 값으로 오해한다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ErrorResponse(Instant timestamp, int status, String error, String message, String code) {

        static ErrorResponse of(HttpStatus status, String message) {
            return of(status, message, null);
        }

        static ErrorResponse of(HttpStatus status, String message, String code) {
            return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, code);
        }
    }
}
