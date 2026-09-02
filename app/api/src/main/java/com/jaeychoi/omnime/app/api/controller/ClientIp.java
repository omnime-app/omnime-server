package com.jaeychoi.omnime.app.api.controller;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 감사 로그에 남길 주소.
 *
 * <p>nginx가 앞에 있으므로 {@code X-Forwarded-For}의 <b>첫 번째</b> 값이 원 클라이언트다. 이 헤더는
 * 위조될 수 있어 <b>인증 근거로는 쓰지 않고 기록에만 쓴다.</b>
 *
 * <p>한 곳에 모아 두는 이유는 감사 로그를 남기는 자리가 하나가 아니기 때문이다 — 로그인과 열람이
 * 서로 다른 규칙으로 주소를 뽑으면, 나중에 기록을 맞춰 볼 때 같은 사람의 두 줄이 다른 주소로 보인다.
 */
public final class ClientIp {

    /** 감사 로그 컬럼이 45자다. IPv6 최대 길이에 맞춘 값이라 그보다 긴 것은 주소가 아니다. */
    private static final int MAX_LENGTH = 45;

    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private ClientIp() {}

    public static String of(HttpServletRequest request) {
        String forwarded = request.getHeader(FORWARDED_FOR);
        if (forwarded == null || forwarded.isBlank()) {
            return request.getRemoteAddr();
        }
        String first = forwarded.split(",")[0].strip();
        return first.length() > MAX_LENGTH ? first.substring(0, MAX_LENGTH) : first;
    }
}
