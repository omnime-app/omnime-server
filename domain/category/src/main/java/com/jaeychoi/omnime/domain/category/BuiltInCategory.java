package com.jaeychoi.omnime.domain.category;

import lombok.RequiredArgsConstructor;

/**
 * 가입 직후 코드로 만들어지는 기본 카테고리 6개 — <b>성격마다 하나</b>. 순서가 {@link ScheduleCategory#sortOrder()}의
 * 초기값이 된다.
 *
 * <p>성격마다 하나를 두는 까닭: 처음부터 다섯 성격을 다 만나고, AI가 "민지 생일"을 기념일로, "제주 2박 3일"을 여정으로
 * 읽었을 때 곧바로 들어갈 종류가 있다(2026-09-29 결정). 전에는 회의·마감·할 일·개인 넷이라 성격이 기본·할 일 둘뿐이었다.
 * 근무는 2026-10-31에 여섯째로 더했다.
 *
 * <p>여기서 만들어진 카테고리는 사용자 소유의 평범한 카테고리다 — 이름·색을 바꿀 수 있고 지울 수도
 * 있다. {@code builtInKey}는 가입 시드가 같은 항목을 두 번 만들지 않게 하는 식별자로만 남는다.
 */
@RequiredArgsConstructor
public enum BuiltInCategory {
    SCHEDULE("일정", "#6366F2", CategoryType.PLAIN),
    TODO("할 일", "#21B273", CategoryType.TODO),
    CHALLENGE("챌린지", "#F2941A", CategoryType.CHALLENGE),
    ANNIVERSARY("기념일", "#E85999", CategoryType.ANNIVERSARY),
    TRIP("여행", "#1AA6AD", CategoryType.ITINERARY),
    /**
     * 근무. 맨 끝(여섯째)이다. 색은 앱 프리셋 슬레이트({@code CategoryColor.slate})다 — 앞의 다섯이 쓰지 않는 색 가운데 흰
     * 글씨 대비가 손대지 않고 4.5:1을 넘는 하나라(4.85:1), 달력 띠가 저장된 색 그대로 그려진다. 무채에 가까워 근무 시간대 색
     * (D·E·N)과도 다투지 않는다. 앱 {@code EventCategory.builtIns}와 지금 회원에게 넣은 마이그레이션
     * ({@code V20261031_2012__shift_category_type})에 같은 값이 적혀 있다.
     */
    SHIFT("근무", "#637387", CategoryType.SHIFT);

    private final String defaultName;
    private final String defaultColor;
    private final CategoryType defaultType;

    public String defaultName() {
        return defaultName;
    }

    public String defaultColor() {
        return defaultColor;
    }

    /**
     * 새로 가입하는 사람이 처음부터 만나는 성격.
     *
     * <p><b>이미 가입한 사람의 카테고리는 마이그레이션이 건드리지 않는다.</b> 쓰고 있던 것의 동작을 배포
     * 한 번으로 바꾸면 어제까지 없던 체크칸이 오늘 일정 다섯 건에 생긴다. 바꾸는 것은 사용자가 고르는 일이다.
     * 근무는 있던 것을 바꾸지 않고 <b>새로 하나 넣었다</b>(이름 ‘근무’가 이미 있으면 건너뜀).
     */
    public CategoryType defaultType() {
        return defaultType;
    }
}
