package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.UUID;

/**
 * 빈손으로 끝난 해석 잡 한 줄. 오류 글({@code last_error})은 싣지 않는다 — 제공자 응답이나 사용자 글 조각을 품을 수 있어서다. 무엇이 잘못됐는지는
 * {@code failureReason}(열거)으로만 본다.
 *
 * @param status {@code NO_SCHEDULE}(일정을 찾지 못했다)·{@code FAILED}(제공자 오류·시간 초과)
 * @param failureReason {@code InterpretationFailureReason}의 이름. 사유를 적기 전의 옛 잡이면 비어 있다
 */
public record FailedInterpretationJob(
        UUID id,
        UUID userId,
        String status,
        String failureReason,
        String inputSource,
        String purpose,
        Instant queuedAt,
        Instant finishedAt,
        int attempts) {}
