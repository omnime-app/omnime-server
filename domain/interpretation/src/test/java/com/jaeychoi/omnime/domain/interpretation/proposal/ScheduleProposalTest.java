package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 제목과 시작 시각은 제안이 성립하는 조건이다. 생성자가 막으므로 반쪽짜리 제안은 존재할 수 없다. */
class ScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    @Test
    void rejectsAProposalWithoutATitle() {
        assertThatThrownBy(() -> pendingWith(null, START_AT)).isInstanceOf(NoScheduleFoundException.class);
        assertThatThrownBy(() -> pendingWith("   ", START_AT)).isInstanceOf(NoScheduleFoundException.class);
    }

    @Test
    void rejectsAProposalWithoutAStartAt() {
        assertThatThrownBy(() -> pendingWith("회의", null)).isInstanceOf(NoScheduleFoundException.class);
    }

    private static ScheduleProposal pendingWith(String title, OffsetDateTime startAt) {
        ScheduleDraft draft = new ScheduleDraft(title, startAt, null, false, null, null, null, null, null);
        return ScheduleProposal.pending(USER_ID, ProposalType.CREATE, 0.9, "prompt-v0", "원문", draft);
    }
}
