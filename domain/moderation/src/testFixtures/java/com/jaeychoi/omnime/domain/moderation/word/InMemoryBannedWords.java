package com.jaeychoi.omnime.domain.moderation.word;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;
import com.jaeychoi.omnime.support.common.UuidV7;

/** 금칙어 표의 메모리 대역. {@link #reads}로 표를 몇 번 읽었는지 센다 — 캐시 시험이 본다. */
public final class InMemoryBannedWords implements BannedWords {

    private final List<BannedWord> rows = new ArrayList<>();
    private int reads;

    public InMemoryBannedWords with(String... words) {
        for (String word : words) {
            add(NormalizedText.of(word).value(), BannedWordCategory.PROFANITY, null, Instant.EPOCH);
        }
        return this;
    }

    public int reads() {
        return reads;
    }

    @Override
    public synchronized List<String> activeWords() {
        reads++;
        return rows.stream().filter(BannedWord::active).map(BannedWord::word).toList();
    }

    @Override
    public synchronized PageResult<BannedWord> list(String query, BannedWordCategory category, PageRequest page) {
        List<BannedWord> matched = rows.stream()
                .filter(BannedWord::active)
                .filter(row -> query == null || query.isEmpty() || row.word().contains(query))
                .filter(row -> category == null || row.category() == category)
                .sorted(Comparator.comparing(BannedWord::createdAt).reversed())
                .toList();
        int from = Math.min(matched.size(), page.page() * page.size());
        int to = Math.min(matched.size(), from + page.size());
        return new PageResult<>(matched.subList(from, to), page.page(), page.size(), matched.size());
    }

    @Override
    public synchronized Optional<BannedWord> add(String word, BannedWordCategory category, UUID adminId, Instant at) {
        for (int i = 0; i < rows.size(); i++) {
            BannedWord row = rows.get(i);
            if (row.word().equals(word)) {
                if (row.active()) {
                    return Optional.empty();
                }
                BannedWord revived = new BannedWord(row.id(), word, category, adminId, at, null);
                rows.set(i, revived);
                return Optional.of(revived);
            }
        }
        BannedWord added = new BannedWord(UuidV7.generate(), word, category, adminId, at, null);
        rows.add(added);
        return Optional.of(added);
    }

    @Override
    public synchronized boolean disable(UUID id, Instant at) {
        for (int i = 0; i < rows.size(); i++) {
            BannedWord row = rows.get(i);
            if (row.id().equals(id) && row.active()) {
                rows.set(i, new BannedWord(row.id(), row.word(), row.category(), row.createdBy(), row.createdAt(), at));
                return true;
            }
        }
        return false;
    }
}
