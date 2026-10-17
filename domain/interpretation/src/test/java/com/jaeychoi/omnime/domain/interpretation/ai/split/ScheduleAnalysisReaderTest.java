package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptTemplate;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

/**
 * 분석 지시문의 계약 — 무엇을 보내고(REFERENCE·ITEM·NOTES), 누구 몫으로 부르고, 답을 해석의 모양으로 어떻게 옮기는지. 답은
 * 2026-09-28 시험에서 받은 것을 본떴다.
 */
class ScheduleAnalysisReaderTest {

    private static final UUID USER_ID = UUID.randomUUID();
    /** 2026-09-28(월) 10:00 서울 — 분석을 누른 때. */
    private static final ZonedDateTime ASKED = ZonedDateTime.of(2026, 9, 28, 10, 0, 0, 0, ZoneId.of("Asia/Seoul"));

    private static final AnalyzedSchedule MEETING = new AnalyzedSchedule(
            "고객사 미팅",
            OffsetDateTime.parse("2026-09-24T06:00:00Z"),
            OffsetDateTime.parse("2026-09-24T07:00:00Z"),
            false,
            "PLAIN",
            null,
            "강남",
            List.of("견적서"),
            4,
            true,
            true);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final List<AiRequest> asked = new ArrayList<>();

    @Test
    void sendsTheClickTimeTheItemAndTheNotes() {
        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, MEETING, "A사 견적 다시 보내기. 다음 미팅은 2주 뒤쯤");

        assertThat(asked.getFirst().text())
                .isEqualTo(
                        """
                        REFERENCE
                        zone=Asia/Seoul
                        m1 sent 2026-09-28T10:00+09:00 Mon · today=2026-09-28 tomorrow=2026-09-29 this week=2026-09-28..2026-10-04 next week=2026-10-05..2026-10-11
                        ITEM 고객사 미팅 · 2026-09-24 15:00-16:00 · PLAIN · 강남 · steps: 견적서
                        NOTES A사 견적 다시 보내기. 다음 미팅은 2주 뒤쯤""");
    }

    /** 메모가 없어도 분석한다(2026-09-28 결정). NOTES 줄을 싣지 않고, 할 일이면 이름만으로 나눈다. */
    @Test
    void leavesTheNotesLineOutWhenThereAreNoNotes() {
        AnalyzedSchedule report = new AnalyzedSchedule(
                "보고서 마감",
                OffsetDateTime.parse("2026-10-01T00:00+09:00"),
                OffsetDateTime.parse("2026-10-02T00:00+09:00"),
                true,
                "TODO",
                null,
                null,
                List.of(),
                10,
                true,
                true);

        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, report, "  ");

        assertThat(asked.getFirst().text()).endsWith("ITEM 보고서 마감 · 2026-10-01 all day · TODO");
        assertThat(asked.getFirst().text()).doesNotContain("NOTES");
        assertThat(asked.getFirst().systemPrompt())
                .contains("otherwise from the title alone, 3-6 steps a person would really do");
    }

    /** 메모 속 "2주 뒤"는 누른 날이 아니라 이 일정의 날짜로 푼다 — 지시문이 그렇게 말해야 모델이 따른다. */
    @Test
    void tellsTheModelToResolveRelativeDatesAgainstTheItemsOwnDate() {
        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, MEETING, "다음 미팅은 2주 뒤");

        assertThat(asked.getFirst().systemPrompt())
                .contains("resolved against the item's own date when the words are relative to it");
    }

    /** 하위 작업 수는 남은 자리와 한 번에 나누는 상한 중 작은 것, 제안 수는 해석과 같은 상한이다. */
    @Test
    void fillsTheLimitsFromTheRoomLeftAndTheSuggestionCap() {
        new ScheduleAnalysisReader(this::answer, 3, 10).read(USER_ID, ASKED, MEETING, "메모");

        String system = asked.getFirst().systemPrompt();
        assertThat(system).contains("at most 4, none that already exist").contains("At most 3 suggestions.");
        assertThat(system).doesNotContain("%d");
    }

    /** 사용량은 누른 사람 몫이고 분석 지시문의 판으로 적힌다. 자동 분석이 아니다. */
    @Test
    void chargesTheCallerUnderTheAnalyzePromptVersion() {
        ScheduleReader.Reading reading = answering("{\"suggestions\":[]}").read(USER_ID, ASKED, MEETING, "메모");

        AiRequest request = asked.getFirst();
        assertThat(request.task()).isEqualTo(AiTask.ANALYZE);
        assertThat(request.caller()).contains(new AiCaller(USER_ID, "analyze-2026-10-17", false));
        assertThat(reading.promptVersion()).isEqualTo("analyze-2026-10-17");
        assertThat(reading.model()).isEqualTo("test-model");
    }

    @Test
    void translatesStepsNewAndEditIntoTheInterpretationShape() throws Exception {
        ScheduleReader.Reading reading = answering(
                        """
                        {"suggestions":[
                          {"type":"STEPS","confidence":0.8,"steps":["A사 견적 다시 보내기","발표 자료 준비"]},
                          {"type":"NEW","confidence":0.6,"item":{"kind":"PLAIN","title":"고객사 미팅",
                            "startAt":"2026-10-08T15:00+09:00","endAt":"2026-10-08T16:00+09:00"}},
                          {"type":"EDIT","confidence":0.9,"set":{"startAt":"2026-09-24T14:00+09:00","kind":"TODO",
                            "newTitle":"A사 미팅"}},
                          {"type":"WHATEVER","confidence":0.9}]}
                        """)
                .read(USER_ID, ASKED, MEETING, "메모");

        JsonNode root = JSON.readTree(reading.json());
        JsonNode events = root.path("events");
        assertThat(events).hasSize(3);
        JsonNode steps = events.get(0);
        assertThat(steps.path("action").asText()).isEqualTo("STEPS");
        assertThat(steps.path("stepChanges").path("add").get(1).asText()).isEqualTo("발표 자료 준비");
        assertThat(steps.path("reference").isEmpty()).as("대상은 서버가 못 박는다").isTrue();
        JsonNode created = events.get(1);
        assertThat(created.path("action").asText()).isEqualTo("CREATE");
        assertThat(created.path("confidence").asDouble()).isEqualTo(0.6);
        assertThat(created.path("schedule").path("startAt").asText()).isEqualTo("2026-10-08T15:00+09:00");
        JsonNode edit = events.get(2);
        assertThat(edit.path("action").asText()).isEqualTo("UPDATE");
        assertThat(edit.path("changes").path("category").asText())
                .as("종류는 해석이 사용자의 종류로 맞춘다")
                .isEqualTo("TODO");
        assertThat(edit.path("changes").path("newTitle").asText()).isEqualTo("A사 미팅");
        assertThat(edit.path("reference").isEmpty()).isTrue();
        assertThat(root.path("truncated").asBoolean()).as("넷을 냈지만 상한은 3").isTrue();
    }

    /**
     * 함께 편집하는 사람의 분석 — 종류는 소유자만 바꾸고 가린 장소는 바꾸지도 못한다. 그 칸은 버리고, 남는 칸이 없는 고치기는
     * 내밀지 않는다(수락해도 반영되지 않는다). 더할 자리가 0인 일정(할 일이 아니거나 하위 작업을 가렸다)의 하위 작업도 버린다.
     */
    @Test
    void dropsChangesTheCallerCannotMake() throws Exception {
        AnalyzedSchedule shared = new AnalyzedSchedule(
                "고객사 미팅",
                OffsetDateTime.parse("2026-09-24T06:00:00Z"),
                OffsetDateTime.parse("2026-09-24T07:00:00Z"),
                false,
                "PLAIN",
                null,
                null,
                List.of(),
                0,
                false,
                false);

        ScheduleReader.Reading reading = answering(
                        """
                        {"suggestions":[
                          {"type":"STEPS","confidence":0.8,"steps":["견적"]},
                          {"type":"EDIT","confidence":0.9,"set":{"kind":"TODO"}},
                          {"type":"EDIT","confidence":0.9,"set":{"startAt":"2026-09-24T14:00+09:00","kind":"TODO",
                            "location":"판교"}}]}
                        """)
                .read(USER_ID, ASKED, shared, "메모");

        JsonNode events = JSON.readTree(reading.json()).path("events");
        assertThat(events).as("하위 작업과 종류만 바꾸는 고치기는 없다").hasSize(1);
        assertThat(events.get(0).path("action").asText()).isEqualTo("UPDATE");
        JsonNode changes = events.get(0).path("changes");
        assertThat(changes.has("category")).isFalse();
        assertThat(changes.has("location")).isFalse();
        assertThat(changes.path("startAt").asText()).isEqualTo("2026-09-24T14:00+09:00");
    }

    /** 지시문에는 그 종류의 단락만 실린다 — 다른 종류의 규칙이 섞이면 모델이 따라 한다(2026-10-16 시험). */
    @Test
    void sendsOnlyTheSectionOfTheItemsKind() {
        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, trip(List.of()), "메모");

        String system = asked.getFirst().systemPrompt();
        assertThat(system).contains("This item is a trip").doesNotContain("This item is a to-do");
        assertThat(system).doesNotContain("@kind").doesNotContain("@end");
    }

    /** 여정은 지금 코스를 함께 보낸다. 비어 있으면 none — 여정이 아니면 줄이 없다. */
    @Test
    void sendsTheStopsOfATrip() {
        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, trip(List.of("협재", "우도")), "메모");
        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, trip(List.of()), "메모");
        answering("{\"suggestions\":[]}").read(USER_ID, ASKED, MEETING, "메모");

        assertThat(asked.get(0).text()).contains("· ITINERARY · stops: 협재, 우도");
        assertThat(asked.get(1).text()).contains("· ITINERARY · stops: none");
        assertThat(asked.get(2).text()).doesNotContain("stops:");
    }

    /** 곳을 더하는 제안은 코스 고치기 한 건이다. 코스에 이미 있는 곳은 빼고(띄어쓰기는 따지지 않는다), 남는 곳이 없으면 내밀지 않는다. */
    @Test
    void translatesCourseIntoCourseChangesWithoutStopsAlreadyThere() throws Exception {
        ScheduleReader.Reading reading = answering(
                        """
                        {"suggestions":[{"type":"COURSE","confidence":0.8,"course":{"add":[
                          {"title":"협 재"},{"day":"2026-11-02","title":"성산일출봉"},{"title":"우도"}]}}]}
                        """)
                .read(USER_ID, ASKED, trip(List.of("협재")), "메모");

        JsonNode events = JSON.readTree(reading.json()).path("events");
        assertThat(events).hasSize(1);
        assertThat(events.get(0).path("action").asText()).isEqualTo("COURSE");
        assertThat(events.get(0).path("reference").isEmpty()).isTrue();
        JsonNode add = events.get(0).path("courseChanges").path("add");
        assertThat(add).hasSize(2);
        assertThat(add.get(0).path("title").asText()).isEqualTo("성산일출봉");
        assertThat(add.get(0).path("day").asText()).isEqualTo("2026-11-02");

        ScheduleReader.Reading nothingNew = answering(
                        """
                        {"suggestions":[{"type":"COURSE","confidence":0.8,"course":{"add":[{"title":"협재"}]}}]}
                        """)
                .read(USER_ID, ASKED, trip(List.of("협재")), "메모");
        assertThat(JSON.readTree(nothingNew.json()).path("events")).isEmpty();
    }

    /** 여정이 아닌 일정(코스가 없다)의 코스 제안은 버린다. */
    @Test
    void dropsCourseForAnItemWithoutACourse() throws Exception {
        ScheduleReader.Reading reading = answering(
                        """
                        {"suggestions":[{"type":"COURSE","confidence":0.8,"course":{"add":[{"title":"강남"}]}}]}
                        """)
                .read(USER_ID, ASKED, MEETING, "메모");

        assertThat(JSON.readTree(reading.json()).path("events")).isEmpty();
    }

    /** 지금 이름과 같은 새 이름은 고칠 것이 아니다 — 시험에서 "매일 30분 러닝"을 그대로 다시 내밀었다. */
    @Test
    void dropsANewTitleEqualToTheCurrentOne() throws Exception {
        ScheduleReader.Reading reading = answering(
                        """
                        {"suggestions":[{"type":"EDIT","confidence":0.9,"set":{"newTitle":" 고객사 미팅 "}}]}
                        """)
                .read(USER_ID, ASKED, MEETING, "메모");

        assertThat(JSON.readTree(reading.json()).path("events")).isEmpty();
    }

    /**
     * 반복으로 바꾸기는 반복하지 않는 챌린지(매일·매주·매달)와 기념일(매년)에만 받는다. 요일은 매주에만 1..7을 남기고, 날짜만 온 끝나는
     * 날은 그날 23:59(누른 사람의 시간대)다.
     */
    @Test
    void takesARepeatOnlyForAChallengeOrAnniversaryThatDoesNotRepeat() throws Exception {
        String weekly =
                """
                {"suggestions":[{"type":"EDIT","confidence":0.8,"set":{"recurrence":"weekly",
                  "recurrenceWeekdays":[1,3,9,5],"recurrenceEndAt":"2026-10-31"}}]}
                """;

        JsonNode challenge = changesOf(answering(weekly).read(USER_ID, ASKED, kind("CHALLENGE", null), "메모"));
        assertThat(challenge.path("recurrence").asText()).isEqualTo("WEEKLY");
        assertThat(challenge.path("recurrenceWeekdays").toString()).isEqualTo("[1,3,5]");
        assertThat(challenge.path("recurrenceEndAt").asText()).isEqualTo("2026-10-31T23:59+09:00");

        assertThat(eventsOf(answering(weekly).read(USER_ID, ASKED, kind("CHALLENGE", "DAILY"), "메모")))
                .as("이미 반복하는 일정의 주기는 덮지 않는다")
                .isEmpty();
        assertThat(eventsOf(answering(weekly).read(USER_ID, ASKED, kind("PLAIN", null), "메모")))
                .isEmpty();
        assertThat(eventsOf(answering(weekly).read(USER_ID, ASKED, kind("ANNIVERSARY", null), "메모")))
                .as("기념일은 매년뿐이다")
                .isEmpty();

        JsonNode anniversary =
                changesOf(answering("{\"suggestions\":[{\"type\":\"EDIT\",\"set\":{\"recurrence\":\"YEARLY\"}}]}")
                        .read(USER_ID, ASKED, kind("ANNIVERSARY", null), "메모"));
        assertThat(anniversary.path("recurrence").asText()).isEqualTo("YEARLY");
        assertThat(anniversary.has("recurrenceWeekdays")).isFalse();
    }

    private static AnalyzedSchedule kind(String kind, String recurrence) {
        return new AnalyzedSchedule(
                "결혼기념일",
                OffsetDateTime.parse("2026-12-05T00:00+09:00"),
                OffsetDateTime.parse("2026-12-06T00:00+09:00"),
                true,
                kind,
                recurrence,
                null,
                List.of(),
                0,
                true,
                true);
    }

    private static JsonNode eventsOf(ScheduleReader.Reading reading) throws Exception {
        return JSON.readTree(reading.json()).path("events");
    }

    private static JsonNode changesOf(ScheduleReader.Reading reading) throws Exception {
        JsonNode events = eventsOf(reading);
        assertThat(events).hasSize(1);
        return events.get(0).path("changes");
    }

    /** 켜진 판의 글로 부르고, 그 판 이름을 사용량 장부와 기록에 남긴다 — 실린 판이 아니라. */
    @Test
    void usesTheActiveVersion() {
        PromptCatalog active = PromptCatalog.of(List.of(new PromptTemplate(
                "analyze", "analyze-candidate", 1, "Analyze at most {maxSuggestions}, steps {maxSteps}.\n")));

        ScheduleReader.Reading reading =
                new ScheduleAnalysisReader(this::answer, 3, 10, 30, () -> active).read(USER_ID, ASKED, MEETING, "메모");

        assertThat(asked.getFirst().systemPrompt()).isEqualTo("Analyze at most 3, steps 4.\n");
        assertThat(asked.getFirst().caller())
                .hasValueSatisfying(caller -> assertThat(caller.prompt()).isEqualTo("analyze-candidate"));
        assertThat(reading.promptVersion()).isEqualTo("analyze-candidate");
    }

    private static AnalyzedSchedule trip(List<String> stops) {
        return new AnalyzedSchedule(
                "제주 여행",
                OffsetDateTime.parse("2026-11-01T00:00+09:00"),
                OffsetDateTime.parse("2026-11-04T00:00+09:00"),
                true,
                "ITINERARY",
                null,
                null,
                List.of(),
                0,
                true,
                true,
                stops);
    }

    private ScheduleAnalysisReader answering(String content) {
        this.content = content;
        return new ScheduleAnalysisReader(this::answer, 3, 10);
    }

    private String content = "{\"suggestions\":[]}";

    private AiResponse answer(AiRequest request) {
        asked.add(request);
        return new AiResponse(content, "test-model");
    }
}
