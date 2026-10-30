package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;

import lombok.RequiredArgsConstructor;

/**
 * 볼 수 있는 근무표 — 앱의 모임 상세 근무표 카드와 같은 목록이다(모임장은 그 모임의 근무표 전부, 멤버는 근무하는 근무표만). 상태와 기간, 내가
 * 모임장인지·근무하는지, 승인할·답할 근무 바꾸기 수를 싣는다. 기간이 끝난 게시 근무표는 기간({@code from}~{@code to})을 말했을 때 그 기간에 걸친
 * 것만 싣고(상태 {@code FINISHED}), 말하지 않으면 수만 센다 — 앱 카드 목록과 같다.
 */
@RequiredArgsConstructor
public final class ListRostersTool implements AgentTool {
    /** 말한 기간에 걸친 근무표가 없다. */
    static final String NO_ROSTER_IN_PERIOD = "NO_ROSTER_IN_THAT_PERIOD";

    static final String NO_ROSTER_IN_PERIOD_MESSAGE = "그 기간의 근무표를 찾지 못했어요.";

    private static final ToolSpec SPEC = new ToolSpec(
            "list_rosters",
            "List the work rosters (근무표) the user can see: a group leader sees all of the group's rosters, a member"
                    + " only the ones they work on. Each has its state, period and the user's place.",
            List.of(
                    RosterDesk.TEAM,
                    ToolParam.optionalText("from", "first day, YYYY-MM-DD, to include finished rosters in a period"),
                    ToolParam.optionalText("to", "last day, YYYY-MM-DD")),
            "근무표 보는 중");

    private final RosterDesk desk;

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
        ZoneId zone = desk.zoneOf(context);
        Optional<LocalDate> from = RosterDesk.optionalDate(input, "from");
        Optional<LocalDate> to = RosterDesk.optionalDate(input, "to").or(() -> from);
        List<RosterDesk.Seat> seats = desk.all(context, input, RosterDesk.Need.ANY);
        List<RosterDesk.Seat> shown = seats.stream()
                .filter(seat -> from.isEmpty()
                        ? !seat.finished()
                        : !seat.roster().endDate().isBefore(from.get())
                                && !seat.roster().startDate().isAfter(to.get()))
                .toList();
        if (seats.isEmpty()) {
            return RosterDesk.refusal(RosterDesk.NO_ROSTER, RosterDesk.NO_ROSTER_MESSAGE);
        }
        if (shown.isEmpty() && from.isPresent()) {
            return RosterDesk.refusal(NO_ROSTER_IN_PERIOD, NO_ROSTER_IN_PERIOD_MESSAGE);
        }
        List<ToolEntity> found = shown.stream()
                .map(seat -> desk.entityOf(seat, fieldsOf(seat, zone)))
                .toList();
        long finished = seats.stream().filter(RosterDesk.Seat::finished).count();
        if (from.isEmpty() && finished > 0) {
            return new ToolOutput(
                    found, Map.of("finished_rosters", finished, "finished_hint", "pass from/to to list them"));
        }
        return ToolOutput.of(found);
    }

    private static Map<String, Object> fieldsOf(RosterDesk.Seat seat, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (seat.finished()) {
            fields.put("state", "FINISHED");
            fields.put("i_lead", seat.owner());
            fields.put("i_work", seat.working());
            return fields;
        }
        RosterCard card = seat.card();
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
