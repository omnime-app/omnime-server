package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;

/**
 * 요청 하나의 답 — 남긴 제안과, 달력에 물었으면 그 답, 그리고 대화에서 닫으라고 한 대기 카드. <b>셋 중 하나는 있다.</b> 모두 없는
 * 요청은 답이 아니라 빈손이라 {@code NoScheduleFoundException}으로 끝난다.
 *
 * <p>보기만 물은 요청은 제안 없이 답이다 — 맞은 일정이 하나도 없어도("10월 6일은 비어 있어요") 찾아 본 결과이지 찾지 못한 것이
 * 아니다. 보기와 추가·변경을 섞어 말하면 한 턴에 둘 다 든다.
 *
 * <p><b>닫을 카드는 아직 닫지 않은 것이다.</b> "그거 넣지 마"가 앞 턴 번호로 대기 중인 새 일정 카드를 가리키면 해석은 그 카드를
 * 여기 싣기만 하고, 닫는 일(거절 + 어느 턴이 닫았는지 적기)은 요청 id를 아는 잡이 조건부로 한다
 * ({@code RejectScheduleProposal#dismiss}). 그사이 사용자가 카드를 수락·무시했으면 닫지 못하고, 그러면 이 턴이 닫은 것이 아니다 —
 * 그래서 "셋 중 하나"의 판정도 잡이 닫은 뒤에 한 번 더 본다.
 *
 * @param proposals 남긴 제안. 만든 차례다. 보기만 물었거나 닫기만 했으면 비어 있다
 * @param view 달력에 물은 말의 답. 묻지 않았으면 비어 있다
 * @param dismissals 닫으라고 한 대기 중인 새 일정 카드(같은 사람의 것). 가리킨 차례이고 겹치지 않는다. 없으면 비어 있다
 */
public record InterpretationAnswer(
        List<ScheduleProposal> proposals,
        CalendarViewAnswer view,
        List<ScheduleProposal> dismissals,
        /** 에이전트가 한 말 답. 해석 길에는 없다 — 그쪽 문장은 앱이 값으로 만든다. */
        String said) {

    public InterpretationAnswer {
        proposals = List.copyOf(proposals);
        dismissals = List.copyOf(dismissals);
        said = said == null || said.isBlank() ? null : said.strip();
        if (proposals.isEmpty() && view == null && dismissals.isEmpty() && said == null) {
            throw new IllegalArgumentException("an answer carries proposals, a view, cards to dismiss or words");
        }
    }

    public InterpretationAnswer(
            List<ScheduleProposal> proposals, CalendarViewAnswer view, List<ScheduleProposal> dismissals) {
        this(proposals, view, dismissals, null);
    }

    /** 에이전트의 답 — 제안과 말. */
    public static InterpretationAnswer answering(List<ScheduleProposal> proposals, String said) {
        return new InterpretationAnswer(proposals, null, List.of(), said);
    }

    public Optional<String> saidText() {
        return Optional.ofNullable(said);
    }

    /** 제안만 낸 답(분석·일정만 말한 요청). */
    public static InterpretationAnswer proposing(List<ScheduleProposal> proposals) {
        return new InterpretationAnswer(proposals, null, List.of());
    }

    /** 잡이 결과로 가리킬 첫 제안. 보기만 물었거나 닫기만 했으면 비어 있다. */
    public Optional<UUID> firstProposalId() {
        return proposals.stream().findFirst().map(ScheduleProposal::id);
    }

    public Optional<CalendarViewAnswer> viewAnswer() {
        return Optional.ofNullable(view);
    }
}
