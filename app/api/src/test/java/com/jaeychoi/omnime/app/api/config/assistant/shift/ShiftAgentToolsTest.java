package com.jaeychoi.omnime.app.api.config.assistant.shift;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.InvalidShiftOvertimeException;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimePlanChangedException;

/**
 * 일정 에이전트의 개인 근무·연장 도구(2026-11-06에 근무 에이전트에서 옮김)(개인 근무 서버 설계 8절, 연장 기획 5절, 2026-11-01 "근무 끝" 추가) — 정해진 규칙(어느 근무인지·몇 분인지·같은
 * 날 같은 시간대·상한·확인 카드인지)을 코드가 가르는지, 누르면 앱과 같은 유스케이스가 다시 세는지.
 */
class ShiftAgentToolsTest {

    private final ShiftAgentWorld world = new ShiftAgentWorld();

    // ---- 도구 자리 ----

    @Test
    void theScheduleAgentHoldsThePersonalShiftTools() {
        assertThat(AssistantAgents.SCHEDULE.toolNames())
                .contains(
                        "list_shift_types",
                        "get_shift_totals",
                        "propose_shifts",
                        "propose_shift_types",
                        "propose_shift_overtime");
        assertThat(AssistantAgents.TEAM.toolNames())
                .as("모임 에이전트·안내는 개인 근무 도구를 들지 않는다")
                .doesNotContain("propose_shifts", "propose_shift_overtime");
        assertThat(AssistantAgents.GUIDE.toolNames()).doesNotContain("propose_shifts", "get_shift_totals");
    }

    // ---- 근무 종류 ----

    @Test
    void listsMyShiftCategoriesWithTheirShiftTypesOnly() {
        JsonNode result = world.json(world.call("내 근무 시간대 뭐야?", "list_shift_types", "{}"));

        assertThat(result.path("items")).singleElement().satisfies(item -> {
            assertThat(item.path("ref").asText()).startsWith("k");
            assertThat(item.path("name").asText()).isEqualTo("근무");
            assertThat(item.path("shift_types")).hasSize(3);
            assertThat(item.path("shift_types").get(2).path("hours").asText()).isEqualTo("23:00~07:00");
            assertThat(item.path("shift_types").get(2).path("ends_next_day").asBoolean())
                    .isTrue();
        });
    }

    // ---- 근무 넣기 ----

    @Test
    void oneCallIsOneCardThatLeavesOutRestDaysAndShiftsAlreadyThereAndAddsTheRestWhenConfirmed() {
        world.shift("2026-11-04", "N");

        world.call(
                "11월 근무 넣어 줘 D D N 휴 N",
                "propose_shifts",
                "{\"items\":[{\"date\":\"2026-11-02\",\"shift\":\"D\"},{\"date\":\"2026-11-03\",\"shift\":\"d\"},"
                        + "{\"date\":\"2026-11-04\",\"shift\":\"N\"},{\"date\":\"2026-11-05\",\"shift\":\"휴\"},"
                        + "{\"date\":\"2026-11-06\",\"shift\":\"나이트\"}],\"confidence\":95}");

        PendingAction card = world.card();
        JsonNode shown = world.shown(card);
        assertThat(card.kind()).isEqualTo(ProposeShiftsTool.KIND);
        assertThat(card.status()).as("자동 모드가 아니면 카드").isEqualTo(PendingAction.Status.PENDING);
        assertThat(card.summary()).isEqualTo("‘근무’에 근무 3개를 추가해요");
        assertThat(shown.path("days")).hasSize(3);
        assertThat(shown.path("days").get(2).path("code").asText()).isEqualTo("N");
        assertThat(shown.path("days").get(2).path("endsNextDay").asBoolean()).isTrue();
        assertThat(shown.path("summary").path("line").asText()).isEqualTo("근무 3회 · 데이 2회 · 나이트 1회");
        assertThat(shown.path("excluded").path("existing").asInt()).isEqualTo(1);
        assertThat(shown.path("notices").get(0).asText()).isEqualTo("이미 있는 근무 1개는 제외했어요.");
        assertThat(shown.path("period").asText()).isEqualTo("11월 2일~6일");
        assertThat(shown.path("open").path("screen").asText()).isEqualTo("shift_batch");
        assertThat(shown.path("edit").path("prefill").path("days")).hasSize(3);

        PendingAction done = world.confirm(card, "{}");

        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.result().orElseThrow().path("created").asInt()).isEqualTo(3);
        assertThat(done.result().orElseThrow().path("message").asText()).isEqualTo("근무 3개를 추가했어요.");
        assertThat(world.myShifts()).hasSize(4);
    }

    @Test
    void confirmingRecountsSoAShiftAddedMeanwhileOrADeletedShiftTypeIsLeftOut() {
        world.call(
                "D N 넣어 줘",
                "propose_shifts",
                "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"},{\"date\":\"2026-11-11\",\"shift\":\"E\"},"
                        + "{\"date\":\"2026-11-12\",\"shift\":\"N\"}]}");
        PendingAction card = world.card();
        world.shift("2026-11-10", "D");
        world.categoryShiftTypes.replace(
                world.work.id(),
                world.categoryShiftTypes.findByCategoryId(world.work.id()).stream()
                        .filter(type -> !type.code().equals("E"))
                        .toList());

        JsonNode result = world.confirm(card, "{}").result().orElseThrow();

        assertThat(result.path("created").asInt()).isEqualTo(1);
        assertThat(result.path("skipped"))
                .extracting(skip -> skip.path("reason").asText())
                .containsExactlyInAnyOrder("ALREADY_EXISTS", "SHIFT_TYPE_GONE");
        assertThat(result.path("message").asText())
                .isEqualTo("근무 1개를 추가했어요. 이미 있는 근무 1개는 제외했어요. 삭제된 근무 시간대의 근무 1개는 제외했어요.");
    }

    @Test
    void editedDaysFromTheAppAreRecountedWithTheSameRules() {
        world.call("D 넣어 줘", "propose_shifts", "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"}]}");
        PendingAction card = world.card();

        JsonNode result = world.confirm(
                        card,
                        "{\"days\":[{\"date\":\"2026-11-10\",\"shiftTypeId\":\"" + world.typeId("N")
                                + "\"},{\"date\":\"2026-11-11\",\"shiftTypeId\":\"" + world.typeId("N") + "\"}]}")
                .result()
                .orElseThrow();

        assertThat(result.path("edited").asBoolean()).isTrue();
        assertThat(world.myShifts())
                .extracting(schedule -> schedule.personalShift().code())
                .containsExactly("N", "N");
    }

    @Test
    void anUnknownShiftIsLeftOutAndTheCardAlwaysWaitsEvenInAutomaticMode() {
        world.automatic();

        JsonNode result = world.json(world.call(
                "D S 넣어 줘",
                "propose_shifts",
                "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"},{\"date\":\"2026-11-11\",\"shift\":\"S\"}],"
                        + "\"confidence\":95}"));

        assertThat(world.card().status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(result.path("unknown_shifts").get(0).asText()).isEqualTo("S");
        assertThat(result.path("message").asText()).isEqualTo("‘근무’에서 ‘S’ 근무 시간대를 찾지 못했어요.");
        assertThat(world.myShifts()).isEmpty();
    }

    @Test
    void inAutomaticModeASureCallAddsAtOnceAndUndoDeletesOnlyWhatTheCardMade() {
        world.automatic();
        world.shift("2026-11-01", "D");

        world.call(
                "D D 넣어 줘",
                "propose_shifts",
                "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"},{\"date\":\"2026-11-11\",\"shift\":\"D\"}],"
                        + "\"confidence\":92}");

        PendingAction done = world.card();
        assertThat(done.autoApplied()).isTrue();
        assertThat(done.summary()).isEqualTo("‘근무’에 근무 2개를 추가했어요");
        assertThat(world.myShifts()).hasSize(3);

        world.actions.undo(world.me, done.id());

        assertThat(world.myShifts())
                .singleElement()
                .satisfies(left -> assertThat(left.personalShift().date()).isEqualTo(LocalDate.of(2026, 11, 1)));
    }

    @Test
    void shiftsReadFromAPhotoAlwaysWaitOnACard() {
        world.automatic();

        world.callWithPhoto(
                "내 근무 넣어 줘",
                "propose_shifts",
                "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"}],\"confidence\":99}");

        assertThat(world.card().status()).isEqualTo(PendingAction.Status.PENDING);
    }

    @Test
    void twoShiftCategoriesWithoutOneNamedAskOnAChoiceCard() {
        world.categoryRepository.save(
                ScheduleCategory.createUserCategory(world.me, "병원", "#DC2626", CategoryType.SHIFT, 7));

        JsonNode result = world.json(
                world.call("D 넣어 줘", "propose_shifts", "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"}]}"));

        assertThat(result.path("not_done").asText()).isEqualTo(ShiftDesk.CHOOSE);
        assertThat(result.path("question").asText()).isEqualTo("어느 근무 종류에 넣을까요?");
        assertThat(world.card().kind()).isEqualTo(ChoiceCards.KIND);
    }

    @Test
    void noShiftTypesStopsWithTheReason() {
        world.categoryShiftTypes.replace(world.work.id(), List.of());

        JsonNode result = world.json(
                world.call("D 넣어 줘", "propose_shifts", "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"}]}"));

        assertThat(result.path("not_done").asText()).isEqualTo("NO_SHIFT_TYPES");
        assertThat(world.cards()).isEmpty();
    }

    @Test
    void allDaysAlreadyThereMakesNoCard() {
        world.shift("2026-11-10", "D");

        JsonNode result = world.json(
                world.call("D 넣어 줘", "propose_shifts", "{\"items\":[{\"date\":\"2026-11-10\",\"shift\":\"D\"}]}"));

        assertThat(result.path("not_proposed").asText()).isEqualTo("ALL_EXIST");
        assertThat(result.path("message").asText()).isEqualTo("이미 있는 근무예요.");
        assertThat(world.cards()).isEmpty();
    }

    @Test
    void moreDaysThanOneCardHoldsKeepsTheFirstInDateOrderAndSaysThereIsMore() {
        ShiftAgentWorld small = new ShiftAgentWorld(2);

        JsonNode result = small.json(small.call(
                "D D D 넣어 줘",
                "propose_shifts",
                "{\"items\":[{\"date\":\"2026-11-12\",\"shift\":\"D\"},{\"date\":\"2026-11-10\",\"shift\":\"D\"},"
                        + "{\"date\":\"2026-11-11\",\"shift\":\"D\"}]}"));

        assertThat(result.path("more").asBoolean()).isTrue();
        assertThat(result.path("left_out").asInt()).isEqualTo(1);
        assertThat(result.path("made_until").asText()).isEqualTo("2026-11-11");
        assertThat(small.shown(small.card()).path("days"))
                .extracting(day -> day.path("date").asText())
                .containsExactly("2026-11-10", "2026-11-11");
    }

    // ---- 근무 시간대 ----

    @Test
    void savingShiftTypesIsAlwaysACardAndKeepsTheOnesThereUpdatingTheSameCode() {
        world.automatic();

        world.call(
                "데이 8시부터 4시, 오후 근무 A 13시부터 21시",
                "propose_shift_types",
                "{\"types\":[{\"name\":\"데이\",\"code\":\"D\",\"start\":\"08:00\",\"end\":\"16:00\"},"
                        + "{\"name\":\"오후\",\"code\":\"A\",\"start\":\"13:00\",\"end\":\"21:00\",\"break_minutes\":30}]}");

        PendingAction card = world.card();
        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(card.summary()).isEqualTo("‘근무’에 근무 시간대 2개를 저장해요");
        assertThat(world.shown(card).path("types").get(0).path("updates").asBoolean())
                .isTrue();
        assertThat(world.shown(card).path("edit").path("prefill").path("types")).hasSize(4);
        java.util.UUID dayId = world.typeId("D");

        world.confirm(card, "{}");

        assertThat(world.categoryShiftTypes.findByCategoryId(world.work.id()))
                .extracting(type -> type.code() + " " + type.start())
                .containsExactly("D 08:00", "E 14:00", "N 23:00", "A 13:00");
        assertThat(world.typeId("D")).as("같은 약칭은 그 시간대를 고친다").isEqualTo(dayId);
    }

    // ---- 연장: 길이를 말함 ----

    @Test
    void sayingTheLengthRecordsItOnThatDaysShiftAndAutomaticModeRecordsAtOnceWithUndo() {
        Schedule day = world.shift("2026-11-03", "D");
        world.automatic();

        world.call("오늘 2시간 연장했어", "propose_shift_overtime", "{\"length\":\"2시간\",\"confidence\":95}");

        PendingAction done = world.card();
        assertThat(done.autoApplied()).isTrue();
        assertThat(done.summary()).isEqualTo("11월 3일(화) ‘근무’ 데이(D) 근무에 연장 2시간을 기록했어요");
        assertThat(world.overtimes.find(day.id(), world.me))
                .contains(new ShiftOvertime(120, ShiftOvertime.Side.AFTER, null));

        world.actions.undo(world.me, done.id());

        assertThat(world.overtimes.find(day.id(), world.me)).isEmpty();
    }

    @Test
    void yesterdayAndMinutesAreReadByTheServer() {
        Schedule night = world.shift("2026-11-02", "N");

        world.call("어제 1시간 40분 더 했어", "propose_shift_overtime", "{\"day\":\"YESTERDAY\",\"length\":\"1시간 40분\"}");
        world.confirm(world.card(), "{}");

        assertThat(world.overtimes.find(night.id(), world.me).orElseThrow().minutes())
                .isEqualTo(100);
    }

    @Test
    void noShiftThatDayOrTwoShiftsThatDayAreSaidOrAskedByTheServer() {
        JsonNode none = world.json(
                world.call("11월 5일 2시간 연장했어", "propose_shift_overtime", "{\"day\":\"2026-11-05\",\"length\":\"2시간\"}"));
        assertThat(none.path("message").asText()).isEqualTo("11월 5일 근무를 찾지 못했어요.");

        world.shift("2026-11-05", "D");
        world.shift("2026-11-05", "E");
        JsonNode two = world.json(
                world.call("11월 5일 2시간 연장했어", "propose_shift_overtime", "{\"day\":\"2026-11-05\",\"length\":\"2시간\"}"));

        assertThat(two.path("not_done").asText()).isEqualTo(ShiftDesk.CHOOSE);
        assertThat(two.path("question").asText()).isEqualTo("연장을 기록할 근무를 선택해 주세요.");
        assertThat(world.card().payload().path("shown").path("options"))
                .extracting(option -> option.path("reply").asText())
                .containsExactly("11월 5일(목) ‘근무’ 데이(D) 근무에 연장 2시간 기록해 주세요", "11월 5일(목) ‘근무’ 이브닝(E) 근무에 연장 2시간 기록해 주세요");

        JsonNode picked = world.json(world.call(
                "‘근무’ 이브닝(E) 근무에 연장 2시간 기록해 주세요",
                "propose_shift_overtime",
                "{\"day\":\"2026-11-05\",\"length\":\"2시간\",\"which\":\"이브닝\"}"));
        assertThat(picked.path("shift").asText()).contains("이브닝(E)");
    }

    // ---- 연장: 끝난 때를 말함 ----

    @Test
    void sayingTheShiftIsOverCountsFromTheShiftEndToWhenTheServerGotTheMessage() {
        Schedule day = world.shift("2026-11-03", "D");
        world.clock.seoul("2026-11-03T17:15:00");

        world.call("오늘 근무 끝", "propose_shift_overtime", "{}");
        PendingAction card = world.card();

        assertThat(card.summary()).isEqualTo("11월 3일(화) ‘근무’ 데이(D) 근무에 연장 2시간 15분을 기록해요");
        assertThat(world.shown(card).path("minutes").asInt()).isEqualTo(135);
        world.confirm(card, "{}");
        assertThat(world.overtimes.find(day.id(), world.me).orElseThrow().minutes())
                .isEqualTo(135);
    }

    @Test
    void beforeTheShiftEndsNothingIsRecordedAndTheReasonIsSaid() {
        world.shift("2026-11-03", "D");
        world.clock.seoul("2026-11-03T14:40:00");

        JsonNode result = world.json(world.call("퇴근", "propose_shift_overtime", "{}"));

        assertThat(result.path("message").asText()).isEqualTo("근무 종료 시각(15:00) 전이라 연장은 기록하지 않았어요.");
        assertThat(world.cards()).isEmpty();
    }

    @Test
    void aNightShiftOverMidnightIsTheMostRecentShiftAndASaidClockTimeIsUsed() {
        Schedule night = world.shift("2026-11-02", "N");
        world.clock.seoul("2026-11-03T09:00:00");

        world.call("7시 반에 끝났어", "propose_shift_overtime", "{\"ended_at\":\"07:30\"}");
        world.confirm(world.card(), "{}");

        assertThat(world.overtimes.find(night.id(), world.me).orElseThrow().minutes())
                .isEqualTo(30);
    }

    @Test
    void noShiftInTheLastTwelveHoursIsSaid() {
        world.shift("2026-11-02", "D");

        JsonNode result = world.json(world.call("이제 끝났다", "propose_shift_overtime", "{}"));

        assertThat(result.path("message").asText()).isEqualTo("오늘 근무를 찾지 못했어요.");
    }

    @Test
    void anOvertimeAlreadyThereIsNeverOverwrittenAndTheCardAsksAndRechecksWhenPressed() {
        Schedule day = world.shift("2026-11-03", "D");
        world.clock.seoul("2026-11-03T12:00:00");
        world.recordOvertime.record(world.me, day.id(), new ShiftOvertime(120, ShiftOvertime.Side.AFTER, null));
        world.clock.seoul("2026-11-03T17:15:00");
        world.automatic();

        world.call("오늘 근무 끝", "propose_shift_overtime", "{\"confidence\":99}");
        PendingAction card = world.card();

        assertThat(card.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(card.summary()).isEqualTo("연장 예정 2시간 → 2시간 15분으로 변경할까요?");
        assertThat(world.shown(card).path("before").path("planned").asBoolean()).isTrue();

        world.recordOvertime.record(world.me, day.id(), new ShiftOvertime(90, ShiftOvertime.Side.AFTER, null));
        assertThatThrownBy(() -> world.confirm(card, "{}")).isInstanceOf(ShiftOvertimePlanChangedException.class);
        assertThat(world.overtimes.find(day.id(), world.me).orElseThrow().minutes())
                .isEqualTo(90);
    }

    @Test
    void aShiftThatEndedMoreThanTwelveHoursAgoIsNotTakenAndTheEditedMinutesOfACardAreChecked() {
        Schedule evening = world.shift("2026-11-02", "E");
        world.clock.seoul("2026-11-03T10:30:00");

        JsonNode late = world.json(world.call("근무 끝", "propose_shift_overtime", "{}"));
        assertThat(late.path("message").asText()).isEqualTo("오늘 근무를 찾지 못했어요.");

        world.call("어제 2시간 연장했어", "propose_shift_overtime", "{\"day\":\"YESTERDAY\",\"length\":\"2시간\"}");
        PendingAction card = world.card();
        assertThatThrownBy(() -> world.confirm(card, "{\"minutes\":800}"))
                .isInstanceOf(InvalidShiftOvertimeException.class);

        world.confirm(card, "{\"minutes\":90}");

        assertThat(world.overtimes.find(evening.id(), world.me).orElseThrow().minutes())
                .isEqualTo(90);
    }

    @Test
    void myAssignedGroupShiftTakesOvertimeButSomeoneElsesDoesNot() {
        Schedule mine = world.teamShift(world.me, "2026-11-03", "09:00", "15:00");
        world.teamShift(world.other, "2026-11-03", "09:00", "16:00");
        world.clock.seoul("2026-11-03T15:30:00");

        world.call("카페 근무 끝", "propose_shift_overtime", "{}");
        PendingAction card = world.card();

        assertThat(world.shown(card).path("kind").asText()).isEqualTo("TEAM");
        assertThat(world.shown(card).path("teamName").asText()).isEqualTo("카페팀");
        assertThat(card.summary()).isEqualTo("11월 3일(화) ‘카페팀’ 오픈 근무에 연장 30분을 기록해요");
        world.confirm(card, "{}");
        assertThat(world.overtimes.find(mine.id(), world.me).orElseThrow().minutes())
                .isEqualTo(30);
    }

    // ---- 합계 ----

    @Test
    void totalsCountShiftsThatStartInTheMonthPerCategoryAndPerGroupWithBreaksTakenOut() {
        world.shift("2026-10-31", "N");
        Schedule day = world.shift("2026-11-02", "D");
        world.shift("2026-11-20", "N");
        world.teamShift(world.me, "2026-11-04", "09:00", "15:00");
        world.recordOvertime.record(world.me, day.id(), new ShiftOvertime(150, ShiftOvertime.Side.AFTER, null));

        JsonNode result = world.json(world.call("이번 달 연장 몇 시간이야?", "get_shift_totals", "{\"period\":\"THIS_MONTH\"}"));

        JsonNode totals = result.path("totals");
        assertThat(totals).hasSize(2);
        JsonNode personal = totals.get(0);
        assertThat(personal.path("category").asText()).isEqualTo("근무");
        assertThat(personal.path("work_days").asInt()).as("10월 31일 나이트는 10월").isEqualTo(2);
        assertThat(personal.path("work_hours").asText()).as("8시간 − 1시간 휴게 ×2").isEqualTo("14시간");
        assertThat(personal.path("worked_so_far").asText()).as("앞으로의 근무는 따로").isEqualTo("7시간");
        assertThat(personal.path("overtime").asText()).isEqualTo("2시간 30분");
        JsonNode team = totals.get(1);
        assertThat(team.path("group").asText()).isEqualTo("카페팀");
        assertThat(team.path("work_hours").asText()).isEqualTo("5시간 30분");
        assertThat(team.path("overtime").asText()).isEqualTo("없음");
    }

    @Test
    void totalsUseTheBreakCopiedIntoEachShiftSoEditingTheShiftTypeLaterChangesNothing() {
        world.shift("2026-11-02", "D");
        world.categoryShiftTypes.replace(
                world.work.id(),
                world.categoryShiftTypes.findByCategoryId(world.work.id()).stream()
                        .map(type -> type.code().equals("D")
                                ? com.jaeychoi.omnime.domain.category.shift.CategoryShiftType.of(
                                        type.id(), type.name(), type.code(), type.start(), type.end(), 120, null, null)
                                : type)
                        .toList());

        JsonNode totals = world.json(world.call("이번 달 근무 몇 시간이야?", "get_shift_totals", "{\"period\":\"THIS_MONTH\"}"))
                .path("totals");

        assertThat(totals.get(0).path("work_hours").asText()).as("넣을 때의 휴게 1시간").isEqualTo("7시간");
    }

    // ---- 말 ----

    @Test
    void lengthWordsAreReadByCode() {
        assertThat(ShiftWords.minutesOf("2시간")).isEqualTo(120);
        assertThat(ShiftWords.minutesOf("1시간 40분")).isEqualTo(100);
        assertThat(ShiftWords.minutesOf("2시간 반")).isEqualTo(150);
        assertThat(ShiftWords.minutesOf("1.5시간")).isEqualTo(90);
        assertThat(ShiftWords.minutesOf("45분")).isEqualTo(45);
        assertThat(ShiftWords.minutesOf("1:40")).isEqualTo(100);
        assertThat(ShiftWords.length(135)).isEqualTo("2시간 15분");
        assertThat(ProposeShiftOvertimeTool.endedInstant(
                        LocalTime.of(23, 0),
                        java.util.Optional.empty(),
                        LocalDate.of(2026, 11, 3),
                        ShiftAgentWorld.SEOUL,
                        Instant.parse("2026-11-02T17:00:00Z")))
                .as("새벽 2시에 말한 '11시에 끝났어'는 어제 23시")
                .isEqualTo(Instant.parse("2026-11-02T14:00:00Z"));
    }
}
