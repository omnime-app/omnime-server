package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이 서버가 쓸 수 없는 판(답 모양이 다르거나 채우지 않는 값을 바란다)이라 켤 수 없다 — 켜면 해석이 모두 실패한다. HTTP 409. */
public class PromptVersionNotReadableException extends DomainException {

    public PromptVersionNotReadableException(String key, String version, int schema) {
        super("Prompt " + key + " " + version + " (answer schema " + schema + ") cannot be used by this server");
    }
}
