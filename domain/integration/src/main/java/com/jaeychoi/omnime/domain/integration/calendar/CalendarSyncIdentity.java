package com.jaeychoi.omnime.domain.integration.calendar;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 기기 캘린더에 남긴 미러가 어느 계정의 것인지 가려내는 데 쓰는 계정별 비밀값.
 *
 * <p>기기 캘린더는 공용 자원이다. 한 기기를 여러 계정이 거쳐 갈 수 있고(로그아웃 후 다른 계정 로그인),
 * 그때 나중 계정은 남아 있는 앞 계정의 미러를 "내 것"으로 읽어 다시 가져오거나 지운다. 그래서 미러에
 * 붙는 표시를 계정마다 다른 비밀값으로 서명하고, 기기는 서명이 맞는 것만 자기 것으로 본다.
 *
 * <p><b>계정마다 고정된 불투명 id를 붙이지 않는다.</b> 그러면 그 계정의 모든 일정에 같은 문자열이
 * 붙어, 기기 캘린더를 읽을 수 있는 아무 앱이나 그 일정들을 한 사람의 것으로 묶을 수 있다. 일정 id마다
 * 값이 달라지는 서명에는 그런 상관자가 없다.
 *
 * <p><b>비밀값은 기기가 아니라 서버가 만들어 갖는다.</b> 같은 계정이 새 기기에서도 iCloud에 남아 있는
 * 자기 미러를 알아봐야 한다. 못 알아보면 전부 다시 내보내 사용자 캘린더에 일정이 두 벌이 된다.
 *
 * <p>서명 알고리즘과 표시의 모양은 여기 없다. 그것은 기기가 정하고, 서버가 아는 것은 "이 계정의
 * 비밀값은 이것"까지다.
 *
 * <p>예외는 {@link #calendarLabel()} 하나다. 기기는 이 계정의 미러를 {@code Omnime · <표시>} 캘린더에만 쓰고, 이름이 그렇게
 * 시작하지만 표시가 다른 캘린더는 다른 계정 것으로 보고 읽지 않는다(2026-10-27). 한 기기를 거친 두 계정이 같은 캘린더를 함께 쓰면
 * 한 계정이 동기화를 끌 때 캘린더째 지워 다른 계정의 미러까지 사라졌다.
 */
public record CalendarSyncIdentity(UUID userId, String secret) {

    static final String LABEL_MESSAGE = "omnime-calendar-label";

    /**
     * 기기 캘린더 이름에 붙는 이 계정의 표시. 대문자 16진수 6자리다.
     *
     * <p>계정 id에서 바로 만들지 않고 비밀값에서 만든다. 캘린더 이름은 기기 캘린더를 읽을 수 있는 아무 앱이나 보므로, 계정 id가
     * 다른 자리(공유 링크 등)에 보일 때 둘을 이어 붙일 수 있으면 안 된다. 비밀값도 계정마다 하나라 같은 계정이면 어느 기기에서나 같다.
     * 이름은 비밀일 필요가 없고 되돌려 비밀값을 얻을 수만 없으면 된다 — 비밀값을 열쇠로 한 HMAC-SHA256의 앞 3바이트다. 기기의
     * 미러 서명은 일정 id(UUID)를 같은 열쇠로 서명하므로 이 고정 문구와 겹치지 않는다.
     *
     * <p>6자리인 이유: 4자리면 한 기기를 거친 두 계정이 같은 표시를 받을 확률이 작게라도 남는다.
     */
    public String calendarLabel() {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(LABEL_MESSAGE.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(digest, 0, 3);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256을 쓸 수 없다", e);
        }
    }

    /**
     * record의 기본 {@code toString}은 모든 필드를 찍는다. 이 값이 로그나 예외 메시지에 한 번이라도
     * 실리면 그것을 읽은 쪽이 그 계정의 미러 표시를 위조할 수 있으므로 여기서 가린다.
     */
    @Override
    public String toString() {
        return "CalendarSyncIdentity[userId=" + userId + ", secret=***]";
    }
}
