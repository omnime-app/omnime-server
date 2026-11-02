package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 사진 이어 찾기(2026-11-02)를 받을 수 없다 — 409이고 코드가 까닭이다. <b>요청을 만들지 않고 한도도 깎지 않는다.</b> 앱이 버튼을 껐다고 믿지
 * 않고 서버가 다시 본다.
 */
public class InterpretationContinuationException extends DomainException {

    public enum Reason {
        /** 그 요청에는 이어 찾을 기준이 없다 — 사진에서 다 만들었거나, 사진이 없었거나, 아직 끝나지 않았다. */
        CONTINUATION_NOT_AVAILABLE,
        /** 그 요청은 이미 이어 찾았다. 한 요청은 한 번만 이어 찾는다(두 번 누름·두 기기). */
        ALREADY_CONTINUED,
        /** 앞 요청의 사진을 다시 볼 수 없다 — 지워졌거나 올리기를 마치지 않았다. */
        PHOTO_UNAVAILABLE
    }

    private final Reason reason;

    public InterpretationContinuationException(UUID requestId, Reason reason) {
        super("Request " + requestId + " cannot be continued: " + reason);
        this.reason = reason;
    }

    public InterpretationContinuationException(UUID requestId, Reason reason, Throwable cause) {
        super("Request " + requestId + " cannot be continued: " + reason, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
