package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 메시지 하나를 두고 낸 점수와 그 위에서 갈리는 두 판정.
 *
 * <p>{@code score}는 일정 앵커와의 최대 유사도에서 잡담 앵커와의 최대 유사도를 뺀 값이다.
 *
 * <p><b>관문이 둘인 이유는 묻는 것이 다르기 때문이다.</b> 수신 시점의 물음은 "이걸 남길 값어치가
 * 있나"이고, 해석 직전의 물음은 "정말 일정 얘기인가"다. 앞의 것은 아주 낮게 잡아 명백한 잡담만
 * 쳐내고, 뒤의 것이 실제 판정을 한다 — 하나로 합치면 남길지 말지를 해석 기준으로 정하게 되어
 * 애매한 메시지가 저장도 되기 전에 사라진다.
 */
public record RelevanceVerdict(boolean worthKeeping, boolean worthInterpreting, float score) {

    /**
     * 판정할 수 없을 때. <b>둘 다 통과시킨다.</b> 이 관문은 비용을 줄이는 장치이지 정확성을 지키는
     * 장치가 아니다 — 막는 쪽으로 기울면 판정기가 잠깐 흔들릴 때마다 사용자의 일정이 사라진다.
     */
    static RelevanceVerdict undecidable() {
        return new RelevanceVerdict(true, true, Float.NaN);
    }
}
