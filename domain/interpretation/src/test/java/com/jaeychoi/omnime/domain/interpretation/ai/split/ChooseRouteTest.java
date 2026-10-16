package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/**
 * AI 가르기 앞의 길 고르기(2026-10-16). 하나뿐이고 확신이 서면 가르기 없이 그 지시문으로, 그 밖은 지금처럼 가르기로. "할 일 없음"은 더 높은
 * 확신에서만 믿고, 방 묶음은 잡담이라 확신할 때만 끝낸다. Jev가 실패하면 가르기로 간다.
 */
class ChooseRouteTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 9, 28, 10, 0, 0, 0, ZoneId.of("Asia/Seoul"));
    private static final String CREATE_JSON =
            """
            {"items":[{"kind":"PLAIN","confidence":0.9,"title":"회식","startAt":"2026-10-02T19:00+09:00","endAt":"2026-10-02T21:00+09:00"}],"truncated":false}
            """;
    private static final String ROUTER_JSON =
            """
            {"pieces":[{"job":"CREATE","text":"금요일 7시 회식","messages":["m1"]}],"none":false}
            """;

    private final List<AiRequest> asked = new ArrayList<>();
    private final List<DecisionRequest> decided = new ArrayList<>();
    private final Map<String, Decision.Answer> answers = new HashMap<>();
    private RuntimeException jevFailure;
    private String createAnswer = CREATE_JSON;

    @Test
    void aSureSingleCreateSkipsTheRouter() {
        sure("CREATE", 0.95, 0.05);

        ScheduleReader.Reading reading = reader().read(input("금요일 7시 회식"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.CREATE);
        assertThat(reading.promptVersion()).contains("route-action-2026-10-16", "route-mixed-2026-10-16", "create-");
        assertThat(reading.model()).contains("typesafe/jev-1.13-20260917");
        DecisionRequest request = decided.getFirst();
        assertThat(request.state()).isEqualTo("INPUT: 금요일 7시 회식");
        assertThat(((DecisionQuestion.Choice) request.questions().get("action")).options())
                .containsOnlyKeys("VIEW", "CREATE", "MODIFY", "NONE");
        assertThat(request.questions()).doesNotContainKey("earlier");
    }

    /** 유형을 확신하면 그 유형의 짧은 추가 지시문으로 간다. 유형은 서버가 그 값으로 덮어쓴다(모델이 다르게 적어도). */
    @Test
    void aSureKindUsesItsOwnCreatePrompt() {
        sure("CREATE", 0.95, 0.05);
        answers.put("kind", new Decision.Answer("ANNIVERSARY", 0.9, null));
        createAnswer =
                """
                {"items":[{"kind":"생일","confidence":0.9,"title":"엄마 생신","startAt":"2026-11-03","allDay":true,"recurrence":"YEARLY"}],"truncated":false}
                """;

        ScheduleReader.Reading reading = reader().read(input("엄마 생신 11월 3일"));

        AiRequest create = asked.getFirst();
        assertThat(create.systemPrompt())
                .contains("its kind is always ANNIVERSARY")
                .doesNotContain("ITINERARY");
        assertThat(reading.promptVersion()).contains("create-anniversary-2026-10-16");
        assertThat(reading.json()).contains("\"kind\":\"ANNIVERSARY\"").doesNotContain("생일\"");
        assertThat(decided.getFirst().questions()).containsKeys("kind", "repeat");
    }

    /** 일정·할 일이 반복이라 하면 반복 규칙을 붙인다. 유형을 확신하지 못하면 지금 추가 지시문이다. */
    @Test
    void repeatsAddTheRepeatRulesAndAnUnsureKindKeepsTheFullPrompt() {
        sure("CREATE", 0.95, 0.05);
        answers.put("kind", new Decision.Answer("PLAIN", 0.9, null));
        answers.put("repeat", new Decision.Answer(null, 0.9, 0.9));
        ScheduleReader.Reading weekly = reader().read(input("매주 월요일 10시 팀 회의"));
        assertThat(asked.getFirst().systemPrompt()).contains("Repeating: the input says it repeats");
        assertThat(weekly.promptVersion()).contains("create-plain-2026-10-16+create-repeat-2026-10-16");

        asked.clear();
        answers.put("kind", new Decision.Answer("PLAIN", 0.5, null));
        ScheduleReader.Reading unsure = reader().read(input("금요일 7시 회식"));
        assertThat(asked.getFirst().systemPrompt()).contains("Pick kind by what the item IS");
        assertThat(unsure.promptVersion()).contains("create-2026-10-02");
    }

    @Test
    void anUnsureOrMixedMessageGoesToTheRouter() {
        sure("CREATE", 0.6, 0.05);
        reader().read(input("금요일 7시 회식"));
        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);

        asked.clear();
        sure("CREATE", 0.95, 0.9);
        reader().read(input("금요일 7시 회식"));
        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);
    }

    /** 틀린 "할 일 없음"은 일정을 잃는다 — 아주 높은 확신에서만 AI 없이 끝낸다. */
    @Test
    void nothingToDoNeedsAHigherConfidence() {
        sure("NONE", 0.95, 0.02);
        ScheduleReader.Reading reading = reader().read(input("고마워"));
        assertThat(asked).isEmpty();
        assertThat(reading.json()).contains("\"events\":[]");

        sure("NONE", 0.8, 0.02);
        reader().read(input("고마워"));
        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);
    }

    /** 앞 대화가 있으면 번호도 묻고, 확신한 번호는 조각에 실려 변경 지시문까지 간다. */
    @Test
    void passesASureEarlierNumber() {
        sure("MODIFY", 0.95, 0.03);
        answers.put("earlier", new Decision.Answer("1", 0.9, null));
        String earlier = "EARLIER\nuser: \"내일 3시 치과\" -> [1] 치과 · 2026-09-29 15:00-16:00 · pending\n";

        reader().read(new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.sent("아니 4시로", NOW)),
                null,
                List.of(),
                false,
                earlier,
                List.of()));

        DecisionRequest request = decided.getFirst();
        assertThat(request.state()).startsWith("EARLIER\n").endsWith("INPUT: 아니 4시로");
        assertThat(((DecisionQuestion.Choice) request.questions().get("earlier")).options())
                .containsOnlyKeys("1", "NONE");
        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.MODIFY);
        assertThat(asked.getFirst().text()).contains("[1]");
    }

    @Test
    void aFailedDecisionGoesToTheRouter() {
        jevFailure = new IllegalStateException("timeout");

        reader().read(input("금요일 7시 회식"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);
    }

    /** 다시 보내며 고쳐 달라고 한 말은 가르기부터 AI가 다시 본다. */
    @Test
    void aHintSkipsTheDecision() {
        sure("CREATE", 0.95, 0.05);

        reader().read(new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(ScheduleReader.Message.sent("금요일 7시 회식", NOW)),
                "회식은 금요일이야",
                List.of(),
                false,
                "",
                List.of()));

        assertThat(decided).isEmpty();
        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);
    }

    @Test
    void aRoomOfSmallTalkEndsWithoutTheRouter() {
        answers.put("relevant", new Decision.Answer(null, 0.9, 0.1));

        ScheduleReader.Reading reading = reader().read(room("ㅋㅋㅋㅋ", "개웃겨"));

        assertThat(asked).isEmpty();
        assertThat(reading.json()).contains("\"events\":[]");
        assertThat(decided.getFirst().questions()).containsOnlyKeys("relevant");
    }

    @Test
    void aRoomThatMayBeAboutPlansGoesToTheRouter() {
        answers.put("relevant", new Decision.Answer(null, 0.9, 0.9));

        reader().read(room("금요일 7시 회식 어때", "ㅇㅋ"));

        assertThat(asked).extracting(AiRequest::task).containsExactly(AiTask.ROUTE, AiTask.CREATE);
    }

    private void sure(String job, double confidence, double mixed) {
        answers.put("action", new Decision.Answer(job, confidence, null));
        answers.put("mixed", new Decision.Answer(null, Math.max(mixed, 1 - mixed), mixed));
    }

    private ScheduleReader reader() {
        AiGateway gateway = request -> {
            asked.add(request);
            return switch (request.task()) {
                case ROUTE -> new AiResponse(ROUTER_JSON, "router-model");
                case CREATE -> new AiResponse(createAnswer, "create-model");
                case MODIFY -> new AiResponse("{\"changes\":[],\"truncated\":false}", "modify-model");
                default -> throw new AssertionError("unexpected call to " + request.task());
            };
        };
        ChooseRoute route = new ChooseRoute(
                request -> {
                    decided.add(request);
                    if (jevFailure != null) {
                        throw jevFailure;
                    }
                    Map<String, Decision.Answer> asked = new HashMap<>();
                    request.questions().keySet().stream()
                            .filter(answers::containsKey)
                            .forEach(key -> asked.put(key, answers.get(key)));
                    return new Decision(asked, "typesafe/jev-1.13-20260917", AiUsage.unreported());
                },
                new ChooseRoute.Thresholds(0.7, 0.9, 0.5, 0.7, 0.4, 0.7));
        return new SplitScheduleReader(gateway, 3, 10, 500, 30, PromptSource.bundled(), route);
    }

    private static ScheduleReader.Input input(String text) {
        return new ScheduleReader.Input(USER_ID, NOW, UserCorrection.split(text), List.of(), false);
    }

    private static ScheduleReader.Input room(String first, String second) {
        return new ScheduleReader.Input(
                USER_ID,
                NOW,
                List.of(
                        ScheduleReader.Message.posted(
                                first, "A", NOW.withHour(9).withMinute(10)),
                        ScheduleReader.Message.posted(
                                second, "B", NOW.withHour(9).withMinute(11))),
                null,
                List.of(),
                true,
                "",
                List.of());
    }
}
