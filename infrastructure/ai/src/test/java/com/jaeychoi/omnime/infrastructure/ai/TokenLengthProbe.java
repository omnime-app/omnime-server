package com.jaeychoi.omnime.infrastructure.ai;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;

/** 256토큰이 몇 글자인지 실제 토크나이저로 잰다. 판정이 아니라 측정이라 표만 찍는다. */
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_TEST", matches = "1")
class TokenLengthProbe {

    @Test
    void printsTokenBudget() throws Exception {
        var tokenizer = HuggingFaceTokenizer.newInstance(
                java.nio.file.Path.of(System.getProperty("user.home") + "/.omnime/models/multilingual-e5-small"));

        List<String> samples = List.of(
                "내일 3시 회의",
                "내일 오후 3시에 강남역 스타벅스에서 고객사 미팅 있습니다",
                "안녕하세요 이번 주 금요일 저녁 7시에 팀 회식이 있을 예정입니다 장소는 추후 공지드리겠습니다",
                "Let's meet at 3pm tomorrow",
                "Hello everyone, the quarterly review meeting has been moved to next Tuesday at 2pm in the main conference room");
        for (String s : samples) {
            int tokens = tokenizer.encode("query: " + s).getIds().length;
            System.out.printf("%3d자 → %3d토큰  (글자당 %.2f)  %s%n", s.length(), tokens, tokens / (double) s.length(), s);
        }

        // 256토큰에 몇 글자가 들어가는지 이분 탐색
        for (String unit : List.of("가나다라마바사아자차", "abcdefghij ")) {
            int lo = 1;
            int hi = 4000;
            while (lo < hi) {
                int mid = (lo + hi + 1) / 2;
                String text = unit.repeat(mid / unit.length() + 1).substring(0, mid);
                if (tokenizer.encode("query: " + text).getIds().length <= 256) {
                    lo = mid;
                } else {
                    hi = mid - 1;
                }
            }
            System.out.printf("%n256토큰 한도: %s 계열은 약 %d자까지%n", unit.startsWith("가") ? "한글" : "영문", lo);
        }
    }
}
