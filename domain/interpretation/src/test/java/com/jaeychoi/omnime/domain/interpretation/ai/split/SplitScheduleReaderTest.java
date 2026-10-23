package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageEntry;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.RecordingAiGateway;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierEntry;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierTurn;

/**
 * 나눠 읽는 쪽의 계약 — 무엇을 어느 지시문에 보내고, 답을 지금 지시문의 모양으로 어떻게 옮기는지. 답은 2026-09-28 시험에서
 * 실제로 받은 것들을 본떴다.
 */
class SplitScheduleReaderTest {

    private static final UUID USER_ID = UUID.randomUUID();
    /** 2026-09-28(월) 10:00 서울. */
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 9, 28, 10, 0, 0, 0, ZoneId.of("Asia/Seoul"));

    /** 2026-09-20(일) 13:05 서울 — 메모를 적은 때. */
    private static final ZonedDateTime WRITTEN = ZonedDateTime.of(2026, 9, 20, 13, 5, 0, 0, ZoneId.of("Asia/Seoul"));

    private static final URI PHOTO = URI.create("https://assets.example/timetable.jpg");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 조각들은 함께 불린다 — 여러 스레드가 적는다. */
    private final List<AiRequest> asked = java.util.Collections.synchronizedList(new ArrayList<>());

    @Test
    void sendsEachPieceToItsOwnPromptAndSpeaksTheOldShape() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        """
                {"pieces":[{"job":"CREATE","text":"토요일에 강릉 여행 가. 10시 안목 카페 → 1시 초당 순두부","messages":["m1"]},
                           {"job":"MODIFY","text":"금요일 팀 회식은 취소됐어","messages":["m1"]}],"none":false}
                """,
                        AiTask.CREATE,
                        """
                {"items":[{"kind":"ITINERARY","confidence":0.9,"title":"강릉 여행","startAt":"2026-10-03T00:00+09:00",
                  "endAt":"2026-10-04T00:00+09:00","allDay":true,
                  "stops":[{"day":"2026-10-03","at":"10:00","title":"안목 카페","place":"안목"},
                           {"day":"2026-10-03","at":"13:00","title":"초당 순두부","place":"초당"}]}],
                 "truncated":false}
                """,
                        AiTask.MODIFY,
                        """
                {"changes":[{"action":"CANCEL","confidence":0.9,"target":{"scope":"ONE","query":"팀 회식",
                  "from":"2026-10-02T00:00+09:00","to":"2026-10-03T00:00+09:00"}}],"truncated":false}
                """));

        ScheduleReader.Reading reading = reader.read(input("토요일에 강릉 여행 가. 10시 안목 카페 → 1시 초당 순두부. 그리고 금요일 팀 회식은 취소됐어"));

        assertThat(asked.getFirst().task()).isEqualTo(AiTask.ROUTE);
        assertThat(asked)
                .extracting(AiRequest::task)
                .containsExactlyInAnyOrder(AiTask.ROUTE, AiTask.CREATE, AiTask.MODIFY);
        JsonNode events = JSON.readTree(reading.json()).path("events");
        assertThat(events).hasSize(2);
        JsonNode trip = events.get(0);
        assertThat(trip.path("action").asText()).isEqualTo("CREATE");
        assertThat(trip.path("schedule").path("kind").asText()).isEqualTo("ITINERARY");
        assertThat(trip.path("schedule").path("allDay").asBoolean()).isTrue();
        assertThat(trip.path("schedule").has("description"))
                .as("코스는 메모가 아니라 코스로 옮긴다")
                .isFalse();
        assertThat(JSON.writeValueAsString(trip.path("schedule").path("courseStops")))
                .isEqualTo("[{\"day\":\"2026-10-03\",\"time\":\"10:00\",\"title\":\"안목 카페\",\"location\":\"안목\"},"
                        + "{\"day\":\"2026-10-03\",\"time\":\"13:00\",\"title\":\"초당 순두부\",\"location\":\"초당\"}]");
        JsonNode cancel = events.get(1);
        assertThat(cancel.path("action").asText()).isEqualTo("CANCEL");
        assertThat(cancel.path("reference").path("query").asText()).isEqualTo("팀 회식");
        assertThat(cancel.path("reference").path("from").asText()).isEqualTo("2026-10-02T00:00+09:00");
    }

    /** 날을 대지 않은 곳은 날 없이 옮긴다(해석이 첫 날에 둔다). 이름이 없으면 장소가 이름이고, 둘 다 없는 줄은 버린다. */
    @Test
    void keepsUndatedStopsAndDropsNamelessOnes() throws Exception {
        JsonNode schedule = SplitScheduleReader.createEvent(
                        JSON.readTree(
                                """
                                {"kind":"ITINERARY","title":"강릉","startAt":"2026-10-03T00:00+09:00",
                                 "stops":[{"title":"안목 카페"},{"place":"초당"},{"at":"12:00"},"경포대"]}
                                """),
                        30)
                .path("schedule");

        assertThat(JSON.writeValueAsString(schedule.path("courseStops")))
                .isEqualTo("[{\"title\":\"안목 카페\"},{\"title\":\"초당\",\"location\":\"초당\"}]");
        assertThat(schedule.has("courseTruncated")).isFalse();
    }

    /** 상한보다 많은 곳은 앞의 것만 남기고 잘렸다고 알린다. */
    @Test
    void capsTheCourseAndMarksItTruncated() throws Exception {
        JsonNode schedule = SplitScheduleReader.createEvent(
                        JSON.readTree(
                                """
                                {"kind":"ITINERARY","title":"여행",
                                 "stops":[{"title":"곳1"},{"title":"곳2"},{"title":"곳3"},{"title":"곳4"}]}
                                """),
                        3)
                .path("schedule");

        assertThat(schedule.path("courseStops"))
                .extracting(stop -> stop.path("title").asText())
                .containsExactly("곳1", "곳2", "곳3");
        assertThat(schedule.path("courseTruncated").asBoolean()).isTrue();
    }

    /** 모델이 "이번만·앞으로"를 target 밖에 적어도, 하위 작업만 바꾸며 UPDATE라고 적어도 뜻대로 읽는다(gemini 실측). */
    @Test
    void readsMisplacedOccurrenceScopeAndStepOnlyUpdates() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        """
                {"pieces":[{"job":"MODIFY","text":"영어 스터디 앞으로 전부 지우고 보고서 초안 체크 풀어줘","messages":["m1"]}],"none":false}
                """,
                        AiTask.MODIFY,
                        """
                {"changes":[{"action":"CANCEL","confidence":0.9,"target":{"scope":"ONE","query":"영어 스터디"},"occurrenceScope":"ALL"},
                            {"action":"UPDATE","confidence":0.9,"target":{"scope":"ONE","query":"보고서"},"steps":{"uncheck":["초안"]}}],
                 "truncated":false}
                """));

        JsonNode events = JSON.readTree(
                        reader.read(input("영어 스터디 앞으로 전부 지우고 보고서 초안 체크 풀어줘")).json())
                .path("events");

        assertThat(events.get(0).path("reference").path("occurrenceScope").asText())
                .isEqualTo("ALL");
        assertThat(events.get(1).path("action").asText()).isEqualTo("STEPS");
        assertThat(events.get(1).path("stepChanges").path("uncheck").get(0).asText())
                .isEqualTo("초안");
    }

    /** 여는 날과 마감을 둘 다 말한 할 일은 시작 날 ~ 마감 날의 종일 기간이다. 끝(마감 날 다음 자정)이 마감이다. */
    @Test
    void aTodoWithAnOpeningDayBecomesAnAllDayPeriod() throws Exception {
        JsonNode schedule = SplitScheduleReader.createEvent(
                        JSON.readTree(
                                """
                                {"kind":"TODO","title":"토스 지원","startAt":"2026-10-01T00:00+09:00","dueAt":"2026-10-15T23:59+09:00"}
                                """),
                        30)
                .path("schedule");

        assertThat(schedule.path("startAt").asText()).isEqualTo("2026-10-01T00:00+09:00");
        assertThat(schedule.path("endAt").asText()).isEqualTo("2026-10-16T00:00+09:00");
        assertThat(schedule.path("allDay").asBoolean()).isTrue();
        assertThat(schedule.has("description")).isFalse();
    }

    /** 마감에 시각이 있으면 기간은 그대로 종일이고 시각은 메모 끝에 남긴다. */
    @Test
    void aPeriodTodoKeepsTheDeadlineClockTimeInTheDescription() throws Exception {
        JsonNode schedule = SplitScheduleReader.createEvent(
                        JSON.readTree(
                                """
                                {"kind":"TODO","title":"역량테스트 접수","description":"온라인 접수",
                                 "startAt":"2026-10-05T00:00+09:00","dueAt":"2026-10-09T17:00+09:00"}
                                """),
                        30)
                .path("schedule");

        assertThat(schedule.path("startAt").asText()).isEqualTo("2026-10-05T00:00+09:00");
        assertThat(schedule.path("endAt").asText()).isEqualTo("2026-10-10T00:00+09:00");
        assertThat(schedule.path("allDay").asBoolean()).isTrue();
        assertThat(schedule.path("description").asText()).isEqualTo("온라인 접수\n17:00 마감");
    }

    /** 여는 날이 마감 날과 같거나 뒤면 기간이 아니다 — 지금처럼 마감 하루다. */
    @Test
    void anOpeningDayNotBeforeTheDeadlineIsIgnored() throws Exception {
        JsonNode schedule = SplitScheduleReader.createEvent(
                        JSON.readTree(
                                """
                                {"kind":"TODO","title":"견적서","startAt":"2026-10-02T09:00+09:00","dueAt":"2026-10-02T18:00+09:00"}
                                """),
                        30)
                .path("schedule");

        assertThat(schedule.path("startAt").asText()).isEqualTo("2026-10-02T18:00+09:00");
        assertThat(schedule.has("endAt")).isFalse();
        assertThat(schedule.has("allDay")).isFalse();
    }

    /** 곳을 말하지 않은 여행도 여정이다 — 코스만 없다. 여정이 아닌 건의 코스는 옮기지 않는다. */
    @Test
    void aTripWithoutStopsIsStillAnItineraryAndOtherKindsCarryNoCourse() throws Exception {
        JsonNode trip = SplitScheduleReader.createEvent(
                        JSON.readTree("{\"kind\":\"ITINERARY\",\"title\":\"제주 여행\"}"), 30)
                .path("schedule");
        JsonNode meeting = SplitScheduleReader.createEvent(
                        JSON.readTree("{\"kind\":\"PLAIN\",\"title\":\"회의\",\"stops\":[{\"title\":\"회의실\"}]}"), 30)
                .path("schedule");

        assertThat(trip.path("kind").asText()).isEqualTo("ITINERARY");
        assertThat(trip.path("allDay").asBoolean()).isTrue();
        assertThat(trip.has("courseStops")).isFalse();
        assertThat(meeting.has("courseStops")).isFalse();
    }

    /** 추가 지시문의 예시는 코스 날짜를 다른 예시처럼 기준 시각에서 계산해 넣는다 — 2026-09-28(월) 주의 토·일. */
    @Test
    void theCreatePromptShowsStopDatesComputedFromTheReference() {
        String prompt = SplitPrompts.create(PromptCatalog.bundled(), NOW, 10, 500, 3, false, null);

        assertThat(prompt)
                .contains("\"day\":\"YYYY-MM-DD\"")
                .contains("{\"day\":\"2026-10-03\",\"at\":\"10:00\"")
                .contains("{\"day\":\"2026-10-04\",\"title\":\"초당 순두부\"")
                .contains("\"endAt\":\"2026-10-05T00:00+09:00\"")
                .contains("never invent");
    }

    /**
     * 조각이 여럿이면 할 일별 지시문을 <b>함께</b> 부른다 — 추가와 변경이 서로를 기다리면 끝나지 않는 가짜로 확인한다. 답은 늦게 끝난
     * 조각이 있어도 조각 차례대로 합친다.
     */
    @Test
    void asksThePiecesTogetherAndMergesTheAnswersInPieceOrder() throws Exception {
        java.util.concurrent.CountDownLatch bothAsked = new java.util.concurrent.CountDownLatch(2);
        AiGateway gateway = request -> {
            if (request.task() == AiTask.ROUTE) {
                return new AiResponse(
                        "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"금요일 7시 저녁\",\"messages\":[\"m1\"]},"
                                + "{\"job\":\"MODIFY\",\"text\":\"치과 4시로\",\"messages\":[\"m1\"]}],\"none\":false}",
                        "route-model");
            }
            bothAsked.countDown();
            try {
                if (!bothAsked.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new AssertionError("the pieces were asked one after another");
                }
                if (request.task() == AiTask.CREATE) {
                    Thread.sleep(50);
                }
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return request.task() == AiTask.CREATE
                    ? new AiResponse(
                            "{\"items\":[{\"kind\":\"PLAIN\",\"confidence\":0.9,\"title\":\"저녁\","
                                    + "\"startAt\":\"2026-10-02T19:00+09:00\"}],\"truncated\":false}",
                            "create-model")
                    : new AiResponse(
                            "{\"changes\":[{\"action\":\"UPDATE\",\"confidence\":0.9,\"target\":{\"query\":\"치과\"},"
                                    + "\"set\":{\"timeOfDay\":\"16:00\"}}],\"truncated\":false}",
                            "modify-model");
        };

        ScheduleReader.Reading reading = new SplitScheduleReader(gateway, 3, 10, 500).read(input("금요일 7시 저녁, 치과 4시로"));

        JsonNode events = JSON.readTree(reading.json()).path("events");
        assertThat(events).extracting(event -> event.path("action").asText()).containsExactly("CREATE", "UPDATE");
        assertThat(reading.model()).isEqualTo("route-model,create-model,modify-model");
    }

    /**
     * 방 묶음은 단톡 규칙을 덧붙인 가르기로 읽는다. INPUT 줄마다 말한 사람과 올라온 시각이 붙고, 묶음 앞의 말은 번호 없이 PREVIOUS로
     * 간다. 추가 지시문은 조각 글과 함께 그 조각이 쓴 방 글과 앞의 말을 THREAD로 받는다 — 조각 글이 "다음 주"를 잃어도 거기 있다.
     */
    @Test
    void readsARoomBundleWithTheGroupRulesAndThePreviousPosts() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"금요일 7시 강남 회식\",\"messages\":[\"m1\",\"m2\",\"m3\"]}],"
                        + "\"none\":false}",
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}"));

        ScheduleReader.Reading reading = reader.read(roomBundle());

        AiRequest route = asked.getFirst();
        assertThat(route.systemPrompt()).contains("Group chat mode");
        assertThat(route.text())
                .contains("PREVIOUS\nC 09:05 \"주말에 뭐 하세요\"\nINPUT\n")
                .endsWith("m1 A 09:10 \"다음 주 목요일 저녁 회식 어때\"\n"
                        + "m2 B 09:11 \"목요일은 안 돼요 ㅠ 금요일?\"\n"
                        + "m3 A 09:12 \"ㅇㅋ 금요일 7시 강남\"");
        AiRequest create = asked.get(1);
        assertThat(create.systemPrompt()).contains("THREAD, when present");
        assertThat(create.text())
                .contains("THREAD\nC 09:05 \"주말에 뭐 하세요\"\nm1 A 09:10 \"다음 주 목요일 저녁 회식 어때\"\n")
                .endsWith("m3 A 09:12 \"ㅇㅋ 금요일 7시 강남\"\nINPUT\nm1+m2+m3 \"금요일 7시 강남 회식\"");
        assertThat(reading.promptVersion()).contains(PromptCatalog.bundled().version("room-router"));
    }

    /**
     * 방 묶음에서 앞 턴 없이 댄 번호는 지어낸 것이라 버리고, 이름도 때도 없이 가리킨 변경은 제안으로 옮기지 않는다 — 남의 대화의 "4시로
     * 미뤄졌어요"로 내 최근 일정을 옮기지 않는다. 이름이 있으면 그 이름으로 찾는다.
     */
    @Test
    void dropsInventedRefsAndUnnamedChangesInARoomBundle() throws Exception {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"MODIFY\",\"text\":\"4시로 미뤄졌어요\",\"messages\":[\"m1\"],\"refs\":[1]}],"
                        + "\"none\":false}",
                AiTask.MODIFY,
                "{\"changes\":[{\"action\":\"UPDATE\",\"confidence\":0.95,\"target\":{\"ref\":1},"
                        + "\"set\":{\"timeOfDay\":\"16:00\"}},"
                        + "{\"action\":\"UPDATE\",\"confidence\":0.9,\"target\":{\"ref\":1,\"query\":\"미팅\"},"
                        + "\"set\":{\"timeOfDay\":\"16:00\"}}],\"truncated\":false}"));

        ScheduleReader.Reading reading = reader.read(roomBundle());

        assertThat(asked.get(1).text()).doesNotContain("points at");
        assertThat(asked.get(1).systemPrompt())
                .as("줄어든 조각 글이면 THREAD에서 대상을 가져온다 — 추가처럼 막지 않는다")
                .contains("take the name, date and time of the item it changes from THREAD")
                .doesNotContain("Never add items the input does not name");
        JsonNode events = JSON.readTree(reading.json()).path("events");
        assertThat(events).singleElement().satisfies(named -> {
            assertThat(named.has("ref")).isFalse();
            assertThat(named.path("reference").path("query").asText()).isEqualTo("미팅");
        });
    }

    /** 사용자가 보낸 말은 단톡 규칙 없이 가른다 — 가르기 지시문이 그대로라 접두어 캐시도 그대로다. */
    @Test
    void readsWhatTheUserSentWithoutTheGroupRules() {
        ScheduleReader reader = answering(Map.of(AiTask.ROUTE, "{\"pieces\":[],\"none\":true}"));

        ScheduleReader.Reading reading = reader.read(input("고마워"));

        assertThat(asked.getFirst().systemPrompt()).doesNotContain("Group chat mode");
        assertThat(asked.getFirst().text()).doesNotContain("PREVIOUS").endsWith("m1 \"고마워\"");
        assertThat(reading.promptVersion()).isEqualTo(PromptCatalog.bundled().version("router"));
    }

    /** 사진만 온 요청은 가르기를 건너뛴다. 사진을 두 번 보내지 않으려고. */
    @Test
    void readsAPhotoWithoutRouting() {
        ScheduleReader reader = answering(Map.of(AiTask.CREATE, "{\"items\":[],\"truncated\":false}"));

        reader.read(new ScheduleReader.Input(USER_ID, NOW, UserCorrection.split(null), List.of(PHOTO), false));

        assertThat(asked).singleElement().satisfies(request -> {
            assertThat(request.task()).isEqualTo(AiTask.CREATE);
            assertThat(request.imageUrls()).containsExactly(PHOTO);
        });
    }

    /** 가르기가 추가 조각을 내지 않았어도 사진은 읽는다. 사진은 대개 새 일정이다. */
    @Test
    void stillReadsThePhotoWhenRoutingFoundNothingToAdd() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE, "{\"pieces\":[],\"none\":true}", AiTask.CREATE, "{\"items\":[],\"truncated\":false}"));

        reader.read(new ScheduleReader.Input(USER_ID, NOW, UserCorrection.split("이거 넣어줘"), List.of(PHOTO), false));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);
        assertThat(asked.get(0).imageUrls()).as("가르기에는 사진을 보내지 않는다").isEmpty();
        assertThat(asked.get(1).imageUrls()).containsExactly(PHOTO);
    }

    /**
     * 보기 조각은 보기 지시문으로 간다 — 변경과 같은 모양(그 조각의 REFERENCE와 INPUT 한 줄)이고, 예시의 날짜는 기준 시각에서
     * 채운다. 답의 조건은 {@code view}로 그대로 실린다. 일정 얘기가 아니었다는 빈손({@code events} 없음)이 아니다.
     */
    @Test
    void asksTheViewPromptForSearchConditions() throws Exception {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"VIEW\",\"text\":\"이번 주 남은 할 일\",\"messages\":[\"m1\"]}],\"none\":false}",
                AiTask.VIEW,
                "{\"from\":\"2026-09-28\",\"to\":\"2026-10-05\",\"kinds\":[\"TODO\"],\"status\":\"OPEN\"}"));

        ScheduleReader.Reading reading = reader.read(input("이번 주 남은 할 일"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.VIEW);
        AiRequest view = asked.get(1);
        assertThat(view.text())
                .startsWith("REFERENCE\nzone=Asia/Seoul\nm1 sent 2026-09-28T10:00+09:00 Mon")
                .endsWith("INPUT\nm1 \"이번 주 남은 할 일\"");
        assertThat(view.systemPrompt())
                .startsWith("Turn a question about the user's calendar into search conditions.")
                .contains("\"다음 주 월요일에 뭐해?\" -> {\"from\":\"2026-10-05\",\"to\":\"2026-10-06\"}")
                .contains("{\"from\":\"2026-09-28\",\"to\":\"2026-10-05\",\"kinds\":[\"TODO\"],\"status\":\"OPEN\"}")
                .doesNotContain("<next Mon>", "<this Mon>", "<next Tue>");
        assertThat(view.caller())
                .contains(new AiCaller(USER_ID, PromptCatalog.bundled().version("view"), false));
        JsonNode root = JSON.readTree(reading.json());
        assertThat(root.path("events")).isEmpty();
        assertThat(root.path("view").path("kinds").get(0).asText()).isEqualTo("TODO");
        assertThat(root.path("view").path("status").asText()).isEqualTo("OPEN");
        assertThat(reading.promptVersion())
                .isEqualTo(PromptCatalog.bundled().version("router") + "+"
                        + PromptCatalog.bundled().version("view"));
    }

    /** 보기와 변경을 섞어 말하면 둘 다 읽는다 — 변경은 {@code events}로, 보기는 {@code view}로. */
    @Test
    void readsAViewBesideAChange() throws Exception {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                """
                {"pieces":[{"job":"MODIFY","text":"치과 4시로 옮기고","messages":["m1"]},
                           {"job":"VIEW","text":"내일 일정 알려줘","messages":["m1"]}],"none":false}
                """,
                AiTask.MODIFY,
                """
                {"changes":[{"action":"UPDATE","confidence":0.9,"target":{"scope":"ONE","query":"치과"},
                  "set":{"timeOfDay":"16:00"}}],"truncated":false}
                """,
                AiTask.VIEW,
                "{\"from\":\"2026-09-29\",\"to\":\"2026-09-30\"}"));

        JsonNode root = JSON.readTree(reader.read(input("치과 4시로 옮기고 내일 일정 알려줘")).json());

        assertThat(asked.getFirst().task()).isEqualTo(AiTask.ROUTE);
        assertThat(asked)
                .extracting(AiRequest::task)
                .containsExactlyInAnyOrder(AiTask.ROUTE, AiTask.MODIFY, AiTask.VIEW);
        assertThat(sentTo(AiTask.VIEW).text()).endsWith("INPUT\nm1 \"내일 일정 알려줘\"");
        assertThat(root.path("events")).hasSize(1);
        assertThat(root.path("view").path("from").asText()).isEqualTo("2026-09-29");
    }

    /** 답 하나에 조건 하나다. 가르기가 보기를 둘 내면 앞의 것만 부른다 — 뒤의 것은 불러도 답에 남지 않는다. */
    @Test
    void asksOnlyTheFirstViewPiece() throws Exception {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                """
                {"pieces":[{"job":"VIEW","text":"내일 일정","messages":["m1"]},
                           {"job":"VIEW","text":"다음 치과 언제야","messages":["m1"]}],"none":false}
                """,
                AiTask.VIEW,
                "{\"from\":\"2026-09-29\",\"to\":\"2026-09-30\"}"));

        JsonNode root = JSON.readTree(reader.read(input("내일 일정이랑 다음 치과 언제야")).json());

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.VIEW);
        assertThat(asked.get(1).text()).endsWith("m1 \"내일 일정\"");
        assertThat(root.path("view").path("from").asText()).isEqualTo("2026-09-29");
    }

    /** 메신저에서 저절로 읽은 말의 "내일 뭐해?"는 남에게 물은 말이다. 내 달력을 찾지 않고 보기 지시문도 부르지 않는다. */
    @Test
    void doesNotAskTheViewPromptForAutomaticMessages() throws Exception {
        ScheduleReader reader =
                answering(Map.of(AiTask.ROUTE, "{\"pieces\":[{\"job\":\"VIEW\",\"text\":\"내일 뭐해?\"}],\"none\":false}"));

        ScheduleReader.Reading reading =
                reader.read(new ScheduleReader.Input(USER_ID, NOW, UserCorrection.split("내일 뭐해?"), List.of(), true));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE);
        assertThat(JSON.readTree(reading.json()).has("view")).isFalse();
    }

    /** 보기 지시문의 호출도 사용량 장부에 부른 사람의 몫으로, 보기 판 이름으로 남는다. */
    @Test
    void recordsTheViewCallForTheCaller() {
        List<AiUsageEntry> ledger = new ArrayList<>();
        AiGateway gateway = new RecordingAiGateway(
                request -> {
                    asked.add(request);
                    return new AiResponse(
                            request.task() == AiTask.ROUTE
                                    ? "{\"pieces\":[{\"job\":\"VIEW\",\"text\":\"오늘 뭐 있어?\"}],\"none\":false}"
                                    : "{}",
                            request.task().key() + "-model");
                },
                ledger::add,
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));

        new SplitScheduleReader(gateway, 3, 10, 500).read(input("오늘 뭐 있어?"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.VIEW);
        assertThat(ledger)
                .extracting(AiUsageEntry::caller)
                .containsExactly(
                        new AiCaller(USER_ID, PromptCatalog.bundled().version("router"), false),
                        new AiCaller(USER_ID, PromptCatalog.bundled().version("view"), false));
        assertThat(ledger).extracting(AiUsageEntry::model).containsExactly("route-model", "view-model");
    }

    private static final String EARLIER =
            """
            EARLIER
            user: "10월 6일 일정 뭐 있어?" -> [1] 주간 회의 · 2026-10-06 10:00-11:00 [2] 보고서 마감 · TODO due 2026-10-06
            """;

    /**
     * 대화의 앞 턴은 가르기와 변경 지시문에만 간다 — REFERENCE와 INPUT 사이다. 추가·보기 지시문은 보지 않는다. 가르기가 댄 번호는
     * 변경 지시문의 INPUT 끝에 알려 준다(2026-09-28 시험과 같은 모양).
     */
    @Test
    void sendsTheEarlierTurnsOnlyToTheRouterAndTheModifyPrompt() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                """
                {"pieces":[{"job":"MODIFY","text":"2번 11시로","messages":["m1"],"refs":[2]},
                           {"job":"CREATE","text":"금요일 저녁 민지랑 밥","messages":["m1"]},
                           {"job":"VIEW","text":"내일 뭐 있어","messages":["m1"]}],"none":false}
                """,
                AiTask.MODIFY,
                "{\"changes\":[],\"truncated\":false}",
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}",
                AiTask.VIEW,
                "{\"from\":\"2026-09-29\",\"to\":\"2026-09-30\"}"));

        reader.read(withEarlier("2번 11시로, 금요일 저녁 민지랑 밥, 내일 뭐 있어"));

        assertThat(asked.getFirst().task()).isEqualTo(AiTask.ROUTE);
        assertThat(asked)
                .extracting(AiRequest::task)
                .containsExactlyInAnyOrder(AiTask.ROUTE, AiTask.MODIFY, AiTask.CREATE, AiTask.VIEW);
        assertThat(asked.get(0).text()).contains("\n" + EARLIER + "INPUT\nm1 \"2번 11시로");
        assertThat(asked.get(0).text()).startsWith("REFERENCE\n");
        assertThat(sentTo(AiTask.MODIFY).text())
                .contains("\n" + EARLIER + "INPUT\n")
                .endsWith("m1 \"2번 11시로\" (points at [2])");
        assertThat(sentTo(AiTask.CREATE).text()).doesNotContain("EARLIER");
        assertThat(sentTo(AiTask.VIEW).text()).doesNotContain("EARLIER");
    }

    /**
     * #으로 고른 일정이 있으면 변경 조각은 고른 것 전부를 가리킨다 — 가르기가 하나만 댔어도. 변경 지시문 뒤에 고른 일정 규칙
     * ({@code modify-picked})이 붙고, 판 이름에도 남는다. 고르지 않은 변경에는 붙지 않는다.
     */
    @Test
    void pointsTheChangeAtEveryPickedScheduleAndAddsThePickedRule() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"MODIFY\",\"text\":\"#치과 #팀 회의 날짜 바꿔 줘\",\"messages\":[\"m1\"],\"refs\":[1]}],\"none\":false}",
                AiTask.MODIFY,
                "{\"changes\":[],\"truncated\":false}"));
        String picked =
                """
                EARLIER
                picked: [1] 치과 · 2026-10-22 15:00-16:00 [2] 팀 회의 · 2026-10-27 10:00-11:00
                """;

        ScheduleReader.Reading reading = reader.read(new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.sent("#치과 #팀 회의 날짜 바꿔 줘", NOW)),
                null,
                List.of(),
                false,
                picked,
                List.of(),
                List.of(1, 2)));

        assertThat(sentTo(AiTask.MODIFY).text()).contains(picked).endsWith("(points at [1, 2])");
        assertThat(sentTo(AiTask.MODIFY).systemPrompt()).contains("Picked: the picked: line in EARLIER");
        assertThat(reading.promptVersion()).contains("+modify-picked-");

        asked.clear();
        reader.read(withEarlier("2번 11시로"));
        assertThat(sentTo(AiTask.MODIFY).systemPrompt()).doesNotContain("Picked:");
    }

    /**
     * 번호로 가리킨 대상은 한 건의 {@code ref}로 옮긴다 — "최근 일정"으로 바꾸지 않는다. 번호와 함께 온 이름은 조건에 남아, 번호를 풀지
     * 못했을 때 그것으로 찾는다. 번호도 이름도 없는 "그거"만 최근 일정이다.
     */
    @Test
    void carriesTheEarlierNumberInsteadOfTurningItIntoRecent() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        "{\"pieces\":[{\"job\":\"MODIFY\",\"text\":\"2번 11시로\",\"messages\":[\"m1\"],\"refs\":[2]}],\"none\":false}",
                        AiTask.MODIFY,
                        """
                {"changes":[{"action":"UPDATE","confidence":0.95,"target":{"ref":2},"set":{"timeOfDay":"11:00"}},
                            {"action":"UPDATE","confidence":0.9,"target":{"ref":1,"query":"주간 회의"},"set":{"timeOfDay":"15:00"}},
                            {"action":"CANCEL","confidence":0.9,"target":{}}],"truncated":false}
                """));

        JsonNode events =
                JSON.readTree(reader.read(withEarlier("2번 11시로")).json()).path("events");

        assertThat(events.get(0).path("ref").asInt()).isEqualTo(2);
        assertThat(events.get(0).path("reference").has("recent")).isFalse();
        assertThat(events.get(1).path("ref").asInt()).isEqualTo(1);
        assertThat(events.get(1).path("reference").path("query").asText()).isEqualTo("주간 회의");
        assertThat(events.get(2).has("ref")).isFalse();
        assertThat(events.get(2).path("reference").path("recent").asBoolean()).isTrue();
    }

    /**
     * 코스 고치기는 {@code courseChanges}로 옮긴다 — {@code at}·{@code place}는 {@code time}·{@code location}이 되고, 수로 적은 날("둘째
     * 날" → 2)은 여정의 몇째 날({@code tripDay})이다. 여행 이름 없이 곳만 말한 건은 "최근 일정"으로 바꾸지 않는다(그 곳을 가진 여정을
     * 서버가 찾는다). 코스의 날은 여정을 찾는 기간이 아니라 버린다. 모르는 칸은 옮기지 않는다.
     */
    @Test
    void carriesCourseEditsInTheOldShape() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        "{\"pieces\":[{\"job\":\"MODIFY\",\"text\":\"코스\",\"messages\":[\"m1\"]}],\"none\":false}",
                        AiTask.MODIFY,
                        """
                {"changes":[{"action":"COURSE","confidence":0.9,"target":{"query":"강릉 여행","from":"2026-10-04T00:00+09:00"},
                             "course":{"add":[{"day":2,"at":"15:00","title":"경포대","memo":"바다"}],
                                       "change":[{"stop":{"title":"안목 카페","day":"1"},"set":{"at":"11:00","place":"안목해변"}}],
                                       "remove":[{"title":"초당 순두부","day":"2026-10-04"},"주문진"]}},
                            {"action":"COURSE","confidence":0.9,"course":{"remove":[{"title":"초당 순두부"}]}}],"truncated":false}
                """));

        JsonNode events = JSON.readTree(reader.read(input("코스 고쳐줘")).json()).path("events");

        JsonNode named = events.get(0);
        assertThat(named.path("action").asText()).isEqualTo("COURSE");
        assertThat(named.path("reference").path("query").asText()).isEqualTo("강릉 여행");
        assertThat(named.path("reference").has("from")).isFalse();
        JsonNode changes = named.path("courseChanges");
        assertThat(changes.path("add").get(0).toString())
                .isEqualTo("{\"tripDay\":2,\"time\":\"15:00\",\"title\":\"경포대\"}");
        assertThat(changes.path("change").get(0).path("stop").path("tripDay").asInt())
                .isEqualTo(1);
        assertThat(changes.path("change").get(0).path("set").toString())
                .isEqualTo("{\"time\":\"11:00\",\"location\":\"안목해변\"}");
        assertThat(changes.path("remove").get(0).path("day").asText()).isEqualTo("2026-10-04");
        assertThat(changes.path("remove").get(1).path("title").asText()).isEqualTo("주문진");
        JsonNode unnamed = events.get(1);
        assertThat(unnamed.path("reference").has("recent")).isFalse();
        assertThat(unnamed.path("reference").has("query")).isFalse();
    }

    /** 변경 지시문이 코스 고치기를 안다 — 조치 이름·곳 모양·몇째 날·여행 이름만 target에 두는 규칙과 예시. 가르기도 MODIFY로 보낸다. */
    @Test
    void thePromptsKnowCourseEdits() {
        assertThat(SplitPrompts.modify(PromptCatalog.bundled(), NOW, 3, false, null))
                .contains("UPDATE|CANCEL|STEPS|COURSE")
                .contains("stop = {\"day\":\"YYYY-MM-DD\"|int")
                .contains("target.query = the trip's name only")
                .contains("\"action\":\"COURSE\"");
        assertThat(SplitPrompts.router(PromptCatalog.bundled(), null)).contains("stops of an existing trip");
    }

    /**
     * 지시문의 예시와 서버가 실제로 싣는 앞 턴이 <b>같은 모양</b>이다 — 예시가 다른 모양이면 모델이 두 모양을 따로 배운다. 서버가 그린
     * 블록이 예시 글에 그대로 들어 있어야 한다.
     */
    @Test
    void promptExamplesUseTheShapeTheServerDraws() {
        String routerExample = new EarlierConversation(List.of(new EarlierTurn(
                        List.of("내일 치과"),
                        List.of(new EarlierEntry(
                                new EarlierItem(1, EarlierItemKind.PROPOSAL, UUID.randomUUID()),
                                "치과 · 2026-09-29 all day · pending")))))
                .block();
        String modifyExample = new EarlierConversation(List.of(new EarlierTurn(
                        List.of("내일 3시 치과"),
                        List.of(new EarlierEntry(
                                new EarlierItem(1, EarlierItemKind.PROPOSAL, UUID.randomUUID()),
                                "치과 · 2026-09-29 15:00-16:00 · pending")))))
                .block();

        assertThat(SplitPrompts.router(PromptCatalog.bundled(), null)).contains(routerExample + "m1 \"3시에\"");
        assertThat(SplitPrompts.modify(PromptCatalog.bundled(), NOW, 3, false, null))
                .contains(modifyExample + "\"아니 4시로\" -> ")
                .contains("(clock time -> that hour, not the day)")
                .contains("never use today or now as its time");
    }

    /** 앞 턴이 없으면 가르기가 번호를 대도 변경 지시문에 알리지 않는다 — 가리킬 표가 없다. */
    @Test
    void doesNotMentionRefsWithoutEarlierTurns() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"MODIFY\",\"text\":\"그거 취소\",\"messages\":[\"m1\"],\"refs\":[1]}],\"none\":false}",
                AiTask.MODIFY,
                "{\"changes\":[],\"truncated\":false}"));

        reader.read(input("그거 취소"));

        assertThat(asked.get(1).text()).doesNotContain("EARLIER").endsWith("m1 \"그거 취소\"");
    }

    private ScheduleReader.Input withEarlier(String text) {
        return new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.sent(text, NOW)),
                null,
                List.of(),
                false,
                EARLIER,
                List.of());
    }

    /** 2026-09-20(일) 13:05에 적은 메모 하나와 지금 보낸 글 하나. */
    private ScheduleReader.Input memosAndText(String memo, String text) {
        return new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.written(memo, WRITTEN), ScheduleReader.Message.sent(text, NOW)),
                null,
                List.of(),
                false,
                "",
                List.of());
    }

    /** 방 묶음 — 가명이 붙은 말 셋과 묶음 앞의 말 하나. 메신저에서 저절로 읽은 것이다. */
    private ScheduleReader.Input roomBundle() {
        return new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(
                        ScheduleReader.Message.posted(
                                "다음 주 목요일 저녁 회식 어때", "A", NOW.withHour(9).withMinute(10)),
                        ScheduleReader.Message.posted(
                                "목요일은 안 돼요 ㅠ 금요일?", "B", NOW.withHour(9).withMinute(11)),
                        ScheduleReader.Message.posted(
                                "ㅇㅋ 금요일 7시 강남", "A", NOW.withHour(9).withMinute(12))),
                null,
                List.of(),
                true,
                "",
                List.of(ScheduleReader.Message.posted(
                        "주말에 뭐 하세요", "C", NOW.withHour(9).withMinute(5))));
    }

    /**
     * @으로 모임을 고른 새 일정은 만들기 지시문 뒤에 모임 조각을 붙이고, REFERENCE에 멤버 이름 한 줄을 준다(INPUT 앞, 바뀌는 값 자리). 답의
     * {@code team}은 일정에 실려 나간다 — 사람에 맞추는 일은 해석 서비스가 한다.
     */
    @Test
    void aPickedTeamAddsTheTeamPieceAndTheMembersLine() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        """
                {"pieces":[{"job":"CREATE","text":"토요일 7시 한강 10km 민수랑만","messages":["m1"]}],"none":false}
                """,
                        AiTask.CREATE,
                        """
                {"items":[{"kind":"PLAIN","confidence":0.9,"title":"한강 10km","startAt":"2026-10-03T07:00+09:00",
                  "endAt":"2026-10-03T08:00+09:00","team":{"with":["민수"],"apply":true}}],"truncated":false}
                """));

        ScheduleReader.Reading reading = reader.read(teamInput("@러닝 크루 토요일 7시 한강 10km 민수랑만", "민수", "김영희"));

        AiRequest create = sentTo(AiTask.CREATE);
        assertThat(create.systemPrompt()).contains("These items are for a group the user picked.");
        assertThat(create.text()).contains("team members: 민수, 김영희\n");
        assertThat(create.text().indexOf("team members:"))
                .isLessThan(create.text().indexOf("INPUT"));
        assertThat(reading.promptVersion()).contains(PromptCatalog.bundled().version("create-team"));
        JsonNode team = JSON.readTree(reading.json())
                .path("events")
                .get(0)
                .path("schedule")
                .path("team");
        assertThat(team.path("with").get(0).asText()).isEqualTo("민수");
        assertThat(team.path("apply").asBoolean()).isTrue();
    }

    /** 모임을 고르지 않은 새 일정에는 아무것도 붙지 않는다 — 개인 일정의 지시문·입력은 글자 하나 다르지 않다. */
    @Test
    void aPersonalScheduleGetsNoTeamPiece() {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        """
                {"pieces":[{"job":"CREATE","text":"토요일 7시 한강 10km","messages":["m1"]}],"none":false}
                """,
                        AiTask.CREATE,
                        """
                {"items":[{"kind":"PLAIN","confidence":0.9,"title":"한강 10km","startAt":"2026-10-03T07:00+09:00"}],
                 "truncated":false}
                """));

        ScheduleReader.Reading reading = reader.read(input("토요일 7시 한강 10km"));

        AiRequest create = sentTo(AiTask.CREATE);
        assertThat(create.systemPrompt()).doesNotContain("These items are for a group");
        assertThat(create.text()).doesNotContain("team members:");
        assertThat(reading.promptVersion()).doesNotContain("create-team");
    }

    private ScheduleReader.Input teamInput(String text, String... members) {
        return new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.sent(text, NOW)),
                null,
                List.of(),
                false,
                "",
                List.of(),
                List.of(),
                List.of(members),
                true);
    }

    private ScheduleReader.Input input(String text) {
        return new ScheduleReader.Input(USER_ID, NOW, UserCorrection.split(text), List.of(), false);
    }

    private ScheduleReader answering(Map<AiTask, String> answers) {
        AiGateway gateway = request -> {
            asked.add(request);
            String answer = answers.get(request.task());
            if (answer == null) {
                throw new AssertionError("unexpected call to " + request.task());
            }
            return new AiResponse(answer, request.task().key() + "-model");
        };
        return new SplitScheduleReader(gateway, 3, 10, 500);
    }

    /** 그 지시문에 보낸 요청 — 조각들은 함께 불려 차례가 정해져 있지 않다. */
    private AiRequest sentTo(AiTask task) {
        return asked.stream()
                .filter(request -> request.task() == task)
                .findFirst()
                .orElseThrow();
    }
}
