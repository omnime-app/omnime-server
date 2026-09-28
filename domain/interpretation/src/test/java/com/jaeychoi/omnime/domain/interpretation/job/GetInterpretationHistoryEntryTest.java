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

/**
 * 기록 한 줄을 id 하나로 가져온다.
 *
 * <p><b>목록과 같은 값을 말해야 한다.</b> 두 곳이 다르게 세면 목록에서는 "3건", 상세에서는 "1건"이
 * 되어 사용자가 어느 쪽을 믿어야 할지 알 수 없다.
 */
class GetInterpretationHistoryEntryTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final GetInterpretationHistoryEntry entry = new GetInterpretationHistoryEntry(jobs, proposals);
    private final ListInterpretationHistory history = new ListInterpretationHistory(jobs, proposals);

    /** 상세를 목록 없이 여는 길이다. 제안 카드는 요청 id만 들고 있다. */
    @Test
    void 요청_하나를_id로_가져온다() {
        UUID jobId = enqueueDirect("오늘 밤 11시 점검").id();

        InterpretationHistoryEntry found = entry.get(USER_ID, jobId);

        assertThat(found.request().id()).isEqualTo(jobId);
        assertThat(found.request().messages().getFirst().text()).isEqualTo("오늘 밤 11시 점검");
        assertThat(found.request().inputSource()).isNotBlank();
    }

    /** 잡은 첫 건만 가리킨다. 사진 한 장에서 셋이 나왔으면 상세도 셋이라고 말해야 한다. */
    @Test
    void 제안_개수를_목록과_같은_방법으로_센다() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal first = proposals.save(pending(groupId));
        proposals.save(pending(groupId));
        proposals.save(pending(groupId));
        UUID jobId = enqueueDirect(null).id();
        jobs.claim(jobId, NOW);
        jobs.finishDone(jobId, first.id(), NOW);

        assertThat(entry.get(USER_ID, jobId).scheduleCount()).isEqualTo(3);
        assertThat(entry.get(USER_ID, jobId).scheduleCount())
                .isEqualTo(history.list(USER_ID, null).content().getFirst().scheduleCount());
    }

    @Test
    void 아직_결과가_없으면_개수는_영이다() {
        UUID jobId = enqueueDirect("내일 뭐하지").id();

        assertThat(entry.get(USER_ID, jobId).scheduleCount()).isZero();
    }

    /** 재시도는 요청당 한 번뿐이다. 이미 보낸 요청에 버튼을 또 그리면 눌러도 서버가 막는다. */
    @Test
    void 이미_다시_보낸_요청임을_말한다() {
        UUID jobId = enqueueDirect("사진").id();
        jobs.claim(jobId, NOW);
        jobs.finishFailed(jobId, InterpretationFailureReason.PROVIDER_FAILED, "AiGatewayException: 502", NOW);
        jobs.save(InterpretationJob.retryOf(
                jobs.findByIdAndUserId(jobId, USER_ID).orElseThrow(), "사진", NOW.plusSeconds(1)));

        assertThat(entry.get(USER_ID, jobId).alreadyRetried()).isTrue();
    }

    @Test
    void 처음_보낸_요청은_다시_보낸_적이_없다() {
        UUID jobId = enqueueDirect("사진").id();

        assertThat(entry.get(USER_ID, jobId).alreadyRetried()).isFalse();
    }

    /** 남의 잡이면 존재하지 않는 것과 같게 다룬다 — 있다는 사실조차 알려주지 않는다. */
    @Test
    void 남의_요청은_없는_것과_같다() {
        InterpretationJob mine = jobs.save(InterpretationJob.userSubmitted(
                UUID.randomUUID(),
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "남의 요청", List.of(), List.of(), NOW, null),
                false,
                false));

        assertThatThrownBy(() -> entry.get(USER_ID, mine.id())).isInstanceOf(InterpretationJobNotFoundException.class);
    }

    @Test
    void 없는_요청은_찾지_못한다() {
        assertThatThrownBy(() -> entry.get(USER_ID, UUID.randomUUID()))
                .isInstanceOf(InterpretationJobNotFoundException.class);
    }

    private InterpretationJob enqueueDirect(String text) {
        List<String> keys = text == null ? List.of("uploads/a.jpg") : List.of();
        return jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, keys, List.of(), NOW, null),
                false,
                false));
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
