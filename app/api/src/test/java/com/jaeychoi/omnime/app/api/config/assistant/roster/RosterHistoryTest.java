package com.jaeychoi.omnime.app.api.config.assistant.roster;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.manage.DayChange;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/**
 * 끝난 근무표까지 보기(기획 2-4절 "지난달 근무 몇 번이었어?", "10월에 야간 몇 번 했어?")와 근무 현황(2-2절 "이번 달 근무 상황 보여 줘", "누가 제일 많이
 * 일해?"). 보기는 기간으로 끝난 게시 근무표를 고르고, 바꾸는 일은 끝난 근무표를 찾지 않는다. 근무 현황은 모임장에게 멤버별 수를, 멤버에게는 자기 수만
 * 준다.
 *
 * <p>{@link RosterAgentWorld}에 10월 근무표(10월 1~31일, 직접 배정, 게시됨)를 더한다 — 민지 3일(3일 토·4일 일 나이트, 30일 오픈), 서연 10일(토)
 * 오픈. 오늘은 11월 20일이라 끝난 근무표다.
 */
class RosterHistoryTest {

    private final RosterAgentWorld world = new RosterAgentWorld();
    private final Roster october = octoberRoster();

    @Test
    void theFinishedRosterIsReallyFinished() {
        assertThat(october.isPublished()).isTrue();
        assertThat(october.endDate()).isBefore(LocalDate.of(2026, 11, 20));
    }

    @Test
    void lastMonthsShiftsReachTheFinishedRoster() {
        JsonNode out = world.json(world.call(
                world.minji, "10월에 야간 몇 번 했어?", "list_my_shifts", "{\"from\":\"2026-10-01\",\"to\":\"2026-10-31\"}"));

        JsonNode item = out.path("items").get(0);
        assertThat(out.path("items")).hasSize(1);
        assertThat(item.path("title").asText()).isEqualTo("10월 근무표");
        assertThat(item.path("finished").asBoolean()).isTrue();
        assertThat(item.path("work_days").asInt()).isEqualTo(3);
        assertThat(item.path("night_shifts").asInt()).isEqualTo(2);
        assertThat(item.path("weekend_days").asInt()).isEqualTo(2);
    }

    @Test
    void aPeriodOverTwoRostersCountsEachAndTheTotal() {
        JsonNode out = world.json(world.call(
                world.minji,
                "10월 말부터 12월 중순까지 몇 번?",
                "list_my_shifts",
                "{\"from\":\"2026-10-25\",\"to\":\"2026-12-14\"}"));

        assertThat(out.path("items")).hasSize(2);
        assertThat(out.path("total_in_period").path("work_days").asInt()).isEqualTo(2);
    }

    @Test
    void withoutAPeriodFinishedRostersAreOnlyCounted() {
        JsonNode now = world.json(world.call(world.minji, "이번 주 내 근무", "list_my_shifts", "{}"));
        JsonNode listed = world.json(world.call(world.owner, "근무표 뭐 있어?", "list_rosters", "{}"));
        JsonNode inOctober = world.json(
                world.call(world.owner, "10월 근무표", "list_rosters", "{\"from\":\"2026-10-01\",\"to\":\"2026-10-31\"}"));

        assertThat(now.path("items").findValuesAsText("title")).doesNotContain("10월 근무표");
        assertThat(listed.path("finished_rosters").asInt()).isEqualTo(1);
        assertThat(listed.path("items").findValuesAsText("title")).doesNotContain("10월 근무표");
        assertThat(inOctober.path("items")).hasSize(1);
        assertThat(inOctober.path("items").get(0).path("state").asText()).isEqualTo("FINISHED");
    }

    @Test
    void aDayOfAFinishedRosterIsReadableButNotChangeable() {
        String day = world.call(world.minji, "10월 3일 누구랑 일했어?", "get_roster_day", "{\"date\":\"2026-10-03\"}")
                .content();
        String change = world.call(
                        world.owner,
                        "민지 10월 3일 근무 빼 줘",
                        "propose_roster_cells",
                        "{\"edit\":\"CLEAR\",\"name\":\"민지\",\"date\":\"2026-10-03\"}")
                .content();

        assertThat(day).contains("나이트", "민지");
        assertThat(change).contains("NO_ROSTER_ON_THAT_DAY", "그날이 든 근무표를 찾지 못했어요.");
        assertThat(world.cards(world.owner)).isEmpty();
    }

    @Test
    void theLeadersOverviewCountsEveryMemberAndLeavesACardPerRoster() {
        world.ask.ask(
                world.owner,
                world.published.id(),
                new AskRosterMember.NewAsk(
                        world.sora, LocalDate.of(2026, 12, 12), RosterAgentWorld.OPEN, RosterAgentWorld.BARISTA));

        JsonNode out = world.json(world.call(
                world.owner,
                "이번 달 근무 상황 보여 줘",
                "get_roster_status",
                "{\"from\":\"2026-12-01\",\"to\":\"2026-12-31\"}"));

        assertThat(out.path("items")).hasSize(2);
        JsonNode published = out.path("items").get(0);
        assertThat(published.path("state").asText()).isEqualTo("PUBLISHED");
        assertThat(published.path("members")).hasSize(9);
        assertThat(texts(published.path("most_work_days"))).containsExactlyInAnyOrder("민지", "서연", "도윤", "하은");
        assertThat(published.path("work_days_gap").asInt()).isEqualTo(1);
        assertThat(published.path("asks_waiting").asInt()).isEqualTo(1);
        assertThat(published.has("swaps_to_approve")).isTrue();
        JsonNode requesting = out.path("items").get(1);
        assertThat(requesting.path("state").asText()).isEqualTo("REQUESTING");
        assertThat(requesting.path("requests_sent").asText()).endsWith("/9");

        List<PendingAction> cards = world.cards(world.owner);
        assertThat(cards).hasSize(2).allSatisfy(card -> {
            assertThat(card.kind()).isEqualTo(GetRosterStatusTool.OverviewCards.KIND);
            assertThat(card.status()).as("보는 조각이라 끝난 것으로 남는다").isEqualTo(PendingAction.Status.DONE);
            assertThat(world.shown(card).has("edit")).isTrue();
        });
        assertThat(cards.stream()
                        .map(card ->
                                world.shown(card).path("open").path("screen").asText()))
                .containsExactlyInAnyOrder("roster_table", "roster_request_status");
        assertThat(cards.stream()
                        .filter(card -> world.shown(card).path("state").asText().equals("PUBLISHED"))
                        .findFirst()
                        .map(card -> world.shown(card).path("members").size()))
                .contains(9);
    }

    @Test
    void lastMonthsOverviewNamesWhoWorkedMost() {
        JsonNode out = world.json(world.call(
                world.owner,
                "지난달 누가 제일 많이 일했어?",
                "get_roster_status",
                "{\"from\":\"2026-10-01\",\"to\":\"2026-10-31\"}"));

        JsonNode item = out.path("items").get(0);
        assertThat(item.path("state").asText()).isEqualTo("FINISHED");
        assertThat(texts(item.path("most_work_days"))).containsExactly("민지");
        assertThat(item.path("members").get(0).path("night_shifts").asInt()).isEqualTo(2);
        assertThat(item.path("weekend_days_gap").asInt()).isEqualTo(1);
    }

    @Test
    void aMemberAskingTheOverviewGetsOnlyTheirOwnCounts() {
        JsonNode out = world.json(world.call(
                world.minji, "지난달 근무 상황", "get_roster_status", "{\"from\":\"2026-10-01\",\"to\":\"2026-10-31\"}"));

        JsonNode item = out.path("items").get(0);
        assertThat(item.has("only_yours")).isTrue();
        assertThat(item.path("work_days").asInt()).isEqualTo(3);
        assertThat(item.has("members")).isFalse();
        assertThat(out.toString()).doesNotContain("서연");
        PendingAction card = world.card(world.minji);
        assertThat(world.shown(card).path("mine").asBoolean()).isTrue();
        assertThat(world.shown(card).path("myCounts").path("nightShifts").asInt())
                .isEqualTo(2);
        assertThat(world.shown(card).path("open").path("screen").asText()).isEqualTo("roster_table");
    }

    private static List<String> texts(JsonNode array) {
        List<String> found = new ArrayList<>();
        array.forEach(item -> found.add(item.asText()));
        return found;
    }

    /** 10월 근무표 — 9월에 만들어 게시한 것으로 시계를 돌린다. */
    private Roster octoberRoster() {
        world.clock.set(Instant.parse("2026-09-20T03:00:00Z"));
        RosterTemplate nights = world.saveTemplate.create(
                world.owner,
                world.teamId,
                "야간 포함",
                RuleBook.of(
                        List.of(),
                        List.of(
                                ShiftType.of(
                                        "day", "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                                ShiftType.of(
                                        "night",
                                        "나이트",
                                        "N",
                                        LocalTime.of(23, 0),
                                        LocalTime.of(7, 0),
                                        60,
                                        null,
                                        "purple")),
                        List.of(new Demand("day", null, 0, 0), new Demand("night", null, 0, 0)),
                        HolidayMode.WEEKEND,
                        List.of(),
                        List.of()));
        Roster created = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        "10월 근무표",
                        LocalDate.of(2026, 10, 1),
                        LocalDate.of(2026, 10, 31),
                        RosterMode.DIRECT,
                        nights.id(),
                        null,
                        List.of(
                                new MemberInput(world.minji, List.of(), null),
                                new MemberInput(world.seoyeon, List.of(), null)),
                        List.of()));
        world.startEditing.start(world.owner, created.id());
        world.assign.replaceDays(
                world.owner,
                created.id(),
                List.of(
                        shift(world.minji, LocalDate.of(2026, 10, 3), "night"),
                        shift(world.minji, LocalDate.of(2026, 10, 4), "night"),
                        shift(world.minji, LocalDate.of(2026, 10, 30), "day"),
                        shift(world.seoyeon, LocalDate.of(2026, 10, 10), "day")));
        world.publish.publish(
                world.owner,
                created.id(),
                "Asia/Seoul",
                world.check.warnings(world.owner, created.id()).openWarnings());
        world.clock.set(RosterAgentWorld.NOW);
        return world.rosters.find(created.id()).orElseThrow();
    }

    private static DayChange shift(UUID userId, LocalDate date, String shiftId) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, null, false)));
    }
}
