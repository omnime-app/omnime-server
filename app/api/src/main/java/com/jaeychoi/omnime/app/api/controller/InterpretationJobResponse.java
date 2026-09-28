package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;

/**
 * 해석 잡 한 건. 해석을 접수한 직후({@code POST /v1/schedule-interpretations})와 결과를 되묻는
 * 폴링({@code GET /v1/interpretation-jobs/{id}})이 같은 모양을 쓴다.
 *
 * <p>{@code interpretationId}는 {@code DONE}일 때만 채워진다. {@code NO_SCHEDULE}은 해석이 정상적으로
 * 끝났고 입력에 일정이 없었다는 뜻이라 결과가 없다 — {@code FAILED}와 구분해서 읽어야 앱이 "다시
 * 시도하세요"와 "일정이 없었어요"를 섞지 않는다.
 *
 * <p>{@code WAITING}은 AI가 앞의 요청을 읽는 동안 보낸 말이 모여 기다리는 묶음이다. 앞의 것이 끝나면 저절로 {@code PENDING}이
 * 된다 — 같은 jobId로 계속 되물으면 된다.
 */
public record InterpretationJobResponse(
        UUID jobId,
        InterpretationJobStatus status,
        /**
         * 빈손으로 끝난 이유. <b>앱이 떠 있는 동안 띄우는 안내가 이 값으로 갈린다</b> — "일정 얘기가
         * 아니었어요"와 "언제인지 알려주세요"는 사용자가 고쳐 말할 것이 다르다. 성공한 요청에는 없다.
         */
        InterpretationFailureReason failureReason,
        UUID interpretationId) {

    static InterpretationJobResponse from(InterpretationJob job) {
        return new InterpretationJobResponse(job.id(), job.status(), job.failureReason(), job.interpretationId());
    }
}
