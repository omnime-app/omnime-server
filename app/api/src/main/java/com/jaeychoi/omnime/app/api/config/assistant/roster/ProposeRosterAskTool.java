package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.QuotedTitle;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.check.Candidate;
import com.jaeychoi.omnime.domain.roster.check.CandidateKind;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 물어보기(2-2절 "24일 오픈 민지한테 물어봐 줘") — 앱의 칸 후보 시트의 ‘물어보기’와 같은 {@link AskRosterMember}. 그날 ‘안 돼요’를 낸 멤버에게만
 * 묻는다 — 그렇지 않은 멤버는 칸에 바로 넣을 수 있다(칸 바꾸기). 할 수 없는 포지션·지난날·근무표에 없는 사람은 앱의 오류 문장 그대로 막힌다. 그
 * 사람에게 알림이 가는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterAskTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_ask";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_ask",
            "For the group leader: ask a member who said 안 돼요 that day whether they can take one shift after all.",
            List.of(
                    ToolParam.text("name", "the member to ask"),
                    ToolParam.text("date", "the day, " + RosterDesk.DAY_FORMAT),
                    ToolParam.text("shift", "the shift name"),
                    ToolParam.optionalText("position", "the position, when the roster has several"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "물어보기 준비 중");

    private final RosterDesk desk;
    private final ViewRosters viewRosters;
    private final CheckRoster check;
    private final AskRosterMember ask;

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
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        LocalDate date = desk.dayOf(context, input.requireText("date"));
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.of(date));
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        UUID me = context.principal().userId();
        try {
            Roster roster = seat.roster();
            // 물어보기는 회원에게만 간다 — 임시 멤버는 물어볼 사람이 없어 이름 맞추기에서 뺀다(서버의 물어보기도 막는다).
            List<RosterMember> working = viewRosters.get(me, roster.id()).members().stream()
                    .filter(member -> !member.left() && !member.guest())
                    .toList();
            Map<UUID, String> names = desk.memberNames(
                    working.stream().map(RosterMember::accountId).toList());
            String said = input.requireText("name");
            RosterDesk.Who who = RosterDesk.who(said, names);
            if (!(who instanceof RosterDesk.One one)) {
                return desk.unclearPerson(context, said, who, names, seat.team().name());
            }
            List<ShiftType> shifts = RosterDesk.shifts(roster.rules(), input.requireText("shift"));
            if (shifts.size() != 1) {
                return RosterDesk.refusal("NO_SUCH_SHIFT", "근무표에 없는 근무 시간대예요.");
            }
            RosterMember member = working.stream()
                    .filter(row -> row.isAccount(one.userId()))
                    .findFirst()
                    .orElseThrow();
            Optional<String> position = RosterDesk.positionOf(
                    roster.rules(), input.text("position").filter(text -> !text.isBlank()), member.positionIds());
            if (roster.rules().hasPositions() && position.isEmpty()) {
                return RosterDesk.refusal("WHICH_POSITION", "어느 포지션인지 말해 주세요.");
            }
            CellCandidates cell =
                    check.candidates(me, roster.id(), date, shifts.getFirst().id(), position.orElse(null));
            Optional<Candidate> found = cell.candidates().stream()
                    .filter(candidate -> candidate.memberId().equals(member.memberId()))
                    .findFirst();
            if (found.isEmpty()) {
                return RosterDesk.refusal("ALREADY_ON_THAT_SHIFT", names.get(one.userId()) + "님은 이미 그 근무에 있어요.");
            }
            if (found.get().kind() != CandidateKind.CANNOT) {
                return RosterDesk.refusal(
                        "ASSIGN_INSTEAD", names.get(one.userId()) + "님은 그날 ‘안 돼요’를 내지 않았어요. 칸에 바로 넣을 수 있어요.");
            }
            if (!found.get().askable()) {
                return RosterDesk.refusal("ROSTER_POSITION_NOT_ALLOWED", "이 멤버는 그 포지션을 할 수 없어요.");
            }
            ObjectNode payload = desk.json()
                    .createObjectNode()
                    .put("roster", roster.id().toString())
                    .put("member", one.userId().toString())
                    .put("date", date.toString())
                    .put("shiftId", shifts.getFirst().id())
                    .put("positionId", position.orElse(null));
            String label = RosterDesk.dayLabel(date) + " "
                    + RosterDesk.cellLabel(roster.rules(), shifts.getFirst().id(), position.orElse(null));
            ObjectNode shown = desk.shown(payload, seat)
                    .put("userId", one.userId().toString())
                    .put("name", names.get(one.userId()))
                    .put("date", date.toString())
                    .put("shiftId", shifts.getFirst().id())
                    .put("positionId", position.orElse(null))
                    .put("label", label);
            ObjectNode open = desk.screen("roster_cell_candidates", roster)
                    .put("date", date.toString())
                    .put("shiftId", shifts.getFirst().id())
                    .put("positionId", position.orElse(null));
            shown.set("open", open);
            shown.set(
                    "edit", open.deepCopy().put("preselectUserId", one.userId().toString()));
            return desk.offer(
                    context,
                    KIND,
                    payload,
                    names.get(one.userId()) + "님에게 " + new QuotedTitle(label).unquotedWithObjectParticle()
                            + " 맡아 줄 수 있는지 물어봐요");
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText() + ";member="
                + payload.path("member").asText() + ";date="
                + payload.path("date").asText() + ";shift="
                + payload.path("shiftId").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        RosterAsk asked = ask.ask(
                userId,
                UUID.fromString(payload.path("roster").asText()),
                new AskRosterMember.NewAsk(
                        UUID.fromString(payload.path("member").asText()),
                        LocalDate.parse(payload.path("date").asText()),
                        payload.path("shiftId").asText(),
                        payload.path("positionId").isNull()
                                ? null
                                : payload.path("positionId").asText()));
        return Optional.of(desk.json()
                .createObjectNode()
                .put("askId", asked.id().toString())
                .put("status", asked.status().name()));
    }
}
