package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.SubmitScheduleAnalysis;
import com.jaeychoi.omnime.app.api.controller.spec.ScheduleAnalysisApiSpec;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 일정 하나를 AI로 분석한다(✦ AI 분석). 결과는 바로 반영하지 않고 제안으로 온다 — 하위 작업, 메모가 말하는 다른 일정, 메모와
 * 어긋나는 제목·시각·장소·종류 고치기.
 *
 * <p><b>동기가 아니라 잡이다.</b> 한도를 잡 행 수로 세고, 재시도·시간 예산·완료 알림(SSE·푸시)이 그대로 따라온다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedules")
public class ScheduleAnalysisController implements ScheduleAnalysisApiSpec {

    private final SubmitScheduleAnalysis submitScheduleAnalysis;
    private final InterpretationQuota quota;

    @Override
    @PostMapping("/{id}/analysis")
    public ResponseEntity<ScheduleAnalysisResponse> analyze(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        SubmitScheduleAnalysis.Submitted submitted = submitScheduleAnalysis.submit(userId, id);
        if (submitted.job().status() == InterpretationJobStatus.HELD) {
            // 보내기와 같은 보류다 — 잡은 보관함에 남고, 본문은 다른 402와 같은 오류 모양이다.
            throw new PlanLimitExceededException(PlanLimit.MONTHLY_INTERPRETATION_LIMIT, quota.exhaustedMessage());
        }
        return ResponseEntity.accepted().body(ScheduleAnalysisResponse.from(submitted));
    }

    /**
     * 맡긴 분석. 해석 잡과 같은 네 칸에 {@code notesReadLength}를 더한다.
     *
     * @param notesReadLength 메모가 요금제 글자 수보다 길어 <b>앞에서부터 읽은 글자 수</b>. 통째로 읽었거나 메모가 없으면 null —
     *     앱은 값이 있을 때 "메모가 길어 앞 500자만 읽었어요"를 띄운다
     */
    public record ScheduleAnalysisResponse(
            UUID jobId,
            InterpretationJobStatus status,
            InterpretationFailureReason failureReason,
            UUID interpretationId,
            Integer notesReadLength) {

        static ScheduleAnalysisResponse from(SubmitScheduleAnalysis.Submitted submitted) {
            InterpretationJobResponse job = InterpretationJobResponse.from(submitted.job());
            return new ScheduleAnalysisResponse(
                    job.jobId(),
                    job.status(),
                    job.failureReason(),
                    job.interpretationId(),
                    submitted.notesReadLength());
        }
    }
}
