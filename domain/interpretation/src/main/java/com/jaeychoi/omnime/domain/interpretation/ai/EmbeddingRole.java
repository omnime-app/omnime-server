package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 이 문장이 <b>찾는 쪽</b>인지 <b>찾히는 쪽</b>인지. e5 계열은 접두어를 붙여 학습됐고 어느 쪽을 붙이냐가
 * 좌표를 바꾼다.
 *
 * <p>모델 카드가 가르는 기준은 두 문장이 <b>같은 성질</b>인지다.
 *
 * <ul>
 *   <li>유사도·군집처럼 양쪽이 같은 성질인 과제 — 양쪽 모두 {@link #QUERY}. 메시지와 기준 문장을
 *       재는 선별 관문이 여기다. 같은 자로 재야 점수가 뜻을 갖는다.
 *   <li>검색처럼 짧은 질의로 문서를 찾는 과제 — 질의는 {@link #QUERY}, 찾히는 쪽은 {@link #PASSAGE}.
 *       해석이 뽑아낸 제목으로 기존 일정을 찾는 자리가 여기다.
 * </ul>
 *
 * <p>둘을 가르지 않고 하나로 두면 매칭 점수가 조용히 나빠지고, 나빠진 것을 알아챌 방법이 없다.
 */
public enum EmbeddingRole {
    QUERY("query: "),
    PASSAGE("passage: ");

    private final String prefix;

    EmbeddingRole(String prefix) {
        this.prefix = prefix;
    }

    public String prefix() {
        return prefix;
    }
}
