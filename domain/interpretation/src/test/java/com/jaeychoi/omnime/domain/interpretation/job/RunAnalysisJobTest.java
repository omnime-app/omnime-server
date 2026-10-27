package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzeSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.split.ScheduleAnalysisReader;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;

/**
 * 워커가 분석 잡을 처리하는 자리. 분석할 일정이 그사이 지워졌으면 <b>모델을 부르지 않고</b> 빈손으로 끝낸다 — 재시도하지 않고,
 * 끝났다는 사건은 나간다(화면이 "분석 중"에 멈추지 않게).
 */
class RunAnalysisJobTest {

    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final List<InterpretationEvent> published = new ArrayList<>();
    private final List<AiRequest> asked = new ArrayList<>();

    @Test
    void finishesWithoutCallingTheModelWhenTheScheduleIsGone() {
        InterpretationJob job = jobs.save(InterpretationJob.analysis(USER_ID, UUID.randomUUID(), "메모", NOW));

        runner().run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(finished.failureReason()).isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE);
        assertThat(asked).as("사라진 일정으로 모델을 부르지 않는다").isEmpty();
        assertThat(queue.enqueued()).as("다시 돌려도 같은 답이다").isEmpty();
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(InterpretationEventType.INTERPRETATION_COMPLETED);
    }

    private RunInterpretationJob runner() {
        AnalyzeSchedule analyze = new AnalyzeSchedule(
                (userId, scheduleId) -> Optional.empty(),
                new ScheduleAnalysisReader(
                        request -> {
                            asked.add(request);
                            throw new AssertionError("부르지 않는다");
                        },
                        3,
                        10),
                null,
                userId -> ZoneId.of("Asia/Seoul"));
        return new RunInterpretationJob(
                jobs,
                queue,
                (userId, objectKeys) -> List.of(),
                null,
                published::add,
                new SupersedeRetriedProposals(
                        jobs, new com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals()),
                3,
                Clock.fixed(NOW, ZoneOffset.UTC),
                analyze,
                new PromoteWaitingBundle(jobs, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC)),
                new com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews(),
                // 분석 잡은 대화 요청이 아니라 앞 턴을 그리지 않고, 닫을 카드도, 방 묶음도 없다.
                null,
                null,
                null,
                null,
                RoomNameLookup.NONE,
                RecommendProposalCategories.NONE,
                AvailableTeams.NONE,
                AssistantTurns.NONE,
                JobAnswers.NONE);
    }
}
