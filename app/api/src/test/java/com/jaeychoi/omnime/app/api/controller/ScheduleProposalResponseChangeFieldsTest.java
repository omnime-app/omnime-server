package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 변경 제안의 새 칸(분 이동·새 제목·종류)은 그 칸을 그릴 줄 안다고 밝힌 앱의 요청에서 나온 제안에만 싣는다. 해석이 이미
 * 빼지만 응답에서 한 번 더 가린다 — 옛 앱에 실려 나가면 "바뀌는 것 없음" 카드가 된다.
 */
class ScheduleProposalResponseChangeFieldsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID REQUEST_ID = UUID.randomUUID();
    private static final UUID EXERCISE = UUID.randomUUID();

    private final ScheduleProposal proposal = ScheduleProposal.pending(
            USER_ID,
            null,
            ProposalType.UPDATE,
            List.of(UUID.randomUUID()),
            List.of(),
            ProposalReviewReason.AUTOMATION_MODE,
            0.9,
            false,
            "치과 스케일링으로 바꾸고 30분 뒤로, 강남으로",
            List.of(),
            new ScheduleDraft(
                    "치과", null, null, null, null, null, null, "강남", null, EXERCISE, null, null, null, null, null, 30,
                    "스케일링", null),
            InterpretationTrace.unknown());

    @Test
    void aNewAppsRequestCarriesTheNewFields() {
        ScheduleProposalResponse.ProposedScheduleResponse shown =
                responseFor(new ProposalRequestState(REQUEST_ID, true, true));

        assertThat(shown.timeShiftMinutes()).isEqualTo(30);
        assertThat(shown.newTitle()).isEqualTo("스케일링");
        assertThat(shown.newCategoryId()).isEqualTo(EXERCISE);
    }

    @Test
    void anOldAppsRequestLeavesTheNewFieldsOutButKeepsTheRest() {
        ScheduleProposalResponse.ProposedScheduleResponse shown =
                responseFor(new ProposalRequestState(REQUEST_ID, true, false));

        assertThat(shown.timeShiftMinutes()).isNull();
        assertThat(shown.newTitle()).isNull();
        assertThat(shown.newCategoryId()).isNull();
        assertThat(shown.location()).isEqualTo("강남");
        assertThat(shown.title()).isEqualTo("치과");
    }

    @Test
    void aProposalWithoutAKnownRequestIsTreatedAsAnOldApps() {
        assertThat(responseFor(null).timeShiftMinutes()).isNull();
    }

    private ScheduleProposalResponse.ProposedScheduleResponse responseFor(ProposalRequestState request) {
        return ScheduleProposalResponse.from(proposal, List.of(), Targets.NONE, request)
                .proposedSchedule();
    }
}
