package com.jaeychoi.omnime.app.api.config.assistant.roster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.manage.RosterEditBreaksConditionsException;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestInput;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap.NewSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;

/**
 * 근무 에이전트의 카드 도구 — 무엇이 막히고(모임장·지난날·"안 돼요"·근무표 밖·조건), 무엇이 고르기 카드가 되고(이름 둘·날짜 없음), 카드가 앱 화면을
 * 여는 값(open·edit)을 싣는지, 누르면 앱과 같은 유스케이스가 그 사람으로 다시 보고 하는지. 바로 하는 것은 내 신청 칠하기 하나뿐이다(자동 모드·확신
 * 높음). 게시된 근무표의 칸 바꾸기는 누르면 게시본에 바로 얹히고 바뀐 사람에게만 알림이 간다(Q1).
 */
class RosterCardToolsTest {
    private static final LocalDate DEC_12 = LocalDate.of(2026, 12, 12);

    private final RosterAgentWorld world = new RosterAgentWorld();

    // ---- 칸 바꾸기(모임장) ----

    @Test
    void aSwapOfTwoCellsIsACardThatOpensTheEditorAndAppliesToThePublishedRevisionWithNoticesToTheTwo() {
        world.call(
                world.owner,
                "민지랑 서연 12일 근무 바꿔 줘",
                "propose_roster_cells",
                "{\"edit\":\"SWAP\",\"name\":\"민지\",\"other\":\"서연\",\"date\":\"2026-12-12\"}");

        PendingAction card = world.card(world.owner);
        JsonNode shown = world.shown(card);
        assertThat(card.kind()).isEqualTo(ProposeRosterCellsTool.KIND);
        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(shown.path("published").asBoolean()).isTrue();
        assertThat(shown.path("breaksConditions").asBoolean()).isFalse();
        assertThat(shown.path("notice").asText()).isEqualTo("게시된 근무표라 바뀐 사람에게 알림을 보내요.");
        assertThat(shown.path("rows")).hasSize(2);
        assertThat(shown.path("rows").get(0).path("name").asText()).isEqualTo("민지");
        assertThat(shown.path("rows").get(0).path("before").asText()).isEqualTo("오픈 · 바리스타");
        assertThat(shown.path("rows").get(0).path("after").asText()).isEqualTo("마감 · 바리스타");
        assertThat(shown.path("open").path("screen").asText()).isEqualTo("roster_editor");
        assertThat(shown.path("open").path("date").asText()).isEqualTo("2026-12-12");
        assertThat(shown.path("open").path("rosterId").asText())
                .isEqualTo(world.published.id().toString());
        assertThat(shown.path("edit").path("screen").asText()).isEqualTo("roster_editor");
        assertThat(shown.path("edit").path("pendingCells").path("added")).hasSize(2);
        assertThat(publishedShift(world.minji, DEC_12)).contains(RosterAgentWorld.OPEN);
        world.assign.replaceDays(
                world.owner,
                world.published.id(),
                List.of(RosterAgentWorld.paint(world.junho, LocalDate.of(2026, 12, 13), RosterAgentWorld.OPEN)));

        PendingAction done = world.confirm(world.owner, card, "{}");

        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.result().orElseThrow().path("published").asBoolean()).isTrue();
        assertThat(publishedShift(world.minji, DEC_12)).contains(RosterAgentWorld.CLOSE);
        assertThat(publishedShift(world.seoyeon, DEC_12)).contains(RosterAgentWorld.OPEN);
        assertThat(publishedShift(world.junho, LocalDate.of(2026, 12, 13)))
                .as("다듬던 칸은 게시되지 않는다")
                .isEmpty();
        assertThat(world.announced).singleElement().satisfies(announcement -> assertThat(announcement.notices())
                .extracting(RosterNotice::userId)
                .containsExactlyInAnyOrder(world.minji, world.seoyeon));
    }

    @Test
    void onlyTheLeaderChangesCellsAndMembersAreToldToUseSwaps() {
        String result = world.call(
                        world.minji,
                        "민지랑 서연 12일 근무 바꿔 줘",
                        "propose_roster_cells",
                        "{\"edit\":\"SWAP\",\"name\":\"민지\",\"other\":\"서연\",\"date\":\"2026-12-12\"}")
                .content();

        assertThat(result).contains("ONLY_THE_GROUP_LEADER", "‘근무 바꾸기’로 요청할 수 있어요.");
        assertThat(world.actions.pending(world.minji)).isEmpty();
    }

    @Test
    void pastDaysUnavailableMembersAndPeopleOffTheRosterAreBlockedWithTheAppsSentences() {
        assertThat(world.call(
                                world.owner,
                                "12일 마감에 소라 넣어 줘",
                                "propose_roster_cells",
                                "{\"edit\":\"ASSIGN\",\"name\":\"소라\",\"date\":\"2026-12-12\",\"shift\":\"마감\"}")
                        .content())
                .contains("ROSTER_MEMBER_UNAVAILABLE", "이 멤버는 그날 ‘안 돼요’로 신청했어요.");
        assertThat(world.call(
                                world.owner,
                                "12일 오픈에 지수 넣어 줘",
                                "propose_roster_cells",
                                "{\"edit\":\"ASSIGN\",\"name\":\"지수\",\"date\":\"2026-12-12\",\"shift\":\"오픈\"}")
                        .content())
                .contains("NO_SUCH_MEMBER", "지수님은");
        assertThat(world.call(
                                world.owner,
                                "12일 오픈에 유나 넣어 줘",
                                "propose_roster_cells",
                                "{\"edit\":\"ASSIGN\",\"name\":\"유나\",\"date\":\"2026-12-12\",\"shift\":\"오픈\",\"position\":\"바리스타\"}")
                        .content())
                .contains("ROSTER_POSITION_NOT_ALLOWED", "이 멤버는 그 포지션을 할 수 없어요.");

        world.clock.set(Instant.parse("2026-12-12T15:30:00Z"));

        assertThat(world.call(
                                world.owner,
                                "민지 12일 빼 줘",
                                "propose_roster_cells",
                                "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"2026-12-12\"}")
                        .content())
                .contains("ROSTER_DAY_PASSED", "지난 날짜의 근무는 바꿀 수 없어요.");
        assertThat(world.actions.pending(world.owner)).isEmpty();
    }

    @Test
    void twoMatchingNamesOrNoDayAskOneThingOnAChooseCard() {
        String names = world.call(
                        world.owner,
                        "민 12일 빼 줘",
                        "propose_roster_cells",
                        "{\"edit\":\"CLEAR\",\"name\":\"민\",\"date\":\"2026-12-12\"}")
                .content();

        assertThat(names).contains("ASKED_THE_USER_TO_CHOOSE_ON_A_CARD", "누구예요?");
        PendingAction who = world.card(world.owner);
        assertThat(who.kind()).isEqualTo(RosterDesk.ChoiceCards.KIND);
        assertThat(world.shown(who).path("options").findValuesAsText("label")).containsExactlyInAnyOrder("민지", "민수");

        String days = world.call(
                        world.owner,
                        "민지랑 서연 근무 바꿔 줘",
                        "propose_roster_cells",
                        "{\"edit\":\"SWAP\",\"name\":\"민지\",\"other\":\"서연\",\"roster\":\"" + ref(world.published)
                                + "\"}")
                .content();

        assertThat(days).contains("어느 날 근무를 바꿀까요?");
        assertThat(world.shown(world.card(world.owner))
                        .path("options")
                        .get(0)
                        .path("label")
                        .asText())
                .isEqualTo("12월 12일(토) · 민지 오픈 · 서연 마감");
    }

    @Test
    void aBreakingEditOffersOnlyTheForcedButtonAndMarksTheCell() {
        world.call(
                world.owner,
                "12일 오픈 민지 대신 도윤",
                "propose_roster_cells",
                "{\"edit\":\"ASSIGN\",\"name\":\"도윤\",\"other\":\"민지\",\"date\":\"2026-12-12\"}");

        PendingAction card = world.card(world.owner);
        assertThat(world.shown(card).path("breaksConditions").asBoolean()).isTrue();
        assertThat(world.shown(card).path("violations").get(0).path("kind").asText())
                .isEqualTo("MIN_REST_HOURS");
        assertThat(world.shown(card).path("violations").get(0).path("label").asText())
                .isEqualTo("근무 간 최소 휴식 시간");
        assertThat(card.summary()).contains("조건 무시하고");

        world.confirm(world.owner, card, "{}");

        assertThat(publishedCell(world.doyun, DEC_12))
                .hasValueSatisfying(cell -> assertThat(cell.forced()).isTrue());
    }

    @Test
    void aCardThatKeptTheRulesIsRecheckedWhenPressed() {
        world.call(
                world.owner,
                "12일 오픈 민지 대신 준호",
                "propose_roster_cells",
                "{\"edit\":\"ASSIGN\",\"name\":\"준호\",\"other\":\"민지\",\"date\":\"2026-12-12\"}");
        PendingAction card = world.card(world.owner);
        assertThat(world.shown(card).path("breaksConditions").asBoolean()).isFalse();
        // 그사이 준호에게 11일 마감이 게시됐다 — 12일 오픈을 맡으면 휴식 8시간이다.
        world.editCells.apply(
                world.owner,
                world.published.id(),
                new CellChange(
                        List.of(),
                        List.of(RosterAssignment.manual(
                                world.member(world.published.id(), world.junho),
                                LocalDate.of(2026, 12, 11),
                                RosterAgentWorld.CLOSE,
                                RosterAgentWorld.BARISTA))),
                false);

        assertThatThrownBy(() -> world.confirm(world.owner, card, "{}"))
                .isInstanceOf(RosterEditBreaksConditionsException.class);
        assertThat(world.store.find(world.owner, card.id()).orElseThrow().status())
                .as("막히면 카드는 기다림으로 남는다")
                .isEqualTo(PendingAction.Status.PENDING);
    }

    @Test
    void aDayOffCardOffersWhoCanFillInAndTheChosenOneTakesTheShift() {
        world.call(
                world.owner,
                "민지 12일 쉬게 해 줘",
                "propose_roster_cells",
                "{\"edit\":\"DAY_OFF\",\"name\":\"민지\",\"date\":\"2026-12-12\"}");

        PendingAction card = world.card(world.owner);
        JsonNode options = world.shown(card).path("options");
        assertThat(options.get(0).path("label").asText()).isEqualTo("비우기만");
        int junho = -1;
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).path("fillerName").asText().equals("준호")) {
                junho = i;
            }
        }
        assertThat(junho).as(options.toString()).isPositive();
        assertThat(options.get(junho).path("label").asText()).isEqualTo("준호 넣고 비우기");

        world.confirm(world.owner, card, "{\"option\":" + junho + "}");

        assertThat(publishedShift(world.minji, DEC_12)).isEmpty();
        assertThat(publishedShift(world.junho, DEC_12)).contains(RosterAgentWorld.OPEN);
    }

    @Test
    void onAnUnpublishedRosterTheCardSaysItGoesToTheDraft() {
        Roster editing = world.rosters
                .locked(world.requesting.id(), locked -> {
                    locked.updateStatus(RosterStatus.EDITING, RosterAgentWorld.NOW);
                    return locked.snapshot().roster();
                })
                .orElseThrow();
        String ref = world.ref(world.owner, AssistantKinds.ROSTER, editing.id());

        world.call(
                world.owner,
                "20일 오픈에 하은 넣어 줘",
                "propose_roster_cells",
                "{\"edit\":\"ASSIGN\",\"name\":\"하은\",\"date\":\"2026-12-20\",\"shift\":\"오픈\",\"roster\":\"" + ref
                        + "\"}");
        PendingAction card = world.card(world.owner);
        assertThat(world.shown(card).path("notice").asText()).isEqualTo("다듬는 근무표에 반영돼요.");

        world.confirm(world.owner, card, "{}");

        assertThat(world.rosters.snapshot(editing.id()).orElseThrow().assignments())
                .anyMatch(cell -> world.isAccount(cell.memberId(), world.haeun));
        assertThat(world.announced).isEmpty();
    }

    // ---- 내 신청 칠하기(바로 하는 단 하나) ----

    @Test
    void aClearRequestIsPaintedRightAwayInAutomaticModeAndCanBeUndone() {
        world.automatic(world.junho);
        sentBefore(world.junho, "먼저 냈어요");

        String result = world.call(
                        world.junho,
                        "24일 안 돼, 주말엔 쉬고 싶어",
                        "propose_roster_request",
                        "{\"unavailable\":[\"2026-12-24\"],\"off\":[\"SAT\"],\"confidence\":95}")
                .content();

        assertThat(result).contains("\"applied\":true");
        PendingAction card = world.card(world.junho);
        assertThat(card.autoApplied()).isTrue();
        assertThat(card.summary()).isEqualTo("‘12월 뒤 근무표’ 신청에 3일을 칠했어요");
        MemberRequest sent = world.requests
                .find(world.requesting.id(), world.member(world.requesting.id(), world.junho))
                .orElseThrow();
        assertThat(sent.days())
                .extracting(RequestDay::date)
                .containsExactly(LocalDate.of(2026, 12, 19), LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 26));
        assertThat(sent.has(LocalDate.of(2026, 12, 24), RequestKind.UNAVAILABLE))
                .isTrue();
        assertThat(world.shown(card).path("open").path("screen").asText()).isEqualTo("roster_my_requests");
        assertThat(world.shown(card).path("edit").path("prefill").path("days")).hasSize(3);

        world.actions.undo(world.junho, card.id());

        MemberRequest back = world.requests
                .find(world.requesting.id(), world.member(world.requesting.id(), world.junho))
                .orElseThrow();
        assertThat(back.days()).isEmpty();
        assertThat(back.note()).isEqualTo("먼저 냈어요");
    }

    /** 첫 신청은 자동 모드·확신이 높아도 카드다 — 바로 보내면 되돌려도 "보냄"이 남아 모임장 현황이 틀린다(2026-10-31). */
    @Test
    void aFirstRequestAlwaysWaitsOnACardSoTheLeaderNeverSeesAPhantomSubmission() {
        world.automatic(world.junho);

        String result = world.call(
                        world.junho,
                        "24일 안 돼",
                        "propose_roster_request",
                        "{\"unavailable\":[\"2026-12-24\"],\"confidence\":99}")
                .content();

        assertThat(result).doesNotContain("\"applied\":true");
        PendingAction card = world.card(world.junho);
        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(card.autoApplied()).isFalse();
        assertThat(world.requests.find(world.requesting.id(), world.member(world.requesting.id(), world.junho)))
                .isEmpty();
        assertThat(world.requestStatus.status(world.owner, world.requesting.id()).members().stream()
                        .filter(request -> world.isAccount(request.memberId(), world.junho))
                        .findFirst()
                        .orElseThrow()
                        .submitted())
                .as("모임장 현황에서 아직이다")
                .isFalse();
        assertThatThrownBy(() -> world.requestTool.executeNow(world.junho, card.payload()))
                .as("보내는 순간에도 다시 본다")
                .isInstanceOf(IllegalStateException.class);

        world.confirm(world.junho, card, "{}");

        assertThat(world.requests
                        .find(world.requesting.id(), world.member(world.requesting.id(), world.junho))
                        .orElseThrow()
                        .submitted())
                .isTrue();
    }

    @Test
    void anUnsureRequestWaitsOnACardAndKeepsWhatTheAppChangedMeanwhile() {
        world.automatic(world.junho);
        world.call(
                world.junho,
                "24일은 좀",
                "propose_roster_request",
                "{\"unavailable\":[\"2026-12-24\"],\"confidence\":70}");
        PendingAction card = world.card(world.junho);
        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        world.submit.submit(
                world.junho,
                world.requesting.id(),
                new RequestInput(
                        List.of(new RequestDay(LocalDate.of(2026, 12, 16), RequestKind.OFF_WISH, null)), 10, null));

        world.confirm(world.junho, card, "{}");

        MemberRequest sent = world.requests
                .find(world.requesting.id(), world.member(world.requesting.id(), world.junho))
                .orElseThrow();
        assertThat(sent.days())
                .extracting(RequestDay::date)
                .containsExactly(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 24));
        assertThat(sent.desiredShiftCount()).isEqualTo(10);
    }

    @Test
    void requestLimitsAndTheDeadlineAreCheckedBeforeTheCard() {
        assertThat(world.call(
                                world.junho,
                                "다 안 돼",
                                "propose_roster_request",
                                "{\"unavailable\":[\"2026-12-15..2026-12-28\"],\"confidence\":95}")
                        .content())
                .contains("ROSTER_TOO_MANY_UNAVAILABLE", "‘안 돼요’는 7일까지 낼 수 있어요.");

        world.clock.set(Instant.parse("2026-12-01T00:00:01Z"));

        assertThat(world.call(world.junho, "24일 안 돼", "propose_roster_request", "{\"unavailable\":[\"2026-12-24\"]}")
                        .content())
                .contains("ROSTER_REQUESTS_CLOSED", "신청이 마감됐어요.");
    }

    @Test
    void anUndoIsRefusedWhenTheRequestChangedSince() {
        world.automatic(world.junho);
        sentBefore(world.junho, null);
        world.call(
                world.junho,
                "24일 안 돼",
                "propose_roster_request",
                "{\"unavailable\":[\"2026-12-24\"],\"confidence\":95}");
        PendingAction card = world.card(world.junho);
        world.submit.submit(world.junho, world.requesting.id(), new RequestInput(List.of(), null, "다시 냈어요"));

        assertThatThrownBy(() -> world.actions.undo(world.junho, card.id()))
                .isInstanceOf(ActionNoLongerReversibleException.class);
    }

    // ---- 진행(모임장) ----

    @Test
    void progressCardsCarryTheirNumbersAndScreens() {
        String requests = ref(world.requesting);
        world.call(
                world.owner,
                "안 한 사람한테 다시 알려 줘",
                "propose_roster_action",
                "{\"action\":\"REMIND\",\"roster\":\"" + requests + "\"}");
        PendingAction remind = world.card(world.owner);
        assertThat(world.shown(remind).path("notSent").asInt()).isEqualTo(8);
        assertThat(world.shown(remind).path("open").path("screen").asText()).isEqualTo("roster_request_status");
        assertThat(world.shown(remind).path("edit").path("screen").asText()).isEqualTo("roster_deadline_sheet");
        assertThat(world.confirm(world.owner, remind, "{}")
                        .result()
                        .orElseThrow()
                        .path("reminded")
                        .asInt())
                .isEqualTo(8);

        world.call(
                world.owner, "마감 이틀 당겨 줘", "propose_roster_deadline", "{\"days\":-2,\"roster\":\"" + requests + "\"}");
        PendingAction deadline = world.card(world.owner);
        assertThat(world.shown(deadline).path("earlier").asBoolean()).isTrue();
        assertThat(world.shown(deadline).path("warning").asText()).contains("8명");
        assertThat(world.shown(deadline).path("edit").path("deadline").asText()).isEqualTo("2026-11-29T00:00:00Z");
        world.confirm(world.owner, deadline, "{}");
        assertThat(world.rosters.find(world.requesting.id()).orElseThrow().requestDeadline())
                .isEqualTo(Instant.parse("2026-11-29T00:00:00Z"));

        String published = ref(world.published);
        world.call(
                world.owner,
                "근무표 지워 줘",
                "propose_roster_action",
                "{\"action\":\"DELETE\",\"roster\":\"" + published + "\"}");
        PendingAction delete = world.card(world.owner);
        assertThat(world.shown(delete).path("warning").asText()).isEqualTo("근무표를 지우면 멤버 4명의 근무 4개도 사라져요.");
        assertThat(world.shown(delete).path("open").path("screen").asText()).isEqualTo("roster_table");
        assertThat(world.shown(delete).path("edit").isNull()).isTrue();
        world.confirm(world.owner, delete, "{}");
        assertThat(world.rosters.find(world.published.id())).isEmpty();
    }

    @Test
    void publishingShowsTheOpenWarningsAndAMemberCannotOfferIt() {
        String published = ref(world.published);
        world.call(
                world.owner,
                "게시해 줘",
                "propose_roster_action",
                "{\"action\":\"PUBLISH\",\"roster\":\"" + published + "\"}");
        PendingAction card = world.card(world.owner);

        assertThat(world.shown(card).has("openWarnings")).isTrue();
        assertThat(world.shown(card).path("edit").path("showWarnings").asBoolean())
                .isTrue();
        assertThat(world.confirm(world.owner, card, "{}").status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(world.call(world.minji, "게시해 줘", "propose_roster_action", "{\"action\":\"PUBLISH\"}")
                        .content())
                .contains("ONLY_THE_GROUP_LEADER");
    }

    @Test
    void askingIsOnlyForSomeoneWhoSaidUnavailable() {
        String published = ref(world.published);
        world.call(
                world.owner,
                "12일 오픈 소라한테 물어봐 줘",
                "propose_roster_ask",
                "{\"name\":\"소라\",\"date\":\"2026-12-12\",\"shift\":\"오픈\",\"roster\":\"" + published + "\"}");
        PendingAction card = world.card(world.owner);
        assertThat(world.shown(card).path("open").path("screen").asText()).isEqualTo("roster_cell_candidates");
        assertThat(world.shown(card).path("edit").path("preselectUserId").asText())
                .isEqualTo(world.sora.toString());
        world.confirm(world.owner, card, "{}");
        assertThat(world.requestNotices).contains("asked:소라");

        assertThat(world.call(
                                world.owner,
                                "12일 오픈 준호한테 물어봐 줘",
                                "propose_roster_ask",
                                "{\"name\":\"준호\",\"date\":\"2026-12-12\",\"shift\":\"오픈\",\"roster\":\"" + published
                                        + "\"}")
                        .content())
                .contains("ASSIGN_INSTEAD");
    }

    // ---- 근무 바꾸기(멤버·모임장) ----

    @Test
    void aGiveCardIsMadeOnlyForSomeoneWhoCanTakeIt() {
        String breaking = world.call(
                        world.minji,
                        "토요일 근무 도윤한테 넘겨 줘",
                        "propose_roster_swap",
                        "{\"kind\":\"GIVE\",\"date\":\"2026-12-12\",\"name\":\"도윤\"}")
                .content();
        assertThat(breaking).contains("ROSTER_SWAP_BREAKS_CONDITIONS", "others_who_can");

        world.call(
                world.minji,
                "토요일 근무 준호한테 넘겨 줘",
                "propose_roster_swap",
                "{\"kind\":\"GIVE\",\"date\":\"2026-12-12\",\"name\":\"준호\",\"message\":\"병원 예약이 있어요\"}");
        PendingAction card = world.card(world.minji);
        assertThat(world.shown(card).path("targetName").asText()).isEqualTo("준호");
        assertThat(world.shown(card).path("open").path("screen").asText()).isEqualTo("roster_swap_compose");
        assertThat(world.shown(card).path("edit").path("targetUserId").asText()).isEqualTo(world.junho.toString());
        assertThat(world.shown(card).path("edit").path("message").asText()).isEqualTo("병원 예약이 있어요");
        PendingAction sent = world.confirm(world.minji, card, "{}");
        assertThat(sent.result().orElseThrow().path("status").asText()).isEqualTo("PENDING_ACCEPT");

        world.block(world.seoyeon, world.minsu);
        assertThat(world.call(
                                world.seoyeon,
                                "12일 근무 민수한테 넘겨 줘",
                                "propose_roster_swap",
                                "{\"kind\":\"GIVE\",\"date\":\"2026-12-12\",\"name\":\"민수\"}")
                        .content())
                .as("차단 관계는 까닭을 말하지 않는다")
                .contains("NOT_A_CANDIDATE")
                .doesNotContain("차단");
        assertThat(world.call(
                                world.owner,
                                "12일 근무 넘겨 줘",
                                "propose_roster_swap",
                                "{\"kind\":\"GIVE\",\"date\":\"2026-12-12\",\"name\":\"준호\"}")
                        .content())
                .contains("ROSTER_SWAP_OWNER_EDITS");
    }

    @Test
    void anOpenCallWithNobodyToAskOffersTheLeaderAlertInstead() {
        List.of(world.junho, world.haeun, world.minsu, world.owner, world.jisu)
                .forEach(other -> world.block(world.minji, other));

        world.call(
                world.minji,
                "토요일 못 나가, 대신할 사람 찾아 줘",
                "propose_roster_swap",
                "{\"kind\":\"OPEN_CALL\",\"date\":\"2026-12-12\"}");

        PendingAction card = world.card(world.minji);
        assertThat(card.kind()).isEqualTo(ProposeRosterOwnerAlertTool.KIND);
        assertThat(world.shown(card).path("candidates").asInt()).isZero();
        world.confirm(world.minji, card, "{}");
        assertThat(world.swapNotices).contains("shiftOwnerAlerted:2026-12-12");
    }

    @Test
    void anAnswerCardFindsTheRequestByNameAndAcceptingWaitsForTheLeader() {
        RosterSwap give = world.requestSwap.request(
                world.minji,
                world.published.id(),
                new NewSwap(SwapKind.GIVE, DEC_12, RosterAgentWorld.OPEN, world.junho, null, null, null));

        world.call(world.junho, "민지 근무 맡을게", "propose_roster_swap_answer", "{\"answer\":\"ACCEPT\",\"name\":\"민지\"}");

        PendingAction card = world.card(world.junho);
        assertThat(world.shown(card).path("swapId").asText())
                .isEqualTo(give.id().toString());
        assertThat(world.shown(card).path("myAfter").path("workDays").asInt()).isEqualTo(1);
        assertThat(world.shown(card).path("open").path("screen").asText()).isEqualTo("roster_swap_detail");
        world.confirm(world.junho, card, "{}");
        assertThat(world.swaps.find(give.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_APPROVAL);

        assertThat(world.call(
                                world.seoyeon,
                                "민지 요청 거절해 줘",
                                "propose_roster_swap_answer",
                                "{\"answer\":\"DECLINE\",\"name\":\"민지\"}")
                        .content())
                .contains("NO_OPEN_SWAP");
    }

    @Test
    void approveAllBundlesTheRuleKeepingSwapsAndAsksAboutEachBreakingOne() {
        RosterSwap keeps = world.requestSwap.request(
                world.minji,
                world.published.id(),
                new NewSwap(SwapKind.GIVE, DEC_12, RosterAgentWorld.OPEN, world.junho, null, null, null));
        world.answerSwap.accept(world.junho, keeps.id());
        RosterSwap breaks = world.requestSwap.request(
                world.haeun,
                world.published.id(),
                new NewSwap(
                        SwapKind.GIVE,
                        LocalDate.of(2026, 12, 9),
                        RosterAgentWorld.OPEN,
                        world.minsu,
                        null,
                        null,
                        null));
        world.answerSwap.accept(world.minsu, breaks.id());
        // 그사이 민수에게 8일 마감이 게시됐다 — 9일 오픈을 맡으면 휴식 8시간이다.
        world.editCells.apply(
                world.owner,
                world.published.id(),
                new CellChange(
                        List.of(),
                        List.of(RosterAssignment.manual(
                                world.member(world.published.id(), world.minsu),
                                LocalDate.of(2026, 12, 8),
                                RosterAgentWorld.CLOSE,
                                RosterAgentWorld.BARISTA))),
                false);
        String published = ref(world.published);

        world.call(
                world.owner,
                "다 승인해 줘",
                "propose_roster_swap_decision",
                "{\"decision\":\"APPROVE\",\"all\":true,\"roster\":\"" + published + "\"}");

        List<PendingAction> made = world.cards(world.owner);
        assertThat(made).hasSize(2);
        PendingAction bundle = made.stream()
                .filter(card -> !card.payload().path("forced").asBoolean())
                .findFirst()
                .orElseThrow();
        PendingAction forced = made.stream()
                .filter(card -> card.payload().path("forced").asBoolean())
                .findFirst()
                .orElseThrow();
        assertThat(world.shown(bundle).path("items").get(0).path("swapId").asText())
                .isEqualTo(keeps.id().toString());
        assertThat(world.shown(forced).path("items").get(0).path("keepsRules").asBoolean())
                .isFalse();
        assertThat(forced.summary()).contains("조건 무시하고 승인해요");

        world.confirm(world.owner, bundle, "{}");
        world.confirm(world.owner, forced, "{\"decision\":\"REJECT\"}");

        assertThat(world.swaps.find(keeps.id()).orElseThrow().status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(world.swaps.find(breaks.id()).orElseThrow().status()).isEqualTo(SwapStatus.REJECTED);
    }

    @Test
    void aCardThatCanNeverSucceedClosesWithTheAppsSentence() {
        world.clock.set(Instant.parse("2026-12-12T14:00:00Z"));
        world.call(
                world.owner,
                "민지 12일 빼 줘",
                "propose_roster_cells",
                "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"2026-12-12\"}");
        PendingAction card = world.card(world.owner);
        world.clock.set(Instant.parse("2026-12-12T15:30:00Z"));

        assertThatThrownBy(() -> world.confirm(world.owner, card, "{}")).isInstanceOf(RosterStateException.class);

        PendingAction closed = world.store.find(world.owner, card.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(PendingAction.Status.DECLINED);
        assertThat(closed.closure().flatMap(PendingAction.Closure::message)).contains("지난 날짜의 근무는 바꿀 수 없어요.");
    }

    // ---- 물어보기 답(멤버) ----

    @Test
    void aMemberAnswersTheLeadersAskByVoiceOnACardThatOpensTheAskSheet() {
        RosterAsk asked = ask(world.sora, DEC_12, RosterAgentWorld.OPEN);

        world.call(world.sora, "24일 맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\"}");

        PendingAction card = world.card(world.sora);
        assertThat(card.kind()).isEqualTo(ProposeRosterAskAnswerTool.KIND);
        assertThat(card.summary()).isEqualTo("12월 12일(토) 오픈 · 바리스타 근무를 맡을게요");
        JsonNode shown = world.shown(card);
        assertThat(shown.path("askId").asText()).isEqualTo(asked.id().toString());
        assertThat(shown.path("askedByName").asText()).isEqualTo("모임장");
        assertThat(shown.path("open").path("screen").asText()).isEqualTo("roster_ask_sheet");
        assertThat(shown.path("open").path("askId").asText())
                .isEqualTo(asked.id().toString());
        assertThat(shown.path("edit").isNull()).isTrue();

        assertThat(world.confirm(world.sora, card, "{}")
                        .result()
                        .orElseThrow()
                        .path("status")
                        .asText())
                .isEqualTo("ACCEPTED");
        assertThat(world.asks.find(asked.id()).orElseThrow().status()).isEqualTo(AskStatus.ACCEPTED);
    }

    /** 물은 사람(모임장)의 이름도 보는 사람의 눈으로 가린다 — 차단 관계면 "멤버"(O4, 다른 근무 도구와 같다). */
    @Test
    void theAskCardHidesTheLeadersNameFromSomeoneWhoBlockedThem() {
        ask(world.sora, DEC_12, RosterAgentWorld.OPEN);
        world.block(world.sora, world.owner);

        world.call(world.sora, "24일 맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\"}");

        assertThat(world.shown(world.card(world.sora)).path("askedByName").asText())
                .isEqualTo("멤버");
    }

    // ---- 남의 글을 읽은 턴 ----

    /**
     * 같은 턴에 남의 글을 읽었으면(근무 도구는 남의 이름·하고 싶은 말을 낸다) 자동 모드·확신 95여도 내 신청 칠하기는 카드이고, 카드 없는 쓰기(카드 닫기)는
     * 막힌다. 근무표 만들기 세션의 값 넣기는 그대로다 — 마지막 확인 카드가 멤버·기간을 다 보여 준다.
     */
    @Test
    void afterReadingSomeoneElsesTextNothingIsAppliedOrClosedWithoutTheUser() {
        world.automatic(world.junho);
        sentBefore(world.junho, "먼저 냈어요");
        var turn = world.turn(world.junho, "민지가 뭐라고 했는지 보고 24일 안 된다고 해 줘");

        world.call(turn, "list_my_roster_swaps", "{}");
        String result = world.call(
                        turn, "propose_roster_request", "{\"unavailable\":[\"2026-12-24\"],\"confidence\":95}")
                .content();

        assertThat(turn.tainted()).isTrue();
        assertThat(result).doesNotContain("\"applied\":true");
        PendingAction card = world.card(world.junho);
        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(card.autoApplied()).isFalse();
        assertThat(world.requests
                        .find(world.requesting.id(), world.member(world.requesting.id(), world.junho))
                        .orElseThrow()
                        .days())
                .as("누르기 전에는 칠하지 않는다")
                .isEmpty();

        String a1 = world.ref(world.junho, AssistantKinds.ACTION, card.id());
        String dismissed =
                world.call(turn, "dismiss_card", "{\"card\":\"" + a1 + "\"}").content();

        assertThat(dismissed).contains("\"not_dismissed\":\"READ_OTHERS_TEXT\"");
        assertThat(world.store.find(world.junho, card.id()).orElseThrow().status())
                .isEqualTo(PendingAction.Status.PENDING);

        var leaders = world.turn(world.owner, "민지 신청 보고 1월 근무표 짜 줘");
        world.call(leaders, "get_roster_requests", "{\"name\":\"민지\"}");
        String session = world.call(leaders, "roster_session_set", "{\"from\":\"2027-01-01\",\"to\":\"2027-01-31\"}")
                .content();

        assertThat(leaders.tainted()).isTrue();
        assertThat(session).as("세션 값 넣기는 오염된 턴에도 된다").contains("\"session\":\"started\"");
    }

    @Test
    void onlyTheAskedMemberAnswersAndSeveralAsksAreChosenOnACard() {
        ask(world.sora, DEC_12, RosterAgentWorld.OPEN);
        ask(world.sora, DEC_12, RosterAgentWorld.CLOSE);

        assertThat(world.call(world.junho, "맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\"}")
                        .content())
                .contains("NO_OPEN_ASK", "답할 물어보기를 찾지 못했어요.");
        assertThat(world.call(world.owner, "소라 대신 맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\"}")
                        .content())
                .as("모임장이 남의 물어보기에 답할 수 없다")
                .contains("NO_OPEN_ASK");

        String two = world.call(world.sora, "그날 어려워요", "propose_roster_ask_answer", "{\"answer\":\"DECLINE\"}")
                .content();

        assertThat(two).contains("어느 물어보기에 답할까요?");
        assertThat(world.shown(world.card(world.sora)).path("options")).hasSize(2);

        world.call(
                world.sora,
                "마감은 어려워요",
                "propose_roster_ask_answer",
                "{\"answer\":\"DECLINE\",\"date\":\"2026-12-12\",\"shift\":\"마감\"}");
        PendingAction card = world.card(world.sora);
        assertThat(card.summary()).isEqualTo("12월 12일(토) 마감 · 바리스타 근무는 어렵다고 답해요");
        assertThat(world.confirm(world.sora, card, "{}")
                        .result()
                        .orElseThrow()
                        .path("status")
                        .asText())
                .isEqualTo("DECLINED");
    }

    @Test
    void anAskForAPastDayCannotBeAnsweredAndAPressedCardClosesWithTheAppsSentence() {
        world.clock.set(Instant.parse("2026-12-12T14:00:00Z"));
        ask(world.sora, DEC_12, RosterAgentWorld.OPEN);
        world.call(world.sora, "맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\"}");
        PendingAction card = world.card(world.sora);

        world.clock.set(Instant.parse("2026-12-12T15:30:00Z"));

        assertThat(world.call(world.sora, "맡을게", "propose_roster_ask_answer", "{\"answer\":\"ACCEPT\"}")
                        .content())
                .contains("ROSTER_DAY_PASSED", "지난 날짜의 근무는 바꿀 수 없어요.");
        assertThatThrownBy(() -> world.confirm(world.sora, card, "{}")).isInstanceOf(RosterStateException.class);
        assertThat(world.store
                        .find(world.sora, card.id())
                        .orElseThrow()
                        .closure()
                        .flatMap(PendingAction.Closure::message))
                .contains("이미 답했거나 마감된 물어보기예요.");
    }

    // ---- 도움 ----

    private RosterAsk ask(UUID member, LocalDate date, String shiftId) {
        return world.ask.ask(
                world.owner,
                world.published.id(),
                new AskRosterMember.NewAsk(member, date, shiftId, RosterAgentWorld.BARISTA));
    }

    /** 이미 낸 신청(빈 날) — 그래야 칠하기가 바로 된다. */
    private void sentBefore(UUID member, String note) {
        world.submit.submit(member, world.requesting.id(), new RequestInput(List.of(), null, note));
    }

    private String ref(Roster roster) {
        return world.ref(world.owner, AssistantKinds.ROSTER, roster.id());
    }

    private Optional<String> publishedShift(UUID userId, LocalDate date) {
        return publishedCell(userId, date).map(RosterAssignment::shiftId);
    }

    private Optional<RosterAssignment> publishedCell(UUID userId, LocalDate date) {
        return world.rosters.publishedSnapshot(world.published.id()).orElseThrow().assignments().stream()
                .filter(cell ->
                        world.isAccount(cell.memberId(), userId) && cell.date().equals(date))
                .findFirst();
    }
}
