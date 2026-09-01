package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 메시지 하나를 두고 낸 점수와 그 위에서 갈리는 판정.
 *
 * <p>{@code score}는 일정 앵커와의 최대 유사도에서 잡담 앵커와의 최대 유사도를 뺀 값이다.
 *
 * <p><b>관문은 하나다.</b> 한때 수신 시점의 "남길 값어치가 있나"와 해석 직전의 "정말 일정 얘기인가"를
 * 나눠 물었지만, 낮은 문턱이 사 주는 것이 아무것도 없었다 — 그 밴드에 걸린 메시지를 다시 읽는 코드가
 * 저장소에 없었기 때문이다. 값어치를 내지 않는 저장 밴드는 남의 대화를 쌓아 두는 일일 뿐이라 없앴다.
 */
public record RelevanceVerdict(boolean worthInterpreting, float score) {

    /**
     * 판정할 수 없을 때. <b>통과시킨다.</b> 이 관문은 비용을 줄이는 장치이지 정확성을 지키는 장치가
     * 아니다 — 막는 쪽으로 기울면 판정기가 잠깐 흔들릴 때마다 사용자의 일정이 사라진다.
     */
    static RelevanceVerdict undecidable() {
        return new RelevanceVerdict(true, Float.NaN);
    }
}
