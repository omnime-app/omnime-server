package com.jaeychoi.omnime.domain.moderation.word;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class ContentFilterTest {

    private final InMemoryBannedWords words = new InMemoryBannedWords().with("시발", "fuck");
    private final MutableClock clock = new MutableClock(Instant.parse("2026-10-08T00:00:00Z"));
    private final ContentFilter filter = new ContentFilter(words, Duration.ofMinutes(5), clock);

    @Test
    void rejectsWordsHiddenBehindSpacesAndPunctuation() {
        assertThatThrownBy(() -> filter.requireAllowed("name", "주말 시 . 발 모임"))
                .isInstanceOfSatisfying(ContentNotAllowedException.class, rejected -> assertThat(rejected.field())
                        .isEqualTo("name"));
        assertThat(filter.allows("F.U.C.K the plan")).isFalse();
    }

    @Test
    void passesOrdinaryAndEmptyText() {
        assertThat(filter.allows("주말 등산 모임")).isTrue();
        assertThat(filter.allows(null)).isTrue();
        assertThat(filter.allows("  ")).isTrue();
    }

    @Test
    void readsTheTableOncePerRefreshWindow() {
        filter.allows("하나");
        filter.allows("둘");
        assertThat(words.reads()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(5));
        filter.allows("셋");

        assertThat(words.reads()).isEqualTo(2);
    }

    @Test
    void picksUpAnAddedWordRightAfterInvalidation() {
        assertThat(filter.allows("바카라 하실 분")).isTrue();
        words.add("바카라", BannedWordCategory.SPAM, null, clock.instant());

        assertThat(filter.allows("바카라 하실 분")).isTrue();
        filter.invalidate();

        assertThat(filter.allows("바카라 하실 분")).isFalse();
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
