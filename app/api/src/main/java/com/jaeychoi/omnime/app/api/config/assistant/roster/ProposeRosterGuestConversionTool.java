package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.QuotedTitle;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.manage.ConvertRosterGuest;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 회원으로 전환(임시 멤버 서버 3, 화면 기획 5-5·7절 "임시 멤버 유진을 김유진으로 바꿔 줘") — 앱의 전환 시트와 같은 {@link ConvertRosterGuest}.
 * 막는 것은 유스케이스의 미리 보기가 같은 규칙으로 먼저 본다 — 모임장만, 근무하는 임시 멤버만, 근무표 마지막 날까지, 계산 중이 아님, 대상은 이
 * 근무표에 없는 모임 멤버. 카드에 오늘 이후·이전 근무 수와 대상 회원의 앞뒤 근무표와 이어 세면 새로 생기는 조건 위반을 싣고, 누르면 그 위반 수를
 * {@code seenViolations}로 보낸다(그사이 바뀌었으면 막힌다). 그 회원에게 알림이 가는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterGuestConversionTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_guest_conversion";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_guest_conversion",
            "For the group leader: turn a temporary member (임시 멤버) into a group member who joined the app — their"
                    + " shifts move to that member.",
            List.of(
                    ToolParam.text("guest", "the temporary member's name"),
                    ToolParam.text("name", "the group member to turn them into"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "회원으로 전환 준비 중");

    private final RosterDesk desk;
    private final ViewRosters viewRosters;
    private final ConvertRosterGuest convert;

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
        UUID me = context.principal().userId();
        try {
            RosterSnapshot snapshot = viewRosters.get(me, roster.id());
            Map<UUID, String> guests = new LinkedHashMap<>();
            snapshot.guests().stream()
                    .filter(guest -> !guest.left())
                    .forEach(guest -> guests.put(guest.memberId(), guest.guestName()));
            String saidGuest = input.requireText("guest");
            RosterDesk.Who guestWho = RosterDesk.who(saidGuest, guests);
            if (!(guestWho instanceof RosterDesk.One guestOne)) {
                return guestWho instanceof RosterDesk.Nobody
                        ? RosterDesk.refusal("NO_SUCH_GUEST", RosterDesk.quoted(saidGuest.strip()) + " 임시 멤버를 찾지 못했어요.")
                        : desk.unclearPerson(
                                context,
                                saidGuest,
                                guestWho,
                                guests,
                                seat.team().name());
            }
            String guestName = guests.get(guestOne.userId());
            // 대상은 이 근무표에 없는 모임 멤버 — 빠진 줄도 이 근무표의 회원 줄이라 뺀다(유스케이스도 막는다).
            RosterTeam team = viewRosters.people(me, roster.teamId());
            List<UUID> outside = team.memberIds().stream()
                    .filter(userId -> snapshot.memberOf(userId).isEmpty())
                    .toList();
            if (outside.isEmpty()) {
                return RosterDesk.refusal(
                        "NO_MEMBER_TO_CONVERT_TO",
                        "이 근무표에 없는 모임 멤버가 없어요. " + RosterDesk.quoted(guestName) + " 님을 모임에 먼저 초대해 주세요.");
            }
            Map<UUID, String> people = desk.memberNames(outside);
            String said = input.requireText("name");
            RosterDesk.Who who = RosterDesk.who(said, people);
            if (!(who instanceof RosterDesk.One one)) {
                if (who instanceof RosterDesk.Several) {
                    return desk.unclearPerson(
                            context, said, who, people, seat.team().name());
                }
                Map<UUID, String> onRoster = desk.memberNames(snapshot.members().stream()
                        .filter(member -> !member.guest())
                        .map(RosterMember::accountId)
                        .toList());
                if (!(RosterDesk.who(said, onRoster) instanceof RosterDesk.Nobody)) {
                    return RosterDesk.refusal(new InvalidRosterException(
                            InvalidRosterException.Reason.ALREADY_ROSTER_MEMBER, "already on this roster"));
                }
                return RosterDesk.refusal(
                        "NO_SUCH_MEMBER",
                        new QuotedTitle(said.strip()).withTopicParticle() + " "
                                + seat.team().name() + "에 없어요.");
            }
            ConvertRosterGuest.Conversion preview = convert.preview(me, roster.id(), guestOne.userId(), one.userId());
            String targetName = people.get(one.userId());
            ObjectNode payload = desk.json()
                    .createObjectNode()
                    .put("roster", roster.id().toString())
                    .put("member", guestOne.userId().toString())
                    .put("target", one.userId().toString())
                    .put("seenViolations", preview.violations().size());
            String question = RosterDesk.quoted(guestName) + " 임시 멤버를 " + RosterDesk.quoted(targetName) + " 님으로 전환할까요?";
            ObjectNode shown = desk.shown(payload, seat)
                    .put("memberId", guestOne.userId().toString())
                    .put("guestName", guestName)
                    .put("userId", one.userId().toString())
                    .put("name", targetName)
                    .put("published", preview.published())
                    .put("upcomingShifts", preview.upcomingShifts())
                    .put("pastShifts", preview.pastShifts())
                    .put("violationCount", preview.violations().size())
                    .put("question", question);
            ArrayNode lines = shown.putArray("lines");
            if (preview.published()) {
                lines.add("오늘 이후 근무 " + preview.upcomingShifts() + "개를 " + RosterDesk.quoted(targetName)
                        + " 님 캘린더에 추가하고 알림을 보내요. 이전 근무 " + preview.pastShifts() + "개는 기록으로 함께 옮겨요.");
            }
            lines.add("전환한 뒤에는 임시 멤버로 되돌릴 수 없어요.");
            if (!preview.violations().isEmpty()) {
                lines.add("이전 근무표와 이어서 세면 " + kindsOf(preview.violations()) + " 위반 "
                        + preview.violations().size() + "건이 생겨요.");
            }
            shown.put("confirmLabel", preview.violations().isEmpty() ? "회원으로 전환" : "조건 무시하고 전환");
            shown.set("open", desk.screen("roster_editor", roster));
            shown.set(
                    "edit",
                    desk.screen("roster_editor", roster)
                            .put("memberId", guestOne.userId().toString())
                            .put("preselectUserId", one.userId().toString()));
            return desk.offer(context, KIND, payload, question);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }

    /** "‘최대 연속 근무일수’", 여럿이면 "‘최대 연속 근무일수’·‘주간 최대 근무일수’" — 앱의 조건 이름 그대로. */
    private static String kindsOf(List<ConditionViolation> violations) {
        Set<String> labels = new LinkedHashSet<>();
        violations.forEach(violation -> labels.add("‘" + RosterDesk.conditionLabel(violation.kind()) + "’"));
        return String.join("·", labels);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText() + ";member="
                + payload.path("member").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        ConvertRosterGuest.Conversion done = convert.convert(
                userId,
                UUID.fromString(payload.path("roster").asText()),
                UUID.fromString(payload.path("member").asText()),
                UUID.fromString(payload.path("target").asText()),
                payload.path("seenViolations").asInt(0));
        RosterMember member = done.guest();
        return Optional.of(desk.json()
                .createObjectNode()
                .put("memberId", member.memberId().toString())
                .put("userId", done.targetUserId().toString())
                .put("upcomingShifts", done.upcomingShifts()));
    }
}
