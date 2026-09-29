package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.support.common.QuotaPeriod;

/**
 * <b>보관함은 스스로 풀리지 않는다.</b> 달이 바뀌어도 자동으로 돌지 않고 무엇을 되살릴지는 사용자가
 * 고른다. 그 결정을 하려면 고를 수 있게 됐다는 것부터 알아야 하는데, 알려 주지 않으면 그 순간은 앱을
 * 우연히 여는 날까지 오지 않는다.
 *
 * <p>여기서 못 박는 것은 <b>누구에게 언제 알릴 수 있는가</b>이고, 실제 발송은 하지 않는다.
 */
class ResumableHeldRequestsTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = seoul(2026, 10, 2);
    private static final Instant PERIOD_STARTS_AT = seoul(2026, 10, 1);

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    /** 한도가 새로 시작돼 자리가 생긴 사람. 알려야 하는 유일한 경우다. */
    @Test
    @DisplayName("보관함이 있고 한도도 남았으면 알릴 대상이다")
    void listsWhoeverHasSomethingHeldAndRoomToSendIt() {
        UUID userId = UUID.randomUUID();
        hold(userId, 3);

        assertThat(heldRequests(10).resumable(50))
                .singleElement()
                .isEqualTo(new ResumableHeldRequests(userId, PERIOD_STARTS_AT, 3));
    }

    /**
     * 한도를 막 다 쓴 그 순간에 "이제 보낼 수 있어요"가 울리면 안내가 아니라 조롱이다.
     */
    @Test
    @DisplayName("한도가 남지 않았으면 알리지 않는다")
    void staysQuietWhileTheUserIsStillOutOfQuota() {
        hold(UUID.randomUUID(), 2);

        assertThat(heldRequests(0).resumable(50)).isEmpty();
    }

    @Test
    @DisplayName("보관함이 비어 있으면 알릴 것이 없다")
    void staysQuietWhenNothingIsWaiting() {
        assertThat(heldRequests(10).resumable(50)).isEmpty();
    }

    /** 알림은 사람에게 한 통이다. 붙잡힌 요청마다 울리면 안내가 아니라 소음이 된다. */
    @Test
    @DisplayName("한 사람은 보관함에 몇 건이 있든 한 줄로 나온다")
    void foldsEveryHeldRequestOfOnePersonIntoOneRow() {
        UUID userId = UUID.randomUUID();
        hold(userId, 7);

        assertThat(heldRequests(10).resumable(50))
                .singleElement()
                .extracting(ResumableHeldRequests::heldCount)
                .isEqualTo(7L);
    }

    @Test
    @DisplayName("훑는 수는 주어진 한도에서 끊는다")
    void stopsAtTheGivenLimitSoOneSweepDoesNotWalkEveryone() {
        hold(UUID.randomUUID(), 1);
        hold(UUID.randomUUID(), 1);
        hold(UUID.randomUUID(), 1);

        assertThat(heldRequests(10).resumable(2)).hasSize(2);
    }

    /**
     * 이 값이 발송 원장의 키가 된다. 구간이 넘어가기 전에는 몇 번을 훑어도 두 번째 알림이 나가지
     * 않고, 넘어가면 새 키가 되어 다시 한 번 나간다.
     */
    @Test
    @DisplayName("한도 구간의 시작 시각을 함께 준다")
    void carriesThePeriodStartSoTheNoticeGoesOncePerReset() {
        UUID userId = UUID.randomUUID();
        hold(userId, 1);

        assertThat(heldRequests(10).resumable(50))
                .singleElement()
                .extracting(ResumableHeldRequests::periodStartsAt)
                .isEqualTo(PERIOD_STARTS_AT);
    }

    /** 상한이 0인 접수로 쌓는다. 보내는 족족 붙잡히므로 보관함을 만드는 가장 짧은 길이다. */
    private void hold(UUID userId, int count) {
        EnqueueInterpretation enqueue = new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota(0),
                new InterpretationTextLimit(anyone -> 100_000),
                Clock.fixed(NOW, ZoneOffset.UTC));
        for (int index = 0; index < count; index++) {
            InterpretationJob job = enqueue.enqueueUserSubmitted(
                    userId,
                    InterpretationEntryPoint.DIRECT,
                    null,
                    "보류 " + index,
                    java.util.List.of(),
                    java.util.List.of(),
                    false,
                    false);
            assertThat(job.status()).isEqualTo(InterpretationJobStatus.HELD);
        }
    }

    private HeldInterpretations heldRequests(int monthlyLimit) {
        return new HeldInterpretations(
                jobs, quota(monthlyLimit), queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private InterpretationQuota quota(int monthlyLimit) {
        return new InterpretationQuota(
                jobs, userId -> new QuotaPeriod(PERIOD_STARTS_AT, seoul(2026, 11, 1)), monthlyLimit);
    }

    private static Instant seoul(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(SEOUL).toInstant();
    }
}
