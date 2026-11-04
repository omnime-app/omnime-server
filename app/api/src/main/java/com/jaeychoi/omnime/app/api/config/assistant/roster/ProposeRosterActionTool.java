package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.PublishedRoster;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 모임장의 근무표 진행 카드(2-2절) — 다시 알리기, 신청 마감(지금 근무표 만들기), 다시 짜기(대안 다섯)·빈 칸만 채우기, 게시, 근무표 삭제. 앱의 같은
 * 버튼과 같은 유스케이스를 누른 모임장으로 부른다. 남에게 닿거나 되돌릴 수 없는 일이라 자동 모드여도 늘 카드다(4절).
 *
 * <ul>
 *   <li>다시 알리기 — 아직 안 한 사람에게, 한 사람에게 하루 한 번(유스케이스가 센다).
 *   <li>마감 — 닫으면 대안 다섯 계산이 저절로 실린다. 끝나면 기존 계산 끝남 알림이 간다.
 *   <li>다시 짜기·빈 칸만 채우기 — 직접 고친 칸은 남긴다. 대안 고르기는 표를 보고 하는 일이라 카드가 [대안 보기]로 앱 화면을 연다.
 *   <li>게시 — 허용되지 않은 경고 수를 카드에 싣고 "그래도 게시할까요?". 누를 때 그 수를 확인 수로 보낸다 — 그사이 바뀌었으면 게시가 막힌다.
 *   <li>삭제(Q2) — "근무표를 지우면 멤버 N명의 근무 M개도 사라져요."
 * </ul>
 */
@RequiredArgsConstructor
public final class ProposeRosterActionTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_action";

    private static final List<String> ACTIONS = List.of("REMIND", "CLOSE", "SOLVE", "FILL", "PUBLISH", "DELETE");

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_action",
            "For the group leader, a card for one roster step: REMIND (members who have not sent requests), CLOSE"
                    + " (close requests now and make the roster), SOLVE (make the roster again, five options), FILL (fill"
                    + " only the empty cells), PUBLISH (shows how many warnings are open) or DELETE (the members' shifts go"
                    + " too).",
            List.of(
                    ToolParam.text("action", "REMIND, CLOSE, SOLVE, FILL, PUBLISH or DELETE"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "근무표 진행 준비 중");

    private final RosterDesk desk;
    private final ViewRosterRequests requests;
    private final RosterRequestWindow window;
    private final StartRosterSolve solve;
    private final CheckRoster check;
    private final PublishRoster publish;
    private final DeleteRoster delete;
    private final ViewPublishedRoster published;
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
        String action = input.requireText("action").strip().toUpperCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            throw ToolRejectedException.invalidInput("action is one of " + ACTIONS);
        }
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        Roster roster = seat.roster();
        UUID me = context.principal().userId();
        ObjectNode payload = desk.json()
                .createObjectNode()
                .put("roster", roster.id().toString())
                .put("action", action);
        ObjectNode shown = desk.shown(payload, seat).put("action", action);
        String title = "‘" + roster.title() + "’";
        try {
            return switch (action) {
                case "REMIND", "CLOSE" -> requests(context, seat, payload, shown, action, title, me);
                case "SOLVE", "FILL" -> solve(context, seat, payload, shown, action, title);
                case "PUBLISH" -> publish(context, seat, payload, shown, title, me);
                default -> delete(context, seat, payload, shown, title, me);
            };
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }

    private ToolOutput requests(
            ToolContext context,
            RosterDesk.Seat seat,
            ObjectNode payload,
            ObjectNode shown,
            String action,
            String title,
            UUID me) {
        Roster roster = seat.roster();
        if (roster.mode() != RosterMode.REQUESTS) {
            return RosterDesk.refusal("ROSTER_NOT_REQUESTS_MODE", "신청 받기 근무표가 아니에요.");
        }
        if (roster.status() != RosterStatus.REQUESTING) {
            return RosterDesk.refusal(
                    new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_REQUESTING));
        }
        Instant now = clock.instant();
        if (action.equals("REMIND") && !roster.acceptingRequests(now)) {
            return RosterDesk.refusal(new RosterStateException(
                    roster.id(), roster.status(), RosterStateException.Reason.REQUESTS_CLOSED));
        }
        RequestStatus status = requests.status(me, roster.id());
        // 임시 멤버는 다시 알리기 대상이 아니다(모임장이 대신 입력한다) — "아직" 수에도 세지 않는다.
        List<UUID> notSent = status.members().stream()
                .filter(request -> !request.submitted() && !status.guest(request))
                .map(status::accountOf)
                .filter(userId -> !userId.equals(me))
                .toList();
        if (action.equals("REMIND") && notSent.isEmpty()) {
            return RosterDesk.refusal("EVERYONE_SENT", "모두 신청했어요.");
        }
        shown.put("sent", status.submittedCount())
                .put("members", status.accountCount())
                .put("notSent", notSent.size())
                .put("deadline", roster.requestDeadline().toString());
        shown.putPOJO("notSentNames", desk.memberNames(notSent).values());
        shown.set("open", desk.screen("roster_request_status", roster));
        ObjectNode edit = desk.screen("roster_deadline_sheet", roster)
                .put("deadline", roster.requestDeadline().toString());
        shown.set("edit", edit);
        String summary = action.equals("REMIND")
                ? title + " 신청을 아직 안 한 " + notSent.size() + "명에게 다시 알려요"
                : title + " 신청을 마감하고 근무표를 만들어요";
        return desk.offer(context, KIND, payload, summary);
    }

    private ToolOutput solve(
            ToolContext context,
            RosterDesk.Seat seat,
            ObjectNode payload,
            ObjectNode shown,
            String action,
            String title) {
        Roster roster = seat.roster();
        boolean fill = action.equals("FILL");
        boolean ok = fill
                ? roster.status() == RosterStatus.EDITING || roster.status() == RosterStatus.PUBLISHED
                : roster.status() == RosterStatus.CHOOSING
                        || roster.status() == RosterStatus.EDITING
                        || roster.status() == RosterStatus.PUBLISHED;
        if (!ok) {
            return RosterDesk.refusal(
                    new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_SOLVABLE));
        }
        shown.put("solveKind", fill ? SolveKind.FILL.name() : SolveKind.FULL.name())
                .put("keepManual", true);
        shown.set("open", desk.screen(fill ? "roster_editor" : "roster_candidates", roster));
        shown.set(
                "edit",
                desk.screen("roster_resolve_sheet", roster)
                        .put("solveKind", fill ? SolveKind.FILL.name() : SolveKind.FULL.name())
                        .put("keepManual", true));
        return desk.offer(
                context,
                KIND,
                payload,
                fill
                        ? title + "의 빈 칸만 채워요"
                        : new QuotedTitle(roster.title()).withObjectParticle() + " 다시 짜요. 직접 고친 칸은 남겨요");
    }

    private ToolOutput publish(
            ToolContext context, RosterDesk.Seat seat, ObjectNode payload, ObjectNode shown, String title, UUID me) {
        Roster roster = seat.roster();
        if (roster.status() != RosterStatus.EDITING && roster.status() != RosterStatus.PUBLISHED) {
            return RosterDesk.refusal(new RosterStateException(
                    roster.id(), roster.status(), RosterStateException.Reason.NOT_PUBLISHABLE));
        }
        int openWarnings = check.warnings(me, roster.id()).openWarnings();
        payload.put("openWarnings", openWarnings);
        shown.put("openWarnings", openWarnings);
        if (openWarnings > 0) {
            shown.put("question", "규칙을 어긴 칸이 " + openWarnings + "개 있어요. 그래도 게시할까요?");
        }
        shown.set("open", desk.screen("roster_editor", roster));
        shown.set("edit", desk.screen("roster_editor", roster).put("showWarnings", true));
        return desk.offer(context, KIND, payload, new QuotedTitle(roster.title()).withObjectParticle() + " 게시해요");
    }

    private ToolOutput delete(
            ToolContext context, RosterDesk.Seat seat, ObjectNode payload, ObjectNode shown, String title, UUID me) {
        Roster roster = seat.roster();
        if (roster.isPublished()) {
            List<RosterAssignment> cells =
                    published.table(me, roster.id()).snapshot().assignments();
            long people =
                    cells.stream().map(RosterAssignment::memberId).distinct().count();
            shown.put("members", people).put("shifts", cells.size());
            shown.put("warning", "근무표를 지우면 멤버 " + people + "명의 근무 " + cells.size() + "개도 사라져요.");
            shown.set("open", desk.screen("roster_table", roster));
        } else {
            shown.put("members", 0).put("shifts", 0);
            shown.put("warning", "근무표를 지워요. 아직 게시하지 않아 멤버 캘린더에 근무가 없어요.");
            shown.set("open", desk.screen("roster_editor", roster));
        }
        shown.putNull("edit");
        return desk.offer(context, KIND, payload, new QuotedTitle(roster.title()).withObjectParticle() + " 삭제해요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText() + ";action="
                + payload.path("action").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID rosterId = UUID.fromString(payload.path("roster").asText());
        ObjectNode result = desk.json().createObjectNode();
        switch (payload.path("action").asText()) {
            case "REMIND" -> result.put("reminded", window.remind(userId, rosterId));
            case "CLOSE" -> result.put(
                    "status", window.close(userId, rosterId).status().name());
            case "SOLVE", "FILL" -> {
                SolveKind kind = payload.path("action").asText().equals("FILL") ? SolveKind.FILL : SolveKind.FULL;
                RosterSolveRun run =
                        solve.start(userId, rosterId, new StartRosterSolve.Command(kind, true, null, null, null, null));
                result.put("runId", run.id().toString());
            }
            case "PUBLISH" -> {
                PublishedRoster done = publish.publish(
                        userId,
                        rosterId,
                        desk.zoneOf(userId).getId(),
                        payload.path("openWarnings").asInt());
                result.put("revision", done.roster().publishedRevision()).put("notified", done.notified());
            }
            case "DELETE" -> delete.delete(userId, rosterId);
            default -> throw new IllegalStateException(
                    "unknown roster action " + payload.path("action").asText());
        }
        return Optional.of(result);
    }
}
