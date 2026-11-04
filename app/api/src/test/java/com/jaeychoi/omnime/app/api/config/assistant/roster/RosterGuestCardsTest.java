package com.jaeychoi.omnime.app.api.config.assistant.roster;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.manage.GuestInput;

/**
 * 임시 멤버 카드 둘(임시 멤버 서버 3) — 임시 멤버 추가와 회원으로 전환. 막는 규칙(모임장·상태·이름·한도·대상)은 도구 안의 코드가 보고 앱의 오류
 * 문장 그대로 돌려준다. 누르면 앱과 같은 유스케이스가 누른 사람으로 다시 본다. 둘 다 늘 카드다.
 */
class RosterGuestCardsTest {

    private static final LocalDate DEC_13 = LocalDate.of(2026, 12, 13);

    private final RosterAgentWorld world = new RosterAgentWorld();

    // ---- 임시 멤버 추가 ----

    @Test
    void addingAGuestIsACardThatAddsThemWhenPressed() {
        world.call(
                world.owner,
                "유진 임시 멤버로 넣어 줘, 캐셔만 주 3일",
                "propose_roster_guest",
                "{\"name\":\" 유진 \",\"positions\":[\"캐셔\"],\"weekly_max\":3,\"roster\":\"" + ref(world.published)
                        + "\"}");

        PendingAction card = world.card(world.owner);
        JsonNode shown = world.shown(card);
        assertThat(card.kind()).isEqualTo(ProposeRosterGuestTool.KIND);
        assertThat(card.status()).as("늘 카드다").isEqualTo(PendingAction.Status.PENDING);
        assertThat(shown.path("name").asText()).isEqualTo("유진");
        assertThat(shown.path("positions").get(0).asText()).isEqualTo("캐셔");
        assertThat(shown.path("weeklyMaxDays").asInt()).isEqualTo(3);
        assertThat(shown.path("open").path("screen").asText()).isEqualTo("roster_editor");

        world.confirm(world.owner, card, "{}");

        RosterMember guest = guestNamed(world.published, "유진");
        assertThat(guest.positionIds()).containsExactly(RosterAgentWorld.CASHIER);
        assertThat(guest.weeklyMaxDays()).isEqualTo(3);
    }

    @Test
    void theGuestCardIsRefusedInCodeWithTheAppsSentences() {
        String published = ref(world.published);
        world.members.addGuest(world.owner, world.published.id(), new GuestInput("유진", List.of(), null));

        String minjis = world.ref(world.minji, AssistantKinds.ROSTER, world.published.id());
        assertThat(refusal(world.minji, "propose_roster_guest", "{\"name\":\"다은\",\"roster\":\"" + minjis + "\"}"))
                .as("모임장만")
                .isEqualTo(RosterDesk.NOT_OWNER);
        JsonNode duplicate = world.json(world.call(
                world.owner, "유진 넣어 줘", "propose_roster_guest", "{\"name\":\"유진\",\"roster\":\"" + published + "\"}"));
        assertThat(duplicate.path("not_done").asText()).isEqualTo("ROSTER_DUPLICATE_GUEST_NAME");
        assertThat(duplicate.path("message").asText()).isEqualTo("같은 이름의 임시 멤버가 이미 있어요.");
        assertThat(refusal(
                        world.owner,
                        "propose_roster_guest",
                        "{\"name\":\"다은\",\"weekly_max\":9,\"roster\":\"" + published + "\"}"))
                .isEqualTo("ROSTER_INVALID_WEEKLY_MAX");
        assertThat(refusal(
                        world.owner,
                        "propose_roster_guest",
                        "{\"name\":\"다은\",\"positions\":[\"주방\"],\"roster\":\"" + published + "\"}"))
                .isEqualTo("ROSTER_UNKNOWN_POSITION");
        assertThat(refusal(
                        world.owner,
                        "propose_roster_guest",
                        "{\"name\":\"" + "가".repeat(21) + "\",\"roster\":\"" + published + "\"}"))
                .isEqualTo("ROSTER_GUEST_NAME_TOO_LONG");
        assertThat(refusal(
                        world.owner,
                        "propose_roster_guest",
                        "{\"name\":\"다은\",\"roster\":\"" + ref(world.requesting) + "\"}"))
                .as("신청을 받는 동안은 멤버를 바꾸지 않는다")
                .isEqualTo("ROSTER_NOT_CHANGEABLE");
        assertThat(world.cards(world.owner)).isEmpty();
    }

    // ---- 회원으로 전환 ----

    @Test
    void conversionShowsWhatMovesAndConvertsWithTheSeenViolationsWhenPressed() {
        RosterMember yujin = world.members.addGuest(
                world.owner, world.published.id(), new GuestInput("유진", List.of(RosterAgentWorld.BARISTA), null));
        world.editCells.applyPublished(
                world.owner,
                world.published.id(),
                new CellChange(
                        List.of(),
                        List.of(RosterAssignment.manual(
                                yujin.memberId(), DEC_13, RosterAgentWorld.OPEN, RosterAgentWorld.BARISTA))),
                true);
        int schedules = world.calendar.live.size();

        world.call(
                world.owner,
                "임시 멤버 유진을 지수로 바꿔 줘",
                "propose_roster_guest_conversion",
                "{\"guest\":\"유진\",\"name\":\"지수\",\"roster\":\"" + ref(world.published) + "\"}");

        PendingAction card = world.card(world.owner);
        JsonNode shown = world.shown(card);
        assertThat(card.kind()).isEqualTo(ProposeRosterGuestConversionTool.KIND);
        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(shown.path("question").asText()).isEqualTo("‘유진’ 임시 멤버를 ‘지수’ 님으로 전환할까요?");
        assertThat(shown.path("upcomingShifts").asInt()).isEqualTo(1);
        assertThat(shown.path("violationCount").asInt()).isZero();
        assertThat(shown.path("confirmLabel").asText()).isEqualTo("회원으로 전환");
        assertThat(texts(shown.path("lines")))
                .containsExactly(
                        "오늘 이후 근무 1개를 ‘지수’ 님 캘린더에 추가하고 알림을 보내요. 이전 근무 0개는 기록으로 함께 옮겨요.", "전환한 뒤에는 임시 멤버로 되돌릴 수 없어요.");
        assertThat(card.payload().path("seenViolations").asInt()).isZero();
        assertThat(world.converted).as("카드만으로는 바뀌지 않는다").isEmpty();

        world.confirm(world.owner, card, "{}");

        RosterSnapshot after = world.viewRosters.get(world.owner, world.published.id());
        assertThat(after.memberOf(world.jisu)).map(RosterMember::memberId).contains(yujin.memberId());
        assertThat(after.guests()).isEmpty();
        assertThat(world.calendar.live).hasSize(schedules + 1);
        assertThat(world.converted).singleElement().satisfies(notice -> assertThat(notice.userId())
                .isEqualTo(world.jisu));
    }

    @Test
    void theConversionCardIsRefusedInCode() {
        String published = ref(world.published);
        world.members.addGuest(world.owner, world.published.id(), new GuestInput("유진", List.of(), null));

        String minjis = world.ref(world.minji, AssistantKinds.ROSTER, world.published.id());
        assertThat(refusal(
                        world.minji,
                        "propose_roster_guest_conversion",
                        "{\"guest\":\"유진\",\"name\":\"지수\",\"roster\":\"" + minjis + "\"}"))
                .isEqualTo(RosterDesk.NOT_OWNER);
        assertThat(refusal(
                        world.owner,
                        "propose_roster_guest_conversion",
                        "{\"guest\":\"다은\",\"name\":\"지수\",\"roster\":\"" + published + "\"}"))
                .isEqualTo("NO_SUCH_GUEST");
        JsonNode already = world.json(world.call(
                world.owner,
                "유진을 민지로",
                "propose_roster_guest_conversion",
                "{\"guest\":\"유진\",\"name\":\"민지\",\"roster\":\"" + published + "\"}"));
        assertThat(already.path("not_done").asText())
                .as("이미 근무할 멤버면 두 줄의 칸이 겹칠 수 있다")
                .isEqualTo("ROSTER_ALREADY_ROSTER_MEMBER");
        assertThat(already.path("message").asText()).isEqualTo("이미 이 근무표에 있는 멤버예요.");
        JsonNode nobody = world.json(world.call(
                world.owner,
                "유진을 철수로",
                "propose_roster_guest_conversion",
                "{\"guest\":\"유진\",\"name\":\"철수\",\"roster\":\"" + published + "\"}"));
        assertThat(nobody.path("not_done").asText()).isEqualTo("NO_SUCH_MEMBER");
        assertThat(nobody.path("message").asText()).isEqualTo("철수는 카페팀에 없어요.");
        assertThat(world.cards(world.owner)).isEmpty();
    }

    // ---- 도움 ----

    private String ref(Roster roster) {
        return world.ref(world.owner, AssistantKinds.ROSTER, roster.id());
    }

    private String refusal(java.util.UUID userId, String tool, String arguments) {
        return world.json(world.call(userId, "해 줘", tool, arguments))
                .path("not_done")
                .asText();
    }

    private RosterMember guestNamed(Roster roster, String name) {
        return world.viewRosters.get(world.owner, roster.id()).guests().stream()
                .filter(guest -> guest.guestName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static List<String> texts(JsonNode array) {
        List<String> found = new java.util.ArrayList<>();
        array.forEach(item -> found.add(item.asText()));
        return found;
    }
}
