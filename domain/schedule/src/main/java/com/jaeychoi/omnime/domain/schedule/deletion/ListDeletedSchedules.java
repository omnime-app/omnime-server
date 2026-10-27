package com.jaeychoi.omnime.domain.schedule.deletion;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 최근 지운 일정("어제 취소한 그 일정"). 제목·장소가 잠긴 글이라 낱말은 푼 뒤에 거른다 — 그래서 기간 안에서 넉넉히 읽고 거른 뒤
 * 자른다.
 */
@RequiredArgsConstructor
public class ListDeletedSchedules {
    /** 낱말로 거르기 전에 읽는 상한. */
    static final int SCAN = 200;

    private final DeletedSchedules deleted;
    private final Clock clock;

    /** @param keyword 제목이나 장소에 든 낱말. 비어 있으면 거르지 않는다 */
    public List<DeletedSchedule> recent(UUID ownerId, Duration within, String keyword, int limit) {
        String word = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        return deleted.recentOf(ownerId, clock.instant().minus(within), SCAN).stream()
                .filter(schedule ->
                        word.isEmpty() || contains(schedule.title(), word) || contains(schedule.location(), word))
                .limit(limit)
                .toList();
    }

    private static boolean contains(String text, String word) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(word);
    }
}
