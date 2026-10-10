package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Duration;

import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.moderation.word.InMemoryBannedWords;

/** 컨트롤러 시험의 금칙어 검사. 기본은 아무 낱말도 없는 표다 — 금칙어를 보는 시험만 {@link #banning}을 쓴다. */
final class TestGuards {

    private TestGuards() {}

    static VisibleTextGuard allowing() {
        return banning();
    }

    /** 이 낱말들을 막는다. 일정 제목은 늘 남에게 보이는 것으로 본다. */
    static VisibleTextGuard banning(String... words) {
        ContentFilter filter =
                new ContentFilter(new InMemoryBannedWords().with(words), Duration.ofMinutes(5), Clock.systemUTC());
        return new VisibleTextGuard(filter, null) {
            @Override
            void requireScheduleTitle(java.util.UUID userId, java.util.UUID scheduleId, String title) {
                require("title", title);
            }

            @Override
            void requireShareableTitle(java.util.UUID userId, java.util.UUID scheduleId) {}
        };
    }
}
