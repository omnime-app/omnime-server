package com.jaeychoi.omnime.domain.moderation.word;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 금칙어 표({@code banned_words}). 낱말은 {@link NormalizedText}로 정리한 값으로 들어오고 나간다. */
public interface BannedWords {

    /** 걸러 낼 낱말 전부 — 빠지지 않은 것만. */
    List<String> activeWords();

    /**
     * 운영 콘솔의 목록 — 빠지지 않은 것만, 최근에 넣은 차례.
     *
     * @param query 정리한 낱말의 부분 일치. 비어 있으면 전부
     * @param category 비어 있으면 모든 갈래
     */
    PageResult<BannedWord> list(String query, BannedWordCategory category, PageRequest page);

    /**
     * 낱말을 넣는다. 이미 살아 있으면 그대로 두고 비어 있다. 빠졌던 낱말이면 같은 줄을 되살리고 갈래·넣은 사람·때를 새로 적는다.
     *
     * @return 새로 넣었거나 되살린 줄
     */
    Optional<BannedWord> add(String word, BannedWordCategory category, UUID adminId, Instant at);

    /** 살아 있는 낱말을 뺀다. 없거나 이미 빠졌으면 거짓. */
    boolean disable(UUID id, Instant at);
}
