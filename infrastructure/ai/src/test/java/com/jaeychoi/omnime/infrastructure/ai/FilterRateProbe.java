package com.jaeychoi.omnime.infrastructure.ai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 선별 관문이 실제로 몇 퍼센트를 걸러 내는지 잰다. 판정이 아니라 <b>측정</b>이다.
 *
 * <p>데이터셋은 실제 트래픽이 아니라 <b>사람이 지어낸 단톡방 하루치</b>다. 그래서 이 수치의 값어치는
 * 비율이 현실과 얼마나 닮았는지에 달려 있다 — 실제 로그가 쌓이면 그것으로 다시 재야 한다.
 */
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_TEST", matches = "1")
class FilterRateProbe {

    private static final float INTERPRET = 0.03f;

    private final LocalEmbeddingGateway gateway = new LocalEmbeddingGateway(new AiProperties.Embedding(
            "multilingual-e5-small",
            System.getProperty("user.home") + "/.omnime/models/multilingual-e5-small",
            "intfloat/multilingual-e5-small",
            "onnx/model_qint8_avx512_vnni.onnx",
            384,
            256,
            false));

    /** 일정과 관련 있는 말. 통과해야 한다. */
    private static final List<String> SCHEDULE = List.of(
            "다음 주 화요일 3시에 킥오프 미팅 잡을게요",
            "금요일 저녁 회식 어때?",
            "내일 오전 10시 스탠드업 그대로 하나요?",
            "9월 15일까지 제출이라 그 전에 한 번 봐야 할 듯",
            "회의 4시로 미뤄졌어요",
            "그날 모임 취소됐대",
            "담주 월요일 일정 좀 옮겨줘",
            "오늘 저녁 약속 없어졌어",
            "워크샵 9월 5일부터 6일까지입니다",
            "면접 일정 확정되면 캘린더로 공유드릴게요",
            "내일 점심 같이 먹을 사람?",
            "다음 달 첫째 주에 정기 점검 있습니다");

    /** 잡담. 막혀야 한다. */
    private static final List<String> CHATTER = List.of(
            "ㅋㅋㅋㅋㅋㅋ",
            "ㅇㅇ",
            "넵",
            "오키",
            "감사합니다",
            "고생하셨습니다",
            "수고하셨어요",
            "이거 봤어?",
            "링크 공유드립니다",
            "https://example.com/article/12345",
            "헐 대박",
            "그거 진짜야?",
            "아 맞다",
            "죄송해요 이제 봤어요",
            "지금 확인해볼게요",
            "네 알겠습니다",
            "점심 뭐 드셨어요?",
            "오늘 날씨 좋네요",
            "비 오네요",
            "출근길 지옥이었음",
            "커피 한 잔 하실 분",
            "그 영화 재밌더라",
            "주말에 뭐 했어요?",
            "푹 쉬세요",
            "좋은 아침입니다",
            "다들 안녕하세요",
            "저 먼저 들어가볼게요",
            "내일 봬요",
            "그 자료 어디서 받았어?",
            "메일로 보냈습니다",
            "확인했습니다",
            "반영해두겠습니다",
            "이거 어떻게 하는 거예요?",
            "저도 잘 모르겠네요",
            "찾아보고 알려드릴게요",
            "감사합니다 ㅎㅎ",
            "네네",
            "ㅇㅋ",
            "굿",
            "화이팅",
            "축하드립니다",
            "생일 축하해",
            "밥은 먹었어?",
            "지금 어디쯤이야?",
            "거의 다 왔어",
            "5분만",
            "곧 도착",
            "그거 내가 처리해둘게",
            "제가 할게요",
            "부탁드립니다",
            "넵 알겠습니다",
            "회의 재밌었어요",
            "오늘 회의 길었다",
            "발표 잘하셨어요",
            "자료 잘 봤습니다",
            "내일 뭐 입고 갈까",
            "옷 추천 좀",
            "이거 살까 말까",
            "배고프다",
            "야근각이다",
            "퇴근합니다",
            "먼저 퇴근할게요",
            "오늘도 수고",
            "월요일 싫다",
            "커피 사올 사람?",
            "탕비실에 간식 있어요",
            "누가 프린터 썼어요?",
            "에어컨 좀 줄여주세요",
            "와이파이 끊겼어요",
            "노트북 충전기 빌려주실 분",
            "회의실 예약했어요",
            "자리 비웁니다",
            "잠깐 나갔다 올게요",
            "통화 중이에요",
            "다시 전화드릴게요",
            "부재중이었네요",
            "카톡 확인 부탁드려요",
            "읽씹 아니에요",
            "죄송 이제 봤네요",
            "괜찮아요",
            "고마워요",
            "천만에요",
            "별말씀을",
            "다음에 봬요",
            "좋은 주말 보내세요",
            "잘 자요",
            "굿나잇",
            "먼저 들어갈게요",
            "고생 많으셨습니다",
            "다들 조심히 가세요");

    /**
     * 빠져 있던 <b>말투</b>를 채운다. 조치(생성·변경·취소)보다 말투가 갈랐다 — 앵커에는 공지·문어체만
     * 있었고 선언("잡을게요") · 확인("하나요?") · 모집("할 사람?") · 짧은 구어("좀 옮겨줘")가 없었다.
     * 시험 문장과 겹치지 않게 썼다.
     */
    private static final List<String> CANDIDATES = List.of(
            "제가 회의 하나 잡아 둘게요",
            "이번 주에 시간 되는 분 있나요?",
            "그 미팅 예정대로 진행하나요?",
            "저녁에 같이 갈 사람 구해요",
            "그거 좀 뒤로 빼줘",
            "그날 건 안 하는 걸로 해요",
            "I'll set up a call for next week",
            "anyone free to join on Thursday?",
            "is the sync still happening?",
            "let's put something on the calendar",
            "can you nudge that one back",
            "we're not doing that one");

    /** 못 본 일정 문장. 외운 것이 아니라 넓어졌는지 여기서 갈린다. */
    private static final List<String> HELD_OUT = List.of(
            "제가 자리 하나 만들어 둘게요",
            "토요일에 시간 괜찮으신 분?",
            "그 스터디 이번 주도 하죠?",
            "같이 점심 가실 분 계신가요?",
            "그거 하루만 뒤로",
            "이번 건은 없던 걸로",
            "I'll book a room for Tuesday",
            "who wants to join the retro?",
            "are we still on for Friday?",
            "let's get that on the books",
            "shift that one a bit",
            "we'll skip this one");

    @Test
    void printsFilterRate() throws IOException {
        List<float[]> schedule = new ArrayList<>();
        List<float[]> chitchat = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("/tmp/anchors.tsv"))) {
            String[] parts = line.split("\t", 2);
            if (parts.length < 2) {
                continue;
            }
            (parts[0].equals("SCHEDULE") ? schedule : chitchat).add(vector(parts[1]));
        }

        report("지금 앵커 " + schedule.size(), schedule, chitchat);

        List<float[]> widened = new ArrayList<>(schedule);
        for (String text : CANDIDATES) {
            widened.add(vector(text));
        }
        report("말투 " + CANDIDATES.size() + "줄 더한 뒤 " + widened.size(), widened, chitchat);
    }

    private void report(String label, List<float[]> schedule, List<float[]> chitchat) throws IOException {
        int passedSchedule = 0;
        List<String> missed = new ArrayList<>();
        for (String text : SCHEDULE) {
            if (score(text, schedule, chitchat) >= INTERPRET) {
                passedSchedule++;
            } else {
                missed.add(text);
            }
        }
        int passedHeld = 0;
        for (String text : HELD_OUT) {
            if (score(text, schedule, chitchat) >= INTERPRET) {
                passedHeld++;
            }
        }
        int passedChatter = 0;
        List<String> leaked = new ArrayList<>();
        for (String text : CHATTER) {
            if (score(text, schedule, chitchat) >= INTERPRET) {
                passedChatter++;
                leaked.add(text);
            }
        }
        int total = SCHEDULE.size() + CHATTER.size();
        int passed = passedSchedule + passedChatter;
        System.out.printf("%n===== %s =====%n", label);
        System.out.printf("LLM 호출 %d → %d건 (%.1f%% 절감)%n", total, passed, 100.0 * (total - passed) / total);
        System.out.printf(
                "  일정 %d/%d   못 본 일정 %d/%d   잡담 오통과 %d/%d%n",
                passedSchedule, SCHEDULE.size(), passedHeld, HELD_OUT.size(), passedChatter, CHATTER.size());
        for (String text : missed) {
            System.out.printf(
                    "    놓침 %+.4f (일정 %.4f / 잡담 %.4f  가장 닮은 잡담: %s)  %s%n",
                    score(text, schedule, chitchat),
                    max(vector(text), schedule),
                    max(vector(text), chitchat),
                    nearestChitchat(text),
                    text);
        }
        if (!leaked.isEmpty()) {
            System.out.println("  샌 잡담: " + leaked);
        }
    }

    /** 어느 잡담 앵커가 이 문장을 끌어내리는지. 일정 앵커를 더해도 안 되는 이유가 여기 있다. */
    private String nearestChitchat(String text) throws IOException {
        float[] v = vector(text);
        String best = "";
        float top = -1f;
        for (String line : Files.readAllLines(Path.of("/tmp/anchors.tsv"))) {
            String[] parts = line.split("\t", 2);
            if (parts.length < 2 || parts[0].equals("SCHEDULE")) {
                continue;
            }
            float dot = 0f;
            float[] a = vector(parts[1]);
            for (int i = 0; i < v.length; i++) {
                dot += v[i] * a[i];
            }
            if (dot > top) {
                top = dot;
                best = parts[1];
            }
        }
        return best;
    }

    private float score(String text, List<float[]> schedule, List<float[]> chitchat) {
        float[] v = vector(text);
        return max(v, schedule) - max(v, chitchat);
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
