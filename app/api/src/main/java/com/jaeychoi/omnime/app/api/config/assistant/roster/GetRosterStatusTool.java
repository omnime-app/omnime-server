package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.util.LinkedHashMap;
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
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 상태(2-2절 "경고 몇 개야?", "12월 근무표 상태 어때?") — 모임장만, 앱의 다듬기 경고({@link CheckRoster#warnings})·신청 현황·승인 대기와 같은
 * 값으로. 경고 수는 게시 확인 창의 "규칙을 어긴 칸이 N개"와 같은 수다(허용되지 않은 것).
 */
@RequiredArgsConstructor
public final class GetRosterStatusTool implements AgentTool {
    /** 모델에게 보이는 부족·어김 줄 수. 수는 다 센다. */
    static final int MAX_LINES = 10;

    private static final ToolSpec SPEC = new ToolSpec(
            "get_roster_status",
            "A roster's state for its group leader: what step it is at, warnings (short shifts and broken rules), request"
                    + " progress and swaps waiting for approval.",
            List.of(RosterDesk.ROSTER, RosterDesk.TEAM),
            "근무표 상태 보는 중");

    private final RosterDesk desk;
    private final ViewRosters viewRosters;
    private final CheckRoster check;
    private final ViewRosterRequests requests;
    private final ViewRosterSwaps swaps;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        UUID me = context.principal().userId();
        try {
            RosterSnapshot snapshot = viewRosters.get(me, seat.roster().id());
            RosterCheck warnings = check.warnings(me, seat.roster().id());
            Roster roster = snapshot.roster();
            List<UUID> working = snapshot.members().stream()
                    .filter(member -> !member.left())
                    .map(RosterMember::userId)
                    .toList();
            Map<UUID, String> names = desk.memberNames(working);
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("state", seat.card().state().name());
            fields.put("mode", roster.mode().name());
            fields.put("members", working.size());
            fields.put("open_warnings", warnings.openWarnings());
            fields.put("short_shifts", warnings.shortages().size());
            fields.put(
                    "shortages",
                    warnings.shortages().stream()
                            .limit(MAX_LINES)
                            .map(shortage -> Map.of(
                                    "day", RosterDesk.dayLabel(shortage.date()),
                                    "shift",
                                            RosterDesk.cellLabel(
                                                    roster.rules(), shortage.shiftId(), shortage.positionId()),
                                    "needed", shortage.required(),
                                    "assigned", shortage.assigned()))
                            .toList());
            fields.put(
                    "broken_rules",
                    warnings.violations().stream()
                            .limit(MAX_LINES)
                            .map(violation -> desk.violation(violation, names))
                            .toList());
            if (roster.mode() == RosterMode.REQUESTS && roster.requestDeadline() != null) {
                RequestStatus status = requests.status(me, roster.id());
                fields.put("request_deadline", RosterDesk.when(roster.requestDeadline(), desk.zoneOf(context)));
                fields.put("requests_open", status.open());
                fields.put(
                        "requests_sent",
                        status.submittedCount() + "/" + status.members().size());
            }
            if (roster.isPublished()) {
                fields.put(
                        "swaps_to_approve",
                        swaps.list(me, roster.id(), Set.of(SwapStatus.PENDING_APPROVAL))
                                .size());
            }
            return ToolOutput.of(List.of(desk.entityOf(seat, fields)));
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }
}
