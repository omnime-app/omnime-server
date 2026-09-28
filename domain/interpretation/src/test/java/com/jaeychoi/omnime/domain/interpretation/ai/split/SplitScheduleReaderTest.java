package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.ZoneId;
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
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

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

    private final List<AiRequest> asked = new ArrayList<>();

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
                  "stops":[{"at":"10:00","title":"안목 카페","place":"안목"},{"at":"13:00","title":"초당 순두부","place":"초당"}]}],
                 "truncated":false}
                """,
                        AiTask.MODIFY,
                        """
                {"changes":[{"action":"CANCEL","confidence":0.9,"target":{"scope":"ONE","query":"팀 회식",
                  "from":"2026-10-02T00:00+09:00","to":"2026-10-03T00:00+09:00"}}],"truncated":false}
                """));

        ScheduleReader.Reading reading = reader.read(input("토요일에 강릉 여행 가. 10시 안목 카페 → 1시 초당 순두부. 그리고 금요일 팀 회식은 취소됐어"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE, AiTask.MODIFY);
        JsonNode events = JSON.readTree(reading.json()).path("events");
        assertThat(events).hasSize(2);
        JsonNode trip = events.get(0);
        assertThat(trip.path("action").asText()).isEqualTo("CREATE");
        assertThat(trip.path("schedule").path("kind").asText())
                .as("제안이 아직 코스를 담지 못해 종일 일정으로")
                .isEqualTo("PLAIN");
        assertThat(trip.path("schedule").path("allDay").asBoolean()).isTrue();
        assertThat(trip.path("schedule").path("description").asText())
                .isEqualTo("10:00 · 안목 카페 · 안목\n13:00 · 초당 순두부 · 초당");
        JsonNode cancel = events.get(1);
        assertThat(cancel.path("action").asText()).isEqualTo("CANCEL");
        assertThat(cancel.path("reference").path("query").asText()).isEqualTo("팀 회식");
        assertThat(cancel.path("reference").path("from").asText()).isEqualTo("2026-10-02T00:00+09:00");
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

    /** 보기는 답을 그릴 화면이 아직 없다. 지금처럼 "찾지 못했어요"가 된다. */
    @Test
    void dropsAViewPieceForNow() throws Exception {
        ScheduleReader reader = answering(
                Map.of(AiTask.ROUTE, "{\"pieces\":[{\"job\":\"VIEW\",\"text\":\"다음 주 월요일에 뭐해?\"}],\"none\":false}"));

        ScheduleReader.Reading reading = reader.read(input("다음 주 월요일에 뭐해?"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE);
        assertThat(JSON.readTree(reading.json()).path("events")).isEmpty();
    }

    /** 할 일의 마감은 지금처럼 시작 칸에 둔다. 23:59는 날짜만 준 것이라 종일로. */
    @Test
    void putsATodoDeadlineWhereTheOldShapeKeepsIt() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"금요일까지 발표 자료: 목차, 초안\"}],\"none\":false}",
                        AiTask.CREATE,
                        """
                {"items":[{"kind":"TODO","confidence":0.9,"title":"발표 자료","dueAt":"2026-10-02T23:59+09:00",
                  "steps":["목차","초안"]}],"truncated":false}
                """));

        JsonNode schedule = JSON.readTree(
                        reader.read(input("금요일까지 발표 자료: 목차, 초안")).json())
                .path("events")
                .get(0)
                .path("schedule");

        assertThat(schedule.path("kind").asText()).isEqualTo("TODO");
        assertThat(schedule.path("startAt").asText()).isEqualTo("2026-10-02T00:00+09:00");
        assertThat(schedule.path("allDay").asBoolean()).isTrue();
        assertThat(schedule.path("steps")).hasSize(2);
    }

    /** 앞 대화 번호가 아직 없다. 이름도 때도 없이 가리킨 대상("그거")은 지금처럼 최근 일정으로. */
    @Test
    void pointsAtTheRecentItemWhenTheTargetHasNoName() throws Exception {
        ScheduleReader reader = answering(
                Map.of(
                        AiTask.ROUTE,
                        "{\"pieces\":[{\"job\":\"MODIFY\",\"text\":\"그거 취소\"}],\"none\":false}",
                        AiTask.MODIFY,
                        "{\"changes\":[{\"action\":\"CANCEL\",\"confidence\":0.9,\"target\":{\"scope\":\"ONE\"}}],\"truncated\":false}"));

        JsonNode reference = JSON.readTree(reader.read(input("그거 취소")).json())
                .path("events")
                .get(0)
                .path("reference");

        assertThat(reference.path("recent").asBoolean()).isTrue();
        assertThat(reference.has("query")).isFalse();
    }

    /** 사용량 장부가 지시문마다 누구 몫·어느 판·메신저인지를 적는다. 기록에는 부른 판과 답한 모델이 모두 남는다. */
    @Test
    void attributesEveryCallAndRecordsWhatWasUsed() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"내일 3시 치과\"}],\"none\":false}",
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}"));

        ScheduleReader.Reading reading =
                reader.read(new ScheduleReader.Input(USER_ID, NOW, UserCorrection.split("내일 3시 치과"), List.of(), true));

        assertThat(asked)
                .extracting(request -> request.caller().orElseThrow())
                .containsExactly(
                        new AiCaller(USER_ID, SplitPrompts.ROUTER_VERSION, true),
                        new AiCaller(USER_ID, SplitPrompts.CREATE_VERSION, true));
        assertThat(reading.promptVersion()).isEqualTo(SplitPrompts.ROUTER_VERSION + "+" + SplitPrompts.CREATE_VERSION);
        assertThat(reading.model()).isEqualTo("route-model,create-model");
    }

    /** 기준 시각과 날짜 표는 지시문이 아니라 사용자 쪽에 싣는다 — 지시문을 고정해 두려고. */
    @Test
    void carriesTheReferenceTimeWithTheInputNotThePrompt() {
        ScheduleReader reader = answering(Map.of(AiTask.ROUTE, "{\"pieces\":[],\"none\":true}"));

        reader.read(input("고마워"));

        AiRequest route = asked.getFirst();
        assertThat(route.text())
                .contains("m1 sent 2026-09-28T10:00+09:00 Mon")
                .contains("tomorrow=2026-09-29")
                .contains("next week=2026-10-05..2026-10-11")
                .endsWith("m1 \"고마워\"");
        assertThat(route.systemPrompt()).doesNotContain("2026-09-28");
    }

    /** 다시 보내며 덧붙인 한 줄은 지시문마다 지시문 쪽에 붙는다 — 입력에 섞으면 무시된다. */
    @Test
    void givesTheUsersCorrectionToEveryPrompt() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"회의\"}],\"none\":false}",
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}"));

        reader.read(input(UserCorrection.appendTo("회의", "다음 주 화요일이야")));

        assertThat(asked).allSatisfy(request -> {
            assertThat(request.systemPrompt()).contains("HINT from the user").contains("다음 주 화요일이야");
            assertThat(request.text()).doesNotContain("다음 주 화요일이야");
        });
    }

    /** 메모는 적은 때, 보낸 글은 보낸 때가 기준이다. 가르기는 말마다 REFERENCE 한 줄, INPUT 한 줄을 받는다 — 적은 차례대로. */
    @Test
    void givesTheRouterOneReferenceAndOneInputLinePerMessage() {
        ScheduleReader reader = answering(Map.of(AiTask.ROUTE, "{\"pieces\":[],\"none\":true}"));

        reader.read(memosAndText("내일 민지랑 저녁", "금요일 치과"));

        String route = asked.getFirst().text();
        assertThat(route)
                .contains("zone=Asia/Seoul\n")
                .contains("m1 written 2026-09-20T13:05+09:00 Sun · today=2026-09-20 tomorrow=2026-09-21"
                        + " this week=2026-09-14..2026-09-20 next week=2026-09-21..2026-09-27\n")
                .contains("m2 sent 2026-09-28T10:00+09:00 Mon · today=2026-09-28 tomorrow=2026-09-29")
                .endsWith("INPUT\nm1 \"내일 민지랑 저녁\"\nm2 \"금요일 치과\"");
    }

    /** 추가·변경은 그 조각이 쓴 말의 기준 시각만 받는다. 예시 날짜도 그 말에서 뽑는다. */
    @Test
    void givesEachPieceOnlyTheReferenceOfTheMessagesItUsed() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                """
                {"pieces":[{"job":"CREATE","text":"내일 민지랑 저녁","messages":["m1"]},
                           {"job":"MODIFY","text":"금요일 치과 취소","messages":["m2"]}],"none":false}
                """,
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}",
                AiTask.MODIFY,
                "{\"changes\":[],\"truncated\":false}"));

        reader.read(memosAndText("내일 민지랑 저녁", "금요일 치과 취소"));

        AiRequest create = asked.get(1);
        assertThat(create.text())
                .contains("m1 written 2026-09-20T13:05+09:00 Sun")
                .doesNotContain("m2 sent")
                .endsWith("INPUT\nm1 \"내일 민지랑 저녁\"");
        assertThat(create.systemPrompt())
                .as("예시 날짜는 그 메모를 적은 주에서 뽑는다")
                .contains("\"startAt\":\"2026-09-19T00:00+09:00\"");
        AiRequest modify = asked.get(2);
        assertThat(modify.text())
                .contains("m2 sent 2026-09-28T10:00+09:00 Mon")
                .doesNotContain("m1 written")
                .endsWith("INPUT\nm2 \"금요일 치과 취소\"");
        assertThat(modify.systemPrompt()).contains("2026-09-29T00:00+09:00");
    }

    /** 여러 말을 이은 조각은 그 말들의 기준을 모두 받고, 예시 날짜는 가장 늦은 말에서 뽑는다. 번호를 안 댄 조각은 전부를 받는다. */
    @Test
    void givesAJoinedPieceEveryReferenceItUsedAndAnUnlabelledPieceAll() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                """
                {"pieces":[{"job":"CREATE","text":"내일 치과 3시에","messages":["m1","m2"]},
                           {"job":"CREATE","text":"토요일 등산"}],"none":false}
                """,
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}"));

        reader.read(memosAndText("내일 치과", "3시에 토요일 등산"));

        AiRequest joined = asked.get(1);
        assertThat(joined.text())
                .contains("m1 written 2026-09-20")
                .contains("m2 sent 2026-09-28")
                .endsWith("INPUT\nm1+m2 \"내일 치과 3시에\"");
        assertThat(joined.systemPrompt()).contains("\"startAt\":\"2026-10-03T00:00+09:00\"");
        assertThat(asked.get(2).text()).contains("m1 written").contains("m2 sent");
    }

    /** 메모와 사진만 보냈으면 사진은 빈 글의 {@code sent} 줄에 달리고, 사진을 읽는 조각은 그 줄의 기준도 받는다. */
    @Test
    void hangsPhotosOnTheSentLineWhenOnlyMemosCameWithThem() {
        ScheduleReader reader = answering(Map.of(
                AiTask.ROUTE,
                "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"내일 민지랑 저녁\",\"messages\":[\"m1\"]}],\"none\":false}",
                AiTask.CREATE,
                "{\"items\":[],\"truncated\":false}"));

        reader.read(new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.written("내일 민지랑 저녁", WRITTEN)),
                null,
                List.of(PHOTO),
                false));

        assertThat(asked.getFirst().text()).endsWith("INPUT\nm1 \"내일 민지랑 저녁\"\nm2 (photo 1)");
        AiRequest create = asked.get(1);
        assertThat(create.imageUrls()).containsExactly(PHOTO);
        assertThat(create.text()).contains("m1 written").contains("m2 sent").endsWith("m1+m2 \"내일 민지랑 저녁\" (photo 1)");
    }

    @Test
    void refusesAnUnreadableRoute() {
        ScheduleReader reader = answering(Map.of(AiTask.ROUTE, "이건 JSON이 아니다"));

        assertThatThrownBy(() -> reader.read(input("내일 3시 치과"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void fillsTheExampleDatesFromTheReferenceTime() {
        assertThat(SplitPrompts.create(NOW, 10, 500, 3, null))
                .contains("\"startAt\":\"2026-10-03T00:00+09:00\"")
                .contains("at most 10.")
                .contains("at most 500 characters")
                .contains("At most 3 items")
                .doesNotContain("<Sat>");
    }

    /** 2026-09-20(일) 13:05에 적은 메모 하나와 지금 보낸 글 하나. */
    private ScheduleReader.Input memosAndText(String memo, String text) {
        return new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.written(memo, WRITTEN), ScheduleReader.Message.sent(text, NOW)),
                null,
                List.of(),
                false);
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
}
