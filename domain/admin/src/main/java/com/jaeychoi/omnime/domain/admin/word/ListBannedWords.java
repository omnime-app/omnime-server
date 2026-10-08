package com.jaeychoi.omnime.domain.admin.word;

import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/** 금칙어 목록. 운영자가 정한 낱말이라 사용자 글이 아니다 — 감사 로그를 남기지 않는다. */
@RequiredArgsConstructor
public class ListBannedWords {

    private final BannedWordCatalog catalog;

    public PageResult<AdminBannedWord> list(String query, String category, AdminPageRequest page) {
        String trimmed = query == null || query.isBlank() ? null : query.strip();
        String kind = category == null || category.isBlank() ? null : category.strip();
        return catalog.list(trimmed, kind, page.toPageRequest());
    }
}
