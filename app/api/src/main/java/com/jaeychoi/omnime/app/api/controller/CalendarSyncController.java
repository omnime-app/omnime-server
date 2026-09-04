package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.CalendarSyncApiSpec;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkDraft;
import com.jaeychoi.omnime.domain.integration.calendar.DeleteCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.calendar.GetCalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.ListCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.calendar.UpsertCalendarSyncLinks;

import lombok.RequiredArgsConstructor;

/**
 * 외부 캘린더의 일정과 우리 일정의 대응표. 앱은 (1) 목록을 받고 (2) 외부 캘린더와 우리 일정을 대조해
 * 없는 것을 채우고 (3) 바뀐 링크를 올린다. 세 단계가 각각 이 컨트롤러의 세 엔드포인트다.
 *
 * <p>연동({@code /v1/integrations})과 경로를 나눈 이유는 다루는 것이 다르기 때문이다. 그쪽은 OAuth
 * 연결과 대화방이고 여기는 일정의 대응표다 — 애플 로컬 캘린더에는 연결이 아예 없다.
 *
 * <p>클래스가 붙드는 경로는 {@code /v1/calendar-sync}까지이고 리소스 이름은 메서드가 붙인다. 동기화가
 * 다루는 것이 대응표 하나가 아니어서, 클래스 경로에 {@code /links}를 박아 두면 같은 관심사의 다음
 * 리소스가 컨트롤러를 하나 더 만들어야만 들어온다.
 *
 * <p>{@code /identity}가 그 두 번째 리소스다. 대응표는 "어느 외부 일정이 어느 우리 일정인가"이고,
 * 식별자는 "기기 캘린더에 남은 저 미러가 누구 것인가"다. 둘 다 같은 동기화 한 번이 쓴다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/calendar-sync")
public class CalendarSyncController implements CalendarSyncApiSpec {

    private final GetCalendarSyncIdentity getCalendarSyncIdentity;
    private final ListCalendarSyncLinks listCalendarSyncLinks;
    private final UpsertCalendarSyncLinks upsertCalendarSyncLinks;
    private final DeleteCalendarSyncLinks deleteCalendarSyncLinks;

    /**
     * 계정을 경로나 질의로 받지 않는다. 대상은 언제나 토큰의 주체다 — 받게 두면 남의 비밀값을 달라고
     * 할 자리가 생기고, 그 값 하나면 그 계정의 미러 표시를 전부 위조할 수 있다.
     */
    @Override
    @GetMapping("/identity")
    public CalendarSyncIdentityResponse identity(@AuthenticationPrincipal Jwt accessToken) {
        return CalendarSyncIdentityResponse.from(getCalendarSyncIdentity.get(AuthenticatedUserId.of(accessToken)));
    }

    @Override
    @GetMapping("/links")
    public List<CalendarSyncLinkResponse> links(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam String providerKey) {
        return listCalendarSyncLinks.list(AuthenticatedUserId.of(accessToken), providerKey).stream()
                .map(CalendarSyncLinkResponse::from)
                .toList();
    }

    /**
     * 부분 갱신이다. 받은 목록에 없는 링크는 지우지 않는다 — 대조가 창(지금은 3개월) 안에서만
     * 일어나므로 없다는 것이 지워졌다는 뜻이 아니다.
     */
    @Override
    @PutMapping("/links")
    public List<CalendarSyncLinkResponse> upsert(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody CalendarSyncLinkUpsertRequest request) {
        return upsertCalendarSyncLinks
                .upsert(AuthenticatedUserId.of(accessToken), request.providerKey(), request.toDrafts())
                .stream()
                .map(CalendarSyncLinkResponse::from)
                .toList();
    }

    /**
     * id를 묶음으로 받는다. 지울 링크는 올릴 링크와 같은 대조 한 번에서 함께 나오므로 요청도 하나여야
     * 하고, 하나씩 지우면 그 수만큼 왕복이 든다.
     *
     * <p>본문이 아니라 질의 문자열인 이유는 DELETE 본문을 중간 경로가 실어 나른다는 보장이 없어서다.
     * 대신 URL 길이에 걸리므로 한 번에 보낼 수 있는 수가 올리기보다 적다.
     */
    @Override
    @DeleteMapping("/links")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt accessToken, @RequestParam List<UUID> ids) {
        deleteCalendarSyncLinks.delete(AuthenticatedUserId.of(accessToken), ids);
        return ResponseEntity.noContent().build();
    }

    /**
     * 제공자 키를 링크마다가 아니라 요청 하나에 둔다. 대조는 제공자 단위이고, 링크마다 받으면 한
     * 요청에 두 제공자가 섞일 수 있어 무엇을 확인하고 무엇을 저장했는지가 흐려진다.
     */
    public record CalendarSyncLinkUpsertRequest(
            @NotBlank String providerKey, @NotNull List<@Valid @NotNull LinkRequest> links) {

        List<CalendarSyncLinkDraft> toDrafts() {
            return links.stream().map(LinkRequest::toDraft).toList();
        }
    }

    /**
     * {@code connectionId}·{@code externalCalendarId}·{@code remoteUpdatedAt}은 비어 있어도 된다.
     * 각각 OAuth 연결이 없는 제공자(애플 로컬), 캘린더 구분이 없는 제공자, 원격 수정 시각을 주지 않는
     * 제공자를 위해서다.
     *
     * <p>{@code remoteVersion}에는 제공자가 주는 변경 표시를 그대로 넣는다. 애플 로컬 캘린더처럼
     * 아무것도 주지 않는 제공자에서는 앱이 뜬 내용 해시가 그 자리에 들어간다 — 서버는 그것이 해시인지
     * etag인지 알 필요가 없고, 지난번 값과 같은지만 본다.
     *
     * <p>길이 상한은 컬럼 폭({@code VARCHAR(255)})과 같다. 없으면 긴 값이 검증을 지나 DB에서 거절되고,
     * 클라이언트는 "고칠 수 있는 값"을 "상태 충돌"로 받는다.
     */
    public record LinkRequest(
            UUID connectionId,
            @Size(max = 255) String externalCalendarId,
            @NotBlank @Size(max = 255) String externalEventId,
            @NotNull UUID scheduleId,
            @NotBlank @Size(max = 255) String remoteVersion,
            Instant remoteUpdatedAt) {

        CalendarSyncLinkDraft toDraft() {
            return new CalendarSyncLinkDraft(
                    connectionId, externalCalendarId, externalEventId, scheduleId, remoteVersion, remoteUpdatedAt);
        }
    }

    /**
     * 비밀값만 담는다. 계정 id를 함께 내보내면 기기 캘린더에 남는 값과 대조할 수 있는 조각이 하나 더
     * 늘고, 앱은 이미 자기 계정을 안다.
     */
    public record CalendarSyncIdentityResponse(String secret) {

        static CalendarSyncIdentityResponse from(CalendarSyncIdentity identity) {
            return new CalendarSyncIdentityResponse(identity.secret());
        }
    }

    /** {@code lastSyncedAt}은 서버가 찍는다. 기기 시각을 그대로 받으면 시계가 틀어진 기기가 그것을 민다. */
    public record CalendarSyncLinkResponse(
            UUID id,
            String providerKey,
            UUID connectionId,
            String externalCalendarId,
            String externalEventId,
            UUID scheduleId,
            String remoteVersion,
            Instant remoteUpdatedAt,
            Instant lastSyncedAt) {

        static CalendarSyncLinkResponse from(CalendarSyncLink link) {
            return new CalendarSyncLinkResponse(
                    link.id(),
                    link.providerKey(),
                    link.connectionId(),
                    link.externalCalendarId(),
                    link.externalEventId(),
                    link.scheduleId(),
                    link.remoteVersion(),
                    link.remoteUpdatedAt(),
                    link.lastSyncedAt());
        }
    }
}
