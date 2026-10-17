package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import com.jaeychoi.omnime.support.common.DomainException;

/** 되돌릴 앞 판이 없다 — 그 열쇠는 지금 판 하나만 켠 적이 있다. HTTP 409. */
public class NoEarlierPromptVersionException extends DomainException {

    public NoEarlierPromptVersionException(String key) {
        super("No earlier prompt version to roll back to: " + key);
    }
}
