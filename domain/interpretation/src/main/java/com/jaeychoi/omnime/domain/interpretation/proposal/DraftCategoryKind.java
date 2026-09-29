package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Locale;

/**
 * AI가 읽어낸 일정의 <b>성격</b>. 확정 쪽의 {@code CategoryType}과 값이 같지만 별도 타입이다 —
 * {@code domain:interpretation}은 {@code domain:category}를 알지 못하고, 둘 사이의 변환은
 * {@code app:api}가 한다. {@link DraftRecurrence}와 같은 선이다.
 *
 * <p><b>이 값은 카테고리가 아니라 성격이다.</b> 모델에게 사용자의 카테고리 목록을 보여 주고 고르게 하는
 * 길도 있었지만, 그러면 지시문 접두어가 사람마다 달라져 프롬프트 캐싱을 통째로 못 탄다. 낱말 다섯 개는
 * 고정이라 캐시에 들어가고, 그 다섯 중 하나를 사용자의 카테고리로 옮기는 일은 <b>목록을 실제로 들고
 * 있는 서버</b>가 한다.
 *
 * <p>모르는 값은 {@link #PLAIN}이다. 성격을 잘못 읽으면 추천이 빗나갈 뿐이고, 추천은 사용자가 수락하기
 * 전에 눈으로 본다. 해석 전체를 실패시킬 만한 일이 아니다.
 */
public enum DraftCategoryKind {
    /** 머무는 시간. 특별할 것이 없다는 뜻도 겸한다 — 서버는 이 성격의 종류가 하나뿐일 때만 그것을 추천한다. */
    PLAIN,
    /** 해낼 것. 마감 하나를 쓰고 체크가 붙는다. 입력이 이미 조각을 말하면 하위 작업으로 나눈다. */
    TODO,
    /** 되풀이해서 해내는 것. 회차마다 체크하고 연속을 센다. */
    CHALLENGE,
    /** 해마다 오는 것. 해낼 것이 아니라 체크가 없고, 며칠 남았는지를 센다. */
    ANNIVERSARY,
    /** 하루 이상 이어지는 나들이·여행. 종일이고 되풀이하지 않는다. 입력이 곳을 말하면 코스({@link DraftCourse})를 함께 든다. */
    ITINERARY;

    public static DraftCategoryKind of(String value) {
        if (value == null) {
            return PLAIN;
        }
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        for (DraftCategoryKind candidate : values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        return PLAIN;
    }
}
