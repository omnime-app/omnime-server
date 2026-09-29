package com.jaeychoi.omnime.domain.interpretation.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;

/**
 * 지금의 대화가 어디서 시작하는지 — 오늘 0시(사용자 시간대)부터이고, 자정 앞의 턴이 다음 턴과 한 시간 안이면 그 턴까지 늘린다. 어제
 * 0시보다 앞으로는 가지 않는다. 시각은 모두 서울 시각이다(UTC와 아홉 시간 어긋난다). 오늘은 9월 28일이다.
 */
class ConversationWindowTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Duration GAP = Duration.ofHours(1);

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();

    @Test
    void startsAtMidnightInTheUsersTimezoneWhenNothingCameBefore() {
        send("2026-09-28T09:00");

        assertThat(startAt("2026-09-28T12:00")).isEqualTo(seoul("2026-09-28T00:00"));
    }

    /** 23:50과 00:05의 말은 한 대화다 — 00:05에 봐도, 00:30에 봐도. */
    @Test
    void keepsTheTurnJustBeforeMidnightWithTheTurnJustAfter() {
        send("2026-09-27T23:50");
        send("2026-09-28T00:05");

        assertThat(startAt("2026-09-28T00:05")).isEqualTo(seoul("2026-09-27T23:50"));
        assertThat(startAt("2026-09-28T00:30")).isEqualTo(seoul("2026-09-27T23:50"));
    }

    /** 오늘 아직 보낸 말이 없으면 지금에서 잰다 — 00:10에 열면 20분 전의 23:50이 아직 지금의 대화다. */
    @Test
    void measuresFromNowWhenNothingWasSentToday() {
        send("2026-09-27T23:50");

        assertThat(startAt("2026-09-28T00:10")).isEqualTo(seoul("2026-09-27T23:50"));
    }

    /** 밤 10시의 말은 00:10에 열면 두 시간이 넘게 지났다 — 다른 대화다. */
    @Test
    void leavesAnEarlierChatBehindWhenTheGapIsAnHourOrMore() {
        send("2026-09-27T22:00");

        assertThat(startAt("2026-09-28T00:10")).isEqualTo(seoul("2026-09-28T00:00"));
    }

    /**
     * 사슬을 따라간다 — 22:40·23:30·00:20은 서로 한 시간 안(50분)이라 셋이 한 대화다. 22:00·23:30·00:20이면 앞의 간격이 90분이라
     * 22:00은 빠진다.
     */
    @Test
    void followsAChainOfTurnsEachWithinTheGap() {
        send("2026-09-27T22:40");
        send("2026-09-27T23:30");
        send("2026-09-28T00:20");

        assertThat(startAt("2026-09-28T00:30")).isEqualTo(seoul("2026-09-27T22:40"));
    }

    /** 21:00과 23:30 사이가 끊긴다 — 23:30부터다. */
    @Test
    void stopsAtTheFirstGapOfAnHourOrMore() {
        send("2026-09-27T21:00");
        send("2026-09-27T23:30");
        send("2026-09-28T00:20");

        assertThat(startAt("2026-09-28T00:30")).isEqualTo(seoul("2026-09-27T23:30"));
    }

    /** 간격이 꼭 한 시간이면 이어지지 않는다. */
    @Test
    void treatsAGapOfExactlyAnHourAsANewConversation() {
        send("2026-09-27T23:20");
        send("2026-09-28T00:20");

        assertThat(startAt("2026-09-28T00:30")).isEqualTo(seoul("2026-09-28T00:00"));
    }

    /** 밤새 30분마다 이어진 사슬이라도 어제 0시보다 앞으로는 가지 않는다. */
    @Test
    void neverReachesBeforeMidnightOfTheDayBefore() {
        for (LocalDateTime at = LocalDateTime.parse("2026-09-26T22:00");
                !at.isAfter(LocalDateTime.parse("2026-09-28T00:00"));
                at = at.plusMinutes(30)) {
            send(at.toString());
        }

        assertThat(startAt("2026-09-28T00:10")).isEqualTo(seoul("2026-09-27T00:00"));
    }

    /** 대화 턴이 아닌 요청(공유하기)은 다리가 되지 않는다. */
    @Test
    void bridgesOnlyThroughConversationTurns() {
        send("2026-09-27T22:00");
        jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.SHARE,
                new InterpretationMessage(null, "공유", List.of(), List.of(), seoul("2026-09-27T23:30"), null),
                false,
                false));

        assertThat(startAt("2026-09-28T00:10")).isEqualTo(seoul("2026-09-28T00:00"));
    }

    private Instant startAt(String seoulNow) {
        return new ConversationWindow(jobs, userId -> SEOUL, Clock.fixed(seoul(seoulNow), ZoneOffset.UTC), GAP)
                .startOf(USER_ID);
    }

    private void send(String seoulTime) {
        jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "말", List.of(), List.of(), seoul(seoulTime), null),
                false,
                false));
    }

    private static Instant seoul(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(SEOUL).toInstant();
    }
}
