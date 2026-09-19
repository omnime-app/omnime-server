package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.OffsetDateTime;

/**
 * 외부 캘린더의 이벤트 하나. 가져오기에 필요한 칸만 담는다.
 *
 * <p>{@code id}는 캘린더 안에서 이벤트를 가리키는 변하지 않는 주소다(CalDAV에서는 리소스 href). UID가 아니라
 * 주소인 이유는 <b>본문을 받기 전에 대조해야 해서</b>다 — 목록은 주소와 버전만 주고, 바뀐 것만 본문을 받는다.
 * {@code version}은 "지난번에 본 그 버전인가"를 가르는 값이고 대개 etag다.
 *
 * <p>{@code timezone}은 원본이 적은 시간대다. 적지 않았으면 비어 있고, 채우는 일은 일정을 만드는 쪽이
 * 한다. {@code cancelled}는 원본이 지우지 않고 취소 표시만 남긴 이벤트다 — 가져오지 않는다.
 */
public record RemoteEvent(
        String id,
        String version,
        String title,
        String description,
        String location,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String timezone,
        boolean cancelled) {}
