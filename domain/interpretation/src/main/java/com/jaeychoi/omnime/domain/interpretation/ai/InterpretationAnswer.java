package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;

/**
 * 요청 하나의 답 — 남긴 제안과, 달력에 물었으면 그 답. <b>둘 중 하나는 있다.</b> 둘 다 없는 요청은 답이 아니라 빈손이라
 * {@code NoScheduleFoundException}으로 끝난다.
 *
 * <p>보기만 물은 요청은 제안 없이 답이다 — 맞은 일정이 하나도 없어도("10월 6일은 비어 있어요") 찾아 본 결과이지 찾지 못한 것이
 * 아니다. 보기와 추가·변경을 섞어 말하면 한 턴에 둘 다 든다.
 *
 * @param proposals 남긴 제안. 만든 차례다. 보기만 물었으면 비어 있다
 * @param view 달력에 물은 말의 답. 묻지 않았으면 비어 있다
 */
public record InterpretationAnswer(List<ScheduleProposal> proposals, CalendarViewAnswer view) {

    public InterpretationAnswer {
        proposals = List.copyOf(proposals);
        if (proposals.isEmpty() && view == null) {
            throw new IllegalArgumentException("an answer carries proposals or a view");
        }
    }

    /** 제안만 낸 답(하위 작업 나누기·분석·일정만 말한 요청). */
    public static InterpretationAnswer proposing(List<ScheduleProposal> proposals) {
        return new InterpretationAnswer(proposals, null);
    }

    /** 잡이 결과로 가리킬 첫 제안. 보기만 물었으면 비어 있다. */
    public Optional<UUID> firstProposalId() {
        return proposals.stream().findFirst().map(ScheduleProposal::id);
    }

    public Optional<CalendarViewAnswer> viewAnswer() {
        return Optional.ofNullable(view);
    }
}
