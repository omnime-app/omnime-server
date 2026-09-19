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
     * 비밀번호의 공백은 전부 뺀다. 발급 화면이 네 글자씩 띄워 보여 주는 경우가 있어 그대로 옮겨 적은
     * 값이 틀린 비밀번호가 된다. 비밀번호 자체에는 공백이 들어가지 않는다.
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
