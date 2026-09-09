package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 이 일정이 외부 캘린더의 어느 이벤트와 같은 것인지. 애플·구글 캘린더 동기화가 쓴다.
 *
 * <p><b>{@link ScheduleOrigin}과 성격이 정반대라 따로 둔다.</b> 그쪽은 출처(provenance)이고 서버만
 * 채운다 — 요청 본문으로 받으면 위조할 수 있기 때문이다. 이쪽은 동일성(identity)이고 <b>클라이언트만
 * 알 수 있다.</b> 기기의 캘린더가 발급한 식별자를 서버가 알아낼 방법이 없다. 그래서 이 값은 요청으로
 * 받는다.
 *
 * <p>한 칸에 몰아넣지 않는 이유도 같다. {@code source_platform}은 "카카오톡 대화에서 왔다"를 담고
 * 있어, 거기에 "애플 캘린더의 이 이벤트다"를 함께 실으면 두 뜻이 한 칸에서 섞인다.
 *
 * <p>이 값이 있는 일정은 <b>사용자마다 하나뿐이다.</b> 유니크 인덱스가 그것을 지킨다. 짝을 기억하는
 * 곳이 기기의 링크 저장소 하나뿐이면 그것을 잃는 순간(재설치·기기 교체) 같은 일정이 양쪽에서 다시
 * 만들어지는데, 일정 자신이 짝을 들고 있으면 링크는 없어져도 복구되는 캐시가 된다.
 */
public record ExternalCalendarLink(String provider, String eventId) {

    private static final ExternalCalendarLink NONE = new ExternalCalendarLink(null, null);

    /** 한쪽만 있는 짝은 짝이 아니다. 제공자만 남으면 어느 이벤트인지 모르고, 그 반대도 마찬가지다. */
    public ExternalCalendarLink {
        if (provider == null || provider.isBlank() || eventId == null || eventId.isBlank()) {
            provider = null;
            eventId = null;
        }
    }

    public static ExternalCalendarLink none() {
        return NONE;
    }

    public boolean isPresent() {
        return provider != null;
    }
}
