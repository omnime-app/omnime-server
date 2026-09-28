package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
import com.jaeychoi.omnime.support.common.CursorPage;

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
        jobs.finishNoSchedule(jobId, InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        List<InterpretationHistoryEntry> found = history.list(USER_ID, null).content();

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().request().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(found.getFirst().scheduleCount()).isZero();
    }

    @Test
    void 직접_넣은_요청은_실패해도_기록에_남는다() {
        UUID jobId = enqueueDirect("사진", NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishFailed(jobId, InterpretationFailureReason.PROVIDER_FAILED, "AiGatewayException: 502", NOW);

        assertThat(history.list(USER_ID, null).content()).hasSize(1);
    }

    @Test
    void 메신저에서_읽은_잡담은_기록에_오르지_않는다() {
        UUID jobId = enqueueFromMessenger("slack", "ㅋㅋㅋ", NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishNoSchedule(jobId, InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        assertThat(history.list(USER_ID, null).content()).isEmpty();
    }

    @Test
    void 메신저에서_일정을_찾은_요청은_기록에_오른다() {
        UUID jobId = enqueueFromMessenger("slack", "오늘 밤 11시 점검", NOW).id();
        ScheduleProposal proposal = proposals.save(pending(null));
        jobs.claim(jobId, NOW);
        jobs.finishDone(jobId, proposal.id(), NOW);

        List<InterpretationHistoryEntry> found = history.list(USER_ID, null).content();

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().request().inputSource()).isEqualTo("slack");
        assertThat(found.getFirst().scheduleCount()).isEqualTo(1);
    }

    /** 잡은 첫 건만 가리킨다. 사진 한 장에서 셋이 나왔으면 개수도 셋이어야 한다. */
    @Test
    void 한_요청에서_나온_제안은_묶음_전체가_함께_보인다() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal first = proposals.save(pending(groupId));
        ScheduleProposal second = proposals.save(pending(groupId));
        ScheduleProposal third = proposals.save(pending(groupId));
        UUID jobId = enqueueDirect(null, NOW).id();
        jobs.claim(jobId, NOW);
        jobs.finishDone(jobId, first.id(), NOW);

        List<InterpretationHistoryEntry> found = history.list(USER_ID, null).content();

        assertThat(found.getFirst().scheduleCount()).isEqualTo(3);
    }

    @Test
    void 기록은_최신순이고_두_출처가_시간으로_섞인다() {
        UUID older = enqueueDirect("직접 넣은 것", NOW.minusSeconds(60)).id();
        UUID newer = enqueueFromMessenger("webex", "회의 3시", NOW).id();
        ScheduleProposal proposal = proposals.save(pending(null));
        jobs.claim(newer, NOW);
        jobs.finishDone(newer, proposal.id(), NOW);

        assertThat(history.list(USER_ID, null).content())
                .extracting(entry -> entry.request().id())
                .containsExactly(newer, older);
    }

    @Test
    void 다른_사용자의_요청은_보이지_않는다() {
        jobs.save(InterpretationJob.userSubmitted(
                UUID.randomUUID(),
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "남의 요청", List.of(), List.of(), NOW),
                false,
                false));

        assertThat(history.list(USER_ID, null).content()).isEmpty();
    }

    @Test
    void 한_페이지는_열_건이고_커서로_다음을_잇는다() {
        for (int i = 0; i < 25; i++) {
            enqueueDirect("요청 " + i, NOW.plusSeconds(i));
        }

        CursorPage<InterpretationHistoryEntry> first = history.list(USER_ID, null);
        CursorPage<InterpretationHistoryEntry> second = history.list(USER_ID, first.nextCursor());
        CursorPage<InterpretationHistoryEntry> third = history.list(USER_ID, second.nextCursor());

        assertThat(first.content()).hasSize(ListInterpretationHistory.PAGE_SIZE);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.content()).hasSize(ListInterpretationHistory.PAGE_SIZE);
        assertThat(third.content()).hasSize(5);
        assertThat(third.hasNext()).isFalse();
        assertThat(third.nextCursor()).isNull();
    }

    /** 경계에서 무엇이 중복되거나 빠지면 사용자는 같은 요청을 두 번 보거나 영영 못 본다. */
    @Test
    void 페이지가_겹치거나_빠지지_않는다() {
        for (int i = 0; i < 25; i++) {
            enqueueDirect("요청 " + i, NOW.plusSeconds(i));
        }

        List<UUID> seen = new ArrayList<>();
        String cursor = null;
        do {
            CursorPage<InterpretationHistoryEntry> page = history.list(USER_ID, cursor);
            page.content().forEach(entry -> seen.add(entry.request().id()));
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(seen).hasSize(25).doesNotHaveDuplicates();
    }

    @Test
    void 마지막_페이지에는_다음_커서가_없다() {
        enqueueDirect("한 건뿐", NOW);

        CursorPage<InterpretationHistoryEntry> page = history.list(USER_ID, null);

        assertThat(page.hasNext()).isFalse();
        assertThat(page.nextCursor()).isNull();
    }

    private InterpretationJob enqueueDirect(String text, Instant at) {
        List<String> keys = text == null ? List.of("uploads/a.jpg") : List.of();
        return jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, keys, List.of(), at),
                false,
                false));
    }

    private InterpretationJob enqueueFromMessenger(String providerKey, String text, Instant at) {
        return jobs.save(InterpretationJob.fromReceivedMessage(USER_ID, providerKey, text, UUID.randomUUID(), at));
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
