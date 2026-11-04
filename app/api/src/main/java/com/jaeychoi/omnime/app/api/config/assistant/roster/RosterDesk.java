package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.ActionCards;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.app.api.config.assistant.MemberNames;
import com.jaeychoi.omnime.app.api.controller.RosterErrorSentences;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ask.RosterAskNotFoundException;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.manage.RosterConversionUnconfirmedException;
import com.jaeychoi.omnime.domain.roster.manage.RosterEditBreaksConditionsException;
import com.jaeychoi.omnime.domain.roster.publish.RosterWarningsUnconfirmedException;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.swap.InvalidRosterSwapException;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapBreaksConditionsException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapNotFoundException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapStateException;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;
import com.jaeychoi.omnime.domain.roster.view.RosterCards;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무 에이전트의 도구들이 함께 쓰는 창구(기획 2026-10-30 Omni 근무 에이전트). <b>정해진 규칙은 여기 코드가 가른다</b> — 어느 근무표인지, 모임장인지,
 * 근무하는 사람인지, 이름이 누구인지, 범위 말("이번 주 내내", "주말마다")의 날짜. 지시문은 결과를 말로 옮기기만 한다.
 *
 * <p><b>근무표 찾기</b>는 앱의 근무표 카드({@link ListRosterCards})와 같은 눈이다 — 모임장은 그 모임의 근무표 전부, 멤버는 자기가 근무하는
 * 근무표만. 날짜가 있으면 그날이 든 근무표, 없으면 오늘이 든 것 하나. 둘 이상 남으면 고르기 카드 하나로 그것만 묻는다(2-6절). <b>기간이 끝난 게시
 * 근무표</b>도 같은 눈으로 찾는다(앱 카드 목록은 수만 센다) — 보기({@link Need#reachesFinished})에서만, 날짜·기간을 말했을 때만 고른다
 * ("지난달 근무 몇 번이었어?"). 바꾸는 일은 끝난 근무표를 찾지 않는다.
 *
 * <p><b>이름</b>은 그 근무표의 근무할 멤버에 맞춘다. 모임장은 늘 이름을 보고, 멤버에게는 차단 관계인 사람이 "멤버"로 보인다 — 앱의 근무표 화면과
 * 같다.
 *
 * <p><b>막힘</b>은 앱의 오류 문장 그대로다({@link RosterErrorSentences}) — 말로 막혀도 앱에서 막힐 때와 같은 말이다.
 */
@RequiredArgsConstructor
public final class RosterDesk {
    /** 모임장만 할 수 있는 일이다. */
    public static final String NOT_OWNER = "ONLY_THE_GROUP_LEADER";

    public static final String NOT_OWNER_MESSAGE = "근무표는 모임장만 바꿀 수 있어요. ‘근무 바꾸기’로 요청할 수 있어요.";
    /** 볼 수 있는 근무표가 없다. */
    public static final String NO_ROSTER = "ROSTER_NOT_FOUND";

    public static final String NO_ROSTER_MESSAGE = "근무표를 찾지 못했어요.";
    /** 고르기 카드를 남겼다 — 사람이 고르면 그 답이 다음 말로 온다. */
    public static final String CHOOSE = "ASKED_THE_USER_TO_CHOOSE_ON_A_CARD";
    /** 차단 관계인 사람이 근무할 멤버에게 보이는 이름. */
    static final String HIDDEN_NAME = "멤버";

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 하루를 받는 칸의 모양 — 날만 말했으면 날 수만 넘기고 서버가 달을 고른다({@link #dayOf(ToolContext, String)}). */
    static final String DAY_FORMAT =
            "YYYY-MM-DD, or only the day number (\"10\") when the user said just the day (10일)";

    /** 날만 말한 하루 — "10", "10일". */
    private static final Pattern BARE_DAY = Pattern.compile("([0-9]{1,2})\\s*일?");

    /** 근무표를 고르는 칸 — 도구마다 같다. */
    static final ToolParam ROSTER = ToolParam.optionalRef(
            "roster", AssistantKinds.ROSTER, "the roster (from list_rosters); leave out to let the server pick");

    /**
     * 모임을 고르는 칸 — 그 사람의 모임 안에서 좁히기만 한다. 참조가 풀리지 않으면 막지 않고 뺀다(실측 10-31: 모델이 도구가 준 적 없는
     * {@code team:"t1"}을 붙여 근무 도구가 NOT_FOUND였다 — 근무표 칸 없이 온 {@code list_my_shifts}·{@code propose_roster_ask_answer}도).
     * 빼면 그 사람의 모임 전부에서 찾고, 둘 이상 남으면 고르기 카드로 묻는다. 근무표 칸이 함께 풀렸으면 근무표가 모임을 정한다.
     */
    public static final ToolParam TEAM = ToolParam.optionalRef(
                    "team", AssistantKinds.TEAM, "the group, when the user named it")
            .narrowing();

    /** 고르기 카드에 싣는 보기 수. */
    public static final int MAX_CHOICES = 5;

    /** 근무 에이전트의 읽기 도구 묶음 — 관문이 함께 든다. 카드 도구는 카드의 실행기이기도 해서 따로 빈이다. */
    public record ReadTools(List<AgentTool> tools) {

        public ReadTools {
            tools = List.copyOf(tools);
        }
    }

    /** 이 사람이 든 모임 — 이름과 함께. */
    @FunctionalInterface
    public interface MyTeams {
        List<TeamLabel> of(UUID userId);
    }

    public record TeamLabel(UUID id, String name) {}

    /** 사람들의 닉네임. 없는 사람은 빠진다. */
    @FunctionalInterface
    public interface Names {
        Map<UUID, String> of(Collection<UUID> userIds);
    }

    /** 무엇을 하려고 근무표를 찾는가 — 그 일을 할 수 있는 근무표만 남긴다. */
    enum Need {
        /** 모임장의 일(칸 바꾸기·진행·승인·상태). */
        OWNER,
        /** 게시된 표 보기(그날 누구) — 모임장이거나 근무하는 사람. */
        VIEW_PUBLISHED,
        /** 내 근무(내 근무·근무 바꾸기) — 게시된 근무표에서 근무하는 사람. */
        WORKING_PUBLISHED,
        /** 내 신청 — 신청 받기 근무표에서 근무하는 사람. */
        MY_REQUESTS,
        /** 신청 보기 — 신청 받기 근무표의 모임장, 또는 내 신청. */
        REQUESTS,
        /** 내 근무 보기(내 근무 수·지난달 몇 번) — 게시된 근무표에서 근무하는 사람. 끝난 근무표도. */
        MY_SHIFTS,
        /** 근무 현황(상태·멤버별 근무 수) — 모임장은 모두, 근무하는 사람은 자기 것. 끝난 근무표도. */
        STATUS,
        /** 아무 근무표나 보이는 것. */
        ANY;

        /** 기간이 끝난 게시 근무표까지 찾는 일 — 보기뿐이다. 바꾸는 일·내 근무 바꾸기는 지금 근무표만. */
        boolean reachesFinished() {
            return this == VIEW_PUBLISHED || this == MY_SHIFTS || this == STATUS || this == ANY;
        }
    }

    /**
     * 찾은 근무표와 그 자리.
     *
     * @param owner 모임장이다
     * @param card 앱의 근무표 카드 — 기간이 끝난 게시 근무표({@code finished})는 앱 목록에 없어 비어 있다
     * @param working 이 근무표의 근무할 멤버다(모임장도 근무하면 참)
     * @param finished 기간이 끝난 게시 근무표다
     */
    record Seat(Roster roster, TeamLabel team, RosterCard card, boolean owner, boolean working, boolean finished) {}

    /** 찾기의 결과 — 하나를 찾았거나, 막혔거나 고르기 카드를 남겨 멈춘다. */
    sealed interface Lookup permits Found, Stop {}

    record Found(Seat seat) implements Lookup {}

    record Stop(ToolOutput output) implements Lookup {}

    private final MyTeams myTeams;
    private final ListRosterCards cards;
    private final Rosters rosters;
    private final RosterTeams teams;
    private final Names names;
    private final RosterBlocks blocks;
    private final Function<UUID, ZoneId> zones;
    private final Supplier<PendingActions> actions;
    private final ObjectMapper json;
    private final Clock clock;

    // ---- 근무표 찾기 ----

    /**
     * 말한 근무표 하나. 참조가 있으면 그것, 없으면 모임(말했으면 그 모임)의 근무표 중 이 일을 할 수 있는 것에서 날짜로 고른다.
     *
     * @param date 말에 든 날짜 — 그날이 든 근무표만 남긴다
     */
    Lookup find(ToolContext context, ToolInput input, Need need, Optional<LocalDate> date) {
        UUID me = context.principal().userId();
        Optional<UUID> ref = input.optionalRef("roster");
        List<Seat> seats = new ArrayList<>();
        // 근무표를 집었으면 그 근무표의 모임이다 — 다른 모임 참조가 함께 와도 근무표가 이긴다.
        Optional<UUID> teamRef = ref.isPresent() ? Optional.empty() : input.optionalRef("team");
        for (TeamLabel team : myTeams.of(me)) {
            if (teamRef.isPresent() && !teamRef.get().equals(team.id())) {
                continue;
            }
            seats.addAll(seatsIn(me, team));
        }
        if (ref.isPresent()) {
            seats = seats.stream()
                    .filter(seat -> seat.roster().id().equals(ref.get()))
                    .toList();
        }
        if (seats.isEmpty()) {
            return new Stop(refusal(NO_ROSTER, NO_ROSTER_MESSAGE));
        }
        List<Seat> able = seats.stream().filter(seat -> allows(seat, need)).toList();
        if (able.isEmpty()) {
            return new Stop(need == Need.OWNER ? refusal(NOT_OWNER, NOT_OWNER_MESSAGE) : refusalFor(seats, need));
        }
        if (date.isEmpty() && able.stream().anyMatch(seat -> !seat.finished())) {
            able = able.stream().filter(seat -> !seat.finished()).toList();
        }
        if (date.isPresent()) {
            List<Seat> on = able.stream()
                    .filter(seat -> seat.roster().contains(date.get()))
                    .toList();
            if (on.isEmpty()) {
                return new Stop(refusal("NO_ROSTER_ON_THAT_DAY", "그날이 든 근무표를 찾지 못했어요."));
            }
            able = on;
        }
        if (able.size() == 1) {
            return new Found(able.getFirst());
        }
        List<Seat> current = able.stream()
                .filter(seat -> seat.roster().contains(today(context, seat.roster())))
                .toList();
        if (current.size() == 1 && date.isEmpty()) {
            return new Found(current.getFirst());
        }
        return new Stop(chooseRoster(context, current.size() > 1 ? current : able));
    }

    /** 이 사람이 든 모임 전부 — 근무 맥락 세기({@link RosterTurnContext})가 같은 눈으로 본다. */
    public List<TeamLabel> teamsOf(UUID userId) {
        return myTeams.of(userId);
    }

    /** 이 사람의 모임 — 말한 모임이 있으면 그것만. */
    public List<TeamLabel> teams(ToolContext context, ToolInput input) {
        Optional<UUID> teamRef = input.optionalRef("roster").isPresent() ? Optional.empty() : input.optionalRef("team");
        return myTeams.of(context.principal().userId()).stream()
                .filter(team -> teamRef.isEmpty() || teamRef.get().equals(team.id()))
                .toList();
    }

    /** 이 사람이 볼 수 있는 근무표 전부(말한 모임이 있으면 그 모임만) 중 이 일을 할 수 있는 것. */
    List<Seat> all(ToolContext context, ToolInput input, Need need) {
        UUID me = context.principal().userId();
        Optional<UUID> ref = input.optionalRef("roster");
        return teams(context, input).stream()
                .flatMap(team -> seatsIn(me, team).stream())
                .filter(seat -> ref.isEmpty() || ref.get().equals(seat.roster().id()))
                .filter(seat -> allows(seat, need))
                .toList();
    }

    /**
     * 이 모임에서 이 사람이 볼 수 있는 근무표 — 앱의 근무표 카드와 같은 목록에, 카드 목록이 수만 세는 기간이 끝난 게시 근무표를 같은 눈(모임장은
     * 전부, 멤버는 근무한 것만)으로 더한다.
     */
    List<Seat> seatsIn(UUID me, TeamLabel team) {
        List<RosterCard> found;
        int past;
        try {
            RosterCards listed = cards.of(me, team.id());
            found = listed.cards();
            past = listed.pastCount();
        } catch (DomainException hidden) {
            return List.of();
        }
        if (found.isEmpty() && past == 0) {
            return List.of();
        }
        boolean owner = teams.ownerOf(team.id()).map(me::equals).orElse(false);
        Set<UUID> working = rosters.rostersWithMember(team.id(), me);
        List<Seat> seats = new ArrayList<>(found.stream()
                .map(card -> new Seat(
                        card.roster(),
                        team,
                        card,
                        owner,
                        working.contains(card.roster().id()),
                        false))
                .toList());
        if (past > 0) {
            Set<UUID> listed = new HashSet<>();
            found.forEach(card -> listed.add(card.roster().id()));
            Instant now = clock.instant();
            rosters.listByTeam(team.id()).stream()
                    .map(RosterSummary::roster)
                    .filter(roster -> roster.isPublished() && !listed.contains(roster.id()))
                    .filter(roster -> roster.endDate().isBefore(LocalDate.ofInstant(now, roster.timezone())))
                    .filter(roster -> owner || working.contains(roster.id()))
                    .sorted(Comparator.comparing(Roster::startDate).reversed())
                    .forEach(roster ->
                            seats.add(new Seat(roster, team, null, owner, working.contains(roster.id()), true)));
        }
        return seats;
    }

    private static boolean allows(Seat seat, Need need) {
        Roster roster = seat.roster();
        if (seat.finished() && !need.reachesFinished()) {
            return false;
        }
        return switch (need) {
            case OWNER -> seat.owner();
            case VIEW_PUBLISHED -> roster.isPublished() && (seat.owner() || seat.working());
            case WORKING_PUBLISHED, MY_SHIFTS -> roster.isPublished() && seat.working();
            case MY_REQUESTS -> seat.working()
                    && roster.mode() == RosterMode.REQUESTS
                    && roster.status() != RosterStatus.DRAFT;
            case REQUESTS -> roster.mode() == RosterMode.REQUESTS
                    && (seat.owner() || (seat.working() && roster.status() != RosterStatus.DRAFT));
            case STATUS -> seat.owner() || (roster.isPublished() && seat.working());
            case ANY -> true;
        };
    }

    private static ToolOutput refusalFor(List<Seat> seats, Need need) {
        boolean published = seats.stream().anyMatch(seat -> seat.roster().isPublished());
        return switch (need) {
            case VIEW_PUBLISHED, WORKING_PUBLISHED, MY_SHIFTS, STATUS -> published
                    ? refusal("NOT_ON_THIS_ROSTER", "근무표의 근무할 멤버가 아니에요.")
                    : refusal("ROSTER_NOT_PUBLISHED", "아직 게시하지 않은 근무표예요.");
            case MY_REQUESTS, REQUESTS -> refusal("NO_REQUESTS_ROSTER", "신청을 받는 근무표를 찾지 못했어요.");
            default -> refusal(NO_ROSTER, NO_ROSTER_MESSAGE);
        };
    }

    /** 근무표 시간대(정하기 전이면 사람의 시간대)의 오늘. */
    LocalDate today(ToolContext context, Roster roster) {
        ZoneId zone = roster.timezone() != null
                ? roster.timezone()
                : zones.apply(context.principal().userId());
        return LocalDate.now(clock.withZone(zone));
    }

    /** 사람의 시간대. */
    public ZoneId zoneOf(ToolContext context) {
        return zones.apply(context.principal().userId());
    }

    ZoneId zoneOf(UUID userId) {
        return zones.apply(userId);
    }

    private ToolOutput chooseRoster(ToolContext context, List<Seat> seats) {
        boolean teamsDiffer =
                seats.stream().map(seat -> seat.team().id()).distinct().count() > 1;
        List<Choice> choices = seats.stream()
                .limit(MAX_CHOICES)
                .map(seat -> new Choice(
                        seat.team().name() + " · " + seat.roster().title() + " · " + period(seat.roster()),
                        quoted(seat.team().name()) + " " + quoted(seat.roster().title()) + " 근무표요"))
                .toList();
        return choose(context, teamsDiffer ? "어느 모임이에요?" : "어느 근무표예요?", choices);
    }

    // ---- 사람 ----

    /** 근무표의 근무할 멤버(떠나지 않은)의 닉네임 — 모임장으로 본다(가리지 않는다). 이름을 맞출 때 쓴다. */
    public Map<UUID, String> memberNames(Collection<UUID> userIds) {
        Map<UUID, String> found = names.of(userIds);
        Map<UUID, String> ordered = new LinkedHashMap<>();
        userIds.forEach(userId -> ordered.put(userId, found.getOrDefault(userId, "")));
        return ordered;
    }

    /**
     * 근무표 사람들(회원·임시 멤버)의 이름 — 응답 번호({@link RosterMember#personId}) 차례. 회원은 닉네임, 임시 멤버는 근무표의 이름(가릴 계정이
     * 없다). 모임장으로 본다.
     */
    public Map<UUID, String> rosterNames(Collection<RosterMember> members) {
        Map<UUID, String> found = names.of(members.stream()
                .filter(member -> !member.guest())
                .map(RosterMember::accountId)
                .toList());
        Map<UUID, String> ordered = new LinkedHashMap<>();
        members.forEach(member -> ordered.put(
                member.personId(), member.guest() ? member.guestName() : found.getOrDefault(member.accountId(), "")));
        return ordered;
    }

    /** 응답 번호들의 이름 — 회원은 닉네임, 임시 멤버는 {@code accounts}의 이름. 모임장으로 본다. */
    public Map<UUID, String> memberNames(MemberAccounts accounts, Collection<UUID> userIds) {
        Map<UUID, String> found = memberNames(
                userIds.stream().filter(userId -> !accounts.isGuest(userId)).toList());
        Map<UUID, String> ordered = new LinkedHashMap<>();
        userIds.forEach(userId ->
                ordered.put(userId, accounts.guestName(userId).orElseGet(() -> found.getOrDefault(userId, ""))));
        return ordered;
    }

    /**
     * 보는 사람에게 보이는 이름 — 모임장으로 보면 늘 이름, 아니면 차단 관계인 사람은 "멤버"(앱의 근무표 화면과 같다). 본인은 "나"가 아니라 이름이다.
     */
    Map<UUID, String> shownNames(UUID viewer, boolean asOwner, Collection<UUID> userIds) {
        return shownNames(viewer, asOwner, MemberAccounts.NONE, userIds);
    }

    /** {@link #shownNames(UUID, boolean, Collection)}에 임시 멤버 이름을 얹는다 — 임시 멤버는 차단 가림이 없어 늘 이름이 보인다. */
    Map<UUID, String> shownNames(UUID viewer, boolean asOwner, MemberAccounts accounts, Collection<UUID> userIds) {
        Map<UUID, String> accountsShown = shownAccountNames(
                viewer,
                asOwner,
                userIds.stream().filter(userId -> !accounts.isGuest(userId)).toList());
        Map<UUID, String> shown = new LinkedHashMap<>();
        userIds.forEach(userId ->
                shown.put(userId, accounts.guestName(userId).orElseGet(() -> accountsShown.getOrDefault(userId, ""))));
        return shown;
    }

    private Map<UUID, String> shownAccountNames(UUID viewer, boolean asOwner, Collection<UUID> userIds) {
        Map<UUID, String> all = memberNames(userIds);
        if (asOwner) {
            return all;
        }
        Set<UUID> hidden = blocks.of(viewer);
        Map<UUID, String> shown = new LinkedHashMap<>();
        all.forEach((userId, name) -> shown.put(userId, hidden.contains(userId) ? HIDDEN_NAME : name));
        return shown;
    }

    /** 이름 맞추기의 결과. */
    public sealed interface Who permits One, Several, Nobody {}

    public record One(UUID userId) implements Who {}

    public record Several(List<UUID> userIds) implements Who {}

    public record Nobody() implements Who {}

    /** 그 말에 맞는 사람 — 똑같은 이름이 있으면 그 사람, 없으면 그 말을 품은 사람. */
    public static Who who(String said, Map<UUID, String> people) {
        List<UUID> found = MemberNames.candidates(said, people);
        if (found.isEmpty()) {
            return new Nobody();
        }
        return found.size() == 1 ? new One(found.getFirst()) : new Several(found);
    }

    /**
     * 이름이 맞지 않을 때의 멈춤 — 없으면 "지훈은 카페팀에 없어요."(지어내지 않는다), 여럿이면 고르기 카드. 이름이 아예 같은 둘이면 말로는 가를 수 없어
     * 앱에서 고르게 한다.
     */
    ToolOutput unclearPerson(ToolContext context, String said, Who who, Map<UUID, String> people, String teamName) {
        if (who instanceof Several several) {
            Set<String> distinct = new LinkedHashSet<>();
            several.userIds().forEach(userId -> distinct.add(people.get(userId)));
            if (distinct.size() < several.userIds().size()) {
                return refusal("SAME_NAME_TWICE", "이름이 같은 멤버가 둘 있어요. 근무표 화면에서 골라 주세요.");
            }
            return choose(
                    context,
                    "누구예요?",
                    distinct.stream()
                            .limit(MAX_CHOICES)
                            .map(name -> new Choice(name, quoted(name) + "님이요"))
                            .toList());
        }
        return refusal("NO_SUCH_MEMBER", said + "님은 ‘" + teamName + "’ 근무표에 없어요.");
    }

    // ---- 근무·포지션 ----

    /** 말한 근무 시간대 — 이름이나 약칭이 같으면 그것, 없으면 그 말을 품은 것. */
    static List<ShiftType> shifts(RuleBook rules, String said) {
        String wanted = MemberNames.normalized(said);
        if (wanted.isEmpty()) {
            return List.of();
        }
        List<ShiftType> same = rules.shifts().stream()
                .filter(shift -> MemberNames.normalized(shift.name()).equals(wanted)
                        || MemberNames.normalized(shift.code()).equals(wanted))
                .toList();
        if (!same.isEmpty()) {
            return same;
        }
        return rules.shifts().stream()
                .filter(shift -> MemberNames.normalized(shift.name()).contains(wanted))
                .toList();
    }

    /** 말한 포지션 — 이름이 같으면 그것, 없으면 그 말을 품은 것. */
    static List<Position> positions(RuleBook rules, String said) {
        String wanted = MemberNames.normalized(said);
        if (wanted.isEmpty()) {
            return List.of();
        }
        List<Position> same = rules.positions().stream()
                .filter(position -> MemberNames.normalized(position.name()).equals(wanted)
                        || MemberNames.normalized(position.shortName()).equals(wanted))
                .toList();
        if (!same.isEmpty()) {
            return same;
        }
        return rules.positions().stream()
                .filter(position -> MemberNames.normalized(position.name()).contains(wanted))
                .toList();
    }

    // ---- 날짜 ----

    /** 도구가 받은 날짜("2026-12-12"). */
    public static LocalDate dateOf(String text) {
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeException invalid) {
            throw ToolRejectedException.invalidInput("dates are YYYY-MM-DD");
        }
    }

    public static Optional<LocalDate> optionalDate(ToolInput input, String name) {
        return input.text(name).filter(text -> !text.isBlank()).map(RosterDesk::dateOf);
    }

    /**
     * 사람이 말한 하루 — "2026-11-10", 또는 날만 말했으면 그 날 수("10"). 날 수는 그 사람의 오늘부터 가장 가까운 그날이다 — 이번 달의 그날이
     * 지났으면 다음 달이다. 정해진 산수라 모델이 하지 않는다(실측 10-31: 10월 31일에 "내 10일 근무 바꿔 놔"를 모델이 10월로 옮겨 근무표를 찾지
     * 못했고, "10일 근무 넘겨 줘"에는 몇 월인지 되물었다).
     */
    public LocalDate dayOf(ToolContext context, String text) {
        return dayOf(text, LocalDate.now(clock.withZone(zoneOf(context))));
    }

    public Optional<LocalDate> optionalDay(ToolContext context, ToolInput input, String name) {
        return input.text(name).filter(text -> !text.isBlank()).map(text -> dayOf(context, text));
    }

    static LocalDate dayOf(String text, LocalDate today) {
        Matcher bare = BARE_DAY.matcher(text.strip());
        if (!bare.matches()) {
            return dateOf(text);
        }
        int day = Integer.parseInt(bare.group(1));
        if (day < 1 || day > 31) {
            throw ToolRejectedException.invalidInput("a day number is 1..31");
        }
        // 이번 달부터 그날이 있는 첫 달 — 31일은 30일까지인 달을 건너뛴다.
        for (int months = 0; months <= 2; months++) {
            YearMonth month = YearMonth.from(today).plusMonths(months);
            if (day <= month.lengthOfMonth()) {
                LocalDate candidate = month.atDay(day);
                if (!candidate.isBefore(today)) {
                    return candidate;
                }
            }
        }
        throw ToolRejectedException.invalidInput("a day number is 1..31");
    }

    /**
     * 범위 말을 날짜로 펼친다 — 하나하나는 "2026-12-24", 기간은 "2026-12-01..2026-12-07", 요일은 "SAT"(근무표 기간의 모든 토요일). 근무표 기간 밖은
     * 버리고 날짜 차례로 돌려준다. 정해진 산수라 모델이 하지 않는다.
     */
    static List<LocalDate> expand(List<String> said, Roster roster) {
        TreeSet<LocalDate> days = new TreeSet<>();
        for (String raw : said) {
            String token = raw == null ? "" : raw.strip();
            if (token.isEmpty()) {
                continue;
            }
            Optional<DayOfWeek> weekday = weekdayOf(token);
            if (weekday.isPresent()) {
                for (LocalDate day = roster.startDate(); !day.isAfter(roster.endDate()); day = day.plusDays(1)) {
                    if (day.getDayOfWeek() == weekday.get()) {
                        days.add(day);
                    }
                }
                continue;
            }
            int range = token.indexOf("..");
            if (range > 0) {
                LocalDate from = dateOf(token.substring(0, range));
                LocalDate to = dateOf(token.substring(range + 2));
                if (to.isBefore(from) || from.plusDays(400).isBefore(to)) {
                    throw ToolRejectedException.invalidInput("a range is FROM..TO with FROM first");
                }
                for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
                    days.add(day);
                }
                continue;
            }
            Matcher bare = BARE_DAY.matcher(token);
            if (bare.matches()) {
                // 날 수만 — 근무표 기간에서 그날이 처음 오는 날.
                int dayOfMonth = Integer.parseInt(bare.group(1));
                for (LocalDate day = roster.startDate(); !day.isAfter(roster.endDate()); day = day.plusDays(1)) {
                    if (day.getDayOfMonth() == dayOfMonth) {
                        days.add(day);
                        break;
                    }
                }
                continue;
            }
            days.add(dateOf(token));
        }
        return days.stream().filter(roster::contains).toList();
    }

    private static Optional<DayOfWeek> weekdayOf(String token) {
        for (DayOfWeek day : DayOfWeek.values()) {
            if (day.name().startsWith(token.toUpperCase(Locale.ROOT)) && token.length() == 3) {
                return Optional.of(day);
            }
        }
        return Optional.empty();
    }

    // ---- 글 ----

    /** "2026-11-23 18:00"(사람의 시간대). */
    public static String when(Instant at, ZoneId zone) {
        return at == null ? null : WHEN.format(at.atZone(zone));
    }

    /** "07:00~15:00". */
    public static String hours(ShiftType shift) {
        return shift.start() + "~" + shift.end();
    }

    /**
     * 칸의 포지션 — 포지션 없는 근무 규칙이면 비어 있다. 말했으면 그것, 아니면 그 사람이 할 수 있는 포지션이 하나뿐이거나 근무 규칙의 포지션이 하나뿐일 때
     * 그것. 가를 수 없으면 비어 있다(부르는 쪽이 고르기 카드로 묻는다).
     */
    static Optional<String> positionOf(RuleBook rules, Optional<String> said, List<String> canDo) {
        if (!rules.hasPositions()) {
            return Optional.empty();
        }
        if (said.isPresent()) {
            List<Position> found = positions(rules, said.get());
            return found.size() == 1 ? Optional.of(found.getFirst().id()) : Optional.empty();
        }
        if (canDo.size() == 1) {
            return Optional.of(canDo.getFirst());
        }
        return rules.positions().size() == 1
                ? Optional.of(rules.positions().getFirst().id())
                : Optional.empty();
    }

    /** "12월 12일(토)". */
    public static String dayLabel(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일("
                + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    /** "12월 1일~31일" — 근무표 기간. */
    public static String period(Roster roster) {
        return period(roster.startDate(), roster.endDate());
    }

    /** "12월 1일~31일", "12월 15일~1월 14일". */
    public static String period(LocalDate start, LocalDate end) {
        String head = start.getMonthValue() + "월 " + start.getDayOfMonth() + "일~";
        return start.getMonthValue() == end.getMonthValue()
                ? head + end.getDayOfMonth() + "일"
                : head + end.getMonthValue() + "월 " + end.getDayOfMonth() + "일";
    }

    /** "오픈 · 바리스타" — 포지션 없는 근무 규칙이면 근무 이름만. */
    public static String cellLabel(RuleBook rules, String shiftId, String positionId) {
        String shift = rules.shift(shiftId).name();
        return rules.position(positionId)
                .map(position -> shift + " · " + position.name())
                .orElse(shift);
    }

    static String cellLabel(RuleBook rules, RosterAssignment cell) {
        return cellLabel(rules, cell.shiftId(), cell.positionId());
    }

    /** 조건 이름 — 앱 {@code RosterConditionType}의 이름과 같다(서버 문구 규칙). 단위는 값에 붙인다. */
    static String conditionLabel(ViolationKind kind) {
        return switch (kind) {
            case WEEKLY_MAX_DAYS -> "주간 최대 근무일수";
            case WEEKLY_MIN_DAYS -> "주간 최소 근무일수";
            case MAX_CONSECUTIVE_DAYS -> "최대 연속 근무일수";
            case MIN_REST_HOURS -> "근무 간 최소 휴식 시간";
            case WEEKLY_MAX_HOURS -> "주간 최대 근무 시간";
            case MAX_CONSECUTIVE_NIGHTS -> "최대 연속 야간 근무일수";
            case REST_AFTER_NIGHTS -> "야간 근무 후 최소 휴식 시간";
            case MONTHLY_MAX_NIGHTS -> "월간 최대 야간 근무일수";
            case NO_NIGHT_OFF_DAY -> "야간→휴무→데이 근무 금지";
            case ONE_SHIFT_PER_DAY -> "하루 최대 한 근무";
            case NO_CLOSE_THEN_OPEN -> "마감 다음 날 오픈 근무 금지";
            case PAIR_TOGETHER -> "함께 근무 짝";
            case PAIR_APART -> "따로 근무 짝";
            case POSITION_NOT_ALLOWED -> "할 수 없는 포지션";
            case UNAVAILABLE -> "‘안 돼요’";
            case OFF_WISH -> "휴무 희망";
        };
    }

    private static String unitOf(ViolationKind kind) {
        return switch (kind) {
            case MIN_REST_HOURS, WEEKLY_MAX_HOURS, REST_AFTER_NIGHTS -> "시간";
            default -> "일";
        };
    }

    /**
     * 어김 한 줄 — "도윤 · 근무 간 최소 휴식 시간 11시간 · 실제 8시간 · 12월 12일(토)".
     *
     * @param accounts 어김의 사람(근무 멤버 번호)을 회원 번호로 옮기는 짝 — 이름은 회원 번호로 찾는다
     */
    Map<String, Object> violation(ConditionViolation violation, MemberAccounts accounts, Map<UUID, String> people) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("condition", conditionLabel(violation.kind()));
        line.put(
                "people",
                accounts.userIdsOf(violation.memberIds()).stream()
                        .map(userId -> people.getOrDefault(userId, HIDDEN_NAME))
                        .toList());
        if (violation.limit() != null) {
            line.put("limit", violation.limit() + unitOf(violation.kind()));
        }
        if (violation.actual() != null) {
            line.put("actual", violation.actual() + unitOf(violation.kind()));
        }
        line.put("days", violation.dates().stream().map(RosterDesk::dayLabel).toList());
        if (violation.waived()) {
            line.put("allowed", true);
        }
        return line;
    }

    /** 카드의 어김 줄 — 앱이 같은 모양으로 그린다. 사람은 회원 번호로 싣는다({@code accounts}). */
    ArrayNode violationsJson(List<ConditionViolation> violations, MemberAccounts accounts, Map<UUID, String> people) {
        ArrayNode lines = json.createArrayNode();
        for (ConditionViolation found : violations) {
            ObjectNode line =
                    lines.addObject().put("kind", found.kind().name()).put("label", conditionLabel(found.kind()));
            ArrayNode who = line.putArray("people");
            accounts.userIdsOf(found.memberIds()).forEach(userId -> who.addObject()
                    .put("userId", userId.toString())
                    .put("name", people.getOrDefault(userId, HIDDEN_NAME)));
            if (found.limit() != null) {
                line.put("limit", found.limit());
            }
            if (found.actual() != null) {
                line.put("actual", found.actual());
            }
            line.put("unit", unitOf(found.kind()));
            ArrayNode days = line.putArray("dates");
            found.dates().forEach(day -> days.add(day.toString()));
        }
        return lines;
    }

    // ---- 근무 바꾸기 ----

    /** 근무 바꾸기의 종류 이름 — 앱 화면과 같다. */
    static String swapKindLabel(SwapKind kind) {
        return switch (kind) {
            case SWAP -> "맞교환";
            case GIVE -> "넘기기";
            case OPEN_CALL -> "대신할 사람 찾기";
        };
    }

    /** 요청 상태 — 앱의 요청 화면 말과 같다. */
    static String swapStatusLabel(SwapStatus status) {
        return switch (status) {
            case PENDING_ACCEPT -> "수락을 기다려요";
            case PENDING_APPROVAL -> "모임장 승인을 기다려요";
            case APPLIED -> "반영됐어요";
            case DECLINED -> "거절됐어요";
            case REJECTED -> "모임장이 거절했어요";
            case CANCELLED -> "취소됐어요";
            case EXPIRED -> "시간이 지나 닫혔어요";
            case STALE -> "근무표가 바뀌어 닫혔어요";
        };
    }

    /** 요청 하나를 모델에게 — 사람·걸린 칸·상태·마감·바꾼 뒤 조건(참조가 된다). 이름은 보는 사람의 눈으로 이미 가린 것이다. */
    ToolEntity swapEntity(SwapView view, Map<UUID, String> people, ZoneId zone, Map<String, Object> more) {
        RosterSwap swap = view.swap();
        Roster roster = view.roster();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("roster", roster.title());
        fields.put("kind", swapKindLabel(swap.kind()));
        fields.put("from", people.getOrDefault(swap.requesterId(), HIDDEN_NAME));
        if (swap.targetId() != null) {
            fields.put("to", people.getOrDefault(swap.targetId(), HIDDEN_NAME));
        }
        fields.put(
                "shifts",
                swap.cells().stream()
                        .map(cell ->
                                people.getOrDefault(swap.ownerOf(cell), HIDDEN_NAME) + " · " + dayLabel(cell.date())
                                        + " " + cellLabel(roster.rules(), cell.shiftId(), cell.positionId()))
                        .toList());
        fields.put("status", swapStatusLabel(swap.status()));
        fields.put("deadline", when(swap.deadline(), zone));
        if (view.check() != null) {
            fields.put("keeps_rules", view.check().violations().isEmpty());
            if (!view.check().violations().isEmpty()) {
                fields.put(
                        "broken_rules",
                        view.check().violations().stream()
                                .map(found -> violation(found, view.check().accounts(), people))
                                .toList());
            }
        }
        if (swap.kind() == SwapKind.OPEN_CALL && swap.targetId() == null) {
            fields.put("asked", view.invitees().size());
        }
        fields.putAll(more);
        return new ToolEntity(AssistantKinds.ROSTER_SWAP, swap.id(), fields);
    }

    /** 요청에 나오는 사람들. */
    static List<UUID> peopleOf(SwapView view) {
        List<UUID> people = new ArrayList<>();
        view.swap().cells().stream()
                .map(cell -> view.swap().ownerOf(cell))
                .filter(java.util.Objects::nonNull)
                .forEach(people::add);
        people.add(view.swap().requesterId());
        if (view.swap().targetId() != null) {
            people.add(view.swap().targetId());
        }
        view.invitees().forEach(invitee -> people.add(invitee.userId()));
        return people.stream().distinct().toList();
    }

    // ---- 카드 ----

    /** 카드를 남긴다. */
    public ToolOutput offer(ToolContext context, String kind, ObjectNode payload, String summary) {
        return ActionCards.offer(actions.get(), context, kind, payload, summary);
    }

    public PendingActions actions() {
        return actions.get();
    }

    public ObjectMapper json() {
        return json;
    }

    public Clock clock() {
        return clock;
    }

    /**
     * 고르기 카드의 보기 하나 — 누르면 {@code reply}가 사람의 다음 말이 된다. 사람의 말로 들어가므로 <b>남이 지은 이름(닉네임·모임 이름·근무표
     * 이름)은 {@link #quoted}로 감싸고 나머지는 서버가 정한 글</b>로 짓는다 — 이름에 숨은 글이 사람의 지시처럼 읽히지 않게.
     */
    public record Choice(String label, String reply) {}

    /**
     * 고르기 답에 싣는 이름 — 작은따옴표 ‘…’ 안의 자료로. 이름 속 따옴표·줄바꿈은 지워 감싼 밖으로 나오지 못하게 한다. 지시문이 ‘…’ 안의 글을 자료로
     * 읽게 한다.
     */
    public static String quoted(String name) {
        String plain = name == null ? "" : name.replaceAll("[‘’'\"“”\r\n]", "").strip();
        return "‘" + plain + "’";
    }

    /**
     * 되물을 것 하나만 고르기 카드로 남긴다(2-6절) — 이름이 둘, 그날 근무가 둘, 날짜 없음, 근무표가 둘. 모델에게는 질문과 보기만 알린다 — 사람이 고르면
     * 그 답이 다음 말로 온다.
     */
    public ToolOutput choose(ToolContext context, String question, List<Choice> choices) {
        return choose(context, question, choices, null, null);
    }

    /**
     * 고르기 카드에 누르면 열 화면과 [수정하기] 화면을 함께 싣는다(근무표 만들기 세션의 근무 규칙 고르기). 둘 다 비어 있을 수 있다.
     */
    public ToolOutput choose(
            ToolContext context, String question, List<Choice> choices, ObjectNode open, ObjectNode edit) {
        ObjectNode payload = json.createObjectNode();
        ObjectNode shown = payload.putObject("shown").put("question", question);
        ArrayNode options = shown.putArray("options");
        choices.forEach(
                choice -> options.addObject().put("label", choice.label()).put("reply", choice.reply()));
        if (open != null || edit != null) {
            shown.set("open", open);
            shown.set("edit", edit);
        }
        PendingAction card = actions.get().offer(context, ChoiceCards.KIND, payload, question);
        context.trail().produced(AssistantKinds.ACTION, card.id());
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", CHOOSE);
        notes.put("question", question);
        notes.put("choices", choices.stream().map(Choice::label).toList());
        // 보기에 남의 닉네임이 들 수 있다 — 사람이 말한 글 그대로가 아니면 남의 글을 읽은 턴이다(TurnTaint).
        return new ToolOutput(
                        List.of(new ToolEntity(
                                AssistantKinds.ACTION, card.id(), Map.of("waiting_for", "the user to choose"))),
                        notes)
                .withOthersText(context, choices.stream().map(Choice::label).toList());
    }

    /**
     * 카드를 누르면 열 앱 화면 — 3-4절. {@code screen}은 화면 이름이고 나머지는 그 화면을 그 대상으로 여는 값이다.
     *
     * @param rosterId 근무표
     */
    ObjectNode screen(String screen, Roster roster) {
        return json.createObjectNode()
                .put("screen", screen)
                .put("rosterId", roster.id().toString())
                .put("teamId", roster.teamId().toString());
    }

    /** 카드에 늘 싣는 근무표 칸. */
    ObjectNode shown(ObjectNode payload, Seat seat) {
        return payload.putObject("shown")
                .put("rosterId", seat.roster().id().toString())
                .put("teamId", seat.roster().teamId().toString())
                .put("teamName", seat.team().name())
                .put("rosterTitle", seat.roster().title())
                .put("period", period(seat.roster()));
    }

    /** 모델에게 돌려줄 근무표 한 줄(참조가 된다). */
    ToolEntity entityOf(Seat seat, Map<String, Object> more) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("group", seat.team().name());
        fields.put("title", seat.roster().title());
        fields.put("period", period(seat.roster()));
        fields.putAll(more);
        return new ToolEntity(AssistantKinds.ROSTER, seat.roster().id(), fields);
    }

    // ---- 막힘 ----

    public static ToolOutput refusal(String reason, String message) {
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", reason);
        notes.put("message", message);
        return new ToolOutput(List.of(), notes);
    }

    /** 유스케이스가 막은 까닭을 앱의 오류 문장 그대로. */
    public static ToolOutput refusal(DomainException refused) {
        return switch (refused) {
            case InvalidRosterException invalid -> refusal(
                    "ROSTER_" + invalid.reason().name(), RosterErrorSentences.of(invalid));
            case RosterStateException state -> refusal(
                    "ROSTER_" + state.reason().name(), RosterErrorSentences.of(state));
            case InvalidRosterSwapException invalid -> refusal(
                    "ROSTER_SWAP_" + invalid.reason().name(), RosterErrorSentences.of(invalid));
            case RosterSwapStateException state -> refusal(
                    "ROSTER_SWAP_" + state.reason().name(), RosterErrorSentences.of(state));
            case RosterSwapBreaksConditionsException breaks -> refusal(
                    "ROSTER_SWAP_BREAKS_CONDITIONS", "바꾸면 근무 조건을 어겨요.");
            case RosterEditBreaksConditionsException breaks -> refusal(
                    "ROSTER_EDIT_BREAKS_CONDITIONS", RosterErrorSentences.EDIT_BREAKS_CONDITIONS);
            case RosterConversionUnconfirmedException unconfirmed -> refusal(
                    "ROSTER_CONVERSION_UNCONFIRMED",
                    RosterErrorSentences.conversionUnconfirmed(
                            unconfirmed.violations().size()));
            case RosterPrecheckFailedException precheck -> refusal(
                    "ROSTER_PRECHECK_FAILED", "근무할 멤버가 부족해요. 사전 점검을 확인해 주세요.");
            case RosterWarningsUnconfirmedException warnings -> refusal(
                    "ROSTER_WARNINGS_UNCONFIRMED", "규칙을 어긴 칸이 " + warnings.openWarnings() + "개 있어요. 다시 확인해 주세요.");
            case RosterNotFoundException gone -> refusal(NO_ROSTER, NO_ROSTER_MESSAGE);
            case RosterSwapNotFoundException gone -> refusal("ROSTER_SWAP_NOT_FOUND", "근무 바꾸기를 찾지 못했어요.");
            case RosterAskNotFoundException gone -> refusal("ROSTER_ASK_NOT_FOUND", "물어보기를 찾지 못했어요.");
            case TeamOwnerOnlyException notOwner -> refusal(NOT_OWNER, NOT_OWNER_MESSAGE);
            case TeamNotFoundException gone -> refusal("TEAM_NOT_FOUND", "모임을 찾지 못했어요.");
            default -> refusal("NOT_ALLOWED", "지금은 할 수 없어요.");
        };
    }

    /** 모임장인지 — 막는 것은 유스케이스가 다시 한다. */
    public boolean isOwner(UUID userId, UUID teamId) {
        try {
            RosterTeam team = teams.requireMember(userId, teamId);
            return team.isOwner(userId);
        } catch (DomainException hidden) {
            return false;
        }
    }

    /**
     * 근무 에이전트의 고르기 카드({@code roster_choice}, 기획 2026-10-30 2-6절) — 이름이 둘, 그날 근무가 둘, 날짜 없음, 근무표가 둘일 때 그것만 묻는다.
     * 고르는 것은 아무것도 바꾸지 않는다. 앱이 보기 하나를 눌러 확인({@code {"option": i}})하면 그 보기의 {@code reply}를 돌려주고, 앱은 그 글을 사람의
     * 다음 말로 보낸다 — 고른 뒤의 일(카드)은 그 말로 다시 만든다. 서버가 짓는 보기 밖의 글은 받지 않는다.
     */
    public static final class ChoiceCards implements ActionHandler {
        public static final String KIND = "roster_choice";

        @Override
        public String kind() {
            return KIND;
        }

        /** 같은 대화에 고르기 카드가 여럿이어도 서로 닫지 않는다 — 다른 것을 묻는다. */
        @Override
        public Optional<String> targetOf(JsonNode payload) {
            return Optional.empty();
        }

        @Override
        public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
            JsonNode options = payload.path("shown").path("options");
            int picked = input.path("option").asInt(-1);
            if (picked < 0 || picked >= options.size()) {
                throw new InvalidRosterException(
                        InvalidRosterException.Reason.INVALID_CHOICE, "pick one of the options");
            }
            JsonNode option = options.get(picked);
            return Optional.of(JsonNodeFactory.instance
                    .objectNode()
                    .put("option", picked)
                    .put("reply", option.path("reply").asText()));
        }
    }
}
