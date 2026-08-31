package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/** 기록에 무엇이 오르고 무엇이 걸러지는지. 이 규칙 하나가 이 유스케이스의 전부다. */
class ListInterpretationHistoryTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final ListInterpretationHistory history = new ListInterpretationHistory(jobs, proposals);

    @Test
    void 사용자가_직접_넣은_요청은_일정을_찾지_못했어도_기록에_남는다() {
        UUID jobId = enqueueDirect("내일 뭐하지", NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishNoSchedule(jobId, NOW);

        List<InterpretationHistoryEntry> found = history.list(USER_ID);

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().request().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(found.getFirst().proposals()).isEmpty();
    }

    @Test
    void 직접_넣은_요청은_실패해도_기록에_남는다() {
        UUID jobId = enqueueDirect("사진", NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishFailed(jobId, "AiGatewayException: 502", NOW);

        assertThat(history.list(USER_ID)).hasSize(1);
    }

    @Test
    void 메신저에서_읽은_잡담은_기록에_오르지_않는다() {
        UUID jobId = enqueueFromMessenger("slack", "ㅋㅋㅋ", NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishNoSchedule(jobId, NOW);

        assertThat(history.list(USER_ID)).isEmpty();
    }

    @Test
    void 메신저에서_일정을_찾은_요청은_기록에_오른다() {
        UUID jobId = enqueueFromMessenger("slack", "오늘 밤 11시 점검", NOW).id();
        ScheduleProposal proposal = proposals.save(pending(null));
        jobs.claim(jobId, NOW);
        jobs.finishDone(jobId, proposal.id(), NOW);

        List<InterpretationHistoryEntry> found = history.list(USER_ID);

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().request().inputSource()).isEqualTo("slack");
        assertThat(found.getFirst().proposals())
                .extracting(ScheduleProposal::id)
                .containsExactly(proposal.id());
    }

    /** 잡은 첫 건만 가리킨다. 사진 한 장에서 다섯이 나왔으면 기록에도 다섯이 보여야 한다. */
    @Test
    void 한_요청에서_나온_제안은_묶음_전체가_함께_보인다() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal first = proposals.save(pending(groupId));
        ScheduleProposal second = proposals.save(pending(groupId));
        ScheduleProposal third = proposals.save(pending(groupId));
        UUID jobId = enqueueDirect(null, NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishDone(jobId, first.id(), NOW);

        List<InterpretationHistoryEntry> found = history.list(USER_ID);

        assertThat(found.getFirst().proposals())
                .extracting(ScheduleProposal::id)
                .containsExactlyInAnyOrder(first.id(), second.id(), third.id());
    }

    @Test
    void 기록은_최신순이고_두_출처가_시간으로_섞인다() {
        UUID older = enqueueDirect("직접 넣은 것", NOW.minusSeconds(60)).id();
        UUID newer = enqueueFromMessenger("webex", "회의 3시", NOW).id();
        ScheduleProposal proposal = proposals.save(pending(null));
        jobs.claim(newer, NOW);
        jobs.finishDone(newer, proposal.id(), NOW);

        assertThat(history.list(USER_ID))
                .extracting(entry -> entry.request().id())
                .containsExactly(newer, older);
    }

    @Test
    void 다른_사용자의_요청은_보이지_않는다() {
        jobs.save(InterpretationJob.direct(UUID.randomUUID(), "남의 요청", List.of(), NOW));

        assertThat(history.list(USER_ID)).isEmpty();
    }

    private InterpretationJob enqueueDirect(String text, Instant at) {
        List<String> keys = text == null ? List.of("uploads/a.jpg") : List.of();
        return jobs.save(InterpretationJob.direct(USER_ID, text, keys, at));
    }

    private InterpretationJob enqueueFromMessenger(String providerKey, String text, Instant at) {
        return jobs.save(InterpretationJob.fromReceivedMessage(USER_ID, providerKey, text, UUID.randomUUID(), at));
    }

    private static ScheduleProposal pending(UUID groupId) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                OffsetDateTime.of(2026, 8, 31, 15, 0, 0, 0, ZoneOffset.UTC),
                null,
                false,
                null,
                null,
                null,
                DraftRecurrence.NONE,
                null);
        return ScheduleProposal.pending(
                USER_ID,
                groupId,
                ProposalType.CREATE,
                0.9,
                false,
                "원문",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }
}
