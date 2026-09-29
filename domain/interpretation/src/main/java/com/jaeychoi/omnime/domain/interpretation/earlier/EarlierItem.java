package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.util.UUID;

/**
 * 앞 턴 번호 표의 한 줄 — 모델이 본 {@code [n]}이 무엇을 가리키는지. <b>id만 남는다</b>(제목·시각은 없다): 끝난 요청을 되짚을 때
 * 모델이 무엇을 보고 "2번"을 골랐는지 알 수 있고, 번호를 푸는 일이 모델이 본 그 표 그대로를 쓴다.
 *
 * @param number 모델에게 보인 번호(1부터). 보기의 답은 대화에 보인 번호 그대로라 사이가 빌 수 있다
 */
public record EarlierItem(int number, EarlierItemKind kind, UUID id) {

    public EarlierItem {
        if (number < 1 || kind == null || id == null) {
            throw new IllegalArgumentException("an earlier item needs a positive number, a kind and an id");
        }
    }
}
