package com.jaeychoi.omnime.domain.schedule.lunar;

import static com.jaeychoi.omnime.domain.schedule.lunar.LunarSchedules.SEOUL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;

/**
 * 음력 회차의 공유 사례표({@code api/fixtures/lunar-occurrence-cases.json}). <b>omnime-ios가 같은 파일로 같은 답을 낸다</b> — 서버 엔진
 * ({@link ScheduleOccurrences})과 앱 엔진이 회차 하나까지 같아야 한다. 기대값은 고치지 않는다 — 엔진이 다르면 엔진이 틀린 것이다.
 *
 * <p>사례마다 시작부터 마지막 기대 날까지의 회차가 기대값과 꼭 같아야 한다(사이에 더 있거나 빠지면 실패). 시각 있는 일정·종일 일정 둘 다
 * 돌린다.
 */
class LunarOccurrenceCasesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static Stream<Arguments> cases() throws IOException {
        JsonNode root = fixture();
        List<Arguments> cases = new ArrayList<>();
        for (JsonNode node : root.path("cases")) {
            for (boolean allDay : new boolean[] {false, true}) {
                cases.add(Arguments.of(node.path("name").asText() + (allDay ? " (종일)" : " (오전 9시)"), node, allDay));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void serverEngineGivesTheSharedAnswer(String name, JsonNode node, boolean allDay) {
        LocalDate start = LocalDate.parse(node.path("start").asText());
        JsonNode lunar = node.path("lunar");
        ScheduleLunar date = new ScheduleLunar(
                LunarCalendarKind.require(lunar.path("calendar").asText()),
                lunar.path("month").asInt(),
                lunar.path("day").asInt(),
                lunar.path("leap").asBoolean());
        List<LocalDate> expected = new ArrayList<>();
        node.path("expected").forEach(day -> expected.add(LocalDate.parse(day.asText())));
        Schedule schedule = LunarSchedules.lunar(
                start, date, ScheduleRecurrence.valueOf(node.path("recurrence").asText()), allDay, null);

        List<LocalDate> found =
                datesWithin(schedule, SEOUL, start, expected.getLast().plusDays(1));

        assertThat(found).as(name).containsExactlyElementsOf(expected);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void everyExpectedDayStartsAnOccurrence(String name, JsonNode node, boolean allDay) {
        LocalDate start = LocalDate.parse(node.path("start").asText());
        JsonNode lunar = node.path("lunar");
        Schedule schedule = LunarSchedules.lunar(
                start,
                new ScheduleLunar(
                        LunarCalendarKind.KOREAN,
                        lunar.path("month").asInt(),
                        lunar.path("day").asInt(),
                        lunar.path("leap").asBoolean()),
                ScheduleRecurrence.valueOf(node.path("recurrence").asText()),
                allDay,
                null);
        ScheduleOccurrences occurrences = ScheduleOccurrences.of(schedule, SEOUL);

        for (JsonNode day : node.path("expected")) {
            LocalDate date = LocalDate.parse(day.asText());
            assertThat(occurrences.startsOn(date)).as(name + " " + date).isTrue();
            assertThat(occurrences.occursOn(date)).as(name + " " + date).isTrue();
            assertThat(occurrences.startsOn(date.minusDays(1)))
                    .as(name + " " + date + " 전날")
                    .isFalse();
        }
    }

    @org.junit.jupiter.api.Test
    void fixtureNamesTheBundledDataVersion() throws IOException {
        JsonNode root = fixture();

        assertThat(root.path("calendar").asText()).isEqualTo("KOREAN");
        assertThat(root.path("dataVersion").asText())
                .isEqualTo(LunarCalendarKind.KOREAN.table().version());
    }

    /** 회차 시작 날(서울)들 — 시작 날 0시부터 {@code until} 0시 전까지. */
    static List<LocalDate> datesWithin(Schedule schedule, ZoneId zone, LocalDate from, LocalDate until) {
        OffsetDateTime fromAt = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime untilAt = until.atStartOfDay(zone).toOffsetDateTime();
        List<LocalDate> found = new ArrayList<>();
        // within은 한 번에 400일 남짓만 짚는다 — 한 해씩 나눠 묻는다.
        for (OffsetDateTime cursor = fromAt; cursor.isBefore(untilAt); cursor = cursor.plusYears(1)) {
            OffsetDateTime start = cursor;
            OffsetDateTime next = cursor.plusYears(1).isBefore(untilAt) ? cursor.plusYears(1) : untilAt;
            ScheduleOccurrences.of(schedule, zone).within(start, next).stream()
                    .filter(occurrence -> !occurrence.startAt().isBefore(start))
                    .map(ScheduleOccurrence::date)
                    .forEach(found::add);
        }
        return found;
    }

    private static JsonNode fixture() throws IOException {
        try (InputStream in = LunarOccurrenceCasesTest.class.getResourceAsStream("/lunar-occurrence-cases.json")) {
            return JSON.readTree(in);
        }
    }
}
