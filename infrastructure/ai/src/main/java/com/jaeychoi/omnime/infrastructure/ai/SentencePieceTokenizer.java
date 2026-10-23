package com.jaeychoi.omnime.infrastructure.ai;

import java.io.IOException;
import java.nio.file.Path;

import ai.djl.sentencepiece.SpProcessor;
import ai.djl.sentencepiece.SpTokenizer;

/**
 * 문장을 모델이 받는 조각 번호로 바꾼다 — 이 모델(XLM-R 사전)의 원래 형식인 SentencePiece 파일로.
 *
 * <p><b>왜 {@code tokenizer.json}이 아닌가.</b> 같은 25만 조각 사전인데 메모리에 올리면 {@code tokenizer.json}은
 * +383MB, SentencePiece는 +67MB였다(2026-10-23 실측, 기획 deploy-stall-embedding). 앱 VM은 램 2GB에 스왑을 늘 쓰고
 * 있어 그 차이가 배포 직후 멈춤의 몫이다.
 *
 * <p><b>예전과 같은 번호를 낸다.</b> 저장해 둔 꼬리표(의미 벡터)가 예전 토크나이저로 뜬 것이라, 번호가 달라지면 같은
 * 일정이 다른 좌표가 된다. 그래서 예전 것이 하던 일을 그대로 한다 — 시험이 둘을 나란히 견준다
 * ({@code SentencePieceTokenizerParityTest}).
 *
 * <ul>
 *   <li>번호 체계: SentencePiece의 번호에 1을 더한다(XLM-R은 앞자리에 {@code <s> <pad> </s> <unk>}을 둔다). 모르는
 *       조각(SentencePiece 0)은 {@code <unk>}(3)이다.
 *   <li>앞뒤에 {@code <s>}(0)와 {@code </s>}(2)를 붙이고, 그것까지 쳐서 {@code maxTokens}개에서 자른다.
 *   <li><b>끝이 공백이면 {@code ▁} 조각을 하나 더 붙인다.</b> SentencePiece는 끝 공백을 버리고 예전 것은 남겼다 —
 *       저장소 문장 13,416건에서 다른 것은 이것뿐이었다.
 * </ul>
 *
 * <p>같은 글자가 이어진 곳("ㅎㅎㅎㅎㅎ")은 점수가 똑같은 자르기가 여럿이라 두 구현이 동점을 다르게 깬다 — 같은 조각을 다른
 * 순서로 고른다. 저장소 문장 36,964건 중 4건, 꼬리표 유사도 0.995 이상이라 다시 뜨지 않는다.
 *
 * <p>자모로 풀어 쓴 한글(NFD)만은 같지 않다. 예전 것은 자모 그대로 잘라 뜻을 거의 잃었고, SentencePiece는 음절로
 * 다시 붙여 바르게 읽는다. 아이폰 키보드 입력은 이 모양이 아니다.
 */
final class SentencePieceTokenizer implements AutoCloseable {

    static final long START = 0;
    static final long PAD = 1;
    static final long END = 2;
    static final long UNKNOWN = 3;

    private final SpTokenizer tokenizer;
    private final SpProcessor processor;
    private final int maxTokens;
    /** 공백 조각 {@code ▁}의 번호(XLM-R 체계). */
    private final long space;

    SentencePieceTokenizer(Path model, int maxTokens) throws IOException {
        if (maxTokens < 3) {
            throw new IllegalArgumentException("maxTokens must leave room for a piece: " + maxTokens);
        }
        this.tokenizer = new SpTokenizer(model);
        this.processor = tokenizer.getProcessor();
        this.maxTokens = maxTokens;
        this.space = shifted(processor.getId("▁"));
    }

    long[] encode(String text) {
        int[] pieces = processor.encode(text);
        int wanted = pieces.length + (endsWithSpace(text) ? 1 : 0);
        int kept = Math.min(wanted, maxTokens - 2);
        long[] ids = new long[kept + 2];
        ids[0] = START;
        for (int i = 0; i < kept; i++) {
            ids[i + 1] = i < pieces.length ? shifted(pieces[i]) : space;
        }
        ids[kept + 1] = END;
        return ids;
    }

    private static long shifted(int piece) {
        return piece == 0 ? UNKNOWN : piece + 1L;
    }

    /**
     * 예전 토크나이저가 끝에 {@code ▁}를 남기던 글자들. 공백류 전부와, 보이지 않는 공백(U+200B)도 그렇게 다뤘다.
     */
    private static boolean endsWithSpace(String text) {
        if (text.isEmpty()) {
            return false;
        }
        char last = text.charAt(text.length() - 1);
        return Character.isWhitespace(last) || Character.isSpaceChar(last) || last == '​';
    }

    @Override
    public void close() {
        tokenizer.close();
    }
}
