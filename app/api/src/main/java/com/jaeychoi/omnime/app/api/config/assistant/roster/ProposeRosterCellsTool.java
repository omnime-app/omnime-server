package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.Candidate;
import com.jaeychoi.omnime.domain.roster.check.CandidateKind;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.Shortage;
import com.jaeychoi.omnime.domain.roster.manage.CellEdit;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterCells;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 모임장의 칸 바꾸기(2-1절, "민지랑 서연 12일 근무 바꿔 줘") — 맞바꾸기(같은 날·다른 날·기간 통째로), 넣기·대신 넣기, 비우기(하루·기간), 근무나 포지션
 * 바꾸기, "쉬게 해 줘"(비우고 대신할 사람 보기를 함께). 어느 칸인지는 <b>이 코드가 근무표에서 찾는다</b> — 이름·근무·날짜가 맞지 않거나 여럿이면 고르기
 * 카드 하나로 그것만 묻고, 칸을 지어내지 않는다.
 *
 * <p>카드 하나가 칸마다 바뀌기 전 → 뒤와 새로 생기는 조건 위반·부족을 보인다({@link EditRosterCells#preview}). 조건을 지키면 [변경], 어기면 [조건
 * 무시하고 변경]만이다(다듬기의 조건 무시하고 추가와 같다). 누르면 {@link EditRosterCells#apply}가 잠근 근무표로 다시 본다 — 게시된 근무표면 그 칸만
 * 게시본에 바로 반영되고 바뀐 사람에게만 알림이 간다(Q1), 게시 전이면 다듬기에 들어간다. 지난날·근무표에 없는 사람·할 수 없는 포지션·"안 돼요"는 앱의
 * 오류 문장 그대로 막힌다. 모임장만 한다 — 남에게 닿는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterCellsTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_cells";

    /** "쉬게 해 줘" 카드에 함께 보이는 바로 넣을 수 있는 사람 수. */
    static final int MAX_FILLERS = 3;

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_cells",
            "For the group leader: change cells of a roster. edit is SWAP (two people trade their shifts on date, or"
                    + " name's date with other's other_date, or every day in days), ASSIGN (put name on shift on date;"
                    + " with other, name takes other's shift), CLEAR (take name off date or days), CHANGE (name's shift"
                    + " on date becomes shift and/or position) or DAY_OFF (name gets date off; the card offers who can"
                    + " fill in). The server finds the cells, shows before -> after and any broken rule, and the leader"
                    + " confirms on a card.",
            List.of(
                    ToolParam.text("edit", "SWAP, ASSIGN, CLEAR, CHANGE or DAY_OFF"),
                    ToolParam.text("name", "the member the change is about, as the user said it"),
                    ToolParam.optionalText("other", "the second member (SWAP) or the one being replaced (ASSIGN)"),
                    ToolParam.optionalText(
                            "date",
                            "the day, " + RosterDesk.DAY_FORMAT
                                    + "; leave out if the user did not say one, the server asks on a card"),
                    ToolParam.optionalText("other_date", "the other member's day for a SWAP across days"),
                    ToolParam.texts("days", "days for a range: YYYY-MM-DD, YYYY-MM-DD..YYYY-MM-DD or MON..SUN"),
                    ToolParam.optionalText("shift", "ASSIGN: the shift to put name on; CHANGE: the new shift"),
                    ToolParam.optionalText("from_shift", "name's current shift that day, when they work twice"),
                    ToolParam.optionalText("position", "the position, when it matters"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM,
                    ToolParam.optionalRef(
                            "replaces",
                            AssistantKinds.ACTION,
                            "the waiting roster_cells card (a1) this one corrects, only when the user corrects it")),
            "근무표 칸 바꾸는 중");

    private final RosterDesk desk;
    private final ViewRosters viewRosters;
    private final ViewPublishedRoster published;
    private final EditRosterCells editCells;
    private final CheckRoster check;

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

    /** 고른 것 — 바꿈이 정해졌거나 멈춘다. */
    private record Built(CellChange change, ToolOutput stop) {
        static Built of(CellChange change) {
            return new Built(change, null);
        }

        static Built stop(ToolOutput output) {
            return new Built(null, output);
        }
    }

    /**
     * 사람들과 칸 — 바꿈을 짓는 동안 들고 다닌다. 사람은 칸처럼 근무 멤버 번호다({@code members}·{@code names}의 열쇠). 카드에 싣는 사람은
     * 회원 번호로 옮긴다({@code accounts}) — 카드의 {@code userId}는 앱이 보는 회원 번호 그대로다.
     *
     * @param names 근무 멤버 번호 → 이름
     * @param userNames 회원 번호 → 이름(어김 줄이 회원 번호로 이름을 찾는다)
     */
    private record Board(
            Roster roster,
            Map<UUID, RosterMember> members,
            Map<UUID, String> names,
            Map<UUID, String> userNames,
            List<RosterAssignment> base,
            MemberAccounts accounts) {

        List<RosterAssignment> on(UUID memberId, LocalDate date) {
            return base.stream()
                    .filter(cell ->
                            cell.memberId().equals(memberId) && cell.date().equals(date))
                    .sorted(Comparator.comparing(
                            cell -> roster.rules().shift(cell.shiftId()).start()))
                    .toList();
        }

        RuleBook rules() {
            return roster.rules();
        }
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        String edit = input.requireText("edit").strip().toUpperCase(Locale.ROOT);
        if (!List.of("SWAP", "ASSIGN", "CLEAR", "CHANGE", "DAY_OFF").contains(edit)) {
            throw ToolRejectedException.invalidInput("edit is SWAP, ASSIGN, CLEAR, CHANGE or DAY_OFF");
        }
        Optional<LocalDate> date = desk.optionalDay(context, input, "date");
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.OWNER, date);
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        UUID me = context.principal().userId();
        Board board;
        try {
            board = boardOf(me, seat.roster());
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        Optional<UUID> a = person(board, input.requireText("name"));
        if (a.isEmpty()) {
            return personStop(context, seat, board, input.requireText("name"));
        }
        Optional<String> otherSaid = input.text("other").filter(text -> !text.isBlank());
        Optional<UUID> b = Optional.empty();
        if (otherSaid.isPresent()) {
            b = person(board, otherSaid.get());
            if (b.isEmpty()) {
                return personStop(context, seat, board, otherSaid.get());
            }
        }
        Built built =
                switch (edit) {
                    case "SWAP" -> swap(context, input, board, a.get(), b, date);
                    case "ASSIGN" -> assign(context, input, board, a.get(), b, date);
                    case "CLEAR" -> clear(context, input, board, a.get(), date);
                    case "CHANGE" -> change(context, input, board, a.get(), date);
                    default -> dayOff(context, board, a.get(), date);
                };
        if (built.stop() != null) {
            return built.stop();
        }
        CellEdit preview;
        try {
            preview = editCells.preview(me, seat.roster().id(), built.change());
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        ObjectNode payload = desk.json()
                .createObjectNode()
                .put("roster", seat.roster().id().toString())
                .put("editKind", edit)
                .put("forced", preview.breaksConditions());
        payload.set("removed", cellsJson(built.change().removed(), board.accounts()));
        payload.set("added", cellsJson(built.change().added(), board.accounts()));
        ObjectNode shown = desk.shown(payload, seat)
                .put("editKind", edit)
                .put("published", preview.published())
                .put("notice", preview.published() ? "게시된 근무표라 바뀐 사람에게 알림을 보내요." : "다듬는 근무표에 반영돼요.");
        describe(shown, board, preview);
        if (edit.equals("DAY_OFF")) {
            options(me, payload, shown, board, built.change(), preview);
        }
        LocalDate first = built.change().days().stream()
                .map(MemberDay::date)
                .min(LocalDate::compareTo)
                .orElseThrow();
        ObjectNode open = desk.screen("roster_editor", seat.roster()).put("date", first.toString());
        built.change().removed().stream()
                .findFirst()
                .or(() -> built.change().added().stream().findFirst())
                .ifPresent(cell -> open.set("cell", cellJson(cell, board.accounts())));
        shown.set("open", open);
        ObjectNode editScreen = desk.screen("roster_editor", seat.roster()).put("date", first.toString());
        ObjectNode pending = editScreen.putObject("pendingCells");
        pending.set("removed", cellsJson(built.change().removed(), board.accounts()));
        pending.set("added", cellsJson(built.change().added(), board.accounts()));
        shown.set("edit", editScreen);
        Optional<PendingAction> replaced = Optional.empty();
        Optional<UUID> replaces = input.optionalRef("replaces");
        if (replaces.isPresent()) {
            replaced = replaceable(context, replaces.get(), payload);
            if (replaced.isEmpty()) {
                return RosterDesk.refusal(NOT_THE_SAME_CARD, NOT_THE_SAME_CARD_MESSAGE);
            }
        }
        int cells = built.change().days().size();
        ToolOutput offered = desk.offer(
                context,
                KIND,
                payload,
                "‘" + seat.roster().title() + "’ 칸 " + cells + "개를 " + (preview.breaksConditions() ? "조건 무시하고 " : "")
                        + "바꿔요");
        replaced.ifPresent(card -> desk.actions().supersede(context, card.id()));
        return offered;
    }

    /** 고친다고 가리킨 카드가 이 바꿈의 앞 카드가 아니다 — 아무것도 남기지 않는다. */
    static final String NOT_THE_SAME_CARD = "REPLACES_IS_NOT_THIS_EDIT";

    static final String NOT_THE_SAME_CARD_MESSAGE = "고칠 카드를 찾지 못했어요. 새 카드로 만들까요?";

    /**
     * 고친다고 가리킨 카드({@code replaces}) — 이 사람의 기다리는 칸 바꾸기 카드이고, 같은 대화·같은 근무표·같은 바꿈·같은 사람들일 때만이다. "민지 6일 빼
     * 줘" → "아니 11일로"는 고침이지만 "민지 11일도 빼 줘"는 더하기라 모델이 {@code replaces}를 달지 않고, 달지 않으면 아무것도 닫지 않는다(실측 10-31:
     * 고침을 열쇠로 짐작하면 더하기의 앞 카드를 말없이 닫는다 — 남는 카드는 해가 없고 잘못 닫힌 카드는 일을 잃는다). 같은 대화의 기다리는 고르기 카드를
     * 가리켰으면 그 물음에 말로 답한 것이라 그 카드를 닫는다.
     */
    private Optional<PendingAction> replaceable(ToolContext context, UUID cardId, ObjectNode payload) {
        Optional<PendingAction> choice = desk
                .actions()
                .pending(context.principal().userId())
                .stream()
                .filter(card -> card.id().equals(cardId))
                .filter(card -> card.kind().equals(RosterDesk.ChoiceCards.KIND))
                .filter(card -> card.conversationId().equals(context.conversationId()))
                .findFirst();
        if (choice.isPresent()) {
            // 이 대화의 고르기 카드("어느 날 근무를 바꿀까요?")에 말로 답했다("4일") — 고르기 카드를 닫고 새 카드를 낸다(실측 10-31: 모델이 고르기
            // 카드를 replaces로 가리켜 "고칠 카드를 찾지 못했어요"로 막혔다).
            return choice;
        }
        return desk.actions().pending(context.principal().userId()).stream()
                .filter(card -> card.id().equals(cardId))
                .filter(card -> card.kind().equals(KIND))
                .filter(card -> card.conversationId().equals(context.conversationId()))
                .filter(card -> card.payload()
                        .path("roster")
                        .asText()
                        .equals(payload.path("roster").asText()))
                .filter(card -> card.payload()
                        .path("editKind")
                        .asText()
                        .equals(payload.path("editKind").asText()))
                .filter(card -> peopleOf(card.payload()).equals(peopleOf(payload)))
                .findFirst();
    }

    private static Set<String> peopleOf(JsonNode payload) {
        Set<String> people = new TreeSet<>();
        payload.path("removed").forEach(cell -> people.add(cell.path("userId").asText()));
        payload.path("added").forEach(cell -> people.add(cell.path("userId").asText()));
        return people;
    }

    // ---- 바꿈 짓기 ----

    private Built swap(
            ToolContext context, ToolInput input, Board board, UUID a, Optional<UUID> b, Optional<LocalDate> date) {
        if (b.isEmpty()) {
            throw ToolRejectedException.invalidInput("SWAP needs other");
        }
        List<LocalDate> days = RosterDesk.expand(input.texts("days"), board.roster());
        Optional<LocalDate> otherDate = desk.optionalDay(context, input, "other_date");
        if (!days.isEmpty()) {
            return sameDays(board, a, b.get(), days, true);
        }
        if (date.isEmpty()) {
            return Built.stop(whichDay(context, board, a, b.get()));
        }
        if (otherDate.isEmpty() || otherDate.get().equals(date.get())) {
            return sameDays(board, a, b.get(), List.of(date.get()), false);
        }
        Optional<Built> mine = one(context, board, a, date.get(), input.text("from_shift"));
        if (mine.isPresent() && mine.get().stop() != null) {
            return mine.get();
        }
        Optional<Built> theirs = one(context, board, b.get(), otherDate.get(), Optional.empty());
        if (theirs.isPresent() && theirs.get().stop() != null) {
            return theirs.get();
        }
        if (mine.isEmpty() || theirs.isEmpty()) {
            UUID nobody = mine.isEmpty() ? a : b.get();
            return Built.stop(noShift(board, nobody, mine.isEmpty() ? date.get() : otherDate.get()));
        }
        RosterAssignment from = mine.get().change().removed().getFirst();
        RosterAssignment to = theirs.get().change().removed().getFirst();
        return Built.of(new CellChange(
                List.of(from, to),
                List.of(
                        RosterAssignment.manual(a, to.date(), to.shiftId(), to.positionId()),
                        RosterAssignment.manual(b.get(), from.date(), from.shiftId(), from.positionId()))));
    }

    /** 그날들 두 사람의 칸을 통째로 맞바꾼다 — 한쪽만 일하는 날은 그 근무가 다른 쪽으로 옮겨 간다. */
    private Built sameDays(Board board, UUID a, UUID b, List<LocalDate> days, boolean range) {
        List<RosterAssignment> removed = new ArrayList<>();
        List<RosterAssignment> added = new ArrayList<>();
        for (LocalDate day : days) {
            List<RosterAssignment> mine = board.on(a, day);
            List<RosterAssignment> theirs = board.on(b, day);
            if (mine.isEmpty() && theirs.isEmpty()) {
                continue;
            }
            removed.addAll(mine);
            removed.addAll(theirs);
            mine.forEach(cell -> added.add(RosterAssignment.manual(b, day, cell.shiftId(), cell.positionId())));
            theirs.forEach(cell -> added.add(RosterAssignment.manual(a, day, cell.shiftId(), cell.positionId())));
        }
        if (removed.isEmpty()) {
            return Built.stop(RosterDesk.refusal(
                    "NO_SHIFT_TO_SWAP",
                    board.names().get(a) + "님과 " + board.names().get(b) + "님은 "
                            + (range ? "그 기간에" : RosterDesk.dayLabel(days.getFirst()) + "에") + " 근무가 없어요."));
        }
        return Built.of(new CellChange(removed, added));
    }

    private Built assign(
            ToolContext context, ToolInput input, Board board, UUID a, Optional<UUID> b, Optional<LocalDate> date) {
        if (date.isEmpty()) {
            // 대신 넣기는 그 사람이 일하는 날, 그냥 넣기는 넣을 사람이 쉬는 날을 보기로 묻는다.
            return Built.stop(
                    b.isPresent()
                            ? whichDay(context, board, List.of(b.get()), true, "어느 날 근무예요?", "에 대신 넣어 주세요")
                            : whichDay(context, board, List.of(a), false, "어느 날 넣을까요?", "에 넣어 주세요"));
        }
        Optional<String> shiftSaid = input.text("shift").filter(text -> !text.isBlank());
        if (b.isPresent()) {
            Optional<Built> theirs = one(context, board, b.get(), date.get(), shiftSaid);
            if (theirs.isEmpty()) {
                return Built.stop(noShift(board, b.get(), date.get()));
            }
            if (theirs.get().stop() != null) {
                return theirs.get();
            }
            RosterAssignment replaced = theirs.get().change().removed().getFirst();
            Optional<String> position = input.text("position").filter(text -> !text.isBlank());
            String positionId = replaced.positionId();
            if (position.isPresent()) {
                List<Position> found = RosterDesk.positions(board.rules(), position.get());
                if (found.size() != 1) {
                    return Built.stop(RosterDesk.refusal("NO_SUCH_POSITION", "근무표에 없는 포지션이에요."));
                }
                positionId = found.getFirst().id();
            }
            return Built.of(new CellChange(
                    List.of(replaced),
                    List.of(RosterAssignment.manual(a, date.get(), replaced.shiftId(), positionId))));
        }
        if (shiftSaid.isEmpty()) {
            throw ToolRejectedException.invalidInput("ASSIGN needs shift or other");
        }
        Optional<ShiftType> shift = shiftOf(board, shiftSaid.get());
        if (shift.isEmpty()) {
            return Built.stop(shiftStop(context, board, shiftSaid.get()));
        }
        Optional<String> position = RosterDesk.positionOf(
                board.rules(),
                input.text("position").filter(text -> !text.isBlank()),
                board.members().get(a).positionIds());
        if (board.rules().hasPositions() && position.isEmpty()) {
            return Built.stop(desk.choose(
                    context,
                    "어느 포지션이에요?",
                    board.rules().positions().stream()
                            .limit(RosterDesk.MAX_CHOICES)
                            .map(one -> new RosterDesk.Choice(one.name(), one.name() + "요"))
                            .toList()));
        }
        return Built.of(new CellChange(
                List.of(),
                List.of(RosterAssignment.manual(a, date.get(), shift.get().id(), position.orElse(null)))));
    }

    private Built clear(ToolContext context, ToolInput input, Board board, UUID a, Optional<LocalDate> date) {
        List<LocalDate> days = RosterDesk.expand(input.texts("days"), board.roster());
        if (days.isEmpty() && date.isPresent()) {
            days = List.of(date.get());
        }
        if (days.isEmpty() && input.texts("days").isEmpty()) {
            return Built.stop(whichDay(context, board, List.of(a), true, "어느 날 근무를 뺄까요?", " 근무를 빼 주세요"));
        }
        Optional<String> shiftSaid =
                input.text("from_shift").or(() -> input.text("shift")).filter(text -> !text.isBlank());
        List<String> shifts = shiftSaid
                .map(text -> RosterDesk.shifts(board.rules(), text).stream()
                        .map(ShiftType::id)
                        .toList())
                .orElse(List.of());
        List<RosterAssignment> removed = new ArrayList<>();
        for (LocalDate day : days) {
            board.on(a, day).stream()
                    .filter(cell -> shifts.isEmpty() || shifts.contains(cell.shiftId()))
                    .forEach(removed::add);
        }
        if (removed.isEmpty()) {
            return Built.stop(
                    days.size() == 1
                            ? noShift(board, a, days.getFirst())
                            : RosterDesk.refusal(
                                    "NO_SHIFT_TO_CLEAR", board.names().get(a) + "님은 그 기간에 근무가 없어요."));
        }
        return Built.of(new CellChange(removed, List.of()));
    }

    private Built change(ToolContext context, ToolInput input, Board board, UUID a, Optional<LocalDate> date) {
        if (date.isEmpty()) {
            return Built.stop(whichDay(context, board, List.of(a), true, "어느 날 근무를 바꿀까요?", " 근무를 바꿔 주세요"));
        }
        Optional<Built> mine = one(context, board, a, date.get(), input.text("from_shift"));
        if (mine.isEmpty()) {
            return Built.stop(noShift(board, a, date.get()));
        }
        if (mine.get().stop() != null) {
            return mine.get();
        }
        RosterAssignment now = mine.get().change().removed().getFirst();
        String shiftId = now.shiftId();
        Optional<String> shiftSaid = input.text("shift").filter(text -> !text.isBlank());
        if (shiftSaid.isPresent()) {
            Optional<ShiftType> shift = shiftOf(board, shiftSaid.get());
            if (shift.isEmpty()) {
                return Built.stop(shiftStop(context, board, shiftSaid.get()));
            }
            shiftId = shift.get().id();
        }
        String positionId = now.positionId();
        Optional<String> positionSaid = input.text("position").filter(text -> !text.isBlank());
        if (positionSaid.isPresent()) {
            List<Position> found = RosterDesk.positions(board.rules(), positionSaid.get());
            if (found.size() != 1) {
                return Built.stop(RosterDesk.refusal("NO_SUCH_POSITION", "근무표에 없는 포지션이에요."));
            }
            positionId = found.getFirst().id();
        }
        if (shiftId.equals(now.shiftId()) && Objects.equals(positionId, now.positionId())) {
            return Built.stop(RosterDesk.refusal("NOTHING_TO_CHANGE", "지금과 같은 근무예요."));
        }
        return Built.of(
                new CellChange(List.of(now), List.of(RosterAssignment.manual(a, now.date(), shiftId, positionId))));
    }

    private Built dayOff(ToolContext context, Board board, UUID a, Optional<LocalDate> date) {
        if (date.isEmpty()) {
            return Built.stop(whichDay(context, board, List.of(a), true, "어느 날 쉬게 할까요?", " 쉬게 해 주세요"));
        }
        List<RosterAssignment> removed = board.on(a, date.get());
        if (removed.isEmpty()) {
            return Built.stop(noShift(board, a, date.get()));
        }
        return Built.of(new CellChange(removed, List.of()));
    }

    /**
     * 그 사람의 그날 근무 하나. 없으면 비어 있고, 둘 이상인데 근무를 말하지 않았으면 고르기 카드로 멈춘다. 고른 칸은 {@code removed}의 첫 칸이다.
     */
    private Optional<Built> one(
            ToolContext context, Board board, UUID userId, LocalDate date, Optional<String> shiftSaid) {
        List<RosterAssignment> cells = board.on(userId, date);
        Optional<String> said = shiftSaid.filter(text -> !text.isBlank());
        if (said.isPresent()) {
            List<String> wanted = RosterDesk.shifts(board.rules(), said.get()).stream()
                    .map(ShiftType::id)
                    .toList();
            cells = cells.stream()
                    .filter(cell -> wanted.contains(cell.shiftId()))
                    .toList();
        }
        if (cells.isEmpty()) {
            return Optional.empty();
        }
        if (cells.size() > 1) {
            String name = board.names().get(userId);
            return Optional.of(Built.stop(desk.choose(
                    context,
                    name + "님의 " + RosterDesk.dayLabel(date) + " 근무 중 어느 근무예요?",
                    cells.stream()
                            .map(cell -> {
                                String label =
                                        RosterDesk.dayLabel(date) + " " + RosterDesk.cellLabel(board.rules(), cell);
                                return new RosterDesk.Choice(label, RosterDesk.quoted(name) + "님 " + label + " 근무요");
                            })
                            .toList())));
        }
        return Optional.of(Built.of(new CellChange(cells, List.of())));
    }

    /** 날짜 없이 "민지랑 서연 근무 바꿔 줘" — 앞으로 둘 중 하나라도 일하는 날을 보기로 묻는다. */
    private ToolOutput whichDay(ToolContext context, Board board, UUID a, UUID b) {
        LocalDate today = desk.today(context, board.roster());
        Set<LocalDate> days = new TreeSet<>();
        board.base().stream()
                .filter(cell -> (cell.memberId().equals(a) || cell.memberId().equals(b))
                        && !cell.date().isBefore(today))
                .forEach(cell -> days.add(cell.date()));
        if (days.isEmpty()) {
            return RosterDesk.refusal(
                    "NO_SHIFT_TO_SWAP",
                    board.names().get(a) + "님과 " + board.names().get(b) + "님은 앞으로 근무가 없어요.");
        }
        List<RosterDesk.Choice> choices = new ArrayList<>();
        for (LocalDate day : days) {
            if (choices.size() == RosterDesk.MAX_CHOICES) {
                break;
            }
            String label = RosterDesk.dayLabel(day) + " · " + board.names().get(a) + " " + labels(board, a, day) + " · "
                    + board.names().get(b) + " " + labels(board, b, day);
            choices.add(new RosterDesk.Choice(label, RosterDesk.dayLabel(day) + " 근무를 바꿔 주세요"));
        }
        return desk.choose(context, "어느 날 근무를 바꿀까요?", choices);
    }

    /**
     * 날짜 없이 온 칸 바꾸기(실측 10-31: 모델이 말로 되물었다) — 앞으로의 날을 고르기 카드로 묻는다. {@code working}이면 그 사람들 중 누가 일하는 날,
     * 아니면 그 사람이 쉬는 날(넣기). 보기의 답은 서버가 짓는 글 — 날과 할 일뿐 이름은 싣지 않는다(누구인지는 앞 말에 있다).
     */
    private ToolOutput whichDay(
            ToolContext context, Board board, List<UUID> who, boolean working, String question, String reply) {
        LocalDate today = desk.today(context, board.roster());
        LocalDate first = today.isAfter(board.roster().startDate())
                ? today
                : board.roster().startDate();
        List<RosterDesk.Choice> choices = new ArrayList<>();
        for (LocalDate day = first;
                !day.isAfter(board.roster().endDate()) && choices.size() < RosterDesk.MAX_CHOICES;
                day = day.plusDays(1)) {
            LocalDate on = day;
            boolean works =
                    who.stream().anyMatch(userId -> !board.on(userId, on).isEmpty());
            if (works != working) {
                continue;
            }
            String label = RosterDesk.dayLabel(day) + " · "
                    + String.join(
                            " · ",
                            who.stream()
                                    .map(userId -> board.names().get(userId) + " " + labels(board, userId, on))
                                    .toList());
            choices.add(new RosterDesk.Choice(label, RosterDesk.dayLabel(day) + reply));
        }
        if (choices.isEmpty()) {
            return RosterDesk.refusal(
                    working ? "NO_SHIFT_AHEAD" : "NO_DAY_OFF_AHEAD",
                    board.names().get(who.getFirst()) + "님은 앞으로 " + (working ? "근무가" : "쉬는 날이") + " 없어요.");
        }
        return desk.choose(context, question, choices);
    }

    private String labels(Board board, UUID userId, LocalDate day) {
        List<RosterAssignment> cells = board.on(userId, day);
        return cells.isEmpty()
                ? "쉬는 날"
                : String.join(
                        "·",
                        cells.stream()
                                .map(cell -> board.rules().shift(cell.shiftId()).name())
                                .toList());
    }

    private static Optional<ShiftType> shiftOf(Board board, String said) {
        List<ShiftType> found = RosterDesk.shifts(board.rules(), said);
        return found.size() == 1 ? Optional.of(found.getFirst()) : Optional.empty();
    }

    private ToolOutput shiftStop(ToolContext context, Board board, String said) {
        List<ShiftType> found = RosterDesk.shifts(board.rules(), said);
        if (found.isEmpty()) {
            return RosterDesk.refusal("NO_SUCH_SHIFT", "근무표에 없는 근무 시간대예요.");
        }
        return desk.choose(
                context,
                "어느 근무예요?",
                found.stream()
                        .map(shift -> new RosterDesk.Choice(shift.name(), shift.name() + "요"))
                        .toList());
    }

    private static ToolOutput noShift(Board board, UUID userId, LocalDate date) {
        return RosterDesk.refusal(
                "NO_SHIFT_THAT_DAY", board.names().get(userId) + "님은 " + RosterDesk.dayLabel(date) + "에 근무가 없어요.");
    }

    // ---- 사람 ----

    private Board boardOf(UUID me, Roster roster) {
        RosterSnapshot draft = viewRosters.get(me, roster.id());
        List<RosterAssignment> base = draft.roster().isPublished()
                ? published.table(me, roster.id()).snapshot().assignments()
                : draft.assignments();
        Map<UUID, RosterMember> members = new LinkedHashMap<>();
        draft.members().stream()
                .filter(member -> !member.left())
                .forEach(member -> members.put(member.memberId(), member));
        Map<UUID, String> userNames = desk.memberNames(
                members.values().stream().map(RosterMember::accountId).toList());
        Map<UUID, String> names = new LinkedHashMap<>();
        members.values().forEach(member -> names.put(member.memberId(), userNames.get(member.accountId())));
        return new Board(draft.roster(), members, names, userNames, base, draft.accounts());
    }

    /** 말한 사람의 근무 멤버 번호. */
    private static Optional<UUID> person(Board board, String said) {
        return RosterDesk.who(said, board.names()) instanceof RosterDesk.One one
                ? Optional.of(one.userId())
                : Optional.empty();
    }

    private ToolOutput personStop(ToolContext context, RosterDesk.Seat seat, Board board, String said) {
        return desk.unclearPerson(
                context,
                said,
                RosterDesk.who(said, board.names()),
                board.names(),
                seat.team().name());
    }

    // ---- 카드 ----

    /** 칸마다 바뀌기 전 → 뒤, 새로 생기는 조건 위반·부족. */
    private void describe(ObjectNode shown, Board board, CellEdit preview) {
        List<RosterAssignment> after = preview.change().applyTo(preview.base());
        ArrayNode rows = shown.putArray("rows");
        for (MemberDay day : new LinkedHashSet<>(preview.change().days())) {
            ObjectNode row = rows.addObject()
                    .put("userId", board.accounts().userIdOf(day.memberId()).toString())
                    .put("name", board.names().getOrDefault(day.memberId(), ""))
                    .put("date", day.date().toString())
                    .put("day", RosterDesk.dayLabel(day.date()));
            row.put("before", joined(board, preview.base(), day));
            row.put("after", joined(board, after, day));
        }
        shown.put("changedCells", preview.change().days().size());
        shown.set("violations", desk.violationsJson(preview.violations(), preview.accounts(), board.userNames()));
        shown.set("shortages", shortagesJson(board, preview.shortages()));
        shown.put("breaksConditions", preview.breaksConditions());
    }

    /** "쉬게 해 줘" — [비우기만]과 바로 넣을 수 있는 사람마다 [하은 넣고 비우기]. 누를 때 고른 보기가 {@code {"option": i}}로 온다. */
    private void options(
            UUID me, ObjectNode payload, ObjectNode shown, Board board, CellChange cleared, CellEdit preview) {
        ArrayNode kept = payload.putArray("options");
        ArrayNode seen = shown.putArray("options");
        kept.addObject().put("forced", preview.breaksConditions());
        seen.addObject().put("label", "비우기만").put("breaksConditions", preview.breaksConditions());
        RosterAssignment gone = cleared.removed().getFirst();
        List<Candidate> fillers;
        try {
            fillers =
                    check
                            .candidates(me, board.roster().id(), gone.date(), gone.shiftId(), gone.positionId())
                            .candidates()
                            .stream()
                            .filter(candidate -> candidate.kind() == CandidateKind.CAN_ADD)
                            .filter(candidate -> board.members().containsKey(candidate.memberId()))
                            .limit(MAX_FILLERS)
                            .toList();
        } catch (DomainException none) {
            fillers = List.of();
        }
        Map<UUID, String> names = board.names();
        for (Candidate filler : fillers) {
            List<RosterAssignment> added =
                    List.of(RosterAssignment.manual(filler.memberId(), gone.date(), gone.shiftId(), gone.positionId()));
            CellChange withFiller = new CellChange(cleared.removed(), added);
            CellEdit filled;
            try {
                filled = editCells.preview(me, board.roster().id(), withFiller);
            } catch (DomainException refused) {
                continue;
            }
            ObjectNode option = kept.addObject().put("forced", filled.breaksConditions());
            option.set("added", cellsJson(added, board.accounts()));
            seen.addObject()
                    .put("label", names.getOrDefault(filler.memberId(), "") + " 넣고 비우기")
                    .put(
                            "fillerUserId",
                            board.accounts().userIdOf(filler.memberId()).toString())
                    .put("fillerName", names.getOrDefault(filler.memberId(), ""))
                    .put("breaksConditions", filled.breaksConditions());
        }
    }

    private static String joined(Board board, List<RosterAssignment> cells, MemberDay day) {
        List<String> labels = cells.stream()
                .filter(cell ->
                        cell.memberId().equals(day.memberId()) && cell.date().equals(day.date()))
                .map(cell -> RosterDesk.cellLabel(board.rules(), cell))
                .toList();
        return labels.isEmpty() ? null : String.join(" · ", labels);
    }

    private ArrayNode shortagesJson(Board board, List<Shortage> shortages) {
        ArrayNode lines = desk.json().createArrayNode();
        shortages.forEach(shortage -> lines.addObject()
                .put("date", shortage.date().toString())
                .put("shiftId", shortage.shiftId())
                .put("positionId", shortage.positionId())
                .put("label", RosterDesk.cellLabel(board.rules(), shortage.shiftId(), shortage.positionId()))
                .put("required", shortage.required())
                .put("assigned", shortage.assigned()));
        return lines;
    }

    /** 카드의 칸 — 칸 주인은 회원 번호로 싣는다(앱이 보는 번호, 카드를 누를 때 다시 근무 멤버 번호로 옮긴다). */
    private ArrayNode cellsJson(List<RosterAssignment> cells, MemberAccounts accounts) {
        ArrayNode nodes = desk.json().createArrayNode();
        cells.forEach(cell -> nodes.add(cellJson(cell, accounts)));
        return nodes;
    }

    private ObjectNode cellJson(RosterAssignment cell, MemberAccounts accounts) {
        return desk.json()
                .createObjectNode()
                .put("userId", accounts.userIdOf(cell.memberId()).toString())
                .put("date", cell.date().toString())
                .put("shiftId", cell.shiftId())
                .put("positionId", cell.positionId());
    }

    /** 카드의 칸 하나 — 회원 번호로 실린 칸 주인을 근무 멤버 번호로 옮긴다(멤버가 아니면 어느 칸과도 맞지 않아 유스케이스가 막는다). */
    private static RosterAssignment cellOf(JsonNode node, MemberAccounts accounts) {
        return RosterAssignment.manual(
                accounts.memberIdOrUnmatched(UUID.fromString(node.path("userId").asText())),
                LocalDate.parse(node.path("date").asText()),
                node.path("shiftId").asText(),
                node.path("positionId").isNull()
                        ? null
                        : node.path("positionId").asText());
    }

    private static List<RosterAssignment> cellsOf(JsonNode nodes, MemberAccounts accounts) {
        List<RosterAssignment> cells = new ArrayList<>();
        nodes.forEach(node -> cells.add(cellOf(node, accounts)));
        return cells;
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** 같은 근무표의 같은 사람 × 날을 바꾸는 카드는 서로를 갈음한다("아니 마감으로" → 앞 카드가 닫힌다). */
    @Override
    public Optional<String> targetOf(JsonNode payload) {
        Set<String> days = new TreeSet<>();
        payload.path("removed")
                .forEach(cell -> days.add(
                        cell.path("userId").asText() + "@" + cell.path("date").asText()));
        payload.path("added")
                .forEach(cell -> days.add(
                        cell.path("userId").asText() + "@" + cell.path("date").asText()));
        return Optional.of("roster=" + payload.path("roster").asText() + ";cells=" + String.join(",", days));
    }

    /**
     * 확인한 모임장으로 반영한다 — 고른 보기({@code option})가 있으면 그 바꿈, 없으면 카드의 바꿈. 조건을 어기는 카드는 [조건 무시하고 변경]라
     * {@code forced}로 보낸다. 그사이 바뀌었으면 유스케이스가 다시 막는다.
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID rosterId = UUID.fromString(payload.path("roster").asText());
        MemberAccounts accounts = viewRosters.get(userId, rosterId).accounts();
        List<RosterAssignment> removed = cellsOf(payload.path("removed"), accounts);
        List<RosterAssignment> added = cellsOf(payload.path("added"), accounts);
        boolean forced = payload.path("forced").asBoolean(false);
        JsonNode options = payload.path("options");
        if (options.isArray() && input.has("option")) {
            int picked = input.path("option").asInt(-1);
            if (picked < 0 || picked >= options.size()) {
                throw new InvalidRosterException(
                        InvalidRosterException.Reason.INVALID_CHOICE, "pick one of the options");
            }
            JsonNode option = options.get(picked);
            added = cellsOf(option.path("added"), accounts);
            forced = option.path("forced").asBoolean(false);
        }
        EditRosterCells.Applied applied = editCells.apply(userId, rosterId, new CellChange(removed, added), forced);
        return Optional.of(desk.json()
                .createObjectNode()
                .put("published", applied.published())
                .put("draftKept", applied.draftKept()));
    }
}
