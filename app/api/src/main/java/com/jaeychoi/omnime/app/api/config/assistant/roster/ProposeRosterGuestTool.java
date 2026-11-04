package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.GuestInput;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 임시 멤버 추가(임시 멤버 서버 3, 화면 기획 7절 "유진을 임시 멤버로 넣어 줘") — 앱의 ‘임시 멤버 만들기’와 같은 {@link
 * EditRosterMembers#addGuest}. 막는 것은 앱과 같고 이 코드가 먼저 본다 — 모임장만, 만드는 중·대안 고르기·다듬기·게시 뒤 편집(신청을 받는
 * 동안은 안 된다), 이름 1~20자이고 이 근무표의 임시 멤버끼리 겹치지 않음, 주간 최대 근무일수 0~7, 근무표 상한(회원 멤버와 함께 센다). 포지션을
 * 말하지 않으면 모든 포지션이다. 근무표가 바뀌는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterGuestTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_guest";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_guest",
            "For the group leader: add a temporary member (임시 멤버) to a roster — someone who does not use the app,"
                    + " known only by name on this roster.",
            List.of(
                    ToolParam.text("name", "the temporary member's name"),
                    ToolParam.texts("positions", "positions they can do, as the user said; none means all"),
                    ToolParam.optionalInteger("weekly_max", "주간 최대 근무일수, when the user said one"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "임시 멤버 추가 준비 중");

    private final RosterDesk desk;
    private final ViewRosters viewRosters;
    private final EditRosterMembers members;
    private final RosterLimits limits;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 근무 도구는 남의 닉네임·모임장이 지은 이름을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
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
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        Roster roster = seat.roster();
        try {
            requireChangeable(roster);
            String name = RosterMember.guestNameOf(input.requireText("name"));
            Integer weeklyMax = input.integer("weekly_max").map(Long::intValue).orElse(null);
            if (weeklyMax != null && (weeklyMax < 0 || weeklyMax > RosterMember.MAX_WEEKLY_DAYS)) {
                throw new InvalidRosterException(Reason.INVALID_WEEKLY_MAX, "weekly max out of range");
            }
            RosterSnapshot snapshot = viewRosters.get(context.principal().userId(), roster.id());
            boolean taken = snapshot.guests().stream()
                    .filter(guest -> !guest.left())
                    .anyMatch(guest -> guest.guestName().equals(name));
            if (taken) {
                throw new InvalidRosterException(
                        Reason.DUPLICATE_GUEST_NAME, "a guest with this name is on the roster");
            }
            long working =
                    snapshot.members().stream().filter(member -> !member.left()).count();
            if (working + 1 > limits.maxMembers()) {
                throw new InvalidRosterException(Reason.MEMBER_LIMIT, "member limit", limits.maxMembers());
            }
            List<Position> positions = new ArrayList<>();
            for (String said : input.texts("positions")) {
                List<Position> found = RosterDesk.positions(roster.rules(), said);
                if (found.size() != 1) {
                    throw new InvalidRosterException(Reason.UNKNOWN_POSITION, "unknown position");
                }
                if (!positions.contains(found.getFirst())) {
                    positions.add(found.getFirst());
                }
            }
            if (positions.isEmpty()) {
                positions.addAll(roster.rules().positions());
            }
            ObjectNode payload = desk.json()
                    .createObjectNode()
                    .put("roster", roster.id().toString())
                    .put("name", name)
                    .put("weeklyMaxDays", weeklyMax);
            ArrayNode ids = payload.putArray("positionIds");
            positions.forEach(position -> ids.add(position.id()));
            ObjectNode shown = desk.shown(payload, seat).put("name", name).put("weeklyMaxDays", weeklyMax);
            ArrayNode names = shown.putArray("positions");
            positions.forEach(position -> names.add(position.name()));
            shown.set("open", desk.screen("roster_editor", roster));
            shown.set("edit", desk.screen("roster_editor", roster).put("guestName", name));
            return desk.offer(
                    context, KIND, payload, "‘" + roster.title() + "’에 임시 멤버 " + RosterDesk.quoted(name) + " 추가");
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }

    /** 멤버 편집과 같은 상태 — 신청을 받는 동안은 바꾸지 않는다. */
    private static void requireChangeable(Roster roster) {
        if (roster.status() == RosterStatus.REQUESTING) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
        }
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText() + ";guest="
                + payload.path("name").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        List<String> positions = new ArrayList<>();
        payload.path("positionIds").forEach(id -> positions.add(id.asText()));
        RosterMember guest = members.addGuest(
                userId,
                UUID.fromString(payload.path("roster").asText()),
                new GuestInput(
                        payload.path("name").asText(),
                        positions,
                        payload.hasNonNull("weeklyMaxDays")
                                ? payload.get("weeklyMaxDays").asInt()
                                : null));
        return Optional.of(desk.json()
                .createObjectNode()
                .put("memberId", guest.memberId().toString())
                .put("name", guest.guestName()));
    }
}
