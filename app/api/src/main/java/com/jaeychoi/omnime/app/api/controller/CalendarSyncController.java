package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.CalendarSyncApiSpec;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.GetCalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncDisconnection;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncState;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.DisconnectCalendarSync;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.GetCalendarSyncState;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.ListSyncedSchedulePairs;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.SyncedSchedulePairs;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 기기 캘린더 동기화(아이폰)가 서버에 묻는 것들. 대응표 자체는 기기와 일정의 짝이 들고, 서버가 읽는 캘린더(네이버 예약)의
 * 대응표는 서버 안에서만 쓴다 — 기기가 대응표를 올리던 링크 API({@code /links})는 쓰는 앱이 없어 2026-10-26에 지웠다.
 *
 * <p>연동({@code /v1/integrations})과 경로를 나눈 이유는 다루는 것이 다르기 때문이다. 그쪽은 OAuth
 * 연결과 대화방이고 여기는 일정의 대응표다 — 애플 로컬 캘린더에는 연결이 아예 없다.
 *
 * <p>클래스가 붙드는 경로는 {@code /v1/calendar-sync}까지이고 리소스 이름은 메서드가 붙인다.
 *
 * <p>{@code /identity}는 "기기 캘린더에 남은 저 미러가 누구 것인가"를 가리는 서명 비밀값이다.
 *
 * <p>{@code /{providerKey}/pairs}·{@code /state}·{@code /disconnect}는 동기화를 <b>끌 때</b> 쓴다. 짝은 일정 자신이
 * 든 값이라 기기가 올린 대응표보다 빠짐이 없고, 끄기는 다른 기기가 알아차리도록 제공자마다 세대를 올린다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/calendar-sync")
public class CalendarSyncController implements CalendarSyncApiSpec {

    private final GetCalendarSyncIdentity getCalendarSyncIdentity;
    private final ListSyncedSchedulePairs listSyncedSchedulePairs;
    private final GetCalendarSyncState getCalendarSyncState;
    private final DisconnectCalendarSync disconnectCalendarSync;

    /**
     * 계정을 경로나 질의로 받지 않는다. 대상은 언제나 토큰의 주체다 — 받게 두면 남의 비밀값을 달라고
     * 할 자리가 생기고, 그 값 하나면 그 계정의 미러 표시를 전부 위조할 수 있다.
     */
    @Override
    @GetMapping("/identity")
    public CalendarSyncIdentityResponse identity(@AuthenticationPrincipal Jwt accessToken) {
        return CalendarSyncIdentityResponse.from(getCalendarSyncIdentity.get(AuthenticatedUserId.of(accessToken)));
    }

    /**
     * 끄기 전에 무엇을 지우고 무엇의 짝을 풀지 세는 목록. 소유한 일정만 든다 — 함께하는 일정의 짝은 소유자 기기의 것이다.
     * 커서는 마지막 일정 id이고 앱은 그 값을 해석하지 않는다.
     */
    @Override
    @GetMapping("/{providerKey}/pairs")
    public SyncedSchedulePairPageResponse pairs(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable String providerKey,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "500") int limit) {
        return SyncedSchedulePairPageResponse.from(
                listSyncedSchedulePairs.list(AuthenticatedUserId.of(accessToken), providerKey, cursor, limit));
    }

    /** 기기가 대조 전에 묻는 끄기 세대. 한 번도 끈 적 없으면 세대 0이다. */
    @Override
    @GetMapping("/{providerKey}/state")
    public CalendarSyncStateResponse state(@AuthenticationPrincipal Jwt accessToken, @PathVariable String providerKey) {
        return CalendarSyncStateResponse.from(
                getCalendarSyncState.get(AuthenticatedUserId.of(accessToken), providerKey));
    }

    /**
     * 동기화를 끄며 서버 쪽을 동기화 전으로 되돌린다 — 가져온 사본 지우기, 남은 짝 풀기, 링크 지우기, 세대 올리기가 한
     * 트랜잭션이다. 본문이 없거나 {@code importedScheduleIds}가 없으면 빈 목록으로 읽는다.
     */
    @Override
    @PostMapping("/{providerKey}/disconnect")
    public CalendarSyncDisconnectResponse disconnectSync(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable String providerKey,
            @Valid @RequestBody(required = false) CalendarSyncDisconnectRequest request) {
        List<UUID> importedScheduleIds = request == null ? List.of() : request.importedScheduleIdsOrEmpty();
        return CalendarSyncDisconnectResponse.from(disconnectCalendarSync.disconnect(
                AuthenticatedUserId.of(accessToken), providerKey, importedScheduleIds));
    }

    /**
     * 비밀값과 캘린더 이름의 표시만 담는다. 계정 id를 함께 내보내면 기기 캘린더에 남는 값과 대조할 수 있는 조각이 하나 더
     * 늘고, 앱은 이미 자기 계정을 안다.
     *
     * <p>{@code previousLabels}는 이 계정이 예전에 쓰던 표시다. 지금은 늘 비어 있다 — 계정 합치기·비밀값 교체가 생기면
     * 흡수된 표시를 여기에 실어, 앱이 그 캘린더의 미러를 지금 캘린더로 옮기게 한다. 앱이 먼저 이 칸을 읽게 해 두면 그때 앱을
     * 다시 내지 않아도 된다.
     */
    public record CalendarSyncIdentityResponse(String secret, String calendarLabel, List<String> previousLabels) {

        static CalendarSyncIdentityResponse from(CalendarSyncIdentity identity) {
            return new CalendarSyncIdentityResponse(identity.secret(), identity.calendarLabel(), List.of());
        }
    }

    /**
     * 끄는 기기가 옛 가져온 사본으로 가려낸 일정 id — 가져온 사본으로 적히기 전에 가져온 것들이다. 상한은
     * {@link DisconnectCalendarSync#MAX_IMPORTED_SCHEDULE_IDS}.
     */
    public record CalendarSyncDisconnectRequest(
            @Size(max = DisconnectCalendarSync.MAX_IMPORTED_SCHEDULE_IDS) List<@NotNull UUID> importedScheduleIds) {

        List<UUID> importedScheduleIdsOrEmpty() {
            return importedScheduleIds == null ? List.of() : importedScheduleIds;
        }
    }

    /**
     * {@code pairedScheduleIds}는 끄기 전에 짝지어져 있던 일정 id 전부(지운 것과 짝만 푼 것)다. 짝이 풀린 뒤라 서버에 다시 물을
     * 수 없으므로, 끈 기기는 외부 캘린더에 남은 표식이 이 계정 것인지를 이것으로 가른다.
     */
    public record CalendarSyncDisconnectResponse(
            int deleted, int deletedShared, int unpaired, long generation, List<UUID> pairedScheduleIds) {

        static CalendarSyncDisconnectResponse from(CalendarSyncDisconnection disconnection) {
            return new CalendarSyncDisconnectResponse(
                    disconnection.deleted(),
                    disconnection.deletedShared(),
                    disconnection.unpaired(),
                    disconnection.generation(),
                    disconnection.pairedScheduleIds());
        }
    }

    /** {@code disconnectedAt}은 한 번도 끈 적 없으면 null이다. */
    public record CalendarSyncStateResponse(long generation, Instant disconnectedAt) {

        static CalendarSyncStateResponse from(CalendarSyncState state) {
            return new CalendarSyncStateResponse(state.generation(), state.disconnectedAt());
        }
    }

    /** {@code nextCursor}가 비어 있으면 마지막 장이다. */
    public record SyncedSchedulePairPageResponse(List<SyncedSchedulePairResponse> items, String nextCursor) {

        static SyncedSchedulePairPageResponse from(CursorPage<SyncedSchedulePairs.Pair> page) {
            return new SyncedSchedulePairPageResponse(
                    page.content().stream()
                            .map(SyncedSchedulePairResponse::from)
                            .toList(),
                    page.nextCursor());
        }
    }

    /**
     * {@code imported}는 서버가 가져온 사본으로 적어 둔 것이다. 거짓이어도 그 칸이 생기기 전에 가져온 옛 사본일 수 있어, 앱이
     * 애플 캘린더를 보고 다시 가린다. {@code shared}는 함께하는 사람이 있는지다 — 지우면 그 사람들에게서도 사라진다.
     */
    public record SyncedSchedulePairResponse(
            UUID scheduleId, String externalEventId, boolean imported, boolean shared) {

        static SyncedSchedulePairResponse from(SyncedSchedulePairs.Pair pair) {
            return new SyncedSchedulePairResponse(
                    pair.scheduleId(), pair.externalEventId(), pair.imported(), pair.shared());
        }
    }
}
