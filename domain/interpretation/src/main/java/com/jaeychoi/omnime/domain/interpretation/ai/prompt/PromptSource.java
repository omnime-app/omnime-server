package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

/**
 * 지금 쓸 지시문 목록. 해석 한 번은 처음에 한 번 물어 그 목록 하나로 글과 판 이름을 함께 읽는다 — 도중에 판이 바뀌어도 글과 기록이 어긋나지
 * 않게.
 */
@FunctionalInterface
public interface PromptSource {

    PromptCatalog current();

    /** 서버에 실린 목록 그대로. DB를 모르는 자리(시험)가 쓴다. */
    static PromptSource bundled() {
        return PromptCatalog::bundled;
    }
}
