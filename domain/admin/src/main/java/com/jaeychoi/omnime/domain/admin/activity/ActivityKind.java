package com.jaeychoi.omnime.domain.admin.activity;

import java.util.Locale;

/**
 * 회원 최근 활동 한 줄의 종류. 전부 서버 기록이다.
 *
 * <ul>
 *   <li>{@code request} — 해석 요청 하나(메신저 자동 포함, 다시 보내기는 원래 요청에 합친다). 시각은 보낸 때.
 *   <li>{@code registration} — 캘린더 등록 하나: AI 제안이 캘린더에 들어간 것(정해진 시각) 또는 손으로 만든 일정(만든 시각).
 *   <li>{@code rejection} — AI 제안을 거절한 것(정해진 시각).
 *   <li>{@code setting} — 설정·연결: 자동화 기본 모드를 마지막으로 바꾼 때, 서버가 읽는 캘린더를 연결한 때, 메신저를 연동한 때.
 *       자동화 설정은 이력이 없어 <b>마지막으로 바꾼 한 번</b>만 보인다.
 * </ul>
 */
public enum ActivityKind {
    REQUEST,
    REGISTRATION,
    REJECTION,
    SETTING;

    /** 응답에 쓰는 이름. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
