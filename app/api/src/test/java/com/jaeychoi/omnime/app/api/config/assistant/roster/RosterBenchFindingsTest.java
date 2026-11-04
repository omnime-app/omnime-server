package com.jaeychoi.omnime.app.api.config.assistant.roster;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.request.RequestInput;

/**
 * 실측 10-31(근무 에이전트)에서 찾은 것을 코드로 막은 자리 — 모델 없이 관문을 지나 도구를 부른다. 근무표는 {@link RosterAgentWorld}의 12월 앞(게시)·뒤(신청
 * 받는 중)다.
 */
class RosterBenchFindingsTest {
    private static final LocalDate DEC_12 = LocalDate.of(2026, 12, 12);

    private final RosterAgentWorld world = new RosterAgentWorld();

    // ---- 지어낸 모임 참조 ----

    /**
     * 도구가 준 적 없는 {@code team:"t1"}은 빼고 부른다 — 근무표 참조와 함께 와도, 혼자 와도(실측 10-31 두 번째: {@code list_my_shifts}·
     * {@code propose_roster_ask_answer}가 근무표 칸 없이 지어낸 모임으로 NOT_FOUND였다). 그 사람의 모임 전부에서 찾는다.
     */
    @Test
    void anInventedTeamRefIsIgnored() {
        String r1 = world.ref(world.owner, AssistantKinds.ROSTER, world.published.id());

        var card = world.call(
                world.owner,
                "12일 민지 근무 빼 줘",
                "propose_roster_cells",
                "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"2026-12-12\",\"roster\":\"" + r1
                        + "\",\"team\":\"t1\"}");
        var alone = world.call(world.junho, "내 근무 뭐야?", "list_my_shifts", "{\"team\":\"t7\"}");

        assertThat(card.outcome()).as(card.content()).isEqualTo(ToolCallOutcome.OK);
        assertThat(card.content()).contains("\"waiting_for\"");
        assertThat(world.card(world.owner).kind()).isEqualTo(ProposeRosterCellsTool.KIND);
        assertThat(alone.outcome()).as(alone.content()).isEqualTo(ToolCallOutcome.OK);
        assertThat(alone.content()).contains("\"work_days\"");
    }

    // ---- 기간 말 ----

    /** "다음 주"는 코드가 편다 — 주 시작은 앱 설정(기기 문맥), 없으면 월요일. 오늘은 12월 3일(목)이다. */
    @Test
    void nextWeekCoversTheWholeNextWeekFromTheAppsWeekStart() {
        world.clock.set(Instant.parse("2026-12-03T03:00:00Z"));

        JsonNode monday = world.json(
                        world.call(world.haeun, "다음 주 내 근무 뭐야?", "list_my_shifts", "{\"period\":\"NEXT_WEEK\"}"))
                .path("items")
                .get(0);
        ToolContext sundayFirst = world.turn(world.haeun, "다음 주 내 근무 뭐야?")
                .withDevice(Optional.of(new TurnDevice(
                        Optional.of(new TurnDevice.Settings("standard", 3, DayOfWeek.SUNDAY, Set.of(), true, false)))));
        JsonNode sunday = world.json(world.call(sundayFirst, "list_my_shifts", "{\"period\":\"NEXT_WEEK\"}"))
                .path("items")
                .get(0);

        assertThat(monday.path("from").asText()).isEqualTo("12월 7일(월)");
        assertThat(monday.path("to").asText()).isEqualTo("12월 13일(일)");
        assertThat(monday.path("shifts").toString()).contains("12월 9일(수)");
        assertThat(sunday.path("from").asText()).isEqualTo("12월 6일(일)");
        assertThat(sunday.path("to").asText()).isEqualTo("12월 12일(토)");
    }

    @Test
    void relativePeriodsAreWorkedOutInCode() {
        LocalDate saturday = LocalDate.of(2026, 10, 31);

        assertThat(RosterPeriod.of("THIS_WEEK", saturday, DayOfWeek.MONDAY))
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 11, 1)));
        assertThat(RosterPeriod.of("NEXT_WEEK", saturday, DayOfWeek.MONDAY))
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 8)));
        assertThat(RosterPeriod.of("LAST_WEEK", saturday, DayOfWeek.SUNDAY))
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 10, 18), LocalDate.of(2026, 10, 24)));
        assertThat(RosterPeriod.of("THIS_MONTH", saturday, DayOfWeek.MONDAY))
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)));
        assertThat(RosterPeriod.of("NEXT_MONTH", saturday, DayOfWeek.MONDAY))
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
        assertThat(RosterPeriod.of("LAST_MONTH", saturday, DayOfWeek.MONDAY))
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)));
        assertThat(RosterPeriod.of("2026-11", saturday, DayOfWeek.MONDAY))
                .as("이름 붙은 달은 그 달 그대로 — 지난달·다음 달로 옮기지 않는다")
                .isEqualTo(new RosterPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
        assertThat(world.call(world.haeun, "x", "list_my_shifts", "{\"period\":\"2026-13\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(world.call(world.haeun, "x", "list_my_shifts", "{\"period\":\"SOMEDAY\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
    }

    /** 근무 현황도 기간 말을 받는다 — "이번 달 근무 상황"은 그 달 전체를 센다. */
    @Test
    void theOverviewTakesThisMonth() {
        world.clock.set(Instant.parse("2026-12-03T03:00:00Z"));

        JsonNode status = world.json(
                        world.call(world.owner, "이번 달 근무 상황 보여 줘", "get_roster_status", "{\"period\":\"THIS_MONTH\"}"))
                .path("items");

        assertThat(status).hasSize(2);
        assertThat(status.get(0).path("counted").asText()).isEqualTo("12월 1일~14일");
        assertThat(status.get(1).path("counted").asText()).isEqualTo("12월 15일~28일");
    }

    /**
     * 사람이 기간을 말하지 않았는데 모델이 넣은 기간에 근무표가 없으면 지금 근무표로 본다(실측 10-31 세 번째: "이번 근무표 주말 근무 몇 번?"에 이번 달을
     * 넣어 "찾지 못했어요"). 사람이 말한 기간("11월")이면 그대로 찾지 못했다고 한다. 오늘은 11월 20일, 근무표는 12월이다.
     */
    @Test
    void aPeriodTheUserNeverSaidFallsBackToTheCurrentRoster() {
        String said = "이번 근무표 주말 근무 몇 번이에요?";

        String status = world.call(world.minji, said, "get_roster_status", "{\"period\":\"THIS_MONTH\"}")
                .content();
        JsonNode shifts = world.json(world.call(world.minji, said, "list_my_shifts", "{\"period\":\"THIS_MONTH\"}"));

        assertThat(status).doesNotContain("NO_ROSTER_IN_THAT_PERIOD").contains("12월 1일~14일");
        assertThat(shifts.path("items").get(0).path("shifts").toString()).contains("12월 12일");
        assertThat(world.call(world.minji, "11월 근무 상황 보여 줘", "get_roster_status", "{\"period\":\"THIS_MONTH\"}")
                        .content())
                .as("사람이 말한 기간이면 그대로")
                .contains("NO_ROSTER_IN_THAT_PERIOD");
    }

    /**
     * 맞바꿀 상대가 그날 쉬면 막고 끝내지 않고 넘기기(근무 바꾸기)와 상대가 일하는 날을 알린다(실측 10-31 세 번째: "바꿀 근무가 없어요"로 끝났다). 하은은
     * 12일에 쉬고 9일에 일한다.
     */
    @Test
    void aSwapWithSomeoneOffThatDayPointsToGivingAndTheirWorkDays() {
        JsonNode refused = world.json(world.call(
                world.minji,
                "내 12일 근무 하은이랑 바꿔 놔",
                "propose_roster_swap",
                "{\"kind\":\"SWAP\",\"date\":\"2026-12-12\",\"name\":\"하은\"}"));

        assertThat(refused.path("not_done").asText()).isEqualTo("NO_SHIFT_TO_SWAP");
        assertThat(refused.path("message").asText()).contains("근무 바꾸기");
        assertThat(refused.path("instead").asText()).contains("GIVE");
        assertThat(refused.path("their_shifts_to_swap_with").toString()).contains("12월 9일");
    }

    // ---- 도구 고르기 ----

    /** 날 없는 칸 바꾸기는 말로 되묻지 않는다 — 도구가 앞으로의 날을 고르기 카드로 묻는다. */
    @Test
    void aCellEditWithoutADayAsksOnAChoiceCard() {
        String r1 = world.ref(world.owner, AssistantKinds.ROSTER, world.published.id());
        for (String edit : List.of("CLEAR", "CHANGE", "DAY_OFF")) {
            String result = world.call(
                            world.owner,
                            "민지 근무 빼 줘",
                            "propose_roster_cells",
                            "{\"edit\":\"" + edit + "\",\"name\":\"민지\",\"roster\":\"" + r1 + "\"}")
                    .content();

            assertThat(result).as(edit).contains(RosterDesk.CHOOSE);
            PendingAction card = world.card(world.owner);
            assertThat(card.kind()).isEqualTo(RosterDesk.ChoiceCards.KIND);
            assertThat(world.shown(card).path("options").get(0).path("label").asText())
                    .startsWith("12월 12일(토)");
        }
        String instead = world.call(
                        world.owner,
                        "민지 대신 하은 넣어 줘",
                        "propose_roster_cells",
                        "{\"edit\":\"ASSIGN\",\"name\":\"하은\",\"other\":\"민지\",\"roster\":\"" + r1 + "\"}")
                .content();

        assertThat(instead).contains(RosterDesk.CHOOSE);
        assertThat(world.shown(world.card(world.owner))
                        .path("options")
                        .get(0)
                        .path("reply")
                        .asText())
                .isEqualTo("12월 12일(토)에 대신 넣어 주세요");
    }

    /** 모임장이 자기 근무를 근무 바꾸기로 하려 하면 같은 바꿈의 칸 바꾸기 값을 돌려주고, 그 값 그대로 칸 바꾸기 카드가 된다. */
    @Test
    void aLeadersOwnSwapComesBackAsReadyCellEditArguments() throws Exception {
        LocalDate tenth = LocalDate.of(2026, 12, 10);
        world.editCells.apply(
                world.owner,
                world.published.id(),
                new CellChange(
                        List.of(),
                        List.of(RosterAssignment.manual(
                                world.member(world.published.id(), world.owner),
                                tenth,
                                RosterAgentWorld.OPEN,
                                RosterAgentWorld.BARISTA))),
                false);

        JsonNode refused = world.json(world.call(
                world.owner,
                "내 10일 오픈 하은이랑 바꿀래",
                "propose_roster_swap",
                "{\"kind\":\"SWAP\",\"date\":\"2026-12-10\",\"name\":\"하은\"}"));

        assertThat(refused.path("not_done").asText()).isEqualTo(ProposeRosterSwapTool.OWNER_EDITS);
        assertThat(refused.path("call_next").asText()).isEqualTo("propose_roster_cells");
        JsonNode arguments = refused.path("arguments");
        assertThat(arguments.path("edit").asText()).isEqualTo("SWAP");
        assertThat(arguments.path("name").asText()).isEqualTo("모임장");
        assertThat(arguments.path("other").asText()).isEqualTo("하은");
        assertThat(refused.has("message")).as("멈추라는 문장 대신 다음 길").isFalse();

        String card = world.call(world.owner, "내 10일 오픈 하은이랑 바꿀래", "propose_roster_cells", arguments.toString())
                .content();

        assertThat(card).contains("\"waiting_for\"");
        assertThat(world.shown(world.card(world.owner)).path("editKind").asText())
                .isEqualTo("SWAP");
    }

    /** 후보를 보면 대신할 사람 찾기 카드로 가는 길이 함께 오고, 그 카드는 목록 없이 바로 만든다. */
    @Test
    void openCallIsOneStepAndTheCandidateListPointsToIt() {
        String listed = world.call(
                        world.minji, "12일 못 나갈 것 같은데 대신해 줄 사람 있을까", "list_swap_candidates", "{\"date\":\"2026-12-12\"}")
                .content();
        String card = world.call(
                        world.minji,
                        "12일 못 나갈 것 같은데 대신해 줄 사람 있을까",
                        "propose_roster_swap",
                        "{\"kind\":\"OPEN_CALL\",\"date\":\"2026-12-12\"}")
                .content();

        assertThat(listed).contains("propose_roster_swap kind OPEN_CALL date 2026-12-12");
        assertThat(card).contains("\"waiting_for\"");
        assertThat(world.card(world.minji).kind()).isEqualTo(ProposeRosterSwapTool.KIND);
    }

    /** 다듬는 중인 근무표가 있으면 기간 없는 "근무표 다시 짜 줘"는 새 만들기 세션이 아니라 다시 짜기 카드로 간다. 기간을 말하면 새 세션이다. */
    @Test
    void aRosterInProgressTurnsAPeriodlessStartIntoASolveCard() {
        Roster editing = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        "1월 근무표",
                        LocalDate.of(2027, 1, 1),
                        LocalDate.of(2027, 1, 14),
                        RosterMode.DIRECT,
                        world.template().id(),
                        null,
                        List.of(new MemberInput(world.minji, List.of(RosterAgentWorld.BARISTA), null)),
                        List.of()));
        world.rosters.locked(editing.id(), locked -> {
            locked.updateStatus(RosterStatus.EDITING, RosterAgentWorld.NOW);
            return true;
        });
        var turn = world.turn(world.owner, "근무표 처음부터 다시 짜 줘");

        JsonNode refused = world.json(world.call(turn, "roster_session_start", "{}"));

        assertThat(refused.path("not_started").asText()).isEqualTo("A_ROSTER_IS_IN_PROGRESS");
        assertThat(refused.path("call_next").asText()).startsWith("propose_roster_action with action SOLVE");
        String r = refused.path("items").get(0).path("ref").asText();
        assertThat(world.drafts.find(world.conversation, "roster-session"))
                .as("세션을 열지 않았다")
                .isEmpty();

        String solve = world.call(turn, "propose_roster_action", "{\"action\":\"SOLVE\",\"roster\":\"" + r + "\"}")
                .content();
        assertThat(solve).contains("\"waiting_for\"");
        assertThat(world.card(world.owner).payload().path("action").asText()).isEqualTo("SOLVE");

        String started = world.call(
                        world.owner,
                        "2월 근무표 짜 줘",
                        "roster_session_set",
                        "{\"from\":\"2027-02-01\",\"to\":\"2027-02-28\"}")
                .content();
        assertThat(started).contains("\"session\":\"started\"");
    }

    // ---- 날 수만 말한 하루(실측 10-31 두 번째) ----

    /** 날 수만 말하면 오늘부터 가장 가까운 그날 — 이번 달의 그날이 지났으면 다음 달, 그날이 없는 달은 건너뛴다. */
    @Test
    void aBareDayNumberIsTheNearestComingDay() {
        LocalDate halloween = LocalDate.of(2026, 10, 31);

        assertThat(RosterDesk.dayOf("10", halloween)).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(RosterDesk.dayOf("10일", halloween)).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(RosterDesk.dayOf("31", halloween)).as("오늘이면 오늘").isEqualTo(halloween);
        assertThat(RosterDesk.dayOf("31", LocalDate.of(2026, 11, 5))).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(RosterDesk.dayOf("2026-10-10", halloween)).as("날짜를 다 주면 그대로").isEqualTo(LocalDate.of(2026, 10, 10));
        assertThat(world.call(world.owner, "x", "get_roster_day", "{\"date\":\"40\"}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
    }

    /** 11월 20일에 "12일 근무 누구야?" — 이번 달 12일은 지났으니 12월 12일이 든 근무표를 본다. */
    @Test
    void aBareDayReachesTheRosterOfTheComingMonth() {
        String said = world.call(world.owner, "12일 근무 누구야?", "get_roster_day", "{\"date\":\"12\"}")
                .content();

        assertThat(said).contains("12월 12일");
    }

    /** 물어보기가 없는데 "맡을게"를 물어보기 답으로 부르면 같은 답으로 근무 바꾸기 답 도구를 이어 부르게 한다. */
    @Test
    void anAnswerWithNoOpenAskPointsToTheSwapAnswer() {
        JsonNode result = world.json(world.call(
                world.junho, "민지 근무 맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\",\"team\":\"t1\"}"));

        assertThat(result.path("not_done").asText()).isEqualTo("NO_OPEN_ASK");
        assertThat(result.path("call_next").asText()).isEqualTo("propose_roster_swap_answer");
        assertThat(result.path("arguments").path("answer").asText()).isEqualTo("ACCEPT");
    }

    /** "어느 날 근무를 바꿀까요?" 고르기 카드에 말로 답하고("12일") 모델이 그 카드를 replaces로 가리키면 막지 않고 고르기 카드를 닫는다. */
    @Test
    void answeringADayChoiceInWordsClosesTheChoiceCard() {
        String r1 = world.ref(world.owner, AssistantKinds.ROSTER, world.published.id());
        world.call(
                world.owner,
                "민지 근무 빼 줘",
                "propose_roster_cells",
                "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"roster\":\"" + r1 + "\"}");
        PendingAction choice = world.card(world.owner);
        assertThat(choice.kind()).isEqualTo(RosterDesk.ChoiceCards.KIND);

        String result = world.call(
                        world.owner,
                        "12일",
                        "propose_roster_cells",
                        "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"12\",\"roster\":\"" + r1 + "\",\"replaces\":\""
                                + refOf(choice) + "\"}")
                .content();

        assertThat(result).contains("\"waiting_for\"");
        assertThat(world.card(world.owner).kind()).isEqualTo(ProposeRosterCellsTool.KIND);
        assertThat(world.actions.pending(world.owner))
                .extracting(PendingAction::kind)
                .containsExactly(ProposeRosterCellsTool.KIND);
    }

    // ---- 고친 카드 ----

    /** "민지 12일 빼 줘" → "아니 13일로" — 고친다고 가리킨(replaces) 앞 카드만 닫히고 기다리는 카드는 하나다. */
    @Test
    void aCorrectionThatNamesTheEarlierCardClosesIt() {
        PendingAction first = clearMinji(DEC_12, null);

        PendingAction second = clearMinji(thirteenth(), refOf(first));

        assertSuperseded(first);
        assertThat(world.actions.pending(world.owner))
                .extracting(PendingAction::id)
                .containsExactly(second.id());
    }

    /** "민지 12일 빼 줘" → "민지 13일도 빼 줘" — 더하기라 replaces가 없고 둘 다 기다린다. 남는 카드는 해가 없고 잘못 닫힌 카드는 일을 잃는다. */
    @Test
    void anAdditionWithoutReplacesKeepsBothCards() {
        PendingAction first = clearMinji(DEC_12, null);

        PendingAction second = clearMinji(thirteenth(), null);

        assertThat(world.actions.pending(world.owner))
                .extracting(PendingAction::id)
                .containsExactlyInAnyOrder(first.id(), second.id());
    }

    /** 남의 카드는 이 대화의 참조가 되지 않는다 — 관문이 막고 아무것도 닫거나 만들지 않는다. */
    @Test
    void replacesCannotPointAtSomeoneElsesCard() {
        world.call(
                world.minji,
                "12일 대신할 사람 찾아 줘",
                "propose_roster_swap",
                "{\"kind\":\"OPEN_CALL\",\"date\":\"2026-12-12\"}");
        PendingAction minjis = world.card(world.minji);
        String leaked = world.ref(world.owner, AssistantKinds.ACTION, minjis.id());
        world.editCells.apply(world.owner, world.published.id(), minjiOn(thirteenth()), false);

        var refused = world.call(
                world.owner,
                "아니 13일로",
                "propose_roster_cells",
                "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"" + thirteenth() + "\",\"replaces\":\"" + leaked
                        + "\"}");

        assertThat(refused.outcome()).isEqualTo(ToolCallOutcome.NOT_FOUND);
        assertThat(world.actions.pending(world.owner)).isEmpty();
        assertThat(world.store.find(world.minji, minjis.id()).orElseThrow().status())
                .isEqualTo(PendingAction.Status.PENDING);
    }

    /** 다른 바꿈(빼기 → 쉬게 하기)·다른 사람·다른 종류(고르기 카드)의 카드를 가리키면 고침이 아니다 — 새 카드를 만들지 않고 앞 카드도 그대로다. */
    @Test
    void replacesMustBeTheSameEditOnTheSameRosterAndPeople() {
        PendingAction first = clearMinji(DEC_12, null);
        world.editCells.apply(world.owner, world.published.id(), minjiOn(thirteenth()), false);
        String a1 = refOf(first);

        String otherKind = world.call(
                        world.owner,
                        "아니 13일 쉬게 해 줘",
                        "propose_roster_cells",
                        "{\"edit\":\"DAY_OFF\",\"name\":\"민지\",\"date\":\"" + thirteenth() + "\",\"replaces\":\"" + a1
                                + "\"}")
                .content();
        String otherPerson = world.call(
                        world.owner,
                        "아니 서연 12일로",
                        "propose_roster_cells",
                        "{\"edit\":\"CLEAR\",\"name\":\"서연\",\"date\":\"2026-12-12\",\"replaces\":\"" + a1 + "\"}")
                .content();
        String r1 = world.ref(world.owner, AssistantKinds.ROSTER, world.published.id());
        world.call(
                world.owner,
                "민지 근무 빼 줘",
                "propose_roster_cells",
                "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"roster\":\"" + r1 + "\"}");
        PendingAction choice = world.card(world.owner);

        for (String result : List.of(otherKind, otherPerson)) {
            assertThat(result).as(result).contains(ProposeRosterCellsTool.NOT_THE_SAME_CARD);
        }
        // 고르기 카드를 가리킨 것은 그 물음에 말로 답한 것이다 — 막지 않는다(answeringADayChoiceInWordsClosesTheChoiceCard).
        assertThat(world.actions.pending(world.owner))
                .extracting(PendingAction::kind)
                .containsExactlyInAnyOrder(ProposeRosterCellsTool.KIND, RosterDesk.ChoiceCards.KIND);
        assertThat(choice.kind()).isEqualTo(RosterDesk.ChoiceCards.KIND);
        assertThat(world.store.find(world.owner, first.id()).orElseThrow().status())
                .isEqualTo(PendingAction.Status.PENDING);
    }

    private LocalDate thirteenth() {
        return DEC_12.plusDays(1);
    }

    private CellChange minjiOn(LocalDate day) {
        return new CellChange(
                List.of(),
                List.of(RosterAssignment.manual(
                        world.member(world.published.id(), world.minji),
                        day,
                        RosterAgentWorld.OPEN,
                        RosterAgentWorld.BARISTA)));
    }

    /** 민지의 그날 근무를 빼는 카드 — {@code replaces}가 있으면 고침이다. 13일은 민지 근무를 먼저 칠한다. */
    private PendingAction clearMinji(LocalDate day, String replaces) {
        boolean painted = world.rosters.publishedSnapshot(world.published.id()).orElseThrow().assignments().stream()
                .anyMatch(cell -> world.isAccount(cell.memberId(), world.minji)
                        && cell.date().equals(day));
        if (!painted) {
            world.editCells.apply(world.owner, world.published.id(), minjiOn(day), false);
        }
        String result = world.call(
                        world.owner,
                        replaces == null ? "민지 " + day.getDayOfMonth() + "일 근무 빼 줘" : "아니 13일로",
                        "propose_roster_cells",
                        "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"" + day + "\""
                                + (replaces == null ? "" : ",\"replaces\":\"" + replaces + "\"") + "}")
                .content();
        assertThat(result).as(result).contains("\"waiting_for\"");
        return world.card(world.owner);
    }

    private String refOf(PendingAction card) {
        return world.ref(world.owner, AssistantKinds.ACTION, card.id());
    }

    private void assertSuperseded(PendingAction card) {
        PendingAction closed = world.store.find(world.owner, card.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(PendingAction.Status.DECLINED);
        assertThat(closed.closure().orElseThrow().reason()).isEqualTo(PendingAction.Closure.Reason.SUPERSEDED);
    }

    // ---- 오염 표시는 남의 글을 낼 때만 ----

    /** 멤버가 자기 신청을 읽고 고치는 턴은 오염되지 않아 자동 모드의 신청 고치기가 바로 된다. 근무표 목록·내 근무도 남의 글이 아니다. */
    @Test
    void readingMyOwnRequestLeavesMyRequestEditAutomatic() {
        world.automatic(world.junho);
        world.submit.submit(world.junho, world.requesting.id(), new RequestInput(List.of(), null, "먼저 냈어요"));
        var turn = world.turn(world.junho, "24일도 안 돼");

        world.call(turn, "list_rosters", "{}");
        assertThat(turn.tainted()).as("list_rosters").isFalse();
        world.call(turn, "list_my_shifts", "{}");
        assertThat(turn.tainted()).as("list_my_shifts").isFalse();
        world.call(turn, "get_roster_requests", "{}");
        assertThat(turn.tainted()).as("내 신청은 내 글").isFalse();
        String result = world.call(
                        turn, "propose_roster_request", "{\"unavailable\":[\"2026-12-24\"],\"confidence\":95}")
                .content();

        assertThat(result).contains("\"applied\":true");
    }

    /** 모임장이 남의 신청·그날 일하는 사람을 읽은 턴은 오염된다 — 사람이 말한 이름뿐이면 새로 읽은 남의 글이 없다. */
    @Test
    void othersNamesAndNotesStillTaintUnlessTheUserSaidThem() {
        world.submit.submit(world.minji, world.requesting.id(), new RequestInput(List.of(), null, "주말은 꼭 쉬고 싶어요"));

        var named = world.turn(world.owner, "민지 신청 뭐 냈어?");
        world.call(named, "get_roster_requests", "{\"name\":\"민지\"}");
        var notSent = world.turn(world.owner, "신청 누가 안 했어?");
        world.call(notSent, "get_roster_requests", "{}");
        var day = world.turn(world.owner, "12일 누구 일해?");
        world.call(day, "get_roster_day", "{\"date\":\"2026-12-12\"}");
        var saidNames = world.turn(world.owner, "12일 민지랑 서연 일해?");
        world.call(saidNames, "get_roster_day", "{\"date\":\"2026-12-12\"}");
        var overview = world.turn(world.owner, "근무 상황 보여 줘");
        world.call(overview, "get_roster_status", "{}");
        var mine = world.turn(world.junho, "내 근무 현황");
        world.call(mine, "get_roster_status", "{}");

        assertThat(named.tainted()).as("하고 싶은 말은 남의 글").isTrue();
        assertThat(notSent.tainted()).as("안 낸 사람들의 이름").isTrue();
        assertThat(day.tainted()).isTrue();
        assertThat(saidNames.tainted()).as("사람이 말한 이름뿐").isFalse();
        assertThat(overview.tainted()).as("멤버별 줄의 이름").isTrue();
        assertThat(mine.tainted()).as("멤버가 보는 자기 수").isFalse();
    }

    // ---- 근무 맥락 ----

    /** 모임장·근무하는 멤버는 근무표 일이 있고, 근무하지 않는 멤버는 없다. 수만 싣는다. */
    @Test
    void rosterContextCountsOnlyAndOnlyForPeopleWithRosterWork() {
        RosterTurnContext context = new RosterTurnContext(
                world.desk::teamsOf, world.rosters, world.teams, world.swaps, world.viewSwaps, world.ask, world.clock);

        RosterTurnContext.Line leader = context.of(world.owner).orElseThrow();
        RosterTurnContext.Line member = context.of(world.junho).orElseThrow();

        assertThat(leader.leads()).isTrue();
        assertThat(leader.requestsOpen()).isEqualTo(1);
        assertThat(member.leads()).isFalse();
        assertThat(member.works()).isTrue();
        assertThat(context.of(world.jisu)).as("근무하지 않는 멤버").isEmpty();
        assertThat(leader.text())
                .startsWith("CONTEXT: has_active_roster=true; leads_roster=true")
                .doesNotContain("카페팀", "근무표", "민지");

        var prompts = new RosterContextPrompts((key, ctx) -> "PROMPT\nNow: today", context);
        ToolContext guide = ToolContext.root(
                world.turn(world.owner, "x").principal(), world.conversation, AssistantAgents.GUIDE.key());
        ToolContext readOnly = ToolContext.root(
                world.turn(world.owner, "x").principal(), world.conversation, AssistantAgents.GUIDE_READ_ONLY.key());
        ToolContext outsider = ToolContext.root(
                world.turn(world.jisu, "x").principal(), world.conversation, AssistantAgents.GUIDE.key());

        assertThat(prompts.textOf("agent-guide", guide)).isEqualTo("PROMPT\nNow: today\n" + leader.text());
        assertThat(prompts.textOf("agent-guide", readOnly)).isEqualTo("PROMPT\nNow: today");
        assertThat(prompts.textOf("agent-guide", outsider)).isEqualTo("PROMPT\nNow: today");
    }
}
