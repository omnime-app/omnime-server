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
 *
 * <p>{@code imported}는 <b>짝의 방향</b>이다. 참이면 이 일정이 외부 캘린더의 원본을 가져온 사본이고, 거짓이면 우리
 * 일정을 외부로 내보낸 짝(또는 방향을 모르는 옛 짝)이다. 동기화를 끌 때 가져온 사본만 지우고 우리 원본은 짝만 풀어야
 * 하는데, 짝 두 칸만으로는 둘이 서버에서 똑같아 가를 수 없다. 방향은 서버가 정한다 — 앱은 가져올 때만 만들기 요청에
 * 짝을 싣고, 내보낸 짝은 나중에 수정으로 붙이기 때문이다({@link Schedule#create}).
 */
public record ExternalCalendarLink(String provider, String eventId, boolean imported) {

    private static final ExternalCalendarLink NONE = new ExternalCalendarLink(null, null, false);

    /** 한쪽만 있는 짝은 짝이 아니다. 제공자만 남으면 어느 이벤트인지 모르고, 그 반대도 마찬가지다. */
    public ExternalCalendarLink {
        if (provider == null || provider.isBlank() || eventId == null || eventId.isBlank()) {
            provider = null;
            eventId = null;
            imported = false;
        }
    }

    /** 요청으로 받은 짝. 방향은 요청이 정하지 않는다 — 서버가 어느 경로로 붙었는지를 보고 정한다. */
    public ExternalCalendarLink(String provider, String eventId) {
        this(provider, eventId, false);
    }

    public static ExternalCalendarLink none() {
        return NONE;
    }

    public boolean isPresent() {
        return provider != null;
    }

    /** 같은 짝에 방향만 바꾼 것. 빈 짝은 방향이 없어 그대로다. */
    public ExternalCalendarLink withImported(boolean imported) {
        return new ExternalCalendarLink(provider, eventId, imported);
    }

    /** 같은 외부 이벤트를 가리키는가. 방향은 보지 않는다 — 같은 이벤트면 어느 쪽으로 붙었든 같은 일정이다. */
    public boolean sameEventAs(ExternalCalendarLink other) {
        return isPresent() && provider.equals(other.provider()) && eventId.equals(other.eventId());
    }
}
