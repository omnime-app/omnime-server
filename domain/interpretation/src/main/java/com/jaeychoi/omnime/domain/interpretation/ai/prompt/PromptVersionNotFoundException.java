package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 지시문 판이 없다(열쇠가 없거나 그 판을 올린 적이 없다). HTTP 404. */
public class PromptVersionNotFoundException extends DomainException {

    public PromptVersionNotFoundException(String key, String version) {
        super("Prompt version not found: " + key + (version == null ? "" : " " + version));
    }
}
