package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.QuotedTitle;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.app.api.config.assistant.MemberNames;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.ConditionChange;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.DayNeed;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.DemandDraft;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Member;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Rule;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.RuleDraft;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.ShiftDraft;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Step;
import com.jaeychoi.omnime.app.api.controller.RosterErrorSentences;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterHolidays;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.GuestInput;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.template.ListRosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplateNotFoundException;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 만들기 세션의 규칙(기획 2026-10-30 근무표 서버 설계 7-2절). <b>정해진 규칙은 여기 코드가 가른다</b> — 어느 칸을 채웠는지, 다음에 무엇을
 * 물을지(기본 순서: 근무 규칙 → 근무할 멤버 → 기간·배정 방식 → 특정 날 인원), 값이 맞는지, 꼭 정할 것이 다 찼는지. 모델은 사람의 말에서 값을 꺼내
 * 넘기고 돌아온 물음을 말로 옮길 뿐이다 — 단계를 건너뛸 수 없고, 확인 카드는 다 찬 뒤에만 나온다({@link RosterConfirmTool}).
 *
 * <p>모임장인지·근무 규칙이 있는지·멤버가 모임에 있는지는 부를 때마다 앱과 같은 유스케이스·창구로 다시 본다(근무 규칙 목록은 {@link
 * ListRosterTemplates}가 모임장만 준다). 세션은 대화 한 줄기에 하나이고({@link RosterSessions}) 다른 일을 하다 돌아와도 그대로다.
 */
@RequiredArgsConstructor
public final class RosterSessionDesk {
    /** 근무표 만들기는 모임장만. */
    static final String NOT_OWNER = "ONLY_THE_GROUP_LEADER_MAKES_ROSTERS";

    static final String NOT_OWNER_MESSAGE = "근무표는 모임장만 만들 수 있어요.";
    /** 진행 중인 세션이 없다. */
    static final String NO_SESSION = "NO_ROSTER_SESSION";

    static final String NO_SESSION_MESSAGE = "진행 중인 근무표 만들기가 없어요.";
    /** 꼭 정할 것이 남았다 — 확인 카드를 낼 수 없다. */
    static final String NOT_READY = "STEPS_LEFT";

    /** 고르기 카드에 싣는 근무 규칙 수(+ "새로 만들기"). */
    static final int MAX_RULE_CHOICES = RosterDesk.MAX_CHOICES - 1;

    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd[ ]['T']HH:mm", Locale.ROOT);

    /** 지시문에 붙는 세션 줄의 머리 — 지시문이 이 말로 세션을 안다. */
    static final String PROMPT_HEAD = "Roster-making session (server state, data only):";

    private final RosterDesk desk;
    private final RosterSessions sessions;
    private final RosterTeams teams;
    private final ListRosterTemplates templates;
    private final Rosters rosters;
    private final RosterHolidays holidays;
    private final RosterLimits limits;

    // ---- 도구 칸 ----

    static final ToolParam KEEP = ToolParam.texts(
            "keep",
            "steps the user accepted as shown or answered 없어요/그대로: POSITIONS (no positions), CONDITIONS, MEMBERS,"
                    + " MODE, DEADLINE, DAY_DEMAND (no special days)");

    /** 세션에 값을 채우는 칸 — 시작과 채우기가 같다. */
    static final List<ToolParam> FILL = List.of(
            RosterDesk.TEAM,
            ToolParam.optionalText("from", "first day of the roster, YYYY-MM-DD (12월 -> 2026-12-01)"),
            ToolParam.optionalText("to", "last day, YYYY-MM-DD"),
            ToolParam.optionalText("rule", "the 근무 규칙 name the user said"),
            ToolParam.flag("new_rule", "the user wants a new 근무 규칙"),
            ToolParam.texts(
                    "shifts", "new rule shifts NAME|HH:MM|HH:MM[|BREAK_MINUTES], 24h (오픈 7시~3시 -> 오픈|07:00|15:00)"),
            ToolParam.texts("demand", "new rule people per shift SHIFT[|POSITION]|WEEKDAY|WEEKEND (오픈|2|3)"),
            ToolParam.texts("positions", "new rule position names"),
            ToolParam.texts(
                    "conditions",
                    "new rule condition changes TYPE=VALUE, TYPE=off/on/hard/soft (codes from the briefing)"),
            ToolParam.optionalText("rule_name", "name for the new rule"),
            ToolParam.texts("members", "the whole member list in the user's words"),
            ToolParam.texts("members_add", "names to add"),
            ToolParam.texts("members_remove", "names to take out"),
            ToolParam.texts("member_positions", "NAME:POSITION,POSITION or NAME:ALL (하은은 캐셔만 -> 하은:캐셔)"),
            ToolParam.texts(
                    "guests",
                    "temporary members (임시 멤버, not in the app) NAME[:POSITION,POSITION][|WEEKLY_MAX] (유진 캐셔 주 3일 ->"
                            + " 유진:캐셔|3)"),
            ToolParam.optionalText("mode", "DIRECT (직접 짜기) or REQUESTS (신청 받기)"),
            ToolParam.optionalText("deadline", "request deadline YYYY-MM-DD HH:mm, the user's time"),
            ToolParam.texts(
                    "day_demand",
                    "special days DATE|SHIFT[|POSITION]|COUNT, COUNT may be +N or -N (24일 오픈 1명 더 -> 2026-12-24|오픈|+1)"),
            KEEP);

    // ---- 시작 ----

    /** 세션을 열었거나(이어 가거나), 멈췄다(모임장이 아님·모임 고르기 카드). */
    sealed interface Opened permits Ready, Stopped {}

    record Ready(RosterSession session, boolean fresh) implements Opened {}

    record Stopped(ToolOutput output) implements Opened {}

    /**
     * 이 대화의 세션을 연다 — 있으면 이어 가고, 없거나 {@code restart}면 새로. 모임은 말한 모임, 없으면 모임장인 모임 하나(둘 이상이면 고르기 카드).
     * 다른 모임을 말하면 그 모임으로 새로 시작한다.
     */
    Opened open(ToolContext context, ToolInput input, boolean restart) {
        UUID me = context.principal().userId();
        Optional<UUID> teamRef = input.optionalRef("team");
        Optional<RosterSession> existing = sessions.of(context.conversationId(), me);
        if (existing.isPresent()
                && !restart
                && (teamRef.isEmpty() || teamRef.get().equals(existing.get().teamId))) {
            if (!leads(me, existing.get().teamId)) {
                return new Stopped(RosterDesk.refusal(NOT_OWNER, NOT_OWNER_MESSAGE));
            }
            return new Ready(existing.get(), false);
        }
        List<RosterDesk.TeamLabel> mine = desk.teams(context, input);
        List<RosterDesk.TeamLabel> led =
                mine.stream().filter(team -> leads(me, team.id())).toList();
        if (led.isEmpty()) {
            return new Stopped(RosterDesk.refusal(NOT_OWNER, NOT_OWNER_MESSAGE));
        }
        if (led.size() > 1) {
            return new Stopped(desk.choose(
                    context,
                    "어느 모임이에요?",
                    led.stream()
                            .limit(RosterDesk.MAX_CHOICES)
                            .map(team -> new RosterDesk.Choice(
                                    team.name(), RosterDesk.quoted(team.name()) + " 근무표를 만들어 주세요"))
                            .toList()));
        }
        RosterDesk.TeamLabel team = led.getFirst();
        if (input.text("from").filter(text -> !text.isBlank()).isEmpty()) {
            Optional<Roster> inProgress = inProgress(team.id());
            if (inProgress.isPresent()) {
                return new Stopped(inProgressStop(inProgress.get()));
            }
        }
        return new Ready(
                RosterSession.start(me, team.id(), team.name(), desk.clock().instant()), true);
    }

    /** 이 근무표를 다시 짜라는 말이었다 — 새 세션 대신 다시 짜기 카드로 가라고 돌려준다. */
    static final String IN_PROGRESS = "A_ROSTER_IS_IN_PROGRESS";

    /**
     * 대안 고르기·다듬기 중인 근무표 — 기간 없이 "근무표 (처음부터 다시) 짜 줘"가 오면 이것을 다시 짜는 말이다(실측 10-31: 새 만들기 세션을 열었다). 새
     * 세션은 기간을 말했을 때만 연다 — 다른 달의 새 근무표다.
     */
    private Optional<Roster> inProgress(UUID teamId) {
        return rosters.listByTeam(teamId).stream()
                .map(RosterSummary::roster)
                .filter(roster -> roster.status() == RosterStatus.CHOOSING || roster.status() == RosterStatus.EDITING)
                .min(Comparator.comparing(Roster::startDate));
    }

    private static ToolOutput inProgressStop(Roster roster) {
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_started", IN_PROGRESS);
        notes.put(
                "call_next",
                "propose_roster_action with action SOLVE and this roster (다시 짜기); a new roster for another period"
                        + " needs its from/to");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", roster.title());
        fields.put("period", RosterDesk.period(roster));
        fields.put("state", roster.status().name());
        return new ToolOutput(List.of(new ToolEntity(AssistantKinds.ROSTER, roster.id(), fields)), notes);
    }

    /** 진행 중인 모임의 모임장인가 — 앱의 근무표 만들기와 같은 문(requireActiveOwner). */
    private boolean leads(UUID userId, UUID teamId) {
        try {
            teams.requireActiveOwner(userId, teamId);
            return true;
        } catch (DomainException notOwner) {
            return false;
        }
    }

    Optional<RosterSession> current(ToolContext context) {
        return sessions.of(context.conversationId(), context.principal().userId());
    }

    // ---- 한 번 부르기의 기록 ----

    /** 한 번 부르기에서 채운 것·막힌 것·먼저 물을 것. */
    static final class Turn {
        final List<String> filled = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        /** 이름이 둘처럼 이것부터 물어야 할 때의 물음(고르기 카드는 이미 남겼다). */
        String firstQuestion;

        boolean membersChanged;
        boolean conditionsChanged;
        /** 지금 단계의 카드를 다시 보인다(이어 가기·되돌아가기). */
        boolean force;
        /** 앞에 붙일 말("카페팀에는 아직 근무 규칙이 없어요."). */
        String intro;
    }

    // ---- 채우기 ----

    /** 말에 든 값을 어느 단계 것이든 채운다. 형이 틀린 값은 모델의 잘못이라 던지고, 맞지 않는 값은 문장으로 남긴다. */
    void fill(ToolContext context, RosterSession session, ToolInput input, Turn turn) {
        List<RosterTemplate> all = templates.list(session.userId, session.teamId);
        Set<Step> keep = keepOf(input);
        fillRule(context, session, input, all, turn);
        fillDraft(session, input, keep, turn);
        Optional<RuleBook> book = bookOf(session, turn);
        fillMembers(context, session, input, keep, book, turn);
        fillGuests(session, input, book, turn);
        fillPeriod(session, input, turn);
        fillMode(context, session, input, keep, turn);
        fillDayNeeds(session, input, keep, book, turn);
    }

    private static Set<Step> keepOf(ToolInput input) {
        Set<Step> keep = new LinkedHashSet<>();
        for (String said : input.texts("keep")) {
            try {
                Step step = Step.valueOf(said.strip().toUpperCase(Locale.ROOT));
                if (step == Step.RULE || step == Step.RULE_CONFIRM || step == Step.CONFIRM) {
                    throw new IllegalArgumentException(said);
                }
                keep.add(step);
            } catch (IllegalArgumentException unknown) {
                throw ToolRejectedException.invalidInput(
                        "keep takes POSITIONS, CONDITIONS, MEMBERS, MODE, DEADLINE, DAY_DEMAND");
            }
        }
        return keep;
    }

    private void fillRule(
            ToolContext context, RosterSession session, ToolInput input, List<RosterTemplate> all, Turn turn) {
        if (input.bool("new_rule").orElse(false)) {
            session.rule = null;
            session.ruleShown = false;
            if (session.draft == null) {
                session.draft = new RuleDraft();
            }
            turn.filled.add("근무 규칙을 새로 만들어요");
        }
        Optional<String> said = input.text("rule").filter(text -> !text.isBlank());
        if (said.isEmpty()) {
            return;
        }
        List<RosterTemplate> found = templatesNamed(all, said.get());
        if (found.size() == 1) {
            pickRule(session, found.getFirst());
            turn.filled.add("근무 규칙 ‘" + found.getFirst().name() + "’");
        } else if (found.size() > 1) {
            askRule(context, session, found, "어느 근무 규칙이에요?", turn);
        } else {
            turn.problems.add("‘" + said.get().strip() + "’ 근무 규칙을 찾지 못했어요.");
        }
    }

    private static List<RosterTemplate> templatesNamed(List<RosterTemplate> all, String said) {
        String wanted = MemberNames.normalized(said);
        List<RosterTemplate> same = all.stream()
                .filter(template -> MemberNames.normalized(template.name()).equals(wanted))
                .toList();
        if (!same.isEmpty()) {
            return same;
        }
        return all.stream()
                .filter(template -> MemberNames.normalized(template.name()).contains(wanted))
                .toList();
    }

    private static void pickRule(RosterSession session, RosterTemplate template) {
        session.rule = new Rule(template.id(), template.name());
        session.ruleShown = false;
        if (session.draft != null && !template.id().equals(session.draft.savedTemplateId)) {
            session.draft = null;
        }
    }

    private void fillDraft(RosterSession session, ToolInput input, Set<Step> keep, Turn turn) {
        List<String> shifts = input.texts("shifts");
        List<String> demand = input.texts("demand");
        List<String> positions = input.texts("positions");
        List<String> conditions = input.texts("conditions");
        Optional<String> name = input.text("rule_name").filter(text -> !text.isBlank());
        boolean said = !shifts.isEmpty()
                || !demand.isEmpty()
                || !positions.isEmpty()
                || !conditions.isEmpty()
                || name.isPresent()
                || keep.contains(Step.POSITIONS)
                || keep.contains(Step.CONDITIONS);
        if (!said) {
            return;
        }
        if (session.draft == null) {
            if (session.rule != null) {
                turn.problems.add("근무 규칙은 ‘" + session.rule.name() + "’" + "으로 정했어요. 근무 규칙을 고치려면 근무 규칙 화면에서 고쳐 주세요.");
                return;
            }
            session.draft = new RuleDraft();
        }
        // 저장한 초안을 다시 고치면 그 근무 규칙은 아직 정하지 않은 것이다 — 1-e에서 다시 저장한다.
        session.rule = null;
        RuleDraft draft = session.draft;
        if (!shifts.isEmpty()) {
            fillShifts(session, draft, shifts, turn);
        }
        if (!positions.isEmpty() || keep.contains(Step.POSITIONS)) {
            List<String> names = positions.stream()
                    .map(String::strip)
                    .filter(text -> !text.isEmpty())
                    .distinct()
                    .toList();
            if (names.size() > 10) {
                turn.problems.add("포지션은 최대 10개까지 정할 수 있어요.");
            } else {
                draft.positions = new ArrayList<>(names);
                draft.demand.removeIf(cell -> names.isEmpty()
                        ? cell.position() != null
                        : cell.position() == null || !names.contains(cell.position()));
                session.done.add(Step.POSITIONS);
                // 포지션이 바뀌면 인원 칸이 바뀐다 — 빈 칸이 생겼을 때만 그 단계를 다시 묻는다.
                if (missingDemand(draft).isEmpty() && !draft.shifts.isEmpty()) {
                    session.done.add(Step.DEMAND);
                } else {
                    session.done.remove(Step.DEMAND);
                }
                turn.filled.add(names.isEmpty() ? "포지션 없음" : "포지션 " + String.join("·", names));
            }
        }
        if (!demand.isEmpty()) {
            fillDemand(session, draft, demand, turn);
        }
        if (!conditions.isEmpty()) {
            fillConditions(draft, conditions, turn);
            session.done.add(Step.CONDITIONS);
        }
        if (keep.contains(Step.CONDITIONS)) {
            session.done.add(Step.CONDITIONS);
            turn.filled.add("근무 조건은 기본값 그대로");
        }
        name.ifPresent(given -> {
            String stripped = given.strip();
            if (stripped.codePointCount(0, stripped.length()) > RosterTemplate.MAX_NAME_LENGTH) {
                turn.problems.add(RosterErrorSentences.of(new InvalidRosterException(Reason.NAME_TOO_LONG, "name")));
            } else {
                draft.name = stripped;
                turn.filled.add("근무 규칙 이름 ‘" + stripped + "’");
            }
        });
    }

    private static void fillShifts(RosterSession session, RuleDraft draft, List<String> said, Turn turn) {
        List<ShiftDraft> parsed = new ArrayList<>();
        for (String token : said) {
            String[] parts = token.split("\\|");
            if (parts.length < 3 || parts.length > 4) {
                throw ToolRejectedException.invalidInput("shifts are NAME|HH:MM|HH:MM[|BREAK_MINUTES]");
            }
            LocalTime start = timeOf(parts[1]);
            LocalTime end = timeOf(parts[2]);
            int length = (int) ((end.toSecondOfDay() - start.toSecondOfDay()) / 60);
            length = length > 0 ? length : length + 24 * 60;
            int pause;
            if (parts.length == 4) {
                try {
                    pause = Integer.parseInt(parts[3].strip());
                } catch (NumberFormatException invalid) {
                    throw ToolRejectedException.invalidInput("BREAK_MINUTES is a number");
                }
            } else {
                pause = length > RuleWords.DEFAULT_BREAK_MINUTES ? RuleWords.DEFAULT_BREAK_MINUTES : 0;
            }
            ShiftDraft shift = new ShiftDraft(parts[0].strip(), start, end, pause);
            try {
                ShiftType.of("probe", shift.name(), "X", start, end, pause, null, null);
            } catch (InvalidRuleBookException invalid) {
                turn.problems.add(RuleWords.sentenceOf(invalid));
                return;
            }
            parsed.add(shift);
        }
        if (parsed.stream().map(ShiftDraft::name).distinct().count() < parsed.size()) {
            turn.problems.add("같은 이름의 근무 시간대가 두 번 있어요.");
            return;
        }
        if (parsed.size() > 6) {
            turn.problems.add("근무 시간대는 최대 6개까지 정할 수 있어요.");
            return;
        }
        draft.shifts = parsed;
        List<String> names = parsed.stream().map(ShiftDraft::name).toList();
        draft.demand.removeIf(cell -> !names.contains(cell.shift()));
        session.done.add(Step.SHIFTS);
        parsed.forEach(shift -> turn.filled.add(RuleWords.shiftLine(shift)));
    }

    private static LocalTime timeOf(String text) {
        String value = text.strip();
        if (value.equals("24:00")) {
            return LocalTime.MIDNIGHT;
        }
        try {
            return LocalTime.parse(value.length() == 4 ? "0" + value : value);
        } catch (DateTimeException invalid) {
            throw ToolRejectedException.invalidInput("times are HH:MM, 24h");
        }
    }

    private static void fillDemand(RosterSession session, RuleDraft draft, List<String> said, Turn turn) {
        List<String> positions = draft.positions == null ? List.of() : draft.positions;
        for (String token : said) {
            String[] parts = token.split("\\|");
            if (parts.length < 3 || parts.length > 4) {
                throw ToolRejectedException.invalidInput("demand is SHIFT[|POSITION]|WEEKDAY|WEEKEND");
            }
            Optional<String> shift = RuleWords.shiftNamed(draft, parts[0]);
            if (shift.isEmpty()) {
                turn.problems.add("‘" + parts[0].strip() + "’ 근무 시간대를 찾지 못했어요.");
                continue;
            }
            String position = null;
            if (parts.length == 4) {
                Optional<String> found = RuleWords.positionNamed(positions, parts[1]);
                if (found.isEmpty()) {
                    turn.problems.add("‘" + parts[1].strip() + "’ 포지션을 찾지 못했어요.");
                    continue;
                }
                position = found.get();
            } else if (!positions.isEmpty()) {
                turn.problems.add(new QuotedTitle(shift.get()).withTopicParticle() + " 포지션마다 인원을 알려 주세요.");
                continue;
            }
            int weekday = countOf(parts[parts.length - 2]);
            int weekend = countOf(parts[parts.length - 1]);
            if (weekday < 0 || weekday > Demand.MAX_COUNT || weekend < 0 || weekend > Demand.MAX_COUNT) {
                turn.problems.add("필요 인원은 근무 시간대마다 0~" + Demand.MAX_COUNT + "명으로 정해 주세요.");
                continue;
            }
            String shiftName = shift.get();
            String positionName = position;
            draft.demand.removeIf(
                    cell -> cell.shift().equals(shiftName) && java.util.Objects.equals(cell.position(), positionName));
            draft.demand.add(new DemandDraft(shiftName, positionName, weekday, weekend));
            turn.filled.add((positionName == null ? shiftName : shiftName + " · " + positionName) + " 평일 " + weekday
                    + "명 · 주말 " + weekend + "명");
        }
        if (missingDemand(draft).isEmpty()) {
            session.done.add(Step.DEMAND);
        }
    }

    private static int countOf(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException invalid) {
            throw ToolRejectedException.invalidInput("counts are whole numbers");
        }
    }

    /** 초안에 아직 인원이 없는 칸 — 근무 시간대 × 포지션(포지션이 없으면 근무 시간대만). "오픈 · 바리스타". */
    static List<String> missingDemand(RuleDraft draft) {
        List<String> missing = new ArrayList<>();
        List<String> positions = draft.positions == null || draft.positions.isEmpty() ? null : draft.positions;
        for (ShiftDraft shift : draft.shifts) {
            if (positions == null) {
                if (draft.demand.stream()
                        .noneMatch(cell -> cell.shift().equals(shift.name()) && cell.position() == null)) {
                    missing.add(shift.name());
                }
                continue;
            }
            for (String position : positions) {
                if (draft.demand.stream()
                        .noneMatch(cell -> cell.shift().equals(shift.name()) && position.equals(cell.position()))) {
                    missing.add(shift.name() + " · " + position);
                }
            }
        }
        return missing;
    }

    private static void fillConditions(RuleDraft draft, List<String> said, Turn turn) {
        for (String token : said) {
            int eq = token.indexOf('=');
            if (eq <= 0) {
                throw ToolRejectedException.invalidInput("conditions are TYPE=VALUE or TYPE=off/on/hard/soft");
            }
            ConditionType type;
            try {
                type = ConditionType.valueOf(token.substring(0, eq).strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                throw ToolRejectedException.invalidInput("unknown condition type; use the codes from the briefing");
            }
            String value = token.substring(eq + 1).strip().toLowerCase(Locale.ROOT);
            ConditionChange before = draft.conditions.stream()
                    .filter(change -> change.type() == type)
                    .findFirst()
                    .orElse(new ConditionChange(type, null, null, true));
            ConditionChange change =
                    switch (value) {
                        case "off" -> new ConditionChange(type, null, null, false);
                        case "on" -> new ConditionChange(type, before.value(), before.hard(), true);
                        case "hard" -> new ConditionChange(type, before.value(), true, true);
                        case "soft" -> new ConditionChange(type, before.value(), false, true);
                        default -> new ConditionChange(type, countOf(value), before.hard(), true);
                    };
            try {
                RuleWords.conditionsOf(List.of(change));
            } catch (InvalidRuleBookException invalid) {
                String label = new QuotedTitle(RuleWords.label(type)).withTopicParticle();
                turn.problems.add(
                        invalid.reason() == InvalidRuleBookException.Reason.CONDITION_HARDNESS_NOT_ALLOWED
                                ? label + " 반드시·되도록을 바꿀 수 없어요."
                                : label + " " + type.min() + "~" + type.max() + RuleWords.unit(type) + " 사이로 정해 주세요.");
                continue;
            }
            draft.conditions.removeIf(existing -> existing.type() == type);
            draft.conditions.add(change);
            turn.conditionsChanged = true;
            turn.filled.add(RuleWords.conditionLine(change));
        }
    }

    private void fillMembers(
            ToolContext context,
            RosterSession session,
            ToolInput input,
            Set<Step> keep,
            Optional<RuleBook> book,
            Turn turn) {
        List<String> whole = input.texts("members");
        List<String> add = input.texts("members_add");
        List<String> remove = input.texts("members_remove");
        List<String> positions = input.texts("member_positions");
        if (whole.isEmpty()
                && add.isEmpty()
                && remove.isEmpty()
                && positions.isEmpty()
                && !keep.contains(Step.MEMBERS)) {
            return;
        }
        Map<UUID, String> people = teamPeople(session);
        if (!whole.isEmpty()) {
            List<Member> named = new ArrayList<>();
            for (String said : whole) {
                resolve(context, session, said, people, turn)
                        .filter(userId -> named.stream()
                                .noneMatch(member -> member.userId().equals(userId)))
                        .ifPresent(userId -> named.add(newMember(session, userId, people.get(userId), book)));
            }
            if (named.size() + session.guests.size() > limits.maxMembers()) {
                turn.problems.add(memberLimit());
            } else if (!named.isEmpty()) {
                session.members = named;
                session.membersFrom = "SAID";
                session.done.add(Step.MEMBERS);
                turn.membersChanged = true;
                turn.filled.add("근무할 멤버 " + named.size() + "명 · " + namesOf(named));
            }
        }
        if (!add.isEmpty() || !remove.isEmpty() || !positions.isEmpty() || keep.contains(Step.MEMBERS)) {
            ensureDefaults(session, book);
        }
        for (String said : add) {
            resolve(context, session, said, people, turn).ifPresent(userId -> {
                if (session.members.stream().anyMatch(member -> member.userId().equals(userId))) {
                    return;
                }
                if (session.members.size() + session.guests.size() >= limits.maxMembers()) {
                    turn.problems.add(memberLimit());
                    return;
                }
                session.members.add(newMember(session, userId, people.get(userId), book));
                session.done.add(Step.MEMBERS);
                turn.membersChanged = true;
                turn.filled.add(people.get(userId) + " 추가");
            });
        }
        for (String said : remove) {
            Map<UUID, String> listed = new LinkedHashMap<>();
            session.members.forEach(member -> listed.put(member.userId(), member.name()));
            List<UUID> found = MemberNames.candidates(said, listed);
            if (found.size() != 1 && removeGuest(session, said, turn)) {
                continue;
            }
            if (found.size() != 1) {
                turn.problems.add(new QuotedTitle(said.strip()).withTopicParticle() + " 근무할 멤버에 없어요.");
                continue;
            }
            session.members.removeIf(member -> member.userId().equals(found.getFirst()));
            session.done.add(Step.MEMBERS);
            turn.membersChanged = true;
            turn.filled.add(listed.get(found.getFirst()) + " 제외");
        }
        for (String token : positions) {
            int colon = token.indexOf(':');
            if (colon <= 0) {
                throw ToolRejectedException.invalidInput("member_positions are NAME:POSITION,POSITION or NAME:ALL");
            }
            String said = token.substring(0, colon);
            List<String> wanted = List.of(token.substring(colon + 1).split(","));
            Optional<UUID> userId = resolve(context, session, said, people, turn);
            if (userId.isEmpty()) {
                continue;
            }
            if (session.members.stream().noneMatch(member -> member.userId().equals(userId.get()))) {
                if (session.members.size() + session.guests.size() >= limits.maxMembers()) {
                    turn.problems.add(memberLimit());
                    continue;
                }
                session.members.add(newMember(session, userId.get(), people.get(userId.get()), book));
            }
            setPositions(session, userId.get(), wanted, book, turn);
            session.done.add(Step.MEMBERS);
            turn.membersChanged = true;
        }
        if (keep.contains(Step.MEMBERS) && !session.members.isEmpty()) {
            session.done.add(Step.MEMBERS);
            turn.filled.add("근무할 멤버 " + session.members.size() + "명 그대로");
        }
    }

    /**
     * 임시 멤버를 넣거나(같은 이름이면 바꾼다) — 근무표 만들기의 임시 멤버 입력과 같은 검사(이름 1~20자, 주간 최대 0~7, 근무표 상한에 회원 멤버와
     * 함께 센다). 포지션은 말한 이름으로 두고, 근무 규칙이 있으면 지금 맞춰 본다(없는 포지션은 문장으로 남긴다). 막힌 것은 앱의 오류 문장 그대로다.
     */
    private void fillGuests(RosterSession session, ToolInput input, Optional<RuleBook> book, Turn turn) {
        List<String> tokens = input.texts("guests");
        if (tokens.isEmpty()) {
            return;
        }
        ensureDefaults(session, book);
        for (String token : tokens) {
            int bar = token.indexOf('|');
            String head = bar < 0 ? token : token.substring(0, bar);
            Integer weeklyMax = null;
            if (bar >= 0) {
                try {
                    weeklyMax = Integer.valueOf(token.substring(bar + 1).strip());
                } catch (NumberFormatException notNumber) {
                    throw ToolRejectedException.invalidInput("guests are NAME[:POSITION,POSITION][|WEEKLY_MAX]");
                }
                if (weeklyMax < 0 || weeklyMax > RosterMember.MAX_WEEKLY_DAYS) {
                    turn.problems.add(RosterErrorSentences.of(
                            new InvalidRosterException(Reason.INVALID_WEEKLY_MAX, "weekly max out of range")));
                    continue;
                }
            }
            int colon = head.indexOf(':');
            String name;
            try {
                name = RosterMember.guestNameOf(colon < 0 ? head : head.substring(0, colon));
            } catch (InvalidRosterException refused) {
                turn.problems.add(RosterErrorSentences.of(refused));
                continue;
            }
            List<String> said = colon < 0
                    ? List.of()
                    : List.of(head.substring(colon + 1).split(",")).stream()
                            .map(String::strip)
                            .filter(word -> !word.isEmpty())
                            .toList();
            if (book.isPresent()
                    && !said.isEmpty()
                    && positionIds(book.get(), allOr(said), turn).isEmpty()) {
                continue;
            }
            int existing = guestIndex(session, name);
            if (existing < 0 && session.members.size() + session.guests.size() >= limits.maxMembers()) {
                turn.problems.add(memberLimit());
                continue;
            }
            RosterSession.Guest guest = new RosterSession.Guest(name, said, weeklyMax);
            if (existing < 0) {
                session.guests.add(guest);
            } else {
                session.guests.set(existing, guest);
            }
            session.done.add(Step.MEMBERS);
            turn.membersChanged = true;
            turn.filled.add("임시 멤버 " + name + (existing < 0 ? " 추가" : " 바꿈"));
        }
    }

    /** 말한 이름이 임시 멤버면 뺀다. @return 뺐으면 참 */
    private static boolean removeGuest(RosterSession session, String said, Turn turn) {
        int index = guestIndex(session, said.strip());
        if (index < 0) {
            return false;
        }
        RosterSession.Guest gone = session.guests.remove(index);
        session.done.add(Step.MEMBERS);
        turn.membersChanged = true;
        turn.filled.add("임시 멤버 " + gone.name() + " 제외");
        return true;
    }

    private static int guestIndex(RosterSession session, String name) {
        for (int i = 0; i < session.guests.size(); i++) {
            if (session.guests.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    private static List<String> allOr(List<String> words) {
        return words.stream().anyMatch(word -> word.equalsIgnoreCase("ALL") || word.equals("모두"))
                ? List.of("ALL")
                : words;
    }

    /** 임시 멤버의 포지션 id — 말한 것이 없거나 "ALL"이면 모든 포지션, 근무 규칙에 없는 이름은 뺀다. */
    static List<String> guestPositionIds(RuleBook book, RosterSession.Guest guest) {
        List<String> words = allOr(guest.saidPositions());
        if (words.isEmpty() || words.contains("ALL")) {
            return book.positions().stream().map(Position::id).toList();
        }
        List<String> ids = new ArrayList<>();
        words.forEach(word -> RuleWords.positionIn(book, word)
                .map(Position::id)
                .filter(id -> !ids.contains(id))
                .ifPresent(ids::add));
        return ids;
    }

    private String memberLimit() {
        return RosterErrorSentences.of(
                new InvalidRosterException(Reason.MEMBER_LIMIT, "member limit", limits.maxMembers()));
    }

    /** 모임 멤버 이름 — 지금 모임에 있는 사람만. 모임장은 이름을 다 본다. */
    private Map<UUID, String> teamPeople(RosterSession session) {
        RosterTeam team = teams.requireActiveOwner(session.userId, session.teamId);
        List<UUID> ids = new ArrayList<>(team.memberIds());
        Map<UUID, String> names = desk.memberNames(ids);
        Map<UUID, String> sorted = new LinkedHashMap<>();
        names.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }

    /**
     * 말한 이름을 모임 멤버 하나로 — 없으면 "지훈은 카페팀에 없어요."(지어내지 않는다), 이름을 품은 사람이 여럿이면 "민지가 둘이에요. 어느 민지예요?"
     * 고르기 카드(첫 하나만). 이름이 아예 같은 둘은 말로 가를 수 없어 앱에서 고르게 한다.
     */
    private Optional<UUID> resolve(
            ToolContext context, RosterSession session, String said, Map<UUID, String> people, Turn turn) {
        String name = said.strip();
        RosterDesk.Who who = RosterDesk.who(name, people);
        if (who instanceof RosterDesk.One one) {
            return Optional.of(one.userId());
        }
        if (who instanceof RosterDesk.Several several) {
            Set<String> distinct = new LinkedHashSet<>();
            several.userIds().forEach(userId -> distinct.add(people.get(userId)));
            if (distinct.size() < several.userIds().size()) {
                turn.problems.add("이름이 같은 멤버가 둘 있어요. 근무표 만들기 화면에서 골라 주세요.");
                return Optional.empty();
            }
            String question = new QuotedTitle(name).withSubjectParticle() + " " + countWord(distinct.size())
                    + "이에요. 어느 " + new QuotedTitle(name).withPoliteCopula() + "?";
            if (turn.firstQuestion == null) {
                desk.choose(
                        context,
                        question,
                        distinct.stream()
                                .limit(RosterDesk.MAX_CHOICES)
                                .map(found -> new RosterDesk.Choice(found, RosterDesk.quoted(found) + "도 넣어 주세요"))
                                .toList(),
                        screen("roster_create_form", session).put("step", "MEMBERS"),
                        screen("roster_create_form", session).put("step", "MEMBERS"));
                turn.firstQuestion = question;
            } else {
                turn.problems.add(question);
            }
            return Optional.empty();
        }
        turn.problems.add(new QuotedTitle(name).withTopicParticle() + " " + session.teamName + "에 없어요.");
        return Optional.empty();
    }

    private static String countWord(int count) {
        return switch (count) {
            case 2 -> "둘";
            case 3 -> "셋";
            case 4 -> "넷";
            case 5 -> "다섯";
            default -> "여럿";
        };
    }

    /** 말한 사람 — 포지션은 지난 근무표의 것, 없으면 근무 규칙의 포지션이 하나 이하일 때만 정해진다(둘 이상이면 묻는다). */
    private Member newMember(RosterSession session, UUID userId, String name, Optional<RuleBook> book) {
        if (book.isEmpty()) {
            return new Member(userId, name, List.of(), false, null);
        }
        List<String> last = lastPositions(session).getOrDefault(userId, List.of()).stream()
                .filter(id -> book.get().position(id).isPresent())
                .toList();
        if (!last.isEmpty()) {
            return new Member(userId, name, last, true, null);
        }
        return defaultPositions(userId, name, book.get(), false);
    }

    private static Member defaultPositions(UUID userId, String name, RuleBook book, boolean allIfMany) {
        List<String> ids = book.positions().stream().map(Position::id).toList();
        if (ids.size() <= 1 || allIfMany) {
            return new Member(userId, name, ids, true, null);
        }
        return new Member(userId, name, List.of(), false, null);
    }

    private static void setPositions(
            RosterSession session, UUID userId, List<String> said, Optional<RuleBook> book, Turn turn) {
        int index = indexOf(session, userId);
        Member member = session.members.get(index);
        List<String> words =
                said.stream().map(String::strip).filter(text -> !text.isEmpty()).toList();
        boolean all = words.stream().anyMatch(word -> word.equalsIgnoreCase("ALL") || word.equals("모두"));
        if (book.isEmpty()) {
            session.members.set(
                    index, new Member(userId, member.name(), List.of(), false, all ? List.of("ALL") : words));
            turn.filled.add(member.name() + " " + (all ? "모든 포지션" : String.join("·", words)));
            return;
        }
        Optional<List<String>> ids = positionIds(book.get(), all ? List.of("ALL") : words, turn);
        if (ids.isEmpty()) {
            return;
        }
        session.members.set(index, new Member(userId, member.name(), ids.get(), true, null));
        turn.filled.add(member.name() + " " + positionNames(book.get(), ids.get()));
    }

    private static int indexOf(RosterSession session, UUID userId) {
        for (int i = 0; i < session.members.size(); i++) {
            if (session.members.get(i).userId().equals(userId)) {
                return i;
            }
        }
        throw new IllegalStateException("member is not in the session");
    }

    /** 포지션 이름 → id. "ALL"이면 모두. 없는 이름은 문장으로 남기고 비운다. */
    private static Optional<List<String>> positionIds(RuleBook book, List<String> words, Turn turn) {
        if (words.contains("ALL")) {
            return Optional.of(book.positions().stream().map(Position::id).toList());
        }
        List<String> ids = new ArrayList<>();
        for (String word : words) {
            Optional<Position> found = RuleWords.positionIn(book, word);
            if (found.isEmpty()) {
                turn.problems.add("‘" + word + "’ 포지션은 근무 규칙에 없어요.");
                return Optional.empty();
            }
            if (!ids.contains(found.get().id())) {
                ids.add(found.get().id());
            }
        }
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids);
    }

    private static String positionNames(RuleBook book, List<String> ids) {
        if (!book.hasPositions()) {
            return "";
        }
        return String.join(
                "·",
                ids.stream()
                        .map(id -> book.position(id).map(Position::name).orElse(id))
                        .toList());
    }

    private static String namesOf(List<Member> members) {
        return String.join("·", members.stream().map(Member::name).toList());
    }

    private void fillPeriod(RosterSession session, ToolInput input, Turn turn) {
        Optional<LocalDate> from = RosterDesk.optionalDate(input, "from");
        Optional<LocalDate> to = RosterDesk.optionalDate(input, "to");
        if (from.isEmpty() && to.isEmpty()) {
            return;
        }
        LocalDate start = from.orElse(session.start);
        LocalDate end = to.orElse(from.isPresent() ? from.get() : session.end);
        if (start == null || end == null) {
            turn.problems.add("근무표 첫날과 마지막 날을 함께 알려 주세요.");
            return;
        }
        if (end.isBefore(start)) {
            turn.problems.add(RosterErrorSentences.of(new InvalidRosterException(Reason.PERIOD_ORDER, "period")));
            return;
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > limits.maxPeriodDays()) {
            turn.problems.add(RosterErrorSentences.of(
                    new InvalidRosterException(Reason.PERIOD_TOO_LONG, "period", limits.maxPeriodDays())));
            return;
        }
        session.start = start;
        session.end = end;
        session.done.add(Step.PERIOD);
        int before = session.dayNeeds.size();
        session.dayNeeds.removeIf(
                need -> need.date().isBefore(start) || need.date().isAfter(end));
        if (session.dayNeeds.size() != before) {
            session.done.remove(Step.DAY_DEMAND);
        }
        if (!session.answered(Step.DEADLINE)) {
            // 기본 마감은 첫날을 따른다 — 다시 센다. 정한 마감이 새 기간과 맞지 않으면 방식 채우기 끝에서 다시 묻는다.
            session.deadline = null;
        }
        turn.filled.add("기간 " + RosterDesk.period(start, end));
    }

    private void fillMode(ToolContext context, RosterSession session, ToolInput input, Set<Step> keep, Turn turn) {
        Optional<String> mode = input.text("mode").filter(text -> !text.isBlank());
        if (mode.isPresent()) {
            RosterMode chosen;
            try {
                chosen = RosterMode.valueOf(mode.get().strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                throw ToolRejectedException.invalidInput("mode is DIRECT or REQUESTS");
            }
            session.mode = chosen;
            session.done.add(Step.MODE);
            if (chosen == RosterMode.DIRECT) {
                session.deadline = null;
                session.done.remove(Step.DEADLINE);
            }
            turn.filled.add(modeLabel(chosen));
        }
        if (keep.contains(Step.MODE)) {
            if (session.mode == null) {
                session.mode = defaultMode(session);
            }
            session.done.add(Step.MODE);
            turn.filled.add(modeLabel(session.mode));
        }
        ZoneId zone = desk.zoneOf(context);
        Optional<String> deadline = input.text("deadline").filter(text -> !text.isBlank());
        if (deadline.isPresent()) {
            Instant at;
            try {
                at = LocalDateTime.parse(deadline.get().strip(), LOCAL)
                        .atZone(zone)
                        .toInstant();
            } catch (DateTimeException invalid) {
                throw ToolRejectedException.invalidInput("deadline is YYYY-MM-DD HH:mm");
            }
            if (session.mode != RosterMode.REQUESTS) {
                session.mode = RosterMode.REQUESTS;
                session.done.add(Step.MODE);
            }
            if (!validDeadline(session, at, zone)) {
                turn.problems.add(
                        RosterErrorSentences.of(new InvalidRosterException(Reason.INVALID_DEADLINE, "deadline")));
            } else {
                session.deadline = at;
                session.done.add(Step.DEADLINE);
                turn.filled.add("신청 마감 " + deadlineLabel(at, zone));
            }
        }
        if (keep.contains(Step.DEADLINE) && session.mode == RosterMode.REQUESTS) {
            if (session.deadline == null) {
                defaultDeadline(session, zone).ifPresent(at -> session.deadline = at);
            }
            if (session.deadline != null) {
                session.done.add(Step.DEADLINE);
                turn.filled.add("신청 마감 " + deadlineLabel(session.deadline, zone));
            }
        }
        if (session.deadline != null && session.start != null && !validDeadline(session, session.deadline, zone)) {
            session.deadline = null;
            session.done.remove(Step.DEADLINE);
        }
    }

    private boolean validDeadline(RosterSession session, Instant at, ZoneId zone) {
        if (session.start == null) {
            return at.isAfter(desk.clock().instant());
        }
        try {
            Roster.requireDeadline(at, session.start, zone, desk.clock().instant());
            return true;
        } catch (InvalidRosterException invalid) {
            return false;
        }
    }

    private void fillDayNeeds(
            RosterSession session, ToolInput input, Set<Step> keep, Optional<RuleBook> book, Turn turn) {
        List<String> said = input.texts("day_demand");
        if (!said.isEmpty()) {
            if (book.isEmpty() || session.start == null) {
                turn.problems.add("특정 날 인원은 근무 규칙과 기간을 정한 뒤에 알려 주세요.");
            } else {
                Set<LocalDate> holidaySet = holidays.between(session.start, session.end);
                for (String token : said) {
                    dayNeedOf(session, book.get(), holidaySet, token, turn).ifPresent(need -> {
                        session.dayNeeds.removeIf(existing -> existing.date().equals(need.date())
                                && existing.shiftId().equals(need.shiftId())
                                && java.util.Objects.equals(existing.positionId(), need.positionId()));
                        session.dayNeeds.add(need);
                        session.dayNeeds.sort(Comparator.comparing(DayNeed::date));
                        session.done.add(Step.DAY_DEMAND);
                        turn.filled.add(RosterDesk.dayLabel(need.date()) + " "
                                + RosterDesk.cellLabel(book.get(), need.shiftId(), need.positionId()) + " "
                                + need.count() + "명");
                    });
                }
            }
        }
        if (keep.contains(Step.DAY_DEMAND)) {
            session.done.add(Step.DAY_DEMAND);
            if (session.dayNeeds.isEmpty()) {
                turn.filled.add("특정 날 인원 없음");
            }
        }
    }

    private static Optional<DayNeed> dayNeedOf(
            RosterSession session, RuleBook book, Set<LocalDate> holidaySet, String token, Turn turn) {
        String[] parts = token.split("\\|");
        if (parts.length < 3 || parts.length > 4) {
            throw ToolRejectedException.invalidInput("day_demand is DATE|SHIFT[|POSITION]|COUNT");
        }
        LocalDate date = RosterDesk.dateOf(parts[0]);
        if (date.isBefore(session.start) || date.isAfter(session.end)) {
            turn.problems.add(RosterErrorSentences.of(new InvalidRosterException(Reason.DATE_OUTSIDE_PERIOD, "date")));
            return Optional.empty();
        }
        Optional<ShiftType> shift = RuleWords.shiftIn(book, parts[1]);
        if (shift.isEmpty()) {
            turn.problems.add("‘" + parts[1].strip() + "’ 근무 시간대를 찾지 못했어요.");
            return Optional.empty();
        }
        boolean holiday = holidaySet.contains(date);
        String positionId = null;
        if (parts.length == 4) {
            Optional<Position> position = RuleWords.positionIn(book, parts[2]);
            if (position.isEmpty() || !book.hasPositions()) {
                turn.problems.add("‘" + parts[2].strip() + "’ 포지션을 찾지 못했어요.");
                return Optional.empty();
            }
            positionId = position.get().id();
        } else if (book.hasPositions()) {
            List<String> used = book.positions().stream()
                    .map(Position::id)
                    .filter(id -> book.baseDemand(date, holiday, shift.get().id(), id) > 0)
                    .toList();
            if (book.positions().size() == 1) {
                positionId = book.positions().getFirst().id();
            } else if (used.size() == 1) {
                positionId = used.getFirst();
            } else {
                turn.problems.add(RosterDesk.dayLabel(date) + " "
                        + new QuotedTitle(shift.get().name()).withTopicParticle() + " 어느 포지션이에요?");
                return Optional.empty();
            }
        }
        String count = parts[parts.length - 1].strip();
        int value;
        try {
            int number = Integer.parseInt(count.startsWith("+") ? count.substring(1) : count);
            value = count.startsWith("+") || count.startsWith("-")
                    ? book.baseDemand(date, holiday, shift.get().id(), positionId) + number
                    : number;
        } catch (NumberFormatException invalid) {
            throw ToolRejectedException.invalidInput("COUNT is N, +N or -N");
        }
        if (value < 0 || value > DayDemand.MAX_COUNT) {
            turn.problems.add(RosterErrorSentences.of(new InvalidRosterException(Reason.INVALID_COUNT, "count")));
            return Optional.empty();
        }
        return Optional.of(new DayNeed(date, shift.get().id(), positionId, value));
    }

    // ---- 근무 규칙과 기본값 ----

    /** 고른 근무 규칙 — 그사이 지웠으면 고르기부터 다시. */
    Optional<RuleBook> bookOf(RosterSession session, Turn turn) {
        if (session.rule == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(templates
                    .get(session.userId, session.teamId, session.rule.templateId())
                    .body());
        } catch (RosterTemplateNotFoundException gone) {
            session.rule = null;
            session.ruleShown = false;
            turn.problems.add("고른 근무 규칙을 찾지 못했어요. 다시 골라 주세요.");
            return Optional.empty();
        }
    }

    /** 지난 근무표 — 이 모임의 지우지 않은 근무표 중 가장 늦게 시작하는 것. */
    private Optional<RosterSummary> lastRoster(RosterSession session) {
        return rosters.listByTeam(session.teamId).stream()
                .max(Comparator.comparing(
                        (RosterSummary summary) -> summary.roster().startDate()));
    }

    /** 지난 근무표의 근무할 회원 멤버와 포지션(떠나지 않은 사람). 임시 멤버는 그 근무표에만 있어 다음 근무표로 이어지지 않는다. */
    private Map<UUID, List<String>> lastPositions(RosterSession session) {
        Map<UUID, List<String>> found = new LinkedHashMap<>();
        lastRoster(session)
                .flatMap(summary -> rosters.snapshot(summary.roster().id()))
                .ifPresent(snapshot -> snapshot.members().stream()
                        .filter(member -> !member.left() && !member.guest())
                        .forEach(member -> found.put(member.accountId(), member.positionIds())));
        return found;
    }

    /** 배정 방식 기본값 — 지난 근무표와 같게, 처음이면 신청 받기. */
    private RosterMode defaultMode(RosterSession session) {
        return lastRoster(session).map(summary -> summary.roster().mode()).orElse(RosterMode.REQUESTS);
    }

    /** 신청 마감 기본값 — 첫날 7일 전 18시, 그것이 지났으면 첫날 전날 18시, 그것도 지났으면 없다(묻는다). */
    Optional<Instant> defaultDeadline(RosterSession session, ZoneId zone) {
        if (session.start == null) {
            return Optional.empty();
        }
        Instant now = desk.clock().instant();
        for (int daysBefore : new int[] {7, 1}) {
            Instant at = session.start
                    .minusDays(daysBefore)
                    .atTime(18, 0)
                    .atZone(zone)
                    .toInstant();
            if (at.isAfter(now)) {
                return Optional.of(at);
            }
        }
        return Optional.empty();
    }

    /**
     * 근무할 멤버 기본값(2단계) — 지난 근무표의 멤버·포지션(지금 모임에 있는 사람), 처음이면 모임 전원·모든 포지션. 상한(20명)을 넘으면 채우지 않고
     * 묻는다.
     */
    private void ensureDefaults(RosterSession session, Optional<RuleBook> book) {
        if (!session.members.isEmpty() || session.membersFrom != null || book.isEmpty()) {
            return;
        }
        Map<UUID, String> people = teamPeople(session);
        Map<UUID, List<String>> last = lastPositions(session);
        List<Member> members = new ArrayList<>();
        if (!last.isEmpty()) {
            last.forEach((userId, positions) -> {
                if (!people.containsKey(userId)) {
                    return;
                }
                List<String> kept = positions.stream()
                        .filter(id -> book.get().position(id).isPresent())
                        .toList();
                members.add(
                        kept.isEmpty()
                                ? defaultPositions(userId, people.get(userId), book.get(), true)
                                : new Member(userId, people.get(userId), kept, true, null));
            });
            session.membersFrom = "LAST_ROSTER";
        } else {
            people.forEach((userId, name) -> members.add(defaultPositions(userId, name, book.get(), true)));
            session.membersFrom = "TEAM";
        }
        if (members.size() > limits.maxMembers()) {
            session.membersFrom = "TOO_MANY";
            return;
        }
        session.members = members;
    }

    /**
     * 근무 규칙이 정해진 뒤 맞춘다 — 근무 규칙 전에 말한 포지션을 id로, 근무 규칙에 없는 포지션은 빼고(그 멤버만 다시 묻는다), 근무 규칙에 없는
     * 근무 시간대·포지션의 특정 날 인원은 뺀다(그 단계만 다시 묻는다).
     */
    private void reconcile(RosterSession session, RuleBook book, Turn turn) {
        Map<UUID, List<String>> last = null;
        for (int i = 0; i < session.members.size(); i++) {
            Member member = session.members.get(i);
            if (member.saidPositions() != null) {
                Optional<List<String>> ids = positionIds(book, member.saidPositions(), turn);
                session.members.set(
                        i,
                        ids.map(found -> new Member(member.userId(), member.name(), found, true, null))
                                .orElse(new Member(member.userId(), member.name(), List.of(), false, null)));
                continue;
            }
            List<String> kept = member.positions().stream()
                    .filter(id -> book.position(id).isPresent())
                    .toList();
            if (book.positions().size() <= 1) {
                session.members.set(i, defaultPositions(member.userId(), member.name(), book, true));
            } else if (!member.positionsKnown() && member.positions().isEmpty()) {
                if (last == null) {
                    last = lastPositions(session);
                }
                List<String> before = last.getOrDefault(member.userId(), List.of()).stream()
                        .filter(id -> book.position(id).isPresent())
                        .toList();
                session.members.set(
                        i,
                        before.isEmpty()
                                ? new Member(member.userId(), member.name(), List.of(), false, null)
                                : new Member(member.userId(), member.name(), before, true, null));
            } else if (kept.size() != member.positions().size() || (member.positionsKnown() && kept.isEmpty())) {
                session.members.set(i, new Member(member.userId(), member.name(), kept, !kept.isEmpty(), null));
            }
        }
        int before = session.dayNeeds.size();
        session.dayNeeds.removeIf(
                need -> book.shifts().stream().noneMatch(shift -> shift.id().equals(need.shiftId()))
                        || (book.hasPositions()
                                ? need.positionId() == null
                                        || book.position(need.positionId()).isEmpty()
                                : need.positionId() != null));
        if (session.dayNeeds.size() != before) {
            session.done.remove(Step.DAY_DEMAND);
        }
    }

    // ---- 다음에 물을 것 ----

    /** 기본 순서에서 아직 답하지 않은 첫 단계. 모두 찼으면 {@link Step#CONFIRM}. */
    static Step next(RosterSession session, Optional<RuleBook> book) {
        List<Step> left = missing(session, book);
        return left.isEmpty() ? Step.CONFIRM : left.getFirst();
    }

    /** 아직 답하지 않은 단계 전부, 기본 순서로. 근무 규칙을 새로 만드는 중이면 그 단계들이 앞에 온다. */
    static List<Step> missing(RosterSession session, Optional<RuleBook> book) {
        List<Step> left = new ArrayList<>();
        if (book.isEmpty()) {
            if (session.draft == null) {
                left.add(Step.RULE);
            } else {
                RuleDraft draft = session.draft;
                if (draft.shifts.isEmpty() || !session.answered(Step.SHIFTS)) {
                    left.add(Step.SHIFTS);
                }
                if (draft.shifts.isEmpty() || !missingDemand(draft).isEmpty() || !session.answered(Step.DEMAND)) {
                    left.add(Step.DEMAND);
                }
                if (draft.positions == null || !session.answered(Step.POSITIONS)) {
                    left.add(Step.POSITIONS);
                }
                if (!session.answered(Step.CONDITIONS)) {
                    left.add(Step.CONDITIONS);
                }
                left.add(Step.RULE_CONFIRM);
            }
        }
        boolean positionsMissing = session.members.stream().anyMatch(member -> !member.positionsKnown());
        if (session.members.isEmpty() || !session.answered(Step.MEMBERS) || positionsMissing) {
            left.add(Step.MEMBERS);
        }
        if (session.start == null || !session.answered(Step.PERIOD)) {
            left.add(Step.PERIOD);
        }
        if (session.mode == null || !session.answered(Step.MODE)) {
            left.add(Step.MODE);
        }
        if (session.mode != RosterMode.DIRECT && (session.deadline == null || !session.answered(Step.DEADLINE))) {
            left.add(Step.DEADLINE);
        }
        if (!session.answered(Step.DAY_DEMAND)) {
            left.add(Step.DAY_DEMAND);
        }
        return left;
    }

    // ---- 다음으로 ----

    /**
     * 채운 뒤 다음으로 — 기본값을 채우고(멤버·방식·마감), 다음 단계를 정하고, 그 단계에 들어설 때의 카드(근무 규칙 고르기·적용되는 근무 규칙·근무 조건
     * 브리핑·근무할 멤버)를 남기고, 세션을 저장한다. 모델에게는 채운 것·막힌 것·물을 말·남은 단계를 돌려준다.
     */
    ToolOutput advance(ToolContext context, RosterSession session, Turn turn, boolean fresh) {
        Optional<RuleBook> book = bookOf(session, turn);
        book.ifPresent(found -> reconcile(session, found, turn));
        List<RosterTemplate> all = templates.list(session.userId, session.teamId);
        if (book.isEmpty() && session.draft == null && all.isEmpty()) {
            session.draft = new RuleDraft();
            turn.intro = session.teamName + "에는 아직 근무 규칙이 없어요. 하나씩 정해 볼게요.";
        }
        Step next = next(session, book);
        ZoneId zone = desk.zoneOf(context);
        if (next == Step.MEMBERS) {
            ensureDefaults(session, book);
        }
        if (next == Step.MODE && session.mode == null) {
            session.mode = defaultMode(session);
        }
        if (next == Step.DEADLINE && session.deadline == null) {
            defaultDeadline(session, zone).ifPresent(at -> session.deadline = at);
        }
        boolean entering = next != session.asked || turn.force;
        boolean onCard = false;
        if (book.isPresent() && !session.ruleShown) {
            ruleCard(context, session, book.get());
            session.ruleShown = true;
        }
        String ask;
        String callNext = null;
        if (turn.firstQuestion != null) {
            ask = turn.firstQuestion;
            onCard = true;
        } else {
            switch (next) {
                case RULE -> {
                    if (entering) {
                        askRule(context, session, all, "어느 근무 규칙으로 만들까요?", turn);
                    }
                    ask = "어느 근무 규칙으로 만들까요?";
                    onCard = true;
                }
                case SHIFTS -> ask = "근무 시간대를 알려 주세요. 예: 오픈 7시~3시, 마감 3시~11시";
                case DEMAND -> ask =
                        String.join("·", missingDemand(session.draft)) + "의 평일·주말 인원을 알려 주세요. 예: 평일 2명 · 주말 3명";
                case POSITIONS -> ask = "포지션을 나눠서 짤까요? 예: 바리스타·캐셔. 없으면 ‘없어요’라고 해 주세요.";
                case CONDITIONS -> {
                    if (entering || turn.conditionsChanged) {
                        briefCard(context, session);
                    }
                    ask = "근무 조건은 카드의 기본값으로 둘게요. 바꿀 것만 말해 주세요. 없으면 ‘그대로’라고 해 주세요.";
                    onCard = true;
                }
                case RULE_CONFIRM -> {
                    ask = "근무 규칙을 다 정했어요. 확인 카드에서 저장해 주세요.";
                    callNext = "roster_rule_confirm";
                }
                case MEMBERS -> {
                    ask = membersAsk(session, book);
                    if (!session.members.isEmpty() && (entering || turn.membersChanged)) {
                        membersCard(context, session, book.orElseThrow(), ask);
                        onCard = true;
                    }
                }
                case PERIOD -> ask = session.start == null
                        ? "언제 근무표를 만들까요? 예: 12월, 다음 2주"
                        : "지금은 " + RosterDesk.period(session.start, session.end) + "이에요. 언제로 할까요?";
                case MODE -> ask = "직접 짤까요, 멤버에게 신청을 받을까요?"
                        + lastRoster(session)
                                .map(last ->
                                        " 지난 근무표는 ‘" + modeLabel(last.roster().mode()) + "’였어요.")
                                .orElse("");
                case DEADLINE -> ask = session.deadline == null
                        ? "신청 마감을 언제로 할까요? 근무표 첫날 전이어야 해요."
                        : deadlineLabel(session.deadline, zone) + "까지 신청을 받을게요. 바꿀까요?";
                case DAY_DEMAND -> ask = dayDemandAsk(session, book);
                case CONFIRM -> {
                    ask = "다 정했어요. 확인 카드를 만들게요.";
                    callNext = "roster_confirm";
                }
                default -> throw new IllegalStateException("unexpected step " + next);
            }
        }
        List<Step> left = missing(session, book);
        session.asked = next;
        session.lastAsk = ask;
        session.missing = left.stream().map(Step::name).toList();
        session.updatedAt = desk.clock().instant();
        sessions.save(context.conversationId(), session);

        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("session", fresh ? "started" : "continued");
        notes.put("group", session.teamName);
        if (turn.intro != null) {
            notes.put("say_first", turn.intro);
        }
        if (!turn.filled.isEmpty()) {
            notes.put("filled", turn.filled);
        }
        if (!turn.problems.isEmpty()) {
            notes.put("problems", turn.problems);
        }
        notes.put("ask", ask);
        if (onCard) {
            notes.put("on_card", "a card under your answer shows it; do not list it");
        }
        notes.put("steps_left", session.missing);
        if (callNext != null) {
            notes.put("call_next", callNext);
        }
        return new ToolOutput(List.of(), notes);
    }

    private String membersAsk(RosterSession session, Optional<RuleBook> book) {
        if ("TOO_MANY".equals(session.membersFrom) && session.members.isEmpty()) {
            return "근무할 멤버를 알려 주세요. 근무표 하나에는 최대 " + limits.maxMembers() + "명까지 넣을 수 있어요.";
        }
        List<Member> unknown = session.members.stream()
                .filter(member -> !member.positionsKnown())
                .toList();
        if (!unknown.isEmpty() && book.isPresent()) {
            String names = namesOf(unknown);
            return new QuotedTitle(names).withTopicParticle() + " 어떤 포지션을 할 수 있어요? 예: "
                    + String.join(
                            "·",
                            book.get().positions().stream()
                                    .map(Position::name)
                                    .limit(2)
                                    .toList())
                    + ". 모두 된다면 ‘모두’라고 해 주세요.";
        }
        String from = "LAST_ROSTER".equals(session.membersFrom) ? "지난 근무표와 같게 " : "";
        return "근무할 멤버는 " + from + session.members.size() + "명이에요. 빼거나 더할 사람, 포지션이 다른 사람만 말해 주세요. 없으면 ‘그대로’라고 해 주세요.";
    }

    private String dayDemandAsk(RosterSession session, Optional<RuleBook> book) {
        String ask = "평일·주말과 다르게 해야 하는 날이 있어요? 예: 24일 오픈 1명 더. 없으면 ‘없어요’라고 해 주세요.";
        if (session.start == null || book.isEmpty()) {
            return ask;
        }
        List<LocalDate> inPeriod =
                holidays.between(session.start, session.end).stream().sorted().toList();
        if (inPeriod.isEmpty()) {
            return ask;
        }
        String as =
                switch (book.get().holidayMode()) {
                    case WEEKEND -> "주말과 같게";
                    case WEEKDAY -> "평일과 같게";
                    case NONE -> "근무 없이";
                };
        String days =
                String.join("·", inPeriod.stream().map(RosterDesk::dayLabel).toList());
        return ask + " 기간 안 공휴일(" + days + ")은 근무 규칙대로 " + as + " 들어가요.";
    }

    // ---- 카드 ----

    /** 근무 규칙 고르기 카드(1단계) — 규칙마다 이름 + 요약 한 줄과 "새로 만들기". */
    private void askRule(
            ToolContext context, RosterSession session, List<RosterTemplate> found, String question, Turn turn) {
        List<RosterDesk.Choice> choices = new ArrayList<>();
        found.stream()
                .skip(Math.max(0, found.size() - MAX_RULE_CHOICES))
                .forEach(template -> choices.add(new RosterDesk.Choice(
                        template.name() + " · " + RuleWords.summary(template.body()),
                        RosterDesk.quoted(template.name()) + " 근무 규칙으로 할게요")));
        choices.add(new RosterDesk.Choice("새로 만들기", "근무 규칙을 새로 만들게요"));
        desk.choose(
                context,
                question,
                choices,
                desk.json()
                        .createObjectNode()
                        .put("screen", "roster_rule_list")
                        .put("teamId", session.teamId.toString()),
                screen("roster_create_form", session).put("step", "RULE").set("prefill", prefill(session, null)));
        if (!question.equals("어느 근무 규칙으로 만들까요?")) {
            turn.firstQuestion = question;
        }
    }

    /** 적용되는 근무 규칙 카드 — 이름 + 세 줄, [자세히](근무 규칙 화면) · [다른 규칙](고르기로). */
    private void ruleCard(ToolContext context, RosterSession session, RuleBook book) {
        ObjectNode payload = payloadOf(session);
        ObjectNode shown = shownOf(payload, session)
                .put("templateId", session.rule.templateId().toString())
                .put("name", session.rule.name());
        ArrayNode lines = shown.putArray("lines");
        RuleWords.lines(book).forEach(lines::add);
        shown.putArray("options").addObject().put("label", "다른 규칙").put("reply", "다른 근무 규칙으로 할게요");
        shown.set(
                "open",
                screen("roster_rule_detail", session)
                        .put("templateId", session.rule.templateId().toString()));
        shown.set(
                "edit",
                screen("roster_rule_form", session)
                        .put("templateId", session.rule.templateId().toString()));
        desk.actions().offer(context, RosterSessionCards.RULE, payload, "‘" + session.rule.name() + "’ 근무 규칙을 써요");
    }

    /** 근무 조건 브리핑 카드(1-d) — 전 항목과 기본값, 바꾼 것 표시. */
    private void briefCard(ToolContext context, RosterSession session) {
        ObjectNode payload = payloadOf(session);
        boolean night = nightIn(session.draft);
        ObjectNode shown = shownOf(payload, session).put("question", "바꿀 것만 말해 주세요. 없으면 ‘그대로’.");
        shown.set("groups", RuleWords.briefing(session.draft.conditions, night));
        shown.putArray("options").addObject().put("label", "그대로").put("reply", "근무 조건은 그대로요");
        ObjectNode form = ruleForm(session);
        shown.set("open", form);
        shown.set("edit", form.deepCopy());
        desk.actions().offer(context, RosterSessionCards.BRIEF, payload, "근무 조건 기본값");
    }

    /** 근무할 멤버 카드(2단계) — 기본 멤버와 각자 포지션. */
    private void membersCard(ToolContext context, RosterSession session, RuleBook book, String question) {
        ObjectNode payload = payloadOf(session);
        ObjectNode shown = shownOf(payload, session)
                .put("question", question)
                .put("from", session.membersFrom)
                .put("memberCount", session.members.size())
                .put("maxMembers", limits.maxMembers());
        ArrayNode rows = shown.putArray("members");
        session.members.forEach(member -> {
            ObjectNode row = rows.addObject()
                    .put("userId", member.userId().toString())
                    .put("name", member.name())
                    .put("positionsKnown", member.positionsKnown());
            ArrayNode positions = row.putArray("positions");
            member.positions().forEach(id -> book.position(id)
                    .ifPresent(position ->
                            positions.addObject().put("id", position.id()).put("name", position.name())));
        });
        shown.put("guestCount", session.guests.size());
        ArrayNode guestRows = shown.putArray("guests");
        session.guests.forEach(guest -> {
            ObjectNode row =
                    guestRows.addObject().put("name", guest.name()).put("weeklyMaxDays", guest.weeklyMaxDays());
            ArrayNode positions = row.putArray("positions");
            guestPositionIds(book, guest).forEach(id -> book.position(id)
                    .ifPresent(position ->
                            positions.addObject().put("id", position.id()).put("name", position.name())));
        });
        shown.putArray("options").addObject().put("label", "그대로").put("reply", "근무할 멤버는 그대로요");
        ObjectNode form = screen("roster_create_form", session).put("step", "MEMBERS");
        form.set("prefill", prefill(session, book));
        shown.set("open", form);
        shown.set("edit", form.deepCopy());
        desk.actions().offer(context, RosterSessionCards.MEMBERS, payload, "근무할 멤버 " + session.members.size() + "명");
    }

    ObjectNode payloadOf(RosterSession session) {
        return desk.json().createObjectNode().put("session", session.id.toString());
    }

    ObjectNode shownOf(ObjectNode payload, RosterSession session) {
        return payload.putObject("shown")
                .put("sessionId", session.id.toString())
                .put("teamId", session.teamId.toString())
                .put("teamName", session.teamName);
    }

    /** 모임의 화면 — {@code {"screen": …, "teamId": …}}. */
    ObjectNode screen(String screen, RosterSession session) {
        return desk.json().createObjectNode().put("screen", screen).put("teamId", session.teamId.toString());
    }

    /** 근무 규칙 폼을 세션의 초안으로({@code roster_rule_form} + {@code prefill{name, rules}}). 저장한 초안이면 그 근무 규칙 id도. */
    ObjectNode ruleForm(RosterSession session) {
        ObjectNode form = screen("roster_rule_form", session);
        if (session.draft.savedTemplateId != null) {
            form.put("templateId", session.draft.savedTemplateId.toString());
        }
        ObjectNode prefill = form.putObject("prefill").put("name", ruleName(session));
        try {
            prefill.set("rules", RuleWords.json(RuleWords.bookOf(session.draft)));
        } catch (InvalidRuleBookException incomplete) {
            prefill.putNull("rules");
        }
        return form;
    }

    String ruleName(RosterSession session) {
        if (session.draft != null && session.draft.name != null) {
            return session.draft.name;
        }
        String name = session.teamName + " 근무 규칙";
        return name.codePointCount(0, name.length()) > RosterTemplate.MAX_NAME_LENGTH ? "근무 규칙" : name;
    }

    private static boolean nightIn(RuleDraft draft) {
        return draft.shifts.stream()
                .anyMatch(shift -> ShiftType.of("probe", shift.name(), "X", shift.start(), shift.end(), 0, null, null)
                        .night());
    }

    /**
     * 새 일정 폼의 근무표 단계에 채울 값 — 근무표 만들기 API(POST /v1/teams/{teamId}/rosters)의 본문과 같은 모양. 아직 정하지 않은 칸은 비어 있다.
     */
    ObjectNode prefill(RosterSession session, RuleBook book) {
        ObjectNode prefill = desk.json().createObjectNode();
        prefill.put("title", session.start == null ? null : titleOf(session.start, session.end));
        prefill.put("startDate", session.start == null ? null : session.start.toString());
        prefill.put("endDate", session.end == null ? null : session.end.toString());
        prefill.put("mode", session.mode == null ? null : session.mode.name());
        prefill.put(
                "templateId",
                session.rule == null ? null : session.rule.templateId().toString());
        prefill.put("requestDeadline", session.deadline == null ? null : session.deadline.toString());
        ArrayNode members = prefill.putArray("members");
        session.members.forEach(member -> {
            ObjectNode row = members.addObject().put("userId", member.userId().toString());
            ArrayNode positions = row.putArray("positionIds");
            member.positions().forEach(positions::add);
        });
        ArrayNode guests = prefill.putArray("guests");
        session.guests.forEach(guest -> {
            ObjectNode row = guests.addObject().put("name", guest.name()).put("weeklyMaxDays", guest.weeklyMaxDays());
            ArrayNode positions = row.putArray("positionIds");
            guestPositionIds(book, guest).forEach(positions::add);
        });
        ArrayNode needs = prefill.putArray("dayDemands");
        session.dayNeeds.forEach(need -> needs.addObject()
                .put("date", need.date().toString())
                .put("shiftId", need.shiftId())
                .put("positionId", need.positionId())
                .put("count", need.count()));
        return prefill;
    }

    // ---- 근무표 만들기 입력 ----

    /** 세션 값으로 근무표 만들기 입력 — 앱의 근무표 1·2장과 같은 입력이다. 꼭 정할 것이 다 찬 뒤에만 부른다. */
    NewRoster newRoster(RosterSession session, RuleBook book, ZoneId zone) {
        return new NewRoster(
                titleOf(session.start, session.end),
                session.start,
                session.end,
                session.mode,
                session.rule.templateId(),
                session.mode == RosterMode.REQUESTS ? session.deadline : null,
                session.members.stream()
                        .map(member -> new MemberInput(member.userId(), member.positions(), null))
                        .toList(),
                session.dayNeeds.stream()
                        .map(need -> new DayDemand(need.date(), need.shiftId(), need.positionId(), need.count()))
                        .toList(),
                null,
                null,
                null,
                zone.getId(),
                session.guests.stream()
                        .map(guest ->
                                new GuestInput(guest.name(), guestPositionIds(book, guest), guest.weeklyMaxDays()))
                        .toList(),
                List.of());
    }

    /** "12월 근무표"(한 달 전체), 아니면 "12월 1일~14일 근무표". */
    static String titleOf(LocalDate start, LocalDate end) {
        boolean wholeMonth = start.getDayOfMonth() == 1 && end.equals(start.withDayOfMonth(start.lengthOfMonth()));
        return (wholeMonth ? start.getMonthValue() + "월" : RosterDesk.period(start, end)) + " 근무표";
    }

    static String modeLabel(RosterMode mode) {
        return mode == RosterMode.DIRECT ? "직접 배정" : "신청 받기";
    }

    /** "11월 24일(화) 18:00". */
    static String deadlineLabel(Instant at, ZoneId zone) {
        LocalDateTime local = LocalDateTime.ofInstant(at, zone);
        return RosterDesk.dayLabel(local.toLocalDate()) + " " + local.toLocalTime();
    }

    // ---- 지시문 줄 ----

    /**
     * 지시문 끝에 붙는 세션 줄 — 매 턴 서버가 준다(모델의 기억에 기대지 않는다, 맡긴 에이전트는 앞 대화가 없다). 정한 것과 남은 단계, 마지막으로 물은
     * 단계뿐이다. 세션이 없으면 비어 있다.
     *
     * <p><b>사람이 쓴 이름은 싣지 않는다</b> — 멤버 닉네임·모임 이름·근무 규칙 이름·마지막 질문 글(닉네임이 들 수 있다)은 남이 지을 수 있는 글이고,
     * 지시문 자리에 들어가면 모델이 지시로 읽을 수 있다. 수와 정했는지만 싣고, 이름은 모델이 도구 결과(세션 도구의 덧말)에서 자료로 받는다.
     */
    Optional<String> describe(UUID conversationId, UUID userId, ZoneId zone) {
        return sessions.of(conversationId, userId).map(session -> {
            List<String> parts = new ArrayList<>();
            parts.add("group chosen");
            if (session.rule != null) {
                parts.add("rule chosen");
            } else if (session.draft != null) {
                parts.add("new rule draft (" + session.draft.shifts.size() + " shifts"
                        + (session.draft.positions == null ? "" : ", " + session.draft.positions.size() + " positions")
                        + ")");
            }
            if (session.start != null) {
                parts.add("period " + RosterDesk.period(session.start, session.end));
            }
            if (!session.members.isEmpty()) {
                parts.add("members " + session.members.size());
            }
            if (!session.guests.isEmpty()) {
                parts.add("temporary members " + session.guests.size());
            }
            if (session.mode != null && session.answered(Step.MODE)) {
                parts.add("mode " + modeLabel(session.mode));
            }
            if (session.deadline != null && session.answered(Step.DEADLINE)) {
                parts.add("deadline " + deadlineLabel(session.deadline, zone));
            }
            if (session.answered(Step.DAY_DEMAND)) {
                parts.add("special days " + session.dayNeeds.size());
            }
            String line = PROMPT_HEAD + " " + String.join(" · ", parts) + ". Steps left: "
                    + (session.missing.isEmpty() ? "none" : String.join(", ", session.missing)) + ".";
            return session.lastAsk == null || session.asked == null
                    ? line
                    : line + " Last question was about " + session.asked.name() + ".";
        });
    }

    // ---- 이 세션이 끝나거나 되돌아갈 때 ----

    /** 사전 점검에서 모자라면 근무할 멤버 단계로 되돌린다(값은 그대로, 다시 보이고 묻는다). */
    void backToMembers(UUID conversationId, UUID userId) {
        sessions.of(conversationId, userId).ifPresent(session -> {
            session.done.remove(Step.MEMBERS);
            session.asked = null;
            session.missing = new ArrayList<>(session.missing);
            if (!session.missing.contains(Step.MEMBERS.name())) {
                session.missing.addFirst(Step.MEMBERS.name());
            }
            session.updatedAt = desk.clock().instant();
            sessions.save(conversationId, session);
        });
    }

    RosterSessions sessions() {
        return sessions;
    }

    RosterDesk desk() {
        return desk;
    }

    /** 기본값에서 바꾼 근무 조건의 줄 — 1-e 카드가 바뀐 항목만 강조한다. */
    static List<String> changedLines(RuleDraft draft) {
        return draft.conditions.stream().map(RuleWords::conditionLine).toList();
    }
}
