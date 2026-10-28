package com.jaeychoi.omnime.domain.schedule.occurrence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 앱과 함께 쓰는 회차 예외 사례표(OVR-01~23, {@code api/fixtures/occurrence-overrides.json})를 그대로 돌린다. 사례를 여기
 * 다시 적지 않는다 — 파일 하나가 두 쪽의 기준이어야 앱과 서버가 같은 날에 같은 회차를 말한다.
 */
class OccurrenceOverrideFixtureTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TestFactory
    Stream<DynamicTest> everySharedCaseHolds() throws IOException {
        JsonNode cases = fixture().get("cases");
        List<DynamicTest> tests = new ArrayList<>();
        cases.forEach(node -> tests.add(DynamicTest.dynamicTest(
                node.get("id").asText() + " " + node.get("title").asText(), () -> run(node))));
        assertThat(tests).hasSize(23);
        return tests.stream();
    }

    static JsonNode fixture() throws IOException {
        try (InputStream in = OccurrenceOverrideFixtureTest.class.getResourceAsStream("/occurrence-overrides.json")) {
            assertThat(in)
                    .as("api/fixtures/occurrence-overrides.json on the test classpath")
                    .isNotNull();
            return JSON.readTree(in);
        }
    }

    private static void run(JsonNode node) {
        ZoneId zone = ZoneId.of(node.get("viewerZone").asText());
        Schedule series = seriesOf(node.get("series"));
        OccurrenceOverrides overrides = overridesOf(node.get("overrides"));
        JsonNode expect = node.get("expect");
        String kind = node.path("kind").asText("expand");

        switch (kind) {
            case "reconcile" -> {
                Schedule after = seriesOf(node.get("seriesAfter"), series.id());
                OccurrenceOverrides remaining = overrides.reconciled(series, after, zone);
                assertThat(overrides.droppedBy(series, after, zone))
                        .as("droppedCount")
                        .isEqualTo(expect.get("droppedCount").asInt());
                assertThat(remaining.all())
                        .as("remainingOverrides")
                        .usingRecursiveFieldByFieldElementComparator(OccurrenceOverrideFixtureTest.instantsCompared())
                        .containsExactlyElementsOf(
                                overridesOf(expect.get("remainingOverrides")).all());
                checkExpansion(ScheduleOccurrences.of(after, zone, remaining), expect);
            }
            case "revise" -> {
                JsonNode body = node.get("revise");
                Optional<OccurrenceOverride> revised = ScheduleOccurrences.of(series, zone, overrides)
                        .revision(
                                LocalDate.parse(body.get("date").asText()),
                                time(body.get("startAt")),
                                time(body.get("endAt")),
                                body.hasNonNull("allDay") ? body.get("allDay").asBoolean() : null,
                                text(body.get("title")),
                                text(body.get("location")));
                if (expect.get("override").isNull()) {
                    assertThat(revised).as("override").isEmpty();
                } else {
                    assertThat(revised).contains(overrideOf(expect.get("override")));
                }
            }
            default -> checkExpansion(ScheduleOccurrences.of(series, zone, overrides), expect);
        }
    }

    private static void checkExpansion(ScheduleOccurrences occurrences, JsonNode expect) {
        expect.path("occursOn").properties().forEach(entry -> assertThat(
                        occurrences.occursOn(LocalDate.parse(entry.getKey())))
                .as("occursOn " + entry.getKey())
                .isEqualTo(entry.getValue().asBoolean()));
        expect.path("isKey").properties().forEach(entry -> assertThat(
                        occurrences.startsOn(LocalDate.parse(entry.getKey())))
                .as("isKey " + entry.getKey())
                .isEqualTo(entry.getValue().asBoolean()));
        expect.path("occurrenceStartOn").properties().forEach(entry -> assertThat(occurrences
                        .occurrenceStartOn(LocalDate.parse(entry.getKey()))
                        .orElse(null))
                .as("occurrenceStartOn " + entry.getKey())
                .isEqualTo(
                        entry.getValue().isNull()
                                ? null
                                : LocalDate.parse(entry.getValue().asText())));
        expect.path("completionKey").properties().forEach(entry -> assertThat(
                        occurrences.completionKeyFor(LocalDate.parse(entry.getKey())))
                .as("completionKey " + entry.getKey())
                .isEqualTo(LocalDate.parse(entry.getValue().asText())));
        for (JsonNode window : expect.path("within")) {
            List<ScheduleOccurrence> found = occurrences.within(time(window.get("from")), time(window.get("to")));
            JsonNode wanted = window.get("occurrences");
            assertThat(found)
                    .as("within " + window.get("from").asText() + " ~ "
                            + window.get("to").asText())
                    .hasSize(wanted.size());
            for (int index = 0; index < wanted.size(); index++) {
                assertOccurrence(found.get(index), wanted.get(index));
            }
        }
    }

    private static void assertOccurrence(ScheduleOccurrence actual, JsonNode wanted) {
        String label = "occurrence " + wanted.get("originalDate").asText();
        assertThat(actual.originalDate()).as(label + " originalDate").isEqualTo(date(wanted, "originalDate"));
        assertThat(actual.date()).as(label + " date").isEqualTo(date(wanted, "date"));
        assertThat(actual.startAt().toInstant())
                .as(label + " startAt")
                .isEqualTo(time(wanted.get("startAt")).toInstant());
        assertThat(actual.endAt().toInstant())
                .as(label + " endAt")
                .isEqualTo(time(wanted.get("endAt")).toInstant());
        assertThat(actual.allDay())
                .as(label + " allDay")
                .isEqualTo(wanted.get("allDay").asBoolean());
        assertThat(actual.title()).as(label + " title").isEqualTo(text(wanted.get("title")));
        assertThat(actual.location()).as(label + " location").isEqualTo(text(wanted.get("location")));
        assertThat(actual.moved())
                .as(label + " moved")
                .isEqualTo(wanted.get("moved").asBoolean());
        assertThat(actual.overridden())
                .as(label + " overridden")
                .isEqualTo(wanted.get("overridden").asBoolean());
    }

    static Schedule seriesOf(JsonNode series) {
        return seriesOf(series, null);
    }

    /** 같은 계열의 전·후를 견주려면 id가 같아야 한다. */
    static Schedule seriesOf(JsonNode series, UUID id) {
        Schedule created = Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        series.get("title").asText(),
                        null,
                        time(series.get("startAt")),
                        time(series.get("endAt")),
                        series.get("allDay").asBoolean(),
                        series.get("timezone").asText(),
                        text(series.get("location")),
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.valueOf(series.get("recurrence").asText()),
                        time(series.get("recurrenceEndAt")),
                        null,
                        weekdays(series.get("recurrenceWeekdays")),
                        series.hasNonNull("anniversarySinceYear")
                                ? series.get("anniversarySinceYear").asInt()
                                : null,
                        List.of()));
        if (id == null) {
            return created;
        }
        return new Schedule(
                id,
                created.userId(),
                created.title(),
                created.description(),
                created.startAt(),
                created.endAt(),
                created.allDay(),
                created.timezone(),
                created.location(),
                created.color(),
                created.categoryId(),
                created.source(),
                created.readOnly(),
                created.interpretationId(),
                created.origin(),
                created.externalCalendar(),
                created.status(),
                created.reminderMinutesBeforeList(),
                created.recurrence(),
                created.recurrenceEndAt(),
                created.recurrenceWeekdays(),
                created.anniversarySinceYear(),
                created.milestoneDays());
    }

    static OccurrenceOverrides overridesOf(JsonNode list) {
        List<OccurrenceOverride> overrides = new ArrayList<>();
        if (list != null) {
            list.forEach(node -> overrides.add(overrideOf(node)));
        }
        return OccurrenceOverrides.of(overrides);
    }

    static OccurrenceOverride overrideOf(JsonNode node) {
        LocalDate date = date(node, "date");
        if (node.path("cancelled").asBoolean(false)) {
            return OccurrenceOverride.cancelled(date);
        }
        return OccurrenceOverride.of(
                date,
                time(node.get("startAt")),
                time(node.get("endAt")),
                node.hasNonNull("allDay") ? node.get("allDay").asBoolean() : null,
                text(node.get("title")),
                text(node.get("location")));
    }

    /** 시각은 순간으로 견준다. 사례표의 오프셋 모양과 계산한 값의 모양이 달라도 같은 순간이면 같다. */
    private static org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration instantsCompared() {
        return org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration.builder()
                .withComparatorForType(
                        (OffsetDateTime left, OffsetDateTime right) ->
                                left.toInstant().compareTo(right.toInstant()),
                        OffsetDateTime.class)
                .build();
    }

    private static List<Integer> weekdays(JsonNode node) {
        List<Integer> days = new ArrayList<>();
        if (node != null) {
            node.forEach(day -> days.add(day.asInt()));
        }
        return days;
    }

    private static LocalDate date(JsonNode node, String field) {
        return LocalDate.parse(node.get(field).asText());
    }

    static OffsetDateTime time(JsonNode node) {
        return node == null || node.isNull() ? null : OffsetDateTime.parse(node.asText());
    }

    static String text(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText();
    }

    /** 사례 하나를 id로. 다른 시험이 같은 사례를 유스케이스로 다시 돌릴 때 쓴다. */
    static JsonNode caseOf(String id) throws IOException {
        for (JsonNode node : fixture().get("cases")) {
            if (node.get("id").asText().equals(id)) {
                return node;
            }
        }
        throw new IllegalArgumentException("no shared case " + id);
    }
}
