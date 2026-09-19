package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.CalendarImportApiSpec;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.ConnectCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.DisconnectCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.GetCalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.SyncCalendarAccount;

import lombok.RequiredArgsConstructor;

/**
 * 서버가 외부 캘린더에서 한 방향으로 가져오는 계정(지금은 네이버 예약). 설정 › 동기화 설정의 "가져오기만"
 * 묶음이 이것을 부른다.
 *
 * <p>대응표({@code /v1/calendar-sync/links})와 나눈 이유는 읽는 쪽이 다르기 때문이다. 대응표는 기기가 애플
 * 캘린더를 읽어 맞추는 자리이고, 여기는 서버가 읽는 계정을 붙이고 떼는 자리다. 대응표에 네이버 예약 링크가
 * 보이기는 하지만 그것을 맞추는 것은 서버다.
 *
 * <p>한 사람이 한 제공자에 계정 하나라 경로가 제공자 키로 끝난다. 다시 붙이면 같은 자원을 갈아 끼운다(PUT).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/calendar-sync/accounts")
public class CalendarImportController implements CalendarImportApiSpec {

    private final GetCalendarAccount getCalendarAccount;
    private final ConnectCalendarAccount connectCalendarAccount;
    private final SyncCalendarAccount syncCalendarAccount;
    private final DisconnectCalendarAccount disconnectCalendarAccount;

    @Override
    @GetMapping("/{providerKey}")
    public CalendarAccountResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable String providerKey) {
        return CalendarAccountResponse.from(getCalendarAccount.get(AuthenticatedUserId.of(accessToken), providerKey));
    }

    /**
     * 자격을 확인하고 곧바로 한 번 가져온 뒤 돌려준다. 첫 가져오기가 네이버에 닿지 못해도 연결은 성공이다 —
     * 그때 {@code lastSyncedAt}이 비어 있다.
     */
    @Override
    @PutMapping("/{providerKey}")
    public CalendarAccountResponse connect(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable String providerKey,
            @Valid @RequestBody ConnectRequest request) {
        CalendarAccount account = connectCalendarAccount.connect(
                AuthenticatedUserId.of(accessToken),
                providerKey,
                new CalendarCredentials(request.username(), request.password()));
        return CalendarAccountResponse.from(account);
    }

    /** "지금 가져오기". 방금 맞췄으면 네이버를 다시 부르지 않고 지금 상태를 돌려준다. */
    @Override
    @PostMapping("/{providerKey}/sync")
    public CalendarAccountResponse sync(@AuthenticationPrincipal Jwt accessToken, @PathVariable String providerKey) {
        return CalendarAccountResponse.from(
                syncCalendarAccount.syncNow(AuthenticatedUserId.of(accessToken), providerKey));
    }

    /** 가져온 일정과 저장한 비밀번호를 함께 지운다. 네이버의 예약은 그대로다. */
    @Override
    @DeleteMapping("/{providerKey}")
    public ResponseEntity<Void> disconnect(@AuthenticationPrincipal Jwt accessToken, @PathVariable String providerKey) {
        disconnectCalendarAccount.disconnect(AuthenticatedUserId.of(accessToken), providerKey);
        return ResponseEntity.noContent().build();
    }

    /**
     * {@code password}는 네이버 로그인 비밀번호가 아니라 <b>애플리케이션 비밀번호</b>다. 공백은 서버가
     * 뺀다 — 발급 화면이 네 글자씩 띄워 보여 줘 그대로 옮겨 적는 경우가 있다.
     */
    public record ConnectRequest(
            @NotBlank @Size(max = 255) String username, @NotBlank @Size(max = 128) String password) {

        /** 검증 실패나 로그에 요청이 찍혀도 비밀번호가 따라 나가지 않게 한다. */
        @Override
        public String toString() {
            return "ConnectRequest[username=" + username + ", password=****]";
        }
    }

    /**
     * 비밀번호는 담지 않는다. {@code status}가 {@code NEEDS_RECONNECT}면 네이버가 자격을 거절한 것이다 —
     * 앱은 "다시 연결"을 띄운다. {@code lastSyncedAt}이 비어 있으면 아직 한 번도 가져오지 못했다.
     */
    public record CalendarAccountResponse(
            String providerKey,
            String username,
            String calendarName,
            String status,
            Instant connectedAt,
            Instant lastSyncedAt) {

        static CalendarAccountResponse from(CalendarAccount account) {
            return new CalendarAccountResponse(
                    account.providerKey(),
                    account.username(),
                    account.calendarName(),
                    account.status().name(),
                    account.connectedAt(),
                    account.lastSyncedAt());
        }
    }
}
