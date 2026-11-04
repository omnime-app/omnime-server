package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Member;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Step;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.GuestInput;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 확인 카드(기획 7-2절 5단계, {@code roster_confirm}) — "‘카페 기본’ 근무 규칙으로 12월 근무표를 만들까요? · 멤버 5명 · 신청 받기 · 11월
 * 24일 18시 마감". 남에게 닿는 일이라 늘 카드다. <b>꼭 정할 것이 다 차기 전엔 낼 수 없다</b>({@link RosterSessionDesk#missing}).
 *
 * <p>카드를 내기 전에 앱의 2장과 같은 사전 점검을 센다 — 만들기와 같은 검사를 지난 저장하지 않은 근무표({@link CreateRoster#preview})로. 모자라면
 * 카드 대신 숫자와 함께 "이대로는 만들 수 없어요"를 돌려주고 세션을 근무할 멤버 단계로 되돌린다. 누를 때 같은 점검을 다시 한다(그사이 멤버가 떠났을 수
 * 있다) — 모자라면 앱과 같은 409 {@code ROSTER_PRECHECK_FAILED}이고 세션이 같은 단계로 돌아간다.
 *
 * <p>누르면 앱과 같은 유스케이스를 누른 사람으로 한 트랜잭션에 부른다 — 만들기({@link CreateRoster}) 뒤 신청 받기면 신청 열기({@link
 * RosterRequestWindow#open}, 멤버에게 알림), 직접 배정이면 다듬기 시작({@link StartRosterEditing})이고 결과에 "배정 표를 열까요?"와 그 화면을
 * 싣는다. 하나라도 막히면 아무것도 남지 않는다. 만들면 세션은 끝난다.
 */
@RequiredArgsConstructor
public final class RosterConfirmTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_confirm";

    /** 만들기와 다음 단계(신청 열기·다듬기 시작)를 한 트랜잭션에. */
    @FunctionalInterface
    public interface InOneTransaction {
        Roster run(Supplier<Roster> work);
    }

    private static final ToolSpec SPEC = new ToolSpec(
            "roster_confirm",
            "Make the confirm card that creates the roster from the session. Only when the session says call_next"
                    + " roster_confirm; the server checks again.",
            List.of(),
            "근무표 확인 카드 준비 중");

    private final RosterSessionDesk sessions;
    private final CreateRoster create;
    private final CheckRoster check;
    private final RosterRequestWindow window;
    private final StartRosterEditing start;
    private final InOneTransaction transaction;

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
        if (sessions.current(context).isEmpty()) {
            return RosterDesk.refusal(RosterSessionDesk.NO_SESSION, RosterSessionDesk.NO_SESSION_MESSAGE);
        }
        RosterSessionDesk.Opened opened = sessions.open(context, input, false);
        if (opened instanceof RosterSessionDesk.Stopped stopped) {
            return stopped.output();
        }
        RosterSession session = ((RosterSessionDesk.Ready) opened).session();
        RosterSessionDesk.Turn turn = new RosterSessionDesk.Turn();
        Optional<RuleBook> book = sessions.bookOf(session, turn);
        List<Step> left = RosterSessionDesk.missing(session, book);
        if (!left.isEmpty() || book.isEmpty()) {
            return RosterRuleConfirmTool.notReady(session, left.isEmpty() ? List.of(Step.RULE) : left);
        }
        UUID me = context.principal().userId();
        ZoneId zone = sessions.desk().zoneOf(context);
        NewRoster roster = sessions.newRoster(session, book.get(), zone);
        RosterSnapshot preview;
        try {
            preview = create.preview(me, session.teamId, roster);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        RosterPrecheck precheck = check.precheckOf(preview);
        if (precheck.shortage()) {
            sessions.backToMembers(context.conversationId(), me);
            Map<String, Object> notes = new LinkedHashMap<>();
            notes.put("not_done", "PRECHECK_FAILED");
            notes.put("message", "이대로는 만들 수 없어요.");
            notes.put(
                    "numbers", shortages(precheck, book.get(), roster.members().size()));
            notes.put("ask", "근무할 멤버를 더하거나 포지션을 바꿔 주세요. 필요 인원을 줄이려면 다른 근무 규칙을 고를 수 있어요.");
            notes.put("steps_left", List.of(Step.MEMBERS.name()));
            return new ToolOutput(List.of(), notes);
        }
        ObjectNode payload = sessions.payloadOf(session)
                .put("conversation", context.conversationId().toString())
                .put("team", session.teamId.toString());
        payload.set(
                "roster",
                sessions.prefill(session, book.get())
                        .put("title", roster.title())
                        .put("timezone", zone.getId()));
        ObjectNode shown = shownOf(payload, session, roster, book.get(), zone);
        session.updatedAt = sessions.desk().clock().instant();
        sessions.sessions().save(context.conversationId(), session);
        return sessions.desk()
                .offer(context, KIND, payload, shown.path("question").asText());
    }

    private ObjectNode shownOf(
            ObjectNode payload, RosterSession session, NewRoster roster, RuleBook book, ZoneId zone) {
        String period = RosterDesk.period(roster.startDate(), roster.endDate());
        String question = "‘" + session.rule.name() + "’ 근무 규칙으로 " + roster.title() + "를 만들까요?";
        ObjectNode shown = sessions.shownOf(payload, session)
                .put("title", roster.title())
                .put("period", period)
                .put("startDate", roster.startDate().toString())
                .put("endDate", roster.endDate().toString())
                .put("question", question);
        ObjectNode rule = shown.putObject("rule")
                .put("templateId", session.rule.templateId().toString())
                .put("name", session.rule.name());
        ArrayNode ruleLines = rule.putArray("lines");
        RuleWords.lines(book).forEach(ruleLines::add);
        shown.put("memberCount", session.members.size());
        ArrayNode members = shown.putArray("members");
        for (Member member : session.members) {
            ObjectNode row = members.addObject()
                    .put("userId", member.userId().toString())
                    .put("name", member.name());
            ArrayNode positions = row.putArray("positions");
            member.positions()
                    .forEach(id -> book.position(id).map(Position::name).ifPresent(positions::add));
        }
        shown.put("guestCount", roster.guests().size());
        ArrayNode guests = shown.putArray("guests");
        for (GuestInput guest : roster.guests()) {
            ObjectNode row = guests.addObject().put("name", guest.name()).put("weeklyMaxDays", guest.weeklyMaxDays());
            ArrayNode positions = row.putArray("positions");
            guest.positionIds()
                    .forEach(id -> book.position(id).map(Position::name).ifPresent(positions::add));
        }
        shown.put("mode", roster.mode().name()).put("modeLabel", RosterSessionDesk.modeLabel(roster.mode()));
        List<String> lines = new ArrayList<>();
        lines.add("멤버 " + session.members.size() + "명"
                + (roster.guests().isEmpty()
                        ? ""
                        : " · 임시 멤버 " + roster.guests().size() + "명"));
        lines.add(RosterSessionDesk.modeLabel(roster.mode()));
        if (roster.mode() == RosterMode.REQUESTS) {
            shown.put("requestDeadline", roster.requestDeadline().toString())
                    .put("deadlineLabel", RosterSessionDesk.deadlineLabel(roster.requestDeadline(), zone));
            lines.add(RosterSessionDesk.deadlineLabel(roster.requestDeadline(), zone) + " 마감");
        } else {
            shown.putNull("requestDeadline").putNull("deadlineLabel");
        }
        ArrayNode needs = shown.putArray("dayDemands");
        for (DayDemand need : roster.dayDemands()) {
            needs.addObject()
                    .put("date", need.date().toString())
                    .put("shiftId", need.shiftId())
                    .put("positionId", need.positionId())
                    .put("count", need.count())
                    .put(
                            "label",
                            RosterDesk.dayLabel(need.date()) + " "
                                    + RosterDesk.cellLabel(book, need.shiftId(), need.positionId()) + " " + need.count()
                                    + "명");
        }
        if (!roster.dayDemands().isEmpty()) {
            lines.add("특정 날 인원 " + roster.dayDemands().size() + "개");
        }
        ArrayNode lineNode = shown.putArray("lines");
        lines.forEach(lineNode::add);
        ObjectNode form = sessions.screen("roster_create_form", session).put("step", "FIRST");
        form.set("prefill", payload.get("roster").deepCopy());
        shown.set("open", form);
        shown.set("edit", form.deepCopy());
        return shown;
    }

    /** 사전 점검의 모자람을 숫자로 — 앱 2장의 빨간 줄과 같은 산수다. */
    static List<String> shortages(RosterPrecheck precheck, RuleBook book, int memberCount) {
        List<String> lines = new ArrayList<>();
        precheck.weeks().stream()
                .filter(RosterPrecheck.WeekLoad::shortage)
                .forEach(week -> lines.add(RosterDesk.period(week.from(), week.to()) + " 한 주에 필요한 근무는 "
                        + week.required() + "개인데, 멤버 " + memberCount + "명이 최대로 일해도 " + week.capacity() + "개뿐이에요."));
        precheck.positions().stream()
                .filter(RosterPrecheck.PositionLoad::shortage)
                .forEach(load -> {
                    String name =
                            book.position(load.positionId()).map(Position::name).orElse("");
                    if (load.peakDemand() > load.peakCapacity()) {
                        lines.add(RosterDesk.dayLabel(load.peakDate()) + " " + name + " 포지션은 " + load.peakDemand()
                                + "명이 필요한데, 할 수 있는 멤버가 " + load.peakCapacity() + "명뿐이에요.");
                    } else {
                        lines.add(name + " 포지션 근무는 한 주에 " + load.weekRequired() + "개가 필요한데, 최대 " + load.weekCapacity()
                                + "개뿐이에요.");
                    }
                });
        precheck.nights().stream()
                .filter(RosterPrecheck.NightLoad::shortage)
                .forEach(night -> lines.add(night.month().getMonthValue() + "월 야간 근무는 " + night.nightsNeeded()
                        + "개가 필요한데, 야간을 할 수 있는 멤버 " + night.nightCapableMembers() + "명이 최대로 일해도 "
                        + night.capacity() + "개뿐이에요."));
        return lines;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster-session=" + payload.path("session").asText());
    }

    /**
     * 누른 사람으로 — 사전 점검을 다시 세고(모자라면 409, 세션은 근무할 멤버 단계로), 만들기와 다음 단계를 한 트랜잭션에 부른다. 모임장인지·근무
     * 규칙·멤버·마감은 유스케이스가 다시 본다.
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID teamId = UUID.fromString(payload.path("team").asText());
        UUID conversation = UUID.fromString(payload.path("conversation").asText());
        NewRoster roster = newRosterOf(payload.path("roster"));
        RosterSnapshot preview = create.preview(userId, teamId, roster);
        RosterPrecheck precheck = check.precheckOf(preview);
        if (precheck.shortage()) {
            sessions.backToMembers(conversation, userId);
            throw new RosterPrecheckFailedException(preview.roster().id(), precheck);
        }
        Roster made = transaction.run(() -> {
            Roster created = create.create(userId, teamId, roster);
            if (created.mode() == RosterMode.REQUESTS) {
                window.open(userId, created.id());
            } else {
                start.start(userId, created.id());
            }
            return created;
        });
        String sessionId = payload.path("session").asText();
        sessions.sessions()
                .of(conversation, userId)
                .filter(session -> session.id.toString().equals(sessionId))
                .ifPresent(session -> sessions.sessions().end(conversation));
        ObjectNode result = JsonNodeFactory.instance
                .objectNode()
                .put("rosterId", made.id().toString())
                .put("teamId", made.teamId().toString());
        ObjectNode open = JsonNodeFactory.instance
                .objectNode()
                .put("rosterId", made.id().toString())
                .put("teamId", made.teamId().toString());
        if (made.mode() == RosterMode.REQUESTS) {
            result.put("status", "REQUESTING");
            result.set("open", open.put("screen", "roster_request_status"));
        } else {
            result.put("status", "EDITING").put("question", "배정 표를 열까요?");
            result.set("open", open.put("screen", "roster_editor"));
        }
        return Optional.of(result);
    }

    private static NewRoster newRosterOf(JsonNode roster) {
        List<MemberInput> members = new ArrayList<>();
        roster.path("members").forEach(member -> {
            List<String> positions = new ArrayList<>();
            member.path("positionIds").forEach(position -> positions.add(position.asText()));
            members.add(new MemberInput(UUID.fromString(member.path("userId").asText()), positions, null));
        });
        List<GuestInput> guests = new ArrayList<>();
        roster.path("guests").forEach(guest -> {
            List<String> positions = new ArrayList<>();
            guest.path("positionIds").forEach(position -> positions.add(position.asText()));
            guests.add(new GuestInput(
                    guest.path("name").asText(),
                    positions,
                    guest.hasNonNull("weeklyMaxDays")
                            ? guest.get("weeklyMaxDays").asInt()
                            : null));
        });
        List<DayDemand> needs = new ArrayList<>();
        roster.path("dayDemands")
                .forEach(need -> needs.add(new DayDemand(
                        LocalDate.parse(need.path("date").asText()),
                        need.path("shiftId").asText(),
                        need.path("positionId").isNull()
                                ? null
                                : need.path("positionId").asText(),
                        need.path("count").asInt())));
        RosterMode mode = RosterMode.valueOf(roster.path("mode").asText());
        return new NewRoster(
                roster.path("title").asText(),
                LocalDate.parse(roster.path("startDate").asText()),
                LocalDate.parse(roster.path("endDate").asText()),
                mode,
                UUID.fromString(roster.path("templateId").asText()),
                roster.path("requestDeadline").isNull() || mode == RosterMode.DIRECT
                        ? null
                        : Instant.parse(roster.path("requestDeadline").asText()),
                members,
                needs,
                null,
                null,
                null,
                roster.path("timezone").asText(),
                guests,
                List.of());
    }
}
