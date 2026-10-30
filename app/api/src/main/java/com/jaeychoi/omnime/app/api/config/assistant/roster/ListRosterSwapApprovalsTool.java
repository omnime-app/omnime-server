package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 승인할 근무 바꾸기(2-3절 "근무 바꾸기 승인할 거 있어?") — 모임장만, 앱의 승인 대기 목록과 같은 {@link ViewRosterSwaps#list}
 * ({@code PENDING_APPROVAL}). 줄마다 지금 게시본으로 다시 센 조건 결과를 싣는다 — 조건을 지키는 것과 어기는 것을 코드가 가른다.
 */
@RequiredArgsConstructor
public final class ListRosterSwapApprovalsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_roster_swap_approvals",
            "Shift swaps waiting for the group leader's approval on a published roster, each with whether it keeps"
                    + " the rules.",
            List.of(RosterDesk.ROSTER, RosterDesk.TEAM),
            "승인할 근무 바꾸기 보는 중");

    private final RosterDesk desk;
    private final ViewRosterSwaps swaps;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 근무 도구는 남의 닉네임·하고 싶은 말·근무 바꾸기의 말·모임장이 지은 이름을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        UUID me = context.principal().userId();
        List<SwapView> waiting;
        try {
            waiting = swaps.list(me, seat.roster().id(), Set.of(SwapStatus.PENDING_APPROVAL));
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        if (waiting.isEmpty()) {
            return ToolOutput.note("swaps_to_approve", 0);
        }
        Map<UUID, String> people = desk.memberNames(waiting.stream()
                .flatMap(view -> RosterDesk.peopleOf(view).stream())
                .distinct()
                .toList());
        return ToolOutput.of(waiting.stream()
                .map(view -> desk.swapEntity(view, people, desk.zoneOf(context), Map.of()))
                .toList());
    }
}
