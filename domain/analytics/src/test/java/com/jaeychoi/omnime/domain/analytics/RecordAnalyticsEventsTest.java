package com.jaeychoi.omnime.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>이 유스케이스는 거절하지 않는다.</b> 클라이언트 버퍼는 전송이 실패하면 이유를 가리지 않고 같은
 * 배치를 다시 보내므로, 배치 하나를 물리면 그 배치는 영원히 다시 온다. 쓸 수 없는 이벤트는 그 한 건만
 * 빠져야 한다 — 여기서 못 박는 것이 그것이다.
 */
class RecordAnalyticsEventsTest {

    private static final Instant NOW = Instant.parse("2026-09-05T07:00:00Z");
    private static final UUID USER = UUID.randomUUID();

    private final InMemoryAnalyticsEventRepository events = new InMemoryAnalyticsEventRepository();
    private final RecordAnalyticsEvents recordAnalyticsEvents =
            new RecordAnalyticsEvents(events, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("쓸 수 없는 이벤트는 그 한 건만 빠지고 나머지는 저장된다")
    void dropsOnlyTheUnusableOneAndKeepsTheRest() {
        int saved = recordAnalyticsEvents.record(
                USER,
                Arrays.asList(
                        draft("add_button_expanded", NOW),
                        new AnalyticsEventDraft(null, "no_client_event_id", NOW, "a", UUID.randomUUID(), null, null),
                        new AnalyticsEventDraft(UUID.randomUUID(), "  ", NOW, "a", UUID.randomUUID(), null, null),
                        new AnalyticsEventDraft(UUID.randomUUID(), "no_time", null, "a", UUID.randomUUID(), null, null),
                        draft("proposal_accepted", NOW)));

        assertThat(saved).isEqualTo(2);
        assertThat(events.stored())
                .extracting(AnalyticsEvent::name)
                .containsExactly("add_button_expanded", "proposal_accepted");
    }

    @Test
    @DisplayName("같은 clientEventId가 다시 오면 접힌다")
    void foldsTheSameEventWhenTheBatchIsSentAgain() {
        AnalyticsEventDraft repeated = draft("import_submitted", NOW);

        assertThat(recordAnalyticsEvents.record(USER, List.of(repeated))).isEqualTo(1);
        assertThat(recordAnalyticsEvents.record(USER, List.of(repeated)))
                .as("유실보다 중복을 택한 클라이언트라 같은 배치가 두 번 온다")
                .isZero();
        assertThat(events.stored()).hasSize(1);
    }

    /**
     * 시계가 틀린 기기가 2099년을 보내면 그 이벤트는 어떤 기간 집계에도 잡히지 않는다. 버리지 않는
     * 이유는 그 행동이 실제로 일어났기 때문이다.
     */
    @Test
    @DisplayName("기기 시각이 하루 넘게 앞서 있으면 서버 시각으로 되돌린다")
    void pullsAFutureDeviceClockBackToServerTime() {
        recordAnalyticsEvents.record(USER, List.of(draft("add_button_expanded", NOW.plus(Duration.ofDays(30)))));

        assertThat(events.stored())
                .singleElement()
                .extracting(AnalyticsEvent::occurredAt)
                .isEqualTo(NOW);
    }

    @Test
    @DisplayName("하루 안쪽으로 어긋난 시각은 기기 말을 믿는다")
    void trustsTheDeviceInsideTheSkewTolerance() {
        Instant slightlyAhead = NOW.plus(Duration.ofHours(3));

        recordAnalyticsEvents.record(USER, List.of(draft("add_button_expanded", slightlyAhead)));

        assertThat(events.stored())
                .singleElement()
                .extracting(AnalyticsEvent::occurredAt)
                .isEqualTo(slightlyAhead);
    }

    @Test
    @DisplayName("모르는 이름도 그대로 쌓는다")
    void keepsNamesItDoesNotRecognise() {
        recordAnalyticsEvents.record(USER, List.of(draft("some_event_added_next_release", NOW)));

        assertThat(events.stored())
                .as("이름을 목록으로 거르면 이벤트가 하나 늘 때마다 서버를 배포해야 한다")
                .singleElement()
                .extracting(AnalyticsEvent::name)
                .isEqualTo("some_event_added_next_release");
    }

    @Test
    @DisplayName("빌드 번호와 기기 종류가 없는 옛 빌드의 이벤트도 받고, 칸보다 긴 값은 자른다")
    void acceptsEventsWithoutBuildOrDeviceAndClipsOversizedOnes() {
        recordAnalyticsEvents.record(
                USER,
                List.of(
                        new AnalyticsEventDraft(
                                UUID.randomUUID(),
                                "tab_viewed",
                                NOW,
                                "anonymous-1",
                                UUID.randomUUID(),
                                AnalyticsProps.empty(),
                                new ClientContext("1.0", "26.5.0", "ko_KR", "Asia/Seoul", null, " ")),
                        new AnalyticsEventDraft(
                                UUID.randomUUID(),
                                "tab_viewed",
                                NOW,
                                "anonymous-1",
                                UUID.randomUUID(),
                                AnalyticsProps.empty(),
                                new ClientContext(
                                        "1.0", "26.5.0", "ko_KR", "Asia/Seoul", "9".repeat(40), "p".repeat(40)))));

        assertThat(events.stored())
                .extracting(event -> event.client().appBuild(), event -> event.client()
                        .deviceClass())
                .containsExactly(
                        tuple(null, null),
                        tuple(
                                "9".repeat(ClientContext.MAX_APP_BUILD_LENGTH),
                                "p".repeat(ClientContext.MAX_DEVICE_CLASS_LENGTH)));
    }

    @Test
    @DisplayName("빈 배치는 아무 일도 하지 않는다")
    void doesNothingWithAnEmptyBatch() {
        assertThat(recordAnalyticsEvents.record(USER, List.of())).isZero();
        assertThat(recordAnalyticsEvents.record(USER, null)).isZero();
    }

    private static AnalyticsEventDraft draft(String name, Instant occurredAt) {
        return new AnalyticsEventDraft(
                UUID.randomUUID(),
                name,
                occurredAt,
                "anonymous-1",
                UUID.randomUUID(),
                AnalyticsProps.empty(),
                new ClientContext("1.0", "26.5.0", "ko_KR", "Asia/Seoul", "42", "phone"));
    }
}
