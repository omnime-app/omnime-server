package com.jaeychoi.omnime.app.api.controller;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.ReportApiSpec;
import com.jaeychoi.omnime.domain.moderation.report.Report;
import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;
import com.jaeychoi.omnime.domain.moderation.report.SubmitReport;
import com.jaeychoi.omnime.domain.moderation.report.SubmittedReport;

import lombok.RequiredArgsConstructor;

/** 신고(기획 2026-10-08 Q2) — 모임·사용자·모임 일정·일정 조율. 운영팀이 확인하고, 신고한 사실은 상대에게 알리지 않는다. */
@RequiredArgsConstructor
@RestController
public class ReportController implements ReportApiSpec {

    private final SubmitReport submitReport;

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
}
