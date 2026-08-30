package com.jaeychoi.omnime.domain.integration.calendar;

import java.time.Instant;
import java.util.UUID;

/**
 * 앱이 한 번의 대조 끝에 올리는 링크 하나. 저장된 {@link CalendarSyncLink}와 나뉘는 것은 id와
 * {@code lastSyncedAt} 때문이다 — 둘 다 서버가 정하고 클라이언트가 보낼 값이 아니다.
 *
 * <p>{@code connectionId}·{@code externalCalendarId}·{@code remoteUpdatedAt}은 비어 있을 수 있다.
 * 각각 OAuth 연결이 없는 제공자, 캘린더 구분이 없는 제공자, 원격 수정 시각을 주지 않는 제공자를
 * 위해서다. 없는 값을 지어 넣지 않는다.
 */
public record CalendarSyncLinkDraft(
        UUID connectionId,
        String externalCalendarId,
        String externalEventId,
        UUID scheduleId,
        String remoteVersion,
        Instant remoteUpdatedAt) {}
