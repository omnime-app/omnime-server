package com.jaeychoi.omnime.domain.integration.calendarimport;

/**
 * 외부 캘린더에 로그인할 자격. 네이버는 아이디와 <b>애플리케이션 비밀번호</b>다 — 로그인 비밀번호로는
 * 열리지 않는다.
 *
 * <p>{@link #toString()}이 비밀번호를 싣지 않는다. record의 기본 문자열은 모든 칸을 그대로 적어,
 * 예외 메시지나 로그에 이 값이 한 번 섞이면 그대로 남는다.
 */
public record CalendarCredentials(String username, String password) {

    /**
     * 비밀번호의 공백은 전부 뺀다. 발급된 값을 복사해 붙일 때 앞뒤나 사이에 공백이 섞이는 일이 흔하고,
     * 애플리케이션 비밀번호에는 공백이 들어가지 않는다. 대소문자는 여기서 바꾸지 않는다 — 제공자마다 규칙이
     * 달라 어댑터가 정한다.
     */
    public CalendarCredentials {
        username = username == null ? "" : username.strip();
        password = password == null ? "" : password.replaceAll("\\s", "");
    }

    @Override
    public String toString() {
        return "CalendarCredentials[username=" + username + ", password=****]";
    }
}
