package com.jaeychoi.omnime.infrastructure.ai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 변경·취소 표현이 선별 관문을 통과하는지 실제 모델로 잰다. 판정이 아니라 <b>측정</b>이라 단정하지
 * 않고 표만 찍는다 — 임계값을 옮기기 전에 점수 분포를 먼저 본다.
 *
 * <p>앵커는 DB에서 뽑아 둔 TSV를 읽는다({@code /tmp/anchors.tsv}). 운영이 쓰는 문장 그대로여야
 * 여기서 잰 값이 뜻을 갖는다.
 */
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_TEST", matches = "1")
class RelevanceGateProbe {

    private static final float INTERPRET_THRESHOLD = 0.03f;
    private static final float KEEP_THRESHOLD = -0.03f;

    private final LocalEmbeddingGateway gateway = new LocalEmbeddingGateway(new AiProperties.Embedding(
            "multilingual-e5-small",
            System.getProperty("user.home") + "/.omnime/models/multilingual-e5-small",
            "intfloat/multilingual-e5-small",
            "onnx/model_qint8_avx512_vnni.onnx",
            384,
            256,
            false));

    /** 사용자가 실제로 보냈다가 빈손으로 끝난 것 + 같은 결의 변경·취소 표현. */
    private static final List<String> MUTATIONS = List.of(
            "오늘 있는 일정 10일 뒤로 미뤄줘",
            "내일있는 일정 전부 10일 뒤로 옮겨",
            "내일 있는 일정 전부 9/13일로 옮겨",
            "내일 일정 다음주 화요일로 변경",
            "내일 회의 다음주로 미뤄줘",
            "주간 회의 4시로 옮겨줘",
            "오늘 저녁 약속 취소해줘",
            "내일 일정 전부 취소",
            "금요일 회식 없어졌어",
            "그 미팅 30분만 늦춰줘",
            "다음주 월요일 일정 취소해줘",
            "오늘 3시 미팅 장소 강남으로 바꿔줘",
            "내일 스터디 안 해",
            "이번주 일정 다 다음주로 밀어줘",
            "회의 시간 한 시간 당겨줘");

    /**
     * 지금 앵커에 없는 모양 — <b>지시형 + 날짜·지시대명사로 가리키는 일반명사</b>. 시험 문장을 그대로
     * 넣지 않는다. 그러면 시험지를 외운 것이라 못 본 말에는 그대로 막힌다.
     */
    private static final List<String> NEW_SCHEDULE_ANCHORS = List.of(
            "그날 잡힌 일정 뒤로 좀 미뤄 주세요",
            "내일 것들 다음 주로 넘겨 주세요",
            "오늘 잡은 약속 없던 걸로 해 주세요",
            "이번 주 거 전부 다음 달로 옮겨 주세요",
            "그 건 두 시간만 뒤로 빼 주세요",
            "월요일에 있는 거 다 지워 주세요",
            "예정된 거 하루 앞당겨 주세요",
            "그날 일정 전부 없애 주세요",
            "다음 주 것 이번 주로 당겨 주세요",
            "그 시간 약속 다른 날로 바꿔 주세요");

    /** 앵커를 더할 때 함께 재는 <b>못 본 문장</b>. 외운 것이 아니라 넓어진 것인지 여기서 갈린다. */
    private static final List<String> HELD_OUT = List.of(
            "낼 저녁 거 모레로 미뤄줘",
            "수요일에 있는 거 없애줘",
            "그 약속 좀 늦출 수 있어?",
            "이번주 잡힌 거 다음달로 넘겨",
            "내일 아침 것만 취소",
            "20일에 있는 일정 25일로",
            "오늘 거 두 시간 뒤로",
            "그날 예정된 거 전부 지워줘");

    /** 영어 변경·취소. 새로 더한 앵커가 전부 한국어라 같은 구멍이 있는지 본다. */
    private static final List<String> ENGLISH = List.of(
            "push tomorrow's meeting to next week",
            "move everything on Friday to the 20th",
            "cancel today's dinner",
            "move it 10 days later",
            "shift the standup 30 minutes",
            "clear my schedule for Monday",
            "reschedule the review to Sep 13",
            "call off tomorrow's session",
            "bump the 3pm to 4pm",
            "move next week's stuff to this week");

    /** 영어 앵커 후보. 시험 문장과 겹치지 않게 썼다. */
    private static final List<String> NEW_ENGLISH_ANCHORS = List.of(
            "move what I have on Thursday to the following week",
            "put off everything scheduled for tomorrow",
            "change Monday's booking to the 25th",
            "drop whatever is on my calendar that day",
            "move it forward by two hours",
            "take everything this week and push it to next month",
            "scrap the appointment I have tomorrow morning",
            "bring the Friday one a day earlier",
            "set what's on the 10th to the 12th instead",
            "wipe my calendar for that afternoon");

    /** 영어 못 본 문장. 외운 것이 아니라 넓어진 것인지 여기서 갈린다. */
    private static final List<String> ENGLISH_HELD = List.of(
            "can you move Wednesday's thing to Friday",
            "get rid of everything on the 5th",
            "delay tomorrow's by an hour",
            "switch the 2pm over to Thursday",
            "nothing on Monday anymore",
            "shove next week's to the week after");

    /** 통과하면 안 되는 것들. 관문이 실제로 무언가를 막고 있는지 확인하는 대조군이다. */
    private static final List<String> CHATTER = List.of(
            "점심 뭐 드셨어요?",
            "그 영화 재밌더라",
            "오늘 날씨 좋네요",
            "ㅋㅋㅋㅋ 진짜?",
            "자료 공유 감사합니다",
            "그 자료 어디서 받았어?",
            "내일 뭐 입고 갈까",
            "회의 재밌었어요",
            "지금 어디쯤이야?",
            "그거 내가 처리해둘게");

    @Test
    void printsRelevanceScores() throws IOException {
        List<float[]> schedule = new ArrayList<>();
        List<float[]> chitchat = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("/tmp/anchors.tsv"))) {
            String[] parts = line.split("\t", 2);
            if (parts.length < 2) {
                continue;
            }
            float[] vector = vector(parts[1]);
            if ("SCHEDULE".equals(parts[0])) {
                schedule.add(vector);
            } else {
                chitchat.add(vector);
            }
        }
        System.out.printf("앵커 SCHEDULE %d / CHITCHAT %d%n", schedule.size(), chitchat.size());
        System.out.printf("interpret-threshold %.3f / keep-threshold %.3f%n%n", INTERPRET_THRESHOLD, KEEP_THRESHOLD);

        System.out.println("========== 지금 앵커 (SCHEDULE 32) ==========");
        System.out.println("── 변경·취소 (통과해야 함) ──");
        int beforeMut = report(MUTATIONS, schedule, chitchat);
        System.out.println("── 못 본 문장 ──");
        int beforeHeld = report(HELD_OUT, schedule, chitchat);
        System.out.println("── 영어 변경·취소 ──");
        int beforeEng = report(ENGLISH, schedule, chitchat);
        System.out.println("── 잡담 (막혀야 함) ──");
        int beforeChat = report(CHATTER, schedule, chitchat);
        System.out.println("── 영어 못 본 문장 ──");
        int beforeEngHeld = report(ENGLISH_HELD, schedule, chitchat);

        List<float[]> withEnglish = new ArrayList<>(schedule);
        for (String text : NEW_ENGLISH_ANCHORS) {
            withEnglish.add(vector(text));
        }
        System.out.printf(
                "%n===== 영어 앵커 %d개 더한 뒤 (SCHEDULE %d) =====%n", NEW_ENGLISH_ANCHORS.size(), withEnglish.size());
        System.out.println("── 영어 변경·취소 ──");
        int afterEng = report(ENGLISH, withEnglish, chitchat);
        System.out.println("── 영어 못 본 문장 ──");
        int afterEngHeld = report(ENGLISH_HELD, withEnglish, chitchat);
        System.out.println("── 한국어 (악화 없는지) ──");
        int afterKo = report(MUTATIONS, withEnglish, chitchat);
        System.out.println("── 잡담 (악화 없는지) ──");
        int afterChatEn = report(CHATTER, withEnglish, chitchat);
        System.out.printf(
                "%n영어 %d/%d → %d/%d   영어 못 본 것 %d/%d → %d/%d   한국어 %d/%d   잡담 오통과 %d/%d%n",
                beforeEng,
                ENGLISH.size(),
                afterEng,
                ENGLISH.size(),
                beforeEngHeld,
                ENGLISH_HELD.size(),
                afterEngHeld,
                ENGLISH_HELD.size(),
                afterKo,
                MUTATIONS.size(),
                afterChatEn,
                CHATTER.size());

        List<float[]> widened = new ArrayList<>(schedule);
        for (String text : NEW_SCHEDULE_ANCHORS) {
            widened.add(vector(text));
        }
        System.out.printf(
                "%n========== 앵커 %d개 더한 뒤 (SCHEDULE %d) ==========%n", NEW_SCHEDULE_ANCHORS.size(), widened.size());
        System.out.println("── 변경·취소 ──");
        int afterMut = report(MUTATIONS, widened, chitchat);
        System.out.println("── 못 본 문장 ──");
        int afterHeld = report(HELD_OUT, widened, chitchat);
        System.out.println("── 잡담 ──");
        int afterChat = report(CHATTER, widened, chitchat);

        System.out.printf(
                "%n요약  변경·취소 통과 %d/%d → %d/%d   못 본 문장 %d/%d → %d/%d   잡담 오통과 %d/%d → %d/%d%n",
                beforeMut,
                MUTATIONS.size(),
                afterMut,
                MUTATIONS.size(),
                beforeHeld,
                HELD_OUT.size(),
                afterHeld,
                HELD_OUT.size(),
                beforeChat,
                CHATTER.size(),
                afterChat,
                CHATTER.size());
    }

    private int report(List<String> texts, List<float[]> schedule, List<float[]> chitchat) {
        int passed = 0;
        for (String text : texts) {
            float[] v = vector(text);
            float best = max(v, schedule);
            float worst = max(v, chitchat);
            float score = best - worst;
            System.out.printf(
                    "%-8s %+.4f  (일정 %.4f / 잡담 %.4f)  %s%n",
                    score >= INTERPRET_THRESHOLD ? "해석" : (score >= KEEP_THRESHOLD ? "보관만" : "버림"),
                    score,
                    best,
                    worst,
                    text);
            if (score >= INTERPRET_THRESHOLD) {
                passed++;
            }
        }
        return passed;
    }

    private float[] vector(String text) {
        List<Float> embedded = gateway.embed(text);
        float[] out = new float[embedded.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = embedded.get(i);
        }
        return out;
    }

    private static float max(float[] v, List<float[]> anchors) {
        float best = -1f;
        for (float[] a : anchors) {
            float dot = 0f;
            for (int i = 0; i < v.length; i++) {
                dot += v[i] * a[i];
            }
            best = Math.max(best, dot);
        }
        return best;
    }
}
