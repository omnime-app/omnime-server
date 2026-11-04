package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.Shortage;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.view.MyRosterSummary;
import com.jaeychoi.omnime.domain.roster.view.RosterCardState;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 상태와 근무 현황(2-2절 "경고 몇 개야?", "12월 근무표 상태 어때?", "이번 달 근무 상황 보여 줘", "누가 제일 많이 일해?", "주말 근무 고르게
 * 됐어?") — 바로 답한다. 모임장에게는 멤버별 근무일수·주말·야간 횟수(많은 차례, 최대−최소 차이와 가장 많은 사람까지 코드가 센다), 부족한 칸·규칙
 * 위반 수, 답을 기다리는 근무 바꾸기·물어보기 수, 진행 중이면 그 단계(신청 N/M·계산 중·다듬는 중)를 준다. 근무하는 멤버가 물으면 자기 수만 준다 —
 * 남의 근무 수는 모임장만 본다.
 *
 * <p>세는 근거는 앱과 같다 — 게시된 근무표는 게시본({@link ViewPublishedRoster#table}), 게시 전은 다듬는 표({@link ViewRosters#get})이고 경고는 그
 * 표의 {@link CheckRoster#warningsOf}다. 경고 수는 게시 확인 창의 "규칙을 어긴 칸이 N개"와 같다. 기간을 말하면 그 기간에 걸친 근무표(끝난
 * 것까지)마다 그 기간의 칸만 센다.
 *
 * <p>앱에는 근무 현황 조각({@code roster_overview})을 근무표마다 하나 남긴다 — 표와 [근무표 열기]({@code open}). 보는 일이라 기다리지 않고 끝난
 * 것으로 남긴다(누를 것이 없다).
 */
@RequiredArgsConstructor
public final class GetRosterStatusTool implements AgentTool {
    /** 모델에게 보이는 부족·어김 줄 수. 수는 다 센다. */
    static final int MAX_LINES = 10;

    /** 한 번에 남기는 근무 현황 조각 수 — 기간이 근무표 여럿에 걸칠 때. */
    static final int MAX_ROSTERS = 3;

    private static final ToolSpec SPEC = new ToolSpec(
            "get_roster_status",
            "A roster's state and work overview: per member work days, weekend and night shifts (leader only; a member"
                    + " gets their own), short shifts, broken rules, request progress, swaps and asks waiting. Give a"
                    + " period for a month (이번 달, 지난달); the app shows an overview card.",
            List.of(
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM,
                    RosterPeriod.PARAM,
                    ToolParam.optionalText("from", "first day, YYYY-MM-DD"),
                    ToolParam.optionalText("to", "last day, YYYY-MM-DD")),
            "근무 현황 보는 중");

    private final RosterDesk desk;
    private final ViewRosters viewRosters;
    private final CheckRoster check;
    private final ViewRosterRequests requests;
    private final ViewRosterSwaps swaps;
    private final ViewPublishedRoster published;
    private final AskRosterMember asks;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    // 남의 글은 모임장이 보는 멤버별 줄의 닉네임뿐이다(TurnTaint) — 근무하는 멤버가 보는 자기 수는 자기 것이다.

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<RosterPeriod> period =
                RosterPeriod.of(input, context, LocalDate.now(desk.clock().withZone(desk.zoneOf(context))));
        Optional<LocalDate> from = period.map(RosterPeriod::from).or(() -> RosterDesk.optionalDate(input, "from"));
        Optional<LocalDate> to = period.map(RosterPeriod::to)
                .or(() -> RosterDesk.optionalDate(input, "to"))
                .or(() -> from);
        if (from.isPresent() && to.get().isBefore(from.get())) {
            throw ToolRejectedException.invalidInput("to is before from");
        }
        List<RosterDesk.Seat> seats = List.of();
        Optional<LocalDate> countFrom = from;
        Optional<LocalDate> countTo = to;
        if (from.isPresent()) {
            seats = desk.all(context, input, RosterDesk.Need.STATUS).stream()
                    .filter(seat -> !seat.roster().endDate().isBefore(from.get())
                            && !seat.roster().startDate().isAfter(to.get()))
                    .sorted(Comparator.comparing(seat -> seat.roster().startDate()))
                    .limit(MAX_ROSTERS)
                    .toList();
            if (seats.isEmpty() && !RosterPeriod.notStatedIn(context.turnText())) {
                return RosterDesk.refusal(
                        ListRostersTool.NO_ROSTER_IN_PERIOD, ListRostersTool.NO_ROSTER_IN_PERIOD_MESSAGE);
            }
            if (seats.isEmpty()) {
                // 사람이 말하지 않은 기간이었다 — 지금 근무표로 본다(그 근무표 전체).
                countFrom = Optional.empty();
                countTo = Optional.empty();
            }
        }
        if (seats.isEmpty()) {
            RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.STATUS, Optional.empty());
            if (lookup instanceof RosterDesk.Stop stop) {
                return stop.output();
            }
            seats = List.of(((RosterDesk.Found) lookup).seat());
        }
        List<ToolEntity> found = new ArrayList<>();
        List<String> others = new ArrayList<>();
        try {
            for (RosterDesk.Seat seat : seats) {
                LocalDate start = countFrom
                        .filter(day -> day.isAfter(seat.roster().startDate()))
                        .orElse(seat.roster().startDate());
                LocalDate end = countTo.filter(day -> day.isBefore(seat.roster().endDate()))
                        .orElse(seat.roster().endDate());
                found.add(
                        seat.owner()
                                ? ownerView(context, seat, start, end, others)
                                : memberView(context, seat, start, end));
            }
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        return new ToolOutput(found, Map.of("shown_to_user", "an overview card per roster under your answer"))
                .withOthersText(context, others);
    }

    // ---- 모임장 ----

    /** @param others 모델에게 가는 남의 닉네임을 더한다 */
    private ToolEntity ownerView(
            ToolContext context, RosterDesk.Seat seat, LocalDate start, LocalDate end, List<String> others) {
        UUID me = context.principal().userId();
        Roster roster = seat.roster();
        RosterSnapshot table =
                roster.isPublished() ? published.table(me, roster.id()).snapshot() : viewRosters.get(me, roster.id());
        RosterCheck warnings = check.warningsOf(table);
        List<RosterMember> working =
                table.members().stream().filter(member -> !member.left()).toList();
        Map<UUID, String> names =
                desk.memberNames(working.stream().map(RosterMember::accountId).toList());
        names.forEach((userId, name) -> {
            if (!userId.equals(me)) {
                others.add(name);
            }
        });
        List<Count> counts = countsOf(table, working, start, end);
        List<Shortage> shortages = warnings.shortages().stream()
                .filter(shortage -> within(shortage.date(), start, end))
                .toList();
        List<ConditionViolation> violations = warnings.violations().stream()
                .filter(violation -> !violation.waived())
                .filter(violation -> violation.dates().stream().anyMatch(day -> within(day, start, end)))
                .toList();

        Map<String, Object> fields = new LinkedHashMap<>();
        String state = stateOf(seat);
        fields.put("state", state);
        fields.put("mode", roster.mode().name());
        fields.put("counted", RosterDesk.period(start, end));
        fields.put(
                "members",
                counts.stream()
                        .map(count -> Map.of(
                                "name", names.getOrDefault(count.userId(), ""),
                                "work_days", count.workDays(),
                                "weekend_days", count.weekendDays(),
                                "night_shifts", count.nightShifts()))
                        .toList());
        if (!counts.isEmpty()) {
            int most = counts.getFirst().workDays();
            fields.put(
                    "most_work_days",
                    counts.stream()
                            .filter(count -> count.workDays() == most && most > 0)
                            .map(count -> names.getOrDefault(count.userId(), ""))
                            .toList());
            fields.put("work_days_gap", most - counts.getLast().workDays());
            fields.put(
                    "weekend_days_gap",
                    counts.stream().mapToInt(Count::weekendDays).max().orElse(0)
                            - counts.stream().mapToInt(Count::weekendDays).min().orElse(0));
        }
        fields.put("short_shifts", shortages.size());
        fields.put("broken_rules", violations.size());
        fields.put(
                "short_shift_lines",
                shortages.stream()
                        .limit(MAX_LINES)
                        .map(shortage -> RosterDesk.dayLabel(shortage.date()) + " "
                                + RosterDesk.cellLabel(roster.rules(), shortage.shiftId(), shortage.positionId()) + " "
                                + (shortage.required() - shortage.assigned()) + "명 부족")
                        .toList());
        fields.put(
                "broken_rule_lines",
                violations.stream()
                        .limit(MAX_LINES)
                        .map(violation -> desk.violation(violation, table.accounts(), names))
                        .toList());
        fields.put("open_warnings", warnings.openWarnings());
        Waiting waiting = waitingOf(me, roster);
        if (roster.isPublished()) {
            fields.put("swaps_to_approve", waiting.toApprove());
            fields.put("swaps_waiting_for_answer", waiting.toAnswer());
        }
        fields.put("asks_waiting", waiting.asks());
        RequestStatus status = null;
        if (roster.mode() == RosterMode.REQUESTS
                && roster.requestDeadline() != null
                && roster.status() == RosterStatus.REQUESTING) {
            status = requests.status(me, roster.id());
            fields.put("request_deadline", RosterDesk.when(roster.requestDeadline(), desk.zoneOf(context)));
            fields.put(
                    "requests_sent",
                    status.submittedCount() + "/" + status.members().size());
        }

        ObjectNode payload = desk.json().createObjectNode();
        ObjectNode shown = desk.shown(payload, seat)
                .put("state", state)
                .put("counted", RosterDesk.period(start, end))
                .put("from", start.toString())
                .put("to", end.toString())
                .put("mine", false);
        ArrayNode rows = shown.putArray("members");
        counts.forEach(count -> rows.addObject()
                .put("userId", count.userId().toString())
                .put("name", names.getOrDefault(count.userId(), ""))
                .put("workDays", count.workDays())
                .put("weekendDays", count.weekendDays())
                .put("nightShifts", count.nightShifts()));
        shown.put("shortShifts", shortages.size())
                .put("brokenRules", violations.size())
                .put("openWarnings", warnings.openWarnings())
                .put("asksWaiting", waiting.asks());
        if (roster.isPublished()) {
            shown.put("swapsToApprove", waiting.toApprove()).put("swapsWaitingForAnswer", waiting.toAnswer());
        }
        if (status != null) {
            shown.putObject("requests")
                    .put("sent", status.submittedCount())
                    .put("members", status.members().size())
                    .put("deadline", roster.requestDeadline().toString());
        }
        shown.set("open", openOf(seat));
        shown.putNull("edit");
        leave(context, payload, roster.title() + " 근무 현황");
        return desk.entityOf(seat, fields);
    }

    // ---- 근무하는 멤버 ----

    private ToolEntity memberView(ToolContext context, RosterDesk.Seat seat, LocalDate start, LocalDate end) {
        UUID me = context.principal().userId();
        MyRosterSummary mine = published.mine(me, seat.roster().id());
        Count count = countOf(me, mine.cells(), seat.roster(), start, end);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("only_yours", "a member sees only their own counts; the leader sees everyone's");
        fields.put("counted", RosterDesk.period(start, end));
        fields.put("work_days", count.workDays());
        fields.put("weekend_days", count.weekendDays());
        fields.put("night_shifts", count.nightShifts());
        fields.put("team_average_weekend_days_whole_roster", mine.teamAverageWeekendDays());
        if (seat.finished()) {
            fields.put("finished", true);
        }
        ObjectNode payload = desk.json().createObjectNode();
        ObjectNode shown = desk.shown(payload, seat)
                .put("state", stateOf(seat))
                .put("counted", RosterDesk.period(start, end))
                .put("from", start.toString())
                .put("to", end.toString())
                .put("mine", true);
        shown.putObject("myCounts")
                .put("workDays", count.workDays())
                .put("weekendDays", count.weekendDays())
                .put("nightShifts", count.nightShifts())
                .put("teamAverageWeekendDays", mine.teamAverageWeekendDays());
        shown.set("open", desk.screen("roster_table", seat.roster()));
        shown.putNull("edit");
        leave(context, payload, seat.roster().title() + " 내 근무 현황");
        return desk.entityOf(seat, fields);
    }

    // ---- 세기 ----

    /** 한 사람의 그 기간 근무 — 근무한 날, 그중 토·일인 날, 야간 근무 수. */
    /** @param userId 이 멤버의 회원 번호 — 이름을 찾는다 */
    record Count(UUID userId, int workDays, int weekendDays, int nightShifts) {}

    /** 근무할 멤버마다 — 근무일수 많은 차례(같으면 주말 많은 차례). 칸은 근무 멤버 번호로 가른다. */
    static List<Count> countsOf(RosterSnapshot table, List<RosterMember> working, LocalDate start, LocalDate end) {
        return working.stream()
                .map(member -> countOf(
                        member.accountId(),
                        table.assignments().stream()
                                .filter(cell -> cell.memberId().equals(member.memberId()))
                                .toList(),
                        table.roster(),
                        start,
                        end))
                .sorted(Comparator.comparingInt(Count::workDays)
                        .thenComparingInt(Count::weekendDays)
                        .reversed())
                .toList();
    }

    static Count countOf(UUID userId, List<RosterAssignment> cells, Roster roster, LocalDate start, LocalDate end) {
        Set<LocalDate> days = new HashSet<>();
        int weekend = 0;
        int nights = 0;
        for (RosterAssignment cell : cells) {
            if (!within(cell.date(), start, end)) {
                continue;
            }
            if (days.add(cell.date())
                    && (cell.date().getDayOfWeek() == DayOfWeek.SATURDAY
                            || cell.date().getDayOfWeek() == DayOfWeek.SUNDAY)) {
                weekend++;
            }
            if (roster.rules().shift(cell.shiftId()).night()) {
                nights++;
            }
        }
        return new Count(userId, days.size(), weekend, nights);
    }

    private static boolean within(LocalDate day, LocalDate start, LocalDate end) {
        return !day.isBefore(start) && !day.isAfter(end);
    }

    /** 답을 기다리는 것 — 승인 대기·수락 대기 근무 바꾸기와 대기 중인 물어보기. */
    private record Waiting(int toApprove, int toAnswer, int asks) {}

    private Waiting waitingOf(UUID me, Roster roster) {
        int toApprove = 0;
        int toAnswer = 0;
        if (roster.isPublished()) {
            toApprove = swaps.list(me, roster.id(), Set.of(SwapStatus.PENDING_APPROVAL))
                    .size();
            toAnswer = swaps.list(me, roster.id(), Set.of(SwapStatus.PENDING_ACCEPT))
                    .size();
        }
        int waitingAsks = (int) asks.list(me, roster.id()).stream()
                .filter(ask -> ask.status() == AskStatus.PENDING)
                .count();
        return new Waiting(toApprove, toAnswer, waitingAsks);
    }

    /** 카드 상태 — 끝난 게시 근무표는 앱 목록에 없어 {@code FINISHED}. */
    private static String stateOf(RosterDesk.Seat seat) {
        return seat.finished() ? "FINISHED" : seat.card().state().name();
    }

    /** [근무표 열기] — 지금 단계의 화면. 게시된 것은 전체 표, 신청 받는 중은 신청 현황, 대안 고르기는 대안, 그 밖은 다듬기. */
    private ObjectNode openOf(RosterDesk.Seat seat) {
        Roster roster = seat.roster();
        if (roster.isPublished()) {
            return desk.screen("roster_table", roster);
        }
        RosterCardState state = seat.card().state();
        return switch (state) {
            case REQUESTING -> desk.screen("roster_request_status", roster);
            case CHOOSING, SOLVING, SOLVE_FAILED -> desk.screen("roster_candidates", roster);
            default -> desk.screen("roster_editor", roster);
        };
    }

    /** 근무 현황 조각을 끝난 것으로 남긴다 — 보는 일이라 누를 것이 없다. */
    private void leave(ToolContext context, ObjectNode payload, String summary) {
        PendingAction card = desk.actions().apply(context, OverviewCards.KIND, payload, summary, summary);
        context.trail().produced(AssistantKinds.ACTION, card.id());
    }

    /**
     * 근무 현황 조각({@code roster_overview}) — 보기만 하는 조각이다. 남길 때 끝난 것(DONE)으로 남고 실행할 것이 없다. 앱은 표와 [근무표
     * 열기]({@code shown.open})를 그린다.
     */
    public static final class OverviewCards implements ActionHandler {
        public static final String KIND = "roster_overview";

        @Override
        public String kind() {
            return KIND;
        }

        @Override
        public Optional<String> targetOf(JsonNode payload) {
            return Optional.empty();
        }

        @Override
        public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
            return Optional.empty();
        }
    }
}
