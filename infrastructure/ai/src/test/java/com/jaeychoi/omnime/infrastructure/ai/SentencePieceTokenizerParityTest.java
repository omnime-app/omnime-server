package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;

/**
 * 새 토크나이저(SentencePiece)가 <b>예전 토크나이저(tokenizer.json)와 같은 번호</b>를 내는지 견준다. 같으면 꼬리표도
 * 같다 — 저장된 꼬리표를 다시 뜨지 않아도 되는 근거가 이것이다.
 *
 * <p>모델 저장소의 두 파일(17MB·5MB)을 받아야 해서 기본으로는 돌지 않는다. {@code EMBEDDING_MODEL_TEST=1}을 주면 돈다.
 * {@code EMBEDDING_PARITY_CORPUS}에 한 줄 하나짜리 파일을 주면 그 문장들도 견준다.
 *
 * <p><b>동점은 허용한다.</b> 같은 글자가 이어진 곳("ㅎㅎㅎㅎㅎ")은 점수가 똑같은 자르기가 여럿이고, 두 구현이 동점을 다르게
 * 깬다 — 같은 조각을 다른 순서로 고른다. 저장소의 한국어 문장 18,482개(×접두어 둘)에서 다른 것은 이것 4건뿐이었고
 * 꼬리표 유사도는 0.995 이상이었다(2026-10-23). 그 밖의 차이는 허용하지 않는다.
 *
 * <p>같지 않은 것이 하나 더 있다 — 자모로 풀어 쓴 한글(NFD). 예전 것은 자모 그대로 잘랐고 새 것은 음절로 다시 붙인다.
 * 새 쪽이 바르다({@link SentencePieceTokenizer}). 여기서는 견주지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_TEST", matches = "1")
class SentencePieceTokenizerParityTest {

    private static final Path DIRECTORY =
            Path.of(System.getProperty("user.home"), ".omnime", "models", "multilingual-e5-small");
    private static final String REPOSITORY = "intfloat/multilingual-e5-small";
    private static final int MAX_TOKENS = 256;

    private static HuggingFaceTokenizer before;
    private static SentencePieceTokenizer after;

    @BeforeAll
    static void load() throws IOException {
        Path json = EmbeddingModelFiles.ensure(DIRECTORY, REPOSITORY, "tokenizer.json", "tokenizer.json");
        Path model = EmbeddingModelFiles.ensure(
                DIRECTORY,
                REPOSITORY,
                LocalEmbeddingGateway.SENTENCE_PIECE_FILE,
                LocalEmbeddingGateway.SENTENCE_PIECE_FILE);
        // 운영이 쓰던 그대로의 설정이다.
        before = HuggingFaceTokenizer.newInstance(
                json, Map.of("padding", "true", "truncation", "true", "maxLength", String.valueOf(MAX_TOKENS)));
        after = new SentencePieceTokenizer(model, MAX_TOKENS);
    }

    @AfterAll
    static void close() {
        before.close();
        after.close();
    }

    @Test
    void producesTheSameIdsForScheduleAndChatSentences() throws IOException {
        assertSameIds(sentences());
    }

    /** 앞뒤 공백·줄바꿈·탭·전각·보이지 않는 문자·이모지·주소·다른 문자 — 예전 것과 갈리기 쉬운 자리. */
    @Test
    void producesTheSameIdsForTrickyWhitespaceAndScripts() throws IOException {
        List<UnaryOperator<String>> variants = List.of(
                s -> s + " ",
                s -> s + "   ",
                s -> s + "\n",
                s -> s + " \n ",
                s -> s + "\t",
                s -> s + "　",
                s -> s + " ",
                s -> s + "​",
                s -> " " + s,
                s -> s.replace(" ", "  "),
                s -> s.replace(" ", "\n"),
                s -> s.replace(" ", "\t"),
                s -> s.replace(" ", "　"),
                s -> s + " 🎂✈️",
                s -> s.replace("3", "３"),
                s -> s + " 会議",
                s -> s + " 준비물: 보험증\n- 주차 2시간");
        List<String> texts = new ArrayList<>();
        for (String sentence : sentences().subList(0, 12)) {
            for (UnaryOperator<String> variant : variants) {
                texts.add(variant.apply(sentence));
            }
        }

        assertSameIds(texts);
    }

    /** 256개에서 자른다. 자른 자리까지 같아야 한다. */
    @Test
    void truncatesAtTheSameToken() {
        assertSameIds(List.of("치과 정기검진 ".repeat(200), "a ".repeat(400)));
    }

    private static void assertSameIds(List<String> texts) {
        List<String> differing = new ArrayList<>();
        for (String text : texts) {
            for (String prefix : List.of("passage: ", "query: ")) {
                String input = prefix + text;
                long[] expected = before.encode(input).getIds();
                long[] actual = after.encode(input);
                if (!Arrays.equals(expected, actual) && !sameTie(expected, actual)) {
                    differing.add(input);
                }
            }
        }
        assertThat(differing).as("다른 번호를 낸 입력").isEmpty();
    }

    @Test
    void breaksTiesDifferentlyButPicksTheSamePieces() {
        long[] expected = before.encode("passage: ㅎㅎㅎㅎㅎ").getIds();
        long[] actual = after.encode("passage: ㅎㅎㅎㅎㅎ");

        assertThat(actual).isNotEqualTo(expected);
        assertThat(sameTie(expected, actual)).isTrue();
    }

    /** 같은 조각을 같은 수만큼 골랐다 — 차례만 다르다. */
    private static boolean sameTie(long[] expected, long[] actual) {
        if (expected.length != actual.length) {
            return false;
        }
        long[] left = expected.clone();
        long[] right = actual.clone();
        Arrays.sort(left);
        Arrays.sort(right);
        return Arrays.equals(left, right);
    }

    private static List<String> sentences() throws IOException {
        List<String> sentences = new ArrayList<>();
        try (InputStream in =
                SentencePieceTokenizerParityTest.class.getResourceAsStream("/embedding/tokenizer-parity.txt")) {
            new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .forEach(sentences::add);
        }
        String extra = System.getenv("EMBEDDING_PARITY_CORPUS");
        if (extra != null && !extra.isBlank()) {
            sentences.addAll(Files.readAllLines(Path.of(extra), StandardCharsets.UTF_8));
        }
        return sentences;
    }
}
