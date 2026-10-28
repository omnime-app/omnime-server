package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.ReportApiSpec;
import com.jaeychoi.omnime.domain.moderation.report.Report;
import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;
import com.jaeychoi.omnime.domain.moderation.report.SubmitReport;
import com.jaeychoi.omnime.domain.moderation.report.SubmittedReport;
import com.jaeychoi.omnime.domain.moderation.report.inbox.CountUnreadReports;
import com.jaeychoi.omnime.domain.moderation.report.inbox.GetMyReport;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ListMyReports;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportDetail;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportStatus;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportSummary;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportNote;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 신고(기획 2026-10-08 Q2) — 모임·사용자·모임 일정·일정 조율. 운영팀이 확인하고, 신고한 사실은 상대에게 알리지 않는다.
 *
 * <p>내 신고 목록·상세·읽지 않은 수(문의·신고함)도 여기 있다. 응답에는 대상 id·이름, 처리한 조치(정지·숨김·문제 없음), 처리한 운영자가
 * 없다 — 저장소가 읽지 않는다.
 */
@RequiredArgsConstructor
@RestController
public class ReportController implements ReportApiSpec {

    private final SubmitReport submitReport;
    private final ListMyReports listMyReports;
    private final GetMyReport getMyReport;
    private final CountUnreadReports countUnreadReports;

    @Override
    @PostMapping("/v1/reports")
    public ResponseEntity<ReportResponse> submit(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ReportRequest request) {
        SubmittedReport submitted = submitReport.submit(
                AuthenticatedUserId.of(accessToken),
                request.targetType(),
                request.targetId(),
                request.reason(),
                request.inviteToken(),
                request.inviteCode());
        return ResponseEntity.status(submitted.merged() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(ReportResponse.of(submitted));
    }

    @Override
    @GetMapping("/v1/reports")
    public CursorPage<ReportSummaryResponse> list(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        CursorPage<MyReportSummary> page = listMyReports.list(AuthenticatedUserId.of(accessToken), cursor, limit);
        return new CursorPage<>(
                page.content().stream().map(ReportSummaryResponse::from).toList(), page.nextCursor(), page.hasNext());
    }

    @Override
    @GetMapping("/v1/reports/unread-count")
    public UnreadReportCountResponse unreadCount(@AuthenticationPrincipal Jwt accessToken) {
        return new UnreadReportCountResponse(countUnreadReports.count(AuthenticatedUserId.of(accessToken)));
    }

    @Override
    @GetMapping("/v1/reports/{id}")
    public ReportDetailResponse detail(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return ReportDetailResponse.from(getMyReport.open(AuthenticatedUserId.of(accessToken), id));
    }

    /**
     * @param targetType {@code TEAM}·{@code USER}·{@code TEAM_SCHEDULE}(공유 일정 포함)·{@code TIME_POLL}
     * @param targetId 모임 id·사용자 id·일정 id·조율 id
     * @param reason {@code SPAM}·{@code HARASSMENT}·{@code SEXUAL_OR_OFFENSIVE}·{@code IMPERSONATION}·{@code OTHER}
     * @param inviteToken 초대 미리보기에서 신고하면(아직 멤버가 아닐 때) 그 링크의 토큰 — 모임과 그 모임장을 신고할 수 있게 한다
     * @param inviteCode 초대를 코드로 열었으면 그 코드
     */
    public record ReportRequest(
            @NotNull ReportTargetType targetType,
            @NotNull UUID targetId,
            @NotNull ReportReason reason,
            @Size(max = 128) String inviteToken,
            @Size(max = 32) String inviteCode) {

        @Override
        public String toString() {
            return "ReportRequest(" + targetType + ", " + reason + ")";
        }
    }

    /**
     * @param merged 24시간 안에 같은 대상을 이미 신고했다 — 새로 접수하지 않고 처음 신고를 돌려준다(응답 200)
     * @param createdAt 접수한 때(합쳤으면 처음 신고의 때)
     */
    public record ReportResponse(UUID reportId, boolean merged, OffsetDateTime createdAt) {

        static ReportResponse of(SubmittedReport submitted) {
            Report report = submitted.report();
            return new ReportResponse(
                    report.id(), submitted.merged(), report.createdAt().atOffset(ZoneOffset.UTC));
        }
    }

    /**
     * 내 신고 한 줄. 무엇을 신고했는지는 종류만 있다.
     *
     * @param status 처리 전이면 {@code RECEIVED}, 처리했으면 어떻게 처리했든 {@code ANSWERED}
     * @param answeredAt 처리한 때. 아직이면 {@code null}
     * @param unread 처리했거나 중간 안내가 온 것을 마지막으로 상세를 연 뒤에 아직 보지 않았다
     */
    public record ReportSummaryResponse(
            UUID id,
            ReportTargetType targetType,
            ReportReason reason,
            MyReportStatus status,
            Instant createdAt,
            Instant answeredAt,
            boolean unread) {

        static ReportSummaryResponse from(MyReportSummary summary) {
            return new ReportSummaryResponse(
                    summary.id(),
                    summary.targetType(),
                    summary.reason(),
                    summary.status(),
                    summary.createdAt(),
                    summary.answeredAt(),
                    summary.unread());
        }
    }

    /**
     * 내 신고 하나. 목록 칸에서 {@code unread}를 빼고(열면 읽은 것이다) 중간 안내와 남긴 말을 더한다.
     *
     * @param notes 처리 전에 받은 중간 안내, 오래된 것부터. 없으면 빈 배열
     * @param answer 처리하며 남긴 말. 처리 전이거나 남긴 말이 없으면 {@code null}
     */
    public record ReportDetailResponse(
            UUID id,
            ReportTargetType targetType,
            ReportReason reason,
            MyReportStatus status,
            Instant createdAt,
            Instant answeredAt,
            List<ReportNoteResponse> notes,
            String answer) {

        static ReportDetailResponse from(MyReportDetail detail) {
            return new ReportDetailResponse(
                    detail.id(),
                    detail.targetType(),
                    detail.reason(),
                    detail.status(),
                    detail.createdAt(),
                    detail.answeredAt(),
                    detail.notes().stream().map(ReportNoteResponse::from).toList(),
                    detail.answer());
        }
    }

    /** 중간 안내 한 줄. 이름에 {@code Report}를 붙여 문의의 안내({@code InquiryNoteResponse})와 스키마가 겹치지 않게 한다. */
    public record ReportNoteResponse(String body, Instant createdAt) {

        static ReportNoteResponse from(ReportNote note) {
            return new ReportNoteResponse(note.body(), note.createdAt());
        }
    }

    public record UnreadReportCountResponse(long count) {}
}
