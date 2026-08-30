package com.jaeychoi.omnime.domain.integration.provider;

/**
 * 카탈로그 행이 어떤 종류의 외부 서비스인지.
 *
 * <p>나누는 이유는 저장이 아니라 <b>화면</b>이다. 연동하기 화면은 메시지가 들어올 대화방을 고르는
 * 곳이고, 캘린더 동기화는 다른 화면에서 다른 흐름으로 켠다. 한 목록으로 내려보내면 두 화면이 서로의
 * 항목을 걸러야 하고, 그 판단이 앱에 하드코딩되면 제공자를 늘릴 때마다 앱을 다시 내야 한다 —
 * 카탈로그를 서버가 소유하는 이유와 같은 자리다.
 *
 * <p>종류는 "무엇인가"만 말한다. 서버가 읽는지 기기가 읽는지, OAuth 연결이 있는지는 여기서 파생되지
 * 않는다 — 애플 로컬 캘린더는 연결이 없고 구글 캘린더는 있지만 둘 다 {@code CALENDAR}다.
 */
public enum IntegrationProviderKind {
    MESSENGER,
    CALENDAR
}
