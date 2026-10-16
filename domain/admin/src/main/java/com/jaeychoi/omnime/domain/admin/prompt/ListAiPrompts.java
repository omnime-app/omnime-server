package com.jaeychoi.omnime.domain.admin.prompt;

import java.util.List;

import lombok.RequiredArgsConstructor;

/** AI 지시문 목록(VIEWER 이상). 판과 켠 때만 싣고 글은 싣지 않는다. */
@RequiredArgsConstructor
public class ListAiPrompts {

    private final AiPromptCatalog catalog;

    public List<AdminAiPrompt> list() {
        return catalog.list();
    }

    /** 판 하나의 글(VIEWER 이상). */
    public AdminAiPromptText text(String key, String version) {
        return catalog.text(key, version);
    }
}
