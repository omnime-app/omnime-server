package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 가져오기를 위해 붙여 둔 외부 캘린더 계정 하나와, 그 계정에서 가져오는 캘린더.
 *
 * <p><b>메신저 연동({@code integration_connections})과 따로 둔다.</b> 그쪽은 OAuth 토큰을 갱신하며 들고
 * 있는 자리이고 연동 수 상한·대화방·수신이 전부 그 행에 기대어 있다. 이것은 아이디와 애플리케이션
 * 비밀번호, 고른 캘린더, 마지막으로 맞춘 시각을 든다. 한 테이블에 두면 네이버 예약이 메신저 연동 수를
 * 하나 차지하고 연동 목록에 대화방 없는 줄로 뜬다.
 *
 * <p>{@code password}는 도메인 안에서만 평문이다. 저장소 경계에서 암호화된다. {@link #toString()}이
 * 그것을 싣지 않는다.
 *
 * <p>{@code otherCalendarEventCount}는 가져오지 않는 같은 계정의 다른 캘린더(네이버 "내 캘린더" 등)에 든
 * 일정 수의 합이다. 그 캘린더들까지 가져올 가치가 있는지 재는 숫자일 뿐 내용은 읽지 않는다. 세지 못했으면
 * 비어 있다.
 *
 * <p>사용자마다 제공자 하나에 계정 하나다. 네이버 예약은 한 사람이 한 계정으로 쓰고, 두 번째 연결은
 * 첫 번째를 갈아 끼우는 재연결이다.
 */
public record CalendarAccount(
        UUID id,
        UUID userId,
        String providerKey,
        String username,
        String password,
        String calendarUrl,
        String calendarName,
        CalendarAccountStatus status,
        Instant connectedAt,
        Instant lastSyncedAt,
        Integer otherCalendarEventCount) {

    public static CalendarAccount connect(
            UUID userId,
            String providerKey,
            CalendarCredentials credentials,
            RemoteCalendar calendar,
            Integer otherCalendarEventCount,
            Instant now) {
        return new CalendarAccount(
                UuidV7.generate(),
                userId,
                providerKey,
                credentials.username(),
                credentials.password(),
                calendar.url(),
                calendar.name(),
                CalendarAccountStatus.CONNECTED,
                now,
                null,
                otherCalendarEventCount);
    }

    /**
     * 같은 제공자에 다시 연결했다. id를 지킨다 — 재연결이 필요해진 계정을 사용자가 다시 이어 붙이는 경로라
     * 앱이 다른 계정으로 보면 안 된다. 마지막으로 맞춘 시각도 지킨다. 가져온 일정은 그대로 있다.
     */
    public CalendarAccount reconnectedWith(
            CalendarCredentials credentials, RemoteCalendar calendar, Integer otherCalendarEventCount, Instant now) {
        return new CalendarAccount(
                id,
                userId,
                providerKey,
                credentials.username(),
                credentials.password(),
                calendar.url(),
                calendar.name(),
                CalendarAccountStatus.CONNECTED,
                now,
                lastSyncedAt,
                otherCalendarEventCount);
    }

    /** 외부 캘린더가 자격을 거절했다. 자격은 남겨 둔다 — 무엇이 끊겼는지 보여야 한다. */
    public CalendarAccount needingReconnect() {
        return new CalendarAccount(
                id,
                userId,
                providerKey,
                username,
                password,
                calendarUrl,
                calendarName,
                CalendarAccountStatus.NEEDS_RECONNECT,
                connectedAt,
                lastSyncedAt,
                otherCalendarEventCount);
    }

    public CalendarAccount syncedAt(Instant now) {
        return new CalendarAccount(
                id,
                userId,
                providerKey,
                username,
                password,
                calendarUrl,
                calendarName,
                CalendarAccountStatus.CONNECTED,
                connectedAt,
                now,
                otherCalendarEventCount);
    }

    public CalendarCredentials credentials() {
        return new CalendarCredentials(username, password);
    }

    public ImportOrigin origin() {
        return new ImportOrigin(providerKey, calendarUrl, calendarName);
    }

    @Override
    public String toString() {
        return "CalendarAccount[id=" + id + ", providerKey=" + providerKey + ", status=" + status + "]";
    }
}
