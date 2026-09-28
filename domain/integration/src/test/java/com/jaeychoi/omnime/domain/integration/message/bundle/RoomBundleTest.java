package com.jaeychoi.omnime.domain.integration.message.bundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 묶음의 차례, 문맥을 추리는 규칙, 가명을 붙이는 차례. */
class RoomBundleTest {

    private static final Instant FIRST = Instant.parse("2026-09-28T00:10:00Z");
    private static final UUID CONNECTION = UUID.randomUUID();

    /** 본문을 따로 불러야 하는 제공자는 먼저 쓴 말이 늦게 도착한다. 묶음은 방에 올라온 차례다. */
    @Test
    void keepsMessagesInTheOrderTheyWerePosted() {
        RoomBundle bundle = bundle(
                List.of(message("m2", "U-lee", FIRST.plusSeconds(30)), message("m1", "U-kim", FIRST)), List.of());

        assertThat(bundle.messages())
                .extracting(BundledMessage::externalMessageId)
                .containsExactly("m1", "m2");
    }

    /**
     * 문맥은 첫 말 바로 앞의 말 가운데 마지막 몇 개다 — 관문에서 떨어진 말도 들어 있다. 들고 있는 시간보다 오래된 말은 빠지고,
     * 첫 말과 같거나 늦은 말은 묶음의 말이지 문맥이 아니다.
     */
    @Test
    void keepsOnlyTheLastRecentMessagesBeforeTheFirstOneWithinTheRetention() {
        RoomBundle bundle = bundle(
                List.of(message("m1", "U-kim", FIRST)),
                List.of(
                        new RecentMessage("U-park", "사흘 전 말", FIRST.minus(Duration.ofDays(3))),
                        new RecentMessage("U-lee", "목요일은 안 돼요", FIRST.minus(Duration.ofMinutes(5))),
                        new RecentMessage("U-park", "그럼 금요일?", FIRST.minus(Duration.ofMinutes(4))),
                        new RecentMessage("U-lee", "ㅋㅋ", FIRST.minus(Duration.ofMinutes(3))),
                        new RecentMessage("U-kim", "금요일 7시 강남", FIRST)));

        RoomBundle trimmed = bundle.withContextWithin(2, Duration.ofDays(1));

        assertThat(trimmed.context()).extracting(RecentMessage::text).containsExactly("그럼 금요일?", "ㅋㅋ");
    }

    @Test
    void dropsContextOlderThanTheRetentionEvenIfFewerThanTheLimit() {
        RoomBundle bundle = bundle(
                List.of(message("m1", "U-kim", FIRST)),
                List.of(new RecentMessage("U-lee", "어제 말", FIRST.minus(Duration.ofHours(25)))));

        assertThat(bundle.withContextWithin(3, Duration.ofDays(1)).context()).isEmpty();
    }

    /**
     * 가명은 묶음의 말이 먼저다 — 읽히는 말의 첫 사람이 늘 A다. 문맥에만 있는 사람은 그 뒤 글자를 받고, 묶음에도 있는 사람은 같은
     * 글자를 쓴다.
     */
    @Test
    void namesBundleSpeakersFirstThenContextOnlySpeakers() {
        RoomBundle bundle = bundle(
                List.of(message("m1", "U-kim", FIRST), message("m2", "U-lee", FIRST.plusSeconds(10))),
                List.of(
                        new RecentMessage("U-park", "그럼 금요일?", FIRST.minusSeconds(60)),
                        new RecentMessage("U-lee", "좋아요", FIRST.minusSeconds(30))));

        assertThat(bundle.contextMessages())
                .extracting(BundleContextMessage::speaker, BundleContextMessage::text)
                .containsExactly(tuple("C", "그럼 금요일?"), tuple("B", "좋아요"));
        assertThat(bundle.contextMessages().toString()).doesNotContain("U-park").doesNotContain("U-lee");
    }

    private static RoomBundle bundle(List<BundledMessage> messages, List<RecentMessage> context) {
        return new RoomBundle(UUID.randomUUID(), new RoomBundleKey("slack", "C1"), FIRST, messages, context);
    }

    private static BundledMessage message(String id, String author, Instant postedAt) {
        return new BundledMessage(id, author, "말 " + id, postedAt, postedAt, 0.4f, CONNECTION, List.of(CONNECTION));
    }
}
