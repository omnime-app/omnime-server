package com.jaeychoi.omnime.app.api.controller;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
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
import com.jaeychoi.omnime.domain.admin.account.AdminAccountNotFoundException;
import com.jaeychoi.omnime.domain.admin.account.AdminAccountRefusedException;
import com.jaeychoi.omnime.domain.admin.account.AdminEmailTakenException;
import com.jaeychoi.omnime.domain.admin.billing.AdminEntitlementGrantNotFoundException;
import com.jaeychoi.omnime.domain.admin.catalog.CatalogEventNotFoundException;
import com.jaeychoi.omnime.domain.admin.catalog.InvalidBreakdownException;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;
import com.jaeychoi.omnime.domain.admin.feature.BehaviorFeatureNotFoundException;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryNotFoundException;
import com.jaeychoi.omnime.domain.admin.inquiry.InquiryAlreadyAnsweredException;
import com.jaeychoi.omnime.domain.admin.marketing.InvalidMarketingPushException;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingPushRejectedException;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeNotFoundException;
import com.jaeychoi.omnime.domain.admin.notice.NoticeEditIsEmptyException;
import com.jaeychoi.omnime.domain.admin.notice.image.ForeignNoticeImageException;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageLimitExceededException;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageNotFoundException;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageTooLargeException;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageUnavailableException;
import com.jaeychoi.omnime.domain.admin.notice.image.UnsupportedNoticeImageTypeException;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCaseNotFoundException;
import com.jaeychoi.omnime.domain.admin.ops.InvalidOpsOperatorException;
import com.jaeychoi.omnime.domain.admin.ops.OpsAdminNotFoundException;
import com.jaeychoi.omnime.domain.admin.ops.OpsChannelUserTakenException;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorNotLinkedException;
import com.jaeychoi.omnime.domain.admin.report.AdminReportNotFoundException;
import com.jaeychoi.omnime.domain.admin.report.ReportNotResolvableException;
import com.jaeychoi.omnime.domain.admin.suspension.InvalidSuspensionException;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamNotFoundException;
import com.jaeychoi.omnime.domain.admin.withdrawal.WithdrawalFeedbackNotFoundException;
import com.jaeychoi.omnime.domain.admin.word.BannedWordNotFoundException;
import com.jaeychoi.omnime.domain.admin.word.InvalidBannedWordException;
import com.jaeychoi.omnime.domain.appversion.AppVersionPolicyNotFoundException;
import com.jaeychoi.omnime.domain.appversion.InvalidAppVersionPolicyException;
import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetSizeLimitExceededException;
import com.jaeychoi.omnime.domain.asset.UnsupportedAssetMimeTypeException;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionAlreadyUndoneException;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionDecidedException;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionNotFoundException;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionNotUndoableException;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionUndoExpiredException;
import com.jaeychoi.omnime.domain.billing.grant.InvalidEntitlementGrantException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.category.CategoryLimitExceededException;
import com.jaeychoi.omnime.domain.category.CategoryNameAlreadyExistsException;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.InvalidCategoryColorException;
import com.jaeychoi.omnime.domain.category.InvalidChallengeRecurrenceException;
import com.jaeychoi.omnime.domain.category.RecurrenceRequiredException;
import com.jaeychoi.omnime.domain.category.ShiftTypeChangeHasSchedulesException;
import com.jaeychoi.omnime.domain.category.shift.CategoryNotShiftException;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftTypeNotFoundException;
import com.jaeychoi.omnime.domain.category.shift.InvalidShiftTypeException;
import com.jaeychoi.omnime.domain.category.shift.ShiftTypeLimitExceededException;
import com.jaeychoi.omnime.domain.holiday.InvalidHolidayYearException;
import com.jaeychoi.omnime.domain.inquiry.InquiryNotFoundException;
import com.jaeychoi.omnime.domain.integration.authorization.InvalidAuthorizationStateException;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.InvalidSyncedSchedulePairPageException;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.TooManyImportedSchedulesException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarAccountNotFoundException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarImportNotSupportedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ImportCalendarNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomsUnavailableException;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationInputRequiredException;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.NoEarlierPromptVersionException;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersionNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersionNotReadableException;
import com.jaeychoi.omnime.domain.interpretation.job.AnalysisInProgressException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationContinuationException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotRetryableException;
import com.jaeychoi.omnime.domain.interpretation.job.InvalidDeviceContextException;
import com.jaeychoi.omnime.domain.interpretation.job.InvalidInterpretationHistoryCursorException;
import com.jaeychoi.omnime.domain.interpretation.job.InvalidMessageMentionException;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetChange;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.CourseEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.InviteAnswerMissingException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ProposalAlreadyHandledException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyRevertedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotEditableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotUndoableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalOccurrenceMismatchException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepNotOfferedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepsChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetAlreadyChosenException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotATodoException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotOfferedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetUnknownException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalUndoExpiredException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.StepEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.interpretation.view.InvalidViewMatchCursorException;
import com.jaeychoi.omnime.domain.memo.BlankMemoTextException;
import com.jaeychoi.omnime.domain.memo.InvalidMemoCursorException;
import com.jaeychoi.omnime.domain.memo.MemoAlreadySentException;
import com.jaeychoi.omnime.domain.memo.MemoNotFoundException;
import com.jaeychoi.omnime.domain.memo.TooManyMemosException;
import com.jaeychoi.omnime.domain.moderation.block.BlockTargetNotFoundException;
import com.jaeychoi.omnime.domain.moderation.block.InvalidBlockException;
import com.jaeychoi.omnime.domain.moderation.report.OwnReportTargetException;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetNotFoundException;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportNotFoundException;
import com.jaeychoi.omnime.domain.moderation.word.ContentNotAllowedException;
import com.jaeychoi.omnime.domain.notice.NoticeNotFoundException;
import com.jaeychoi.omnime.domain.notification.InvalidDeviceTokenException;
import com.jaeychoi.omnime.domain.policy.PolicyNotFoundException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.ask.RosterAskNotFoundException;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
import com.jaeychoi.omnime.domain.roster.manage.RosterConversionUnconfirmedException;
import com.jaeychoi.omnime.domain.roster.manage.RosterEditBreaksConditionsException;
import com.jaeychoi.omnime.domain.roster.publish.RosterWarningsUnconfirmedException;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.solve.RosterCandidateNotFoundException;
import com.jaeychoi.omnime.domain.roster.solve.RosterDraftHasEditsException;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRunNotFoundException;
import com.jaeychoi.omnime.domain.roster.swap.InvalidRosterSwapException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapBreaksConditionsException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapNotFoundException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapStateException;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplateNotFoundException;
import com.jaeychoi.omnime.domain.schedule.conflict.InconsistentRecurrenceException;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopNotFoundException;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopOutOfRangeException;
import com.jaeychoi.omnime.domain.schedule.course.InvalidCourseStopException;
import com.jaeychoi.omnime.domain.schedule.course.NotItineraryScheduleException;
import com.jaeychoi.omnime.domain.schedule.course.TooManyCourseStopsException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidAnniversarySinceYearException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidMilestoneDaysException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceEndAtException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceWeekdaysException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleColorException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTitleException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.exception.TeamScheduleNotRestorableException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarUnsupportedException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarDateMismatchException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarOutOfRangeException;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceMoveTooFarException;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceNotFoundException;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleNotRecurringException;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitNotSupportedException;
import com.jaeychoi.omnime.domain.schedule.occurrence.TooManyOccurrenceOverridesException;
import com.jaeychoi.omnime.domain.schedule.overtime.InvalidShiftOvertimeException;
import com.jaeychoi.omnime.domain.schedule.overtime.NotAShiftException;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimePlanChangedException;
import com.jaeychoi.omnime.domain.schedule.sharing.OwnerCannotLeaveScheduleException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleChangedException;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InvalidShareLinkException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkDurationNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkGoneException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareSeatsFullException;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ScheduleMemberNotFoundException;
import com.jaeychoi.omnime.domain.schedule.shift.InvalidShiftTimeException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimitExceededException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategoryRequiredException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftRecurrenceNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeNotFoundException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRequiredException;
import com.jaeychoi.omnime.domain.schedule.step.InvalidScheduleStepTitleException;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepNotFoundException;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepTitleTooLongException;
import com.jaeychoi.omnime.domain.schedule.step.TooManyScheduleStepsException;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleNotShareableException;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleTypeChangeNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.team.create.InvalidTeamScheduleException;
import com.jaeychoi.omnime.domain.schedule.team.create.TeamScheduleAfterEndException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamApplicationNotFoundException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswerNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleApplyNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleDismissNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleReconfirmNotPendingException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleRejoinNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollApplyNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollRemindTooSoonException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollReplaceInvalidException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.TeamChangedException;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteGoneException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.invite.TeamOwnerBlockedException;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequestDecidedException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequestNotFoundException;
import com.jaeychoi.omnime.domain.team.manage.OwnerCannotLeaveTeamException;
import com.jaeychoi.omnime.domain.team.manage.TeamEndsBeforeSchedulesException;
import com.jaeychoi.omnime.domain.team.manage.TeamHasUpcomingSchedulesException;
import com.jaeychoi.omnime.domain.team.manage.TeamManagerRequiredException;
import com.jaeychoi.omnime.domain.team.manage.TeamMemberNotFoundException;
import com.jaeychoi.omnime.domain.team.manage.TeamNotRestorableException;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.theme.manage.ColorThemeAlreadyExistsException;
import com.jaeychoi.omnime.domain.theme.manage.ColorThemeNotFoundException;
import com.jaeychoi.omnime.domain.theme.manage.UnreadableColorThemeException;
import com.jaeychoi.omnime.domain.user.account.InvalidNicknameException;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.ProfilePhotoNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UnknownTimezoneException;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.WithdrawalBlockedException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidAccessTokenSubjectException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.automation.InvalidInputSourceKeyException;
import com.jaeychoi.omnime.domain.user.automation.InvalidMinimumConfidenceException;
import com.jaeychoi.omnime.domain.user.consent.RequiredConsentsNotAgreedException;
import com.jaeychoi.omnime.domain.user.withdrawal.InvalidWithdrawalFeedbackException;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    /** Postgres가 외래 키 위반에 붙이는 SQLSTATE. 표준이 정한 값이라 드라이버 클래스를 알 필요가 없다. */
    private static final String FOREIGN_KEY_VIOLATION = "23503";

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
        com.jaeychoi.omnime.domain.user.auth.exception.InvalidRestoreTokenException.class,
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
    @ExceptionHandler({
        MetricWindow.InvalidMetricWindowException.class,
        EventFilter.InvalidEventFilterException.class,
        InvalidBreakdownException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidMetricWindow(RuntimeException e, HttpServletRequest request) {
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

    /** 기능 선택에 그런 항목이 없다. 항목은 서버가 정한 목록이다. 이벤트 탐색은 카탈로그에 없는 이벤트를 열지 않는다. */
    @ExceptionHandler({BehaviorFeatureNotFoundException.class, CatalogEventNotFoundException.class})
    ResponseEntity<ErrorResponse> handleBehaviorFeatureNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 그런 문의가 없다. 작성자 계정이 통째로 지워지면 문의도 함께 사라지므로 그 경우도 여기로 온다. */
    @ExceptionHandler({AdminInquiryNotFoundException.class, WithdrawalFeedbackNotFoundException.class})
    ResponseEntity<ErrorResponse> handleAdminInquiryNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 그런 공지가 없다. 사용자용 조회와 달리 예약된 것도 찾으므로, 여기서 없다면 정말로 없는 것이다. */
    @ExceptionHandler(ColorThemeNotFoundException.class)
    ResponseEntity<ErrorResponse> handleColorThemeNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 이름은 한 번 내보내면 바꾸지 않는 것이라, 이미 있는 이름으로 만들려는 것은 지금 상태와 부딪힌 것이다. */
    @ExceptionHandler(ColorThemeAlreadyExistsException.class)
    ResponseEntity<ErrorResponse> handleColorThemeAlreadyExists(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /** 글자가 바탕 위에서 읽히지 않는 테마. 모자란 곳이 message에 있다 — 색을 고치면 통과한다. */
    @ExceptionHandler(UnreadableColorThemeException.class)
    ResponseEntity<ErrorResponse> handleUnreadableColorTheme(
            UnreadableColorThemeException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "UNREADABLE_THEME");
    }

    @ExceptionHandler(AdminNoticeNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAdminNoticeNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /**
     * 바꿀 칸을 하나도 주지 않은 수정이다. 지금 상태와 부딪힌 것이 아니라 요청 자체가 비어 있는
     * 것이므로 409가 아니라 400이다 — 값을 채워 다시 부르면 그대로 통과한다.
     */
    @ExceptionHandler(NoticeEditIsEmptyException.class)
    ResponseEntity<ErrorResponse> handleNoticeEditIsEmpty(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 공지 사진이 잘못됐다. 모두 고쳐서 다시 보내면 통과하므로 400이고, 운영자에게 할 일을 다르게 말해야 해서 code로 가른다 — 다른 사이트
     * 사진은 파일로 받아 올리고, 쓸 수 없는 우리 사진은 다시 올리고, 너무 많으면 뺀다.
     */
    @ExceptionHandler(UnsupportedNoticeImageTypeException.class)
    ResponseEntity<ErrorResponse> handleUnsupportedNoticeImageType(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "NOTICE_IMAGE_UNSUPPORTED_TYPE");
    }

    @ExceptionHandler(NoticeImageTooLargeException.class)
    ResponseEntity<ErrorResponse> handleNoticeImageTooLarge(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "NOTICE_IMAGE_TOO_LARGE");
    }

    @ExceptionHandler(NoticeImageLimitExceededException.class)
    ResponseEntity<ErrorResponse> handleNoticeImageLimitExceeded(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "NOTICE_IMAGE_LIMIT_EXCEEDED");
    }

    @ExceptionHandler(ForeignNoticeImageException.class)
    ResponseEntity<ErrorResponse> handleForeignNoticeImage(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "NOTICE_IMAGE_FOREIGN");
    }

    @ExceptionHandler(NoticeImageUnavailableException.class)
    ResponseEntity<ErrorResponse> handleNoticeImageUnavailable(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "NOTICE_IMAGE_UNAVAILABLE");
    }

    @ExceptionHandler(NoticeImageNotFoundException.class)
    ResponseEntity<ErrorResponse> handleNoticeImageNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 광고성 푸시의 문구나 열쇠가 틀렸다. 고쳐서 다시 보내면 통과하므로 400이고, 어느 칸인지는 code로 가른다. */
    @ExceptionHandler(InvalidMarketingPushException.class)
    ResponseEntity<ErrorResponse> handleInvalidMarketingPush(
            InvalidMarketingPushException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, e.code());
    }

    /**
     * 광고성 푸시가 지금 상태와 부딪혔다 — 야간({@code QUIET_HOURS}), 받을 사람 없음({@code NO_RECIPIENTS}), 확인한 수가
     * 지금과 다름({@code AUDIENCE_CHANGED}). 마지막 것은 지금 수를 {@code details}에 싣는다 — 화면은 그 수로 확인 창을
     * 다시 띄운다.
     */
    @ExceptionHandler(MarketingPushRejectedException.class)
    ResponseEntity<ErrorResponse> handleMarketingPushRejected(
            MarketingPushRejectedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.CONFLICT, e, e.getMessage(), request, e.reason().name());
        if (e.reason() != MarketingPushRejectedException.Reason.AUDIENCE_CHANGED) {
            return response;
        }
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new AudienceChangedDetail(e.currentRecipients()))));
    }

    /** 지금 센 받는 사람 수. */
    public record AudienceChangedDetail(long recipients) {}

    /**
     * 이미 답한 문의다. 요청이 잘못된 것이 아니라 지금 상태와 부딪힌 것이므로 400이 아니라 409다 —
     * 콘솔은 이 답을 받으면 다시 읽어서 먼저 나간 답을 보여 줘야 한다.
     */
    @ExceptionHandler(InquiryAlreadyAnsweredException.class)
    ResponseEntity<ErrorResponse> handleInquiryAlreadyAnswered(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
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

    /**
     * 받지 않는 거래. {@code code}로 가른다 — 앱이 할 일이 다르다. 다른 계정의 구매는 지금 상태와 부딪힌
     * 것이라 409이고, 나머지(서명이 틀림·가족 공유·파는 상품 아님)는 요청 자체가 받을 수 없는 것이라 422다.
     */
    @ExceptionHandler(StorePurchaseRejectedException.class)
    ResponseEntity<ErrorResponse> handleStorePurchaseRejected(
            StorePurchaseRejectedException e, HttpServletRequest request) {
        HttpStatus status = e.reason() == StorePurchaseRejectedException.Reason.OTHER_ACCOUNT
                ? HttpStatus.CONFLICT
                : HttpStatus.UNPROCESSABLE_ENTITY;
        return respond(status, e, e.getMessage(), request, e.reason().name());
    }

    /** 관리자가 줄 수 없는 권한(끝나는 때·이유·종류가 맞지 않음). 값을 고치면 통과한다. */
    @ExceptionHandler(InvalidEntitlementGrantException.class)
    ResponseEntity<ErrorResponse> handleInvalidEntitlementGrant(
            InvalidEntitlementGrantException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler(AdminEntitlementGrantNotFoundException.class)
    ResponseEntity<ErrorResponse> handleEntitlementGrantNotFound(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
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
    /** 기기 토큰이 비었거나 512자를 넘는다. 처리기가 없던 때는 500으로 나갔다. */
    @ExceptionHandler(InvalidDeviceTokenException.class)
    ResponseEntity<ErrorResponse> handleInvalidDeviceToken(InvalidDeviceTokenException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler(InvalidNicknameException.class)
    ResponseEntity<ErrorResponse> handleInvalidNickname(InvalidNicknameException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 탈퇴 본문의 사유가 없거나 OTHER의 글이 200자를 넘는다. 탈퇴는 하지 않았다 — 고쳐 다시 부르면 된다. */
    @ExceptionHandler(InvalidWithdrawalFeedbackException.class)
    ResponseEntity<ErrorResponse> handleInvalidWithdrawalFeedback(
            InvalidWithdrawalFeedbackException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler(UnknownTimezoneException.class)
    ResponseEntity<ErrorResponse> handleUnknownTimezone(UnknownTimezoneException e, HttpServletRequest request) {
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
    /** 같은 일정을 이미 분석하고 있다. 한도를 깎지 않았다 — 앱은 "이미 분석하고 있어요"를 띄우고 결과를 기다린다. */
    @ExceptionHandler(AnalysisInProgressException.class)
    ResponseEntity<ErrorResponse> handleAnalysisInProgress(AnalysisInProgressException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이 일정을 이미 분석하고 있어요.", request, "ANALYSIS_IN_PROGRESS");
    }

    /**
     * [남은 일정 찾기]를 받을 수 없다 — 기준 없음({@code CONTINUATION_NOT_AVAILABLE}), 이미 이어 찾음({@code ALREADY_CONTINUED}), 사진을 다시 볼
     * 수 없음({@code PHOTO_UNAVAILABLE}). 요청을 만들지 않았고 한도도 깎지 않았다. 앱은 코드로 문구를 가르고 대화를 다시 읽는다.
     */
    @ExceptionHandler(InterpretationContinuationException.class)
    ResponseEntity<ErrorResponse> handleInterpretationContinuation(
            InterpretationContinuationException e, HttpServletRequest request) {
        return respond(
                HttpStatus.CONFLICT, e, e.getMessage(), request, e.reason().name());
    }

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

    @ExceptionHandler(InvalidViewMatchCursorException.class)
    ResponseEntity<ErrorResponse> handleInvalidViewMatchCursor(
            InvalidViewMatchCursorException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 다른 사용자의 메모를 가리킨 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(MemoNotFoundException.class)
    ResponseEntity<ErrorResponse> handleMemoNotFound(MemoNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 내 문의가 아니거나 없다. 남의 문의가 있는지는 알려 주지 않는다. */
    @ExceptionHandler(InquiryNotFoundException.class)
    ResponseEntity<ErrorResponse> handleInquiryNotFound(InquiryNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /**
     * AI에 보내려던 메모가 이미 메모장에 없다 — 다른 기기에서 먼저 보냈거나 두 번 눌렀다. 아무것도 빼지 않았고 한도도 깎지 않았다.
     * 409가 여럿이라 코드로 가른다 — 앱은 메모장을 새로 고치고 "이미 보낸 메모예요"를 띄운다.
     */
    @ExceptionHandler(MemoAlreadySentException.class)
    ResponseEntity<ErrorResponse> handleMemoAlreadySent(MemoAlreadySentException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "MEMO_ALREADY_SENT");
    }

    /** 공백을 걷어 내면 빈 메모이거나, 우리가 준 적 없는 커서이거나, 한 번에 보낼 수 있는 메모 수를 넘겼다. 요청을 고치면 통과하므로 400이다. */
    @ExceptionHandler({BlankMemoTextException.class, InvalidMemoCursorException.class, TooManyMemosException.class})
    ResponseEntity<ErrorResponse> handleInvalidMemoRequest(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 다른 사용자의 제안에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. */
    @ExceptionHandler(ScheduleProposalNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalNotFound(
            ScheduleProposalNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /**
     * 다른 기기(또는 같은 기기의 두 번째 요청)가 먼저 결정했다. <b>코드를 싣는 것은 같은 409가 여럿이라서다</b>
     * — 대상을 아직 정하지 못한 제안도 409인데, 그쪽은 사용자가 대상을 고르면 다시 수락할 수 있고 이쪽은
     * 다시 할 일이 없다. 앱은 이 코드를 보고 오류 대신 카드를 목록에서 뺀다.
     */
    /** 버전 모양이 틀렸거나 최소가 최신보다 높다. 콘솔이 코드로 갈라 제 문구를 쓴다. */
    @ExceptionHandler(InvalidAppVersionPolicyException.class)
    ResponseEntity<ErrorResponse> handleInvalidAppVersionPolicy(
            InvalidAppVersionPolicyException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "INVALID_APP_VERSION_POLICY");
    }

    @ExceptionHandler(AppVersionPolicyNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAppVersionPolicyNotFound(
            AppVersionPolicyNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler(ScheduleProposalAlreadyResolvedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalAlreadyResolved(
            ScheduleProposalAlreadyResolvedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "PROPOSAL_ALREADY_RESOLVED");
    }

    /** 제안은 멀쩡한데 그것이 가리키는 일정을 아직 정하지 못했다. 이미 처리된 제안과 같은 상태 충돌이다. */
    /** 모임 제안을 다른 멤버가 먼저 처리했다. 앱은 "이미 처리된 일정이에요"를 띄우고 칸을 다시 불러 카드를 뺀다. */
    @ExceptionHandler(ProposalAlreadyHandledException.class)
    ResponseEntity<ErrorResponse> handleProposalAlreadyHandled(
            ProposalAlreadyHandledException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이미 처리된 일정이에요.", request, "PROPOSAL_ALREADY_HANDLED");
    }

    @ExceptionHandler(ScheduleProposalTargetUnknownException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetUnknown(
            ScheduleProposalTargetUnknownException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /**
     * 고치려던 하위 작업이 지금 목록에 하나도 없다. 제안이 기다리는 동안 사용자가 그 줄을 지웠거나 이름을
     * 바꿨다. 409가 여럿이라 코드로 가른다 — 앱은 "그 하위 작업이 이미 없어요"를 띄운다.
     */
    /** 참여 답 카드를 받아들이는데 무엇으로 답할지 없다 — 앱이 [참여]·[불참] 중 누른 것을 싣지 않았고 AI도 확신하지 못했다. */
    @ExceptionHandler(InviteAnswerMissingException.class)
    ResponseEntity<ErrorResponse> handleInviteAnswerMissing(
            InviteAnswerMissingException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "INVITE_ANSWER_MISSING");
    }

    @ExceptionHandler(StepEditsNothingToApplyException.class)
    ResponseEntity<ErrorResponse> handleStepEditsNothingToApply(
            StepEditsNothingToApplyException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "STEPS_CHANGED");
    }

    /**
     * 고치려던 코스의 곳이 지금 코스에 하나도 없고 더할 곳도 없다. 제안이 기다리는 동안 그 곳이 지워졌거나, 고른 여정의 코스에 말한
     * 곳이 없다. 하위 작업과 같은 409이고 코드로 가른다 — 앱은 "그 곳이 이미 코스에 없어요"를 띄운다.
     */
    @ExceptionHandler(CourseEditsNothingToApplyException.class)
    ResponseEntity<ErrorResponse> handleCourseEditsNothingToApply(
            CourseEditsNothingToApplyException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "COURSE_CHANGED");
    }

    /** 제안이 내놓지 않은 하위 작업을 골라 보냈다. 대상 고르기와 같은 409다. */
    @ExceptionHandler(ScheduleProposalStepNotOfferedException.class)
    ResponseEntity<ErrorResponse> handleStepNotOffered(
            ScheduleProposalStepNotOfferedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /**
     * 고를 수 없는 일정을 대상으로 골라 보냈다 — 없는 일정·남의 일정·가져온 일정이다. 셋을 가르지 않는다: 가르면
     * 남의 일정이 있는지를 알려 주게 된다.
     */
    @ExceptionHandler(ScheduleProposalTargetNotOfferedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetNotOffered(
            ScheduleProposalTargetNotOfferedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    /**
     * 서버가 이미 대상을 정한 제안에 선택을 보냈다. 인박스가 두 기기에서 열려 있으면 생긴다.
     * 409가 여럿이라 코드로 가른다 — 앱은 목록을 다시 읽어 정해진 대상을 보여 준다.
     */
    @ExceptionHandler(ScheduleProposalTargetAlreadyChosenException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetAlreadyChosen(
            ScheduleProposalTargetAlreadyChosenException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "TARGET_ALREADY_CHOSEN");
    }

    /**
     * 하위 작업을 할 일 종류가 아닌 일정에 넣으려 했다. 요청 모양은 멀쩡하고 그 일정의 종류가 맞지 않는 것이라 422다.
     * 코드를 싣는 것은 앱이 할 일이 정해져 있어서다 — 그 일정을 할 일 종류로 바꾼 뒤 다시 수락한다.
     */
    @ExceptionHandler(ScheduleProposalTargetNotATodoException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetNotATodo(
            ScheduleProposalTargetNotATodoException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "TARGET_NOT_A_TODO");
    }

    /**
     * 종일 일정에 분 단위 이동("30분 뒤로")을 얹으려 했다 — 옮길 시각이 없다. 대상이 하나뿐이거나 전부 종일이면 여기로
     * 오고, 제안은 대기 그대로다. 앱은 코드로 "종일 일정은 시각을 옮길 수 없어요."를 띄운다. 대상이 여럿이고 일부만
     * 종일이면 수락은 성공하고 그 대상만 실패 목록에 같은 말로 실린다.
     */
    @ExceptionHandler(AllDayTimeShiftException.class)
    ResponseEntity<ErrorResponse> handleAllDayTimeShift(AllDayTimeShiftException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "ALL_DAY_TIME_SHIFT");
    }

    /**
     * 제안이 기다리는 동안 대상의 시각이 바뀌었다. 새 앱이 {@code checkStale}로 청할 때만 나간다. 무엇이 어떻게
     * 바뀌었는지를 {@code details}에 싣는다 — 앱은 "{이전} → {지금}으로 바뀌었어요. 그래도 반영할까요?"를 묻는다.
     */
    @ExceptionHandler(ScheduleProposalTargetChangedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalTargetChanged(
            ScheduleProposalTargetChangedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "TARGET_CHANGED");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.changes().stream()
                                .map(TargetChangeDetail::from)
                                .toList()));
    }

    /**
     * 바뀐 대상 하나. {@code before}는 찾을 때, {@code now}는 지금 시각이다.
     *
     * <p>"이번 회차만" 수락이면 회차 단위다 — {@code occurrenceDate}가 그 회차의 원래 날짜이고, 시각은 그 회차의 것이다. 그
     * 회차가 그사이 지워졌으면 {@code now}가 비고 {@code occurrenceCancelled}가 참이다. 계열 단위면 두 칸이 빠진다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TargetChangeDetail(
            UUID scheduleId,
            TargetTimes before,
            TargetTimes now,
            LocalDate occurrenceDate,
            Boolean occurrenceCancelled) {

        static TargetChangeDetail from(TargetChange change) {
            return new TargetChangeDetail(
                    change.scheduleId(),
                    TargetTimes.from(change.before()),
                    change.now() == null ? null : TargetTimes.from(change.now()),
                    change.occurrenceDate(),
                    change.occurrenceDate() == null ? null : change.occurrenceCancelled());
        }
    }

    public record TargetTimes(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {

        static TargetTimes from(TargetSnapshot snapshot) {
            return new TargetTimes(snapshot.startAt(), snapshot.endAt(), snapshot.allDay());
        }
    }

    /**
     * 서버가 찾을 때 고정한 회차와 다른 날짜가 수락 본문에 왔다 — 앱이 오래된 카드를 보고 있다. 제안은 대기 그대로이고, 앱은
     * 제안을 다시 읽는다.
     */
    @ExceptionHandler(ScheduleProposalOccurrenceMismatchException.class)
    ResponseEntity<ErrorResponse> handleOccurrenceMismatch(
            ScheduleProposalOccurrenceMismatchException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "OCCURRENCE_MISMATCH");
    }

    /**
     * "이번 회차만" 수락의 대상이 전부 그 회차에 반영되지 못했다(하나라도 되면 200이고 실패한 대상만 {@code failures}에
     * 실린다). 제안은 대기 그대로다. 코드로 까닭을 가른다 — 어느 회차인지 모름(OCCURRENCE_UNKNOWN: 앱이 날짜를 실어 다시),
     * 이미 지워진 회차(OCCURRENCE_GONE), 종류만 바꾸는 변경(OCCURRENCE_CATEGORY_ONLY: 모든 회차로 다시).
     */
    @ExceptionHandler(OccurrenceTargetException.class)
    ResponseEntity<ErrorResponse> handleOccurrenceTarget(OccurrenceTargetException e, HttpServletRequest request) {
        String code =
                switch (e.kind()) {
                    case UNKNOWN -> "OCCURRENCE_UNKNOWN";
                    case GONE -> "OCCURRENCE_GONE";
                    case CATEGORY_ONLY -> "OCCURRENCE_CATEGORY_ONLY";
                };
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, code);
    }

    @ExceptionHandler(ScheduleProposalNotEditableException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalNotEditable(
            ScheduleProposalNotEditableException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "NOT_EDITABLE");
    }

    /** 되돌리기 기한이 지났다. 409가 여럿이라 코드로 가른다 — 앱은 되돌리기 줄을 거둔다. */
    @ExceptionHandler(ScheduleProposalUndoExpiredException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalUndoExpired(
            ScheduleProposalUndoExpiredException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "UNDO_EXPIRED");
    }

    /** 되돌릴 것이 없는 제안이다 — 취소가 아니거나, 반영 전이거나, 되돌릴 기록을 남기기 전에 반영했다. */
    @ExceptionHandler(ScheduleProposalNotUndoableException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalNotUndoable(
            ScheduleProposalNotUndoableException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "NOT_UNDOABLE");
    }

    /**
     * 제안으로 고친 하위 작업을 되돌리려는데 그 뒤에 누가 그 일정의 하위 작업을 또 고쳤다(체크 포함, 2026-10-29). 되돌리면 그 수정이
     * 사라져 거절한다 — 앱은 문구를 띄우고 되돌리기 줄을 거둔다. 제안은 반영된 그대로다.
     */
    @ExceptionHandler(ScheduleProposalStepsChangedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalStepsChanged(
            ScheduleProposalStepsChangedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "하위 작업이 그 뒤에 바뀌어 되돌릴 수 없어요.", request, "STEPS_CHANGED");
    }

    /** 이미 되돌렸다. 두 기기에서 동시에 누르면 하나만 이긴다 — 앱은 목록을 다시 읽는다. */
    @ExceptionHandler(ScheduleProposalAlreadyRevertedException.class)
    ResponseEntity<ErrorResponse> handleScheduleProposalAlreadyReverted(
            ScheduleProposalAlreadyRevertedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "ALREADY_REVERTED");
    }

    /**
     * 반영하려는 대상 일정이 하나도 남아 있지 않다. 없는 일정에 손대려 한 것이라 일정을 직접 조회한
     * 것과 같은 404다 — 일부만 사라진 수락은 여기까지 오지 않고 200에 실패 목록으로 나간다.
     */
    @ExceptionHandler(ScheduleTargetGoneException.class)
    ResponseEntity<ErrorResponse> handleScheduleTargetGone(ScheduleTargetGoneException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 보낸 말의 이름표가 글과 맞지 않는다. 앱이 잘못 만든 요청이라 고를 것이 없어 코드를 붙이지 않는다. */
    @ExceptionHandler(InvalidMessageMentionException.class)
    ResponseEntity<ErrorResponse> handleInvalidMessageMention(
            InvalidMessageMentionException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 보낸 말의 기기 문맥이 앱이 고를 수 있는 값 밖이다. 앱이 잘못 만든 요청이라 코드를 붙이지 않는다. */
    @ExceptionHandler(InvalidDeviceContextException.class)
    ResponseEntity<ErrorResponse> handleInvalidDeviceContext(
            InvalidDeviceContextException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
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

    /**
     * 그 날짜가 지금 규칙의 회차 시작일이 아니다. 없는 일정(404)과 가르려고 코드를 싣는다 — 앱은 일정을 다시 읽어 회차를
     * 다시 고른다(계열이 그 사이 바뀌었을 수 있다).
     */
    @ExceptionHandler(OccurrenceNotFoundException.class)
    ResponseEntity<ErrorResponse> handleOccurrenceNotFound(OccurrenceNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "OCCURRENCE_NOT_FOUND");
    }

    /** 회차 예외는 반복 계열에만 둔다. 요청 모양은 멀쩡하고 그 일정의 성격이 맞지 않는 것이라 422다. */
    @ExceptionHandler(ScheduleNotRecurringException.class)
    ResponseEntity<ErrorResponse> handleScheduleNotRecurring(
            ScheduleNotRecurringException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "SCHEDULE_NOT_RECURRING");
    }

    /** 회차를 원래 날짜에서 366일 넘게 옮기려 했다. */
    @ExceptionHandler(OccurrenceMoveTooFarException.class)
    ResponseEntity<ErrorResponse> handleOccurrenceMoveTooFar(
            OccurrenceMoveTooFarException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "OCCURRENCE_MOVE_TOO_FAR");
    }

    /** 계열 하나에 둘 수 있는 회차 예외(500개)를 넘는다. */
    @ExceptionHandler(TooManyOccurrenceOverridesException.class)
    ResponseEntity<ErrorResponse> handleTooManyOccurrenceOverrides(
            TooManyOccurrenceOverridesException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "TOO_MANY_OCCURRENCE_OVERRIDES");
    }

    /** "이 일정부터 앞으로 전부"를 허용하지 않는 계열(챌린지·기념일)이다. 앱은 이 선택지를 숨긴다. */
    @ExceptionHandler(SplitNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleSplitNotSupported(SplitNotSupportedException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "SPLIT_NOT_SUPPORTED");
    }

    /**
     * 외부 캘린더가 원본을 가진 일정을 고치거나 지우려 했다. 409는 다른 충돌에도 쓰이므로 앱이 "원본에서
     * 바꿔 주세요"를 띄울 수 있게 코드를 붙인다.
     */
    /**
     * 함께하는 일정에서 자리가 허락하지 않는 일. 보기만 가능한 사람의 수정({@code SCHEDULE_VIEW_ONLY}), 체크만 가능한 사람의
     * 내용 수정({@code SCHEDULE_CHECK_ONLY}), 소유자만 하는 일({@code SCHEDULE_OWNER_ONLY}), 가려진 하위 작업을 건드림
     * ({@code SCHEDULE_FIELD_HIDDEN})을 코드로 가른다. 남의 일정은 여기 오지 않는다 — 지금처럼 404로 존재를 감춘다.
     */
    @ExceptionHandler(SchedulePermissionDeniedException.class)
    ResponseEntity<ErrorResponse> handleSchedulePermissionDenied(
            SchedulePermissionDeniedException e, HttpServletRequest request) {
        String code =
                switch (e.reason()) {
                    case VIEW_ONLY -> "SCHEDULE_VIEW_ONLY";
                    case CHECK_ONLY -> "SCHEDULE_CHECK_ONLY";
                    case OWNER_ONLY -> "SCHEDULE_OWNER_ONLY";
                    case HIDDEN_FIELD -> "SCHEDULE_FIELD_HIDDEN";
                    case READ_ONLY -> "SCHEDULE_READ_ONLY";
                    case PARTICIPANT_ONLY -> "SCHEDULE_PARTICIPANT_ONLY";
                };
        return respond(HttpStatus.FORBIDDEN, e, e.getMessage(), request, code);
    }

    /** 소유자는 자기 일정에서 나갈 수 없다. 소유자에게 그것은 삭제다. */
    @ExceptionHandler(OwnerCannotLeaveScheduleException.class)
    ResponseEntity<ErrorResponse> handleOwnerCannotLeave(
            OwnerCannotLeaveScheduleException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "SCHEDULE_OWNER_CANNOT_LEAVE");
    }

    @ExceptionHandler(ScheduleMemberNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleMemberNotFound(
            ScheduleMemberNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "이 일정에 함께하고 있지 않은 사람이에요.", request, "SCHEDULE_MEMBER_NOT_FOUND");
    }

    /**
     * 고치려던 사이 다른 사람이 먼저 바꿨다. 먼저 바꾼 사람을 {@code details}에 싣는다 — 앱은 "‘김민수’님이 이 일정을 방금
     * 바꿨어요."를 띄우고 새 값으로 다시 그린다. 누가 바꿨는지 모르면 {@code details}가 비어 있다.
     */
    @ExceptionHandler(ScheduleChangedException.class)
    ResponseEntity<ErrorResponse> handleScheduleChanged(ScheduleChangedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "다른 사람이 먼저 바꿨어요.", request, "SCHEDULE_CHANGED");
        if (e.lastEdit() == null) {
            return response;
        }
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(List.of(new LastEditDetail(
                                e.lastEdit().userId(),
                                e.lastEditorName(),
                                e.lastEdit().at().atOffset(java.time.ZoneOffset.UTC)))));
    }

    /** 먼저 바꾼 사람. {@code name}은 닉네임이고 익명화된 사람이면 비어 있다. */
    public record LastEditDetail(UUID userId, String name, java.time.OffsetDateTime at) {}

    @ExceptionHandler(ShareLinkNotFoundException.class)
    ResponseEntity<ErrorResponse> handleShareLinkNotFound(ShareLinkNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "링크를 찾지 못했어요.", request, "SHARE_LINK_NOT_FOUND");
    }

    /** 있었지만 더는 쓸 수 없는 링크. 앱은 코드로 "만료된 링크예요"와 "공유가 중지된 링크예요"를 가른다. */
    @ExceptionHandler(ShareLinkGoneException.class)
    ResponseEntity<ErrorResponse> handleShareLinkGone(ShareLinkGoneException e, HttpServletRequest request) {
        return e.reason() == ShareLinkGoneException.Reason.EXPIRED
                ? respond(HttpStatus.GONE, e, "만료된 링크예요.", request, "SHARE_LINK_EXPIRED")
                : respond(HttpStatus.GONE, e, "공유가 중지된 링크예요.", request, "SHARE_LINK_REVOKED");
    }

    /** 자리가 다 찼다. 요금제 한도(402)가 아니다 — 막힌 사람은 들어오려는 사람이고 그 사람이 할 수 있는 일은 없다. */
    @ExceptionHandler(ShareSeatsFullException.class)
    ResponseEntity<ErrorResponse> handleShareSeatsFull(ShareSeatsFullException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "함께할 수 있는 자리가 다 찼어요.", request, "SHARE_SEATS_FULL");
    }

    @ExceptionHandler(ShareLinkDurationNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleShareLinkDuration(
            ShareLinkDurationNotAllowedException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "고를 수 없는 기간이에요.", request, "SHARE_LINK_DURATION_NOT_ALLOWED");
    }

    /** 링크 옵션 값이 틀렸다. 요금제가 허락하지 않는 옵션은 여기가 아니라 402 {@code SHARE_OPTION_LIMIT}다. */
    @ExceptionHandler(InvalidShareLinkException.class)
    ResponseEntity<ErrorResponse> handleInvalidShareLink(InvalidShareLinkException e, HttpServletRequest request) {
        return switch (e.reason()) {
            case SEATS_OUT_OF_RANGE -> respond(
                    HttpStatus.BAD_REQUEST, e, "고를 수 없는 인원이에요.", request, "SHARE_LINK_SEATS_OUT_OF_RANGE");
            case LABEL_TOO_LONG -> respond(
                    HttpStatus.BAD_REQUEST, e, "이름이 너무 길어요.", request, "SHARE_LINK_LABEL_TOO_LONG");
            case DURATION_WITH_UNTIL_REVOKED -> respond(
                    HttpStatus.BAD_REQUEST,
                    e,
                    "기간과 끄기 전까지를 함께 고를 수 없어요.",
                    request,
                    "SHARE_LINK_DURATION_WITH_UNTIL_REVOKED");
        };
    }

    // ---- 근무표 ----

    @ExceptionHandler(RosterNotFoundException.class)
    ResponseEntity<ErrorResponse> handleRosterNotFound(RosterNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "근무표를 찾지 못했어요.", request, "ROSTER_NOT_FOUND");
    }

    @ExceptionHandler(RosterAskNotFoundException.class)
    ResponseEntity<ErrorResponse> handleRosterAskNotFound(RosterAskNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "물어보기를 찾지 못했어요.", request, "ROSTER_ASK_NOT_FOUND");
    }

    @ExceptionHandler(RosterTemplateNotFoundException.class)
    ResponseEntity<ErrorResponse> handleRosterTemplateNotFound(
            RosterTemplateNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "근무 규칙을 찾지 못했어요.", request, "ROSTER_TEMPLATE_NOT_FOUND");
    }

    /** 근무 규칙 덩어리가 형 검사를 통과하지 못했다. 까닭마다 코드가 다르다({@code ROSTER_RULES_<까닭>}). */
    @ExceptionHandler(InvalidRuleBookException.class)
    ResponseEntity<ErrorResponse> handleInvalidRuleBook(InvalidRuleBookException e, HttpServletRequest request) {
        String message =
                switch (e.reason()) {
                    case UNKNOWN_CONDITION -> "알 수 없는 근무 조건이 있어요.";
                    case NO_SHIFTS -> "근무 시간대를 하나 이상 정해 주세요.";
                    case INVALID_TIME -> "근무 시간대의 시작과 끝을 다르게 정해 주세요.";
                    case INVALID_BREAK -> "휴게 시간은 근무 시간보다 짧아야 해요.";
                    case POSITION_REQUIRED -> "포지션을 골라 주세요.";
                    case CONDITION_VALUE_OUT_OF_RANGE -> "근무 조건 값을 다시 정해 주세요.";
                    default -> "근무 규칙을 다시 확인해 주세요.";
                };
        return respond(
                HttpStatus.BAD_REQUEST,
                e,
                message,
                request,
                "ROSTER_RULES_" + e.reason().name());
    }

    @ExceptionHandler(InvalidRosterException.class)
    ResponseEntity<ErrorResponse> handleInvalidRoster(InvalidRosterException e, HttpServletRequest request) {
        String message = RosterErrorSentences.of(e);
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.BAD_REQUEST,
                e,
                message,
                request,
                "ROSTER_" + e.reason().name());
        if (e.reason() == InvalidRosterException.Reason.TOO_MANY_OFF_WISHES
                || e.reason() == InvalidRosterException.Reason.TOO_MANY_UNAVAILABLE
                || e.reason() == InvalidRosterException.Reason.MEMBER_LIMIT) {
            return ResponseEntity.status(response.getStatusCode())
                    .body(response.getBody()
                            .withDetails(List.of(new LimitDetail(e.limit().orElse(0)))));
        }
        return response;
    }

    /** @param limit 넘은 상한(근무 규칙의 신청 상한, 근무표의 근무할 멤버 수 상한) — 화면이 숫자를 말한다 */
    public record LimitDetail(int limit) {}

    @ExceptionHandler(RosterStateException.class)
    ResponseEntity<ErrorResponse> handleRosterState(RosterStateException e, HttpServletRequest request) {
        String message = RosterErrorSentences.of(e);
        return respond(
                HttpStatus.CONFLICT, e, message, request, "ROSTER_" + e.reason().name());
    }

    /**
     * 사전 점검에서 모자람이 나와 다듬기를 시작할 수 없다. 사전 점검({@code GET /v1/rosters/{id}/precheck})과 같은 모양의 결과를
     * {@code details}에 하나 싣는다 — 앱이 같은 숫자를 보여 준다.
     */
    @ExceptionHandler(RosterPrecheckFailedException.class)
    ResponseEntity<ErrorResponse> handleRosterPrecheckFailed(
            RosterPrecheckFailedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "근무할 멤버가 부족해요. 사전 점검을 확인해 주세요.", request, "ROSTER_PRECHECK_FAILED");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(List.of(RosterController.RosterPrecheckResponse.from(e.precheck()))));
    }

    @ExceptionHandler(RosterSolveRunNotFoundException.class)
    ResponseEntity<ErrorResponse> handleRosterSolveRunNotFound(
            RosterSolveRunNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "계산을 찾지 못했어요.", request, "ROSTER_RUN_NOT_FOUND");
    }

    @ExceptionHandler(RosterCandidateNotFoundException.class)
    ResponseEntity<ErrorResponse> handleRosterCandidateNotFound(
            RosterCandidateNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "근무표 대안을 찾지 못했어요.", request, "ROSTER_CANDIDATE_NOT_FOUND");
    }

    /** 대안을 고르면 다듬기에서 직접 고친 칸이 사라진다 — 그 수를 {@code details}에 싣는다({@link ManualCellsDetail}). */
    @ExceptionHandler(RosterDraftHasEditsException.class)
    ResponseEntity<ErrorResponse> handleRosterDraftHasEdits(
            RosterDraftHasEditsException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.CONFLICT,
                e,
                "직접 고친 칸 " + e.manualCells() + "개가 사라져요. 그래도 고를까요?",
                request,
                "ROSTER_DRAFT_HAS_EDITS");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new ManualCellsDetail(e.manualCells()))));
    }

    /** @param manualCells 대안을 고르면 사라질 직접 고친 칸 수 */
    public record ManualCellsDetail(int manualCells) {}

    /** 게시 확인 창의 "규칙을 어긴 칸이 N개"가 지금과 다르다. 지금 수를 {@code details}에 싣는다({@link OpenWarningsDetail}). */
    @ExceptionHandler(RosterWarningsUnconfirmedException.class)
    ResponseEntity<ErrorResponse> handleRosterWarningsUnconfirmed(
            RosterWarningsUnconfirmedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.CONFLICT,
                e,
                "규칙을 어긴 칸이 " + e.openWarnings() + "개 있어요. 다시 확인해 주세요.",
                request,
                "ROSTER_WARNINGS_UNCONFIRMED");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new OpenWarningsDetail(e.openWarnings()))));
    }

    /** @param openWarnings 지금 다듬기의 허용되지 않은 경고 수 — 이 수로 다시 확인받아 게시한다 */
    public record OpenWarningsDetail(int openWarnings) {}

    // ---- 근무 바꾸기 ----

    @ExceptionHandler(RosterSwapNotFoundException.class)
    ResponseEntity<ErrorResponse> handleRosterSwapNotFound(RosterSwapNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "근무 바꾸기를 찾지 못했어요.", request, "ROSTER_SWAP_NOT_FOUND");
    }

    @ExceptionHandler(InvalidRosterSwapException.class)
    ResponseEntity<ErrorResponse> handleInvalidRosterSwap(InvalidRosterSwapException e, HttpServletRequest request) {
        String message = RosterErrorSentences.of(e);
        return respond(
                HttpStatus.BAD_REQUEST,
                e,
                message,
                request,
                "ROSTER_SWAP_" + e.reason().name());
    }

    /** 근무 바꾸기의 지금 상태로는 할 수 없다. 요청이 있으면 지금 상태를 {@code details}에 싣는다({@link SwapStatusDetail}). */
    @ExceptionHandler(RosterSwapStateException.class)
    ResponseEntity<ErrorResponse> handleRosterSwapState(RosterSwapStateException e, HttpServletRequest request) {
        String message = RosterErrorSentences.of(e);
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.CONFLICT,
                e,
                message,
                request,
                "ROSTER_SWAP_" + e.reason().name());
        if (e.status() == null) {
            return response;
        }
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new SwapStatusDetail(e.status()))));
    }

    /** @param status 근무 바꾸기의 지금 상태 */
    public record SwapStatusDetail(SwapStatus status) {}

    /**
     * 바꾼 뒤 반드시 지킬 조건을 어긴다 — 멤버는 요청·수락할 수 없고 모임장은 {@code forced}로만 승인한다. 새로 생기는 어김을 {@code details}에
     * 싣는다(다듬기 경고의 violations와 같은 모양).
     */
    @ExceptionHandler(RosterSwapBreaksConditionsException.class)
    ResponseEntity<ErrorResponse> handleRosterSwapBreaksConditions(
            RosterSwapBreaksConditionsException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "바꾸면 근무 조건을 어겨요.", request, "ROSTER_SWAP_BREAKS_CONDITIONS");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.violations().stream()
                                .map(violation -> RosterController.ViolationBody.from(violation, e.accounts()))
                                .toList()));
    }

    /** 말로 바꾼 칸(Omni 근무 카드)이 그사이 조건을 어기게 됐다. 새로 생기는 어김을 {@code details}에 싣는다(근무 바꾸기와 같은 모양). */
    @ExceptionHandler(RosterEditBreaksConditionsException.class)
    ResponseEntity<ErrorResponse> handleRosterEditBreaksConditions(
            RosterEditBreaksConditionsException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.CONFLICT,
                e,
                RosterErrorSentences.EDIT_BREAKS_CONDITIONS,
                request,
                "ROSTER_EDIT_BREAKS_CONDITIONS");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.violations().stream()
                                .map(violation -> RosterController.ViolationBody.from(violation, e.accounts()))
                                .toList()));
    }

    /**
     * 회원으로 전환하면 생기는 조건 위반 수가 확인 창이 본 수와 다르다(임시 멤버 서버 3). 지금 생기는 위반을 {@code details}에 싣는다(칸 바꾸기와
     * 같은 모양) — 앱은 이 수로 확인 창을 다시 보이고 {@code seenViolations}로 다시 보낸다.
     */
    @ExceptionHandler(RosterConversionUnconfirmedException.class)
    ResponseEntity<ErrorResponse> handleRosterConversionUnconfirmed(
            RosterConversionUnconfirmedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.CONFLICT,
                e,
                RosterErrorSentences.conversionUnconfirmed(e.violations().size()),
                request,
                "ROSTER_CONVERSION_UNCONFIRMED");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.violations().stream()
                                .map(violation -> RosterController.ViolationBody.from(violation, e.accounts()))
                                .toList()));
    }

    // ---- 모임 ----

    /** 멤버이 아니거나 삭제 대기 중인 모임의 멤버이다. 있는지도 알려 주지 않는다(일정과 같다). */
    @ExceptionHandler(TeamNotFoundException.class)
    ResponseEntity<ErrorResponse> handleTeamNotFound(TeamNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "모임을 찾지 못했어요.", request, "TEAM_NOT_FOUND");
    }

    @ExceptionHandler(TeamOwnerOnlyException.class)
    ResponseEntity<ErrorResponse> handleTeamOwnerOnly(TeamOwnerOnlyException e, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, e, "모임장만 할 수 있어요.", request, "TEAM_OWNER_ONLY");
    }

    @ExceptionHandler(TeamMemberNotFoundException.class)
    ResponseEntity<ErrorResponse> handleTeamMemberNotFound(TeamMemberNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "이 모임의 멤버이 아니에요.", request, "TEAM_MEMBER_NOT_FOUND");
    }

    /** 모임 칸이나 요청이 규칙에 맞지 않는다. 화면이 칸마다 다르게 알리도록 까닭을 코드로 가른다. */
    @ExceptionHandler(InvalidTeamException.class)
    ResponseEntity<ErrorResponse> handleInvalidTeam(InvalidTeamException e, HttpServletRequest request) {
        return switch (e.reason()) {
            case NAME_BLANK -> respond(HttpStatus.BAD_REQUEST, e, "모임 이름을 적어 주세요.", request, "TEAM_NAME_BLANK");
            case NAME_TOO_LONG -> respond(
                    HttpStatus.BAD_REQUEST,
                    e,
                    "모임 이름은 " + TeamDraft.MAX_NAME_LENGTH + "자까지 적을 수 있어요.",
                    request,
                    "TEAM_NAME_TOO_LONG");
            case DESCRIPTION_TOO_LONG -> respond(
                    HttpStatus.BAD_REQUEST,
                    e,
                    "모임 설명은 " + TeamDraft.MAX_DESCRIPTION_LENGTH + "자까지 적을 수 있어요.",
                    request,
                    "TEAM_DESCRIPTION_TOO_LONG");
            case COLOR_INVALID -> respond(HttpStatus.BAD_REQUEST, e, "모임 색을 골라 주세요.", request, "TEAM_COLOR_INVALID");
            case END_INCOMPLETE -> respond(
                    HttpStatus.BAD_REQUEST, e, "끝나는 날과 끝나면 할 일을 함께 골라 주세요.", request, "TEAM_END_INCOMPLETE");
            case ENDS_IN_PAST -> respond(
                    HttpStatus.BAD_REQUEST, e, "끝나는 날은 오늘 이후로 골라 주세요.", request, "TEAM_ENDS_IN_PAST");
            case TARGET_IS_OWNER -> respond(
                    HttpStatus.BAD_REQUEST, e, "모임장 자신은 고를 수 없어요.", request, "TEAM_TARGET_IS_OWNER");
        };
    }

    /** 고치려던 사이 모임이 바뀌었다. 앱은 새로 읽고 다시 고친다. */
    @ExceptionHandler(TeamChangedException.class)
    ResponseEntity<ErrorResponse> handleTeamChanged(TeamChangedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "그사이 모임이 바뀌었어요. 다시 불러와 주세요.", request, "TEAM_CHANGED");
    }

    /** 끝났거나 삭제 대기인 모임이라 할 수 없는 일(들어가기·신청·고치기·새 초대·신청 받기). */
    @ExceptionHandler(TeamEndedException.class)
    ResponseEntity<ErrorResponse> handleTeamEnded(TeamEndedException e, HttpServletRequest request) {
        return respond(HttpStatus.GONE, e, "끝난 모임이에요.", request, "TEAM_ENDED");
    }

    // ---- 모임 일정 ----

    /** 모임 일정을 만들거나 목록을 볼 수 없는 모임. 모임 쪽과 같은 코드다 — 멤버이 아니면 404, 끝났으면 410. */
    @ExceptionHandler(TeamUnavailableException.class)
    ResponseEntity<ErrorResponse> handleTeamUnavailable(TeamUnavailableException e, HttpServletRequest request) {
        return e.reason() == TeamUnavailableException.Reason.ENDED
                ? respond(HttpStatus.GONE, e, "끝난 모임이에요.", request, "TEAM_ENDED")
                : respond(HttpStatus.NOT_FOUND, e, "모임을 찾지 못했어요.", request, "TEAM_NOT_FOUND");
    }

    @ExceptionHandler(TeamScheduleNotShareableException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleNotShareable(
            TeamScheduleNotShareableException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "모임 일정은 공유할 수 없어요.", request, "TEAM_SCHEDULE_NOT_SHAREABLE");
    }

    /** 모임이 끝나는 때보다 뒤에 시작한다. 끝나는 때를 {@code details}에 싣는다. */
    @ExceptionHandler(TeamScheduleAfterEndException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleAfterEnd(
            TeamScheduleAfterEndException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "모임이 끝나는 날 뒤로는 일정을 만들 수 없어요.", request, "TEAM_SCHEDULE_AFTER_END");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(List.of(new TeamEndDetail(e.teamEndsAt().atOffset(java.time.ZoneOffset.UTC)))));
    }

    /** 모임이 끝나는 때. */
    public record TeamEndDetail(OffsetDateTime teamEndsAt) {}

    @ExceptionHandler(InvalidTeamScheduleException.class)
    ResponseEntity<ErrorResponse> handleInvalidTeamSchedule(
            InvalidTeamScheduleException e, HttpServletRequest request) {
        return switch (e.reason()) {
            case CATEGORY_TYPE_MISSING -> respond(
                    HttpStatus.BAD_REQUEST, e, "일정 성격을 골라 주세요.", request, "TEAM_SCHEDULE_CATEGORY_TYPE_REQUIRED");
            case TARGETS_EMPTY -> respond(
                    HttpStatus.BAD_REQUEST, e, "함께할 멤버을 골라 주세요.", request, "TEAM_SCHEDULE_TARGETS_EMPTY");
            case TARGET_NOT_A_MEMBER -> respond(
                    HttpStatus.BAD_REQUEST, e, "모임 멤버만 고를 수 있어요.", request, "TEAM_SCHEDULE_TARGET_NOT_MEMBER");
            case TARGET_IS_CREATOR -> respond(
                    HttpStatus.BAD_REQUEST, e, "나 자신은 고를 수 없어요.", request, "TEAM_SCHEDULE_TARGET_IS_CREATOR");
        };
    }

    /** 시간 투표가 없거나 물어본 사람이 아니다 — 남의 투표가 있는지 드러내지 않는다. */
    @ExceptionHandler(TimePollNotFoundException.class)
    ResponseEntity<ErrorResponse> handleTimePollNotFound(TimePollNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "일정 조율을 찾지 못했어요.", request, "TIME_POLL_NOT_FOUND");
    }

    /** 모으는 중이 아니다 — 마감한 투표면 "응답이 마감됐어요", 취소했거나 닫힌 투표면 끝난 일정 조율이다. */
    @ExceptionHandler(TimePollClosedException.class)
    ResponseEntity<ErrorResponse> handleTimePollClosed(TimePollClosedException e, HttpServletRequest request) {
        String message = e.status() == TimePollStatus.CANCELED || e.status() == TimePollStatus.EXPIRED
                ? "이미 끝난 일정 조율이에요."
                : "응답이 마감됐어요.";
        return respond(HttpStatus.CONFLICT, e, message, request, "TIME_POLL_CLOSED");
    }

    /** 다시 물으며 갈음하려는 옛 조율이 같은 모임·내가 만든·끝나지 않은 것이 아니다 — 까닭은 가르지 않는다. */
    @ExceptionHandler(TimePollReplaceInvalidException.class)
    ResponseEntity<ErrorResponse> handleTimePollReplaceInvalid(
            TimePollReplaceInvalidException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이 일정 조율은 다시 물을 수 없어요.", request, "TIME_POLL_REPLACE_INVALID");
    }

    @ExceptionHandler(TimePollNotOwnerException.class)
    ResponseEntity<ErrorResponse> handleTimePollNotOwner(TimePollNotOwnerException e, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, e, "일정 조율을 만든 사람만 할 수 있어요.", request, "TIME_POLL_NOT_OWNER");
    }

    @ExceptionHandler(TimePollNotClosedException.class)
    ResponseEntity<ErrorResponse> handleTimePollNotClosed(TimePollNotClosedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "응답을 마감한 뒤에 정할 수 있어요.", request, "TIME_POLL_NOT_CLOSED");
    }

    @ExceptionHandler(TimePollAlreadyDecidedException.class)
    ResponseEntity<ErrorResponse> handleTimePollAlreadyDecided(
            TimePollAlreadyDecidedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이미 일정을 확정했어요.", request, "TIME_POLL_ALREADY_DECIDED");
    }

    /** 멤버 모두에게 묻거나 신청을 받지 않는 투표에 참여를 신청했다. */
    @ExceptionHandler(TimePollApplyNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleTimePollApplyNotAllowed(
            TimePollApplyNotAllowedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이 일정 조율에는 참여를 신청할 수 없어요.", request, "TIME_POLL_APPLY_NOT_ALLOWED");
    }

    /** 다시 알리기는 하루 한 번 — details에 다음에 알릴 수 있는 때를 싣는다. */
    @ExceptionHandler(TimePollRemindTooSoonException.class)
    ResponseEntity<ErrorResponse> handleTimePollRemindTooSoon(
            TimePollRemindTooSoonException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "다시 알리기는 하루에 한 번 할 수 있어요.", request, "TIME_POLL_REMIND_TOO_SOON");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(List.of(new RemindAgainDetail(e.nextAt().atOffset(java.time.ZoneOffset.UTC)))));
    }

    /** 다음에 다시 알릴 수 있는 때. */
    public record RemindAgainDetail(OffsetDateTime nextRemindAt) {}

    @ExceptionHandler(InvalidTimePollException.class)
    ResponseEntity<ErrorResponse> handleInvalidTimePoll(InvalidTimePollException e, HttpServletRequest request) {
        return switch (e.reason()) {
            case CATEGORY -> respond(
                    HttpStatus.BAD_REQUEST, e, "일정이나 여정만 시간을 물어볼 수 있어요.", request, "TIME_POLL_CATEGORY");
            case RANGE_TOO_LONG -> respond(
                    HttpStatus.BAD_REQUEST, e, "날짜는 28일까지 고를 수 있어요.", request, "TIME_POLL_RANGE_TOO_LONG");
            case DATES_INVALID -> respond(
                    HttpStatus.BAD_REQUEST, e, "오늘이나 그 이후 날짜를 골라 주세요.", request, "TIME_POLL_DATES_INVALID");
            case INVALID_WINDOW -> respond(
                    HttpStatus.BAD_REQUEST, e, "가능한 시간과 소요 시간을 다시 골라 주세요.", request, "TIME_POLL_INVALID_WINDOW");
            case DEADLINE_INVALID -> respond(
                    HttpStatus.BAD_REQUEST,
                    e,
                    "응답 마감은 지금 이후, 첫 날짜가 시작되기 전으로 정해 주세요.",
                    request,
                    "TIME_POLL_DEADLINE_INVALID");
            case CREATOR_ANSWER_REQUIRED -> respond(
                    HttpStatus.BAD_REQUEST, e, "내 가능한 시간을 먼저 골라 주세요.", request, "TIME_POLL_CREATOR_ANSWER_REQUIRED");
            case ANSWER_INVALID -> respond(
                    HttpStatus.BAD_REQUEST, e, "가능한 시간을 고르거나 되는 때가 없다고 알려 주세요.", request, "TIME_POLL_ANSWER_INVALID");
            case CELL_OUTSIDE -> respond(
                    HttpStatus.BAD_REQUEST, e, "물어본 날짜와 시간 안에서 골라 주세요.", request, "TIME_POLL_CELL_OUTSIDE");
            case DECISION_OUTSIDE -> respond(
                    HttpStatus.BAD_REQUEST, e, "물어본 날짜와 시간 안에서 정해 주세요.", request, "TIME_POLL_DECISION_OUTSIDE");
        };
    }

    @ExceptionHandler(TeamScheduleAnswerNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleAnswerNotAllowed(
            TeamScheduleAnswerNotAllowedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이 일정에는 답할 수 없어요.", request, "TEAM_SCHEDULE_ANSWER_NOT_ALLOWED");
    }

    @ExceptionHandler(TeamScheduleApplyNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleApplyNotAllowed(
            TeamScheduleApplyNotAllowedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이 일정에는 참여를 신청할 수 없어요.", request, "TEAM_SCHEDULE_APPLY_NOT_ALLOWED");
    }

    @ExceptionHandler(TeamScheduleDismissNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleDismissNotAllowed(
            TeamScheduleDismissNotAllowedException e, HttpServletRequest request) {
        return respond(
                HttpStatus.CONFLICT,
                e,
                "참여를 신청할 수 있는 일정만 ‘관심 없음’으로 표시할 수 있어요.",
                request,
                "TEAM_SCHEDULE_DISMISS_NOT_ALLOWED");
    }

    @ExceptionHandler(TeamApplicationNotFoundException.class)
    ResponseEntity<ErrorResponse> handleTeamApplicationNotFound(
            TeamApplicationNotFoundException e, HttpServletRequest request) {
        return respond(
                HttpStatus.NOT_FOUND, e, "대기 중인 참여 신청을 찾지 못했어요.", request, "TEAM_SCHEDULE_APPLICATION_NOT_FOUND");
    }

    @ExceptionHandler(TeamScheduleRejoinNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleRejoinNotAllowed(
            TeamScheduleRejoinNotAllowedException e, HttpServletRequest request) {
        return respond(
                HttpStatus.CONFLICT, e, "이 일정은 내 캘린더에 다시 넣을 수 없어요.", request, "TEAM_SCHEDULE_REJOIN_NOT_ALLOWED");
    }

    @ExceptionHandler(TeamScheduleReconfirmNotPendingException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleReconfirmNotPending(
            TeamScheduleReconfirmNotPendingException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "답할 다시 묻기가 없어요.", request, "TEAM_SCHEDULE_RECONFIRM_NOT_PENDING");
    }

    @ExceptionHandler(TeamScheduleTypeChangeNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleTypeChangeNotAllowed(
            TeamScheduleTypeChangeNotAllowedException e, HttpServletRequest request) {
        return respond(
                HttpStatus.CONFLICT, e, "기념일과 다른 성격은 서로 바꿀 수 없어요.", request, "TEAM_SCHEDULE_TYPE_CHANGE_NOT_ALLOWED");
    }

    /** 그런 토큰·코드가 없다. 새 초대로 바뀐 옛 토큰·코드도 여기다 — 있었는지 알려 주지 않는다. */
    @ExceptionHandler(TeamInviteNotFoundException.class)
    ResponseEntity<ErrorResponse> handleTeamInviteNotFound(TeamInviteNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "코드를 찾지 못했어요. 다시 확인해 주세요.", request, "TEAM_INVITE_NOT_FOUND");
    }

    /** 초대가 있었지만 꺼졌거나 기간이 지났다. 앱은 같은 문구를 보인다 — 할 일(모임장에게 새 초대 받기)이 같다. */
    @ExceptionHandler(TeamInviteGoneException.class)
    ResponseEntity<ErrorResponse> handleTeamInviteGone(TeamInviteGoneException e, HttpServletRequest request) {
        return respond(HttpStatus.GONE, e, "초대가 끝났어요. 모임장에게 새 초대를 받아 주세요.", request, "TEAM_INVITE_GONE");
    }

    @ExceptionHandler(TeamInviteDeniedException.class)
    ResponseEntity<ErrorResponse> handleTeamInviteDenied(TeamInviteDeniedException e, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, e, "이 초대로는 들어갈 수 없어요.", request, "TEAM_INVITE_DENIED");
    }

    /** 멤버 자리가 다 찼다. 요금제 한도(402)가 아니다 — 막힌 사람은 들어오려는 사람이고 그 사람이 할 수 있는 일은 없다. */
    @ExceptionHandler(TeamFullException.class)
    ResponseEntity<ErrorResponse> handleTeamFull(TeamFullException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "모임이 꽉 찼어요.", request, "TEAM_FULL");
    }

    /** 초대 코드를 너무 많이 틀렸다. 6자리 코드를 마구 넣어 맞히는 것을 막는다. */
    @ExceptionHandler(TeamInviteCodeAttemptsException.class)
    ResponseEntity<ErrorResponse> handleTeamInviteCodeAttempts(
            TeamInviteCodeAttemptsException e, HttpServletRequest request) {
        return respond(HttpStatus.TOO_MANY_REQUESTS, e, "잠시 뒤에 다시 시도해 주세요.", request, "TEAM_INVITE_CODE_ATTEMPTS");
    }

    @ExceptionHandler(TeamJoinRequestNotFoundException.class)
    ResponseEntity<ErrorResponse> handleTeamJoinRequestNotFound(
            TeamJoinRequestNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "가입 신청을 찾지 못했어요.", request, "TEAM_JOIN_REQUEST_NOT_FOUND");
    }

    @ExceptionHandler(PendingActionNotFoundException.class)
    ResponseEntity<ErrorResponse> handlePendingActionNotFound(
            PendingActionNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, "확인할 수 있는 시간이 지났어요.", request, "AI_ACTION_NOT_FOUND");
    }

    /** 이미 확인했거나 거절한 카드. 앱은 카드를 새로 읽는다. */
    @ExceptionHandler(PendingActionDecidedException.class)
    ResponseEntity<ErrorResponse> handlePendingActionDecided(
            PendingActionDecidedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이미 처리된 요청이에요.", request, "AI_ACTION_DECIDED");
    }

    /**
     * 되돌릴 수 없는 카드 — 사람이 눌러 실행한 카드, 되돌리는 길이 없는 일(메모 지우기), 그사이 남에게 닿게 된 일(만든 모임에 멤버가 들었다).
     * 제안 되돌리기와 같은 코드다.
     */
    @ExceptionHandler({PendingActionNotUndoableException.class, ActionNoLongerReversibleException.class})
    ResponseEntity<ErrorResponse> handlePendingActionNotUndoable(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "되돌릴 수 없어요.", request, "NOT_UNDOABLE");
    }

    @ExceptionHandler(PendingActionUndoExpiredException.class)
    ResponseEntity<ErrorResponse> handlePendingActionUndoExpired(
            PendingActionUndoExpiredException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "되돌릴 수 있는 시간이 지났어요.", request, "UNDO_EXPIRED");
    }

    /** 이미 되돌렸다. 두 기기에서 함께 누르면 하나만 이긴다 — 앱은 카드를 새로 읽는다. */
    @ExceptionHandler(PendingActionAlreadyUndoneException.class)
    ResponseEntity<ErrorResponse> handlePendingActionAlreadyUndone(
            PendingActionAlreadyUndoneException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이미 되돌렸어요.", request, "ALREADY_REVERTED");
    }

    /** 이미 받았거나 거절했거나 취소한 신청. 앱은 목록을 새로 읽는다. */
    @ExceptionHandler(TeamJoinRequestDecidedException.class)
    ResponseEntity<ErrorResponse> handleTeamJoinRequestDecided(
            TeamJoinRequestDecidedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "이미 처리된 가입 신청이에요.", request, "TEAM_JOIN_REQUEST_DECIDED");
    }

    @ExceptionHandler(TeamNotRestorableException.class)
    ResponseEntity<ErrorResponse> handleTeamNotRestorable(TeamNotRestorableException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "되살릴 수 있는 기간이 지났어요.", request, "TEAM_NOT_RESTORABLE");
    }

    /** 멤버이 남은 모임장. 모임장을 넘기거나 모임을 삭제해야 한다. */
    @ExceptionHandler(OwnerCannotLeaveTeamException.class)
    ResponseEntity<ErrorResponse> handleOwnerCannotLeaveTeam(
            OwnerCannotLeaveTeamException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "모임장은 모임장을 넘기거나 모임을 삭제해야 나갈 수 있어요.", request, "TEAM_OWNER_CANNOT_LEAVE");
    }

    /** 끝나는 날이 앞으로 일정보다 앞이다. 가장 늦게 끝나는 일정의 끝을 {@code details}에 싣는다. */
    @ExceptionHandler(TeamEndsBeforeSchedulesException.class)
    ResponseEntity<ErrorResponse> handleTeamEndsBeforeSchedules(
            TeamEndsBeforeSchedulesException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "앞으로 일정이 끝나기 전에는 모임을 끝낼 수 없어요.", request, "TEAM_ENDS_BEFORE_SCHEDULES");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(TeamScheduleEndDetail.of(e.latestScheduleEnd()))));
    }

    /**
     * 가장 늦게 끝나는 앞으로 일정의 끝. 끝나는 날을 이보다 앞당길 수 없다.
     *
     * @param latestScheduleEnd 끝없는 반복이면 비어 있다
     * @param endless 반복 끝이 없는 앞으로 일정이 있다 — 그 일정의 반복을 끝내거나 지우기 전에는 모임을 끝낼 수 없다
     */
    public record TeamScheduleEndDetail(OffsetDateTime latestScheduleEnd, boolean endless) {

        static TeamScheduleEndDetail of(java.time.Instant latest) {
            return TeamSchedules.ENDLESS.equals(latest)
                    ? new TeamScheduleEndDetail(null, true)
                    : new TeamScheduleEndDetail(latest.atOffset(java.time.ZoneOffset.UTC), false);
        }
    }

    /** 앞으로 일정이 있어 모임을 삭제할 수 없다. 그 일정들을 {@code details}에 싣는다 — 화면이 목록을 보여 준다. */
    @ExceptionHandler(TeamHasUpcomingSchedulesException.class)
    ResponseEntity<ErrorResponse> handleTeamHasUpcomingSchedules(
            TeamHasUpcomingSchedulesException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "앞으로 일정이 있어 모임을 삭제할 수 없어요.", request, "TEAM_HAS_UPCOMING_SCHEDULES");
        String me = request.getUserPrincipal() == null
                ? null
                : request.getUserPrincipal().getName();
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.schedules().stream()
                                .map(schedule -> new UpcomingTeamScheduleDetail(
                                        schedule.scheduleId(),
                                        schedule.title(),
                                        schedule.startAt().atOffset(java.time.ZoneOffset.UTC),
                                        schedule.creatorId(),
                                        schedule.creatorId().toString().equals(me)))
                                .toList()));
    }

    /**
     * 모임에 남아 있어 탈퇴할 수 없다. 막는 모임들을 {@code details}에 싣는다 — 화면이 모임마다 "나가기"나 "모임장 넘기기·삭제"로
     * 안내한다.
     */
    @ExceptionHandler(WithdrawalBlockedException.class)
    ResponseEntity<ErrorResponse> handleWithdrawalBlocked(WithdrawalBlockedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "모임에 있으면 탈퇴할 수 없어요.", request, "WITHDRAWAL_BLOCKED_BY_TEAMS");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.blocks().stream()
                                .map(block -> new WithdrawalBlockingTeamDetail(
                                        block.groupId(),
                                        block.name(),
                                        block.role(),
                                        block.status(),
                                        block.memberCount()))
                                .toList()));
    }

    /**
     * @param role {@code OWNER}·{@code MEMBER}
     * @param status {@code ACTIVE}·{@code ARCHIVED}
     * @param memberCount 모임장을 포함한 멤버 수
     */
    public record WithdrawalBlockingTeamDetail(UUID teamId, String name, String role, String status, int memberCount) {}

    /** @param mine 내가 만든 일정인가 */
    public record UpcomingTeamScheduleDetail(
            UUID scheduleId, String title, OffsetDateTime startAt, UUID creatorId, boolean mine) {}

    /** 나가기 전에 관리자를 골라야 하는 일정과 그 후보를 {@code details}에 싣는다. */
    @ExceptionHandler(TeamManagerRequiredException.class)
    ResponseEntity<ErrorResponse> handleTeamManagerRequired(
            TeamManagerRequiredException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.CONFLICT, e, "일정마다 새 관리자를 골라 주세요.", request, "TEAM_MANAGER_REQUIRED");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(e.handovers().stream()
                                .map(handover -> new TeamScheduleHandoverDetail(
                                        handover.scheduleId(),
                                        handover.title(),
                                        handover.startAt().atOffset(java.time.ZoneOffset.UTC),
                                        handover.candidates()))
                                .toList()));
    }

    /** @param candidates 관리자로 고를 수 있는 사람(그 일정의 참여자) */
    public record TeamScheduleHandoverDetail(
            UUID scheduleId, String title, OffsetDateTime startAt, List<UUID> candidates) {}

    /** 지운 모임 일정을 되살리려 했는데 돌아갈 모임이 없다(모임이 끝났거나 일정 주인이 모임을 나갔다). */
    @ExceptionHandler(TeamScheduleNotRestorableException.class)
    ResponseEntity<ErrorResponse> handleTeamScheduleNotRestorable(
            TeamScheduleNotRestorableException e, HttpServletRequest request) {
        return respond(
                HttpStatus.CONFLICT, e, "모임이 끝났거나 모임을 나가서 이 일정은 되살릴 수 없어요.", request, "TEAM_SCHEDULE_NOT_RESTORABLE");
    }

    /**
     * 고칠 수 없는 일정 — 외부 캘린더가 원본을 가진 일정, 근무표가 만든 근무. {@code SCHEDULE_READ_ONLY}는 어디서 나든 403 하나다(끝난 모임의
     * {@link SchedulePermissionDeniedException} 읽기 전용과 같다) — 같은 코드가 길에 따라 409·403으로 갈리면 앱이 둘 다 다뤄야 한다.
     */
    @ExceptionHandler(ReadOnlyScheduleException.class)
    ResponseEntity<ErrorResponse> handleReadOnlySchedule(ReadOnlyScheduleException e, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, e, e.getMessage(), request, "SCHEDULE_READ_ONLY");
    }

    @ExceptionHandler({
        ScheduleEndAtRequiredException.class,
        InvalidScheduleTimeRangeException.class,
        InvalidScheduleTitleException.class,
        InvalidReminderOffsetException.class,
        InvalidRecurrenceEndAtException.class,
        InvalidTimezoneException.class,
        InvalidScheduleCursorException.class,
        InvalidRecurrenceWeekdaysException.class,
        InvalidMilestoneDaysException.class,
        InvalidAnniversarySinceYearException.class,
        InvalidScheduleColorException.class,
        InconsistentRecurrenceException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidSchedule(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 음력 달력 이름이 지원하는 것({@code KOREAN})이 아니다. */
    @ExceptionHandler(LunarCalendarUnsupportedException.class)
    ResponseEntity<ErrorResponse> handleLunarCalendarUnsupported(
            LunarCalendarUnsupportedException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "지원하지 않는 음력이에요.", request, "LUNAR_CALENDAR_UNSUPPORTED");
    }

    /** 시작 날이 음력 달 자료의 범위 밖이다 — 범위는 자료 파일이 덮는 음력 해다. */
    @ExceptionHandler(LunarOutOfRangeException.class)
    ResponseEntity<ErrorResponse> handleLunarOutOfRange(LunarOutOfRangeException e, HttpServletRequest request) {
        return respond(
                HttpStatus.BAD_REQUEST,
                e,
                "음력은 " + e.firstYear() + "년부터 " + e.lastYear() + "년까지 선택할 수 있어요.",
                request,
                "LUNAR_OUT_OF_RANGE");
    }

    /** 시작 날(일정 시간대)이 보낸 음력 날이 아니다 — 서버가 음력 달 자료로 다시 셈해 맞지 않았다. */
    @ExceptionHandler(LunarDateMismatchException.class)
    ResponseEntity<ErrorResponse> handleLunarDateMismatch(LunarDateMismatchException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "날짜와 음력 날짜가 맞지 않아요. 날짜를 다시 선택해 주세요.", request, "LUNAR_DATE_MISMATCH");
    }

    /** 비었거나 한도보다 긴 하위 작업 제목이다. 앱이 같은 한도로 미리 막으므로 여기 오는 것은 안전망이다. */
    @ExceptionHandler({InvalidScheduleStepTitleException.class, ScheduleStepTitleTooLongException.class})
    ResponseEntity<ErrorResponse> handleInvalidScheduleStepTitle(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 하위 작업이 한도를 넘는다. <b>코드를 싣는 것은 제안 수락도 이 예외로 끝나기 때문이다</b> — AI가 나눈 줄을
     * 받아들이다 넘치면 수락이 422로 돌아오는데, 그쪽은 "몇 줄 지운 뒤 다시"라는 할 일이 있고 다른 422(일정이
     * 없던 입력)와 갈라야 한다.
     */
    @ExceptionHandler(TooManyScheduleStepsException.class)
    ResponseEntity<ErrorResponse> handleTooManyScheduleSteps(
            TooManyScheduleStepsException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "TOO_MANY_SCHEDULE_STEPS");
    }

    /** 비었거나 한도보다 긴 코스 글이다. 앱이 같은 한도로 미리 막으므로 여기 오는 것은 안전망이다. */
    @ExceptionHandler(InvalidCourseStopException.class)
    ResponseEntity<ErrorResponse> handleInvalidCourseStop(InvalidCourseStopException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 코스를 받을 수 없는 자리다 — 셋 다 422라 코드로 가른다. 여정이 아닌 일정, 여정 기간 밖의 날, 100곳을 넘김은 앱이 사용자에게
     * 하는 말이 서로 다르다.
     */
    @ExceptionHandler(NotItineraryScheduleException.class)
    ResponseEntity<ErrorResponse> handleNotItinerary(NotItineraryScheduleException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "NOT_ITINERARY");
    }

    @ExceptionHandler(CourseStopOutOfRangeException.class)
    ResponseEntity<ErrorResponse> handleCourseStopOutOfRange(
            CourseStopOutOfRangeException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "COURSE_STOP_OUT_OF_RANGE");
    }

    @ExceptionHandler(TooManyCourseStopsException.class)
    ResponseEntity<ErrorResponse> handleTooManyCourseStops(TooManyCourseStopsException e, HttpServletRequest request) {
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, "TOO_MANY_COURSE_STOPS");
    }

    /** 고치거나 지우려던 코스가 그 일정에 없다. 함께 고치는 사람이 먼저 지웠을 때 난다. */
    @ExceptionHandler(CourseStopNotFoundException.class)
    ResponseEntity<ErrorResponse> handleCourseStopNotFound(CourseStopNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 체크하려던 줄이 그 일정에 없다. 다른 기기에서 목록을 바꿔 id가 새로 발급된 뒤에 누르면 난다. */
    @ExceptionHandler(ScheduleStepNotFoundException.class)
    ResponseEntity<ErrorResponse> handleScheduleStepNotFound(
            ScheduleStepNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    /** 기간 조회({@code GET /v1/schedules/range})의 {@code from}/{@code to} 검증 실패다. */
    @ExceptionHandler({InvalidScheduleRangeException.class, ScheduleRangeTooLargeException.class})
    ResponseEntity<ErrorResponse> handleInvalidScheduleRange(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 다른 사용자의 카테고리에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. 코드 {@code CATEGORY_NOT_FOUND}는 근무
     * 시간대·근무 여러 날 만들기와 함께 더했다(전에는 비어 있었다 — 모양만 늘었다).
     */
    @ExceptionHandler(CategoryNotFoundException.class)
    ResponseEntity<ErrorResponse> handleCategoryNotFound(CategoryNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "CATEGORY_NOT_FOUND");
    }

    /** 연장은 근무(개인 근무·모임 근무)에만 붙는다. */
    @ExceptionHandler(NotAShiftException.class)
    ResponseEntity<ErrorResponse> handleNotAShift(NotAShiftException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "근무에만 연장을 기록할 수 있어요.", request, "NOT_A_SHIFT");
    }

    /** 연장 값이 규칙 밖이다 — 1~720분, 쪽 필수, 메모 200자. 근무 종료 알림의 답이 비었을 때도 같다. */
    @ExceptionHandler(InvalidShiftOvertimeException.class)
    ResponseEntity<ErrorResponse> handleInvalidShiftOvertime(
            InvalidShiftOvertimeException e, HttpServletRequest request) {
        return respond(
                HttpStatus.BAD_REQUEST,
                e,
                "연장 시간은 1분부터 최대 12시간까지, 메모는 최대 200자까지 입력할 수 있어요.",
                request,
                "SHIFT_OVERTIME_INVALID");
    }

    /** [예정대로 기록]을 눌렀는데 알림 뒤에 연장 예정이 바뀌었거나 지워졌다. 앱은 근무를 다시 읽어 입력 창을 연다. */
    @ExceptionHandler(ShiftOvertimePlanChangedException.class)
    ResponseEntity<ErrorResponse> handleShiftOvertimePlanChanged(
            ShiftOvertimePlanChangedException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "연장 예정이 변경됐어요. 다시 확인해 주세요.", request, "SHIFT_OVERTIME_PLAN_CHANGED");
    }

    /** 근무 시간대·근무 일정은 근무 종류에서만. */
    @ExceptionHandler({CategoryNotShiftException.class, ShiftCategoryRequiredException.class})
    ResponseEntity<ErrorResponse> handleCategoryNotShift(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "근무 종류에서만 근무 시간대를 설정할 수 있어요.", request, "CATEGORY_NOT_SHIFT");
    }

    /** 근무 종류 하나의 근무 시간대 수 상한. 상한을 {@code details}에 싣는다. */
    @ExceptionHandler(ShiftTypeLimitExceededException.class)
    ResponseEntity<ErrorResponse> handleShiftTypeLimit(ShiftTypeLimitExceededException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.BAD_REQUEST, e, "근무 시간대는 최대 " + e.limit() + "개까지 추가할 수 있어요.", request, "SHIFT_TYPE_LIMIT");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new LimitDetail(e.limit()))));
    }

    /** 근무 시간대 하나가 규칙을 어겼다. 까닭을 {@code details}에 싣는다({@link ShiftTypeReasonDetail}). 문구는 모임 근무 규칙과 같다. */
    @ExceptionHandler(InvalidShiftTypeException.class)
    ResponseEntity<ErrorResponse> handleInvalidShiftType(InvalidShiftTypeException e, HttpServletRequest request) {
        String message =
                switch (e.reason()) {
                    case INVALID_TIME -> "근무 시간대의 시작과 끝을 다르게 정해 주세요.";
                    case INVALID_BREAK -> "휴게 시간은 근무 시간보다 짧아야 해요.";
                    case INVALID_NAME -> "근무 이름은 최대 20자까지 입력할 수 있어요.";
                    case INVALID_CODE -> "근무 약칭은 최대 3자까지 입력할 수 있어요.";
                    case INVALID_COLOR -> "근무 색을 다시 선택해 주세요.";
                    case DUPLICATE_CODE -> "같은 근무 약칭이 이미 있어요.";
                };
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.BAD_REQUEST, e, message, request, "SHIFT_TYPE_INVALID");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody()
                        .withDetails(
                                List.of(new ShiftTypeReasonDetail(e.reason().name()))));
    }

    public record ShiftTypeReasonDetail(String reason) {}

    /** 고른 근무 시간대가 그 종류의 것이 아니다. 근무 일정이면 걸린 날짜들을 {@code details}에 싣는다({@link ShiftDateDetail}). */
    @ExceptionHandler({ShiftTypeNotFoundException.class, CategoryShiftTypeNotFoundException.class})
    ResponseEntity<ErrorResponse> handleShiftTypeNotFound(RuntimeException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.BAD_REQUEST, e, "근무 시간대를 찾지 못했어요.", request, "SHIFT_TYPE_NOT_FOUND");
        if (e instanceof ShiftTypeNotFoundException notFound) {
            return ResponseEntity.status(response.getStatusCode())
                    .body(response.getBody()
                            .withDetails(notFound.dates().stream()
                                    .map(ShiftDateDetail::new)
                                    .toList()));
        }
        return response;
    }

    public record ShiftDateDetail(LocalDate date) {}

    /** 근무 여러 날 만들기 한 번의 날 수 상한. 상한을 {@code details}에 싣는다. */
    @ExceptionHandler(ShiftBatchLimitExceededException.class)
    ResponseEntity<ErrorResponse> handleShiftBatchLimit(
            ShiftBatchLimitExceededException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response = respond(
                HttpStatus.BAD_REQUEST, e, "한 번에 최대 " + e.limit() + "개까지 추가할 수 있어요.", request, "SHIFT_BATCH_LIMIT");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new LimitDetail(e.limit()))));
    }

    @ExceptionHandler(ShiftRecurrenceNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleShiftRecurrence(
            ShiftRecurrenceNotAllowedException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "근무는 반복할 수 없어요.", request, "SHIFT_NO_RECURRENCE");
    }

    /** 근무 종류의 일정은 근무 시간대가 있어야 한다 — 일반 일정 만들기로 근무 종류를 골랐거나, 시간대 없이 근무 종류로 옮겼다. */
    /** 일정이 든 종류는 성격을 근무로 바꿀 수 없다 — 그 일정들에는 근무 시간대가 없다. */
    @ExceptionHandler(ShiftTypeChangeHasSchedulesException.class)
    ResponseEntity<ErrorResponse> handleShiftTypeChangeHasSchedules(
            ShiftTypeChangeHasSchedulesException e, HttpServletRequest request) {
        return respond(
                HttpStatus.BAD_REQUEST, e, "일정이 있는 종류는 근무로 변경할 수 없어요.", request, "SHIFT_TYPE_CHANGE_HAS_SCHEDULES");
    }

    @ExceptionHandler(ShiftTypeRequiredException.class)
    ResponseEntity<ErrorResponse> handleShiftTypeRequired(ShiftTypeRequiredException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "근무 종류의 일정은 근무 시간대를 선택해야 저장할 수 있어요.", request, "SHIFT_TYPE_REQUIRED");
    }

    @ExceptionHandler(InvalidShiftTimeException.class)
    ResponseEntity<ErrorResponse> handleInvalidShiftTime(InvalidShiftTimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, "근무의 시작과 종료 시각을 다르게 정해 주세요.", request, "SHIFT_TIME_INVALID");
    }

    /** 같은 날 같은 시간대 근무가 이미 있다(시각 옮기기·시간대 바꾸기·되살리기). */
    @ExceptionHandler(ShiftAlreadyExistsException.class)
    ResponseEntity<ErrorResponse> handleShiftAlreadyExists(ShiftAlreadyExistsException e, HttpServletRequest request) {
        String message = e.restoring() ? "이미 같은 근무가 있어 되살리지 못했어요." : "겹치는 근무가 있어요. 확인해 주세요.";
        return respond(HttpStatus.CONFLICT, e, message, request, "SHIFT_ALREADY_EXISTS");
    }

    @ExceptionHandler({CategoryNameAlreadyExistsException.class, CategoryLimitExceededException.class})
    ResponseEntity<ErrorResponse> handleCategoryConflict(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, request);
    }

    @ExceptionHandler({
        InvalidCategoryColorException.class,
        RecurrenceRequiredException.class,
        InvalidChallengeRecurrenceException.class
    })
    ResponseEntity<ErrorResponse> handleInvalidCategoryColor(RuntimeException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    @ExceptionHandler(RequiredConsentsNotAgreedException.class)
    ResponseEntity<ErrorResponse> handleRequiredConsentsNotAgreed(
            RequiredConsentsNotAgreedException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /** 다른 사용자의 asset에 접근한 경우도 여기로 온다. 403 대신 404로 존재 여부를 감춘다. 프로필 사진으로 남의 키를 고른 것도 같다. */
    @ExceptionHandler({AssetNotFoundException.class, ProfilePhotoNotFoundException.class})
    ResponseEntity<ErrorResponse> handleAssetNotFound(RuntimeException e, HttpServletRequest request) {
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
    @ExceptionHandler({
        IntegrationProviderKindMismatchException.class,
        InvalidSyncedSchedulePairPageException.class,
        TooManyImportedSchedulesException.class
    })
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

    /** 가져오기 계정이 없다. 연결하지 않았거나 이미 끊었다 — 앱은 "연결 안 됨"을 그린다. */
    @ExceptionHandler(CalendarAccountNotFoundException.class)
    ResponseEntity<ErrorResponse> handleCalendarAccountNotFound(
            CalendarAccountNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "CALENDAR_ACCOUNT_NOT_FOUND");
    }

    /** 서버가 가져오지 않는 제공자(애플 로컬 등)다. 키를 고치면 통과하므로 400이다. */
    @ExceptionHandler(CalendarImportNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleCalendarImportNotSupported(
            CalendarImportNotSupportedException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, request);
    }

    /**
     * 연결을 받지 못했다. 둘은 사용자가 할 일이 달라 코드로 가른다 — 자격 거절이면 "애플리케이션
     * 비밀번호를 확인하세요", 예약 캘린더가 없으면 "네이버에서 예약을 한 번 해 보세요"다.
     */
    @ExceptionHandler({CalendarCredentialsRejectedException.class, ImportCalendarNotFoundException.class})
    ResponseEntity<ErrorResponse> handleCalendarConnectRefused(RuntimeException e, HttpServletRequest request) {
        String code = e instanceof CalendarCredentialsRejectedException
                ? "CALENDAR_CREDENTIALS_REJECTED"
                : "IMPORT_CALENDAR_NOT_FOUND";
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, e, e.getMessage(), request, code);
    }

    /** 네이버에 닿지 못했다. 다른 제공자 실패와 같은 이유로 502이고, 다시 시도하면 된다. */
    @ExceptionHandler(ExternalCalendarUnavailableException.class)
    ResponseEntity<ErrorResponse> handleExternalCalendarUnavailable(
            ExternalCalendarUnavailableException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_GATEWAY, e, e.getMessage(), request, "CALENDAR_UNAVAILABLE");
    }

    /**
     * 다른 사람에게 보이는 글에 금칙어가 들어 있다. 422 {@code CONTENT_NOT_ALLOWED}이고 {@code details}에 칸 이름 하나를 싣는다
     * ({@link ContentFieldDetail}) — 앱이 그 칸 아래에 "쓸 수 없는 말이 들어 있어요"를 띄운다. 어느 낱말인지는 싣지 않는다.
     */
    @ExceptionHandler(ContentNotAllowedException.class)
    ResponseEntity<ErrorResponse> handleContentNotAllowed(ContentNotAllowedException e, HttpServletRequest request) {
        ResponseEntity<ErrorResponse> response =
                respond(HttpStatus.UNPROCESSABLE_ENTITY, e, "쓸 수 없는 말이 들어 있어요.", request, "CONTENT_NOT_ALLOWED");
        return ResponseEntity.status(response.getStatusCode())
                .body(response.getBody().withDetails(List.of(new ContentFieldDetail(e.field()))));
    }

    /** @param field 걸린 칸 — 요청 본문의 칸 이름({@code name}·{@code description}·{@code nickname}·{@code title}) */
    public record ContentFieldDetail(String field) {}

    @ExceptionHandler(InvalidBannedWordException.class)
    ResponseEntity<ErrorResponse> handleInvalidBannedWord(InvalidBannedWordException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "BANNED_WORD_INVALID");
    }

    @ExceptionHandler(BannedWordNotFoundException.class)
    ResponseEntity<ErrorResponse> handleBannedWordNotFound(BannedWordNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "BANNED_WORD_NOT_FOUND");
    }

    @ExceptionHandler(PromptVersionNotFoundException.class)
    ResponseEntity<ErrorResponse> handlePromptVersionNotFound(
            PromptVersionNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "PROMPT_VERSION_NOT_FOUND");
    }

    @ExceptionHandler(PromptVersionNotReadableException.class)
    ResponseEntity<ErrorResponse> handlePromptVersionNotReadable(
            PromptVersionNotReadableException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "PROMPT_VERSION_NOT_READABLE");
    }

    @ExceptionHandler(NoEarlierPromptVersionException.class)
    ResponseEntity<ErrorResponse> handleNoEarlierPromptVersion(
            NoEarlierPromptVersionException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "PROMPT_NO_EARLIER_VERSION");
    }

    @ExceptionHandler(InvalidSuspensionException.class)
    ResponseEntity<ErrorResponse> handleInvalidSuspension(InvalidSuspensionException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "SUSPENSION_INVALID");
    }

    /** 차단 요청이 규칙에 맞지 않는다 — 나 자신({@code BLOCK_SELF})이거나 시트에 없던 것을 골랐다({@code BLOCK_CHOICE_INVALID}). */
    @ExceptionHandler(InvalidBlockException.class)
    ResponseEntity<ErrorResponse> handleInvalidBlock(InvalidBlockException e, HttpServletRequest request) {
        String code = e.reason() == InvalidBlockException.Reason.SELF ? "BLOCK_SELF" : "BLOCK_CHOICE_INVALID";
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, code);
    }

    @ExceptionHandler(BlockTargetNotFoundException.class)
    ResponseEntity<ErrorResponse> handleBlockTargetNotFound(
            BlockTargetNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "USER_NOT_FOUND");
    }

    /** 내가 차단한 사람이 모임장인 모임에 들어가려 했다(L3). 앱은 "차단한 사용자가 만든 모임이에요. 차단을 풀어야 참여할 수 있어요." */
    @ExceptionHandler(TeamOwnerBlockedException.class)
    ResponseEntity<ErrorResponse> handleTeamOwnerBlocked(TeamOwnerBlockedException e, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, e, "차단한 사용자가 만든 모임이에요. 차단을 풀어야 참여할 수 있어요.", request, "TEAM_OWNER_BLOCKED");
    }

    /** 내 신고가 아니거나 없다. 남의 신고가 있는지는 알려 주지 않는다. */
    @ExceptionHandler(ReportNotFoundException.class)
    ResponseEntity<ErrorResponse> handleReportNotFound(ReportNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, request);
    }

    @ExceptionHandler(ReportTargetNotFoundException.class)
    ResponseEntity<ErrorResponse> handleReportTargetNotFound(
            ReportTargetNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "REPORT_TARGET_NOT_FOUND");
    }

    @ExceptionHandler(OwnReportTargetException.class)
    ResponseEntity<ErrorResponse> handleOwnReportTarget(OwnReportTargetException e, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "REPORT_TARGET_OWN");
    }

    @ExceptionHandler(AdminTeamNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAdminTeamNotFound(AdminTeamNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "TEAM_NOT_FOUND");
    }

    @ExceptionHandler(AdminReportNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAdminReportNotFound(
            AdminReportNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "REPORT_NOT_FOUND");
    }

    /** 운영 채널 짝을 맺을 수 없다 — id 모양({@code OPS_CHANNEL_USER_INVALID})이거나 맺을 수 없는 관리자({@code OPS_ADMIN_NOT_ELIGIBLE}). */
    @ExceptionHandler(InvalidOpsOperatorException.class)
    ResponseEntity<ErrorResponse> handleInvalidOpsOperator(InvalidOpsOperatorException e, HttpServletRequest request) {
        String code = e.reason() == InvalidOpsOperatorException.Reason.CHANNEL_USER_REF
                ? "OPS_CHANNEL_USER_INVALID"
                : "OPS_ADMIN_NOT_ELIGIBLE";
        return respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, code);
    }

    @ExceptionHandler(OpsAdminNotFoundException.class)
    ResponseEntity<ErrorResponse> handleOpsAdminNotFound(OpsAdminNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "ADMIN_NOT_FOUND");
    }

    @ExceptionHandler(OpsChannelUserTakenException.class)
    ResponseEntity<ErrorResponse> handleOpsChannelUserTaken(
            OpsChannelUserTakenException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "OPS_CHANNEL_USER_TAKEN");
    }

    @ExceptionHandler(OpsOperatorNotLinkedException.class)
    ResponseEntity<ErrorResponse> handleOpsOperatorNotLinked(
            OpsOperatorNotLinkedException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "OPS_OPERATOR_NOT_LINKED");
    }

    @ExceptionHandler(AdminAccountNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAdminAccountNotFound(
            AdminAccountNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "ADMIN_NOT_FOUND");
    }

    @ExceptionHandler(AdminEmailTakenException.class)
    ResponseEntity<ErrorResponse> handleAdminEmailTaken(AdminEmailTakenException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "ADMIN_EMAIL_TAKEN");
    }

    /** 서버가 막는 관리자 계정 바꾸기 — 자기 자신·비밀번호 길이는 400, 마지막 OWNER는 409. */
    @ExceptionHandler(AdminAccountRefusedException.class)
    ResponseEntity<ErrorResponse> handleAdminAccountRefused(
            AdminAccountRefusedException e, HttpServletRequest request) {
        return switch (e.reason()) {
            case SELF -> respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "ADMIN_SELF_CHANGE");
            case PASSWORD -> respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "ADMIN_PASSWORD_INVALID");
            case LAST_OWNER -> respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "ADMIN_LAST_OWNER");
        };
    }

    @ExceptionHandler(AdminSupportCaseNotFoundException.class)
    ResponseEntity<ErrorResponse> handleAdminSupportCaseNotFound(
            AdminSupportCaseNotFoundException e, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, e, e.getMessage(), request, "SUPPORT_CASE_NOT_FOUND");
    }

    @ExceptionHandler(ReportNotResolvableException.class)
    ResponseEntity<ErrorResponse> handleReportNotResolvable(
            ReportNotResolvableException e, HttpServletRequest request) {
        return e.reason() == ReportNotResolvableException.Reason.NO_TEAM
                ? respond(HttpStatus.BAD_REQUEST, e, e.getMessage(), request, "REPORT_NO_TEAM")
                : respond(HttpStatus.CONFLICT, e, e.getMessage(), request, "REPORT_ALREADY_RESOLVED");
    }

    /**
     * 같은 행을 동시에 고친 요청 중 하나가 졌다. 요청 자체는 멀쩡하고 다시 보내면 통과하므로 500이
     * 아니라 409다 — 앱이 "고쳐서 다시"와 "그대로 다시"를 구분할 수 있어야 한다.
     *
     * <p>사유를 응답에 싣지 않는 이유는 Hibernate의 메시지가 엔티티 클래스 이름과 행 id를 그대로
     * 인용하기 때문이다. 응답에 나가는 문구는 여기서 고정한다.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ErrorResponse> handleLostRace(OptimisticLockingFailureException e, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, e, "The resource was changed by another request", request);
    }

    /**
     * 데이터베이스가 쓰기를 거절했다. <b>안전망이지 설계가 아니다</b> — 원인을 아는 자리에서 도메인
     * 예외로 막는 편이 언제나 낫고, 여기까지 온 것은 그 자리가 아직 없다는 뜻이다. 그래도 500으로
     * 두지 않는 이유는 이 실패들이 대부분 <b>클라이언트가 다음에 할 일이 정해져 있는</b> 실패이기
     * 때문이다.
     *
     * <ul>
     *   <li>외래 키 위반({@code 23503}) — 요청이 가리킨 행이 없다. 없는 것을 가리킨 것이므로 404다.
     *   <li>그 밖(유니크·검사 제약) — 지금 상태와 부딪혔다. 다시 읽고 다시 보내라는 뜻의 409다.
     * </ul>
     *
     * <p><b>드라이버 메시지를 로그에도 남기지 않는다.</b> Postgres의 상세 메시지는 부딪힌 값을 그대로
     * 인용하는데({@code Key (provider, token)=(APNS, ...) already exists}) 그 값이 기기 토큰이거나
     * 사용자 입력이다. 남기는 것은 SQLSTATE와 우리가 고른 상태 코드뿐이고, 그것으로 어느 제약이었는지는
     * 마이그레이션을 보면 좁혀진다.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException e, HttpServletRequest request) {
        String sqlState = sqlStateOf(e);
        // 여기까지 왔다는 것 자체가 위쪽에 검사가 없다는 신호다. 답은 4xx여도 이 줄은 WARN으로 남긴다.
        log.warn(
                "{} {} the database refused the write (SQLSTATE {})",
                request.getMethod(),
                request.getRequestURI(),
                sqlState);
        if (FOREIGN_KEY_VIOLATION.equals(sqlState)) {
            return respond(HttpStatus.NOT_FOUND, e, "A resource this request refers to does not exist", request);
        }
        return respond(HttpStatus.CONFLICT, e, "The request conflicts with the current state", request);
    }

    /**
     * 예외 사슬을 타고 내려가 드라이버가 붙인 SQLSTATE를 찾는다. Spring이 번역한 예외 타입만으로는
     * 외래 키와 유니크가 갈리지 않는다 — 둘 다 {@link DataIntegrityViolationException} 하나로 온다.
     * 값도 문장도 읽지 않고 다섯 자리 코드만 본다.
     */
    private static String sqlStateOf(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return "unknown";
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
    public record ErrorResponse(
            Instant timestamp,
            int status,
            String error,
            String message,
            String code,
            /**
             * 코드가 무엇을 가리키는지의 세부. {@code TARGET_CHANGED}({@link TargetChangeDetail} 목록),
             * {@code AUDIENCE_CHANGED}({@link AudienceChangedDetail} 하나), 그리고 모임의 409 셋
             * ({@code TEAM_ENDS_BEFORE_SCHEDULES}·{@code TEAM_HAS_UPCOMING_SCHEDULES}·{@code TEAM_MANAGER_REQUIRED}), 탈퇴의
             * {@code WITHDRAWAL_BLOCKED_BY_TEAMS}({@link WithdrawalBlockingTeamDetail} 목록)가 채운다.
             * 비면 응답에서 빠진다 — 이미 나가 있는 앱이 받던 오류 모양은 그대로다.
             */
            List<?> details) {

        static ErrorResponse of(HttpStatus status, String message) {
            return of(status, message, null);
        }

        static ErrorResponse of(HttpStatus status, String message, String code) {
            return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, code, null);
        }

        ErrorResponse withDetails(List<?> given) {
            return new ErrorResponse(timestamp, status, error, message, code, given);
        }
    }
}
