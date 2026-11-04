package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.manage.UpdateRoster;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 신청 마감 바꾸기(2-2절 "마감 이틀 늘려 줘", "마감 23일 6시로") — 앱의 마감 고르기 시트와 같은 {@link UpdateRoster}. 새 마감은 이 코드가 센다(지금 마감 +
 * 며칠·몇 시간, 또는 말한 시각을 근무표 시간대로). 당기면 아직 신청하지 않은 사람 수를 카드에 함께 싣는다(마감 바꾸기 기획의 "앞당기기 확인"). 막는 것은
 * 앱과 같다 — 신청 받기 근무표가 만드는 중이거나 받는 중(마감 전)일 때만, 새 마감은 지금 이후·첫날 전. 늘 카드다 — 멤버에게 "마감이 바뀌었어요"가 간다.
 */
@RequiredArgsConstructor
public final class ProposeRosterDeadlineTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_deadline";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_deadline",
            "For the group leader: move the request deadline of a roster that takes requests. Give the new deadline,"
                    + " or days and/or hours to move it by (negative is earlier).",
            List.of(
                    ToolParam.optionalText("deadline", "the new deadline in the roster's time, YYYY-MM-DDTHH:MM"),
                    ToolParam.optionalInteger("days", "days to move the deadline by"),
                    ToolParam.optionalInteger("hours", "hours to move the deadline by"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "마감 바꾸는 중");

    private final RosterDesk desk;
    private final ViewRosterRequests requests;
    private final UpdateRoster update;
    private final Clock clock;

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
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        Roster roster = seat.roster();
        if (roster.mode() != RosterMode.REQUESTS || roster.requestDeadline() == null || roster.timezone() == null) {
            return RosterDesk.refusal("ROSTER_NOT_REQUESTS_MODE", "신청 받기 근무표가 아니에요.");
        }
        Instant now = clock.instant();
        if (roster.status() != RosterStatus.DRAFT
                && !(roster.status() == RosterStatus.REQUESTING && roster.acceptingRequests(now))) {
            RosterStateException.Reason why = roster.status() == RosterStatus.REQUESTING
                    ? RosterStateException.Reason.REQUESTS_CLOSED
                    : RosterStateException.Reason.NOT_CHANGEABLE;
            return RosterDesk.refusal(new RosterStateException(roster.id(), roster.status(), why));
        }
        Instant next = nextOf(input, roster);
        if (next.equals(roster.requestDeadline())) {
            return RosterDesk.refusal("NOTHING_TO_CHANGE", "지금과 같은 마감이에요.");
        }
        try {
            Roster.requireDeadline(next, roster.startDate(), roster.timezone(), now);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        boolean earlier = next.isBefore(roster.requestDeadline());
        ObjectNode payload = desk.json()
                .createObjectNode()
                .put("roster", roster.id().toString())
                .put("deadline", next.toString());
        ObjectNode shown = desk.shown(payload, seat)
                .put("before", roster.requestDeadline().toString())
                .put("after", next.toString())
                .put("afterLabel", RosterDesk.when(next, roster.timezone()))
                .put("earlier", earlier);
        if (earlier && roster.status() == RosterStatus.REQUESTING) {
            try {
                RequestStatus status = requests.status(context.principal().userId(), roster.id());
                long notSent = status.members().stream()
                        .filter(request -> !request.submitted() && !status.guest(request))
                        .map(status::accountOf)
                        .filter(userId -> !userId.equals(context.principal().userId()))
                        .count();
                shown.put("notSent", notSent);
                if (notSent > 0) {
                    shown.put("warning", "아직 신청하지 않은 멤버가 " + notSent + "명 있어요. 마감을 당기면 신청할 시간이 줄어요.");
                }
            } catch (DomainException refused) {
                return RosterDesk.refusal(refused);
            }
        }
        shown.set("open", desk.screen("roster_request_status", roster));
        shown.set("edit", desk.screen("roster_deadline_sheet", roster).put("deadline", next.toString()));
        return desk.offer(
                context,
                KIND,
                payload,
                "‘" + roster.title() + "’ 신청 마감을 바꿔요 · " + RosterDesk.when(next, roster.timezone()));
    }

    private static Instant nextOf(ToolInput input, Roster roster) {
        Optional<String> said = input.text("deadline").filter(text -> !text.isBlank());
        Optional<Long> days = input.integer("days");
        Optional<Long> hours = input.integer("hours");
        if (said.isPresent() == (days.isPresent() || hours.isPresent())) {
            throw ToolRejectedException.invalidInput("give deadline, or days/hours to move it by");
        }
        if (said.isPresent()) {
            try {
                return LocalDateTime.parse(said.get().strip())
                        .atZone(roster.timezone())
                        .toInstant();
            } catch (DateTimeException invalid) {
                throw ToolRejectedException.invalidInput("deadline is YYYY-MM-DDTHH:MM");
            }
        }
        return roster.requestDeadline()
                .atZone(roster.timezone())
                .plusDays(days.orElse(0L))
                .plus(Duration.ofHours(hours.orElse(0L)))
                .toInstant();
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        Instant deadline = Instant.parse(payload.path("deadline").asText());
        Roster updated = update.update(
                userId,
                UUID.fromString(payload.path("roster").asText()),
                new UpdateRoster.Changes(null, null, null, null, deadline));
        return Optional.of(desk.json()
                .createObjectNode()
                .put("deadline", updated.requestDeadline().toString()));
    }
}
