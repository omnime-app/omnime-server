package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.word.AddedBannedWords;
import com.jaeychoi.omnime.domain.admin.word.AdminBannedWord;
import com.jaeychoi.omnime.domain.admin.word.BannedWordCatalog;
import com.jaeychoi.omnime.domain.admin.word.BannedWordDraft;
import com.jaeychoi.omnime.domain.admin.word.InvalidBannedWordException;
import com.jaeychoi.omnime.domain.moderation.word.BannedWord;
import com.jaeychoi.omnime.domain.moderation.word.BannedWordCategory;
import com.jaeychoi.omnime.domain.moderation.word.BannedWords;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.moderation.word.NormalizedText;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 금칙어 창구({@link BannedWordCatalog})를 금칙어 표로 채운다. {@code domain:admin}은 {@code domain:moderation}을 모르므로
 * 낱말 정리({@link NormalizedText})와 갈래 읽기를 여기서 한다. 넣거나 빼면 같은 서버의 걸러 내기가 들고 있던 낱말을 곧바로 버린다.
 */
@RequiredArgsConstructor
final class ModerationBannedWordCatalog implements BannedWordCatalog {

    private final BannedWords words;
    private final ContentFilter filter;
    private final Clock clock;

    @Override
    public PageResult<AdminBannedWord> list(String query, String category, PageRequest page) {
        String normalized = query == null ? null : NormalizedText.of(query).value();
        PageResult<BannedWord> found = words.list(
                normalized == null || normalized.isEmpty() ? null : normalized,
                category == null ? null : categoryOf(category),
                page);
        return new PageResult<>(
                found.content().stream()
                        .map(ModerationBannedWordCatalog::toAdmin)
                        .toList(),
                found.page(),
                found.size(),
                found.totalElements());
    }

    /** 모두 정리해 본 뒤에 쓴다 — 하나라도 틀리면 아무것도 넣지 않는다. 한 요청 안에서 같은 낱말을 두 번 보낸 것은 "그대로 둠"이다. */
    @Override
    public AddedBannedWords add(List<BannedWordDraft> drafts, UUID adminId) {
        Map<String, BannedWordCategory> wanted = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        for (BannedWordDraft draft : drafts) {
            NormalizedText word = NormalizedText.of(draft.word());
            if (word.isEmpty()) {
                throw new InvalidBannedWordException("a word must contain letters or digits");
            }
            BannedWordCategory category =
                    draft.category() == null ? BannedWordCategory.OTHER : categoryOf(draft.category());
            if (wanted.putIfAbsent(word.value(), category) != null) {
                skipped.add(word.value());
            }
        }
        List<AdminBannedWord> added = new ArrayList<>();
        wanted.forEach((word, category) -> words.add(word, category, adminId, clock.instant())
                .ifPresentOrElse(row -> added.add(toAdmin(row)), () -> skipped.add(word)));
        filter.invalidate();
        return new AddedBannedWords(added, skipped);
    }

    @Override
    public boolean remove(UUID id) {
        boolean removed = words.disable(id, clock.instant());
        if (removed) {
            filter.invalidate();
        }
        return removed;
    }

    private static BannedWordCategory categoryOf(String category) {
        try {
            return BannedWordCategory.valueOf(category.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidBannedWordException("category must be one of PROFANITY, SEXUAL, HATE, SPAM, OTHER");
        }
    }

    private static AdminBannedWord toAdmin(BannedWord row) {
        return new AdminBannedWord(row.id(), row.word(), row.category().name(), row.createdBy(), row.createdAt());
    }
}
