package com.jaeychoi.omnime.domain.interpretation.conversation;

import java.time.Instant;
import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.DismissedProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewReply;

/**
 * AI 대화의 한 턴 — 사용자가 보낸 요청 하나({@link InterpretationJob#inConversation})와 그 답. <b>대화 표는 따로 없다</b>: 요청이
 * 곧 턴이고, 답은 그 요청이 낳은 제안과 달력에 물은 말의 답, 그 요청이 닫은 대기 카드, 끝난 모습(상태·빈손의 이유)이다.
 *
 * <p>답의 문장("3개를 찾았어요")은 여기 없다. 서버는 값만 주고 문구는 앱이 만든다 — 톤과 길이는 화면이 안다.
 *
 * @param proposals 이 요청이 낳은 제안 전부. 상태는 가리지 않는다 — 수락·거절한 것도 대화에 남은 답이다
 * @param resetsAt 한도가 다시 차는 때. <b>붙잡힌 턴에만</b> 있고, 보관함 목록이 주는 값과 같다
 * @param view 달력에 물은 말의 답을 지금 모습으로 그린 것. 묻지 않은 턴에는 없다
 * @param dismissed 이 요청이 "그거 넣지 마"로 닫은 앞 턴의 대기 카드. 닫은 카드는 제 턴에 거절된 모습으로 그대로 남는다. 없으면 비어
 *     있다
 * @param continued 이 요청을 이어 찾은 요청이 있다(사진 이어 찾기 — 실패로 끝난 이어 찾기는 세지 않는다)
 */
public record AiConversationTurn(
        InterpretationJob request,
        List<ScheduleProposal> proposals,
        Instant resetsAt,
        CalendarViewReply view,
        List<DismissedProposal> dismissed,
        boolean continued) {

    public AiConversationTurn {
        proposals = List.copyOf(proposals);
        dismissed = List.copyOf(dismissed);
        if ((resetsAt != null) != (request.status() == InterpretationJobStatus.HELD)) {
            throw new IllegalArgumentException("resetsAt belongs to a held turn only: " + request.status());
        }
    }

    /**
     * 답이 찾은 것이 내민 것보다 많았는지. 상한을 넘은 입력이라는 표시는 묶음 전체의 성질이라 제안마다 같은 값이 들어 있다
     * ({@link ScheduleProposal#truncated}). 제안이 없으면 거짓이다.
     */
    public boolean truncated() {
        return proposals.stream().anyMatch(ScheduleProposal::truncated);
    }

    /**
     * [남은 일정 찾기]를 그릴지 — 사진에서 다 만들지 못한 기준이 있고, 정상으로 끝났고({@code DONE}), 아직 아무 요청도 이 턴을 이어 찾지 않았다.
     * 지난 턴이어도 남는다(기획 Q2 ①). 서버가 받을 때 같은 것을 다시 본다.
     */
    public boolean canContinue() {
        return request.continueAfter() != null
                && request.status() == InterpretationJobStatus.DONE
                && !request.objectKeys().isEmpty()
                && !continued;
    }
}
