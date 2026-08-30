package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;

/**
 * 워커가 잡 하나를 처리하는 규칙을 고정한다 — 선점이 중복 처리를 막는 것, 일정이 없는 입력이
 * 재시도되지 않는 것, 실패가 한도에서 멈추는 것. 셋 다 큐가 아니라 여기서 서야 워커를 여러 대로
 * 늘려도 같은 보장이 유지된다.
 */
class RunInterpretationJobTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final int MAX_ATTEMPTS = 3;

    private static final String SCHEDULE_JSON =
            """
            {"title":"회의","startAt":"2026-09-01T15:00:00+09:00","allDay":false,"confidence":0.9}
            """;
    private static final String NOTHING_JSON =
            """
            {"title":null,"startAt":null,"confidence":0.1}
            """;

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final List<InterpretationEvent> published = new ArrayList<>();
    private final List<List<String>> resolved = new ArrayList<>();

    @Test
    void interpretsAClaimedJobAndMarksItDone() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(SCHEDULE_JSON).run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.interpretationId()).isNotNull();
        assertThat(finished.attempts()).isEqualTo(1);
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(
                        InterpretationEventType.INTERPRETATION_COMPLETED, InterpretationEventType.PROPOSAL_CREATED);
    }

    /** 큐가 같은 잡을 두 번 줘도, 워커가 여러 대여도 해석은 한 번만 일어나야 한다. */
    @Test
    void runsAJobOnlyOnceWhenItIsDeliveredTwice() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = runner(SCHEDULE_JSON);

        runner.run(job.id());
        runner.run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().attempts())
                .as("두 번째 전달은 선점에 실패해 아무 일도 하지 않는다")
                .isEqualTo(1);
        assertThat(published).hasSize(2);
    }

    /** 잡담 메시지는 실패가 아니다. 다시 돌려도 같은 답이 나오므로 재시도하지 않는다. */
    @Test
    void doesNotRetryAnInputThatHasNoSchedule() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");

        runner(NOTHING_JSON).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(queue.enqueued()).isEmpty();
    }

    @Test
    void putsAFailedJobBackOnTheQueueUntilTheAttemptLimit() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = failingRunner();

        runner.run(job.id());

        InterpretationJob retried = jobs.findById(job.id()).orElseThrow();
        assertThat(retried.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(retried.lastError()).contains("openrouter is down");
        assertThat(queue.enqueued()).containsExactly(job.id());
    }

    @Test
    void stopsRetryingAtTheAttemptLimitAndFailsTheJob() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = failingRunner();

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            runner.run(job.id());
        }

        InterpretationJob failed = jobs.findById(job.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(failed.attempts()).isEqualTo(MAX_ATTEMPTS);
        assertThat(queue.enqueued()).as("한도에 닿으면 더 싣지 않는다").hasSize(MAX_ATTEMPTS - 1);
    }

    /** 저장한 것은 객체 키이고, 만료되는 읽기 주소는 실행 시점에 발급한다. */
    @Test
    void resolvesImageUrlsWhenTheJobRunsRatherThanWhenItIsQueued() {
        InterpretationJob job = jobs.save(InterpretationJob.direct(USER_ID, null, List.of("me/a.png"), NOW));

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(resolved).containsExactly(List.of("me/a.png"));
    }

    private InterpretationJob pendingJob(String text) {
        return jobs.save(InterpretationJob.direct(USER_ID, text, List.of(), NOW));
    }

    private RunInterpretationJob runner(String aiResponse) {
        return runner(request -> new AiResponse(aiResponse, "openai/gpt-4.1-mini"));
    }

    private RunInterpretationJob failingRunner() {
        return runner(request -> {
            throw new IllegalStateException("openrouter is down");
        });
    }

    private RunInterpretationJob runner(AiGateway aiGateway) {
        ConfirmedScheduleCreator schedules = (proposal, categoryId) -> UUID.randomUUID();
        ScheduleInterpretationService interpretation = new ScheduleInterpretationService(
                aiGateway,
                new InMemoryScheduleProposals(),
                (userId, source, confidence) -> new ProposalReview(false, true),
                schedules,
                userId -> ZoneId.of("Asia/Seoul"),
                Clock.fixed(NOW, ZoneOffset.UTC));
        return new RunInterpretationJob(
                jobs,
                queue,
                objectKeys -> {
                    resolved.add(List.copyOf(objectKeys));
                    return objectKeys.stream()
                            .map(key -> URI.create("https://signed.example/" + key))
                            .toList();
                },
                interpretation,
                published::add,
                MAX_ATTEMPTS,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
