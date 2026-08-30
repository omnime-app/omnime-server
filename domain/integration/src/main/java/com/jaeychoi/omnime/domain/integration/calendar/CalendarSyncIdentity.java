package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.UUID;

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
 */
public record CalendarSyncIdentity(UUID userId, String secret) {

    /**
     * record의 기본 {@code toString}은 모든 필드를 찍는다. 이 값이 로그나 예외 메시지에 한 번이라도
     * 실리면 그것을 읽은 쪽이 그 계정의 미러 표시를 위조할 수 있으므로 여기서 가린다.
     */
    @Override
    public String toString() {
        return "CalendarSyncIdentity[userId=" + userId + ", secret=***]";
    }
}
