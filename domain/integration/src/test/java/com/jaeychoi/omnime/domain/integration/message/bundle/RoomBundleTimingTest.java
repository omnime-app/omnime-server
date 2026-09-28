package com.jaeychoi.omnime.domain.integration.message.bundle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.message.RoomSpeaker;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 방 묶음을 언제 읽는가 — 방이 3분 조용하면, 20개가 차면, 통이 열린 지 10분이 지나면. 셋 중 이른 것이다. 시계를 쥐고 본다.
 */
class RoomBundleTimingTest {

    private static final Instant START = Instant.parse("2026-09-28T00:00:00Z");
    private static final RoomBundleRules RULES = new RoomBundleRules(
            Duration.ofMinutes(3),
            20,
            Duration.ofMinutes(10),
            3,
            Duration.ofDays(1),
            Duration.ofHours(1),
            Duration.ofMinutes(5));
    private static final RoomBundleKey ROOM = new RoomBundleKey("slack", "C1");
    private static final UUID CONNECTION = UUID.randomUUID();

    private final MutableClock clock = new MutableClock(START);
    private final InMemoryRoomBundleBin bin = new InMemoryRoomBundleBin();
    private final GatherRoomMessages gather = new GatherRoomMessages(bin, RULES, clock);
    private final ClaimRoomBundles claims = new ClaimRoomBundles(bin, RULES, clock, 50);

    @Test
    void readsTheBundleOnceTheRoomHasBeenQuietForThreeMinutes() {
        gather.gather(candidate("m1", "U-kim"), 0.4f);
        clock.advance(Duration.ofMinutes(2));
        gather.gather(candidate("m2", "U-lee"), 0.4f);

        clock.advance(Duration.ofMinutes(2).plusSeconds(59));
        assertThat(claims.dueRooms()).as("마지막 말 뒤로 3분이 안 됐다").isEmpty();

        clock.advance(Duration.ofSeconds(1));
        assertThat(claims.dueRooms()).containsExactly(ROOM);
        assertThat(claims.claim(ROOM)).hasValueSatisfying(bundle -> assertThat(bundle.messages())
                .extracting(BundledMessage::externalMessageId)
                .containsExactly("m1", "m2"));
    }

    @Test
    void readsTheBundleRightAwayWhenItHoldsTwentyMessages() {
        List<Optional<RoomBundleKey>> full = IntStream.range(0, 20)
                .mapToObj(index -> gather.gather(candidate("m" + index, "U-kim"), 0.4f))
                .toList();

        assertThat(full.subList(0, 19)).allMatch(Optional::isEmpty);
        assertThat(full.getLast()).as("스무 번째에서 곧바로 읽으라고 알린다").contains(ROOM);
        assertThat(claims.claim(ROOM))
                .hasValueSatisfying(bundle -> assertThat(bundle.messages()).hasSize(20));
    }

    /** 대화가 쉬지 않고 이어져도 통이 열린 지 10분이면 끊어 읽는다. 그 뒤의 말은 새 묶음이다. */
    @Test
    void cutsTheBundleTenMinutesAfterItOpenedEvenIfTheTalkGoesOn() {
        for (int minute = 0; minute < 10; minute++) {
            gather.gather(candidate("m" + minute, "U-kim"), 0.4f);
            clock.advance(Duration.ofMinutes(1));
            if (minute < 9) {
                assertThat(claims.dueRooms()).as("아직 10분이 안 됐다").isEmpty();
            }
        }

        assertThat(claims.dueRooms()).containsExactly(ROOM);
        RoomBundle first = claims.claim(ROOM).orElseThrow();
        gather.gather(candidate("m10", "U-kim"), 0.4f);

        assertThat(first.messages()).hasSize(10);
        assertThat(bin.held(ROOM)).as("끊은 뒤의 말은 새 통에 든다").isEqualTo(1);
    }

    /**
     * 관문에서 떨어진 말도 방의 최근 말로 남고, 다음 묶음이 열릴 때 그 앞의 문맥이 된다. 마지막 셋만이다. 떨어진 말은 통에 들지
     * 않는다.
     */
    @Test
    void attachesTheLastThreeMessagesBeforeTheBundleIncludingRejectedOnes() {
        gather.remember(candidate("r1", "U-park"));
        gather.remember(candidate("r2", "U-lee"));
        gather.remember(candidate("r3", "U-park"));
        gather.remember(candidate("r4", "U-lee"));
        clock.advance(Duration.ofSeconds(10));
        gather.gather(candidate("m1", "U-kim"), 0.4f);
        clock.advance(Duration.ofMinutes(3));

        RoomBundle bundle = claims.claim(ROOM).orElseThrow();

        assertThat(bundle.messages())
                .extracting(BundledMessage::externalMessageId)
                .containsExactly("m1");
        assertThat(bundle.contextMessages())
                .extracting(BundleContextMessage::text)
                .containsExactly("말 r2", "말 r3", "말 r4");
        assertThat(bundle.contextMessages())
                .extracting(BundleContextMessage::speaker)
                .as("묶음의 사람이 A, 문맥에만 있는 사람은 그 뒤")
                .containsExactly("B", "C", "B");
    }

    /** 문맥은 나눠 줄 때 묶음 id로 남기고, 해석이 그 id로 읽는다. */
    @Test
    void keepsTheContextUnderTheBundleIdForTheReader() {
        gather.remember(candidate("r1", "U-lee"));
        clock.advance(Duration.ofSeconds(1));
        gather.gather(candidate("m1", "U-kim"), 0.4f);
        clock.advance(Duration.ofMinutes(3));
        RoomBundle bundle = claims.claim(ROOM).orElseThrow();

        claims.keepContext(bundle);

        assertThat(claims.contextOf(bundle.id()))
                .extracting(BundleContextMessage::speaker, BundleContextMessage::text)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("B", "말 r1"));
    }

    /** 나눠 주던 서버가 끝을 알리지 않으면 잠시 뒤 다른 서버가 이어받는다. 이어받는 쪽은 하나다. */
    @Test
    void handsAStalledBundleOverAfterTheLease() {
        gather.gather(candidate("m1", "U-kim"), 0.4f);
        clock.advance(Duration.ofMinutes(3));
        RoomBundle claimed = claims.claim(ROOM).orElseThrow();

        clock.advance(Duration.ofMinutes(4));
        assertThat(claims.stalled()).isEmpty();
        clock.advance(Duration.ofMinutes(1));
        assertThat(claims.stalled()).containsExactly(claimed.id());

        assertThat(claims.reclaim(claimed.id()))
                .hasValueSatisfying(again -> assertThat(again.id()).isEqualTo(claimed.id()));
        assertThat(claims.reclaim(claimed.id())).as("방금 이어받았다").isEmpty();

        claims.complete(claimed);
        assertThat(bin.claimedCount()).isZero();
    }

    private ScreeningCandidate candidate(String messageId, String author) {
        return new ScreeningCandidate(
                CONNECTION,
                List.of(CONNECTION),
                ROOM.externalRoomId(),
                messageId,
                "말 " + messageId,
                clock.instant(),
                clock.instant(),
                new RoomSpeaker(ROOM.providerKey(), author));
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return java.time.ZoneOffset.UTC;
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
