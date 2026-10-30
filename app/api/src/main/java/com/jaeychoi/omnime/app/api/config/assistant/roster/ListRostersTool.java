package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;

import lombok.RequiredArgsConstructor;

/**
 * 볼 수 있는 근무표 — 앱의 모임 상세 근무표 카드와 같은 목록이다(모임장은 그 모임의 근무표 전부, 멤버는 근무하는 근무표만, 끝난 게시 근무표는
 * 빠진다). 상태와 기간, 내가 모임장인지·근무하는지, 승인할·답할 근무 바꾸기 수를 싣는다.
 */
@RequiredArgsConstructor
public final class ListRostersTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_rosters",
            "List the work rosters (근무표) the user can see: a group leader sees all of the group's rosters, a member"
                    + " only the ones they work on. Each has its state, period and the user's place.",
            List.of(RosterDesk.TEAM),
            "근무표 보는 중");

    private final RosterDesk desk;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ZoneId zone = desk.zoneOf(context);
        List<ToolEntity> found = desk.all(context, input, RosterDesk.Need.ANY).stream()
                .map(seat -> desk.entityOf(seat, fieldsOf(seat, zone)))
                .toList();
        if (found.isEmpty()) {
            return RosterDesk.refusal(RosterDesk.NO_ROSTER, RosterDesk.NO_ROSTER_MESSAGE);
        }
        return ToolOutput.of(found);
    }

    private static Map<String, Object> fieldsOf(RosterDesk.Seat seat, ZoneId zone) {
        RosterCard card = seat.card();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("state", card.state().name());
        fields.put("mode", seat.roster().mode().name());
        fields.put("i_lead", seat.owner());
        fields.put("i_work", seat.working());
        if (card.requestDeadline() != null) {
            fields.put("request_deadline", RosterDesk.when(card.requestDeadline(), zone));
        }
        if (card.pendingSwapApprovals() != null) {
            fields.put("swaps_to_approve", card.pendingSwapApprovals());
        }
        if (card.swapsToAnswer() != null) {
            fields.put("swaps_to_answer", card.swapsToAnswer());
        }
        return fields;
    }
}
