package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/** 요청 하나를 열었을 때 무엇이 돌아오는가. 목록은 개수만 알고 본문은 여기서만 나간다. */
class ListRequestProposalsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final ListRequestProposals detail = new ListRequestProposals(jobs, proposals);

    /** 잡은 첫 건만 가리킨다. 사진 한 장에서 셋이 나왔으면 열었을 때 셋이 보여야 한다. */
    @Test
    void 한_요청에서_나온_제안을_묶음_전체로_돌려준다() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal first = proposals.save(pending(groupId));
        ScheduleProposal second = proposals.save(pending(groupId));
        ScheduleProposal third = proposals.save(pending(groupId));
        UUID jobId = done(first.id());

        assertThat(detail.list(USER_ID, jobId))
                .extracting(ScheduleProposal::id)
                .containsExactlyInAnyOrder(first.id(), second.id(), third.id());
    }

    @Test
    void 한_건짜리_요청은_그_한_건만_돌려준다() {
        ScheduleProposal only = proposals.save(pending(null));
        UUID jobId = done(only.id());

        assertThat(detail.list(USER_ID, jobId)).extracting(ScheduleProposal::id).containsExactly(only.id());
    }

    @Test
    void 일정을_찾지_못한_요청은_빈_목록이다() {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "잡담", List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(job.id(), NOW);
        jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        assertThat(detail.list(USER_ID, job.id())).isEmpty();
    }

    @Test
    void 남의_요청은_열_수_없다() {
        ScheduleProposal only = proposals.save(pending(null));
        UUID jobId = done(only.id());

        assertThatThrownBy(() -> detail.list(UUID.randomUUID(), jobId))
                .isInstanceOf(InterpretationJobNotFoundException.class);
    }

    private UUID done(UUID interpretationId) {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "원문", List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(job.id(), NOW);
        jobs.finishDone(job.id(), interpretationId, NOW);
        return job.id();
    }

    private static ScheduleProposal pending(UUID groupId) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                OffsetDateTime.of(2026, 8, 31, 15, 0, 0, 0, ZoneOffset.UTC),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftRecurrence.NONE,
                null,
                null,
                null);
        return ScheduleProposal.pending(
                USER_ID,
                groupId,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "원문",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }
}
