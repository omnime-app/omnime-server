package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

/**
 * 제안이 성립하는 조건. 생성자가 막으므로 반쪽짜리 제안은 존재할 수 없다.
 *
 * <p><b>조건은 조치마다 다르다.</b> 하나로 재면(제목 + 시작 시각) 날짜만 말한 변경과 취소가 전부
 * 버려진다 — 실제로 그래서 "10일 뒤로 미뤄줘"류 입력 넷이 빈손으로 끝났다.
 */
class ScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private static final InterpretationTrace TRACE =
            new InterpretationTrace("prompt-v0", "openai/gpt-4.1-mini", "{\"title\":\"회의\"}");

    @Test
    void rejectsAProposalWithoutATitle() {
        assertThatThrownBy(() -> pendingWith(null, START_AT)).isInstanceOf(NoScheduleFoundException.class);
        assertThatThrownBy(() -> pendingWith("   ", START_AT)).isInstanceOf(NoScheduleFoundException.class);
    }

    @Test
    void rejectsACreateWithoutAStartAt() {
        assertThatThrownBy(() -> pendingWith("회의", null)).isInstanceOf(NoScheduleFoundException.class);
    }

    /** 날짜만 말한 변경은 제안이 된다. 시각은 대상 일정의 것을 그대로 쓴다. */
    @Test
    void acceptsAnUpdateThatOnlyNamesADate() {
        ScheduleProposal proposal = pendingOf(ProposalType.UPDATE, draft(null, LocalDate.of(2026, 9, 13)));

        assertThat(proposal.proposedSchedule().date()).isEqualTo(LocalDate.of(2026, 9, 13));
        assertThat(proposal.proposedSchedule().startAt())
                .as("시각을 지어내지 않는다 — 비어 있는 것이 '그대로 둔다'는 뜻이다")
                .isNull();
    }

    /** 취소는 지우는 조치라 새 시각이 있을 자리가 없다. 대상을 가리킬 이름이면 충분하다. */
    @Test
    void acceptsACancelWithNoNewTime() {
        assertThat(pendingOf(ProposalType.CANCEL, draft(null, null)).type()).isEqualTo(ProposalType.CANCEL);
    }

    /**
     * 아무것도 안 바뀌는 변경은 제안이 되지 못한다. 사유가 {@code TIME_UNRESOLVED}가 아닌 이유는
     * 사용자가 고쳐 말할 것이 다르기 때문이다 — 대상은 이미 말했고 비어 있는 것은 조치뿐이다.
     */
    @Test
    void rejectsAnUpdateThatChangesNothing() {
        assertThatThrownBy(() -> pendingOf(ProposalType.UPDATE, draft(null, null)))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    private static ScheduleProposal pendingWith(String title, OffsetDateTime startAt) {
        return pendingOf(
                ProposalType.CREATE,
                new ScheduleDraft(
                        title, startAt, null, null, null, null, null, null, null, null, null, null, null, null, null));
    }

    private static ScheduleDraft draft(OffsetDateTime startAt, LocalDate newDate) {
        return new ScheduleDraft(
                "회의", startAt, newDate, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private static ScheduleProposal pendingOf(ProposalType type, ScheduleDraft draft) {
        return ScheduleProposal.pending(
                USER_ID, null, type, null, null, null, 0.9, false, "원문", List.of(), draft, TRACE);
    }
}
