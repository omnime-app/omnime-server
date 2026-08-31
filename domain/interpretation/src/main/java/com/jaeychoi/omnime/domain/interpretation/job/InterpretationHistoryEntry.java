package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 기록 한 줄 — AI에 보낸 요청 하나와 그것이 낳은 제안들.
 *
 * <p>단위가 제안이 아니라 <b>요청</b>인 이유는, 사용자가 되짚고 싶은 것이 "무엇을 넣었더니 AI가
 * 무엇이라 답했는가"이기 때문이다. 제안을 단위로 하면 일정을 찾지 못한 요청이 기록에서 통째로
 * 사라져, 사용자가 분명히 보낸 것이 아무 자취도 남기지 않는다.
 *
 * <p>{@code proposals}는 비어 있을 수 있다. 일정을 찾지 못했거나({@code NO_SCHEDULE}), 실패했거나
 * ({@code FAILED}), 아직 처리 중인 요청이다. 사진 한 장에서 다섯 건이 나온 요청에서는 다섯 건이
 * 모두 들어 있다 — 잡이 가리키는 것은 그중 첫 건뿐이지만, 사용자가 본 것은 다섯 건이다.
 */
public record InterpretationHistoryEntry(InterpretationJob request, List<ScheduleProposal> proposals) {

    public InterpretationHistoryEntry {
        proposals = proposals == null ? List.of() : List.copyOf(proposals);
    }
}
